package com.flipbookstudio.app.ai

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** The on-phone anime image model: where it comes from, where it is kept, and downloading it. */
object ImageModel {
    /** 8-bit LCM-Dreamshaper v7 (MIT licence), hosted on Hugging Face. */
    const val BASE_URL = "https://huggingface.co/ligxt/flipbook-studio-anime-lcm-int8/resolve/main/"
    const val PAGE_URL = "https://huggingface.co/ligxt/flipbook-studio-anime-lcm-int8"

    class Part(val name: String, val size: Long, val sha256: String)

    val parts = listOf(
        Part("vocab.json", 1059962, "e089ad92ba36837a0d31433e555c8f45fe601ab5c221d4f607ded32d9f7a4349"),
        Part("merges.txt", 524619, "9fd691f7c8039210e0fced15865466c65820d09b63988b0174bfe25de299051a"),
        Part("vae_decoder.onnx", 198093688, "0ea3df9f76ff9de5cea29106f246bf9b71297d418b013404f91dae5a0ddba98e"),
        Part("text_encoder.onnx", 238013977, "9c37191083e9b25ef2cec78dfc5605db60da289ca6705a1e9358cfad5bd3413d"),
        Part("unet_mha.onnx", 862268858, "89d0583221b5540437a3f4ad5eefe349b1338a1e3f2f24d95cd3a42c4ea2af23"),
    )
    val totalBytes = parts.sumOf { it.size }

    class Cancelled : Exception("Cancelled")

    fun dir(ctx: Context) = File(ctx.filesDir, "ai-model")

    /** True when every file is downloaded and checked. */
    fun isReady(ctx: Context) = parts.all { File(dir(ctx), it.name).length() == it.size } && File(dir(ctx), "verified").exists()

    fun downloadedBytes(ctx: Context): Long = parts.sumOf { p ->
        val f = File(dir(ctx), p.name).takeIf { it.exists() } ?: File(dir(ctx), p.name + ".part")
        f.length().coerceAtMost(p.size)
    }

    fun delete(ctx: Context) { dir(ctx).deleteRecursively() }

    /** Removes files of older model versions (e.g. the first unet.onnx, which needed too much memory). */
    fun removeOldFiles(ctx: Context) {
        val keep = parts.flatMap { listOf(it.name, it.name + ".part") }.toSet() + "verified"
        dir(ctx).listFiles()?.filter { it.name !in keep }?.forEach { it.delete() }
    }

    /** Problems that make on-phone pictures fail or be very slow on this phone, or null if it looks fine. */
    fun phoneWarning(ctx: Context): String? {
        if (Build.SUPPORTED_64_BIT_ABIS.none { it == "arm64-v8a" }) return "This phone is not 64-bit, so on-phone AI pictures cannot run. Use online AI instead."
        val mi = ActivityManager.MemoryInfo()
        (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
        val gb = mi.totalMem / 1e9
        return when {
            gb < 5.5 -> "This phone has %.0f GB of memory. On-phone AI pictures need about 8 GB and will probably fail. Use online AI instead.".format(gb)
            gb < 7.5 -> "This phone has %.0f GB of memory. On-phone AI pictures may be slow or run out of memory; close other apps first.".format(gb)
            else -> null
        }
    }

    /**
     * Downloads the missing files (continuing a broken download), then checks them.
     * [onProgress] gets downloaded bytes of [totalBytes].
     */
    fun download(ctx: Context, isCancelled: () -> Boolean, onProgress: (Long, String) -> Unit) {
        val d = dir(ctx).apply { mkdirs() }
        File(d, "verified").delete()
        removeOldFiles(ctx)
        if (d.usableSpace < totalBytes - downloadedBytes(ctx) + 200_000_000L) {
            throw IOException("Not enough free space: the AI model needs %.1f GB.".format(totalBytes / 1e9))
        }
        var done = 0L
        for (p in parts) {
            val target = File(d, p.name)
            if (target.length() == p.size) { done += p.size; continue }
            val tmp = File(d, p.name + ".part")
            var attempt = 0
            while (true) {
                try {
                    fetch(p, tmp, done, isCancelled, onProgress)
                    break
                } catch (e: IOException) {
                    if (++attempt >= 5) throw IOException("Download failed: ${e.message}. Check the internet connection and tap Download again to continue.")
                    Thread.sleep(2000L * attempt)
                }
            }
            onProgress(done + p.size, "Checking ${p.name}")
            if (sha256(tmp) != p.sha256) {
                tmp.delete()
                throw IOException("${p.name} was damaged while downloading. Tap Download again.")
            }
            tmp.renameTo(target)
            done += p.size
        }
        File(d, "verified").writeText("ok")
    }

    private fun fetch(p: Part, tmp: File, before: Long, isCancelled: () -> Boolean, onProgress: (Long, String) -> Unit) {
        val have = if (tmp.exists()) tmp.length().coerceAtMost(p.size) else 0L
        if (have == p.size) return
        val c = URL(BASE_URL + p.name).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 30_000; c.readTimeout = 60_000
            c.instanceFollowRedirects = true
            if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
            val code = c.responseCode
            val resume = code == 206
            if (code !in 200..299) throw IOException("server answered $code for ${p.name}")
            RandomAccessFile(tmp, "rw").use { raf ->
                var pos = if (resume) have else 0L
                raf.setLength(pos); raf.seek(pos)
                val buf = ByteArray(256 * 1024)
                var last = 0L
                c.inputStream.use { inp ->
                    while (true) {
                        if (isCancelled()) throw Cancelled()
                        val n = inp.read(buf)
                        if (n < 0) break
                        raf.write(buf, 0, n)
                        pos += n
                        if (pos - last > 2_000_000) {
                            last = pos
                            onProgress(before + pos, "Downloading the AI model")
                        }
                    }
                }
                if (pos != p.size) throw IOException("${p.name} stopped early")
            }
        } finally {
            c.disconnect()
        }
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { inp ->
            val buf = ByteArray(1 shl 20)
            while (true) { val n = inp.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
