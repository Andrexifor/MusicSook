package com.andrexifor.musicsook.data.catalog

import com.andrexifor.musicsook.data.catalog.ArchiveSource.Companion.toLengthMs
import com.andrexifor.musicsook.data.download.DownloadRepository
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogParsersTest {
    private val json = Json { ignoreUnknownKeys = true }

    private val archiveItem = """
    {
      "metadata": {"identifier": "album1", "title": "Mi Álbum", "creator": "Banda Libre",
                   "licenseurl": "https://creativecommons.org/licenses/by-sa/4.0/"},
      "files": [
        {"name": "01 Intro.flac", "format": "Flac", "length": "200.5"},
        {"name": "01 Intro.mp3", "format": "VBR MP3", "original": "01 Intro.flac", "length": "200.5", "size": "5000000", "title": "Intro"},
        {"name": "01 Intro_64kb.mp3", "format": "64Kbps MP3", "original": "01 Intro.flac", "length": "200.5", "size": "1600000", "title": "Intro"},
        {"name": "02 Corta.mp3", "format": "VBR MP3", "length": "12.0", "title": "Corta"},
        {"name": "03 Larga Sesión.mp3", "format": "VBR MP3", "length": "3:20", "title": "Larga Sesión", "creator": "Invitado"},
        {"name": "cover.jpg", "format": "JPEG Thumb"}
      ]
    }
    """.trimIndent()

    @Test fun archivePicksOneMp3PerTrackByQuality() {
        val root = json.parseToJsonElement(archiveItem)
        val normal = ArchiveSource.parseItem("album1", root, DownloadQuality.NORMAL)
        val saver = ArchiveSource.parseItem("album1", root, DownloadQuality.SAVER)

        // La pista de 12 s se descarta; quedan Intro y Larga Sesión.
        assertEquals(listOf("Intro", "Larga Sesión"), normal.map { it.title })
        assertEquals("album1/01 Intro.mp3", normal.first().sourceId)
        assertEquals("album1/01 Intro_64kb.mp3", saver.first().sourceId)

        val larga = normal[1]
        assertEquals("Invitado", larga.artist)
        assertEquals(200_000L, larga.durationMs)
        assertEquals("https://archive.org/download/album1/03%20Larga%20Sesi%C3%B3n.mp3", larga.downloadUrl)
        assertEquals("https://archive.org/download/album1/cover.jpg", larga.artworkUrl)
        assertEquals("CC BY-SA", larga.licenseLabel)
        assertEquals("Mi Álbum", larga.album)
    }

    @Test fun archiveWithoutLicenseIsIgnored() {
        val root = json.parseToJsonElement("""{"metadata": {"title": "x"}, "files": [{"name": "a.mp3", "format": "VBR MP3"}]}""")
        assertTrue(ArchiveSource.parseItem("x", root, DownloadQuality.NORMAL).isEmpty())
    }

    @Test fun archiveSearchIds() {
        val root = json.parseToJsonElement("""{"response": {"numFound": 2, "docs": [{"identifier": "a"}, {"identifier": "b"}]}}""")
        assertEquals(listOf("a", "b"), ArchiveSource.parseSearchIds(root))
    }

    @Test fun lengthFormats() {
        assertEquals(215_300L, "215.3".toLengthMs())
        assertEquals(215_000L, "3:35".toLengthMs())
        assertEquals(3_723_000L, "1:02:03".toLengthMs())
        assertNull("abc".toLengthMs())
    }

    @Test fun jamendoOnlyDownloadableTracks() {
        val root = json.parseToJsonElement(
            """
            {"headers": {"status": "success"}, "results": [
              {"id": "1", "name": "Libre", "artist_name": "A", "album_name": "B", "duration": 180,
               "audio": "https://x/stream1", "audiodownload": "https://x/dl1", "audiodownload_allowed": true,
               "album_image": "https://x/img1", "license_ccurl": "http://creativecommons.org/licenses/by-nc/3.0/"},
              {"id": "2", "name": "Sin descarga", "audio": "https://x/stream2", "audiodownload": "https://x/dl2",
               "audiodownload_allowed": false}
            ]}
            """.trimIndent(),
        )
        val tracks = JamendoSource.parse(root)
        assertEquals(1, tracks.size)
        val t = tracks.single()
        assertEquals(180_000L, t.durationMs)
        assertEquals("CC BY-NC", t.licenseLabel)
        assertEquals("JAMENDO:1", t.key)
    }

    @Test fun licenseLabels() {
        assertEquals("CC0", licenseLabel("https://creativecommons.org/publicdomain/zero/1.0/"))
        assertEquals("Dominio público", licenseLabel("http://creativecommons.org/publicdomain/mark/1.0/"))
        assertEquals("CC BY-NC-ND", licenseLabel("https://creativecommons.org/licenses/by-nc-nd/4.0/"))
    }

    @Test fun sizeEstimateUsesKnownSizeOrDuration() {
        val base = CatalogTrack(CatalogSource.ARCHIVE, "a", "t", null, null, null, null, "u", "u", null)
        assertEquals(10L, DownloadRepository.estimateBytes(base.copy(sizeBytes = 10)))
        assertEquals(3_840_000L, DownloadRepository.estimateBytes(base.copy(durationMs = 240_000)))
        assertEquals(4_000_000L, DownloadRepository.estimateBytes(base))
    }
}
