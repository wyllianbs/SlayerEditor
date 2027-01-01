package com.slayereditor.app

import android.content.SharedPreferences
import androidx.core.content.edit
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What [CrashGuard] keeps between runs: the report files in [dir] and, in [prefs], whether
 * the last run ended badly and how many did in a row.
 *
 * It is used while the app is already in trouble: dying, frozen, maybe because the disk is
 * full. So nothing here throws, and a report that cannot be written is only a missing
 * report: the bad exit is still flagged, and the next start still opens in recovery.
 */
internal class FailureLog(private val prefs: SharedPreferences, private val dir: File) {
    /** How the last run ended: bad exits in a row (0 = fine) and the report of the last one, if it was written. */
    class Start(val streak: Int, val report: File?)

    /** Reads how the last run ended and starts counting this one. */
    fun startRun(): Start {
        val bad = prefs.getBoolean(KEY_BAD_EXIT, false)
        val streak = if (bad) prefs.getInt(KEY_STREAK, 0) + 1 else 0
        val report = when {
            !bad -> null
            // Flagged by a version before 4.0.8, which set the flag only after a report.
            !prefs.contains(KEY_REPORT) -> latest()
            else -> prefs.getString(KEY_REPORT, "").orEmpty().takeIf { it.isNotEmpty() }?.let { File(dir, it) }?.takeIf { it.isFile }
        }
        prefs.edit(commit = true) { putBoolean(KEY_BAD_EXIT, false).putInt(KEY_STREAK, streak).remove(KEY_REPORT) }
        return Start(streak, report)
    }

    /**
     * Saves the report [text] of a "crash" or "hang" and flags the exit as bad. The flag is
     * written with commit, not apply: the process may die right after, before a background
     * write would happen.
     */
    fun record(kind: String, text: () -> String) {
        val report = try { write("$kind-${stamp()}.txt", text()) } catch (_: Throwable) { null }
        try {
            prefs.edit(commit = true) { putBoolean(KEY_BAD_EXIT, true).putString(KEY_REPORT, report?.name.orEmpty()) }
        } catch (_: Throwable) {}
    }

    /** The freeze recorded last is over: the exit is not a bad one after all. */
    fun recovered() {
        prefs.edit(commit = true) { putBoolean(KEY_BAD_EXIT, false).remove(KEY_REPORT) }
    }

    /** The app has run well for a while: the next failure starts a new series. */
    fun healthy() {
        prefs.edit { putInt(KEY_STREAK, 0) }
    }

    fun latest(): File? = reports().maxByOrNull { it.lastModified() }

    /** Writes [name] in the folder (recreated when it is gone); null when it cannot. */
    fun write(name: String, text: String): File? {
        val file = File(dir, name)
        return try {
            if (!dir.isDirectory) { dir.delete(); dir.mkdirs() }
            file.writeText(text)
            reports().sortedByDescending { it.lastModified() }.drop(MAX_REPORTS).forEach { it.delete() }
            file
        } catch (_: Throwable) {
            // A full disk can leave an empty or cut file behind: no report is better than half of one.
            try { file.delete() } catch (_: Throwable) {}
            null
        }
    }

    private fun reports(): List<File> = dir.listFiles { f -> f.name.endsWith(".txt") }?.toList().orEmpty()

    companion object {
        private const val KEY_BAD_EXIT = "bad_exit"
        private const val KEY_STREAK = "bad_exit_streak"
        private const val KEY_REPORT = "bad_exit_report"
        private const val MAX_REPORTS = 5

        fun stamp(): String = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
    }
}
