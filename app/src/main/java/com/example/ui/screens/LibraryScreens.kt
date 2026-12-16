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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.FavoriteArtistEntity
import com.example.data.FavoriteGenreEntity
import com.example.data.FavoriteTrackEntity
import com.example.data.PreferredPlaylistEntity
import com.example.music.DjSessionPreset
import com.example.ui.FamousDjUiState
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class HubDestinationItem(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val testTag: String,
    val onClick: () -> Unit
)

@Composable
fun LibraryHubScreen(
    uiState: FamousDjUiState,
    onOpenPlaylists: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenPreferences: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenEqualizer: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val installedCount = uiState.installedApps.count { it.isInstalled }
    val items = listOf(
        HubDestinationItem(
            title = "Ecualizador con IA",
            subtitle = "${uiState.eqState.activeProfileName} • ${if (uiState.eqState.aiAutoMode) "Ajuste automático por canción" else "Modo manual"}",
            icon = Icons.Rounded.Equalizer,
            testTag = "hub_equalizer",
            onClick = onOpenEqualizer
        ),
        HubDestinationItem(
            title = "Playlists y Sesiones DJ",
            subtitle = "${uiState.sessionPresets.size} sesiones inteligentes • ${uiState.memory.playlists.size}${if (uiState.cloudPagination.hasMorePlaylists) "+" else ""} guardadas",
            icon = Icons.AutoMirrored.Rounded.QueueMusic,
            testTag = "hub_playlists",
            onClick = onOpenPlaylists
        ),
        HubDestinationItem(
            title = "Favoritos",
            subtitle = "${uiState.memory.artists.size}${if (uiState.cloudPagination.hasMoreArtists) "+" else ""} artistas • ${uiState.memory.genres.size}${if (uiState.cloudPagination.hasMoreGenres) "+" else ""} géneros • ${uiState.memory.tracks.size}${if (uiState.cloudPagination.hasMoreTracks) "+" else ""} canciones",
            icon = Icons.Rounded.Favorite,
            testTag = "hub_favorites",
            onClick = onOpenFavorites
        ),
        HubDestinationItem(
            title = "Historial de solicitudes",
            subtitle = "${uiState.memory.history.size}${if (uiState.cloudPagination.hasMoreHistory) "+" else ""} solicitudes registradas en tu cuenta",
            icon = Icons.Rounded.History,
            testTag = "hub_history",
            onClick = onOpenHistory
        ),
        HubDestinationItem(
            title = "Aplicaciones conectadas",
            subtitle = "$installedCount reproductores detectados en este teléfono",
            icon = Icons.Rounded.Apps,
            testTag = "hub_apps",
            onClick = onOpenApps
        ),
        HubDestinationItem(
            title = "Preferencias musicales",
            subtitle = "Estilo del DJ, memoria en la nube y no repetición",
            icon = Icons.Rounded.Tune,
            testTag = "hub_preferences",
            onClick = onOpenPreferences
        ),
        HubDestinationItem(
            title = "Configuración de voz",
            subtitle = if (uiState.settings.voiceTtsEnabled) "Voz natural activa (${uiState.settings.voiceLanguageTag})" else "Respuestas habladas silenciadas",
            icon = Icons.Rounded.Settings,
            testTag = "hub_settings",
            onClick = onOpenSettings
        ),
        HubDestinationItem(
            title = "Información y permisos",
            subtitle = "Privacidad, micrófono, acceso multimedia y compatibilidad",
            icon = Icons.Rounded.Info,
            testTag = "hub_about",
            onClick = onOpenAbout
        )
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBlack),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Biblioteca y Cabina",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Administra tu memoria musical sincronizada, apps conectadas, preferencias del DJ y permisos.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }

        items(items) { item ->
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = DeckSurface),
                border = BorderStroke(1.dp, DeckStroke),
                onClick = item.onClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag(item.testTag)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = null,
                        tint = NeonCyanGlow,
                        modifier = Modifier.size(26.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = item.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = TextSecondary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubScreenTopBar(
    title: String,
    onBack: () -> Unit,
    actions: @Composable () -> Unit = {}
) {
    TopAppBar(
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        navigationIcon = {
            IconButton(
                onClick = onBack,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Volver",
                    tint = TextPrimary
                )
            }
        },
        actions = { actions() },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = StudioMidnight)
    )
}

@Composable
fun PlaylistsScreen(
    uiState: FamousDjUiState,
    onBack: () -> Unit,
    onLaunchPreset: (DjSessionPreset) -> Unit,
    onSearchPlaylist: (String) -> Unit,
    onAddPlaylist: (String, String) -> Unit,
    onUpdatePlaylist: (PreferredPlaylistEntity) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    onLoadMorePlaylists: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var editingPlaylist by remember { mutableStateOf<PreferredPlaylistEntity?>(null) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ObsidianBlack,
        topBar = { SubScreenTopBar(title = "Playlists y Sesiones", onBack = onBack) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = NeonViolet,
                contentColor = TextPrimary,
                modifier = Modifier.testTag("fab_add_playlist")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Agregar playlist")
            }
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
                    text = "Tus playlists preferidas",
                    style = MaterialTheme.typography.titleMedium,
                    color = NeonCyanGlow
                )
            }
            if (uiState.memory.playlists.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = DeckSurface),
                        border = BorderStroke(1.dp, DeckStroke),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No tienes playlists guardadas aún. Toca + para registrar tus playlists favoritas.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(uiState.memory.playlists, key = { it.cloudId.ifBlank { it.id.toString() } }) { pl ->
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = DeckSurfaceElevated),
                        border = BorderStroke(1.dp, DeckStroke),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pl.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text(pl.moodOrGenre, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                            }
                            IconButton(
                                onClick = { onSearchPlaylist(pl.searchQuery) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Buscar playlist", tint = NeonCyanGlow)
                            }
                            IconButton(
                                onClick = { editingPlaylist = pl },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Editar", tint = TextSecondary)
                            }
                            IconButton(
                                onClick = { onDeletePlaylist(pl.id) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Eliminar", tint = StatusCoral)
                            }
                        }
                    }
                }
                if (uiState.cloudPagination.hasMorePlaylists) {
                    item {
                        LoadMoreCloudButton(
                            label = "Cargar más playlists",
                            isLoading = uiState.cloudPagination.isLoadingMorePlaylists,
                            onClick = onLoadMorePlaylists,
                            testTag = "btn_load_more_playlists"
                        )
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Sesiones de DJ inteligente",
                    style = MaterialTheme.typography.titleMedium,
                    color = NeonVioletBright
                )
            }

            items(uiState.sessionPresets, key = { it.id }) { preset ->
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = DeckSurface),
                    border = BorderStroke(1.dp, DeckStroke),
                    onClick = { onLaunchPreset(preset) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(preset.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text(preset.subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Iniciar sesión", tint = NeonCyanGlow)
                    }
                }
            }
        }
    }

    if (showAddDialog || editingPlaylist != null) {
        var name by remember(editingPlaylist) { mutableStateOf(editingPlaylist?.name.orEmpty()) }
        var mood by remember(editingPlaylist) { mutableStateOf(editingPlaylist?.moodOrGenre.orEmpty()) }
        AlertDialog(
            onDismissRequest = {
                showAddDialog = false
                editingPlaylist = null
            },
            title = { Text(if (editingPlaylist == null) "Nueva playlist preferida" else "Editar playlist") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nombre de la playlist") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = mood,
                        onValueChange = { mood = it },
                        label = { Text("Género o ambiente") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            val current = editingPlaylist
                            if (current == null) {
                                onAddPlaylist(name, mood)
                            } else {
                                onUpdatePlaylist(
                                    current.copy(
                                        name = name.trim(),
                                        moodOrGenre = mood.trim(),
                                        searchQuery = "${name.trim()} ${mood.trim()}".trim()
                                    )
                                )
                            }
                            showAddDialog = false
                            editingPlaylist = null
                        }
                    }
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showAddDialog = false
                        editingPlaylist = null
                    }
                ) { Text("Cancelar") }
            }
        )
    }
}

@Composable
fun FavoritesScreen(
    uiState: FamousDjUiState,
    onBack: () -> Unit,
    onSearchQuery: (String) -> Unit,
    onAddArtist: (String, String) -> Unit,
    onUpdateArtist: (FavoriteArtistEntity) -> Unit,
    onDeleteArtist: (Long) -> Unit,
    onAddGenre: (String, String) -> Unit,
    onUpdateGenre: (FavoriteGenreEntity) -> Unit,
    onDeleteGenre: (Long) -> Unit,
    onAddTrack: (String, String, String) -> Unit,
    onUpdateTrack: (FavoriteTrackEntity) -> Unit,
    onDeleteTrack: (Long) -> Unit,
    onLoadMoreArtists: () -> Unit = {},
    onLoadMoreGenres: () -> Unit = {},
    onLoadMoreTracks: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editArtist by remember { mutableStateOf<FavoriteArtistEntity?>(null) }
    var editGenre by remember { mutableStateOf<FavoriteGenreEntity?>(null) }
    var editTrack by remember { mutableStateOf<FavoriteTrackEntity?>(null) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ObsidianBlack,
        topBar = { SubScreenTopBar(title = "Favoritos musicales", onBack = onBack) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = NeonViolet,
                contentColor = TextPrimary,
                modifier = Modifier.testTag("fab_add_favorite")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Agregar favorito")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = StudioMidnight,
                contentColor = NeonCyanGlow
            ) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Artistas") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Géneros") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Canciones") })
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (selectedTab) {
                    0 -> {
                        if (uiState.memory.artists.isEmpty()) {
                            item { EmptyMemoryTip("Agrega tus artistas favoritos para que Famous DJ los priorice en sus sesiones.") }
                        } else {
                            items(uiState.memory.artists, key = { it.cloudId.ifBlank { it.id.toString() } }) { artist ->
                                MemoryRowCard(
                                    title = artist.name,
                                    subtitle = artist.genreHint.ifBlank { "Artista favorito" },
                                    onPlay = { onSearchQuery(artist.name) },
                                    onEdit = { editArtist = artist },
                                    onDelete = { onDeleteArtist(artist.id) }
                                )
                            }
                            if (uiState.cloudPagination.hasMoreArtists) {
                                item {
                                    LoadMoreCloudButton(
                                        label = "Cargar más artistas",
                                        isLoading = uiState.cloudPagination.isLoadingMoreArtists,
                                        onClick = onLoadMoreArtists,
                                        testTag = "btn_load_more_artists"
                                    )
                                }
                            }
                        }
                    }

                    1 -> {
                        if (uiState.memory.genres.isEmpty()) {
                            item { EmptyMemoryTip("Agrega géneros como Norteño clásico, Banda, Rock en español o 90s.") }
                        } else {
                            items(uiState.memory.genres, key = { it.cloudId.ifBlank { it.id.toString() } }) { genre ->
                                MemoryRowCard(
                                    title = genre.name,
                                    subtitle = genre.eraHint.ifBlank { "Género favorito" },
                                    onPlay = { onSearchQuery("${genre.name} ${genre.eraHint}".trim()) },
                                    onEdit = { editGenre = genre },
                                    onDelete = { onDeleteGenre(genre.id) }
                                )
                            }
                            if (uiState.cloudPagination.hasMoreGenres) {
                                item {
                                    LoadMoreCloudButton(
                                        label = "Cargar más géneros",
                                        isLoading = uiState.cloudPagination.isLoadingMoreGenres,
                                        onClick = onLoadMoreGenres,
                                        testTag = "btn_load_more_genres"
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        if (uiState.memory.tracks.isEmpty()) {
                            item { EmptyMemoryTip("Guarda tus canciones favoritas desde aquí o desde Reproductor actual.") }
                        } else {
                            items(uiState.memory.tracks, key = { it.cloudId.ifBlank { it.id.toString() } }) { track ->
                                MemoryRowCard(
                                    title = track.title,
                                    subtitle = listOf(track.artist, track.albumOrEra).filter { it.isNotBlank() }.joinToString(" • "),
                                    onPlay = { onSearchQuery(track.searchQuery) },
                                    onEdit = { editTrack = track },
                                    onDelete = { onDeleteTrack(track.id) }
                                )
                            }
                            if (uiState.cloudPagination.hasMoreTracks) {
                                item {
                                    LoadMoreCloudButton(
                                        label = "Cargar más canciones",
                                        isLoading = uiState.cloudPagination.isLoadingMoreTracks,
                                        onClick = onLoadMoreTracks,
                                        testTag = "btn_load_more_tracks"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog || editArtist != null || editGenre != null || editTrack != null) {
        var field1 by remember(showAddDialog, editArtist, editGenre, editTrack) {
            mutableStateOf(
                editArtist?.name ?: editGenre?.name ?: editTrack?.title ?: ""
            )
        }
        var field2 by remember(showAddDialog, editArtist, editGenre, editTrack) {
            mutableStateOf(
                editArtist?.genreHint ?: editGenre?.eraHint ?: editTrack?.artist ?: ""
            )
        }
        var field3 by remember(showAddDialog, editTrack) {
            mutableStateOf(editTrack?.albumOrEra.orEmpty())
        }

        val mode = when {
            editArtist != null -> 0
            editGenre != null -> 1
            editTrack != null -> 2
            else -> selectedTab
        }

        AlertDialog(
            onDismissRequest = {
                showAddDialog = false
                editArtist = null
                editGenre = null
                editTrack = null
            },
            title = {
                Text(
                    when (mode) {
                        0 -> "Artista favorito"
                        1 -> "Género favorito"
                        else -> "Canción favorita"
                    }
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = field1,
                        onValueChange = { field1 = it },
                        label = {
                            Text(
                                when (mode) {
                                    0 -> "Nombre del artista o grupo"
                                    1 -> "Género musical"
                                    else -> "Título de la canción"
                                }
                            )
                        },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = field2,
                        onValueChange = { field2 = it },
                        label = {
                            Text(
                                when (mode) {
                                    0 -> "Género principal (opcional)"
                                    1 -> "Época o estilo (opcional)"
                                    else -> "Artista"
                                }
                            )
                        },
                        singleLine = true
                    )
                    if (mode == 2) {
                        OutlinedTextField(
                            value = field3,
                            onValueChange = { field3 = it },
                            label = { Text("Álbum o época (opcional)") },
                            singleLine = true
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (field1.isNotBlank()) {
                            when {
                                editArtist != null -> onUpdateArtist(
                                    editArtist!!.copy(name = field1.trim(), genreHint = field2.trim())
                                )
                                editGenre != null -> onUpdateGenre(
                                    editGenre!!.copy(name = field1.trim(), eraHint = field2.trim())
                                )
                                editTrack != null -> onUpdateTrack(
                                    editTrack!!.copy(
                                        title = field1.trim(),
                                        artist = field2.trim(),
                                        albumOrEra = field3.trim(),
                                        searchQuery = "${field1.trim()} ${field2.trim()}".trim()
                                    )
                                )
                                mode == 0 -> onAddArtist(field1, field2)
                                mode == 1 -> onAddGenre(field1, field2)
                                else -> onAddTrack(field1, field2, field3)
                            }
                            showAddDialog = false
                            editArtist = null
                            editGenre = null
                            editTrack = null
                        }
                    }
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showAddDialog = false
                        editArtist = null
                        editGenre = null
                        editTrack = null
                    }
                ) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun EmptyMemoryTip(text: String) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = DeckSurface),
        border = BorderStroke(1.dp, DeckStroke),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            modifier = Modifier.padding(16.dp)
        )
    }
}

@Composable
private fun MemoryRowCard(
    title: String,
    subtitle: String,
    onPlay: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = DeckSurfaceElevated),
        border = BorderStroke(1.dp, DeckStroke),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                if (subtitle.isNotBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
            }
            IconButton(onClick = onPlay, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Buscar", tint = NeonCyanGlow)
            }
            IconButton(onClick = onEdit, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Rounded.Edit, contentDescription = "Editar", tint = TextSecondary)
            }
            IconButton(onClick = onDelete, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Rounded.Delete, contentDescription = "Eliminar", tint = StatusCoral)
            }
        }
    }
}

@Composable
private fun LoadMoreCloudButton(
    label: String,
    isLoading: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    OutlinedButton(
        onClick = onClick,
        enabled = !isLoading,
        border = BorderStroke(1.dp, NeonCyanGlow.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = NeonCyanGlow,
                strokeWidth = 2.dp
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Cargando...", color = NeonCyanGlow)
        } else {
            Text(label, color = NeonCyanGlow)
        }
    }
}

@Composable
fun HistoryScreen(
    uiState: FamousDjUiState,
    onBack: () -> Unit,
    onReplayQuery: (String) -> Unit,
    onDeleteItem: (Long) -> Unit,
    onClearAll: () -> Unit,
    onLoadMoreHistory: () -> Unit = {},
    onSelectAppFilter: (String?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val formatter = remember { SimpleDateFormat("dd MMM HH:mm", Locale.forLanguageTag("es-MX")) }
    val appFilters = remember(uiState.installedApps) {
        (listOf("YouTube Music", "Spotify", "BeatChord") +
            uiState.installedApps.filter { it.isInstalled }.map { it.displayName }).distinct()
    }
    val selectedFilter = uiState.cloudPagination.historyAppFilter

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ObsidianBlack,
        topBar = {
            SubScreenTopBar(
                title = "Historial de solicitudes",
                onBack = onBack,
                actions = {
                    if (uiState.memory.history.isNotEmpty()) {
                        TextButton(
                            onClick = onClearAll,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text("Borrar todo", color = StatusCoral)
                        }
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedFilter == null,
                            onClick = { onSelectAppFilter(null) },
                            label = { Text("Todas") },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                    items(appFilters) { appName ->
                        FilterChip(
                            selected = selectedFilter == appName,
                            onClick = {
                                onSelectAppFilter(if (selectedFilter == appName) null else appName)
                            },
                            label = { Text(appName) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }
            }

            if (uiState.memory.history.isEmpty()) {
                item {
                    EmptyMemoryTip(
                        if (selectedFilter != null) {
                            "No hay solicitudes registradas en $selectedFilter."
                        } else {
                            "El historial está vacío. Activa la memoria en Preferencias para conservar tus solicitudes en la nube."
                        }
                    )
                }
            } else {
                items(uiState.memory.history, key = { it.cloudId.ifBlank { it.id.toString() } }) { item ->
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = DeckSurface),
                        border = BorderStroke(1.dp, DeckStroke),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${item.targetAppName} • ${item.actionStatusLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NeonCyanGlow
                                )
                                Text(
                                    text = formatter.format(Date(item.timestamp)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                            Text(
                                text = item.userPrompt,
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = item.djReply,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                if (item.resolvedQuery.isNotBlank()) {
                                    TextButton(
                                        onClick = { onReplayQuery(item.resolvedQuery) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Buscar de nuevo")
                                    }
                                }
                                IconButton(
                                    onClick = { onDeleteItem(item.id) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Eliminar registro", tint = StatusCoral)
                                }
                            }
                        }
                    }
                }
                if (uiState.cloudPagination.hasMoreHistory) {
                    item {
                        LoadMoreCloudButton(
                            label = "Cargar más historial",
                            isLoading = uiState.cloudPagination.isLoadingMoreHistory,
                            onClick = onLoadMoreHistory,
                            testTag = "btn_load_more_history"
                        )
                    }
                }
            }
        }
    }
}
