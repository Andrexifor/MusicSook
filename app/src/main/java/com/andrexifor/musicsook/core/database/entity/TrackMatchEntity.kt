package com.andrexifor.musicsook.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import com.andrexifor.musicsook.core.model.MatchStatus

/** Match de una canción de Spotify con un video de YouTube (se usa en la Fase 4). */
@Entity(
    tableName = "track_match",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class TrackMatchEntity(
    @PrimaryKey val trackId: String,
    val youtubeVideoId: String?,
    val score: Double,
    val status: MatchStatus,
    val candidatesJson: String? = null,
    val matchedAt: Long,
)
