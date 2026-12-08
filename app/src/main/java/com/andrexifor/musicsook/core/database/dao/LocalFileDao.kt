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

    @Query("SELECT * FROM local_file WHERE trackId = :trackId")
    suspend fun get(trackId: String): LocalFileEntity?

    /** Espacio ocupado por las descargas de la app (no cuenta la música propia del teléfono). */
    @Query(
        "SELECT COALESCE(SUM(lf.sizeBytes), 0) FROM local_file lf INNER JOIN track t ON t.id = lf.trackId " +
            "WHERE (t.origin != 'LOCAL' OR t.originId LIKE 'SPOTIFY:%') AND lf.downloadState = 'COMPLETED'",
    )
    fun observeDownloadedBytes(): kotlinx.coroutines.flow.Flow<Long>

    @Query(
        "SELECT COALESCE(SUM(lf.sizeBytes), 0) FROM local_file lf INNER JOIN track t ON t.id = lf.trackId " +
            "WHERE (t.origin != 'LOCAL' OR t.originId LIKE 'SPOTIFY:%') AND lf.downloadState = 'COMPLETED'",
    )
    suspend fun downloadedBytes(): Long

    @Query("UPDATE local_file SET downloadState = :state, sizeBytes = :size, bitrateKbps = :kbps WHERE trackId = :trackId")
    suspend fun complete(trackId: String, size: Long, kbps: Int?, state: DownloadState = DownloadState.COMPLETED)

    @Query("UPDATE local_file SET path = :path WHERE trackId = :trackId")
    suspend fun setPath(trackId: String, path: String)

    @Query("UPDATE local_file SET lastPlayedAt = :timestamp WHERE trackId = :trackId")
    suspend fun touch(trackId: String, timestamp: Long)
}
