package com.andrexifor.musicsook.data.youtube

import com.andrexifor.musicsook.feature.youtube.playerHtml
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeParsersTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test fun parsesSearchSkippingLiveAndChannels() {
        val videos = YouTubeParsers.search(json.parseToJsonElement("""
            {"items":[
              {"id":{"kind":"youtube#video","videoId":"abc123def45"},
               "snippet":{"title":"Dayglow - Can I Call You Tonight? (Official Video)","channelTitle":"Dayglow",
                 "liveBroadcastContent":"none","thumbnails":{"default":{"url":"d"},"high":{"url":"h"}}}},
              {"id":{"kind":"youtube#video","videoId":"live0000000"},
               "snippet":{"title":"Radio 24/7","channelTitle":"X","liveBroadcastContent":"live"}},
              {"id":{"kind":"youtube#channel","channelId":"UC1"},"snippet":{"title":"Canal"}},
              {"id":{"videoId":"tom000000aa"},"snippet":{"title":"Rock &amp; Roll &#39;Live&#39;","channelTitle":"Band - Topic"}}
            ]}
        """))
        assertEquals(listOf("abc123def45", "tom000000aa"), videos.map { it.id })
        val v = videos.first()
        assertEquals("h", v.thumbnailUrl)
        assertEquals("Can I Call You Tonight?", v.title)
        assertEquals("Dayglow", v.artist)
        assertEquals("Rock & Roll 'Live'", videos[1].title)
        assertEquals("Band", videos[1].artist)
    }

    @Test fun durationsDropNonEmbeddable() {
        val d = YouTubeParsers.durations(json.parseToJsonElement("""
            {"items":[
              {"id":"a","contentDetails":{"duration":"PT3M25S"},"status":{"embeddable":true}},
              {"id":"b","contentDetails":{"duration":"PT1H2M"},"status":{"embeddable":false}},
              {"id":"c","contentDetails":{"duration":"P0D"}}
            ]}
        """))
        assertEquals(205_000L, d["a"])
        assertFalse("b" in d)
        assertTrue("c" in d)
        assertNull(d["c"])
    }

    @Test fun isoDurations() {
        assertEquals(3_723_000L, YouTubeParsers.isoDurationMs("PT1H2M3S"))
        assertEquals(45_000L, YouTubeParsers.isoDurationMs("PT45S"))
        assertEquals(86_400_000L + 60_000L, YouTubeParsers.isoDurationMs("P1DT1M"))
        assertNull(YouTubeParsers.isoDurationMs("garbage"))
    }

    @Test fun errorReasonFromApi() {
        val e = json.parseToJsonElement("""{"error":{"code":403,"message":"q","errors":[{"reason":"quotaExceeded"}]}}""")
        assertEquals("quotaExceeded", YouTubeParsers.errorReason(e))
        assertNull(YouTubeParsers.errorReason(json.parseToJsonElement("{}")))
    }

    @Test fun titleWithoutArtistUsesChannel() {
        assertEquals("Lejos" to "Mi Banda", YouTubeParsers.splitTitle("Lejos (Video Oficial)", "Mi BandaVEVO"))
    }

    @Test fun playerHtmlOnlyAcceptsValidIds() {
        val html = playerHtml(listOf("abc123def45", "x');alert(1);//", "tom000000aa"), 1)
        assertTrue(html.contains("loadPlaylist(['abc123def45','tom000000aa'],1)"))
        assertFalse(html.contains("alert"))
    }

    @Test fun innertubeStreamUrlsOrderAdaptiveAudioBeforeProgressive() {
        val payload = json.parseToJsonElement("""
            {
              "streamingData": {
                "formats": [
                  {"itag": 18, "mimeType": "video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"", "url": "https://prog/18"}
                ],
                "adaptiveFormats": [
                  {"itag": 137, "mimeType": "video/mp4; codecs=\"avc1.640028\"", "url": "https://video/137"},
                  {"itag": 251, "mimeType": "audio/webm; codecs=\"opus\"", "url": "https://audio/251"},
                  {"itag": 140, "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "url": "https://audio/140"}
                ]
              }
            }
        """)
        assertEquals(
            listOf("https://audio/140", "https://audio/251", "https://prog/18"),
            YouTubeParsers.parseInnertubePlayerStreamUrls(payload),
        )
        assertEquals("https://audio/140", YouTubeParsers.parseInnertubePlayerAudioUrl(payload))
    }

    @Test fun extractsPlaylistIdFromLinks() {
        val id = "PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI"
        assertEquals(id, YouTubeParsers.extractYouTubePlaylistId("https://www.youtube.com/playlist?list=$id"))
        assertEquals(id, YouTubeParsers.extractYouTubePlaylistId("https://youtube.com/watch?v=dQw4w9WgXcQ&list=$id&index=3"))
        assertEquals(id, YouTubeParsers.extractYouTubePlaylistId("https://music.youtube.com/playlist?list=$id&si=abc"))
        assertEquals(id, YouTubeParsers.extractYouTubePlaylistId("https://youtu.be/dQw4w9WgXcQ?list=$id"))
        assertEquals(id, YouTubeParsers.extractYouTubePlaylistId(id))
    }

    @Test fun plainVideoLinksAndTextAreNotPlaylists() {
        assertNull(YouTubeParsers.extractYouTubePlaylistId("https://youtu.be/dQw4w9WgXcQ"))
        assertNull(YouTubeParsers.extractYouTubePlaylistId("soda stereo playlist"))
        assertNull(YouTubeParsers.extractYouTubePlaylistId("Playlist de rock"))
    }
}
