package pl.beepoo.messagewidget

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/**
 * Usługa pierwszoplanowa tykająca co sekundę – jak MonitorService w MESHCORE-WIDGET-OBSERVER-x2:
 * odświeża licznik na widgecie i po upływie globalnego interwału uruchamia [Refresher].
 */
class MessagePollingService : Service() {
    private val handler = Handler(Looper.getMainLooper())

    private val tick = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            if (!Refresher.busy && now >= Refresher.nextRefreshAtMs) Refresher.refreshNow(this@MessagePollingService)
            else MessageWidgetProvider.updateHeader(this@MessagePollingService)
            handler.postDelayed(this, 1_000L - now % 1_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createServiceChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        running = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_REFRESH) Refresher.nextRefreshAtMs = 0L
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(tick)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createServiceChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Nasłuch MeshCore", NotificationManager.IMPORTANCE_MIN)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        Notifier.createChannels(this)
    }

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ID)
        else @Suppress("DEPRECATION") Notification.Builder(this)
        val open = PendingIntent.getActivity(
            this, 1, Intent(this, MessagesActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return builder
            .setContentTitle("Mesh Messages")
            .setContentText("Nasłuch wiadomości MeshCore")
            .setSmallIcon(R.drawable.ic_stat_mail)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_REFRESH = "pl.beepoo.messagewidget.ACTION_REFRESH"
        private const val CHANNEL_ID = "meshcore_listener"
        private const val NOTIFICATION_ID = 2401

        @Volatile var running = false
            private set

        fun start(context: Context, refreshNow: Boolean = false) {
            val intent = Intent(context, MessagePollingService::class.java)
            if (refreshNow) intent.action = ACTION_REFRESH
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
                else context.startService(intent)
            } catch (_: Exception) {
                // Android 12+ może zablokować start z tła (np. po restarcie na Androidzie 15);
                // usługa ruszy po otwarciu aplikacji albo dotknięciu widgetu.
            }
        }
    }
}
