package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val AppDarkColorScheme = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = MidnightBg,
    primaryContainer = EmeraldDarkBg,
    onPrimaryContainer = EmeraldPrimary,
    secondary = SkyBlueAccent,
    onSecondary = MidnightBg,
    secondaryContainer = ElevatedSurface,
    onSecondaryContainer = TextPrimary,
    background = MidnightBg,
    onBackground = TextPrimary,
    surface = CardSurface,
    onSurface = TextPrimary,
    surfaceVariant = ElevatedSurface,
    onSurfaceVariant = TextSecondary,
    outline = CardBorder,
    error = DangerRed,
    onError = TextPrimary
)

@Composable
fun MetaAutoTaskTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = AppDarkColorScheme,
        typography = Typography,
        content = content
    )
}
