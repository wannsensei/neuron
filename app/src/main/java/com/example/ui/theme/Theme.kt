package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

data class NeuronExtendedColors(
    val warning: Color,
    val warningContainer: Color,
    val success: Color,
    val successContainer: Color,
    val isDark: Boolean,
)

val LocalNeuronColors = staticCompositionLocalOf {
    NeuronExtendedColors(
        warning = WarningLight,
        warningContainer = WarningContainerLight,
        success = SuccessLight,
        successContainer = SuccessContainerLight,
        isDark = false,
    )
}

val LocalUiDensity = staticCompositionLocalOf { UiDensity.COMFORTABLE }
val LocalBubbleStyle = staticCompositionLocalOf { BubbleStyle.EDITORIAL_FLAT }
val LocalFontScale = staticCompositionLocalOf { 1.0f }
val LocalThemeConfig = staticCompositionLocalOf { NeuronThemeConfig() }

val NeuronShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

fun buildShapes(cornerStyle: CornerStyle): Shapes = Shapes(
    small = RoundedCornerShape(cornerStyle.smallDp.dp),
    medium = RoundedCornerShape(cornerStyle.mediumDp.dp),
    large = RoundedCornerShape(cornerStyle.largeDp.dp),
    extraLarge = RoundedCornerShape(cornerStyle.extraLargeDp.dp),
)

private fun buildLightScheme(accent: AccentPreset, customHex: String?): ColorScheme {
    val customColor = NeuronThemeConfig.parseColorOrNull(customHex)
    val (primary, onPrimary, container, onContainer) = if (customColor != null) {
        val cBg = NeuronThemeConfig.deriveContainerColor(customColor, isDark = false)
        listOf(customColor, NeuronThemeConfig.contrastOnColor(customColor), cBg, NeuronThemeConfig.contrastOnColor(cBg))
    } else {
        when (accent) {
            AccentPreset.TEAL -> listOf(TealPrimaryLight, TealOnPrimaryLight, TealPrimaryContainerLight, TealOnPrimaryContainerLight)
            AccentPreset.COBALT -> listOf(CobaltLight, Color.White, CobaltContainerLight, Color(0xFF1E3A8A))
            AccentPreset.TERRACOTTA -> listOf(TerracottaLight, Color.White, TerracottaContainerLight, Color(0xFF7C2D12))
            AccentPreset.INDIGO -> listOf(IndigoLight, Color.White, IndigoContainerLight, Color(0xFF312E81))
            AccentPreset.ROSE -> listOf(RoseLight, Color.White, RoseContainerLight, Color(0xFF881337))
            AccentPreset.FOREST -> listOf(ForestLight, Color.White, ForestContainerLight, Color(0xFF14532D))
            AccentPreset.SAGE -> listOf(SageLight, Color.White, SageContainerLight, Color(0xFF1A2E05))
            AccentPreset.GRAPHITE -> listOf(GraphiteLight, Color.White, GraphiteContainerLight, Color(0xFF0F172A))
        }
    }
    return lightColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = container,
        onPrimaryContainer = onContainer,
        secondary = SlateSecondaryLight,
        onSecondary = SlateOnSecondaryLight,
        secondaryContainer = SlateSecondaryContainerLight,
        onSecondaryContainer = SlateOnSecondaryContainerLight,
        tertiary = TertiaryLight,
        onTertiary = OnTertiaryLight,
        tertiaryContainer = TertiaryContainerLight,
        onTertiaryContainer = OnTertiaryContainerLight,
        background = BackgroundLight,
        onBackground = OnBackgroundLight,
        surface = SurfaceLight,
        onSurface = OnBackgroundLight,
        surfaceVariant = SurfaceVariantLight,
        onSurfaceVariant = OnSurfaceVariantLight,
        outline = OutlineLight,
        outlineVariant = OutlineVariantLight,
        error = ErrorLight,
        onError = OnErrorLight,
        errorContainer = ErrorContainerLight,
        onErrorContainer = OnErrorContainerLight,
    )
}

private fun buildDarkScheme(accent: AccentPreset, customHex: String?, amoled: Boolean): ColorScheme {
    val customColor = NeuronThemeConfig.parseColorOrNull(customHex)
    val (primary, onPrimary, container, onContainer) = if (customColor != null) {
        val lifted = Color(
            red = (customColor.red * 0.72f + 0.28f).coerceIn(0f, 1f),
            green = (customColor.green * 0.72f + 0.28f).coerceIn(0f, 1f),
            blue = (customColor.blue * 0.72f + 0.28f).coerceIn(0f, 1f),
            alpha = 1f,
        )
        val cBg = NeuronThemeConfig.deriveContainerColor(customColor, isDark = true)
        listOf(lifted, NeuronThemeConfig.contrastOnColor(lifted), cBg, OnBackgroundDark)
    } else {
        when (accent) {
            AccentPreset.TEAL -> listOf(TealPrimaryDark, TealOnPrimaryDark, TealPrimaryContainerDark, OnBackgroundDark)
            AccentPreset.COBALT -> listOf(CobaltDark, Color(0xFF0F172A), CobaltContainerDark, OnBackgroundDark)
            AccentPreset.TERRACOTTA -> listOf(TerracottaDark, Color(0xFF431407), TerracottaContainerDark, OnBackgroundDark)
            AccentPreset.INDIGO -> listOf(IndigoDark, Color(0xFF1E1B4B), IndigoContainerDark, OnBackgroundDark)
            AccentPreset.ROSE -> listOf(RoseDark, Color(0xFF4C0519), RoseContainerDark, OnBackgroundDark)
            AccentPreset.FOREST -> listOf(ForestDark, Color(0xFF052E16), ForestContainerDark, OnBackgroundDark)
            AccentPreset.SAGE -> listOf(SageDark, Color(0xFF1A2E05), SageContainerDark, OnBackgroundDark)
            AccentPreset.GRAPHITE -> listOf(GraphiteDark, Color(0xFF0F172A), GraphiteContainerDark, OnBackgroundDark)
        }
    }
    return darkColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = container,
        onPrimaryContainer = onContainer,
        secondary = SlateSecondaryDark,
        onSecondary = SlateOnSecondaryDark,
        secondaryContainer = SlateSecondaryContainerDark,
        onSecondaryContainer = SlateOnSecondaryContainerDark,
        tertiary = TertiaryDark,
        onTertiary = OnTertiaryDark,
        tertiaryContainer = TertiaryContainerDark,
        onTertiaryContainer = OnTertiaryContainerDark,
        background = if (amoled) AmoledBackground else BackgroundDark,
        onBackground = OnBackgroundDark,
        surface = if (amoled) AmoledSurface else SurfaceDark,
        onSurface = OnBackgroundDark,
        surfaceVariant = if (amoled) AmoledSurfaceVariant else SurfaceVariantDark,
        onSurfaceVariant = OnSurfaceVariantDark,
        outline = OutlineDark,
        outlineVariant = if (amoled) AmoledOutlineVariant else OutlineVariantDark,
        error = ErrorDark,
        onError = OnErrorDark,
        errorContainer = ErrorContainerDark,
        onErrorContainer = OnErrorContainerDark,
    )
}

@Composable
fun NeuronTheme(
    themeConfig: NeuronThemeConfig = NeuronThemeConfig(),
    themeMode: ThemeMode = themeConfig.themeMode,
    accentPreset: AccentPreset = themeConfig.accentPreset,
    density: UiDensity = themeConfig.density,
    content: @Composable () -> Unit,
) {
    val effectiveConfig = themeConfig.copy(
        themeMode = themeMode,
        accentPreset = accentPreset,
        density = density,
    )
    val darkTheme = when (effectiveConfig.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colorScheme = remember(darkTheme, effectiveConfig.accentPreset, effectiveConfig.customAccentHex, effectiveConfig.amoledDark) {
        if (darkTheme) {
            buildDarkScheme(effectiveConfig.accentPreset, effectiveConfig.customAccentHex, effectiveConfig.amoledDark)
        } else {
            buildLightScheme(effectiveConfig.accentPreset, effectiveConfig.customAccentHex)
        }
    }
    val typography = remember(effectiveConfig.fontFamily, effectiveConfig.fontScale) {
        buildNeuronTypography(effectiveConfig.fontFamily, effectiveConfig.fontScale)
    }
    val shapes = remember(effectiveConfig.cornerStyle) {
        buildShapes(effectiveConfig.cornerStyle)
    }
    val extendedColors = if (darkTheme) {
        NeuronExtendedColors(
            warning = WarningDark,
            warningContainer = WarningContainerDark,
            success = SuccessDark,
            successContainer = SuccessContainerDark,
            isDark = true,
        )
    } else {
        NeuronExtendedColors(
            warning = WarningLight,
            warningContainer = WarningContainerLight,
            success = SuccessLight,
            successContainer = SuccessContainerLight,
            isDark = false,
        )
    }

    CompositionLocalProvider(
        LocalNeuronColors provides extendedColors,
        LocalUiDensity provides effectiveConfig.density,
        LocalBubbleStyle provides effectiveConfig.bubbleStyle,
        LocalFontScale provides effectiveConfig.fontScale,
        LocalThemeConfig provides effectiveConfig,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = shapes,
            content = content,
        )
    }
}
