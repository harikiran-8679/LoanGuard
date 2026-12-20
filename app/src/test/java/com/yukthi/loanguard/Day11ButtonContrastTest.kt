package com.yukthi.loanguard

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.yukthi.loanguard.core.RiskLevel
import com.yukthi.loanguard.ui.theme.DarkColors
import com.yukthi.loanguard.ui.theme.LightColors
import com.yukthi.loanguard.ui.theme.riskBgFor
import com.yukthi.loanguard.ui.theme.secondaryButtonColorsFor
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.pow

/**
 * Day 11 (A): WCAG 2 contrast of the shared secondary button on every background it is drawn on, from the theme.
 * Enabled text on its fill at least 4.5:1; the enabled border at least 3:1 against the background; the disabled state
 * visibly weaker (no fill, and text and border each at least 1.5x less contrast than enabled). Writes
 * build/d11-button-contrast.txt.
 */
class Day11ButtonContrastTest {
    private fun lin(c: Float): Double = if (c <= 0.03928f) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    private fun lum(c: Color) = 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
    private fun ratio(a: Color, b: Color): Double {
        val (l1, l2) = lum(a) to lum(b)
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    /** [fg] with its alpha drawn over an opaque [bg]. */
    private fun over(fg: Color, bg: Color): Color {
        val a = fg.alpha
        return Color(fg.red * a + bg.red * (1 - a), fg.green * a + bg.green * (1 - a), fg.blue * a + bg.blue * (1 - a))
    }

    private fun backgrounds(s: ColorScheme, dark: Boolean) = listOf(
        "background" to s.background,
        "surface (cards, dialogs)" to s.surface,
        "surfaceVariant" to s.surfaceVariant
    ) + RiskLevel.values().map { "risk $it card" to riskBgFor(it, dark) }

    @Test
    fun secondaryButtonsAreReadableAndDisabledLooksWeaker() {
        val failures = mutableListOf<String>()
        val report = StringBuilder()
        for ((name, scheme, dark) in listOf(Triple("light", LightColors, false), Triple("dark", DarkColors, true))) {
            val c = secondaryButtonColorsFor(scheme)
            val text = ratio(c.content, c.container)
            report.appendLine("%-5s enabled text on fill %.2f (min 4.5)".format(name, text))
            if (text < 4.5) failures += "$name enabled text %.2f".format(text)
            if (c.disabledContainer.alpha != 0f) failures += "$name disabled button has a fill"
            for ((bgName, bg) in backgrounds(scheme, dark)) {
                val border = ratio(c.border, bg)
                val fill = ratio(c.container, bg)
                val disText = ratio(over(c.disabledContent, bg), bg)
                val disBorder = ratio(over(c.disabledBorder, bg), bg)
                report.appendLine(
                    "%-5s on %-24s border %.2f (min 3.0)  fill %.2f  | disabled: text %.2f, border %.2f, no fill"
                        .format(name, bgName, border, fill, disText, disBorder)
                )
                if (border < 3.0) failures += "$name border on $bgName %.2f".format(border)
                if (disText * 1.5 > text) failures += "$name disabled text not weaker on $bgName"
                if (disBorder * 1.5 > border) failures += "$name disabled border not weaker on $bgName"
            }
        }
        println(report)
        File("build/d11-button-contrast.txt").writeText(report.toString())
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
}
