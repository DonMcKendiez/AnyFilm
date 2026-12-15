package com.example.lyrics

import android.content.Context
import android.util.Log
import com.example.data.local.CachedLyricsEntity
import com.example.data.local.MovieDatabase
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private const val TAG = "LyricsRepository"
private const val PRIMARY_AI_TIMEOUT_MS = 25_000L
private const val FALLBACK_AI_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

sealed interface LyricsUiState {
    data object Idle : LyricsUiState
    data class Loading(val stepMessage: String = "Searching synced lyrics...") : LyricsUiState
    data class Success(val result: SyncedLyricsResult) : LyricsUiState
    data class Empty(val message: String) : LyricsUiState
    data class Error(val message: String) : LyricsUiState
}

class LyricsRepository(private val context: Context) {

    private val dao by lazy { MovieDatabase.getDatabase(context).movieDao() }

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private fun createAiModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryAiModel by lazy {
        createAiModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackAiModel by lazy {
        createAiModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runAiWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_AI_TIMEOUT_MS) { block(primaryAiModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary Gemini lyrics call timed out, falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary Gemini hit transient error, falling back", e)
        }
        return withTimeout(FALLBACK_AI_TIMEOUT_MS) { block(fallbackAiModel) }
    }

    /**
     * Multi-tier lookup:
     * 1. Sidecar .lrc file & Room cache
     * 2. Online LRCLIB + Lyrics.ovh APIs
     */
    suspend fun loadLyrics(
        mediaUri: String,
        title: String,
        artist: String,
        durationMs: Long,
        localPath: String? = null,
        forceRefreshOnline: Boolean = false
    ): LyricsUiState = withContext(Dispatchers.IO) {
        if (!forceRefreshOnline) {
            // Tier 1a: Local .lrc sidecar file
            if (!localPath.isNullOrBlank()) {
                val audioFile = File(localPath)
                val lrcFile = File(audioFile.parentFile, "${audioFile.nameWithoutExtension}.lrc")
                if (lrcFile.exists() && lrcFile.canRead()) {
                    val raw = runCatching { lrcFile.readText() }.getOrNull().orEmpty()
                    val parsed = LrcParser.parseLrc(raw)
                    if (parsed.isNotEmpty()) {
                        return@withContext LyricsUiState.Success(
                            SyncedLyricsResult(
                                title = title,
                                artist = artist,
                                lines = parsed,
                                source = "Local .lrc",
                                isSynced = true,
                                rawLrc = raw
                            )
                        )
                    }
                }
            }

            // Tier 1b: Room Cache
            val cached = runCatching { dao.getCachedLyrics(mediaUri) }.getOrNull()
            if (cached != null && cached.lrcContent.isNotBlank()) {
                val parsed = LrcParser.parseLrc(cached.lrcContent)
                if (parsed.isNotEmpty()) {
                    return@withContext LyricsUiState.Success(
                        SyncedLyricsResult(
                            title = cached.title.ifBlank { title },
                            artist = cached.artist.ifBlank { artist },
                            lines = parsed,
                            source = cached.source,
                            isSynced = parsed.any { it.timestampMs > 0L },
                            rawLrc = cached.lrcContent
                        )
                    )
                }
            }
        }

        // Tier 2a: LRCLIB online synced lyrics API
        val cleanTitle = cleanTrackMetadata(title)
        val cleanArtist = cleanTrackMetadata(artist).takeUnless {
            it.equals("unknown", ignoreCase = true) || it.equals("<unknown>", ignoreCase = true)
        }.orEmpty()

        val lrcLibResult = fetchFromLrcLib(cleanTitle, cleanArtist, durationMs)
        if (lrcLibResult != null) {
            saveToCache(mediaUri, lrcLibResult)
            return@withContext LyricsUiState.Success(lrcLibResult)
        }

        // Tier 2b: Lyrics.ovh plain lyrics fallback with duration estimation
        if (cleanArtist.isNotBlank() && cleanTitle.isNotBlank()) {
            val ovhResult = fetchFromLyricsOvh(cleanTitle, cleanArtist, durationMs)
            if (ovhResult != null) {
                saveToCache(mediaUri, ovhResult)
                return@withContext LyricsUiState.Success(ovhResult)
            }
        }

        LyricsUiState.Empty("No online lyrics matched \"$cleanTitle\". Generate AI synced lyrics or create an LRC file.")
    }

    /**
     * Tier 3: Firebase AI Logic Gemini synced .lrc generation.
     * Surfaces explicit failures to LyricsUiState.Error without mock fallbacks.
     */
    suspend fun generateWithAi(
        mediaUri: String,
        title: String,
        artist: String,
        durationMs: Long,
        userSeedText: String = ""
    ): LyricsUiState {
        val cleanTitle = cleanTrackMetadata(title)
        val cleanArtist = cleanTrackMetadata(artist)
        val durationSec = (durationMs / 1000L).coerceAtLeast(90L)

        val prompt = buildString {
            appendLine("Generate accurate time-synced LRC lyrics for this audio track.")
            appendLine("Track Title: $cleanTitle")
            if (cleanArtist.isNotBlank() && !cleanArtist.equals("unknown", ignoreCase = true)) {
                appendLine("Artist: $cleanArtist")
            }
            appendLine("Duration: $durationSec seconds.")
            if (userSeedText.isNotBlank()) {
                appendLine("Use/refine these recognized lyric lines and align timestamps cleanly:")
                appendLine(userSeedText)
            }
            appendLine("Output ONLY valid LRC format lines like [00:12.40]Line text here.")
            appendLine("Include [ti:$cleanTitle] and [ar:${cleanArtist.ifBlank { "Unknown" }}] tags at top.")
            appendLine("Ensure timestamps are monotonically increasing within 00:02.00 to ${LrcParser.formatTimestampTag(durationMs)}.")
            appendLine("Do not add markdown code blocks or explanations.")
        }

        return try {
            val generated = runAiWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val text = chunk.text
                    if (!text.isNullOrEmpty()) {
                        buffer.append(text)
                    }
                }
                buffer.toString()
            }

            if (generated.isBlank()) {
                return LyricsUiState.Error("Gemini AI returned empty lyrics.")
            }

            val parsed = LrcParser.parseLrc(generated).ifEmpty {
                LrcParser.estimateSyncedFromPlainText(generated, durationMs)
            }
            if (parsed.isEmpty()) {
                return LyricsUiState.Error("Could not parse generated LRC lyrics.")
            }

            val rawLrc = LrcParser.serializeLrc(parsed, cleanTitle, cleanArtist)
            val result = SyncedLyricsResult(
                title = cleanTitle,
                artist = cleanArtist,
                lines = parsed,
                source = "Gemini AI Sync",
                isSynced = true,
                rawLrc = rawLrc
            )
            withContext(Dispatchers.IO) {
                saveToCache(mediaUri, result)
            }
            LyricsUiState.Success(result)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI lyrics generation timed out", e)
            LyricsUiState.Error("AI lyrics generation timed out. Please try again.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI lyrics generation failed", e)
            LyricsUiState.Error(e.localizedMessage ?: "AI lyrics generation failed.")
        }
    }

    suspend fun saveManualLyrics(
        mediaUri: String,
        title: String,
        artist: String,
        lines: List<LyricLine>,
        localPath: String? = null
    ): SyncedLyricsResult = withContext(Dispatchers.IO) {
        val rawLrc = LrcParser.serializeLrc(lines, title, artist)
        val result = SyncedLyricsResult(
            title = title,
            artist = artist,
            lines = lines.sortedBy { it.timestampMs },
            source = "Manual LRC",
            isSynced = true,
            rawLrc = rawLrc
        )
        saveToCache(mediaUri, result)
        if (!localPath.isNullOrBlank()) {
            runCatching {
                val audioFile = File(localPath)
                if (audioFile.parentFile?.canWrite() == true) {
                    val lrcFile = File(audioFile.parentFile, "${audioFile.nameWithoutExtension}.lrc")
                    lrcFile.writeText(rawLrc)
                }
            }
        }
        result
    }

    private suspend fun saveToCache(mediaUri: String, result: SyncedLyricsResult) {
        runCatching {
            dao.upsertCachedLyrics(
                CachedLyricsEntity(
                    trackKey = mediaUri,
                    title = result.title,
                    artist = result.artist,
                    lrcContent = result.rawLrc,
                    plainContent = result.lines.joinToString("\n") { it.text },
                    source = result.source
                )
            )
        }
    }

    private fun fetchFromLrcLib(title: String, artist: String, durationMs: Long): SyncedLyricsResult? {
        if (title.isBlank()) return null
        return runCatching {
            val encodedTrack = URLEncoder.encode(title, "UTF-8")
            val encodedArtist = URLEncoder.encode(artist, "UTF-8")
            val durationSec = (durationMs / 1000L).coerceAtLeast(0L)

            val url = if (artist.isNotBlank() && durationSec > 0L) {
                "https://lrclib.net/api/get?track_name=$encodedTrack&artist_name=$encodedArtist&duration=$durationSec"
            } else {
                val q = URLEncoder.encode("$artist $title".trim(), "UTF-8")
                "https://lrclib.net/api/search?q=$q"
            }

            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "DMXplay/4.8 (https://dmxplay.site)")
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@use null

                val obj = if (body.trimStart().startsWith("[")) {
                    val arr = JSONArray(body)
                    if (arr.length() == 0) return@use null
                    // Prefer item with syncedLyrics
                    (0 until arr.length())
                        .map { arr.getJSONObject(it) }
                        .firstOrNull { !it.optString("syncedLyrics").isNullOrBlank() }
                        ?: arr.getJSONObject(0)
                } else {
                    JSONObject(body)
                }

                val synced = obj.optString("syncedLyrics", "").trim()
                val plain = obj.optString("plainLyrics", "").trim()
                val foundTitle = obj.optString("trackName", title).ifBlank { title }
                val foundArtist = obj.optString("artistName", artist).ifBlank { artist }

                if (synced.isNotBlank()) {
                    val lines = LrcParser.parseLrc(synced)
                    if (lines.isNotEmpty()) {
                        return@use SyncedLyricsResult(
                            title = foundTitle,
                            artist = foundArtist,
                            lines = lines,
                            source = "LRCLIB Synced",
                            isSynced = true,
                            rawLrc = synced
                        )
                    }
                }
                if (plain.isNotBlank()) {
                    val estimated = LrcParser.estimateSyncedFromPlainText(plain, durationMs)
                    if (estimated.isNotEmpty()) {
                        return@use SyncedLyricsResult(
                            title = foundTitle,
                            artist = foundArtist,
                            lines = estimated,
                            source = "LRCLIB Auto-Timed",
                            isSynced = false,
                            rawLrc = LrcParser.serializeLrc(estimated, foundTitle, foundArtist)
                        )
                    }
                }
                null
            }
        }.getOrNull()
    }

    private fun fetchFromLyricsOvh(title: String, artist: String, durationMs: Long): SyncedLyricsResult? {
        return runCatching {
            val encArtist = URLEncoder.encode(artist, "UTF-8").replace("+", "%20")
            val encTitle = URLEncoder.encode(title, "UTF-8").replace("+", "%20")
            val req = Request.Builder()
                .url("https://api.lyrics.ovh/v1/$encArtist/$encTitle")
                .header("User-Agent", "DMXplay/4.8")
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                val json = JSONObject(body)
                val lyrics = json.optString("lyrics", "").trim()
                if (lyrics.isBlank()) return@use null
                val lines = LrcParser.estimateSyncedFromPlainText(lyrics, durationMs)
                if (lines.isEmpty()) return@use null
                SyncedLyricsResult(
                    title = title,
                    artist = artist,
                    lines = lines,
                    source = "Lyrics.ovh Auto-Timed",
                    isSynced = false,
                    rawLrc = LrcParser.serializeLrc(lines, title, artist)
                )
            }
        }.getOrNull()
    }

    private fun cleanTrackMetadata(raw: String): String {
        return raw
            .replace(Regex("""\.(mp3|m4a|flac|wav|ogg|aac|opus|mp4|mkv)$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\[(.*?)]|\((official|lyrics|audio|video|hd|4k|visualizer).*?\)""", RegexOption.IGNORE_CASE), "")
            .replace("_", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
