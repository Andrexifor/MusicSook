package com.andrexifor.musicsook.navigation

import kotlinx.serialization.Serializable

@Serializable data object LibraryRoute
@Serializable data object PlaylistsRoute
@Serializable data object DownloadRoute
@Serializable data object SpotifyRoute
@Serializable data object SettingsRoute
@Serializable data class PlaylistDetailRoute(val playlistId: String)
@Serializable data class AddSongsRoute(val playlistId: String)
@Serializable data object PlayerRoute
