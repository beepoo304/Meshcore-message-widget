package pl.beepoo.messagewidget

import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.util.Date

/** Wiersze listy na widgecie: awatar, nadawca, etykieta źródła, godzina i treść. */
class MessageListService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = Factory(applicationContext)

    private class Factory(private val context: Context) : RemoteViewsFactory {
        private var items: List<MeshMessage> = emptyList()
        private var mention = ""
        private var theme = UiTheme(true)

        override fun onCreate() = Unit
        override fun onDataSetChanged() {
            val settings = AppSettings(context)
            items = MessageStore.read(context).take(50)
            mention = settings.mentionName
            theme = UiTheme.of(settings)
        }
        override fun onDestroy() = Unit
        override fun getCount() = items.size
        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 1
        override fun getItemId(position: Int): Long {
            val message = items.getOrNull(position) ?: return position.toLong()
            // 64-bit stable ID (zamiast 32-bit String.hashCode).
            val key = "${message.kind.name}|${message.channel}|${message.id}"
            var hash = -3750763034362895579L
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
            row.setTextColor(R.id.row_sender, theme.text)
            row.setTextViewText(R.id.row_time, time(m.timestamp))
            row.setTextColor(R.id.row_time, theme.muted)
            row.setTextViewText(R.id.row_tag, m.tag(mention))
            row.setInt(R.id.row_tag, "setBackgroundResource", WidgetColors.tagBg(m.kind))
            row.setTextViewText(R.id.row_text, m.text)
            row.setTextColor(R.id.row_text, theme.muted)
            row.setOnClickFillInIntent(R.id.row_root, Intent().putExtra(MessagesActivity.EXTRA_MESSAGE_ID, m.id))
            return row
        }

        private fun initial(name: String): String =
            name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
    }

    companion object {
        /** Czas polski (Europe/Warsaw – czas letni/zimowy automatycznie): dziś "HH:mm", wcześniej "dd.MM HH:mm". */
        private val WARSAW = java.util.TimeZone.getTimeZone("Europe/Warsaw")

        fun time(ms: Long): String {
            val today = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.ROOT).apply { timeZone = WARSAW }
            val pattern = if (today.format(Date(ms)) == today.format(Date())) "HH:mm" else "dd.MM HH:mm"
            return java.text.SimpleDateFormat(pattern, java.util.Locale.ROOT).apply { timeZone = WARSAW }.format(Date(ms))
        }
    }
}
