package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.feature.PermissionPreferenceStore
import com.example.feature.RuntimePermissionEvaluator
import com.example.feature.RuntimePermissionStatus
import com.example.ui.components.NeuronPermissionBlockedDialog
import com.example.ui.components.NeuronPermissionRationaleDialog
import java.util.Locale

@Stable
internal data class VoiceInputState(
    val isListening: Boolean = false,
    val partialText: String = "",
    val toggle: () -> Unit,
    val stop: () -> Unit = {},
)

@Composable
internal fun rememberDeviceVoiceInput(
    context: Context,
    onFinalText: (String) -> Unit,
    onNotice: (String) -> Unit,
): VoiceInputState {
    val prefs = remember(context) { PermissionPreferenceStore(context) }
    var showRationale by remember { mutableStateOf(false) }
    var showBlockedSettings by remember { mutableStateOf(false) }
    var isListening by remember { mutableStateOf(false) }
    var partialText by remember { mutableStateOf("") }
    var permStatus by remember(context) {
        mutableStateOf(RuntimePermissionEvaluator.evaluateForContext(context, Manifest.permission.RECORD_AUDIO))
    }

    val currentOnFinalText by rememberUpdatedState(onFinalText)
    val currentOnNotice by rememberUpdatedState(onNotice)

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permStatus = RuntimePermissionEvaluator.evaluateForContext(context, Manifest.permission.RECORD_AUDIO)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val inlineAvailable = remember(context) {
        runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)
    }

    val speechRecognizer = remember(context, inlineAvailable) {
        if (!inlineAvailable) null
        else runCatching { SpeechRecognizer.createSpeechRecognizer(context.applicationContext) }.getOrNull()
    }

    DisposableEffect(speechRecognizer) {
        if (speechRecognizer != null) {
            speechRecognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                }

                override fun onBeginningOfSpeech() {
                    isListening = true
                }

                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    isListening = false
                }

                override fun onError(error: Int) {
                    val wasPartial = partialText.trim()
                    isListening = false
                    partialText = ""
                    if (wasPartial.isNotEmpty() && error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        currentOnFinalText(wasPartial)
                        return
                    }
                    when (error) {
                        SpeechRecognizer.ERROR_CLIENT -> Unit
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                            currentOnNotice(context.getString(R.string.chat_voice_no_match))
                        }
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            currentOnNotice(context.getString(R.string.chat_voice_denied))
                        }
                        else -> {
                            currentOnNotice(context.getString(R.string.chat_voice_unavailable))
                        }
                    }
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val final = matches?.firstOrNull()?.trim().orEmpty().ifEmpty { partialText.trim() }
                    isListening = false
                    partialText = ""
                    if (final.isNotEmpty()) {
                        currentOnFinalText(final)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotEmpty()) {
                        partialText = partial
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        onDispose {
            runCatching { speechRecognizer?.cancel() }
            runCatching { speechRecognizer?.destroy() }
        }
    }

    val fallbackSpeechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val text = matches?.firstOrNull()?.trim().orEmpty()
            if (text.isNotEmpty()) currentOnFinalText(text)
        }
    }

    fun buildRecognizerIntent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_PROMPT, context.getString(R.string.chat_voice_input))
    }

    fun startListening() {
        if (speechRecognizer != null) {
            partialText = ""
            isListening = true
            val started = runCatching { speechRecognizer.startListening(buildRecognizerIntent()) }
            if (started.isFailure) {
                isListening = false
                val fb = runCatching { fallbackSpeechLauncher.launch(buildRecognizerIntent()) }
                if (fb.isFailure) currentOnNotice(context.getString(R.string.chat_voice_unavailable))
            }
        } else {
            val launched = runCatching { fallbackSpeechLauncher.launch(buildRecognizerIntent()) }
            if (launched.isFailure) {
                currentOnNotice(context.getString(R.string.chat_voice_unavailable))
            }
        }
    }

    fun stopListening() {
        if (speechRecognizer != null && isListening) {
            isListening = false
            runCatching { speechRecognizer.stopListening() }
            val leftover = partialText.trim()
            if (leftover.isNotEmpty()) {
                partialText = ""
                currentOnFinalText(leftover)
            }
        } else {
            isListening = false
            partialText = ""
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        prefs.markPermissionRequested(Manifest.permission.RECORD_AUDIO)
        permStatus = RuntimePermissionEvaluator.evaluateForContext(context, Manifest.permission.RECORD_AUDIO)
        if (granted) {
            startListening()
        } else {
            if (permStatus == RuntimePermissionStatus.PERMANENTLY_DENIED) {
                showBlockedSettings = true
            } else {
                currentOnNotice(context.getString(R.string.chat_voice_denied))
            }
        }
    }

    if (showRationale) {
        NeuronPermissionRationaleDialog(
            icon = Icons.Rounded.Mic,
            title = stringResource(R.string.perm_mic_title),
            explanation = stringResource(R.string.perm_mic_rationale),
            onContinueToOsDialog = {
                showRationale = false
                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            onDismiss = {
                showRationale = false
                prefs.markPermissionRequested(Manifest.permission.RECORD_AUDIO)
                currentOnNotice(context.getString(R.string.chat_voice_denied))
            },
        )
    }

    if (showBlockedSettings) {
        NeuronPermissionBlockedDialog(
            title = stringResource(R.string.perm_mic_title),
            explanation = stringResource(R.string.perm_mic_permanently_denied),
            onOpenSettings = {
                showBlockedSettings = false
                RuntimePermissionEvaluator.openAppPermissionSettings(context)
            },
            onDismiss = { showBlockedSettings = false },
        )
    }

    return VoiceInputState(
        isListening = isListening,
        partialText = partialText,
        toggle = {
            if (isListening) {
                stopListening()
            } else {
                val latest = RuntimePermissionEvaluator.evaluateForContext(context, Manifest.permission.RECORD_AUDIO)
                permStatus = latest
                when (latest) {
                    RuntimePermissionStatus.GRANTED,
                    RuntimePermissionStatus.NOT_REQUIRED_ON_API -> startListening()
                    RuntimePermissionStatus.NOT_REQUESTED,
                    RuntimePermissionStatus.DENIED_CAN_RETRY -> showRationale = true
                    RuntimePermissionStatus.PERMANENTLY_DENIED -> showBlockedSettings = true
                }
            }
        },
        stop = { stopListening() },
    )
}
