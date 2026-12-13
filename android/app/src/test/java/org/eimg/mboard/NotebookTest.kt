package org.eimg.mboard

import org.eimg.mboard.speech.Notebook
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class NotebookTest {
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
