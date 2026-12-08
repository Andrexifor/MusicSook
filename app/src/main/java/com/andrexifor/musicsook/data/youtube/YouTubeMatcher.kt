package com.andrexifor.musicsook.data.youtube

import java.text.Normalizer
import kotlin.math.abs

/**
 * Elige, entre los resultados de YouTube, el video que mejor corresponde a una canción (de Spotify):
 * misma duración, título y artista parecidos, y sin versiones que el original no pidió (en vivo, remix, cover…).
 */
object YouTubeMatcher {

    /** Palabras que delatan otra versión. Solo penalizan si el título original no las tiene. */
    private val VERSION_WORDS = listOf(
        "live", "en vivo", "en directo", "concierto", "concert", "cover", "remix", "karaoke", "instrumental",
        "acoustic", "acustico", "8d", "slowed", "sped up", "nightcore", "reverb", "tutorial", "lyrics video", "reaction",
    )

    fun pickBest(title: String, artist: String, durationMs: Long?, candidates: List<YouTubeVideo>): YouTubeVideo? =
        candidates.maxByOrNull { score(title, artist, durationMs, it) }

    internal fun score(title: String, artist: String, durationMs: Long?, video: YouTubeVideo): Double {
        val wantedTitle = normalize(title)
        val wantedArtist = normalize(artist)
        val haystack = normalize("${video.rawTitle} ${video.channel}")
        var score = 0.0

        // Duración: es la señal más fiable. Hasta ±3 s cuenta como idéntica; desde ~30 s de diferencia penaliza.
        if (durationMs != null && video.durationMs != null) {
            val diffSec = abs(durationMs - video.durationMs) / 1000.0
            score += when {
                diffSec <= 3 -> 4.0
                diffSec <= 10 -> 2.5
                diffSec <= 30 -> 0.5
                else -> -3.0 - (diffSec / 60.0).coerceAtMost(5.0)
            }
        }

        // Título y artista: fracción de palabras presentes.
        score += 3.0 * wordCoverage(wantedTitle, haystack)
        score += 2.0 * wordCoverage(wantedArtist, haystack)

        // Canal oficial del artista o "Artista - Topic" (audio oficial de YouTube Music).
        val channel = normalize(video.channel)
        if (wantedArtist.isNotBlank() && channel.contains(wantedArtist)) score += 1.0
        if (channel.endsWith(" topic")) score += 0.5

        // Versiones distintas a la pedida.
        VERSION_WORDS.forEach { word ->
            if (containsWord(haystack, word) && !containsWord(wantedTitle, word)) score -= 2.5
        }
        return score
    }

    private fun wordCoverage(wanted: String, haystack: String): Double {
        val words = wanted.split(' ').filter { it.length > 1 }
        if (words.isEmpty()) return 0.0
        return words.count { containsWord(haystack, it) }.toDouble() / words.size
    }

    private fun containsWord(text: String, word: String): Boolean =
        Regex("(^|\\s)${Regex.escape(word)}(\\s|$)").containsMatchIn(text)

    /** Minúsculas, sin tildes ni signos: "Canción (En Vivo)!" -> "cancion en vivo". */
    internal fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
}
