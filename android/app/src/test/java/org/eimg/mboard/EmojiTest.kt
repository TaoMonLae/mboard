package org.eimg.mboard

import org.eimg.mboard.engine.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class EmojiTest {
    @Test fun searchBrowseAndVariants() {
        val dir = File("src/main/assets/language")
        val catalog = File(dir, "Emoji.tsv").useLines { rows ->
            EmojiCatalog(rows, File(dir, "Everyday.txt").readLines()) { it != "🤠" }
        }
        assertEquals(9, catalog.categories.size)
        assertEquals("👍", catalog.search("thumbs up").first().glyph)
        assertTrue(catalog.search("လက်မ").any { it.glyph == "👍" })
        assertTrue(catalog.search("lov").none { it.glyph == "🇸🇮" })
        assertFalse(catalog.search("thumb").any { it.toned })
        val thumbs = catalog.variants(catalog.search("👍").single())
        assertEquals(6, thumbs.size)
        assertTrue(thumbs.any { it.glyph == "👍🏾" })
        assertEquals(listOf("😁", "👍🏾"), catalog.recent(listOf("😁", "🤠", "👍🏾", "😁")).map { it.glyph })
        assertTrue(catalog.variants(catalog.search("🤝").first()).size > 6)
    }
    @Test fun everySkinToneHasABrowsableParent() {
        val dir = File("src/main/assets/language")
        val rows = File(dir, "Emoji.tsv").readLines()
        val catalog = EmojiCatalog(rows.asSequence(), File(dir, "Everyday.txt").readLines()) { true }
        val bases = catalog.categories.values.flatten()
        val reachable = (bases + bases.flatMap(catalog::variants)).map { it.glyph }.toSet()
        assertEquals(1923, bases.size)
        assertEquals(3963, reachable.size)
        assertEquals(rows.map { it.split('\t')[1] }.toSet(), reachable)
        for (base in listOf("👯", "👯‍♂️", "👯‍♀️", "🤼", "🤼‍♂️", "🤼‍♀️")) {
            assertEquals(26, catalog.variants(bases.single { it.glyph == base }).size)
        }
        assertEquals("👋", catalog.search("မင်္ဂလာပါ").first().glyph)
        assertTrue(catalog.search("ဟားဟား").any { it.glyph == "😂" })
        assertTrue(catalog.search("ချစ်တယ်").any { it.glyph == "❤️" })
        assertEquals("🪌", catalog.search("ခဲဖျက်").first().glyph)
    }

    @Test fun standaloneSymbolsCanUseOlderFontsWithoutSplittingSequences() {
        val supported = setOf("❤", "🤼", "👋", "👯‍♂")
        assertTrue(supportsEmoji("❤️", supported::contains))
        assertTrue(supportsEmoji("👋", supported::contains))
        assertFalse(supportsEmoji("👯‍♂️", supported::contains))
        assertFalse(supportsEmoji("👋🏿", supported::contains))
        assertFalse(supportsEmoji("🫫", supported::contains))
    }

    @Test fun searchNeverCommitsIntoTheHost() {
        val query = EmojiQuery()
        query.input("ေ", false)
        query.input("က", false)
        assertEquals("ကေ", query.text)
        query.erase()
        query.seal()
        query.input("😀", false)
        query.erase()
        assertEquals("က", query.text)
        query.clear()
        assertTrue(query.text.isEmpty())
    }
}
