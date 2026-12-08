package com.andrexifor.musicsook.feature.download

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.andrexifor.musicsook.R
import com.andrexifor.musicsook.core.designsystem.component.EmptyState

@Composable
fun DownloadScreen() {
    EmptyState(Icons.Filled.Download, stringResource(R.string.download_placeholder))
}
