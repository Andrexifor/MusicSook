package com.andrexifor.musicsook.data.spotify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SpotifyExportParserTest {
    private val playlistJson = """
        {"playlists":[
          {"name":"Para el gym","lastModifiedDate":"2026-11-02","items":[
            {"track":{"trackName":"Espina De Rosas","artistName":"Inzul","albumName":"Espina","trackUri":"spotify:track:abc"},
             "episode":null,"localTrack":null,"audiobook":null,"addedDate":"2026-01-01"},
            {"track":null,"episode":{"episodeName":"Podcast"},"localTrack":null},
            {"track":{"trackName":"","artistName":"X"}}
          ],"description":null,"numberOfFollowers":0},
          {"name":"Vacía","items":[]}
        ]}
    """.trimIndent()

    private val libraryJson = """
        {"tracks":[{"artist":"Dayglow","album":"Fuzzybrain","track":"Can I Call You Tonight?","uri":"spotify:track:t2"}],
         "albums":[],"shows":[],"episodes":[],"bannedTracks":[],"artists":[],"bannedArtists":[],"other":[]}
    """.trimIndent()

    @Test fun parsesPlaylistFile() {
        val lists = SpotifyExportParser.parseJson(playlistJson)
        assertEquals(listOf("Para el gym", "Vacía"), lists.map { it.name })
        val t = lists.first().tracks.single()
        assertEquals("abc", t.id)
        assertEquals("Espina De Rosas", t.title)
        assertEquals(listOf("Inzul"), t.artists)
        assertEquals("Espina", t.album)
        assertEquals("export:para el gym", lists.first().key)
    }

    @Test fun parsesLikedSongs() {
        val liked = SpotifyExportParser.parseJson(libraryJson).single()
        assertEquals("Canciones que te gustan", liked.name)
        assertEquals("t2", liked.tracks.single().id)
    }

    @Test fun ignoresUnrelatedJson() {
        assertTrue(SpotifyExportParser.parseJson("""{"ts":"2026","ms_played":1}""").isEmpty())
        assertTrue(SpotifyExportParser.parseJson("not json").isEmpty())
    }

    @Test fun readsZipWithFolders() {
        val bytes = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip ->
                fun put(name: String, text: String) { zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry() }
                put("Spotify Account Data/Playlist1.json", playlistJson)
                put("Spotify Account Data/YourLibrary.json", libraryJson)
                put("Spotify Account Data/StreamingHistory_music_0.json", "[]")
                put("Spotify Account Data/ReadMeFirst_AccountData.pdf", "pdf")
            }
        }.toByteArray()
        val lists = SpotifyExportParser.parseZip(ByteArrayInputStream(bytes))
        assertEquals(setOf("Para el gym", "Vacía", "Canciones que te gustan"), lists.map { it.name }.toSet())
    }

    @Test fun parsesPastedText() {
        val p = SpotifyExportParser.parseText("Mix", """
            1. Dayglow - Can I Call You Tonight?
            • Inzul, Dave Hurtts – Espina De Rosas

            Solo Un Titulo
        """.trimIndent())
        assertEquals(3, p.tracks.size)
        assertEquals("Can I Call You Tonight?", p.tracks[0].title)
        assertEquals(listOf("Dayglow"), p.tracks[0].artists)
        assertEquals(listOf("Inzul", "Dave Hurtts"), p.tracks[1].artists)
        assertEquals(emptyList<String>(), p.tracks[2].artists)
        assertTrue(p.key.startsWith("text:"))
    }

    @Test fun exportedTracksMatchPhoneSongsWithoutDuration() {
        val phone = listOf(SpotifyMatcher.Candidate("1", "Espina De Rosas", "Inzul & Dave Hurtts", 201_000))
        val t = SpotifyExportParser.parseJson(playlistJson).first().tracks.single()
        assertEquals("1", SpotifyMatcher.find(t, phone)?.id)
    }
}
