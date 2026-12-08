package com.andrexifor.musicsook.navigation

import kotlinx.serialization.Serializable

@Serializable data object LibraryRoute
@Serializable data object PlaylistsRoute
@Serializable data object DownloadRoute
@Serializable data object SettingsRoute
@Serializable data class PlaylistDetailRoute(val playlistId: String)
@Serializable data class AddSongsRoute(val playlistId: String)
@Serializable data class CollectionRoute(val kind: String, val name: String)
@Serializable data object PlayerRoute
@Serializable data object YouTubePlayerRoute
