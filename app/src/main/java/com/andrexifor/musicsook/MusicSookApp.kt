package com.andrexifor.musicsook

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.andrexifor.musicsook.core.di.ApplicationScope
import com.andrexifor.musicsook.core.media.MediaStoreScanner
import com.andrexifor.musicsook.data.library.LibraryRepository
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class MusicSookApp : Application(), Configuration.Provider {
    @Inject lateinit var libraryRepository: LibraryRepository
    @Inject lateinit var scanner: MediaStoreScanner
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope
    @Inject lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            // Al abrir: sincroniza con las canciones del dispositivo...
            libraryRepository.sync()
            // ...y vuelve a hacerlo cuando se agregan o borran audios mientras la app está abierta.
            scanner.changes().debounce(2_000).collect { libraryRepository.sync() }
        }
    }
}
