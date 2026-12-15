package com.example.tools

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import com.example.data.local.DownloadTaskEntity
import com.example.data.local.MovieDatabase
import com.example.data.preferences.PreferencesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class ExtractedMediaFormat(
    val id: String,
    val label: String,
    val quality: String,
    val mimeType: String,
    val isAudioOnly: Boolean,
    val downloadUrl: String,
    val extension: String,
    val sizeLabel: String = "",
    val ytDlpFormatSelector: String = "",
    val audioFormat: String = "",
    val audioBitrate: String = "",
    val estimatedBytes: Long = 0L
)

data class ExtractedMediaInfo(
    val sourceUrl: String,
    val title: String,
    val author: String,
    val thumbnailUrl: String,
    val platform: String,
    val formats: List<ExtractedMediaFormat>,
    val durationSec: Int = 0,
    val isShort: Boolean = false,
    val note: String? = null
)

object DownloadExtractor {

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun inspectUrl(
        context: Context,
        rawUrl: String
    ): Result<ExtractedMediaInfo> = withContext(Dispatchers.IO) {
        val url = rawUrl.trim().let {
            if (!it.startsWith("http://", true) && !it.startsWith("https://", true) &&
                (it.contains("youtube.com", true) || it.contains("youtu.be", true))
            ) "https://$it" else it
        }
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid http:// or https:// media URL or search YouTube."))
        }

        val uri = runCatching { Uri.parse(url) }.getOrNull()
        val host = uri?.host.orEmpty().lowercase()

        // 1. Direct media file URL
        val lowerPath = uri?.path.orEmpty().lowercase()
        if (lowerPath.endsWith(".mp4") || lowerPath.endsWith(".mp3") || lowerPath.endsWith(".m4a") ||
            lowerPath.endsWith(".webm") || lowerPath.endsWith(".mkv")
        ) {
            val ext = lowerPath.substringAfterLast('.').ifBlank { "mp4" }
            val isAudio = ext in listOf("mp3", "m4a", "aac", "ogg")
            val name = uri?.lastPathSegment?.substringBeforeLast('.')?.replace("_", " ") ?: "Direct Media"
            return@withContext Result.success(
                ExtractedMediaInfo(
                    sourceUrl = url,
                    title = name,
                    author = host,
                    thumbnailUrl = "",
                    platform = "Direct Link",
                    formats = listOf(
                        ExtractedMediaFormat(
                            id = "direct_$ext",
                            label = if (isAudio) "Original Audio (${ext.uppercase()})" else "Original Video (${ext.uppercase()})",
                            quality = "Original",
                            mimeType = if (isAudio) "audio/mpeg" else "video/mp4",
                            isAudioOnly = isAudio,
                            downloadUrl = url,
                            extension = ext
                        )
                    )
                )
            )
        }

        // 2. Universal yt-dlp extraction via JunkFood02/youtubedl-android (1,000+ platforms)
        val ytDlpResult = YtDlpEngine.extractMediaInfo(context, url)
        if (ytDlpResult.isSuccess) {
            return@withContext ytDlpResult
        }

        // 3. Fallback: Generic HTML OpenGraph / <video src> probe
        val probed = probeOpenGraphMedia(url, host)
        if (probed != null) {
            return@withContext Result.success(probed)
        }

        val errMsg = ytDlpResult.exceptionOrNull()?.message
            ?.takeIf { it.isNotBlank() }
            ?: "Unable to extract video or audio stream from $host."
        Result.failure(
            IllegalStateException("$errMsg Try opening the page in the built-in browser to sign in, or verify the link.")
        )
    }

    suspend fun enqueueDownload(
        context: Context,
        title: String,
        format: ExtractedMediaFormat,
        sourceUrl: String = format.downloadUrl,
        thumbnailUrl: String = "",
        platform: String = "",
        isTvShow: Boolean = false,
        seriesName: String? = null,
        useAria2c: Boolean = false
    ): String {
        // Route yt-dlp / FFmpeg-muxed tasks through YtDlpQueueManager
        if (format.ytDlpFormatSelector.isNotBlank()) {
            return YtDlpQueueManager.enqueueTask(
                context = context,
                title = title,
                sourceUrl = sourceUrl,
                format = format,
                thumbnailUrl = thumbnailUrl,
                platform = platform.ifBlank { if (format.isAudioOnly) "MUSIC" else "YOUTUBE" },
                isTvShow = isTvShow,
                seriesName = seriesName,
                useAria2c = useAria2c
            )
        }

        // Direct progressive HTTP media URL fallback via Android DownloadManager
        return withContext(Dispatchers.IO) {
            val prefs = PreferencesManager(context)
            val safeTitle = DownloadStorageHelper.sanitizeFileName(title, "DMX_Media")
            val fileName = "${safeTitle.take(72)}.${format.extension}"
            val detectedSeries = if (!format.isAudioOnly) {
                DownloadStorageHelper.detectSeriesFolderName(title, isTvShow, seriesName)
            } else null

            val relativeDestPath = when {
                format.isAudioOnly -> DownloadStorageHelper.getRelativeMusicPath(fileName)
                detectedSeries != null -> {
                    DownloadStorageHelper.resolveSeriesDir(context, detectedSeries)
                    DownloadStorageHelper.getRelativeDownloadPath(true, detectedSeries, fileName)
                }
                else -> {
                    DownloadStorageHelper.resolveDownloadsBaseDir(context)
                    DownloadStorageHelper.getRelativeDownloadPath(false, "", fileName)
                }
            }

            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val req = DownloadManager.Request(Uri.parse(format.downloadUrl)).apply {
                setTitle(title)
                setDescription("${format.label} • DMXplay Downloader")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setAllowedOverMetered(prefs.downloadOverMobileData)
                setAllowedOverRoaming(false)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, relativeDestPath)
            }

            val dmId = dm.enqueue(req)
            val taskId = "dm_$dmId"
            runCatching {
                MovieDatabase.getDatabase(context).movieDao().upsertDownloadTask(
                    DownloadTaskEntity(
                        id = taskId,
                        title = title,
                        sourcePlatform = platform.ifBlank { if (format.isAudioOnly) "MUSIC" else "DIRECT" },
                        sourceUrl = sourceUrl,
                        formatLabel = format.label,
                        localFilePath = relativeDestPath,
                        thumbnailUrl = thumbnailUrl,
                        status = "DOWNLOADING"
                    )
                )
            }
            taskId
        }
    }

    private fun probeOpenGraphMedia(url: String, host: String): ExtractedMediaInfo? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0.0.0 Mobile Safari/537.36")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val html = resp.body?.string().orEmpty()
                val title = Regex("""<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(html)?.groupValues?.get(1)
                    ?: Regex("""<title>(.*?)</title>""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
                    ?: "Web Media"
                val ogVideo = Regex("""<meta[^>]+property=["']og:video(?::url|:secure_url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(html)?.groupValues?.get(1)
                    ?: Regex("""src=["'](https?://[^"']+\.(?:mp4|m4a|mp3)[^"']*)["']""", RegexOption.IGNORE_CASE)
                        .find(html)?.groupValues?.get(1)
                val thumb = Regex("""<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(html)?.groupValues?.get(1).orEmpty()

                if (ogVideo.isNullOrBlank()) return@use null
                val isAudio = ogVideo.contains(".mp3", true) || ogVideo.contains(".m4a", true)
                val ext = when {
                    ogVideo.contains(".mp3", true) -> "mp3"
                    ogVideo.contains(".m4a", true) -> "m4a"
                    else -> "mp4"
                }
                ExtractedMediaInfo(
                    sourceUrl = url,
                    title = title.trim(),
                    author = host,
                    thumbnailUrl = thumb,
                    platform = host,
                    formats = listOf(
                        ExtractedMediaFormat(
                            id = "og_media",
                            label = if (isAudio) "Extracted Audio (${ext.uppercase()})" else "Extracted Video (MP4)",
                            quality = "HD",
                            mimeType = if (isAudio) "audio/mp4" else "video/mp4",
                            isAudioOnly = isAudio,
                            downloadUrl = ogVideo,
                            extension = ext
                        )
                    )
                )
            }
        }.getOrNull()
    }
}
