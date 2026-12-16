package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.music.InstalledMusicApp
import com.example.ui.FamousDjUiState
import com.example.ui.components.ActionStatusBadge
import com.example.ui.theme.DeckStroke
import com.example.ui.theme.DeckSurface
import com.example.ui.theme.DeckSurfaceElevated
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonCyanGlow
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCoral
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

@Composable
fun ConnectedAppsScreen(
    uiState: FamousDjUiState,
    onBack: () -> Unit,
    onRefreshApps: () -> Unit,
    onSelectDefaultApp: (InstalledMusicApp) -> Unit,
    onOpenApp: (InstalledMusicApp) -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ObsidianBlack,
        topBar = {
            SubScreenTopBar(
                title = "Aplicaciones conectadas",
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = onRefreshApps,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Volver a detectar aplicaciones",
                            tint = NeonCyanGlow
                        )
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "Famous DJ detecta automáticamente los reproductores musicales instalados y usa intents o enlaces profundos oficiales.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }

            uiState.lastActionReport?.let { report ->
                item {
                    ActionStatusBadge(report = report)
                }
            }

            items(uiState.installedApps, key = { it.packageName }) { app ->
                val isSelected = uiState.selectedApp?.packageName == app.packageName
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) DeckSurfaceElevated else DeckSurface
                    ),
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) NeonCyanGlow else DeckStroke
                    ),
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = app.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                            Text(
                                text = if (app.isInstalled) "INSTALADA" else "NO DETECTADA",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (app.isInstalled) StatusEmerald else StatusAmber
                            )
                        }

                        Text(
                            text = app.notes,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { onSelectDefaultApp(app) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isSelected) StatusEmerald else NeonViolet
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                            ) {
                                if (isSelected) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Predeterminada")
                                } else {
                                    Text("Seleccionar")
                                }
                            }
                            OutlinedButton(
                                onClick = { onOpenApp(app) },
                                enabled = app.isInstalled,
                                border = BorderStroke(1.dp, ElectricBlue),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Abrir app")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PreferencesScreen(
    uiState: FamousDjUiState,
    onBack: () -> Unit,
    onToggleMemory: (Boolean) -> Unit,
    onToggleExplain: (Boolean) -> Unit,
    onToggleAvoidRepeats: (Boolean) -> Unit,
    onSelectEnergy: (String) -> Unit,
    onClearAllMemory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val energyOptions = listOf("Relajado", "Equilibrado", "Alto")

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ObsidianBlack,
        topBar = { SubScreenTopBar(title = "Preferencias musicales", onBack = onBack) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                TogglePreferenceCard(
                    title = "Memoria musical en la nube",
                    description = "Guarda artistas, géneros, canciones favoritas e historial en tu cuenta para personalizar recomendaciones.",
                    checked = uiState.settings.memoryEnabled,
                    onCheckedChange = onToggleMemory,
                    tag = "pref_memory_toggle"
                )
            }

            item {
                TogglePreferenceCard(
                    title = "Explicar recomendaciones del DJ",
                    description = "El DJ explica brevemente por qué elige una canción o transición sin saturar la charla.",
                    checked = uiState.settings.djExplainRecommendations,
                    onCheckedChange = onToggleExplain,
                    tag = "pref_explain_toggle"
                )
            }

            item {
                TogglePreferenceCard(
                    title = "Evitar canciones repetidas",
                    description = "Indica a Gemini que evite recomendar temas solicitados recientemente.",
                    checked = uiState.settings.djAvoidRepeats,
                    onCheckedChange = onToggleAvoidRepeats,
                    tag = "pref_repeats_toggle"
                )
            }

            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = DeckSurface),
                    border = BorderStroke(1.dp, DeckStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Energía predeterminada del DJ",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            energyOptions.forEach { option ->
                                FilterChip(
                                    selected = uiState.settings.djEnergyLevel == option,
                                    onClick = { onSelectEnergy(option) },
                                    label = { Text(option) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                )
                            }
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = onClearAllMemory,
                    border = BorderStroke(1.dp, StatusCoral),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("btn_clear_all_memory")
                ) {
                    Text("Eliminar toda la memoria musical", color = StatusCoral)
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(
    uiState: FamousDjUiState,
    onBack: () -> Unit,
    onToggleTts: (Boolean) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onToggleContinuous: (Boolean) -> Unit,
    onRequestMicPermission: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onResetPreferences: () -> Unit,
    onSignOut: () -> Unit,
    onToggleNotificationPanel: (Boolean) -> Unit = {},
    onToggleBackgroundWakeAbril: (Boolean) -> Unit = {},
    onOpenEqualizer: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ObsidianBlack,
        topBar = { SubScreenTopBar(title = "Configuración", onBack = onBack) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = DeckSurface),
                    border = BorderStroke(1.dp, DeckStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Cuenta y sincronización en la nube",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = uiState.userEmail.ifBlank { "Sesión de Google activa" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = NeonCyanGlow
                        )
                        if (uiState.cloudSyncError != null) {
                            Text(
                                text = uiState.cloudSyncError,
                                style = MaterialTheme.typography.bodyMedium,
                                color = StatusCoral
                            )
                        }
                        OutlinedButton(
                            onClick = onSignOut,
                            border = BorderStroke(1.dp, StatusCoral),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("btn_sign_out")
                        ) {
                            Text("Cerrar sesión de Google", color = StatusCoral)
                        }
                    }
                }
            }

            item {
                TogglePreferenceCard(
                    title = "Respuestas habladas (TextToSpeech)",
                    description = "Famous DJ responde con voz natural en español mexicano.",
                    checked = uiState.settings.voiceTtsEnabled,
                    onCheckedChange = onToggleTts,
                    tag = "setting_tts_toggle"
                )
            }

            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = DeckSurface),
                    border = BorderStroke(1.dp, DeckStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Velocidad de voz del DJ (${String.format(Locale.US, "%.2fx", uiState.settings.voiceSpeechRate)})",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Slider(
                            value = uiState.settings.voiceSpeechRate,
                            onValueChange = onSpeechRateChange,
                            valueRange = 0.75f..1.45f
                        )
                    }
                }
            }

            item {
                TogglePreferenceCard(
                    title = "Panel de control en notificaciones",
                    description = "Muestra botones de Anterior, Play/Pausa, Siguiente y \"Abril\" en la barra de notificaciones y pantalla bloqueada.",
                    checked = uiState.settings.notificationPanelEnabled,
                    onCheckedChange = onToggleNotificationPanel,
                    tag = "setting_notification_panel_toggle"
                )
            }

            item {
                TogglePreferenceCard(
                    title = "Modo Abril en segundo plano",
                    description = "Escucha la palabra \"Abril\" y responde por voz aunque estés usando otras apps o con la pantalla apagada.",
                    checked = uiState.settings.backgroundWakeAbrilEnabled,
                    onCheckedChange = onToggleBackgroundWakeAbril,
                    tag = "setting_bg_wake_abril_toggle"
                )
            }

            item {
                OutlinedButton(
                    onClick = onOpenEqualizer,
                    border = BorderStroke(1.dp, NeonCyanGlow),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("setting_open_equalizer_btn")
                ) {
                    Text(
                        text = "Abrir Ecualizador IA (${uiState.eqState.activeProfileName})",
                        color = NeonCyanGlow
                    )
                }
            }

            item {
                TogglePreferenceCard(
                    title = "Conversación continua visible",
                    description = "Reactiva la escucha automática cuando Abril hace una pregunta en la pantalla DJ por voz.",
                    checked = uiState.settings.continuousConversationEnabled,
                    onCheckedChange = onToggleContinuous,
                    tag = "setting_continuous_toggle"
                )
            }

            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = DeckSurface),
                    border = BorderStroke(1.dp, DeckStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Estado de permisos",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (uiState.hasMicPermission) "Micrófono: Autorizado" else "Micrófono: Pendiente",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (uiState.hasMicPermission) StatusEmerald else StatusAmber
                            )
                            if (!uiState.hasMicPermission) {
                                Button(
                                    onClick = onRequestMicPermission,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text("Solicitar")
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (uiState.hasNotificationAccess) "Sesión multimedia: Autorizada" else "Sesión multimedia: Pendiente",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (uiState.hasNotificationAccess) StatusEmerald else StatusAmber
                            )
                            Button(
                                onClick = onOpenNotificationAccess,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text(if (uiState.hasNotificationAccess) "Ajustes" else "Autorizar")
                            }
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = onResetPreferences,
                    border = BorderStroke(1.dp, DeckStroke),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                ) {
                    Text("Restablecer configuración predeterminada", color = TextSecondary)
                }
            }
        }
    }
}

@Composable
fun AboutPermissionsScreen(
    uiState: FamousDjUiState,
    onBack: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ObsidianBlack,
        topBar = { SubScreenTopBar(title = "Información y permisos", onBack = onBack) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                InfoSectionCard(
                    title = "FAMOUS DJ v1.0",
                    body = "Asistente musical inteligente controlado por voz. Actúa como puente entre tus instrucciones habladas, Gemini (vía Firebase AI Logic) y tus reproductores compatibles instalados en Android."
                )
            }
            item {
                InfoSectionCard(
                    title = "Privacidad del micrófono y modo Abril",
                    body = "Por defecto el micrófono solo se activa al tocar el botón. Si activas explícitamente \"Modo Abril en segundo plano\", se inicia un servicio visible en notificaciones que procesa comandos al decir \"Abril\" sin almacenar grabaciones de audio."
                )
            }
            item {
                InfoSectionCard(
                    title = "Integración honesta con apps de música",
                    body = "Famous DJ respeta los términos de cada plataforma: no accede a datos privados, no descarga contenido protegido ni simula reproducciones. Cuando un reproductor no permite reproducción directa, abre la búsqueda oficial en esa aplicación."
                )
            }
            item {
                InfoSectionCard(
                    title = "Control de permisos y revocación",
                    body = "Micrófono: ${if (uiState.hasMicPermission) "Activo" else "No otorgado"}.\nAcceso a notificaciones multimedia (MediaSession): ${if (uiState.hasNotificationAccess) "Activo" else "Pendiente"}."
                )
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onOpenNotificationAccess,
                        colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                    ) {
                        Text("Sesión multimedia")
                    }
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        },
                        border = BorderStroke(1.dp, NeonCyanGlow),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                    ) {
                        Text("Permisos Android")
                    }
                }
            }
        }
    }
}

@Composable
private fun TogglePreferenceCard(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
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
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(modifier = Modifier.height(4.dp))
                Text(description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.testTag(tag)
            )
        }
    }
}

@Composable
private fun InfoSectionCard(title: String, body: String) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = DeckSurface),
        border = BorderStroke(1.dp, DeckStroke),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = NeonCyanGlow)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
    }
}
