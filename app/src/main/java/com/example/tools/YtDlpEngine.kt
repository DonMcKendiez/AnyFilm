package com.example.tools

import android.content.Context
import android.webkit.CookieManager
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.mapper.VideoFormat
import com.yausername.youtubedl_android.mapper.VideoInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.URI
import kotlin.math.roundToLong

data class YtSearchResult(
    val id: String,
    val title: String,
    val url: String,
    val author: String,
    val durationSec: Int,
    val thumbnailUrl: String,
    val viewCount: Long = 0L,
    val isShort: Boolean = false
)

data class YtPlaylistInfo(
    val sourceUrl: String,
    val title: String,
    val author: String,
    val entries: List<YtSearchResult>
)

/**
 * Core extraction engine backed by JunkFood02/youtubedl-android (yt-dlp + FFmpeg + aria2c).
 */
object YtDlpEngine {

    private val initMutex = Mutex()
    @Volatile
    private var isInitialized = false
    @Volatile
    var isFfmpegReady: Boolean = false
        private set
    @Volatile
    var isAria2cReady: Boolean = false
        private set

    suspend fun ensureInitialized(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        if (isInitialized) return@withContext Result.success(Unit)
        initMutex.withLock {
            if (isInitialized) return@withLock Result.success(Unit)
            runCatching {
                val appCtx = context.applicationContext
                YoutubeDL.getInstance().init(appCtx)
                isFfmpegReady = runCatching {
                    FFmpeg.getInstance().init(appCtx)
                    true
                }.getOrDefault(false)
                isAria2cReady = runCatching {
                    Aria2c.getInstance().init(appCtx)
                    true
                }.getOrDefault(false)
                isInitialized = true
            }
        }
    }

    /**
     * Writes cookies captured in the built-in WebView CookieManager into a Netscape-format
     * temporary cookies file so yt-dlp can extract signed-in or age-restricted streams.
     */
    fun exportCookiesFileForUrl(context: Context, targetUrl: String): File? {
        return runCatching {
            val cm = CookieManager.getInstance() ?: return null
            val uri = URI(targetUrl)
            val host = uri.host?.lowercase().orEmpty()
            if (host.isBlank()) return null

            val candidateDomains = linkedSetOf(
                "https://$host",
                targetUrl
            )
            if (host.contains("youtube.com") || host.contains("youtu.be")) {
                candidateDomains.add("https://www.youtube.com")
                candidateDomains.add("https://m.youtube.com")
                candidateDomains.add("https://music.youtube.com")
                candidateDomains.add("https://accounts.google.com")
            } else if (host.contains("instagram.com")) {
                candidateDomains.add("https://www.instagram.com")
            } else if (host.contains("tiktok.com")) {
                candidateDomains.add("https://www.tiktok.com")
            } else if (host.contains("facebook.com") || host.contains("fb.watch")) {
                candidateDomains.add("https://www.facebook.com")
                candidateDomains.add("https://m.facebook.com")
            }

            val cookieLines = mutableListOf("# Netscape HTTP Cookie File")
            val seenNames = HashSet<String>()
            val expiry = (System.currentTimeMillis() / 1000L) + 86400L * 30L
            val rootDomain = when {
                host.contains("youtube.com") || host.contains("youtu.be") -> ".youtube.com"
                host.contains("instagram.com") -> ".instagram.com"
                host.contains("tiktok.com") -> ".tiktok.com"
                host.contains("facebook.com") -> ".facebook.com"
                else -> if (host.startsWith(".")) host else ".$host"
            }

            for (domainUrl in candidateDomains) {
                val raw = cm.getCookie(domainUrl).orEmpty()
                if (raw.isBlank()) continue
                val parsedHost = runCatching { URI(domainUrl).host }.getOrNull() ?: host
                val netscapeDomain = if (parsedHost.contains("google.com")) ".google.com" else rootDomain
                raw.split(";").forEach { pair ->
                    val idx = pair.indexOf('=')
                    if (idx > 0) {
                        val name = pair.substring(0, idx).trim()
                        val value = pair.substring(idx + 1).trim()
                        if (name.isNotBlank() && seenNames.add("$netscapeDomain:$name")) {
                            cookieLines.add("$netscapeDomain\tTRUE\t/\tTRUE\t$expiry\t$name\t$value")
                        }
                    }
                }
            }

            if (cookieLines.size <= 1) return null
            val dir = File(context.cacheDir, "ytdlp_cookies").apply { if (!exists()) mkdirs() }
            val file = File(dir, "cookies_${host.replace(Regex("[^a-z0-9]"), "_")}.txt")
            file.writeText(cookieLines.joinToString("\n"))
            file
        }.getOrNull()
    }

    fun hasCookiesForUrl(targetUrl: String): Boolean {
        return runCatching {
            val raw = CookieManager.getInstance()?.getCookie(targetUrl).orEmpty()
            raw.contains("=")
        }.getOrDefault(false)
    }

    suspend fun searchYouTube(
        context: Context,
        query: String,
        limit: Int = 15
    ): Result<List<YtSearchResult>> = withContext(Dispatchers.IO) {
        val cleaned = query.trim()
        if (cleaned.isBlank()) return@withContext Result.success(emptyList())

        val initRes = ensureInitialized(context)
        if (initRes.isFailure) {
            return@withContext Result.failure(initRes.exceptionOrNull() ?: IllegalStateException("yt-dlp init failed"))
        }

        runCatching {
            val req = YoutubeDLRequest("ytsearch$limit:$cleaned").apply {
                addOption("--flat-playlist")
                addOption("--dump-single-json")
                addOption("--no-warnings")
                addOption("--ignore-errors")
                addOption("--socket-timeout", "15")
            }
            val resp = YoutubeDL.getInstance().execute(req, "search_${System.currentTimeMillis()}", null)
            parseEntriesFromDumpJson(resp.out)
        }
    }

    suspend fun inspectPlaylist(
        context: Context,
        url: String
    ): Result<YtPlaylistInfo> = withContext(Dispatchers.IO) {
        val initRes = ensureInitialized(context)
        if (initRes.isFailure) {
            return@withContext Result.failure(initRes.exceptionOrNull() ?: IllegalStateException("yt-dlp init failed"))
        }

        runCatching {
            val cookieFile = exportCookiesFileForUrl(context, url)
            val req = YoutubeDLRequest(url).apply {
                addOption("--flat-playlist")
                addOption("--dump-single-json")
                addOption("--no-warnings")
                addOption("--ignore-errors")
                addOption("--socket-timeout", "20")
                if (cookieFile != null && cookieFile.exists()) {
                    addOption("--cookies", cookieFile.absolutePath)
                }
            }
            val resp = YoutubeDL.getInstance().execute(req, "pl_${System.currentTimeMillis()}", null)
            val json = JSONObject(resp.out.trim())
            val title = json.optString("title").ifBlank { "Playlist" }
            val author = json.optString("uploader").ifBlank {
                json.optString("channel").ifBlank { "Creator" }
            }
            val entries = parseEntriesFromDumpJson(resp.out)
            if (entries.isEmpty()) {
                error("No downloadable playlist entries found.")
            }
            YtPlaylistInfo(
                sourceUrl = url,
                title = title,
                author = author,
                entries = entries
            )
        }
    }

    suspend fun extractMediaInfo(
        context: Context,
        rawUrl: String
    ): Result<ExtractedMediaInfo> = withContext(Dispatchers.IO) {
        val url = rawUrl.trim()
        val initRes = ensureInitialized(context)
        if (initRes.isFailure) {
            return@withContext Result.failure(initRes.exceptionOrNull() ?: IllegalStateException("yt-dlp init failed"))
        }

        val cookieFile = exportCookiesFileForUrl(context, url)
        val infoResult = runCatching {
            val req = YoutubeDLRequest(url).apply {
                addOption("--no-playlist")
                addOption("--no-warnings")
                addOption("--socket-timeout", "20")
                if (cookieFile != null && cookieFile.exists()) {
                    addOption("--cookies", cookieFile.absolutePath)
                }
            }
            YoutubeDL.getInstance().getInfo(req)
        }.recoverCatching { firstErr ->
            // Retry with explicit Android/Web YouTube player client args if default extraction was blocked
            if (isYouTubeUrl(url)) {
                val retryReq = YoutubeDLRequest(url).apply {
                    addOption("--no-playlist")
                    addOption("--no-warnings")
                    addOption("--extractor-args", "youtube:player_client=android,web")
                    addOption("--socket-timeout", "20")
                    if (cookieFile != null && cookieFile.exists()) {
                        addOption("--cookies", cookieFile.absolutePath)
                    }
                }
                YoutubeDL.getInstance().getInfo(retryReq)
            } else {
                throw firstErr
            }
        }

        val info = infoResult.getOrElse { err ->
            return@withContext Result.failure(err)
        }

        val builtFormats = buildSnaptubeFormats(url, info)
        if (builtFormats.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("No playable video or audio streams returned by yt-dlp."))
        }

        val title = info.title?.takeIf { it.isNotBlank() } ?: "DMX Media"
        val author = listOfNotNull(info.uploader, info.uploaderId, info.extractor)
            .firstOrNull { it.isNotBlank() }
            ?: "Web Media"
        val thumb = info.thumbnail.orEmpty()
        val platform = info.extractorKey?.takeIf { it.isNotBlank() }
            ?: if (isYouTubeUrl(url)) "YouTube" else "yt-dlp"
        val durationSec = info.duration
        val isShort = url.contains("/shorts/", ignoreCase = true) || (durationSec in 1..65 && isYouTubeUrl(url))

        Result.success(
            ExtractedMediaInfo(
                sourceUrl = url,
                title = title,
                author = author,
                thumbnailUrl = thumb,
                platform = platform,
                formats = builtFormats,
                durationSec = durationSec,
                isShort = isShort,
                note = if (cookieFile != null) "Using signed-in browser session cookies" else null
            )
        )
    }

    private fun buildSnaptubeFormats(sourceUrl: String, info: VideoInfo): List<ExtractedMediaFormat> {
        val rawFormats = info.formats.orEmpty()
        val out = mutableListOf<ExtractedMediaFormat>()

        val bestAudio = rawFormats
            .filter { hasAudio(it) && !hasVideo(it) }
            .maxByOrNull { estimateFormatBytes(it, info.duration) }
            ?: rawFormats.filter { hasAudio(it) }.maxByOrNull { estimateFormatBytes(it, info.duration) }

        val bestAudioBytes = bestAudio?.let { estimateFormatBytes(it, info.duration) } ?: 0L
        val directFallbackUrl = info.url?.takeIf { it.isNotBlank() }
            ?: rawFormats.firstOrNull { !it.url.isNullOrBlank() && hasVideo(it) && hasAudio(it) }?.url
            ?: sourceUrl

        // Group video resolutions available for FFmpeg muxed or progressive MP4
        val videoFormats = rawFormats.filter { hasVideo(it) && it.height > 0 }
        val availableHeights = videoFormats.map { it.height }.distinct()

        val targetBuckets = listOf(
            2160 to "2160p 4K UHD (MP4)",
            1440 to "1440p 2K QHD (MP4)",
            1080 to "1080p Full HD (MP4)",
            720 to "720p HD (MP4)",
            480 to "480p SD (MP4)",
            360 to "360p Fast (MP4)"
        )

        val matchedBuckets = targetBuckets.filter { (targetH, _) ->
            availableHeights.any { h ->
                when (targetH) {
                    2160 -> h >= 2000
                    1440 -> h in 1300..1999
                    1080 -> h in 950..1299
                    720 -> h in 650..949
                    480 -> h in 420..649
                    else -> h <= 419
                }
            }
        }

        if (matchedBuckets.isNotEmpty()) {
            for ((targetH, label) in matchedBuckets) {
                val representative = videoFormats
                    .filter { it.height <= targetH + 40 }
                    .maxWithOrNull(compareBy<VideoFormat> { it.height }.thenBy { it.ext == "mp4" })
                val estVideoBytes = representative?.let { estimateFormatBytes(it, info.duration) } ?: 0L
                val estTotal = if (estVideoBytes > 0L) {
                    if (representative != null && hasAudio(representative)) estVideoBytes else estVideoBytes + bestAudioBytes
                } else 0L

                val selector = "bestvideo[height<=$targetH][ext=mp4]+bestaudio[ext=m4a]/" +
                    "bestvideo[height<=$targetH]+bestaudio/best[height<=$targetH]/best"

                out.add(
                    ExtractedMediaFormat(
                        id = "ytdlp_vid_$targetH",
                        label = label,
                        quality = "${targetH}p",
                        mimeType = "video/mp4",
                        isAudioOnly = false,
                        downloadUrl = representative?.url?.takeIf { it.isNotBlank() } ?: directFallbackUrl,
                        extension = "mp4",
                        sizeLabel = formatBytesHuman(estTotal),
                        ytDlpFormatSelector = selector,
                        estimatedBytes = estTotal
                    )
                )
            }
        } else {
            // Non-YouTube or generic single-stream video site
            val bestProgressive = rawFormats
                .filter { !it.url.isNullOrBlank() && (hasVideo(it) || it.ext in listOf("mp4", "webm", "mkv", "mov")) }
                .maxByOrNull { it.height }
            val estBytes = bestProgressive?.let { estimateFormatBytes(it, info.duration) } ?: 0L
            out.add(
                ExtractedMediaFormat(
                    id = "ytdlp_vid_best",
                    label = "Best Video Quality (MP4)",
                    quality = bestProgressive?.height?.takeIf { it > 0 }?.let { "${it}p" } ?: "HD",
                    mimeType = "video/mp4",
                    isAudioOnly = false,
                    downloadUrl = bestProgressive?.url?.takeIf { it.isNotBlank() } ?: directFallbackUrl,
                    extension = "mp4",
                    sizeLabel = formatBytesHuman(estBytes),
                    ytDlpFormatSelector = "bestvideo[ext=mp4]+bestaudio[ext=m4a]/bestvideo+bestaudio/best",
                    estimatedBytes = estBytes
                )
            )
        }

        // FFmpeg Audio Extraction Presets (MP3 320k, MP3 128k, M4A Best)
        val estMp3High = if (info.duration > 0) info.duration.toLong() * 40_000L else bestAudioBytes
        val estMp3Low = if (info.duration > 0) info.duration.toLong() * 16_000L else (bestAudioBytes / 2L)
        out.add(
            ExtractedMediaFormat(
                id = "ytdlp_mp3_320",
                label = "MP3 High Quality (320kbps)",
                quality = "320kbps MP3",
                mimeType = "audio/mpeg",
                isAudioOnly = true,
                downloadUrl = bestAudio?.url?.takeIf { it.isNotBlank() } ?: directFallbackUrl,
                extension = "mp3",
                sizeLabel = formatBytesHuman(estMp3High),
                ytDlpFormatSelector = "bestaudio/best",
                audioFormat = "mp3",
                audioBitrate = "320K",
                estimatedBytes = estMp3High
            )
        )
        out.add(
            ExtractedMediaFormat(
                id = "ytdlp_mp3_128",
                label = "MP3 Compact (128kbps)",
                quality = "128kbps MP3",
                mimeType = "audio/mpeg",
                isAudioOnly = true,
                downloadUrl = bestAudio?.url?.takeIf { it.isNotBlank() } ?: directFallbackUrl,
                extension = "mp3",
                sizeLabel = formatBytesHuman(estMp3Low),
                ytDlpFormatSelector = "bestaudio/best",
                audioFormat = "mp3",
                audioBitrate = "128K",
                estimatedBytes = estMp3Low
            )
        )
        out.add(
            ExtractedMediaFormat(
                id = "ytdlp_m4a_best",
                label = "M4A Original Audio (AAC)",
                quality = "Best M4A",
                mimeType = "audio/mp4",
                isAudioOnly = true,
                downloadUrl = bestAudio?.url?.takeIf { it.isNotBlank() } ?: directFallbackUrl,
                extension = "m4a",
                sizeLabel = formatBytesHuman(bestAudioBytes),
                ytDlpFormatSelector = "bestaudio[ext=m4a]/bestaudio/best",
                audioFormat = "m4a",
                audioBitrate = "0",
                estimatedBytes = bestAudioBytes
            )
        )

        return out
    }

    private fun parseEntriesFromDumpJson(rawJson: String): List<YtSearchResult> {
        val text = rawJson.trim()
        if (text.isBlank()) return emptyList()
        val obj = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
        val entries = obj.optJSONArray("entries") ?: return emptyList()
        val results = mutableListOf<YtSearchResult>()
        for (i in 0 until entries.length()) {
            val item = entries.optJSONObject(i) ?: continue
            val id = item.optString("id").trim()
            val title = item.optString("title").trim()
            if (title.isBlank() || title == "[Deleted video]" || title == "[Private video]") continue

            val rawEntryUrl = item.optString("webpage_url").ifBlank { item.optString("url") }.trim()
            val finalUrl = when {
                rawEntryUrl.startsWith("http", true) -> rawEntryUrl
                id.isNotBlank() -> "https://www.youtube.com/watch?v=$id"
                else -> continue
            }

            val thumb = item.optString("thumbnail").ifBlank {
                val thumbs = item.optJSONArray("thumbnails")
                val lastThumb = if (thumbs != null && thumbs.length() > 0) {
                    thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
                } else ""
                lastThumb.ifBlank {
                    if (id.length == 11) "https://i.ytimg.com/vi/$id/hqdefault.jpg" else ""
                }
            }

            val durationSec = item.optDouble("duration", 0.0).toInt().coerceAtLeast(0)
            val author = item.optString("uploader").ifBlank {
                item.optString("channel").ifBlank { "YouTube" }
            }
            val views = item.optLong("view_count", 0L)
            val isShort = finalUrl.contains("/shorts/", ignoreCase = true) || (durationSec in 1..61)

            results.add(
                YtSearchResult(
                    id = id.ifBlank { finalUrl.hashCode().toString() },
                    title = title,
                    url = finalUrl,
                    author = author,
                    durationSec = durationSec,
                    thumbnailUrl = thumb,
                    viewCount = views,
                    isShort = isShort
                )
            )
        }
        return results
    }

    private fun hasVideo(fmt: VideoFormat): Boolean {
        val vc = fmt.vcodec?.lowercase().orEmpty()
        return vc.isNotBlank() && vc != "none"
    }

    private fun hasAudio(fmt: VideoFormat): Boolean {
        val ac = fmt.acodec?.lowercase().orEmpty()
        return ac.isNotBlank() && ac != "none"
    }

    private fun estimateFormatBytes(fmt: VideoFormat, durationSec: Int): Long {
        if (fmt.fileSize > 0L) return fmt.fileSize
        if (fmt.fileSizeApproximate > 0L) return fmt.fileSizeApproximate
        val bitrateKbps = fmt.tbr.toDouble()
        if (bitrateKbps > 0.0 && durationSec > 0) {
            return ((bitrateKbps * 1000.0 / 8.0) * durationSec).roundToLong()
        }
        return 0L
    }

    fun formatBytesHuman(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format("%.1f GB", mb / 1024.0)
        } else {
            String.format("%.1f MB", mb.coerceAtLeast(0.1))
        }
    }

    fun formatDuration(seconds: Int): String {
        if (seconds <= 0) return ""
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) {
            String.format("%d:%02d:%02d", h, m, s)
        } else {
            String.format("%d:%02d", m, s)
        }
    }

    fun isYouTubeUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("youtube.com") || lower.contains("youtu.be")
    }

    fun isPlaylistUrl(url: String): Boolean {
        val lower = url.lowercase()
        return (lower.contains("list=") && !lower.contains("watch?v=") || lower.contains("/playlist?") || lower.contains("/playlist/")) ||
            (lower.contains("youtube.com") && lower.contains("list="))
    }

    fun isHttpUrl(input: String): Boolean {
        val trimmed = input.trim()
        return trimmed.startsWith("http://", true) ||
            trimmed.startsWith("https://", true) ||
            trimmed.contains("youtube.com/", true) ||
            trimmed.contains("youtu.be/", true)
    }
}
