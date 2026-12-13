package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.ai.DjCandidateOption
import com.example.ui.DjChatMessage
import com.example.ui.FamousDjUiState
import com.example.ui.components.ActionStatusBadge
import com.example.ui.components.CandidateOptionCard
import com.example.ui.components.DjErrorBannerCard
import com.example.ui.components.DjQuickActionsStrip
import com.example.ui.components.DjStatusPill
import com.example.ui.components.DjVoiceOrb
import com.example.ui.components.GenreBridgeDialog
import com.example.ui.components.SoundWaveVisualizer
import com.example.ui.theme.DeckStroke
import com.example.ui.theme.DeckSurface
import com.example.ui.theme.DeckSurfaceElevated
import com.example.ui.theme.NeonCyanGlow
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.NeonVioletBright
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.StatusCoral
import com.example.ui.theme.StudioMidnight
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun VoiceDjScreen(
    uiState: FamousDjUiState,
    onRequestMicAndListen: () -> Unit,
    onCancelListening: () -> Unit,
    onStopSpeaking: () -> Unit,
    onSendTextPrompt: (String) -> Unit,
    onSelectCandidate: (DjCandidateOption) -> Unit,
    onSaveCandidate: (DjCandidateOption) -> Unit,
    onToggleContinuousMode: (Boolean) -> Unit,
    onClearConversation: () -> Unit,
    onQueryCurrentTrack: () -> Unit,
    onCuratedSetlist: () -> Unit,
    onGenreBridge: (String) -> Unit,
    onTrackStory: () -> Unit,
    onDismissError: () -> Unit,
    onToggleBackgroundWakeAbril: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var inputText by remember { mutableStateOf("") }
    var showBridgeDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(uiState.chatMessages.size) {
        if (uiState.chatMessages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.chatMessages.lastIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBlack)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header + Continuous conversation toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Abril • DJ por voz",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
                Text(
                    text = "Reproductor: ${uiState.selectedApp?.displayName ?: "No definido"}" +
                        if (uiState.isAbrilBackgroundListening) " • Escucha 'Abril' activa" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = NeonCyanGlow
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                DjStatusPill(status = uiState.djStatus)
                IconButton(
                    onClick = onClearConversation,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Reiniciar conversación",
                        tint = TextSecondary
                    )
                }
            }
        }

        // Continuous conversation card (visible & user-controlled only)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = DeckSurface,
            border = BorderStroke(1.dp, DeckStroke),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Modo conversación continua",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Vuelve a escuchar tras responder preguntas en pantalla",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
                Switch(
                    checked = uiState.settings.continuousConversationEnabled,
                    onCheckedChange = onToggleContinuousMode,
                    modifier = Modifier.testTag("switch_continuous_conversation")
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = DeckSurface,
            border = BorderStroke(1.dp, DeckStroke),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Responder a \"Abril\" en segundo plano",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Funciona con pantalla apagada o usando otras aplicaciones",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
                Switch(
                    checked = uiState.settings.backgroundWakeAbrilEnabled,
                    onCheckedChange = onToggleBackgroundWakeAbril,
                    modifier = Modifier.testTag("switch_bg_wake_abril")
                )
            }
        }

        uiState.aiErrorMessage?.let { err ->
            DjErrorBannerCard(
                message = err,
                onDismiss = onDismissError,
                onRetry = onRequestMicAndListen
            )
        }

        // Chat stream
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(uiState.chatMessages, key = { it.id }) { msg ->
                DjMessageBubble(
                    message = msg,
                    favoriteTitles = uiState.memory.tracks.map { it.title },
                    onSelectCandidate = onSelectCandidate,
                    onSaveCandidate = onSaveCandidate
                )
            }
        }

        DjQuickActionsStrip(
            onQueryTrack = onQueryCurrentTrack,
            onCuratedSetlist = onCuratedSetlist,
            onOpenGenreBridge = { showBridgeDialog = true },
            onTrackStory = onTrackStory
        )

        // Soundwave + Voice Orb
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = StudioMidnight,
            border = BorderStroke(1.dp, DeckStroke),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (uiState.partialTranscript.isNotBlank() &&
                    uiState.voiceState == com.example.voice.VoiceListeningState.LISTENING
                ) {
                    Text(
                        text = "\"${uiState.partialTranscript}\"",
                        style = MaterialTheme.typography.bodyLarge,
                        color = NeonCyanGlow
                    )
                }

                SoundWaveVisualizer(
                    voiceState = uiState.voiceState,
                    audioLevel = uiState.audioLevel,
                    isMusicPlaying = uiState.playbackState.isPlaying,
                    height = 46.dp
                )

                DjVoiceOrb(
                    voiceState = uiState.voiceState,
                    isAiBusy = uiState.isAiBusy,
                    audioLevel = uiState.audioLevel,
                    onStartListening = onRequestMicAndListen,
                    onCancelListening = onCancelListening,
                    onStopSpeaking = onStopSpeaking
                )

                // Text fallback input bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text("Ej: Abril, pon norteño clásico o ecualizador banda")
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (inputText.isNotBlank()) {
                                    onSendTextPrompt(inputText)
                                    inputText = ""
                                }
                            }
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NeonCyanGlow,
                            unfocusedBorderColor = DeckStroke,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("voice_text_input")
                    )
                    IconButton(
                        onClick = {
                            if (inputText.isNotBlank()) {
                                onSendTextPrompt(inputText)
                                inputText = ""
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("voice_text_send")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Enviar instrucción",
                            tint = NeonCyanGlow
                        )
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

@Composable
private fun DjMessageBubble(
    message: DjChatMessage,
    favoriteTitles: List<String>,
    onSelectCandidate: (DjCandidateOption) -> Unit,
    onSaveCandidate: (DjCandidateOption) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.isUser) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (message.isUser) 18.dp else 4.dp,
                bottomEnd = if (message.isUser) 4.dp else 18.dp
            ),
            color = when {
                message.isError -> StatusCoral.copy(alpha = 0.16f)
                message.isUser -> NeonViolet.copy(alpha = 0.28f)
                else -> DeckSurfaceElevated
            },
            border = BorderStroke(
                1.dp,
                when {
                    message.isError -> StatusCoral
                    message.isUser -> NeonVioletBright.copy(alpha = 0.6f)
                    else -> DeckStroke
                }
            ),
            modifier = Modifier.fillMaxWidth(0.92f)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = if (message.isUser) "TÚ" else "ABRIL DJ",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (message.isUser) NeonVioletBright else NeonCyanGlow
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary
                )
                if (message.djReason.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Nota DJ: ${message.djReason}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }
        }

        message.actionReport?.let { report ->
            ActionStatusBadge(report = report)
        }

        if (message.candidates.isNotEmpty()) {
            message.candidates.forEach { candidate ->
                val isFav = favoriteTitles.any { it.equals(candidate.title, ignoreCase = true) }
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
