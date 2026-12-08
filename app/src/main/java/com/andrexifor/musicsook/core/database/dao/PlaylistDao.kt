package com.andrexifor.musicsook.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.andrexifor.musicsook.core.database.entity.PlaylistEntity
import com.andrexifor.musicsook.core.database.entity.PlaylistTrackEntity
import com.andrexifor.musicsook.core.database.relation.TrackWithDetails
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlist ORDER BY name COLLATE NOCASE")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlist WHERE id = :id")
    fun observePlaylist(id: String): Flow<PlaylistEntity?>

    @Transaction
    @Query(
        "SELECT track.* FROM playlist_track " +
            "INNER JOIN track ON track.id = playlist_track.trackId " +
            "WHERE playlist_track.playlistId = :playlistId ORDER BY playlist_track.position",
    )
    fun observeTracks(playlistId: String): Flow<List<TrackWithDetails>>

    @Insert
    suspend fun insertPlaylist(playlist: PlaylistEntity)

    @Query("UPDATE playlist SET name = :name WHERE id = :id")
    suspend fun rename(id: String, name: String)

    @Query("DELETE FROM playlist WHERE id = :id")
    suspend fun deletePlaylist(id: String)

    @Query("SELECT trackId FROM playlist_track WHERE playlistId = :playlistId ORDER BY position")
    suspend fun trackIds(playlistId: String): List<String>

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_track WHERE playlistId = :playlistId")
    suspend fun nextPosition(playlistId: String): Int

    @Insert
    suspend fun insertEntries(entries: List<PlaylistTrackEntity>)

    @Query("DELETE FROM playlist_track WHERE playlistId = :playlistId")
    suspend fun clearEntries(playlistId: String)

    @Transaction
    suspend fun appendTrack(playlistId: String, trackId: String) {
        insertEntries(listOf(PlaylistTrackEntity(playlistId, trackId, nextPosition(playlistId))))
    }

    /** Reescribe el orden completo; evita choques con la PK (playlistId, position). */
    @Transaction
    suspend fun replaceOrder(playlistId: String, trackIds: List<String>) {
        clearEntries(playlistId)
        insertEntries(trackIds.mapIndexed { i, id -> PlaylistTrackEntity(playlistId, id, i) })
    }

    @Transaction
    suspend fun removeAt(playlistId: String, position: Int) {
        val ids = trackIds(playlistId).toMutableList()
        if (position !in ids.indices) return
        ids.removeAt(position)
        replaceOrder(playlistId, ids)
    }

    @Transaction
    suspend fun move(playlistId: String, from: Int, to: Int) {
        val ids = trackIds(playlistId).toMutableList()
        if (from !in ids.indices || to !in ids.indices) return
        ids.add(to, ids.removeAt(from))
        replaceOrder(playlistId, ids)
    }
}
