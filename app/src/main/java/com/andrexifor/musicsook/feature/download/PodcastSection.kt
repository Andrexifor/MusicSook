package com.andrexifor.musicsook.feature.download

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrexifor.musicsook.core.designsystem.component.Artwork
import com.andrexifor.musicsook.core.designsystem.component.EmptyState
import com.andrexifor.musicsook.core.model.DownloadState
import com.andrexifor.musicsook.data.download.DownloadStatus
import com.andrexifor.musicsook.data.podcast.PodcastEpisode
import com.andrexifor.musicsook.feature.player.formatTime
import java.text.DateFormat
import java.util.Date

/** Pestaña Podcasts de Descargar: búsqueda de programas o el programa abierto. */
@Composable
internal fun PodcastSection(viewModel: PodcastViewModel) {
    val show by viewModel.show.collectAsStateWithLifecycle()
    val current = show
    if (current != null) PodcastShowView(viewModel, current) else PodcastSearchResults(viewModel)
}

@Composable
private fun PodcastSearchResults(viewModel: PodcastViewModel) {
    val state by viewModel.search.collectAsStateWithLifecycle()
    if (state.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
    Box(Modifier.fillMaxSize()) {
        when {
            state.error != null -> EmptyState(
                icon = Icons.Filled.WifiOff,
                title = "No se pudo buscar podcasts",
                message = state.error!!,
            )
            state.searchedQuery == null && !state.searching -> EmptyState(
                icon = Icons.Filled.Podcasts,
                title = "Podcasts",
                message = "Busca un programa por su nombre o pega el enlace de un podcast o episodio de Spotify. " +
                    "Los episodios se bajan de su feed público y suenan sin internet.",
            )
            state.shows.isEmpty() && !state.searching -> EmptyState(
                icon = Icons.Filled.SearchOff,
                message = "No encontramos podcasts para \"${state.searchedQuery}\".",
            )
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(state.shows, key = { it.feedUrl }) { podcast ->
                    ListItem(
                        modifier = Modifier.clickable { viewModel.openShow(podcast) },
                        leadingContent = { Artwork(podcast.artworkUrl, 56.dp) },
                        supportingContent = {
                            Text(
                                listOfNotNull(
                                    podcast.author.ifBlank { null },
                                    podcast.episodeCount.takeIf { it > 0 }?.let { "$it episodios" },
                                ).joinToString(" · "),
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Abrir podcast") },
                    ) { Text(podcast.title, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
    }
}

@Composable
private fun PodcastShowView(viewModel: PodcastViewModel, ui: PodcastShowState) {
    val statuses by viewModel.statuses.collectAsStateWithLifecycle()
    var confirmAll by remember { mutableStateOf(false) }
    val podcast = ui.podcast
    fun statusOf(ep: PodcastEpisode): DownloadStatus? = statuses[viewModel.statusKey(podcast, ep)]
    fun isPending(ep: PodcastEpisode): Boolean = statusOf(ep)?.state.let {
        it != DownloadState.COMPLETED && it != DownloadState.QUEUED && it != DownloadState.RUNNING
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = viewModel::closeShow) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
            Artwork(podcast.artworkUrl, 48.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(podcast.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val done = ui.episodes.count { statusOf(it)?.state == DownloadState.COMPLETED }
                val subtitle = listOfNotNull(
                    podcast.author.ifBlank { null },
                    if (ui.episodes.isNotEmpty()) "${ui.episodes.size} episodios" else null,
                    if (done > 0) "$done descargados" else null,
                ).joinToString(" · ")
                if (subtitle.isNotBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        when {
            ui.loading -> {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                Text("Buscando el podcast y sus episodios…", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ui.error != null -> EmptyState(
                icon = Icons.Filled.ErrorOutline,
                title = "No se pudo abrir",
                message = ui.error,
                actionLabel = if (podcast.feedUrl.startsWith("http")) "Reintentar" else null,
                onAction = if (podcast.feedUrl.startsWith("http")) viewModel::retry else null,
            )
            else -> LazyColumn(Modifier.fillMaxSize()) {
                ui.highlighted?.let { ep ->
                    item(key = "highlight") {
                        Text(
                            if (ep.youtubeVideoId != null) "Del enlace de Spotify · se baja desde YouTube" else "Del enlace de Spotify",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 16.dp, top = 8.dp),
                        )
                        EpisodeRow(ep, statusOf(ep), highlighted = true, onDownload = { viewModel.download(ep) }, onCancel = viewModel::cancel)
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    }
                }
                if (ui.noFeed) {
                    item(key = "nofeed") {
                        Text(
                            "Este programa no tiene un feed público (parece exclusivo de Spotify): solo se puede bajar este episodio.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
                if (ui.episodes.isNotEmpty()) {
                    item(key = "actions") {
                        val pendingAll = ui.episodes.count(::isPending)
                        val pendingLatest = ui.episodes.take(10).count(::isPending)
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { viewModel.downloadLatest(10) },
                                enabled = pendingLatest > 0 && !ui.enqueuing,
                                modifier = Modifier.weight(1f),
                            ) {
                                if (ui.enqueuing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                else Icon(Icons.Filled.Download, null, Modifier.size(18.dp))
                                Text(if (pendingLatest > 0) "Últimos 10" else "Últimos al día", Modifier.padding(start = 6.dp))
                            }
                            FilledTonalButton(
                                onClick = { if (pendingAll > 20) confirmAll = true else viewModel.downloadLatest(null) },
                                enabled = pendingAll > 0 && !ui.enqueuing,
                                modifier = Modifier.weight(1f),
                            ) { Text(if (pendingAll > 0) "Todos ($pendingAll)" else "Todos descargados") }
                        }
                    }
                    items(ui.episodes.take(ui.visibleCount), key = { "ep-" + it.guid }) { ep ->
                        EpisodeRow(ep, statusOf(ep), highlighted = false, onDownload = { viewModel.download(ep) }, onCancel = viewModel::cancel)
                    }
                    if (ui.episodes.size > ui.visibleCount) {
                        item(key = "more") {
                            TextButton(onClick = viewModel::showMore, modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                                Text("Mostrar más episodios (${ui.episodes.size - ui.visibleCount} restantes)")
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmAll) {
        val pending = ui.episodes.count(::isPending)
        val bytes = ui.episodes.filter(::isPending).sumOf { it.sizeBytes ?: (it.durationMs ?: 0L) * 96 / 8 }
        AlertDialog(
            onDismissRequest = { confirmAll = false },
            title = { Text("¿Descargar $pending episodios?") },
            text = {
                Text(
                    "Ocupará aproximadamente ${"%.1f".format(bytes / 1_000_000_000.0)} GB. " +
                        "Las descargas siguen aunque cierres la app.",
                )
            },
            confirmButton = { TextButton(onClick = { confirmAll = false; viewModel.downloadLatest(null) }) { Text("Descargar") } },
            dismissButton = { TextButton(onClick = { confirmAll = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun EpisodeRow(
    episode: PodcastEpisode,
    status: DownloadStatus?,
    highlighted: Boolean,
    onDownload: () -> Unit,
    onCancel: (DownloadStatus) -> Unit,
) {
    val details = listOfNotNull(
        episode.publishedAtMs?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)) },
        episode.durationMs?.let(::formatTime),
        episode.sizeBytes?.let { "%.0f MB".format(it / 1_000_000.0) },
    ).joinToString(" · ")
    ListItem(
        colors = if (highlighted) ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else ListItemDefaults.colors(),
        leadingContent = { Artwork(episode.artworkUrl, 48.dp) },
        supportingContent = { SupportingWithStatus(details, status, maxLines = 1) },
        trailingContent = { DownloadAction(status, isExtracting = false, onDownload = onDownload, onCancel = onCancel) },
    ) { Text(episode.title, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}
