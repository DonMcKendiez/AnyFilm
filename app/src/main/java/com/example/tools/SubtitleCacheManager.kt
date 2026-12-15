package com.example.tools

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.data.model.SubtitleItem
import com.example.data.network.AppDohDns
import com.example.ui.screens.mapLanguageCodeToName
import com.example.util.OpenSubtitlesHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

data class CachedSubtitleTrack(
    val file: File,
    val languageCode: String,
    val displayLabel: String,
    val format: String = "srt",
    val sourceTag: String = "cache"
) {
    fun toUriString(): String = Uri.fromFile(file).toString()
}

/**
 * Ephemeral subtitle resolver & cache manager for online streaming and offline fallback downloads.
 * - Online streaming: Downloads matched English + device language (.srt / .vtt) into
 *   cacheDir/stream_subs/<sessionId>/ and deletes the entire session directory immediately
 *   when playback completes (STATE_ENDED) or the player exits (onDispose).
 * - Offline downloads: Resolves missing English + device language tracks via OpenSubtitles
 *   so downloaded movies & episodes keep subtitles locally beside the media file.
 */
object SubtitleCacheManager {

    private const val TAG = "SubtitleCacheManager"
    private const val CACHE_SUBDIR = "stream_subs"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(AppDohDns)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun getDeviceLanguageCode(): String {
        val lang = Locale.getDefault().language.lowercase().trim()
        return if (lang.length in 2..3 && lang != "und") lang else "en"
    }

    fun getPreferredLanguages(): List<String> {
        val dev = getDeviceLanguageCode()
        return listOf("en", dev).distinct()
    }

    fun getSessionCacheDir(context: Context, sessionId: String): File {
        val safeId = sessionId.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(64).ifBlank { "default" }
        return File(File(context.cacheDir, CACHE_SUBDIR), safeId)
    }

    /**
     * Immediately deletes the ephemeral subtitle cache directory for a finished/closed streaming session.
     */
    fun clearSessionSubtitles(context: Context, sessionId: String) {
        runCatching {
            val dir = getSessionCacheDir(context, sessionId)
            if (dir.exists()) {
                dir.deleteRecursively()
                Log.d(TAG, "Deleted ephemeral subtitle cache for session=$sessionId")
            }
        }
    }

    /**
     * Sweeps any leftover temporary streaming subtitle directories on app startup or cleanup.
     */
    fun purgeAllStreamSubtitleCaches(context: Context) {
        runCatching {
            val root = File(context.cacheDir, CACHE_SUBDIR)
            if (root.exists()) {
                root.deleteRecursively()
            }
        }
    }

    /**
     * Resolves and downloads subtitles for an active online stream session into cacheDir/stream_subs/<sessionId>.
     * Prioritizes English + device locale language from [providerSubs], falling back to OpenSubtitlesHelper
     * whenever either language is missing.
     */
    suspend fun resolveAndCacheStreamingSubtitles(
        context: Context,
        sessionId: String,
        title: String,
        isTvShow: Boolean,
        season: Int?,
        episode: Int?,
        providerSubs: List<SubtitleItem>
    ): List<CachedSubtitleTrack> = withContext(Dispatchers.IO) {
        val sessionDir = getSessionCacheDir(context, sessionId).apply { if (!exists()) mkdirs() }
        val results = mutableListOf<CachedSubtitleTrack>()
        val seenLangLabels = mutableSetOf<String>()
        val preferredCodes = getPreferredLanguages()

        // 1. Prioritize provider subtitles (English + device language first, then top extras)
        val sortedProviderSubs = providerSubs
            .filter { it.url.isNotBlank() && !it.url.startsWith("hls_text:") }
            .sortedByDescending { sub ->
                val l = sub.language.lowercase()
                when {
                    l.startsWith("en") || l.contains("english") -> 3
                    preferredCodes.any { code -> l.startsWith(code) } -> 2
                    else -> 1
                }
            }
            .take(8)

        for (sub in sortedProviderSubs) {
            val label = mapLanguageCodeToName(sub.language.ifBlank { "Subtitle" })
            val normKey = label.lowercase()
            if (!seenLangLabels.add(normKey)) continue

            val ext = if (sub.url.contains(".vtt", true) || sub.format.equals("vtt", true)) "vtt" else "srt"
            val langCode = normalizeLangCode(sub.language)
            val safeName = label.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val targetFile = File(sessionDir, "${safeName}_$langCode.$ext")
            val downloaded = downloadUrlToFile(sub.url, targetFile)
            if (downloaded) {
                results.add(
                    CachedSubtitleTrack(
                        file = targetFile,
                        languageCode = langCode,
                        displayLabel = label,
                        format = ext,
                        sourceTag = "provider"
                    )
                )
            }
        }

        // 2. Fallback to OpenSubtitles for English and device language if still missing
        for (langCode in preferredCodes) {
            val expectedName = mapLanguageCodeToName(langCode)
            val alreadyPresent = results.any {
                it.languageCode.equals(langCode, true) ||
                    it.displayLabel.contains(expectedName, true)
            }
            if (alreadyPresent) continue

            val osRes = runCatching {
                OpenSubtitlesHelper.fetchSubtitle(
                    client = client,
                    title = title,
                    isMovie = !isTvShow,
                    season = if (isTvShow) (season ?: 1) else null,
                    episode = if (isTvShow) (episode ?: 1) else null,
                    language = langCode
                )
            }.getOrNull()

            if (osRes != null && osRes.url.isNotBlank()) {
                val safeName = expectedName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val targetFile = File(sessionDir, "${safeName}_os_$langCode.${osRes.format}")
                if (downloadUrlToFile(osRes.url, targetFile)) {
                    results.add(
                        CachedSubtitleTrack(
                            file = targetFile,
                            languageCode = langCode,
                            displayLabel = osRes.languageName,
                            format = osRes.format,
                            sourceTag = "opensubtitles"
                        )
                    )
                }
            }
        }

        results
    }

    /**
     * Fetches subtitles on demand from the player's CC -> Download Subtitles drawer.
     * Supports English + device language and stores tracks in [sessionDir] so they clean up on exit.
     */
    suspend fun fetchSubtitleTrackOnDemand(
        context: Context,
        sessionId: String,
        title: String,
        isTvShow: Boolean,
        season: Int?,
        episode: Int?,
        languageCode: String
    ): CachedSubtitleTrack? = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext null
        val sessionDir = getSessionCacheDir(context, sessionId).apply { if (!exists()) mkdirs() }
        val lang = languageCode.lowercase().ifBlank { getDeviceLanguageCode() }
        val osRes = runCatching {
            OpenSubtitlesHelper.fetchSubtitle(
                client = client,
                title = title,
                isMovie = !isTvShow,
                season = if (isTvShow) (season ?: 1) else null,
                episode = if (isTvShow) (episode ?: 1) else null,
                language = lang
            )
        }.getOrNull() ?: return@withContext null

        val label = osRes.languageName.ifBlank { mapLanguageCodeToName(lang) }
        val safeName = label.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val outFile = File(sessionDir, "${safeName}_manual_$lang.${osRes.format}")
        if (!downloadUrlToFile(osRes.url, outFile)) return@withContext null

        CachedSubtitleTrack(
            file = outFile,
            languageCode = lang,
            displayLabel = label,
            format = osRes.format,
            sourceTag = "opensubtitles"
        )
    }

    /**
     * Used during offline Movie / Episode downloads to merge OpenSubtitles English + device language
     * when the primary provider returned partial or empty subtitle tracks.
     */
    suspend fun fetchOfflineFallbackSubtitles(
        title: String,
        isMovie: Boolean,
        season: Int?,
        episode: Int?,
        existingSubs: List<SubtitleItem>
    ): List<SubtitleItem> = withContext(Dispatchers.IO) {
        val merged = existingSubs.toMutableList()
        val preferredCodes = getPreferredLanguages()

        for (langCode in preferredCodes) {
            val langName = mapLanguageCodeToName(langCode)
            val hasLang = merged.any {
                val l = it.language.lowercase()
                l.startsWith(langCode) || l.contains(langName.lowercase())
            }
            if (!hasLang) {
                val osRes = runCatching {
                    OpenSubtitlesHelper.fetchSubtitle(
                        client = client,
                        title = title,
                        isMovie = isMovie,
                        season = if (!isMovie) (season ?: 1) else null,
                        episode = if (!isMovie) (episode ?: 1) else null,
                        language = langCode
                    )
                }.getOrNull()
                if (osRes != null && osRes.url.isNotBlank()) {
                    merged.add(
                        SubtitleItem(
                            language = osRes.languageName,
                            url = osRes.url,
                            format = osRes.format
                        )
                    )
                }
            }
        }
        merged
    }

    private fun downloadUrlToFile(url: String, target: File): Boolean {
        if (target.exists() && target.length() > 0L) return true
        return try {
            val referer = when {
                url.contains("anifam", true) -> "https://anifam.net/"
                url.contains("opensubtitles", true) -> "https://www.opensubtitles.com/"
                else -> "https://moviebox.ph/"
            }
            val req = Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
                )
                .header("Referer", referer)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return false
                val bytes = resp.body?.bytes() ?: return false
                if (bytes.isEmpty()) return false
                target.writeBytes(bytes)
                true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed downloading subtitle ($url): ${e.message}")
            false
        }
    }

    private fun normalizeLangCode(raw: String): String {
        val lower = raw.lowercase().trim()
        return when {
            lower.startsWith("en") || lower.contains("english") -> "en"
            lower.startsWith("es") || lower.contains("spanish") || lower.contains("español") -> "es"
            lower.startsWith("fr") || lower.contains("french") || lower.contains("français") -> "fr"
            lower.startsWith("pt") || lower.contains("portuguese") || lower.contains("português") -> "pt"
            lower.startsWith("hi") || lower.contains("hindi") -> "hi"
            lower.startsWith("ar") || lower.contains("arabic") -> "ar"
            lower.startsWith("de") || lower.contains("german") || lower.contains("deutsch") -> "de"
            lower.startsWith("id") || lower.contains("indonesian") -> "id"
            lower.startsWith("vi") || lower.contains("vietnamese") -> "vi"
            lower.startsWith("ru") || lower.contains("russian") -> "ru"
            lower.startsWith("ja") || lower.contains("japanese") -> "ja"
            lower.startsWith("ko") || lower.contains("korean") -> "ko"
            lower.startsWith("zh") || lower.contains("chinese") -> "zh"
            lower.length in 2..3 -> lower
            else -> "en"
        }
    }
}
