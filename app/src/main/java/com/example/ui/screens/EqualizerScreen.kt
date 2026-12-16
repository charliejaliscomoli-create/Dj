package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.audio.EqPreset
import com.example.audio.EqPresetsCatalog
import com.example.audio.EqualizerUiState
import com.example.ui.FamousDjUiState
import com.example.ui.theme.DeckStroke
import com.example.ui.theme.DeckSurface
import com.example.ui.theme.DeckSurfaceElevated
import com.example.ui.theme.NeonCyanGlow
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.NeonVioletBright
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StudioMidnight
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EqualizerScreen(
    uiState: FamousDjUiState,
    eqState: EqualizerUiState,
    onBack: () -> Unit,
    onToggleEqEnabled: (Boolean) -> Unit,
    onToggleAiAuto: (Boolean) -> Unit,
    onTuneWithAiNow: () -> Unit,
    onApplyPreset: (EqPreset) -> Unit,
    onBandChange: (Int, Float) -> Unit,
    onBassBoostChange: (Int) -> Unit,
    onVirtualizerChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val pb = uiState.playbackState

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ObsidianBlack,
        topBar = {
            SubScreenTopBar(
                title = "Ecualizador con IA",
                onBack = onBack
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. AI Active Profile + Track card
            item {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = StudioMidnight),
                    border = BorderStroke(1.dp, NeonViolet.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Equalizer,
                                    contentDescription = null,
                                    tint = NeonCyanGlow
                                )
                                Column {
                                    Text(
                                        text = eqState.activeProfileName,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "${eqState.detectedGenre} • ${eqState.rhythmFeel}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = NeonCyanGlow
                                    )
                                }
                            }
                            Switch(
                                checked = eqState.enabled,
                                onCheckedChange = onToggleEqEnabled,
                                modifier = Modifier.testTag("eq_master_switch")
                            )
                        }

                        EqCurveGraph(
                            bandLevelsDb = eqState.bandLevelsDb,
                            enabled = eqState.enabled,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(86.dp)
                        )

                        Text(
                            text = if (pb.hasTrackInfo) {
                                "Canción detectada: \"${pb.title}\" — ${pb.artist.ifBlank { pb.appName }}"
                            } else {
                                "Sesión actual: ${uiState.settings.djActiveSessionMood}"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = NeonVioletBright
                        )

                        Text(
                            text = eqState.aiExplanation,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )

                        if (eqState.isAnalyzingAi) {
                            LinearProgressIndicator(
                                color = NeonCyanGlow,
                                trackColor = DeckSurface,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (eqState.isHardwareAttached) {
                                    StatusEmerald.copy(alpha = 0.16f)
                                } else {
                                    StatusAmber.copy(alpha = 0.16f)
                                }
                            ) {
                                Text(
                                    text = if (eqState.isHardwareAttached) {
                                        "DSP Android conectado"
                                    } else {
                                        "Perfil visual activo (sin mezcla DSP en este dispositivo)"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (eqState.isHardwareAttached) StatusEmerald else StatusAmber,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }

                        Button(
                            onClick = onTuneWithAiNow,
                            enabled = !eqState.isAnalyzingAi,
                            colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("eq_ai_tune_btn")
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (eqState.isAnalyzingAi) {
                                    "Abril está analizando ritmo y género..."
                                } else {
                                    "Calibrar audio ahora con Abril IA"
                                }
                            )
                        }
                    }
                }
            }

            // 2. Auto-adjust on track change toggle
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = DeckSurface),
                    border = BorderStroke(1.dp, DeckStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = NeonCyanGlow,
                            modifier = Modifier.size(26.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto-ajuste IA en cada canción",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = "Detecta cambios de tema en tu reproductor y recalibra bajos, medios y agudos automáticamente.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                        Switch(
                            checked = eqState.aiAutoMode,
                            onCheckedChange = onToggleAiAuto,
                            modifier = Modifier.testTag("eq_ai_auto_switch")
                        )
                    }
                }
            }

            // 3. Presets
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Perfiles rápidos por género",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EqPresetsCatalog.presets.forEach { preset ->
                            val selected = eqState.activeProfileName.equals(preset.name, ignoreCase = true)
                            FilterChip(
                                selected = selected,
                                onClick = { onApplyPreset(preset) },
                                label = { Text(preset.name) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NeonCyanGlow.copy(alpha = 0.22f),
                                    selectedLabelColor = NeonCyanGlow
                                ),
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }
                }
            }

            // 4. 5-Band Sliders + BassBoost + Virtualizer
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = DeckSurfaceElevated),
                    border = BorderStroke(1.dp, DeckStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Bandas de frecuencia (5 bandas)",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        eqState.bandLevelsDb.forEachIndexed { idx, db ->
                            val freqHz = eqState.bandFrequenciesHz.getOrElse(idx) { 1000 }
                            val freqLabel = if (freqHz >= 1000) {
                                "${(freqHz / 1000f).let { if (it % 1f == 0f) it.toInt().toString() else String.format(Locale.US, "%.1f", it) }} kHz"
                            } else {
                                "$freqHz Hz"
                            }
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = freqLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "${if (db >= 0f) "+" else ""}${String.format(Locale.US, "%.1f", db)} dB",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = NeonCyanGlow
                                    )
                                }
                                Slider(
                                    value = db,
                                    onValueChange = { onBandChange(idx, it) },
                                    valueRange = -10f..10f,
                                    enabled = eqState.enabled,
                                    colors = SliderDefaults.colors(
                                        thumbColor = NeonCyanGlow,
                                        activeTrackColor = NeonVioletBright
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = "Refuerzo de graves (Bass Boost): ${eqState.bassBoostPercent}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary
                        )
                        Slider(
                            value = eqState.bassBoostPercent.toFloat(),
                            onValueChange = { onBassBoostChange(it.roundToInt()) },
                            valueRange = 0f..100f,
                            enabled = eqState.enabled,
                            colors = SliderDefaults.colors(
                                thumbColor = NeonVioletBright,
                                activeTrackColor = NeonViolet
                            )
                        )

                        Text(
                            text = "Espacialidad / Virtualizador: ${eqState.virtualizerPercent}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary
                        )
                        Slider(
                            value = eqState.virtualizerPercent.toFloat(),
                            onValueChange = { onVirtualizerChange(it.roundToInt()) },
                            valueRange = 0f..100f,
                            enabled = eqState.enabled,
                            colors = SliderDefaults.colors(
                                thumbColor = NeonCyanGlow,
                                activeTrackColor = NeonCyanGlow
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EqCurveGraph(
    bandLevelsDb: List<Float>,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianBlack.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, DeckStroke),
        modifier = modifier
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            val midY = size.height / 2f
            drawLine(
                color = DeckStroke,
                start = Offset(0f, midY),
                end = Offset(size.width, midY),
                strokeWidth = 2f
            )
            if (bandLevelsDb.isEmpty()) return@Canvas

            val stepX = if (bandLevelsDb.size > 1) size.width / (bandLevelsDb.size - 1) else size.width
            val path = Path()
            val points = bandLevelsDb.mapIndexed { i, db ->
                val x = i * stepX
                val normalized = ((10f - db.coerceIn(-10f, 10f)) / 20f)
                val y = normalized * size.height
                Offset(x, y)
            }
            points.forEachIndexed { idx, pt ->
                if (idx == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
            }
            val curveColor = if (enabled) NeonCyanGlow else TextSecondary
            drawPath(
                path = path,
                brush = Brush.horizontalGradient(
                    listOf(NeonVioletBright, curveColor)
                ),
                style = Stroke(width = 6f, cap = StrokeCap.Round)
            )
            points.forEach { pt ->
                drawCircle(
                    color = if (enabled) NeonCyanGlow else TextSecondary,
                    radius = 7f,
                    center = pt
                )
            }
        }
    }
}
