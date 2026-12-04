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
        val cfg = GenerationConfig(sid = voiceId, speed = speed)
        cfg.phonemeCodepoints = sentences
        var done = 0
        onProgress(0f)
        val audio = engine.generateWithConfigAndCallback("", cfg) {
            done++
            onProgress((done.toFloat() / sentences.size).coerceAtMost(1f))
            1 // keep going
        }
        check(audio.samples.isNotEmpty()) { "The voice engine returned no audio" }
        return Speech(audio.samples, audio.sampleRate)
    }
}
