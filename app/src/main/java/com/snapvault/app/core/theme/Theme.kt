package com.snapvault.app.core.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable

private val VaultColors = darkColorScheme(
    primary = AccentCyan,
    onPrimary = VaultBackground,
    secondary = AccentViolet,
    onSecondary = VaultBackground,
    tertiary = AccentMagenta,
    background = VaultBackground,
    onBackground = VaultOnBackground,
    surface = VaultSurface,
    onSurface = VaultOnBackground,
    surfaceVariant = VaultSurfaceElevated,
    onSurfaceVariant = VaultOnSurfaceVariant,
    error = AccentRed,
    onError = VaultBackground
)

@Composable
fun SnapVaultTheme(
    selection: String = "Midnight",
    content: @Composable () -> Unit
) {
    val colors = when (selection) {
        "Violet" -> darkColorScheme(primary = Color(0xFFD1BCFF), onPrimary = Color(0xFF301F55), secondary = Color(0xFFFFAFDE), background = Color(0xFF110E1A), surface = Color(0xFF1E192A), surfaceVariant = Color(0xFF302B3C), onSurface = Color(0xFFF2EAFB), onBackground = Color(0xFFF2EAFB))
        "Daylight" -> lightColorScheme(primary = Color(0xFF006878), secondary = Color(0xFF6040A0), background = Color(0xFFF5F7FC), surface = Color.White, surfaceVariant = Color(0xFFE1E7F0), onSurface = Color(0xFF181C24), onBackground = Color(0xFF181C24))
        else -> VaultColors
    }
    MaterialTheme(
        colorScheme = colors,
        typography = VaultTypography,
        content = content
    )
}
