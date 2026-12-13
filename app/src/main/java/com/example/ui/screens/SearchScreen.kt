package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import com.example.music.InstalledMusicApp
import com.example.ui.FamousDjUiState
import com.example.ui.components.ActionStatusBadge
import com.example.ui.components.CandidateOptionCard
import com.example.ui.components.PlayerChipSelector
import com.example.ui.theme.DeckStroke
import com.example.ui.theme.DeckSurface
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonCyanGlow
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    uiState: FamousDjUiState,
    onInterpretWithAi: (String) -> Unit,
    onDirectPlayerSearch: (String) -> Unit,
    onSelectPlayer: (InstalledMusicApp) -> Unit,
    onSelectCandidate: (DjCandidateOption) -> Unit,
    onSaveCandidate: (DjCandidateOption) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }

    val exampleQueries = remember {
        listOf(
            "La canción que dice amor eterno",
            "Los mejores éxitos de Los Bukis",
            "Mezcla de norteño y banda",
            "Éxitos de Vicente Fernández de los años 80",
            "Rock en español de los 90",
            "Música instrumental para trabajar"
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBlack),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "Buscador musical inteligente",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Describe una letra, artista, época o mezcla. Gemini interpreta tu intención y la envía al reproductor elegido.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }

        item {
            PlayerChipSelector(
                apps = uiState.installedApps,
                selectedApp = uiState.selectedApp,
                onSelectApp = onSelectPlayer
            )
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("¿Qué quieres escuchar?") },
                placeholder = { Text("Ej. Pon la canción que dice amor eterno") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = NeonCyanGlow
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = { query = "" },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Limpiar búsqueda",
                                tint = TextSecondary
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        if (query.isNotBlank()) onInterpretWithAi(query)
                    }
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NeonCyanGlow,
                    unfocusedBorderColor = DeckStroke,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_input_field")
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { if (query.isNotBlank()) onInterpretWithAi(query) },
                    enabled = query.isNotBlank() && !uiState.isAiBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("search_ai_button")
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Interpretar con DJ")
                }

                OutlinedButton(
                    onClick = { if (query.isNotBlank()) onDirectPlayerSearch(query) },
                    enabled = query.isNotBlank(),
                    border = BorderStroke(1.dp, ElectricBlue),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("search_direct_button")
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Abrir directa")
                }
            }
        }

        if (uiState.isAiBusy) {
            item {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = NeonCyanGlow
                )
            }
        }

        uiState.lastActionReport?.let { report ->
            item {
                ActionStatusBadge(report = report)
            }
        }

        if (uiState.activeCandidates.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Opciones detectadas (elige una para abrir en ${uiState.selectedApp?.displayName ?: "tu app"})",
                        style = MaterialTheme.typography.titleMedium,
                        color = NeonCyanGlow
                    )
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

        item {
            Text(
                text = "Ejemplos de búsqueda natural",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                exampleQueries.forEach { sample ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = DeckSurface,
                        border = BorderStroke(1.dp, DeckStroke),
                        onClick = {
                            query = sample
                            onInterpretWithAi(sample)
                        },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(
                            text = sample,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }
}
