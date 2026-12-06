package com.priyanshu.gallery.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Accent = Color(0xFF2F7CF6)

private val LightColors = lightColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3EDFF),
    onPrimaryContainer = Accent,
    secondaryContainer = Color(0xFFE3EDFF),
    onSecondaryContainer = Accent,
    background = Color.White,
    onBackground = Color(0xFF121212),
    surface = Color.White,
    onSurface = Color(0xFF121212),
    surfaceVariant = Color(0xFFF2F2F6),
    onSurfaceVariant = Color(0xFF85858B),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8F8FA),
    surfaceContainer = Color(0xFFF4F4F7),
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFEDEDF1),
    outline = Color(0xFFCACACF),
    outlineVariant = Color(0xFFE8E8ED),
    error = Color(0xFFE5484D),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF4C8DFF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1C2A44),
    onPrimaryContainer = Color(0xFF8AB4FF),
    secondaryContainer = Color(0xFF1C2A44),
    onSecondaryContainer = Color(0xFF8AB4FF),
    background = Color.Black,
    onBackground = Color(0xFFF2F2F2),
    surface = Color(0xFF111113),
    onSurface = Color(0xFFF2F2F2),
    surfaceVariant = Color(0xFF1E1E21),
    onSurfaceVariant = Color(0xFF8E8E93),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0E0E10),
    surfaceContainer = Color(0xFF161618),
    surfaceContainerHigh = Color(0xFF222225),
    surfaceContainerHighest = Color(0xFF2C2C30),
    outline = Color(0xFF48484D),
    outlineVariant = Color(0xFF2A2A2E),
    error = Color(0xFFFF6369),
)

@Composable
fun GalleryTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
}
