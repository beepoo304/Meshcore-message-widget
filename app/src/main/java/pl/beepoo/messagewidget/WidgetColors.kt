package pl.beepoo.messagewidget

/** Kolory etykiet: DIRECT zielony, #kanał niebieski, PRV fioletowy, @wzmianka pomarańczowy. */
object WidgetColors {
    const val MUTED = 0xFF667781.toInt()
    const val ERROR = 0xFFE53935.toInt()

    fun accent(kind: MessageKind): Int = when (kind) {
        MessageKind.DIRECT -> 0xFF25D366.toInt()
        MessageKind.HASHTAG -> 0xFF34B7F1.toInt()
        MessageKind.PRIVATE -> 0xFFA66BFF.toInt()
        MessageKind.MENTION -> 0xFFFF9F1C.toInt()
    }

    fun tagBg(kind: MessageKind): Int = when (kind) {
        MessageKind.DIRECT -> R.drawable.tag_direct
        MessageKind.HASHTAG -> R.drawable.tag_hashtag
        MessageKind.PRIVATE -> R.drawable.tag_private
        MessageKind.MENTION -> R.drawable.tag_mention
    }

    private val AVATARS = intArrayOf(
        R.drawable.avatar_1, R.drawable.avatar_2, R.drawable.avatar_3,
        R.drawable.avatar_4, R.drawable.avatar_5, R.drawable.avatar_6
    )

    fun avatarBg(sender: String): Int = AVATARS[(sender.hashCode() and 0x7fffffff) % AVATARS.size]
}
