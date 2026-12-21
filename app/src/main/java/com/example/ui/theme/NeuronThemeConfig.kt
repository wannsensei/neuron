package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import org.json.JSONObject

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class AccentPreset(
    val displayName: String,
    val swatchHex: Long,
) {
    TEAL("Teal", 0xFF0F766E),
    COBALT("Cobalt", 0xFF1D4ED8),
    TERRACOTTA("Terracotta", 0xFFC2410C),
    INDIGO("Indigo", 0xFF4338CA),
    ROSE("Rose Slate", 0xFFBE123C),
    FOREST("Forest", 0xFF15803D),
    SAGE("Sage", 0xFF4D7C0F),
    GRAPHITE("Graphite", 0xFF334155),
}

enum class UiDensity { SPACIOUS, COMFORTABLE, COMPACT }

enum class AppFontFamily(val label: String) {
    PLUS_JAKARTA("Jakarta Sans"),
    SPACE_GROTESK("Space Grotesk"),
    NEWSREADER("Newsreader Serif"),
}

enum class CornerStyle(
    val label: String,
    val smallDp: Int,
    val mediumDp: Int,
    val largeDp: Int,
    val extraLargeDp: Int,
) {
    SHARP("Sharp", 4, 6, 8, 12),
    BALANCED("Balanced", 10, 14, 18, 24),
    ROUNDED("Rounded", 14, 20, 26, 32),
    PILL("Soft Pill", 18, 24, 30, 36),
}

enum class BubbleStyle(val label: String) {
    EDITORIAL_FLAT("Editorial"),
    TINTED_SOFT("Tinted Soft"),
    OUTLINED_CARD("Outlined"),
}

data class NeuronThemeConfig(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val amoledDark: Boolean = false,
    val accentPreset: AccentPreset = AccentPreset.TEAL,
    val customAccentHex: String? = null,
    val fontFamily: AppFontFamily = AppFontFamily.PLUS_JAKARTA,
    val fontScale: Float = 1.0f,
    val density: UiDensity = UiDensity.COMFORTABLE,
    val cornerStyle: CornerStyle = CornerStyle.BALANCED,
    val bubbleStyle: BubbleStyle = BubbleStyle.EDITORIAL_FLAT,
) {
    companion object {
        const val SETTINGS_KEY = "neuron_theme_config_v1"

        val quickCustomSwatches: List<String> = listOf(
            "#0F766E", "#0284C7", "#4F46E5", "#7C3AED",
            "#DB2777", "#DC2626", "#EA580C", "#CA8A04",
            "#16A34A", "#475569",
        )

        fun encode(cfg: NeuronThemeConfig): String {
            return JSONObject()
                .put("themeMode", cfg.themeMode.name)
                .put("amoledDark", cfg.amoledDark)
                .put("accentPreset", cfg.accentPreset.name)
                .put("customAccentHex", cfg.customAccentHex ?: "")
                .put("fontFamily", cfg.fontFamily.name)
                .put("fontScale", cfg.fontScale.toDouble())
                .put("density", cfg.density.name)
                .put("cornerStyle", cfg.cornerStyle.name)
                .put("bubbleStyle", cfg.bubbleStyle.name)
                .toString()
        }

        fun decode(
            raw: String?,
            legacyMode: String? = null,
            legacyAccent: String? = null,
            legacyDensity: String? = null,
        ): NeuronThemeConfig {
            if (!raw.isNullOrBlank()) {
                runCatching {
                    val o = JSONObject(raw)
                    val mode = runCatching { ThemeMode.valueOf(o.optString("themeMode")) }.getOrDefault(ThemeMode.SYSTEM)
                    val accent = runCatching { AccentPreset.valueOf(o.optString("accentPreset")) }.getOrDefault(AccentPreset.TEAL)
                    val font = runCatching { AppFontFamily.valueOf(o.optString("fontFamily")) }.getOrDefault(AppFontFamily.PLUS_JAKARTA)
                    val density = runCatching { UiDensity.valueOf(o.optString("density")) }.getOrDefault(UiDensity.COMFORTABLE)
                    val corner = runCatching { CornerStyle.valueOf(o.optString("cornerStyle")) }.getOrDefault(CornerStyle.BALANCED)
                    val bubble = runCatching { BubbleStyle.valueOf(o.optString("bubbleStyle")) }.getOrDefault(BubbleStyle.EDITORIAL_FLAT)
                    val customHex = o.optString("customAccentHex").takeIf { isValidHex(it) }
                    val scale = o.optDouble("fontScale", 1.0).toFloat().coerceIn(0.85f, 1.30f)
                    return NeuronThemeConfig(
                        themeMode = mode,
                        amoledDark = o.optBoolean("amoledDark", false),
                        accentPreset = accent,
                        customAccentHex = customHex,
                        fontFamily = font,
                        fontScale = scale,
                        density = density,
                        cornerStyle = corner,
                        bubbleStyle = bubble,
                    )
                }
            }
            return NeuronThemeConfig(
                themeMode = runCatching { ThemeMode.valueOf(legacyMode.orEmpty()) }.getOrDefault(ThemeMode.SYSTEM),
                accentPreset = runCatching { AccentPreset.valueOf(legacyAccent.orEmpty()) }.getOrDefault(AccentPreset.TEAL),
                density = runCatching { UiDensity.valueOf(legacyDensity.orEmpty()) }.getOrDefault(UiDensity.COMFORTABLE),
            )
        }

        fun isValidHex(hex: String?): Boolean {
            if (hex.isNullOrBlank()) return false
            val cleaned = hex.trim()
            return Regex("^#[0-9A-Fa-f]{6}$").matches(cleaned)
        }

        fun parseColorOrNull(hex: String?): Color? {
            if (!isValidHex(hex)) return null
            return runCatching {
                val rgb = hex!!.trim().removePrefix("#").toLong(16)
                Color(0xFF000000L or rgb)
            }.getOrNull()
        }

        fun contrastOnColor(bg: Color): Color {
            // Relative luminance (WCAG approximation)
            val lum = 0.2126f * bg.red + 0.7152f * bg.green + 0.0722f * bg.blue
            return if (lum > 0.52f) Color(0xFF0F172A) else Color(0xFFFFFFFF)
        }

        fun colorToHex(color: Color): String {
            val r = (color.red * 255f).toInt().coerceIn(0, 255)
            val g = (color.green * 255f).toInt().coerceIn(0, 255)
            val b = (color.blue * 255f).toInt().coerceIn(0, 255)
            return String.format("#%02X%02X%02X", r, g, b)
        }

        fun deriveContainerColor(primary: Color, isDark: Boolean): Color {
            return if (isDark) {
                Color(
                    red = (primary.red * 0.28f + 0.06f).coerceIn(0f, 1f),
                    green = (primary.green * 0.28f + 0.08f).coerceIn(0f, 1f),
                    blue = (primary.blue * 0.28f + 0.10f).coerceIn(0f, 1f),
                    alpha = 1f,
                )
            } else {
                Color(
                    red = (primary.red * 0.16f + 0.84f).coerceIn(0f, 1f),
                    green = (primary.green * 0.16f + 0.84f).coerceIn(0f, 1f),
                    blue = (primary.blue * 0.16f + 0.84f).coerceIn(0f, 1f),
                    alpha = 1f,
                )
            }
        }
    }
}
