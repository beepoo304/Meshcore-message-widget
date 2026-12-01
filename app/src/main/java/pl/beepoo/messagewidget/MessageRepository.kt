package pl.beepoo.messagewidget

import android.net.Uri
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant

class MessageRepository(private val settings: AppSettings) {
    fun fetchMessages(): List<MeshMessage> {
        val results = mutableListOf<MeshMessage>()
        settings.publicChannels.forEach { channel ->
            runCatching { fetchPublicChannel(channel) }.onSuccess(results::addAll)
        }
        return results
    }

    private fun fetchPublicChannel(channel: String): List<MeshMessage> {
        val encoded = URLEncoder.encode(channel, Charsets.UTF_8.name())
        val endpoint = "${settings.serverUrl}/api/channels/$encoded/messages?limit=30"
        val body = get(endpoint)
        val messages = JSONObject(body).optJSONArray("messages") ?: return emptyList()
        return buildList {
            for (index in 0 until messages.length()) {
                val item = messages.optJSONObject(index) ?: continue
                val text = item.optString("text").trim()
                if (text.isEmpty()) continue
                val id = item.optString("packetId").ifBlank {
                    item.optString("packetHash").ifBlank { "$channel-$index-${item.optString("timestamp")}" }
                }
                add(MeshMessage(
                    id = id,
                    sourceLabel = mentionLabel(text) ?: "#$channel",
                    sender = item.optString("sender").ifBlank { "Unknown" },
                    text = text,
                    timestamp = parseTimestamp(item.optString("timestamp"))
                ))
            }
        }
    }

    private fun mentionLabel(text: String): String? {
        val name = settings.mentionName.trim()
        if (name.isEmpty()) return null
        val pattern = Regex("(?<![\\p{L}\\p{N}_])@(?:\\[" + Regex.escape(name) + "\\]|" +
            Regex.escape(name) + ")(?![\\p{L}\\p{N}_])", RegexOption.IGNORE_CASE)
        return if (pattern.containsMatchIn(text)) "@$name" else null
    }

    private fun parseTimestamp(value: String): Long = runCatching {
        Instant.parse(value).toEpochMilli()
    }.getOrElse { System.currentTimeMillis() }

    private fun get(endpoint: String): String {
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
}
