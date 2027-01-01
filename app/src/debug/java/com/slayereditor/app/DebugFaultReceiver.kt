package com.slayereditor.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper

/**
 * Debug builds only: injects the failures CrashGuard handles, so recovery can be tested
 * from adb. Never part of a release build.
 *
 *   adb shell am broadcast -n com.slayereditor.app/.DebugFaultReceiver -a com.slayereditor.app.DEBUG_FAULT --es kind crash
 *   kind: crash (main thread) | bgcrash (worker thread) | freeze (--ei seconds N, main thread)
 */
class DebugFaultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val main = Handler(Looper.getMainLooper())
        when (intent.getStringExtra("kind")) {
            "crash" -> main.post { throw IllegalStateException("Debug fault: main-thread crash") }
            "bgcrash" -> Thread({ throw IllegalStateException("Debug fault: worker-thread crash") }, "debug-fault").start()
            "freeze" -> {
                val seconds = intent.getIntExtra("seconds", 8)
                main.post { Thread.sleep(seconds * 1000L) }
            }
        }
    }
}
