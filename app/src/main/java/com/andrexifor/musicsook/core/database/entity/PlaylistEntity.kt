package com.andrexifor.musicsook.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.andrexifor.musicsook.core.model.PlaylistOrigin

@Entity(tableName = "playlist")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val origin: PlaylistOrigin,
    /** Sin uso (integración con Spotify descartada); se mantiene para no migrar la base de datos. */
    val spotifyId: String? = null,
    val snapshotId: String? = null,
    val artworkUrl: String? = null,
)
