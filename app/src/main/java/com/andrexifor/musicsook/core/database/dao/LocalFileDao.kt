package com.andrexifor.musicsook.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.andrexifor.musicsook.core.database.entity.LocalFileEntity
import com.andrexifor.musicsook.core.model.DownloadState

@Dao
interface LocalFileDao {
    @Upsert
    suspend fun upsert(file: LocalFileEntity)

    @Query("SELECT * FROM local_file")
    suspend fun getAll(): List<LocalFileEntity>

    @Query("UPDATE local_file SET downloadState = :state WHERE trackId = :trackId")
    suspend fun setState(trackId: String, state: DownloadState)

    @Query("UPDATE local_file SET lastPlayedAt = :timestamp WHERE trackId = :trackId")
    suspend fun touch(trackId: String, timestamp: Long)
}
