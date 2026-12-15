package com.example.player

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.example.data.local.LocalPlaylistEntity
import com.example.data.local.MovieDatabase
import com.example.data.local.PlaylistTrackCrossRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

data class LocalAudioTrack(
    val id: Long,
    val uri: String,
    val path: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val albumArtUri: String,
    val durationMs: Long,
    val folderName: String,
    val sizeBytes: Long,
    val dateAddedSec: Long
)

data class LocalVideoItem(
    val id: Long,
    val uri: String,
    val path: String,
    val title: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val folderName: String,
    val dateAddedSec: Long,
    val isShortVideo: Boolean
)

class DeviceMediaRepository(private val context: Context) {

    private val dao by lazy { MovieDatabase.getDatabase(context).movieDao() }

    suspend fun scanAudioTracks(): List<LocalAudioTrack> = withContext(Dispatchers.IO) {
        val tracks = mutableListOf<LocalAudioTrack>()
        val seenUris = mutableSetOf<String>()

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED
        )

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} > 5000"
        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        id
                    ).toString()
                    val path = if (dataCol >= 0) cursor.getString(dataCol).orEmpty() else ""
                    val albumId = cursor.getLong(albumIdCol)
                    val artUri = ContentUris.withAppendedId(
                        Uri.parse("content://media/external/audio/albumart"),
                        albumId
                    ).toString()
                    val folder = File(path).parentFile?.name?.ifBlank { "Music" } ?: "Music"
                    val rawTitle = cursor.getString(titleCol).orEmpty().ifBlank {
                        File(path).nameWithoutExtension.ifBlank { "Track $id" }
                    }
                    val artist = cursor.getString(artistCol).orEmpty().let {
                        if (it.equals("<unknown>", true) || it.isBlank()) "Unknown Artist" else it
                    }
                    val album = cursor.getString(albumCol).orEmpty().ifBlank { "Single" }
                    val dur = cursor.getLong(durCol).coerceAtLeast(0L)
                    if (seenUris.add(contentUri)) {
                        tracks.add(
                            LocalAudioTrack(
                                id = id,
                                uri = contentUri,
                                path = path,
                                title = rawTitle,
                                artist = artist,
                                album = album,
                                albumId = albumId,
                                albumArtUri = artUri,
                                durationMs = dur,
                                folderName = folder,
                                sizeBytes = cursor.getLong(sizeCol),
                                dateAddedSec = cursor.getLong(dateCol)
                            )
                        )
                    }
                }
            }
        }

        // Also scan Downloads/DMXplay/Music, Music, Download, and WhatsApp Audio folders
        val publicAudioDirs = listOfNotNull(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            File(Environment.getExternalStorageDirectory(), "WhatsApp/Media/WhatsApp Audio"),
            File(Environment.getExternalStorageDirectory(), "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio")
        )
        val extraDirs = (com.example.tools.DownloadStorageHelper.candidateAudioDirectories(context) + publicAudioDirs)
            .distinctBy { it.absolutePath }
        val audioExts = setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus")
        extraDirs.filter { it.exists() && it.isDirectory }.forEach { dir ->
            dir.walkTopDown().maxDepth(3).filter { it.isFile && it.extension.lowercase() in audioExts }.forEach { f ->
                val uriStr = Uri.fromFile(f).toString()
                if (tracks.none { it.path == f.absolutePath } && seenUris.add(uriStr)) {
                    tracks.add(
                        LocalAudioTrack(
                            id = f.absolutePath.hashCode().toLong(),
                            uri = uriStr,
                            path = f.absolutePath,
                            title = f.nameWithoutExtension.replace("_", " "),
                            artist = f.parentFile?.name?.takeIf { it.isNotBlank() } ?: "Device Audio",
                            album = f.parentFile?.name ?: "Device Audio",
                            albumId = 0L,
                            albumArtUri = "",
                            durationMs = 0L,
                            folderName = f.parentFile?.name ?: "Music",
                            sizeBytes = f.length(),
                            dateAddedSec = f.lastModified() / 1000L
                        )
                    )
                }
            }
        }

        // Also query MediaStore.Downloads on Android 10+ for audio in Downloads
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            runCatching {
                val dlProj = arrayOf(
                    MediaStore.Downloads._ID,
                    MediaStore.Downloads.DISPLAY_NAME,
                    MediaStore.Downloads.RELATIVE_PATH,
                    MediaStore.Downloads.SIZE,
                    MediaStore.Downloads.DATE_ADDED,
                    MediaStore.Downloads.MIME_TYPE
                )
                context.contentResolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    dlProj,
                    null,
                    null,
                    "${MediaStore.Downloads.DATE_ADDED} DESC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                    val relCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.RELATIVE_PATH)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)
                    val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DATE_ADDED)
                    val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.MIME_TYPE)
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(nameCol).orEmpty()
                        val ext = name.substringAfterLast('.', "").lowercase()
                        val mime = cursor.getString(mimeCol).orEmpty()
                        if (ext in audioExts || mime.startsWith("audio/")) {
                            val id = cursor.getLong(idCol)
                            val uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id).toString()
                            val rel = cursor.getString(relCol).orEmpty().trimEnd('/')
                            val folder = rel.substringAfterLast('/').ifBlank { "Downloads" }
                            if (tracks.none { it.title.equals(name.substringBeforeLast('.'), true) } && seenUris.add(uri)) {
                                tracks.add(
                                    LocalAudioTrack(
                                        id = id,
                                        uri = uri,
                                        path = "",
                                        title = name.substringBeforeLast('.').replace("_", " "),
                                        artist = folder,
                                        album = folder,
                                        albumId = 0L,
                                        albumArtUri = "",
                                        durationMs = 0L,
                                        folderName = folder,
                                        sizeBytes = cursor.getLong(sizeCol),
                                        dateAddedSec = cursor.getLong(dateCol)
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        tracks
    }

    suspend fun scanVideos(): List<LocalVideoItem> = withContext(Dispatchers.IO) {
        val videos = mutableListOf<LocalVideoItem>()
        val seenPaths = mutableSetOf<String>()
        val seenUris = mutableSetOf<String>()

        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_ADDED
        )

        runCatching {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.TITLE)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val wCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
                val hCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
                val dataCol = cursor.getColumnIndex(MediaStore.Video.Media.DATA)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val path = if (dataCol >= 0) cursor.getString(dataCol).orEmpty() else ""
                    if (path.isNotBlank()) seenPaths.add(path)
                    val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id).toString()
                    seenUris.add(uri)
                    val dur = cursor.getLong(durCol).coerceAtLeast(0L)
                    val w = cursor.getInt(wCol)
                    val h = cursor.getInt(hCol)
                    val title = cursor.getString(titleCol).orEmpty()
                        .ifBlank { cursor.getString(nameCol).orEmpty() }
                        .ifBlank { "Video $id" }
                    val folder = File(path).parentFile?.name?.ifBlank { "Videos" } ?: "Videos"
                    videos.add(
                        LocalVideoItem(
                            id = id,
                            uri = uri,
                            path = path,
                            title = title,
                            durationMs = dur,
                            width = w,
                            height = h,
                            sizeBytes = cursor.getLong(sizeCol),
                            folderName = folder,
                            dateAddedSec = cursor.getLong(dateCol),
                            isShortVideo = dur in 1L..90_000L && (h >= w || folder.contains("status", true) || folder.contains("short", true))
                        )
                    )
                }
            }
        }

        // Also include Downloads/DMXplay (+ Series folders), public Movies, DCIM, Downloads, and WhatsApp Video
        val publicVideoDirs = listOfNotNull(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            File(Environment.getExternalStorageDirectory(), "WhatsApp/Media/WhatsApp Video"),
            File(Environment.getExternalStorageDirectory(), "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video")
        )
        val downloadDirs = (com.example.tools.DownloadStorageHelper.candidateVideoDirectories(context) + publicVideoDirs)
            .distinctBy { it.absolutePath }
        val vidExts = setOf("mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v", "ts")
        downloadDirs.filter { it.exists() && it.isDirectory }.forEach { dir ->
            dir.walkTopDown().maxDepth(4).filter { it.isFile && it.extension.lowercase() in vidExts }.forEach { f ->
                if (seenPaths.add(f.absolutePath)) {
                    val fUri = Uri.fromFile(f).toString()
                    seenUris.add(fUri)
                    videos.add(
                        LocalVideoItem(
                            id = f.absolutePath.hashCode().toLong(),
                            uri = fUri,
                            path = f.absolutePath,
                            title = f.nameWithoutExtension.replace("_", " "),
                            durationMs = 0L,
                            width = 0,
                            height = 0,
                            sizeBytes = f.length(),
                            folderName = f.parentFile?.name ?: "Videos",
                            dateAddedSec = f.lastModified() / 1000L,
                            isShortVideo = f.parentFile?.name?.contains("Status", true) == true
                        )
                    )
                }
            }
        }

        // MediaStore.Downloads fallback for Downloads videos (DMXplay and external downloads)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            runCatching {
                val dlProj = arrayOf(
                    MediaStore.Downloads._ID,
                    MediaStore.Downloads.DISPLAY_NAME,
                    MediaStore.Downloads.RELATIVE_PATH,
                    MediaStore.Downloads.SIZE,
                    MediaStore.Downloads.DATE_ADDED,
                    MediaStore.Downloads.MIME_TYPE
                )
                context.contentResolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    dlProj,
                    null,
                    null,
                    "${MediaStore.Downloads.DATE_ADDED} DESC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                    val relCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.RELATIVE_PATH)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)
                    val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DATE_ADDED)
                    val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.MIME_TYPE)
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(nameCol).orEmpty()
                        val ext = name.substringAfterLast('.', "").lowercase()
                        val mime = cursor.getString(mimeCol).orEmpty()
                        if (ext in vidExts || mime.startsWith("video/")) {
                            val id = cursor.getLong(idCol)
                            val uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id).toString()
                            val cleanTitle = name.substringBeforeLast('.').replace("_", " ")
                            val rel = cursor.getString(relCol).orEmpty().trimEnd('/')
                            val folder = rel.substringAfterLast('/').ifBlank { "Downloads" }
                            if (videos.none { it.title.equals(cleanTitle, true) } && seenUris.add(uri)) {
                                videos.add(
                                    LocalVideoItem(
                                        id = id,
                                        uri = uri,
                                        path = "",
                                        title = cleanTitle,
                                        durationMs = 0L,
                                        width = 0,
                                        height = 0,
                                        sizeBytes = cursor.getLong(sizeCol),
                                        folderName = folder,
                                        dateAddedSec = cursor.getLong(dateCol),
                                        isShortVideo = false
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        videos
    }

    fun observePlaylists(): Flow<List<LocalPlaylistEntity>> = dao.getAllPlaylists()

    fun observePlaylistTracks(playlistId: String): Flow<List<PlaylistTrackCrossRef>> =
        dao.getPlaylistTracks(playlistId)

    suspend fun createPlaylist(name: String): String = withContext(Dispatchers.IO) {
        val id = java.util.UUID.randomUUID().toString()
        dao.upsertPlaylist(LocalPlaylistEntity(id = id, name = name.trim()))
        id
    }

    suspend fun deletePlaylist(playlistId: String) = withContext(Dispatchers.IO) {
        dao.clearPlaylistTracks(playlistId)
        dao.deletePlaylist(playlistId)
    }

    suspend fun addTrackToPlaylist(playlistId: String, track: LocalAudioTrack) = withContext(Dispatchers.IO) {
        dao.addTrackToPlaylist(
            PlaylistTrackCrossRef(
                playlistId = playlistId,
                trackUri = track.uri,
                title = track.title,
                artist = track.artist,
                durationMs = track.durationMs
            )
        )
    }
}
