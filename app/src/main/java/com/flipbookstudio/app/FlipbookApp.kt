package com.flipbookstudio.app

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File

/** Remembers why the app stopped last time, so the next launch can show it. */
class FlipbookApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching {
                File(filesDir, CrashReport.FILE).writeText(
                    "Phone: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n" +
                        "App ${BuildConfig.VERSION_NAME}\n\n" + e.stackTraceToString().take(6000)
                )
            }
            previous?.uncaughtException(thread, e)
        }
    }
}

object CrashReport {
    const val FILE = "last_crash.txt"

    /** A description of the last crash that has not been shown yet, or null. */
    fun takePending(ctx: Context): String? {
        val f = File(ctx.filesDir, FILE)
        if (f.exists()) {
            val text = f.readText()
            f.delete()
            return text
        }
        if (Build.VERSION.SDK_INT < 30) return null
        val prefs = ctx.getSharedPreferences("crash", Context.MODE_PRIVATE)
        val am = ctx.getSystemService(ActivityManager::class.java) ?: return null
        val info = runCatching { am.getHistoricalProcessExitReasons(ctx.packageName, 0, 1).firstOrNull() }.getOrNull()
            ?: return null
        if (info.timestamp <= prefs.getLong("shown", 0L)) return null
        prefs.edit().putLong("shown", info.timestamp).apply()
        val kind = when (info.reason) {
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
            ApplicationExitInfo.REASON_CRASH -> "crash"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "the phone ran out of memory"
            ApplicationExitInfo.REASON_ANR -> "the app stopped responding"
            else -> return null
        }
        val trace = if (Build.VERSION.SDK_INT >= 31 && info.reason == ApplicationExitInfo.REASON_CRASH_NATIVE) {
            runCatching { info.traceInputStream?.use { String(it.readBytes().copyOf(4000)) } }.getOrNull()
        } else null
        return "Phone: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n" +
            "App ${BuildConfig.VERSION_NAME}\nReason: $kind\n${info.description ?: ""}" +
            (trace?.let { "\n\n" + it.filter { c -> c == '\n' || c >= ' ' } } ?: "")
    }
}
