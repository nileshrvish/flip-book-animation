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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        list = findViewById(R.id.projects)
        empty = findViewById(R.id.empty)
        list.layoutManager = GridLayoutManager(this, 2)
        list.adapter = adapter
        findViewById<View>(R.id.newProject).setOnClickListener { askNewProject() }
        findViewById<View>(R.id.autoVideo).setOnClickListener { startActivity(Intent(this, AutoActivity::class.java)) }
    }

    override fun onResume() {
        super.onResume()
        projects = Project.list(this)
        empty.visibility = if (projects.isEmpty()) View.VISIBLE else View.GONE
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

    private class Holder(v: View) : RecyclerView.ViewHolder(v) {
        val thumb: ImageView = v.findViewById(R.id.thumb)
        val name: TextView = v.findViewById(R.id.name)
        val info: TextView = v.findViewById(R.id.info)
    }

    private val adapter = object : RecyclerView.Adapter<Holder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_project, parent, false))

        override fun getItemCount() = projects.size

        override fun onBindViewHolder(h: Holder, position: Int) {
            val p = projects[position]
            h.name.text = p.name
            val secs = p.frames.size.toFloat() / p.fps
            h.info.text = "${p.frames.size} pages · ${p.fps} fps · %.1fs".format(secs)
            h.thumb.setImageBitmap(null)
            h.thumb.tag = p.name
            val first = p.frames.firstOrNull()
            if (first != null) io.execute {
                val bmp = p.readFrameSampled(first, 4)
                runOnUiThread { if (h.thumb.tag == p.name) h.thumb.setImageBitmap(bmp) }
            }
            h.itemView.setOnClickListener { openProject(p) }
            h.itemView.setOnLongClickListener { confirmDelete(p); true }
        }
    }
}
