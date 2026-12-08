package com.andrexifor.musicsook.core.media

import java.text.Normalizer

/** Audio tal como lo reporta MediaStore (sin acceso a Android, para poder testearlo). */
data class DeviceAudio(
    val mediaId: Long,
    val uri: String,
    val displayName: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val sizeBytes: Long,
    val relativePath: String,
    val isRingtone: Boolean = false,
    val isNotification: Boolean = false,
    val isAlarm: Boolean = false,
    val isRecording: Boolean = false,
    val isPodcast: Boolean = false,
    val isAudiobook: Boolean = false,
)

enum class AudioKind { MUSIC, MESSAGING, SYSTEM_SOUND, RECORDING, TOO_SHORT }

/** Canción ya clasificada, con título/artista limpios. */
data class SongCandidate(
    val audio: DeviceAudio,
    val title: String,
    val artist: String?,
    val album: String?,
)

object AudioClassifier {
    const val MIN_SONG_DURATION_MS = 30_000L

    private val systemFolders = listOf("ringtones", "notifications", "alarms", "ui", "audio/ui", "themes", "thememanager")
    private val recordingHints = listOf(
        "recording", "recordings", "recorder", "grabacion", "grabaciones", "call", "llamadas",
        "voice notes", "voicenotes", "voice memos", "sound_recorder", "miui/sound",
    )
    private val messagingHints = listOf("whatsapp", "telegram", "signal", "messenger", "wechat")

    fun classify(a: DeviceAudio): AudioKind {
        val segments = normalize(a.relativePath).split('/').filter { it.isNotBlank() }
        val path = segments.joinToString("/")
        return when {
            a.isRingtone || a.isNotification || a.isAlarm || segments.any { it in systemFolders } -> AudioKind.SYSTEM_SOUND
            a.isRecording || a.isPodcast || a.isAudiobook || recordingHints.any { hint -> path.contains(hint) } -> AudioKind.RECORDING
            a.durationMs < MIN_SONG_DURATION_MS -> AudioKind.TOO_SHORT
            messagingHints.any { path.contains(it) } -> AudioKind.MESSAGING
            else -> AudioKind.MUSIC
        }
    }

    /**
     * Clasifica, limpia títulos/artistas y elimina duplicados.
     * @param includeMessaging incluir audios recibidos por WhatsApp/Telegram.
     */
    fun buildLibrary(all: List<DeviceAudio>, includeMessaging: Boolean): List<SongCandidate> {
        val accepted = all.filter {
            when (classify(it)) {
                AudioKind.MUSIC -> true
                AudioKind.MESSAGING -> includeMessaging
                else -> false
            }
        }
        return dedupe(resolveArtists(accepted))
    }

    // ---------- Títulos y artistas ----------

    private val noiseWords = listOf(
        "letra", "lyrics", "lyric", "audio", "video", "videoclip", "oficial", "official", "kbps",
        "hd", "hq", "4k", "mp3", "visualizer", "visualiser", "con letra", "ytmp3", ".me", ".com", "download",
        "subtitulado", "sub espanol", "traducida", "traduccion", "en espanol",
    )
    private val trailingNoise = Regex(
        """[\s\-–|]+(con letra|letra|lyrics|lyric video|audio oficial|video oficial|official video|official audio|hd|hq)$""",
        RegexOption.IGNORE_CASE,
    )
    private val bracketGroup = Regex("""[(\[{]([^)\]}]*)[)\]}]""")

    /** Quita "(Letra)", "[Official Video]", "(192 kbps)", "(ytmp3s.me)", guiones colgando, etc. */
    fun cleanTitle(raw: String): String {
        var s = raw.replace('_', ' ')
        // "Canción | letra en español" -> "Canción"
        val pipes = s.split('|')
        if (pipes.size > 1) {
            s = (listOf(pipes.first()) + pipes.drop(1).filterNot { seg -> noiseWords.any { normalize(seg).contains(it) } })
                .joinToString(" | ")
        }
        s = bracketGroup.replace(s) { m ->
            val inner = normalize(m.groupValues[1])
            if (noiseWords.any { inner.contains(it) }) " " else m.value
        }
        // Ruido al final sin paréntesis: "No Llores Mas Con Letra" -> "No Llores Mas"
        s = trailingNoise.replace(s.trim(), "")
        return s.replace(Regex("""\s{2,}"""), " ")
            .trim()
            .trim('-', '–', '.', ',', ' ', '|')
            .trim()
    }

    private fun usableArtist(artist: String?, title: String?): String? {
        val a = artist?.trim().orEmpty()
        if (a.isEmpty() || a == "<unknown>" || a.equals("unknown", true)) return null
        if (title != null && normalize(a) == normalize(title)) return null // MediaStore a veces copia el título
        return a
    }

    private data class Split(val left: String, val right: String, val spaced: Boolean)

    private fun split(title: String): Split? {
        Regex("""\s+[-–]\s+""").find(title)?.let {
            return Split(title.substring(0, it.range.first).trim(), title.substring(it.range.last + 1).trim(), true)
        }
        val i = title.indexOf('-')
        if (i in 1 until title.lastIndex) return Split(title.substring(0, i).trim(), title.substring(i + 1).trim(), false)
        return null
    }

    private fun resolveArtists(items: List<DeviceAudio>): List<SongCandidate> {
        data class Pre(val audio: DeviceAudio, val title: String, val tagArtist: String?, val split: Split?)

        val pre = items.map { a ->
            val rawTitle = a.title?.takeIf { it.isNotBlank() } ?: a.displayName.substringBeforeLast('.')
            val tagArtist = usableArtist(a.artist, rawTitle)
            val title = cleanTitle(rawTitle)
            Pre(a, title, tagArtist, if (tagArtist == null) split(title) else null)
        }

        // Frecuencia de posibles artistas: los de etiquetas valen doble.
        val freq = HashMap<String, Int>()
        val spelling = HashMap<String, MutableList<String>>()
        fun count(name: String, weight: Int) {
            val key = normalize(name)
            if (key.isBlank()) return
            freq[key] = (freq[key] ?: 0) + weight
            spelling.getOrPut(key) { mutableListOf() } += name
        }
        pre.forEach { p ->
            p.tagArtist?.let { count(it, 2) }
            p.split?.let { count(it.left, 1); count(it.right, 1) }
        }
        fun bestSpelling(name: String): String =
            spelling[normalize(name)]
                ?.groupingBy { it }?.eachCount()
                ?.maxWithOrNull(compareBy<Map.Entry<String, Int>> { it.value }.thenBy { e -> e.key.count { it.isUpperCase() } })
                ?.key ?: name

        return pre.map { p ->
            val album = p.audio.album?.takeIf { alb ->
                alb.isNotBlank() && normalize(alb) !in normalize(p.audio.relativePath).split('/')
            }
            if (p.tagArtist != null) {
                // "Artista - Título" con etiqueta de artista: quitar el prefijo repetido.
                val t = p.title.removePrefixIgnoringCase("${p.tagArtist} - ").ifBlank { p.title }
                return@map SongCandidate(p.audio, t, p.tagArtist, album)
            }
            val s = p.split ?: return@map SongCandidate(p.audio, p.title, null, album)
            val fl = freq[normalize(s.left)] ?: 0
            val fr = freq[normalize(s.right)] ?: 0
            when {
                // Sin espacios ("6 voltios-sonreir") solo se separa si un lado es un artista conocido.
                !s.spaced && maxOf(fl, fr) < 2 -> SongCandidate(p.audio, p.title, null, album)
                fr > fl -> SongCandidate(p.audio, cleanTitle(s.left), bestSpelling(s.right), album)
                else -> SongCandidate(p.audio, cleanTitle(s.right), bestSpelling(s.left), album)
            }
        }
    }

    // ---------- Duplicados ----------

    /** Clave para comparar textos: minúsculas, sin acentos ni signos. */
    fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("""\p{M}+"""), "")
            .replace(Regex("""[^a-z0-9/.]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun isDuplicate(a: SongCandidate, b: SongCandidate): Boolean {
        // Mismo archivo copiado: tamaño y duración idénticos.
        if (a.audio.sizeBytes == b.audio.sizeBytes && a.audio.durationMs == b.audio.durationMs) return true
        // Misma canción con distinto archivo: mismo título/artista y duración ±2 s.
        val sameTitle = normalize(a.title) == normalize(b.title)
        val sameArtist = normalize(a.artist.orEmpty()) == normalize(b.artist.orEmpty())
        return sameTitle && sameArtist && kotlin.math.abs(a.audio.durationMs - b.audio.durationMs) <= 2_000
    }

    /** Se queda con la mejor copia: fuera de apps de mensajería y con mayor bitrate. */
    fun dedupe(songs: List<SongCandidate>): List<SongCandidate> {
        val ranked = songs.sortedWith(
            compareBy<SongCandidate> { classify(it.audio) == AudioKind.MESSAGING }
                .thenByDescending { if (it.audio.durationMs > 0) it.audio.sizeBytes.toDouble() / it.audio.durationMs else 0.0 }
                .thenBy { it.audio.mediaId },
        )
        val kept = mutableListOf<SongCandidate>()
        for (s in ranked) if (kept.none { isDuplicate(it, s) }) kept += s
        return kept
    }
}

private fun String.removePrefixIgnoringCase(prefix: String): String =
    if (startsWith(prefix, ignoreCase = true)) substring(prefix.length).trim() else this
