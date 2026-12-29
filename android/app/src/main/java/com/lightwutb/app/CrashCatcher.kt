package com.lightwutb.app

import android.content.Context
import android.os.Process
import android.util.Log
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.system.exitProcess

/**
 * Global uncaught-exception handler. Persists the stack trace synchronously to
 * SharedPreferences so the next launch can show it inside the sharp black error screen
 * instead of the app silently closing.
 */
object CrashCatcher {
    private const val TAG = "LightWutbCrash"
    private const val PREFS = "light_wutb_crash"
    private const val KEY_LAST_CRASH = "last_crash"

    fun install(context: Context) {
        val app = context.applicationContext
        val existing = Thread.getDefaultUncaughtExceptionHandler()
        if (existing is CrashHandler) return
        Thread.setDefaultUncaughtExceptionHandler(CrashHandler(app, existing))
    }

    fun readPending(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LAST_CRASH, null)
            ?.takeIf { it.isNotBlank() }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_LAST_CRASH)
            .commit()
    }

    private class CrashHandler(
        private val app: Context,
        private val previous: Thread.UncaughtExceptionHandler?
    ) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, throwable: Throwable) {
            try {
                val buffer = StringWriter()
                throwable.printStackTrace(PrintWriter(buffer))
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                val report = buildString {
                    append("Thread: ${thread.name}\n")
                    append("Time: $stamp\n\n")
                    append(buffer.toString())
                }
                // commit() (not apply()) so the trace survives the process dying right after.
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_LAST_CRASH, report)
                    .commit()
                Log.e(TAG, "Uncaught exception on thread ${thread.name}", throwable)
            } catch (_: Throwable) {
                // Never mask the original crash.
            }

            val delegate = previous
            if (delegate != null) {
                delegate.uncaughtException(thread, throwable)
            } else {
                Process.killProcess(Process.myPid())
                exitProcess(10)
            }
        }
    }
}
