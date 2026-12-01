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
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Usługa pierwszoplanowa tykająca co sekundę – jak MonitorService w MESHCORE-WIDGET-OBSERVER-x2:
 * odlicza globalny interwał (pokazany na widgecie), po jego upływie pobiera wiadomości,
 * zapisuje je, wysyła PUSH i odświeża widget. ACTION_REFRESH = odśwież teraz (ikona ⟳ na widgecie).
 */
class MessagePollingService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val polling = AtomicBoolean(false)
    private val forceRefresh = AtomicBoolean(false)

    private val tick = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            // Żądanie odświeżenia pozostaje w kolejce także wtedy, gdy poprzedni polling jeszcze trwa.
            if (!polling.get() && (forceRefresh.getAndSet(false) || now >= nextRefreshAtMs)) poll()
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
        if (intent?.action == ACTION_REFRESH) forceRefresh.set(true)
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(tick)
        executor.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun poll() {
        if (!polling.compareAndSet(false, true)) return
        busy = true
        MessageWidgetProvider.updateHeader(this)
        executor.execute {
            val settings = AppSettings(this)
            try {
                val firstRun = !MessageStore.hasHistory(this)
                val result = MessageRepository(settings).fetchMessages()
                val fresh = MessageStore.merge(this, result.messages)
                MessageStore.setStatus(this, result.ok, result.server, result.failed)
                // Pierwsze pobranie po instalacji/zmianie ustawień wypełnia listę bez zalewu powiadomień.
                if (!firstRun) Notifier.notifyNew(this, settings, fresh)
            } catch (_: Exception) {
                MessageStore.setStatus(this, false, null, settings.servers)
            } finally {
                nextRefreshAtMs = System.currentTimeMillis() + settings.refreshSeconds * 1_000L
                busy = false
                polling.set(false)
                handler.post { MessageWidgetProvider.refreshAll(this) }
            }
        }
    }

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
            this, 1, Intent(this, SettingsActivity::class.java),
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
        @Volatile var busy = false
            private set
        @Volatile private var nextRefreshAtMs = 0L

        /** Sekundy do następnego odświeżenia (licznik na widgecie). */
        fun remainingSeconds(context: Context): Long {
            if (busy) return 0L
            val interval = AppSettings(context).refreshSeconds.toLong()
            if (nextRefreshAtMs == 0L) return interval
            return ((nextRefreshAtMs - System.currentTimeMillis() + 999) / 1_000).coerceIn(0, interval)
        }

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
