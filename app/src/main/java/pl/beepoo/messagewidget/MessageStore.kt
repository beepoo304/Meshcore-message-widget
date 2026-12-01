package pl.beepoo.messagewidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object MessageStore {
    private const val PREFS = "message_widget_data"
    private const val KEY_MESSAGES = "messages"
    private const val MAX_MESSAGES = 100

    fun read(context: Context): List<MeshMessage> {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_MESSAGES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                MeshMessage(
                    id = item.optString("id"),
                    sourceLabel = item.optString("source"),
                    sender = item.optString("sender"),
                    text = item.optString("text"),
                    timestamp = item.optLong("timestamp")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun merge(context: Context, incoming: List<MeshMessage>) {
        if (incoming.isEmpty()) return
        val merged = (incoming + read(context))
            .distinctBy(MeshMessage::id)
            .sortedByDescending(MeshMessage::timestamp)
            .take(MAX_MESSAGES)
        val array = JSONArray()
        merged.forEach { message ->
            array.put(JSONObject()
                .put("id", message.id)
                .put("source", message.sourceLabel)
                .put("sender", message.sender)
                .put("text", message.text)
                .put("timestamp", message.timestamp))
        }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_MESSAGES, array.toString()).apply()
    }
}
