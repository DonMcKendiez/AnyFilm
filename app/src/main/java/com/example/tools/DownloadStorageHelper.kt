package com.example.tools

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Unified storage path resolver for DMXplay+ downloads:
 * - Movies: Downloads/DMXplay/{Title}.mp4
 * - Series / Anime: Downloads/DMXplay/{Serie Name}/{EpisodeTitle}.mp4
 * - Music / Audio: Downloads/DMXplay/Music/{TrackTitle}.m4a (or .mp3)
 */
object DownloadStorageHelper {

    const val ROOT_FOLDER = "DMXplay"
    const val MUSIC_SUBFOLDER = "Music"

    fun sanitizeFolderName(raw: String, fallback: String = "DMXplay_Item"): String {
        return raw.replace(Regex("[/\\\\:*?\"<>|\\r\\n]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(80)
            .ifBlank { fallback }
    }

    fun sanitizeFileName(raw: String, fallback: String = "DMX_Media"): String {
        return raw.replace(Regex("[/\\\\:*?\"<>|\\r\\n]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(96)
            .ifBlank { fallback }
    }

    fun resolveDownloadsBaseDir(context: Context): File {
        runCatching {
            val pubDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val dmxDir = File(pubDownloads, ROOT_FOLDER)
            if (dmxDir.exists() || dmxDir.mkdirs()) {
                val probe = File(dmxDir, ".probe_${System.currentTimeMillis()}")
                if (probe.createNewFile()) {
                    probe.delete()
                    return dmxDir
                }
            }
        }
        runCatching {
            val appExt = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            if (appExt != null) {
                val dir = File(appExt, ROOT_FOLDER)
                if (dir.exists() || dir.mkdirs()) return dir
            }
        }
        return File(context.filesDir, ROOT_FOLDER).apply { if (!exists()) mkdirs() }
    }

    fun resolveSeriesDir(context: Context, seriesName: String): File {
        val cleanSeries = sanitizeFolderName(seriesName, "Series")
        val base = resolveDownloadsBaseDir(context)
        return File(base, cleanSeries).apply { if (!exists()) mkdirs() }
    }

    fun resolveMusicDir(context: Context): File {
        val base = resolveDownloadsBaseDir(context)
        return File(base, MUSIC_SUBFOLDER).apply { if (!exists()) mkdirs() }
    }

    /**
     * Returns the relative path inside Environment.DIRECTORY_DOWNLOADS for DownloadManager / MediaStore.
     */
    fun getRelativeDownloadPath(isSeries: Boolean, seriesName: String, fileName: String): String {
        return if (isSeries) {
            val cleanSeries = sanitizeFolderName(seriesName, "Series")
            "$ROOT_FOLDER/$cleanSeries/$fileName"
        } else {
            "$ROOT_FOLDER/$fileName"
        }
    }

    fun getRelativeMusicPath(fileName: String): String {
        return "$ROOT_FOLDER/$MUSIC_SUBFOLDER/$fileName"
    }

    fun detectSeriesFolderName(title: String, isTvShowHint: Boolean = false, explicitSeriesName: String? = null): String? {
        if (!explicitSeriesName.isNullOrBlank() && isTvShowHint) {
            return sanitizeFolderName(explicitSeriesName)
        }
        val epMatch = Regex("(?i)(.*?)[\\s._-]+S\\d+\\s*E\\d+").find(title)
        if (epMatch != null) {
            val candidate = epMatch.groupValues[1].replace('_', ' ').trim()
            if (candidate.isNotBlank()) return sanitizeFolderName(candidate)
        }
        val epMatch2 = Regex("(?i)(.*?)[\\s._-]+(?:EP|Episode)[\\s._-]*\\d+").find(title)
        if (epMatch2 != null) {
            val candidate = epMatch2.groupValues[1].replace('_', ' ').trim()
            if (candidate.isNotBlank()) return sanitizeFolderName(candidate)
        }
        if (isTvShowHint && !explicitSeriesName.isNullOrBlank()) {
            return sanitizeFolderName(explicitSeriesName)
        }
        if (isTvShowHint) {
            return sanitizeFolderName(title)
        }
        return null
    }

    /**
     * Publishes a completed local file (from temp/app-external folder) into public Downloads/DMXplay/...
     * on Android 10+ via MediaStore.Downloads if it is not already in public Downloads, returning the resulting File or Uri.
     */
    fun publishToPublicDownloads(
        context: Context,
        sourceFile: File,
        subFolderRelativeToDmx: String,
        displayFileName: String,
        mimeType: String
    ): Pair<File, Uri?> {
        val publicDmxRoot = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), ROOT_FOLDER)
        val alreadyInPublic = sourceFile.absolutePath.startsWith(publicDmxRoot.absolutePath)
        if (alreadyInPublic) {
            MediaScannerConnection.scanFile(context, arrayOf(sourceFile.absolutePath), arrayOf(mimeType), null)
            return sourceFile to Uri.fromFile(sourceFile)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val relPath = buildString {
                append(Environment.DIRECTORY_DOWNLOADS)
                append('/')
                append(ROOT_FOLDER)
                if (subFolderRelativeToDmx.isNotBlank()) {
                    append('/')
                    append(subFolderRelativeToDmx.trim('/'))
                }
            }
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayFileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, relPath)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val insertedUri = runCatching {
                resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            }.getOrNull()

            if (insertedUri != null) {
                val copied = runCatching {
                    resolver.openOutputStream(insertedUri)?.use { out ->
                        sourceFile.inputStream().use { input -> input.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(insertedUri, values, null, null)
                    true
                }.getOrDefault(false)

                if (copied) {
                    val expectedPublicFile = File(
                        File(publicDmxRoot, subFolderRelativeToDmx.trim('/')),
                        displayFileName
                    )
                    if (expectedPublicFile.exists() && expectedPublicFile.length() > 0L) {
                        runCatching { sourceFile.delete() }
                        return expectedPublicFile to insertedUri
                    }
                    return sourceFile to insertedUri
                } else {
                    runCatching { resolver.delete(insertedUri, null, null) }
                }
            }
        }

        MediaScannerConnection.scanFile(context, arrayOf(sourceFile.absolutePath), arrayOf(mimeType), null)
        return sourceFile to Uri.fromFile(sourceFile)
    }

    fun candidateVideoDirectories(context: Context): List<File> = listOfNotNull(
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), ROOT_FOLDER),
        context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.let { File(it, ROOT_FOLDER) },
        File(context.filesDir, ROOT_FOLDER),
        // Legacy directories for backward compatibility with existing downloads
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "AnyFilm"),
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), ROOT_FOLDER),
        context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)?.let { File(it, "AnyFilm") },
        File(context.filesDir, "AnyFilm"),
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "Genga World")
    ).distinctBy { it.absolutePath }

    fun candidateAudioDirectories(context: Context): List<File> = listOfNotNull(
        File(File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), ROOT_FOLDER), MUSIC_SUBFOLDER),
        context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.let { File(File(it, ROOT_FOLDER), MUSIC_SUBFOLDER) },
        File(File(context.filesDir, ROOT_FOLDER), MUSIC_SUBFOLDER),
        // Legacy audio folders
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), ROOT_FOLDER),
        context.getExternalFilesDir(Environment.DIRECTORY_MUSIC)?.let { File(it, ROOT_FOLDER) },
        File(context.filesDir, "DMXplayMusic")
    ).distinctBy { it.absolutePath }
}
