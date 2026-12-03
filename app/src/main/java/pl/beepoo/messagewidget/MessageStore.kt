package pl.beepoo.messagewidget

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

object MessageStore {
    private const val PREFS = "message_widget_data"
    private const val KEY_MESSAGES = "messages_v3"
    private const val KEY_UPDATED = "updated_at"
    private const val KEY_ONLINE = "online"
    private const val KEY_SERVER = "server"
    private const val KEY_FAILED = "failed_servers"
    private const val DATABASE_NAME = "mesh_messages.db"
    private const val DATABASE_VERSION = 1

    @Volatile
    private var helper: MessageDatabase? = null

    private class MessageDatabase(context: Context) :
        SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """CREATE TABLE messages (
                    message_key TEXT PRIMARY KEY NOT NULL,
                    id TEXT NOT NULL,
                    kind TEXT NOT NULL,
                    channel TEXT NOT NULL,
                    sender TEXT NOT NULL,
                    body TEXT NOT NULL,
                    timestamp INTEGER NOT NULL
                )"""
            )
            db.execSQL("CREATE INDEX messages_timestamp_idx ON messages(timestamp DESC)")
            db.execSQL(
                """CREATE TABLE packet_hashes (
                    packet_type INTEGER NOT NULL,
                    packet_hash TEXT NOT NULL,
                    PRIMARY KEY(packet_type, packet_hash)
                )"""
            )
            db.execSQL(
                """CREATE TABLE metadata (
                    meta_key TEXT PRIMARY KEY NOT NULL,
                    meta_value TEXT NOT NULL
                )"""
            )
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    private fun database(context: Context): SQLiteDatabase {
        val app = context.applicationContext
        val current = helper ?: synchronized(this) {
            helper ?: MessageDatabase(app).also { helper = it }
        }
        return current.writableDatabase
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun identity(message: MeshMessage) =
        "${message.kind.name}|${message.channel}|${message.id}"

    @Synchronized
    private fun migrateLegacy(context: Context, db: SQLiteDatabase) {
        val migrated = db.rawQuery(
            "SELECT 1 FROM metadata WHERE meta_key = 'legacy_migrated'",
            null
        ).use { it.moveToFirst() }
        if (migrated) return

        val raw = prefs(context).getString(KEY_MESSAGES, null)
        if (!raw.isNullOrBlank()) {
            runCatching {
                val array = JSONArray(raw)
                db.beginTransaction()
                try {
                    for (index in 0 until array.length()) {
                        val item = array.optJSONObject(index) ?: continue
                        insert(
                            db,
                            MeshMessage(
                                id = item.optString("id"),
                                kind = MessageKind.of(item.optString("kind")),
                                channel = item.optString("channel"),
                                sender = item.optString("sender"),
                                text = item.optString("text"),
                                timestamp = item.optLong("timestamp")
                            )
                        )
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
        db.execSQL(
            "INSERT OR REPLACE INTO metadata(meta_key, meta_value) VALUES('legacy_migrated', '1')"
        )
    }

    private fun insert(db: SQLiteDatabase, message: MeshMessage): Long {
        val values = ContentValues().apply {
            put("message_key", identity(message))
            put("id", message.id)
            put("kind", message.kind.name)
            put("channel", message.channel)
            put("sender", message.sender)
            put("body", message.text)
            put("timestamp", message.timestamp)
        }
        return db.insertWithOnConflict("messages", null, values, SQLiteDatabase.CONFLICT_IGNORE)
    }

    @Synchronized
    fun read(context: Context): List<MeshMessage> {
        val db = database(context)
        migrateLegacy(context, db)
        return db.query(
            "messages",
            arrayOf("id", "kind", "channel", "sender", "body", "timestamp"),
            null,
            null,
            null,
            null,
            "timestamp DESC"
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        MeshMessage(
                            id = cursor.getString(0),
                            kind = MessageKind.of(cursor.getString(1)),
                            channel = cursor.getString(2),
                            sender = cursor.getString(3),
                            text = cursor.getString(4),
                            timestamp = cursor.getLong(5)
                        )
                    )
                }
            }
        }
    }

    /** Zapisuje nowe wiadomości atomowo i zwraca wyłącznie rekordy dodane do bazy. */
    @Synchronized
    fun merge(context: Context, incoming: List<MeshMessage>): List<MeshMessage> {
        if (incoming.isEmpty()) return emptyList()
        val db = database(context)
        migrateLegacy(context, db)
        val fresh = mutableListOf<MeshMessage>()
        db.beginTransaction()
        try {
            incoming.distinctBy(::identity).forEach { message ->
                if (insert(db, message) != -1L) fresh += message
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return fresh
    }

    @Synchronized
    fun hasChannelMessage(context: Context, channel: String, messageId: String): Boolean {
        val db = database(context)
        migrateLegacy(context, db)
        return db.rawQuery(
            "SELECT 1 FROM messages WHERE channel = ? AND id = ? LIMIT 1",
            arrayOf(channel, messageId)
        ).use { it.moveToFirst() }
    }

    @Synchronized
    fun packetHashes(context: Context, packetType: Int): Set<String> {
        val db = database(context)
        return db.query(
            "packet_hashes",
            arrayOf("packet_hash"),
            "packet_type = ?",
            arrayOf(packetType.toString()),
            null,
            null,
            null
        ).use { cursor ->
            buildSet {
                while (cursor.moveToNext()) add(cursor.getString(0))
            }
        }
    }

    @Synchronized
    fun rememberPacketHashes(context: Context, packetType: Int, hashes: Collection<String>) {
        if (hashes.isEmpty()) return
        val db = database(context)
        db.beginTransaction()
        try {
            db.delete("packet_hashes", "packet_type = ?", arrayOf(packetType.toString()))
            hashes.asSequence().filter(String::isNotBlank).distinct().forEach { hash ->
                val values = ContentValues().apply {
                    put("packet_type", packetType)
                    put("packet_hash", hash)
                }
                db.insertWithOnConflict(
                    "packet_hashes",
                    null,
                    values,
                    SQLiteDatabase.CONFLICT_IGNORE
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Po zmianie ustawień czyścimy dane, aby nie mieszać wiadomości z różnymi kluczami. */
    @Synchronized
    fun clear(context: Context) {
        val db = database(context)
        db.delete("messages", null, null)
        db.delete("packet_hashes", null, null)
        prefs(context).edit().remove(KEY_MESSAGES).apply()
        MessageRepository.resetSeen()
    }

    @Synchronized
    fun hasHistory(context: Context): Boolean {
        val db = database(context)
        migrateLegacy(context, db)
        return db.rawQuery("SELECT 1 FROM messages LIMIT 1", null).use { it.moveToFirst() }
    }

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
