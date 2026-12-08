package com.andrexifor.musicsook.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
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

@Composable
fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    onClick: () -> Unit,
    actions: List<TrackAction>,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val enabled = track.isOffline
    ListItem(
        modifier = Modifier
            .clickable(onClick = onClick)
            .alpha(if (enabled || track.isOnlineOnly) 1f else 0.45f),
        leadingContent = { Artwork(track.artworkUrl, 48.dp) },
        supportingContent = {
            Text(
                when {
                    track.localUnavailable -> "No disponible: el archivo se movió o se borró"
                    track.artistLine.isBlank() -> "Artista desconocido"
                    else -> track.artistLine
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Box {
                TrackStatusAndMenu(track, onMenu = { menuOpen = true }, hasActions = actions.isNotEmpty())
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    actions.forEach { action ->
                        DropdownMenuItem(
                            text = { Text(action.label) },
                            onClick = { menuOpen = false; action.onClick() },
                        )
                    }
                }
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

@Composable
private fun TrackStatusAndMenu(track: Track, onMenu: () -> Unit, hasActions: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // ADR-003: indicar si la canción es offline u online.
        when {
            track.isOffline -> Icon(Icons.Filled.OfflinePin, "Disponible sin internet", tint = MaterialTheme.colorScheme.primary)
            track.isOnlineOnly -> Icon(Icons.Filled.SmartDisplay, "Solo online (YouTube)")
            track.localUnavailable -> Icon(Icons.Filled.ErrorOutline, "No disponible", tint = MaterialTheme.colorScheme.error)
        }
        if (hasActions) {
            IconButton(onClick = onMenu) { Icon(Icons.Filled.MoreVert, "Opciones") }
        }
    }
}
