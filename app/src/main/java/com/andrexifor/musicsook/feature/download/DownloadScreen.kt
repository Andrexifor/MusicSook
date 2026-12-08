package com.andrexifor.musicsook.feature.download

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.andrexifor.musicsook.core.designsystem.component.AddToPlaylistDialog
import com.andrexifor.musicsook.core.designsystem.component.Artwork
import com.andrexifor.musicsook.core.designsystem.component.EmptyState
import com.andrexifor.musicsook.core.model.DownloadState
import com.andrexifor.musicsook.data.catalog.CatalogTrack
import com.andrexifor.musicsook.data.download.DownloadStatus
import com.andrexifor.musicsook.data.spotify.SpotifyTrack
import com.andrexifor.musicsook.data.youtube.YouTubeVideo
import com.andrexifor.musicsook.feature.player.formatTime

@Composable
fun DownloadScreen(viewModel: DownloadViewModel = hiltViewModel()) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val mode by viewModel.mode.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val yt by viewModel.yt.collectAsStateWithLifecycle()
    val spotifyState by viewModel.spotifyState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val focus = LocalFocusManager.current
    var showFilterInfo by remember { mutableStateOf(false) }

    LaunchedEffect(message) {
        val m = message ?: return@LaunchedEffect
        viewModel.messageShown()
        snackbar.showSnackbar(m)
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, contentWindowInsets = WindowInsets(0)) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp)) {
                SegmentedButton(
                    selected = mode == SearchMode.FREE,
                    onClick = { viewModel.setMode(SearchMode.FREE) },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    icon = { Icon(Icons.Filled.SmartDisplay, null, Modifier.size(18.dp)) },
                ) { Text("YouTube") }
                SegmentedButton(
                    selected = mode == SearchMode.SPOTIFY,
                    onClick = { viewModel.setMode(SearchMode.SPOTIFY) },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    icon = { Icon(Icons.Filled.MusicNote, null, Modifier.size(18.dp)) },
                ) { Text("Spotify") }
            }
            OutlinedTextField(
                value = query,
                onValueChange = viewModel::onQueryChange,
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
                placeholder = { Text(if (mode == SearchMode.FREE) "Buscar o pegar enlace de YouTube" else "Buscar o pegar enlace de Spotify") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { viewModel.onQueryChange("") }) { Icon(Icons.Filled.Clear, "Borrar") }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); viewModel.search() }),
            )
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (mode == SearchMode.FREE) {
                        "YouTube · pega un enlace o busca canciones para descargarlas"
                    } else {
                        "Spotify · pega un enlace o busca canciones para descargarlas"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { showFilterInfo = true }) {
                    Icon(Icons.Outlined.Info, "¿Cómo funciona?", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            when (mode) {
                SearchMode.FREE -> FreeResults(viewModel, state, yt, query)
                SearchMode.SPOTIFY -> SpotifyResults(viewModel, spotifyState, query)
            }
        }
    }

    if (showFilterInfo) {
        AlertDialog(
            onDismissRequest = { showFilterInfo = false },
            title = { Text(if (mode == SearchMode.FREE) "Descargas de YouTube" else "Descargas de Spotify") },
            text = {
                Text(
                    if (mode == SearchMode.FREE) {
                        "En esta sección puedes buscar canciones o pegar directamente un enlace de YouTube (https://youtu.be/... o https://youtube.com/watch?v=...).\n\n" +
                            "• Presiona el botón de descarga para guardar la canción en tu teléfono.\n" +
                            "• Al descargarla, la canción queda disponible en tu Biblioteca para escucharla sin internet."
                    } else {
                        "En esta sección puedes buscar canciones o pegar directamente un enlace de Spotify (https://open.spotify.com/track/...).\n\n" +
                            "• La app obtiene la información oficial (portada, título, artista y álbum).\n" +
                            "• Al presionar Descargar, la canción se guarda directamente en tu Biblioteca para escucharla offline."
                    },
                )
            },
            confirmButton = { TextButton(onClick = { showFilterInfo = false }) { Text("Entendido") } },
        )
    }
}

@Composable
private fun FreeResults(
    viewModel: DownloadViewModel,
    state: DownloadUiState,
    yt: YouTubeUiState,
    query: String,
) {
    val statuses by viewModel.statuses.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()
    val saved by viewModel.savedVideos.collectAsStateWithLifecycle()
    val playlists by viewModel.allPlaylists.collectAsStateWithLifecycle()
    val extractingYouTubeIds by viewModel.extractingYouTubeIds.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf<YouTubeVideo?>(null) }

    if (state.searching || yt.searching) LinearProgressIndicator(Modifier.fillMaxWidth())

    Box(Modifier.fillMaxSize()) {
        when {
            !state.searched && yt.searchedQuery == null && !state.searching && !yt.searching -> EmptyState(
                icon = Icons.Filled.CloudDownload,
                title = "Música libre y YouTube",
                message = "Busca artistas o canciones en el catálogo libre y YouTube. " +
                    "Lo que descargues se guarda en la app y suena sin internet.",
            )
            state.searched && state.results.isEmpty() && yt.results.isEmpty() && !state.searching && !yt.searching -> EmptyState(
                icon = Icons.Filled.SearchOff,
                message = "No encontramos resultados para \"$query\". Prueba buscando en Spotify.",
                actionLabel = "Buscar en Spotify",
                onAction = { viewModel.setMode(SearchMode.SPOTIFY) },
            )
            else -> LazyColumn(Modifier.fillMaxSize()) {
                if (state.results.isNotEmpty()) {
                    items(state.results, key = { it.key }) { track ->
                        CatalogRow(
                            track = track,
                            status = statuses[track.key],
                            isPreviewing = player.currentTrackId == DownloadViewModel.previewId(track) && player.isPlaying,
                            onPreview = { viewModel.preview(track) },
                            onDownload = { viewModel.download(track) },
                            onCancel = viewModel::cancel,
                        )
                    }
                }
                if (yt.results.isNotEmpty()) {
                    itemsIndexed(yt.results, key = { _, v -> v.id }) { i, video ->
                        YouTubeRow(
                            video = video,
                            isSaved = video.id in saved,
                            status = statuses[video.id],
                            isExtracting = video.id in extractingYouTubeIds,
                            onPlay = { viewModel.playYouTube(i) },
                            onToggleSaved = { viewModel.toggleSaved(video) },
                            onAddToPlaylist = { adding = video },
                            onDownload = { viewModel.downloadYouTube(video) },
                            onCancelDownload = { st -> viewModel.cancelYouTube(st) },
                        )
                    }
                }
            }
        }
    }
    adding?.let { video ->
        AddToPlaylistDialog(
            playlists = playlists,
            onPick = { viewModel.addToPlaylist(video, it); adding = null },
            onCreateAndAdd = { viewModel.createPlaylistAndAdd(video, it); adding = null },
            onDismiss = { adding = null },
        )
    }
}

@Composable
private fun SpotifyResults(
    viewModel: DownloadViewModel,
    spotifyState: SpotifyUiState,
    query: String,
) {
    val statuses by viewModel.statuses.collectAsStateWithLifecycle()
    val extractingIds by viewModel.extractingSpotifyIds.collectAsStateWithLifecycle()

    if (spotifyState.searching) LinearProgressIndicator(Modifier.fillMaxWidth())

    Box(Modifier.fillMaxSize()) {
        when {
            spotifyState.error != null && spotifyState.results.isEmpty() -> EmptyState(
                icon = Icons.Filled.WifiOff,
                title = "No se pudo buscar en Spotify",
                message = spotifyState.error,
                actionLabel = "Reintentar",
                onAction = viewModel::search,
            )
            spotifyState.searchedQuery == null && !spotifyState.searching -> EmptyState(
                icon = Icons.Filled.MusicNote,
                title = "Catálogo de Spotify",
                message = "Busca tus canciones favoritas en Spotify y descárgalas para escucharlas offline.",
            )
            spotifyState.results.isEmpty() && !spotifyState.searching -> EmptyState(
                icon = Icons.Filled.SearchOff,
                message = "Spotify no devolvió resultados para \"$query\".",
            )
            else -> LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(spotifyState.results, key = { _, t -> t.id }) { _, track ->
                    SpotifyRow(
                        track = track,
                        status = statuses[track.id],
                        isExtracting = track.id in extractingIds,
                        onDownload = { viewModel.downloadSpotify(track) },
                        onCancelDownload = { st -> viewModel.cancelSpotify(st) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SpotifyRow(
    track: SpotifyTrack,
    status: DownloadStatus?,
    isExtracting: Boolean,
    onDownload: () -> Unit,
    onCancelDownload: (DownloadStatus) -> Unit,
) {
    val details = listOfNotNull(
        track.artist,
        track.album,
        track.durationMs?.let(::formatTime),
    ).joinToString(" · ")

    ListItem(
        leadingContent = { Artwork(track.artworkUrl, 48.dp) },
        supportingContent = { Text(details, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when {
                    isExtracting -> {
                        Box(Modifier.padding(12.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                        }
                    }
                    status?.state == DownloadState.COMPLETED -> {
                        Icon(
                            Icons.Filled.CheckCircle, "Descargada",
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(12.dp),
                        )
                    }
                    status?.state == DownloadState.QUEUED || status?.state == DownloadState.RUNNING -> {
                        IconButton(onClick = { onCancelDownload(status) }) {
                            val p = status.progress
                            if (p != null && p > 0f) CircularProgressIndicator(progress = { p }, modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
                            else CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                        }
                    }
                    status?.state == DownloadState.FAILED -> {
                        IconButton(onClick = onDownload) {
                            Icon(Icons.Filled.ErrorOutline, "Error. Reintentar descarga", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    else -> {
                        IconButton(onClick = onDownload) {
                            Icon(Icons.Filled.Download, "Descargar canción")
                        }
                    }
                }
            }
        },
    ) { Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun YouTubeRow(
    video: YouTubeVideo,
    isSaved: Boolean,
    status: DownloadStatus?,
    isExtracting: Boolean,
    onPlay: () -> Unit,
    onToggleSaved: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: (DownloadStatus) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    ListItem(
        modifier = Modifier.clickable(onClick = onPlay),
        leadingContent = {
            AsyncImage(
                model = video.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(width = 80.dp, height = 45.dp).clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer),
            )
        },
        supportingContent = {
            Text(
                listOfNotNull(video.artist.ifBlank { null }, video.durationMs?.let(::formatTime)).joinToString(" · "),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onToggleSaved) {
                    Icon(
                        if (isSaved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        if (isSaved) "Quitar de la biblioteca" else "Guardar en la biblioteca",
                        tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                when {
                    isExtracting -> {
                        Box(Modifier.padding(12.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                        }
                    }
                    status?.state == DownloadState.COMPLETED -> {
                        Icon(
                            Icons.Filled.CheckCircle, "Descargada",
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(12.dp),
                        )
                    }
                    status?.state == DownloadState.QUEUED || status?.state == DownloadState.RUNNING -> {
                        IconButton(onClick = { onCancelDownload(status) }) {
                            val p = status.progress
                            if (p != null && p > 0f) CircularProgressIndicator(progress = { p }, modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
                            else CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                        }
                    }
                    status?.state == DownloadState.FAILED -> {
                        IconButton(onClick = onDownload) {
                            Icon(Icons.Filled.ErrorOutline, "Error. Reintentar descarga", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    else -> {
                        IconButton(onClick = onDownload) {
                            Icon(Icons.Filled.Download, "Descargar canción")
                        }
                    }
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Opciones de ${video.title}") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Agregar a playlist") }, onClick = { menu = false; onAddToPlaylist() })
                    }
                }
            }
        },
    ) { Text(video.title, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun CatalogRow(
    track: CatalogTrack,
    status: DownloadStatus?,
    isPreviewing: Boolean,
    onPreview: () -> Unit,
    onDownload: () -> Unit,
    onCancel: (DownloadStatus) -> Unit,
) {
    val details = listOfNotNull(
        track.artist,
        track.durationMs?.let(::formatTime),
        track.licenseLabel,
        track.source.label,
    ).joinToString(" · ")
    ListItem(
        leadingContent = { Artwork(track.artworkUrl, 48.dp) },
        supportingContent = { Text(details, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                IconButton(onClick = onPreview) {
                    Icon(
                        if (isPreviewing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        if (isPreviewing) "Pausar vista previa" else "Escuchar vista previa",
                    )
                }
                when (status?.state) {
                    DownloadState.COMPLETED -> Icon(
                        Icons.Filled.CheckCircle, "Descargada",
                        tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(12.dp),
                    )
                    DownloadState.QUEUED, DownloadState.RUNNING -> IconButton(onClick = { onCancel(status) }) {
                        val p = status.progress
                        if (p != null && p > 0f) CircularProgressIndicator(progress = { p }, modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
                        else CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    }
                    DownloadState.FAILED -> IconButton(onClick = onDownload) {
                        Icon(Icons.Filled.ErrorOutline, "Error. Reintentar descarga", tint = MaterialTheme.colorScheme.error)
                    }
                    null -> IconButton(onClick = onDownload) { Icon(Icons.Filled.Download, "Descargar") }
                }
            }
        },
    ) { Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}
