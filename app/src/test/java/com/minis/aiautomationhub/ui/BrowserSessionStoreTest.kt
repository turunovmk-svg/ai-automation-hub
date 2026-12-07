package com.minis.aiautomationhub.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserSessionStoreTest {
    @Test
    fun profileNamesAreStableUniqueAndSafe() {
        val first = BrowserSessionStore.profileNameForTab("tab-123")
        val second = BrowserSessionStore.profileNameForTab("tab-456")

        assertEquals(first, BrowserSessionStore.profileNameForTab("tab-123"))
        assertTrue(first.matches(Regex("hub_[0-9a-f]{24}")))
        assertTrue(first != second)
    }

    @Test
    fun roundTripsTabsAndKeepsOnlyHttpsUrls() {
        val session = BrowserSessionSnapshot(
            tabs = listOf(
                BrowserTabSnapshot("one", "Docs", "https://example.com/docs"),
                BrowserTabSnapshot("two", "Search", "https://example.org/?q=1")
            ),
            activeTabId = "two"
        )

        val restored = BrowserSessionStore.decode(BrowserSessionStore.encode(session))

        assertNotNull(restored)
        assertEquals(listOf("one", "two"), restored!!.tabs.map { it.id })
        assertEquals("two", restored.activeTabId)
        assertEquals("https://example.org/?q=1", restored.tabs[1].url)
    }

    @Test
    fun rejectsInvalidUrlsAndFallsBackWhenNoTabsRemain() {
        assertNull(BrowserSessionStore.decode("""[{"id":"x","title":"bad","url":"http://example.com"}]"""))
        assertNull(BrowserSessionStore.decode("not-json"))
    }

    @Test
    fun capsTabCountAndNormalizesActiveTab() {
        val tabs = (1..5).map { BrowserTabSnapshot("tab$it", "T$it", "https://example.com/$it") }
        val restored = BrowserSessionStore.decode(BrowserSessionStore.encode(BrowserSessionSnapshot(tabs, "tab5")))

        assertNotNull(restored)
        assertEquals(3, restored!!.tabs.size)
        assertTrue(restored.tabs.any { it.id == restored.activeTabId })
    }

    @Test
    fun removesDuplicateIdsAndTruncatesUntrustedTitles() {
        val longTitle = "x".repeat(200)
        val restored = BrowserSessionStore.decode(
            """[{"id":"same","title":"$longTitle","url":"https://example.com"},{"id":"same","title":"Duplicate","url":"https://example.org"}]"""
        )

        assertNotNull(restored)
        assertEquals(1, restored!!.tabs.size)
        assertEquals(120, restored.tabs.single().title.length)
    }
}
