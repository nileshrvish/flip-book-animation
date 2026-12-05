package com.flipbookstudio.app

import com.flipbookstudio.app.ai.ClipTokenizer
import com.flipbookstudio.app.ai.LcmPipeline
import org.junit.Assert.assertArrayEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Runs the on-phone image pipeline on the computer. Needs AI_MODEL_DIR (the downloaded model folder). */
class LcmPipelineTest {
    private val dir = System.getenv("AI_MODEL_DIR")?.let { File(it) }
    private val outDir = File(System.getProperty("user.dir"), "build/ai-preview").apply { mkdirs() }

    @Test
    fun tokenizesLikeClip() {
        assumeTrue(dir != null && File(dir, "vocab.json").exists())
        val tok = ClipTokenizer(File(dir, "vocab.json"), File(dir, "merges.txt"))
        val ids = tok.encode("anime style illustration, a girl with short purple hair and green eyes in a pink school uniform")
        // reference ids from the Python CLIP tokenizer
        assertArrayEquals(intArrayOf(49406, 6469, 1844, 6052, 267, 320, 1611, 593, 3005, 5496, 2225, 537), ids.copyOf(12))
        assertArrayEquals(intArrayOf(49407, 49407), ids.copyOfRange(75, 77))
    }

    @Test
    fun makesPictures() {
        assumeTrue(dir != null && File(dir, LcmPipeline.UNET_FILE).exists())
        val prompts = listOf(
            "anime key visual, 2d cel shading, clean lineart, vibrant colors, a girl with short purple hair and green eyes in a pink school uniform, looking scared, on an empty railway station platform at night, flickering lights",
            "anime key visual, 2d cel shading, clean lineart, vibrant colors, a little boy with brown spiky hair in a green hoodie, happy, flying over snowy mountains at sunset, clouds",
        )
        val w = 448; val h = 768
        val t0 = System.nanoTime()
        LcmPipeline(dir!!, 4).generate(prompts, w, h, 4, listOf(7L, 8L), { p, m -> println("AI %.2f %s".format(p, m)) }) { i, px ->
            // plain PPM: no desktop image classes in Android unit tests
            File(outDir, "scene$i.ppm").outputStream().buffered().use { o ->
                o.write("P6\n$w $h\n255\n".toByteArray())
                for (c in px) { o.write(c shr 16 and 255); o.write(c shr 8 and 255); o.write(c and 255) }
            }
        }
        println("AI total %.1f s".format((System.nanoTime() - t0) / 1e9))
    }
}
