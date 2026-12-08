package com.andrexifor.musicsook.core.media

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Lee todos los audios que Android tiene indexados, estén en la carpeta que estén. */
@Singleton
class MediaStoreScanner @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    val permission: String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private val collection =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

    fun scan(): List<DeviceAudio> {
        if (!hasPermission()) return emptyList()
        val cols = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.IS_RINGTONE)
            add(MediaStore.Audio.Media.IS_NOTIFICATION)
            add(MediaStore.Audio.Media.IS_ALARM)
            add(MediaStore.Audio.Media.IS_PODCAST)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
                add(MediaStore.Audio.Media.IS_AUDIOBOOK)
            } else {
                @Suppress("DEPRECATION") add(MediaStore.Audio.Media.DATA)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(MediaStore.Audio.Media.IS_RECORDING)
        }.toTypedArray()

        val out = mutableListOf<DeviceAudio>()
        context.contentResolver.query(collection, cols, null, null, null)?.use { c ->
            fun idx(name: String) = c.getColumnIndex(name)
            fun str(i: Int) = if (i >= 0 && !c.isNull(i)) c.getString(i) else null
            fun long(i: Int) = if (i >= 0 && !c.isNull(i)) c.getLong(i) else 0L
            fun flag(i: Int) = i >= 0 && !c.isNull(i) && c.getInt(i) != 0
            val iId = idx(MediaStore.Audio.Media._ID)
            val iName = idx(MediaStore.Audio.Media.DISPLAY_NAME)
            val iTitle = idx(MediaStore.Audio.Media.TITLE)
            val iArtist = idx(MediaStore.Audio.Media.ARTIST)
            val iAlbum = idx(MediaStore.Audio.Media.ALBUM)
            val iDur = idx(MediaStore.Audio.Media.DURATION)
            val iSize = idx(MediaStore.Audio.Media.SIZE)
            val iRing = idx(MediaStore.Audio.Media.IS_RINGTONE)
            val iNotif = idx(MediaStore.Audio.Media.IS_NOTIFICATION)
            val iAlarm = idx(MediaStore.Audio.Media.IS_ALARM)
            val iPod = idx(MediaStore.Audio.Media.IS_PODCAST)
            val iBook = idx("is_audiobook")
            val iRec = idx("is_recording")
            val iRel = idx("relative_path")
            val iData = idx("_data")
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val path = str(iRel) ?: str(iData)?.let { data ->
                    // API < 29: derivar la carpeta relativa desde la ruta absoluta.
                    data.substringAfter("/emulated/0/", data).substringBeforeLast('/', "") + "/"
                }.orEmpty()
                out += DeviceAudio(
                    mediaId = id,
                    uri = ContentUris.withAppendedId(collection, id).toString(),
                    displayName = str(iName).orEmpty(),
                    title = str(iTitle),
                    artist = str(iArtist),
                    album = str(iAlbum),
                    durationMs = long(iDur),
                    sizeBytes = long(iSize),
                    relativePath = path,
                    isRingtone = flag(iRing),
                    isNotification = flag(iNotif),
                    isAlarm = flag(iAlarm),
                    isRecording = flag(iRec),
                    isPodcast = flag(iPod),
                    isAudiobook = flag(iBook),
                )
            }
        }
        return out
    }

    /** Emite cada vez que cambia el índice de audio (se copian o borran canciones). */
    fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        context.contentResolver.registerContentObserver(collection, true, observer)
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }
}
