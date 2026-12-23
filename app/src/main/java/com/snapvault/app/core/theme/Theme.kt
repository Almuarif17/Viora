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
        "Solar" -> darkColorScheme(primary = Color(0xFFFFD166), onPrimary = Color(0xFF201700), secondary = Color(0xFF88D8F4), tertiary = Color(0xFFFF8DAA), background = Color(0xFF10120F), surface = Color(0xFF222319), surfaceVariant = Color(0xFF363324), onSurface = Color(0xFFFFF6DF), onBackground = Color(0xFFFFF6DF))
        "Aurora" -> darkColorScheme(primary = Color(0xFF70F2CC), onPrimary = Color(0xFF00382A), secondary = Color(0xFFB0AEFF), tertiary = Color(0xFFFFB7C8), background = Color(0xFF071719), surface = Color(0xFF112B2D), surfaceVariant = Color(0xFF1D403E), onSurface = Color(0xFFE2FFF5), onBackground = Color(0xFFE2FFF5))
        "Ember" -> darkColorScheme(primary = Color(0xFFFFAE8C), onPrimary = Color(0xFF4C1605), secondary = Color(0xFFFFD580), tertiary = Color(0xFFAEC5FF), background = Color(0xFF1A0F11), surface = Color(0xFF2E1A20), surfaceVariant = Color(0xFF47262C), onSurface = Color(0xFFFFEDE8), onBackground = Color(0xFFFFEDE8))
        "Daylight" -> lightColorScheme(primary = Color(0xFF006878), secondary = Color(0xFF6040A0), background = Color(0xFFF5F7FC), surface = Color.White, surfaceVariant = Color(0xFFE1E7F0), onSurface = Color(0xFF181C24), onBackground = Color(0xFF181C24))
        else -> VaultColors
    }
    MaterialTheme(
        colorScheme = colors,
        typography = VaultTypography,
        content = content
    )
}
