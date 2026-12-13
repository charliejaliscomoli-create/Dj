package com.example.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.DjCandidateOption
import com.example.ui.FamousDjUiState
import com.example.ui.components.ActionStatusBadge
import com.example.ui.components.CandidateOptionCard
import com.example.ui.components.SleepTimerCard
import com.example.ui.components.SoundWaveVisualizer
import com.example.ui.components.TransportControlBar
import com.example.ui.components.formatDurationMs
import com.example.ui.theme.DeckStroke
import com.example.ui.theme.DeckSurface
import com.example.ui.theme.NeonCyanGlow
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.NeonVioletBright
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StudioMidnight
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay

@Composable
fun NowPlayingScreen(
    uiState: FamousDjUiState,
    onRefreshSession: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onVolumeDown: () -> Unit,
    onVolumeUp: () -> Unit,
    onSaveFavorite: () -> Unit,
    onFindSimilar: () -> Unit,
    onProposeNext: () -> Unit,
    onTrackStory: () -> Unit,
    onStartSleepTimer: (Int) -> Unit,
    onCancelSleepTimer: () -> Unit,
    onSelectCandidate: (DjCandidateOption) -> Unit,
    onSaveCandidate: (DjCandidateOption) -> Unit,
    onOpenEqualizer: () -> Unit = {},
    onTuneEqWithAi: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val pb = uiState.playbackState
    var liveElapsedMs by remember(pb.title, pb.positionMs, pb.isPlaying) {
        mutableLongStateOf(pb.livePositionAt())
    }
    LaunchedEffect(pb.isPlaying, pb.positionMs, pb.lastPositionUpdateMs, pb.durationMs) {
        liveElapsedMs = pb.livePositionAt()
        while (pb.isPlaying && pb.durationMs > 0L) {
            delay(1_000L)
            liveElapsedMs = pb.livePositionAt(SystemClock.elapsedRealtime())
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBlack),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Reproductor actual",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
                IconButton(
                    onClick = onRefreshSession,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Actualizar sesión",
                        tint = NeonCyanGlow
                    )
                }
            }
        }

        if (!uiState.hasNotificationAccess) {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = StatusAmber.copy(alpha = 0.12f)),
                    border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Estado: Pendiente de autorización",
                            style = MaterialTheme.typography.titleMedium,
                            color = StatusAmber
                        )
                        Text(
                            text = "Para leer en tiempo real qué canción está sonando en YouTube Music, Spotify u otros reproductores, autoriza el acceso a notificaciones multimedia en Ajustes de Android.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                        Button(
                            onClick = onOpenNotificationSettings,
                            colors = ButtonDefaults.buttonColors(containerColor = StatusAmber),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("now_playing_authorize_btn")
                        ) {
                            Icon(Icons.Rounded.LockOpen, contentDescription = null, tint = ObsidianBlack)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Autorizar en Ajustes", color = ObsidianBlack)
                        }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.cardColors(containerColor = StudioMidnight),
                border = BorderStroke(1.dp, DeckStroke),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Image(
                        painter = painterResource(id = R.drawable.img_dj_hero_backdrop_1796935311058),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .matchParentSize()
                            .alpha(0.35f)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(96.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(
                                    Brush.linearGradient(listOf(NeonViolet, NeonCyanGlow))
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            val artBitmap = pb.albumArt
                            if (artBitmap != null) {
                                Image(
                                    bitmap = artBitmap.asImageBitmap(),
                                    contentDescription = "Carátula de ${pb.title}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = TextPrimary,
                                    modifier = Modifier.size(44.dp)
                                )
                            }
                        }

                        Text(
                            text = if (pb.hasTrackInfo) pb.title else "Sin pista activa",
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = if (pb.hasTrackInfo) {
                                listOf(pb.artist, pb.album, pb.appName)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" • ")
                            } else {
                                pb.statusNote
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextSecondary
                        )

                        if (pb.durationMs > 0L) {
                            val progress = (liveElapsedMs.toFloat() / pb.durationMs.toFloat()).coerceIn(0f, 1f)
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                LinearProgressIndicator(
                                    progress = { progress },
                                    color = NeonCyanGlow,
                                    trackColor = DeckSurface,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = formatDurationMs(liveElapsedMs),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary
                                    )
                                    Text(
                                        text = formatDurationMs(pb.durationMs),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }

                        SoundWaveVisualizer(
                            voiceState = uiState.voiceState,
                            audioLevel = uiState.audioLevel,
                            isMusicPlaying = pb.isPlaying,
                            height = 60.dp
                        )

                        Text(
                            text = "Volumen multimedia: ${uiState.volumePercent}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = NeonCyanGlow
                        )
                    }
                }
            }
        }

        item {
            TransportControlBar(
                isPlaying = pb.isPlaying,
                volumePercent = uiState.volumePercent,
                onPrevious = onPrevious,
                onPlayPause = onTogglePlayPause,
                onNext = onNext,
                onVolumeDown = onVolumeDown,
                onVolumeUp = onVolumeUp
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onSaveFavorite,
                    enabled = pb.hasTrackInfo,
                    border = BorderStroke(1.dp, NeonVioletBright),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Rounded.FavoriteBorder, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Guardar rola")
                }

                Button(
                    onClick = onFindSimilar,
                    colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Similares")
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onProposeNext,
                    colors = ButtonDefaults.buttonColors(containerColor = DeckSurface),
                    border = BorderStroke(1.dp, NeonCyanGlow.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = "Siguiente tema DJ",
                        color = NeonCyanGlow,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = onTrackStory,
                    border = BorderStroke(1.dp, NeonVioletBright.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("now_playing_story_btn")
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = NeonVioletBright)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Dato DJ", color = TextPrimary, maxLines = 1)
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = DeckSurface),
                border = BorderStroke(1.dp, NeonViolet.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Equalizer, contentDescription = null, tint = NeonCyanGlow)
                            Column {
                                Text(
                                    text = "Ecualizador IA: ${uiState.eqState.activeProfileName}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "${uiState.eqState.detectedGenre} • ${uiState.eqState.rhythmFeel}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = NeonCyanGlow
                                )
                            }
                        }
                    }
                    Text(
                        text = uiState.eqState.aiExplanation,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenEqualizer,
                            border = BorderStroke(1.dp, NeonCyanGlow),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                        ) {
                            Text("Abrir EQ", color = NeonCyanGlow)
                        }
                        Button(
                            onClick = onTuneEqWithAi,
                            enabled = !uiState.eqState.isAnalyzingAi,
                            colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                        ) {
                            Text(if (uiState.eqState.isAnalyzingAi) "Ajustando..." else "Ajustar IA")
                        }
                    }
                }
            }
        }

        item {
            SleepTimerCard(
                remainingSec = uiState.sleepTimerRemainingSec,
                onStartTimer = onStartSleepTimer,
                onCancelTimer = onCancelSleepTimer
            )
        }

        uiState.lastActionReport?.let { report ->
            item {
                ActionStatusBadge(report = report)
            }
        }

        if (uiState.activeCandidates.isNotEmpty()) {
            item {
                Text(
                    text = "Propuestas del DJ",
                    style = MaterialTheme.typography.titleMedium,
                    color = NeonCyanGlow
                )
            }
            items(uiState.activeCandidates) { candidate ->
                val isFav = uiState.memory.tracks.any {
                    it.title.equals(candidate.title, ignoreCase = true)
                }
                CandidateOptionCard(
                    candidate = candidate,
                    onSelect = { onSelectCandidate(candidate) },
                    onFavorite = { onSaveCandidate(candidate) },
                    isFavorited = isFav
                )
            }
        }
    }
}
