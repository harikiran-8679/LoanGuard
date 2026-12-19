package com.yukthi.loanguard

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.yukthi.loanguard.core.RiskLevel
import com.yukthi.loanguard.ui.theme.DarkColors
import com.yukthi.loanguard.ui.theme.LightColors
import com.yukthi.loanguard.ui.theme.MIN_TEXT_SP
import com.yukthi.loanguard.ui.theme.Typography
import com.yukthi.loanguard.ui.theme.riskBgFor
import com.yukthi.loanguard.ui.theme.riskFgFor
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * Day 8 D5: contrast of every text and icon colour pair the app draws, in light and dark, computed from the theme
 * (WCAG 2 relative luminance). Normal text needs 4.5:1; icons, shapes and bullets 3:1.
 */
class Day8ContrastTest {
    private fun lin(c: Float): Double = if (c <= 0.03928f) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    private fun lum(c: Color) = 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
    private fun ratio(a: Color, b: Color): Double {
        val (l1, l2) = lum(a) to lum(b)
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    private fun pairs(s: ColorScheme, dark: Boolean): List<Triple<String, Pair<Color, Color>, Double>> {
        val text = 4.5
        val icon = 3.0
        val out = mutableListOf(
            Triple("onSurface/surface", s.onSurface to s.surface, text),
            Triple("onSurfaceVariant/surface", s.onSurfaceVariant to s.surface, text),
            Triple("onSurface/surfaceVariant", s.onSurface to s.surfaceVariant, text),
            Triple("onSurfaceVariant/surfaceVariant", s.onSurfaceVariant to s.surfaceVariant, text),
            Triple("onBackground/background", s.onBackground to s.background, text),
            Triple("onSurfaceVariant/background", s.onSurfaceVariant to s.background, text),
            Triple("onPrimaryContainer/primaryContainer", s.onPrimaryContainer to s.primaryContainer, text),
            Triple("onPrimary/primary (filled buttons)", s.onPrimary to s.primary, text),
            Triple("primary/surface (text buttons, expanders)", s.primary to s.surface, text),
            Triple("primary/background", s.primary to s.background, text),
            Triple("primary/surfaceVariant (expander on a neutral card)", s.primary to s.surfaceVariant, text),
            Triple("error/surface", s.error to s.surface, text),
            Triple("error/background", s.error to s.background, text),
            Triple("outline/surface (bullets, neutral marks)", s.outline to s.surface, icon),
            Triple("outline/surfaceVariant", s.outline to s.surfaceVariant, icon),
            Triple("onSurface/surfaceVariant (neutral verdict mark)", s.onSurface to s.surfaceVariant, icon),
        )
        for (l in RiskLevel.values()) {
            val fg = riskFgFor(l, dark)
            out += Triple("risk $l fg/bg", fg to riskBgFor(l, dark), text)
            out += Triple("risk $l fg/surface (app rows)", fg to s.surface, text)
            out += Triple("surface on risk $l mark (symbol)", s.surface to fg, icon)
            out += Triple("primary on risk $l card (expander)", s.primary to riskBgFor(l, dark), text)
            out += Triple("onSurface on risk $l card", s.onSurface to riskBgFor(l, dark), text)
            out += Triple("outline on risk $l card (bullets)", s.outline to riskBgFor(l, dark), icon)
        }
        return out
    }

    @Test
    fun everyPairMeetsItsMinimum() {
        val failures = mutableListOf<String>()
        val report = StringBuilder()
        for ((name, scheme, dark) in listOf(Triple("light", LightColors, false), Triple("dark", DarkColors, true))) {
            for ((pair, colors, min) in pairs(scheme, dark)) {
                val r = ratio(colors.first, colors.second)
                report.appendLine("%-5s %-55s %.2f (min %.1f)".format(name, pair, r, min))
                if (r < min) failures += "$name $pair %.2f < %.1f".format(r, min)
            }
        }
        println(report)
        java.io.File("build/day8-contrast.txt").writeText(report.toString())
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun noTextStyleBelowTheMinimum() {
        val t = Typography
        val styles = listOf(t.displaySmall, t.headlineLarge, t.headlineMedium, t.headlineSmall, t.titleLarge, t.titleMedium,
            t.titleSmall, t.bodyLarge, t.bodyMedium, t.bodySmall, t.labelLarge, t.labelMedium, t.labelSmall)
        for (s in styles) assertTrue("${s.fontSize}", s.fontSize.value >= MIN_TEXT_SP)
        assertTrue(t.headlineLarge.fontSize.value in 28f..32f) // verdict
        assertTrue(t.labelLarge.fontSize.value in 18f..20f) // buttons
        assertTrue(t.titleLarge.fontSize.value in 24f..28f) // headings
    }
}
