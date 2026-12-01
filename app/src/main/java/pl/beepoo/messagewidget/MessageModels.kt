package pl.beepoo.messagewidget

/** Rodzaj wiadomości – decyduje o etykiecie na widgecie i o przełączniku PUSH. */
enum class MessageKind {
    DIRECT,
    HASHTAG,
    PRIVATE,
    MENTION;

    companion object {
        fun of(name: String?): MessageKind = entries.firstOrNull { it.name == name } ?: HASHTAG
    }
}

/**
 * @param channel nazwa kanału z API ("#bot", "#katowice", "Public", nazwa kanału prywatnego); pusta dla DIRECT.
 * @param kind DIRECT / HASHTAG / PRIVATE; wzmianka (@nazwa) w kanale z listy ma kind = MENTION.
 */
data class MeshMessage(
    val id: String,
    val kind: MessageKind,
    val channel: String,
    val sender: String,
    val text: String,
    val timestamp: Long
) {
    /** Etykieta na widgecie, np. "DIRECT", "#bot", "PRV Ekipa", "@Pawel · #katowice". */
    fun tag(mentionName: String): String = when (kind) {
        MessageKind.DIRECT -> "DIRECT"
        MessageKind.PRIVATE -> "PRV " + channel.removePrefix("#")
        MessageKind.HASHTAG -> channel.ifBlank { "#?" }
        MessageKind.MENTION -> "@$mentionName" + if (channel.isNotBlank()) " · $channel" else ""
    }
}

/** Kanał: nazwa (np. "#bot" albo nazwa PRV) i klucz hex (dla # może być pusty). */
data class ChannelConfig(val name: String, val secretHex: String)
data class DirectContact(val name: String, val publicKeyHex: String)
