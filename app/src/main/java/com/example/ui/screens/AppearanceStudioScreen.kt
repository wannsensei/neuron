package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.feature.AppLanguage
import com.example.feature.ManageRoute
import com.example.feature.NeuronViewModel
import com.example.ui.components.NeuronCard
import com.example.ui.components.NeuronStatusPill
import com.example.ui.theme.*
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun AppearanceScreen(viewModel: NeuronViewModel) {
    val cfg by viewModel.themeConfig.collectAsStateWithLifecycle()
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    var hexInput by remember(cfg.customAccentHex) {
        mutableStateOf(cfg.customAccentHex ?: "")
    }
    val hexValid = hexInput.isBlank() || NeuronThemeConfig.isValidHex(hexInput)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ManageSubTopBar(
            title = stringResource(R.string.manage_appearance),
            onBack = { viewModel.openManageRoute(ManageRoute.DASHBOARD) },
            trailing = {
                TextButton(
                    onClick = {
                        viewModel.resetThemeDefaults()
                        hexInput = ""
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("theme_reset_button"),
                ) {
                    Text(stringResource(R.string.theme_reset))
                }
            },
        )

        // Live Mini-Workspace Preview Card
        LiveThemePreviewCard(cfg)

        // Theme Mode & AMOLED True Black
        NeuronCard(modifier = Modifier.testTag("theme_mode_card")) {
            Text(stringResource(R.string.theme_mode_title), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ThemeMode.entries.forEach { m ->
                    val icon = when (m) {
                        ThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                        ThemeMode.LIGHT -> Icons.Rounded.LightMode
                        ThemeMode.DARK -> Icons.Rounded.DarkMode
                    }
                    FilterChip(
                        selected = cfg.themeMode == m,
                        onClick = { viewModel.updateThemeConfig { it.copy(themeMode = m) } },
                        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(m.name.lowercase(Locale.US).replaceFirstChar { it.uppercase() }) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("theme_mode_${m.name.lowercase()}"),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.theme_amoled_title), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        stringResource(R.string.theme_amoled_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = cfg.amoledDark,
                    onCheckedChange = { enabled ->
                        viewModel.updateThemeConfig { it.copy(amoledDark = enabled) }
                    },
                    modifier = Modifier.testTag("theme_amoled_switch"),
                )
            }
        }

        // Curated Editorial Accent Presets
        NeuronCard(modifier = Modifier.testTag("theme_accent_card")) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.theme_accent_title), style = MaterialTheme.typography.titleSmall)
                if (cfg.customAccentHex != null) {
                    NeuronStatusPill(label = "Custom ${cfg.customAccentHex}")
                } else {
                    NeuronStatusPill(label = cfg.accentPreset.displayName)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AccentPreset.entries.forEach { preset ->
                    val swatch = Color(preset.swatchHex)
                    val selected = cfg.customAccentHex == null && cfg.accentPreset == preset
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .clickable {
                                hexInput = ""
                                viewModel.updateThemeConfig {
                                    it.copy(accentPreset = preset, customAccentHex = null)
                                }
                            }
                            .padding(4.dp)
                            .testTag("accent_preset_${preset.name.lowercase()}"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(swatch)
                                .then(
                                    if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                    else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = preset.displayName,
                                    tint = NeuronThemeConfig.contrastOnColor(swatch),
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = preset.displayName.substringBefore(' '),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Spacer(Modifier.height(10.dp))

            // Custom Color Swatches + Hex input
            Text(stringResource(R.string.theme_custom_hex_title), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NeuronThemeConfig.quickCustomSwatches.forEach { hex ->
                    val swatch = NeuronThemeConfig.parseColorOrNull(hex) ?: return@forEach
                    val selected = cfg.customAccentHex.equals(hex, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(swatch)
                            .then(
                                if (selected) Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                            )
                            .clickable {
                                hexInput = hex
                                viewModel.updateThemeConfig { it.copy(customAccentHex = hex) }
                            }
                            .testTag("custom_swatch_${hex.removePrefix("#")}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = hex,
                                tint = NeuronThemeConfig.contrastOnColor(swatch),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { raw ->
                        val cleaned = raw.trim().uppercase(Locale.US).take(7)
                        hexInput = cleaned
                        if (NeuronThemeConfig.isValidHex(cleaned)) {
                            viewModel.updateThemeConfig { it.copy(customAccentHex = cleaned) }
                        }
                    },
                    label = { Text("#RRGGBB") },
                    placeholder = { Text("#6366F1") },
                    singleLine = true,
                    isError = !hexValid,
                    supportingText = if (!hexValid) {
                        { Text(stringResource(R.string.theme_custom_hex_error)) }
                    } else null,
                    leadingIcon = {
                        val previewColor = NeuronThemeConfig.parseColorOrNull(hexInput) ?: MaterialTheme.colorScheme.primary
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(previewColor)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                        )
                    },
                    modifier = Modifier.weight(1f).testTag("theme_custom_hex_input"),
                )
                if (cfg.customAccentHex != null) {
                    TextButton(
                        onClick = {
                            hexInput = ""
                            viewModel.updateThemeConfig { it.copy(customAccentHex = null) }
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            }
        }

        // Typography & Font Scale (bundled local TTF fonts)
        NeuronCard(modifier = Modifier.testTag("theme_font_card")) {
            Text(stringResource(R.string.theme_font_title), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppFontFamily.entries.forEach { family ->
                    val selected = cfg.fontFamily == family
                    val fontRes = resolveFontFamily(family)
                    Surface(
                        onClick = { viewModel.updateThemeConfig { it.copy(fontFamily = family) } },
                        shape = MaterialTheme.shapes.medium,
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("theme_font_${family.name.lowercase()}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = family.label,
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = fontRes, fontWeight = FontWeight.SemiBold),
                                )
                                Text(
                                    text = "Aa Bb 0123 · The quick brown fox",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = fontRes),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (selected) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            val pct = (cfg.fontScale * 100f).roundToInt()
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.theme_font_scale_title), style = MaterialTheme.typography.labelLarge)
                Text("$pct%", style = MonoCodeStyle, color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = cfg.fontScale,
                onValueChange = { s ->
                    val snapped = ((s * 20f).roundToInt() / 20f).coerceIn(0.85f, 1.30f)
                    viewModel.updateThemeConfig { it.copy(fontScale = snapped) }
                },
                valueRange = 0.85f..1.30f,
                modifier = Modifier.testTag("theme_font_scale_slider"),
            )
        }

        // Corners, Bubble Style & Layout Density
        NeuronCard(modifier = Modifier.testTag("theme_geometry_card")) {
            Text(stringResource(R.string.theme_corners_title), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CornerStyle.entries.forEach { corner ->
                    FilterChip(
                        selected = cfg.cornerStyle == corner,
                        onClick = { viewModel.updateThemeConfig { it.copy(cornerStyle = corner) } },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .border(
                                        1.5.dp,
                                        if (cfg.cornerStyle == corner) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        RoundedCornerShape((corner.smallDp / 3).coerceAtLeast(1).dp),
                                    ),
                            )
                        },
                        label = { Text(corner.label) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("theme_corner_${corner.name.lowercase()}"),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.theme_bubble_title), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BubbleStyle.entries.forEach { style ->
                    FilterChip(
                        selected = cfg.bubbleStyle == style,
                        onClick = { viewModel.updateThemeConfig { it.copy(bubbleStyle = style) } },
                        label = { Text(style.label) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("theme_bubble_${style.name.lowercase()}"),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.theme_density_title), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                UiDensity.entries.forEach { d ->
                    FilterChip(
                        selected = cfg.density == d,
                        onClick = { viewModel.updateThemeConfig { it.copy(density = d) } },
                        label = { Text(d.name.lowercase(Locale.US).replaceFirstChar { it.uppercase() }) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("theme_density_${d.name.lowercase()}"),
                    )
                }
            }
        }

        // Language picker (preserves existing testTags)
        NeuronCard(modifier = Modifier.testTag("language_picker_card")) {
            Text(stringResource(R.string.manage_language), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = appLanguage == AppLanguage.SYSTEM,
                    onClick = { viewModel.setAppLanguage(AppLanguage.SYSTEM) },
                    label = { Text(stringResource(R.string.lang_system)) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("lang_chip_system"),
                )
                FilterChip(
                    selected = appLanguage == AppLanguage.INDONESIAN,
                    onClick = { viewModel.setAppLanguage(AppLanguage.INDONESIAN) },
                    label = { Text(stringResource(R.string.lang_id)) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("lang_chip_id"),
                )
                FilterChip(
                    selected = appLanguage == AppLanguage.ENGLISH,
                    onClick = { viewModel.setAppLanguage(AppLanguage.ENGLISH) },
                    label = { Text(stringResource(R.string.lang_en)) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("lang_chip_en"),
                )
            }
        }
    }
}

@Composable
private fun LiveThemePreviewCard(cfg: NeuronThemeConfig) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("theme_live_preview_card"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text(
                        stringResource(R.string.theme_preview_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    "${cfg.fontFamily.label} · ${(cfg.fontScale * 100f).roundToInt()}%",
                    style = MonoCodeStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Mini user bubble
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f),
                ) {
                    Text(
                        "Buatkan komponen card modern",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }

            // Mini assistant editorial block
            val assistantBg = when (cfg.bubbleStyle) {
                BubbleStyle.EDITORIAL_FLAT -> Color.Transparent
                BubbleStyle.TINTED_SOFT -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                BubbleStyle.OUTLINED_CARD -> MaterialTheme.colorScheme.surface
            }
            val assistantBorder = if (cfg.bubbleStyle == BubbleStyle.OUTLINED_CARD) {
                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            } else null

            Surface(
                shape = MaterialTheme.shapes.large,
                color = assistantBg,
                border = assistantBorder,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(if (cfg.bubbleStyle == BubbleStyle.EDITORIAL_FLAT) 2.dp else 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Icons.Rounded.Psychology, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("Thought for 1.8s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text(
                        "Siap! Ini pratinjau langsung tipografi, warna aksen, dan gaya gelembung obrolan kamu.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.primary,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
                                Text("Run HTML", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                        Text(
                            "index.html · 42 lines",
                            style = MonoCodeStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
