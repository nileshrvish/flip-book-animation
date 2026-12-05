package com.flipbookstudio.app

import com.flipbookstudio.app.ai.ArtStyle
import com.flipbookstudio.app.ai.LcmPipeline
import com.flipbookstudio.app.ai.Stylize
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Paints the same scene in every art style with the on-phone model. Needs AI_MODEL_DIR. */
class ArtStylesTest {
    /** Bilinear resize that fills [dw]×[dh] (crop to the same aspect ratio). */
    private fun resize(px: IntArray, w: Int, h: Int, dw: Int, dh: Int): IntArray {
        val s = maxOf(dw.toFloat() / w, dh.toFloat() / h)
        val ox = (w * s - dw) / 2; val oy = (h * s - dh) / 2
        return IntArray(dw * dh) { i ->
            val fx = ((i % dw + ox) / s - 0.5f).coerceIn(0f, w - 1.001f); val fy = ((i / dw + oy) / s - 0.5f).coerceIn(0f, h - 1.001f)
            val x0 = fx.toInt(); val y0 = fy.toInt(); val ax = fx - x0; val ay = fy - y0
            fun ch(c: Int, sh: Int) = (c shr sh) and 255
            fun at(x: Int, y: Int) = px[y * w + x]
            var out = 0xFF shl 24
            for (sh in intArrayOf(16, 8, 0)) {
                val v = (ch(at(x0, y0), sh) * (1 - ax) + ch(at(x0 + 1, y0), sh) * ax) * (1 - ay) +
                    (ch(at(x0, y0 + 1), sh) * (1 - ax) + ch(at(x0 + 1, y0 + 1), sh) * ax) * ay
                out = out or (v.toInt().coerceIn(0, 255) shl sh)
            }
            out
        }
    }

    @Test
    fun paintsEveryStyle() {
        val dir = System.getenv("AI_MODEL_DIR")?.let { File(it) }
        assumeTrue(dir != null && File(dir, LcmPipeline.UNET_FILE).exists())
        val out = File(System.getProperty("user.dir"), "build/ai-preview/styles").apply { mkdirs() }
        val scene = "a young girl with long black hair in a red dress and a little boy walking on a forest path at sunset, " +
            "trees, warm light, wide shot, full body"
        val styles = ArtStyle.values().toList()
        val w = 448; val h = 768
        LcmPipeline(dir!!, 4).generate(styles.map { it.short + ", " + scene }, w, h, 4, styles.indices.map { 11L + it },
            { p, m -> if (m.startsWith("Finishing")) println("STYLE $m") }) { i, px ->
            // same as the app: fill the 1188×2112 frame, then the style's filter
            val bw = 1188; val bh = 2112
            val big = resize(px, w, h, bw, bh)
            val styled = Stylize.apply(styles[i].filter, big, bw, bh, 7 + i)
            File(out, "%02d_%s.ppm".format(i, styles[i].name)).outputStream().buffered().use { o ->
                o.write("P6\n$bw $bh\n255\n".toByteArray())
                for (c in styled) { o.write(c shr 16 and 255); o.write(c shr 8 and 255); o.write(c and 255) }
            }
        }
    }
}
