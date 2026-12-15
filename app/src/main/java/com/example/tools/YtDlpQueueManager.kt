package com.example.tools

import android.content.Context
import android.util.Log
import com.example.data.local.DownloadTaskEntity
import com.example.data.local.MovieDatabase
import com.example.util.AppNotificationHelper
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject
import java.io.File
import java.util.Collections

data class YtDlpTaskTelemetry(
    val taskId: String,
    val progressPct: Int = 0,
    val etaSeconds: Long = -1L,
    val stage: String = "Queued",
    val statusLine: String = "Waiting in queue...",
    val lastError: String = ""
)

private data class YtDlpJobSpec(
    val taskId: String,
    val title: String,
    val sourceUrl: String,
    val formatId: String,
    val formatLabel: String,
    val ytDlpFormatSelector: String,
    val isAudioOnly: Boolean,
    val audioFormat: String,
    val audioBitrate: String,
    val extension: String,
    val thumbnailUrl: String,
    val platform: String,
    val isTvShow: Boolean,
    val seriesName: String,
    val useAria2c: Boolean
)

/**
 * Background download & FFmpeg muxing queue backed by JunkFood02/youtubedl-android.
 * Stages downloads inside app cache, converts/merges with FFmpeg, and publishes outputs
 * into public Downloads/DMXplay, Downloads/DMXplay/{Serie Name}, or Downloads/DMXplay/Music.
 */
object YtDlpQueueManager {

    private const val TAG = "YtDlpQueueManager"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val semaphore = Semaphore(2)
    private val cancelledIds = Collections.synchronizedSet(HashSet<String>())

    private val _telemetry = MutableStateFlow<Map<String, YtDlpTaskTelemetry>>(emptyMap())
    val telemetry: StateFlow<Map<String, YtDlpTaskTelemetry>> = _telemetry.asStateFlow()

    private fun updateTelemetry(taskId: String, updater: (YtDlpTaskTelemetry) -> YtDlpTaskTelemetry) {
        val current = _telemetry.value.toMutableMap()
        val existing = current[taskId] ?: YtDlpTaskTelemetry(taskId)
        current[taskId] = updater(existing)
        _telemetry.value = current
    }

    suspend fun enqueueTask(
        context: Context,
        title: String,
        sourceUrl: String,
        format: ExtractedMediaFormat,
        thumbnailUrl: String = "",
        platform: String = "YOUTUBE",
        isTvShow: Boolean = false,
        seriesName: String? = null,
        useAria2c: Boolean = false
    ): String {
        val appCtx = context.applicationContext
        val taskId = "ytdlp_${System.currentTimeMillis()}_${(Math.random() * 9000).toInt()}"
        val spec = YtDlpJobSpec(
            taskId = taskId,
            title = title,
            sourceUrl = sourceUrl,
            formatId = format.id,
            formatLabel = format.label,
            ytDlpFormatSelector = format.ytDlpFormatSelector.ifBlank {
                if (format.isAudioOnly) "bestaudio/best" else "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best"
            },
            isAudioOnly = format.isAudioOnly,
            audioFormat = format.audioFormat,
            audioBitrate = format.audioBitrate,
            extension = format.extension,
            thumbnailUrl = thumbnailUrl,
            platform = platform,
            isTvShow = isTvShow,
            seriesName = seriesName.orEmpty(),
            useAria2c = useAria2c
        )
        saveJobSpec(appCtx, spec)

        val entity = DownloadTaskEntity(
            id = taskId,
            title = title,
            sourcePlatform = if (format.isAudioOnly) "MUSIC" else platform,
            sourceUrl = sourceUrl,
            formatLabel = format.label,
            localFilePath = "",
            thumbnailUrl = thumbnailUrl,
            progress = 0,
            status = "QUEUED",
            bytesTotal = format.estimatedBytes
        )
        MovieDatabase.getDatabase(appCtx).movieDao().upsertDownloadTask(entity)

        updateTelemetry(taskId) {
            it.copy(progressPct = 0, stage = "Queued", statusLine = "Waiting in download queue...")
        }

        launchJob(appCtx, spec, entity)
        return taskId
    }

    suspend fun enqueueBatch(
        context: Context,
        entries: List<YtSearchResult>,
        format: ExtractedMediaFormat,
        playlistTitle: String? = null,
        useAria2c: Boolean = false
    ): Int {
        var queued = 0
        for (entry in entries) {
            enqueueTask(
                context = context,
                title = entry.title,
                sourceUrl = entry.url,
                format = format,
                thumbnailUrl = entry.thumbnailUrl,
                platform = if (format.isAudioOnly) "MUSIC" else "YOUTUBE",
                isTvShow = !format.isAudioOnly && !playlistTitle.isNullOrBlank(),
                seriesName = if (!format.isAudioOnly) playlistTitle else null,
                useAria2c = useAria2c
            )
            queued++
        }
        return queued
    }

    fun cancelTask(context: Context, taskId: String) {
        val appCtx = context.applicationContext
        cancelledIds.add(taskId)
        scope.launch {
            runCatching { YoutubeDL.getInstance().destroyProcessById(taskId) }
            runCatching {
                File(appCtx.cacheDir, "ytdlp_stage/$taskId").deleteRecursively()
            }
            val dao = MovieDatabase.getDatabase(appCtx).movieDao()
            val existing = dao.getDownloadTaskById(taskId)
            if (existing != null) {
                dao.upsertDownloadTask(existing.copy(status = "CANCELLED"))
            }
            updateTelemetry(taskId) {
                it.copy(stage = "Cancelled", statusLine = "Cancelled by user")
            }
            AppNotificationHelper.cancelDownloadNotification(appCtx, taskId)
        }
    }

    fun retryTask(context: Context, task: DownloadTaskEntity) {
        val appCtx = context.applicationContext
        scope.launch {
            cancelledIds.remove(task.id)
            val savedSpec = loadJobSpec(appCtx, task.id) ?: buildFallbackSpec(task)
            val resetEntity = task.copy(progress = 0, status = "QUEUED")
            MovieDatabase.getDatabase(appCtx).movieDao().upsertDownloadTask(resetEntity)
            updateTelemetry(task.id) {
                it.copy(progressPct = 0, stage = "Queued", statusLine = "Retrying download...", lastError = "")
            }
            launchJob(appCtx, savedSpec, resetEntity)
        }
    }

    private fun launchJob(
        appCtx: Context,
        spec: YtDlpJobSpec,
        initialEntity: DownloadTaskEntity
    ) {
        scope.launch {
            semaphore.withPermit {
                if (cancelledIds.contains(spec.taskId)) return@withPermit
                executeInternal(appCtx, spec, initialEntity)
            }
        }
    }

    private suspend fun executeInternal(
        appCtx: Context,
        spec: YtDlpJobSpec,
        initialEntity: DownloadTaskEntity
    ) {
        val dao = MovieDatabase.getDatabase(appCtx).movieDao()
        val stageDir = File(appCtx.cacheDir, "ytdlp_stage/${spec.taskId}").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }

        try {
            updateTelemetry(spec.taskId) {
                it.copy(stage = "Initializing", statusLine = "Starting yt-dlp & FFmpeg engine...")
            }
            dao.upsertDownloadTask(initialEntity.copy(status = "DOWNLOADING", progress = 0))
            AppNotificationHelper.showDownloadProgressNotification(
                appCtx,
                spec.taskId,
                spec.title,
                0,
                "Preparing ${spec.formatLabel}..."
            )

            val initRes = YtDlpEngine.ensureInitialized(appCtx)
            if (initRes.isFailure) {
                throw (initRes.exceptionOrNull() ?: IllegalStateException("Failed to initialize yt-dlp"))
            }

            if (cancelledIds.contains(spec.taskId)) return

            val safeName = DownloadStorageHelper.sanitizeFileName(spec.title, "DMX_Media").take(68)
            val outputTemplate = File(stageDir, "$safeName.%(ext)s").absolutePath
            val cookieFile = YtDlpEngine.exportCookiesFileForUrl(appCtx, spec.sourceUrl)

            val req = YoutubeDLRequest(spec.sourceUrl).apply {
                addOption("--no-playlist")
                addOption("--no-mtime")
                addOption("--newline")
                addOption("--socket-timeout", "20")
                addOption("--retries", "3")
                addOption("-o", outputTemplate)
                if (cookieFile != null && cookieFile.exists()) {
                    addOption("--cookies", cookieFile.absolutePath)
                }

                if (spec.isAudioOnly) {
                    addOption("-f", spec.ytDlpFormatSelector.ifBlank { "bestaudio/best" })
                    addOption("-x")
                    addOption("--audio-format", spec.audioFormat.ifBlank { "mp3" })
                    val quality = spec.audioBitrate.ifBlank { "0" }
                    addOption("--audio-quality", quality)
                    addOption("--add-metadata")
                } else {
                    addOption("-f", spec.ytDlpFormatSelector.ifBlank { "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best" })
                    addOption("--merge-output-format", "mp4")
                    if (spec.useAria2c && YtDlpEngine.isAria2cReady) {
                        addOption("--downloader", "libaria2c.so")
                        addOption("--external-downloader-args", "aria2c:-x 8 -s 8 -k 1M")
                    }
                }
            }

            var lastNotifTime = 0L
            var lastDbPct = -1

            YoutubeDL.getInstance().execute(req, spec.taskId) { progress, etaInSeconds, line ->
                if (cancelledIds.contains(spec.taskId)) return@execute
                val pct = progress.toInt().coerceIn(0, 100)
                val lowerLine = line.lowercase()
                val stage = when {
                    lowerLine.contains("merger") || lowerLine.contains("extractaudio") || lowerLine.contains("ffmpeg") ->
                        "Muxing FFmpeg"
                    pct >= 99 -> "Finalizing"
                    pct > 0 -> "Downloading"
                    else -> "Connecting"
                }
                val cleanLine = line.trim().take(90).ifBlank { "$stage ($pct%)" }
                updateTelemetry(spec.taskId) {
                    it.copy(
                        progressPct = pct,
                        etaSeconds = etaInSeconds,
                        stage = stage,
                        statusLine = cleanLine
                    )
                }

                val now = System.currentTimeMillis()
                if (pct != lastDbPct && (pct - lastDbPct >= 3 || pct >= 99 || now - lastNotifTime > 900L)) {
                    lastDbPct = pct
                    lastNotifTime = now
                    scope.launch {
                        dao.upsertDownloadTask(initialEntity.copy(status = "DOWNLOADING", progress = pct))
                    }
                    val etaLabel = if (etaInSeconds > 0L) " • ETA ${etaInSeconds}s" else ""
                    AppNotificationHelper.showDownloadProgressNotification(
                        appCtx,
                        spec.taskId,
                        spec.title,
                        pct,
                        "$stage $pct%$etaLabel"
                    )
                }
            }

            if (cancelledIds.contains(spec.taskId)) return

            val mediaExts = setOf("mp4", "mkv", "webm", "mp3", "m4a", "aac", "opus", "ogg")
            val producedFile = stageDir.listFiles()
                ?.filter { it.isFile && it.extension.lowercase() in mediaExts && it.length() > 0L }
                ?.maxByOrNull { it.length() }
                ?: error("Download completed but output file was missing from staging folder.")

            updateTelemetry(spec.taskId) {
                it.copy(progressPct = 100, stage = "Saving", statusLine = "Publishing to Downloads/DMXplay...")
            }

            val ext = producedFile.extension.lowercase()
            val isAudio = spec.isAudioOnly || ext in setOf("mp3", "m4a", "aac", "opus", "ogg")
            val mimeType = when (ext) {
                "mp3" -> "audio/mpeg"
                "m4a", "aac" -> "audio/mp4"
                "webm" -> "video/webm"
                "mkv" -> "video/x-matroska"
                else -> "video/mp4"
            }

            val detectedSeries = if (!isAudio) {
                DownloadStorageHelper.detectSeriesFolderName(
                    title = spec.title,
                    isTvShowHint = spec.isTvShow,
                    explicitSeriesName = spec.seriesName.ifBlank { null }
                )
            } else null

            val subFolder = when {
                isAudio -> DownloadStorageHelper.MUSIC_SUBFOLDER
                detectedSeries != null -> detectedSeries
                else -> ""
            }
            val displayFileName = "${safeName}.$ext"
            val (publishedFile, publishedUri) = DownloadStorageHelper.publishToPublicDownloads(
                context = appCtx,
                sourceFile = producedFile,
                subFolderRelativeToDmx = subFolder,
                displayFileName = displayFileName,
                mimeType = mimeType
            )

            val savedLocation = if (publishedFile.exists() && publishedFile.length() > 0L) {
                publishedFile.absolutePath
            } else {
                publishedUri?.toString() ?: publishedFile.absolutePath
            }
            val finalSize = if (publishedFile.exists() && publishedFile.length() > 0L) {
                publishedFile.length()
            } else {
                producedFile.length()
            }

            dao.upsertDownloadTask(
                initialEntity.copy(
                    status = "COMPLETED",
                    progress = 100,
                    localFilePath = savedLocation,
                    bytesTotal = finalSize
                )
            )

            val folderLabel = when {
                isAudio -> "Downloads/DMXplay/Music"
                detectedSeries != null -> "Downloads/DMXplay/$detectedSeries"
                else -> "Downloads/DMXplay"
            }
            updateTelemetry(spec.taskId) {
                it.copy(
                    progressPct = 100,
                    etaSeconds = 0L,
                    stage = "Completed",
                    statusLine = "Saved to $folderLabel"
                )
            }
            AppNotificationHelper.showDownloadCompletedNotification(
                appCtx,
                spec.taskId,
                spec.title,
                "${spec.formatLabel} saved to $folderLabel"
            )
        } catch (e: Exception) {
            if (cancelledIds.contains(spec.taskId)) {
                dao.upsertDownloadTask(initialEntity.copy(status = "CANCELLED"))
                AppNotificationHelper.cancelDownloadNotification(appCtx, spec.taskId)
            } else {
                val msg = e.message?.trim().orEmpty().ifBlank { "Extraction or muxing failed" }
                Log.e(TAG, "yt-dlp task ${spec.taskId} failed: $msg", e)
                dao.upsertDownloadTask(initialEntity.copy(status = "FAILED"))
                updateTelemetry(spec.taskId) {
                    it.copy(stage = "Failed", statusLine = msg.take(90), lastError = msg)
                }
                AppNotificationHelper.showDownloadFailedNotification(appCtx, spec.taskId, spec.title, msg)
            }
        } finally {
            runCatching { stageDir.deleteRecursively() }
        }
    }

    private fun saveJobSpec(context: Context, spec: YtDlpJobSpec) {
        runCatching {
            val dir = File(context.filesDir, "ytdlp_jobs").apply { if (!exists()) mkdirs() }
            val json = JSONObject().apply {
                put("taskId", spec.taskId)
                put("title", spec.title)
                put("sourceUrl", spec.sourceUrl)
                put("formatId", spec.formatId)
                put("formatLabel", spec.formatLabel)
                put("ytDlpFormatSelector", spec.ytDlpFormatSelector)
                put("isAudioOnly", spec.isAudioOnly)
                put("audioFormat", spec.audioFormat)
                put("audioBitrate", spec.audioBitrate)
                put("extension", spec.extension)
                put("thumbnailUrl", spec.thumbnailUrl)
                put("platform", spec.platform)
                put("isTvShow", spec.isTvShow)
                put("seriesName", spec.seriesName)
                put("useAria2c", spec.useAria2c)
            }
            File(dir, "${spec.taskId}.json").writeText(json.toString())
        }
    }

    private fun loadJobSpec(context: Context, taskId: String): YtDlpJobSpec? {
        return runCatching {
            val f = File(context.filesDir, "ytdlp_jobs/$taskId.json")
            if (!f.exists()) return null
            val j = JSONObject(f.readText())
            YtDlpJobSpec(
                taskId = taskId,
                title = j.optString("title"),
                sourceUrl = j.optString("sourceUrl"),
                formatId = j.optString("formatId"),
                formatLabel = j.optString("formatLabel"),
                ytDlpFormatSelector = j.optString("ytDlpFormatSelector"),
                isAudioOnly = j.optBoolean("isAudioOnly", false),
                audioFormat = j.optString("audioFormat"),
                audioBitrate = j.optString("audioBitrate"),
                extension = j.optString("extension", "mp4"),
                thumbnailUrl = j.optString("thumbnailUrl"),
                platform = j.optString("platform", "YOUTUBE"),
                isTvShow = j.optBoolean("isTvShow", false),
                seriesName = j.optString("seriesName"),
                useAria2c = j.optBoolean("useAria2c", false)
            )
        }.getOrNull()
    }

    private fun buildFallbackSpec(task: DownloadTaskEntity): YtDlpJobSpec {
        val isAudio = task.sourcePlatform.equals("MUSIC", true) ||
            task.formatLabel.contains("MP3", true) ||
            task.formatLabel.contains("M4A", true)
        return YtDlpJobSpec(
            taskId = task.id,
            title = task.title,
            sourceUrl = task.sourceUrl,
            formatId = "retry",
            formatLabel = task.formatLabel,
            ytDlpFormatSelector = if (isAudio) "bestaudio/best" else "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best",
            isAudioOnly = isAudio,
            audioFormat = if (task.formatLabel.contains("M4A", true)) "m4a" else "mp3",
            audioBitrate = if (task.formatLabel.contains("128", true)) "128K" else "320K",
            extension = if (isAudio) "mp3" else "mp4",
            thumbnailUrl = task.thumbnailUrl,
            platform = task.sourcePlatform,
            isTvShow = false,
            seriesName = "",
            useAria2c = false
        )
    }
}
