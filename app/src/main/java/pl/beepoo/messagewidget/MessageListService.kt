package pl.beepoo.messagewidget

import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.text.DateFormat
import java.util.Date

/** Wiersze listy na widgecie: awatar z inicjałem, nadawca, godzina, etykieta źródła i treść. */
class MessageListService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = Factory(applicationContext)

    private class Factory(private val context: Context) : RemoteViewsFactory {
        private var items: List<MeshMessage> = emptyList()
        private var mention = ""

        override fun onCreate() = Unit
        override fun onDataSetChanged() {
            items = MessageStore.read(context).take(50)
            mention = AppSettings(context).mentionName
        }
        override fun onDestroy() = Unit
        override fun getCount() = items.size
        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 1
        override fun getItemId(position: Int): Long {
            val message = items.getOrNull(position) ?: return position.toLong()
            // 64-bit stable ID (zamiast 32-bit String.hashCode). Kolizje mogły przywracać
            // pozycję ListView do niewłaściwego wiersza podczas odświeżania danych.
            val key = "${message.kind.name}|${message.channel}|${message.id}"
            var hash = -3750763034362895579L // FNV-1a offset basis
            key.forEach { char -> hash = (hash xor char.code.toLong()) * 1099511628211L }
            return hash
        }
        override fun hasStableIds() = true

        override fun getViewAt(position: Int): RemoteViews {
            val row = RemoteViews(context.packageName, R.layout.widget_message_row)
            val m = items.getOrNull(position) ?: return row
            row.setTextViewText(R.id.row_avatar, initial(m.sender))
            row.setInt(R.id.row_avatar, "setBackgroundResource", WidgetColors.avatarBg(m.sender))
            row.setTextViewText(R.id.row_sender, m.sender)
            row.setTextViewText(R.id.row_time, time(m.timestamp))
            row.setTextViewText(R.id.row_tag, m.tag(mention))
            row.setInt(R.id.row_tag, "setBackgroundResource", WidgetColors.tagBg(m.kind))
            row.setTextViewText(R.id.row_text, m.text)
            row.setOnClickFillInIntent(R.id.row_root, Intent())
            return row
        }

        private fun initial(name: String): String =
            name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"

        private fun time(ms: Long): String =
            if (DateUtils.isToday(ms)) DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ms))
            else DateFormat.getDateInstance(DateFormat.SHORT).format(Date(ms))
    }
}
