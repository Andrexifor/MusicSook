package com.andrexifor.musicsook.feature.download

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.andrexifor.musicsook.core.designsystem.component.AddToPlaylistDialog
import com.andrexifor.musicsook.data.youtube.YouTubeVideo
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrexifor.musicsook.core.designsystem.component.Artwork
import com.andrexifor.musicsook.core.designsystem.component.EmptyState
import com.andrexifor.musicsook.core.model.DownloadState
import com.andrexifor.musicsook.data.catalog.CatalogTrack
import com.andrexifor.musicsook.data.download.DownloadStatus
import com.andrexifor.musicsook.feature.player.formatTime

@Composable
fun DownloadScreen(viewModel: DownloadViewModel = hiltViewModel()) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val mode by viewModel.mode.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val yt by viewModel.yt.collectAsStateWithLifecycle()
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
                    icon = { Icon(Icons.Filled.CloudDownload, null, Modifier.size(18.dp)) },
                ) { Text("Música libre") }
                SegmentedButton(
                    selected = mode == SearchMode.YOUTUBE,
                    onClick = { viewModel.setMode(SearchMode.YOUTUBE) },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    icon = { Icon(Icons.Filled.SmartDisplay, null, Modifier.size(18.dp)) },
                ) { Text("YouTube") }
            }
            OutlinedTextField(
                value = query,
                onValueChange = viewModel::onQueryChange,
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
                placeholder = { Text(if (mode == SearchMode.FREE) "Buscar música libre" else "Buscar en YouTube") },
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
                        "Filtro activo: solo licencias libres (" + viewModel.sources.joinToString { it.label } + ") · se descarga"
                    } else {
                        "Solo con internet · no se descarga (reglas de YouTube)"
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
                SearchMode.FREE -> FreeResults(viewModel, state, query)
                SearchMode.YOUTUBE -> YouTubeResults(viewModel, yt, query)
            }
        }
    }

    if (showFilterInfo) {
        AlertDialog(
            onDismissRequest = { showFilterInfo = false },
            title = { Text(if (mode == SearchMode.FREE) "Filtro de música libre" else "Música de YouTube") },
            text = {
                Text(
                    if (mode == SearchMode.FREE) {
                        "Este filtro siempre está activo y no se puede quitar: es lo que hace que descargar sea legal.\n\n" +
                            "• Internet Archive: solo audios con licencia Creative Commons o de dominio público.\n" +
                            "• Jamendo: solo canciones cuyos artistas permiten la descarga.\n\n" +
                            "Cada resultado muestra su licencia (por ejemplo \"CC BY\"). Lo que descargas queda en el teléfono y suena sin internet."
                    } else {
                        "Aquí buscas cualquier canción de YouTube y la escuchas dentro de la app, con su reproductor oficial.\n\n" +
                            "• Necesita internet y no se descarga: YouTube no lo permite.\n" +
                            "• Con el marcador la guardas en tu Biblioteca o en una playlist, y aparece con el ícono de \"solo con internet\".\n" +
                            "• YouTube permite unas 100 búsquedas al día con la clave gratuita."
                    },
                )
            },
            confirmButton = { TextButton(onClick = { showFilterInfo = false }) { Text("Entendido") } },
        )
    }
}

@Composable
private fun FreeResults(viewModel: DownloadViewModel, state: DownloadUiState, query: String) {
    val statuses by viewModel.statuses.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()
    if (state.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
    Box(Modifier.fillMaxSize()) {
        when {
            !state.searched && !state.searching -> EmptyState(
                icon = Icons.Filled.CloudDownload,
                title = "Descarga música libre",
                message = "Busca artistas o canciones con licencia Creative Commons. " +
                    "Lo que descargues se guarda en la app y suena sin internet.",
            )
            state.searched && state.results.isEmpty() && state.failedSources.isNotEmpty() -> EmptyState(
                icon = Icons.Filled.WifiOff,
                title = "No se pudo buscar",
                message = "Revisa tu conexión a internet e inténtalo de nuevo.",
                actionLabel = "Reintentar",
                onAction = viewModel::search,
            )
            state.searched && state.results.isEmpty() -> EmptyState(
                icon = Icons.Filled.SearchOff,
                message = "No encontramos música libre para \"$query\". Prueba con otro artista o género (rock, jazz, lo-fi…), o búscala en YouTube.",
                actionLabel = "Buscar en YouTube",
                onAction = { viewModel.setMode(SearchMode.YOUTUBE) },
            )
            else -> LazyColumn(Modifier.fillMaxSize()) {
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
        }
    }
}

@Composable
private fun YouTubeResults(viewModel: DownloadViewModel, yt: YouTubeUiState, query: String) {
    val saved by viewModel.savedVideos.collectAsStateWithLifecycle()
    val playlists by viewModel.allPlaylists.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf<YouTubeVideo?>(null) }
    if (yt.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
    Box(Modifier.fillMaxSize()) {
        when {
            !viewModel.youtubeConfigured -> EmptyState(
                icon = Icons.Filled.SmartDisplay,
                title = "Falta la clave de YouTube",
                message = "Para buscar en YouTube la app necesita una API key gratuita de Google Cloud " +
                    "(YouTube Data API v3). Cuando la tengas, se agrega en local.properties como youtube.apiKey.",
            )
            yt.error != null && yt.results.isEmpty() -> EmptyState(
                icon = Icons.Filled.WifiOff,
                title = "No se pudo buscar",
                message = yt.error,
                actionLabel = "Reintentar",
                onAction = viewModel::search,
            )
            yt.searchedQuery == null && !yt.searching -> EmptyState(
                icon = Icons.Filled.SmartDisplay,
                title = "Escucha cualquier canción",
                message = "Busca en YouTube y escúchala aquí mismo con internet. Guárdala en tu Biblioteca o en una playlist.",
            )
            yt.results.isEmpty() && !yt.searching -> EmptyState(
                icon = Icons.Filled.SearchOff,
                message = "YouTube no devolvió canciones para \"$query\".",
            )
            else -> LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(yt.results, key = { _, v -> v.id }) { i, video ->
                    YouTubeRow(
                        video = video,
                        isSaved = video.id in saved,
                        onPlay = { viewModel.playYouTube(i) },
                        onToggleSaved = { viewModel.toggleSaved(video) },
                        onAddToPlaylist = { adding = video },
                    )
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
private fun YouTubeRow(
    video: YouTubeVideo,
    isSaved: Boolean,
    onPlay: () -> Unit,
    onToggleSaved: () -> Unit,
    onAddToPlaylist: () -> Unit,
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
