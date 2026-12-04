package com.flipbookstudio.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Renders flipbook frames (+ optional voiceover) into a vertical H.264/AAC MP4,
 * the format Instagram Reels and YouTube Shorts accept.
 */
class VideoExporter(
    private val frameCount: Int,
    private val fps: Int,
    /** Without a voice: how many times the animation plays. */
    private val repeat: Int,
    /** With a voice: loop the animation until the voice ends (else hold the last page). */
    private val loopToVoice: Boolean,
    /** Returns page [index]. Indexes are requested in non-decreasing order, repeats included. */
    private val pageAt: (Int) -> Bitmap,
) {
    /** Exports a hand-made project. */
    constructor(project: Project) : this(
        project.frames.size, project.fps, project.repeat, project.loopToVoice,
        { i -> project.readFrame(project.frames[i]) },
    )


    class Cancelled : Exception("Cancelled")

    @Volatile var cancelled = false

    /** Name of the phone's video encoder used for the last export (for problem reports). */
    var encoderName: String = ""
        private set

    private val outFps = 30
    private val audioRate = 44100
    companion object {
        /** The voice starts this long after the video starts. */
        const val VOICE_DELAY_SEC = 0.3
        /** The video continues this long after the voice ends. */
        const val VOICE_TAIL_SEC = 0.6
    }
    private val voiceDelaySec = VOICE_DELAY_SEC
    private val voiceTailSec = VOICE_TAIL_SEC
    private val timeoutUs = 10_000L

    private class Sample(val data: ByteArray, val ptsUs: Long, val flags: Int)

    /** Length of the video in seconds for the given settings. */
    fun durationSec(speech: Speech?): Double {
        val pass = frameCount.toDouble() / fps
        return if (speech != null) {
            // The video always lasts until the voice ends; with "loop" off the last frame is held.
            max(pass, voiceDelaySec + speech.durationSec + voiceTailSec)
        } else {
            pass * repeat
        }
    }

    fun export(out: File, speech: Speech?, onProgress: (Float) -> Unit) {
        require(frameCount > 0) { "Add at least one frame" }
        val (w, h) = pickSize()
        val duration = durationSec(speech)
        val totalFrames = max(1, ceil(duration * outFps).toInt())
        // When "loop" is off and there is a voice, the animation plays once and holds its last frame.
        val holdLast = speech != null && !loopToVoice

        var audioFormat: MediaFormat? = null
        var audioSamples: List<Sample> = emptyList()
        if (speech != null) {
            val pcm = toPcm16(speech, (duration * audioRate).toInt())
            val (fmt, samples) = encodeAac(pcm)
            audioFormat = fmt; audioSamples = samples
        }
        onProgress(0.05f)

        out.delete()
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false
        var videoTrack = -1

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, if (w >= 1080) 10_000_000 else 6_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, outFps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        encoderName = "${codec.name} ${w}x$h"
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var cachedIndex = -1
            var yuv: Yuv? = null
            var inputDone = false
            var outputDone = false
            var k = 0

            fun drain() {
                while (true) {
                    val idx = codec.dequeueOutputBuffer(info, if (inputDone) timeoutUs else 0)
                    when {
                        idx == MediaCodec.INFO_TRY_AGAIN_LATER -> return
                        idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            videoTrack = muxer.addTrack(codec.outputFormat)
                            val audioTrack = audioFormat?.let { muxer.addTrack(it) } ?: -1
                            muxer.start(); muxerStarted = true
                            if (audioTrack >= 0) {
                                val ai = MediaCodec.BufferInfo()
                                for (s in audioSamples) {
                                    ai.set(0, s.data.size, s.ptsUs, s.flags)
                                    muxer.writeSampleData(audioTrack, ByteBuffer.wrap(s.data), ai)
                                }
                            }
                        }
                        idx >= 0 -> {
                            val buf = codec.getOutputBuffer(idx)!!
                            val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                            if (!isConfig && info.size > 0 && muxerStarted) {
                                buf.position(info.offset); buf.limit(info.offset + info.size)
                                muxer.writeSampleData(videoTrack, buf, info)
                            }
                            codec.releaseOutputBuffer(idx, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                outputDone = true; return
                            }
                        }
                    }
                }
            }

            while (!outputDone) {
                if (cancelled) throw Cancelled()
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(timeoutUs)
                    if (inIdx >= 0) {
                        if (k >= totalFrames) {
                            codec.queueInputBuffer(inIdx, 0, 0, ptsOf(k), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val n = frameCount
                            val raw = (k.toLong() * fps / outFps).toInt()
                            val frameIndex = if (holdLast) raw.coerceAtMost(n - 1) else raw % n
                            if (frameIndex != cachedIndex || yuv == null) {
                                yuv = toYuv(pageAt(frameIndex), w, h)
                                cachedIndex = frameIndex
                            }
                            val size = writeInput(codec, inIdx, yuv!!)
                            codec.queueInputBuffer(inIdx, 0, size, ptsOf(k), 0)
                            k++
                            onProgress(0.05f + 0.93f * k / totalFrames)
                        }
                    }
                }
                drain()
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
            if (muxerStarted) runCatching { muxer.stop() }
            muxer.release()
        }
        if (cancelled) { out.delete(); throw Cancelled() }
        onProgress(1f)
    }

    private fun ptsOf(k: Int) = k * 1_000_000L / outFps

    /** 1080x1920 when the phone's encoder supports it, else 720x1280. */
    private fun pickSize(): Pair<Int, Int> {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        for (size in listOf(FRAME_W to FRAME_H, 720 to 1280)) {
            val f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, size.first, size.second)
            if (list.findEncoderForFormat(f) != null) return size
        }
        return 720 to 1280
    }

    private class Yuv(val w: Int, val h: Int, val y: ByteArray, val u: ByteArray, val v: ByteArray)

    private fun toYuv(src: Bitmap, w: Int, h: Int): Yuv {
        val bmp = if (src.width == w && src.height == h) src else {
            val scaled = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(scaled).drawBitmap(src, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
            scaled
        }
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val y = ByteArray(w * h)
        val cw = w / 2; val ch = h / 2
        val u = ByteArray(cw * ch); val v = ByteArray(cw * ch)
        for (i in px.indices) {
            val c = px[i]
            val r = (c shr 16) and 0xff; val g = (c shr 8) and 0xff; val b = c and 0xff
            y[i] = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).toByte()
        }
        for (j in 0 until ch) for (i in 0 until cw) {
            // average the 2x2 block
            var r = 0; var g = 0; var b = 0
            for (dy in 0..1) for (dx in 0..1) {
                val c = px[(j * 2 + dy) * w + i * 2 + dx]
                r += (c shr 16) and 0xff; g += (c shr 8) and 0xff; b += c and 0xff
            }
            r /= 4; g /= 4; b /= 4
            u[j * cw + i] = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).toByte()
            v[j * cw + i] = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).toByte()
        }
        return Yuv(w, h, y, u, v)
    }

    /** Copies a frame into the encoder's input, honouring its plane layout. Returns the byte count. */
    private fun writeInput(codec: MediaCodec, idx: Int, f: Yuv): Int {
        val image = codec.getInputImage(idx)
        if (image != null) {
            val planes = image.planes
            writePlane(planes[0].buffer, planes[0].rowStride, planes[0].pixelStride, f.y, f.w, f.h)
            writePlane(planes[1].buffer, planes[1].rowStride, planes[1].pixelStride, f.u, f.w / 2, f.h / 2)
            writePlane(planes[2].buffer, planes[2].rowStride, planes[2].pixelStride, f.v, f.w / 2, f.h / 2)
            return f.w * f.h * 3 / 2
        }
        // Fallback: assume NV12 (Y plane, then interleaved U/V).
        val buf = codec.getInputBuffer(idx)!!
        buf.clear()
        buf.put(f.y)
        for (i in f.u.indices) { buf.put(f.u[i]); buf.put(f.v[i]) }
        return f.w * f.h * 3 / 2
    }

    private fun writePlane(buf: ByteBuffer, rowStride: Int, pixelStride: Int, data: ByteArray, w: Int, h: Int) {
        if (pixelStride == 1) {
            if (rowStride == w) {
                buf.position(0); buf.put(data, 0, minOf(data.size, buf.capacity()))
            } else {
                for (row in 0 until h) {
                    buf.position(row * rowStride)
                    buf.put(data, row * w, w)
                }
            }
        } else {
            for (row in 0 until h) {
                val base = row * rowStride
                val off = row * w
                for (col in 0 until w) buf.put(base + col * pixelStride, data[off + col])
            }
        }
    }

    /** Voice placed after a short delay, resampled to 44.1 kHz, padded with silence to [totalSamples]. */
    private fun toPcm16(speech: Speech, totalSamples: Int): ShortArray {
        val out = ShortArray(max(totalSamples, 1))
        val ratio = speech.sampleRate.toDouble() / audioRate
        val start = (voiceDelaySec * audioRate).toInt()
        val src = speech.samples
        for (i in 0 until out.size - start) {
            val pos = i * ratio
            val a = pos.toInt()
            if (a >= src.size - 1) break
            val frac = (pos - a).toFloat()
            val s = src[a] * (1 - frac) + src[a + 1] * frac
            out[start + i] = (s.coerceIn(-1f, 1f) * 32767f).roundToInt().toShort()
        }
        return out
    }

    private fun encodeAac(pcm: ShortArray): Pair<MediaFormat, List<Sample>> {
        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, audioRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val samples = mutableListOf<Sample>()
        var outFormat: MediaFormat? = null
        try {
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var pos = 0
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                if (cancelled) throw Cancelled()
                if (!inputDone) {
                    val idx = codec.dequeueInputBuffer(timeoutUs)
                    if (idx >= 0) {
                        val buf = codec.getInputBuffer(idx)!!
                        buf.clear()
                        val pts = pos * 1_000_000L / audioRate
                        val n = minOf(buf.remaining() / 2, pcm.size - pos, 4096)
                        if (n <= 0) {
                            codec.queueInputBuffer(idx, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val bytes = ByteArray(n * 2)
                            for (i in 0 until n) {
                                val s = pcm[pos + i].toInt()
                                bytes[i * 2] = (s and 0xff).toByte()
                                bytes[i * 2 + 1] = ((s shr 8) and 0xff).toByte()
                            }
                            buf.put(bytes)
                            codec.queueInputBuffer(idx, 0, bytes.size, pts, 0)
                            pos += n
                        }
                    }
                }
                while (true) {
                    val idx = codec.dequeueOutputBuffer(info, timeoutUs)
                    if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) break
                    if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { outFormat = codec.outputFormat; continue }
                    if (idx < 0) continue
                    val buf = codec.getOutputBuffer(idx)!!
                    val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (!isConfig && info.size > 0) {
                        val data = ByteArray(info.size)
                        buf.position(info.offset); buf.get(data)
                        samples += Sample(data, info.presentationTimeUs, info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv())
                    }
                    codec.releaseOutputBuffer(idx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) { outputDone = true; break }
                }
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
        }
        return (outFormat ?: error("The audio encoder did not start")) to samples
    }
}
