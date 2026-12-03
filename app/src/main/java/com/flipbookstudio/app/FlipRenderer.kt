package com.flipbookstudio.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** One sentence of the script, its doodle and its timing (seconds on the voice timeline). */
class Scene(
    val text: String,
    val doodle: Doodle,
    val accent: Int,
    /** When the page for this sentence appears. */
    val pageStart: Double,
    /** When the voice starts saying this sentence. */
    val voiceStart: Double,
    val voiceDuration: Double,
) {
    val words: List<String> = text.split(Regex("\\s+")).filter { it.isNotEmpty() }

    /** Start time of each word relative to [voiceStart], spread by word length. */
    val wordStarts: DoubleArray = run {
        val weights = words.map { it.length + 2.0 }
        val total = weights.sum().coerceAtLeast(1.0)
        var acc = 0.0
        DoubleArray(words.size) { i -> (acc / total * voiceDuration).also { acc += weights[i] } }
    }
}

/**
 * Draws flipbook pages: notebook paper, a hand-drawn doodle that sketches itself and then moves,
 * and the sentence with the spoken word highlighted. Lines "boil" (wobble) a little between
 * pages like a real hand-drawn flipbook.
 */
class FlipRenderer(private val lang: Lang) {
    private val paper: Bitmap = makePaper()

    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        color = INK_COLOR
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = INK_COLOR; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
    }
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = INK_COLOR
        typeface = if (lang == Lang.ENGLISH) Typeface.create("casual", Typeface.BOLD) else Typeface.DEFAULT_BOLD
    }
    private val shadow = Paint().apply { color = Color.BLACK }
    private val path = Path()

    companion object {
        const val INK_COLOR = 0xFF1F1D2B.toInt()
        const val FLIP_SEC = 0.3
        private const val DOODLE_CX = 540f
        private const val DOODLE_CY = 660f
        private const val DOODLE_SIZE = 860f
        private const val TEXT_TOP = 1180f
        private const val TEXT_BOTTOM = 1780f
        private const val TEXT_WIDTH = 900

        val ACCENTS = intArrayOf(
            0xFFFFE082.toInt(), 0xFFB3E5FC.toInt(), 0xFFC5E1A5.toInt(), 0xFFF8BBD0.toInt(), 0xFFFFCCBC.toInt(), 0xFFD1C4E9.toInt(),
        )
    }

    /**
     * Draws the page for time [t] (seconds on the voice timeline) into [canvas].
     * [boil] changes the wobble of the lines; [previousPage] is flipped away at the start of a page.
     */
    fun render(canvas: Canvas, scene: Scene, t: Double, boil: Int, previousPage: Bitmap?) {
        val rnd = Random(boil * 7919L)
        val sinceStart = t - scene.pageStart
        canvas.save()
        // The whole page shifts a pixel or two between pages, as if held in the hand.
        canvas.translate(rnd.nextFloat() * 4f - 2f, rnd.nextFloat() * 4f - 2f)
        canvas.drawBitmap(paper, 0f, 0f, null)
        drawDoodle(canvas, scene.doodle, sinceStart, boil)
        drawText(canvas, scene, t - scene.voiceStart)
        canvas.restore()

        if (previousPage != null && sinceStart in 0.0..FLIP_SEC) {
            val p = (sinceStart / FLIP_SEC).toFloat()
            val scaleY = (1 - p) * (1 - p)
            val edge = FRAME_H * scaleY
            // the new page is a little darker while the old one still covers it
            shadow.shader = null
            shadow.alpha = ((1 - p) * 45).toInt()
            canvas.drawRect(0f, 0f, FRAME_W.toFloat(), FRAME_H.toFloat(), shadow)
            // soft shadow just below the edge of the turning page
            shadow.alpha = 255
            shadow.shader = android.graphics.LinearGradient(0f, edge, 0f, edge + 90f,
                0x55000000, 0x00000000, android.graphics.Shader.TileMode.CLAMP)
            canvas.drawRect(0f, edge, FRAME_W.toFloat(), edge + 90f, shadow)
            shadow.shader = null
            // the old page folds up towards the top edge
            canvas.save()
            canvas.scale(1f, scaleY, FRAME_W / 2f, 0f)
            canvas.drawBitmap(previousPage, 0f, 0f, null)
            canvas.restore()
        }
    }

    // ---- paper ----

    private fun makePaper(): Bitmap {
        val b = Bitmap.createBitmap(FRAME_W, FRAME_H, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(PAPER_COLOR)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = Random(42)
        // paper grain
        p.color = 0x10000000
        repeat(5000) { c.drawCircle(r.nextFloat() * FRAME_W, r.nextFloat() * FRAME_H, r.nextFloat() * 1.6f + .4f, p) }
        // notebook lines and margin
        p.color = 0x2A3D7EC9; p.strokeWidth = 3f
        var y = 150f
        while (y < FRAME_H) { c.drawLine(0f, y, FRAME_W.toFloat(), y, p); y += 86f }
        p.color = 0x40E53935; p.strokeWidth = 4f
        c.drawLine(96f, 0f, 96f, FRAME_H.toFloat(), p)
        // page edge shading at the binding (top)
        p.color = 0x14000000
        for (i in 0 until 6) c.drawRect(0f, 0f, FRAME_W.toFloat(), 6f * (6 - i), p)
        return b
    }

    // ---- doodle ----

    private fun drawDoodle(canvas: Canvas, d: Doodle, t: Double, boil: Int) {
        val totalPts = d.strokes.sumOf { it.pts.size / 2 }.coerceAtLeast(1)
        val drawTime = 0.9
        val reveal = ((t - 0.05) / drawTime).coerceIn(0.0, 1.0)
        // ease-out so the pen slows down at the end
        val shown = ((1 - (1 - reveal) * (1 - reveal)) * totalPts).toInt()
        val mt = (t - drawTime).coerceAtLeast(0.0)

        canvas.save()
        canvas.translate(DOODLE_CX, DOODLE_CY)
        when (d.motion) {
            Motion.NONE -> {}
            Motion.BOB -> canvas.translate(0f, (sin(mt * 2 * PI * 0.7) * 22).toFloat())
            Motion.BOUNCE -> {
                val h = abs(sin(mt * PI * 1.5))
                canvas.translate(0f, (-h * 110).toFloat())
                val squash = if (h < 0.15) (1 - (0.15 - h)).toFloat() else 1f
                canvas.scale(1f / squash, squash, 0f, DOODLE_SIZE / 2)
            }
            Motion.SPIN -> canvas.rotate((mt * 30).toFloat())
            Motion.PULSE -> { val s = (1 + 0.06 * sin(mt * 2 * PI * 1.1)).toFloat(); canvas.scale(s, s) }
            Motion.SWAY -> canvas.rotate((sin(mt * 2 * PI * 0.6) * 7).toFloat())
            Motion.SHAKE -> canvas.rotate((sin(mt * 2 * PI * 2.5) * 5 * (0.5 + 0.5 * sin(mt * 2.0))).toFloat())
            Motion.RISE -> canvas.translate((sin(mt * 9) * 3).toFloat(), (-min(mt, 4.0) * 45 + sin(mt * 6) * 6).toFloat())
            Motion.DRIVE -> canvas.translate((sin(mt * 2 * PI * 0.35) * 70).toFloat(), 0f)
        }
        canvas.translate(-DOODLE_SIZE / 2, -DOODLE_SIZE / 2)

        // colour fills first (slightly off the lines, like marker colouring), then the ink lines
        var budget = shown
        for ((i, s) in d.strokes.withIndex()) {
            val n = s.pts.size / 2
            if (budget < n) break
            budget -= n
            val f = s.fill ?: continue
            fill.color = f
            val off = DOODLE_SIZE * 0.012f
            canvas.save(); canvas.translate(off, off * 0.7f)
            buildPath(s, n, boil, i, 0.6f)
            canvas.drawPath(path, fill)
            canvas.restore()
        }
        budget = shown
        for ((i, s) in d.strokes.withIndex()) {
            val n = s.pts.size / 2
            if (budget <= 0) break
            val count = min(n, budget)
            budget -= count
            ink.strokeWidth = 11f * s.width
            buildPath(s, count, boil, i, 1f, closeIfFull = count == n)
            canvas.drawPath(path, ink)
        }
        if (shown >= totalPts) {
            for (l in d.labels) {
                labelPaint.textSize = l.size * DOODLE_SIZE
                val fm = labelPaint.fontMetrics
                canvas.drawText(l.text, l.x * DOODLE_SIZE, l.y * DOODLE_SIZE - (fm.ascent + fm.descent) / 2, labelPaint)
            }
        }
        canvas.restore()
    }

    /** Turns a stroke into a smooth path with a small hand-made wobble that changes with [boil]. */
    private fun buildPath(s: Stroke, count: Int, boil: Int, index: Int, wobble: Float, closeIfFull: Boolean = true) {
        path.reset()
        val r = Random(boil * 131L + index * 17L)
        val shiftX = (r.nextFloat() - .5f) * 6f * wobble
        val shiftY = (r.nextFloat() - .5f) * 6f * wobble
        val j = 2.6f * wobble
        fun x(i: Int) = s.pts[i * 2] * DOODLE_SIZE + shiftX
        fun y(i: Int) = s.pts[i * 2 + 1] * DOODLE_SIZE + shiftY
        val xs = FloatArray(count) { x(it) + (r.nextFloat() - .5f) * j }
        val ys = FloatArray(count) { y(it) + (r.nextFloat() - .5f) * j }
        if (count == 1) { path.moveTo(xs[0], ys[0]); path.lineTo(xs[0] + .1f, ys[0]); return }
        path.moveTo(xs[0], ys[0])
        for (i in 1 until count - 1) {
            path.quadTo(xs[i], ys[i], (xs[i] + xs[i + 1]) / 2, (ys[i] + ys[i + 1]) / 2)
        }
        path.lineTo(xs[count - 1], ys[count - 1])
        if (s.closed && closeIfFull && count == s.pts.size / 2) path.close()
    }

    // ---- words ----

    private fun drawText(canvas: Canvas, scene: Scene, local: Double) {
        if (scene.words.isEmpty()) return
        val text = scene.words.joinToString(" ")
        val spoken = scene.wordStarts.indexOfLast { it <= local }   // -1 = not started
        val span = SpannableString(text)
        var pos = 0
        val faded = (INK_COLOR and 0x00FFFFFF) or 0x55000000
        for ((i, w) in scene.words.withIndex()) {
            val end = pos + w.length
            if (i > spoken) span.setSpan(ForegroundColorSpan(faded), pos, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (i == spoken && local < scene.voiceDuration + 0.2) {
                span.setSpan(BackgroundColorSpan(scene.accent), pos, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            pos = end + 1
        }
        var size = 84f
        var layout: StaticLayout
        while (true) {
            textPaint.textSize = size
            layout = StaticLayout.Builder.obtain(span, 0, span.length, textPaint, TEXT_WIDTH)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(10f, 1f)
                .build()
            if (layout.height <= TEXT_BOTTOM - TEXT_TOP || size <= 40f) break
            size -= 4f
        }
        canvas.save()
        val top = TEXT_TOP + ((TEXT_BOTTOM - TEXT_TOP) - layout.height) / 2f
        canvas.translate((FRAME_W - TEXT_WIDTH) / 2f, top)
        layout.draw(canvas)
        canvas.restore()
    }
}
