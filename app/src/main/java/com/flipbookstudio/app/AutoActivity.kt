package com.flipbookstudio.app

import android.content.Context
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.util.concurrent.Executors

/** Script in, finished Reel / Short out: voice, pages, sync and export are all automatic. */
class AutoActivity : AppCompatActivity() {

    private class ScriptBox(val root: View, lang: Lang, ctx: Context) {
        val script: TextInputEditText = root.findViewById(R.id.script)
        val voice: Spinner = root.findViewById(R.id.voice)
        val voices = Voices.forLang(lang)

        init {
            val en = lang == Lang.ENGLISH
            root.findViewById<TextView>(R.id.title).text = if (en) "🇬🇧 English script" else "🇮🇳 Hindi script (हिंदी)"
            root.findViewById<TextInputLayout>(R.id.scriptLayout).hint =
                if (en) "Write what the voice should say. Each sentence becomes a page."
                else "हिंदी में लिखें। हर वाक्य एक नया पेज बनेगा।"
            voice.adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, voices)
        }

        val voiceId get() = voices[voice.selectedItemPosition.coerceAtLeast(0)].id
    }

    private lateinit var name: TextInputEditText
    private lateinit var language: RadioGroup
    private lateinit var en: ScriptBox
    private lateinit var hi: ScriptBox
    private lateinit var speed: SeekBar
    private lateinit var style: RadioGroup
    private lateinit var hero: RadioGroup
    private lateinit var create: MaterialButton
    private lateinit var progress: LinearProgressIndicator
    private lateinit var status: TextView
    private lateinit var results: LinearLayout

    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var director: AutoDirector? = null
    @Volatile private var exporter: VideoExporter? = null
    @Volatile private var cancelled = false
    private var running = false

    private val prefs by lazy { getSharedPreferences("auto", MODE_PRIVATE) }

    private val picturesDir by lazy { java.io.File(filesDir, "story-pictures") }

    private fun pictureFiles(): List<java.io.File> =
        picturesDir.listFiles { f -> f.name.endsWith(".jpg") }?.sortedBy { it.name } ?: emptyList()

    private val pickPictures = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia(60)
    ) { uris -> if (uris.isNotEmpty()) savePictures(uris) }

    /** Copies the chosen pictures into the app, so they stay available. */
    private fun savePictures(uris: List<android.net.Uri>) {
        findViewById<TextView>(R.id.picturesInfo).text = "Saving ${uris.size} pictures…"
        worker.execute {
            picturesDir.deleteRecursively(); picturesDir.mkdirs()
            var ok = 0
            for ((i, uri) in uris.withIndex()) {
                runCatching {
                    val tmp = java.io.File(cacheDir, "pick.tmp")
                    contentResolver.openInputStream(uri)!!.use { inp -> tmp.outputStream().use { inp.copyTo(it) } }
                    val b = com.flipbookstudio.app.anime.StoryPictures.loadCover(tmp, 1188, 2112)
                    java.io.File(picturesDir, "%03d.jpg".format(i)).outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
                    b.recycle(); tmp.delete()
                    ok++
                }
            }
            runOnUiThread { showPictures(); if (ok < uris.size) Toast.makeText(this, "${uris.size - ok} pictures could not be read", Toast.LENGTH_LONG).show() }
        }
    }

    private fun showPictures() {
        val n = pictureFiles().size
        findViewById<TextView>(R.id.picturesInfo).text = if (n == 0)
            "Pick one picture for each sentence, in the order of the story (portrait 9:16 looks best). If there are fewer pictures than sentences, they repeat."
        else "$n pictures chosen. Sentence 1 uses picture 1, sentence 2 uses picture 2, and so on."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_auto)
        title = "✨ Auto video from script"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        name = findViewById(R.id.name)
        language = findViewById(R.id.language)
        en = ScriptBox(findViewById(R.id.english), Lang.ENGLISH, this)
        hi = ScriptBox(findViewById(R.id.hindi), Lang.HINDI, this)
        speed = findViewById(R.id.speed)
        style = findViewById(R.id.style)
        hero = findViewById(R.id.hero)
        create = findViewById(R.id.create)
        progress = findViewById(R.id.progress)
        status = findViewById(R.id.status)
        results = findViewById(R.id.results)

        // restore the last draft
        name.setText(prefs.getString("name", ""))
        en.script.setText(prefs.getString("en", ""))
        hi.script.setText(prefs.getString("hi", ""))
        en.voice.setSelection(prefs.getInt("enVoice", 0).coerceIn(0, en.voices.size - 1))
        hi.voice.setSelection(prefs.getInt("hiVoice", 0).coerceIn(0, hi.voices.size - 1))
        language.check(when (prefs.getString("lang", "en")) { "hi" -> R.id.langHindi; "both" -> R.id.langBoth; else -> R.id.langEnglish })
        val savedStyle = prefs.getString("style", null) ?: if (prefs.getInt("fps", 12) == 8) "classic" else "anime"
        style.check(when (savedStyle) { "classic" -> R.id.styleClassic; "smooth" -> R.id.styleSmooth; "pictures" -> R.id.stylePictures; else -> R.id.styleAnime })
        findViewById<View>(R.id.pickPictures).setOnClickListener {
            pickPictures.launch(androidx.activity.result.PickVisualMediaRequest(
                androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        showPictures()
        hero.check(when (prefs.getString("hero", "auto")) { "girl" -> R.id.heroGirl; "boy" -> R.id.heroBoy; else -> R.id.heroAuto })
        style.setOnCheckedChangeListener { _, _ -> showSections() }
        speed.progress = prefs.getInt("speed", 50)

        val speedLabel = findViewById<TextView>(R.id.speedLabel)
        fun showSpeed() { speedLabel.text = "Speaking speed: %.2f×".format(0.5f + speed.progress / 100f) }
        showSpeed()
        speed.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) = showSpeed()
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        language.setOnCheckedChangeListener { _, _ -> showSections() }
        showSections()

        create.setOnClickListener { if (running) cancel() else start() }
        onBackPressedDispatcher.addCallback(this, backWhileRunning)
    }

    override fun onSupportNavigateUp(): Boolean { onBackPressedDispatcher.onBackPressed(); return true }

    private val backWhileRunning = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this@AutoActivity)
                .setTitle("Stop making the video?")
                .setMessage("The video is not finished yet. If you leave now it will be stopped.")
                .setPositiveButton("Stop and leave") { _, _ -> cancel(); isEnabled = false; finish() }
                .setNegativeButton("Keep making it", null)
                .show()
        }
    }

    override fun onPause() {
        prefs.edit()
            .putString("name", name.text.toString())
            .putString("en", en.script.text.toString())
            .putString("hi", hi.script.text.toString())
            .putInt("enVoice", en.voice.selectedItemPosition)
            .putInt("hiVoice", hi.voice.selectedItemPosition)
            .putString("lang", when (language.checkedRadioButtonId) { R.id.langHindi -> "hi"; R.id.langBoth -> "both"; else -> "en" })
            .putString("style", when (style.checkedRadioButtonId) { R.id.styleClassic -> "classic"; R.id.styleSmooth -> "smooth"; R.id.stylePictures -> "pictures"; else -> "anime" })
            .putString("hero", when (hero.checkedRadioButtonId) { R.id.heroGirl -> "girl"; R.id.heroBoy -> "boy"; else -> "auto" })
            .putInt("speed", speed.progress)
            .apply()
        super.onPause()
    }

    override fun onDestroy() {
        cancel()
        worker.shutdown()
        super.onDestroy()
    }

    private fun langs() = when (language.checkedRadioButtonId) {
        R.id.langHindi -> listOf(Lang.HINDI)
        R.id.langBoth -> listOf(Lang.ENGLISH, Lang.HINDI)
        else -> listOf(Lang.ENGLISH)
    }

    private fun anime() = style.checkedRadioButtonId == R.id.styleAnime || style.checkedRadioButtonId == R.id.stylePictures

    private fun usePictures() = style.checkedRadioButtonId == R.id.stylePictures

    private fun fps() = when (style.checkedRadioButtonId) { R.id.styleClassic -> 8; R.id.styleSmooth -> 12; else -> 24 }

    private fun box(lang: Lang) = if (lang == Lang.ENGLISH) en else hi

    private fun showSections() {
        val l = langs()
        en.root.visibility = if (Lang.ENGLISH in l) View.VISIBLE else View.GONE
        hi.root.visibility = if (Lang.HINDI in l) View.VISIBLE else View.GONE
        findViewById<View>(R.id.heroRow).visibility = if (anime() && !usePictures()) View.VISIBLE else View.GONE
        findViewById<View>(R.id.picturesRow).visibility = if (usePictures()) View.VISIBLE else View.GONE
    }

    private fun cancel() {
        cancelled = true
        director?.cancelled = true
        exporter?.cancelled = true
        if (running) status.text = "Stopping…"
    }

    private fun start() {
        val langs = langs()
        for (l in langs) if (AutoDirector.splitScript(box(l).script.text.toString()).isEmpty()) {
            Toast.makeText(this, "Write the ${l.label} script first", Toast.LENGTH_LONG).show(); return
        }
        if (usePictures() && pictureFiles().isEmpty()) {
            Toast.makeText(this, "Choose your pictures first", Toast.LENGTH_LONG).show(); return
        }
        Exports.askStoragePermissionIfNeeded(this)
        val baseName = name.text.toString().trim().ifEmpty {
            box(langs.first()).script.text.toString().trim().split(Regex("\\s+")).take(4).joinToString(" ")
        }
        val jobs = langs.map { l -> Triple(l, box(l).script.text.toString(), box(l).voiceId) }
        val sp = 0.5f + speed.progress / 100f
        val fps = fps()
        val anime = anime()
        val pictures = if (usePictures()) pictureFiles() else null
        val seed = baseName.lowercase().hashCode()
        val female = when (hero.checkedRadioButtonId) {
            R.id.heroGirl -> true
            R.id.heroBoy -> false
            else -> com.flipbookstudio.app.anime.StoryPlanner.heroIsFemale(jobs.joinToString("\n") { it.second })
        }
        running = true; cancelled = false
        backWhileRunning.isEnabled = true
        create.text = "Stop"
        results.removeAllViews()
        progress.visibility = View.VISIBLE
        progress.setProgressCompat(0, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        worker.execute {
            val made = mutableListOf<Triple<String, java.io.File, Lang>>()
            var error: Throwable? = null
            var inProgress: java.io.File? = null
            val warnings = mutableListOf<String>()
            try {
                for ((k, job) in jobs.withIndex()) {
                    val (lang, script, voiceId) = job
                    if (cancelled) throw AutoDirector.Cancelled()
                    val share = 1f / jobs.size
                    fun report(msg: String, p: Float) = runOnUiThread {
                        status.text = if (jobs.size > 1) "${lang.label} (${k + 1}/${jobs.size}) · $msg" else msg
                        progress.setProgressCompat(((k + p) * share * 1000).toInt(), true)
                    }
                    val title = if (jobs.size > 1) "$baseName (${if (lang == Lang.ENGLISH) "English" else "Hindi"})" else baseName

                    // 1. voice, sentence by sentence, and the timed scenes
                    val d = AutoDirector(this).also { director = it }
                    val (speech, scenes) = d.makeVoice(lang, script, voiceId, sp) { m, p -> report(m, 0.25f * p) }
                    director = null
                    if (cancelled) throw AutoDirector.Cancelled()

                    // 2. pages are drawn on demand and go straight into the video encoder
                    val pageCount: Int
                    val renderPage: (Int) -> android.graphics.Bitmap
                    val releasePages: () -> Unit
                    if (anime) {
                        val beats = com.flipbookstudio.app.anime.StoryPlanner.plan(scenes, script)
                        val ap = com.flipbookstudio.app.anime.AnimePages(lang, beats, speech, fps, seed, female,
                            pictures?.let { com.flipbookstudio.app.anime.StoryPictures(it) })
                        pageCount = ap.count; renderPage = ap::render; releasePages = ap::release
                    } else {
                        val fp = AutoPages(lang, scenes, speech.durationSec, fps)
                        pageCount = fp.count; renderPage = fp::render; releasePages = fp::release
                    }
                    val out = Exports.newFile(this, title, lang.code)
                    inProgress = out
                    Exports.saveTitle(out, title)
                    val coverAt = ((VideoExporter.VOICE_DELAY_SEC + minOf(2.0, scenes[0].voiceDuration)) * fps)
                        .toInt().coerceIn(0, pageCount - 1)
                    val ex = VideoExporter(pageCount, fps, 1, false) { i ->
                        renderPage(i).also { if (i == coverAt) Exports.saveCover(out, it) }
                    }.also { exporter = it }
                    try {
                        val what = if (anime) "Animating the story" else "Drawing pages"
                        ex.export(out, speech) { p -> report("$what and making the video ${(p * 100).toInt()}%", 0.25f + 0.75f * p) }
                    } finally {
                        releasePages()
                    }
                    exporter = null
                    Exports.checkVideo(out, VideoExporter.VOICE_DELAY_SEC + minOf(speech.durationSec, 3.0))?.let { problem ->
                        warnings += "${lang.label}: $problem. Please report this with the phone model and encoder “${ex.encoderName}”."
                    }
                    runCatching { Exports.saveToGallery(this, out) }
                    made += Triple(title, out, lang)
                    inProgress = null
                }
            } catch (e: Throwable) {
                error = e
                // do not leave a half-made video behind
                inProgress?.let { Exports.delete(it) }
            }
            runOnUiThread {
                running = false
                backWhileRunning.isEnabled = false
                director = null; exporter = null
                create.text = "✨ Create video automatically"
                progress.visibility = View.GONE
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                status.text = when {
                    error is AutoDirector.Cancelled || error is VideoExporter.Cancelled -> "Stopped."
                    error != null -> "Something went wrong: ${error.message}"
                    else -> "Done! It is on the home screen and in your gallery (Movies/FlipbookStudio)."
                } + warnings.joinToString("") { "\n⚠ $it" }
                for ((title, file, lang) in made) {
                    Exports.addResult(this, results, file, lang.label, title)
                    results.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                        text = "▶ Play “$title”"
                        setOnClickListener { Exports.play(this@AutoActivity, file) }
                    })
                }
            }
        }
    }
}
