package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.feature.MainTab
import kotlin.math.roundToInt

@Stable
class SpotlightRegistry {
    val targets = mutableStateMapOf<String, Rect>()

    fun register(key: String, bounds: Rect) {
        if (bounds.width > 0f && bounds.height > 0f) {
            targets[key] = bounds
        }
    }
}

val LocalSpotlightRegistry = compositionLocalOf<SpotlightRegistry?> { null }

fun Modifier.spotlightTarget(key: String): Modifier = composed {
    val registry = LocalSpotlightRegistry.current
    if (registry == null) {
        this
    } else {
        this.onGloballyPositioned { coords ->
            if (coords.isAttached) {
                registry.register(key, coords.boundsInRoot())
            }
        }
    }
}

data class SpotlightStep(
    val targetKey: String,
    val tab: MainTab,
    val icon: ImageVector,
    val titleEn: String,
    val titleId: String,
    val bodyEn: String,
    val bodyId: String,
)

object NeuronSpotlightCatalog {
    val steps = listOf(
        SpotlightStep(
            targetKey = "new_chat_fab",
            tab = MainTab.CHAT,
            icon = Icons.Rounded.AddComment,
            titleEn = "Start a New Chat Here",
            titleId = "Mulai Obrolan Baru di Sini",
            bodyEn = "Tap this button anytime to start a conversation, switch AI models quickly from the chat header, dictate by voice, or listen to replies.",
            bodyId = "Tekan tombol ini kapan saja untuk membuat percakapan baru, ganti model AI langsung dari header chat, dikte suara, atau dengarkan jawaban AI.",
        ),
        SpotlightStep(
            targetKey = "chat_open_teams_button",
            tab = MainTab.CHAT,
            icon = Icons.Rounded.Groups,
            titleEn = "Multi-Agent Teams",
            titleId = "Tim Multi-Agent",
            bodyEn = "Open collaborative teams where Planner, Researcher, and Reviewer work together in Pipeline, Roundtable, or Coordinator mode.",
            bodyId = "Buka ruang kolaborasi tempat beberapa peran AI bekerja sama dalam mode Pipeline, Roundtable, atau Coordinator.",
        ),
        SpotlightStep(
            targetKey = "nav_knowledge",
            tab = MainTab.KNOWLEDGE,
            icon = Icons.Rounded.MenuBook,
            titleEn = "Local Knowledge (RAG)",
            titleId = "Pengetahuan Lokal (RAG)",
            bodyEn = "Import TXT, Markdown, DOCX, or text-layer PDFs via Android's safe file picker for grounded citations.",
            bodyId = "Impor dokumen TXT, Markdown, DOCX, atau PDF teks lewat pemilih berkas Android yang aman untuk jawaban berbasis sitasi.",
        ),
        SpotlightStep(
            targetKey = "nav_agents",
            tab = MainTab.AGENTS,
            icon = Icons.Rounded.SmartToy,
            titleEn = "Custom Agents & Tools",
            titleId = "Agen Kustom & Alat",
            bodyEn = "Create specialized AI personas with custom instructions, linked knowledge bases, and least-privilege tool permissions.",
            bodyId = "Buat asisten khusus dengan instruksi sistem, basis pengetahuan terlampir, serta izin alat yang terkontrol.",
        ),
        SpotlightStep(
            targetKey = "nav_workflows",
            tab = MainTab.WORKFLOWS,
            icon = Icons.Rounded.AccountTree,
            titleEn = "Automated Workflows",
            titleId = "Alur Kerja Otomatis",
            bodyEn = "Chain tools, RAG lookups, and conditions into repeatable steps—plus optional background WorkManager schedules.",
            bodyId = "Rangkai alat, pencarian RAG, dan kondisi logika menjadi otomasi bertahap—lengkap dengan jadwal latar belakang opsional.",
        ),
        SpotlightStep(
            targetKey = "nav_manage",
            tab = MainTab.MANAGE,
            icon = Icons.Rounded.Tune,
            titleEn = "BYOK Providers, Voice & Backup",
            titleId = "Provider BYOK, Suara & Cadangan",
            bodyEn = "Connect your own API keys (or local GGUF), adjust TTS & language, create encrypted backups, and replay this tour anytime in FAQ & Help.",
            bodyId = "Atur kunci API milikmu (atau model GGUF lokal), ubah bahasa, buat cadangan terenkripsi, dan ulangi panduan ini kapan saja di FAQ & Bantuan.",
        ),
    )
}

@Composable
fun SpotlightCoachOverlay(
    registry: SpotlightRegistry,
    isIndonesian: Boolean,
    onNavigateTab: (MainTab) -> Unit,
    onFinish: () -> Unit,
) {
    val steps = NeuronSpotlightCatalog.steps
    var stepIndex by remember { mutableIntStateOf(0) }
    val current = steps[stepIndex]

    LaunchedEffect(stepIndex) {
        onNavigateTab(current.tab)
    }

    val targetRect = registry.targets[current.targetKey]
    val primaryColor = MaterialTheme.colorScheme.primary
    val infiniteTransition = rememberInfiniteTransition(label = "spotlight_pulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse_alpha",
    )

    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(stepIndex) {
                detectTapGestures { /* Consume background touches during spotlight */ }
            }
            .testTag("spotlight_coach_overlay"),
    ) {
        val screenWidthPx = with(density) { maxWidth.toPx() }
        val screenHeightPx = with(density) { maxHeight.toPx() }
        val padPx = with(density) { 8.dp.toPx() }
        val cornerPx = with(density) { 18.dp.toPx() }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen),
        ) {
            drawRect(color = Color.Black.copy(alpha = 0.74f))
            if (targetRect != null && targetRect.width > 0f && targetRect.height > 0f) {
                val left = (targetRect.left - padPx).coerceAtLeast(0f)
                val top = (targetRect.top - padPx).coerceAtLeast(0f)
                val right = (targetRect.right + padPx).coerceAtMost(screenWidthPx)
                val bottom = (targetRect.bottom + padPx).coerceAtMost(screenHeightPx)
                val w = (right - left).coerceAtLeast(0f)
                val h = (bottom - top).coerceAtLeast(0f)
                drawRoundRect(
                    color = Color.Transparent,
                    topLeft = Offset(left, top),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                    blendMode = BlendMode.Clear,
                )
                drawRoundRect(
                    color = primaryColor.copy(alpha = pulse),
                    topLeft = Offset(left, top),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                    style = Stroke(width = 3.dp.toPx()),
                )
            }
        }

        // Smart placement: place tooltip in upper or lower half opposite to targetRect
        val placeAbove = targetRect != null && targetRect.center.y > screenHeightPx * 0.52f
        val horizontalMargin = 18.dp
        val yOffsetPx = if (targetRect != null && targetRect.height > 0f) {
            if (placeAbove) {
                (targetRect.top - with(density) { 260.dp.toPx() }).coerceAtLeast(with(density) { 48.dp.toPx() })
            } else {
                (targetRect.bottom + with(density) { 18.dp.toPx() }).coerceAtMost(screenHeightPx - with(density) { 260.dp.toPx() })
            }
        } else {
            screenHeightPx * 0.30f
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = horizontalMargin),
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp,
                shadowElevation = 10.dp,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .align(Alignment.TopCenter)
                    .offset { IntOffset(0, yOffsetPx.roundToInt()) },
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(current.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${stepIndex + 1} / ${steps.size} · ${stringResource(R.string.tour_title)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = if (isIndonesian) current.titleId else current.titleEn,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    Text(
                        text = if (isIndonesian) current.bodyId else current.bodyEn,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (stepIndex > 0) {
                            TextButton(
                                onClick = { stepIndex-- },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("tour_back_button"),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.action_back))
                            }
                        } else {
                            TextButton(
                                onClick = onFinish,
                                modifier = Modifier.heightIn(min = 48.dp).testTag("tour_skip_button"),
                            ) {
                                Text(stringResource(R.string.tour_skip))
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (stepIndex > 0) {
                                TextButton(
                                    onClick = onFinish,
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("tour_skip_button"),
                                ) {
                                    Text(stringResource(R.string.tour_skip))
                                }
                            }
                            if (stepIndex < steps.lastIndex) {
                                Button(
                                    onClick = { stepIndex++ },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("tour_next_button"),
                                ) {
                                    Text(stringResource(R.string.action_next))
                                    Spacer(Modifier.width(4.dp))
                                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            } else {
                                Button(
                                    onClick = onFinish,
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("tour_finish_button"),
                                ) {
                                    Text(stringResource(R.string.tour_start))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
