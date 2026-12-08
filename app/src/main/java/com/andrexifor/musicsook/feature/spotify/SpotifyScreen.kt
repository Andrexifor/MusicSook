package com.andrexifor.musicsook.feature.spotify

import android.content.ActivityNotFoundException
import android.content.Intent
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FileOpen
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.andrexifor.musicsook.data.spotify.ImportedPlaylist
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrexifor.musicsook.core.designsystem.component.Artwork
import com.andrexifor.musicsook.data.spotify.SpotifyPlaylist
import com.andrexifor.musicsook.data.spotify.SpotifyState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpotifyScreen(
    onBack: () -> Unit,
    onOpenPlaylist: (String) -> Unit,
    viewModel: SpotifyViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val load by viewModel.load.collectAsStateWithLifecycle()
    val imported by viewModel.imported.collectAsStateWithLifecycle()
    val importing by viewModel.importing.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val connectError by viewModel.connectError.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val filePreview by viewModel.filePreview.collectAsStateWithLifecycle()
    val fileBusy by viewModel.fileBusy.collectAsStateWithLifecycle()
    var pasting by remember { mutableStateOf(false) }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.readFiles(uris)
    }
    val fileActions = FileActions(
        busy = fileBusy,
        onRequestData = {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, PRIVACY_URL.toUri()))
            } catch (_: ActivityNotFoundException) { }
        },
        onPickFile = { pickFiles.launch(arrayOf("application/zip", "application/json", "text/*", "application/octet-stream")) },
        onPaste = { pasting = true },
    )
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(message) {
        val m = message ?: return@LaunchedEffect
        viewModel.messageShown()
        val r = snackbar.showSnackbar(m.text, actionLabel = m.playlistId?.let { "Ver" })
        if (r == SnackbarResult.ActionPerformed) m.playlistId?.let(onOpenPlaylist)
    }
    LaunchedEffect(connectError) {
        val e = connectError ?: return@LaunchedEffect
        viewModel.connectErrorShown()
        snackbar.showSnackbar(e)
    }

    val connect: () -> Unit = {
        scope.launch {
            val url = viewModel.loginUrl()
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
            } catch (_: ActivityNotFoundException) {
                snackbar.showSnackbar("No hay un navegador para abrir Spotify.")
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Spotify") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } },
                actions = {
                    if (state is SpotifyState.Connected) {
                        IconButton(onClick = viewModel::refresh, enabled = !load.loading) { Icon(Icons.Filled.Refresh, "Actualizar lista") }
                    }
                },
                windowInsets = WindowInsets(0),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val s = state) {
                null -> Unit
                SpotifyState.NotConfigured -> Intro(onConnect = null, error = null, files = fileActions)
                SpotifyState.Disconnected -> Intro(onConnect = connect, error = load.error, files = fileActions)
                is SpotifyState.Connected -> Connected(
                    user = s.displayName,
                    userId = s.userId,
                    load = load,
                    imported = imported,
                    importing = importing,
                    onImport = viewModel::import,
                    onOpen = onOpenPlaylist,
                    onRetry = viewModel::refresh,
                    onDisconnect = { viewModel.disconnect() },
                    files = fileActions,
                )
            }
        }
    }

    filePreview?.let { found ->
        FilePreviewDialog(found, onImport = viewModel::importFromFile, onDismiss = viewModel::dismissPreview)
    }
    if (pasting) {
        PasteDialog(
            onImport = { name, text -> pasting = false; viewModel.importText(name, text) },
            onDismiss = { pasting = false },
        )
    }
}

private const val PRIVACY_URL = "https://www.spotify.com/account/privacy/"

private class FileActions(
    val busy: Boolean,
    val onRequestData: () -> Unit,
    val onPickFile: () -> Unit,
    val onPaste: () -> Unit,
)

/** Importar sin API: la exportación "Descargar tus datos" de Spotify (gratis, sin Premium). */
@Composable
private fun FileImportCard(files: FileActions, modifier: Modifier = Modifier) {
    OutlinedCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.FileOpen, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text("Importar con tus datos de Spotify", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Gratis y sin Premium. 1) Pide tus datos a Spotify (\"Datos de la cuenta\"). " +
                    "2) Cuando llegue el correo, descarga el .zip en el teléfono. 3) Elígelo aquí.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = files.onRequestData, modifier = Modifier.weight(1f)) { Text("Pedir mis datos") }
                Button(onClick = files.onPickFile, enabled = !files.busy, modifier = Modifier.weight(1f)) {
                    if (files.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Elegir archivo")
                }
            }
            TextButton(onClick = files.onPaste, enabled = !files.busy) { Text("O pega una lista de canciones") }
        }
    }
}

@Composable
private fun FilePreviewDialog(found: List<ImportedPlaylist>, onImport: (List<ImportedPlaylist>) -> Unit, onDismiss: () -> Unit) {
    val selected = remember(found) { mutableStateListOf<String>().apply { addAll(found.map { it.key }) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (found.size == 1) "1 playlist encontrada" else "${found.size} playlists encontradas") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(found, key = { it.key }) { p ->
                    val checked = p.key in selected
                    ListItem(
                        modifier = Modifier.toggleable(checked, onValueChange = { if (it) selected += p.key else selected -= p.key }),
                        leadingContent = { Checkbox(checked = checked, onCheckedChange = null) },
                        supportingContent = { Text(if (p.tracks.size == 1) "1 canción" else "${p.tracks.size} canciones") },
                    ) { Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onImport(found.filter { it.key in selected }) }, enabled = selected.isNotEmpty()) {
                Text("Importar (${selected.size})")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun PasteDialog(onImport: (String, String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pegar lista") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("Nombre de la playlist") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    text, { text = it },
                    label = { Text("Una por línea: Artista - Canción") },
                    minLines = 6, maxLines = 12,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onImport(name, text) }, enabled = text.isNotBlank()) { Text("Importar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun Intro(onConnect: (() -> Unit)?, error: String?, files: FileActions) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.Link, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text("Trae tus playlists de Spotify", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Benefit(Icons.Filled.Lock, "Solo lectura", "MusicSook solo ve tus playlists. No puede cambiar nada de tu cuenta.")
        Benefit(Icons.Filled.OfflinePin, "Sin internet si ya la tienes", "Las canciones que ya están en tu teléfono se enlazan solas y suenan offline.")
        Benefit(Icons.Filled.SmartDisplay, "El resto, desde YouTube", "Las que no tengas se podrán escuchar con internet (próximamente).")
        Spacer(Modifier.height(24.dp))
        FileImportCard(files)
        if (onConnect != null) {
            Spacer(Modifier.height(16.dp))
            Text(
                "Conexión directa (se actualiza sola). Spotify exige que la cuenta dueña de la app en el Dashboard tenga Premium.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onConnect, modifier = Modifier.fillMaxWidth()) { Text("Conectar con Spotify") }
        }
        error?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun Benefit(icon: ImageVector, title: String, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Connected(
    user: String,
    userId: String?,
    load: PlaylistsLoad,
    imported: Map<String, String>,
    importing: Set<String>,
    onImport: (SpotifyPlaylist) -> Unit,
    onOpen: (String) -> Unit,
    onRetry: () -> Unit,
    onDisconnect: () -> Unit,
    files: FileActions,
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Conectado como $user", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onDisconnect) { Text("Desconectar") }
        }
        if (load.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        load.error?.let { err ->
            OutlinedCard(Modifier.fillMaxWidth().padding(16.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text(err, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onRetry) { Text("Reintentar") }
                }
            }
            FileImportCard(files, Modifier.padding(horizontal = 16.dp))
        }
        if (!load.loading && load.error == null && load.playlists.size <= 1) {
            Text(
                "No encontramos playlists creadas por ti.",
                modifier = Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(load.playlists, key = { it.id }) { p ->
                val readable = p.readableBy(userId)
                val localId = imported[p.id]
                val busy = p.id in importing
                ListItem(
                    modifier = Modifier.alpha(if (readable) 1f else 0.5f),
                    leadingContent = {
                        if (p.id == SpotifyPlaylist.LIKED_ID) {
                            Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Favorite, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                            }
                        } else {
                            Artwork(p.imageUrl, 52.dp)
                        }
                    },
                    supportingContent = {
                        Text(
                            when {
                                !readable -> "De ${p.ownerName ?: "otra persona"} · Spotify no permite leerla"
                                p.trackCount != null -> (if (p.trackCount == 1) "1 canción" else "${p.trackCount} canciones") +
                                    (if (localId != null) " · importada" else "")
                                else -> if (localId != null) "Importada" else ""
                            },
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    },
                    trailingContent = {
                        when {
                            busy -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            !readable -> Unit
                            localId != null -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { onOpen(localId) }) { Icon(Icons.Filled.CheckCircle, "Abrir ${p.name}", tint = MaterialTheme.colorScheme.primary) }
                                FilledTonalButton(onClick = { onImport(p) }) { Text("Actualizar") }
                            }
                            else -> Button(onClick = { onImport(p) }) { Text("Importar") }
                        }
                    },
                ) { Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}
