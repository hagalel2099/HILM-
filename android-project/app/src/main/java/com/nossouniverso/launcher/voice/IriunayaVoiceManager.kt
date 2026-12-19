package com.nossouniverso.launcher.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat

/**
 * Encapsulates [SpeechRecognizer] configured for pt-BR free-form commands,
 * exposing normalized live audio amplitude (0f..1f) and lifecycle-safe state updates.
 */
class IriunayaVoiceManager(context: Context) {

    enum class VoiceState {
        IDLE,
        LISTENING,
        PROCESSING,
        RESULT,
        ERROR
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var smoothedAmplitude = 0f
    private var isDestroyed = false

    var state: VoiceState = VoiceState.IDLE
        private set

    var onStateChanged: ((VoiceState) -> Unit)? = null
    var onAmplitudeChanged: ((Float) -> Unit)? = null
    var onPartialText: ((String) -> Unit)? = null
    var onFinalCommand: ((String) -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (isDestroyed) return
            updateState(VoiceState.LISTENING)
        }

        override fun onBeginningOfSpeech() {
            if (isDestroyed) return
            updateState(VoiceState.LISTENING)
        }

        override fun onRmsChanged(rmsdB: Float) {
            if (isDestroyed) return
            val target = ((rmsdB - RMS_MIN_DB) / RMS_RANGE_DB).coerceIn(0f, 1f)
            val alpha = if (target > smoothedAmplitude) 0.45f else 0.28f
            smoothedAmplitude += (target - smoothedAmplitude) * alpha
            if (smoothedAmplitude < 0.01f && target <= 0.01f) {
                smoothedAmplitude = 0f
            }
            onAmplitudeChanged?.invoke(smoothedAmplitude)
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            if (isDestroyed) return
            resetAmplitude()
            updateState(VoiceState.PROCESSING)
        }

        override fun onError(error: Int) {
            if (isDestroyed) return
            resetAmplitude()
            if (error == SpeechRecognizer.ERROR_CLIENT || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                releaseRecognizerInstance()
            }
            val message = mapErrorMessage(error)
            updateState(VoiceState.ERROR)
            onError?.invoke(message)
        }

        override fun onResults(results: Bundle?) {
            if (isDestroyed) return
            resetAmplitude()
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = matches?.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
            if (text.isEmpty()) {
                updateState(VoiceState.ERROR)
                onError?.invoke("Não entendi o comando.")
                return
            }
            updateState(VoiceState.RESULT)
            onFinalCommand?.invoke(text)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (isDestroyed) return
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull { !it.isNullOrBlank() }
                ?.trim()
                .orEmpty()
            if (partial.isNotEmpty()) {
                onPartialText?.invoke(partial)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isRecognitionAvailable(): Boolean {
        return SpeechRecognizer.isRecognitionAvailable(appContext)
    }

    fun isActiveSession(): Boolean {
        return state == VoiceState.LISTENING || state == VoiceState.PROCESSING
    }

    fun toggleListening() {
        if (isActiveSession()) {
            stopListening()
        } else {
            startListening()
        }
    }

    fun startListening() {
        runOnMain {
            if (isDestroyed) return@runOnMain
            if (!hasAudioPermission()) {
                updateState(VoiceState.ERROR)
                onError?.invoke("Permissão de microfone necessária.")
                return@runOnMain
            }
            if (!isRecognitionAvailable()) {
                updateState(VoiceState.ERROR)
                onError?.invoke("Reconhecimento de voz indisponível.")
                return@runOnMain
            }
            try {
                val recognizer = ensureRecognizer() ?: run {
                    updateState(VoiceState.ERROR)
                    onError?.invoke("Não foi possível iniciar o microfone.")
                    return@runOnMain
                }
                resetAmplitude()
                updateState(VoiceState.LISTENING)
                recognizer.startListening(createRecognitionIntent())
            } catch (_: Exception) {
                resetAmplitude()
                releaseRecognizerInstance()
                updateState(VoiceState.ERROR)
                onError?.invoke("Falha ao ativar escuta de voz.")
            }
        }
    }

    fun stopListening() {
        runOnMain {
            if (isDestroyed) return@runOnMain
            try {
                if (state == VoiceState.LISTENING) {
                    updateState(VoiceState.PROCESSING)
                }
                speechRecognizer?.stopListening()
            } catch (_: Exception) {
                cancel()
            }
        }
    }

    fun cancel() {
        runOnMain {
            if (isDestroyed) return@runOnMain
            resetAmplitude()
            try {
                speechRecognizer?.cancel()
            } catch (_: Exception) {
                releaseRecognizerInstance()
            }
            updateState(VoiceState.IDLE)
        }
    }

    fun resetToIdle() {
        runOnMain {
            if (isDestroyed) return@runOnMain
            resetAmplitude()
            updateState(VoiceState.IDLE)
        }
    }

    fun destroy() {
        runOnMain {
            if (isDestroyed) return@runOnMain
            isDestroyed = true
            mainHandler.removeCallbacksAndMessages(null)
            resetAmplitude()
            releaseRecognizerInstance()
            onStateChanged = null
            onAmplitudeChanged = null
            onPartialText = null
            onFinalCommand = null
            onError = null
        }
    }

    private fun ensureRecognizer(): SpeechRecognizer? {
        if (speechRecognizer == null) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext)?.apply {
                setRecognitionListener(recognitionListener)
            }
        }
        return speechRecognizer
    }

    private fun releaseRecognizerInstance() {
        val current = speechRecognizer
        speechRecognizer = null
        try {
            current?.cancel()
        } catch (_: Exception) {
            // Ignore cancellation errors during teardown.
        }
        try {
            current?.destroy()
        } catch (_: Exception) {
            // Ignore teardown errors from vendor recognition services.
        }
    }

    private fun createRecognitionIntent(): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
        }
    }

    private fun updateState(next: VoiceState) {
        if (state != next) {
            state = next
            onStateChanged?.invoke(next)
        }
    }

    private fun resetAmplitude() {
        if (smoothedAmplitude != 0f) {
            smoothedAmplitude = 0f
            onAmplitudeChanged?.invoke(0f)
        }
    }

    private fun mapErrorMessage(error: Int): String {
        return when (error) {
            SpeechRecognizer.ERROR_AUDIO -> "Erro ao capturar áudio."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Permissão de microfone negada."
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Sem conexão para voz."
            SpeechRecognizer.ERROR_NO_MATCH -> "Não entendi o comando."
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Microfone ocupado. Tente novamente."
            SpeechRecognizer.ERROR_SERVER -> "Serviço de voz indisponível."
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Nenhuma fala detectada."
            else -> "Falha no comando de voz."
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    companion object {
        private const val RMS_MIN_DB = -2f
        private const val RMS_RANGE_DB = 12f
    }
}
