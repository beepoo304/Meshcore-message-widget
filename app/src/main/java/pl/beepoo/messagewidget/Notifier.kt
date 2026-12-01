package pl.beepoo.messagewidget

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/** Powiadomienia PUSH z kopertą na pasku statusu – osobny kanał systemowy i przełącznik dla każdego rodzaju. */
object Notifier {
    private const val MAX_PER_POLL = 5

    private fun channelId(kind: MessageKind) = "msg_" + kind.name.lowercase()

    private fun channelName(kind: MessageKind) = when (kind) {
        MessageKind.DIRECT -> "Wiadomości DIRECT"
        MessageKind.HASHTAG -> "Kanały #"
        MessageKind.PRIVATE -> "Kanały PRV"
        MessageKind.MENTION -> "Wzmianki @"
    }

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        MessageKind.entries.forEach { kind ->
            val importance = if (kind == MessageKind.HASHTAG) NotificationManager.IMPORTANCE_DEFAULT
            else NotificationManager.IMPORTANCE_HIGH
            nm.createNotificationChannel(NotificationChannel(channelId(kind), channelName(kind), importance))
        }
    }

    fun enabled(settings: AppSettings, kind: MessageKind) = when (kind) {
        MessageKind.DIRECT -> settings.pushDirect
        MessageKind.HASHTAG -> settings.pushHashtag
        MessageKind.PRIVATE -> settings.pushPrivate
        MessageKind.MENTION -> settings.pushMentions
    }

    fun notifyNew(context: Context, settings: AppSettings, fresh: List<MeshMessage>) {
        if (fresh.isEmpty()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        createChannels(context)
        val nm = context.getSystemService(NotificationManager::class.java)
        fresh.filter { enabled(settings, it.kind) }
            .sortedBy(MeshMessage::timestamp)
            .takeLast(MAX_PER_POLL)
            .forEach { m ->
                // Dotknięcie powiadomienia: ekran wiadomości z zaznaczoną tą wiadomością.
                val open = PendingIntent.getActivity(
                    context, m.id.hashCode(),
                    Intent(context, MessagesActivity::class.java).putExtra(MessagesActivity.EXTRA_MESSAGE_ID, m.id)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(context, channelId(m.kind))
                else @Suppress("DEPRECATION") Notification.Builder(context)
                val notification = builder
                    .setSmallIcon(R.drawable.ic_stat_mail)
                    .setColor(WidgetColors.accent(m.kind))
                    .setContentTitle(m.sender)
                    .setSubText(m.tag(settings.mentionName))
                    .setContentText(m.text)
                    .setStyle(Notification.BigTextStyle().bigText(m.text))
                    .setWhen(m.timestamp)
                    .setShowWhen(true)
                    .setAutoCancel(true)
                    .setContentIntent(open)
                    .build()
                nm.notify(m.id.hashCode(), notification)
            }
    }
}
