package com.minis.aiautomationhub.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomNavigationRoutesTest {
    @Test
    fun `primary navigation prioritizes the four core user jobs`() {
        assertEquals(
            listOf(
                HubScreenRoute.Home,
                HubScreenRoute.Routes,
                HubScreenRoute.AiGenerate,
                HubScreenRoute.History
            ),
            primaryNavigationRoutes()
        )
    }

    @Test
    fun `primary and overflow cover each canonical destination exactly once`() {
        val primary = primaryNavigationRoutes()
        val overflow = overflowNavigationRoutes()
        val visible = primary + overflow
        val expected = HubScreenRoute.values().toSet() - HubScreenRoute.Scenarios

        assertEquals(expected, visible.toSet())
        assertEquals(visible.size, visible.toSet().size)
        assertTrue(primary.intersect(overflow.toSet()).isEmpty())
    }

    @Test
    fun `duplicate scenarios alias is not shown in navigation`() {
        assertFalse(HubScreenRoute.Scenarios in primaryNavigationRoutes())
        assertFalse(HubScreenRoute.Scenarios in overflowNavigationRoutes())
    }

    @Test
    fun `overflow keeps settings and advanced destinations discoverable`() {
        val overflow = overflowNavigationRoutes()

        assertTrue(HubScreenRoute.Templates in overflow)
        assertTrue(HubScreenRoute.Confirmations in overflow)
        assertTrue(HubScreenRoute.Settings in overflow)
        assertTrue(HubScreenRoute.Account in overflow)
        assertTrue(HubScreenRoute.Browser in overflow)
        assertTrue(HubScreenRoute.McpTools in overflow)
        assertTrue(HubScreenRoute.Permissions in overflow)
    }
}
