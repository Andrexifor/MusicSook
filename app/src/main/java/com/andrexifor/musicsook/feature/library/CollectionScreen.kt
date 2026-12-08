package com.andrexifor.musicsook.feature.library

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrexifor.musicsook.core.designsystem.component.AddToPlaylistDialog
import com.andrexifor.musicsook.core.designsystem.component.Artwork
import com.andrexifor.musicsook.core.designsystem.component.TrackAction
import com.andrexifor.musicsook.core.designsystem.component.TrackRow
import com.andrexifor.musicsook.core.designsystem.component.formatDuration

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionScreen(
    onBack: () -> Unit,
    onOpenPlaylist: (String) -> Unit,
    viewModel: CollectionViewModel = hiltViewModel(),
) {
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()
    val playlists by viewModel.allPlaylists.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var adding by remember { mutableStateOf<List<String>?>(null) }
    val requestNotifications = rememberNotificationPermissionRequester()

    LaunchedEffect(message) {
        val m = message ?: return@LaunchedEffect
        viewModel.messageShown()
        if (snackbar.showSnackbar(m.text, actionLabel = m.playlistId?.let { "Ver" }) == SnackbarResult.ActionPerformed) m.playlistId?.let(onOpenPlaylist)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (viewModel.kind == GroupKind.ARTIST) "Artista" else "Álbum") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } },
                windowInsets = WindowInsets(0),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "header") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Artwork(tracks.firstNotNullOfOrNull { it.artworkUrl }, 96.dp)
                        Column(Modifier.padding(start = 16.dp)) {
                            Text(viewModel.name, style = MaterialTheme.typography.headlineSmall)
                            val total = tracks.sumOf { it.durationMs ?: 0 }
                            Text(
                                (if (tracks.size == 1) "1 canción" else "${tracks.size} canciones") +
                                    if (total >= 60_000) " · ${formatDuration(total)}" else "",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { requestNotifications(); viewModel.playAll() }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Reproducir")
                        }
                        FilledTonalButton(onClick = { requestNotifications(); viewModel.shuffle() }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Shuffle, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Aleatorio")
                        }
                        FilledTonalButton(onClick = { adding = tracks.map { it.id } }) {
                            Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Agregar todas a una playlist", Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
            items(tracks, key = { it.id }) { track ->
                TrackRow(
                    track = track,
                    isCurrent = track.id == player.currentTrackId,
                    onClick = { requestNotifications(); viewModel.play(track) },
                    actions = buildList {
                        if (track.isOffline) {
                            add(TrackAction("Reproducir a continuación") { viewModel.playNext(track) })
                            add(TrackAction("Agregar a la cola") { viewModel.addToQueue(track) })
                        }
                        add(TrackAction("Agregar a playlist") { adding = listOf(track.id) })
                    },
                )
            }
        }
    }

    adding?.let { ids ->
        AddToPlaylistDialog(
            playlists = playlists,
            onPick = { viewModel.addToPlaylist(ids, it); adding = null },
            onCreateAndAdd = { viewModel.createPlaylistAndAdd(it, ids); adding = null },
            onDismiss = { adding = null },
        )
    }
}
