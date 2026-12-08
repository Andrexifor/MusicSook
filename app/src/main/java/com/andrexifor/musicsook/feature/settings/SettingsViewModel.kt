package com.andrexifor.musicsook.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.andrexifor.musicsook.core.datastore.UserPreferences
import com.andrexifor.musicsook.core.datastore.UserPreferencesRepository
import com.andrexifor.musicsook.core.model.AccentColor
import com.andrexifor.musicsook.core.model.ThemeMode
import com.andrexifor.musicsook.data.catalog.DownloadQuality
import com.andrexifor.musicsook.data.download.DownloadRepository
import com.andrexifor.musicsook.data.library.LibraryRepository
import com.andrexifor.musicsook.data.library.ScanState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferences: UserPreferencesRepository,
    private val library: LibraryRepository,
    downloads: DownloadRepository,
) : ViewModel() {
    val downloadedBytes: StateFlow<Long> = downloads.downloadedBytes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val prefs: StateFlow<UserPreferences> = preferences.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())
    val scanState: StateFlow<ScanState> = library.scanState
    val songCount: StateFlow<Int> = library.observeTracks().map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun setThemeMode(mode: ThemeMode) = launch { preferences.setThemeMode(mode) }
    fun setDynamicColor(enabled: Boolean) = launch { preferences.setDynamicColor(enabled) }
    fun setAccent(accent: AccentColor) = launch { preferences.setAccent(accent) }
    fun setPureBlack(enabled: Boolean) = launch { preferences.setPureBlack(enabled) }
    fun setIncludeMessaging(enabled: Boolean) = launch {
        preferences.setIncludeMessagingAudio(enabled)
        library.sync()
    }
    fun rescan() = launch { library.sync() }
    fun setDownloadQuality(q: DownloadQuality) = launch { preferences.setDownloadQuality(q) }
    fun setDownloadOnlyOnWifi(enabled: Boolean) = launch { preferences.setDownloadOnlyOnWifi(enabled) }
    fun setStorageLimitGb(gb: Int) = launch { preferences.setStorageLimitGb(gb) }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
