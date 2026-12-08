package com.andrexifor.musicsook.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.andrexifor.musicsook.core.model.Origin

@Entity(
    tableName = "track",
    indices = [Index(value = ["origin", "originId"], unique = true)],
)
data class TrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artists: List<String>,
    val album: String? = null,
    val durationMs: Long? = null,
    val artworkUrl: String? = null,
    val isrc: String? = null,
    val origin: Origin,
    val originId: String? = null,
    val license: String? = null,
)
