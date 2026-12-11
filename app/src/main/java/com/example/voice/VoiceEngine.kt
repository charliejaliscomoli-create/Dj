package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val TAG = "VoiceEngine"

enum class VoiceListeningState {
    IDLE,
    LISTENING,
    PROCESSING,
    SPEAKING,
    ERROR
}

class VoiceEngine(private val context: Context) {

    private val _state = MutableStateFlow(VoiceListeningState.IDLE)
    val state: StateFlow<VoiceListeningState> = _state.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _voiceError = MutableStateFlow<String?>(null)
    val voiceError: StateFlow<String?> = _voiceError.asStateFlow()

    private val _ttsReady = MutableStateFlow(false)
    val ttsReady: StateFlow<Boolean> = _ttsReady.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var speechRate: Float = 1.04f

    private var onFinalTranscript: ((String) -> Unit)? = null
    private var onSpeechFinishedCallback: (() -> Unit)? = null

    val isSpeechRecognitionAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(context)

    init {
        initTts()
    }

    private fun initTts() {
        textToSpeech = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val tts = textToSpeech ?: return@TextToSpeech
                val mxLocale = Locale("es", "MX")
                val res = tts.setLanguage(mxLocale)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts.setLanguage(Locale("es", "ES"))
                }
                tts.setSpeechRate(speechRate)
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _state.value = VoiceListeningState.SPEAKING
                    }

                    override fun onDone(utteranceId: String?) {
                        if (_state.value == VoiceListeningState.SPEAKING) {
                            _state.value = VoiceListeningState.IDLE
                        }
                        onSpeechFinishedCallback?.invoke()
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (_state.value == VoiceListeningState.SPEAKING) {
                            _state.value = VoiceListeningState.IDLE
                        }
                        onSpeechFinishedCallback?.invoke()
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        if (_state.value == VoiceListeningState.SPEAKING) {
                            _state.value = VoiceListeningState.IDLE
                        }
                        onSpeechFinishedCallback?.invoke()
                    }
                })
                _ttsReady.value = true
            } else {
                Log.w(TAG, "TextToSpeech init failed with status $status")
                _ttsReady.value = false
            }
        }
    }

    fun setSpeechRate(rate: Float) {
        speechRate = rate.coerceIn(0.75f, 1.5f)
        textToSpeech?.setSpeechRate(speechRate)
    }

    fun startListening(
        languageTag: String = "es-MX",
        onResult: (String) -> Unit
    ) {
        if (!isSpeechRecognitionAvailable) {
            _voiceError.value = "El reconocimiento de voz del sistema no está disponible en este dispositivo."
            _state.value = VoiceListeningState.ERROR
            return
        }

        stopSpeaking()
        _voiceError.value = null
        _partialTranscript.value = ""
        onFinalTranscript = onResult

        ensureRecognizer()

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }

        runCatching {
            _state.value = VoiceListeningState.LISTENING
            speechRecognizer?.startListening(intent)
        }.onFailure { err ->
            Log.e(TAG, "Failed to start listening", err)
            _voiceError.value = "No se pudo iniciar el micrófono: ${err.localizedMessage}"
            _state.value = VoiceListeningState.ERROR
        }
    }

    fun cancelListening() {
        runCatching { speechRecognizer?.cancel() }
        _audioLevel.value = 0f
        _partialTranscript.value = ""
        _state.value = VoiceListeningState.IDLE
    }

    fun setProcessing() {
        _audioLevel.value = 0f
        _state.value = VoiceListeningState.PROCESSING
    }

    fun setIdle() {
        _audioLevel.value = 0f
        _state.value = VoiceListeningState.IDLE
    }

    fun speak(
        text: String,
        enabled: Boolean = true,
        onDone: (() -> Unit)? = null
    ) {
        onSpeechFinishedCallback = onDone
        if (!enabled || !_ttsReady.value || text.isBlank()) {
            onDone?.invoke()
            return
        }
        val utteranceId = UUID.randomUUID().toString()
        val params = Bundle()
        _state.value = VoiceListeningState.SPEAKING
        textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
    }

    fun stopSpeaking() {
        onSpeechFinishedCallback = null
        runCatching { textToSpeech?.stop() }
        if (_state.value == VoiceListeningState.SPEAKING) {
            _state.value = VoiceListeningState.IDLE
        }
    }

    fun clearError() {
        _voiceError.value = null
        if (_state.value == VoiceListeningState.ERROR) {
            _state.value = VoiceListeningState.IDLE
        }
    }

    private fun ensureRecognizer() {
        if (speechRecognizer != null) return
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _state.value = VoiceListeningState.LISTENING
                }

                override fun onBeginningOfSpeech() {
                    _state.value = VoiceListeningState.LISTENING
                }

                override fun onRmsChanged(rmsdB: Float) {
                    // Normalize typical SpeechRecognizer rmsdB (-2f..10f) to 0f..1f
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1f)
                    _audioLevel.value = normalized
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    _audioLevel.value = 0f
                    if (_state.value == VoiceListeningState.LISTENING) {
                        _state.value = VoiceListeningState.PROCESSING
                    }
                }

                override fun onError(error: Int) {
                    _audioLevel.value = 0f
                    val msg = mapSpeechError(error)
                    if (error == SpeechRecognizer.ERROR_CLIENT) {
                        _state.value = VoiceListeningState.IDLE
                        return
                    }
                    _voiceError.value = msg
                    _state.value = VoiceListeningState.ERROR
                }

                override fun onResults(results: Bundle?) {
                    _audioLevel.value = 0f
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    if (best.isNotEmpty()) {
                        _partialTranscript.value = best
                        _state.value = VoiceListeningState.PROCESSING
                        onFinalTranscript?.invoke(best)
                    } else {
                        _voiceError.value = "No logré escucharte con claridad. Intenta de nuevo."
                        _state.value = VoiceListeningState.ERROR
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    if (partial.isNotBlank()) {
                        _partialTranscript.value = partial
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
        }
    }

    private fun mapSpeechError(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Error de audio al capturar el micrófono."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Falta permiso de micrófono para escucharte."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "El reconocimiento de voz requiere conexión estable."
        SpeechRecognizer.ERROR_NO_MATCH -> "No entendí tu instrucción. ¿Puedes repetirla?"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "El micrófono está ocupado en este momento."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No detecté voz a tiempo. Toca el micrófono para intentar de nuevo."
        else -> "Error en el reconocimiento de voz (código $code)."
    }

    fun release() {
        onSpeechFinishedCallback = null
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
        runCatching {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        }
        textToSpeech = null
    }
}
