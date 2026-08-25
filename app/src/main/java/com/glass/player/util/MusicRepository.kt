package com.glass.player.util

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val uri: Uri,
    val albumArtUri: Uri?,
    val duration: Long,   // millis
    val dateAdded: Long = 0L,
    val isFavorite: Boolean = false,
)

data class Playlist(
    val id: Long,
    val name: String,
    val songIds: List<Long> = emptyList(),
    val coverUri: Uri? = null
)

object MusicRepository {

    // FIX #1: Filter out tracks shorter than 30 seconds at the database level.
    // Very short files (ringtones, notification sounds, jingles) are almost never
    // music and their Palette/Coil work wastes CPU + RAM for nothing.
    private const val MIN_DURATION_MS = 30_000L

    suspend fun loadSongs(context: Context): List<Song> = withContext(Dispatchers.IO) {
        val songs = ArrayList<Song>()

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED,
        )

        // FIX #2: Add DURATION filter directly to the SQL selection so MediaStore
        // never even returns rows we'd discard, reducing cursor size + iteration time.
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND " +
                "${MediaStore.Audio.Media.DURATION} >= $MIN_DURATION_MS"

        val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

        // FIX #3: Use the standard album art URI base
        val albumArtBase = Uri.parse("content://media/external/audio/albumart")

        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            null,
            sortOrder
        )?.use { cursor ->
            val idCol       = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol    = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol   = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol    = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol  = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val dateCol     = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)

            // FIX #4: Pre-size the list to cursor count so ArrayList never needs to
            // grow (and copy) its internal array during iteration.
            songs.ensureCapacity(cursor.count)

            while (cursor.moveToNext()) {
                val id      = cursor.getLong(idCol)
                val albumId = cursor.getLong(albumIdCol)

                val audioUri    = ContentUris.withAppendedId(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id
                )
                // Use the standard MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI for album art
                val albumArtUri = ContentUris.withAppendedId(
                    Uri.parse("content://media/external/audio/albumart"), albumId
                )

                songs += Song(
                    id          = id,
                    title       = cursor.getString(titleCol) ?: "Unknown",
                    artist      = cursor.getString(artistCol) ?: "Unknown Artist",
                    album       = cursor.getString(albumCol) ?: "Unknown Album",
                    uri         = audioUri,
                    albumArtUri = albumArtUri,
                    duration    = cursor.getLong(durationCol),
                    dateAdded   = cursor.getLong(dateCol),
                )
            }
        }

        songs
    }
}
