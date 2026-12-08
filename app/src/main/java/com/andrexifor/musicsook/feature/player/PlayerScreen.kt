package com.andrexifor.musicsook.feature.player

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.TextButton
import com.andrexifor.musicsook.playback.QueueEntry
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrexifor.musicsook.core.designsystem.component.Artwork
import com.andrexifor.musicsook.playback.RepeatMode

@Composable
fun PlayerScreen(onClose: () -> Unit, viewModel: PlayerViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val inactive = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
    val scope = rememberCoroutineScope()
    val dragOffset = remember { Animatable(0f) }
    val closeThreshold = with(LocalDensity.current) { 160.dp.toPx() }
    var showQueue by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .offset { IntOffset(0, dragOffset.value.roundToInt()) }
            .background(MaterialTheme.colorScheme.surface)
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { delta ->
                    scope.launch { dragOffset.snapTo((dragOffset.value + delta).coerceAtLeast(0f)) }
                },
                onDragStopped = { velocity ->
                    if (dragOffset.value > closeThreshold || velocity > 2_000f) onClose()
                    else dragOffset.animateTo(0f)
                },
            )
            .statusBarsPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.CenterStart)) {
                Icon(Icons.Filled.KeyboardArrowDown, "Cerrar")
            }
            // Indicador de que se puede deslizar hacia abajo.
            Box(
                Modifier.size(width = 36.dp, height = 4.dp)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(2.dp)),
            )
            IconButton(onClick = { showQueue = true }, modifier = Modifier.align(Alignment.CenterEnd), enabled = state.queue.isNotEmpty()) {
                Icon(Icons.AutoMirrored.Filled.QueueMusic, "A continuación")
            }
        }
        Spacer(Modifier.weight(0.5f))
        Artwork(state.artworkUri, 300.dp, Modifier.fillMaxWidth().aspectRatio(1f))
        Spacer(Modifier.height(24.dp))
        Text(
            state.title.ifBlank { "Nada en reproducción" },
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
        Text(state.artist, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(16.dp))

        val duration = state.durationMs.coerceAtLeast(1).toFloat()
        val sliderState = remember(duration) { SliderState(trackRange = 0f..duration) }
        // Mientras se arrastra no se pisa con las actualizaciones de posición.
        var dragging by remember { mutableStateOf(false) }
        LaunchedEffect(sliderState, state.positionMs, dragging) {
            if (!dragging) sliderState.value = state.positionMs.toFloat().coerceIn(0f, duration)
        }
        Slider(
            state = sliderState,
            onValueChange = { dragging = true; sliderState.value = it },
            onValueChangeFinished = {
                viewModel.seekTo(sliderState.value.toLong())
                dragging = false
            },
            enabled = state.durationMs > 0,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                formatTime(if (dragging) sliderState.value.toLong() else state.positionMs),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(formatTime(state.durationMs), style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(16.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = viewModel::toggleShuffle) {
                Icon(Icons.Filled.Shuffle, "Aleatorio",
                    tint = if (state.shuffle) MaterialTheme.colorScheme.primary else inactive)
            }
            IconButton(onClick = viewModel::previous) {
                Icon(Icons.Filled.SkipPrevious, "Anterior", Modifier.size(36.dp))
            }
            FilledIconButton(onClick = viewModel::togglePlayPause, modifier = Modifier.size(72.dp)) {
                Icon(
                    if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    if (state.isPlaying) "Pausar" else "Reproducir",
                    Modifier.size(40.dp),
                )
            }
            IconButton(onClick = viewModel::next, enabled = state.hasNext) {
                Icon(Icons.Filled.SkipNext, "Siguiente", Modifier.size(36.dp))
            }
            IconButton(onClick = viewModel::cycleRepeat) {
                Icon(
                    if (state.repeatMode == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                    "Repetir",
                    tint = if (state.repeatMode == RepeatMode.OFF) inactive else MaterialTheme.colorScheme.primary,
                )
            }
        }
        Spacer(Modifier.weight(0.6f))
        val upNext = state.queue.drop(1)
        if (upNext.isNotEmpty()) {
            TextButton(onClick = { showQueue = true }) {
                Icon(Icons.AutoMirrored.Filled.QueueMusic, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("A continuación: ${upNext.first().title}", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.weight(0.4f))
    }

    if (showQueue) {
        QueueSheet(
            queue = state.queue,
            onSkip = { viewModel.skipTo(it) },
            onRemove = { viewModel.removeFromQueue(it) },
            onDismiss = { showQueue = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSheet(
    queue: List<QueueEntry>,
    onSkip: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            "A continuación",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        LazyColumn(Modifier.fillMaxWidth()) {
            itemsIndexed(queue, key = { _, e -> e.index }) { pos, entry ->
                val current = pos == 0
                ListItem(
                    modifier = Modifier.clickable(enabled = !current) { onSkip(entry.index) }.animateItem(),
                    leadingContent = { Artwork(entry.artworkUri, 44.dp) },
                    overlineContent = if (current) ({ Text("Sonando ahora") }) else null,
                    supportingContent = { Text(entry.artist.ifBlank { "Artista desconocido" }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingContent = if (current) null else ({
                        IconButton(onClick = { onRemove(entry.index) }) { Icon(Icons.Filled.Close, "Quitar de la cola") }
                    }),
                ) {
                    Text(
                        entry.title,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
