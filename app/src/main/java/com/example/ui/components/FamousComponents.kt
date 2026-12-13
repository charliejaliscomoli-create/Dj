package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ai.DjCandidateOption
import com.example.music.ActionReport
import com.example.music.ActionStatus
import com.example.music.InstalledMusicApp
import com.example.ui.DjAssistantStatus
import com.example.ui.theme.DeckStroke
import com.example.ui.theme.DeckSurface
import com.example.ui.theme.DeckSurfaceElevated
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonCyanGlow
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.NeonVioletBright
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCoral
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.voice.VoiceListeningState
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun FamousDjLogo(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    Brush.linearGradient(listOf(NeonViolet, ElectricBlue, NeonCyan))
                )
                .padding(2.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianBlack),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = "Logotipo Famous DJ",
                    tint = NeonCyanGlow,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Column {
            Text(
                text = "FAMOUS DJ",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold
                ),
                color = TextPrimary
            )
            Text(
                text = "CABINA INTELIGENTE",
                style = MaterialTheme.typography.labelSmall,
                color = NeonCyanGlow
            )
        }
    }
}

@Composable
fun DjStatusPill(
    status: DjAssistantStatus,
    modifier: Modifier = Modifier
) {
    val dotColor = when (status) {
        DjAssistantStatus.READY -> StatusEmerald
        DjAssistantStatus.LISTENING -> NeonCyanGlow
        DjAssistantStatus.THINKING -> NeonVioletBright
        DjAssistantStatus.SPEAKING -> ElectricBlue
        DjAssistantStatus.ERROR -> StatusCoral
    }

    Surface(
        modifier = modifier.testTag("dj_status_pill"),
        shape = RoundedCornerShape(50),
        color = DeckSurfaceElevated,
        border = BorderStroke(1.dp, dotColor.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = status.label,
                style = MaterialTheme.typography.labelMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SoundWaveVisualizer(
    voiceState: VoiceListeningState,
    audioLevel: Float,
    isMusicPlaying: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 64.dp
) {
    val infiniteTransition = rememberInfiniteTransition(label = "wave")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    val energyTarget = when (voiceState) {
        VoiceListeningState.LISTENING -> 0.4f + (audioLevel * 0.6f)
        VoiceListeningState.PROCESSING -> 0.65f
        VoiceListeningState.SPEAKING -> 0.78f
        else -> if (isMusicPlaying) 0.48f else 0.16f
    }

    val animatedEnergy by animateFloatAsState(
        targetValue = energyTarget,
        animationSpec = spring(stiffness = 280f),
        label = "wave_energy"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .testTag("sound_wave_visualizer")
    ) {
        val barCount = 30
        val totalWidth = size.width
        val slotWidth = totalWidth / barCount
        val barWidth = (slotWidth * 0.56f).coerceAtLeast(4f)
        val centerY = size.height / 2f
        val maxHalfHeight = size.height * 0.44f

        val brush = Brush.horizontalGradient(
            colors = listOf(NeonViolet, ElectricBlue, NeonCyanGlow, NeonVioletBright)
        )

        for (i in 0 until barCount) {
            val norm = i.toFloat() / barCount
            val wave1 = sin((norm * 4f * PI + phase).toDouble()).toFloat()
            val wave2 = sin((norm * 7f * PI - phase * 1.4f).toDouble()).toFloat()
            val envelope = sin((norm * PI).toDouble()).toFloat().coerceIn(0.25f, 1f)
            val amplitude = ((wave1 * 0.6f + wave2 * 0.4f + 1f) * 0.5f) * animatedEnergy * envelope
            val barHalf = (maxHalfHeight * amplitude).coerceAtLeast(4f)
            val left = i * slotWidth + (slotWidth - barWidth) / 2f

            drawRoundRect(
                brush = brush,
                topLeft = Offset(left, centerY - barHalf),
                size = Size(barWidth, barHalf * 2f),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
fun DjVoiceOrb(
    voiceState: VoiceListeningState,
    isAiBusy: Boolean,
    audioLevel: Float,
    onStartListening: () -> Unit,
    onCancelListening: () -> Unit,
    onStopSpeaking: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isListening = voiceState == VoiceListeningState.LISTENING
    val isSpeaking = voiceState == VoiceListeningState.SPEAKING
    val isBusy = isAiBusy || voiceState == VoiceListeningState.PROCESSING

    val infiniteTransition = rememberInfiniteTransition(label = "orb_pulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val dynamicScale = when {
        isListening -> 1.04f + (audioLevel * 0.14f)
        isSpeaking || isBusy -> pulse
        else -> 1f
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            // Outer atmospheric glow ring
            Box(
                modifier = Modifier
                    .size(106.dp)
                    .scale(if (isListening || isSpeaking || isBusy) pulse else 1f)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                (if (isListening) NeonCyan else NeonViolet).copy(alpha = 0.36f),
                                Color.Transparent
                            )
                        )
                    )
            )

            Surface(
                modifier = Modifier
                    .size(82.dp)
                    .scale(dynamicScale)
                    .minimumInteractiveComponentSize()
                    .testTag("voice_orb_button"),
                shape = CircleShape,
                color = Color.Transparent,
                shadowElevation = 12.dp,
                onClick = {
                    when {
                        isListening -> onCancelListening()
                        isSpeaking -> onStopSpeaking()
                        !isBusy -> onStartListening()
                    }
                }
            ) {
                Box(
                    modifier = Modifier
                        .background(
                            Brush.linearGradient(
                                if (isListening) {
                                    listOf(NeonCyan, ElectricBlue)
                                } else {
                                    listOf(NeonViolet, ElectricBlue, NeonCyan)
                                }
                            )
                        )
                        .border(1.5.dp, Color.White.copy(alpha = 0.3f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when {
                            isListening -> Icons.Rounded.Stop
                            isSpeaking -> Icons.Rounded.Close
                            isBusy -> Icons.Rounded.AutoAwesome
                            else -> Icons.Rounded.Mic
                        },
                        contentDescription = when {
                            isListening -> "Cancelar escucha"
                            isSpeaking -> "Silenciar DJ"
                            isBusy -> "Procesando con Gemini"
                            else -> "Hablar con Famous DJ"
                        },
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }
        }

        AnimatedVisibility(visible = isListening || isSpeaking) {
            Surface(
                shape = RoundedCornerShape(50),
                color = DeckSurfaceElevated,
                border = BorderStroke(1.dp, DeckStroke),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("voice_cancel_chip")
                    .clickable {
                        if (isListening) onCancelListening() else onStopSpeaking()
                    }
            ) {
                Text(
                    text = if (isListening) "Cancelar escucha" else "Detener voz",
                    style = MaterialTheme.typography.labelLarge,
                    color = NeonCyanGlow,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
fun ActionStatusBadge(
    report: ActionReport,
    modifier: Modifier = Modifier
) {
    val (accent, icon) = when (report.status) {
        ActionStatus.EXECUTED -> StatusEmerald to Icons.Rounded.CheckCircle
        ActionStatus.SENT_TO_APP -> ElectricBlue to Icons.AutoMirrored.Rounded.OpenInNew
        ActionStatus.OPENED_AS_SEARCH -> NeonCyanGlow to Icons.Rounded.Search
        ActionStatus.NOT_SUPPORTED -> StatusCoral to Icons.Rounded.ErrorOutline
        ActionStatus.PENDING_AUTHORIZATION -> StatusAmber to Icons.Rounded.Lock
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("action_status_badge"),
        shape = RoundedCornerShape(16.dp),
        color = DeckSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = report.status.labelEs,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = report.status.labelEs.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = accent
                )
                Text(
                    text = report.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun PlayerChipSelector(
    apps: List<InstalledMusicApp>,
    selectedApp: InstalledMusicApp?,
    onSelectApp: (InstalledMusicApp) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        apps.forEach { app ->
            val isSelected = selectedApp?.packageName == app.packageName
            Surface(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("player_chip_${app.platform.name.lowercase()}"),
                shape = RoundedCornerShape(50),
                color = if (isSelected) NeonViolet.copy(alpha = 0.24f) else DeckSurface,
                border = BorderStroke(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    color = if (isSelected) NeonCyanGlow else DeckStroke
                ),
                onClick = { onSelectApp(app) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (app.isInstalled) StatusEmerald else TextSecondary)
                    )
                    Text(
                        text = app.displayName,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isSelected) TextPrimary else TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
fun TransportControlBar(
    isPlaying: Boolean,
    volumePercent: Int,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onVolumeDown: () -> Unit,
    onVolumeUp: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = DeckSurface,
        border = BorderStroke(1.dp, DeckStroke)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            IconButton(
                onClick = onVolumeDown,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("btn_volume_down")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.VolumeDown,
                    contentDescription = "Bajar volumen",
                    tint = TextSecondary
                )
            }

            IconButton(
                onClick = onPrevious,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("btn_previous")
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "Canción anterior",
                    tint = TextPrimary,
                    modifier = Modifier.size(30.dp)
                )
            }

            Surface(
                modifier = Modifier
                    .size(56.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("btn_play_pause"),
                shape = CircleShape,
                color = Color.Transparent,
                onClick = onPlayPause
            ) {
                Box(
                    modifier = Modifier.background(
                        Brush.linearGradient(listOf(NeonViolet, ElectricBlue))
                    ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pausar" else "Reproducir",
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }

            IconButton(
                onClick = onNext,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("btn_next")
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Siguiente canción",
                    tint = TextPrimary,
                    modifier = Modifier.size(30.dp)
                )
            }

            IconButton(
                onClick = onVolumeUp,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("btn_volume_up")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = "Subir volumen ($volumePercent%)",
                    tint = TextSecondary
                )
            }
        }
    }
}

@Composable
fun CandidateOptionCard(
    candidate: DjCandidateOption,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    onFavorite: (() -> Unit)? = null,
    isFavorited: Boolean = false
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("candidate_card_${candidate.title.take(12)}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = DeckSurfaceElevated),
        border = BorderStroke(1.dp, DeckStroke),
        onClick = onSelect
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(NeonViolet.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = NeonCyanGlow
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = candidate.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = listOf(candidate.artist, candidate.eraOrAlbum)
                    .filter { it.isNotBlank() }
                    .joinToString(" • ")
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NeonCyanGlow,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (candidate.reason.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = candidate.reason,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (onFavorite != null) {
                IconButton(
                    onClick = onFavorite,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = if (isFavorited) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Guardar en favoritos",
                        tint = if (isFavorited) StatusCoral else TextSecondary
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = "Abrir búsqueda",
                tint = NeonVioletBright
            )
        }
    }
}
