package com.andrexifor.musicsook.data.library

import android.net.Uri
import androidx.room.withTransaction
import com.andrexifor.musicsook.core.database.MusicSookDatabase
import com.andrexifor.musicsook.core.database.entity.LocalFileEntity
import com.andrexifor.musicsook.core.database.entity.TrackEntity
import com.andrexifor.musicsook.core.database.relation.TrackWithDetails
import com.andrexifor.musicsook.core.database.relation.asDomain
import com.andrexifor.musicsook.core.datastore.UserPreferencesRepository
import com.andrexifor.musicsook.core.di.IoDispatcher
import com.andrexifor.musicsook.core.media.ArtworkExtractor
import com.andrexifor.musicsook.core.media.AudioClassifier
import com.andrexifor.musicsook.core.media.MediaStoreScanner
import com.andrexifor.musicsook.core.media.SongCandidate
import com.andrexifor.musicsook.core.model.DownloadState
import com.andrexifor.musicsook.core.model.Origin
import com.andrexifor.musicsook.core.model.Track
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

data class ScanState(
    val scanning: Boolean = false,
    /** null hasta que termine el primer escaneo de esta sesión. */
    val lastCount: Int? = null,
)

interface LibraryRepository {
    val scanState: StateFlow<ScanState>
    val permission: String
    fun hasPermission(): Boolean
    fun observeTracks(): Flow<List<Track>>
    suspend fun getTrack(id: String): Track?
    /** Sincroniza la biblioteca con todas las canciones del dispositivo. */
    suspend fun sync()
    suspend fun markPlayed(trackId: String)
}

@Singleton
class DefaultLibraryRepository @Inject constructor(
    private val db: MusicSookDatabase,
    private val scanner: MediaStoreScanner,
    private val artwork: ArtworkExtractor,
    private val preferences: UserPreferencesRepository,
    @IoDispatcher private val io: CoroutineDispatcher,
) : LibraryRepository {

    private val trackDao = db.trackDao()
    private val localFileDao = db.localFileDao()
    private val mutex = Mutex()
    private val _scanState = MutableStateFlow(ScanState())
    override val scanState: StateFlow<ScanState> = _scanState.asStateFlow()
    override val permission: String get() = scanner.permission

    override fun hasPermission() = scanner.hasPermission()

    override fun observeTracks(): Flow<List<Track>> =
        trackDao.observeAll().map { list -> list.map { it.asDomain() } }

    override suspend fun getTrack(id: String): Track? = trackDao.getById(id)?.asDomain()

    override suspend fun markPlayed(trackId: String) = withContext(io) {
        localFileDao.touch(trackId, System.currentTimeMillis())
    }

    override suspend fun sync() {
        if (!scanner.hasPermission()) return
        mutex.withLock {
            withContext(io) {
                _scanState.value = _scanState.value.copy(scanning = true)
                try {
                    val includeMessaging = preferences.preferences.first().includeMessagingAudio
                    val songs = AudioClassifier.buildLibrary(scanner.scan(), includeMessaging)
                    val newTracks = apply(songs)
                    newTracks.forEach { (id, uri) -> artwork.extract(id, uri)?.let { trackDao.setArtwork(id, it) } }
                    cleanOrphanArtwork()
                    _scanState.value = ScanState(scanning = false, lastCount = songs.size)
                } finally {
                    _scanState.value = _scanState.value.copy(scanning = false)
                }
            }
        }
    }

    /** Aplica el resultado del escaneo. Devuelve (id, uri) de las canciones nuevas. */
    private suspend fun apply(songs: List<SongCandidate>): List<Pair<String, String>> = db.withTransaction {
        val existing = trackDao.getByOrigin(Origin.LOCAL)
            .filterNot { it.track.originId?.startsWith("SPOTIFY:") == true }
        val byOriginId = existing.associateBy { it.track.originId }
        val songUris = songs.map { it.audio.uri }.toSet()
        // Pistas cuyo archivo ya no está en ese URI: se reutilizan si el archivo solo se movió.
        val orphans = existing.filter { it.track.originId !in songUris }.toMutableList()
        val created = mutableListOf<Pair<String, String>>()

        for (song in songs) {
            val match = byOriginId[song.audio.uri]
                ?: orphans.firstOrNull { sameSong(it, song) }?.also { orphans.remove(it) }
            val artists = listOfNotNull(song.artist)
            if (match != null) {
                val updated = match.track.copy(
                    title = song.title,
                    artists = artists,
                    album = song.album,
                    durationMs = song.audio.durationMs,
                    originId = song.audio.uri,
                )
                if (updated != match.track) trackDao.update(updated)
                localFileDao.upsert(localFile(match.track.id, song))
            } else {
                val id = UUID.randomUUID().toString()
                trackDao.insert(
                    TrackEntity(
                        id = id,
                        title = song.title,
                        artists = artists,
                        album = song.album,
                        durationMs = song.audio.durationMs,
                        origin = Origin.LOCAL,
                        originId = song.audio.uri,
                    ),
                )
                localFileDao.upsert(localFile(id, song))
                created += id to song.audio.uri
            }
        }
        // Lo que ya no está en el dispositivo (o ahora queda filtrado) sale de la biblioteca.
        orphans.forEach { trackDao.delete(it.track.id) }
        created
    }

    private fun localFile(trackId: String, song: SongCandidate) = LocalFileEntity(
        trackId = trackId,
        path = song.audio.uri,
        sizeBytes = song.audio.sizeBytes,
        bitrateKbps = if (song.audio.durationMs > 0) (song.audio.sizeBytes * 8 / song.audio.durationMs).toInt() else null,
        downloadState = DownloadState.COMPLETED,
    )

    private fun sameSong(existing: TrackWithDetails, song: SongCandidate): Boolean {
        val t = existing.track
        return AudioClassifier.normalize(t.title) == AudioClassifier.normalize(song.title) &&
            AudioClassifier.normalize(t.artists.joinToString()) == AudioClassifier.normalize(song.artist.orEmpty()) &&
            abs((t.durationMs ?: 0) - song.audio.durationMs) <= 2_000
    }

    private suspend fun cleanOrphanArtwork() {
        val used = trackDao.allArtworkUrls().mapNotNull { Uri.parse(it).lastPathSegment }.toSet()
        artwork.dir.listFiles()?.filter { it.name !in used }?.forEach(File::delete)
    }
}
