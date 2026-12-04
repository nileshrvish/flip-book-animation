package com.flipbookstudio.app

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var list: RecyclerView
    private lateinit var empty: TextView
    private val io = Executors.newSingleThreadExecutor()
    private var projects = listOf<Project>()
    private var items = listOf<Item>()

    private sealed class Item {
        class Header(val text: String) : Item()
        class Video(val file: java.io.File) : Item()
        class Drawing(val project: Project) : Item()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        list = findViewById(R.id.projects)
        empty = findViewById(R.id.empty)
        list.layoutManager = GridLayoutManager(this, 2).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int) = if (items.getOrNull(position) is Item.Header) 2 else 1
            }
        }
        list.adapter = adapter
        findViewById<View>(R.id.newProject).setOnClickListener { askNewProject() }
        CrashReport.takePending(this)?.let { showCrash(it) }
        findViewById<View>(R.id.autoVideo).setOnClickListener { startActivity(Intent(this, AutoActivity::class.java)) }
    }

    override fun onResume() {
        super.onResume()
        projects = Project.list(this)
        val videos = Exports.listVideos(this)
        items = buildList {
            if (videos.isNotEmpty()) { add(Item.Header("🎬 Your videos")); videos.forEach { add(Item.Video(it)) } }
            if (projects.isNotEmpty()) { add(Item.Header("✏️ My drawings")); projects.forEach { add(Item.Drawing(it)) } }
        }
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        adapter.notifyDataSetChanged()
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    private fun askNewProject() {
        val input = EditText(this).apply {
            hint = "e.g. Bouncing ball"
            setSingleLine()
            setText("Flipbook ${projects.size + 1}")
            selectAll()
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val box = android.widget.FrameLayout(this).apply { setPadding(pad, pad / 2, pad, 0); addView(input) }
        MaterialAlertDialogBuilder(this)
            .setTitle("New flipbook")
            .setView(box)
            .setPositiveButton("Create") { _, _ ->
                val p = Project.create(this, input.text.toString())
                if (p == null) {
                    Toast.makeText(this, "That name is empty or already used", Toast.LENGTH_LONG).show()
                } else {
                    openProject(p)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openProject(p: Project) {
        startActivity(Intent(this, EditorActivity::class.java).putExtra(EditorActivity.EXTRA_PROJECT, p.name))
    }

    private fun confirmDelete(p: Project) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete “${p.name}”?")
            .setMessage("All ${p.frames.size} pages and its voiceovers will be removed. Videos you already exported stay in your gallery.")
            .setPositiveButton("Delete") { _, _ ->
                p.dir.deleteRecursively()
                onResume()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showCrash(details: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle("The app stopped last time")
            .setMessage("Sorry about that. Tap “Copy details” and send them so it can be fixed.\n\n" + details.take(1500))
            .setPositiveButton("Copy details") { _, _ ->
                val cm = getSystemService(android.content.ClipboardManager::class.java)
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("Flipbook Studio crash", details))
                Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun videoMenu(file: java.io.File) {
        val title = Exports.title(file)
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setItems(arrayOf("▶ Play", "Share to Instagram", "Share to YouTube", "Share…", "🗑 Delete")) { _, which ->
                when (which) {
                    0 -> Exports.play(this, file)
                    1 -> Exports.share(this, file, "com.instagram.android", "Instagram", title)
                    2 -> Exports.share(this, file, "com.google.android.youtube", "YouTube", title)
                    3 -> Exports.share(this, file, null, null, title)
                    4 -> MaterialAlertDialogBuilder(this)
                        .setTitle("Delete “$title”?")
                        .setMessage("The copy in your gallery (Movies/FlipbookStudio) is kept.")
                        .setPositiveButton("Delete") { _, _ -> Exports.delete(file); onResume() }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            }
            .show()
    }

    private class Holder(v: View) : RecyclerView.ViewHolder(v) {
        val thumb: ImageView? = v.findViewById(R.id.thumb)
        val name: TextView? = v.findViewById(R.id.name)
        val info: TextView? = v.findViewById(R.id.info)
    }

    private val adapter = object : RecyclerView.Adapter<Holder>() {
        override fun getItemViewType(position: Int) = if (items[position] is Item.Header) 1 else 0

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            if (viewType == 1) {
                val d = parent.resources.displayMetrics.density
                return Holder(TextView(parent.context).apply {
                    textSize = 18f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setPadding((8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt(), (4 * d).toInt())
                })
            }
            return Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_project, parent, false))
        }

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: Holder, position: Int) {
            when (val item = items[position]) {
                is Item.Header -> (h.itemView as TextView).text = item.text
                is Item.Video -> bindVideo(h, item.file)
                is Item.Drawing -> bindDrawing(h, item.project)
            }
        }

        private fun bindVideo(h: Holder, file: java.io.File) {
            val thumb = h.thumb!!
            h.name!!.text = "▶ " + Exports.title(file)
            val lang = Exports.language(file)
            h.info!!.text = listOf(lang, "%.1f MB".format(file.length() / 1e6)).filter { it.isNotEmpty() }.joinToString(" · ")
            thumb.setImageBitmap(null)
            thumb.tag = file.path
            io.execute {
                val bmp = Exports.cover(file)
                val secs = Exports.durationSec(file)
                runOnUiThread {
                    if (thumb.tag != file.path) return@runOnUiThread
                    thumb.setImageBitmap(bmp)
                    if (secs > 0) h.info.text = listOf(lang, "%.0fs".format(secs), "%.1f MB".format(file.length() / 1e6))
                        .filter { it.isNotEmpty() }.joinToString(" · ")
                }
            }
            h.itemView.setOnClickListener { Exports.play(this@MainActivity, file) }
            h.itemView.setOnLongClickListener { videoMenu(file); true }
        }

        private fun bindDrawing(h: Holder, p: Project) {
            val thumb = h.thumb!!
            h.name!!.text = p.name
            val secs = p.frames.size.toFloat() / p.fps
            h.info!!.text = "${p.frames.size} pages · ${p.fps} fps · %.1fs".format(secs)
            thumb.setImageBitmap(null)
            thumb.tag = p.name
            val first = p.frames.firstOrNull()
            if (first != null) io.execute {
                val bmp = p.readFrameSampled(first, 4)
                runOnUiThread { if (thumb.tag == p.name) thumb.setImageBitmap(bmp) }
            }
            h.itemView.setOnClickListener { openProject(p) }
            h.itemView.setOnLongClickListener { confirmDelete(p); true }
        }
    }
}
