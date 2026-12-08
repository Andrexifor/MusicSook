package com.andrexifor.musicsook.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.andrexifor.musicsook.core.database.dao.LocalFileDao
import com.andrexifor.musicsook.core.database.dao.PlaylistDao
import com.andrexifor.musicsook.core.database.dao.TrackDao
import com.andrexifor.musicsook.core.database.entity.LocalFileEntity
import com.andrexifor.musicsook.core.database.entity.PlaylistEntity
import com.andrexifor.musicsook.core.database.entity.PlaylistTrackEntity
import com.andrexifor.musicsook.core.database.entity.TrackEntity
import com.andrexifor.musicsook.core.database.entity.TrackMatchEntity

@Database(
    entities = [
        TrackEntity::class,
        LocalFileEntity::class,
        TrackMatchEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class MusicSookDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun localFileDao(): LocalFileDao
    abstract fun playlistDao(): PlaylistDao
}
