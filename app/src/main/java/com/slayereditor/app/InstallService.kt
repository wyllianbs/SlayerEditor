package com.slayereditor.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.slayereditor.app.engine.AppStrings

/**
 * Keeps the app running while packages install (the first-run selection, a language
 * server, or `apt` typed in a terminal), so leaving the app no longer pauses or kills
 * the install: without it, Android freezes a cached app in the background. It only
 * shows a notification that says what the install is doing (see [update]); the work itself
 * runs in the terminals as before. Started and stopped by the view model, which watches
 * for installs.
 */
class InstallService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISMISSED) {
            synchronized(lock) { if (running) dismissed = true else stopSelf() }
            return START_NOT_STICKY
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        synchronized(lock) {
            try {
                createChannel(this)
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(this, status), type)
                running = owner != null
            } catch (_: Exception) {
                // Not allowed now (e.g. started from the background): nothing to keep alive.
                running = false
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        synchronized(lock) { running = false }
        super.onDestroy()
    }

    // Android 15 caps data-sync services (6 h a day): stop when told to.
    override fun onTimeout(startId: Int, fgsType: Int) {
        synchronized(lock) { running = false }
        stopSelf()
    }

    companion object {
        private const val CHANNEL = "installs"
        private const val NOTIFICATION_ID = 6973
        private const val ACTION_DISMISSED = "dismissed"

        // Guards the ones below: a text posted while the service stops would leave behind
        // a notification that nothing removes.
        private val lock = Any()
        // Who started it last (null: nobody wants it), and whether its notification is up.
        private var owner: Any? = null
        private var running = false
        // The user swiped the notification away (Android 14 and later allow it): the next
        // text does not bring it back, the next install does.
        private var dismissed = false
        private var status: String? = null

        /** Shows the notification with a text; replaced in tests, where Android's classes do nothing. */
        internal var post: (Context, String?) -> Unit = { context, text ->
            (context.getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .notify(NOTIFICATION_ID, notification(context, text))
        }

        /**
         * Starts it for [by]; false when Android does not allow it right now. Called with the
         * app on screen, so a plain start is enough: startForegroundService() makes Android
         * close the app when the service does not answer in ~10 s, and on a slow device the
         * first WebView keeps the main thread busy for longer (seen on Android 11 and 12, on
         * the very first start). [onStartCommand] still brings the service to the foreground.
         */
        fun start(context: Context, by: Any): Boolean {
            synchronized(lock) {
                owner = by
                dismissed = false
            }
            return try {
                context.startService(Intent(context, InstallService::class.java)) != null
            } catch (_: Exception) {
                false
            }
        }

        /** Stops it, unless another one than [by] has started it since (the app was opened again). */
        fun stop(context: Context, by: Any) {
            synchronized(lock) {
                if (owner != null && owner !== by) return
                owner = null
                running = false
                status = null
            }
            context.stopService(Intent(context, InstallService::class.java))
        }

        /** What the install is doing now ("Downloading: 35%"), or null for the general text. */
        fun update(context: Context, text: String?) {
            synchronized(lock) {
                if (text == status) return
                status = text
                if (running && !dismissed) post(context, text)
            }
        }

        /** Shows the notification again: one posted before the user allowed notifications stays hidden. */
        fun repost(context: Context) {
            synchronized(lock) { if (running) post(context, status) }
        }

        private fun createChannel(context: Context) {
            (context.getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(
                NotificationChannel(CHANNEL, strings(context).get(R.string.install_notification_channel), NotificationManager.IMPORTANCE_LOW)
            )
        }

        /** The app's language, as the status comes in: before Android 13 a service only has the system's. */
        private fun strings(context: Context) = AppStrings(context) {
            context.getSharedPreferences("slayer_editor", MODE_PRIVATE).getString("app_language", null) ?: "system"
        }

        private fun notification(context: Context, text: String?): Notification {
            val strings = strings(context)
            val general = strings.get(R.string.install_notification_text)
            val open = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val dismiss = PendingIntent.getService(
                context, 0,
                Intent(context, InstallService::class.java).setAction(ACTION_DISMISSED),
                PendingIntent.FLAG_IMMUTABLE,
            )
            return NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(strings.get(R.string.install_notification_title))
                .setContentText(text ?: general)
                // Expanded: the whole line, and that other apps can be used meanwhile.
                .setStyle(NotificationCompat.BigTextStyle().bigText(listOfNotNull(text, general).joinToString("\n")))
                .setProgress(0, 0, true)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .setDeleteIntent(dismiss)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build()
        }
    }
}
