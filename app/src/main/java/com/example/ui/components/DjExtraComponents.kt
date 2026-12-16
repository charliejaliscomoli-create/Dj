package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.util.Locale
import com.example.ui.theme.DeckStroke
import com.example.ui.theme.DeckSurface
import com.example.ui.theme.DeckSurfaceElevated
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonCyanGlow
import com.example.ui.theme.NeonVioletBright
import com.example.ui.theme.StatusCoral
import com.example.ui.theme.StudioMidnight
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun DjErrorBannerCard(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("dj_error_banner"),
        shape = RoundedCornerShape(16.dp),
        color = StatusCoral.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, StatusCoral.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = "Aviso",
                tint = StatusCoral,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                modifier = Modifier.weight(1f)
            )
            if (onRetry != null) {
                TextButton(
                    onClick = onRetry,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Reintentar", color = NeonCyanGlow)
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Cerrar aviso",
                    tint = TextSecondary
                )
            }
        }
    }
}

@Composable
fun DjQuickActionsStrip(
    onQueryTrack: () -> Unit,
    onCuratedSetlist: () -> Unit,
    onOpenGenreBridge: () -> Unit,
    onTrackStory: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        QuickDjPill(
            label = "¿Qué suena?",
            icon = Icons.Rounded.GraphicEq,
            testTag = "quick_action_what_playing",
            onClick = onQueryTrack
        )
        QuickDjPill(
            label = "Setlist 4 rolas",
            icon = Icons.AutoMirrored.Rounded.QueueMusic,
            testTag = "quick_action_setlist",
            onClick = onCuratedSetlist
        )
        QuickDjPill(
            label = "Puente de género",
            icon = Icons.Rounded.SwapHoriz,
            testTag = "quick_action_bridge",
            onClick = onOpenGenreBridge
        )
        QuickDjPill(
            label = "Dato DJ",
            icon = Icons.Rounded.Info,
            testTag = "quick_action_trivia",
            onClick = onTrackStory
        )
    }
}

@Composable
private fun QuickDjPill(
    label: String,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit
) {
    AssistChip(
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary
            )
        },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = NeonCyanGlow,
                modifier = Modifier.size(18.dp)
            )
        },
        colors = AssistChipDefaults.assistChipColors(
            containerColor = DeckSurfaceElevated
        ),
        border = BorderStroke(1.dp, DeckStroke),
        shape = RoundedCornerShape(50),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GenreBridgeDialog(
    currentMood: String,
    onSelectTargetGenre: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val destinations = listOf(
        "Norteño clásico",
        "Banda sinaloense",
        "Cumbia sonidera",
        "Rock en español",
        "Balada romántica",
        "Éxitos de los 90",
        "Lo-fi e instrumental",
        "Modo fiesta latina"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioMidnight,
        icon = {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = NeonCyanGlow
            )
        },
        title = {
            Text(
                text = "Puente musical inteligente",
                color = TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Sesión actual: $currentMood. Elige hacia qué género quieres hacer una transición gradual con Famous DJ:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    destinations.forEach { target ->
                        FilterChip(
                            selected = target.equals(currentMood, ignoreCase = true),
                            onClick = {
                                onSelectTargetGenre(target)
                                onDismiss()
                            },
                            label = { Text(target) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cerrar", color = NeonCyanGlow)
            }
        }
    )
}

@Composable
fun SleepTimerCard(
    remainingSec: Int?,
    onStartTimer: (Int) -> Unit,
    onCancelTimer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val options = listOf(15, 30, 45, 60)
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = DeckSurface),
        border = BorderStroke(1.dp, if (remainingSec != null) NeonCyanGlow.copy(alpha = 0.5f) else DeckStroke),
        modifier = modifier.fillMaxWidth()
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = null,
                        tint = NeonVioletBright
                    )
                    Text(
                        text = "Temporizador de cabina",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }
                if (remainingSec != null) {
                    Text(
                        text = formatDurationMs(remainingSec * 1000L),
                        style = MaterialTheme.typography.titleMedium,
                        color = NeonCyanGlow
                    )
                }
            }

            if (remainingSec != null) {
                OutlinedButton(
                    onClick = onCancelTimer,
                    border = BorderStroke(1.dp, StatusCoral),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("btn_cancel_sleep_timer")
                ) {
                    Text("Cancelar temporizador", color = StatusCoral)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    options.forEach { mins ->
                        OutlinedButton(
                            onClick = { onStartTimer(mins) },
                            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("btn_timer_$mins")
                        ) {
                            Text("${mins}m", color = TextPrimary, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

fun formatDurationMs(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
