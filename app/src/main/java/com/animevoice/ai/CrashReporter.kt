package com.animevoice.ai

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File

/** Saves Java crashes and reads Android's record of how the app last died, to show on next launch. */
object CrashReporter {
    private fun crashFile(ctx: Context) = File(ctx.filesDir, "last_crash.txt")

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                crashFile(app).writeText("Thread: ${thread.name}\n" + Log.getStackTraceString(error))
            } catch (e: Throwable) {
                // ignore: we are already crashing
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** Returns a text report if the app died abnormally since it was last shown, else null. */
    fun consumeReport(ctx: Context): String? {
        val sb = StringBuilder()
        val file = crashFile(ctx)
        if (file.isFile) {
            sb.append("Java crash:\n").append(file.readText()).append("\n\n")
            file.delete()
        }
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                val am = ctx.getSystemService(ActivityManager::class.java)
                val info = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 1).firstOrNull()
                val prefs = ctx.getSharedPreferences("crash_reporter", Context.MODE_PRIVATE)
                if (info != null && info.timestamp > prefs.getLong("last_ts", 0L)) {
                    val name = when (info.reason) {
                        ApplicationExitInfo.REASON_CRASH -> "CRASH (Java exception)"
                        ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE (native library crashed)"
                        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY (killed by Android, out of RAM)"
                        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
                        ApplicationExitInfo.REASON_ANR -> "ANR (app not responding)"
                        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
                        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
                        else -> null
                    }
                    if (name != null) {
                        sb.append("Android exit reason: ").append(name).append('\n')
                        sb.append("Description: ").append(info.description ?: "-").append('\n')
                        sb.append("Memory (RSS): ").append(info.rss / 1_000_000).append(" MB\n")
                        sb.append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                            .append(", Android ").append(Build.VERSION.RELEASE).append('\n')
                    }
                    prefs.edit().putLong("last_ts", info.timestamp).apply()
                }
            } catch (e: Throwable) {
                // reporting is best-effort
            }
        }
        return sb.toString().trim().ifEmpty { null }
    }
}
