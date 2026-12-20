package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.model.AppLanguage
import com.example.data.model.FontScaleMode
import com.example.ui.i18n.BengaliStrings
import com.example.ui.i18n.EnglishStrings
import com.example.ui.i18n.LocalStrings

@Immutable
data class MediDeskSemanticColors(
    val cachedBg: Color,
    val cachedText: Color,
    val cautionBg: Color,
    val cautionText: Color,
    val errorBg: Color,
    val errorText: Color,
    val errorBorder: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val cardBorder: Color,
    val subtleDivider: Color,
    val isDark: Boolean,
)

val LocalMediDeskColors = staticCompositionLocalOf {
    MediDeskSemanticColors(
        cachedBg = OfflineBgLight,
        cachedText = OfflineTextLight,
        cautionBg = CautionBgLight,
        cautionText = CautionTextLight,
        errorBg = ErrorBgLight,
        errorText = ErrorTextLight,
        errorBorder = ErrorBorderLight,
        heroStart = HeroStartLight,
        heroEnd = HeroEndLight,
        cardBorder = SoftBorderLight,
        subtleDivider = SubtleDividerLight,
        isDark = false,
    )
}

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimaryLight,
    onPrimary = EmeraldOnPrimaryLight,
    primaryContainer = EmeraldPrimarySoftLight,
    onPrimaryContainer = EmeraldOnPrimarySoftLight,
    secondary = SlateBlueSecondaryLight,
    onSecondary = SlateBlueOnSecondaryLight,
    secondaryContainer = SlateBlueSoftLight,
    onSecondaryContainer = SlateBlueOnSecondarySoftLight,
    background = PorcelainBgLight,
    onBackground = InkTextLight,
    surface = PureSurfaceLight,
    onSurface = InkTextLight,
    surfaceVariant = MutedSurfaceLight,
    onSurfaceVariant = MutedInkLight,
    surfaceContainerHigh = HighSurfaceLight,
    outline = SoftBorderLight,
    outlineVariant = SubtleDividerLight,
    error = ErrorTextLight,
    errorContainer = ErrorBgLight,
    onErrorContainer = ErrorTextLight,
)

private val DarkColorScheme = darkColorScheme(
    primary = EmeraldPrimaryDark,
    onPrimary = EmeraldOnPrimaryDark,
    primaryContainer = EmeraldPrimarySoftDark,
    onPrimaryContainer = EmeraldOnPrimarySoftDark,
    secondary = SlateBlueSecondaryDark,
    onSecondary = SlateBlueOnSecondaryDark,
    secondaryContainer = SlateBlueSoftDark,
    onSecondaryContainer = SlateBlueOnSecondarySoftDark,
    background = CharcoalBgDark,
    onBackground = InkTextDark,
    surface = ElevatedSurfaceDark,
    onSurface = InkTextDark,
    surfaceVariant = MutedSurfaceDark,
    onSurfaceVariant = MutedInkDark,
    surfaceContainerHigh = HighSurfaceDark,
    outline = SoftBorderDark,
    outlineVariant = SubtleDividerDark,
    error = ErrorTextDark,
    errorContainer = ErrorBgDark,
    onErrorContainer = ErrorTextDark,
)

private val MediDeskShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun MediDeskTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    language: AppLanguage = AppLanguage.EN,
    fontScaleMode: FontScaleMode = FontScaleMode.STANDARD,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) {
        MediDeskSemanticColors(
            cachedBg = OfflineBgDark,
            cachedText = OfflineTextDark,
            cautionBg = CautionBgDark,
            cautionText = CautionTextDark,
            errorBg = ErrorBgDark,
            errorText = ErrorTextDark,
            errorBorder = ErrorBorderDark,
            heroStart = HeroStartDark,
            heroEnd = HeroEndDark,
            cardBorder = SoftBorderDark,
            subtleDivider = SubtleDividerDark,
            isDark = true,
        )
    } else {
        MediDeskSemanticColors(
            cachedBg = OfflineBgLight,
            cachedText = OfflineTextLight,
            cautionBg = CautionBgLight,
            cautionText = CautionTextLight,
            errorBg = ErrorBgLight,
            errorText = ErrorTextLight,
            errorBorder = ErrorBorderLight,
            heroStart = HeroStartLight,
            heroEnd = HeroEndLight,
            cardBorder = SoftBorderLight,
            subtleDivider = SubtleDividerLight,
            isDark = false,
        )
    }

    val strings = if (language == AppLanguage.BN) BengaliStrings else EnglishStrings
    val typography = buildMediDeskTypography(
        useBengaliFont = language == AppLanguage.BN,
        fontScaleMode = fontScaleMode,
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalMediDeskColors provides semanticColors,
        LocalStrings provides strings,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = MediDeskShapes,
            content = content,
        )
    }
}
