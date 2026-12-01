package pl.beepoo.messagewidget

data class MeshMessage(
    val id: String,
    val sourceLabel: String,
    val sender: String,
    val text: String,
    val timestamp: Long
)

data class PrivateChannelConfig(val name: String, val secretHex: String)
data class DirectContact(val name: String, val publicKeyHex: String)
