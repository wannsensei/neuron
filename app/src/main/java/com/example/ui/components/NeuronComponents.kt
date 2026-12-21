package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.WrapText
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.feature.ArtifactSupport
import com.example.ui.theme.LocalNeuronColors
import com.example.ui.theme.MonoCodeStyle
import java.util.Locale

@Composable
fun NeuronStatusPill(
    label: String,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun NeuronEmptyState(
    icon: ImageVector,
    title: String,
    description: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    testTag: String = "empty_state_action",
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            modifier = Modifier.size(64.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.widthIn(max = 360.dp),
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onAction,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(testTag),
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun NeuronCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = border,
        ) {
            Column(modifier = Modifier.padding(16.dp), content = content)
        }
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = border,
        ) {
            Column(modifier = Modifier.padding(16.dp), content = content)
        }
    }
}

@Composable
fun NeuronBanner(
    icon: ImageVector,
    title: String,
    body: String,
    isWarning: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val ext = LocalNeuronColors.current
    val bg = if (isWarning) ext.warningContainer else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
    val fg = if (isWarning) ext.warning else MaterialTheme.colorScheme.primary
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = bg,
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp).padding(top = 2.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * Rich ChatGPT/Claude-style Markdown renderer supporting nested bold/italic/strike, inline code,
 * headings, nested bullet/task/numbered lists, blockquotes, dividers, tables, auto/markdown HTTPS links,
 * and Editorial code blocks with Wrap, Save, Copy, and Run/Preview Playground actions.
 */
@Composable
fun MarkdownMessageText(
    content: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    onCopied: (String) -> Unit = {},
    onRunCode: ((language: String, code: String) -> Unit)? = null,
    onSaveCode: ((language: String, code: String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val codeBg = MaterialTheme.colorScheme.surfaceVariant
    val primaryColor = MaterialTheme.colorScheme.primary
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val blocks = remember(content) { RichMarkdownParser.parseBlocks(content) }
    val chatBodyStyle = MaterialTheme.typography.bodyMedium

    SelectionContainer {
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            blocks.forEachIndexed { blockIdx, block ->
                when (block) {
                    is MdBlock.CodeBlock -> {
                        EditorialCodeBlockCard(
                            language = block.lang,
                            code = block.code,
                            blockIndex = blockIdx,
                            onCopy = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("code", block.code))
                                onCopied("Code copied")
                            },
                            onRunCode = onRunCode,
                            onSaveCode = onSaveCode,
                        )
                    }

                    is MdBlock.Heading -> {
                        val baseStyle = when (block.level) {
                            1 -> MaterialTheme.typography.titleLarge
                            2 -> MaterialTheme.typography.titleMedium
                            else -> MaterialTheme.typography.titleSmall
                        }.copy(fontWeight = FontWeight.Bold)
                        MdInlineText(
                            spans = block.spans,
                            style = baseStyle,
                            textColor = textColor,
                            codeBg = codeBg,
                            linkColor = primaryColor,
                            onOpenUrl = { openSafeWebLink(context, it) },
                        )
                    }

                    is MdBlock.Paragraph -> {
                        MdInlineText(
                            spans = block.spans,
                            style = chatBodyStyle,
                            textColor = textColor,
                            codeBg = codeBg,
                            linkColor = primaryColor,
                            onOpenUrl = { openSafeWebLink(context, it) },
                        )
                    }

                    is MdBlock.BulletList -> {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            block.items.forEach { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = (4 + item.indentLevel * 14).dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    val bulletSymbol = when {
                                        item.checked == true -> "☑"
                                        item.checked == false -> "☐"
                                        item.indentLevel > 0 -> "◦"
                                        else -> "•"
                                    }
                                    Text(
                                        text = bulletSymbol,
                                        style = chatBodyStyle.copy(fontWeight = FontWeight.Bold),
                                        color = primaryColor,
                                    )
                                    MdInlineText(
                                        spans = item.spans,
                                        style = chatBodyStyle,
                                        textColor = textColor,
                                        codeBg = codeBg,
                                        linkColor = primaryColor,
                                        onOpenUrl = { openSafeWebLink(context, it) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }

                    is MdBlock.OrderedList -> {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            block.items.forEach { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = (4 + item.indentLevel * 14).dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Text(
                                        text = "${item.number}.",
                                        style = chatBodyStyle.copy(fontWeight = FontWeight.Bold),
                                        color = primaryColor,
                                    )
                                    MdInlineText(
                                        spans = item.spans,
                                        style = chatBodyStyle,
                                        textColor = textColor,
                                        codeBg = codeBg,
                                        linkColor = primaryColor,
                                        onOpenUrl = { openSafeWebLink(context, it) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }

                    is MdBlock.Blockquote -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(codeBg.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .heightIn(min = 20.dp)
                                    .background(primaryColor, RoundedCornerShape(999.dp)),
                            )
                            MdInlineText(
                                spans = block.spans,
                                style = chatBodyStyle.copy(fontStyle = FontStyle.Italic),
                                textColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                codeBg = codeBg,
                                linkColor = primaryColor,
                                onOpenUrl = { openSafeWebLink(context, it) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    is MdBlock.Table -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, borderColor),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            ) {
                                Row(
                                    modifier = Modifier.background(codeBg.copy(alpha = 0.7f)),
                                ) {
                                    block.headers.forEach { headerSpans ->
                                        Box(
                                            modifier = Modifier
                                                .widthIn(min = 96.dp, max = 220.dp)
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                        ) {
                                            MdInlineText(
                                                spans = headerSpans,
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontWeight = FontWeight.Bold,
                                                ),
                                                textColor = textColor,
                                                codeBg = codeBg,
                                                linkColor = primaryColor,
                                                onOpenUrl = { openSafeWebLink(context, it) },
                                            )
                                        }
                                    }
                                }
                                HorizontalDivider(color = borderColor)
                                block.rows.forEachIndexed { rowIdx, row ->
                                    Row {
                                        row.forEach { cellSpans ->
                                            Box(
                                                modifier = Modifier
                                                    .widthIn(min = 96.dp, max = 220.dp)
                                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                            ) {
                                                MdInlineText(
                                                    spans = cellSpans,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    textColor = textColor,
                                                    codeBg = codeBg,
                                                    linkColor = primaryColor,
                                                    onOpenUrl = { openSafeWebLink(context, it) },
                                                )
                                            }
                                        }
                                    }
                                    if (rowIdx < block.rows.lastIndex) {
                                        HorizontalDivider(color = borderColor.copy(alpha = 0.6f))
                                    }
                                }
                            }
                        }
                    }

                    MdBlock.Divider -> {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 4.dp),
                            color = borderColor,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MdInlineText(
    spans: List<MdSpan>,
    style: TextStyle,
    textColor: Color,
    codeBg: Color,
    linkColor: Color,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val annotated = remember(spans, codeBg, linkColor, textColor) {
        buildAnnotatedString {
            appendMdSpans(
                spans = spans,
                textColor = textColor,
                codeBg = codeBg,
                linkColor = linkColor,
                onOpenUrl = onOpenUrl,
            )
        }
    }

    Text(
        text = annotated,
        style = style,
        color = textColor,
        modifier = modifier,
    )
}

private fun androidx.compose.ui.text.AnnotatedString.Builder.appendMdSpans(
    spans: List<MdSpan>,
    textColor: Color,
    codeBg: Color,
    linkColor: Color,
    onOpenUrl: (String) -> Unit,
) {
    spans.forEach { span ->
        when (span) {
            is MdSpan.Plain -> append(span.text)
            is MdSpan.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                appendMdSpans(span.children, textColor, codeBg, linkColor, onOpenUrl)
            }
            is MdSpan.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                appendMdSpans(span.children, textColor, codeBg, linkColor, onOpenUrl)
            }
            is MdSpan.BoldItalic -> withStyle(
                SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic),
            ) {
                appendMdSpans(span.children, textColor, codeBg, linkColor, onOpenUrl)
            }
            is MdSpan.Strike -> withStyle(
                SpanStyle(textDecoration = TextDecoration.LineThrough),
            ) {
                appendMdSpans(span.children, textColor, codeBg, linkColor, onOpenUrl)
            }
            is MdSpan.InlineCode -> withStyle(
                SpanStyle(
                    fontFamily = MonoCodeStyle.fontFamily,
                    background = codeBg,
                    color = textColor,
                ),
            ) { append(" ${span.code} ") }
            is MdSpan.SafeLink -> withLink(
                LinkAnnotation.Clickable(
                    tag = span.url,
                    styles = TextLinkStyles(
                        style = SpanStyle(
                            color = linkColor,
                            textDecoration = TextDecoration.Underline,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    ),
                    linkInteractionListener = { onOpenUrl(span.url) },
                ),
            ) {
                appendMdSpans(span.labelSpans, textColor, codeBg, linkColor, onOpenUrl)
            }
        }
    }
}

private fun openSafeWebLink(context: Context, rawUrl: String) {
    if (!RichMarkdownParser.isSafeWebUrl(rawUrl)) return
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl.trim())).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

@Composable
private fun EditorialCodeBlockCard(
    language: String,
    code: String,
    blockIndex: Int,
    onCopy: () -> Unit,
    onRunCode: ((language: String, code: String) -> Unit)?,
    onSaveCode: ((language: String, code: String) -> Unit)?,
) {
    val normLang = remember(language) { ArtifactSupport.normalizeLanguage(language) }
    val isRunnable = remember(normLang) { ArtifactSupport.isRunnableLanguage(normLang) }
    val lineCount = remember(code) { code.lines().size }
    var wrapText by remember { mutableStateOf(false) }

    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val codeBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    val headerBg = MaterialTheme.colorScheme.surfaceVariant

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = codeBg,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("code_block_card_$blockIndex"),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(headerBg)
                    .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        Icons.Rounded.Code,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = normLang.uppercase(Locale.US),
                        style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "$lineCount lines",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isRunnable && onRunCode != null) {
                        FilledTonalButton(
                            onClick = { onRunCode(normLang, code) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .minimumInteractiveComponentSize()
                                .padding(end = 2.dp)
                                .testTag("code_run_button_$blockIndex"),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("Run", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    IconButton(
                        onClick = { wrapText = !wrapText },
                        modifier = Modifier.testTag("code_wrap_button_$blockIndex"),
                    ) {
                        Icon(
                            Icons.Rounded.WrapText,
                            contentDescription = "Toggle line wrap",
                            tint = if (wrapText) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    if (onSaveCode != null) {
                        IconButton(
                            onClick = { onSaveCode(normLang, code) },
                            modifier = Modifier.testTag("code_save_button_$blockIndex"),
                        ) {
                            Icon(
                                Icons.Rounded.Download,
                                contentDescription = "Save code",
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                    IconButton(
                        onClick = onCopy,
                        modifier = Modifier.testTag("code_copy_button_$blockIndex"),
                    ) {
                        Icon(
                            Icons.Rounded.ContentCopy,
                            contentDescription = "Copy code",
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }
            HorizontalDivider(color = borderColor.copy(alpha = 0.6f))
            val textMod = if (wrapText) {
                Modifier.fillMaxWidth().padding(12.dp)
            } else {
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp)
            }
            Text(
                text = code,
                style = MonoCodeStyle,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = textMod,
            )
        }
    }
}


