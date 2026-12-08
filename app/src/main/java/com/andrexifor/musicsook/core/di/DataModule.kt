package com.andrexifor.musicsook.core.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.andrexifor.musicsook.core.database.MusicSookDatabase
import com.andrexifor.musicsook.core.database.dao.LocalFileDao
import com.andrexifor.musicsook.core.database.dao.PlaylistDao
import com.andrexifor.musicsook.core.database.dao.TrackDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): MusicSookDatabase =
        Room.databaseBuilder(context, MusicSookDatabase::class.java, "musicsook.db")
            .addCallback(LegacyCleanup)
            .build()

    /**
     * La integración con Spotify se descartó: se borran sus canciones (solo datos, sin audio) y sus
     * playlists quedan como propias con las canciones del teléfono que se habían enlazado.
     */
    private object LegacyCleanup : RoomDatabase.Callback() {
        override fun onOpen(db: SupportSQLiteDatabase) {
            db.execSQL("DELETE FROM track WHERE origin = 'SPOTIFY'")
            db.execSQL("UPDATE playlist SET origin = 'LOCAL', spotifyId = NULL, snapshotId = NULL WHERE origin = 'SPOTIFY'")
        }
    }

    @Provides fun provideTrackDao(db: MusicSookDatabase): TrackDao = db.trackDao()
    @Provides fun provideLocalFileDao(db: MusicSookDatabase): LocalFileDao = db.localFileDao()
    @Provides fun providePlaylistDao(db: MusicSookDatabase): PlaylistDao = db.playlistDao()

    @Provides
    @Singleton
    fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("settings") }
}
