package com.courier.delivery.util

import android.content.Context
import android.util.Log
import java.io.File

/**
 * Saves the error text when the app crashes, so the next start can show it (and it can be copied and sent).
 */
object CrashLog {
    private fun file(context: Context) = File(context.filesDir, "last_crash.txt")

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                file(app).writeText(Log.getStackTraceString(error).take(6000))
            } catch (e: Throwable) {
                // nothing more can be done while crashing
            }
            previous?.uncaughtException(thread, error)
        }
    }

    fun read(context: Context): String? {
        val f = file(context)
        return if (f.exists()) runCatching { f.readText() }.getOrNull() else null
    }

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }
}
