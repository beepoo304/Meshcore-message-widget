package pl.beepoo.messagewidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews

/** Widget w stylu WhatsAppa: przewijana lista wiadomości z awatarem, nazwą, godziną i etykietą źródła. */
class MessageWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        widgetIds.forEach { updateWidget(context, manager, it) }
        if (!MessagePollingService.running) MessagePollingService.start(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == MessagePollingService.ACTION_REFRESH) {
            MessagePollingService.start(context, refreshNow = true)
        }
    }

    companion object {
        private fun ids(context: Context): IntArray =
            AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, MessageWidgetProvider::class.java))

        /** Pełne odświeżenie: nagłówek + lista. */
        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val widgetIds = ids(context)
            widgetIds.forEach { updateWidget(context, manager, it) }
            @Suppress("DEPRECATION")
            manager.notifyAppWidgetViewDataChanged(widgetIds, R.id.widget_list)
        }

        /** Co sekundę: tylko licznik odświeżania i ikona ⟳. */
        fun updateHeader(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            ids(context).forEach { id ->
                val views = RemoteViews(context.packageName, R.layout.message_widget)
                bindHeader(context, views)
                manager.partiallyUpdateAppWidget(id, views)
            }
        }

        private fun bindHeader(context: Context, views: RemoteViews) {
            val busy = MessagePollingService.busy
            views.setTextViewText(R.id.widget_countdown, "%02ds".format(MessagePollingService.remainingSeconds(context)))
            views.setViewVisibility(R.id.widget_refresh_icon, if (busy) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.widget_refresh_spinner, if (busy) View.VISIBLE else View.GONE)
        }

        private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.message_widget)
            bindHeader(context, views)

            // Lista (RemoteViewsService) – przewijana jak w WhatsAppie.
            val adapter = Intent(context, MessageListService::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            adapter.data = Uri.parse(adapter.toUri(Intent.URI_INTENT_SCHEME))
            @Suppress("DEPRECATION")
            views.setRemoteAdapter(R.id.widget_list, adapter)
            views.setEmptyView(R.id.widget_list, R.id.widget_empty)

            val openApp = PendingIntent.getActivity(
                context, 10, Intent(context, SettingsActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_title, openApp)
            val refresh = PendingIntent.getBroadcast(
                context, 12,
                Intent(context, MessageWidgetProvider::class.java).setAction(MessagePollingService.ACTION_REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            // Dotknięcie tła, pustej listy, wiersza lub ikony zleca natychmiastowy polling.
            views.setOnClickPendingIntent(R.id.widget_root, refresh)
            views.setOnClickPendingIntent(R.id.widget_empty, refresh)
            views.setPendingIntentTemplate(R.id.widget_list, PendingIntent.getBroadcast(
                context, 13,
                Intent(context, MessageWidgetProvider::class.java).setAction(MessagePollingService.ACTION_REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            ))
            views.setOnClickPendingIntent(R.id.widget_refresh, refresh)

            bindApiStatus(context, views)
            manager.updateAppWidget(widgetId, views)
        }

        /** Stopka: działające API (szare) albo czerwony komunikat o awarii i przełączeniu. */
        private fun bindApiStatus(context: Context, views: RemoteViews) {
            val servers = AppSettings(context).servers
            val failed = MessageStore.failed(context)
            val server = MessageStore.server(context)
            fun num(host: String) = "API" + (servers.indexOf(host) + 1).coerceAtLeast(1)
            val updated = MessageStore.updatedAt(context)
            val (text, color) = when {
                updated == 0L -> "Łączenie z API…" to WidgetColors.MUTED
                !MessageStore.isOnline(context) || server.isBlank() -> "✕ Wszystkie API padły" to WidgetColors.ERROR
                failed.isNotEmpty() -> "✕ ${failed.joinToString(", ") { num(it) }} padło → zmieniono na ${num(server)}" to WidgetColors.ERROR
                else -> "${num(server)} · $server" to WidgetColors.MUTED
            }
            views.setTextViewText(R.id.widget_api_status, text)
            views.setTextColor(R.id.widget_api_status, color)
        }
    }
}
