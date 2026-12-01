package pl.beepoo.messagewidget

import android.content.BroadcastReceiver
import android.content.Context
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Jeden cykl pobierania: API → zapis → PUSH → widget. Wywoływany przez tykanie usługi
 * i na żądanie (⟳ na widgecie, przycisk w aplikacji) – jak ObserverRefresh w MESHCORE-WIDGET-OBSERVER-x2.
 */
object Refresher {
    private val executor = Executors.newSingleThreadExecutor()
    private val running = AtomicBoolean(false)
    private val pendingRefresh = AtomicBoolean(false)

    @Volatile var nextRefreshAtMs = 0L
    val busy: Boolean get() = running.get()

    /** Sekundy do następnego odświeżenia (licznik na widgecie). */
    fun remainingSeconds(context: Context): Long {
        if (busy) return 0L
        val interval = AppSettings(context).refreshSeconds.toLong()
        if (nextRefreshAtMs == 0L) return interval
        return ((nextRefreshAtMs - System.currentTimeMillis() + 999) / 1_000).coerceIn(0, interval)
    }

    /**
     * Odśwież teraz. [pending] – wynik goAsync() z odbiornika widgetu (zamykany po zakończeniu).
     * [done] – wywoływane na wątku roboczym po zakończeniu (także gdy cykl już trwał).
     */
    fun refreshNow(context: Context, pending: BroadcastReceiver.PendingResult? = null, done: (() -> Unit)? = null) {
        val app = context.applicationContext
        if (!running.compareAndSet(false, true)) {
            // Nie gub żądania ⟳, jeśli poprzednie pobieranie jeszcze trwa.
            pendingRefresh.set(true)
            pending?.finish()
            return
        }
        MessageWidgetProvider.updateHeader(app)
        executor.execute {
            val settings = AppSettings(app)
            try {
                val firstRun = !MessageStore.hasHistory(app)
                val result = MessageRepository(settings).fetchMessages()
                val fresh = MessageStore.merge(app, result.messages)
                MessageStore.setStatus(app, result.ok, result.server, result.failed)
                // Pierwsze pobranie po zmianie ustawień wypełnia listę bez zalewu powiadomień.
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
