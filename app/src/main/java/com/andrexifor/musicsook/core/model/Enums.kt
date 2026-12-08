package com.andrexifor.musicsook.core.model

/** De dónde viene una canción (DESIGN §3.1). */
enum class Origin { SPOTIFY, JAMENDO, ARCHIVE, LOCAL }

enum class DownloadState { QUEUED, RUNNING, COMPLETED, FAILED }

enum class PlaylistOrigin { LOCAL, SPOTIFY }

enum class MatchStatus { AUTO, NEEDS_REVIEW, USER_CONFIRMED, NOT_FOUND }
