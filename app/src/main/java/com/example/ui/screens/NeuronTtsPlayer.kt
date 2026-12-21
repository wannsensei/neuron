package com.example.ui.screens

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.database.ProviderEntity
import com.example.core.domain.ProviderType
import com.example.feature.NeuronTtsCodec
import com.example.feature.TtsEngineMode
import com.example.feature.TtsPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

@Stable
internal class NeuronTtsController(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    var activeMessageId by mutableStateOf<String?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isPaused by mutableStateOf(false)
        private set
    var isLoadingCloud by mutableStateOf(false)
        private set
    var activeEngine by mutableStateOf(TtsEngineMode.LOCAL)
        private set
    var speechRate by mutableFloatStateOf(1.0f)
        private set
    var previewLabel by mutableStateOf("")
        private set

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var mediaPlayer: MediaPlayer? = null
    private var cloudJob: Job? = null
    private var activeTempFile: File? = null

    private var chunks: List<String> = emptyList()
    private var chunkIndex: Int = 0
    private var currentUtterancePrefix: String = ""

    init {
        val engine = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault()
                ttsReady = true
            }
        }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                val expectedPrefix = currentUtterancePrefix
                if (utteranceId == null || !utteranceId.startsWith(expectedPrefix)) return
                scope.launch {
                    val finishedIdx = utteranceId.substringAfterLast('_').toIntOrNull()
                    if (finishedIdx != null && finishedIdx + 1 < chunks.size && isPlaying && !isPaused) {
                        chunkIndex = finishedIdx + 1
                        speakCurrentLocalChunk()
                    } else if (finishedIdx != null && finishedIdx + 1 >= chunks.size) {
                        resetState()
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                scope.launch { resetState() }
            }
        })
        tts = engine
    }

    fun speak(
        messageId: String,
        rawMarkdown: String,
        prefs: TtsPrefs,
        requestCloudAudio: suspend (text: String, voice: String, providerId: String?) -> Result<File>,
        onNotice: (String) -> Unit,
    ) {
        if (activeMessageId == messageId && (isPlaying || isPaused || isLoadingCloud)) {
            if (isLoadingCloud) {
                stop()
            } else {
                togglePauseResume()
            }
            return
        }
        stop()

        val clean = NeuronTtsCodec.cleanMarkdownForSpeech(rawMarkdown)
        if (clean.isBlank()) return

        activeMessageId = messageId
        activeEngine = prefs.engineMode
        speechRate = prefs.speechRate
        previewLabel = clean.take(90)

        if (prefs.engineMode == TtsEngineMode.CLOUD_OPENAI) {
            isLoadingCloud = true
            isPlaying = false
            isPaused = false
            cloudJob = scope.launch {
                val res = requestCloudAudio(clean, prefs.cloudVoice, prefs.cloudProviderId)
                isLoadingCloud = false
                res.onSuccess { audioFile ->
                    playCloudFile(audioFile, prefs.speechRate, onNotice)
                }.onFailure { err ->
                    onNotice(err.message ?: context.getString(R.string.tts_cloud_failed))
                    // Graceful local fallback ONLY on Cloud error (never silent cloud from local!)
                    activeEngine = TtsEngineMode.LOCAL
                    startLocalChunks(clean, prefs.speechRate, onNotice)
                }
            }
        } else {
            startLocalChunks(clean, prefs.speechRate, onNotice)
        }
    }

    private fun startLocalChunks(clean: String, rate: Float, onNotice: (String) -> Unit) {
        if (!ttsReady && tts == null) {
            onNotice(context.getString(R.string.tts_local_unavailable))
            resetState()
            return
        }
        chunks = NeuronTtsCodec.splitIntoSpeakableChunks(clean)
        chunkIndex = 0
        if (chunks.isEmpty()) {
            resetState()
            return
        }
        isPlaying = true
        isPaused = false
        speechRate = rate
        speakCurrentLocalChunk()
    }

    private fun speakCurrentLocalChunk() {
        val engine = tts ?: return
        val text = chunks.getOrNull(chunkIndex) ?: run {
            resetState()
            return
        }
        currentUtterancePrefix = "neuron_${activeMessageId.orEmpty()}_${System.nanoTime()}"
        val uttId = "${currentUtterancePrefix}_$chunkIndex"
        engine.setSpeechRate(speechRate)
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, uttId)
    }

    private fun playCloudFile(file: File, rate: Float, onNotice: (String) -> Unit) {
        releaseMediaPlayer()
        activeTempFile = file
        runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                setDataSource(file.absolutePath)
                prepare()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    runCatching { playbackParams = playbackParams.setSpeed(rate) }
                }
                setOnCompletionListener {
                    scope.launch { resetState() }
                }
                setOnErrorListener { _, _, _ ->
                    scope.launch {
                        onNotice(context.getString(R.string.tts_cloud_failed))
                        resetState()
                    }
                    true
                }
                start()
            }
            mediaPlayer = mp
            isPlaying = true
            isPaused = false
        }.onFailure {
            onNotice(it.message ?: context.getString(R.string.tts_cloud_failed))
            resetState()
        }
    }

    fun togglePauseResume() {
        if (activeMessageId == null || isLoadingCloud) return
        val mp = mediaPlayer
        if (mp != null) {
            if (isPlaying) {
                runCatching { mp.pause() }
                isPlaying = false
                isPaused = true
            } else if (isPaused) {
                runCatching { mp.start() }
                isPlaying = true
                isPaused = false
            }
            return
        }
        // Local TTS pause/resume per speakable chunk
        if (isPlaying) {
            currentUtterancePrefix = "paused_${System.nanoTime()}"
            runCatching { tts?.stop() }
            isPlaying = false
            isPaused = true
        } else if (isPaused) {
            isPlaying = true
            isPaused = false
            speakCurrentLocalChunk()
        }
    }

    fun updatePlaybackSpeed(newRate: Float) {
        speechRate = newRate
        val mp = mediaPlayer
        if (mp != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val playingNow = mp.isPlaying
                mp.playbackParams = mp.playbackParams.setSpeed(newRate)
                if (!playingNow) mp.pause()
            }
        } else if (activeEngine == TtsEngineMode.LOCAL && isPlaying) {
            runCatching { tts?.stop() }
            speakCurrentLocalChunk()
        }
    }

    fun stop() {
        cloudJob?.cancel()
        cloudJob = null
        currentUtterancePrefix = "stopped_${System.nanoTime()}"
        runCatching { tts?.stop() }
        resetState()
    }

    private fun resetState() {
        releaseMediaPlayer()
        activeMessageId = null
        isPlaying = false
        isPaused = false
        isLoadingCloud = false
        chunks = emptyList()
        chunkIndex = 0
        previewLabel = ""
    }

    private fun releaseMediaPlayer() {
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        runCatching { activeTempFile?.delete() }
        activeTempFile = null
    }

    fun dispose() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
    }
}

@Composable
internal fun rememberNeuronTtsController(context: Context): NeuronTtsController {
    val scope = rememberCoroutineScope()
    val controller = remember(context) { NeuronTtsController(context, scope) }
    DisposableEffect(controller) {
        onDispose { controller.dispose() }
    }
    return controller
}

@Composable
internal fun NeuronTtsPlayerBar(
    controller: NeuronTtsController,
    onCycleSpeed: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val visible = controller.activeMessageId != null || controller.isLoadingCloud
    AnimatedVisibility(visible = visible) {
        val colors = MaterialTheme.colorScheme
        val pulse = rememberInfiniteTransition(label = "tts_wave").animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
            label = "tts_alpha",
        ).value

        Surface(
            color = colors.primaryContainer.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f)),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .testTag("tts_player_bar"),
        ) {
            Row(
                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (controller.isLoadingCloud) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(20.dp).alpha(if (controller.isPlaying) pulse else 1f),
                    )
                }
                Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    val statusText = when {
                        controller.isLoadingCloud -> stringResource(R.string.tts_synthesizing_cloud)
                        controller.isPaused -> stringResource(R.string.tts_status_paused)
                        else -> stringResource(R.string.tts_status_playing)
                    }
                    Text(
                        text = "$statusText · ${if (controller.activeEngine == TtsEngineMode.CLOUD_OPENAI) "Cloud" else "Local"}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (controller.previewLabel.isNotBlank()) {
                        Text(
                            text = controller.previewLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onPrimaryContainer.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                TextButton(
                    onClick = onCycleSpeed,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("tts_speed_button"),
                ) {
                    Text("${controller.speechRate}x", style = MaterialTheme.typography.labelMedium)
                }
                if (!controller.isLoadingCloud) {
                    IconButton(
                        onClick = { controller.togglePauseResume() },
                        modifier = Modifier.testTag("tts_play_pause_button"),
                    ) {
                        Icon(
                            imageVector = if (controller.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(if (controller.isPlaying) R.string.tts_pause else R.string.tts_resume),
                            tint = colors.onPrimaryContainer,
                        )
                    }
                }
                IconButton(
                    onClick = { controller.stop() },
                    modifier = Modifier.testTag("tts_stop_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = stringResource(R.string.chat_stop_speaking),
                        tint = colors.onPrimaryContainer,
                    )
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("tts_settings_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = stringResource(R.string.tts_settings_title),
                        tint = colors.onPrimaryContainer,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TtsSettingsBottomSheet(
    prefs: TtsPrefs,
    providers: List<ProviderEntity>,
    localOnlyActive: Boolean,
    onUpdatePrefs: ((TtsPrefs) -> TtsPrefs) -> Unit,
    onDismiss: () -> Unit,
) {
    val openAiProviders = remember(providers) {
        providers.filter {
            it.isEnabled && (
                it.type == ProviderType.OPENAI.name ||
                    it.type == ProviderType.OPENAI_COMPATIBLE.name ||
                    it.type == ProviderType.CUSTOM.name
                )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("tts_settings_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(stringResource(R.string.tts_settings_title), style = MaterialTheme.typography.titleLarge)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(stringResource(R.string.tts_auto_read_title), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.tts_auto_read_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = prefs.autoReadReplies,
                    onCheckedChange = { enabled -> onUpdatePrefs { it.copy(autoReadReplies = enabled) } },
                    modifier = Modifier.testTag("tts_auto_read_switch"),
                )
            }

            HorizontalDivider()

            Text(stringResource(R.string.tts_engine_label), style = MaterialTheme.typography.titleSmall)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = prefs.engineMode == TtsEngineMode.LOCAL,
                    onClick = { onUpdatePrefs { it.copy(engineMode = TtsEngineMode.LOCAL) } },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("tts_engine_local_btn"),
                ) {
                    Text(stringResource(R.string.tts_engine_local))
                }
                SegmentedButton(
                    selected = prefs.engineMode == TtsEngineMode.CLOUD_OPENAI,
                    onClick = { onUpdatePrefs { it.copy(engineMode = TtsEngineMode.CLOUD_OPENAI) } },
                    enabled = !localOnlyActive,
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("tts_engine_cloud_btn"),
                ) {
                    Text(stringResource(R.string.tts_engine_cloud))
                }
            }

            if (localOnlyActive) {
                Text(
                    stringResource(R.string.tts_cloud_blocked_local_only),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Text(stringResource(R.string.tts_speed_label), style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NeuronTtsCodec.supportedRates.forEach { rate ->
                    FilterChip(
                        selected = kotlin.math.abs(prefs.speechRate - rate) < 0.05f,
                        onClick = { onUpdatePrefs { it.copy(speechRate = rate) } },
                        label = { Text("${rate}x") },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }

            if (prefs.engineMode == TtsEngineMode.CLOUD_OPENAI) {
                Text(stringResource(R.string.tts_cloud_voice_label), style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    NeuronTtsCodec.supportedVoices.forEach { voice ->
                        FilterChip(
                            selected = prefs.cloudVoice == voice,
                            onClick = { onUpdatePrefs { it.copy(cloudVoice = voice) } },
                            label = { Text(voice.replaceFirstChar { it.uppercase() }) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
                if (openAiProviders.isEmpty()) {
                    Text(
                        stringResource(R.string.tts_cloud_no_provider),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(stringResource(R.string.tts_cloud_provider_label), style = MaterialTheme.typography.titleSmall)
                    openAiProviders.forEach { p ->
                        val selected = (prefs.cloudProviderId ?: openAiProviders.first().id) == p.id
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = { onUpdatePrefs { it.copy(cloudProviderId = p.id) } },
                            )
                            Text("${p.name} (${p.baseUrl})", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
