package com.flipbookstudio.app

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.android.material.button.MaterialButton
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Saving exported videos to the gallery and sharing them to Instagram / YouTube. */
object Exports {
    fun newFile(ctx: Context, projectName: String, tag: String): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safe = projectName.replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').ifEmpty { "flipbook" }
        return File(exportsDir(ctx), "${safe}_${tag}_$stamp.mp4")
    }

    fun exportsDir(ctx: Context) = File(ctx.filesDir, "exports").apply { mkdirs() }

    private fun coverFile(video: File) = File(video.parentFile, video.nameWithoutExtension + ".jpg")
    private fun titleFile(video: File) = File(video.parentFile, video.nameWithoutExtension + ".txt")

    /** Finished videos, newest first. */
    fun listVideos(ctx: Context): List<File> =
        (exportsDir(ctx).listFiles() ?: emptyArray())
            .filter { it.extension == "mp4" && it.length() > 0 }
            .sortedByDescending { it.lastModified() }

    fun saveTitle(video: File, title: String) = titleFile(video).writeText(title)

    fun title(video: File): String {
        val t = titleFile(video)
        if (t.exists()) return t.readText()
        // older exports: name_lang_yyyyMMdd_HHmmss.mp4
        return video.nameWithoutExtension.split('_').dropLast(3).joinToString(" ").ifEmpty { video.nameWithoutExtension }
    }

    fun language(video: File): String = when (video.nameWithoutExtension.split('_').let { it.getOrNull(it.size - 3) }) {
        "en" -> "English"; "hi" -> "Hindi"; "silent" -> "No voice"; else -> ""
    }

    fun saveCover(video: File, page: android.graphics.Bitmap) {
        val small = android.graphics.Bitmap.createScaledBitmap(page, 360, 640, true)
        coverFile(video).outputStream().use { small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
        small.recycle()
    }

    /** Small picture of the video: the saved cover, or a frame read from the video (then saved). */
    fun cover(video: File): android.graphics.Bitmap? {
        val c = coverFile(video)
        if (c.exists()) return android.graphics.BitmapFactory.decodeFile(c.absolutePath)
        val r = android.media.MediaMetadataRetriever()
        return try {
            r.setDataSource(video.absolutePath)
            r.getFrameAtTime(1_500_000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.also { saveCover(video, it) }
        } catch (_: Exception) {
            null
        } finally {
            r.release()
        }
    }

    fun delete(video: File) {
        video.delete(); coverFile(video).delete(); titleFile(video).delete()
    }

    fun durationSec(video: File): Double {
        val r = android.media.MediaMetadataRetriever()
        return try {
            r.setDataSource(video.absolutePath)
            (r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000.0
        } catch (_: Exception) { 0.0 } finally { r.release() }
    }

    fun play(a: Activity, video: File) {
        val uri = FileProvider.getUriForFile(a, "${a.packageName}.files", video)
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            a.startActivity(view)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(a, "No video player found – use Share instead", Toast.LENGTH_LONG).show()
        }
    }

    /**
     * Reads one picture back from the finished video. Returns a problem description if the
     * video has no picture or the picture is a single flat colour, else null.
     */
    fun checkVideo(file: File, atSec: Double): String? {
        val r = android.media.MediaMetadataRetriever()
        try {
            r.setDataSource(file.absolutePath)
            val frame = r.getFrameAtTime((atSec * 1_000_000).toLong(), android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return "the video has no picture"
            val small = android.graphics.Bitmap.createScaledBitmap(frame, 54, 96, true)
            val px = IntArray(54 * 96)
            small.getPixels(px, 0, 54, 0, 0, 54, 96)
            var min = 255; var max = 0
            for (c in px) {
                val l = ((c shr 16 and 0xff) * 3 + (c shr 8 and 0xff) * 6 + (c and 0xff)) / 10
                if (l < min) min = l; if (l > max) max = l
            }
            return if (max - min < 12) "the picture is a single flat colour" else null
        } catch (e: Exception) {
            return "the video could not be read back (${e.message})"
        } finally {
            r.release()
        }
    }

    /** Copies the video into Movies/FlipbookStudio. Returns false if that was not possible. */
    fun saveToGallery(ctx: Context, file: File): Boolean {
        val cr = ctx.contentResolver
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/FlipbookStudio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = cr.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            cr.openOutputStream(uri)!!.use { o -> file.inputStream().use { it.copyTo(o) } }
            values.clear(); values.put(MediaStore.Video.Media.IS_PENDING, 0)
            cr.update(uri, values, null, null)
            return true
        }
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) return false
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "FlipbookStudio").apply { mkdirs() }
        val dest = File(dir, file.name)
        file.copyTo(dest, overwrite = true)
        MediaScannerConnection.scanFile(ctx, arrayOf(dest.absolutePath), arrayOf("video/mp4"), null)
        return true
    }

    /** On Android 8/9 asks for storage permission so the video can go to the gallery. */
    fun askStoragePermissionIfNeeded(a: Activity) {
        if (Build.VERSION.SDK_INT < 29 &&
            ContextCompat.checkSelfPermission(a, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) a.requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 1)
    }

    /** Adds "video ready" text plus Instagram / YouTube / More… share buttons to [container]. */
    fun addResult(a: Activity, container: LinearLayout, file: File, label: String, title: String) {
        val d = a.resources.displayMetrics.density
        container.addView(TextView(a).apply {
            text = "✅ ${label.replaceFirstChar { it.uppercase() }} video · %.1f MB".format(file.length() / 1e6)
            textSize = 15f
            setPadding(0, (12 * d).toInt(), 0, (4 * d).toInt())
        })
        val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
        fun button(text: String, onClick: () -> Unit) =
            MaterialButton(a, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                this.text = text; textSize = 12f; setOnClickListener { onClick() }
            }
        fun lp(last: Boolean) = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            .apply { if (!last) marginEnd = (4 * d).toInt() }
        row.addView(button("Instagram") { share(a, file, "com.instagram.android", "Instagram", title) }, lp(false))
        row.addView(button("YouTube") { share(a, file, "com.google.android.youtube", "YouTube", title) }, lp(false))
        row.addView(button("More…") { share(a, file, null, null, title) }, lp(true))
        container.addView(row)
    }

    fun share(a: Activity, file: File, pkg: String?, appName: String?, title: String) {
        val uri: Uri = FileProvider.getUriForFile(a, "${a.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, "$title #Shorts")
            putExtra(Intent.EXTRA_SUBJECT, "$title #Shorts")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (pkg != null) {
            try {
                a.startActivity(Intent(send).setPackage(pkg)); return
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(a, "$appName app is not installed – choose another app", Toast.LENGTH_LONG).show()
            }
        }
        a.startActivity(Intent.createChooser(send, "Share video"))
    }
}
