package com.example.audio

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import android.util.Log
import com.example.ai.AiEqProfileResponse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

private const val TAG = "AiEqualizerEngine"

data class EqPreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val bandsDb: List<Float>,
    val bassBoostPercent: Int,
    val virtualizerPercent: Int
)

data class EqualizerUiState(
    val enabled: Boolean = true,
    val aiAutoMode: Boolean = true,
    val isHardwareAttached: Boolean = false,
    val isAnalyzingAi: Boolean = false,
    val activeProfileName: String = "Equilibrado Studio",
    val detectedGenre: String = "Universal",
    val rhythmFeel: String = "Balance dinámico",
    val aiExplanation: String = "Abril ajustará automáticamente las 5 bandas cuando detecte una nueva canción.",
    val bandFrequenciesHz: List<Int> = listOf(60, 230, 910, 3600, 14000),
    val bandLevelsDb: List<Float> = listOf(1.5f, 0.5f, 0.0f, 1.5f, 2.0f),
    val bassBoostPercent: Int = 25,
    val virtualizerPercent: Int = 20,
    val lastTunedTrackKey: String = ""
)

object EqPresetsCatalog {
    val presets: List<EqPreset> = listOf(
        EqPreset(
            id = "flat",
            name = "Plano Studio",
            subtitle = "Respuesta fiel sin coloración",
            bandsDb = listOf(0f, 0f, 0f, 0f, 0f),
            bassBoostPercent = 0,
            virtualizerPercent = 0
        ),
        EqPreset(
            id = "norteno",
            name = "Norteño / Sierreño",
            subtitle = "Acordeón, bajo sexto y voz al frente",
            bandsDb = listOf(2.5f, 1.0f, 2.0f, 4.0f, 3.0f),
            bassBoostPercent = 30,
            virtualizerPercent = 20
        ),
        EqPreset(
            id = "banda",
            name = "Banda / Tuba",
            subtitle = "Tuba profunda y metales brillantes",
            bandsDb = listOf(5.0f, 2.5f, -0.5f, 3.0f, 4.5f),
            bassBoostPercent = 55,
            virtualizerPercent = 35
        ),
        EqPreset(
            id = "rock",
            name = "Rock en Español",
            subtitle = "Guitarras con pegada y tarola clara",
            bandsDb = listOf(3.5f, 1.5f, -1.0f, 3.0f, 4.0f),
            bassBoostPercent = 35,
            virtualizerPercent = 30
        ),
        EqPreset(
            id = "balada",
            name = "Balada / Vocal",
            subtitle = "Calidez en voz y cuerdas limpias",
            bandsDb = listOf(1.0f, 2.0f, 3.5f, 2.5f, 1.5f),
            bassBoostPercent = 15,
            virtualizerPercent = 25
        ),
        EqPreset(
            id = "fiesta",
            name = "Fiesta / Urbano",
            subtitle = "Sub-graves intensos y ritmo club",
            bandsDb = listOf(6.5f, 3.5f, -1.5f, 2.5f, 5.0f),
            bassBoostPercent = 70,
            virtualizerPercent = 45
        ),
        EqPreset(
            id = "cumbia",
            name = "Cumbia / Tropical",
            subtitle = "Percusión viva y bajo sabroso",
            bandsDb = listOf(4.0f, 2.0f, 1.5f, 3.5f, 3.0f),
            bassBoostPercent = 45,
            virtualizerPercent = 40
        )
    )

    fun matchHint(hint: String): EqPreset? {
        val clean = hint.trim().lowercase()
        if (clean.isBlank()) return null
        return when {
            "plano" in clean || "flat" in clean -> presets.first { it.id == "flat" }
            "norte" in clean || "sierre" in clean || "corrido" in clean -> presets.first { it.id == "norteno" }
            "banda" in clean || "tuba" in clean -> presets.first { it.id == "banda" }
            "rock" in clean || "metal" in clean -> presets.first { it.id == "rock" }
            "balada" in clean || "vocal" in clean || "romant" in clean || "acust" in clean -> presets.first { it.id == "balada" }
            "fiesta" in clean || "bass" in clean || "urbano" in clean || "reggaet" in clean || "electro" in clean ->
                presets.first { it.id == "fiesta" }
            "cumbia" in clean || "salsa" in clean || "trop" in clean -> presets.first { it.id == "cumbia" }
            else -> presets.firstOrNull { it.name.lowercase().contains(clean) || it.id == clean }
        }
    }
}

class AiEqualizerEngine {

    private val _state = MutableStateFlow(EqualizerUiState())
    val state: StateFlow<EqualizerUiState> = _state.asStateFlow()

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null

    @Suppress("DEPRECATION")
    private var virtualizer: Virtualizer? = null

    private var minLevelMb: Short = -1000
    private var maxLevelMb: Short = 1000
    private var hardwareBandCount: Int = 5

    init {
        attachHardwareAudioFx()
    }

    @Suppress("DEPRECATION")
    private fun attachHardwareAudioFx() {
        runCatching {
            val eq = Equalizer(0, 0)
            eq.enabled = _state.value.enabled
            val range = eq.bandLevelRange
            if (range.size == 2) {
                minLevelMb = range[0]
                maxLevelMb = range[1]
            }
            val numBands = eq.numberOfBands.toInt().coerceAtLeast(1)
            hardwareBandCount = numBands
            val freqs = (0 until numBands.coerceAtMost(5)).map { idx ->
                (eq.getCenterFreq(idx.toShort()) / 1000).coerceAtLeast(20)
            }
            equalizer = eq

            val bass = runCatching {
                BassBoost(0, 0).apply { enabled = _state.value.enabled }
            }.getOrNull()
            bassBoost = bass

            val virt = runCatching {
                Virtualizer(0, 0).apply { enabled = _state.value.enabled }
            }.getOrNull()
            virtualizer = virt

            _state.value = _state.value.copy(
                isHardwareAttached = true,
                bandFrequenciesHz = if (freqs.size == 5) freqs else _state.value.bandFrequenciesHz
            )
            pushCurrentCurveToHardware()
        }.onFailure { err ->
            safeLogWarn("Global AudioFX attachment unavailable on this device/output: ${err.localizedMessage}")
            _state.value = _state.value.copy(isHardwareAttached = false)
        }
    }

    fun setEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(enabled = enabled)
        runCatching { equalizer?.enabled = enabled }
        runCatching { bassBoost?.enabled = enabled }
        runCatching { virtualizer?.enabled = enabled }
        if (enabled && !_state.value.isHardwareAttached) {
            attachHardwareAudioFx()
        } else if (enabled) {
            pushCurrentCurveToHardware()
        }
    }

    fun setAiAutoMode(enabled: Boolean) {
        _state.value = _state.value.copy(aiAutoMode = enabled)
    }

    fun setAnalyzing(analyzing: Boolean) {
        _state.value = _state.value.copy(isAnalyzingAi = analyzing)
    }

    fun setBandLevelDb(bandIndex: Int, levelDb: Float) {
        val current = _state.value.bandLevelsDb.toMutableList()
        if (bandIndex !in current.indices) return
        current[bandIndex] = levelDb.coerceIn(-10f, 10f)
        _state.value = _state.value.copy(
            activeProfileName = "Ajuste manual",
            bandLevelsDb = current
        )
        pushCurrentCurveToHardware()
    }

    fun setBassBoost(percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        _state.value = _state.value.copy(bassBoostPercent = clamped)
        pushCurrentCurveToHardware()
    }

    fun setVirtualizer(percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        _state.value = _state.value.copy(virtualizerPercent = clamped)
        pushCurrentCurveToHardware()
    }

    fun applyPreset(preset: EqPreset) {
        _state.value = _state.value.copy(
            enabled = true,
            activeProfileName = preset.name,
            detectedGenre = preset.name,
            rhythmFeel = preset.subtitle,
            aiExplanation = "Perfil \"${preset.name}\" aplicado: ${preset.subtitle}.",
            bandLevelsDb = normalizeBands(preset.bandsDb),
            bassBoostPercent = preset.bassBoostPercent.coerceIn(0, 100),
            virtualizerPercent = preset.virtualizerPercent.coerceIn(0, 100)
        )
        setEnabled(true)
    }

    fun applyPresetHint(hint: String): EqPreset {
        val matched = EqPresetsCatalog.matchHint(hint) ?: EqPresetsCatalog.presets.first { it.id == "fiesta" }
        applyPreset(matched)
        return matched
    }

    fun applyAiProfile(profile: AiEqProfileResponse, trackKey: String) {
        _state.value = _state.value.copy(
            enabled = true,
            isAnalyzingAi = false,
            activeProfileName = profile.profileName.ifBlank { "IA ${profile.detectedGenre}" },
            detectedGenre = profile.detectedGenre.ifBlank { "Dinámico" },
            rhythmFeel = profile.rhythmFeel.ifBlank { "Ritmo adaptativo" },
            aiExplanation = profile.explanation.ifBlank {
                "Abril calibró las 5 frecuencias para ${profile.detectedGenre}."
            },
            bandLevelsDb = normalizeBands(profile.bandsDb),
            bassBoostPercent = profile.bassBoostPercent.coerceIn(0, 100),
            virtualizerPercent = profile.virtualizerPercent.coerceIn(0, 100),
            lastTunedTrackKey = trackKey
        )
        setEnabled(true)
    }

    fun adjustBass(increase: Boolean) {
        val current = _state.value
        val bands = current.bandLevelsDb.toMutableList()
        val delta = if (increase) 2.5f else -2.5f
        if (bands.isNotEmpty()) bands[0] = (bands[0] + delta).coerceIn(-10f, 10f)
        if (bands.size > 1) bands[1] = (bands[1] + (delta * 0.6f)).coerceIn(-10f, 10f)
        val nextBass = (current.bassBoostPercent + if (increase) 20 else -20).coerceIn(0, 100)
        _state.value = current.copy(
            enabled = true,
            activeProfileName = if (increase) "Graves reforzados" else "Graves suaves",
            bandLevelsDb = bands,
            bassBoostPercent = nextBass,
            aiExplanation = if (increase) {
                "Abril reforzó las frecuencias graves (60 Hz / 230 Hz) y el Bass Boost al $nextBass%."
            } else {
                "Abril suavizó los graves para una escucha más limpia."
            }
        )
        setEnabled(true)
    }

    fun adjustTreble(increase: Boolean) {
        val current = _state.value
        val bands = current.bandLevelsDb.toMutableList()
        val delta = if (increase) 2.5f else -2.5f
        if (bands.size > 3) bands[3] = (bands[3] + (delta * 0.7f)).coerceIn(-10f, 10f)
        if (bands.size > 4) bands[4] = (bands[4] + delta).coerceIn(-10f, 10f)
        _state.value = current.copy(
            enabled = true,
            activeProfileName = if (increase) "Agudos claros" else "Agudos cálidos",
            bandLevelsDb = bands,
            aiExplanation = if (increase) {
                "Abril realzó la claridad vocal y el brillo en 3.6 kHz y 14 kHz."
            } else {
                "Abril suavizó los agudos para reducir fatiga auditiva."
            }
        )
        setEnabled(true)
    }

    private fun pushCurrentCurveToHardware() {
        val current = _state.value
        val eq = equalizer
        if (eq != null) {
            runCatching {
                eq.enabled = current.enabled
                val bandsToApply = current.bandLevelsDb.size.coerceAtMost(hardwareBandCount)
                for (i in 0 until bandsToApply) {
                    val mb = dbToMillibels(current.bandLevelsDb[i])
                    eq.setBandLevel(i.toShort(), mb)
                }
            }.onFailure { err ->
                safeLogWarn("Failed writing EQ bands: ${err.localizedMessage}")
            }
        }
        bassBoost?.let { bass ->
            runCatching {
                bass.enabled = current.enabled && current.bassBoostPercent > 0
                if (bass.strengthSupported) {
                    val strength = ((current.bassBoostPercent / 100f) * 1000f).roundToInt().toShort()
                    bass.setStrength(strength)
                }
            }
        }
        @Suppress("DEPRECATION")
        virtualizer?.let { virt ->
            runCatching {
                virt.enabled = current.enabled && current.virtualizerPercent > 0
                if (virt.strengthSupported) {
                    val strength = ((current.virtualizerPercent / 100f) * 1000f).roundToInt().toShort()
                    virt.setStrength(strength)
                }
            }
        }
    }

    private fun dbToMillibels(db: Float): Short {
        val desiredMb = (db * 100f).roundToInt()
        return desiredMb.coerceIn(minLevelMb.toInt(), maxLevelMb.toInt()).toShort()
    }

    private fun normalizeBands(input: List<Float>): List<Float> {
        val padded = input.take(5).toMutableList()
        while (padded.size < 5) padded.add(0f)
        return padded.map { it.coerceIn(-10f, 10f) }
    }

    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        equalizer = null
        bassBoost = null
        virtualizer = null
    }

    private fun safeLogWarn(msg: String) {
        try {
            Log.w(TAG, msg)
        } catch (_: Throwable) {
            // Ignored in plain JVM unit tests where android.util.Log is stubbed.
        }
    }
}
