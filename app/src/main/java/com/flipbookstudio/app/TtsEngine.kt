package com.flipbookstudio.app

import android.content.Context
import com.github.csukuangfj.piper.phonemize.piperPhonemizeInitialize
import com.github.csukuangfj.piper.phonemize.piperPhonemizeText
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig

class Speech(val samples: FloatArray, val sampleRate: Int) {
    val durationSec get() = samples.size.toDouble() / sampleRate
}

/**
 * Offline text-to-speech with Kokoro-82M (int8) through sherpa-onnx.
 * Text is turned into phonemes with espeak-ng (piper-phonemize), using the
 * Hindi or US-English rules, and Kokoro speaks those phonemes.
 */
object TtsEngine {
    private var tts: OfflineTts? = null

    /** Frees the voice model's memory (it is loaded again when needed). */
    @Synchronized fun release() {
        tts?.release()
        tts = null
    }

    @Synchronized
    private fun engine(ctx: Context): OfflineTts {
        tts?.let { return it }
        // Returns the espeak sample rate (22050) the first time, 0 if it was already
        // started, and -1 if the espeak-ng data could not be loaded.
        val rc = piperPhonemizeInitialize(ctx.applicationContext)
        check(rc >= 0) { "Could not load the text-to-speech language data" }
        val cores = Runtime.getRuntime().availableProcessors()
        val config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                kokoro = OfflineTtsKokoroModelConfig(
                    model = "kokoro/model.int8.onnx",
                    voices = "kokoro/voices.bin",
                    tokens = "kokoro/tokens.txt",
                ),
                numThreads = cores.coerceIn(2, 4),
                provider = "cpu",
            ),
        )
        return OfflineTts(assetManager = ctx.applicationContext.assets, config = config).also { tts = it }
    }

    private fun phonemize(text: String, lang: Lang): Array<IntArray> {
        val result = piperPhonemizeText(text, lang.espeakVoice)
            ?: throw IllegalStateException("Could not read this text")
        try {
            return Array(result.numSentences) { result.getPhonemes(it) }
                .filter { it.isNotEmpty() }
                .toTypedArray()
        } finally {
            result.close()
        }
    }

    /**
     * Speaks [text]. [onProgress] gets a value 0..1. Runs on the calling thread,
     * so call it off the main thread.
     */
    @Synchronized
    fun speak(
        ctx: Context, text: String, lang: Lang, voiceId: Int, speed: Float,
        onProgress: (Float) -> Unit = {},
    ): Speech {
        val clean = text.trim()
        require(clean.isNotEmpty()) { "Write the voiceover text first" }
        val engine = engine(ctx)
        val sentences = phonemize(clean, lang)
        require(sentences.isNotEmpty()) { "Nothing to speak in this text" }
        // One call per sentence, without a native progress callback: the sherpa-onnx 2.0.3
        // library cannot call Kotlin 2 lambdas and would crash the app.
        val chunks = ArrayList<FloatArray>(sentences.size)
        var rate = 24000
        onProgress(0f)
        for ((i, sentence) in sentences.withIndex()) {
            val cfg = GenerationConfig(sid = voiceId, speed = speed)
            cfg.phonemeCodepoints = arrayOf(sentence)
            val audio = engine.generateWithConfig("", cfg)
            rate = audio.sampleRate
            chunks += audio.samples
            onProgress((i + 1f) / sentences.size)
        }
        val total = chunks.sumOf { it.size }
        check(total > 0) { "The voice engine returned no audio" }
        val samples = FloatArray(total)
        var pos = 0
        for (c in chunks) { c.copyInto(samples, pos); pos += c.size }
        return Speech(samples, rate)
    }
}
