package com.flipbookstudio.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import kotlin.math.ceil
import kotlin.math.max

/**
 * Turns a script into a finished flipbook: voice for every sentence, a matching hand-drawn
 * doodle per sentence, word-by-word captions in sync with the voice, and page flips between
 * sentences. The pages are saved into [Project] so they can still be edited by hand.
 */
class AutoDirector(private val ctx: Context) {

    class Cancelled : Exception("Cancelled")

    @Volatile var cancelled = false

    companion object {
        /** Pause between sentences. */
        private const val GAP_SEC = 0.35
        /** The page turns this long before its sentence is spoken. */
        private const val PAGE_LEAD_SEC = 0.25
        /** The pen redraws (wobbles) every N pages. */
        private const val BOIL_EVERY = 2

        /** Splits a script into short sentences, one page each. Blank lines also start a new page. */
        fun splitScript(script: String): List<String> {
            val out = mutableListOf<String>()
            for (para in script.split(Regex("\\n+"))) {
                for (sentence in para.split(Regex("(?<=[.!?।॥])\\s+"))) {
                    val s = sentence.trim()
                    if (s.none { it.isLetterOrDigit() }) continue
                    val words = s.split(Regex("\\s+"))
                    if (words.size <= 18) { out += s; continue }
                    // long sentence: break at commas, else every ~14 words
                    val parts = s.split(Regex("(?<=[,;:])\\s+"))
                    var cur = ""
                    for (p in parts) {
                        val joined = if (cur.isEmpty()) p else "$cur $p"
                        if (joined.split(Regex("\\s+")).size > 16 && cur.isNotEmpty()) { out += cur; cur = p } else cur = joined
                    }
                    if (cur.isNotEmpty()) {
                        val ws = cur.split(Regex("\\s+"))
                        ws.chunked(14).forEach { out += it.joinToString(" ") }
                    }
                }
            }
            return out
        }

        /** Builds the timed scenes for sentences whose voice starts at [starts] and lasts [durations]. */
        fun buildScenes(sentences: List<String>, starts: List<Double>, durations: List<Double>): List<Scene> {
            val doodles = Doodles.pickFor(sentences)
            return sentences.indices.map { i ->
                Scene(
                    text = sentences[i],
                    doodle = doodles[i],
                    accent = FlipRenderer.ACCENTS[i % FlipRenderer.ACCENTS.size],
                    pageStart = if (i == 0) -VideoExporter.VOICE_DELAY_SEC else starts[i] - PAGE_LEAD_SEC,
                    voiceStart = starts[i],
                    voiceDuration = durations[i],
                )
            }
        }

        /** Renders every page for [scenes] lasting [voiceSec]; [onPage] receives each finished page. */
        fun renderPages(
            lang: Lang, scenes: List<Scene>, voiceSec: Double, fps: Int,
            isCancelled: () -> Boolean = { false },
            onPage: (index: Int, total: Int, page: Bitmap) -> Unit,
        ) {
            val total = max(1, ceil((VideoExporter.VOICE_DELAY_SEC + voiceSec + VideoExporter.VOICE_TAIL_SEC) * fps).toInt())
            val renderer = FlipRenderer(lang)
            val page = Bitmap.createBitmap(FRAME_W, FRAME_H, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(page)
            var previous: Bitmap? = null
            var current = -1
            for (f in 0 until total) {
                if (isCancelled()) throw Cancelled()
                val t = f.toDouble() / fps - VideoExporter.VOICE_DELAY_SEC
                val idx = scenes.indexOfLast { it.pageStart <= t }.coerceAtLeast(0)
                if (idx != current) {
                    // keep the last page of the previous sentence for the page-turn
                    if (current >= 0) { previous?.recycle(); previous = page.copy(Bitmap.Config.ARGB_8888, false) }
                    current = idx
                }
                renderer.render(canvas, scenes[idx], t, f / BOIL_EVERY, previous)
                onPage(f, total, page)
            }
            previous?.recycle()
            page.recycle()
        }

        /** Drops near-silent samples at both ends, keeping a short margin. */
        fun trimSilence(s: FloatArray, rate: Int): FloatArray {
            val th = 0.006f
            var a = 0; var b = s.size - 1
            while (a < b && kotlin.math.abs(s[a]) < th) a++
            while (b > a && kotlin.math.abs(s[b]) < th) b--
            val m = (0.04 * rate).toInt()
            return s.copyOfRange((a - m).coerceAtLeast(0), (b + m + 1).coerceAtMost(s.size))
        }
    }

    /**
     * Fills [project] with pages for [script] and saves the matching voice.
     * [onStage] gets a message and a 0..1 progress value. Returns the voice.
     */
    fun make(
        project: Project, lang: Lang, script: String, voiceId: Int, speed: Float, fps: Int,
        onStage: (String, Float) -> Unit,
    ): Speech {
        val sentences = splitScript(script)
        require(sentences.isNotEmpty()) { "The ${lang.label} script is empty" }

        // 1. voice, one sentence at a time so we know exactly when each one is spoken
        val pieces = mutableListOf<FloatArray>()
        val starts = mutableListOf<Double>()
        val durations = mutableListOf<Double>()
        var rate = 24000
        var pos = 0
        for ((i, s) in sentences.withIndex()) {
            if (cancelled) throw Cancelled()
            onStage("Making ${lang.label} voice: sentence ${i + 1} of ${sentences.size}", 0.35f * i / sentences.size)
            val sp = TtsEngine.speak(ctx, s, lang, voiceId, speed)
            rate = sp.sampleRate
            val trimmed = trimSilence(sp.samples, rate)
            if (i > 0) { pieces += FloatArray((GAP_SEC * rate).toInt()); pos += (GAP_SEC * rate).toInt() }
            starts += pos.toDouble() / rate
            durations += trimmed.size.toDouble() / rate
            pieces += trimmed
            pos += trimmed.size
        }
        val all = FloatArray(pos)
        var o = 0
        for (p in pieces) { p.copyInto(all, o); o += p.size }
        val speech = Speech(all, rate)
        Wav.write(project.voiceFile(lang), speech)
        project.voice(lang).apply {
            this.script = script; this.voiceId = voiceId; this.speed = speed
            generatedKey = key()
        }

        // 2. pages
        val scenes = buildScenes(sentences, starts, durations)
        for (id in project.frames) project.frameFile(id).delete()
        project.frames.clear()
        renderPages(lang, scenes, speech.durationSec, fps, { cancelled }) { f, total, page ->
            val id = project.newFrameId()
            project.writeFrame(id, page)
            project.frames += id
            if (f % 3 == 0) onStage("Drawing pages: ${f + 1} of $total", 0.35f + 0.35f * f / total)
        }
        project.fps = fps
        project.loopToVoice = false
        project.repeat = 1
        project.save()
        return speech
    }
}
