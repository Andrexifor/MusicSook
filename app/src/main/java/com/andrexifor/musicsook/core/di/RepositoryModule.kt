package com.andrexifor.musicsook.core.di

import com.andrexifor.musicsook.data.library.DefaultLibraryRepository
import com.andrexifor.musicsook.data.library.LibraryRepository
import com.andrexifor.musicsook.data.playlist.DefaultPlaylistRepository
import com.andrexifor.musicsook.data.playlist.PlaylistRepository
import com.andrexifor.musicsook.playback.MediaPlaybackController
import com.andrexifor.musicsook.playback.PlaybackController
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds abstract fun bindLibraryRepository(impl: DefaultLibraryRepository): LibraryRepository
    @Binds abstract fun bindPlaylistRepository(impl: DefaultPlaylistRepository): PlaylistRepository
    @Binds abstract fun bindPlaybackController(impl: MediaPlaybackController): PlaybackController
}
