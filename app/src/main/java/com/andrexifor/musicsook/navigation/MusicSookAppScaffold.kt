package com.andrexifor.musicsook.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.andrexifor.musicsook.feature.download.DownloadScreen
import com.andrexifor.musicsook.feature.library.CollectionScreen
import com.andrexifor.musicsook.feature.library.LibraryScreen
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import com.andrexifor.musicsook.feature.player.MiniPlayer
import com.andrexifor.musicsook.feature.player.PlayerScreen
import com.andrexifor.musicsook.feature.player.PlayerViewModel
import com.andrexifor.musicsook.feature.playlists.AddSongsScreen
import com.andrexifor.musicsook.feature.playlists.PlaylistDetailScreen
import com.andrexifor.musicsook.feature.playlists.PlaylistsScreen
import com.andrexifor.musicsook.feature.settings.SettingsScreen
import com.andrexifor.musicsook.feature.spotify.SpotifyScreen

@Composable
fun MusicSookAppScaffold(openSpotifyRequest: Int = 0, playerViewModel: PlayerViewModel = hiltViewModel()) {
    val navController = rememberNavController()
    androidx.compose.runtime.LaunchedEffect(openSpotifyRequest) {
        if (openSpotifyRequest > 0) navController.navigate(SpotifyRoute) { launchSingleTop = true }
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val playerState by playerViewModel.state.collectAsStateWithLifecycle()
    val onPlayerScreen = currentDestination?.hasRoute(PlayerRoute::class) == true
    val fullScreen = onPlayerScreen || currentDestination?.hasRoute(AddSongsRoute::class) == true

    Scaffold(
        bottomBar = {
            if (!fullScreen) {
                Column {
                    if (playerState.currentTrackId != null) {
                        MiniPlayer(
                            state = playerState,
                            onOpen = { navController.navigate(PlayerRoute) { launchSingleTop = true } },
                            onPlayPause = playerViewModel::togglePlayPause,
                            onNext = playerViewModel::next,
                        )
                    }
                    NavigationBar {
                        TopLevelDestination.entries.filter { it.visible }.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any { it.hasRoute(dest.routeClass) } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(dest.icon, contentDescription = null) },
                                label = { Text(stringResource(dest.label)) },
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = LibraryRoute,
            modifier = Modifier.padding(padding),
        ) {
            composable<LibraryRoute> {
                LibraryScreen(
                    onOpenPlaylist = { navController.navigate(PlaylistDetailRoute(it)) },
                    onOpenGroup = { kind, name -> navController.navigate(CollectionRoute(kind.name, name)) },
                )
            }
            composable<CollectionRoute> {
                CollectionScreen(
                    onBack = navController::popBackStack,
                    onOpenPlaylist = { navController.navigate(PlaylistDetailRoute(it)) },
                )
            }
            composable<PlaylistsRoute> {
                PlaylistsScreen(
                    onOpen = { navController.navigate(PlaylistDetailRoute(it)) },
                    onOpenSpotify = { navController.navigate(SpotifyRoute) },
                )
            }
            composable<PlaylistDetailRoute> {
                PlaylistDetailScreen(
                    onBack = navController::popBackStack,
                    onAddSongs = { navController.navigate(AddSongsRoute(it)) },
                )
            }
            composable<AddSongsRoute> {
                AddSongsScreen(
                    onClose = navController::popBackStack,
                    onAdded = { navController.popBackStack() },
                )
            }
            composable<DownloadRoute> { DownloadScreen() }
            composable<SpotifyRoute> {
                SpotifyScreen(
                    onBack = navController::popBackStack,
                    onOpenPlaylist = { navController.navigate(PlaylistDetailRoute(it)) },
                )
            }
            composable<SettingsRoute> { SettingsScreen(onOpenSpotify = { navController.navigate(SpotifyRoute) }) }
            composable<PlayerRoute>(
                enterTransition = { slideInVertically(tween(300)) { it } },
                exitTransition = { slideOutVertically(tween(250)) { it } },
                popExitTransition = { slideOutVertically(tween(250)) { it } },
            ) { PlayerScreen(onClose = navController::popBackStack) }
        }
    }
}
