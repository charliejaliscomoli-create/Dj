package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.DjCandidateOption
import com.example.music.DjSessionPreset
import com.example.music.InstalledMusicApp
import com.example.ui.FamousDjUiState
import com.example.ui.components.ActionStatusBadge
import com.example.ui.components.CandidateOptionCard
import com.example.ui.components.DjErrorBannerCard
import com.example.ui.components.DjQuickActionsStrip
import com.example.ui.components.DjStatusPill
import com.example.ui.components.DjVoiceOrb
import com.example.ui.components.FamousDjLogo
import com.example.ui.components.GenreBridgeDialog
import com.example.ui.components.PlayerChipSelector
import com.example.ui.components.SoundWaveVisualizer
import com.example.ui.components.TransportControlBar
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
import com.example.ui.theme.StudioMidnight
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun HomeScreen(
    uiState: FamousDjUiState,
    onRequestMicAndListen: () -> Unit,
    onCancelListening: () -> Unit,
    onStopSpeaking: () -> Unit,
    onSelectPlayer: (InstalledMusicApp) -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onVolumeDown: () -> Unit,
    onVolumeUp: () -> Unit,
    onLaunchPreset: (DjSessionPreset) -> Unit,
    onSelectCandidate: (DjCandidateOption) -> Unit,
    onSaveCandidate: (DjCandidateOption) -> Unit,
    onSaveSetlist: () -> Unit,
    onProposeNextTrack: () -> Unit,
    onQueryCurrentTrack: () -> Unit,
    onCuratedSetlist: () -> Unit,
    onGenreBridge: (String) -> Unit,
    onTrackStory: () -> Unit,
    onDismissError: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onNavigateToVoiceDj: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToApps: () -> Unit,
    onNavigateToNowPlaying: () -> Unit,
    onNavigateToEqualizer: () -> Unit = {},
    onToggleNotificationPanel: (Boolean) -> Unit = {},
    onToggleBackgroundWakeAbril: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showBridgeDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBlack),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1 & 5. Logotipo FAMOUS DJ + Indicador de estado del DJ
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FamousDjLogo()
                DjStatusPill(status = uiState.djStatus)
            }
        }

        // 2, 3 & 4. Hero Deck: Saludo del asistente + Visualizador de ondas + Botón principal para hablar
        item {
            Card(
                shape = RoundedCornerShape(28.dp),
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
                            .alpha(0.30f)
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        ObsidianBlack.copy(alpha = 0.55f),
                                        StudioMidnight.copy(alpha = 0.92f)
                                    )
                                )
                            )
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.Start
                        ) {
                            Text(
                                text = uiState.greeting,
                                style = MaterialTheme.typography.headlineMedium,
                                color = TextPrimary
                            )
                            val latestMsg = uiState.chatMessages.lastOrNull { !it.isUser }?.text
                                ?: "Toca el micrófono para pedirme música, una sesión o controlar tu reproductor."
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (uiState.partialTranscript.isNotBlank() &&
                                    uiState.djStatus == com.example.ui.DjAssistantStatus.LISTENING
                                ) {
                                    "\"${uiState.partialTranscript}\""
                                } else {
                                    latestMsg
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextSecondary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        SoundWaveVisualizer(
                            voiceState = uiState.voiceState,
                            audioLevel = uiState.audioLevel,
                            isMusicPlaying = uiState.playbackState.isPlaying,
                            height = 68.dp
                        )

                        DjVoiceOrb(
                            voiceState = uiState.voiceState,
                            isAiBusy = uiState.isAiBusy,
                            audioLevel = uiState.audioLevel,
                            onStartListening = onRequestMicAndListen,
                            onCancelListening = onCancelListening,
                            onStopSpeaking = onStopSpeaking
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onNavigateToVoiceDj,
                                border = BorderStroke(1.dp, NeonViolet.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("home_open_voice_console")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = null,
                                    tint = NeonCyanGlow,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Modo conversación", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Button(
                                onClick = onProposeNextTrack,
                                colors = ButtonDefaults.buttonColors(containerColor = DeckSurfaceElevated),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("home_propose_next")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = NeonVioletBright,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Proponer tema", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        // Error banner if mic/AI/cloud sync error is active
        val visibleError = uiState.aiErrorMessage ?: uiState.cloudSyncError
        if (!visibleError.isNullOrBlank()) {
            item {
                DjErrorBannerCard(
                    message = visibleError,
                    onDismiss = onDismissError,
                    onRetry = if (uiState.aiErrorMessage != null) onRequestMicAndListen else null
                )
            }
        }

        // Quick DJ intelligence actions
        item {
            DjQuickActionsStrip(
                onQueryTrack = onQueryCurrentTrack,
                onCuratedSetlist = onCuratedSetlist,
                onOpenGenreBridge = { showBridgeDialog = true },
                onTrackStory = onTrackStory
            )
        }

        // Honest action report / permission feedback if present
        uiState.lastActionReport?.let { report ->
            item {
                ActionStatusBadge(report = report)
            }
        }

        // Abril Background + Notification Panel + AI Equalizer deck
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = DeckSurfaceElevated),
                border = BorderStroke(1.dp, NeonViolet.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = NeonCyanGlow,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = "Panel de control en notificaciones",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Controles y botón \"Abril\" sobre otras apps y pantalla bloqueada",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                            }
                        }
                        Switch(
                            checked = uiState.settings.notificationPanelEnabled,
                            onCheckedChange = onToggleNotificationPanel,
                            modifier = Modifier.testTag("home_notification_panel_switch")
                        )
                    }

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
                                imageVector = Icons.Rounded.Hearing,
                                contentDescription = null,
                                tint = NeonVioletBright,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = "Modo Abril en segundo plano",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Responde al decir \"Abril\" aunque estés en otras apps o con pantalla apagada",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                            }
                        }
                        Switch(
                            checked = uiState.settings.backgroundWakeAbrilEnabled,
                            onCheckedChange = onToggleBackgroundWakeAbril,
                            modifier = Modifier.testTag("home_bg_wake_abril_switch")
                        )
                    }

                    OutlinedButton(
                        onClick = onNavigateToEqualizer,
                        border = BorderStroke(1.dp, NeonCyanGlow.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("home_open_equalizer_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Equalizer,
                            contentDescription = null,
                            tint = NeonCyanGlow,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Ecualizador IA: ${uiState.eqState.activeProfileName} (${if (uiState.eqState.aiAutoMode) "Auto por canción" else "Manual"})",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = TextPrimary
                        )
                    }
                }
            }
        }

        // 7. Reproductor seleccionado
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Reproductor seleccionado",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    TextButton(
                        onClick = onNavigateToApps,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SettingsApplications,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Gestionar apps")
                    }
                }
                PlayerChipSelector(
                    apps = uiState.installedApps,
                    selectedApp = uiState.selectedApp,
                    onSelectApp = onSelectPlayer
                )
            }
        }

        // 6 & 8. Canción actualmente reproducida + Controles de reproducción
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = DeckSurface),
                border = BorderStroke(1.dp, DeckStroke),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onNavigateToNowPlaying)
                    .testTag("home_now_playing_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    Brush.linearGradient(listOf(NeonViolet, NeonCyan))
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            val pb = uiState.playbackState
                            Text(
                                text = when {
                                    pb.hasTrackInfo -> pb.title.ifBlank { "Pista activa" }
                                    pb.hasSessionAccess -> "Sin canción activa detectada"
                                    else -> "Lectura de sesión pendiente"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    pb.hasTrackInfo -> listOf(pb.artist, pb.appName)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" • ")
                                    pb.hasSessionAccess -> "Reproduce música en tu app para ver metadatos"
                                    else -> "Autoriza acceso multimedia para leer la pista actual"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!uiState.hasNotificationAccess) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = StatusAmber.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.5f)),
                                onClick = onOpenNotificationSettings,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.LockOpen,
                                        contentDescription = "Autorizar lectura",
                                        tint = StatusAmber,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Autorizar",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = StatusAmber
                                    )
                                }
                            }
                        }
                    }

                    TransportControlBar(
                        isPlaying = uiState.playbackState.isPlaying,
                        volumePercent = uiState.volumePercent,
                        onPrevious = onPrevious,
                        onPlayPause = onTogglePlayPause,
                        onNext = onNext,
                        onVolumeDown = onVolumeDown,
                        onVolumeUp = onVolumeUp
                    )
                }
            }
        }

        // Active Gemini AI recommendations / disambiguation candidates if any
        if (uiState.activeCandidates.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Sugerencias del DJ",
                            style = MaterialTheme.typography.titleMedium,
                            color = NeonCyanGlow
                        )
                        TextButton(
                            onClick = onSaveSetlist,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text("Guardar set", color = NeonVioletBright)
                        }
                    }
                    if (uiState.lastDjReason.isNotBlank()) {
                        Text(
                            text = uiState.lastDjReason,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }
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

        // 9. Recomendaciones musicales (Sesiones DJ)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Sesiones de DJ inteligente",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = uiState.settings.djActiveSessionMood,
                        style = MaterialTheme.typography.labelMedium,
                        color = NeonVioletBright
                    )
                }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(uiState.sessionPresets, key = { it.id }) { preset ->
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = DeckSurfaceElevated),
                            border = BorderStroke(1.dp, DeckStroke),
                            onClick = { onLaunchPreset(preset) },
                            modifier = Modifier
                                .width(205.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("preset_card_${preset.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                        contentDescription = null,
                                        tint = NeonCyanGlow,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = preset.genreOrEra,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = NeonCyanGlow,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = preset.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = preset.subtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 10. Acceso al historial
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = DeckSurface),
                border = BorderStroke(1.dp, DeckStroke),
                onClick = onNavigateToHistory,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("home_history_access")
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
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = NeonVioletBright
                            )
                            Text(
                                text = "Historial reciente",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                        }
                        Text(
                            text = "${uiState.memory.history.size}${if (uiState.cloudPagination.hasMoreHistory) "+" else ""} registros",
                            style = MaterialTheme.typography.labelMedium,
                            color = NeonCyanGlow
                        )
                    }
                    val recent = uiState.memory.history.take(2)
                    if (recent.isEmpty()) {
                        Text(
                            text = "Aún no hay solicitudes guardadas. Pídele una canción a Famous DJ para comenzar.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    } else {
                        recent.forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = item.resolvedQuery.ifBlank { item.userPrompt },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = item.actionStatusLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NeonCyanGlow
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBridgeDialog) {
        GenreBridgeDialog(
            currentMood = uiState.settings.djActiveSessionMood,
            onSelectTargetGenre = onGenreBridge,
            onDismiss = { showBridgeDialog = false }
        )
    }
}
