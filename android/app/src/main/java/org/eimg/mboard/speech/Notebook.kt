package org.eimg.mboard.speech

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Handler
import android.os.Looper
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Executors

internal data class Note(val id: Long, val created: Long, val body: String, val translation: String?,
                         val language: String?)

/** MSpeech notes only. Use the original id and text for conflict detection. */
internal class Notebook(app: Context) : SQLiteOpenHelper(app, "voice-notes.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE notes(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            stamp INTEGER NOT NULL,
            body TEXT NOT NULL,
            translated TEXT,
            language TEXT)""")
    }
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) = error("Unknown note format")

    override fun onConfigure(db: SQLiteDatabase) {
        db.rawQuery("PRAGMA secure_delete = ON", null).use { it.moveToFirst() }
    }

    fun save(existing: Note?, text: String, created: Long = System.currentTimeMillis()): Long {
        require(text.isNotBlank() && text.length <= LIMIT)
        val values = ContentValues().apply { put("body", text) }
        if (existing == null) {
            values.put("stamp", created)
            return writableDatabase.insertOrThrow("notes", null, values)
        }
        if (existing.body != text) {
            values.putNull("translated")
            values.putNull("language")
        }
        check(writableDatabase.update("notes", values, "id=? AND body=?",
            arrayOf(existing.id.toString(), existing.body)) == 1)
        return existing.id
    }

    fun attach(note: Note, language: String, translation: String): Boolean {
        require(translation.isNotBlank() && translation.length <= 32768)
        val values = ContentValues().apply {
            put("translated", translation)
            put("language", language)
        }
        return writableDatabase.update("notes", values, "id=? AND body=?",
            arrayOf(note.id.toString(), note.body)) == 1
    }

    // Include older pages without loading note bodies or translations into the picker.
    fun savedDays(zone: ZoneId): Set<LocalDate> =
        readableDatabase.rawQuery("SELECT stamp FROM notes", null).use { rows ->
            buildSet {
                while (rows.moveToNext()) add(Instant.ofEpochMilli(rows.getLong(0)).atZone(zone).toLocalDate())
            }
        }

    fun find(id: Long): Note? {
        if (id <= 0) return null
        return readableDatabase.rawQuery("SELECT * FROM notes WHERE id=?", arrayOf(id.toString())).use {
            if (!it.moveToFirst()) null else Note(it.getLong(0), it.getLong(1), it.getString(2),
                it.getString(3), it.getString(4))
        }
    }

    fun list(before: Long = Long.MAX_VALUE, from: Long = 0, to: Long = Long.MAX_VALUE): List<Note> {
        val where = arrayOf(before.toString(), from.toString(), to.toString())
        return readableDatabase.rawQuery(
            "SELECT * FROM notes WHERE id<? AND stamp>=? AND stamp<? ORDER BY id DESC LIMIT 30", where
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(Note(cursor.getLong(0), cursor.getLong(1),
                    cursor.getString(2), cursor.getString(3), cursor.getString(4)))
            }
        }
    }

    fun delete(note: Note) = writableDatabase.delete("notes", "id=? AND body=?",
        arrayOf(note.id.toString(), note.body)) == 1
    fun clear() = writableDatabase.delete("notes", null, null)

    companion object {
        const val LIMIT = 10000
        private val queue = Executors.newSingleThreadExecutor()
        private val main = Handler(Looper.getMainLooper())
        fun <T> run(context: Context, job: Notebook.() -> T, done: (Result<T>) -> Unit) {
            val app = context.applicationContext
            queue.execute {
                val result = runCatching { Notebook(app).use(job) }
                main.post { done(result) }
            }
        }
    }
}
