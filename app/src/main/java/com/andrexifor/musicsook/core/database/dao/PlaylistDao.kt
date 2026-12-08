package com.andrexifor.musicsook.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.andrexifor.musicsook.core.database.entity.PlaylistEntity
import com.andrexifor.musicsook.core.database.entity.PlaylistTrackEntity
import com.andrexifor.musicsook.core.database.relation.TrackWithDetails
import kotlinx.coroutines.flow.Flow
import com.andrexifor.musicsook.core.model.PlaylistOrigin

@Dao
interface PlaylistDao {
    @Query(
        """
        SELECT p.id, p.name, p.origin,
            COUNT(pt.trackId) AS trackCount,
            COALESCE(SUM(t.durationMs), 0) AS totalDurationMs,
            (SELECT t2.artworkUrl FROM playlist_track pt2 INNER JOIN track t2 ON t2.id = pt2.trackId
             WHERE pt2.playlistId = p.id AND t2.artworkUrl IS NOT NULL ORDER BY pt2.position LIMIT 1) AS coverUrl
        FROM playlist p
        LEFT JOIN playlist_track pt ON pt.playlistId = p.id
        LEFT JOIN track t ON t.id = pt.trackId
        GROUP BY p.id
        ORDER BY p.name COLLATE NOCASE
        """,
    )
    fun observeSummaries(): Flow<List<PlaylistSummary>>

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

    @Query("SELECT * FROM playlist WHERE spotifyId = :spotifyId LIMIT 1")
    suspend fun findBySpotifyId(spotifyId: String): PlaylistEntity?

    @Query("SELECT spotifyId, id FROM playlist WHERE spotifyId IS NOT NULL")
    fun observeSpotifyLinks(): Flow<List<SpotifyLink>>

    @Query("UPDATE playlist SET name = :name, snapshotId = :snapshotId, artworkUrl = :artworkUrl WHERE id = :id")
    suspend fun updateSpotifyMeta(id: String, name: String, snapshotId: String?, artworkUrl: String?)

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

    /** Agrega al final las canciones que aún no estén. Devuelve cuántas se agregaron. */
    @Transaction
    suspend fun appendTracks(playlistId: String, trackIds: List<String>): Int {
        val existing = trackIds(playlistId).toSet()
        val toAdd = trackIds.distinct().filter { it !in existing }
        var pos = nextPosition(playlistId)
        insertEntries(toAdd.map { PlaylistTrackEntity(playlistId, it, pos++) })
        return toAdd.size
    }

    suspend fun appendTrack(playlistId: String, trackId: String): Boolean =
        appendTracks(playlistId, listOf(trackId)) == 1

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

data class PlaylistSummary(
    val id: String,
    val name: String,
    val origin: PlaylistOrigin,
    val trackCount: Int,
    val totalDurationMs: Long,
    val coverUrl: String?,
)

/** Playlist local creada al importar una de Spotify. */
data class SpotifyLink(val spotifyId: String, val id: String)
