package pl.beepoo.messagewidget

import android.content.Context

class AppSettings(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("message_widget_settings", Context.MODE_PRIVATE)

    var serverUrl: String
        get() = preferences.getString(KEY_SERVER, DEFAULT_SERVER) ?: DEFAULT_SERVER
        set(value) = preferences.edit().putString(KEY_SERVER, value.trim().trimEnd('/')).apply()

    var refreshSeconds: Int
        get() = preferences.getInt(KEY_REFRESH, 5).coerceIn(5, 60)
        set(value) = preferences.edit().putInt(KEY_REFRESH, value.coerceIn(5, 60)).apply()

    var publicChannels: List<String>
        get() = preferences.getString(KEY_PUBLIC_CHANNELS, "").orEmpty()
            .lines().map(String::trim).filter(String::isNotBlank).map { it.removePrefix("#") }.distinct()
        set(value) = preferences.edit().putString(KEY_PUBLIC_CHANNELS, value.joinToString("\n")).apply()

    var privateChannels: List<PrivateChannelConfig>
        get() = preferences.getString(KEY_PRIVATE_CHANNELS, "").orEmpty().lines().mapNotNull { line ->
            val parts = line.split("|", limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank() && MeshCrypto.isValidChannelKey(parts[1])) {
                PrivateChannelConfig(parts[0].trim(), parts[1].trim().lowercase())
            } else null
        }
        set(value) = preferences.edit().putString(KEY_PRIVATE_CHANNELS, value.joinToString("\n") { "${it.name}|${it.secretHex}" }).apply()

    var directPrivateKey: String
        get() = preferences.getString(KEY_DIRECT_KEY, "").orEmpty()
        set(value) = preferences.edit().putString(KEY_DIRECT_KEY, value.trim().lowercase()).apply()

    var directContacts: List<DirectContact>
        get() = preferences.getString(KEY_CONTACTS, "").orEmpty().lines().mapNotNull { line ->
            val parts = line.split("|", limit = 2)
            if (parts.size == 2 && parts[1].trim().matches(Regex("(?i)^[0-9a-f]{64}$"))) {
                DirectContact(parts[0].trim().ifBlank { parts[1].take(8) }, parts[1].trim().lowercase())
            } else null
        }
        set(value) = preferences.edit().putString(KEY_CONTACTS, value.joinToString("\n") { "${it.name}|${it.publicKeyHex}" }).apply()

    var mentionName: String
        get() = preferences.getString(KEY_MENTION, "Pawel").orEmpty()
        set(value) = preferences.edit().putString(KEY_MENTION, value.trim().removePrefix("@")).apply()

    companion object {
        const val DEFAULT_SERVER = "https://live.meshcorekk.xyz"
        private const val KEY_SERVER = "server"
        private const val KEY_REFRESH = "refresh_seconds"
        private const val KEY_PUBLIC_CHANNELS = "public_channels"
        private const val KEY_PRIVATE_CHANNELS = "private_channels"
        private const val KEY_DIRECT_KEY = "direct_private_key"
        private const val KEY_CONTACTS = "direct_contacts"
        private const val KEY_MENTION = "mention_name"
    }
}
