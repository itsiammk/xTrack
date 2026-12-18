package com.example.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TypographyScaleAndPrefsTest {

    @Test
    fun appFontSizeOrdersAndScalesMonotonically() {
        val sizes = AppFontSize.entries
        assertEquals(listOf("XS", "S", "M", "L"), sizes.map { it.label })
        assertEquals(1.0f, AppFontSize.M.scale, 0.0001f)
        for (i in 0 until sizes.lastIndex) {
            assertTrue(
                "${sizes[i].name} should scale smaller than ${sizes[i + 1].name}",
                sizes[i].scale < sizes[i + 1].scale
            )
        }
    }

    @Test
    fun typographyForScalesDisplayTitleAndBodyAcrossFontSizes() {
        val xs = typographyFor(AppFont.MACBOOK, AppFontSize.XS)
        val s = typographyFor(AppFont.MACBOOK, AppFontSize.S)
        val m = typographyFor(AppFont.MACBOOK, AppFontSize.M)
        val l = typographyFor(AppFont.MACBOOK, AppFontSize.L)

        assertTrue(xs.displaySmall.fontSize.value < s.displaySmall.fontSize.value)
        assertTrue(s.displaySmall.fontSize.value < m.displaySmall.fontSize.value)
        assertTrue(m.displaySmall.fontSize.value < l.displaySmall.fontSize.value)

        assertTrue(xs.titleMedium.fontSize.value < m.titleMedium.fontSize.value)
        assertTrue(m.titleMedium.fontSize.value < l.titleMedium.fontSize.value)

        assertTrue(xs.bodyLarge.fontSize.value < m.bodyLarge.fontSize.value)
        assertTrue(m.bodyLarge.fontSize.value < l.bodyLarge.fontSize.value)

        assertEquals(28f * AppFontSize.L.scale, l.displaySmall.fontSize.value, 0.01f)
        assertEquals(14f * AppFontSize.XS.scale, xs.bodyLarge.fontSize.value, 0.01f)
    }

    @Test
    fun consoleFontAppliesMonospaceScaleFactorOnTopOfFontSize() {
        val macM = typographyFor(AppFont.MACBOOK, AppFontSize.M)
        val consoleM = typographyFor(AppFont.CONSOLE, AppFontSize.M)
        val consoleL = typographyFor(AppFont.CONSOLE, AppFontSize.L)

        assertTrue(consoleM.bodyLarge.fontSize.value < macM.bodyLarge.fontSize.value)
        assertTrue(consoleM.bodyLarge.fontSize.value < consoleL.bodyLarge.fontSize.value)
    }

    @Test
    fun themeModesIncludeOledAndAuroraWithDistinctTokens() {
        val names = ThemeMode.entries.map { it.name }
        assertEquals(listOf("SYSTEM", "LIGHT", "DARK", "GLASS", "GRADIENT", "OLED", "AURORA"), names)
        assertTrue(OledXColors.isOled && OledXColors.isDark)
        assertEquals(0xFF000000L, OledXColors.background.value.toLong() ushr 32)
        assertTrue(OledXColors.chartPalette.size >= 6)
        assertTrue(AuroraXColors.isAurora && AuroraXColors.isDark)
        assertTrue(AuroraXColors.chartPalette.size >= 6)
    }

    @Test
    fun xDimensForScalesWholeLayoutMonotonicallyAcrossFontSizes() {
        val xs = xDimensFor(AppFont.MACBOOK, AppFontSize.XS)
        val s = xDimensFor(AppFont.MACBOOK, AppFontSize.S)
        val m = xDimensFor(AppFont.MACBOOK, AppFontSize.M)
        val l = xDimensFor(AppFont.MACBOOK, AppFontSize.L)

        val ordered = listOf(xs, s, m, l)
        for (i in 0 until ordered.lastIndex) {
            val a = ordered[i]
            val b = ordered[i + 1]
            assertTrue(a.scale < b.scale)
            assertTrue(a.screenHorizontalPad < b.screenHorizontalPad)
            assertTrue(a.sectionSpacing < b.sectionSpacing)
            assertTrue(a.cardPadding < b.cardPadding)
            assertTrue(a.tabPillMinHeight < b.tabPillMinHeight)
            assertTrue(a.tabTrackHeight < b.tabTrackHeight)
            assertTrue(a.chipMinHeight < b.chipMinHeight)
            assertTrue(a.buttonHorizontalPadMd < b.buttonHorizontalPadMd)
            assertTrue(a.iconMd < b.iconMd)
            assertTrue(a.navBarHeight < b.navBarHeight)
            assertTrue(a.fabSize < b.fabSize)
        }

        // Tabs stay sleek while keeping accessible touch height on outer container
        assertTrue(m.tabTrackHeight.value < 42f)
        // FAB never shrinks below minimum 48dp touch size
        assertTrue(xs.fabSize.value >= 48f)
    }

    @Test
    fun xDimensForAdaptsWidthsAndRadiiPerFontStyle() {
        val console = xDimensFor(AppFont.CONSOLE, AppFontSize.M)
        val mac = xDimensFor(AppFont.MACBOOK, AppFontSize.M)
        val elegant = xDimensFor(AppFont.ELEGANT, AppFontSize.M)

        assertTrue(console.widthFactor > mac.widthFactor)
        assertTrue(console.screenHorizontalPad > mac.screenHorizontalPad)
        assertTrue(console.cardRadius < mac.cardRadius)
        assertTrue(elegant.cardRadius > mac.cardRadius)
    }
}
