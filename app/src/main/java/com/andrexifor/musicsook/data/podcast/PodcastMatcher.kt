package com.andrexifor.musicsook.data.podcast

import com.andrexifor.musicsook.data.youtube.YouTubeMatcher
import kotlin.math.abs

/** Empareja lo que dice Spotify (nombre de programa, episodio) con el buscador de podcasts y el feed RSS. */
object PodcastMatcher {

    /** El programa del buscador cuyo nombre coincide con el de Spotify (null si ninguno se parece). */
    fun pickShow(showName: String, candidates: List<Podcast>): Podcast? {
        val wanted = YouTubeMatcher.normalize(showName)
        if (wanted.isBlank()) return null
        return candidates
            .map { it to showScore(wanted, YouTubeMatcher.normalize(it.title)) }
            .filter { it.second >= 0.6 }
            .maxByOrNull { it.second }
            ?.first
    }

    private fun showScore(wanted: String, title: String): Double = when {
        title == wanted -> 1.0
        title.startsWith(wanted) || wanted.startsWith(title) -> 0.85
        else -> coverage(wanted, title)
    }

    /**
     * El episodio del feed que corresponde al de Spotify: título parecido, misma fecha (±3 días)
     * y duración parecida. Null si ninguno alcanza un mínimo razonable.
     */
    fun pickEpisode(ref: SpotifyPodcastRef, episodes: List<PodcastEpisode>): PodcastEpisode? {
        val wanted = YouTubeMatcher.normalize(ref.episodeTitle ?: return null)
        return episodes
            .map { it to episodeScore(wanted, ref, it) }
            .filter { it.second >= 3.0 }
            .maxByOrNull { it.second }
            ?.first
    }

    internal fun episodeScore(wanted: String, ref: SpotifyPodcastRef, ep: PodcastEpisode): Double {
        val title = YouTubeMatcher.normalize(ep.title)
        var score = when {
            title == wanted -> 5.0
            title.contains(wanted) || wanted.contains(title) -> 4.0
            else -> 4.0 * coverage(wanted, title)
        }
        if (ref.releaseDateMs != null && ep.publishedAtMs != null) {
            val days = abs(ref.releaseDateMs - ep.publishedAtMs) / 86_400_000.0
            score += if (days <= 3) 2.0 else -minOf(3.0, days / 30)
        }
        if (ref.durationMs != null && ep.durationMs != null) {
            val diff = abs(ref.durationMs - ep.durationMs)
            score += when {
                diff <= 60_000 -> 2.0
                diff <= ref.durationMs * 0.1 -> 1.0
                else -> -1.0
            }
        }
        return score
    }

    /** Fracción de palabras de [wanted] (de 2+ letras) que aparecen en [text]. */
    private fun coverage(wanted: String, text: String): Double {
        val words = wanted.split(' ').filter { it.length > 1 }
        if (words.isEmpty()) return 0.0
        val have = text.split(' ').toSet()
        return words.count { it in have }.toDouble() / words.size
    }
}
