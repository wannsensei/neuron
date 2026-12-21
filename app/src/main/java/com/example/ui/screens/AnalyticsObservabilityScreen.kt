package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.feature.AnalyticsAggregator
import com.example.feature.AnalyticsRange
import com.example.feature.ManageRoute
import com.example.feature.ModelUsageBreakdown
import com.example.feature.NeuronViewModel
import com.example.feature.clearLogs
import com.example.ui.components.NeuronCard
import com.example.ui.components.NeuronEmptyState
import com.example.ui.components.NeuronStatusPill
import com.example.ui.theme.LocalNeuronColors
import com.example.ui.theme.MonoCodeStyle

@Composable
fun ObservabilityScreen(viewModel: NeuronViewModel) {
    val logs by viewModel.requestLogs.collectAsStateWithLifecycle()
    val usage by viewModel.usageRecords.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val ext = LocalNeuronColors.current

    var selectedRange by remember { mutableStateOf(AnalyticsRange.ALL) }
    var selectedCategory by remember { mutableStateOf("ALL") }

    val snapshot = remember(usage, selectedRange) {
        AnalyticsAggregator.compute(usage, selectedRange)
    }
    val logCategories = remember(logs) {
        listOf("ALL") + logs.map { it.category }.distinct().sorted()
    }
    val filteredLogs = remember(logs, selectedCategory) {
        if (selectedCategory == "ALL") logs else logs.filter { it.category == selectedCategory }
    }
    val successRatePct = remember(logs) {
        if (logs.isEmpty()) 0 else (logs.count { it.status == "SUCCESS" } * 100) / logs.size
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            ManageSubTopBar(
                title = stringResource(R.string.manage_observability),
                onBack = { viewModel.openManageRoute(ManageRoute.DASHBOARD) },
                trailing = {
                    Row {
                        IconButton(onClick = {
                            val dump = logs.joinToString("\n") {
                                "[${it.category}] ${it.providerName} ${it.status} ${it.latencyMs}ms ${it.redactedMessage}"
                            }
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("NEURON Logs", dump))
                            viewModel.notify("Redacted diagnostics copied.")
                        }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Export redacted")
                        }
                        IconButton(onClick = { viewModel.clearLogs() }) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear logs")
                        }
                    }
                },
            )
            // Time range filter chips
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    AnalyticsRange.TODAY to stringResource(R.string.analytics_today),
                    AnalyticsRange.WEEK to stringResource(R.string.analytics_7d),
                    AnalyticsRange.ALL to stringResource(R.string.analytics_all),
                ).forEach { (range, label) ->
                    FilterChip(
                        selected = selectedRange == range,
                        onClick = { selectedRange = range },
                        label = { Text(label) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("analytics_range_${range.name.lowercase()}"),
                    )
                }
            }
        }

        // KPI Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AnalyticsKpiCard(
                        label = stringResource(R.string.analytics_total_tokens),
                        value = formatCompactNumber(snapshot.totalTokens),
                        sub = "${formatCompactNumber(snapshot.totalInputTokens)} in · ${formatCompactNumber(snapshot.totalOutputTokens)} out",
                        modifier = Modifier.weight(1f),
                    )
                    AnalyticsKpiCard(
                        label = stringResource(R.string.analytics_est_cost),
                        value = "$${"%.4f".format(snapshot.totalEstimatedCostUsd)}",
                        sub = "${snapshot.requestCount} req · ${snapshot.estimatedTokenRequests} est.",
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AnalyticsKpiCard(
                        label = stringResource(R.string.analytics_avg_latency),
                        value = "${snapshot.avgLatencyMs}ms",
                        sub = "max ${snapshot.maxLatencyMs}ms",
                        modifier = Modifier.weight(1f),
                    )
                    AnalyticsKpiCard(
                        label = stringResource(R.string.analytics_success_rate),
                        value = "$successRatePct%",
                        sub = "${logs.count { it.status == "SUCCESS" }}/${logs.size} logs",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Canvas Bar Chart Breakdown per Model
        item {
            NeuronCard {
                Text(stringResource(R.string.analytics_model_breakdown), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                if (snapshot.breakdown.isEmpty()) {
                    Text(
                        stringResource(R.string.analytics_empty_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    ModelUsageBarChart(breakdown = snapshot.breakdown.take(6))
                }
            }
        }

        // Request logs header & category filters
        item {
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.analytics_logs_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                logCategories.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }

        if (filteredLogs.isEmpty()) {
            item {
                NeuronEmptyState(
                    icon = Icons.Rounded.Analytics,
                    title = "No request logs",
                    description = "API tests, model discovery, chat streams, and MCP calls will appear here with secrets automatically redacted.",
                )
            }
        } else {
            items(filteredLogs, key = { it.id }) { log ->
                NeuronCard {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        NeuronStatusPill(log.category)
                        NeuronStatusPill(
                            label = log.status,
                            containerColor = when (log.status) {
                                "SUCCESS" -> ext.successContainer
                                "FAILED" -> MaterialTheme.colorScheme.errorContainer
                                else -> MaterialTheme.colorScheme.secondaryContainer
                            },
                            contentColor = when (log.status) {
                                "SUCCESS" -> ext.success
                                "FAILED" -> MaterialTheme.colorScheme.onErrorContainer
                                else -> MaterialTheme.colorScheme.onSecondaryContainer
                            },
                        )
                        NeuronStatusPill("${log.latencyMs}ms")
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("${log.providerName} ${log.modelName.orEmpty()}", style = MaterialTheme.typography.titleSmall)
                    Text(log.redactedMessage, style = MonoCodeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun AnalyticsKpiCard(
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier,
) {
    NeuronCard(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        Text(sub, style = MonoCodeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ModelUsageBarChart(breakdown: List<ModelUsageBreakdown>) {
    val maxTokens = breakdown.maxOfOrNull { it.totalTokens }?.coerceAtLeast(1) ?: 1
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val secondaryColor = MaterialTheme.colorScheme.tertiary

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        breakdown.forEach { item ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        item.label,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${formatCompactNumber(item.totalTokens)} tok · ${item.avgLatencyMs}ms",
                        style = MonoCodeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Canvas(modifier = Modifier.fillMaxWidth().height(10.dp)) {
                    val corner = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                    drawRoundRect(color = trackColor, size = size, cornerRadius = corner)
                    val totalRatio = (item.totalTokens.toFloat() / maxTokens).coerceIn(0.02f, 1f)
                    val totalWidth = size.width * totalRatio
                    val inRatio = if (item.totalTokens > 0) item.inputTokens.toFloat() / item.totalTokens else 0.5f
                    val inWidth = totalWidth * inRatio
                    // Input tokens bar
                    drawRoundRect(
                        color = primaryColor,
                        topLeft = Offset.Zero,
                        size = Size(inWidth.coerceAtLeast(4f), size.height),
                        cornerRadius = corner,
                    )
                    // Output tokens stacked bar
                    if (totalWidth > inWidth) {
                        drawRoundRect(
                            color = secondaryColor,
                            topLeft = Offset(inWidth, 0f),
                            size = Size(totalWidth - inWidth, size.height),
                            cornerRadius = corner,
                        )
                    }
                }
                Text(
                    "${item.requestCount} req · est. $${"%.4f".format(item.estimatedCostUsd)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("■ Input tokens", style = MaterialTheme.typography.labelSmall, color = primaryColor)
            Text("■ Output tokens", style = MaterialTheme.typography.labelSmall, color = secondaryColor)
        }
    }
}

private fun formatCompactNumber(value: Int): String {
    return when {
        value >= 1_000_000 -> "${"%.1f".format(value / 1_000_000.0)}M"
        value >= 1_000 -> "${"%.1f".format(value / 1_000.0)}k"
        else -> value.toString()
    }
}
