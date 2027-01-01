package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserSessionTest {
    @Test
    fun profileNamesAreStableForTheSameSessionId() {
        assertEquals(
            BrowserProfileNames.nameFor("browser-manager-main"),
            BrowserProfileNames.nameFor("browser-manager-main")
        )
    }

    @Test
    fun profileNamesSeparateDifferentSessionIds() {
        assertNotEquals(
            BrowserProfileNames.nameFor("personal"),
            BrowserProfileNames.nameFor("automation")
        )
    }

    @Test
    fun profileNamesNeverExposeTheSessionIdentifier() {
        val name = BrowserProfileNames.nameFor("account@example.com/token-secret")
        assertTrue(name.matches(Regex("hub_[0-9a-f]{16}")))
        assertTrue(!name.contains("account"))
        assertTrue(!name.contains("secret"))
        assertTrue(!name.contains("@"))
    }

    @Test
    fun blankSessionIdStillProducesValidProfileName() {
        assertTrue(BrowserProfileNames.nameFor("   ").matches(Regex("hub_[0-9a-f]{16}")))
    }
}
