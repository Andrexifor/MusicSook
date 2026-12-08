package com.andrexifor.musicsook.feature.download

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Button
import com.andrexifor.musicsook.data.youtube.YouTubePlaylistSummary
import java.util.Locale
import androidx.compose.material.icons.filled.Podcasts
import com.andrexifor.musicsook.data.podcast.SpotifyPodcastLink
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
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.IconButtonDefaults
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
fun DownloadScreen(
    viewModel: DownloadViewModel = hiltViewModel(),
    podcastViewModel: PodcastViewModel = hiltViewModel(),
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val mode by viewModel.mode.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val yt by viewModel.yt.collectAsStateWithLifecycle()
    val spotifyState by viewModel.spotifyState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val focus = LocalFocusManager.current
    var showFilterInfo by remember { mutableStateOf(false) }
    val playlistState by viewModel.playlist.collectAsStateWithLifecycle()
    BackHandler(enabled = playlistState != null) { viewModel.closePlaylist() }
    val podcastShow by podcastViewModel.show.collectAsStateWithLifecycle()
    BackHandler(enabled = mode == SearchMode.PODCAST && podcastShow != null) { podcastViewModel.closeShow() }
    val podcastMessage by podcastViewModel.message.collectAsStateWithLifecycle()

    // Los enlaces de podcast de Spotify van a la pestaña Podcasts, se esté en la que se esté.
    val submitSearch = {
        val q = query.trim()
        when {
            SpotifyPodcastLink.parse(q) != null -> { viewModel.setMode(SearchMode.PODCAST); podcastViewModel.submit(q) }
            mode == SearchMode.PODCAST -> podcastViewModel.submit(q)
            else -> viewModel.search()
        }
    }

    // Búsqueda por voz con el reconocedor de Android (no necesita permiso de micrófono: lo pide el sistema).
    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == Activity.RESULT_OK && !spoken.isNullOrBlank()) {
            viewModel.onQueryChange(spoken)
            focus.clearFocus()
            if (mode == SearchMode.PODCAST) podcastViewModel.submit(spoken) else viewModel.search()
        }
    }
    val startVoiceSearch = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            .putExtra(
                RecognizerIntent.EXTRA_PROMPT,
                if (mode == SearchMode.PODCAST) "Di el nombre del podcast" else "Di el nombre de la canción o del artista",
            )
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        try {
            voiceLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            viewModel.showMessage("Este teléfono no tiene reconocimiento de voz (instala o activa la app de Google)")
        }
    }

    LaunchedEffect(message) {
        val m = message ?: return@LaunchedEffect
        viewModel.messageShown()
        snackbar.showSnackbar(m)
    }
    LaunchedEffect(podcastMessage) {
        val m = podcastMessage ?: return@LaunchedEffect
        podcastViewModel.messageShown()
        snackbar.showSnackbar(m)
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, contentWindowInsets = WindowInsets(0)) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp)) {
                SegmentedButton(
                    selected = mode == SearchMode.FREE,
                    onClick = { viewModel.setMode(SearchMode.FREE) },
                    shape = SegmentedButtonDefaults.itemShape(0, 3),
                    icon = { Icon(Icons.Filled.SmartDisplay, null, Modifier.size(18.dp)) },
                ) { Text("YouTube") }
                SegmentedButton(
                    selected = mode == SearchMode.SPOTIFY,
                    onClick = { viewModel.setMode(SearchMode.SPOTIFY) },
                    shape = SegmentedButtonDefaults.itemShape(1, 3),
                    icon = { Icon(Icons.Filled.MusicNote, null, Modifier.size(18.dp)) },
                ) { Text("Spotify") }
                SegmentedButton(
                    selected = mode == SearchMode.PODCAST,
                    onClick = { viewModel.setMode(SearchMode.PODCAST) },
                    shape = SegmentedButtonDefaults.itemShape(2, 3),
                    icon = { Icon(Icons.Filled.Podcasts, null, Modifier.size(18.dp)) },
                ) { Text("Podcasts") }
            }
            OutlinedTextField(
                value = query,
                onValueChange = viewModel::onQueryChange,
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
                placeholder = {
                    Text(
                        when (mode) {
                            SearchMode.FREE -> "Buscar o pegar enlace de YouTube"
                            SearchMode.SPOTIFY -> "Buscar o pegar enlace de Spotify"
                            SearchMode.PODCAST -> "Buscar podcast o pegar enlace"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (query.isNotEmpty()) IconButton(onClick = { viewModel.onQueryChange("") }) { Icon(Icons.Filled.Clear, "Borrar") }
                        IconButton(onClick = startVoiceSearch) { Icon(Icons.Filled.Mic, "Buscar por voz") }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); submitSearch() }),
            )
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    when (mode) {
                        SearchMode.FREE -> "YouTube · pega un enlace o busca canciones para descargarlas"
                        SearchMode.SPOTIFY -> "Spotify · pega un enlace o busca canciones para descargarlas"
                        SearchMode.PODCAST -> "Podcasts · busca por nombre o pega un enlace de Spotify"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { showFilterInfo = true }) {
                    Icon(Icons.Outlined.Info, "¿Cómo funciona?", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            val openPlaylist = playlistState
            when {
                mode == SearchMode.FREE && openPlaylist != null -> PlaylistView(viewModel, openPlaylist)
                mode == SearchMode.FREE -> FreeResults(viewModel, state, yt, query)
                mode == SearchMode.PODCAST -> PodcastSection(podcastViewModel)
                else -> SpotifyResults(viewModel, spotifyState, query)
            }
        }
    }

    if (showFilterInfo) {
        AlertDialog(
            onDismissRequest = { showFilterInfo = false },
            title = {
                Text(
                    when (mode) {
                        SearchMode.FREE -> "Descargas de YouTube"
                        SearchMode.SPOTIFY -> "Descargas de Spotify"
                        SearchMode.PODCAST -> "Podcasts"
                    },
                )
            },
            text = {
                Text(
                    if (mode == SearchMode.PODCAST) {
                        "Busca un podcast por nombre o pega el enlace de un programa o episodio de Spotify (https://open.spotify.com/show/... o /episode/...).\n\n" +
                            "• Spotify no deja bajar su audio, así que la app busca el feed público del podcast (el mismo que usan todas las apps de podcasts) y baja de ahí el episodio original.\n" +
                            "• Si un episodio no está en ningún feed, se busca en YouTube.\n" +
                            "• Los podcasts exclusivos de Spotify o de pago no se pueden descargar.\n" +
                            "• Los episodios quedan en Biblioteca › Podcasts y recuerdan dónde quedaste."
                    } else if (mode == SearchMode.FREE) {
                        "En esta sección puedes buscar canciones o pegar directamente un enlace de YouTube (https://youtu.be/... o https://youtube.com/watch?v=...).\n\n" +
                            "• También puedes pegar el enlace de una playlist (…?list=…) o elegir una de la búsqueda, y descargarla completa.\n" +
                            "• Toca el micrófono para decir el nombre de la canción o del artista.\n" +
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
            state.searched && state.results.isEmpty() && yt.results.isEmpty() && yt.playlists.isEmpty() &&
                !state.searching && !yt.searching -> EmptyState(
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
                            status = statuses[video.id],
                            isExtracting = video.id in extractingYouTubeIds,
                            onPlay = { viewModel.playYouTube(i) },
                            onAddToPlaylist = { adding = video },
                            onDownload = { viewModel.downloadYouTube(video) },
                            onCancelDownload = { st -> viewModel.cancelYouTube(st) },
                        )
                    }
                }
                if (yt.playlists.isNotEmpty()) {
                    item(key = "playlists-header") {
                        Text(
                            "Playlists",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                        )
                    }
                    items(yt.playlists, key = { "pl-" + it.id }) { pl ->
                        PlaylistSummaryRow(pl, onClick = { viewModel.openPlaylist(pl.id, pl.title) })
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
        supportingContent = { SupportingWithStatus(details, status, maxLines = 1) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DownloadAction(status, isExtracting, onDownload, onCancelDownload)
            }
        },
    ) { Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun YouTubeRow(
    video: YouTubeVideo,
    status: DownloadStatus?,
    isExtracting: Boolean,
    onPlay: () -> Unit,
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
            SupportingWithStatus(
                listOfNotNull(video.artist.ifBlank { null }, video.durationMs?.let(::formatTime)).joinToString(" · "),
                status, maxLines = 1,
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DownloadAction(status, isExtracting, onDownload, onCancelDownload)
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
        supportingContent = { SupportingWithStatus(details, status, maxLines = 2) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                IconButton(onClick = onPreview) {
                    Icon(
                        if (isPreviewing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        if (isPreviewing) "Pausar vista previa" else "Escuchar vista previa",
                    )
                }
                DownloadAction(status, isExtracting = false, onDownload = onDownload, onCancel = onCancel)
            }
        },
    ) { Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

/**
 * Botón de descarga según el estado. Una canción ya descargada muestra el check en un botón
 * deshabilitado: no se puede volver a bajar.
 */
@Composable
internal fun DownloadAction(
    status: DownloadStatus?,
    isExtracting: Boolean,
    onDownload: () -> Unit,
    onCancel: (DownloadStatus) -> Unit,
) {
    when {
        isExtracting -> Box(Modifier.padding(12.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
        }
        status?.state == DownloadState.COMPLETED -> IconButton(
            onClick = {},
            enabled = false,
            colors = IconButtonDefaults.iconButtonColors(disabledContentColor = MaterialTheme.colorScheme.primary),
        ) {
            Icon(Icons.Filled.CheckCircle, "Ya descargada")
        }
        status?.state == DownloadState.QUEUED || status?.state == DownloadState.RUNNING -> IconButton(onClick = { onCancel(status) }) {
            val p = status.progress
            if (p != null && p > 0f) CircularProgressIndicator(progress = { p }, modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
            else CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
        }
        status?.state == DownloadState.FAILED -> IconButton(onClick = onDownload) {
            Icon(Icons.Filled.ErrorOutline, "Error. Reintentar descarga", tint = MaterialTheme.colorScheme.error)
        }
        else -> IconButton(onClick = onDownload) { Icon(Icons.Filled.Download, "Descargar") }
    }
}

/** Texto secundario de la fila; si la canción ya está descargada lo indica al principio. */
@Composable
internal fun SupportingWithStatus(details: String, status: DownloadStatus?, maxLines: Int) {
    val downloaded = status?.state == DownloadState.COMPLETED
    Text(
        text = if (downloaded) "Descargada · $details" else details,
        color = if (downloaded) MaterialTheme.colorScheme.primary else Color.Unspecified,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun PlaylistSummaryRow(playlist: YouTubePlaylistSummary, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = {
            Box {
                AsyncImage(
                    model = playlist.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(width = 80.dp, height = 45.dp).clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                )
                Icon(
                    Icons.AutoMirrored.Filled.PlaylistPlay, null,
                    tint = Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(2.dp).size(18.dp)
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp)),
                )
            }
        },
        supportingContent = {
            Text(
                listOfNotNull(
                    playlist.uploader.ifBlank { null },
                    playlist.videoCount.takeIf { it >= 0 }?.let { "$it canciones" },
                ).joinToString(" · "),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Abrir playlist") },
    ) { Text(playlist.title, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

/** Playlist abierta: cabecera con "Descargar todas" y sus canciones (cada una se puede bajar suelta). */
@Composable
private fun PlaylistView(viewModel: DownloadViewModel, ui: PlaylistUiState) {
    val statuses by viewModel.statuses.collectAsStateWithLifecycle()
    val extractingYouTubeIds by viewModel.extractingYouTubeIds.collectAsStateWithLifecycle()
    val playlists by viewModel.allPlaylists.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf<YouTubeVideo?>(null) }
    val pl = ui.playlist

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = viewModel::closePlaylist) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver a los resultados") }
            Column(Modifier.weight(1f)) {
                Text(ui.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (pl != null) {
                    val done = pl.videos.count { statuses[it.id]?.state == DownloadState.COMPLETED }
                    Text(
                        listOfNotNull(
                            pl.uploader.ifBlank { null },
                            "${pl.videos.size} canciones" + if (pl.truncated) " (se muestran las primeras)" else "",
                            if (done > 0) "$done descargadas" else null,
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        when {
            ui.loading -> {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Leyendo la playlist…", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ui.error != null -> EmptyState(
                icon = Icons.Filled.ErrorOutline,
                title = "No se pudo abrir la playlist",
                message = ui.error + "\n\nRevisa que la playlist sea pública o no esté vacía.",
                actionLabel = "Reintentar",
                onAction = viewModel::retryPlaylist,
            )
            pl != null && pl.videos.isEmpty() -> EmptyState(
                icon = Icons.Filled.SearchOff,
                message = "Esta playlist no tiene canciones que se puedan descargar.",
            )
            pl != null -> {
                val pending = pl.videos.count {
                    val st = statuses[it.id]?.state
                    st != DownloadState.COMPLETED && st != DownloadState.QUEUED && st != DownloadState.RUNNING
                }
                Button(
                    onClick = viewModel::downloadAllFromPlaylist,
                    enabled = pending > 0 && !ui.enqueuing,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    if (ui.enqueuing) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Icon(Icons.Filled.Download, null, Modifier.size(18.dp))
                    }
                    Text(
                        if (pending > 0) "Descargar todas ($pending)" else "Todas descargadas",
                        Modifier.padding(start = 8.dp),
                    )
                }
                LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(pl.videos, key = { _, v -> v.id }) { i, video ->
                        YouTubeRow(
                            video = video,
                            status = statuses[video.id],
                            isExtracting = video.id in extractingYouTubeIds,
                            onPlay = { viewModel.playPlaylist(i) },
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
