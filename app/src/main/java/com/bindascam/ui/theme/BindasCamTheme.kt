package com.bindascam.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val LeicaRed = Color(0xFFE11D48)
val HasselbladAmber = Color(0xFFF59E0B)
val SonyCyan = Color(0xFF38BDF8)
val ScopeEmerald = Color(0xFF10B981)

private val DarkProColorScheme = darkColorScheme(
    primary = LeicaRed,
    secondary = SonyCyan,
    tertiary = HasselbladAmber,
    background = Color(0xFF090A0D),
    surface = Color(0xFF12151C),
    surfaceVariant = Color(0xFF1B202A),
    onPrimary = Color.White,
    onBackground = Color(0xFFF3F4F6),
    onSurface = Color(0xFFF3F4F6),
    onSurfaceVariant = Color(0xFF9CA3AF)
)

private val LightProColorScheme = lightColorScheme(
    primary = LeicaRed,
    secondary = Color(0xFF0284C7),
    tertiary = Color(0xFFD97706),
    background = Color(0xFFF8FAFC),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE2E8F0),
    onPrimary = Color.White,
    onBackground = Color(0xFF0F172A),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF475569)
)

/**
 * Bindas Cam Material 3 theme — Dark Pro camera aesthetic by default, with optional Light mode.
 */
@Composable
fun BindasCamTheme(
    darkProTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkProTheme) DarkProColorScheme else LightProColorScheme,
        content = content
    )
}
