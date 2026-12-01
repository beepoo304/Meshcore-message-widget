package pl.beepoo.messagewidget

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.Instant

/**
 * Pobiera wiadomości z API CoreScope (trzy serwery, przełączanie przy awarii):
 * - kanały #nazwa z listy – /api/channels/{hash}/messages; gdy serwer kanału nie zna,
 *   lokalne odszyfrowanie kluczem SHA-256("#nazwa"),
 * - kanały prywatne (klucz albo nazwa|klucz, także z QR) – lokalne odszyfrowanie pakietów GRP_TXT,
 * - Direct – lokalne odszyfrowanie pakietów TXT_MSG moim kluczem prywatnym i kluczami kontaktów,
 * - wzmianki @nazwa – tylko w kanałach z listy (hashtag i prywatnych).
 * Nazwy kanałów pochodzą z API.
 */
class MessageRepository(private val settings: AppSettings) {
    /** [server] – serwer, który odpowiedział; [failed] – serwery, które w tym cyklu nie odpowiedziały. */
    class Result(val messages: List<MeshMessage>, val ok: Boolean, val server: String?, val failed: List<String>)

    private val failedServers = LinkedHashSet<String>()

    private class ChannelKey(val name: String, val kind: MessageKind, val secret: ByteArray, val hash: Int)

    fun fetchMessages(): Result {
        val results = mutableListOf<MeshMessage>()
        var anyOk = false
        fun collect(block: () -> List<MeshMessage>) {
            runCatching(block).onSuccess { results.addAll(it); anyOk = true }
        }

        val known = runCatching { fetchChannelNames() }.onSuccess { anyOk = true }.getOrDefault(emptyMap())
        val localChannels = mutableListOf<ChannelKey>()

        settings.publicChannels.forEach { channel ->
            val apiName = known[channel.lowercase()]
            if (apiName != null) {
                collect { fetchHashtagChannel(apiName) }
            } else {
                // Kanał nieznany serwerowi: klucz hashtagu = pierwsze 16 B SHA-256("#nazwa").
                val name = "#$channel"
                val secret = MessageDigest.getInstance("SHA-256")
                    .digest(name.lowercase().toByteArray(Charsets.UTF_8)).copyOf(16)
                localChannels += ChannelKey(name, MessageKind.HASHTAG, secret, MeshCrypto.channelHash(secret))
            }
        }
        settings.privateChannels.forEach { cfg ->
            val secret = MeshCrypto.unhex(cfg.secretHex) ?: return@forEach
            localChannels += ChannelKey(cfg.name, MessageKind.PRIVATE, secret, MeshCrypto.channelHash(secret))
        }
        if (localChannels.isNotEmpty()) collect { fetchGroupPackets(localChannels) }

        val prvKey = settings.directPrivateKey
        if (MeshCrypto.isValidPrivateKey(prvKey) && settings.directContacts.isNotEmpty()) {
            collect { fetchDirect(prvKey) }
        }
        return Result(results, anyOk, activeServer.takeIf { anyOk }, failedServers.toList())
    }

    // ───────────── kanały hashtag znane serwerowi ─────────────

    /** Lista kanałów z API: nazwa bez "#" małymi literami -> nazwa/hash z API (np. "#test", "Public"). */
    private fun fetchChannelNames(): Map<String, String> {
        val channels = JSONObject(get("/api/channels")).optJSONArray("channels") ?: return emptyMap()
        val map = HashMap<String, String>()
        for (i in 0 until channels.length()) {
            val item = channels.optJSONObject(i) ?: continue
            val hash = item.optString("hash").ifBlank { item.optString("name") }
            if (hash.isBlank()) continue
            map[hash.removePrefix("#").lowercase()] = hash
            val name = item.optString("name")
            if (name.isNotBlank()) map.putIfAbsent(name.removePrefix("#").lowercase(), hash)
        }
        return map
    }

    private fun fetchHashtagChannel(hash: String): List<MeshMessage> {
        val messages = JSONObject(get("/api/channels/${Uri.encode(hash)}/messages?limit=30"))
            .optJSONArray("messages") ?: return emptyList()
        return buildList {
            for (index in 0 until messages.length()) {
                val item = messages.optJSONObject(index) ?: continue
                val text = item.optString("text").trim()
                if (text.isEmpty() || !mentions(text)) continue
                val sender = item.optString("sender").ifBlank { "Unknown" }
                val timestamp = item.optString("timestamp")
                val id = item.optString("packetHash").ifBlank {
                    item.optString("packetId").ifBlank { stableId("$hash|$sender|$timestamp|$text") }
                }
                add(MeshMessage(
                    id = id,
                    kind = MessageKind.MENTION,
                    channel = hash,
                    sender = sender,
                    text = text,
                    timestamp = parseTimestamp(timestamp)
                ))
            }
        }
    }

    // ───────────── pakiety GRP_TXT (typ 5): kanały z kluczem ─────────────

    private fun fetchGroupPackets(local: List<ChannelKey>): List<MeshMessage> {
        val packets = fetchPackets(5)
        return buildList {
            for (i in 0 until packets.length()) {
                val packet = packets.optJSONObject(i) ?: continue
                val decoded = decodedJson(packet) ?: continue
                val hash = decoded.optString("channelHashHex").toIntOrNull(16) ?: decoded.optInt("channelHash", -1)
                val keys = local.filter { it.hash == hash }
                if (keys.isEmpty()) continue
                val apiName = decoded.optString("channel").trim()

                var found: Triple<ChannelKey, String, String>? = null
                val mac = MeshCrypto.unhex(decoded.optString("mac"))
                val data = MeshCrypto.unhex(decoded.optString("encryptedData"))
                if (mac != null && data != null) {
                    for (key in keys) {
                        val plain = MeshCrypto.macThenDecrypt(key.secret, mac, data) ?: continue
                        val (sender, text) = MeshCrypto.splitChannelText(plain.text)
                        found = Triple(key, sender, text)
                        break
                    }
                } else if (decoded.optString("decryptionStatus") == "decrypted") {
                    // channelHash ma tylko 8 bitów. Bez MAC wolno zaufać wyłącznie dokładnej nazwie kanału,
                    // nigdy pojedynczemu kandydatowi po samym skrócie – grozi to obcymi kanałami.
                    val apiChannel = apiName.removePrefix("#").trim()
                    val key = keys.firstOrNull {
                        apiChannel.isNotBlank() &&
                            it.name.removePrefix("#").trim().equals(apiChannel, ignoreCase = true)
                    }
                    if (key != null) {
                        val (sender, text) = senderAndText(decoded)
                        found = Triple(key, sender, text)
                    }
                }
                val (key, sender, text) = found ?: continue
                if (text.isBlank()) continue
                // Kanały # pokazują wyłącznie wiadomości zawierające wzmiankę o użytkowniku.
                if (key.kind == MessageKind.HASHTAG && !mentions(text)) continue
                // Nazwa kanału z API, potem z listy/QR, w ostateczności skrót kanału.
                val channel = apiName.ifBlank { key.name }.ifBlank { "%02X".format(hash) }
                add(MeshMessage(
                    id = packet.optString("hash").ifBlank { packet.optString("id") }.ifBlank { stableId(packet.toString()) },
                    kind = if (mentions(text)) MessageKind.MENTION else key.kind,
                    channel = channel,
                    sender = sender,
                    text = text,
                    timestamp = parseTimestamp(packet.optString("timestamp"))
                ))
            }
        }
    }

    private fun senderAndText(decoded: JSONObject): Pair<String, String> {
        val raw = decoded.optString("text").trim()
        val sender = decoded.optString("sender")
        return if (sender.isNotBlank() && raw.startsWith("$sender: ")) sender to raw.removePrefix("$sender: ")
        else MeshCrypto.splitChannelText(raw)
    }

    // ───────────── pakiety TXT_MSG (typ 2): Direct ─────────────

    private fun fetchDirect(prvHex: String): List<MeshMessage> {
        val keys = directKeys(prvHex) ?: return emptyList()
        val packets = fetchPackets(2)
        return buildList {
            for (i in 0 until packets.length()) {
                val packet = packets.optJSONObject(i) ?: continue
                val decoded = decodedJson(packet) ?: continue
                if (!decoded.optString("destHash").equals(keys.myHash, ignoreCase = true)) continue
                val src = decoded.optString("srcHash").lowercase()
                val mac = MeshCrypto.unhex(decoded.optString("mac")) ?: continue
                val data = MeshCrypto.unhex(decoded.optString("encryptedData")) ?: continue
                for (contact in keys.contacts) {
                    if (contact.hash != src) continue
                    val plain = MeshCrypto.macThenDecrypt(contact.secret, mac, data) ?: continue
                    // flags >> 2: 0 = zwykły tekst, 2 = podpisany (4 bajty prefiksu nadawcy przed tekstem).
                    val text = when (plain.flags shr 2) {
                        0 -> plain.text
                        2 -> plain.text.drop(4)
                        else -> break
                    }
                    if (text.isBlank()) break
                    add(MeshMessage(
                        id = packet.optString("hash").ifBlank { packet.optString("id") }.ifBlank { stableId(packet.toString()) },
                        kind = MessageKind.DIRECT,
                        channel = "",
                        sender = contact.name,
                        text = text,
                        timestamp = parseTimestamp(packet.optString("timestamp"))
                    ))
                    break
                }
            }
        }
    }

    private class DirectContactKey(val name: String, val hash: String, val secret: ByteArray)
    private class DirectKeys(val myHash: String, val contacts: List<DirectContactKey>)

    /** Klucze Direct liczone raz dla danej konfiguracji (arytmetyka krzywej jest kosztowna). */
    private fun directKeys(prvHex: String): DirectKeys? {
        val contacts = settings.directContacts
        val cacheKey = prvHex + "|" + contacts.joinToString(",") { it.name + ":" + it.publicKeyHex }
        synchronized(Companion) {
            if (cachedKey == cacheKey) return cachedKeys
            val prv = MeshCrypto.unhex(prvHex) ?: return null
            val myPub = MeshCrypto.publicKey(prv)
            val keys = DirectKeys(
                myHash = MeshCrypto.hex(myPub.copyOf(1)),
                contacts = contacts.mapNotNull { c ->
                    val pub = MeshCrypto.unhex(c.publicKeyHex) ?: return@mapNotNull null
                    DirectContactKey(c.name, c.publicKeyHex.take(2).lowercase(), MeshCrypto.sharedSecret(prv, pub))
                }
            )
            cachedKey = cacheKey
            cachedKeys = keys
            return keys
        }
    }

    // ───────────── wspólne ─────────────

    private fun fetchPackets(type: Int): JSONArray =
        JSONObject(get("/api/packets?type=$type&limit=200")).optJSONArray("packets") ?: JSONArray()

    private fun decodedJson(packet: JSONObject): JSONObject? =
        packet.optJSONObject("decoded_json") ?: runCatching { JSONObject(packet.optString("decoded_json")) }.getOrNull()

    private fun mentions(text: String): Boolean {
        val name = settings.mentionName.trim()
        if (name.isEmpty()) return false
        val pattern = Regex("(?<![\\p{L}\\p{N}_])@(?:\\[" + Regex.escape(name) + "\\]|" +
            Regex.escape(name) + ")(?![\\p{L}\\p{N}_])", RegexOption.IGNORE_CASE)
        return pattern.containsMatchIn(text)
    }

    private fun stableId(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun parseTimestamp(value: String): Long {
        val numeric = value.trim().toLongOrNull()
        if (numeric != null) return if (numeric < 100_000_000_000L) numeric * 1_000L else numeric
        return runCatching { Instant.parse(value).toEpochMilli() }
            .getOrElse { System.currentTimeMillis() }
    }

    /**
     * Zapytanie z przełączaniem między trzema serwerami API: najpierw ostatni działający,
     * potem kolejne z listy. Pierwszy, który odpowie, zostaje zapamiętany.
     */
    private fun get(path: String): String {
        val servers = settings.servers
        if (servers.isEmpty()) throw java.io.IOException("No API server")
        val start = servers.indexOf(activeServer).coerceAtLeast(0)
        var last: Exception? = null
        for (i in servers.indices) {
            val server = servers[(start + i) % servers.size]
            try {
                val body = request(AppSettings.baseUrl(server) + path)
                activeServer = server
                failedServers -= server
                return body
            } catch (e: Exception) {
                last = e
                failedServers += server
            }
        }
        throw last ?: java.io.IOException("All API servers failed")
    }

    private fun request(endpoint: String): String {
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Cache-Control", "no-cache")
            if (connection.responseCode !in 200..299) {
                throw java.io.IOException("HTTP ${connection.responseCode}")
            }
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        /** Serwer, który ostatnio odpowiedział (pokazywany na widgecie). */
        @Volatile var activeServer: String? = null
        private var cachedKey: String? = null
        private var cachedKeys: DirectKeys? = null
    }
}
