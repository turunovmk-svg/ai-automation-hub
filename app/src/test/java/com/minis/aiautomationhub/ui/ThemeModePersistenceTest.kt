package com.minis.aiautomationhub.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeModePersistenceTest {
    @Test
    fun `light mode survives state restoration`() {
        assertEquals(ThemeMode.Light, themeModeFromPersistenceKey(ThemeMode.Light.persistenceKey()))
    }

    @Test
    fun `dark mode survives state restoration`() {
        assertEquals(ThemeMode.Dark, themeModeFromPersistenceKey(ThemeMode.Dark.persistenceKey()))
    }

    @Test
    fun `system mode survives state restoration`() {
        assertEquals(ThemeMode.System, themeModeFromPersistenceKey(ThemeMode.System.persistenceKey()))
    }

    @Test
    fun `unknown saved value safely falls back to system mode`() {
        assertEquals(ThemeMode.System, themeModeFromPersistenceKey("unexpected"))
        assertEquals(ThemeMode.System, themeModeFromPersistenceKey(null))
    }
}
