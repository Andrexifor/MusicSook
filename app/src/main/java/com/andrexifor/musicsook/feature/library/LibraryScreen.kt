package com.andrexifor.musicsook.feature.library

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import com.andrexifor.musicsook.feature.player.formatTime
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.ListItem
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import com.andrexifor.musicsook.core.designsystem.component.Artwork
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrexifor.musicsook.core.designsystem.component.AddToPlaylistDialog
import com.andrexifor.musicsook.core.designsystem.component.EmptyState
import com.andrexifor.musicsook.core.designsystem.component.TrackAction
import com.andrexifor.musicsook.core.designsystem.component.TrackRow
import com.andrexifor.musicsook.core.model.Origin
import com.andrexifor.musicsook.core.model.Track

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenPlaylist: (String) -> Unit,
    onOpenGroup: (GroupKind, String) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val hasPermission by viewModel.hasPermission.collectAsStateWithLifecycle()
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val total by viewModel.totalCount.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val scan by viewModel.scanState.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()
    val playlists by viewModel.allPlaylists.collectAsStateWithLifecycle()
    val includeMessaging by viewModel.includeMessaging.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val artists by viewModel.artists.collectAsStateWithLifecycle()
    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val podcastShows by viewModel.podcastShows.collectAsStateWithLifecycle()
    val podcastPositions by viewModel.podcastPositions.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val selecting = selection.isNotEmpty()
    BackHandler(enabled = selecting) { viewModel.clearSelection() }

    val snackbar = remember { SnackbarHostState() }
    var addingTrackIds by remember { mutableStateOf<List<String>?>(null) }
    var permanentlyDenied by rememberSaveable { mutableStateOf(false) }
    val activity = LocalActivity.current
    val context = LocalContext.current
    val requestNotifications = rememberNotificationPermissionRequester()

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permanentlyDenied = !granted && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, viewModel.permission)
        viewModel.refreshPermission()
    }
    // Al volver de Ajustes, revisar si ya se concedió el permiso.
    LifecycleResumeEffect(Unit) {
        viewModel.refreshPermission()
        onPauseOrDispose { }
    }

    LaunchedEffect(message) {
        val m = message ?: return@LaunchedEffect
        viewModel.messageShown()
        val result = snackbar.showSnackbar(m.text, actionLabel = if (m.playlistId != null) "Ver" else null)
        if (result == SnackbarResult.ActionPerformed && m.playlistId != null) onOpenPlaylist(m.playlistId)
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, contentWindowInsets = WindowInsets(0)) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                !hasPermission -> EmptyState(
                    icon = Icons.Filled.LibraryMusic,
                    title = "Encuentra tu música",
                    message = if (permanentlyDenied) {
                        "Para mostrar tus canciones, permite el acceso a \"Música y audio\" en los ajustes de la app."
                    } else {
                        "MusicSook buscará todas las canciones de tu teléfono, estén donde estén. No se mostrarán tonos, notificaciones ni grabaciones."
                    },
                    actionLabel = if (permanentlyDenied) "Abrir ajustes" else "Permitir acceso",
                    onAction = {
                        if (permanentlyDenied) {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                            )
                        } else {
                            permissionLauncher.launch(viewModel.permission)
                        }
                    },
                )

                total == 0 && (scan.scanning || scan.lastCount == null) -> Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                    Text("Buscando canciones en tu teléfono…", Modifier.padding(top = 16.dp))
                }

                total == 0 -> EmptyState(
                    icon = Icons.Filled.MusicOff,
                    title = "No encontramos canciones",
                    message = "Copia música al teléfono (por ejemplo a la carpeta Música o Descargas) y vuelve a buscar.",
                    actionLabel = "Volver a buscar",
                    onAction = viewModel::refresh,
                )

                else -> Column(Modifier.fillMaxSize()) {
                    if (selecting) {
                        SelectionBar(
                            count = selection.size,
                            onClose = viewModel::clearSelection,
                            onSelectAll = viewModel::selectAll,
                            onAddToPlaylist = { addingTrackIds = selection.toList() },
                            onPlay = { requestNotifications(); viewModel.playSelection() },
                            onQueue = { viewModel.addToQueue(viewModel.selectedTracks()) },
                        )
                    } else {
                        SearchRow(
                            query = query,
                            onQueryChange = viewModel::onQueryChange,
                            includeMessaging = includeMessaging,
                            onToggleMessaging = { viewModel.setIncludeMessaging(!includeMessaging) },
                            onRefresh = viewModel::refresh,
                        )
                    }
                    PrimaryTabRow(selectedTabIndex = tab, containerColor = Color.Transparent) {
                        listOf("Canciones", "Artistas", "Álbumes", "Podcasts").forEachIndexed { i, label ->
                            Tab(selected = tab == i, onClick = { tab = i; viewModel.clearSelection() }, text = { Text(label) })
                        }
                    }
                    if (scan.scanning) LinearProgressIndicator(Modifier.fillMaxWidth()) else Spacer(Modifier.size(4.dp))
                    when (tab) {
                        0 -> {
                            PlayHeader(
                                count = tracks.size,
                                onPlay = { requestNotifications(); viewModel.playAll() },
                                onShuffle = { requestNotifications(); viewModel.shuffleAll() },
                            )
                            PullToRefreshBox(
                                isRefreshing = scan.scanning,
                                onRefresh = viewModel::refresh,
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                if (tracks.isEmpty()) {
                                    EmptyState(Icons.Filled.SearchOff, "No hay canciones que coincidan con \"$query\".")
                                } else {
                                    LazyColumn(Modifier.fillMaxSize()) {
                                        if (!selecting) {
                                            item(key = "hint") {
                                                Text(
                                                    "Mantén presionada una canción para seleccionar varias",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                        items(tracks, key = { it.id }) { track ->
                                            TrackRow(
                                                track = track,
                                                isCurrent = track.id == player.currentTrackId,
                                                selectionMode = selecting,
                                                selected = track.id in selection,
                                                onClick = {
                                                    if (selecting) viewModel.toggleSelection(track.id)
                                                    else { requestNotifications(); viewModel.play(track) }
                                                },
                                                onLongClick = { viewModel.toggleSelection(track.id) },
                                                actions = buildList {
                                                    if (track.isOffline) {
                                                        add(TrackAction("Reproducir a continuación") { viewModel.playNext(listOf(track)) })
                                                        add(TrackAction("Agregar a la cola") { viewModel.addToQueue(listOf(track)) })
                                                    }
                                                    add(TrackAction("Agregar a playlist") { addingTrackIds = listOf(track.id) })
                                                    track.artists.firstOrNull()?.let { add(TrackAction("Ver artista") { onOpenGroup(GroupKind.ARTIST, track.artistLine) }) }
                                                    track.album?.let { add(TrackAction("Ver álbum") { onOpenGroup(GroupKind.ALBUM, it) }) }
                                                    if (track.isAppManaged) {
                                                        add(TrackAction(if (track.isOnlineOnly) "Quitar de la biblioteca" else "Eliminar descarga") { viewModel.deleteDownload(track) })
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        1 -> GroupList(artists, Icons.Filled.Person, "No hay artistas.") { onOpenGroup(GroupKind.ARTIST, it.name) }
                        2 -> GroupList(albums, Icons.Filled.Album, "Tus canciones no tienen información de álbum.") {
                            onOpenGroup(GroupKind.ALBUM, it.name)
                        }
                        else -> PodcastList(
                            shows = podcastShows,
                            positions = podcastPositions,
                            currentTrackId = player.currentTrackId,
                            onPlay = { requestNotifications(); viewModel.playEpisode(it) },
                            onFinished = viewModel::markEpisodeFinished,
                            onDelete = viewModel::deleteDownload,
                        )
                    }
                }
            }
        }
    }

    addingTrackIds?.let { ids ->
        AddToPlaylistDialog(
            playlists = playlists,
            onPick = { viewModel.addToPlaylist(ids, it); addingTrackIds = null },
            onCreateAndAdd = { viewModel.createPlaylistAndAdd(it, ids); addingTrackIds = null },
            onDismiss = { addingTrackIds = null },
        )
    }
}

@Composable
private fun SelectionBar(
    count: Int,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onPlay: () -> Unit,
    onQueue: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Cancelar selección") }
        Text(
            if (count == 1) "1 seleccionada" else "$count seleccionadas",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onSelectAll) { Icon(Icons.Filled.SelectAll, "Seleccionar todas") }
        IconButton(onClick = onPlay) { Icon(Icons.Filled.PlayArrow, "Reproducir selección") }
        IconButton(onClick = onQueue) { Icon(Icons.AutoMirrored.Filled.QueueMusic, "Agregar selección a la cola") }
        FilledTonalButton(onClick = onAddToPlaylist) {
            Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Playlist")
        }
    }
}

/** Pestaña Podcasts: episodios descargados agrupados por programa, con dónde quedaste en cada uno. */
@Composable
private fun PodcastList(
    shows: List<PodcastShowGroup>,
    positions: Map<String, Long>,
    currentTrackId: String?,
    onPlay: (Track) -> Unit,
    onFinished: (Track) -> Unit,
    onDelete: (Track) -> Unit,
) {
    if (shows.isEmpty()) {
        EmptyState(
            Icons.Filled.Podcasts,
            "Aún no tienes podcasts. Búscalos en Descargar › Podcasts o pega ahí un enlace de Spotify.",
        )
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        shows.forEach { show ->
            item(key = "show-" + show.name) {
                ListItem(
                    leadingContent = { Artwork(show.artworkUrl, 52.dp) },
                    supportingContent = { Text(if (show.episodes.size == 1) "1 episodio" else "${show.episodes.size} episodios") },
                ) { Text(show.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
            items(show.episodes, key = { it.id }) { ep ->
                val pos = positions[ep.id]
                val duration = ep.durationMs
                TrackRow(
                    track = ep,
                    isCurrent = ep.id == currentTrackId,
                    onClick = { onPlay(ep) },
                    supportingText = when {
                        !ep.isOffline -> "Descargando…"
                        pos != null && duration != null && duration > 0 -> "Quedaste en ${formatTime(pos)} de ${formatTime(duration)}"
                        pos != null -> "Quedaste en ${formatTime(pos)}"
                        duration != null -> formatTime(duration)
                        else -> "Episodio"
                    },
                    actions = buildList {
                        if (pos != null) add(TrackAction("Marcar como escuchado") { onFinished(ep) })
                        add(TrackAction("Eliminar descarga") { onDelete(ep) })
                    },
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun GroupList(groups: List<TrackGroup>, icon: ImageVector, emptyMessage: String, onOpen: (TrackGroup) -> Unit) {
    if (groups.isEmpty()) {
        EmptyState(icon, emptyMessage)
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(groups, key = { it.name }) { g ->
            ListItem(
                modifier = Modifier.clickable { onOpen(g) },
                leadingContent = { Artwork(g.artworkUrl, 52.dp) },
                supportingContent = { Text(if (g.count == 1) "1 canción" else "${g.count} canciones") },
            ) { Text(g.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun SearchRow(
    query: String,
    onQueryChange: (String) -> Unit,
    includeMessaging: Boolean,
    onToggleMessaging: () -> Unit,
    onRefresh: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    if (showInfo) LibraryInfoDialog(onDismiss = { showInfo = false })
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f),
            placeholder = { Text("Buscar canción o artista") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { onQueryChange("") }) { Icon(Icons.Filled.Clear, "Borrar búsqueda") }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.extraLarge,
        )
        IconButton(onClick = { showInfo = true }) {
            Icon(Icons.Outlined.Info, "Formatos y eliminar canciones", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Más opciones") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Buscar canciones nuevas") },
                    leadingIcon = { Icon(Icons.Filled.Refresh, null) },
                    onClick = { menu = false; onRefresh() },
                )
                DropdownMenuItem(
                    text = { Text("Incluir audios de WhatsApp") },
                    leadingIcon = { if (includeMessaging) Icon(Icons.Filled.Check, null) else Spacer(Modifier.size(24.dp)) },
                    onClick = { menu = false; onToggleMessaging() },
                )
            }
        }
    }
}

/** Explica los formatos (extensiones) de las canciones y qué hace "Eliminar". */
@Composable
private fun LibraryInfoDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tu biblioteca") },
        text = {
            Text(
                "Formatos de las canciones\n" +
                    "• MP3: canciones del catálogo libre y muchas de tu teléfono.\n" +
                    "• M4A (AAC): la mayoría de descargas de YouTube y Spotify. Suena igual que un MP3 y pesa menos.\n" +
                    "• WEBM (Opus): algunas descargas de YouTube cuando no hay M4A.\n" +
                    "• También suenan FLAC, OGG y WAV que tengas en el teléfono.\n" +
                    "Las descargas antiguas pueden terminar en .mp3 aunque por dentro sean M4A; suenan igual.\n\n" +
                    "Eliminar\n" +
                    "• \"Eliminar descarga\" borra el archivo del teléfono y libera espacio. Si estaba sonando, sale de la cola.\n" +
                    "• \"Quitar de la biblioteca\" (canciones solo con internet) solo quita el acceso: no había archivo.\n" +
                    "• La música propia de tu teléfono no se borra desde la app.\n\n" +
                    "Podcasts\n" +
                    "• Los episodios descargados van en la pestaña Podcasts, separados de tus canciones.\n" +
                    "• Cada episodio recuerda dónde quedaste; \"Marcar como escuchado\" lo reinicia.",
            )
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Entendido") } },
    )
}

@Composable
private fun PlayHeader(count: Int, onPlay: () -> Unit, onShuffle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (count == 1) "1 canción" else "$count canciones",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        FilledTonalButton(onClick = onShuffle, enabled = count > 0) {
            Icon(Icons.Filled.Shuffle, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Aleatorio")
        }
        Spacer(Modifier.width(8.dp))
        Button(onClick = onPlay, enabled = count > 0) {
            Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Reproducir")
        }
    }
}

/** Pide POST_NOTIFICATIONS (Android 13+) una sola vez, al empezar a reproducir. */
@Composable
fun rememberNotificationPermissionRequester(): () -> Unit {
    val context = LocalContext.current
    var asked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    return {
        if (!asked) {
            asked = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
