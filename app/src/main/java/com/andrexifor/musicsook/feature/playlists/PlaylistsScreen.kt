package com.andrexifor.musicsook.feature.playlists

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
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
fun PlaylistsScreen(viewModel: PlaylistsViewModel = hiltViewModel()) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    if (playlists.isEmpty()) {
        EmptyState(Icons.AutoMirrored.Filled.QueueMusic, stringResource(R.string.playlists_empty))
        return
    }
    LazyColumn {
        items(playlists, key = { it.id }) { playlist ->
            ListItem { Text(playlist.name) }
        }
    }
}
