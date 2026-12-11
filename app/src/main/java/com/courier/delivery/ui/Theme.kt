package com.courier.delivery.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Brass / steampunk palette that matches the app icon
private val LightColors = lightColorScheme(
    primary = Color(0xFF7A5C1E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFF1E0B8),
    onPrimaryContainer = Color(0xFF2B1D00),
    secondary = Color(0xFF8C4A2F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF4DDD3),
    onSecondaryContainer = Color(0xFF3A1708),
    background = Color(0xFFFBF6EC),
    onBackground = Color(0xFF1E1B14),
    surface = Color(0xFFFBF6EC),
    onSurface = Color(0xFF1E1B14),
    surfaceVariant = Color(0xFFEBE1CF),
    onSurfaceVariant = Color(0xFF4C4639),
    outline = Color(0xFF7D7565),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFE0B865),
    onPrimary = Color(0xFF3F2E00),
    primaryContainer = Color(0xFF4F3A08),
    onPrimaryContainer = Color(0xFFFFE0A0),
    secondary = Color(0xFFE8B49C),
    onSecondary = Color(0xFF47200D),
    secondaryContainer = Color(0xFF633521),
    onSecondaryContainer = Color(0xFFFFDBCC),
    background = Color(0xFF14110D),
    onBackground = Color(0xFFE8E1D6),
    surface = Color(0xFF14110D),
    onSurface = Color(0xFFE8E1D6),
    surfaceVariant = Color(0xFF2E2819),
    onSurfaceVariant = Color(0xFFCFC6B4),
    outline = Color(0xFF988F7E),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005)
)

@Composable
fun CourierTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
