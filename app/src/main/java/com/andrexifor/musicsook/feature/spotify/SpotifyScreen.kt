package com.andrexifor.musicsook.feature.spotify

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Link
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.andrexifor.musicsook.R
import com.andrexifor.musicsook.core.designsystem.component.EmptyState

@Composable
fun SpotifyScreen() {
    EmptyState(Icons.Filled.Link, stringResource(R.string.spotify_placeholder))
}
