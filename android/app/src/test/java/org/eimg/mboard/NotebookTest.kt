package org.eimg.mboard

import org.eimg.mboard.speech.Notebook
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class NotebookTest {
    @Test fun legacyResultSurvivesUpgradeAndEachLanguageIsKeptUntilTheSourceChanges() {
        val app = RuntimeEnvironment.getApplication()
        app.openOrCreateDatabase("voice-notes.db", 0, null).use { db ->
            db.execSQL("""CREATE TABLE notes(id INTEGER PRIMARY KEY AUTOINCREMENT,
                stamp INTEGER NOT NULL, body TEXT NOT NULL, translated TEXT, language TEXT)""")
            db.execSQL("INSERT INTO notes VALUES(1, 100, 'မင်္ဂလာပါ', 'Hello', 'en')")
            db.execSQL("INSERT INTO notes VALUES(2, 101, 'Test', NULL, NULL)")
            db.version = 1
        }
        Notebook(app).use { book ->
            val source = book.find(1)!!
            assertEquals("Hello", source.translation)
            assertNull(book.find(2)!!.translation)
            assertTrue(book.attach(source, "ja", "こんにちは"))
            assertFalse(book.attach(source, "en", "Changed", overwrite = false))
            assertEquals("こんにちは", book.find(1)!!.translation)
            assertEquals("Hello", book.find(1)!!.translations["en"])
            assertTrue(book.attach(source, "en", "Hello!"))
            book.save(source, source.body)
        }
        Notebook(app).use { book ->
            val note = book.find(1)!!
            assertEquals(mapOf("en" to "Hello!", "ja" to "こんにちは"), note.translations)
            assertEquals("Hello!", note.translation)
            book.save(note, "Different")
            assertFalse(book.attach(note, "ja", "Stale"))
            assertTrue(book.find(1)!!.translations.isEmpty())
            assertTrue(book.attach(book.find(1)!!, "my", "ပြောင်း"))
            assertTrue(book.delete(book.find(1)!!))
            assertTrue(book.attach(book.find(2)!!, "my", "စမ်း"))
            assertEquals(1, book.clear())
            book.readableDatabase.rawQuery("SELECT count(*) FROM translations", null).use {
                assertTrue(it.moveToFirst())
                assertEquals(0, it.getInt(0))
            }
        }
    }

    @Test fun onlyExplicitSavesPersistAndStaleTranslationsFail() {
        val app = RuntimeEnvironment.getApplication()
        val first = Notebook(app).use { book ->
            assertTrue(book.list().isEmpty())
            assertThrows(IllegalArgumentException::class.java) { book.save(null, " ") }
            book.save(null, "မင်္ဂလာပါ", 100)
            book.list().single()
        }
        Notebook(app).use { book ->
            assertTrue(book.attach(first, "en", "Hello"))
            assertEquals("Hello", book.find(first.id)?.translation)
            assertEquals("Hello", book.list().single().translation)
            book.save(first, "နောက်မှ")
            assertNull(book.list().single().translation)
            assertFalse(book.attach(first, "en", "Hello"))
            assertFalse(book.delete(first))
            assertThrows(IllegalStateException::class.java) { book.save(first, "conflict") }
            assertTrue(book.delete(book.list().single()))
            assertNull(book.find(first.id))
            assertTrue(book.list().isEmpty())
        }
    }

    @Test fun pagingFilterAndClear() {
        Notebook(RuntimeEnvironment.getApplication()).use { book ->
            repeat(35) { book.save(null, "Note $it", it.toLong()) }
            val first = book.list()
            assertEquals(30, first.size)
            assertEquals(5, book.list(before = first.last().id).size)
            assertEquals(3, book.list(from = 10, to = 13).size)
            assertEquals(35, book.clear())
            assertTrue(book.list().isEmpty())
        }
    }
}
