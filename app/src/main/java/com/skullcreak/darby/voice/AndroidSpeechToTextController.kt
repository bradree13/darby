package com.skullcreak.darby.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

sealed interface VoiceInputState {
    data object Unavailable : VoiceInputState
    data object Idle : VoiceInputState
    data class Listening(
        val partialText: String = "",
        val rmsDb: Float = 0f
    ) : VoiceInputState
}

class AndroidSpeechToTextController(
    private val context: Context
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val isAvailable: Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    private val _state = MutableStateFlow<VoiceInputState>(
        if (isAvailable) VoiceInputState.Idle else VoiceInputState.Unavailable
    )
    val state: StateFlow<VoiceInputState> = _state.asStateFlow()

    private val _finalTranscripts = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val finalTranscripts: SharedFlow<String> = _finalTranscripts.asSharedFlow()

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val errors: SharedFlow<String> = _errors.asSharedFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var lastPartialText: String = ""

    fun startListening() {
        if (!isAvailable) {
            _state.value = VoiceInputState.Unavailable
            _errors.tryEmit("Speech recognition is not available on this device.")
            return
        }
        runOnMain {
            destroyInternal()
            lastPartialText = ""
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
            recognizer.setRecognitionListener(createListener())
            speechRecognizer = recognizer

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }

            _state.value = VoiceInputState.Listening(partialText = "", rmsDb = 0f)
            runCatching {
                recognizer.startListening(intent)
            }.onFailure { err ->
                destroyInternal()
                _state.value = VoiceInputState.Idle
                _errors.tryEmit(err.localizedMessage ?: "Unable to start speech recognition.")
            }
        }
    }

    fun stopListening() {
        runOnMain {
            speechRecognizer?.stopListening()
        }
    }

    fun cancel() {
        runOnMain {
            speechRecognizer?.cancel()
            destroyInternal()
            lastPartialText = ""
            if (isAvailable) {
                _state.value = VoiceInputState.Idle
            }
        }
    }

    fun destroy() {
        runOnMain {
            destroyInternal()
            lastPartialText = ""
            if (isAvailable) {
                _state.value = VoiceInputState.Idle
            }
        }
    }

    private fun destroyInternal() {
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
    }

    private fun createListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (_state.value !is VoiceInputState.Listening) {
                _state.value = VoiceInputState.Listening(partialText = lastPartialText, rmsDb = 0f)
            }
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            val current = _state.value
            if (current is VoiceInputState.Listening) {
                _state.value = current.copy(rmsDb = rmsdB.coerceIn(0f, 12f))
            }
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() = Unit

        override fun onError(error: Int) {
            val fallbackPartial = lastPartialText.trim()
            destroyInternal()
            lastPartialText = ""
            _state.value = if (isAvailable) VoiceInputState.Idle else VoiceInputState.Unavailable

            // If Android timed out after capturing valid partial speech, commit it cleanly
            if ((error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH) &&
                fallbackPartial.isNotEmpty()
            ) {
                _finalTranscripts.tryEmit(fallbackPartial)
                return
            }

            if (error == SpeechRecognizer.ERROR_CLIENT) {
                return
            }

            val friendly = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that — try speaking again."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard."
                SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error. Check if another app is using the mic."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required for voice dictation."
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition network error."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy — try again in a moment."
                SpeechRecognizer.ERROR_SERVER -> "Speech service temporarily unavailable."
                else -> "Voice dictation failed (code $error)."
            }
            _errors.tryEmit(friendly)
        }

        override fun onResults(results: Bundle?) {
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull()?.trim().orEmpty().ifEmpty { lastPartialText.trim() }
            destroyInternal()
            lastPartialText = ""
            _state.value = if (isAvailable) VoiceInputState.Idle else VoiceInputState.Unavailable
            if (best.isNotEmpty()) {
                _finalTranscripts.tryEmit(best)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = matches?.firstOrNull()?.trim().orEmpty()
            if (text.isNotEmpty()) {
                lastPartialText = text
                val current = _state.value
                val rms = (current as? VoiceInputState.Listening)?.rmsDb ?: 0f
                _state.value = VoiceInputState.Listening(partialText = text, rmsDb = rms)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}
