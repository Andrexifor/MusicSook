package com.andrexifor.musicsook.core.database.relation

import androidx.room.Embedded
import androidx.room.Relation
import com.andrexifor.musicsook.core.database.entity.LocalFileEntity
import com.andrexifor.musicsook.core.database.entity.TrackEntity
import com.andrexifor.musicsook.core.database.entity.TrackMatchEntity
import com.andrexifor.musicsook.core.model.DownloadState
import com.andrexifor.musicsook.core.model.Track

data class TrackWithDetails(
    @Embedded val track: TrackEntity,
    @Relation(parentColumn = "id", entityColumn = "trackId")
    val localFile: LocalFileEntity?,
    @Relation(parentColumn = "id", entityColumn = "trackId")
    val match: TrackMatchEntity?,
)

fun TrackWithDetails.asDomain(): Track = Track(
    id = track.id,
    title = track.title,
    artists = track.artists,
    album = track.album,
    durationMs = track.durationMs,
    artworkUrl = track.artworkUrl,
    origin = track.origin,
    localUri = localFile?.takeIf { it.downloadState == DownloadState.COMPLETED }?.path,
    localUnavailable = localFile?.downloadState == DownloadState.FAILED,
    youtubeVideoId = match?.youtubeVideoId,
    isSpotifyDownload = track.originId?.startsWith("SPOTIFY:") == true,
)
