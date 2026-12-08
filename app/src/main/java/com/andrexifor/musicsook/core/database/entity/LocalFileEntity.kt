package com.andrexifor.musicsook.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import com.andrexifor.musicsook.core.model.DownloadState

/** Si existe con estado COMPLETED, la canción está disponible offline. */
@Entity(
    tableName = "local_file",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class LocalFileEntity(
    @PrimaryKey val trackId: String,
    /** Ruta en filesDir o URI content:// (archivos importados). */
    val path: String,
    val sizeBytes: Long,
    val bitrateKbps: Int? = null,
    val downloadState: DownloadState,
    val lastPlayedAt: Long? = null,
)
