package com.minis.aiautomationhub.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomNavigationRoutesTest {
    @Test
    fun `primary and overflow destinations cover every route exactly once`() {
        val primary = primaryNavigationRoutes()
        val overflow = overflowNavigationRoutes()
        val all = HubScreenRoute.values().toList()

        assertEquals(5, primary.size)
        assertEquals(all, primary + overflow)
        assertEquals(all.size, (primary + overflow).toSet().size)
    }

    @Test
    fun `overflow exposes settings and advanced destinations rather than dropping them`() {
        val overflow = overflowNavigationRoutes()

        assertTrue(HubScreenRoute.Settings in overflow)
        assertTrue(HubScreenRoute.Account in overflow)
        assertTrue(HubScreenRoute.Browser in overflow)
        assertTrue(HubScreenRoute.McpTools in overflow)
        assertTrue(HubScreenRoute.Permissions in overflow)
    }
}
