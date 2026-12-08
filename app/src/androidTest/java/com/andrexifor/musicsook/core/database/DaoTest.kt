package com.andrexifor.musicsook.core.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrexifor.musicsook.core.database.entity.LocalFileEntity
import com.andrexifor.musicsook.core.database.entity.PlaylistEntity
import com.andrexifor.musicsook.core.database.entity.TrackEntity
import com.andrexifor.musicsook.core.model.DownloadState
import com.andrexifor.musicsook.core.model.Origin
import com.andrexifor.musicsook.core.model.PlaylistOrigin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DaoTest {
    private lateinit var db: MusicSookDatabase

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), MusicSookDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After fun tearDown() = db.close()

    private fun track(id: String, originId: String = "content://$id") =
        TrackEntity(id = id, title = "T$id", artists = listOf("A"), origin = Origin.LOCAL, originId = originId)

    @Test fun reimportSameUriIsIgnored() = runTest {
        assertTrue(db.trackDao().insert(track("1", "content://x")) != -1L)
        assertEquals(-1L, db.trackDao().insert(track("2", "content://x")))
        assertEquals("1", db.trackDao().findId(Origin.LOCAL, "content://x"))
    }

    @Test fun playlistPositionsAppendRemoveMove() = runTest {
        listOf("a", "b", "c", "d").forEach { db.trackDao().insert(track(it)) }
        val dao = db.playlistDao()
        dao.insertPlaylist(PlaylistEntity("p", "Mix", PlaylistOrigin.LOCAL))
        listOf("a", "b", "c", "d").forEach { dao.appendTrack("p", it) }
        assertEquals(listOf("a", "b", "c", "d"), dao.trackIds("p"))

        dao.removeAt("p", 1)
        assertEquals(listOf("a", "c", "d"), dao.trackIds("p"))

        dao.move("p", 2, 0)
        assertEquals(listOf("d", "a", "c"), dao.trackIds("p"))

        // Una canción no se repite en la misma playlist.
        assertEquals(false, dao.appendTrack("p", "a"))
        assertEquals(1, dao.appendTracks("p", listOf("a", "b", "b")))
        assertEquals(listOf("d", "a", "c", "b"), dao.trackIds("p"))
        assertEquals(4, dao.observeTracks("p").first().size)
        val summary = dao.observeSummaries().first().single()
        assertEquals(4, summary.trackCount)
    }

    @Test fun deletingTrackCascades() = runTest {
        db.trackDao().insert(track("a"))
        db.localFileDao().upsert(LocalFileEntity("a", "content://a", 10, null, DownloadState.COMPLETED))
        db.playlistDao().insertPlaylist(PlaylistEntity("p", "Mix", PlaylistOrigin.LOCAL))
        db.playlistDao().appendTrack("p", "a")

        db.trackDao().delete("a")

        assertTrue(db.localFileDao().getAll().isEmpty())
        assertTrue(db.playlistDao().trackIds("p").isEmpty())
        assertNull(db.trackDao().getById("a"))
    }

    @Test fun offlineQueryOnlyReturnsCompleted() = runTest {
        db.trackDao().insert(track("a")); db.trackDao().insert(track("b"))
        db.localFileDao().upsert(LocalFileEntity("a", "content://a", 10, null, DownloadState.COMPLETED))
        db.localFileDao().upsert(LocalFileEntity("b", "content://b", 10, null, DownloadState.FAILED))
        assertEquals(listOf("a"), db.trackDao().observeOffline().first().map { it.track.id })
    }
}
