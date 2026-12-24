package com.minis.aiautomationhub.ui

import org.junit.Assert.assertTrue
import org.junit.Test

/** Keeps compact UI text legible on a phone without removing the technical visual hierarchy. */
class DesignSystemTypographyTest {
    @Test
    fun `compact text styles stay above the microtext range`() {
        assertTrue(LightHubTypography.bodySmall.fontSize.value >= 12f)
        assertTrue(LightHubTypography.labelLarge.fontSize.value >= 12f)
        assertTrue(LightHubTypography.labelMedium.fontSize.value >= 11f)
        assertTrue(LightHubTypography.labelSmall.fontSize.value >= 10f)
        assertTrue(LightHubTypography.monoSmall.fontSize.value >= 11f)
    }

    @Test
    fun `compact styles preserve explicit line heights`() {
        assertTrue(LightHubTypography.bodySmall.lineHeight.value >= 16f)
        assertTrue(LightHubTypography.labelMedium.lineHeight.value >= 14f)
        assertTrue(LightHubTypography.labelSmall.lineHeight.value >= 12f)
        assertTrue(LightHubTypography.monoSmall.lineHeight.value >= 16f)
    }

    @Test
    fun `editorial and technical font families are assigned by role`() {
        assertTrue(LightHubTypography.displayLarge.fontFamily == Archivo)
        assertTrue(LightHubTypography.bodyMedium.fontFamily == Archivo)
        assertTrue(LightHubTypography.monoMedium.fontFamily == Mono)
        assertTrue(LightHubTypography.monoSmall.fontFamily == Mono)
    }

    @Test
    fun `light and dark themes share typography metrics`() {
        assertTrue(LightHubTypography == DarkHubTypography)
    }
}
