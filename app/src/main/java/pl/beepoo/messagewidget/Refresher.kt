package pl.beepoo.messagewidget

import android.content.BroadcastReceiver
import android.content.Context
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Jeden cykl pobierania: API → SQLite → PUSH → widget.
 * Historia jest ładowana z lokalnej bazy niezależnie od stanu sieci.
 */
object Refresher {
    private val executor = Executors.newSingleThreadExecutor()
    private val running = AtomicBoolean(false)
    private val pendingRefresh = AtomicBoolean(false)

    @Volatile var nextRefreshAtMs = 0L
    val busy: Boolean get() = running.get()

    fun remainingSeconds(context: Context): Long {
        if (busy) return 0L
        val interval = AppSettings(context).refreshSeconds.toLong()
        if (nextRefreshAtMs == 0L) return interval
        return ((nextRefreshAtMs - System.currentTimeMillis() + 999) / 1_000)
            .coerceIn(0, interval)
    }

    fun refreshNow(
        context: Context,
        pending: BroadcastReceiver.PendingResult? = null,
        done: (() -> Unit)? = null
    ) {
        val app = context.applicationContext
        if (!running.compareAndSet(false, true)) {
            pendingRefresh.set(true)
            pending?.finish()
            return
        }

        MessageWidgetProvider.updateHeader(app)
        executor.execute {
            val settings = AppSettings(app)
            try {
                val firstRun = !MessageStore.hasHistory(app)
                val result = MessageRepository(settings, app).fetchMessages()
                val fresh = MessageStore.merge(app, result.messages)
                MessageStore.setStatus(app, result.ok, result.server, result.failed)
                if (!firstRun) Notifier.notifyNew(app, settings, fresh)
            } catch (_: Exception) {
                MessageStore.setStatus(app, false, null, settings.servers)
            } finally {
                nextRefreshAtMs = System.currentTimeMillis() + settings.refreshSeconds * 1_000L
                running.set(false)
                MessageWidgetProvider.refreshAll(app)
                MessagesActivity.notifyChanged()
                done?.invoke()
                pending?.finish()
                if (pendingRefresh.getAndSet(false)) refreshNow(app)
            }
        }
    }
}
