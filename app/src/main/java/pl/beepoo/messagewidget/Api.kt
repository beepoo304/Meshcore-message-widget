package pl.beepoo.messagewidget

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Klient API CoreScope z przełączaniem między trzema serwerami: najpierw ostatni działający,
 * potem kolejne z listy. [failed] – serwery, które w tym obiekcie nie odpowiedziały.
 */
class Api(private val settings: AppSettings) {
    val failed = LinkedHashSet<String>()

    fun get(path: String): String {
        val servers = settings.servers
        if (servers.isEmpty()) throw java.io.IOException("No API server")
        val start = servers.indexOf(activeServer).coerceAtLeast(0)
        var last: Exception? = null
        for (i in servers.indices) {
            val server = servers[(start + i) % servers.size]
            try {
                val body = request(AppSettings.baseUrl(server) + path)
                activeServer = server
                failed -= server
                return body
            } catch (e: Exception) {
                last = e
                failed += server
            }
        }
        throw last ?: java.io.IOException("All API servers failed")
    }

    /** Nazwa węzła po kluczu publicznym: GET /api/nodes/{klucz} → node.name (jak w MESHCORE-WIDGET-OBSERVER-x2). */
    fun nodeName(publicKeyHex: String): String? = runCatching {
        JSONObject(get("/api/nodes/${publicKeyHex.trim().lowercase()}")).optJSONObject("node")
            ?.let { if (it.isNull("name")) null else it.optString("name").trim() }
            ?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /**
     * Nazwa kanału po kluczu:
     * 1) kanał hashtag z listy /api/channels, którego klucz SHA-256("#nazwa")[0..16] = podany klucz,
     * 2) kanał, którego pakiety serwer już odszyfrował (pole "channel" przy tym samym skrócie kanału).
     */
    fun channelName(keyHex: String): String? {
        val key = keyHex.trim().lowercase()
        val secret = MeshCrypto.unhex(key) ?: return null
        runCatching {
            val channels = JSONObject(get("/api/channels")).optJSONArray("channels")
            if (channels != null) for (i in 0 until channels.length()) {
                val name = channels.optJSONObject(i)?.optString("name").orEmpty()
                if (name.startsWith("#") && MeshCrypto.hex(hashtagKey(name)) == key) return name
            }
        }
        val hash = MeshCrypto.channelHash(secret)
        return runCatching {
            val packets = JSONObject(get("/api/packets?type=5&limit=500")).optJSONArray("packets") ?: return null
            for (i in 0 until packets.length()) {
                val p = packets.optJSONObject(i) ?: continue
                val d = p.optJSONObject("decoded_json") ?: JSONObject(p.optString("decoded_json"))
                if (d.optString("channelHashHex").toIntOrNull(16) != hash) continue
                val name = d.optString("channel").trim()
                if (name.isNotEmpty()) return name
            }
            null
        }.getOrNull()
    }

    private fun request(endpoint: String): String {
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Cache-Control", "no-cache")
            if (connection.responseCode !in 200..299) throw java.io.IOException("HTTP ${connection.responseCode}")
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        /** Serwer, który ostatnio odpowiedział. */
        @Volatile var activeServer: String? = null

        /** Klucz kanału hashtag: pierwsze 16 B SHA-256("#nazwa" małymi literami). */
        fun hashtagKey(name: String): ByteArray {
            val n = if (name.startsWith("#")) name else "#$name"
            return MessageDigest.getInstance("SHA-256").digest(n.lowercase().toByteArray(Charsets.UTF_8)).copyOf(16)
        }
    }
}
