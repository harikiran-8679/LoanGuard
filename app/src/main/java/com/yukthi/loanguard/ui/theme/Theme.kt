package com.yukthi.loanguard.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.yukthi.loanguard.core.RiskLevel

// One calm teal accent on a neutral canvas. Red / amber / green are reserved for risk only.
internal val LightColors = lightColorScheme(
    primary = Color(0xFF0F766E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD9F2EF),
    onPrimaryContainer = Color(0xFF0B4F4A),
    background = Color(0xFFF7F8FA),
    onBackground = Color(0xFF101828),
    surface = Color.White,
    onSurface = Color(0xFF101828),
    surfaceVariant = Color(0xFFEEF1F5),
    onSurfaceVariant = Color(0xFF475467),
    outline = Color(0xFF6E7787), // Day 8: was 98A2B3 (2.3-2.6:1), now 3:1 or more on every background
    outlineVariant = Color(0xFFE4E7EC)
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFF2DD4BF),
    onPrimary = Color(0xFF042F2E),
    primaryContainer = Color(0xFF123A38),
    onPrimaryContainer = Color(0xFFCFF5F0),
    background = Color(0xFF0E1116),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF161B22),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF1F2630),
    onSurfaceVariant = Color(0xFF9AA4B2),
    outline = Color(0xFF7D8898), // Day 8: was 6B7686 (2.9:1 on the amber card)
    outlineVariant = Color(0xFF2A323D)
)

@Composable
fun LoanGuardTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, content = content)
}

@Composable
fun riskFg(level: RiskLevel): Color = riskFgFor(level, isSystemInDarkTheme())

@Composable
fun riskBg(level: RiskLevel): Color = riskBgFor(level, isSystemInDarkTheme())

/** Risk colours without Compose state, so a JVM test can check their contrast. */
fun riskFgFor(level: RiskLevel, dark: Boolean): Color = when (level) {
    RiskLevel.HIGH -> if (dark) Color(0xFFFDA29B) else Color(0xFFB42318)
    RiskLevel.MEDIUM -> if (dark) Color(0xFFFEC84B) else Color(0xFFB54708)
    RiskLevel.LOW -> if (dark) Color(0xFF6CE9A6) else Color(0xFF067647)
}

fun riskBgFor(level: RiskLevel, dark: Boolean): Color = when (level) {
    RiskLevel.HIGH -> if (dark) Color(0xFF3A1B1B) else Color(0xFFFEF3F2)
    RiskLevel.MEDIUM -> if (dark) Color(0xFF3A2C12) else Color(0xFFFFFAEB)
    RiskLevel.LOW -> if (dark) Color(0xFF12301F) else Color(0xFFECFDF3)
}
