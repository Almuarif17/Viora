package com.snapvault.app.core.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.snapvault.app.R

/** Roboto Classic v3.016 Android static fonts; SIL OFL 1.1 in assets/licenses. */
private val RobotoClassic = FontFamily(
    Font(R.font.roboto_regular, FontWeight.Normal),
    Font(R.font.roboto_medium, FontWeight.Medium),
    Font(R.font.roboto_bold, FontWeight.Bold)
)
private val base = Typography()
val VaultTypography = base.copy(
    displayLarge = base.displayLarge.copy(fontFamily = RobotoClassic),
    displayMedium = base.displayMedium.copy(fontFamily = RobotoClassic),
    displaySmall = base.displaySmall.copy(fontFamily = RobotoClassic),
    headlineLarge = base.headlineLarge.copy(fontFamily = RobotoClassic),
    headlineMedium = base.headlineMedium.copy(fontFamily = RobotoClassic),
    headlineSmall = base.headlineSmall.copy(fontFamily = RobotoClassic),
    titleLarge = base.titleLarge.copy(fontFamily = RobotoClassic),
    titleMedium = base.titleMedium.copy(fontFamily = RobotoClassic),
    titleSmall = base.titleSmall.copy(fontFamily = RobotoClassic),
    bodyLarge = base.bodyLarge.copy(fontFamily = RobotoClassic),
    bodyMedium = base.bodyMedium.copy(fontFamily = RobotoClassic),
    bodySmall = base.bodySmall.copy(fontFamily = RobotoClassic),
    labelLarge = base.labelLarge.copy(fontFamily = RobotoClassic),
    labelMedium = base.labelMedium.copy(fontFamily = RobotoClassic),
    labelSmall = base.labelSmall.copy(fontFamily = RobotoClassic)
)
