package com.flipbookstudio.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import com.flipbookstudio.app.anime.Action
import com.flipbookstudio.app.anime.AnimePages
import com.flipbookstudio.app.anime.Backdrop
import com.flipbookstudio.app.anime.CharacterPainter
import com.flipbookstudio.app.anime.CharacterState
import com.flipbookstudio.app.anime.Emotion
import com.flipbookstudio.app.anime.Extra
import com.flipbookstudio.app.anime.Look
import com.flipbookstudio.app.anime.Setting
import com.flipbookstudio.app.anime.StoryPlanner
import com.flipbookstudio.app.anime.TimeOfDay
import com.flipbookstudio.app.anime.Weather
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class AnimeEngineTest {

    private val outDir = File(System.getProperty("user.dir"), "build/anime-preview").apply { mkdirs() }

    private val golu = """Once upon a time, a little boy named Golu lived in a cozy house.
Every night, Golu looked at the moon and wished to touch it.
Then a tiny bird landed on his window.
Hold on tight, we are going to the stars!
They flew over a tall mountain and a sleepy blue river.
Suddenly, a big grey cloud came and rain began to fall.
Golu felt sad and wanted to go back home.
But the brave bird smiled and said, never give up.
Soon the sun came out and the sky became bright again.
At last, Golu touched the big round moon!
The moon gave him a tiny silver star as a gift.
Golu flew back home and slept with a happy heart.
Like and subscribe for more magical stories!"""

    private val station = """It was 12:09 AM when Riya reached the old railway station.
The platform was completely empty and the lights were flickering.
Suddenly, her phone vibrated.
A message said, do not look behind you.
She slowly turned around and saw a strange shadow.
Riya ran as fast as she could."""

    private fun fakeVoice(sentences: List<String>, rate: Int = 24000): Pair<Speech, List<Scene>> {
        val starts = mutableListOf<Double>(); val durs = mutableListOf<Double>()
        var t = 0.0
        for (s in sentences) { starts += t; val d = s.length * 0.065; durs += d; t += d + 0.35 }
        val total = t - 0.35
        // syllable-like bursts while a sentence is spoken
        val samples = FloatArray((total * rate).toInt()) { i ->
            val time = i.toDouble() / rate
            val speaking = starts.indices.any { time >= starts[it] && time < starts[it] + durs[it] }
            if (!speaking) 0f else (0.3 * sin(time * 2 * Math.PI * 180) * (0.5 + 0.5 * sin(time * 2 * Math.PI * 4.5))).toFloat()
        }
        return Speech(samples, rate) to AutoDirector.buildScenes(sentences, starts, durs)
    }

    @Test
    fun plansTheStory() {
        val s = AutoDirector.splitScript(station)
        val (_, scenes) = fakeVoice(s)
        val beats = StoryPlanner.plan(scenes, station)
        beats.forEachIndexed { i, b -> println("BEAT ${i + 1}. ${b.setting} ${b.time} ${b.weather} ${b.emotion} ${b.action} ${b.shot} ${b.extra} ${b.prop?.name} | ${b.scene.text}") }
        assertEquals(Setting.STATION, beats[0].setting)
        assertEquals(TimeOfDay.NIGHT, beats[0].time)
        assertTrue(beats[2].sudden)
        assertEquals(Action.PHONE, beats[2].action)
        assertEquals(Extra.GHOST, beats[4].extra)
        assertEquals(Action.RUN, beats[5].action)
        assertTrue(StoryPlanner.heroIsFemale(station))

        val g = StoryPlanner.plan(fakeVoice(AutoDirector.splitScript(golu)).second, golu)
        g.forEachIndexed { i, b -> println("BEAT ${i + 1}. ${b.setting} ${b.time} ${b.weather} ${b.emotion} ${b.action} ${b.shot} ${b.extra} ${b.prop?.name} | ${b.scene.text}") }
        assertEquals(Setting.ROOM, g[0].setting)
        assertEquals(Weather.RAIN, g[5].weather)
        assertEquals(Emotion.SAD, g[6].emotion)
    }

    @Test
    fun rendersCharacterSheet() {
        val w = 1800; val h = 2000
        val sheet = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        c.drawColor(0xFFEFF4FA.toInt())
        val looks = listOf(Look.hero(1, true), Look.hero(2, false), Look.hero(5, true), Look.hero(8, false), Look.friend(Look.hero(1, true), 1))
        val emotions = Emotion.values()
        val actions = listOf(Action.IDLE, Action.WAVE, Action.PHONE, Action.POINT, Action.THINK, Action.SIT, Action.RUN, Action.JUMP, Action.FLY)
        for (i in 0 until 10) {
            val col = i % 5; val row = i / 5
            val p = CharacterPainter(looks[col], i)
            val s = CharacterState().apply {
                t = 2.0; clock = 0.3
                emotion = emotions[(i + row * 3) % emotions.size]
                action = actions[i % actions.size]
                mouth = if (i % 3 == 0) 0.9f else if (i % 3 == 1) 0.45f else 0f
            }
            c.save(); c.translate(180f + col * 360f, 900f + row * 1000f); c.scale(0.45f, 0.45f)
            p.draw(c, s)
            c.restore()
        }
        File(outDir, "characters.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // big face close-ups for each emotion
        val faces = Bitmap.createBitmap(1800, 900, Bitmap.Config.ARGB_8888)
        val fc = Canvas(faces); fc.drawColor(0xFFEFF4FA.toInt())
        for ((i, e) in emotions.withIndex()) {
            val p = CharacterPainter(looks[0], 3)
            val s = CharacterState().apply { t = 2.0; clock = 0.3; emotion = e; mouth = if (i % 2 == 0) 0.45f else 0f }
            fc.save(); fc.translate(100f + (i % 5) * 360f, 420f + (i / 5) * 450f + 720f * 0.5f - 280f); fc.scale(0.5f, 0.5f)
            fc.save(); fc.clipRect(-200f, -820f, 200f, -380f); p.draw(fc, s); fc.restore()
            fc.restore()
        }
        File(outDir, "faces.png").outputStream().use { faces.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun rendersBackdrops() {
        val bd = Backdrop(Lang.ENGLISH)
        val cells = Setting.values().flatMap { s -> listOf(s to TimeOfDay.DAY, s to TimeOfDay.NIGHT) }
        val cw = 270; val ch = 480
        val sheet = Bitmap.createBitmap(cw * 6, ch * 3, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        for ((i, cell) in cells.withIndex()) {
            val weather = if (i == 5) Weather.RAIN else if (i == 9) Weather.FOG else Weather.CLEAR
            val b = bd.get(cell.first, cell.second, weather)
            val col = i % 6; val row = i / 6
            if (row >= 3) break
            val src = Rect((Backdrop.MARGIN * Backdrop.SCALE).toInt(), (Backdrop.MARGIN * Backdrop.SCALE).toInt(),
                ((Backdrop.MARGIN + FRAME_W) * Backdrop.SCALE).toInt(), ((Backdrop.MARGIN + FRAME_H) * Backdrop.SCALE).toInt())
            c.drawBitmap(b, src, Rect(col * cw, row * ch, (col + 1) * cw, (row + 1) * ch), null)
        }
        File(outDir, "backdrops.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun rendersStoryFrames() {
        for ((name, script) in listOf("station" to station, "golu" to golu)) {
            val sentences = AutoDirector.splitScript(script)
            val (speech, scenes) = fakeVoice(sentences)
            val beats = StoryPlanner.plan(scenes, script)
            val fps = 24
            val pages = AnimePages(Lang.ENGLISH, beats, speech, fps, script.hashCode(), StoryPlanner.heroIsFemale(script))
            // one frame 1.2 s into every sentence, plus a frame during a cut
            val picks = beats.map { ((it.scene.voiceStart + 1.2 + 0.3) * fps).toInt() }.toMutableSet()
            picks += ((beats[1].scene.pageStart + 0.3 + 0.15) * fps).toInt()
            val keep = mutableListOf<Bitmap>()
            val t0 = System.nanoTime()
            for (f in 0 until pages.count) {
                val page = pages.render(f)
                if (f in picks) keep += Bitmap.createScaledBitmap(page, FRAME_W / 3, FRAME_H / 3, true)
            }
            val ms = (System.nanoTime() - t0) / 1e6 / pages.count
            println("ANIME $name: ${pages.count} frames, %.1f ms per frame".format(ms))
            pages.release()
            val cols = 5
            val rows = (keep.size + cols - 1) / cols
            val sheet = Bitmap.createBitmap(cols * FRAME_W / 3, rows * FRAME_H / 3, Bitmap.Config.ARGB_8888)
            val c = Canvas(sheet)
            keep.forEachIndexed { i, b -> c.drawBitmap(b, (i % cols) * FRAME_W / 3f, (i / cols) * FRAME_H / 3f, null) }
            File(outDir, "$name.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun animatesOwnPictures() {
        // stand-in "AI pictures": a few backdrops saved as JPEG, landscape-shaped to test the crop
        val dir = File(outDir, "pics").apply { deleteRecursively(); mkdirs() }
        val bd = Backdrop(Lang.ENGLISH)
        listOf(Setting.STATION to TimeOfDay.NIGHT, Setting.FOREST to TimeOfDay.DAY, Setting.SEA to TimeOfDay.EVENING).forEachIndexed { i, (st, tm) ->
            val b = bd.get(st, tm, Weather.CLEAR)
            val land = Bitmap.createBitmap(b, 0, 0, b.width, b.width * 9 / 16)
            File(dir, "%03d.jpg".format(i)).outputStream().use { land.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        }
        val sentences = AutoDirector.splitScript(station)
        val (speech, scenes) = fakeVoice(sentences)
        val beats = StoryPlanner.plan(scenes, station)
        val files = dir.listFiles()!!.sortedBy { it.name }
        val pages = AnimePages(Lang.ENGLISH, beats, speech, 24, 1, true, com.flipbookstudio.app.anime.StoryPictures(files))
        val picks = beats.map { ((it.scene.voiceStart + 1.2 + 0.3) * 24).toInt() }.toSet()
        val keep = mutableListOf<Bitmap>()
        for (f in 0 until pages.count) {
            val page = pages.render(f)
            if (f in picks) keep += Bitmap.createScaledBitmap(page, FRAME_W / 3, FRAME_H / 3, true)
        }
        pages.release()
        val sheet = Bitmap.createBitmap(keep.size * FRAME_W / 3, FRAME_H / 3, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        keep.forEachIndexed { i, b -> c.drawBitmap(b, i * FRAME_W / 3f, 0f, null) }
        File(outDir, "pictures.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun paintsAiScenesForTheStory() {
        val model = System.getenv("AI_MODEL_DIR")?.let { File(it) }
        val sentences = AutoDirector.splitScript(station)
        val (speech, scenes) = fakeVoice(sentences)
        val beats = StoryPlanner.plan(scenes, station)
        val hero = Look.hero(42, StoryPlanner.heroIsFemale(station))
        beats.forEach { b ->
            println("PROMPT short: " + com.flipbookstudio.app.ai.ScenePrompts.build(b, hero, b.scene.text, true))
        }
        println("PROMPT long: " + com.flipbookstudio.app.ai.ScenePrompts.build(beats[2], hero, beats[2].scene.text, false))
        org.junit.Assume.assumeTrue(model != null && File(model, com.flipbookstudio.app.ai.LcmPipeline.UNET_FILE).exists())
        val dir = File(outDir, "ai").apply { deleteRecursively(); mkdirs() }
        val prompts = beats.map { com.flipbookstudio.app.ai.ScenePrompts.build(it, hero, it.scene.text, true) }
        val files = beats.indices.map { File(dir, "%03d.jpg".format(it + 1)) }
        com.flipbookstudio.app.ai.LcmPipeline(model!!, 4).generate(prompts, 448, 768, 4, beats.indices.map { 42000L + it },
            { p, m -> println("AI %.2f %s".format(p, m)) }) { i, px ->
            val b = Bitmap.createBitmap(px, 448, 768, Bitmap.Config.ARGB_8888)
            val cover = com.flipbookstudio.app.anime.StoryPictures.cover(b, com.flipbookstudio.app.anime.StoryPictures.W, com.flipbookstudio.app.anime.StoryPictures.H)
            files[i].outputStream().use { cover.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        }
        val pages = AnimePages(Lang.ENGLISH, beats, speech, 24, 42, true, com.flipbookstudio.app.anime.StoryPictures(files))
        val picks = beats.map { ((it.scene.voiceStart + 1.2 + 0.3) * 24).toInt() }.toSet()
        val keep = mutableListOf<Bitmap>()
        for (f in 0 until pages.count) {
            val page = pages.render(f)
            if (f in picks) keep += Bitmap.createScaledBitmap(page, FRAME_W / 3, FRAME_H / 3, true)
        }
        pages.release()
        val sheet = Bitmap.createBitmap(keep.size * FRAME_W / 3, FRAME_H / 3, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        keep.forEachIndexed { i, b -> c.drawBitmap(b, i * FRAME_W / 3f, 0f, null) }
        File(outDir, "ai-station.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
