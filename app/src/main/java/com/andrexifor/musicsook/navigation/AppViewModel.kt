package com.andrexifor.musicsook.navigation

import androidx.lifecycle.ViewModel
import com.andrexifor.musicsook.data.youtube.YouTubePlayerLauncher
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Eventos de navegación globales (abrir el reproductor de YouTube desde cualquier pantalla). */
@HiltViewModel
class AppViewModel @Inject constructor(launcher: YouTubePlayerLauncher) : ViewModel() {
    val youtubeRequests = launcher.openRequests
}
