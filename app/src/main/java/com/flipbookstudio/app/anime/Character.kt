package com.flipbookstudio.app.anime

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Shader
import com.flipbookstudio.app.anime.Colors.c
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class HairStyle { LONG, TWIN_TAILS, BOB, SPIKY, MESSY }

/** The design of one character: kept the same for the whole story. */
class Look(
    val female: Boolean,
    val hairStyle: HairStyle,
    val hair: Int, val hairShade: Int, val hairShine: Int,
    val eye: Int, val eyeDark: Int,
    val top: Int, val topShade: Int, val accent: Int,
    val bottom: Int, val shoes: Int,
    val skin: Int = c(0xFFFFE7DA), val skinShade: Int = c(0xFFF3C2AE),
    /** The same character in words, for AI pictures. */
    val description: String = "",
) {
    companion object {
        private val hairs = listOf(
            longArrayOf(0xFF3B4170, 0xFF262A4E, 0xFF7C86C8), // navy
            longArrayOf(0xFF7A4A2E, 0xFF55311E, 0xFFC08A62), // chestnut
            longArrayOf(0xFFF28FB2, 0xFFC9638A, 0xFFFFD0E0), // pink
            longArrayOf(0xFF2E2D38, 0xFF18171F, 0xFF6A6A84), // black
            longArrayOf(0xFFF2A444, 0xFFC8782A, 0xFFFFDC96), // orange
            longArrayOf(0xFF9C86D8, 0xFF7259B0, 0xFFD8CCF8), // lavender
            longArrayOf(0xFF5DA6DA, 0xFF3C7AB0, 0xFFB0DCF8), // sky blue
        )
        private val eyes = listOf(
            0xFF3E8FE0 to 0xFF183A78, 0xFF45B07A to 0xFF1A5A38, 0xFFC0703A to 0xFF5A2A12,
            0xFFE0506E to 0xFF6E1A2E, 0xFF8C64DC to 0xFF3A2276, 0xFFE8A62E to 0xFF7A4A0E,
        )
        // top, shade, accent, bottom, shoes
        private val outfits = listOf(
            longArrayOf(0xFFFFFFFF, 0xFFD9DEF0, 0xFF2F4FA0, 0xFF2F4FA0, 0xFF6B3E2E), // sailor uniform
            longArrayOf(0xFFFF8A65, 0xFFE0674A, 0xFFFFF3C4, 0xFF3D4A6B, 0xFFF4F4F4), // orange hoodie
            longArrayOf(0xFF7EC8E3, 0xFF5BA6C4, 0xFFFFFFFF, 0xFF2D3550, 0xFFE84A5F), // sky hoodie
            longArrayOf(0xFFFFD54F, 0xFFE6B530, 0xFFE84A5F, 0xFF4A3B6B, 0xFFFFFFFF), // yellow
            longArrayOf(0xFF8BD17C, 0xFF68AE5A, 0xFFFFFFFF, 0xFF6B4A3A, 0xFFF06292), // green
            longArrayOf(0xFFF48FB1, 0xFFD46E92, 0xFFFFFFFF, 0xFF5A4E8C, 0xFFFFFFFF), // pink
        )

        private val hairNames = listOf("dark navy blue", "chestnut brown", "pink", "black", "orange", "lavender purple", "sky blue")
        private val eyeNames = listOf("blue", "green", "amber brown", "red", "violet", "golden")
        private val outfitNames = listOf(
            "a white sailor school uniform with a navy collar and red ribbon",
            "an orange hoodie", "a light blue hoodie", "a yellow hoodie", "a green hoodie", "a pink hoodie",
        )

        private fun build(female: Boolean, style: HairStyle, h: Int, e: Int, o: Int): Look {
            val hairWords = when (style) {
                HairStyle.LONG -> "long straight"; HairStyle.TWIN_TAILS -> "twin-tail"; HairStyle.BOB -> "short bob"
                HairStyle.SPIKY -> "short spiky"; HairStyle.MESSY -> "messy short"
            }
            val who = if (female) "a young girl" else "a young boy"
            val bottom = if (female) "a long skirt, modest clothes" else "long pants"
            val desc = "$who with $hairWords ${hairNames[h]} hair and ${eyeNames[e]} eyes, wearing ${outfitNames[o]} and $bottom"
            return Look(
                female, style,
                c(hairs[h][0]), c(hairs[h][1]), c(hairs[h][2]),
                c(eyes[e].first), c(eyes[e].second),
                c(outfits[o][0]), c(outfits[o][1]), c(outfits[o][2]), c(outfits[o][3]), c(outfits[o][4]),
                description = desc,
            )
        }

        /** The hero of a story: [seed] keeps the same look for the same story. */
        fun hero(seed: Int, female: Boolean): Look {
            val r = Random(seed)
            val style = if (female) listOf(HairStyle.LONG, HairStyle.TWIN_TAILS, HairStyle.BOB)[r.nextInt(3)]
            else listOf(HairStyle.SPIKY, HairStyle.MESSY)[r.nextInt(2)]
            return build(female, style, r.nextInt(hairs.size), r.nextInt(eyes.size), r.nextInt(outfits.size))
        }

        /** A side character that looks clearly different from [hero]. */
        fun friend(hero: Look, seed: Int): Look {
            val r = Random(seed * 31 + 7)
            val female = !hero.female
            val style = if (female) HairStyle.TWIN_TAILS else HairStyle.MESSY
            var h = r.nextInt(hairs.size)
            if (c(hairs[h][0]) == hero.hair) h = (h + 3) % hairs.size
            var o = r.nextInt(outfits.size)
            if (c(outfits[o][0]) == hero.top) o = (o + 2) % outfits.size
            return build(female, style, h, r.nextInt(eyes.size), o)
        }
    }
}

/** What a character is doing at one moment. */
class CharacterState {
    /** Seconds since this sentence's shot started. */
    var t = 0.0
    /** Seconds since the video started (for blinking and idle motion). */
    var clock = 0.0
    var emotion = Emotion.NEUTRAL
    var action = Action.IDLE
    /** How open the mouth is, 0..1, from the voice. */
    var mouth = 0f
    /** Extra head turn, -1 (to the left of the screen) .. 1. */
    var turn = 0f
    var vibrate = false
    var shadow = true
}

/**
 * Draws a chibi anime character, about 740 px tall, standing with its feet at (0, 0).
 * Cel-shaded with outlines, big eyes with highlights, blinking, lip-sync, expressions and poses.
 */
class CharacterPainter(private val look: Look, seed: Int) {
    var tint: (Int) -> Int = { it }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    private val path = Path()
    private val p2 = Path()
    private val rect = RectF()

    private val blinks: DoubleArray = run {
        val r = Random(seed)
        val out = ArrayList<Double>()
        var t = 0.8 + r.nextDouble() * 1.5
        while (t < 1200) { out += t; t += 2.2 + r.nextDouble() * 3.2 }
        out.toDoubleArray()
    }

    companion object {
        val OUTLINE = c(0xFF3A2630)
        const val OW = 5.5f
        const val HEIGHT = 760f
        private const val HEAD_Y = -560f
        private const val SHOULDER_Y = -372f
        private const val SHOULDER_X = 86f
        private const val HIP_Y = -205f
        private const val UPPER = 92f
        private const val FORE = 84f
    }

    private fun col(v: Int) = tint(v)

    private fun fillPath(color: Int, p: Path = path, outline: Boolean = true, ow: Float = OW) {
        val c = cv()
        fill.shader = null
        if (outline) {
            // the outline is drawn first and twice as wide so that only its outer half shows
            line.style = Paint.Style.STROKE; line.color = col(OUTLINE); line.strokeWidth = ow * 2
            c.drawPath(p, line)
        }
        fill.color = col(color)
        c.drawPath(p, fill)
    }

    private var canvasRef: Canvas? = null
    private fun cv(): Canvas = canvasRef!!

    private fun limb(x1: Float, y1: Float, x2: Float, y2: Float, w: Float, color: Int, outline: Boolean = true) {
        val c = cv()
        line.style = Paint.Style.STROKE
        if (outline) {
            line.color = col(OUTLINE); line.strokeWidth = w + OW * 2
            c.drawLine(x1, y1, x2, y2, line)
        }
        line.color = col(color); line.strokeWidth = w
        c.drawLine(x1, y1, x2, y2, line)
    }

    private fun circle(x: Float, y: Float, r: Float, color: Int, outline: Boolean = true) {
        val c = cv()
        if (outline) { fill.color = col(OUTLINE); c.drawCircle(x, y, r + OW, fill) }
        fill.color = col(color); c.drawCircle(x, y, r, fill)
    }

    private fun oval(cx: Float, cy: Float, rx: Float, ry: Float, color: Int, outline: Boolean = true) {
        val c = cv()
        if (outline) { fill.color = col(OUTLINE); rect.set(cx - rx - OW, cy - ry - OW, cx + rx + OW, cy + ry + OW); c.drawOval(rect, fill) }
        fill.color = col(color); rect.set(cx - rx, cy - ry, cx + rx, cy + ry); c.drawOval(rect, fill)
    }

    /** Two-bone arm reaching for (tx, ty); the elbow bends away from the body. Returns the elbow. */
    private fun elbow(sx: Float, sy: Float, tx: Float, ty: Float, side: Int): PointF {
        var dx = tx - sx; var dy = ty - sy
        var d = hypot(dx, dy)
        val maxD = UPPER + FORE - 0.5f
        if (d > maxD) { dx *= maxD / d; dy *= maxD / d; d = maxD }
        d = max(d, abs(UPPER - FORE) + 1f)
        val base = atan2(dy, dx)
        val a = acos(((UPPER * UPPER + d * d - FORE * FORE) / (2 * UPPER * d)).coerceIn(-1f, 1f))
        val e1 = PointF(sx + UPPER * cos(base + a), sy + UPPER * sin(base + a))
        val e2 = PointF(sx + UPPER * cos(base - a), sy + UPPER * sin(base - a))
        return if ((e1.x - e2.x) * side > 0) e1 else e2
    }

    fun draw(canvas: Canvas, s: CharacterState) {
        canvasRef = canvas
        val t = s.t
        val g = s.clock
        val breathe = sin(g * 2 * PI * 0.33).toFloat()

        // ---- pose ----
        var hop = 0f          // whole body up (negative)
        var bob = 0f          // upper body up/down, legs stretch
        var sitDrop = 0f
        var liftR = 0f; var liftL = 0f
        var handR = PointF(112f, -200f + 3 * breathe)
        var handL = PointF(-112f, -200f + 3 * breathe)
        var tilt = 0f
        var turn = s.turn
        var point = false
        var phone = false
        var bench = false
        var closedEyes = false
        val pose = s.action
        when (pose) {
            Action.IDLE -> { tilt = 2f * sin(g * 2 * PI * 0.2).toFloat() }
            Action.WALK -> {
                val ph = t * 2 * PI * 1.7
                bob = -abs(sin(ph)).toFloat() * 14f
                liftR = max(0.0, sin(ph)).toFloat() * 28f; liftL = max(0.0, -sin(ph)).toFloat() * 28f
                handR = PointF(108f, -205f - 30f * max(0.0, -sin(ph)).toFloat())
                handL = PointF(-108f, -205f - 30f * max(0.0, sin(ph)).toFloat())
                tilt = 2.5f * sin(ph).toFloat()
            }
            Action.RUN -> {
                val ph = t * 2 * PI * 2.8
                hop = -abs(sin(ph)).toFloat() * 22f
                liftR = max(0.0, sin(ph)).toFloat() * 55f; liftL = max(0.0, -sin(ph)).toFloat() * 55f
                handR = PointF(64f, -262f - 80f * max(0.0, -sin(ph)).toFloat())
                handL = PointF(-64f, -262f - 80f * max(0.0, sin(ph)).toFloat())
                tilt = 4f * sin(ph).toFloat()
            }
            Action.WAVE -> {
                handR = PointF(185f + 28f * sin(t * 2 * PI * 2.2).toFloat(), -555f)
                tilt = -4f
            }
            Action.PHONE -> {
                phone = true
                handR = PointF(150f, -505f)
                handL = PointF(-80f, -255f)
                tilt = 5f
            }
            Action.POINT -> {
                point = true
                val reach = min(1.0, t / 0.35).toFloat()
                handR = PointF(112f + 150f * reach, -200f - 190f * reach)
                turn += 0.35f * reach
            }
            Action.JUMP -> {
                val ph = (t % 0.9) / 0.9
                val h = sin(ph * PI).toFloat()
                hop = -h * 95f
                liftR = 18f * h; liftL = 18f * h
                handR = PointF(150f, -560f - 60f * h); handL = PointF(-150f, -560f - 60f * h)
            }
            Action.FLY -> {
                hop = -60f - 18f * sin(g * 2 * PI * 0.5).toFloat()
                liftR = 10f + 8f * sin(g * 3).toFloat(); liftL = 22f + 8f * sin(g * 3 + 1).toFloat()
                handR = PointF(235f, -480f + 10f * sin(g * 2.4).toFloat())
                handL = PointF(-235f, -470f - 10f * sin(g * 2.4).toFloat())
                tilt = 3f * sin(g * 1.3).toFloat()
            }
            Action.SIT, Action.SLEEP -> {
                bench = true; sitDrop = 105f
                handR = PointF(55f, -210f + sitDrop); handL = PointF(-55f, -210f + sitDrop)
                if (pose == Action.SLEEP) { tilt = 11f + 2f * breathe; closedEyes = true }
            }
            Action.THINK -> {
                handR = PointF(48f, -432f)
                handL = PointF(-60f, -262f)
                tilt = -6f
            }
            Action.LOOK_AROUND -> {
                turn += (sin(t * 2 * PI * 0.4) * 0.95).toFloat()
            }
        }
        if (s.emotion == Emotion.SCARED) { hop += sin(g * 60).toFloat() * 2.5f }
        val talk = s.mouth

        canvas.save()
        canvas.translate(0f, hop)

        // ground shadow (stays on the ground)
        if (s.shadow) {
            fill.color = c(0x40000000); fill.shader = null
            val k = 1f + hop / 300f
            rect.set(-120f * k, -hop - 22f * k, 120f * k, -hop + 22f * k)
            canvas.drawOval(rect, fill)
        }

        if (bench) drawBench()

        // ---- legs (feet stay planted; hips follow the upper body) ----
        val hipY = HIP_Y + bob + sitDrop
        for (side in intArrayOf(-1, 1)) {
            val lift = if (side == 1) liftR else liftL
            val fx = side * 44f
            val fy = -lift - 14f
            val hx = side * 36f
            val legW = 40f
            limb(hx, hipY, fx, fy - 10f, legW, look.skin)
            // socks
            val sockTop = fy - 10f - min(80f, (fy - hipY) * 0.45f).coerceAtLeast(0f)
            limb(fx, sockTop, fx, fy - 10f, legW, c(0xFFFFFFFF), outline = false)
            line.color = col(OUTLINE); line.strokeWidth = 3f
            canvas.drawLine(fx - legW / 2, sockTop, fx + legW / 2, sockTop, line)
            // shoe
            oval(fx + side * 6f, fy, 40f, 21f, look.shoes)
            fill.color = col(Colors.lighter(look.shoes, 0.45f))
            rect.set(fx + side * 6f - 22f, fy - 14f, fx + side * 6f + 6f, fy - 6f); canvas.drawOval(rect, fill)
        }

        // ---- upper body ----
        canvas.save()
        canvas.translate(0f, bob + sitDrop)
        canvas.rotate(tilt * 0.35f, 0f, HIP_Y)

        drawBackHair(g)
        drawTorso()

        // arms; a hand at the face is drawn after the head
        val frontArm = phone || pose == Action.THINK
        for (side in intArrayOf(-1, 1)) {
            if (side == 1 && frontArm) continue
            drawArm(side, if (side == 1) handR else handL, point, phone, s)
        }

        // ---- head ----
        canvas.save()
        val headBob = -talk * 5f
        canvas.rotate(tilt, 0f, -400f)
        canvas.translate(0f, headBob)
        drawHead(s, turn, closedEyes || s.action == Action.SLEEP)
        canvas.restore()
        if (frontArm) drawArm(1, handR, point, phone, s)

        canvas.restore()
        canvas.restore()
        canvasRef = null
    }

    private fun drawArm(side: Int, hand: PointF, point: Boolean, phone: Boolean, s: CharacterState) {
        val canvas = cv()
        run {
            val sx = side * SHOULDER_X; val sy = SHOULDER_Y
            val e = elbow(sx, sy, hand.x, hand.y, side)
            // keep the hand at the reachable spot
            val dx = hand.x - e.x; val dy = hand.y - e.y
            val dl = hypot(dx, dy).coerceAtLeast(1f)
            val hx = e.x + dx / dl * FORE; val hy = e.y + dy / dl * FORE
            limb(sx, sy, e.x, e.y, 36f, look.top)
            limb(e.x, e.y, hx, hy, 33f, look.top)
            // cuff
            val cx = e.x + (hx - e.x) * 0.8f; val cy = e.y + (hy - e.y) * 0.8f
            limb(cx, cy, e.x + (hx - e.x) * 0.84f, e.y + (hy - e.y) * 0.84f, 35f, look.accent, outline = false)
            if (point && side == 1) {
                val ux = dx / dl; val uy = dy / dl
                limb(hx, hy, hx + ux * 34f, hy + uy * 34f, 11f, look.skin)
            }
            if (phone && side == 1) drawPhone(hx + 10f, hy - 30f, s)
            circle(hx, hy, 21f, look.skin)
            if (phone && side == 1) {
                // fingers wrapped over the phone
                line.color = col(OUTLINE); line.strokeWidth = 3f
                canvas.drawLine(hx - 12f, hy - 6f, hx + 4f, hy - 10f, line)
            }
        }
    }

    private fun drawBench() {
        val wood = c(0xFFB0764A)
        path.reset(); path.addRect(-190f, -120f, 190f, -86f, Path.Direction.CW); fillPath(wood)
        path.reset(); path.addRect(-170f, -86f, -150f, -2f, Path.Direction.CW); fillPath(Colors.darker(wood, 0.25f))
        path.reset(); path.addRect(150f, -86f, 170f, -2f, Path.Direction.CW); fillPath(Colors.darker(wood, 0.25f))
    }

    private fun drawPhone(x: Float, y: Float, s: CharacterState) {
        val c = cv()
        c.save()
        var shake = 0f
        if (s.vibrate) shake = (sin(s.t * 70) * 5).toFloat()
        c.translate(x + shake, y)
        c.rotate(-12f + shake)
        path.reset(); path.addRoundRect(-26f, -46f, 26f, 46f, 10f, 10f, Path.Direction.CW)
        fillPath(c(0xFF2B2B3A))
        fill.color = col(c(0xFF9FE6FF))
        rect.set(-20f, -38f, 20f, 36f); c.drawRoundRect(rect, 5f, 5f, fill)
        if (s.vibrate) {
            line.color = col(OUTLINE); line.strokeWidth = 4f
            for (k in 0..1) {
                val o = 40f + k * 14f
                c.drawArc(RectF(-o, -o - 8, o, o - 8), 200f, 50f, false, line)
                c.drawArc(RectF(-o, -o - 8, o, o - 8), -70f, 50f, false, line)
            }
        }
        c.restore()
    }

    private fun drawTorso() {
        val c = cv()
        // neck
        path.reset(); path.addRect(-24f, -430f, 24f, -372f, Path.Direction.CW)
        fillPath(look.skinShade)
        // hood behind the neck for hoodies
        if (!look.female) {
            path.reset(); path.addRoundRect(-78f, -410f, 78f, -360f, 30f, 30f, Path.Direction.CW)
            fillPath(look.topShade)
        }
        // bottom: skirt or shorts
        path.reset()
        if (look.female) {
            path.moveTo(-80f, -250f); path.lineTo(80f, -250f)
            path.lineTo(116f, -166f)
            // wavy pleated hem
            var x = 116f
            var up = true
            while (x > -116f) {
                val nx = x - 29f
                path.quadTo(x - 14.5f, if (up) -160f else -172f, nx, -166f)
                x = nx; up = !up
            }
            path.close()
            fillPath(look.bottom)
            line.color = col(Colors.darker(look.bottom, 0.3f)); line.strokeWidth = 3f
            for (k in -3..3) c.drawLine(k * 20f, -246f, k * 31f, -170f, line)
        } else {
            path.moveTo(-82f, -250f); path.lineTo(82f, -250f); path.lineTo(90f, -168f); path.lineTo(10f, -168f)
            path.lineTo(0f, -196f); path.lineTo(-10f, -168f); path.lineTo(-90f, -168f); path.close()
            fillPath(look.bottom)
        }
        // torso
        path.reset()
        path.moveTo(-58f, -396f)
        path.quadTo(-98f, -392f, -100f, -350f)
        path.lineTo(-84f, -238f)
        path.quadTo(0f, -226f, 84f, -238f)
        path.lineTo(100f, -350f)
        path.quadTo(98f, -392f, 58f, -396f)
        path.close()
        fillPath(look.top)
        // cel shadow on one side
        c.save(); c.clipPath(path)
        fill.color = col(look.topShade)
        c.drawRect(40f, -400f, 110f, -220f, fill)
        c.drawRect(-110f, -262f, 110f, -220f, fill)
        c.restore()
        if (look.female) {
            // sailor collar and ribbon
            path.reset()
            path.moveTo(-58f, -396f); path.lineTo(0f, -318f); path.lineTo(58f, -396f)
            path.lineTo(92f, -380f); path.lineTo(0f, -290f); path.lineTo(-92f, -380f); path.close()
            fillPath(look.accent)
            line.color = col(c(0xFFFFFFFF)); line.strokeWidth = 5f
            c.drawLine(-80f, -378f, 0f, -300f, line); c.drawLine(80f, -378f, 0f, -300f, line)
            // bow
            val red = c(0xFFE84A5F)
            path.reset(); path.moveTo(0f, -312f); path.lineTo(-40f, -332f); path.lineTo(-36f, -290f); path.close(); fillPath(red, ow = 4f)
            path.reset(); path.moveTo(0f, -312f); path.lineTo(40f, -332f); path.lineTo(36f, -290f); path.close(); fillPath(red, ow = 4f)
            path.reset(); path.moveTo(-6f, -312f); path.lineTo(-22f, -262f); path.lineTo(-8f, -268f); path.close(); fillPath(red, ow = 4f)
            path.reset(); path.moveTo(6f, -312f); path.lineTo(22f, -262f); path.lineTo(8f, -268f); path.close(); fillPath(red, ow = 4f)
            circle(0f, -312f, 10f, red)
        } else {
            // hoodie: zipper, strings and pocket
            line.color = col(Colors.darker(look.topShade, 0.25f)); line.strokeWidth = 4f
            c.drawLine(0f, -390f, 0f, -232f, line)
            line.color = col(look.accent); line.strokeWidth = 5f
            c.drawLine(-20f, -388f, -24f, -320f, line); c.drawLine(20f, -388f, 24f, -320f, line)
            circle(-24f, -316f, 6f, look.accent)
            circle(24f, -316f, 6f, look.accent)
            line.color = col(Colors.darker(look.topShade, 0.2f)); line.strokeWidth = 4f
            path.reset(); path.moveTo(-60f, -240f); path.lineTo(-48f, -292f); path.lineTo(48f, -292f); path.lineTo(60f, -240f)
            c.drawPath(path, line)
        }
    }

    // ---------------- hair ----------------

    private fun drawBackHair(g: Double) {
        val c = cv()
        path.reset()
        when (look.hairStyle) {
            HairStyle.LONG -> {
                path.moveTo(-182f, -600f)
                path.cubicTo(-200f, -480f, -215f, -400f, -200f, -300f)
                val tips = floatArrayOf(-200f, -300f, -160f, -330f, -130f, -285f, -90f, -320f, -50f, -290f, 0f, -322f,
                    50f, -290f, 90f, -320f, 130f, -285f, 160f, -330f, 200f, -300f)
                for (i in 2 until tips.size step 2) path.lineTo(tips[i], tips[i + 1])
                path.cubicTo(215f, -400f, 200f, -480f, 182f, -600f)
                path.cubicTo(190f, -700f, 100f, -770f, 0f, -770f)
                path.cubicTo(-100f, -770f, -190f, -700f, -182f, -600f)
                path.close()
            }
            HairStyle.BOB -> {
                path.moveTo(-184f, -600f)
                path.cubicTo(-200f, -520f, -200f, -460f, -186f, -430f)
                path.quadTo(-120f, -446f, -60f, -430f)
                path.lineTo(60f, -430f)
                path.quadTo(120f, -446f, 186f, -430f)
                path.cubicTo(200f, -460f, 200f, -520f, 184f, -600f)
                path.cubicTo(190f, -700f, 100f, -770f, 0f, -770f)
                path.cubicTo(-100f, -770f, -190f, -700f, -184f, -600f)
                path.close()
            }
            else -> {
                path.addOval(RectF(-182f, -770f, 182f, -470f), Path.Direction.CW)
            }
        }
        fillPath(look.hairShade)
        if (look.hairStyle == HairStyle.TWIN_TAILS) {
            for (side in intArrayOf(-1, 1)) {
                c.save()
                c.rotate((side * 4 * sin(g * 1.7 + side)).toFloat(), side * 168f, -640f)
                path.reset()
                path.moveTo(side * 160f, -670f)
                path.cubicTo(side * 290f, -640f, side * 270f, -470f, side * 245f, -300f)
                path.lineTo(side * 222f, -350f)
                path.lineTo(side * 205f, -310f)
                path.cubicTo(side * 210f, -460f, side * 205f, -560f, side * 160f, -610f)
                path.close()
                fillPath(look.hair)
                c.restore()
                circle(side * 168f, -642f, 16f, look.accent)
            }
        }
    }

    private fun fringePath(p: Path, lx: Float) {
        p.reset()
        val spiky = look.hairStyle == HairStyle.SPIKY || look.hairStyle == HairStyle.MESSY
        p.moveTo(-180f, -548f)
        p.cubicTo(-190f, -690f, -100f, -778f, 0f, -778f)
        p.cubicTo(100f, -778f, 190f, -690f, 180f, -548f)
        // right side lock down the cheek
        val sideTip = if (look.female) -440f else -488f
        p.quadTo(176f, -500f, 168f + lx * 0.3f, sideTip)
        p.quadTo(150f, -520f, 132f, -570f)
        // fringe locks (tips low, roots high), right to left
        val pts = if (spiky) floatArrayOf(
            110f, -575f, 86f, -642f, 52f, -568f, 22f, -646f, -10f, -566f, -42f, -642f, -78f, -572f, -104f, -630f, -132f, -570f)
        else floatArrayOf(
            108f, -582f, 84f, -640f, 50f, -576f, 22f, -650f, -12f, -574f, -42f, -646f, -76f, -580f, -102f, -632f, -132f, -570f)
        var px = 132f; var py = -570f
        for (i in pts.indices step 2) {
            val x = pts[i] + lx; val y = pts[i + 1]
            // locks curve outward a little
            p.quadTo((px + x) / 2 + 6f, (py + y) / 2 + (if (y > py) -8f else 8f), x, y)
            px = x; py = y
        }
        p.quadTo(-150f, -520f, -168f + lx * 0.3f, sideTip)
        p.quadTo(-176f, -500f, -180f, -548f)
        p.close()
    }

    private fun drawFrontHair(lx: Float, g: Double) {
        val c = cv()
        val spiky = look.hairStyle == HairStyle.SPIKY || look.hairStyle == HairStyle.MESSY
        if (spiky) {
            // a crown of spikes around the top of the head
            path.reset()
            val cx = 0f; val cy = -590f; val r = 182f
            val n = if (look.hairStyle == HairStyle.SPIKY) 9 else 7
            val a0 = Math.toRadians(195.0); val a1 = Math.toRadians(345.0)
            for (i in 0..n * 2) {
                val a = a0 + (a1 - a0) * i / (n * 2)
                val len = if (i % 2 == 1) (if (look.hairStyle == HairStyle.SPIKY) 70f else 44f) + 18f * ((i * 7) % 3) else 0f
                // tips lean a little away from the middle like wind-swept hair
                val lean = if (i % 2 == 1) 0.12 * (if (a < Math.toRadians(270.0)) -1 else 1) else 0.0
                val x = cx + ((r + len) * cos(a + lean)).toFloat(); val y = cy + ((r + len) * sin(a + lean)).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.lineTo(cx, cy)
            path.close()
            fillPath(look.hair)
        }
        fringePath(path, lx)
        fillPath(look.hair)
        // shine band
        c.save(); c.clipPath(path)
        fill.color = col(look.hairShine)
        for (k in -4..4) {
            val x = k * 30f + lx * 0.5f
            val y = -712f + (x * x) / 700f
            p2.reset()
            p2.moveTo(x - 9f, y); p2.lineTo(x, y - 9f); p2.lineTo(x + 9f, y); p2.lineTo(x, y + 26f); p2.close()
            c.drawPath(p2, fill)
        }
        // darker strands
        line.color = col(look.hairShade); line.strokeWidth = 4f
        c.drawLine(40f + lx, -760f, 60f + lx, -650f, line)
        c.drawLine(-60f + lx, -755f, -70f + lx, -655f, line)
        c.restore()
        // ahoge
        val sway = (sin(g * 2.3) * 10).toFloat()
        path.reset()
        path.moveTo(-6f + lx, -774f)
        path.cubicTo(-30f + lx, -850f, 40f + sway + lx, -870f, 30f + sway + lx, -830f)
        path.cubicTo(20f + lx, -845f, 10f + lx, -820f, 8f + lx, -774f)
        path.close()
        fillPath(look.hair, ow = 4f)
    }

    // ---------------- face ----------------

    private fun facePath(p: Path, lx: Float) {
        p.reset()
        val chin = lx * 0.9f
        p.moveTo(-165f, -560f)
        p.cubicTo(-165f, -662f, -95f, -720f, 0f, -720f)
        p.cubicTo(95f, -720f, 165f, -662f, 165f, -560f)
        p.cubicTo(165f, -488f, 118f, -440f, 50f + chin, -414f)
        p.quadTo(chin, -396f, -50f + chin, -414f)
        p.cubicTo(-118f, -440f, -165f, -488f, -165f, -560f)
        p.close()
    }

    private fun blinkAmount(clock: Double): Float {
        // binary search the nearest blink before now
        var lo = 0; var hi = blinks.size - 1; var idx = -1
        while (lo <= hi) { val m = (lo + hi) / 2; if (blinks[m] <= clock) { idx = m; lo = m + 1 } else hi = m - 1 }
        if (idx < 0) return 1f
        val d = clock - blinks[idx]
        return if (d < 0.14) (1 - sin(d / 0.14 * PI)).toFloat().coerceIn(0f, 1f) else 1f
    }

    private fun drawHead(s: CharacterState, turn: Float, eyesShut: Boolean) {
        val c = cv()
        val lx = turn * 26f
        val em = s.emotion
        // ears
        oval(-160f + lx * 0.4f, -540f, 18f, 28f, look.skin)
        oval(160f + lx * 0.4f, -540f, 18f, 28f, look.skin)
        facePath(path, lx)
        fillPath(look.skin)
        // fringe shadow on the forehead and soft jaw shadow
        c.save(); c.clipPath(path)
        fringePath(p2, lx)
        c.translate(4f, 16f)
        fill.color = col(look.skinShade); c.drawPath(p2, fill)
        c.restore()

        // blush
        val blushA = when (em) { Emotion.LOVE -> 150; Emotion.HAPPY, Emotion.SURPRISED -> 95; Emotion.ANGRY -> 80; else -> 55 }
        for (side in intArrayOf(-1, 1)) {
            fill.color = Colors.alpha(col(c(0xFFFF7E8E)), blushA)
            rect.set(side * 92f + lx - 30f, -488f, side * 92f + lx + 30f, -466f)
            c.drawOval(rect, fill)
            if (em == Emotion.LOVE || em == Emotion.HAPPY) {
                line.color = Colors.alpha(col(c(0xFFE85A70)), 160); line.strokeWidth = 3f
                for (k in -1..1) c.drawLine(side * 92f + lx + k * 12f - 4f, -470f, side * 92f + lx + k * 12f + 4f, -484f, line)
            }
        }

        // eyes
        val open = if (eyesShut || em == Emotion.SLEEPY && s.action == Action.SLEEP) 0f else blinkAmount(s.clock)
        val happyClosed = em == Emotion.HAPPY && s.t < 1.4
        val gazeX = when {
            s.action == Action.THINK || em == Emotion.THINKING -> -10f
            else -> turn * 12f
        } + if (em == Emotion.SCARED) (sin(s.clock * 23) * 3).toFloat() else 0f
        val gazeY = if (s.action == Action.THINK || em == Emotion.THINKING) -14f else 0f
        for (side in intArrayOf(-1, 1)) {
            val ex = side * 70f + lx
            val ey = -525f
            when {
                happyClosed -> closedEye(ex, ey, side, happy = true)
                open < 0.18f -> closedEye(ex, ey, side, happy = false)
                else -> eye(ex, ey, side, open, em, gazeX, gazeY)
            }
        }
        // nose
        line.color = col(Colors.darker(look.skinShade, 0.15f)); line.strokeWidth = 4f
        c.drawLine(lx * 1.1f + 3f, -492f, lx * 1.1f - 1f, -484f, line)
        // mouth
        mouth(lx * 0.85f, -448f, s.mouth, em, s.action == Action.SLEEP)

        drawFrontHair(lx, s.clock)
        // eyebrows over the fringe, thin
        for (side in intArrayOf(-1, 1)) {
            val (inner, outer) = when (em) {
                Emotion.SAD, Emotion.SCARED -> -618f to -596f
                Emotion.ANGRY -> -582f to -614f
                Emotion.SURPRISED -> -628f to -620f
                Emotion.THINKING -> if (side == 1) -628f to -618f else -600f to -604f
                else -> -603f to -606f
            }
            line.color = Colors.alpha(col(look.hairShade), 230); line.strokeWidth = 6f
            path.reset()
            path.moveTo(side * 34f + lx, inner)
            path.quadTo(side * 70f + lx, min(inner, outer) - 10f, side * 104f + lx, outer)
            c.drawPath(path, line)
        }
        emotionMarks(s, lx)
    }

    private fun closedEye(ex: Float, ey: Float, side: Int, happy: Boolean) {
        val c = cv()
        line.color = col(OUTLINE); line.strokeWidth = 7f
        path.reset()
        if (happy) {
            path.moveTo(ex - 34f, ey + 8f); path.quadTo(ex, ey - 34f, ex + 34f, ey + 8f)
        } else {
            path.moveTo(ex - 36f, ey + 4f); path.quadTo(ex, ey + 24f, ex + 36f, ey + 4f)
            c.drawLine(ex + side * 36f, ey + 4f, ex + side * 46f, ey - 4f, line)
        }
        c.drawPath(path, line)
    }

    private fun eye(ex: Float, ey: Float, side: Int, open: Float, em: Emotion, gx: Float, gy: Float) {
        val c = cv()
        c.save()
        c.translate(ex, ey)
        val tall = if (em == Emotion.SURPRISED) 1.08f else 1f
        c.scale(1f, open * tall)
        val w = 38f; val h = 46f
        // eye white
        p2.reset()
        p2.moveTo(-w, -h * 0.45f)
        p2.cubicTo(-w * 0.6f, -h * 1.05f, w * 0.6f, -h * 1.05f, w, -h * 0.55f)
        p2.cubicTo(w * 1.05f, h * 0.5f, w * 0.55f, h, 0f, h)
        p2.cubicTo(-w * 0.55f, h, -w * 1.05f, h * 0.5f, -w, -h * 0.45f)
        p2.close()
        fill.color = col(c(0xFFFFFFFF)); fill.shader = null
        c.drawPath(p2, fill)
        c.save(); c.clipPath(p2)
        // iris with a dark top and a bright bottom
        val small = when (em) { Emotion.SCARED -> 0.55f; Emotion.SURPRISED -> 0.62f; else -> 1f }
        val ix = gx - side * 2f; val iy = gy + 6f
        val irx = 30f * small; val iry = 40f * small
        fill.shader = LinearGradient(0f, iy - iry, 0f, iy + iry, col(look.eyeDark), col(Colors.lighter(look.eye, 0.15f)), Shader.TileMode.CLAMP)
        rect.set(ix - irx, iy - iry, ix + irx, iy + iry); c.drawOval(rect, fill)
        fill.shader = null
        line.color = col(look.eyeDark); line.strokeWidth = 3f; line.style = Paint.Style.STROKE
        c.drawOval(rect, line)
        // pupil
        fill.color = col(Colors.darker(look.eyeDark, 0.45f))
        if (em == Emotion.LOVE) {
            heart(ix, iy + 2f, 17f * small, c(0xFFFF5A7A))
        } else {
            rect.set(ix - 12f * small, iy - 18f * small, ix + 12f * small, iy + 16f * small); c.drawOval(rect, fill)
        }
        // shine at the bottom of the iris
        fill.color = Colors.alpha(col(Colors.lighter(look.eye, 0.55f)), 170)
        rect.set(ix - irx * 0.7f, iy + iry * 0.35f, ix + irx * 0.7f, iy + iry * 0.85f); c.drawOval(rect, fill)
        // highlights
        fill.color = c(0xFFFFFFFF)
        c.drawCircle(ix + 11f, iy - 17f, 11f, fill)
        c.drawCircle(ix - 11f, iy + 16f, 5f, fill)
        if (em == Emotion.HAPPY || em == Emotion.LOVE) c.drawCircle(ix - 14f, iy - 8f, 4f, fill)
        // upper lid shade
        fill.color = Colors.alpha(col(look.skinShade), 120)
        c.drawRect(-w, -h, w, -h * 0.72f, fill)
        // eyelids that cover the top part for sleepy / angry / sad looks
        val lid = when (em) { Emotion.SLEEPY -> 0.5f; Emotion.ANGRY -> 0.3f; Emotion.SAD -> 0.16f; else -> 0f }
        if (lid > 0f) {
            val tiltY = when (em) { Emotion.ANGRY -> 16f; Emotion.SAD -> -14f; else -> 0f }
            val y0 = -h + 2 * h * lid
            fill.color = col(look.skin)
            p2.reset()
            p2.moveTo(-w * 1.2f, -h * 1.2f); p2.lineTo(w * 1.2f, -h * 1.2f)
            // inner corner (towards the nose) is at -side
            p2.lineTo(w * 1.2f, y0 - side * tiltY * 0.5f)
            p2.lineTo(-w * 1.2f, y0 + side * tiltY * 0.5f)
            p2.close()
            c.drawPath(p2, fill)
        }
        c.restore()
        // lashes: a thick upper line with a flick at the outer corner
        line.color = col(OUTLINE); line.style = Paint.Style.STROKE
        line.strokeWidth = 9f
        path.reset()
        val lidY = if (lid > 0f) -h + 2 * h * lid else -h * 0.86f
        if (lid > 0f) {
            val tiltY = when (em) { Emotion.ANGRY -> 16f; Emotion.SAD -> -14f; else -> 0f }
            path.moveTo(-w * 1.05f, lidY + side * tiltY * 0.5f)
            path.lineTo(w * 1.05f, lidY - side * tiltY * 0.5f)
        } else {
            path.moveTo(-w * 1.02f, -h * 0.42f)
            path.cubicTo(-w * 0.6f, -h * 1.02f, w * 0.6f, -h * 1.02f, w * 1.04f, -h * 0.52f)
        }
        c.drawPath(path, line)
        val ox = side * w * 1.04f
        val oy = if (lid > 0f) lidY - side * side * (when (em) { Emotion.ANGRY -> 8f; Emotion.SAD -> -7f; else -> 0f }) else -h * 0.52f
        line.strokeWidth = 6f
        c.drawLine(ox, oy, ox + side * 13f, oy - 9f, line)
        if (look.female) c.drawLine(ox - side * 6f, oy - 6f, ox + side * 4f, oy - 17f, line)
        // lower line
        line.strokeWidth = 3.5f
        c.drawLine(-w * 0.35f, h * 0.98f, w * 0.35f, h * 0.98f, line)
        c.restore()
    }

    private fun heart(x: Float, y: Float, r: Float, color: Int) {
        val c = cv()
        p2.reset()
        p2.moveTo(x, y + r)
        p2.cubicTo(x - r * 1.6f, y - r * 0.2f, x - r * 0.8f, y - r * 1.3f, x, y - r * 0.45f)
        p2.cubicTo(x + r * 0.8f, y - r * 1.3f, x + r * 1.6f, y - r * 0.2f, x, y + r)
        p2.close()
        fill.color = col(color); fill.shader = null
        c.drawPath(p2, fill)
    }

    private fun mouth(x: Float, y: Float, open: Float, em: Emotion, asleep: Boolean) {
        val c = cv()
        val o = if (em == Emotion.SURPRISED) max(open, 0.5f) else open
        line.color = col(OUTLINE); line.style = Paint.Style.STROKE; line.strokeWidth = 5f
        if (asleep) {
            rect.set(x - 7f, y - 4f, x + 7f, y + 8f); c.drawOval(rect, line); return
        }
        if (o < 0.12f) {
            path.reset()
            when (em) {
                Emotion.HAPPY, Emotion.LOVE -> { path.moveTo(x - 24f, y - 6f); path.quadTo(x, y + 18f, x + 24f, y - 6f) }
                Emotion.SAD, Emotion.ANGRY -> { path.moveTo(x - 18f, y + 6f); path.quadTo(x, y - 8f, x + 18f, y + 6f) }
                Emotion.SCARED -> {
                    path.moveTo(x - 22f, y)
                    path.quadTo(x - 16f, y - 8f, x - 11f, y); path.quadTo(x - 5f, y + 8f, x, y)
                    path.quadTo(x + 5f, y - 8f, x + 11f, y); path.quadTo(x + 16f, y + 8f, x + 22f, y)
                }
                Emotion.THINKING -> { path.moveTo(x - 6f, y + 2f); path.lineTo(x + 14f, y - 2f) }
                else -> { path.moveTo(x - 15f, y - 2f); path.quadTo(x, y + 8f, x + 15f, y - 2f) }
            }
            c.drawPath(path, line)
            return
        }
        val happy = em == Emotion.HAPPY || em == Emotion.LOVE
        val w = 14f + 14f * o + if (happy) 8f else 0f
        val h = 6f + 26f * o
        path.reset()
        if (em == Emotion.SURPRISED || em == Emotion.SCARED) {
            path.addOval(RectF(x - w * 0.6f, y - h * 0.5f, x + w * 0.6f, y + h * 0.7f), Path.Direction.CW)
        } else if (em == Emotion.SAD) {
            path.moveTo(x - w, y + h * 0.5f)
            path.cubicTo(x - w * 0.6f, y - h * 0.8f, x + w * 0.6f, y - h * 0.8f, x + w, y + h * 0.5f)
            path.close()
        } else {
            path.moveTo(x - w, y - 4f)
            path.quadTo(x, y + 1f, x + w, y - 4f)
            path.cubicTo(x + w * 0.9f, y + h * 1.2f, x - w * 0.9f, y + h * 1.2f, x - w, y - 4f)
            path.close()
        }
        fill.color = col(c(0xFF8E2F3E)); fill.shader = null
        c.drawPath(path, fill)
        c.save(); c.clipPath(path)
        fill.color = col(c(0xFFF07C8C))
        rect.set(x - w * 0.6f, y + h * 0.35f, x + w * 0.6f, y + h * 1.3f); c.drawOval(rect, fill)
        if (o > 0.55f && em != Emotion.SURPRISED) {
            fill.color = c(0xFFFFFFFF); c.drawRect(x - w, y - 10f, x + w, y + 2f, fill)
        }
        c.restore()
        line.strokeWidth = 4.5f
        c.drawPath(path, line)
    }

    private fun emotionMarks(s: CharacterState, lx: Float) {
        val c = cv()
        val t = s.t
        when (s.emotion) {
            Emotion.SAD -> {
                // tears running down
                for (side in intArrayOf(-1, 1)) {
                    fill.color = Colors.alpha(c(0xFF9ED8FF), 200)
                    val x = side * 82f + lx
                    rect.set(x - 7f, -490f, x + 7f, -430f); c.drawRoundRect(rect, 7f, 7f, fill)
                    val dropY = -430f + ((t * 140) % 120).toFloat()
                    drop(x + side * 4f, dropY, 9f, c(0xFF9ED8FF))
                }
            }
            Emotion.SCARED -> {
                // gloom lines and a sweat drop
                line.color = Colors.alpha(c(0xFF5A3C8C), 170); line.strokeWidth = 5f
                for (k in -3..3) {
                    val x = k * 26f + lx
                    c.drawLine(x, -700f, x, -640f + abs(k) * 10f, line)
                }
                drop(150f + lx, -610f + (sin(t * 3) * 4).toFloat(), 18f, c(0xFFBFE6FF), outline = true)
            }
            Emotion.ANGRY -> {
                // anger mark
                val cx = 112f + lx; val cy = -680f
                val k = 1f + 0.12f * sin(t * 9).toFloat()
                line.color = c(0xFFE53950); line.strokeWidth = 7f
                for (q in 0 until 4) {
                    c.save(); c.translate(cx, cy); c.rotate(q * 90f); c.scale(k, k)
                    path.reset(); path.moveTo(8f, -26f); path.quadTo(8f, -8f, 26f, -8f); c.drawPath(path, line)
                    c.restore()
                }
            }
            Emotion.SURPRISED -> {
                text.color = col(OUTLINE); text.textSize = 110f
                val y = -800f - (min(t, 0.25) * 120).toFloat()
                c.drawText("!", 175f + lx, y, text)
            }
            Emotion.THINKING -> {
                text.color = col(OUTLINE); text.textSize = 90f
                c.drawText("?", 185f + lx, -790f + (sin(t * 3) * 8).toFloat(), text)
            }
            Emotion.SLEEPY -> {}
            else -> {}
        }
        if (s.action == Action.SLEEP || s.emotion == Emotion.SLEEPY) {
            text.color = col(c(0xFF5A6BC8))
            for (k in 0 until 3) {
                val ph = ((t * 0.6 + k / 3.0) % 1.0).toFloat()
                text.textSize = 40f + 30f * ph
                text.alpha = (255 * (1 - ph)).toInt()
                c.drawText("Z", 150f + 70f * ph + lx, -700f - 150f * ph, text)
            }
            text.alpha = 255
        }
    }

    private fun drop(x: Float, y: Float, r: Float, color: Int, outline: Boolean = false) {
        val c = cv()
        p2.reset()
        p2.moveTo(x, y - r * 2.2f)
        p2.cubicTo(x + r * 0.4f, y - r, x + r, y - r * 0.2f, x + r, y + r * 0.2f)
        p2.cubicTo(x + r, y + r * 1.1f, x - r, y + r * 1.1f, x - r, y + r * 0.2f)
        p2.cubicTo(x - r, y - r * 0.2f, x - r * 0.4f, y - r, x, y - r * 2.2f)
        p2.close()
        fill.color = col(color); fill.shader = null
        c.drawPath(p2, fill)
        if (outline) { line.color = col(OUTLINE); line.strokeWidth = 4f; c.drawPath(p2, line) }
    }
}
