package com.andrexifor.musicsook.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import com.andrexifor.musicsook.core.model.MatchStatus

/** Video de YouTube asociado a una canción (Fase 4): se reproduce embebido, solo con internet. */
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
