package com.flipbookstudio.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class AutoFlipbookTest {

    private val outDir = File(System.getProperty("user.dir"), "build/auto-preview").apply { mkdirs() }

    @Test
    fun splitsScriptIntoSentences() {
        val s = AutoDirector.splitScript("Hello friends! Today we learn one trick.\n\nनमस्ते दोस्तों। आज हम सीखेंगे।  ...")
        assertEquals(listOf("Hello friends!", "Today we learn one trick.", "नमस्ते दोस्तों।", "आज हम सीखेंगे।"), s)
    }

    @Test
    fun picksMatchingDoodles() {
        val picks = Doodles.pickFor(listOf(
            "The sun comes up every morning.", "Save money every month.", "सुबह की चाय सबसे अच्छी है।",
            "दोस्तों, पैसे बचाओ।", "Read one book a week.", "Blah blah.", "Blah blah again.",
            "Here is one simple trick to save money every month.", "Watch this ball bounce all the way home.",
            "नमस्ते दोस्तों! आज हम एक मजेदार कहानी देखेंगे।",
        )).map { it.name }
        assertEquals("sun", picks[0])
        assertEquals("money", picks[1])
        assertEquals("cup", picks[2])
        assertEquals("money", picks[3])        // पैसे is specific, दोस्तों is generic
        assertEquals("book", picks[4])
        assertTrue(picks[5] != picks[6])       // fallbacks do not repeat
        assertEquals("money", picks[7])        // "simple" is only a hint word
        assertEquals("ball", picks[8])         // "watch" is only a hint word
        assertEquals("book", picks[9])         // कहानी (story) beats आज (today), मजेदार (fun), देखेंगे (will watch)
    }

    @Test
    fun rendersPreviewPages() {
        fun scenes(lang: Lang, sentences: List<String>): Pair<List<Scene>, Double> {
            val starts = mutableListOf<Double>(); val durs = mutableListOf<Double>()
            var t = 0.0
            for (s in sentences) { starts += t; val d = s.length * 0.07; durs += d; t += d + 0.35 }
            return AutoDirector.buildScenes(sentences, starts, durs) to (t - 0.35)
        }
        val (en, enDur) = scenes(Lang.ENGLISH, listOf(
            "Hello friends! Welcome back to my channel.",
            "Here is one simple trick to save money every month.",
            "Watch this ball bounce all the way home.",
        ))
        val (hi, hiDur) = scenes(Lang.HINDI, listOf(
            "नमस्ते दोस्तों! आज हम एक मजेदार कहानी देखेंगे।",
            "सुबह की चाय के साथ एक किताब पढ़िए।",
        ))
        val fps = 12
        val keep = mutableListOf<Bitmap>()
        fun capture(lang: Lang, sc: List<Scene>, dur: Double, tag: String, picks: Set<Int>) {
            var count = 0
            AutoDirector.renderPages(lang, sc, dur, fps) { f, total, page ->
                count = total
                if (f in picks) {
                    val small = Bitmap.createScaledBitmap(page, FRAME_W / 3, FRAME_H / 3, true)
                    keep += small
                    File(outDir, "${tag}_%03d.png".format(f)).outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
            assertEquals(kotlin.math.ceil((0.3 + dur + 0.6) * fps).toInt(), count)
        }
        val enStart2 = (en[1].pageStart + 0.3) * fps
        capture(Lang.ENGLISH, en, enDur, "en", setOf(3, 8, 20, enStart2.toInt() + 1, enStart2.toInt() + 14, ((en[2].voiceStart + 1.0 + 0.3) * fps).toInt()))
        capture(Lang.HINDI, hi, hiDur, "hi", setOf(14, 30, ((hi[1].voiceStart + 1.5 + 0.3) * fps).toInt()))

        // contact sheet of all doodles, fully drawn
        val sheet = Bitmap.createBitmap(FRAME_W / 3 * 6, FRAME_H / 3 * 6, Bitmap.Config.ARGB_8888)
        val sc = Canvas(sheet)
        val renderer = FlipRenderer(Lang.ENGLISH)
        val page = Bitmap.createBitmap(FRAME_W, FRAME_H, Bitmap.Config.ARGB_8888)
        for ((i, d) in Doodles.all.withIndex()) {
            val s = Scene(d.name, d, FlipRenderer.ACCENTS[i % 6], 0.0, 0.0, 1.0)
            renderer.render(Canvas(page), s, 1.2, i, null)
            val x = (i % 6) * FRAME_W / 3; val y = (i / 6) * FRAME_H / 3
            sc.drawBitmap(page, null, Rect(x, y, x + FRAME_W / 3, y + FRAME_H / 3), null)
        }
        File(outDir, "doodles.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val strip = Bitmap.createBitmap(keep.size * FRAME_W / 3, FRAME_H / 3, Bitmap.Config.ARGB_8888)
        val c = Canvas(strip)
        keep.forEachIndexed { i, b -> c.drawBitmap(b, (i * FRAME_W / 3).toFloat(), 0f, null) }
        File(outDir, "pages.png").outputStream().use { strip.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
