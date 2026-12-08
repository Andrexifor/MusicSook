package com.andrexifor.musicsook.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.andrexifor.musicsook.core.database.dao.TrackDao
import com.andrexifor.musicsook.core.database.relation.asDomain
import com.andrexifor.musicsook.core.model.Track
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class LibraryViewModel @Inject constructor(trackDao: TrackDao) : ViewModel() {
    // Fase 1: pasará por LibraryRepository.
    val tracks: StateFlow<List<Track>> = trackDao.observeAll()
        .map { list -> list.map { it.asDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}
