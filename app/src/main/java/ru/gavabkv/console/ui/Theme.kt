package ru.gavabkv.console.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val AspiaColors = darkColorScheme(
    primary = Color(0xFF5B9BFF),
    onPrimary = Color(0xFF06121F),
    primaryContainer = Color(0xFF1E3A5F),
    onPrimaryContainer = Color(0xFFD6E6FF),
    secondary = Color(0xFF9EC1FF),
    background = Color(0xFF0E1217),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF151B23),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF1E2630),
    onSurfaceVariant = Color(0xFF9FB0C3),
    outline = Color(0xFF3A4654),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2A0000)
)

@Composable
fun AspiaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AspiaColors, content = content)
}
