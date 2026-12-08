package com.andrexifor.musicsook.feature.playlists

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrexifor.musicsook.core.designsystem.component.Artwork
import com.andrexifor.musicsook.core.designsystem.component.EmptyState
import com.andrexifor.musicsook.core.designsystem.component.TrackAction
import com.andrexifor.musicsook.core.designsystem.component.TrackRow
import com.andrexifor.musicsook.core.designsystem.component.countLabel
import com.andrexifor.musicsook.core.model.Playlist
import com.andrexifor.musicsook.core.model.Track
import com.andrexifor.musicsook.feature.library.rememberNotificationPermissionRequester
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    onBack: () -> Unit,
    onAddSongs: (String) -> Unit,
    viewModel: PlaylistDetailViewModel = hiltViewModel(),
) {
    val playlist by viewModel.playlist.collectAsStateWithLifecycle()
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val player by viewModel.playerState.collectAsStateWithLifecycle()
    val removed by viewModel.removed.collectAsStateWithLifecycle()
    val requestNotifications = rememberNotificationPermissionRequester()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // Orden local mientras se arrastra; se guarda al soltar.
    var order by remember(tracks) { mutableStateOf(tracks) }
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val fromIdx = order.indexOfFirst { it.id == from.key }
        val toIdx = order.indexOfFirst { it.id == to.key }
        if (fromIdx >= 0 && toIdx >= 0) order = order.toMutableList().apply { add(toIdx, removeAt(fromIdx)) }
    }
    val haptics = LocalHapticFeedback.current

    LaunchedEffect(removed) {
        val r = removed ?: return@LaunchedEffect
        viewModel.removedShown()
        val result = snackbar.showSnackbar("Quitaste \"${r.title}\"", actionLabel = "Deshacer", duration = SnackbarDuration.Long)
        if (result == SnackbarResult.ActionPerformed) viewModel.undoRemove(r)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") }
                },
                windowInsets = WindowInsets(0),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "header") {
                Header(
                    playlist = playlist,
                    hasPlayable = tracks.any { it.isOffline },
                    onPlay = { requestNotifications(); viewModel.playAll() },
                    onShuffle = { requestNotifications(); viewModel.shuffle() },
                    onAddSongs = { onAddSongs(viewModel.playlistId) },
                )
            }
            if (tracks.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        icon = Icons.AutoMirrored.Filled.QueueMusic,
                        message = "Esta playlist está vacía.\nToca \"Agregar canciones\" para elegir tus favoritas.",
                        modifier = Modifier.height(280.dp),
                    )
                }
            }
            itemsIndexed(order, key = { _, t -> t.id }) { index, track ->
                ReorderableItem(reorderState, key = track.id) { dragging ->
                    val elevation by animateDpAsState(if (dragging) 8.dp else 0.dp, label = "drag")
                    Surface(shadowElevation = elevation) {
                        SwipeToRemove(onRemove = { viewModel.remove(track) }) {
                            TrackRow(
                                track = track,
                                isCurrent = track.id == player.currentTrackId,
                                onClick = { requestNotifications(); viewModel.play(track) },
                                actions = buildList {
                                    if (track.isOffline) {
                                        add(TrackAction("Reproducir a continuación") {
                                            viewModel.playNext(track); scope.launch { snackbar.showSnackbar("Sonará a continuación") }
                                        })
                                        add(TrackAction("Agregar a la cola") {
                                            viewModel.addToQueue(track); scope.launch { snackbar.showSnackbar("Agregada a la cola") }
                                        })
                                    }
                                    // Alternativa accesible al arrastre.
                                    if (index > 0) add(TrackAction("Mover arriba") { viewModel.move(index, index - 1) })
                                    if (index < order.lastIndex) add(TrackAction("Mover abajo") { viewModel.move(index, index + 1) })
                                    add(TrackAction("Quitar de la playlist") { viewModel.remove(track) })
                                },
                                dragHandle = {
                                    IconButton(
                                        onClick = {},
                                        modifier = Modifier.draggableHandle(
                                            onDragStarted = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                                            onDragStopped = { viewModel.setOrder(order.map { it.id }) },
                                        ),
                                    ) { Icon(Icons.Filled.DragHandle, "Arrastrar para reordenar") }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(
    playlist: Playlist?,
    hasPlayable: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onAddSongs: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(playlist?.coverUrl, 96.dp)
            Column(Modifier.padding(start = 16.dp)) {
                Text(playlist?.name.orEmpty(), style = MaterialTheme.typography.headlineSmall)
                Text(
                    playlist?.countLabel().orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onPlay, enabled = hasPlayable, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Reproducir")
            }
            FilledTonalButton(onClick = onShuffle, enabled = hasPlayable, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Shuffle, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Aleatorio")
            }
        }
        OutlinedButton(onClick = onAddSongs, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Agregar canciones")
        }
        Spacer(Modifier.height(8.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToRemove(onRemove: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        enableDismissFromStartToEnd = false,
        onDismiss = { value -> if (value == SwipeToDismissBoxValue.EndToStart) onRemove() },
        backgroundContent = {
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(Icons.Filled.Delete, "Quitar", tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
    ) { content() }
}
