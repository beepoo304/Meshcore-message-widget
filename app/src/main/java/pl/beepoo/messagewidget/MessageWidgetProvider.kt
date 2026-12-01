package pl.beepoo.messagewidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.RemoteViews

/**
 * Widget w stylu WhatsAppa. ⟳ odświeża od razu (goAsync, jak w MESHCORE-WIDGET-OBSERVER-x2),
 * 1× dotknięcie wiadomości – ekran wiadomości, 2× – ustawienia.
 */
class MessageWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        widgetIds.forEach { updateWidget(context, manager, it) }
        if (!MessagePollingService.running) MessagePollingService.start(context)
    }

    override fun onEnabled(context: Context) {
        MessagePollingService.start(context, refreshNow = true)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_WIDGET_TAP) {
            val now = SystemClock.elapsedRealtime()
            val previous = lastTapTime
            if (previous != 0L && now - previous <= DOUBLE_TAP_WINDOW_MS) {
                pendingSingleTap?.let { tapHandler.removeCallbacks(it) }
                pendingSingleTap = null
                pendingTapResult?.finish()
                pendingTapResult = null
                lastTapTime = 0L
                context.startActivity(
                    Intent(context, MessagesActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
            } else {
                lastTapTime = now
                pendingTapResult?.finish()
                val result = goAsync()
                pendingTapResult = result
                val appContext = context.applicationContext
                val task = Runnable {
                    if (pendingTapResult === result) {
                        pendingTapResult = null
                        pendingSingleTap = null
                        lastTapTime = 0L
                        if (!MessagePollingService.running) MessagePollingService.start(appContext)
                        Refresher.refreshNow(appContext, result)
                    } else {
                        result.finish()
                    }
                }
                pendingSingleTap = task
                tapHandler.postDelayed(task, DOUBLE_TAP_WINDOW_MS)
            }
            return
        }
        if (intent.action == MessagePollingService.ACTION_REFRESH) {
            // Dotknięcie widgetu: Android pozwala wtedy uruchomić usługę z tła; pobranie od razu w odbiorniku.
            if (!MessagePollingService.running) MessagePollingService.start(context)
            Refresher.refreshNow(context, goAsync())
            return
        }
        super.onReceive(context, intent)
    }

    companion object {
        const val ACTION_WIDGET_TAP = "pl.beepoo.messagewidget.ACTION_WIDGET_TAP"
        private const val DOUBLE_TAP_WINDOW_MS = 350L
        private val tapHandler = Handler(Looper.getMainLooper())
        @Volatile private var lastTapTime = 0L
        private var pendingSingleTap: Runnable? = null
        private var pendingTapResult: PendingResult? = null

        private fun ids(context: Context): IntArray =
            AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, MessageWidgetProvider::class.java))

        /** Pełne odświeżenie: nagłówek, stopka i lista. */
        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val widgetIds = ids(context)
            widgetIds.forEach { updateWidget(context, manager, it) }
            @Suppress("DEPRECATION")
            manager.notifyAppWidgetViewDataChanged(widgetIds, R.id.widget_list)
        }

        /** Co sekundę: licznik odświeżania i ikona ⟳ / kręcąca się ikona. */
        fun updateHeader(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            ids(context).forEach { id ->
                val views = RemoteViews(context.packageName, R.layout.message_widget)
                bindHeader(context, views)
                manager.partiallyUpdateAppWidget(id, views)
            }
        }

        private fun bindHeader(context: Context, views: RemoteViews) {
            val busy = Refresher.busy
            views.setTextViewText(R.id.widget_countdown, "%02ds".format(Refresher.remainingSeconds(context)))
            views.setViewVisibility(R.id.widget_refresh_icon, if (busy) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.widget_refresh_spinner, if (busy) View.VISIBLE else View.GONE)
        }

        private fun tapIntent(context: Context, request: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context, request,
                Intent(context, MessageWidgetProvider::class.java).setAction(ACTION_WIDGET_TAP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val theme = UiTheme.of(AppSettings(context))
            val views = RemoteViews(context.packageName, R.layout.message_widget)
            views.setInt(R.id.widget_root, "setBackgroundResource", theme.widgetBg)
            views.setInt(R.id.widget_header, "setBackgroundResource", theme.widgetHeaderBg)
            views.setTextColor(R.id.widget_empty, theme.muted)
            bindHeader(context, views)

            val adapter = Intent(context, MessageListService::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                .putExtra("dark", theme.dark)
            adapter.data = Uri.parse(adapter.toUri(Intent.URI_INTENT_SCHEME))
            @Suppress("DEPRECATION")
            views.setRemoteAdapter(R.id.widget_list, adapter)
            views.setEmptyView(R.id.widget_list, R.id.widget_empty)

            // Odbiornik rozpoznaje pojedyncze i podwójne dotknięcie bez pośredniej Activity.
            val tap = tapIntent(context, 12)
            views.setOnClickPendingIntent(R.id.widget_root, tap)
            views.setOnClickPendingIntent(R.id.widget_title, tap)
            views.setOnClickPendingIntent(R.id.widget_empty, tap)
            views.setOnClickPendingIntent(R.id.widget_refresh, tap)
            views.setPendingIntentTemplate(R.id.widget_list, tap)

            bindApiStatus(context, views, theme)
            manager.updateAppWidget(widgetId, views)
        }

        /** Stopka: działające API albo czerwony komunikat o awarii i przełączeniu. */
        private fun bindApiStatus(context: Context, views: RemoteViews, theme: UiTheme) {
            val (text, error) = apiStatus(context)
            views.setTextViewText(R.id.widget_api_status, text)
            views.setTextColor(R.id.widget_api_status, if (error) theme.error else theme.muted)
        }

        /** Tekst stanu API (też do ekranu wiadomości): para (tekst, czy błąd). */
        fun apiStatus(context: Context): Pair<String, Boolean> {
            val servers = AppSettings(context).servers
            val failed = MessageStore.failed(context)
            val server = MessageStore.server(context)
            fun num(host: String) = "API" + (servers.indexOf(host) + 1).coerceAtLeast(1)
            return when {
                MessageStore.updatedAt(context) == 0L -> "Łączenie z API…" to false
                !MessageStore.isOnline(context) || server.isBlank() -> "✕ Wszystkie API padły" to true
                failed.isNotEmpty() -> "✕ ${failed.joinToString(", ") { num(it) }} padło → zmieniono na ${num(server)}" to true
                else -> "${num(server)} · $server" to false
            }
        }
    }
}
