package com.flipbookstudio.app.anime

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.flipbookstudio.app.FRAME_H
import com.flipbookstudio.app.FRAME_W
import java.io.File
import kotlin.math.max

/**
 * The user's own pictures for a story (for example AI-made anime pictures), one per sentence.
 * Each is loaded only when needed, cropped to fill a frame a little bigger than the video so the
 * camera can zoom and pan over it.
 */
class StoryPictures(private val files: List<File>) {
    val size get() = files.size
    private val cache = LinkedHashMap<Int, Bitmap>()

    companion object {
        const val W = (FRAME_W * 1.1f).toInt()
        const val H = (FRAME_H * 1.1f).toInt()

        /** [src] scaled and cropped to fill [w]×[h]. */
        fun cover(src: Bitmap, w: Int, h: Int): Bitmap {
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val s = max(w.toFloat() / src.width, h.toFloat() / src.height)
            val dw = src.width * s; val dh = src.height * s
            Canvas(out).drawBitmap(src, null, RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
            return out
        }

        /** Decodes [f] cropped to fill [w]×[h]. */
        fun loadCover(f: File, w: Int, h: Int): Bitmap {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= w && bounds.outHeight / (sample * 2) >= h) sample *= 2
            val src = BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: throw IllegalArgumentException("Could not read the picture ${f.name}")
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val s = max(w.toFloat() / src.width, h.toFloat() / src.height)
            val dw = src.width * s; val dh = src.height * s
            Canvas(out).drawBitmap(src, null, RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
            src.recycle()
            return out
        }
    }

    /** The picture for sentence [i]; pictures repeat when there are fewer pictures than sentences. */
    fun get(i: Int): Bitmap {
        val k = i % files.size
        cache[k]?.let { return it }
        while (cache.size >= 2) cache.remove(cache.keys.first())?.recycle()
        return loadCover(files[k], W, H).also { cache[k] = it }
    }

    fun release() { cache.values.forEach { it.recycle() }; cache.clear() }
}
