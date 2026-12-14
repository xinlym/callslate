package com.uselesswater.multicallloggeneration.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

internal val Day = lightColorScheme(
    primary = Color(0xFF7445CA), onPrimary = Color.White,
    primaryContainer = Color(0xFFF0E8FF), onPrimaryContainer = Color(0xFF5830A2),
    secondary = Color(0xFF9B4B64), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE9EF), onSecondaryContainer = Color(0xFFA83D61),
    tertiary = Color(0xFF9A5512), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFF0DB), onTertiaryContainer = Color(0xFFB66416),
    background = Color(0xFFF7F5FC), onBackground = Color(0xFF292239),
    surface = Color.White, onSurface = Color(0xFF292239),
    surfaceVariant = Color(0xFFF2EFF8), onSurfaceVariant = Color(0xFF70697F),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF8F7FC),
    surfaceContainer = Color(0xFFF4F1FA), surfaceContainerHigh = Color(0xFFFAF9FE),
    surfaceContainerHighest = Color(0xFFEDE8F6),
    outline = Color(0xFF938BA2), outlineVariant = Color(0xFFEAE6F1),
    error = Color(0xFFB12949), errorContainer = Color(0xFFFFEBEF), onErrorContainer = Color(0xFF9C1A37),
    surfaceTint = Color(0xFF7445CA)
)

internal val Night = darkColorScheme(
    primary = Color(0xFFD0B1FF), onPrimary = Color(0xFF351460),
    primaryContainer = Color(0xFF453063), onPrimaryContainer = Color(0xFFE5D2FF),
    secondary = Color(0xFFFFB6CF), onSecondary = Color(0xFF4F1834),
    secondaryContainer = Color(0xFF512F41), onSecondaryContainer = Color(0xFFFFADC6),
    tertiary = Color(0xFFFFC489), onTertiary = Color(0xFF4A260A),
    tertiaryContainer = Color(0xFF493424), onTertiaryContainer = Color(0xFFFFC480),
    background = Color(0xFF171420), onBackground = Color(0xFFF4EFFC),
    surface = Color(0xFF24202F), onSurface = Color(0xFFF4EFFC),
    surfaceVariant = Color(0xFF393346), onSurfaceVariant = Color(0xFFBEB5CE),
    surfaceContainerLowest = Color(0xFF191520), surfaceContainerLow = Color(0xFF1B1726),
    surfaceContainer = Color(0xFF302A40), surfaceContainerHigh = Color(0xFF302A40),
    surfaceContainerHighest = Color(0xFF3C354C), outline = Color(0xFFAFA5BF),
    outlineVariant = Color(0xFF40394F), error = Color(0xFFFFAAC0),
    errorContainer = Color(0xFF572236), onErrorContainer = Color(0xFFFFCFDC),
    surfaceTint = Color(0xFFD0B1FF)
)
