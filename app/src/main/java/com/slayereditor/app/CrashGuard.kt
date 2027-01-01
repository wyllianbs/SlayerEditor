package com.slayereditor.app

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File

/**
 * Catches what used to leave users on a black screen until they wiped the app's data:
 * a crash, or a main thread frozen so long that the user kills the app. Either one is
 * written to a local report and flagged, so the next start can open in a recovery mode
 * (see [takeRecoveryLevel]) instead of reloading the state that broke it.
 *
 * Nothing leaves the device unless the user shares a report. Crashes still reach the
 * system handler, so they keep showing up in Play Console's Android vitals.
 */
object CrashGuard {
    private const val PREFS = "slayer_health"
    private const val HANG_MS = 5_000L
    private const val HEALTHY_MS = 20_000L

    private lateinit var app: Application
    private val failures by lazy {
        FailureLog(app.getSharedPreferences(PREFS, Context.MODE_PRIVATE), File(app.filesDir, "diagnostics"))
    }

    /** Extra lines for a report (open tab sizes, etc.); must be safe off the main thread. */
    @Volatile var stateSummary: () -> String = { "" }

    @Volatile private var pendingLevel = 0
    @Volatile private var crashing = false

    /** The report of the crash or freeze that ended the previous run, if it did; null otherwise. */
    @Volatile var freshReport: File? = null
        private set

    fun install(application: Application) {
        app = application
        val start = failures.startRun()
        pendingLevel = start.streak
        freshReport = start.report

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            // From here the main thread waits on the system's crash dialog: not a freeze.
            crashing = true
            failures.record("crash") { report("crash", "Thread: ${thread.name}\n\n${e.stackTraceToString()}") }
            previous?.uncaughtException(thread, e)
        }
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: android.app.Activity) {
                visibleActivities.incrementAndGet()
                synchronized(visibility) { visibility.notifyAll() }
            }
            override fun onActivityStopped(activity: android.app.Activity) { visibleActivities.decrementAndGet() }
            override fun onActivityCreated(activity: android.app.Activity, state: android.os.Bundle?) {}
            override fun onActivityResumed(activity: android.app.Activity) {}
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivitySaveInstanceState(activity: android.app.Activity, state: android.os.Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) {}
        })
        startWatchdog()
    }

    // Only a freeze the user can see counts. In the background the system may pause the
    // main thread for minutes (process freezer, or a process started just to run Auto
    // Backup at night), which is not a hang and must not trigger recovery.
    private val visibleActivities = java.util.concurrent.atomic.AtomicInteger(0)
    private val visibility = Object()
    private const val PING_MS = 1_000L

    /**
     * 0 = normal start. 1 = the last run crashed or froze (or the user chose Safe start):
     * reopen without the editor tabs. 2 = it failed again after that: also reset the
     * interface settings. 3+ = still failing: reset everything saved. Read once.
     */
    fun takeRecoveryLevel(): Int = pendingLevel.also { pendingLevel = 0; safeStartOnly = false }

    /** True when the pending recovery comes only from the Safe start shortcut, with no failure behind it. */
    @Volatile var safeStartOnly = false
        private set

    /** The launcher's "Safe start" shortcut. */
    fun requestSafeStart() {
        if (pendingLevel == 0) safeStartOnly = true
        pendingLevel = maxOf(pendingLevel, 1)
    }

    fun latestReport(): File? = failures.latest()

    /** A copy kept beside the reports. Never throws: recovery goes on without it. */
    fun saveBackup(name: String, text: String) {
        if (::app.isInitialized) failures.write(name, text)
    }

    /**
     * Pings the main thread every second. If it has not answered for [HANG_MS], its stack
     * is saved and the exit flagged as bad; if it recovers, the flag is cleared again, so
     * only a freeze the user had to kill the app over triggers recovery.
     */
    private fun startWatchdog() {
        val main = Handler(Looper.getMainLooper())
        val started = SystemClock.uptimeMillis()
        Thread({
            val lastPong = java.util.concurrent.atomic.AtomicLong(SystemClock.uptimeMillis())
            var frozen = false
            var healthy = false
            while (true) {
                if (visibleActivities.get() <= 0) {
                    // Going to the background ran onStop on the main thread, so a freeze seen before is over.
                    if (frozen) {
                        frozen = false
                        failures.recovered()
                    }
                    // Nothing to watch while nothing is on screen: sleep until an activity starts
                    // (no wake-ups in the background).
                    try {
                        synchronized(visibility) { while (visibleActivities.get() <= 0) (visibility as Object).wait() }
                    } catch (_: InterruptedException) { return@Thread }
                    lastPong.set(SystemClock.uptimeMillis())
                }
                main.post { lastPong.set(SystemClock.uptimeMillis()) }
                try { Thread.sleep(PING_MS) } catch (_: InterruptedException) { return@Thread }
                if (crashing) return@Thread
                val now = SystemClock.uptimeMillis()
                if (visibleActivities.get() <= 0) continue
                val late = now - lastPong.get()
                if (late > HANG_MS && !frozen && !Debug.isDebuggerConnected()) {
                    frozen = true
                    val stack = Looper.getMainLooper().thread.stackTrace.joinToString("\n") { "    at $it" }
                    // This thread has no one to catch what it throws: the record must not
                    // (a full disk here used to turn a freeze into a crash).
                    failures.record("hang") { report("hang", "Main thread unresponsive for ${late / 1000}s:\n$stack") }
                } else if (late <= HANG_MS && frozen) {
                    frozen = false
                    failures.recovered()
                }
                if (!healthy && !frozen && now - started > HEALTHY_MS) {
                    healthy = true
                    failures.healthy()
                }
            }
        }, "slayer-watchdog").apply { isDaemon = true }.start()
    }

    private fun report(kind: String, body: String): String {
        val summary = try { stateSummary() } catch (_: Throwable) { "" }
        return buildString {
            appendLine("Slayer Editor $kind report")
            appendLine("Time: ${FailureLog.stamp()}")
            try {
                val pi = app.packageManager.getPackageInfo(app.packageName, 0)
                appendLine("App: ${pi.versionName} (${androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(pi)})")
            } catch (_: Exception) {}
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            if (summary.isNotBlank()) appendLine(summary.trimEnd())
            appendLine()
            appendLine(body)
        }
    }
}
