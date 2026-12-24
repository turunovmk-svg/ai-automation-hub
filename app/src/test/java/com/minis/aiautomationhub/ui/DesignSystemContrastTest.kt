package com.minis.aiautomationhub.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guards the small-screen palette against low-contrast text regressions. */
class DesignSystemContrastTest {
    private fun luminance(color: Color): Double {
        fun linear(channel: Float): Double {
            val value = channel.toDouble()
            return if (value <= 0.04045) value / 12.92 else Math.pow((value + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * linear(color.red) +
            0.7152 * linear(color.green) +
            0.0722 * linear(color.blue)
    }

    private fun contrast(first: Color, second: Color): Double {
        val a = luminance(first)
        val b = luminance(second)
        return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    }

    @Test
    fun `light theme secondary text remains readable on white`() {
        assertTrue(
            "Light secondary text needs at least 4.5:1 contrast",
            contrast(LightHubColors.onSurfaceVariant, LightHubColors.background) >= 4.5
        )
    }

    @Test
    fun `selected navigation label remains readable on accent surface`() {
        assertTrue(
            "Selected labels use dark ink over the pale accent container",
            contrast(LightHubColors.onSurface, LightHubColors.plotContainer) >= 4.5
        )
    }

    @Test
    fun `dark theme secondary text remains readable on graphite`() {
        assertTrue(
            "Dark secondary text needs at least 4.5:1 contrast",
            contrast(DarkHubColors.onSurfaceVariant, DarkHubColors.surface) >= 4.5
        )
    }
}
