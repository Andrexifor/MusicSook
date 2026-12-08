package com.andrexifor.musicsook.data.playlist

import com.andrexifor.musicsook.core.database.dao.PlaylistDao
import com.andrexifor.musicsook.core.database.dao.PlaylistSummary
import com.andrexifor.musicsook.core.database.entity.PlaylistEntity
import com.andrexifor.musicsook.core.database.relation.asDomain
import com.andrexifor.musicsook.core.model.Playlist
import com.andrexifor.musicsook.core.model.PlaylistOrigin
import com.andrexifor.musicsook.core.model.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

interface PlaylistRepository {
    fun observePlaylists(): Flow<List<Playlist>>
    fun observePlaylist(id: String): Flow<Playlist?>
    fun observeTracks(playlistId: String): Flow<List<Track>>
    suspend fun create(name: String): String
    suspend fun rename(id: String, name: String)
    suspend fun delete(id: String)
    /** false si la canción ya estaba en la playlist. */
    suspend fun addTrack(playlistId: String, trackId: String): Boolean
    suspend fun addTracks(playlistId: String, trackIds: List<String>): Int
    suspend fun trackIds(playlistId: String): List<String>
    suspend fun setOrder(playlistId: String, trackIds: List<String>)
    suspend fun removeAt(playlistId: String, position: Int)
    suspend fun move(playlistId: String, from: Int, to: Int)
}

@Singleton
class DefaultPlaylistRepository @Inject constructor(
    private val dao: PlaylistDao,
) : PlaylistRepository {
    override fun observePlaylists() = dao.observeSummaries().map { list -> list.map { it.asDomain() } }
    override fun observePlaylist(id: String) =
        dao.observeSummaries().map { list -> list.firstOrNull { it.id == id }?.asDomain() }
    override fun observeTracks(playlistId: String) =
        dao.observeTracks(playlistId).map { list -> list.map { it.asDomain() } }

    override suspend fun create(name: String): String {
        val id = UUID.randomUUID().toString()
        dao.insertPlaylist(PlaylistEntity(id = id, name = name.trim(), origin = PlaylistOrigin.LOCAL))
        return id
    }

    override suspend fun rename(id: String, name: String) = dao.rename(id, name.trim())
    override suspend fun delete(id: String) = dao.deletePlaylist(id)
    override suspend fun addTrack(playlistId: String, trackId: String) = dao.appendTrack(playlistId, trackId)
    override suspend fun addTracks(playlistId: String, trackIds: List<String>) = dao.appendTracks(playlistId, trackIds)
    override suspend fun trackIds(playlistId: String) = dao.trackIds(playlistId)
    override suspend fun setOrder(playlistId: String, trackIds: List<String>) = dao.replaceOrder(playlistId, trackIds)
    override suspend fun removeAt(playlistId: String, position: Int) = dao.removeAt(playlistId, position)
    override suspend fun move(playlistId: String, from: Int, to: Int) = dao.move(playlistId, from, to)
}

private fun PlaylistSummary.asDomain() = Playlist(
    id = id, name = name, origin = origin,
    trackCount = trackCount, totalDurationMs = totalDurationMs, coverUrl = coverUrl,
)
