package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.database.AIModelEntity
import com.example.core.database.ProviderEntity
import com.example.feature.PromptTemplate
import com.example.ui.components.NeuronCard
import com.example.ui.components.NeuronEmptyState
import com.example.ui.components.NeuronStatusPill
import com.example.ui.theme.MonoCodeStyle

internal fun putPlainClip(ctx: Context, body: String) {
    val svc = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    svc?.setPrimaryClip(ClipData.newPlainText("chat", body))
}

internal fun launchMarkdownShare(ctx: Context, title: String, body: String) {
    val share = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, body)
    }
    runCatching {
        val chooser = Intent.createChooser(share, ctx.getString(R.string.chat_export_markdown))
        ctx.startActivity(chooser)
    }
}

@Composable
internal fun BranchPagerBar(
    current: Int,
    total: Int,
    onStep: (Int) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.testTag("branch_pager"),
    ) {
        IconButton(
            onClick = { onStep(-1) },
            enabled = current > 0,
            modifier = Modifier.testTag("branch_prev"),
        ) {
            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous", modifier = Modifier.size(18.dp))
        }
        Text(
            text = "${current + 1}/$total",
            style = MonoCodeStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        IconButton(
            onClick = { onStep(1) },
            enabled = current < total - 1,
            modifier = Modifier.testTag("branch_next"),
        ) {
            Icon(Icons.Rounded.ChevronRight, contentDescription = "Next", modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun VoiceCaptureBanner(
    transcript: String,
    onFinish: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.secondaryContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("voice_banner"),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = colors.onSecondaryContainer, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.chat_voice_listening), style = MaterialTheme.typography.labelMedium, color = colors.onSecondaryContainer)
                if (transcript.isNotBlank()) {
                    Text(transcript, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, color = colors.onSecondaryContainer)
                }
            }
            IconButton(onClick = onFinish, modifier = Modifier.testTag("voice_stop")) {
                Icon(Icons.Rounded.Stop, contentDescription = stringResource(R.string.action_cancel), tint = colors.onSecondaryContainer)
            }
        }
    }
}

@Composable
internal fun CommandSuggestionCard(
    items: List<PromptTemplate>,
    onSelect: (PromptTemplate) -> Unit,
    onOpenLibrary: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.surface,
        tonalElevation = 2.dp,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("slash_suggestions"),
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                    Text(stringResource(R.string.manage_prompts), style = MaterialTheme.typography.labelMedium, color = colors.primary)
                }
                TextButton(onClick = onOpenLibrary, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Kelola")
                }
            }
            HorizontalDivider()
            items.take(4).forEach { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { onSelect(entry) }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("slash_${entry.command}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("/${entry.command}", style = MonoCodeStyle, color = colors.primary)
                    Text(
                        entry.title,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

internal fun filterAndGroupModels(
    models: List<AIModelEntity>,
    providers: List<ProviderEntity>,
    query: String,
    selectedProviderId: String?,
): Map<String, List<AIModelEntity>> {
    val providerById = providers.associateBy { it.id }
    val q = query.trim()
    return models
        .filter { m ->
            val matchesProvider = selectedProviderId == null || m.providerId == selectedProviderId
            val provName = providerById[m.providerId]?.name.orEmpty()
            val matchesQuery = q.isEmpty() ||
                m.displayName.contains(q, ignoreCase = true) ||
                m.externalId.contains(q, ignoreCase = true) ||
                provName.contains(q, ignoreCase = true)
            matchesProvider && matchesQuery
        }
        .sortedWith(compareByDescending<AIModelEntity> { it.isDefaultChat }.thenBy { it.displayName.lowercase() })
        .groupBy { m -> providerById[m.providerId]?.name ?: m.runtimeKind }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModelSelectorBottomSheet(
    models: List<AIModelEntity>,
    providers: List<ProviderEntity>,
    selectedModelId: String?,
    onSelectModel: (AIModelEntity) -> Unit,
    onSetDefaultModel: (AIModelEntity) -> Unit,
    onOpenProviders: () -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var filterProviderId by remember { mutableStateOf<String?>(null) }

    val availableProviders = remember(models, providers) {
        val activeIds = models.map { it.providerId }.toSet()
        providers.filter { it.id in activeIds }
    }

    val grouped by remember(models, providers, query, filterProviderId) {
        derivedStateOf { filterAndGroupModels(models, providers, query, filterProviderId) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("model_selector_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.chat_select_model), style = MaterialTheme.typography.titleLarge)
                TextButton(
                    onClick = {
                        onDismiss()
                        onOpenProviders()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.Hub, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.action_configure_provider))
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.model_picker_search_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth().testTag("model_picker_search_input"),
            )

            if (availableProviders.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = filterProviderId == null,
                        onClick = { filterProviderId = null },
                        label = { Text(stringResource(R.string.model_picker_all_providers)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    availableProviders.forEach { prov ->
                        FilterChip(
                            selected = filterProviderId == prov.id,
                            onClick = { filterProviderId = if (filterProviderId == prov.id) null else prov.id },
                            label = { Text(prov.name) },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("model_filter_provider_${prov.id}"),
                        )
                    }
                }
            }

            if (models.isEmpty()) {
                NeuronEmptyState(
                    icon = Icons.Rounded.Tune,
                    title = stringResource(R.string.chat_no_model_banner_title),
                    description = stringResource(R.string.chat_no_model_banner_body),
                    actionLabel = stringResource(R.string.action_configure_provider),
                    onAction = {
                        onDismiss()
                        onOpenProviders()
                    },
                    testTag = "model_picker_empty_action",
                )
            } else if (grouped.isEmpty()) {
                NeuronEmptyState(
                    icon = Icons.Rounded.SearchOff,
                    title = stringResource(R.string.model_picker_no_match_title),
                    description = stringResource(R.string.model_picker_no_match_body),
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.weight(1f, fill = false),
                ) {
                    grouped.forEach { (providerName, list) ->
                        item(key = "header_$providerName") {
                            Text(
                                text = "$providerName (${list.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 6.dp, start = 4.dp),
                            )
                        }
                        items(list, key = { it.id }) { m ->
                            val isSelected = m.id == selectedModelId
                            NeuronCard(
                                onClick = {
                                    onSelectModel(m)
                                    onDismiss()
                                },
                                modifier = Modifier.testTag("model_option_${m.id}"),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = m.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = m.externalId,
                                            style = MonoCodeStyle,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                    ) {
                                        NeuronStatusPill(if (m.runtimeKind == "LOCAL_GGUF") "Local" else "Cloud")
                                        if (m.isDefaultChat) {
                                            NeuronStatusPill(
                                                "DEFAULT",
                                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            )
                                        }
                                        if (m.supportsVision == "SUPPORTED") NeuronStatusPill("Vision")
                                        if (m.supportsTools == "SUPPORTED") NeuronStatusPill("Tools")
                                    }
                                    if (!m.isDefaultChat) {
                                        TextButton(
                                            onClick = { onSetDefaultModel(m) },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                        ) {
                                            Text(stringResource(R.string.model_set_default))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
