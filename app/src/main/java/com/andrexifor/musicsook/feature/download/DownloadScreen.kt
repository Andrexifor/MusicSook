package com.andrexifor.musicsook.feature.download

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
    val state by viewModel.state.collectAsStateWithLifecycle()
    val statuses by viewModel.statuses.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val focus = LocalFocusManager.current

    LaunchedEffect(message) {
        val m = message ?: return@LaunchedEffect
        viewModel.messageShown()
        snackbar.showSnackbar(m)
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, contentWindowInsets = WindowInsets(0)) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = viewModel::onQueryChange,
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
                placeholder = { Text("Buscar música libre") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { viewModel.onQueryChange("") }) { Icon(Icons.Filled.Clear, "Borrar") }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); viewModel.search() }),
            )
            Text(
                "Fuentes: " + viewModel.sources.joinToString { it.label } + " · solo música con licencia libre",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
            )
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
                        message = "No encontramos música libre para \"$query\". Prueba con otro artista o género (rock, jazz, lo-fi…).",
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
    }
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
