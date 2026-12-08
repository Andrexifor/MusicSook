package com.andrexifor.musicsook.data.youtube

import org.junit.Assert.assertEquals
import org.junit.Test

class YouTubeMatcherTest {

    private fun video(id: String, title: String, channel: String, seconds: Long?) =
        YouTubeVideo(id = id, rawTitle = title, channel = channel, thumbnailUrl = null, durationMs = seconds?.times(1000))

    @Test fun prefersMatchingDurationOverFirstResult() {
        val live = video("live", "Soda Stereo - De Música Ligera (En Vivo)", "Soda Stereo", 400)
        val studio = video("studio", "De Música Ligera", "Soda Stereo - Topic", 213)
        val best = YouTubeMatcher.pickBest("De Música Ligera", "Soda Stereo", 212_000, listOf(live, studio))
        assertEquals("studio", best?.id)
    }

    @Test fun penalizesVersionsWhenDurationUnknown() {
        val remix = video("remix", "Bad Bunny - Tití Me Preguntó (Remix)", "DJ Random", null)
        val official = video("official", "Bad Bunny - Tití Me Preguntó (Video Oficial)", "Bad Bunny", null)
        val best = YouTubeMatcher.pickBest("Tití Me Preguntó", "Bad Bunny", null, listOf(remix, official))
        assertEquals("official", best?.id)
    }

    @Test fun keepsLiveVersionWhenTheOriginalIsLive() {
        val studio = video("studio", "Hotel California", "Eagles", 391)
        val live = video("live", "Eagles - Hotel California (Live 1994)", "Eagles", 430)
        val best = YouTubeMatcher.pickBest("Hotel California - Live 1994", "Eagles", 432_000, listOf(studio, live))
        assertEquals("live", best?.id)
    }

    @Test fun normalizeStripsAccentsAndSymbols() {
        assertEquals("cancion en vivo", YouTubeMatcher.normalize("Canción (En Vivo)!"))
    }
}
