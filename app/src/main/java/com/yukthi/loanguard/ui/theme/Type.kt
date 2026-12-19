package com.yukthi.loanguard.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Day 8 type scale for readers under stress or with weaker eyesight. Every size is in sp, so system font scaling
 * applies. Nothing a user reads is below 14 sp: main headings 24-28, verdicts 30, buttons and important
 * instructions 18, body 16-18, secondary text 14-16.
 */
private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, spacing: Double = 0.0) = TextStyle(
    fontFamily = FontFamily.Default, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp,
    letterSpacing = spacing.sp
)

val Typography = Typography(
    displaySmall = style(32, 40, FontWeight.Bold),
    headlineLarge = style(30, 38, FontWeight.Bold), // verdict
    headlineMedium = style(28, 36, FontWeight.SemiBold), // app name
    headlineSmall = style(26, 34, FontWeight.SemiBold),
    titleLarge = style(24, 32, FontWeight.SemiBold), // screen headings
    titleMedium = style(20, 28, FontWeight.SemiBold), // card and section headings
    titleSmall = style(18, 26, FontWeight.SemiBold),
    bodyLarge = style(18, 27, spacing = 0.15), // explanations, text fields
    bodyMedium = style(16, 24, spacing = 0.15), // body
    bodySmall = style(14, 20, spacing = 0.2), // secondary text, the smallest size used
    labelLarge = style(18, 24, FontWeight.Medium, 0.1), // buttons
    labelMedium = style(14, 20, FontWeight.Medium, 0.2), // pills
    labelSmall = style(14, 20, FontWeight.Medium, 0.2),
)

/** The smallest text size in the scale, checked by a test. */
const val MIN_TEXT_SP = 14
