package com.andrexifor.musicsook.core.database

import androidx.room.TypeConverter
import com.andrexifor.musicsook.core.model.DownloadState
import com.andrexifor.musicsook.core.model.MatchStatus
import com.andrexifor.musicsook.core.model.Origin
import com.andrexifor.musicsook.core.model.PlaylistOrigin
import kotlinx.serialization.json.Json

class Converters {
    @TypeConverter fun fromStringList(value: List<String>): String = Json.encodeToString(value)
    @TypeConverter fun toStringList(value: String): List<String> = Json.decodeFromString(value)

    @TypeConverter fun fromOrigin(value: Origin): String = value.name
    @TypeConverter fun toOrigin(value: String): Origin = Origin.valueOf(value)

    @TypeConverter fun fromDownloadState(value: DownloadState): String = value.name
    @TypeConverter fun toDownloadState(value: String): DownloadState = DownloadState.valueOf(value)

    @TypeConverter fun fromPlaylistOrigin(value: PlaylistOrigin): String = value.name
    // Valores de versiones anteriores (p. ej. SPOTIFY) se leen como playlist propia.
    @TypeConverter fun toPlaylistOrigin(value: String): PlaylistOrigin =
        PlaylistOrigin.entries.firstOrNull { it.name == value } ?: PlaylistOrigin.LOCAL

    @TypeConverter fun fromMatchStatus(value: MatchStatus): String = value.name
    @TypeConverter fun toMatchStatus(value: String): MatchStatus = MatchStatus.valueOf(value)
}
