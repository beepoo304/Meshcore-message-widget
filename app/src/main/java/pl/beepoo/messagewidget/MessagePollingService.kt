package pl.beepoo.messagewidget

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MessagePollingService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val polling = AtomicBoolean(false)

    private val pollTask = object : Runnable {
        override fun run() {
            if (polling.compareAndSet(false, true)) {
                executor.execute {
                    try {
                        val settings = AppSettings(this@MessagePollingService)
                        val messages = MessageRepository(settings).fetchMessages()
                        MessageStore.merge(this@MessagePollingService, messages)
                        MessageWidgetProvider.refreshAll(this@MessagePollingService)
                    } catch (_: Exception) {
                    } finally {
                        polling.set(false)
                        handler.postDelayed(this, AppSettings(this@MessagePollingService).refreshSeconds * 1_000L)
                    }
                }
            } else {
                handler.postDelayed(this, 1_000L)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        handler.removeCallbacks(pollTask)
        handler.post(pollTask)
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(pollTask)
        executor.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "MeshCore message reception",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("Message Widget")
            .setContentText("Listening for MeshCore messages")
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "meshcore_messages"
        private const val NOTIFICATION_ID = 2401
    }
}
