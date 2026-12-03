package com.flipbookstudio.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/** Canvas size of every frame: 9:16 vertical, the size Instagram Reels and YouTube Shorts expect. */
const val FRAME_W = 1080
const val FRAME_H = 1920

/** Default "paper" colour of a new frame. The eraser paints this colour. */
const val PAPER_COLOR = 0xFFFFFDF6.toInt()

/** Settings for one voiceover language. */
class VoiceSettings(
    var script: String = "",
    var voiceId: Int,
    var speed: Float = 1.0f,
    /** Key of the settings that produced the saved audio file; empty when none was made. */
    var generatedKey: String = "",
) {
    fun key() = "$voiceId|$speed|${script.trim()}"
    fun isGeneratedUpToDate() = generatedKey.isNotEmpty() && generatedKey == key()

    fun toJson() = JSONObject().apply {
        put("script", script); put("voiceId", voiceId); put("speed", speed.toDouble())
        put("generatedKey", generatedKey)
    }

    companion object {
        fun fromJson(o: JSONObject?, defaultVoice: Int) = VoiceSettings(
            script = o?.optString("script", "") ?: "",
            voiceId = o?.optInt("voiceId", defaultVoice) ?: defaultVoice,
            speed = (o?.optDouble("speed", 1.0) ?: 1.0).toFloat(),
            generatedKey = o?.optString("generatedKey", "") ?: "",
        )
    }
}

/**
 * A flipbook project is a folder holding one PNG per frame and project.json
 * with the frame order, the playback speed and the two voiceover scripts.
 */
class Project(val dir: File) {
    val name: String get() = dir.name
    val frames = mutableListOf<String>()
    var fps = 8
    /** When a voiceover is used: repeat the animation until the voice ends. */
    var loopToVoice = true
    /** Without a voiceover: how many times the animation plays in the video. */
    var repeat = 3
    var english = VoiceSettings(voiceId = Voices.ENGLISH.first().id)
    var hindi = VoiceSettings(voiceId = Voices.HINDI.first().id)

    private val metaFile get() = File(dir, "project.json")

    fun frameFile(id: String) = File(dir, "$id.png")
    fun voiceFile(lang: Lang) = File(dir, "voice_${lang.code}.wav")
    fun voice(lang: Lang) = if (lang == Lang.ENGLISH) english else hindi

    fun load(): Project {
        if (!metaFile.exists()) return this
        val o = JSONObject(metaFile.readText())
        frames.clear()
        val arr = o.optJSONArray("frames") ?: JSONArray()
        for (i in 0 until arr.length()) frames += arr.getString(i)
        frames.retainAll { frameFile(it).exists() }
        fps = o.optInt("fps", 8).coerceIn(1, 30)
        loopToVoice = o.optBoolean("loopToVoice", true)
        repeat = o.optInt("repeat", 3).coerceIn(1, 20)
        english = VoiceSettings.fromJson(o.optJSONObject("english"), Voices.ENGLISH.first().id)
        hindi = VoiceSettings.fromJson(o.optJSONObject("hindi"), Voices.HINDI.first().id)
        return this
    }

    fun save() {
        dir.mkdirs()
        val o = JSONObject()
        o.put("frames", JSONArray(frames))
        o.put("fps", fps)
        o.put("loopToVoice", loopToVoice)
        o.put("repeat", repeat)
        o.put("english", english.toJson())
        o.put("hindi", hindi.toJson())
        val tmp = File(dir, "project.json.tmp")
        tmp.writeText(o.toString(2))
        tmp.renameTo(metaFile)
    }

    fun newFrameId(): String = UUID.randomUUID().toString().substring(0, 12)

    fun writeFrame(id: String, bitmap: Bitmap) {
        val tmp = File(dir, "$id.tmp")
        FileOutputStream(tmp).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        tmp.renameTo(frameFile(id))
    }

    /** Full-size, mutable copy of a frame (blank paper if the file is missing). */
    fun readFrame(id: String): Bitmap {
        val f = frameFile(id)
        val opts = BitmapFactory.Options().apply { inMutable = true }
        val b = if (f.exists()) BitmapFactory.decodeFile(f.absolutePath, opts) else null
        if (b != null && b.width == FRAME_W && b.height == FRAME_H) return b
        return blankFrame().also { if (b != null) Canvas(it).drawBitmap(b, null, android.graphics.Rect(0, 0, FRAME_W, FRAME_H), null) }
    }

    fun readFrameSampled(id: String, sample: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(frameFile(id).absolutePath, opts)
    }

    fun addBlankFrame(at: Int): String {
        val id = newFrameId()
        writeFrame(id, blankFrame())
        frames.add(at.coerceIn(0, frames.size), id)
        return id
    }

    fun duplicateFrame(index: Int): String {
        val id = newFrameId()
        frameFile(frames[index]).copyTo(frameFile(id), overwrite = true)
        frames.add(index + 1, id)
        return id
    }

    fun deleteFrame(index: Int) {
        val id = frames.removeAt(index)
        frameFile(id).delete()
    }

    companion object {
        fun root(ctx: Context) = File(ctx.filesDir, "projects").apply { mkdirs() }

        fun blankFrame(): Bitmap =
            Bitmap.createBitmap(FRAME_W, FRAME_H, Bitmap.Config.ARGB_8888).apply { eraseColor(PAPER_COLOR) }

        fun list(ctx: Context): List<Project> =
            (root(ctx).listFiles() ?: emptyArray())
                .filter { it.isDirectory }
                .sortedByDescending { File(it, "project.json").lastModified() }
                .map { Project(it).load() }

        fun open(ctx: Context, name: String) = Project(File(root(ctx), name)).load()

        /** Like [create], but adds " 2", " 3"… when the name is already used. */
        fun createUnique(ctx: Context, rawName: String): Project {
            val base = rawName.trim().ifEmpty { "Auto video" }
            create(ctx, base)?.let { return it }
            for (n in 2..999) create(ctx, "$base $n")?.let { return it }
            error("Could not create a project")
        }

        /** Makes a new project with one blank frame. Returns null if the name is taken or invalid. */
        fun create(ctx: Context, rawName: String): Project? {
            val name = rawName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_").take(60)
            if (name.isEmpty() || name.startsWith(".")) return null
            val dir = File(root(ctx), name)
            if (dir.exists()) return null
            val p = Project(dir)
            dir.mkdirs()
            p.addBlankFrame(0)
            p.save()
            return p
        }
    }
}
