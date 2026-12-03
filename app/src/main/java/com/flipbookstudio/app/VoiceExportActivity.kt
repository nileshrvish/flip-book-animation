package com.flipbookstudio.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class VoiceExportActivity : AppCompatActivity() {

    private inner class Section(root: View, val lang: Lang) {
        val script: TextInputEditText = root.findViewById(R.id.script)
        val voice: Spinner = root.findViewById(R.id.voice)
        val speed: SeekBar = root.findViewById(R.id.speed)
        val speedLabel: TextView = root.findViewById(R.id.speedLabel)
        val generate: MaterialButton = root.findViewById(R.id.generate)
        val play: MaterialButton = root.findViewById(R.id.play)
        val status: TextView = root.findViewById(R.id.status)
        val settings get() = project.voice(lang)

        init {
            val isEn = lang == Lang.ENGLISH
            root.findViewById<TextView>(R.id.title).text =
                if (isEn) "🇬🇧 English voiceover" else "🇮🇳 Hindi voiceover (हिंदी)"
            root.findViewById<TextInputLayout>(R.id.scriptLayout).hint =
                if (isEn) "What should the voice say?" else "आवाज़ क्या बोले? (हिंदी में लिखें)"
            val voices = Voices.forLang(lang)
            voice.adapter = ArrayAdapter(this@VoiceExportActivity, android.R.layout.simple_spinner_dropdown_item, voices)
            voice.setSelection(voices.indexOfFirst { it.id == settings.voiceId }.coerceAtLeast(0))
            script.setText(settings.script)
            speed.progress = ((settings.speed - 0.5f) * 100).toInt().coerceIn(0, 100)
            showSpeed()

            script.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { settings.script = s.toString(); refresh() }
            })
            voice.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    settings.voiceId = voices[pos].id; refresh()
                }
                override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
            }
            speed.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                    settings.speed = 0.5f + p / 100f; showSpeed(); refresh()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
            generate.setOnClickListener { generateVoice(lang) }
            play.setOnClickListener { togglePlay(lang) }
        }

        private fun showSpeed() { speedLabel.text = "Speaking speed: %.2f×".format(settings.speed) }

        fun showStatus() {
            val file = project.voiceFile(lang)
            status.text = when {
                settings.script.isBlank() -> "Write the text, then tap “Make voice”."
                settings.isGeneratedUpToDate() && file.exists() -> "✓ Voice ready" + (cachedDuration[lang]?.let { " · %.1fs".format(it) } ?: "")
                file.exists() -> "Text or voice changed – tap “Make voice” again (export also does it)."
                else -> "Not made yet – tap “Make voice” (export also does it)."
            }
            play.isEnabled = file.exists() && !busy
            generate.isEnabled = !busy
        }
    }

    private lateinit var project: Project
    private lateinit var en: Section
    private lateinit var hi: Section
    private lateinit var player: FlipPlayer
    private lateinit var fpsLabel: TextView
    private lateinit var audioChoice: RadioGroup
    private lateinit var loopToVoice: CheckBox
    private lateinit var repeat: SeekBar
    private lateinit var repeatLabel: TextView
    private lateinit var durationInfo: TextView
    private lateinit var exportBtn: MaterialButton
    private lateinit var progress: LinearProgressIndicator
    private lateinit var exportStatus: TextView
    private lateinit var results: LinearLayout

    private val worker = Executors.newSingleThreadExecutor()
    private val cachedDuration = mutableMapOf<Lang, Double>()
    private var media: MediaPlayer? = null
    private var playingLang: Lang? = null
    @Volatile private var busy = false
    @Volatile private var exporter: VideoExporter? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_voice_export)
        val name = intent.getStringExtra(EditorActivity.EXTRA_PROJECT) ?: run { finish(); return }
        project = Project.open(this, name)
        title = "Voice & export"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        player = FlipPlayer(findViewById<ImageView>(R.id.preview), project)
        fpsLabel = findViewById(R.id.fpsLabel)
        val fps = findViewById<SeekBar>(R.id.fps)
        fps.progress = project.fps - 1
        fps.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { project.fps = p + 1; refresh() }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        en = Section(findViewById(R.id.english), Lang.ENGLISH)
        hi = Section(findViewById(R.id.hindi), Lang.HINDI)

        audioChoice = findViewById(R.id.audioChoice)
        loopToVoice = findViewById(R.id.loopToVoice)
        repeat = findViewById(R.id.repeat)
        repeatLabel = findViewById(R.id.repeatLabel)
        durationInfo = findViewById(R.id.durationInfo)
        exportBtn = findViewById(R.id.export)
        progress = findViewById(R.id.progress)
        exportStatus = findViewById(R.id.exportStatus)
        results = findViewById(R.id.results)

        audioChoice.check(R.id.audioEnglish)
        audioChoice.setOnCheckedChangeListener { _, _ -> refresh() }
        loopToVoice.isChecked = project.loopToVoice
        loopToVoice.setOnCheckedChangeListener { _, c -> project.loopToVoice = c; refresh() }
        repeat.progress = project.repeat - 1
        repeat.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { project.repeat = p + 1; refresh() }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        exportBtn.setOnClickListener {
            val ex = exporter
            if (ex != null) { ex.cancelled = true; exportStatus.text = "Cancelling…" } else startExport()
        }

        worker.execute {
            for (lang in Lang.entries) Wav.read(project.voiceFile(lang))?.let { cachedDuration[lang] = it.durationSec }
            runOnUiThread { refresh() }
        }
        refresh()
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    override fun onResume() {
        super.onResume()
        player.reload { player.start() }
    }

    override fun onPause() {
        player.stop()
        stopPlayback()
        project.save()
        super.onPause()
    }

    override fun onDestroy() {
        exporter?.cancelled = true
        player.release()
        worker.shutdown()
        super.onDestroy()
    }

    private fun selectedLangs(): List<Lang> = when (audioChoice.checkedRadioButtonId) {
        R.id.audioEnglish -> listOf(Lang.ENGLISH)
        R.id.audioHindi -> listOf(Lang.HINDI)
        R.id.audioBoth -> listOf(Lang.ENGLISH, Lang.HINDI)
        else -> emptyList()
    }

    private fun refresh() {
        if (!::exportBtn.isInitialized) return
        val pass = project.frames.size.toFloat() / project.fps
        fpsLabel.text = "Animation speed: ${project.fps} pages/second  ·  ${project.frames.size} pages = %.1fs per pass".format(pass)
        en.showStatus(); hi.showStatus()
        val langs = selectedLangs()
        val silent = langs.isEmpty()
        loopToVoice.visibility = if (silent) View.GONE else View.VISIBLE
        repeat.visibility = if (silent) View.VISIBLE else View.GONE
        repeatLabel.visibility = repeat.visibility
        repeatLabel.text = "Play the animation ${project.repeat} time(s)"
        durationInfo.text = if (silent) {
            "Video length: %.1fs".format(pass * project.repeat)
        } else {
            langs.joinToString("\n") { lang ->
                val d = cachedDuration[lang]
                val up = project.voice(lang).isGeneratedUpToDate()
                if (d != null && up) "${lang.label}: about %.1fs".format(maxOf(pass.toDouble(), d + 0.9))
                else "${lang.label}: length is known after the voice is made"
            }
        }
        val anyLong = langs.any { (cachedDuration[it] ?: 0.0) > 175 } || (silent && pass * project.repeat > 180)
        if (anyLong) durationInfo.append("\n⚠ Reels and Shorts allow up to 3 minutes.")
        exportBtn.isEnabled = !busy || exporter != null
    }

    // ---- voice ----

    private fun section(lang: Lang) = if (lang == Lang.ENGLISH) en else hi

    private fun setBusy(b: Boolean) { busy = b; refresh() }

    private fun generateVoice(lang: Lang, then: (() -> Unit)? = null) {
        val s = section(lang)
        val settings = project.voice(lang)
        if (settings.script.isBlank()) {
            toast("Write the ${lang.label} text first"); return
        }
        stopPlayback()
        setBusy(true)
        s.status.text = "Starting the voice engine… (first time takes a few seconds)"
        val text = settings.script; val voiceId = settings.voiceId; val speed = settings.speed
        val key = settings.key()
        worker.execute {
            try {
                val speech = TtsEngine.speak(this, text, lang, voiceId, speed) { p ->
                    runOnUiThread { s.status.text = "Making ${lang.label} voice… ${(p * 100).toInt()}%" }
                }
                Wav.write(project.voiceFile(lang), speech)
                settings.generatedKey = key
                project.save()
                cachedDuration[lang] = speech.durationSec
                runOnUiThread {
                    setBusy(false)
                    if (then != null) then() else togglePlay(lang)
                }
            } catch (e: Throwable) {
                runOnUiThread {
                    setBusy(false)
                    s.status.text = "Could not make the voice: ${e.message}"
                    exporter = null
                    progress.visibility = View.GONE
                    exportBtn.text = "🎬 Export MP4 (1080×1920)"
                }
            }
        }
    }

    private fun togglePlay(lang: Lang) {
        if (playingLang == lang) { stopPlayback(); return }
        stopPlayback()
        val f = project.voiceFile(lang)
        if (!f.exists()) return
        media = MediaPlayer().apply {
            setDataSource(f.absolutePath)
            setOnCompletionListener { stopPlayback() }
            prepare(); start()
        }
        playingLang = lang
        section(lang).play.text = "■ Stop"
    }

    private fun stopPlayback() {
        media?.release(); media = null
        playingLang?.let { section(it).play.text = "▶ Listen" }
        playingLang = null
    }

    // ---- export ----

    private fun startExport() {
        if (busy) return
        project.save()
        stopPlayback()
        if (Build.VERSION.SDK_INT < 29 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 1)
            // Export continues without the gallery copy if this is refused.
        }
        val langs = selectedLangs()
        for (lang in langs) if (project.voice(lang).script.isBlank()) {
            toast("Write the ${lang.label} voiceover text, or pick “No voice”"); return
        }
        results.removeAllViews()
        runQueue(if (langs.isEmpty()) listOf(null) else langs)
    }

    /** Makes any missing voice, then exports one video per entry (null = silent). */
    private fun runQueue(queue: List<Lang?>) {
        if (queue.isEmpty()) return
        val lang = queue.first()
        val rest = queue.drop(1)
        if (lang != null && !(project.voice(lang).isGeneratedUpToDate() && project.voiceFile(lang).exists())) {
            exportStatus.text = "Making the ${lang.label} voice first…"
            progress.visibility = View.VISIBLE; progress.isIndeterminate = true
            generateVoice(lang) { runQueue(queue) }
            return
        }
        exportOne(lang) { runQueue(rest) }
    }

    private fun exportOne(lang: Lang?, then: () -> Unit) {
        val ex = VideoExporter(project)
        exporter = ex
        setBusy(true)
        exportBtn.text = "Cancel export"
        exportBtn.isEnabled = true
        progress.visibility = View.VISIBLE
        progress.isIndeterminate = false
        progress.setProgressCompat(0, false)
        val label = lang?.label ?: "silent"
        exportStatus.text = "Exporting $label video…"
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeName = project.name.replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').ifEmpty { "flipbook" }
        val fileName = "${safeName}_${lang?.code ?: "silent"}_$stamp.mp4"
        val out = File(File(filesDir, "exports").apply { mkdirs() }, fileName)
        worker.execute {
            try {
                val speech = lang?.let { Wav.read(project.voiceFile(it)) ?: error("Voice file is missing") }
                ex.export(out, speech) { p ->
                    runOnUiThread { progress.setProgressCompat((p * 1000).toInt(), true) }
                }
                val galleryOk = runCatching { saveToGallery(out) }.getOrDefault(false)
                runOnUiThread {
                    exporter = null
                    setBusy(false)
                    exportBtn.text = "🎬 Export MP4 (1080×1920)"
                    progress.visibility = View.GONE
                    exportStatus.text = if (galleryOk) "Saved to your gallery: Movies/FlipbookStudio" else "Video is ready (share it below)."
                    addResult(out, label)
                    then()
                }
            } catch (e: Throwable) {
                out.delete()
                runOnUiThread {
                    exporter = null
                    setBusy(false)
                    exportBtn.text = "🎬 Export MP4 (1080×1920)"
                    progress.visibility = View.GONE
                    exportStatus.text = if (e is VideoExporter.Cancelled) "Export cancelled." else "Export failed: ${e.message}"
                }
            }
        }
    }

    private fun saveToGallery(file: File): Boolean {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/FlipbookStudio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            contentResolver.openOutputStream(uri)!!.use { o -> file.inputStream().use { it.copyTo(o) } }
            values.clear(); values.put(MediaStore.Video.Media.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
            return true
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) return false
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "FlipbookStudio").apply { mkdirs() }
        val dest = File(dir, file.name)
        file.copyTo(dest, overwrite = true)
        MediaScannerConnection.scanFile(this, arrayOf(dest.absolutePath), arrayOf("video/mp4"), null)
        return true
    }

    private fun addResult(file: File, label: String) {
        val d = resources.displayMetrics.density
        val title = TextView(this).apply {
            text = "✅ ${label.replaceFirstChar { it.uppercase() }} video · %.1f MB".format(file.length() / 1e6)
            textSize = 15f
            setPadding(0, (12 * d).toInt(), 0, (4 * d).toInt())
        }
        results.addView(title)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun button(text: String, onClick: () -> Unit) = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            this.text = text
            textSize = 12f
            setOnClickListener { onClick() }
        }
        row.addView(button("Instagram") { share(file, "com.instagram.android", "Instagram") },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = (4 * d).toInt() })
        row.addView(button("YouTube") { share(file, "com.google.android.youtube", "YouTube") },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = (4 * d).toInt() })
        row.addView(button("More…") { share(file, null, null) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        results.addView(row)
    }

    private fun share(file: File, pkg: String?, appName: String?) {
        val uri: Uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, "${project.name} #Shorts")
            putExtra(Intent.EXTRA_SUBJECT, "${project.name} #Shorts")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (pkg != null) {
            try {
                startActivity(Intent(send).setPackage(pkg))
                return
            } catch (_: ActivityNotFoundException) {
                toast("$appName app is not installed – choose another app")
            }
        }
        startActivity(Intent.createChooser(send, "Share video"))
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
