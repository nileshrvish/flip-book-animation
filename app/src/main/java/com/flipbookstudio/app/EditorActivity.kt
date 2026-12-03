package com.flipbookstudio.app

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.LruCache
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.concurrent.Executors

class EditorActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_PROJECT = "project"
        private val COLORS = intArrayOf(
            0xFF1F1D2B.toInt(), 0xFF6B6B6B.toInt(), 0xFFFFFFFF.toInt(), 0xFFE53935.toInt(), 0xFFFF6A3D.toInt(),
            0xFFFFC107.toInt(), 0xFF43A047.toInt(), 0xFF00ACC1.toInt(), 0xFF1E88E5.toInt(), 0xFF8E24AA.toInt(),
            0xFFEC407A.toInt(), 0xFF8D6E63.toInt(), 0xFFFFCCBC.toInt(), 0xFFC5E1A5.toInt(), 0xFFB3E5FC.toInt(),
        )
    }

    private lateinit var project: Project
    private lateinit var canvasView: DrawingView
    private lateinit var strip: RecyclerView
    private lateinit var pageLabel: TextView
    private lateinit var btnPen: MaterialButton
    private lateinit var btnEraser: MaterialButton
    private lateinit var btnColor: MaterialButton
    private lateinit var btnOnion: MaterialButton
    private var current = 0
    private val io = Executors.newSingleThreadExecutor()
    private val thumbs = LruCache<String, Bitmap>(300)

    private val pickImages = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(200)
    ) { uris -> if (uris.isNotEmpty()) askImportMode(uris) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_editor)
        val name = intent.getStringExtra(EXTRA_PROJECT) ?: run { finish(); return }
        project = Project.open(this, name)
        if (project.frames.isEmpty()) { project.addBlankFrame(0); project.save() }
        title = project.name
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        canvasView = findViewById(R.id.canvas)
        strip = findViewById(R.id.frameStrip)
        pageLabel = findViewById(R.id.pageLabel)
        btnPen = findViewById(R.id.toolPen)
        btnEraser = findViewById(R.id.toolEraser)
        btnColor = findViewById(R.id.toolColor)
        btnOnion = findViewById(R.id.toolOnion)

        strip.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        strip.adapter = stripAdapter

        btnPen.setOnClickListener { setTool(DrawingView.Tool.PEN) }
        btnEraser.setOnClickListener { setTool(DrawingView.Tool.ERASER) }
        btnColor.setOnClickListener { pickColor() }
        findViewById<View>(R.id.toolSize).setOnClickListener { pickSize() }
        findViewById<View>(R.id.toolUndo).setOnClickListener {
            if (canvasView.canUndo()) canvasView.undo() else toast("Nothing to undo on this page")
        }
        btnOnion.setOnClickListener {
            canvasView.onionEnabled = !canvasView.onionEnabled
            btnOnion.text = if (canvasView.onionEnabled) "👻 Onion on" else "👻 Onion off"
        }
        findViewById<View>(R.id.toolImport).setOnClickListener {
            pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        findViewById<View>(R.id.toolClear).setOnClickListener {
            confirm("Clear this page?", "You can undo this.") { canvasView.clearPage() }
        }
        findViewById<View>(R.id.addPage).setOnClickListener { addPage() }
        findViewById<View>(R.id.copyPage).setOnClickListener { copyPage() }
        findViewById<View>(R.id.deletePage).setOnClickListener { deletePage() }
        findViewById<View>(R.id.play).setOnClickListener { showPlayer() }
        findViewById<View>(R.id.next).setOnClickListener {
            saveCurrent()
            startActivity(Intent(this, VoiceExportActivity::class.java).putExtra(EXTRA_PROJECT, project.name))
        }
        canvasView.onChanged = { updateThumbFromCanvas() }
        setTool(DrawingView.Tool.PEN)
        updateColorButton()
        showPage(0)
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    override fun onResume() {
        super.onResume()
        // The voice screen may have changed fps etc.
        val fresh = Project.open(this, project.name)
        project.fps = fresh.fps; project.loopToVoice = fresh.loopToVoice; project.repeat = fresh.repeat
        project.english = fresh.english; project.hindi = fresh.hindi
    }

    override fun onPause() {
        saveCurrent()
        project.save()
        super.onPause()
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    // ---- pages ----

    private fun showPage(index: Int) {
        current = index.coerceIn(0, project.frames.size - 1)
        canvasView.setFrame(project.readFrame(project.frames[current]))
        canvasView.onionSkin = if (current > 0) project.readFrameSampled(project.frames[current - 1], 2) else null
        pageLabel.text = "Page ${current + 1} of ${project.frames.size}  ·  ${project.fps} fps"
        stripAdapter.notifyDataSetChanged()
        strip.scrollToPosition(current)
    }

    private fun saveCurrent() {
        if (!::canvasView.isInitialized || !canvasView.dirty) return
        val id = project.frames.getOrNull(current) ?: return
        project.writeFrame(id, canvasView.bitmap)
        canvasView.dirty = false
        updateThumbFromCanvas()
    }

    private fun updateThumbFromCanvas() {
        val id = project.frames.getOrNull(current) ?: return
        thumbs.put(id, Bitmap.createScaledBitmap(canvasView.bitmap, FRAME_W / 16, FRAME_H / 16, true))
        stripAdapter.notifyItemChanged(current)
    }

    private fun addPage() {
        saveCurrent()
        project.addBlankFrame(current + 1)
        project.save()
        showPage(current + 1)
    }

    private fun copyPage() {
        saveCurrent()
        project.duplicateFrame(current)
        project.save()
        showPage(current + 1)
        toast("Page copied – change it a little for the next drawing")
    }

    private fun deletePage() {
        if (project.frames.size == 1) {
            confirm("Clear the only page?", "A flipbook needs at least one page.") { canvasView.clearPage() }
            return
        }
        confirm("Delete page ${current + 1}?", "This cannot be undone.") {
            thumbs.remove(project.frames[current])
            project.deleteFrame(current)
            project.save()
            canvasView.dirty = false
            showPage(current.coerceAtMost(project.frames.size - 1))
        }
    }

    // ---- tools ----

    private fun setTool(t: DrawingView.Tool) {
        canvasView.tool = t
        val on = com.google.android.material.R.attr.colorPrimaryContainer
        val tv = android.util.TypedValue()
        theme.resolveAttribute(on, tv, true)
        btnPen.setBackgroundColor(if (t == DrawingView.Tool.PEN) tv.data else 0)
        btnEraser.setBackgroundColor(if (t == DrawingView.Tool.ERASER) tv.data else 0)
    }

    private fun updateColorButton() {
        btnColor.setTextColor(canvasView.color)
        if (canvasView.color == 0xFFFFFFFF.toInt()) btnColor.setTextColor(0xFF999999.toInt())
    }

    private fun pickColor() {
        val d = resources.displayMetrics.density
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding((16 * d).toInt(), (8 * d).toInt(), (16 * d).toInt(), 0) }
        var dialog: AlertDialog? = null
        COLORS.toList().chunked(5).forEach { row ->
            val r = LinearLayout(this).apply { gravity = Gravity.CENTER }
            row.forEach { c ->
                val v = View(this).apply {
                    background = android.graphics.drawable.GradientDrawable().apply {
                        shape = android.graphics.drawable.GradientDrawable.OVAL
                        setColor(c); setStroke((2 * d).toInt(), 0x55000000)
                    }
                    setOnClickListener {
                        canvasView.color = c
                        setTool(DrawingView.Tool.PEN)
                        updateColorButton()
                        dialog?.dismiss()
                    }
                }
                r.addView(v, LinearLayout.LayoutParams((44 * d).toInt(), (44 * d).toInt()).apply { setMargins((6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt()) })
            }
            box.addView(r)
        }
        dialog = MaterialAlertDialogBuilder(this).setTitle("Pen colour").setView(box).show()
    }

    private fun pickSize() {
        val d = resources.displayMetrics.density
        val label = TextView(this).apply { textSize = 16f; gravity = Gravity.CENTER }
        val seek = SeekBar(this).apply { max = 78; progress = (canvasView.strokeWidth - 2).toInt().coerceIn(0, 78) }
        fun show() { label.text = "Brush size: ${seek.progress + 2}" }
        show()
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) = show()
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * d).toInt(), (12 * d).toInt(), (20 * d).toInt(), 0)
            addView(label); addView(seek)
        }
        MaterialAlertDialogBuilder(this).setTitle("Brush size").setView(box)
            .setPositiveButton("OK") { _, _ -> canvasView.strokeWidth = (seek.progress + 2).toFloat() }
            .show()
    }

    // ---- preview ----

    private fun showPlayer() {
        saveCurrent()
        project.save()
        val d = resources.displayMetrics.density
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(0xFF2B2B33.toInt())
        }
        val label = TextView(this).apply { gravity = Gravity.CENTER; textSize = 15f }
        val seek = SeekBar(this).apply { max = 23; progress = project.fps - 1 }
        fun show() {
            val secs = project.frames.size.toFloat() / project.fps
            label.text = "Speed: ${project.fps} pages per second  ·  one pass %.1fs".format(secs)
        }
        show()
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { project.fps = p + 1; show() }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) { project.save() }
        })
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), 0)
            addView(image, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (resources.displayMetrics.heightPixels * 0.5).toInt()))
            addView(label); addView(seek)
        }
        val player = FlipPlayer(image, project)
        player.reload { player.start() }
        MaterialAlertDialogBuilder(this).setTitle("Preview").setView(box)
            .setPositiveButton("Close", null)
            .setOnDismissListener {
                player.release()
                project.save()
                pageLabel.text = "Page ${current + 1} of ${project.frames.size}  ·  ${project.fps} fps"
            }
            .show()
    }

    // ---- import ----

    private fun askImportMode(uris: List<Uri>) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Add ${uris.size} picture(s) as pages")
            .setItems(arrayOf("Fill the screen (crop edges)", "Fit the whole picture")) { _, which ->
                importImages(uris, fill = which == 0)
            }
            .show()
    }

    private fun importImages(uris: List<Uri>, fill: Boolean) {
        saveCurrent()
        val progress = MaterialAlertDialogBuilder(this).setTitle("Importing…").setMessage("0 / ${uris.size}")
            .setCancelable(false).show()
        val insertAt = current + 1
        io.execute {
            var added = 0
            for ((i, uri) in uris.withIndex()) {
                val page = runCatching { decodeToPage(uri, fill) }.getOrNull()
                if (page != null) {
                    val id = project.newFrameId()
                    project.writeFrame(id, page)
                    page.recycle()
                    val pos = insertAt + added
                    runOnUiThread { project.frames.add(pos.coerceAtMost(project.frames.size), id) }
                    added++
                }
                runOnUiThread { progress.setMessage("${i + 1} / ${uris.size}") }
            }
            runOnUiThread {
                progress.dismiss()
                project.save()
                if (added > 0) showPage(insertAt)
                if (added < uris.size) toast("${uris.size - added} picture(s) could not be read")
            }
        }
    }

    private fun decodeToPage(uri: Uri, fill: Boolean): Bitmap {
        val src: Bitmap = if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { decoder, info, _ ->
                val longest = maxOf(info.size.width, info.size.height)
                var sample = 1
                while (longest / (sample * 2) >= FRAME_H) sample *= 2
                decoder.setTargetSampleSize(sample)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= FRAME_H) sample *= 2
            contentResolver.openInputStream(uri)!!.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            }!!
        }
        val page = Project.blankFrame()
        val sw = src.width.toFloat(); val sh = src.height.toFloat()
        val scale = if (fill) maxOf(FRAME_W / sw, FRAME_H / sh) else minOf(FRAME_W / sw, FRAME_H / sh)
        val w = sw * scale; val h = sh * scale
        val left = (FRAME_W - w) / 2f; val top = (FRAME_H - h) / 2f
        Canvas(page).drawBitmap(src, null, RectF(left, top, left + w, top + h), Paint(Paint.FILTER_BITMAP_FLAG))
        src.recycle()
        return page
    }

    // ---- helpers ----

    private fun confirm(title: String, msg: String, onYes: () -> Unit) {
        MaterialAlertDialogBuilder(this).setTitle(title).setMessage(msg)
            .setPositiveButton("Yes") { _, _ -> onYes() }
            .setNegativeButton("Cancel", null).show()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // ---- page strip ----

    private class FrameHolder(v: View) : RecyclerView.ViewHolder(v) {
        val thumb: ImageView = v.findViewById(R.id.thumb)
        val border: View = v.findViewById(R.id.border)
        val number: TextView = v.findViewById(R.id.number)
    }

    private val stripAdapter = object : RecyclerView.Adapter<FrameHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            FrameHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_frame, parent, false))

        override fun getItemCount() = project.frames.size

        override fun onBindViewHolder(h: FrameHolder, position: Int) {
            val id = project.frames[position]
            h.number.text = "${position + 1}"
            h.border.setBackgroundResource(if (position == current) R.drawable.frame_selected else R.drawable.frame_normal)
            h.thumb.tag = id
            val cached = thumbs.get(id)
            if (cached != null) {
                h.thumb.setImageBitmap(cached)
            } else {
                h.thumb.setImageBitmap(null)
                io.execute {
                    val b = project.readFrameSampled(id, 16) ?: return@execute
                    thumbs.put(id, b)
                    runOnUiThread { if (h.thumb.tag == id) h.thumb.setImageBitmap(b) }
                }
            }
            h.itemView.setOnClickListener {
                val pos = h.bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION || pos == current) return@setOnClickListener
                saveCurrent()
                showPage(pos)
            }
        }
    }
}
