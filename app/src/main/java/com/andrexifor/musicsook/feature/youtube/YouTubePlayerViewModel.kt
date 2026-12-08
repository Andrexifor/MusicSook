package com.andrexifor.musicsook.feature.youtube

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.andrexifor.musicsook.data.youtube.YouTubeItem
import com.andrexifor.musicsook.data.youtube.YouTubePlayerLauncher
import com.andrexifor.musicsook.data.youtube.YouTubeRepository
import com.andrexifor.musicsook.playback.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class YouTubePlayerViewModel @Inject constructor(
    launcher: YouTubePlayerLauncher,
    private val repository: YouTubeRepository,
    playback: PlaybackController,
) : ViewModel() {
    val queue = launcher.queue
    val saved: StateFlow<Set<String>> = repository.savedVideoIds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        // No se mezclan dos audios: se pausa la música del teléfono.
        playback.pause()
    }

    fun toggleSaved(item: YouTubeItem) {
        viewModelScope.launch {
            if (item.videoId in saved.value) {
                _message.value = if (repository.remove(item.videoId)) "Quitada de tu biblioteca"
                else "Está descargada: si quieres quitarla, bórrala desde la Biblioteca"
            } else {
                repository.save(item)
                _message.value = "Guardada en tu biblioteca (solo con internet)"
            }
        }
    }

    fun messageShown() { _message.value = null }
}
