package com.andrexifor.musicsook.feature.library

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrexifor.musicsook.R
import com.andrexifor.musicsook.core.designsystem.component.EmptyState

@Composable
fun LibraryScreen(viewModel: LibraryViewModel = hiltViewModel()) {
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    if (tracks.isEmpty()) {
        EmptyState(Icons.Filled.LibraryMusic, stringResource(R.string.library_empty))
        return
    }
    LazyColumn {
        items(tracks, key = { it.id }) { track ->
            ListItem(
                supportingContent = { Text(track.artists.joinToString()) },
                trailingContent = {
                    // ADR-003: indicar si la canción es offline u online.
                    Icon(
                        if (track.isOffline) Icons.Filled.CloudOff else Icons.Filled.SmartDisplay,
                        contentDescription = if (track.isOffline) "Offline" else "YouTube",
                    )
                },
            ) { Text(track.title) }
        }
    }
}
