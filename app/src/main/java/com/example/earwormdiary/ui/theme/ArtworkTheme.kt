package com.example.earwormdiary.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.earwormdiary.ui.components.TodayArtworkStyle

/** Shared cover atmosphere. Page gaps are clear; cards are dark glass; dialogs are solid. */
private val ArtworkColors = darkColorScheme(
    primary = Color.White,
    onPrimary = TodayArtworkStyle.base,
    primaryContainer = TodayArtworkStyle.selected,
    onPrimaryContainer = Color.White,
    inversePrimary = TodayArtworkStyle.base,
    secondary = TodayArtworkStyle.secondary,
    onSecondary = TodayArtworkStyle.base,
    secondaryContainer = TodayArtworkStyle.glass,
    onSecondaryContainer = Color.White,
    tertiary = Color(0xFFFFCC80),
    onTertiary = Color(0xFF392A16),
    tertiaryContainer = Color(0xFF57432A),
    onTertiaryContainer = Color(0xFFFFE1B5),
    background = Color.Transparent,
    onBackground = Color.White,
    surface = Color(0xF025262C),
    onSurface = Color.White,
    surfaceVariant = Color.White.copy(alpha = 0.10f),
    onSurfaceVariant = TodayArtworkStyle.secondary,
    surfaceTint = Color.Transparent,
    surfaceDim = Color(0xFF202126),
    surfaceBright = Color(0xFF44454C),
    surfaceContainerLowest = Color(0x55202227),
    surfaceContainerLow = Color(0x8023242A),
    surfaceContainer = Color(0xA62A2B32),
    surfaceContainerHigh = Color(0xFF303138),
    surfaceContainerHighest = Color(0xCC3A3B43),
    inverseSurface = Color(0xFFE5E1DC),
    inverseOnSurface = Color(0xFF25262B),
    outline = Color.White.copy(alpha = 0.42f),
    outlineVariant = TodayArtworkStyle.border,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF5D2926),
    onErrorContainer = TodayArtworkStyle.destructive,
    scrim = Color.Black
)

@Composable
fun DiaryArtworkTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ArtworkColors, content = content)
}
