package com.andrexifor.musicsook.data.spotify

import com.andrexifor.musicsook.feature.spotify.importSummary
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyAuthTest {
    @Test fun pkceChallengeMatchesRfc7636Example() {
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            SpotifyAuth.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
        )
    }

    @Test fun base64UrlPadding() {
        assertEquals("Zg", SpotifyAuth.base64Url("f".toByteArray()))
        assertEquals("Zm8", SpotifyAuth.base64Url("fo".toByteArray()))
        assertEquals("Zm9v", SpotifyAuth.base64Url("foo".toByteArray()))
    }

    @Test fun verifierIsValid() {
        val v = SpotifyAuth.newVerifier()
        assertEquals(64, v.length)
        assertTrue(v.all { it.isLetterOrDigit() || it in "-._~" })
    }

    @Test fun authorizeUrlHasPkceParams() {
        val url = SpotifyAuth.authorizeUrl("abc", "CH", "st")
        assertTrue(url.startsWith("https://accounts.spotify.com/authorize?client_id=abc&response_type=code"))
        assertTrue(url.contains("redirect_uri=musicsook%3A%2F%2Fcallback"))
        assertTrue(url.contains("code_challenge_method=S256&code_challenge=CH&state=st"))
        assertTrue(url.contains("scope=playlist-read-private%20playlist-read-collaborative%20user-library-read"))
    }
}

class SpotifyParsersTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test fun playlistsNewAndOldFormat() {
        val page = SpotifyParsers.playlists(json.parseToJsonElement("""
            {"items":[
              {"id":"p1","name":"Mía","owner":{"id":"me","display_name":"Yo"},"images":[{"url":"http://img"}],
               "items":{"total":12},"snapshot_id":"s1","collaborative":false},
              {"id":"p2","name":"Ajena","owner":{"id":"otro"},"images":null,"tracks":{"total":3}},
              {"id":null,"name":"rota"}
            ],"next":"http://next","total":2}
        """))
        assertEquals(2, page.items.size)
        assertEquals("http://next", page.next)
        val (mine, other) = page.items
        assertEquals(12, mine.trackCount)
        assertEquals("http://img", mine.imageUrl)
        assertTrue(mine.readableBy("me"))
        assertEquals(3, other.trackCount)
        assertFalse(other.readableBy("me"))
        assertTrue(SpotifyPlaylist.liked(5).readableBy(null))
    }

    @Test fun tracksSkipEpisodesLocalFilesAndNulls() {
        val page = SpotifyParsers.tracks(json.parseToJsonElement("""
            {"items":[
              {"item":{"type":"track","id":"t1","name":"Song","duration_ms":200000,
                "artists":[{"name":"A"},{"name":"B"}],"album":{"name":"Al","images":[{"url":"u"}]},
                "external_ids":{"isrc":"US123"}}},
              {"track":{"type":"track","id":"t2","name":"Old format","artists":[]}},
              {"item":{"type":"episode","id":"e1","name":"Podcast"}},
              {"item":{"type":"track","id":null,"name":"Local","is_local":true}},
              {"item":null}
            ],"next":null,"total":5}
        """))
        assertEquals(listOf("t1", "t2"), page.items.map { it.id })
        val t = page.items.first()
        assertEquals(listOf("A", "B"), t.artists)
        assertEquals("Al", t.album)
        assertEquals("u", t.artworkUrl)
        assertEquals("US123", t.isrc)
        assertEquals(200000L, t.durationMs)
        assertNull(page.next)
    }

    @Test fun tokenKeepsRefreshOptional() {
        val t = SpotifyParsers.token(json.parseToJsonElement("""{"access_token":"x","expires_in":3600}"""))
        assertEquals("x", t.accessToken)
        assertNull(t.refreshToken)
    }
}

class SpotifyMatcherTest {
    private fun sp(title: String, vararg artists: String, ms: Long? = 200_000) =
        SpotifyTrack("id", title, artists.toList(), null, ms, null, null)

    private val phone = listOf(
        SpotifyMatcher.Candidate("1", "Espina De Rosas", "Inzul & Dave Hurtts", 201_000),
        SpotifyMatcher.Candidate("2", "Dayglow - Can I Call You Tonight?", "", 279_000),
        SpotifyMatcher.Candidate("3", "Eres Todo Para Mi", "6 Voltios", 230_000),
    )

    @Test fun matchesByTitleArtistAndDuration() {
        assertEquals("1", SpotifyMatcher.find(sp("Espina de Rosas", "Inzul", "Dave Hurtts", ms = 199_500), phone)?.id)
    }

    @Test fun matchesArtistInFileName() {
        assertEquals("2", SpotifyMatcher.find(sp("Can I Call You Tonight?", "Dayglow", ms = 280_000), phone)?.id)
    }

    @Test fun ignoresRemasterAndFeatSuffixes() {
        assertEquals("3", SpotifyMatcher.find(sp("Eres Todo Para Mi - Remastered 2011", "6 Voltios", ms = 231_000), phone)?.id)
        assertEquals("3", SpotifyMatcher.find(sp("Eres Todo Para Mi (feat. Alguien)", "6 Voltios", ms = 231_000), phone)?.id)
    }

    @Test fun rejectsDifferentArtistOrDuration() {
        assertNull(SpotifyMatcher.find(sp("Espina de Rosas", "Otro Artista", ms = 201_000), phone))
        assertNull(SpotifyMatcher.find(sp("Eres Todo Para Mi", "6 Voltios", ms = 300_000), phone))
    }

    @Test fun summary() {
        assertEquals("\"Gym\" importada: 10 canciones, 4 en tu teléfono", importSummary(ImportResult("x", "Gym", 10, 4)))
        assertEquals("\"Gym\" importada: 2 canciones, todas en tu teléfono", importSummary(ImportResult("x", "Gym", 2, 2)))
    }
}
