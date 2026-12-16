package com.example.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.Normalizer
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

data class WakeParseResult(
    val wakeDetected: Boolean,
    val wakeOnly: Boolean,
    val commandText: String
)

object AbrilWakeParser {
    private val WAKE_PATTERN = Regex(
        """^(?:(?:oye|hey|ei|hola|ok|okay|por\s+favor|disculpa)\s+)*(?:abril|april|a\s+bril|avril)\b[,.:;!?¡¿\s-]*""",
        RegexOption.IGNORE_CASE
    )
    private val INLINE_WAKE_PATTERN = Regex(
        """\b(?:oye\s+|hey\s+|hola\s+)?(?:abril|april|avril)\b[,.:;!?¡¿\s-]*""",
        RegexOption.IGNORE_CASE
    )

    fun extractWakeCommand(rawTranscript: String): WakeParseResult {
        val trimmed = rawTranscript.trim()
        if (trimmed.isEmpty()) {
            return WakeParseResult(wakeDetected = false, wakeOnly = false, commandText = "")
        }

        val normalized = Normalizer.normalize(trimmed, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")

        val leadingMatch = WAKE_PATTERN.find(normalized)
        if (leadingMatch != null) {
            val remainder = trimmed.drop(leadingMatch.range.last + 1).trim()
            return WakeParseResult(
                wakeDetected = true,
                wakeOnly = remainder.isEmpty(),
                commandText = remainder
            )
        }

        val inlineMatch = INLINE_WAKE_PATTERN.find(normalized)
        if (inlineMatch != null) {
            val remainder = trimmed.drop(inlineMatch.range.last + 1).trim()
                .ifBlank { trimmed.removeRange(inlineMatch.range).trim() }
            return WakeParseResult(
                wakeDetected = true,
                wakeOnly = remainder.isEmpty(),
                commandText = remainder
            )
        }

        return WakeParseResult(wakeDetected = false, wakeOnly = false, commandText = trimmed)
    }
}

class VoiceEngine(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())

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

    private val _isStandbyListening = MutableStateFlow(false)
    val isStandbyListening: StateFlow<Boolean> = _isStandbyListening.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var speechRate: Float = 1.04f

    private var onFinalTranscript: ((String) -> Unit)? = null
    private var onErrorCallback: ((String) -> Unit)? = null
    private var onStandbyMissOrSilence: (() -> Unit)? = null
    private var onSpeechFinishedCallback: (() -> Unit)? = null
    private var silentErrorMode: Boolean = false

    val isSpeechRecognitionAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(context)

    init {
        initTts()
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun initTts() {
        textToSpeech = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val tts = textToSpeech ?: return@TextToSpeech
                val mxLocale = Locale.forLanguageTag("es-MX")
                val res = tts.setLanguage(mxLocale)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts.setLanguage(Locale.forLanguageTag("es-ES"))
                }
                val usage = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    AudioAttributes.USAGE_ASSISTANT
                } else {
                    AudioAttributes.USAGE_MEDIA
                }
                tts.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                tts.setSpeechRate(speechRate)
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _state.value = VoiceListeningState.SPEAKING
                    }

                    override fun onDone(utteranceId: String?) {
                        runOnMain {
                            if (_state.value == VoiceListeningState.SPEAKING) {
                                _state.value = VoiceListeningState.IDLE
                            }
                            val cb = onSpeechFinishedCallback
                            onSpeechFinishedCallback = null
                            cb?.invoke()
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        runOnMain {
                            if (_state.value == VoiceListeningState.SPEAKING) {
                                _state.value = VoiceListeningState.IDLE
                            }
                            val cb = onSpeechFinishedCallback
                            onSpeechFinishedCallback = null
                            cb?.invoke()
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        runOnMain {
                            if (_state.value == VoiceListeningState.SPEAKING) {
                                _state.value = VoiceListeningState.IDLE
                            }
                            val cb = onSpeechFinishedCallback
                            onSpeechFinishedCallback = null
                            cb?.invoke()
                        }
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
        onError: ((String) -> Unit)? = null,
        onResult: (String) -> Unit
    ) {
        runOnMain {
            if (!isSpeechRecognitionAvailable) {
                val msg = "El reconocimiento de voz del sistema no está disponible en este dispositivo."
                _voiceError.value = msg
                _state.value = VoiceListeningState.ERROR
                onError?.invoke(msg)
                return@runOnMain
            }

            stopSpeaking()
            silentErrorMode = false
            _isStandbyListening.value = false
            _voiceError.value = null
            _partialTranscript.value = ""
            onStandbyMissOrSilence = null
            onErrorCallback = onError
            onFinalTranscript = onResult

            startRecognizerInternal(languageTag)
        }
    }

    fun startWakeStandby(
        languageTag: String = "es-MX",
        onTranscript: (String) -> Unit,
        onCycleEndNoSpeech: () -> Unit
    ) {
        runOnMain {
            if (!isSpeechRecognitionAvailable) {
                _isStandbyListening.value = false
                return@runOnMain
            }
            if (_state.value == VoiceListeningState.SPEAKING || _state.value == VoiceListeningState.PROCESSING) {
                onCycleEndNoSpeech()
                return@runOnMain
            }
            silentErrorMode = true
            _isStandbyListening.value = true
            _voiceError.value = null
            _partialTranscript.value = ""
            onErrorCallback = null
            onFinalTranscript = onTranscript
            onStandbyMissOrSilence = onCycleEndNoSpeech
            startRecognizerInternal(languageTag)
        }
    }

    private fun startRecognizerInternal(languageTag: String) {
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
            if (silentErrorMode) {
                _isStandbyListening.value = false
                _state.value = VoiceListeningState.IDLE
                val standbyCb = onStandbyMissOrSilence
                onStandbyMissOrSilence = null
                onFinalTranscript = null
                standbyCb?.invoke()
            } else {
                val msg = "No se pudo iniciar el micrófono: ${err.localizedMessage}"
                _voiceError.value = msg
                _state.value = VoiceListeningState.ERROR
                val errCb = onErrorCallback
                onErrorCallback = null
                onFinalTranscript = null
                errCb?.invoke(msg)
            }
        }
    }

    fun cancelListening() {
        runOnMain {
            silentErrorMode = false
            _isStandbyListening.value = false
            onFinalTranscript = null
            onErrorCallback = null
            onStandbyMissOrSilence = null
            runCatching { speechRecognizer?.cancel() }
            _audioLevel.value = 0f
            _partialTranscript.value = ""
            _state.value = VoiceListeningState.IDLE
        }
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
            onSpeechFinishedCallback = null
            runOnMain { onDone?.invoke() }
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

    private fun resetRecognizer() {
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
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
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1f)
                    _audioLevel.value = normalized
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    _audioLevel.value = 0f
                    if (_state.value == VoiceListeningState.LISTENING && !silentErrorMode) {
                        _state.value = VoiceListeningState.PROCESSING
                    }
                }

                override fun onError(error: Int) {
                    _audioLevel.value = 0f
                    if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                        resetRecognizer()
                    }
                    if (silentErrorMode) {
                        _isStandbyListening.value = false
                        _state.value = VoiceListeningState.IDLE
                        val cb = onStandbyMissOrSilence
                        onStandbyMissOrSilence = null
                        onFinalTranscript = null
                        onErrorCallback = null
                        cb?.invoke()
                        return
                    }
                    onFinalTranscript = null
                    val errCb = onErrorCallback
                    onErrorCallback = null
                    if (error == SpeechRecognizer.ERROR_CLIENT) {
                        _state.value = VoiceListeningState.IDLE
                        return
                    }
                    val msg = mapSpeechError(error)
                    _voiceError.value = msg
                    _state.value = VoiceListeningState.ERROR
                    errCb?.invoke(msg)
                }

                override fun onResults(results: Bundle?) {
                    _audioLevel.value = 0f
                    _isStandbyListening.value = false
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    val callback = onFinalTranscript
                    val errCb = onErrorCallback
                    val standbyFallback = onStandbyMissOrSilence
                    onFinalTranscript = null
                    onErrorCallback = null
                    onStandbyMissOrSilence = null
                    if (best.isNotEmpty()) {
                        _partialTranscript.value = best
                        if (!silentErrorMode) {
                            _state.value = VoiceListeningState.PROCESSING
                        } else {
                            _state.value = VoiceListeningState.IDLE
                        }
                        callback?.invoke(best)
                    } else if (silentErrorMode) {
                        _state.value = VoiceListeningState.IDLE
                        standbyFallback?.invoke()
                    } else {
                        val msg = "No logré escucharte con claridad. Intenta de nuevo."
                        _voiceError.value = msg
                        _state.value = VoiceListeningState.ERROR
                        errCb?.invoke(msg)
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
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "El micrófono estaba ocupado. Intenta tocar de nuevo."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No detecté voz a tiempo. Toca el micrófono para intentar de nuevo."
        else -> "Error en el reconocimiento de voz (código $code)."
    }

    fun release() {
        onSpeechFinishedCallback = null
        onFinalTranscript = null
        onStandbyMissOrSilence = null
        runOnMain { resetRecognizer() }
        runCatching {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        }
        textToSpeech = null
    }
}
