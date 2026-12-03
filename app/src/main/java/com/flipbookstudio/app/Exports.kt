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
        return File(File(ctx.filesDir, "exports").apply { mkdirs() }, "${safe}_${tag}_$stamp.mp4")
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
