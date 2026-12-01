package pl.beepoo.messagewidget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews

class MessageWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        widgetIds.forEach { updateWidget(context, manager, it) }
    }

    companion object {
        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, MessageWidgetProvider::class.java)
            manager.getAppWidgetIds(component).forEach { updateWidget(context, manager, it) }
        }

        private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.message_widget)
            val container = RemoteViews(context.packageName, R.layout.widget_message_row)
            val messages = MessageStore.read(context).take(5)
            views.removeAllViews(R.id.widget_messages)
            if (messages.isEmpty()) {
                val empty = RemoteViews(context.packageName, R.layout.widget_message_row)
                empty.setTextViewText(R.id.message_source, "MESHCORE")
                empty.setTextViewText(R.id.message_sender, "")
                empty.setTextViewText(R.id.message_text, "No messages yet")
                views.addView(R.id.widget_messages, empty)
            } else {
                messages.forEach { message ->
                    val row = RemoteViews(context.packageName, R.layout.widget_message_row)
                    row.setTextViewText(R.id.message_source, message.sourceLabel)
                    row.setTextViewText(R.id.message_sender, message.sender)
                    row.setTextViewText(R.id.message_text, message.text)
                    views.addView(R.id.widget_messages, row)
                }
            }
            views.setTextViewText(R.id.widget_status, "LIVE")
            views.setTextViewText(R.id.widget_footer, "Updated just now")
            manager.updateAppWidget(widgetId, views)
        }
    }
}
