package com.andrexifor.musicsook.core.model

/** De dónde viene una canción (DESIGN §3.1). */
enum class Origin {
    /** Video de YouTube guardado: solo suena con internet, en el reproductor embebido (ADR-001). */
    YOUTUBE,
    JAMENDO,
    ARCHIVE,
    LOCAL,
    /** Episodio de podcast descargado (de su feed RSS público o, como respaldo, de YouTube). */
    PODCAST,
}

enum class DownloadState { QUEUED, RUNNING, COMPLETED, FAILED }

enum class PlaylistOrigin { LOCAL }

enum class MatchStatus { AUTO, NEEDS_REVIEW, USER_CONFIRMED, NOT_FOUND }
