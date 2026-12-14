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

internal data class Note(val id: Long, val created: Long, val body: String, val language: String?,
                         val translations: Map<String, String> = emptyMap()) {
    val translation get() = translations[language]
}

/** MSpeech notes only. Use the original id and text for conflict detection. */
internal class Notebook(app: Context) : SQLiteOpenHelper(app, "voice-notes.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE notes(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            stamp INTEGER NOT NULL,
            body TEXT NOT NULL,
            language TEXT)""")
        createTranslations(db)
    }

    private fun createTranslations(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE translations(
            note INTEGER NOT NULL REFERENCES notes(id) ON DELETE CASCADE,
            language TEXT NOT NULL,
            result TEXT NOT NULL,
            PRIMARY KEY(note, language))""")
        db.execSQL("""CREATE TRIGGER invalidate_translations AFTER UPDATE OF body ON notes
            WHEN OLD.body != NEW.body BEGIN
                DELETE FROM translations WHERE note = OLD.id;
            END""")
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        check(old == 1 && new == 2)
        createTranslations(db)
        db.execSQL("""INSERT INTO translations(note, language, result)
            SELECT id, language, translated FROM notes WHERE translated IS NOT NULL""")
        db.execSQL("UPDATE notes SET translated=NULL WHERE translated IS NOT NULL")
    }

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
        db.rawQuery("PRAGMA secure_delete = ON", null).use { it.moveToFirst() }
    }

    fun save(existing: Note?, text: String, created: Long = System.currentTimeMillis()): Long {
        require(text.isNotBlank() && text.length <= LIMIT)
        val values = ContentValues().apply { put("body", text) }
        if (existing == null) {
            values.put("stamp", created)
            return writableDatabase.insertOrThrow("notes", null, values)
        }
        if (existing.body != text) values.putNull("language")
        check(writableDatabase.update("notes", values, "id=? AND body=?",
            arrayOf(existing.id.toString(), existing.body)) == 1)
        return existing.id
    }

    fun attach(note: Note, language: String, translation: String, overwrite: Boolean = true): Boolean {
        require(translation.isNotBlank() && translation.length <= 32768)
        val db = writableDatabase
        db.beginTransaction()
        try {
            val latest = ContentValues().apply { put("language", language) }
            if (db.update("notes", latest, "id=? AND body=?",
                    arrayOf(note.id.toString(), note.body)) != 1) return false
            val values = ContentValues().apply {
                put("note", note.id)
                put("language", language)
                put("result", translation)
            }
            val policy = if (overwrite) SQLiteDatabase.CONFLICT_REPLACE else SQLiteDatabase.CONFLICT_IGNORE
            if (db.insertWithOnConflict("translations", null, values, policy) == -1L) return false
            db.setTransactionSuccessful()
            return true
        } finally {
            db.endTransaction()
        }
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
        val args = arrayOf(id.toString())
        val note = readableDatabase.rawQuery("SELECT stamp, body, language FROM notes WHERE id=?", args).use {
            if (!it.moveToFirst()) return null
            Note(id, it.getLong(0), it.getString(1), it.getString(2))
        }
        val saved = readableDatabase.rawQuery("SELECT language, result FROM translations WHERE note=?", args).use {
            buildMap { while (it.moveToNext()) put(it.getString(0), it.getString(1)) }
        }
        return note.copy(translations = saved)
    }

    fun list(before: Long = Long.MAX_VALUE, from: Long = 0, to: Long = Long.MAX_VALUE): List<Note> {
        val where = arrayOf(before.toString(), from.toString(), to.toString())
        return readableDatabase.rawQuery(
            """SELECT n.id, n.stamp, n.body, n.language, t.result FROM notes n
                LEFT JOIN translations t ON t.note=n.id AND t.language=n.language
                WHERE n.id<? AND n.stamp>=? AND n.stamp<? ORDER BY n.id DESC LIMIT 30""", where
        ).use { cursor ->
            buildList {
                // The history page needs only the latest result. Load other languages on open.
                while (cursor.moveToNext()) {
                    val language = cursor.getString(3)
                    val saved = if (language == null) emptyMap() else mapOf(language to cursor.getString(4))
                    add(Note(cursor.getLong(0), cursor.getLong(1), cursor.getString(2), language, saved))
                }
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
