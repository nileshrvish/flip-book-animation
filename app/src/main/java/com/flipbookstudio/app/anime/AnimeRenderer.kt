package com.flipbookstudio.app.anime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import com.flipbookstudio.app.Doodle
import com.flipbookstudio.app.FRAME_H
import com.flipbookstudio.app.FRAME_W
import com.flipbookstudio.app.Lang
import com.flipbookstudio.app.Speech
import com.flipbookstudio.app.VideoExporter
import com.flipbookstudio.app.anime.Colors.c
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Mouth opening (0..1) over time, measured from the loudness of the voice. */
class LipSync(speech: Speech) {
    private val rate = 60
    private val env: FloatArray

    init {
        val s = speech.samples
        val win = max(1, speech.sampleRate / rate)
        val n = s.size / win + 1
        val raw = FloatArray(n) { i ->
            var sum = 0.0
            val a = i * win; val b = min(s.size, a + win)
            for (k in a until b) sum += s[k] * s[k]
            if (b > a) sqrt(sum / (b - a)).toFloat() else 0f
        }
        val loud = raw.filter { it > 0.004f }.sorted()
        val ref = if (loud.isEmpty()) 1f else loud[(loud.size * 0.85).toInt().coerceAtMost(loud.size - 1)]
        var v = 0f
        env = FloatArray(n) { i ->
            val target = (raw[i] / ref).coerceIn(0f, 1f)
            v += (target - v) * if (target > v) 0.75f else 0.4f
            v
        }
    }

    /** Anime-style mouth: closed, half open or open. [t] is on the voice timeline. */
    fun at(t: Double): Float {
        val i = (t * rate).toInt()
        val v = if (i in env.indices) env[i] else 0f
        return when { v < 0.22f -> 0f; v < 0.58f -> 0.45f; else -> 0.9f }
    }
}

/**
 * Draws anime-style cartoon frames: a background for the place and time, the same chibi hero
 * all through the story with expressions, poses and lip-sync, side characters, weather,
 * camera moves, manga effects, the item the sentence talks about and anime subtitles.
 */
class AnimeRenderer(
    private val lang: Lang,
    private val beats: List<Beat>,
    hero: Look,
    friend: Look,
    seed: Int,
    private val endTime: Double,
    /** When set, the user's pictures are shown instead of the drawn cartoon. */
    private val pictures: StoryPictures? = null,
    /** Pictures move in small jumps (8 a second) with a little hand-made wobble, like stop motion. */
    private val stopMotion: Boolean = false,
) {
    private val backdrop = Backdrop(lang)
    private val heroP = CharacterPainter(hero, seed)
    private val friendP = CharacterPainter(friend, seed + 5)
    private val heroS = CharacterState()
    private val friendS = CharacterState()

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()
    private val dst = RectF(Backdrop.X0, Backdrop.Y0, Backdrop.X1, Backdrop.Y1)

    private val face = if (lang == Lang.ENGLISH) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) else Typeface.DEFAULT_BOLD
    private val capFill = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = face }
    private val capStroke = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = c(0xFF14101C); typeface = face; style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeWidth = 12f
    }
    private val vignette = RadialGradient(540f, 860f, 1250f, intArrayOf(0x00000000, 0x00000000, 0x66000000), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
    private val captionBand = LinearGradient(0f, 1380f, 0f, FRAME_H.toFloat(), 0x00000000, 0xB0000000.toInt(), Shader.TileMode.CLAMP)

    companion object {
        const val SCREEN_FX = 540f
        const val SCREEN_FY = 820f
        private const val CAP_TOP = 1540f
        private const val CAP_BOTTOM = 1850f
        private const val CAP_WIDTH = 960
    }

    fun release() { backdrop.release(); pictures?.release() }

    /** Slow zoom and pan over the user's picture, alternating direction from sentence to sentence. */
    private fun drawPicture(canvas: Canvas, idx: Int, b: Beat, p: Double, shx: Float, shy: Float) {
        val pic = pictures!!.get(idx)
        val e = ease(p).toFloat()
        val base = when (b.shot) { Shot.CLOSE -> 1.08f; Shot.MEDIUM -> 1.03f; Shot.WIDE -> 1f }
        val z = base * if (idx % 2 == 0) 1f + 0.12f * e else 1.12f - 0.12f * e
        val panX = b.panDir * 45f * (e - 0.5f)
        val panY = -25f * e
        val w = StoryPictures.W * z; val h = StoryPictures.H * z
        val cx = FRAME_W / 2f + panX + shx; val cy = FRAME_H / 2f + panY + shy
        rect.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
        canvas.drawBitmap(pic, null, rect, bmpPaint)
    }

    private fun ease(x: Double) = (1 - cos(x.coerceIn(0.0, 1.0) * PI)) / 2

    private fun heroX(b: Beat) = if (b.extra == Extra.FRIEND || b.extra == Extra.GHOST) 380f else 540f

    /** Draws beat [idx] at time [t] (seconds on the voice timeline). [previous] is the last frame of the shot before. */
    fun render(canvas: Canvas, idx: Int, t: Double, mouth: Float, previous: Bitmap?) {
        val b = beats[idx]
        val sc = b.scene
        val local = t - sc.pageStart
        val end = if (idx + 1 < beats.size) beats[idx + 1].scene.pageStart else endTime
        val p = (local / max(0.5, end - sc.pageStart)).coerceIn(0.0, 1.0)
        val clock = t + VideoExporter.VOICE_DELAY_SEC
        val indoor = Backdrop.isIndoor(b.setting)
        val mood = Mood(b.time, b.weather, indoor)

        // ---- camera ----
        val hx = heroX(b)
        var (zoom, fx, fy) = when (b.shot) {
            Shot.WIDE -> Triple(1.0f, 540f, 820f)
            Shot.MEDIUM -> Triple(1.45f, hx, 1010f)
            Shot.CLOSE -> Triple(2.2f, hx, 930f)
        }
        zoom *= (1 + 0.07 * ease(p)).toFloat()
        val moving = b.action == Action.WALK || b.action == Action.RUN || b.action == Action.FLY
        fx += (b.panDir * 26 * p).toFloat()
        var shx = 0f; var shy = 0f
        if (b.sudden && local in 0.05..0.9) {
            val a = 20 * exp(-(local - 0.05) * 5)
            shx = (sin(local * 71) * a).toFloat(); shy = (cos(local * 53) * a).toFloat()
        }
        if (b.emotion == Emotion.SCARED) { shx += (sin(clock * 37) * 2.5).toFloat() }

        if (pictures != null) {
            var pp = p; var jx = shx; var jy = shy
            if (stopMotion) {
                val step = kotlin.math.floor(local * 8)
                pp = (step / 8 / max(0.5, end - sc.pageStart)).coerceIn(0.0, 1.0)
                val r = Random(step.toLong() * 31 + idx)
                jx += r.nextFloat() * 6f - 3f; jy += r.nextFloat() * 6f - 3f
            }
            drawPicture(canvas, idx, b, pp, jx, jy)
            if (!indoor) weather(canvas, b.weather, clock)
            ambientFront(canvas, b, clock, indoor)
            emotionFx(canvas, b, local, clock, 1f, 540f, 540f, 980f)
            fill.shader = vignette; canvas.drawRect(0f, 0f, FRAME_W.toFloat(), FRAME_H.toFloat(), fill); fill.shader = null
            captions(canvas, b, t - sc.voiceStart)
            if (previous != null) transition(canvas, b, if (idx > 0) beats[idx - 1] else null, local, previous)
            return
        }

        // ---- background (moves less than the characters, for depth) ----
        val bg = backdrop.get(b.setting, b.time, b.weather)
        val bgZoom = 1 + (zoom - 1) * 0.5f
        val drift = if (moving) (b.panDir * 70 * p).toFloat() else 0f
        val bfx = 540f + (fx - 540f) * 0.55f + drift
        val bfy = 820f + (fy - 820f) * 0.5f
        canvas.save()
        canvas.translate(SCREEN_FX + shx, SCREEN_FY + shy)
        canvas.scale(bgZoom, bgZoom)
        canvas.translate(-bfx, -bfy)
        canvas.drawBitmap(bg, null, dst, bmpPaint)
        canvas.restore()

        // ---- the world: characters and things around them ----
        canvas.save()
        canvas.translate(SCREEN_FX + shx, SCREEN_FY + shy)
        canvas.scale(zoom, zoom)
        canvas.translate(-fx, -fy)
        ambientBehind(canvas, b, clock, indoor)
        heroP.tint = { mood.character(it) }
        friendP.tint = heroP.tint
        when (b.extra) {
            Extra.GHOST -> ghost(canvas, 800f, 1030f, local, clock)
            Extra.FRIEND -> {
                friendS.t = local; friendS.clock = clock + 1.7
                friendS.emotion = if (b.emotion == Emotion.SAD || b.emotion == Emotion.SCARED) b.emotion else Emotion.HAPPY
                friendS.action = if (local < 1.3) Action.WAVE else Action.IDLE
                friendS.mouth = 0f; friendS.turn = -0.6f; friendS.shadow = b.setting != Setting.SKY
                canvas.save(); canvas.translate(790f, Backdrop.GROUND); canvas.scale(0.9f, 0.9f)
                friendP.draw(canvas, friendS)
                canvas.restore()
            }
            else -> {}
        }
        heroS.t = local; heroS.clock = clock
        heroS.emotion = b.emotion; heroS.action = b.action
        heroS.mouth = mouth
        heroS.turn = when (b.extra) { Extra.FRIEND, Extra.GHOST -> 0.45f; Extra.BIRD -> 0.3f; else -> 0f }
        heroS.vibrate = b.vibrate
        heroS.shadow = b.setting != Setting.SKY
        canvas.save(); canvas.translate(hx, Backdrop.GROUND)
        heroP.draw(canvas, heroS)
        canvas.restore()
        if (b.extra == Extra.BIRD) bird(canvas, hx + 250f + (sin(clock * 1.3) * 40).toFloat(), 760f + (cos(clock * 1.7) * 30).toFloat(), clock, mood)
        canvas.restore()

        // ---- screen effects ----
        if (!indoor) weather(canvas, b.weather, clock)
        ambientFront(canvas, b, clock, indoor)
        emotionFx(canvas, b, local, clock, zoom, hx, fx, fy)
        if (b.prop != null && b.action != Action.PHONE) prop(canvas, b, b.prop, local, clock, zoom, hx, fx, fy)
        fill.shader = vignette; canvas.drawRect(0f, 0f, FRAME_W.toFloat(), FRAME_H.toFloat(), fill); fill.shader = null
        captions(canvas, b, t - sc.voiceStart)

        // ---- cut from the previous shot ----
        if (previous != null) transition(canvas, b, if (idx > 0) beats[idx - 1] else null, local, previous)
    }

    // ---------------- transitions ----------------

    private fun transition(canvas: Canvas, b: Beat, before: Beat?, local: Double, previous: Bitmap) {
        val bigChange = before == null || before.setting != b.setting || before.time != b.time
        when {
            b.sudden -> {
                if (local < 0.35) {
                    fill.color = Colors.alpha(Color.WHITE, ((1 - local / 0.35) * 255).toInt())
                    canvas.drawRect(0f, 0f, FRAME_W.toFloat(), FRAME_H.toFloat(), fill)
                }
            }
            bigChange -> {
                val dur = 0.5
                if (local < dur) {
                    // diagonal anime wipe with a bright edge
                    val q = ease(local / dur).toFloat()
                    val skew = 500f
                    val edge = -skew + q * (FRAME_W + skew * 2)
                    path.reset()
                    path.moveTo(edge, 0f); path.lineTo(FRAME_W + 10f, 0f); path.lineTo(FRAME_W + 10f, FRAME_H.toFloat())
                    path.lineTo(edge - skew, FRAME_H.toFloat()); path.close()
                    canvas.save(); canvas.clipPath(path)
                    canvas.drawBitmap(previous, 0f, 0f, null)
                    canvas.restore()
                    line.color = Color.WHITE; line.strokeWidth = 26f
                    canvas.drawLine(edge, 0f, edge - skew, FRAME_H.toFloat(), line)
                    line.color = Colors.alpha(Color.WHITE, 110); line.strokeWidth = 60f
                    canvas.drawLine(edge + 40f, 0f, edge - skew + 40f, FRAME_H.toFloat(), line)
                }
            }
            else -> {
                val dur = 0.22
                if (local < dur) {
                    bmpPaint.alpha = ((1 - local / dur) * 255).toInt()
                    canvas.drawBitmap(previous, 0f, 0f, bmpPaint)
                    bmpPaint.alpha = 255
                }
            }
        }
    }

    // ---------------- weather and particles ----------------

    private fun weather(canvas: Canvas, w: Weather, clock: Double) {
        when (w) {
            Weather.RAIN -> {
                fill.color = 0x22101830; canvas.drawRect(0f, 0f, FRAME_W.toFloat(), FRAME_H.toFloat(), fill)
                val r = Random(77)
                line.strokeWidth = 3f
                for (i in 0 until 150) {
                    val x0 = r.nextFloat() * (FRAME_W + 300); val y0 = r.nextFloat() * (FRAME_H + 200)
                    val sp = 1900f + r.nextFloat() * 700f
                    val y = ((y0 + clock * sp) % (FRAME_H + 200)).toFloat() - 100f
                    val x = ((x0 - clock * sp * 0.18) % (FRAME_W + 300)).toFloat().let { if (it < 0) it + FRAME_W + 300 else it } - 150f
                    line.color = Colors.alpha(c(0xFFDCE8F5), 90 + r.nextInt(90))
                    canvas.drawLine(x, y, x - 11f, y + 56f, line)
                }
                // splashes on the ground
                fill.color = 0x66DCE8F5
                val frame = (clock * 12).toInt()
                val rs = Random(frame)
                repeat(14) {
                    val x = rs.nextFloat() * FRAME_W; val y = 1350f + rs.nextFloat() * 520f
                    rect.set(x - 14f, y - 4f, x + 14f, y + 4f); canvas.drawOval(rect, fill)
                }
            }
            Weather.FOG -> {
                for (k in 0 until 4) {
                    val y = 700f + k * 300f
                    val x = (((clock * (20 + k * 9) + k * 300) % 1600) - 300).toFloat()
                    fill.shader = RadialGradient(x, y, 700f, 0x88E8EEF4.toInt(), 0x00E8EEF4, Shader.TileMode.CLAMP)
                    rect.set(x - 900f, y - 300f, x + 900f, y + 300f); canvas.drawOval(rect, fill)
                    val x2 = x + 900f
                    fill.shader = RadialGradient(x2, y + 120f, 600f, 0x77E8EEF4, 0x00E8EEF4, Shader.TileMode.CLAMP)
                    rect.set(x2 - 800f, y - 160f, x2 + 800f, y + 400f); canvas.drawOval(rect, fill)
                }
                fill.shader = null
            }
            Weather.CLEAR -> {}
        }
    }

    private fun ambientBehind(canvas: Canvas, b: Beat, clock: Double, indoor: Boolean) {
        if (indoor || b.weather == Weather.RAIN) return
        if (b.time == TimeOfDay.NIGHT && b.setting != Setting.FOREST) {
            // twinkling stars
            val r = Random(31)
            for (i in 0 until 14) {
                val x = r.nextFloat() * 1080f; val y = 40f + r.nextFloat() * 700f
                val a = (0.5 + 0.5 * sin(clock * (1.5 + r.nextFloat() * 2) + i)).toFloat()
                fill.color = Colors.alpha(Color.WHITE, (a * 230).toInt())
                sparkle(canvas, x, y, 8f + 10f * a)
            }
        }
        if (b.time != TimeOfDay.DAY && (b.setting == Setting.FOREST || b.setting == Setting.MEADOW)) {
            val r = Random(41)
            for (i in 0 until 26) {
                val x = r.nextFloat() * 1080f + (sin(clock * 0.7 + i) * 40).toFloat()
                val y = 900f + r.nextFloat() * 700f + (cos(clock * 0.9 + i * 2) * 30).toFloat()
                val a = (0.5 + 0.5 * sin(clock * 3 + i * 1.7)).toFloat()
                fill.shader = RadialGradient(x, y, 26f, Colors.alpha(c(0xFFE8FF8A), (a * 230).toInt()), 0x00E8FF8A, Shader.TileMode.CLAMP)
                canvas.drawCircle(x, y, 26f, fill)
            }
            fill.shader = null
        }
    }

    private fun ambientFront(canvas: Canvas, b: Beat, clock: Double, indoor: Boolean) {
        val r = Random(51)
        when {
            b.action == Action.FLY -> {
                // wind streaks
                line.strokeWidth = 5f
                for (i in 0 until 12) {
                    val y = r.nextFloat() * FRAME_H
                    val sp = 900f + r.nextFloat() * 600f
                    val x = (((r.nextFloat() * 2000 + clock * sp) % 2000) - 400).toFloat()
                    line.color = Colors.alpha(Color.WHITE, 120)
                    canvas.drawLine(FRAME_W - x, y, FRAME_W - x + 160f, y, line)
                }
            }
            indoor -> {
                // dust in the light
                for (i in 0 until 22) {
                    val x = r.nextFloat() * FRAME_W + (sin(clock * 0.3 + i) * 30).toFloat()
                    val y = ((r.nextFloat() * FRAME_H - clock * 12) % FRAME_H).toFloat().let { if (it < 0) it + FRAME_H else it }
                    fill.color = Colors.alpha(Color.WHITE, 70 + (60 * sin(clock + i)).toInt())
                    canvas.drawCircle(x, y, 3f + r.nextFloat() * 3f, fill)
                }
            }
            b.weather == Weather.CLEAR && b.time != TimeOfDay.NIGHT &&
                (b.setting == Setting.MEADOW || b.setting == Setting.MOUNTAIN || b.setting == Setting.FOREST || b.setting == Setting.CITY) -> {
                // drifting petals (leaves in the forest)
                val petal = if (b.setting == Setting.FOREST) c(0xFF9CCC65) else c(0xFFFFB7CE)
                for (i in 0 until 20) {
                    val sp = 70f + r.nextFloat() * 80f
                    val x0 = r.nextFloat() * (FRAME_W + 400)
                    val y0 = r.nextFloat() * (FRAME_H + 200)
                    val y = ((y0 + clock * sp) % (FRAME_H + 200)).toFloat() - 100f
                    val x = ((x0 - clock * sp * 0.6 + sin(clock + i) * 40) % (FRAME_W + 400)).toFloat().let { if (it < 0) it + FRAME_W + 400 else it } - 200f
                    canvas.save(); canvas.translate(x, y); canvas.rotate((clock * 90 + i * 40).toFloat())
                    canvas.scale(1f, (0.5 + 0.5 * sin(clock * 2 + i)).toFloat().coerceAtLeast(0.2f))
                    fill.color = petal
                    rect.set(-12f, -7f, 12f, 7f); canvas.drawOval(rect, fill)
                    canvas.restore()
                }
            }
        }
    }

    private fun sparkle(canvas: Canvas, x: Float, y: Float, r: Float) {
        path.reset()
        path.moveTo(x, y - r); path.quadTo(x, y, x + r, y); path.quadTo(x, y, x, y + r)
        path.quadTo(x, y, x - r, y); path.quadTo(x, y, x, y - r); path.close()
        canvas.drawPath(path, fill)
    }

    // ---------------- side characters ----------------

    private fun ghost(canvas: Canvas, x0: Float, y0: Float, local: Double, clock: Double) {
        val enter = min(1.0, local / 0.7).toFloat()
        val x = x0 + (1 - enter) * 260f
        val y = y0 + (sin(clock * 2) * 26).toFloat()
        canvas.save()
        canvas.translate(x, y)
        fill.shader = RadialGradient(0f, 0f, 330f, 0x557FB8FF, 0x007FB8FF, Shader.TileMode.CLAMP)
        canvas.drawCircle(0f, 0f, 330f, fill); fill.shader = null
        path.reset()
        path.moveTo(-130f, 40f)
        path.cubicTo(-140f, -230f, 140f, -230f, 130f, 40f)
        path.lineTo(140f, 190f)
        var px = 140f; var up = true
        while (px > -140f) { val nx = px - 46f; path.quadTo(px - 23f, if (up) 240f else 160f, nx, 200f); px = nx; up = !up }
        path.close()
        val a = (200 * enter).toInt()
        line.color = Colors.alpha(c(0xFF6A7FA8), a); line.strokeWidth = 10f
        canvas.drawPath(path, line)
        fill.color = Colors.alpha(c(0xFFF4F8FF), a)
        canvas.drawPath(path, fill)
        fill.color = Colors.alpha(c(0xFF202638), a)
        rect.set(-62f, -60f, -22f, 0f); canvas.drawOval(rect, fill)
        rect.set(22f, -60f, 62f, 0f); canvas.drawOval(rect, fill)
        rect.set(-22f, 30f, 22f, 70f + (sin(clock * 4) * 10).toFloat()); canvas.drawOval(rect, fill)
        fill.color = Colors.alpha(Color.WHITE, a)
        canvas.drawCircle(-36f, -40f, 7f, fill); canvas.drawCircle(48f, -40f, 7f, fill)
        canvas.restore()
    }

    private fun bird(canvas: Canvas, x: Float, y: Float, clock: Double, mood: Mood) {
        canvas.save()
        canvas.translate(x, y)
        val flap = sin(clock * 14).toFloat()
        val body = mood.character(c(0xFF64B5F6)); val belly = mood.character(c(0xFFFFF3C4))
        line.color = mood.character(CharacterPainter.OUTLINE); line.strokeWidth = 5f
        // wing behind
        path.reset(); path.moveTo(-10f, -10f); path.quadTo(-70f, -60f - 50f * flap, -90f, -20f - 40f * flap); path.quadTo(-50f, 10f, -10f, 10f); path.close()
        fill.color = Colors.darker(body, 0.15f); canvas.drawPath(path, fill); canvas.drawPath(path, line)
        rect.set(-50f, -46f, 50f, 46f)
        fill.color = body; canvas.drawOval(rect, fill); canvas.drawOval(rect, line)
        rect.set(-26f, -6f, 34f, 40f); fill.color = belly; canvas.drawOval(rect, fill)
        // beak and eye
        path.reset(); path.moveTo(46f, -10f); path.lineTo(76f, 0f); path.lineTo(46f, 10f); path.close()
        fill.color = mood.character(c(0xFFFFB74D)); canvas.drawPath(path, fill); canvas.drawPath(path, line)
        fill.color = mood.character(c(0xFF2B2B33)); canvas.drawCircle(20f, -12f, 9f, fill)
        fill.color = Color.WHITE; canvas.drawCircle(23f, -15f, 3f, fill)
        fill.color = Colors.alpha(c(0xFFFF7E8E), 120); canvas.drawCircle(28f, 8f, 8f, fill)
        // wing in front
        path.reset(); path.moveTo(-4f, 0f); path.quadTo(-40f, -50f - 60f * flap, -70f, -10f - 50f * flap); path.quadTo(-30f, 20f, -4f, 14f); path.close()
        fill.color = body; canvas.drawPath(path, fill); canvas.drawPath(path, line)
        canvas.restore()
    }

    // ---------------- manga effects ----------------

    private fun worldToScreen(wx: Float, wy: Float, zoom: Float, fx: Float, fy: Float) =
        floatArrayOf(SCREEN_FX + (wx - fx) * zoom, SCREEN_FY + (wy - fy) * zoom)

    private fun emotionFx(canvas: Canvas, b: Beat, local: Double, clock: Double, zoom: Float, hx: Float, fx: Float, fy: Float) {
        val head = worldToScreen(hx, Backdrop.GROUND - 560f, zoom, fx, fy)
        if (b.sudden || b.emotion == Emotion.SURPRISED) {
            if (local < 1.2) focusLines(canvas, head[0], head[1], (clock * 12).toInt(), if (local > 0.9) ((1.2 - local) / 0.3).toFloat() else 1f)
        }
        when (b.emotion) {
            Emotion.SCARED -> {
                fill.shader = RadialGradient(head[0], head[1], 1300f, intArrayOf(0x00000000, 0x00000000, 0x993A1060.toInt()), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, FRAME_W.toFloat(), FRAME_H.toFloat(), fill); fill.shader = null
            }
            Emotion.SAD -> {
                fill.color = 0x2A1E3C78; canvas.drawRect(0f, 0f, FRAME_W.toFloat(), FRAME_H.toFloat(), fill)
            }
            Emotion.HAPPY -> {
                val r = Random(61)
                for (i in 0 until 9) {
                    val a = r.nextDouble() * 2 * PI
                    val d = (260 + r.nextFloat() * 180) * zoom.coerceAtMost(1.6f)
                    val x = head[0] + (cos(a) * d).toFloat(); val y = head[1] + (sin(a) * d * 0.9).toFloat()
                    val tw = (0.5 + 0.5 * sin(clock * 5 + i * 1.3)).toFloat()
                    fill.color = Colors.alpha(c(0xFFFFF59D), (tw * 255).toInt())
                    sparkle(canvas, x, y, 14f + 18f * tw)
                }
            }
            Emotion.LOVE -> {
                val r = Random(71)
                for (i in 0 until 10) {
                    val x0 = r.nextFloat() * FRAME_W
                    val y = (FRAME_H - ((clock * (90 + i * 9) + r.nextFloat() * FRAME_H) % FRAME_H)).toFloat()
                    val x = x0 + (sin(clock * 2 + i) * 30).toFloat()
                    heart(canvas, x, y, 26f + (i % 3) * 10f, Colors.alpha(c(0xFFFF6F91), 200))
                }
            }
            Emotion.ANGRY -> {
                val a = (0.5 + 0.5 * sin(clock * 6)).toFloat()
                fill.shader = RadialGradient(540f, 860f, 1200f, intArrayOf(0x00000000, Colors.alpha(c(0xFFFF2040), (60 + 60 * a).toInt())), null, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, FRAME_W.toFloat(), FRAME_H.toFloat(), fill); fill.shader = null
            }
            else -> {}
        }
        if (b.action == Action.RUN) {
            val r = Random((clock * 12).toInt())
            line.strokeWidth = 4f
            for (i in 0 until 26) {
                val y = r.nextFloat() * FRAME_H
                val x = r.nextFloat() * FRAME_W
                line.color = Colors.alpha(Color.WHITE, 150)
                canvas.drawLine(x, y, x + 120f + r.nextFloat() * 200f, y, line)
            }
        }
    }

    private fun focusLines(canvas: Canvas, cx: Float, cy: Float, seed: Int, alpha: Float) {
        val r = Random(seed)
        fill.color = Colors.alpha(c(0xFF14101C), (220 * alpha).toInt())
        val n = 90
        for (i in 0 until n) {
            val a = (i + r.nextFloat() * 0.6) * 2 * PI / n
            val w = 0.006 + r.nextDouble() * 0.012
            val r1 = 420f + r.nextFloat() * 260f
            val r2 = 2300f
            path.reset()
            path.moveTo(cx + (cos(a) * r1).toFloat(), cy + (sin(a) * r1).toFloat())
            path.lineTo(cx + (cos(a - w) * r2).toFloat(), cy + (sin(a - w) * r2).toFloat())
            path.lineTo(cx + (cos(a + w) * r2).toFloat(), cy + (sin(a + w) * r2).toFloat())
            path.close()
            canvas.drawPath(path, fill)
        }
    }

    private fun heart(canvas: Canvas, x: Float, y: Float, r: Float, color: Int) {
        path.reset()
        path.moveTo(x, y + r)
        path.cubicTo(x - r * 1.6f, y - r * 0.2f, x - r * 0.8f, y - r * 1.3f, x, y - r * 0.45f)
        path.cubicTo(x + r * 0.8f, y - r * 1.3f, x + r * 1.6f, y - r * 0.2f, x, y + r)
        path.close()
        fill.color = color
        canvas.drawPath(path, fill)
    }

    // ---------------- the thing the sentence talks about ----------------

    private fun prop(canvas: Canvas, b: Beat, d: Doodle, local: Double, clock: Double, zoom: Float, hx: Float, fx: Float, fy: Float) {
        val appear = (local - 0.3) / 0.4
        if (appear <= 0) return
        val k = appear.coerceAtMost(1.0)
        // ease-out-back pop
        val s = (1 + 2.2 * (k - 1) * (k - 1) * (k - 1) + 1.2 * (k - 1) * (k - 1)).toFloat()
        val thinking = b.emotion == Emotion.THINKING || b.action == Action.THINK || b.action == Action.SLEEP
        val left = b.extra == Extra.FRIEND || b.extra == Extra.GHOST
        val cx = if (left) 270f else 800f
        val cy = 400f + (sin(clock * 1.6) * 12).toFloat()
        val r = 165f
        if (thinking) {
            // thought bubbles leading to the head
            val head = worldToScreen(hx + 120f, Backdrop.GROUND - 700f, zoom, fx, fy)
            fill.color = Color.WHITE; line.color = CharacterPainter.OUTLINE; line.strokeWidth = 6f
            for (i in 1..3) {
                val q = i / 4f
                val x = cx + (head[0] - cx) * q; val y = cy + r + (head[1] - cy - r) * q
                val rr = 26f - i * 5f
                canvas.drawCircle(x, y, rr * s, fill); canvas.drawCircle(x, y, rr * s, line)
            }
        }
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(s, s)
        // soft shadow, white disc, coloured ring
        fill.color = 0x40000000; canvas.drawCircle(8f, 14f, r, fill)
        fill.color = Color.WHITE
        if (thinking) {
            path.reset()
            for (i in 0 until 10) {
                val a = i * 2 * PI / 10
                canvas.drawCircle((cos(a) * r * 0.86).toFloat(), (sin(a) * r * 0.86).toFloat(), r * 0.3f, fill)
            }
        }
        canvas.drawCircle(0f, 0f, r, fill)
        line.color = sc(b).accent; line.strokeWidth = 12f
        if (!thinking) canvas.drawCircle(0f, 0f, r - 6f, line)
        // little shine rays when it appears
        if (local < 1.6 && !thinking) {
            line.color = Colors.alpha(c(0xFFFFE066), 220); line.strokeWidth = 8f
            for (i in 0 until 12) {
                val a = i * PI / 6 + clock * 0.5
                val r1 = r + 20f; val r2 = r + 50f + (sin(clock * 6 + i) * 10).toFloat()
                canvas.drawLine((cos(a) * r1).toFloat(), (sin(a) * r1).toFloat(), (cos(a) * r2).toFloat(), (sin(a) * r2).toFloat(), line)
            }
        }
        val size = 240f
        canvas.rotate((sin(clock * 2) * 5).toFloat())
        drawDoodle(canvas, d, size)
        canvas.restore()
    }

    private fun sc(b: Beat) = b.scene

    private fun drawDoodle(canvas: Canvas, d: Doodle, size: Float) {
        canvas.save()
        canvas.translate(-size / 2, -size / 2)
        for (s in d.strokes) {
            val f = s.fill ?: continue
            strokePath(s, size)
            fill.color = f
            canvas.drawPath(path, fill)
        }
        line.color = c(0xFF1F1D2B)
        for (s in d.strokes) {
            strokePath(s, size)
            line.strokeWidth = 7f * s.width
            canvas.drawPath(path, line)
        }
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c(0xFF1F1D2B); textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
        for (l in d.labels) {
            tp.textSize = l.size * size
            val fm = tp.fontMetrics
            canvas.drawText(l.text, l.x * size, l.y * size - (fm.ascent + fm.descent) / 2, tp)
        }
        canvas.restore()
    }

    private fun strokePath(s: com.flipbookstudio.app.Stroke, size: Float) {
        path.reset()
        val n = s.pts.size / 2
        if (n == 0) return
        path.moveTo(s.pts[0] * size, s.pts[1] * size)
        for (i in 1 until n - 1) {
            val x = s.pts[i * 2] * size; val y = s.pts[i * 2 + 1] * size
            val nx = s.pts[(i + 1) * 2] * size; val ny = s.pts[(i + 1) * 2 + 1] * size
            path.quadTo(x, y, (x + nx) / 2, (y + ny) / 2)
        }
        if (n > 1) path.lineTo(s.pts[(n - 1) * 2] * size, s.pts[(n - 1) * 2 + 1] * size)
        if (s.closed) path.close()
    }

    // ---------------- subtitles ----------------

    private fun captions(canvas: Canvas, b: Beat, local: Double) {
        val sc = b.scene
        if (sc.words.isEmpty()) return
        fill.shader = captionBand
        canvas.drawRect(0f, 1380f, FRAME_W.toFloat(), FRAME_H.toFloat(), fill)
        fill.shader = null
        val text = sc.words.joinToString(" ")
        val spoken = sc.wordStarts.indexOfLast { it <= local }
        val span = SpannableString(text)
        var pos = 0
        for ((i, w) in sc.words.withIndex()) {
            val end = pos + w.length
            val col = when {
                i == spoken && local < sc.voiceDuration + 0.2 -> c(0xFFFFE14D)
                i > spoken -> c(0xFFD8D8E0)
                else -> Color.WHITE
            }
            span.setSpan(ForegroundColorSpan(col), pos, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            pos = end + 1
        }
        var size = 68f
        var fillLayout: StaticLayout
        while (true) {
            capFill.textSize = size; capStroke.textSize = size; capStroke.strokeWidth = size * 0.17f
            fillLayout = StaticLayout.Builder.obtain(span, 0, span.length, capFill, CAP_WIDTH)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setLineSpacing(6f, 1f).build()
            if (fillLayout.height <= CAP_BOTTOM - CAP_TOP || size <= 38f) break
            size -= 4f
        }
        val strokeLayout = StaticLayout.Builder.obtain(text, 0, text.length, capStroke, CAP_WIDTH)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).setLineSpacing(6f, 1f).build()
        canvas.save()
        val top = CAP_TOP + ((CAP_BOTTOM - CAP_TOP) - fillLayout.height) / 2f
        canvas.translate((FRAME_W - CAP_WIDTH) / 2f, top)
        strokeLayout.draw(canvas)
        fillLayout.draw(canvas)
        canvas.restore()
    }
}

/**
 * Draws the anime frames one by one, on demand, so they go straight into the video encoder.
 * [render] must be called with non-decreasing indexes.
 */
class AnimePages(
    lang: Lang, private val beats: List<Beat>, speech: Speech, private val fps: Int,
    /** Same seed and gender = same characters, e.g. for the English and Hindi video of one story. */
    seed: Int, female: Boolean,
    pictures: StoryPictures? = null,
    stopMotion: Boolean = false,
) {
    val count = max(1, ceil((VideoExporter.VOICE_DELAY_SEC + speech.durationSec + VideoExporter.VOICE_TAIL_SEC) * fps).toInt())
    private val lips = LipSync(speech)
    private val renderer: AnimeRenderer
    private val page = Bitmap.createBitmap(FRAME_W, FRAME_H, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(page)
    private var previous: Bitmap? = null
    private var current = -1
    private var last = -1

    init {
        val hero = Look.hero(seed, female)
        renderer = AnimeRenderer(lang, beats, hero, Look.friend(hero, seed), seed, speech.durationSec + VideoExporter.VOICE_TAIL_SEC, pictures, stopMotion)
    }

    fun render(f: Int): Bitmap {
        require(f >= last) { "Frames must be drawn in order" }
        if (f == last) return page
        val t = f.toDouble() / fps - VideoExporter.VOICE_DELAY_SEC
        val idx = beats.indexOfLast { it.scene.pageStart <= t }.coerceAtLeast(0)
        if (idx != current) {
            if (current >= 0) { previous?.recycle(); previous = page.copy(Bitmap.Config.ARGB_8888, false) }
            current = idx
        }
        renderer.render(canvas, idx, t, lips.at(t), previous)
        last = f
        return page
    }

    fun release() {
        renderer.release()
        previous?.recycle(); previous = null
        page.recycle()
    }
}
