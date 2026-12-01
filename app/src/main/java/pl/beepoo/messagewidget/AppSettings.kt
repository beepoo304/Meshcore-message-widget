package pl.beepoo.messagewidget

import android.content.Context

class AppSettings(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("message_widget_settings", Context.MODE_PRIVATE)

    /** Trzy serwery API w kolejności przełączania (gdy jeden padnie, używany jest kolejny). */
    val servers: List<String>
        get() = (1..3).map(::server).filter(String::isNotBlank).distinct()

    fun server(slot: Int): String =
        normalizeHost(preferences.getString("server_$slot", null) ?: DEFAULT_SERVERS[slot - 1])

    fun setServers(values: List<String>) {
        val edit = preferences.edit()
        (1..3).forEach { slot -> edit.putString("server_$slot", normalizeHost(values.getOrNull(slot - 1).orEmpty())) }
        edit.apply()
    }

    /** Globalny interwał odświeżania (s) – jak w MESHCORE-WIDGET-OBSERVER-x2. */
    var refreshSeconds: Int
        get() = preferences.getInt(KEY_REFRESH, 10).coerceIn(MIN_INTERVAL, MAX_INTERVAL)
        set(value) = preferences.edit().putInt(KEY_REFRESH, value.coerceIn(MIN_INTERVAL, MAX_INTERVAL)).apply()

    /** Kanały hashtag (#bot, #katowice): nazwa zawsze z "#", klucz opcjonalny (pusty = SHA-256 z nazwy). */
    var hashtagChannels: List<ChannelConfig>
        get() = preferences.getString(KEY_PUBLIC_CHANNELS, "").orEmpty().lines().mapNotNull(::parseHashtagChannel)
            .distinctBy { it.name.lowercase() }
        set(value) = preferences.edit().putString(KEY_PUBLIC_CHANNELS,
            value.joinToString("\n") { if (it.secretHex.isBlank()) it.name else "${it.name}|${it.secretHex}" }).apply()

    /** Kanały prywatne: "nazwa|klucz" albo sam klucz (nazwa wtedy z API albo skrót kanału). */
    var privateChannels: List<ChannelConfig>
        get() = preferences.getString(KEY_PRIVATE_CHANNELS, "").orEmpty().lines().mapNotNull(::parsePrivateChannel)
            .distinctBy { it.secretHex }
        set(value) = preferences.edit().putString(KEY_PRIVATE_CHANNELS,
            value.joinToString("\n") { if (it.name.isBlank()) it.secretHex else "${it.name}|${it.secretHex}" }).apply()

    /** Nazwa mojego węzła pobrana z API (na podstawie klucza prywatnego). */
    var myNodeName: String
        get() = preferences.getString("my_node_name", "").orEmpty()
        set(value) = preferences.edit().putString("my_node_name", value.trim()).apply()

    /** Motyw aplikacji i widgetu: ciemny (domyślnie) albo jasny. */
    var darkTheme: Boolean
        get() = preferences.getBoolean("dark_theme", true)
        set(value) = preferences.edit().putBoolean("dark_theme", value).apply()

    var directPrivateKey: String
        get() = preferences.getString(KEY_DIRECT_KEY, "").orEmpty()
        set(value) = preferences.edit().putString(KEY_DIRECT_KEY, value.trim().lowercase()).apply()

    var directContacts: List<DirectContact>
        get() = preferences.getString(KEY_CONTACTS, "").orEmpty().lines().mapNotNull(::parseContact)
        set(value) = preferences.edit().putString(KEY_CONTACTS, value.joinToString("\n") { "${it.name}|${it.publicKeyHex}" }).apply()

    var mentionName: String
        get() = preferences.getString(KEY_MENTION, "Pawel").orEmpty()
        set(value) = preferences.edit().putString(KEY_MENTION, value.trim().removePrefix("@")).apply()

    var pushDirect: Boolean
        get() = preferences.getBoolean("push_direct", true)
        set(value) = preferences.edit().putBoolean("push_direct", value).apply()

    var pushHashtag: Boolean
        get() = preferences.getBoolean("push_hashtag", false)
        set(value) = preferences.edit().putBoolean("push_hashtag", value).apply()

    var pushPrivate: Boolean
        get() = preferences.getBoolean("push_private", true)
        set(value) = preferences.edit().putBoolean("push_private", value).apply()

    var pushMentions: Boolean
        get() = preferences.getBoolean("push_mentions", true)
        set(value) = preferences.edit().putBoolean("push_mentions", value).apply()

    companion object {
        val DEFAULT_SERVERS = listOf("meshcorekk.xyz", "mc.inside.net.pl", "analyzer.marwoj.net")
        const val MIN_INTERVAL = 2
        const val MAX_INTERVAL = 60
        private const val KEY_REFRESH = "refresh_interval_sec"
        private const val KEY_PUBLIC_CHANNELS = "public_channels"
        private const val KEY_PRIVATE_CHANNELS = "private_channels"
        private const val KEY_DIRECT_KEY = "direct_private_key"
        private const val KEY_CONTACTS = "direct_contacts"
        private const val KEY_MENTION = "mention_name"
        private val HEX64 = Regex("(?i)^[0-9a-f]{64}$")

        fun normalizeHost(host: String): String =
            host.trim().removePrefix("https://").removePrefix("http://").trimEnd('/')

        fun baseUrl(host: String): String {
            val h = host.trim().trimEnd('/')
            return if (h.startsWith("http://") || h.startsWith("https://")) h else "https://$h"
        }

        /** "#nazwa" albo "#nazwa|klucz". */
        fun parseHashtagChannel(line: String): ChannelConfig? {
            val parts = line.trim().split("|", limit = 2)
            val raw = parts[0].trim().removePrefix("#")
            if (raw.isEmpty() || raw.any { it.isWhitespace() }) return null
            val key = parts.getOrNull(1)?.trim().orEmpty()
            if (key.isNotEmpty() && !MeshCrypto.isValidChannelKey(key)) return null
            return ChannelConfig("#$raw", key.lowercase())
        }

        fun parsePrivateChannel(line: String): ChannelConfig? {
            val t = line.trim()
            if (t.isEmpty()) return null
            val parts = t.split("|", limit = 2)
            val name = if (parts.size == 2) parts[0].trim() else ""
            val key = parts.last().trim()
            return if (MeshCrypto.isValidChannelKey(key)) ChannelConfig(name, key.lowercase()) else null
        }

        fun parseContact(line: String): DirectContact? {
            val parts = line.trim().split("|", limit = 2)
            val name = if (parts.size == 2) parts[0].trim() else ""
            val key = parts.last().trim()
            return if (HEX64.matches(key)) DirectContact(name.ifBlank { key.take(8).uppercase() }, key.lowercase()) else null
        }
    }
}
