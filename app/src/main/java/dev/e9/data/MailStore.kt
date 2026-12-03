package dev.e9.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import dev.e9.mail.Header

/** What E9 has already fetched: each folder's newest messages (headers), the folders, and the
 *  highest UID the background check has told the user about. A list opens from here at once and
 *  then refreshes from the server; bodies are never kept (the server has them). */
class MailStore private constructor(context: Context) : SQLiteOpenHelper(context, "e9.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE messages (account TEXT NOT NULL, folder TEXT NOT NULL, uid INTEGER NOT NULL,
               sender TEXT, address TEXT, recipients TEXT, subject TEXT, date INTEGER, seen INTEGER, flagged INTEGER,
               attachments INTEGER, PRIMARY KEY (account, folder, uid))""",
        )
        db.execSQL("CREATE TABLE folders (account TEXT NOT NULL, name TEXT NOT NULL, label TEXT, unread INTEGER, total INTEGER, PRIMARY KEY (account, name))")
        db.execSQL("CREATE TABLE seen_uid (account TEXT NOT NULL, folder TEXT NOT NULL, uid INTEGER NOT NULL, PRIMARY KEY (account, folder))")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    /** Replaces [folder]'s cached messages with these (the newest page). */
    fun putHeaders(account: String, folder: String, headers: List<Header>) {
        writableDatabase.run {
            beginTransaction()
            try {
                delete("messages", "account = ? AND folder = ?", arrayOf(account, folder))
                headers.forEach { h ->
                    insertWithOnConflict("messages", null, ContentValues().apply {
                        put("account", account); put("folder", folder); put("uid", h.uid)
                        put("sender", h.from); put("address", h.fromAddress); put("recipients", h.to)
                        put("subject", h.subject); put("date", h.date); put("seen", if (h.seen) 1 else 0)
                        put("flagged", if (h.flagged) 1 else 0); put("attachments", if (h.hasAttachments) 1 else 0)
                    }, SQLiteDatabase.CONFLICT_REPLACE)
                }
                setTransactionSuccessful()
            } finally {
                endTransaction()
            }
        }
    }

    fun headers(account: String, folder: String): List<Header> =
        readableDatabase.query("messages", null, "account = ? AND folder = ?", arrayOf(account, folder), null, null, "date DESC").use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        Header(
                            uid = c.getLong(c.getColumnIndexOrThrow("uid")),
                            from = c.getString(c.getColumnIndexOrThrow("sender")).orEmpty(),
                            fromAddress = c.getString(c.getColumnIndexOrThrow("address")).orEmpty(),
                            to = c.getString(c.getColumnIndexOrThrow("recipients")).orEmpty(),
                            subject = c.getString(c.getColumnIndexOrThrow("subject")).orEmpty(),
                            date = c.getLong(c.getColumnIndexOrThrow("date")),
                            seen = c.getInt(c.getColumnIndexOrThrow("seen")) == 1,
                            flagged = c.getInt(c.getColumnIndexOrThrow("flagged")) == 1,
                            hasAttachments = c.getInt(c.getColumnIndexOrThrow("attachments")) == 1,
                        ),
                    )
                }
            }
        }

    fun markSeen(account: String, folder: String, uid: Long, seen: Boolean) {
        writableDatabase.update("messages", ContentValues().apply { put("seen", if (seen) 1 else 0) }, "account = ? AND folder = ? AND uid = ?", arrayOf(account, folder, uid.toString()))
    }

    fun removeMessage(account: String, folder: String, uid: Long) {
        writableDatabase.delete("messages", "account = ? AND folder = ? AND uid = ?", arrayOf(account, folder, uid.toString()))
    }

    fun unread(account: String, folder: String = "INBOX"): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM messages WHERE account = ? AND folder = ? AND seen = 0", arrayOf(account, folder)).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    fun putFolders(account: String, folders: List<Triple<String, String, Pair<Int, Int>>>) {
        writableDatabase.run {
            beginTransaction()
            try {
                delete("folders", "account = ?", arrayOf(account))
                folders.forEach { (name, label, counts) ->
                    insert("folders", null, ContentValues().apply {
                        put("account", account); put("name", name); put("label", label)
                        put("unread", counts.first); put("total", counts.second)
                    })
                }
                setTransactionSuccessful()
            } finally {
                endTransaction()
            }
        }
    }

    /** Folders as last fetched: name, label, unread, total — in the server's order kept at fetch time. */
    fun folders(account: String): List<Triple<String, String, Pair<Int, Int>>> =
        readableDatabase.query("folders", null, "account = ?", arrayOf(account), null, null, "rowid").use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(Triple(c.getString(1), c.getString(2), c.getInt(3) to c.getInt(4)))
                }
            }
        }

    fun seenUid(account: String, folder: String): Long =
        readableDatabase.rawQuery("SELECT uid FROM seen_uid WHERE account = ? AND folder = ?", arrayOf(account, folder)).use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0L
        }

    fun setSeenUid(account: String, folder: String, uid: Long) {
        writableDatabase.insertWithOnConflict("seen_uid", null, ContentValues().apply {
            put("account", account); put("folder", folder); put("uid", uid)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun forgetAccount(account: String) {
        writableDatabase.run {
            delete("messages", "account = ?", arrayOf(account))
            delete("folders", "account = ?", arrayOf(account))
            delete("seen_uid", "account = ?", arrayOf(account))
        }
    }

    companion object {
        @Volatile private var instance: MailStore? = null
        fun get(context: Context): MailStore =
            instance ?: synchronized(this) { instance ?: MailStore(context.applicationContext).also { instance = it } }
    }
}
