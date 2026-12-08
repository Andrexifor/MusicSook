package com.andrexifor.musicsook.data.podcast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PodcastTest {

    private val feedXml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
          <channel>
            <title>Mi Podcast</title>
            <itunes:author>Ana Pérez</itunes:author>
            <image><url>https://ej.com/canal.jpg</url><title>Mi Podcast</title></image>
            <itunes:image href="https://ej.com/canal-itunes.jpg"/>
            <item>
              <title>Episodio 1: El comienzo</title>
              <guid isPermaLink="false">ep-1</guid>
              <pubDate>Mon, 01 Dec 2026 09:00:00 +0000</pubDate>
              <itunes:duration>01:02:03</itunes:duration>
              <enclosure url="https://cdn.ej.com/ep1.mp3" type="audio/mpeg" length="12345678"/>
              <description><![CDATA[<p>Hola <b>mundo</b></p>]]></description>
            </item>
            <item>
              <title>Episodio 2: Más &amp; mejor</title>
              <guid>ep-2</guid>
              <pubDate>Mon, 08 Dec 2026 09:00:00 GMT</pubDate>
              <itunes:duration>2730</itunes:duration>
              <itunes:image href="https://ej.com/ep2.jpg"/>
              <enclosure url="https://cdn.ej.com/ep2.m4a" type="audio/x-m4a"/>
            </item>
            <item>
              <title>Solo video</title>
              <enclosure url="https://cdn.ej.com/v.mp4" type="video/mp4"/>
            </item>
          </channel>
        </rss>
    """.trimIndent()

    private fun parse() = PodcastFeedParser.parse(feedXml.byteInputStream(), "https://ej.com/feed.xml")

    @Test fun parsesChannelAndAudioEpisodesNewestFirst() {
        val feed = parse()
        assertEquals("Mi Podcast", feed.podcast.title)
        assertEquals("Ana Pérez", feed.podcast.author)
        assertEquals("https://ej.com/canal-itunes.jpg", feed.podcast.artworkUrl)
        assertEquals(listOf("ep-2", "ep-1"), feed.episodes.map { it.guid })

        val ep2 = feed.episodes[0]
        assertEquals("Episodio 2: Más & mejor", ep2.title)
        assertEquals(2_730_000L, ep2.durationMs)
        assertEquals("https://ej.com/ep2.jpg", ep2.artworkUrl)
        assertNull(ep2.sizeBytes)

        val ep1 = feed.episodes[1]
        assertEquals(3_723_000L, ep1.durationMs)
        assertEquals(12_345_678L, ep1.sizeBytes)
        assertEquals("https://ej.com/canal-itunes.jpg", ep1.artworkUrl) // hereda la del canal
        assertNotNull(ep1.publishedAtMs)
    }

    @Test fun durationFormats() {
        assertEquals(3_723_000L, PodcastFeedParser.parseDuration("1:02:03"))
        assertEquals(185_000L, PodcastFeedParser.parseDuration("03:05"))
        assertEquals(90_500L, PodcastFeedParser.parseDuration("90.5"))
        assertNull(PodcastFeedParser.parseDuration(""))
        assertNull(PodcastFeedParser.parseDuration("abc"))
    }

    @Test fun matchesSpotifyEpisodeByTitleDateAndDuration() {
        val feed = parse()
        val ref = SpotifyPodcastRef(
            showName = "Mi Podcast",
            episodeTitle = "Episodio 1 - El comienzo",
            releaseDateMs = feed.episodes[1].publishedAtMs,
            durationMs = 3_720_000,
        )
        assertEquals("ep-1", PodcastMatcher.pickEpisode(ref, feed.episodes)?.guid)
        val unknown = ref.copy(episodeTitle = "Algo totalmente distinto", releaseDateMs = 0, durationMs = 60_000)
        assertNull(PodcastMatcher.pickEpisode(unknown, feed.episodes))
    }

    @Test fun picksShowByName() {
        val shows = listOf(
            Podcast("https://a", "Huberman Lab Recaps", "Minipods", null),
            Podcast("https://b", "Huberman Lab", "Scicomm Media", null),
            Podcast("https://c", "Otro programa", "X", null),
        )
        assertEquals("https://b", PodcastMatcher.pickShow("Huberman Lab", shows)?.feedUrl)
        assertNull(PodcastMatcher.pickShow("Nada que ver aquí", shows))
    }

    @Test fun parsesSpotifyPodcastLinks() {
        assertEquals(
            SpotifyPodcastLink(SpotifyPodcastLink.Type.SHOW, "79CkJF3UJTHFV8Dse3Oy0P"),
            SpotifyPodcastLink.parse("https://open.spotify.com/show/79CkJF3UJTHFV8Dse3Oy0P?si=abc"),
        )
        assertEquals(
            SpotifyPodcastLink(SpotifyPodcastLink.Type.EPISODE, "6lpN0RRf6pThMerLyQMs7Z"),
            SpotifyPodcastLink.parse("https://open.spotify.com/intl-es/episode/6lpN0RRf6pThMerLyQMs7Z"),
        )
        assertEquals(SpotifyPodcastLink.Type.SHOW, SpotifyPodcastLink.parse("spotify:show:79CkJF3UJTHFV8Dse3Oy0P")?.type)
        assertNull(SpotifyPodcastLink.parse("https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC"))
    }

    @Test fun episodeKeyIsStable() {
        val ep = parse().episodes[0]
        assertEquals(ep.key("https://ej.com/feed.xml"), ep.copy(title = "otro título").key("https://ej.com/feed.xml"))
    }
}
