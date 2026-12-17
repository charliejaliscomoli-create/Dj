package com.example.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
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
private const val READY_TIMEOUT_MS = 5_000L
private const val PROCESSING_TIMEOUT_MS = 6_500L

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
    private val LEADING_WAKE_PATTERN = Regex(
        """^(?:[,.:;!?¡¿\s-]*(?:oye|hey|ei|hola|ok|okay|por\s+favor|disculpa|bueno|eh)\b[,.:;!?¡¿\s-]*)*(?:abril|april|a\s+bril|avril)\b[,.:;!?¡¿\s-]*""",
        RegexOption.IGNORE_CASE
    )
    private val INLINE_WAKE_PATTERN = Regex(
        """[,.:;!?¡¿\s-]*(?:(?:oye|hey|ei|hola|ok|okay)\b[,.:;!?¡¿\s-]*)?\b(?:abril|april|a\s+bril|avril)\b[,.:;!?¡¿\s-]*""",
        RegexOption.IGNORE_CASE
    )

    fun extractWakeCommand(rawTranscript: String): WakeParseResult {
        val trimmed = rawTranscript.trim()
        if (trimmed.isEmpty()) {
            return WakeParseResult(wakeDetected = false, wakeOnly = false, commandText = "")
        }

        val (normalized, indexMap) = normalizeWithIndexMap(trimmed)

        val leadingMatch = LEADING_WAKE_PATTERN.find(normalized)
        if (leadingMatch != null) {
            val endInOriginal = mapMatchEnd(leadingMatch.range.last, indexMap, trimmed.length)
            val remainder = trimmed.substring(endInOriginal).trim(' ', ',', '.', ':', ';', '-', '!', '¡', '?', '¿')
            return WakeParseResult(
                wakeDetected = true,
                wakeOnly = remainder.isEmpty(),
                commandText = remainder
            )
        }

        val inlineMatch = INLINE_WAKE_PATTERN.find(normalized)
        if (inlineMatch != null) {
            val startInOriginal = mapMatchStart(inlineMatch.range.first, indexMap, trimmed.length)
            val endInOriginal = mapMatchEnd(inlineMatch.range.last, indexMap, trimmed.length)
            val afterWake = trimmed.substring(endInOriginal).trim(' ', ',', '.', ':', ';', '-', '!', '¡', '?', '¿')
            val beforeWake = trimmed.substring(0, startInOriginal).trim(' ', ',', '.', ':', ';', '-', '!', '¡', '?', '¿')
            val remainder = when {
                afterWake.isNotEmpty() -> afterWake
                beforeWake.isNotEmpty() -> beforeWake
                else -> ""
            }
            return WakeParseResult(
                wakeDetected = true,
                wakeOnly = remainder.isEmpty(),
                commandText = remainder
            )
        }

        return WakeParseResult(wakeDetected = false, wakeOnly = false, commandText = trimmed)
    }

    private fun normalizeWithIndexMap(input: String): Pair<String, List<Int>> {
        val sb = StringBuilder(input.length)
        val map = ArrayList<Int>(input.length)
        input.forEachIndexed { origIdx, ch ->
            val decomposed = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD)
            for (dChar in decomposed) {
                if (Character.getType(dChar) != Character.NON_SPACING_MARK.toInt()) {
                    sb.append(dChar)
                    map.add(origIdx)
                }
            }
        }
        return sb.toString() to map
    }

    private fun mapMatchStart(normIndex: Int, indexMap: List<Int>, origLen: Int): Int {
        if (normIndex < 0 || indexMap.isEmpty()) return 0
        return indexMap[normIndex.coerceIn(0, indexMap.lastIndex)].coerceIn(0, origLen)
    }

    private fun mapMatchEnd(normLastIndex: Int, indexMap: List<Int>, origLen: Int): Int {
        if (normLastIndex < 0 || indexMap.isEmpty()) return 0
        val mappedCharStart = indexMap[normLastIndex.coerceIn(0, indexMap.lastIndex)]
        return (mappedCharStart + 1).coerceIn(0, origLen)
    }
}

class VoiceEngine(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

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

    private val _isForegroundSession = MutableStateFlow(false)
    val isForegroundSession: StateFlow<Boolean> = _isForegroundSession.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var speechRate: Float = 1.04f

    private var onFinalTranscript: ((String) -> Unit)? = null
    private var onErrorCallback: ((String) -> Unit)? = null
    private var onStandbyMissOrSilence: (() -> Unit)? = null
    private var onStandbyErrorCallback: ((Int) -> Unit)? = null
    private var onSpeechFinishedCallback: (() -> Unit)? = null
    private var onForegroundFlowCompleteListener: (() -> Unit)? = null
    private var onSystemDialogFallbackListener: ((String) -> Unit)? = null

    private var silentErrorMode: Boolean = false
    private var isRecognizerBusyOrActive: Boolean = false
    private var currentSessionToken: Long = 0L
    private var currentLanguageTag: String = "es-MX"
    private var hasRetriedLanguageFallback: Boolean = false
    private var activeFocusRequest: AudioFocusRequest? = null

    private val readyTimeoutRunnable = Runnable {
        if (isRecognizerBusyOrActive && _state.value == VoiceListeningState.LISTENING) {
            Log.w(TAG, "Recognizer ready timeout; recovering session")
            handleInternalWatchdogFailure("El micrófono tardó demasiado en activarse. Intenta de nuevo.")
        }
    }

    private val processingTimeoutRunnable = Runnable {
        if (isRecognizerBusyOrActive && _state.value == VoiceListeningState.PROCESSING) {
            Log.w(TAG, "Recognizer processing timeout; recovering session")
            handleInternalWatchdogFailure("No se recibió respuesta del reconocimiento de voz a tiempo.")
        }
    }

    val isSpeechRecognitionAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(context)

    init {
        initTts()
    }

    fun setOnForegroundFlowCompleteListener(listener: (() -> Unit)?) {
        onForegroundFlowCompleteListener = listener
    }

    fun setOnSystemDialogFallbackListener(listener: ((String) -> Unit)?) {
        onSystemDialogFallbackListener = listener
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
                val usage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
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
            stopSpeaking()

            if (!isSpeechRecognitionAvailable) {
                val fallback = onSystemDialogFallbackListener
                if (fallback != null) {
                    _voiceError.value = null
                    _state.value = VoiceListeningState.IDLE
                    fallback(languageTag)
                    return@runOnMain
                }
                val msg = "El reconocimiento de voz del sistema no está disponible en este dispositivo."
                _voiceError.value = msg
                _state.value = VoiceListeningState.ERROR
                onError?.invoke(msg)
                return@runOnMain
            }

            // Tear down any previous standby or hung recognizer cleanly before starting foreground listening
            teardownActiveRecognizerForFreshStart()

            silentErrorMode = false
            _isForegroundSession.value = true
            _isStandbyListening.value = false
            _voiceError.value = null
            _partialTranscript.value = ""
            hasRetriedLanguageFallback = false
            currentLanguageTag = languageTag
            onStandbyMissOrSilence = null
            onStandbyErrorCallback = null
            onErrorCallback = onError
            onFinalTranscript = onResult

            requestTransientAudioFocus()
            startRecognizerInternal(languageTag)
        }
    }

    fun startWakeStandby(
        languageTag: String = "es-MX",
        onTranscript: (String) -> Unit,
        onCycleEndNoSpeech: () -> Unit,
        onStandbyError: ((Int) -> Unit)? = null
    ) {
        runOnMain {
            if (!isSpeechRecognitionAvailable) {
                _isStandbyListening.value = false
                return@runOnMain
            }
            if (_isForegroundSession.value ||
                _state.value == VoiceListeningState.SPEAKING ||
                _state.value == VoiceListeningState.PROCESSING
            ) {
                onCycleEndNoSpeech()
                return@runOnMain
            }

            if (isRecognizerBusyOrActive) {
                teardownActiveRecognizerForFreshStart()
            }

            silentErrorMode = true
            _isStandbyListening.value = true
            _voiceError.value = null
            _partialTranscript.value = ""
            hasRetriedLanguageFallback = false
            currentLanguageTag = languageTag
            onErrorCallback = null
            onFinalTranscript = onTranscript
            onStandbyMissOrSilence = onCycleEndNoSpeech
            onStandbyErrorCallback = onStandbyError
            startRecognizerInternal(languageTag)
        }
    }

    private fun teardownActiveRecognizerForFreshStart() {
        clearWatchdogs()
        if (isRecognizerBusyOrActive || speechRecognizer != null) {
            runCatching { speechRecognizer?.cancel() }
            resetRecognizer()
        }
        isRecognizerBusyOrActive = false
    }

    private fun startRecognizerInternal(languageTag: String) {
        ensureRecognizer()
        currentSessionToken += 1L
        val sessionToken = currentSessionToken
        isRecognizerBusyOrActive = true

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            if (!silentErrorMode) {
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1200L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
            }
        }

        clearWatchdogs()
        if (!silentErrorMode) {
            mainHandler.postDelayed(readyTimeoutRunnable, READY_TIMEOUT_MS)
        }

        runCatching {
            _state.value = VoiceListeningState.LISTENING
            speechRecognizer?.startListening(intent)
        }.onFailure { err ->
            Log.e(TAG, "Failed to start listening", err)
            if (sessionToken != currentSessionToken) return@onFailure
            clearWatchdogs()
            isRecognizerBusyOrActive = false
            abandonAudioFocus()
            resetRecognizer()
            if (silentErrorMode) {
                _isStandbyListening.value = false
                _state.value = VoiceListeningState.IDLE
                val standbyErrCb = onStandbyErrorCallback
                val standbyCb = onStandbyMissOrSilence
                onStandbyErrorCallback = null
                onStandbyMissOrSilence = null
                onFinalTranscript = null
                if (standbyErrCb != null) {
                    standbyErrCb(SpeechRecognizer.ERROR_CLIENT)
                } else {
                    standbyCb?.invoke()
                }
            } else {
                _isForegroundSession.value = false
                val fallback = onSystemDialogFallbackListener
                if (fallback != null) {
                    _voiceError.value = null
                    _state.value = VoiceListeningState.IDLE
                    onErrorCallback = null
                    onFinalTranscript = null
                    fallback(languageTag)
                    return@onFailure
                }
                val msg = "No se pudo iniciar el micrófono: ${err.localizedMessage}"
                _voiceError.value = msg
                _state.value = VoiceListeningState.ERROR
                val errCb = onErrorCallback
                onErrorCallback = null
                onFinalTranscript = null
                errCb?.invoke(msg)
                onForegroundFlowCompleteListener?.invoke()
            }
        }
    }

    fun cancelListening() {
        runOnMain {
            currentSessionToken += 1L
            clearWatchdogs()
            isRecognizerBusyOrActive = false
            val wasForeground = _isForegroundSession.value
            silentErrorMode = false
            _isForegroundSession.value = false
            _isStandbyListening.value = false
            onFinalTranscript = null
            onErrorCallback = null
            onStandbyMissOrSilence = null
            onStandbyErrorCallback = null
            abandonAudioFocus()
            runCatching { speechRecognizer?.cancel() }
            resetRecognizer()
            _audioLevel.value = 0f
            _partialTranscript.value = ""
            _state.value = VoiceListeningState.IDLE
            if (wasForeground) {
                onForegroundFlowCompleteListener?.invoke()
            }
        }
    }

    fun setProcessing() {
        _audioLevel.value = 0f
        _state.value = VoiceListeningState.PROCESSING
    }

    fun setIdle() {
        _audioLevel.value = 0f
        _isForegroundSession.value = false
        _state.value = VoiceListeningState.IDLE
        abandonAudioFocus()
        onForegroundFlowCompleteListener?.invoke()
    }

    fun finishForegroundTurn() {
        runOnMain {
            _isForegroundSession.value = false
            if (_state.value == VoiceListeningState.PROCESSING) {
                _state.value = VoiceListeningState.IDLE
            }
            abandonAudioFocus()
            onForegroundFlowCompleteListener?.invoke()
        }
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
        val speakResult = runCatching {
            textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId) ?: TextToSpeech.ERROR
        }.getOrDefault(TextToSpeech.ERROR)
        if (speakResult != TextToSpeech.SUCCESS) {
            Log.w(TAG, "TextToSpeech.speak returned error code $speakResult")
            onSpeechFinishedCallback = null
            runOnMain {
                if (_state.value == VoiceListeningState.SPEAKING) {
                    _state.value = VoiceListeningState.IDLE
                }
                onDone?.invoke()
            }
        }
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

    private fun handleInternalWatchdogFailure(message: String) {
        currentSessionToken += 1L
        clearWatchdogs()
        isRecognizerBusyOrActive = false
        _audioLevel.value = 0f
        _isStandbyListening.value = false
        abandonAudioFocus()
        resetRecognizer()

        if (silentErrorMode) {
            _state.value = VoiceListeningState.IDLE
            val cb = onStandbyMissOrSilence
            onStandbyMissOrSilence = null
            onStandbyErrorCallback = null
            onFinalTranscript = null
            cb?.invoke()
        } else {
            _isForegroundSession.value = false
            onFinalTranscript = null
            val errCb = onErrorCallback
            onErrorCallback = null
            _voiceError.value = message
            _state.value = VoiceListeningState.ERROR
            errCb?.invoke(message)
            onForegroundFlowCompleteListener?.invoke()
        }
    }

    private fun clearWatchdogs() {
        mainHandler.removeCallbacks(readyTimeoutRunnable)
        mainHandler.removeCallbacks(processingTimeoutRunnable)
    }

    private fun requestTransientAudioFocus() {
        val mgr = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAcceptsDelayedFocusGain(false)
                    .build()
                activeFocusRequest = request
                mgr.requestAudioFocus(request)
            } else {
                @Suppress("DEPRECATION")
                mgr.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        }
    }

    private fun abandonAudioFocus() {
        val mgr = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                activeFocusRequest?.let { mgr.abandonAudioFocusRequest(it) }
                activeFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                mgr.abandonAudioFocus(null)
            }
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
                    mainHandler.removeCallbacks(readyTimeoutRunnable)
                    _state.value = VoiceListeningState.LISTENING
                }

                override fun onBeginningOfSpeech() {
                    mainHandler.removeCallbacks(readyTimeoutRunnable)
                    _state.value = VoiceListeningState.LISTENING
                }

                override fun onRmsChanged(rmsdB: Float) {
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1f)
                    _audioLevel.value = normalized
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    mainHandler.removeCallbacks(readyTimeoutRunnable)
                    _audioLevel.value = 0f
                    if (!silentErrorMode && _state.value == VoiceListeningState.LISTENING) {
                        _state.value = VoiceListeningState.PROCESSING
                        mainHandler.postDelayed(processingTimeoutRunnable, PROCESSING_TIMEOUT_MS)
                    }
                }

                override fun onError(error: Int) {
                    clearWatchdogs()
                    isRecognizerBusyOrActive = false
                    _audioLevel.value = 0f
                    abandonAudioFocus()

                    // Always reset recognizer on connection/client/busy/audio failures so next startListening works cleanly
                    if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                        error == SpeechRecognizer.ERROR_CLIENT ||
                        error == SpeechRecognizer.ERROR_AUDIO ||
                        error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED ||
                        error == SpeechRecognizer.ERROR_TOO_MANY_REQUESTS
                    ) {
                        resetRecognizer()
                    }

                    // Automatic locale fallback (es-MX -> es-ES) if regional model is missing on device
                    if (!silentErrorMode &&
                        !hasRetriedLanguageFallback &&
                        (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                            error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) &&
                        !currentLanguageTag.equals("es-ES", ignoreCase = true)
                    ) {
                        hasRetriedLanguageFallback = true
                        currentLanguageTag = "es-ES"
                        resetRecognizer()
                        requestTransientAudioFocus()
                        startRecognizerInternal("es-ES")
                        return
                    }

                    if (silentErrorMode) {
                        _isStandbyListening.value = false
                        _state.value = VoiceListeningState.IDLE
                        val errCb = onStandbyErrorCallback
                        val cb = onStandbyMissOrSilence
                        onStandbyErrorCallback = null
                        onStandbyMissOrSilence = null
                        onFinalTranscript = null
                        onErrorCallback = null
                        if (errCb != null &&
                            error != SpeechRecognizer.ERROR_NO_MATCH &&
                            error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                        ) {
                            errCb(error)
                        } else {
                            cb?.invoke()
                        }
                        return
                    }

                    _isForegroundSession.value = false
                    val savedCallback = onFinalTranscript
                    val errCb = onErrorCallback
                    onFinalTranscript = null
                    onErrorCallback = null

                    // If direct background RecognitionService fails with ERROR_CLIENT, launch system voice dialog fallback if available
                    if (error == SpeechRecognizer.ERROR_CLIENT && savedCallback != null) {
                        val fallback = onSystemDialogFallbackListener
                        if (fallback != null) {
                            _voiceError.value = null
                            _state.value = VoiceListeningState.IDLE
                            fallback(currentLanguageTag)
                            return
                        }
                    }

                    val msg = mapSpeechError(error)
                    _voiceError.value = msg
                    _state.value = VoiceListeningState.ERROR
                    errCb?.invoke(msg)
                    onForegroundFlowCompleteListener?.invoke()
                }

                override fun onResults(results: Bundle?) {
                    clearWatchdogs()
                    isRecognizerBusyOrActive = false
                    _audioLevel.value = 0f
                    _isStandbyListening.value = false
                    abandonAudioFocus()

                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                    val callback = onFinalTranscript
                    val errCb = onErrorCallback
                    val standbyFallback = onStandbyMissOrSilence
                    onFinalTranscript = null
                    onErrorCallback = null
                    onStandbyMissOrSilence = null
                    onStandbyErrorCallback = null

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
                        _isForegroundSession.value = false
                        resetRecognizer()
                        val msg = "No logré escucharte con claridad. Intenta de nuevo."
                        _voiceError.value = msg
                        _state.value = VoiceListeningState.ERROR
                        errCb?.invoke(msg)
                        onForegroundFlowCompleteListener?.invoke()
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
        SpeechRecognizer.ERROR_CLIENT -> "El servicio de reconocimiento de voz no respondió. Intenta de nuevo."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Falta permiso de micrófono para escucharte."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "El reconocimiento de voz requiere conexión estable."
        SpeechRecognizer.ERROR_NO_MATCH -> "No entendí tu instrucción. ¿Puedes repetirla?"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "El micrófono estaba ocupado. Toca de nuevo para hablar."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No detecté voz a tiempo. Toca el micrófono para intentar de nuevo."
        SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "Demasiadas solicitudes de voz seguidas. Espera un momento."
        SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "Se desconectó el servicio de voz del sistema. Intenta de nuevo."
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "El idioma de voz español no está disponible en este motor."
        else -> "Error en el reconocimiento de voz (código $code)."
    }

    fun release() {
        clearWatchdogs()
        isRecognizerBusyOrActive = false
        onSpeechFinishedCallback = null
        onFinalTranscript = null
        onErrorCallback = null
        onStandbyMissOrSilence = null
        onStandbyErrorCallback = null
        onForegroundFlowCompleteListener = null
        onSystemDialogFallbackListener = null
        abandonAudioFocus()
        runOnMain { resetRecognizer() }
        runCatching {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        }
        textToSpeech = null
    }
}
