package com.flipbookstudio.app

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.widget.ImageView
import java.util.concurrent.Executors

/** Plays the project's pages in an ImageView at the project's fps (low-res preview). */
class FlipPlayer(private val view: ImageView, private val project: Project) {
    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var frames: List<Bitmap> = emptyList()
    private var index = 0
    private var running = false
    private var generation = 0

    /** Reloads pages from disk (call after they change). */
    fun reload(onLoaded: () -> Unit = {}) {
        val gen = ++generation
        val ids = project.frames.toList()
        io.execute {
            val sample = if (ids.size > 60) 4 else 2
            val loaded = ids.mapNotNull { project.readFrameSampled(it, sample) }
            handler.post {
                if (gen != generation) return@post
                frames = loaded
                index = 0
                if (frames.isNotEmpty()) view.setImageBitmap(frames[0])
                onLoaded()
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            if (frames.isNotEmpty()) {
                view.setImageBitmap(frames[index % frames.size])
                index = (index + 1) % frames.size
            }
            handler.postDelayed(this, 1000L / project.fps.coerceAtLeast(1))
        }
    }

    fun start() {
        if (running) return
        running = true
        handler.post(tick)
    }

    fun stop() {
        running = false
        handler.removeCallbacks(tick)
    }

    fun release() {
        stop()
        generation++
        io.shutdown()
    }
}
