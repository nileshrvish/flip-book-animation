package com.flipbookstudio.app.anime

import android.graphics.Color

/** Small colour helpers for the cartoon engine. */
object Colors {
    fun c(v: Long): Int = v.toInt()

    fun mix(a: Int, b: Int, f: Float): Int {
        val g = f.coerceIn(0f, 1f)
        return Color.argb(
            Color.alpha(a),
            (Color.red(a) + (Color.red(b) - Color.red(a)) * g).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * g).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * g).toInt(),
        )
    }

    fun alpha(col: Int, a: Int): Int = (col and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)

    fun darker(col: Int, f: Float = 0.2f) = mix(col, Color.BLACK, f)
    fun lighter(col: Int, f: Float = 0.3f) = mix(col, Color.WHITE, f)
}

/** How light and weather colour everything: scenery gets the full effect, characters a softer one. */
class Mood(val time: TimeOfDay, val weather: Weather, val indoor: Boolean) {
    fun scenery(col: Int): Int {
        var r = col
        when (time) {
            TimeOfDay.NIGHT -> r = if (indoor) Colors.mix(r, Colors.c(0xFF3A3460), 0.38f) else Colors.mix(r, Colors.c(0xFF141B45), 0.58f)
            TimeOfDay.EVENING -> r = Colors.mix(r, Colors.c(0xFFC0607A), 0.22f)
            TimeOfDay.DAY -> {}
        }
        if (weather == Weather.RAIN && !indoor) r = Colors.mix(r, Colors.c(0xFF5F6B7C), 0.32f)
        if (weather == Weather.FOG && !indoor) r = Colors.mix(r, Colors.c(0xFFD8DEE6), 0.28f)
        return r
    }

    fun character(col: Int): Int {
        var r = col
        when (time) {
            TimeOfDay.NIGHT -> r = Colors.mix(r, Colors.c(0xFF2C3770), if (indoor) 0.12f else 0.22f)
            TimeOfDay.EVENING -> r = Colors.mix(r, Colors.c(0xFFFF8A6A), 0.12f)
            TimeOfDay.DAY -> {}
        }
        if (weather == Weather.RAIN && !indoor) r = Colors.mix(r, Colors.c(0xFF6A7890), 0.14f)
        return r
    }
}
