package com.twinlink.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF0381FE),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE8F3FF),
    onPrimaryContainer = Color(0xFF00326B),
    secondary = Color(0xFF13B97D),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2F7EF),
    error = Color(0xFFE53935),
    background = Color(0xFFF6F6F8),
    surface = Color.White,
    surfaceVariant = Color(0xFFECEEF2)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF3E91FF),
    onPrimary = Color(0xFF002757),
    primaryContainer = Color(0xFF0D3A73),
    onPrimaryContainer = Color(0xFFD6E8FF),
    secondary = Color(0xFF2CD498),
    onSecondary = Color(0xFF003824),
    error = Color(0xFFFF6B6B),
    background = Color(0xFF010101),
    surface = Color(0xFF17171A),
    surfaceVariant = Color(0xFF252529)
)

@Composable
fun TwinLinkTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
