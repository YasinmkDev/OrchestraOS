package com.osactionagent.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * C5a — On-device-first speech input (context files 02/05).
 *
 * Implements [RecognitionListener] over a local [SpeechRecognizer].
 * Verified API facts baked in (do not revert):
 * - Plain `createSpeechRecognizer` is the DEFAULT recognizer and may use
 *   the network. The on-device path is `createOnDeviceSpeechRecognizer()`
 *   (API 31+), used only when `isOnDeviceRecognitionAvailable()` is true.
 * - `EXTRA_PREFER_OFFLINE = true` is set on every intent but is
 *   best-effort only (recognizers may ignore it).
 *
 * Partial results are UI feedback ONLY ([partialResults]); only the final
 * transcript is emitted on [finalTranscripts], and only finals may enter
 * the routing layer. Must be created and used on the main thread;
 * [destroy] always releases the recognizer.
 */
class VoiceInputListener(
    private val context: Context
) : RecognitionListener {

    private var recognizer: SpeechRecognizer? = null

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    /** True only when this device actually offers an on-device recognizer. */
    val onDeviceAvailable: Boolean = isOnDeviceRecognitionAvailable(context)

    private val _partialResults = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val partialResults: SharedFlow<String> = _partialResults.asSharedFlow()

    private val _finalTranscripts = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val finalTranscripts: SharedFlow<String> = _finalTranscripts.asSharedFlow()

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val errors: SharedFlow<String> = _errors.asSharedFlow()

    /** Starts listening. Returns false (and emits an error) if it cannot. */
    fun startListening(): Boolean {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Log.e(TAG, "[PERCEPTION] RECORD_AUDIO permission not granted; cannot listen")
            _errors.tryEmit("Microphone permission not granted")
            return false
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Log.e(TAG, "[PERCEPTION] No speech recognition service available on this device")
            _errors.tryEmit("Speech recognition is not available on this device")
            return false
        }
        destroyRecognizer()
        recognizer = createRecognizer().apply {
            setRecognitionListener(this@VoiceInputListener)
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        return try {
            recognizer?.startListening(intent)
            _isListening.value = true
            Log.d(TAG, "[PERCEPTION] Listening started (onDevice=$onDeviceAvailable)")
            true
        } catch (e: Exception) {
            Log.e(TAG, "[PERCEPTION] startListening failed", e)
            _errors.tryEmit("Could not start listening: ${e.message}")
            _isListening.value = false
            false
        }
    }

    fun stopListening() {
        try {
            recognizer?.stopListening()
        } catch (e: Exception) {
            Log.e(TAG, "[PERCEPTION] stopListening failed", e)
        }
        _isListening.value = false
    }

    fun destroy() {
        destroyRecognizer()
        _isListening.value = false
    }

    private fun destroyRecognizer() {
        try {
            recognizer?.destroy()
        } catch (e: Exception) {
            Log.e(TAG, "[PERCEPTION] recognizer destroy failed", e)
        }
        recognizer = null
    }

    private fun createRecognizer(): SpeechRecognizer {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && onDeviceAvailable) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else {
            SpeechRecognizer.createSpeechRecognizer(context)
        }
    }

    // -- RecognitionListener ------------------------------------------------

    override fun onReadyForSpeech(params: Bundle?) {
        _isListening.value = true
    }

    override fun onBeginningOfSpeech() = Unit
    override fun onRmsChanged(rmsdB: Float) = Unit
    override fun onBufferReceived(buffer: ByteArray?) = Unit
    override fun onEndOfSpeech() {
        _isListening.value = false
    }

    override fun onError(error: Int) {
        _isListening.value = false
        val message = when (error) {
            SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
            SpeechRecognizer.ERROR_CLIENT -> "Speech client error"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission not granted"
            SpeechRecognizer.ERROR_NETWORK -> "Speech network error"
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech network timeout"
            SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognised"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer busy"
            SpeechRecognizer.ERROR_SERVER -> "Speech server error"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard"
            else -> "Speech error $error"
        }
        Log.e(TAG, "[PERCEPTION] Recognition error: $message")
        _errors.tryEmit(message)
    }

    override fun onResults(results: Bundle?) {
        _isListening.value = false
        val transcript = results
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
        if (transcript.isEmpty()) {
            _errors.tryEmit("No speech recognised")
            return
        }
        Log.d(TAG, "[PERCEPTION] Final transcript received (length=${transcript.length})")
        _finalTranscripts.tryEmit(transcript)
    }

    override fun onPartialResults(partialResults: Bundle?) {
        val partial = partialResults
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            .orEmpty()
        if (partial.isNotEmpty()) _partialResults.tryEmit(partial)
    }

    override fun onEvent(eventType: Int, params: Bundle?) = Unit

    companion object {
        private const val TAG = "VoiceInputListener"

        fun isOnDeviceRecognitionAvailable(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
                } catch (e: Exception) {
                    false
                }
            } else {
                false
            }
        }
    }
}
