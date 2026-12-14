package com.uselesswater.multicallloggeneration.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private fun style(size: Int, leading: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontSize = size.sp, lineHeight = leading.sp, fontWeight = weight, letterSpacing = 0.sp)

val Typography = Typography(
    headlineLarge = style(32, 42, FontWeight.ExtraBold),
    headlineSmall = style(22, 30, FontWeight.Bold),
    titleLarge = style(20, 28, FontWeight.Bold),
    titleMedium = style(17, 24, FontWeight.Bold),
    titleSmall = style(15, 22, FontWeight.SemiBold),
    bodyLarge = style(16, 24), bodyMedium = style(14, 21), bodySmall = style(12, 18),
    labelLarge = style(15, 22, FontWeight.SemiBold), labelMedium = style(13, 18, FontWeight.Medium)
)
