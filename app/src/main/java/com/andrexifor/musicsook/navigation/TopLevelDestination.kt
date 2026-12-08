package com.andrexifor.musicsook.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import com.andrexifor.musicsook.R
import kotlin.reflect.KClass

enum class TopLevelDestination(
    val route: Any,
    val routeClass: KClass<*>,
    val icon: ImageVector,
    @StringRes val label: Int,
    /** Las pestañas sin implementar se ocultan para no mostrar pantallas vacías. */
    val visible: Boolean = true,
) {
    LIBRARY(LibraryRoute, LibraryRoute::class, Icons.Filled.LibraryMusic, R.string.tab_library),
    PLAYLISTS(PlaylistsRoute, PlaylistsRoute::class, Icons.AutoMirrored.Filled.QueueMusic, R.string.tab_playlists),
    DOWNLOAD(DownloadRoute, DownloadRoute::class, Icons.Filled.Download, R.string.tab_download, visible = false),
    SPOTIFY(SpotifyRoute, SpotifyRoute::class, Icons.Filled.Link, R.string.tab_spotify, visible = false),
    SETTINGS(SettingsRoute, SettingsRoute::class, Icons.Filled.Settings, R.string.tab_settings),
}
