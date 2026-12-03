package pl.beepoo.messagewidget

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.time.Instant

/**
 * Pobiera wiadomości z API CoreScope:
 * - kanały hashtag i prywatne: wyłącznie wiadomości zawierające wzmiankę o użytkowniku,
 * - DIRECT odszyfrowany kluczem użytkownika i kluczami kontaktów.
 *
 * API udostępnia bieżące okno pakietów. Hashe pakietów są utrwalane w SQLite,
 * dzięki czemu restart procesu nie powoduje ponownego przetwarzania tej samej porcji.
 */
class MessageRepository(
    private val settings: AppSettings,
    private val context: Context
) {
    class Result(
        val messages: List<MeshMessage>,
        val ok: Boolean,
        val server: String?,
        val failed: List<String>
    )

    private val api = Api(settings)

    private class ChannelKey(
        val name: String,
        val kind: MessageKind,
        val secret: ByteArray,
        val hash: Int
    )

    fun fetchMessages(): Result {
        val results = mutableListOf<MeshMessage>()
        var anyOk = false
        fun collect(block: () -> List<MeshMessage>) {
            runCatching(block).onSuccess {
                results.addAll(it)
                anyOk = true
            }
        }

        val known = runCatching { fetchChannelNames() }
            .onSuccess { anyOk = true }
            .getOrDefault(emptyMap())
        val localChannels = mutableListOf<ChannelKey>()

        settings.hashtagChannels.forEach { cfg ->
            val apiName = known[cfg.name.removePrefix("#").lowercase()]
            val derived = Api.hashtagKey(cfg.name)
            val secret = MeshCrypto.unhex(cfg.secretHex) ?: derived
            if (apiName != null && secret.contentEquals(derived)) {
                collect { fetchHashtagChannel(apiName) }
            } else {
                localChannels += ChannelKey(
                    cfg.name,
                    MessageKind.HASHTAG,
                    secret,
                    MeshCrypto.channelHash(secret)
                )
            }
        }

        settings.privateChannels.forEach { cfg ->
            val secret = MeshCrypto.unhex(cfg.secretHex) ?: return@forEach
            localChannels += ChannelKey(
                cfg.name,
                MessageKind.PRIVATE,
                secret,
                MeshCrypto.channelHash(secret)
            )
        }
        if (localChannels.isNotEmpty()) collect { fetchGroupPackets(localChannels) }

        val privateKey = settings.directPrivateKey
        if (MeshCrypto.isValidPrivateKey(privateKey) && settings.directContacts.isNotEmpty()) {
            collect { fetchDirect(privateKey) }
        }

        return Result(
            results.distinctBy { "${it.kind.name}|${it.channel}|${it.id}" },
            anyOk,
            Api.activeServer.takeIf { anyOk },
            api.failed.toList()
        )
    }

    private fun fetchChannelNames(): Map<String, String> {
        val channels = JSONObject(get("/api/channels")).optJSONArray("channels")
            ?: return emptyMap()
        val map = HashMap<String, String>()
        for (index in 0 until channels.length()) {
            val item = channels.optJSONObject(index) ?: continue
            val hash = item.optString("hash").ifBlank { item.optString("name") }
            if (hash.isBlank()) continue
            map[hash.removePrefix("#").lowercase()] = hash
            val name = item.optString("name")
            if (name.isNotBlank()) map.putIfAbsent(name.removePrefix("#").lowercase(), hash)
        }
        return map
    }

    /** Kanał hashtag pobierany stronicami; zapisujemy wyłącznie wiadomości ze wzmianką. */
    private fun fetchHashtagChannel(hash: String): List<MeshMessage> {
        val result = mutableListOf<MeshMessage>()
        val seenInRun = HashSet<String>()
        var offset = 0

        repeat(MAX_HISTORY_PAGES) {
            val messages = JSONObject(
                get("/api/channels/${Uri.encode(hash)}/messages?limit=$HISTORY_PAGE_SIZE&offset=$offset")
            ).optJSONArray("messages") ?: return result
            if (messages.length() == 0) return result

            var foundStoredMessage = false
            var pageUnique = 0
            for (index in 0 until messages.length()) {
                val item = messages.optJSONObject(index) ?: continue
                val text = item.optString("text").trim()
                if (text.isEmpty() || !mentions(text)) continue
                val sender = item.optString("sender").ifBlank { "Unknown" }
                val timestamp = item.optString("timestamp")
                val id = item.optString("packetHash").ifBlank {
                    item.optString("packetId").ifBlank {
                        stableId("$hash|$sender|$timestamp|$text")
                    }
                }
                if (!seenInRun.add(id)) continue
                pageUnique++
                if (MessageStore.hasChannelMessage(context, hash, id)) {
                    foundStoredMessage = true
                    continue
                }
                result += MeshMessage(
                    id = id,
                    kind = MessageKind.MENTION,
                    channel = hash,
                    sender = sender,
                    text = text,
                    timestamp = parseTimestamp(timestamp)
                )
            }

            if (foundStoredMessage || messages.length() < HISTORY_PAGE_SIZE || pageUnique == 0) {
                return result
            }
            offset += messages.length()
        }
        return result
    }

    private fun fetchGroupPackets(local: List<ChannelKey>): List<MeshMessage> {
        val packets = fetchPackets(5, scanAllPages = true)
        return buildList {
            for (index in 0 until packets.length()) {
                val packet = packets.optJSONObject(index) ?: continue
                val decoded = decodedJson(packet) ?: continue
                val hash = decoded.optString("channelHashHex").toIntOrNull(16)
                    ?: decoded.optInt("channelHash", -1)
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
                if (key.kind == MessageKind.HASHTAG && !mentions(text)) continue
                val channel = apiName.ifBlank { key.name }.ifBlank { "%02X".format(hash) }
                add(
                    MeshMessage(
                        id = packetIdentity(packet),
                        kind = if (mentions(text)) MessageKind.MENTION else key.kind,
                        channel = channel,
                        sender = sender,
                        text = text,
                        timestamp = parseTimestamp(packet.optString("timestamp"))
                    )
                )
            }
        }
    }

    private fun senderAndText(decoded: JSONObject): Pair<String, String> {
        val raw = decoded.optString("text").trim()
        val sender = decoded.optString("sender")
        return if (sender.isNotBlank() && raw.startsWith("$sender: ")) {
            sender to raw.removePrefix("$sender: ")
        } else {
            MeshCrypto.splitChannelText(raw)
        }
    }

    private fun fetchDirect(privateKeyHex: String): List<MeshMessage> {
        val keys = directKeys(privateKeyHex) ?: return emptyList()
        val packets = fetchPackets(2)
        return buildList {
            for (index in 0 until packets.length()) {
                val packet = packets.optJSONObject(index) ?: continue
                val decoded = decodedJson(packet) ?: continue
                if (!decoded.optString("destHash").equals(keys.myHash, ignoreCase = true)) continue
                val sourceHash = decoded.optString("srcHash").lowercase()
                val mac = MeshCrypto.unhex(decoded.optString("mac")) ?: continue
                val data = MeshCrypto.unhex(decoded.optString("encryptedData")) ?: continue

                for (contact in keys.contacts) {
                    if (contact.hash != sourceHash) continue
                    val plain = MeshCrypto.macThenDecrypt(contact.secret, mac, data) ?: continue
                    val text = when (plain.flags shr 2) {
                        0 -> plain.text
                        2 -> plain.text.drop(4)
                        else -> break
                    }
                    if (text.isBlank()) break
                    add(
                        MeshMessage(
                            id = packetIdentity(packet),
                            kind = MessageKind.DIRECT,
                            channel = "",
                            sender = contact.name,
                            text = text,
                            timestamp = parseTimestamp(packet.optString("timestamp"))
                        )
                    )
                    break
                }
            }
        }
    }

    private class DirectContactKey(val name: String, val hash: String, val secret: ByteArray)
    private class DirectKeys(val myHash: String, val contacts: List<DirectContactKey>)

    private fun directKeys(privateKeyHex: String): DirectKeys? {
        val contacts = settings.directContacts
        val cacheKey = privateKeyHex + "|" +
            contacts.joinToString(",") { it.name + ":" + it.publicKeyHex }
        synchronized(Companion) {
            if (cachedKey == cacheKey) return cachedKeys
            val privateKey = MeshCrypto.unhex(privateKeyHex) ?: return null
            val publicKey = MeshCrypto.publicKey(privateKey)
            val keys = DirectKeys(
                myHash = MeshCrypto.hex(publicKey.copyOf(1)),
                contacts = contacts.mapNotNull { contact ->
                    val contactPublicKey = MeshCrypto.unhex(contact.publicKeyHex)
                        ?: return@mapNotNull null
                    DirectContactKey(
                        contact.name,
                        contact.publicKeyHex.take(2).lowercase(),
                        MeshCrypto.sharedSecret(privateKey, contactPublicKey)
                    )
                }
            )
            cachedKey = cacheKey
            cachedKeys = keys
            return keys
        }
    }

    /**
     * Stronicuje pakiety od najnowszych. Przy kolejnych cyklach kończy po dojściu
     * do pierwszego znanego hasha; po przerwie pobiera wszystkie strony pomiędzy.
     * Jeśli API ignoruje offset, duplikaty strony zatrzymują pętlę bez zapętlenia.
     */
    private fun fetchPackets(type: Int, scanAllPages: Boolean = false): JSONArray {
        val knownHashes = MessageStore.packetHashes(context, type)
        val seenInRun = HashSet<String>()
        val receivedHashes = mutableListOf<String>()
        val fresh = JSONArray()
        var offset = 0

        for (pageIndex in 0 until MAX_HISTORY_PAGES) {
            val packets = JSONObject(
                get("/api/packets?type=$type&limit=$HISTORY_PAGE_SIZE&offset=$offset")
            ).optJSONArray("packets") ?: break
            if (packets.length() == 0) break

            var foundKnownPacket = false
            var pageUnique = 0
            for (index in 0 until packets.length()) {
                val packet = packets.optJSONObject(index) ?: continue
                val hash = packet.optString("hash").ifBlank { packet.optString("id") }
                if (hash.isBlank()) {
                    fresh.put(packet)
                    pageUnique++
                    continue
                }
                if (!seenInRun.add(hash)) continue
                pageUnique++
                receivedHashes += hash
                if (hash in knownHashes) {
                    foundKnownPacket = true
                } else {
                    fresh.put(packet)
                }
            }

            if ((!scanAllPages && foundKnownPacket) || packets.length() < HISTORY_PAGE_SIZE || pageUnique == 0) break
            offset += packets.length()
        }

        if (!scanAllPages) MessageStore.rememberPacketHashes(context, type, receivedHashes)
        return fresh
    }

    private fun decodedJson(packet: JSONObject): JSONObject? =
        packet.optJSONObject("decoded_json")
            ?: runCatching { JSONObject(packet.optString("decoded_json")) }.getOrNull()

    private fun packetIdentity(packet: JSONObject): String =
        packet.optString("hash").ifBlank {
            packet.optString("id").ifBlank { stableId(packet.toString()) }
        }

    private fun mentions(text: String): Boolean {
        val name = settings.mentionName.trim()
        if (name.isEmpty()) return false
        val pattern = Regex(
            "(?<![\\p{L}\\p{N}_])@(?:\\[" + Regex.escape(name) + "\\]|" +
                Regex.escape(name) + ")(?![\\p{L}\\p{N}_])",
            RegexOption.IGNORE_CASE
        )
        return pattern.containsMatchIn(text)
    }

    private fun stableId(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun parseTimestamp(value: String): Long {
        val numeric = value.trim().toLongOrNull()
        if (numeric != null) {
            return if (numeric < 100_000_000_000L) numeric * 1_000L else numeric
        }
        return runCatching { Instant.parse(value).toEpochMilli() }
            .getOrElse { System.currentTimeMillis() }
    }

    private fun get(path: String): String = api.get(path)

    companion object {
        const val HISTORY_PAGE_SIZE = 500
        const val MAX_HISTORY_PAGES = 20

        private var cachedKey: String? = null
        private var cachedKeys: DirectKeys? = null

        fun resetSeen() = Unit
    }
}
