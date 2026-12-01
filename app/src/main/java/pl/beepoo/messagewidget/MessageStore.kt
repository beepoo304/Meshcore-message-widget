package pl.beepoo.messagewidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object MessageStore {
    private const val PREFS = "message_widget_data"
    private const val KEY_MESSAGES = "messages_v3"
    private const val KEY_UPDATED = "updated_at"
    private const val KEY_ONLINE = "online"
    private const val KEY_SERVER = "server"
    private const val KEY_FAILED = "failed_servers"
    private const val MAX_MESSAGES = 100

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun read(context: Context): List<MeshMessage> {
        val raw = prefs(context).getString(KEY_MESSAGES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                MeshMessage(
                    id = item.optString("id"),
                    kind = MessageKind.of(item.optString("kind")),
                    channel = item.optString("channel"),
                    sender = item.optString("sender"),
                    text = item.optString("text"),
                    timestamp = item.optLong("timestamp")
                )
            }
        }.getOrDefault(emptyList())
    }

    /** Zapisuje wiadomości i zwraca te, których wcześniej nie było (do powiadomień PUSH). */
    @Synchronized
    fun merge(context: Context, incoming: List<MeshMessage>): List<MeshMessage> {
        if (incoming.isEmpty()) return emptyList()
        val old = read(context)
        fun identity(message: MeshMessage) = "${message.kind.name}|${message.channel}|${message.id}"
        val oldIds = old.mapTo(HashSet(), ::identity)
        val fresh = incoming.distinctBy(::identity).filter { identity(it) !in oldIds }
        if (fresh.isEmpty()) return emptyList()
        val merged = (fresh + old).distinctBy(::identity)
            .sortedByDescending(MeshMessage::timestamp).take(MAX_MESSAGES)
        val array = JSONArray()
        merged.forEach { m ->
            array.put(JSONObject()
                .put("id", m.id)
                .put("kind", m.kind.name)
                .put("channel", m.channel)
                .put("sender", m.sender)
                .put("text", m.text)
                .put("timestamp", m.timestamp))
        }
        prefs(context).edit().putString(KEY_MESSAGES, array.toString()).apply()
        return fresh
    }

    /** Po zmianie ustawień: lista od nowa, bez zalewu powiadomień o starych wiadomościach. */
    fun clear(context: Context) {
        prefs(context).edit().remove(KEY_MESSAGES).apply()
        MessageRepository.resetSeen()
    }

    fun hasHistory(context: Context) = prefs(context).contains(KEY_MESSAGES)

    fun setStatus(context: Context, online: Boolean, server: String?, failed: List<String>) =
        prefs(context).edit()
            .putBoolean(KEY_ONLINE, online)
            .putString(KEY_SERVER, server.orEmpty())
            .putString(KEY_FAILED, failed.joinToString("\n"))
            .putLong(KEY_UPDATED, System.currentTimeMillis())
            .apply()

    fun isOnline(context: Context) = prefs(context).getBoolean(KEY_ONLINE, false)
    fun server(context: Context) = prefs(context).getString(KEY_SERVER, "").orEmpty()
    fun failed(context: Context): List<String> =
        prefs(context).getString(KEY_FAILED, "").orEmpty().lines().filter(String::isNotBlank)
    fun updatedAt(context: Context) = prefs(context).getLong(KEY_UPDATED, 0L)
}
