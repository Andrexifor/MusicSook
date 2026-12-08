package com.andrexifor.musicsook.core.designsystem.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.andrexifor.musicsook.core.model.Origin
import com.andrexifor.musicsook.core.model.Track

data class TrackAction(val label: String, val onClick: () -> Unit)

@Composable
fun Artwork(url: String?, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size / 8))
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Filled.MusicNote,
            contentDescription = null,
            modifier = Modifier.size(size / 2),
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size),
            )
        }
    }
}

/**
 * Fila de canción.
 * @param selectionMode si es true, tocar selecciona en vez de reproducir.
 * @param dragHandle asa para reordenar (en playlists).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    onClick: () -> Unit,
    actions: List<TrackAction>,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    dragHandle: (@Composable () -> Unit)? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val pending = track.origin == Origin.SPOTIFY && !track.isOffline && !track.isOnlineOnly
    val dimmed = track.localUnavailable || pending
    ListItem(
        modifier = modifier
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .alpha(if (dimmed) 0.45f else 1f),
        colors = if (selected) {
            ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        } else {
            ListItemDefaults.colors()
        },
        leadingContent = {
            Box(contentAlignment = Alignment.Center) {
                Artwork(track.artworkUrl, 48.dp)
                when {
                    selected -> Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.CheckCircle, "Seleccionada", tint = MaterialTheme.colorScheme.onPrimary) }
                    isCurrent -> Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.GraphicEq, "Sonando", tint = Color.White) }
                }
            }
        },
        supportingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusBadge(track)
                Text(
                    when {
                        track.localUnavailable -> "No disponible: el archivo se movió o se borró"
                        pending -> "${track.artistLine} · no está en tu teléfono"
                        track.artistLine.isBlank() -> "Artista desconocido"
                        else -> track.artistLine
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!selectionMode && actions.isNotEmpty()) {
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, "Opciones de ${track.title}") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            actions.forEach { action ->
                                DropdownMenuItem(
                                    text = { Text(action.label) },
                                    onClick = { menuOpen = false; action.onClick() },
                                )
                            }
                        }
                    }
                }
                dragHandle?.invoke()
            }
        },
    ) {
        Text(
            track.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontWeight = if (isCurrent) FontWeight.Bold else null,
            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** Ícono pequeño solo cuando aporta información (ADR-003): descargada, solo online o no disponible. */
@Composable
private fun StatusBadge(track: Track) {
    val (icon, desc, tint) = when {
        track.localUnavailable -> Triple(Icons.Filled.ErrorOutline, "No disponible", MaterialTheme.colorScheme.error)
        track.origin == Origin.SPOTIFY && !track.isOffline && !track.isOnlineOnly ->
            Triple(Icons.Filled.CloudOff, "Aún sin audio", MaterialTheme.colorScheme.onSurfaceVariant)
        track.isOnlineOnly -> Triple(Icons.Filled.SmartDisplay, "Solo con internet", MaterialTheme.colorScheme.onSurfaceVariant)
        track.isOffline && track.origin != Origin.LOCAL -> Triple(Icons.Filled.DownloadDone, "Descargada", MaterialTheme.colorScheme.primary)
        else -> return
    }
    Icon(icon, desc, tint = tint, modifier = Modifier.size(16.dp))
    androidx.compose.foundation.layout.Spacer(Modifier.size(4.dp))
}

