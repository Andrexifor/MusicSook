package com.andrexifor.musicsook.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.andrexifor.musicsook.core.database.entity.TrackEntity
import com.andrexifor.musicsook.core.database.relation.TrackWithDetails
import com.andrexifor.musicsook.core.model.Origin
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Transaction
    @Query("SELECT * FROM track ORDER BY title COLLATE NOCASE")
    fun observeAll(): Flow<List<TrackWithDetails>>

    @Transaction
    @Query(
        "SELECT * FROM track WHERE id IN " +
            "(SELECT trackId FROM local_file WHERE downloadState = 'COMPLETED') " +
            "ORDER BY title COLLATE NOCASE",
    )
    fun observeOffline(): Flow<List<TrackWithDetails>>

    @Transaction
    @Query("SELECT * FROM track WHERE id = :id")
    suspend fun getById(id: String): TrackWithDetails?

    /** Devuelve -1 si ya existía (mismo origin + originId). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(track: TrackEntity): Long

    @Query("SELECT id FROM track WHERE origin = :origin AND originId = :originId")
    suspend fun findId(origin: Origin, originId: String): String?

    @Query("DELETE FROM track WHERE id = :id")
    suspend fun delete(id: String)
}
