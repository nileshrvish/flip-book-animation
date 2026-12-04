package com.flipbookstudio.app.anime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.flipbookstudio.app.Lang
import com.flipbookstudio.app.anime.Colors.c
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Paints the anime-style background for a place, time of day and weather.
 * World coordinates: the video frame is (0,0)-(1080,1920); the backdrop also covers a margin of
 * [MARGIN] around it so the camera can move. Characters stand on y = [GROUND].
 */
class Backdrop(private val lang: Lang) {

    companion object {
        const val MARGIN = 110f
        const val GROUND = 1480f
        const val HORIZON = 1120f
        const val SCALE = 1.1f
        val X0 = -MARGIN; val Y0 = -MARGIN
        val X1 = 1080 + MARGIN; val Y1 = 1920 + MARGIN

        fun isIndoor(s: Setting) = s == Setting.ROOM || s == Setting.SCHOOL
    }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    private val rect = RectF()
    private lateinit var cv: Canvas
    private lateinit var mood: Mood
    private var rnd = Random(1)

    private val cache = LinkedHashMap<String, Bitmap>()

    /** The backdrop bitmap: covers world (X0,Y0)-(X1,Y1) at [SCALE] pixels per world unit. */
    fun get(setting: Setting, time: TimeOfDay, weather: Weather): Bitmap {
        val key = "$setting-$time-$weather"
        cache[key]?.let { return it }
        while (cache.size >= 2) {
            val first = cache.keys.first()
            cache.remove(first)?.recycle()
        }
        val b = Bitmap.createBitmap(((X1 - X0) * SCALE).toInt(), ((Y1 - Y0) * SCALE).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(b)
        canvas.scale(SCALE, SCALE)
        canvas.translate(-X0, -Y0)
        paint(canvas, setting, time, weather)
        cache[key] = b
        return b
    }

    fun release() { cache.values.forEach { it.recycle() }; cache.clear() }

    fun paint(canvas: Canvas, setting: Setting, time: TimeOfDay, weather: Weather) {
        cv = canvas
        mood = Mood(time, weather, isIndoor(setting))
        rnd = Random(setting.ordinal * 97 + 13)
        when (setting) {
            Setting.MEADOW -> meadow(time, weather)
            Setting.STATION -> station(time, weather)
            Setting.CITY -> city(time, weather)
            Setting.ROOM -> room(time, weather)
            Setting.FOREST -> forest(time, weather)
            Setting.SEA -> sea(time, weather)
            Setting.MOUNTAIN -> mountains(time, weather)
            Setting.SKY -> sky(time, weather)
            Setting.SCHOOL -> school(time, weather)
        }
    }

    private fun s(v: Long) = mood.scenery(c(v))
    private fun s(v: Int) = mood.scenery(v)

    // ---------------- sky ----------------

    private fun skyColors(time: TimeOfDay, weather: Weather): IntArray = when {
        weather == Weather.RAIN && time == TimeOfDay.NIGHT -> intArrayOf(c(0xFF10141F), c(0xFF222B3D), c(0xFF34405A))
        weather == Weather.RAIN -> intArrayOf(c(0xFF6E7A8C), c(0xFF8F9AAA), c(0xFFB9C2CE))
        time == TimeOfDay.NIGHT -> intArrayOf(c(0xFF070B26), c(0xFF17205A), c(0xFF34408A))
        time == TimeOfDay.EVENING -> intArrayOf(c(0xFF3A3A8C), c(0xFFD66B9A), c(0xFFFFB46A))
        else -> intArrayOf(c(0xFF3E9BEB), c(0xFF7CC2F7), c(0xFFD6EEFF))
    }

    private fun skyGradient(time: TimeOfDay, weather: Weather, bottom: Float) {
        val cols = skyColors(time, weather)
        fill.shader = LinearGradient(0f, Y0, 0f, bottom, cols, floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        cv.drawRect(X0, Y0, X1, bottom, fill)
        fill.shader = null
    }

    private fun skyAll(time: TimeOfDay, weather: Weather, bottom: Float = HORIZON + 40f, sunX: Float = 820f, sunY: Float = 300f) {
        skyGradient(time, weather, bottom)
        if (weather == Weather.RAIN) {
            clouds(bottom, dark = true, count = 7)
            return
        }
        when (time) {
            TimeOfDay.NIGHT -> { stars(bottom - 150f); moon(sunX, sunY + 30f) }
            TimeOfDay.EVENING -> { sun(300f, bottom - 120f, 150f, c(0xFFFFE0A0), c(0xFFFF8A50)); clouds(bottom, dark = false, count = 4) }
            TimeOfDay.DAY -> { sun(sunX, sunY - 20f, 90f, c(0xFFFFFFF0), c(0xFFFFF2B0)); clouds(bottom, dark = false, count = 5) }
        }
    }

    private fun stars(bottom: Float) {
        val r = Random(5)
        for (i in 0 until 170) {
            val x = X0 + r.nextFloat() * (X1 - X0)
            val y = Y0 + r.nextFloat() * (bottom - Y0)
            val big = r.nextFloat() < 0.08f
            fill.color = Colors.alpha(c(0xFFFFFFFF), 120 + r.nextInt(135))
            if (big) sparkle(x, y, 14f) else cv.drawCircle(x, y, 1.2f + r.nextFloat() * 2.2f, fill)
        }
    }

    private fun sparkle(x: Float, y: Float, r: Float) {
        path.reset()
        path.moveTo(x, y - r); path.quadTo(x, y, x + r, y); path.quadTo(x, y, x, y + r)
        path.quadTo(x, y, x - r, y); path.quadTo(x, y, x, y - r); path.close()
        cv.drawPath(path, fill)
    }

    private fun moon(x: Float, y: Float) {
        glow(x, y, 260f, c(0x66C8D8FF))
        fill.color = c(0xFFFFF6D6)
        cv.drawCircle(x, y, 82f, fill)
        fill.color = c(0x22B0A070)
        cv.drawCircle(x - 22f, y - 14f, 16f, fill); cv.drawCircle(x + 26f, y + 22f, 12f, fill); cv.drawCircle(x + 6f, y - 36f, 8f, fill)
    }

    private fun sun(x: Float, y: Float, r: Float, core: Int, halo: Int) {
        glow(x, y, r * 3.2f, Colors.alpha(halo, 140))
        fill.color = core
        cv.drawCircle(x, y, r, fill)
    }

    private fun glow(x: Float, y: Float, r: Float, color: Int) {
        fill.shader = RadialGradient(x, y, r, color, Colors.alpha(color, 0), Shader.TileMode.CLAMP)
        cv.drawCircle(x, y, r, fill)
        fill.shader = null
    }

    private fun cloud(cx: Float, cy: Float, w: Float, dark: Boolean) {
        val base = if (dark) c(0xFF7D8696) else c(0xFFFFFFFF)
        val shade = if (dark) c(0xFF5D6676) else c(0xFFC9DDF2)
        val col = s(base); val sh = s(shade)
        val r = Random((cx * 7 + cy).toInt())
        val puffs = 6
        // shadow underneath, then the bright puffs a little higher
        for (pass in 0..1) {
            fill.color = if (pass == 0) sh else col
            for (i in 0 until puffs) {
                val px = cx - w / 2 + w * (i + 0.5f) / puffs
                val pr = w / puffs * (0.9f + r.nextFloat() * 0.5f) * (if (i == 2 || i == 3) 1.35f else 1f)
                val py = cy - (if (i == 2 || i == 3) pr * 0.45f else 0f)
                cv.drawCircle(px, py - pass * 12f, pr, fill)
            }
            rect.set(cx - w / 2, cy - 10f - pass * 12f, cx + w / 2, cy + w / puffs - pass * 12f)
            cv.drawRoundRect(rect, 40f, 40f, fill)
        }
    }

    private fun clouds(bottom: Float, dark: Boolean, count: Int) {
        val r = Random(11)
        for (i in 0 until count) {
            val y = Y0 + 120f + r.nextFloat() * (bottom - Y0 - 420f)
            val x = X0 + r.nextFloat() * (X1 - X0)
            cloud(x, y, 260f + r.nextFloat() * 220f, dark)
        }
    }

    // ---------------- helpers ----------------

    private fun hills(y: Float, amp: Float, color: Int, seed: Int, bottom: Float = Y1, waves: Int = 3) {
        path.reset()
        path.moveTo(X0, bottom)
        path.lineTo(X0, y)
        val r = Random(seed)
        val steps = waves * 2
        val dx = (X1 - X0) / steps
        var x = X0
        for (i in 0 until steps) {
            val nx = x + dx
            val ny = y + (r.nextFloat() - 0.5f) * amp
            path.quadTo(x + dx / 2, y - amp * (if (i % 2 == 0) 1f else -0.3f), nx, ny)
            x = nx
        }
        path.lineTo(X1, bottom)
        path.close()
        fill.color = color
        cv.drawPath(path, fill)
    }

    private fun roundTree(x: Float, y: Float, size: Float, leaf: Int, trunk: Int) {
        fill.color = trunk
        cv.drawRect(x - size * 0.08f, y - size * 0.5f, x + size * 0.08f, y, fill)
        fill.color = Colors.darker(leaf, 0.18f)
        cv.drawCircle(x, y - size * 0.75f, size * 0.42f, fill)
        cv.drawCircle(x - size * 0.28f, y - size * 0.58f, size * 0.3f, fill)
        cv.drawCircle(x + size * 0.3f, y - size * 0.6f, size * 0.3f, fill)
        fill.color = leaf
        cv.drawCircle(x - size * 0.06f, y - size * 0.82f, size * 0.34f, fill)
        cv.drawCircle(x - size * 0.3f, y - size * 0.64f, size * 0.22f, fill)
        fill.color = Colors.lighter(leaf, 0.2f)
        cv.drawCircle(x - size * 0.14f, y - size * 0.92f, size * 0.14f, fill)
    }

    private fun pine(x: Float, y: Float, h: Float, color: Int) {
        fill.color = color
        for (k in 0 until 3) {
            val top = y - h + k * h * 0.22f
            val w = h * (0.22f + k * 0.08f)
            path.reset(); path.moveTo(x, top); path.lineTo(x + w, top + h * 0.42f); path.lineTo(x - w, top + h * 0.42f); path.close()
            cv.drawPath(path, fill)
        }
        cv.drawRect(x - h * 0.04f, y - h * 0.18f, x + h * 0.04f, y, fill)
    }

    private fun lamp(x: Float, top: Float, bottom: Float, night: Boolean) {
        fill.color = s(0xFF3E4556)
        cv.drawRect(x - 9f, top, x + 9f, bottom, fill)
        rect.set(x - 40f, top - 30f, x + 40f, top + 8f); cv.drawRoundRect(rect, 14f, 14f, fill)
        if (night) {
            glow(x, top + 10f, 260f, c(0x88FFD98A))
            fill.color = c(0xFFFFF1C2); rect.set(x - 30f, top - 4f, x + 30f, top + 14f); cv.drawOval(rect, fill)
        }
    }

    private fun groundGradient(top: Float, near: Int, far: Int) {
        fill.shader = LinearGradient(0f, top, 0f, Y1, far, near, Shader.TileMode.CLAMP)
        cv.drawRect(X0, top, X1, Y1, fill)
        fill.shader = null
    }

    private fun grassTufts(top: Float, color: Int, count: Int) {
        val r = Random(3)
        line.color = color; line.strokeWidth = 4f
        for (i in 0 until count) {
            val x = X0 + r.nextFloat() * (X1 - X0)
            val y = top + r.nextFloat() * (Y1 - top)
            val h = 10f + (y - top) / 40f
            cv.drawLine(x, y, x - h * 0.3f, y - h, line)
            cv.drawLine(x, y, x + h * 0.1f, y - h * 1.2f, line)
            cv.drawLine(x, y, x + h * 0.4f, y - h * 0.9f, line)
        }
    }

    private fun flowers(top: Float, count: Int) {
        val r = Random(8)
        val cols = longArrayOf(0xFFFFFFFF, 0xFFFFE066, 0xFFFF8FB1, 0xFFB39DDB)
        for (i in 0 until count) {
            val x = X0 + r.nextFloat() * (X1 - X0)
            val y = top + r.nextFloat() * (Y1 - top)
            val sz = 4f + (y - top) / 70f
            fill.color = s(cols[r.nextInt(cols.size)])
            for (k in 0 until 5) {
                val a = k * 2 * PI / 5
                cv.drawCircle(x + (cos(a) * sz).toFloat(), y + (sin(a) * sz).toFloat(), sz * 0.7f, fill)
            }
            fill.color = s(0xFFFFC23D); cv.drawCircle(x, y, sz * 0.6f, fill)
        }
    }

    // ---------------- places ----------------

    private fun meadow(time: TimeOfDay, weather: Weather) {
        skyAll(time, weather)
        hills(HORIZON - 40f, 120f, s(0xFF9CD39A), 1)
        for (i in 0 until 9) roundTree(X0 + 60f + i * 150f + rnd.nextFloat() * 60f, HORIZON + 10f + rnd.nextFloat() * 30f, 90f + rnd.nextFloat() * 40f, s(0xFF5FAE62), s(0xFF7A5238))
        hills(HORIZON + 60f, 90f, s(0xFF78C46E), 2)
        groundGradient(HORIZON + 160f, s(0xFF4FA54C), s(0xFF6EBE62))
        // dirt path
        path.reset()
        path.moveTo(500f, HORIZON + 90f); path.lineTo(580f, HORIZON + 90f)
        path.cubicTo(640f, 1400f, 900f, 1600f, 1000f, Y1); path.lineTo(120f, Y1)
        path.cubicTo(250f, 1600f, 460f, 1400f, 500f, HORIZON + 90f); path.close()
        fill.color = s(0xFFE7CF9F); cv.drawPath(path, fill)
        grassTufts(HORIZON + 180f, s(0xFF3E8E3E), 140)
        flowers(HORIZON + 200f, 70)
    }

    private fun station(time: TimeOfDay, weather: Weather) {
        val night = time == TimeOfDay.NIGHT
        skyAll(time, weather, bottom = 1100f, sunX = 860f, sunY = 560f)
        // far city behind the tracks
        val r = Random(4)
        var x = X0
        while (x < X1) {
            val w = 70f + r.nextFloat() * 110f; val h = 120f + r.nextFloat() * 260f
            fill.color = s(0xFF6F7A96); cv.drawRect(x, 1000f - h, x + w, 1010f, fill)
            if (night) {
                fill.color = c(0xCCFFD880)
                var wy = 1000f - h + 16f
                while (wy < 990f) { var wx = x + 10f; while (wx < x + w - 14f) { if (r.nextFloat() < 0.35f) cv.drawRect(wx, wy, wx + 10f, wy + 14f, fill); wx += 22f }; wy += 30f }
            }
            x += w + 6f
        }
        // fence, tracks and gravel
        fill.color = s(0xFF8E8A86); cv.drawRect(X0, 1010f, X1, 1240f, fill)
        line.color = s(0xFF5D5A58); line.strokeWidth = 5f
        for (k in 0 until 40) { val sx = X0 + k * 36f; cv.drawLine(sx, 1080f, sx - 10f, 1180f, line) }
        line.color = s(0xFFB9C0C9); line.strokeWidth = 9f
        cv.drawLine(X0, 1095f, X1, 1095f, line); cv.drawLine(X0, 1165f, X1, 1165f, line)
        // platform
        fill.color = s(0xFF6F6A66); cv.drawRect(X0, 1240f, X1, 1270f, fill)
        groundGradient(1270f, s(0xFFD2CEC8), s(0xFFB5B0AA))
        line.color = s(0xFFA19B95); line.strokeWidth = 3f
        var ty = 1320f; var gap = 50f
        while (ty < Y1) { cv.drawLine(X0, ty, X1, ty, line); ty += gap; gap *= 1.18f }
        for (k in -8..8) cv.drawLine(540f + k * 90f, 1270f, 540f + k * 240f, Y1, line)
        // yellow safety line
        fill.color = s(0xFFF2C230); cv.drawRect(X0, 1284f, X1, 1306f, fill)
        line.color = s(0xFFD4A41A); line.strokeWidth = 3f
        var dx = X0; while (dx < X1) { cv.drawLine(dx, 1288f, dx, 1302f, line); dx += 14f }
        // roof and pillars
        for (px in floatArrayOf(110f, 970f)) {
            fill.color = s(0xFF5D6780); cv.drawRect(px - 26f, 170f, px + 26f, 1300f, fill)
            fill.color = s(0xFF7A85A0); cv.drawRect(px - 26f, 170f, px - 12f, 1300f, fill)
        }
        fill.color = s(0xFF465066); cv.drawRect(X0, Y0, X1, 190f, fill)
        fill.color = s(0xFF5B667E); cv.drawRect(X0, 150f, X1, 200f, fill)
        line.color = s(0xFF39415A); line.strokeWidth = 6f
        var bx = X0; while (bx < X1) { cv.drawLine(bx, Y0, bx + 60f, 150f, line); bx += 120f }
        // hanging sign
        line.color = s(0xFF39415A); line.strokeWidth = 5f
        cv.drawLine(400f, 200f, 400f, 300f, line); cv.drawLine(680f, 200f, 680f, 300f, line)
        fill.color = s(0xFF1F5FA8); rect.set(330f, 300f, 750f, 410f); cv.drawRoundRect(rect, 12f, 12f, fill)
        fill.color = s(0xFFFFFFFF)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mood.scenery(c(0xFFFFFFFF)); textAlign = Paint.Align.CENTER; textSize = 50f; typeface = Typeface.DEFAULT_BOLD
        }
        cv.drawText(if (lang == Lang.HINDI) "प्लेटफ़ॉर्म 1" else "PLATFORM 1", 540f, 374f, tp)
        // clock on the left pillar
        fill.color = s(0xFFFFFFFF); cv.drawCircle(110f, 520f, 62f, fill)
        line.color = s(0xFF2E3440); line.strokeWidth = 8f; cv.drawCircle(110f, 520f, 62f, line)
        line.strokeWidth = 7f; cv.drawLine(110f, 520f, 110f, 474f, line); line.strokeWidth = 5f; cv.drawLine(110f, 520f, 140f, 528f, line)
        // lamps
        for (lx in floatArrayOf(330f, 760f)) {
            line.color = s(0xFF39415A); line.strokeWidth = 4f; cv.drawLine(lx, 200f, lx, 250f, line)
            fill.color = s(0xFFE8EEF5); rect.set(lx - 70f, 250f, lx + 70f, 270f); cv.drawRoundRect(rect, 8f, 8f, fill)
            if (night) glow(lx, 270f, 360f, c(0x66FFF0C0))
        }
        // bench
        fill.color = s(0xFF2F6DB0); rect.set(780f, 1260f, 1080f, 1300f); cv.drawRoundRect(rect, 10f, 10f, fill)
        rect.set(780f, 1190f, 1080f, 1232f); cv.drawRoundRect(rect, 10f, 10f, fill)
        fill.color = s(0xFF3E4556); cv.drawRect(800f, 1300f, 816f, 1360f, fill); cv.drawRect(1040f, 1300f, 1056f, 1360f, fill)
    }

    private fun city(time: TimeOfDay, weather: Weather) {
        val night = time == TimeOfDay.NIGHT || time == TimeOfDay.EVENING
        skyAll(time, weather, bottom = 1250f)
        val r = Random(21)
        for (layer in 0..1) {
            var x = X0 - 20f
            val baseY = 1250f
            while (x < X1) {
                val w = (if (layer == 0) 90f else 150f) + r.nextFloat() * 90f
                val h = (if (layer == 0) 520f else 300f) + r.nextFloat() * (if (layer == 0) 420f else 360f)
                val col = if (layer == 0) s(0xFF98A8C8) else s(listOf(0xFFE8B4A0, 0xFFF3D9A6, 0xFFB8D4E8, 0xFFD7C2E8)[r.nextInt(4)])
                fill.color = col; cv.drawRect(x, baseY - h, x + w, baseY, fill)
                fill.color = Colors.darker(col, 0.15f); cv.drawRect(x + w - 16f, baseY - h, x + w, baseY, fill)
                // windows
                var wy = baseY - h + 26f
                while (wy < baseY - 50f) {
                    var wx = x + 14f
                    while (wx < x + w - 34f) {
                        val lit = night && r.nextFloat() < 0.55f
                        fill.color = if (lit) c(0xFFFFD98A) else Colors.darker(col, 0.28f)
                        cv.drawRect(wx, wy, wx + 18f, wy + 26f, fill)
                        wx += 32f
                    }
                    wy += 46f
                }
                x += w + (if (layer == 0) 8f else 14f)
            }
        }
        // street
        fill.color = s(0xFF545A66); cv.drawRect(X0, 1250f, X1, 1340f, fill)
        line.color = s(0xFFF4F4F4); line.strokeWidth = 8f
        var dx = X0; while (dx < X1) { cv.drawLine(dx, 1295f, dx + 60f, 1295f, line); dx += 120f }
        fill.color = s(0xFF8C8A88); cv.drawRect(X0, 1340f, X1, 1362f, fill)
        groundGradient(1362f, s(0xFFCFC6BC), s(0xFFB9AFA6))
        line.color = s(0xFFA89E94); line.strokeWidth = 3f
        var ty = 1400f; var gap = 40f
        while (ty < Y1) { cv.drawLine(X0, ty, X1, ty, line); ty += gap; gap *= 1.2f }
        for (k in -10..10) cv.drawLine(540f + k * 80f, 1362f, 540f + k * 200f, Y1, line)
        lamp(120f, 900f, 1370f, night)
        lamp(960f, 900f, 1370f, night)
    }

    private fun room(time: TimeOfDay, weather: Weather) {
        val night = time == TimeOfDay.NIGHT
        fill.color = s(0xFFF6E6D4); cv.drawRect(X0, Y0, X1, 1290f, fill)
        // wallpaper stripes
        fill.color = s(0xFFF0DCC6)
        var x = X0; while (x < X1) { cv.drawRect(x, Y0, x + 40f, 1290f, fill); x += 90f }
        // window with the sky
        val wl = 560f; val wt = 280f; val wr = 1000f; val wb = 800f
        cv.save(); cv.clipRect(wl, wt, wr, wb)
        val cols = skyColors(time, weather)
        fill.shader = LinearGradient(0f, wt, 0f, wb, cols, floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        cv.drawRect(wl, wt, wr, wb, fill); fill.shader = null
        if (weather == Weather.RAIN) {
            line.color = c(0x99D8E4F0); line.strokeWidth = 3f
            val r = Random(2)
            repeat(60) { val rx = wl + r.nextFloat() * (wr - wl); val ry = wt + r.nextFloat() * (wb - wt); cv.drawLine(rx, ry, rx - 8f, ry + 30f, line) }
        } else if (night) {
            fill.color = c(0xFFFFFFFF)
            val r = Random(6); repeat(30) { cv.drawCircle(wl + r.nextFloat() * (wr - wl), wt + r.nextFloat() * (wb - wt), 2f, fill) }
            fill.color = c(0xFFFFF6D6); cv.drawCircle(880f, 400f, 50f, fill)
        } else {
            cloud(700f, 560f, 220f, false)
        }
        // far rooftops in the window
        fill.color = mood.scenery(c(0xFF7D93B5)); cv.drawRect(wl, 700f, wl + 120f, wb, fill); cv.drawRect(wl + 140f, 650f, wl + 260f, wb, fill)
        cv.restore()
        fill.color = s(0xFFFFFFFF)
        line.color = s(0xFFB08A68); line.strokeWidth = 16f
        cv.drawRect(wl, wt, wr, wb, line)
        line.strokeWidth = 10f; cv.drawLine((wl + wr) / 2, wt, (wl + wr) / 2, wb, line); cv.drawLine(wl, (wt + wb) / 2, wr, (wt + wb) / 2, line)
        // curtains
        fill.color = s(0xFFF48FB1)
        path.reset(); path.moveTo(wl - 60f, wt - 40f); path.lineTo(wl + 50f, wt - 40f); path.quadTo(wl + 10f, 560f, wl + 40f, wb + 60f); path.lineTo(wl - 60f, wb + 60f); path.close(); cv.drawPath(path, fill)
        path.reset(); path.moveTo(wr + 60f, wt - 40f); path.lineTo(wr - 50f, wt - 40f); path.quadTo(wr - 10f, 560f, wr - 40f, wb + 60f); path.lineTo(wr + 60f, wb + 60f); path.close(); cv.drawPath(path, fill)
        fill.color = s(0xFFC86A8C); cv.drawRect(wl - 80f, wt - 52f, wr + 80f, wt - 34f, fill)
        // shelf with books
        fill.color = s(0xFFB08A68); cv.drawRect(40f, 520f, 420f, 540f, fill)
        val bc = longArrayOf(0xFFE57373, 0xFF64B5F6, 0xFFFFD54F, 0xFF81C784, 0xFFBA68C8, 0xFFFF8A65)
        var bxx = 60f
        for (i in 0 until 9) { val h = 70f + (i * 37 % 40); fill.color = s(bc[i % bc.size]); cv.drawRect(bxx, 520f - h, bxx + 30f, 520f, fill); bxx += 36f }
        // poster
        fill.color = s(0xFFFFFFFF); rect.set(120f, 700f, 360f, 960f); cv.drawRect(rect, fill)
        fill.color = s(0xFF90CAF9); rect.set(136f, 716f, 344f, 944f); cv.drawRect(rect, fill)
        fill.color = s(0xFFFFEB3B); cv.drawCircle(240f, 800f, 40f, fill)
        fill.color = s(0xFF66BB6A); path.reset(); path.moveTo(136f, 944f); path.lineTo(220f, 850f); path.lineTo(290f, 910f); path.lineTo(344f, 870f); path.lineTo(344f, 944f); path.close(); cv.drawPath(path, fill)
        // floor
        fill.color = s(0xFFB98A60); cv.drawRect(X0, 1290f, X1, Y1, fill)
        fill.color = s(0xFF8C6240); cv.drawRect(X0, 1280f, X1, 1300f, fill)
        line.color = s(0xFFA0744C); line.strokeWidth = 4f
        var ty = 1350f; var gap = 60f
        while (ty < Y1) { cv.drawLine(X0, ty, X1, ty, line); ty += gap; gap *= 1.15f }
        // bed on the left
        fill.color = s(0xFF9C6B48); cv.drawRect(-60f, 1020f, 40f, 1360f, fill)
        fill.color = s(0xFFFFFFFF); rect.set(-80f, 1120f, 300f, 1300f); cv.drawRoundRect(rect, 30f, 30f, fill)
        fill.color = s(0xFF7986CB); rect.set(-80f, 1160f, 330f, 1330f); cv.drawRoundRect(rect, 30f, 30f, fill)
        fill.color = s(0xFF9FA8DA); rect.set(-80f, 1160f, 330f, 1200f); cv.drawRoundRect(rect, 20f, 20f, fill)
        // rug
        fill.color = s(0xFFE8A0B4); rect.set(260f, 1530f, 820f, 1660f); cv.drawOval(rect, fill)
        fill.color = s(0xFFF4C4D2); rect.set(310f, 1550f, 770f, 1640f); cv.drawOval(rect, fill)
        if (night) {
            // warm lamp light
            fill.color = s(0xFF8D6E63); cv.drawRect(940f, 1080f, 1020f, 1290f, fill)
            fill.color = c(0xFFFFE0A0); path.reset(); path.moveTo(920f, 1080f); path.lineTo(1040f, 1080f); path.lineTo(1010f, 1000f); path.lineTo(950f, 1000f); path.close(); cv.drawPath(path, fill)
            glow(980f, 1060f, 520f, c(0x55FFC870))
        }
    }

    private fun forest(time: TimeOfDay, weather: Weather) {
        skyAll(time, weather)
        val r = Random(9)
        for (i in 0 until 16) pine(X0 + i * 85f + r.nextFloat() * 30f, HORIZON + 40f, 300f + r.nextFloat() * 160f, s(0xFF7FB08E))
        hills(HORIZON + 40f, 40f, s(0xFF6FA57C), 3)
        for (i in 0 until 10) pine(X0 + i * 140f + r.nextFloat() * 60f, HORIZON + 140f, 420f + r.nextFloat() * 200f, s(0xFF4E8A62))
        groundGradient(HORIZON + 150f, s(0xFF3E7A3E), s(0xFF5B9A50))
        // big trees framing the picture
        for ((tx, w) in listOf(-40f to 150f, 1120f to 160f)) {
            fill.color = s(0xFF5A3D2B); cv.drawRect(tx - w / 2, Y0, tx + w / 2, 1460f, fill)
            fill.color = s(0xFF6E4C36); cv.drawRect(tx - w / 2 + 20f, Y0, tx - w / 2 + 50f, 1460f, fill)
        }
        fill.color = s(0xFF2F6B3F)
        for (i in 0 until 14) cv.drawCircle(X0 + i * 100f, Y0 + 40f + (i % 3) * 50f, 150f, fill)
        fill.color = s(0xFF3E8250)
        for (i in 0 until 12) cv.drawCircle(X0 + 50f + i * 110f, Y0 + 120f + (i % 2) * 60f, 100f, fill)
        if (time == TimeOfDay.DAY && weather == Weather.CLEAR) {
            // light rays through the leaves
            fill.color = c(0x22FFFDE0)
            for (k in 0 until 4) {
                val x0 = 200f + k * 220f
                path.reset(); path.moveTo(x0, Y0); path.lineTo(x0 + 70f, Y0); path.lineTo(x0 + 300f, 1500f); path.lineTo(x0 + 150f, 1500f); path.close()
                cv.drawPath(path, fill)
            }
        }
        grassTufts(HORIZON + 200f, s(0xFF2E6A2E), 160)
        flowers(HORIZON + 260f, 30)
    }

    private fun sea(time: TimeOfDay, weather: Weather) {
        val hz = 1060f
        skyAll(time, weather, bottom = hz)
        // island
        fill.color = s(0xFF5E8F7A)
        path.reset(); path.moveTo(60f, hz); path.quadTo(180f, hz - 110f, 330f, hz); path.close(); cv.drawPath(path, fill)
        fill.shader = LinearGradient(0f, hz, 0f, 1380f, s(0xFF2F7FC8), s(0xFF7FD0EE), Shader.TileMode.CLAMP)
        cv.drawRect(X0, hz, X1, 1380f, fill); fill.shader = null
        // light path on the water
        val lightX = if (time == TimeOfDay.EVENING) 300f else 820f
        fill.color = if (time == TimeOfDay.NIGHT) c(0x55FFF6D6) else c(0x66FFFFFF)
        var y = hz + 10f; var k = 0
        while (y < 1370f) { val w = 30f + (y - hz) * 0.35f; rect.set(lightX - w, y, lightX + w, y + 6f); cv.drawRoundRect(rect, 3f, 3f, fill); y += 18f + k * 1.2f; k++ }
        // wave lines
        line.color = c(0x66FFFFFF); line.strokeWidth = 4f
        val r = Random(7)
        repeat(40) {
            val wx = X0 + r.nextFloat() * (X1 - X0); val wy = hz + 20f + r.nextFloat() * 300f
            val wl = 20f + (wy - hz) * 0.2f
            cv.drawLine(wx, wy, wx + wl, wy, line)
        }
        // beach
        groundGradient(1380f, s(0xFFEED8A8), s(0xFFF6E4BA))
        fill.color = c(0xDDFFFFFF)
        path.reset(); path.moveTo(X0, 1370f)
        var x = X0; var up = true
        while (x < X1) { path.quadTo(x + 45f, if (up) 1350f else 1400f, x + 90f, 1378f); x += 90f; up = !up }
        path.lineTo(X1, 1400f); path.lineTo(X0, 1400f); path.close(); cv.drawPath(path, fill)
        // shells and a starfish
        fill.color = s(0xFFFFB0A0)
        repeat(12) { cv.drawCircle(X0 + r.nextFloat() * (X1 - X0), 1500f + r.nextFloat() * 420f, 6f + r.nextFloat() * 6f, fill) }
        fill.color = s(0xFFFF8A65)
        path.reset()
        for (i in 0 until 10) {
            val a = -PI / 2 + i * PI / 5; val rr = if (i % 2 == 0) 34f else 14f
            val px = 900f + (cos(a) * rr).toFloat(); val py = 1700f + (sin(a) * rr).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close(); cv.drawPath(path, fill)
    }

    private fun mountains(time: TimeOfDay, weather: Weather) {
        skyAll(time, weather)
        mountainRange(HORIZON - 60f, 520f, s(0xFF9DB0D8), 1, snow = true)
        mountainRange(HORIZON + 20f, 380f, s(0xFF7C95C4), 2, snow = true)
        hills(HORIZON + 120f, 110f, s(0xFF74B86C), 4)
        groundGradient(HORIZON + 220f, s(0xFF4E9E4C), s(0xFF6BB863))
        for (i in 0 until 5) pine(X0 + 80f + i * 280f, HORIZON + 230f, 200f, s(0xFF3F7D4F))
        // rocks
        fill.color = s(0xFF9E9A94)
        rect.set(780f, 1440f, 980f, 1540f); cv.drawOval(rect, fill)
        fill.color = s(0xFFBDB8B0); rect.set(800f, 1448f, 920f, 1500f); cv.drawOval(rect, fill)
        grassTufts(HORIZON + 260f, s(0xFF3C8A3C), 120)
        flowers(HORIZON + 300f, 40)
    }

    private fun mountainRange(base: Float, height: Float, color: Int, seed: Int, snow: Boolean) {
        val r = Random(seed * 5)
        var x = X0 - 200f
        while (x < X1) {
            val w = 380f + r.nextFloat() * 260f
            val h = height * (0.6f + r.nextFloat() * 0.4f)
            val peakX = x + w / 2
            path.reset(); path.moveTo(x, base); path.lineTo(peakX, base - h); path.lineTo(x + w, base); path.close()
            fill.color = color; cv.drawPath(path, fill)
            // shaded side
            path.reset(); path.moveTo(peakX, base - h); path.lineTo(x + w, base); path.lineTo(peakX + w * 0.1f, base); path.close()
            fill.color = Colors.darker(color, 0.12f); cv.drawPath(path, fill)
            if (snow) {
                val sh = h * 0.28f
                path.reset(); path.moveTo(peakX, base - h)
                path.lineTo(peakX + w / 2 * sh / h, base - h + sh)
                path.lineTo(peakX + 20f, base - h + sh * 0.75f); path.lineTo(peakX - 10f, base - h + sh); path.lineTo(peakX - 30f, base - h + sh * 0.7f)
                path.lineTo(peakX - w / 2 * sh / h, base - h + sh); path.close()
                fill.color = s(0xFFF8FBFF); cv.drawPath(path, fill)
            }
            x += w * 0.7f
        }
    }

    private fun sky(time: TimeOfDay, weather: Weather) {
        skyGradient(time, weather, Y1)
        when (time) {
            TimeOfDay.NIGHT -> { stars(Y1); moon(800f, 360f) }
            TimeOfDay.EVENING -> sun(260f, 1500f, 180f, c(0xFFFFE0A0), c(0xFFFF8A50))
            TimeOfDay.DAY -> sun(820f, 300f, 90f, c(0xFFFFFFF0), c(0xFFFFF2B0))
        }
        val dark = weather == Weather.RAIN
        val r = Random(12)
        repeat(6) { cloud(X0 + r.nextFloat() * (X1 - X0), 200f + r.nextFloat() * 900f, 200f + r.nextFloat() * 200f, dark) }
        // a sea of clouds below
        for (row in 0..2) {
            var x = X0 - 60f
            while (x < X1 + 60f) {
                cloud(x, 1560f + row * 140f, 360f, dark)
                x += 260f
            }
        }
    }

    private fun school(time: TimeOfDay, weather: Weather) {
        val night = time == TimeOfDay.NIGHT
        fill.color = s(0xFFF4EBDD); cv.drawRect(X0, Y0, X1, 1300f, fill)
        fill.color = s(0xFFE4D4BC); cv.drawRect(X0, 1080f, X1, 1300f, fill)
        // chalkboard
        fill.color = s(0xFF8C6240); rect.set(110f, 240f, 970f, 800f); cv.drawRect(rect, fill)
        fill.color = s(0xFF2E5E4A); rect.set(130f, 260f, 950f, 780f); cv.drawRect(rect, fill)
        line.color = Colors.alpha(s(0xFFF4F4F4), 210); line.strokeWidth = 6f
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = line.color; textSize = 70f; typeface = Typeface.create("casual", Typeface.BOLD)
        }
        cv.drawText(if (lang == Lang.HINDI) "आज का पाठ" else "Today's lesson", 180f, 360f, tp)
        cv.drawLine(180f, 400f, 640f, 400f, line)
        tp.textSize = 60f
        cv.drawText("2 + 3 = 5", 200f, 500f, tp)
        cv.drawText("A  B  C", 200f, 600f, tp)
        // a little chalk star and sun
        cv.drawCircle(800f, 520f, 60f, line)
        for (k in 0 until 8) { val a = k * PI / 4; cv.drawLine(800f + (cos(a) * 80).toFloat(), 520f + (sin(a) * 80).toFloat(), 800f + (cos(a) * 110).toFloat(), 520f + (sin(a) * 110).toFloat(), line) }
        fill.color = s(0xFF7A5236); cv.drawRect(130f, 780f, 950f, 800f, fill)
        // clock
        fill.color = s(0xFFFFFFFF); cv.drawCircle(540f, 130f, 60f, fill)
        line.color = s(0xFF2E3440); line.strokeWidth = 8f; cv.drawCircle(540f, 130f, 60f, line)
        line.strokeWidth = 6f; cv.drawLine(540f, 130f, 540f, 90f, line); cv.drawLine(540f, 130f, 570f, 140f, line)
        // window strip on the right
        val cols = skyColors(time, weather)
        fill.shader = LinearGradient(0f, 880f, 0f, 1060f, cols, floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        cv.drawRect(X0, 880f, X1, 1060f, fill); fill.shader = null
        line.color = s(0xFFB0A090); line.strokeWidth = 12f
        cv.drawRect(X0, 880f, X1, 1060f, line)
        var wx = X0 + 160f; while (wx < X1) { cv.drawLine(wx, 880f, wx, 1060f, line); wx += 220f }
        // floor
        fill.color = s(0xFFC49A6C); cv.drawRect(X0, 1300f, X1, Y1, fill)
        line.color = s(0xFFAA8256); line.strokeWidth = 4f
        var ty = 1350f; var gap = 60f
        while (ty < Y1) { cv.drawLine(X0, ty, X1, ty, line); ty += gap; gap *= 1.15f }
        // desks
        for ((dx, dy, sc) in listOf(Triple(140f, 1330f, 0.8f), Triple(940f, 1330f, 0.8f), Triple(-20f, 1600f, 1.1f), Triple(1100f, 1600f, 1.1f))) {
            fill.color = s(0xFFD8A86A); rect.set(dx - 120f * sc, dy - 20f * sc, dx + 120f * sc, dy + 14f * sc); cv.drawRect(rect, fill)
            fill.color = s(0xFF7E8A99); cv.drawRect(dx - 100f * sc, dy + 14f * sc, dx - 88f * sc, dy + 150f * sc, fill); cv.drawRect(dx + 88f * sc, dy + 14f * sc, dx + 100f * sc, dy + 150f * sc, fill)
        }
        if (night) glow(540f, 200f, 700f, c(0x33FFE8B0))
    }
}
