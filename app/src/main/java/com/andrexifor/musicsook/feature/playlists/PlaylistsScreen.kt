package com.andrexifor.musicsook.feature.playlists

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.Link
import androidx.compose.ui.Alignment
import com.andrexifor.musicsook.core.model.PlaylistOrigin
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrexifor.musicsook.core.designsystem.component.Artwork
import com.andrexifor.musicsook.core.designsystem.component.EmptyState
import com.andrexifor.musicsook.core.designsystem.component.NameDialog
import com.andrexifor.musicsook.core.designsystem.component.countLabel
import com.andrexifor.musicsook.core.designsystem.component.suggestPlaylistName
import com.andrexifor.musicsook.core.model.Playlist

@Composable
fun PlaylistsScreen(
    onOpen: (String) -> Unit,
    onOpenSpotify: () -> Unit,
    viewModel: PlaylistsViewModel = hiltViewModel(),
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Playlist?>(null) }
    var deleting by remember { mutableStateOf<Playlist?>(null) }

    Scaffold(
        floatingActionButton = {
            if (playlists.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { creating = true },
                    icon = { Icon(Icons.Filled.Add, null) },
                    text = { Text("Nueva playlist") },
                )
            }
        },
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (playlists.isEmpty()) {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f)) {
                        EmptyState(
                            icon = Icons.AutoMirrored.Filled.QueueMusic,
                            title = "Crea tu primera playlist",
                            message = "Agrupa tus canciones favoritas para escucharlas cuando quieras.",
                            actionLabel = "Nueva playlist",
                            onAction = { creating = true },
                        )
                    }
                    TextButton(onClick = onOpenSpotify, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 24.dp)) {
                        Icon(Icons.Filled.Link, null); Spacer(Modifier.width(8.dp)); Text("Importar desde Spotify")
                    }
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                    item(key = "spotify") {
                        ListItem(
                            modifier = Modifier.clickable(onClick = onOpenSpotify),
                            leadingContent = { Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Link, null) } },
                            supportingContent = { Text("Trae tus playlists de Spotify") },
                        ) { Text("Importar desde Spotify", style = MaterialTheme.typography.titleMedium) }
                    }
                    items(playlists, key = { it.id }) { playlist ->
                        var menu by remember { mutableStateOf(false) }
                        ListItem(
                            modifier = Modifier.clickable { onOpen(playlist.id) },
                            leadingContent = { Artwork(playlist.coverUrl, 56.dp) },
                            supportingContent = {
                                Text((if (playlist.origin == PlaylistOrigin.SPOTIFY) "Spotify · " else "") + playlist.countLabel())
                            },
                            trailingContent = {
                                Box {
                                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Opciones de ${playlist.name}") }
                                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        DropdownMenuItem(text = { Text("Renombrar") }, onClick = { menu = false; renaming = playlist })
                                        DropdownMenuItem(
                                            text = { Text("Eliminar", color = MaterialTheme.colorScheme.error) },
                                            onClick = { menu = false; deleting = playlist },
                                        )
                                    }
                                }
                            },
                        ) { Text(playlist.name, style = MaterialTheme.typography.titleMedium) }
                    }
                }
            }
        }
    }

    if (creating) {
        NameDialog(
            title = "Nueva playlist",
            initial = suggestPlaylistName(playlists),
            confirmLabel = "Crear",
            onConfirm = { name -> creating = false; viewModel.create(name, onOpen) },
            onDismiss = { creating = false },
        )
    }
    renaming?.let { p ->
        NameDialog(
            "Renombrar playlist", initial = p.name,
            onConfirm = { viewModel.rename(p.id, it); renaming = null }, onDismiss = { renaming = null },
        )
    }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("¿Eliminar \"${p.name}\"?") },
            text = { Text("Se elimina la playlist. Tus canciones siguen en la Biblioteca.") },
            confirmButton = {
                TextButton(onClick = { viewModel.delete(p.id); deleting = null }) {
                    Text("Eliminar", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } },
        )
    }
}
