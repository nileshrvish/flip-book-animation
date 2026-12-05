package com.flipbookstudio.app

import com.flipbookstudio.app.ai.StyleFilter
import com.flipbookstudio.app.ai.Stylize
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Applies every filter to a PPM picture given in STYLIZE_INPUT. */
class StylizeTest {
    @Test
    fun filtersPicture() {
        val input = System.getenv("STYLIZE_INPUT")?.let { File(it) }
        assumeTrue(input != null && input.exists())
        val bytes = input!!.readBytes()
        // P6 header: "P6\n<w> <h>\n255\n"
        var pos = 0; val fields = mutableListOf<String>()
        while (fields.size < 4) {
            val sb = StringBuilder()
            while (bytes[pos].toInt().toChar().isWhitespace()) pos++
            while (!bytes[pos].toInt().toChar().isWhitespace()) sb.append(bytes[pos++].toInt().toChar())
            fields += sb.toString()
        }
        pos++
        val w = fields[1].toInt(); val h = fields[2].toInt()
        val px = IntArray(w * h) { i ->
            val o = pos + i * 3
            (0xFF shl 24) or ((bytes[o].toInt() and 255) shl 16) or ((bytes[o + 1].toInt() and 255) shl 8) or (bytes[o + 2].toInt() and 255)
        }
        val out = File(System.getProperty("user.dir"), "build/ai-preview/filters").apply { mkdirs() }
        for (f in StyleFilter.values()) {
            val t0 = System.nanoTime()
            val r = Stylize.apply(f, px, w, h, 5)
            println("FILTER $f %.0f ms".format((System.nanoTime() - t0) / 1e6))
            File(out, "${f.name}.ppm").outputStream().buffered().use { o ->
                o.write("P6\n$w $h\n255\n".toByteArray())
                for (c in r) { o.write(c shr 16 and 255); o.write(c shr 8 and 255); o.write(c and 255) }
            }
        }
    }
}
