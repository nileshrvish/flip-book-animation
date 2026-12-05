package com.flipbookstudio.app.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.LongBuffer
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Text-to-image with a Latent Consistency Model (Stable Diffusion 1.5 family) on ONNX Runtime.
 * The model folder holds text_encoder.onnx, unet_mha.onnx, vae_decoder.onnx, vocab.json and merges.txt.
 *
 * Pictures are made in three passes (all prompts → text, all pictures → UNet, all → VAE) so only
 * one of the three networks is in memory at a time.
 */
class LcmPipeline(private val dir: File, private val threads: Int = 4) {

    class Cancelled : Exception("Cancelled")

    @Volatile var cancelled = false

    private val env = OrtEnvironment.getEnvironment()
    private val tokenizer by lazy { ClipTokenizer(File(dir, "vocab.json"), File(dir, "merges.txt")) }

    companion object {
        const val GUIDANCE = 8.0
        /**
         * The UNet with its attention blocks replaced by ONNX Runtime's MultiHeadAttention operator,
         * which never builds the full attention matrix: peak memory 1.2 GB instead of 6.7 GB at 448×768.
         */
        const val UNET_FILE = "unet_mha.onnx"
        private const val TRAIN_STEPS = 1000
        private const val ORIGIN_STEPS = 50
        private const val LATENT_SCALE = 0.18215f

        private val alphasCumprod: DoubleArray = run {
            val a = sqrt(0.00085); val b = sqrt(0.012)
            var prod = 1.0
            DoubleArray(TRAIN_STEPS) { i ->
                val beta = (a + (b - a) * i / (TRAIN_STEPS - 1)).pow(2)
                prod *= 1 - beta
                prod
            }
        }

        /** The LCM timesteps, e.g. 999, 759, 499, 259 for 4 steps. */
        fun timesteps(steps: Int): IntArray {
            val c = TRAIN_STEPS / ORIGIN_STEPS
            val origin = IntArray(ORIGIN_STEPS) { (it + 1) * c - 1 }
            val skip = ORIGIN_STEPS / steps
            return IntArray(steps) { origin[ORIGIN_STEPS - 1 - it * skip] }
        }

        /** Guidance-scale embedding the LCM UNet takes instead of classifier-free guidance. */
        fun guidanceEmbedding(scale: Double, dim: Int = 256): FloatArray {
            val half = dim / 2
            val w = scale * 1000.0
            val f = ln(10000.0) / (half - 1)
            val out = FloatArray(dim)
            for (k in 0 until half) {
                val e = w * exp(-f * k)
                out[k] = sin(e).toFloat(); out[k + half] = cos(e).toFloat()
            }
            return out
        }
    }

    /**
     * [lean] trades a little speed for less memory: no memory arena, no memory plan and no
     * pre-packed weight copies. Phones only give one app part of their memory.
     */
    private fun session(name: String, lean: Boolean): OrtSession {
        val opts = OrtSession.SessionOptions()
        opts.setIntraOpNumThreads(threads)
        opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.EXTENDED_OPT)
        if (lean) {
            opts.setCPUArenaAllocator(false)
            opts.setMemoryPatternOptimization(false)
            opts.addConfigEntry("session.disable_prepacking", "1")
        }
        return env.createSession(File(dir, name).absolutePath, opts)
    }

    private fun check() { if (cancelled) throw Cancelled() }

    /** Pass 1: prompt texts → CLIP embeddings (77 × 768 each). */
    fun encode(prompts: List<String>): List<FloatArray> = session("text_encoder.onnx", lean = true).use { s ->
        prompts.map { p ->
            check()
            val ids = tokenizer.encode(p)
            OnnxTensor.createTensor(env, IntBuffer.wrap(ids), longArrayOf(1, ids.size.toLong())).use { t ->
                s.run(mapOf("input_ids" to t)).use { r ->
                    val out = r.get("last_hidden_state").get() as OnnxTensor
                    val fb = out.floatBuffer
                    FloatArray(fb.remaining()).also { fb.get(it) }
                }
            }
        }
    }

    /**
     * Pass 2: denoise one latent per embedding. [onStep] gets (picture index, step) after each step.
     * Width and height must be multiples of 8.
     */
    fun denoise(
        embeddings: List<FloatArray>, width: Int, height: Int, steps: Int, seeds: List<Long>,
        onStep: (Int, Int) -> Unit = { _, _ -> },
    ): List<FloatArray> = session(UNET_FILE, lean = false).use { s ->
        val h8 = height / 8; val w8 = width / 8
        val shape = longArrayOf(1, 4, h8.toLong(), w8.toLong())
        val n = 4 * h8 * w8
        val ts = timesteps(steps)
        val wEmb = guidanceEmbedding(GUIDANCE)
        embeddings.mapIndexed { idx, emb ->
            val rnd = java.util.Random(seeds[idx])
            var lat = FloatArray(n) { rnd.nextGaussian().toFloat() }
            OnnxTensor.createTensor(env, FloatBuffer.wrap(emb), longArrayOf(1, 77, 768)).use { embT ->
                OnnxTensor.createTensor(env, FloatBuffer.wrap(wEmb), longArrayOf(1, 256)).use { wT ->
                    for ((i, t) in ts.withIndex()) {
                        check()
                        val eps = OnnxTensor.createTensor(env, FloatBuffer.wrap(lat), shape).use { latT ->
                            OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(t.toLong())), longArrayOf(1)).use { tT ->
                                s.run(mapOf("sample" to latT, "timestep" to tT, "encoder_hidden_states" to embT, "timestep_cond" to wT)).use { r ->
                                    val fb = (r.get(0) as OnnxTensor).floatBuffer
                                    FloatArray(fb.remaining()).also { fb.get(it) }
                                }
                            }
                        }
                        val a = alphasCumprod[t]
                        val last = i == ts.size - 1
                        val ap = if (last) 1.0 else alphasCumprod[ts[i + 1]]
                        val st = t / 0.1
                        val cSkip = 0.25 / (st * st + 0.25)
                        val cOut = st / sqrt(st * st + 0.25)
                        val sa = sqrt(a); val s1a = sqrt(1 - a)
                        val sap = sqrt(ap); val s1ap = sqrt(1 - ap)
                        val next = FloatArray(n)
                        for (k in 0 until n) {
                            val x0 = (lat[k] - s1a * eps[k]) / sa
                            val den = cOut * x0 + cSkip * lat[k]
                            next[k] = if (last) den.toFloat() else (sap * den + s1ap * rnd.nextGaussian()).toFloat()
                        }
                        lat = next
                        onStep(idx, i + 1)
                    }
                }
            }
            for (k in 0 until n) lat[k] /= LATENT_SCALE
            lat
        }
    }

    /** Pass 3: latents → ARGB pixels (width × height). */
    fun decode(latents: List<FloatArray>, width: Int, height: Int, onImage: (Int, IntArray) -> Unit) {
        session("vae_decoder.onnx", lean = true).use { s ->
            val shape = longArrayOf(1, 4, (height / 8).toLong(), (width / 8).toLong())
            for ((idx, lat) in latents.withIndex()) {
                check()
                val px = OnnxTensor.createTensor(env, FloatBuffer.wrap(lat), shape).use { t ->
                    s.run(mapOf("latent_sample" to t)).use { r ->
                        val fb = (r.get(0) as OnnxTensor).floatBuffer
                        val plane = width * height
                        val img = FloatArray(fb.remaining()).also { fb.get(it) }
                        IntArray(plane) { p ->
                            fun ch(c: Int) = ((img[c * plane + p] / 2f + 0.5f) * 255f).roundToInt().coerceIn(0, 255)
                            (0xFF shl 24) or (ch(0) shl 16) or (ch(1) shl 8) or ch(2)
                        }
                    }
                }
                onImage(idx, px)
            }
        }
    }

    /** All three passes. [onProgress] gets a 0..1 value and a message. */
    fun generate(
        prompts: List<String>, width: Int, height: Int, steps: Int, seeds: List<Long>,
        onProgress: (Float, String) -> Unit, onImage: (Int, IntArray) -> Unit,
    ) {
        val n = prompts.size
        onProgress(0f, "Reading the scenes")
        val emb = encode(prompts)
        // rough weights: UNet steps are most of the work, the decoder about two steps per picture
        val total = n * (steps + 2).toFloat()
        val lat = denoise(emb, width, height, steps, seeds) { i, step ->
            onProgress((i * steps + step) / total, "Painting scene ${i + 1} of $n (step $step of $steps)")
        }
        decode(lat, width, height) { i, px ->
            onProgress(min(1f, (n * steps + (i + 1) * 2) / total), "Finishing scene ${i + 1} of $n")
            onImage(i, px)
        }
    }
}
