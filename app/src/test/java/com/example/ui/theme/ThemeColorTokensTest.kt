package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class ThemeColorTokensTest {

    private fun relativeLuminance(color: Color): Double {
        fun channel(v: Float): Double {
            val d = v.toDouble()
            return if (d <= 0.03928) d / 12.92 else ((d + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }

    private fun contrastRatio(fg: Color, bg: Color): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    @Test
    fun allEightNewThemeVariants_existWithExactTokensAndFlatRules() {
        val expectedIds = listOf(
            "olive-grove-light",
            "olive-grove-dark",
            "desert-clay-light",
            "desert-clay-dark",
            "cafe-mocha-light",
            "cafe-mocha-dark",
            "midnight-lilac-light",
            "midnight-lilac-dark"
        )
        assertEquals(expectedIds, NewColorThemePalettes.keys.toList())

        expectedIds.forEach { id ->
            val palette = NewColorThemePalettes[id]
            assertNotNull("Missing $id", palette)
            palette!!
            assertTrue("$id must be flat", palette.isFlatTheme)
            assertNull("$id cardBrush must be null", palette.cardBrush)
            assertNull("$id cardBorderBrush must be null", palette.cardBorderBrush)
            assertEquals(id == "midnight-lilac-dark", palette.subtleBackdropGradient)

            val isDark = id.endsWith("-dark")
            assertEquals(isDark, palette.isDark)
            assertEquals(Color(if (isDark) 0xFFF08A6CL else 0xFFD9644AL), palette.destructive)
            assertEquals(Color(if (isDark) 0xFF6FCB8EL else 0xFF4F9D69L), palette.success)

            assertTrue(
                "$id textPrimary/background contrast < 4.5",
                contrastRatio(palette.foreground, palette.background) >= 4.5
            )
            assertTrue(
                "$id textPrimary/surface contrast < 4.5",
                contrastRatio(palette.foreground, palette.card) >= 4.5
            )
            assertTrue(
                "$id textSecondary/background contrast < 4.5",
                contrastRatio(palette.mutedForeground, palette.background) >= 4.5
            )
            assertTrue(
                "$id textSecondary/surface contrast < 4.5",
                contrastRatio(palette.mutedForeground, palette.card) >= 4.5
            )
            assertTrue(
                "$id onPrimary/primary contrast < 4.4",
                contrastRatio(palette.primaryForeground, palette.primary) >= 4.4
            )
            assertEquals(8, palette.chartPalette.size)
        }
    }

    @Test
    fun existingThemes_remainUntouchedAndDefaultResolvesNull() {
        assertNull(resolveColorThemeXColors(AppColorTheme.DEFAULT, isDark = false))
        assertNull(resolveColorThemeXColors(AppColorTheme.DEFAULT, isDark = true))

        assertEquals(Color(0xFFFFFFFF), LightXColors.background)
        assertEquals(Color(0xFF09090B), DarkXColors.background)
        assertEquals(Color(0xFF060E1F), GlassXColors.background)
        assertEquals(Color(0xFF0B1120), GradientXColors.background)
        assertFalse(LightXColors.isFlatTheme)
        assertFalse(DarkXColors.isFlatTheme)
        assertFalse(GlassXColors.isFlatTheme)
        assertFalse(GradientXColors.isFlatTheme)
    }
}
