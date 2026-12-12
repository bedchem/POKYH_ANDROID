package dev.plattnericus.pokyh.core.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import dev.plattnericus.pokyh.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import kotlinx.coroutines.CoroutineExceptionHandler

/**
 * What went wrong when POKYH last crashed, kept on the phone so the next start can offer to send
 * it ([dev.plattnericus.pokyh.ui.CrashReportDialog]). Phones we can't plug in — Honor's, Huawei's —
 * crashed without a trace; this is the trace. Only the error, the app version, the part of the app
 * it happened in and the phone's make, model and system version: no account, no school data.
 * Nothing leaves the phone unless the person shares it.
 *
 * A Java error is written as it happens. A crash in native code (the graphics driver, the system)
 * never reaches that handler: the next start asks Android how the last process ended instead
 * ([recordLastExit]) and writes what it says, with the part of the app it was in ([stage]).
 *
 * The release build is shrunk, so the stack shows short names; the build's mapping file
 * (kept per release) turns them back (`retrace`).
 */
object CrashLog {
    private const val FILE = "last_crash.txt"
    private const val TAG = "POKYH"
    private const val PREFS = "pokyh_crashlog"
    private const val KEY_STAGE = "stage"
    private const val KEY_EXIT_SEEN = "exit_seen"

    @Volatile private var stage = "start"

    /**
     * Writes an uncaught error down before the process dies, then lets Android end it as before.
     * Called from `attachBaseContext`, before the content providers and Hilt run: the files
     * directory is only looked up once something actually crashed.
     */
    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { File(context.filesDir, FILE).writeText(report("thread ${thread.name}", stage, trace(error))) }
            previous?.uncaughtException(thread, error)
        }
    }

    /**
     * The part of the app that is starting or on screen, kept on disk too: a native crash leaves
     * nothing but this to say where it happened. Only a handful of places set it, rarely.
     */
    fun stage(context: Context, name: String) {
        stage = name
        runCatching { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_STAGE, name).commit() }
    }

    /**
     * How the last process ended, when Android says it crashed in native code or stopped
     * answering (API 30+). Call once on start, before [stage] is set again: the stored stage is
     * still the last process's. A Java crash has written its own report already.
     */
    fun recordLastExit(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val lastStage = prefs.getString(KEY_STAGE, null) ?: "?"
            val manager = context.getSystemService(ActivityManager::class.java) ?: return
            val exit = manager.getHistoricalProcessExitReasons(context.packageName, 0, 1).firstOrNull() ?: return
            if (exit.timestamp <= prefs.getLong(KEY_EXIT_SEEN, 0L)) return
            prefs.edit().putLong(KEY_EXIT_SEEN, exit.timestamp).apply()
            val kind = when (exit.reason) {
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
                ApplicationExitInfo.REASON_ANR -> "not responding (ANR)"
                else -> return
            }
            if (read(context) != null) return
            val details = buildString {
                appendLine("$kind · status ${exit.status} · ${exit.description.orEmpty()}")
                appendLine("at ${java.time.Instant.ofEpochMilli(exit.timestamp)}")
                // An ANR's trace is text; a native crash's is a binary tombstone, nothing to share.
                if (exit.reason == ApplicationExitInfo.REASON_ANR) {
                    exit.traceInputStream?.bufferedReader()?.use { appendLine(it.readText().take(8_000)) }
                }
            }
            File(context.filesDir, FILE).writeText(report("process", lastStage, details))
        }.onFailure { Log.w(TAG, "Reading the last exit failed", it) }
    }

    /**
     * For background work (syncing notifications, widgets, alarms, the update check): an error
     * there is logged and the work given up, instead of taking the whole app down — on some
     * phones (Honor, Huawei) the system's own services throw where others don't.
     */
    val background: CoroutineExceptionHandler = CoroutineExceptionHandler { _, error ->
        Log.e(TAG, "Background work failed", error)
    }

    /** A step of the start the app can do without: logged when it fails, never the end of it. */
    fun optional(what: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            Log.e(TAG, "Start: $what failed", e)
        }
    }

    /** The report of the last crash, if there was one since it was last dismissed. */
    fun read(context: Context): String? = runCatching { File(context.filesDir, FILE).takeIf { it.exists() }?.readText() }.getOrNull()?.takeIf { it.isNotBlank() }

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE).delete() }
    }

    private fun trace(error: Throwable) = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()

    private fun report(where: String, inStage: String, details: String): String = buildString {
        appendLine("POKYH ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}, ${BuildConfig.BUILD_TYPE})")
        // DISPLAY is the system's build name: on Honor phones it names the MagicOS version.
        appendLine("${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.DISPLAY}")
        appendLine("${java.time.OffsetDateTime.now()} · $where · in $inStage")
        appendLine()
        // The shareable text has room for the error and its causes, not for every frame.
        append(details.take(12_000))
    }
}
