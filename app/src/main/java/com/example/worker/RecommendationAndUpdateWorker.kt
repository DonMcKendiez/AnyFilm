package com.example.worker

import android.content.Context
import android.os.Build
import android.util.Base64
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.HistoryEntity
import com.example.data.local.MovieDatabase
import com.example.data.model.MovieSubject
import com.example.data.network.AniFamRetrofitClient
import com.example.data.network.CastleNetworkClient
import com.example.data.network.MovieBoxDirectSearchClient
import com.example.data.network.MxPlayerNetworkClient
import com.example.data.network.TmdbOttService
import com.example.data.preferences.PreferencesManager
import com.example.util.AppNotificationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Calendar
import java.util.concurrent.TimeUnit

class RecommendationAndUpdateWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val TAG = "RecUpdateWorker"
        private const val LEGACY_UNIQUE_WORK_NAME = "anyfilm_periodic_notif_check"
        private const val UNIQUE_WORK_NAME = "anyfilm_periodic_notif_check_v2"
        private const val REC_COOLDOWN_MS = 3L * 60 * 60 * 1000 // every 3 hours
        private const val REC_JITTER_GRACE_MS = 15L * 60 * 1000 // tolerate WorkManager early execution

        fun schedule(context: Context, @Suppress("UNUSED_PARAMETER") history: List<HistoryEntity> = emptyList()) {
            val wm = WorkManager.getInstance(context)
            wm.cancelUniqueWork(LEGACY_UNIQUE_WORK_NAME)

            val prefs = PreferencesManager(context)
            val now = System.currentTimeMillis()
            val lastSent = prefs.lastRecommendationNotificationTime
            val initialDelayMinutes = if (lastSent <= 0L) {
                10L
            } else {
                val elapsed = (now - lastSent).coerceAtLeast(0L)
                val remaining = (REC_COOLDOWN_MS - elapsed).coerceAtLeast(10L * 60 * 1000L)
                TimeUnit.MILLISECONDS.toMinutes(remaining).coerceIn(10L, 180L)
            }

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<RecommendationAndUpdateWorker>(3, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setInitialDelay(initialDelayMinutes, TimeUnit.MINUTES)
                .build()

            wm.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (!AppNotificationHelper.hasNotificationPermission(applicationContext)) {
            return@withContext Result.success()
        }

        val prefs = PreferencesManager(applicationContext)

        if (prefs.notificationsUpdateEnabled) {
            checkAndNotifyAppUpdate(prefs)
        }

        if (prefs.notifyProgrammesEnabled || prefs.notifyUpcomingEnabled) {
            sweepDueScheduledReminders()
        }

        if (prefs.notificationsRecommendationsEnabled) {
            if (prefs.notifyUpcomingEnabled) {
                checkTrackedSeriesNewEpisodes(prefs)
            }
            val now = System.currentTimeMillis()
            if (now - prefs.lastRecommendationNotificationTime >= (REC_COOLDOWN_MS - REC_JITTER_GRACE_MS)) {
                checkAndNotifyNewRelease(prefs)
            }
        }

        Result.success()
    }

    private suspend fun sweepDueScheduledReminders() {
        try {
            val dao = MovieDatabase.getDatabase(applicationContext).movieDao()
            val now = System.currentTimeMillis()
            val window = now + 5L * 60 * 1000L
            val all = dao.getAllRemindersDirect()
            for (rem in all) {
                if (!rem.isTriggered && rem.triggerAtMs <= window) {
                    AppNotificationHelper.showScheduledReminderNotification(applicationContext, rem)
                    dao.markReminderTriggered(rem.id)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Scheduled reminder sweep failed: ${e.message}")
        }
    }

    private suspend fun checkTrackedSeriesNewEpisodes(prefs: PreferencesManager) {
        try {
            val dao = MovieDatabase.getDatabase(applicationContext).movieDao()
            val favorites = dao.getAllFavorites().first().filter { it.isTvShow }
            val trackedReminders = dao.getAllRemindersDirect().filter { it.reminderType == "TRACKED_SERIES" }
            val watchedSeries = (favorites.map { Triple(it.id, it.name, it.poster) } +
                trackedReminders.map { Triple(it.subjectId, it.title, it.posterOrLogoUrl) })
                .distinctBy { normalizeTitle(it.second) }
                .take(8)

            if (watchedSeries.isEmpty()) return
            val alreadyNotified = prefs.getNotifiedRecommendationIds()
            val now = System.currentTimeMillis()
            val dateFmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)

            for ((subjectId, seriesName, posterFallback) in watchedSeries) {
                val airInfo = TmdbOttService.fetchLatestSeriesEpisodeInfo(seriesName) ?: continue
                val epMarker = "ep_${normalizeTitle(airInfo.seriesTitle)}_S${airInfo.seasonNumber}_E${airInfo.episodeNumber}"
                if (epMarker in alreadyNotified) continue

                val airDateMs = try { dateFmt.parse(airInfo.airDate)?.time ?: 0L } catch (_: Exception) { 0L }
                val daysAgo = (now - airDateMs) / (24L * 3600 * 1000)
                if (airDateMs > 0L && daysAgo in 0..7) {
                    val epCode = "S${airInfo.seasonNumber.toString().padStart(2, '0')}E${airInfo.episodeNumber.toString().padStart(2, '0')}"
                    val sub = "$epCode${if (airInfo.episodeName.isNotBlank()) " • ${airInfo.episodeName}" else ""} is out now!"
                    AppNotificationHelper.showNewReleaseNotification(
                        context = applicationContext,
                        subjectId = subjectId,
                        title = "${airInfo.seriesTitle} ($epCode)",
                        subtitle = sub,
                        posterUrl = airInfo.posterUrl.ifBlank { posterFallback },
                        isTvShow = true,
                        provider = prefs.activeProvider,
                        badgeHeader = "New Episode Out"
                    )
                    prefs.addNotifiedRecommendationId(epMarker)
                    break
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Tracked series episode check failed: ${e.message}")
        }
    }

    private fun isVersionStringGreater(remote: String, local: String): Boolean {
        if (remote.isBlank() || local.isBlank()) return false
        val rParts = remote.split(".").mapNotNull { it.filter { ch -> ch.isDigit() }.toIntOrNull() }
        val lParts = local.split(".").mapNotNull { it.filter { ch -> ch.isDigit() }.toIntOrNull() }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val rVal = rParts.getOrElse(i) { 0 }
            val lVal = lParts.getOrElse(i) { 0 }
            if (rVal > lVal) return true
            if (rVal < lVal) return false
        }
        return false
    }

    private fun checkAndNotifyAppUpdate(prefs: PreferencesManager) {
        try {
            val client = OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build()

            val pInfo = applicationContext.packageManager.getPackageInfo(applicationContext.packageName, 0)
            val currentVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode
            }
            val currentVersionName = pInfo.versionName ?: "2.0"

            // 1. Check official GitHub Releases API first (DonMcKendiez/AnyFilm)
            try {
                val ghReq = Request.Builder()
                    .url("https://api.github.com/repos/DonMcKendiez/AnyFilm/releases/latest")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "DMXplayPlusApp")
                    .build()
                client.newCall(ghReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val raw = resp.body?.string()
                        if (!raw.isNullOrBlank()) {
                            val ghJson = JSONObject(raw)
                            val tag = ghJson.optString("tag_name", "").trim()
                            val cleanVersion = tag.removePrefix("v").removePrefix("V").trim()
                            val changelog = ghJson.optString("body", "").trim()
                            val assets = ghJson.optJSONArray("assets")
                            var apkDownloadUrl = ""
                            if (assets != null) {
                                for (i in 0 until assets.length()) {
                                    val asset = assets.getJSONObject(i)
                                    val dl = asset.optString("browser_download_url", "")
                                    if (dl.endsWith(".apk", ignoreCase = true)) {
                                        apkDownloadUrl = dl
                                        break
                                    }
                                }
                            }
                            if (apkDownloadUrl.isBlank()) {
                                apkDownloadUrl = ghJson.optString("html_url", "")
                            }
                            val derivedCode = cleanVersion.filter { it.isDigit() }.toIntOrNull() ?: 0
                            if (isVersionStringGreater(cleanVersion, currentVersionName) &&
                                apkDownloadUrl.isNotBlank() &&
                                derivedCode != prefs.lastNotifiedUpdateVersionCode
                            ) {
                                AppNotificationHelper.showAppUpdateNotification(
                                    context = applicationContext,
                                    versionName = if (tag.isNotBlank()) tag else cleanVersion,
                                    changelog = changelog
                                )
                                if (derivedCode > 0) prefs.lastNotifiedUpdateVersionCode = derivedCode
                                return
                            }
                        }
                    }
                }
            } catch (_: Exception) {}

            // 2. Fallback to version.json endpoints
            val endpoints = listOf(
                String(Base64.decode("aHR0cHM6Ly9jZG4uanNkZWxpdnIubmV0L2doL3NvbG8xMjM0NTY4OS9BbnlGaWxtQG1haW4vdmVyc2lvbi5qc29u", Base64.DEFAULT), Charsets.UTF_8).trim(),
                String(Base64.decode("aHR0cHM6Ly9yYXcuZ2l0aHVidXNlcmNvbnRlbnQuY29tL3NvbG8xMjM0NTY4OS9BbnlGaWxtL21haW4vdmVyc2lvbi5qc29u", Base64.DEFAULT), Charsets.UTF_8).trim()
            )

            var bodyString: String? = null
            for (url in endpoints) {
                try {
                    val finalUrl = if (url.contains("jsdelivr")) "$url?t=${System.currentTimeMillis()}" else url
                    val req = Request.Builder()
                        .url(finalUrl)
                        .header("User-Agent", "DMXplayPlusApp")
                        .header("Cache-Control", "no-cache")
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            bodyString = resp.body?.string()
                        }
                    }
                    if (!bodyString.isNullOrBlank()) break
                } catch (_: Exception) {}
            }

            if (bodyString.isNullOrBlank()) return
            val json = JSONObject(bodyString!!)
            val remoteVersionName = json.optString("versionName", "").trim()
            val remoteVersionCode = json.optInt("versionCode", 0)
            val changelog = json.optString("changelog", "").trim()
            val downloadUrl = json.optString("downloadUrl", "").trim()

            if ((remoteVersionCode > currentVersionCode || isVersionStringGreater(remoteVersionName, currentVersionName)) &&
                downloadUrl.isNotEmpty() &&
                remoteVersionCode > prefs.lastNotifiedUpdateVersionCode
            ) {
                AppNotificationHelper.showAppUpdateNotification(
                    context = applicationContext,
                    versionName = remoteVersionName.ifBlank { remoteVersionCode.toString() },
                    changelog = changelog
                )
                prefs.lastNotifiedUpdateVersionCode = remoteVersionCode
            }
        } catch (e: Exception) {
            Log.w(TAG, "Background update check failed: ${e.message}")
        }
    }

    private suspend fun checkAndNotifyNewRelease(prefs: PreferencesManager) {
        try {
            val dao = MovieDatabase.getDatabase(applicationContext).movieDao()
            val history = dao.getAllHistoryDirect()

            // Filter out dropped titles (<10% watched) and weight by completion + recency
            val now = System.currentTimeMillis()
            val fourteenDaysMs = 14L * 24 * 60 * 60 * 1000
            val meaningfulHistory = history.filter { item ->
                item.totalTime <= 0L || (item.seeTime.toFloat() / item.totalTime.toFloat()) >= 0.10f
            }

            var animeScore = 0.0
            var tvScore = 0.0
            var movieScore = 0.0

            for (item in meaningfulHistory) {
                val completion = if (item.totalTime > 0L) (item.seeTime.toFloat() / item.totalTime.toFloat()) else 0.5f
                val completionWeight = if (completion >= 0.70f) 2.0 else 1.0
                val recencyWeight = if (now - item.timestamp <= fourteenDaysMs) 1.5 else 1.0
                val weight = completionWeight * recencyWeight

                when {
                    item.subjectId.startsWith("anifam_") -> animeScore += weight
                    item.isTvShow -> tvScore += weight
                    else -> movieScore += weight
                }
            }

            val preferAnime = animeScore > tvScore && animeScore > movieScore
            val preferTv = preferAnime || (tvScore > movieScore)

            // Extract top genres & language from up to 3 recent meaningful titles
            val genreCounts = mutableMapOf<Int, Int>()
            val langCounts = mutableMapOf<String, Int>()
            val distinctTitles = meaningfulHistory.distinctBy { it.subjectId }.take(3)
            for (item in distinctTitles) {
                val (genres, lang) = TmdbOttService.fetchTitleMetadata(item.name, item.isTvShow)
                for (g in genres) {
                    genreCounts[g] = (genreCounts[g] ?: 0) + 1
                }
                if (!lang.isNullOrBlank() && lang != "en") {
                    langCounts[lang] = (langCounts[lang] ?: 0) + 1
                }
            }

            val topGenres = genreCounts.entries.sortedByDescending { it.value }.map { it.key }.take(2)
            val topLang = langCounts.entries.maxByOrNull { it.value }?.key

            val candidates = TmdbOttService.discoverRecentReleases(
                isTv = preferTv,
                genreIds = topGenres,
                language = topLang,
                isAnime = preferAnime
            )
            if (candidates.isEmpty()) return

            val watchedNames = history.map { normalizeTitle(it.name) }.toSet()
            val alreadyNotified = prefs.getNotifiedRecommendationIds()

            // Check top 12 TMDB candidates for actual streamable availability across providers
            for (candidate in candidates.take(12)) {
                val norm = normalizeTitle(candidate.name)
                if (norm.isBlank() || norm in watchedNames || candidate.id in alreadyNotified || norm in alreadyNotified) {
                    continue
                }

                val match = findAvailableProviderMatch(prefs, candidate, preferAnime)
                if (match != null) {
                    val (provider, matchedSubject) = match
                    val subtitle = buildString {
                        if (!candidate.rating.isNullOrBlank()) append("★ ${candidate.rating} • ")
                        append(
                            when (provider) {
                                PreferencesManager.PROVIDER_ANIFAM -> "New Anime on AniFam"
                                PreferencesManager.PROVIDER_CASTLE -> "Now streaming on Castle"
                                PreferencesManager.PROVIDER_MXPLAYER -> "Now streaming on MX Player"
                                else -> "Now streaming on MovieBox"
                            }
                        )
                    }
                    AppNotificationHelper.showNewReleaseNotification(
                        context = applicationContext,
                        subjectId = matchedSubject.id,
                        title = candidate.name,
                        subtitle = subtitle,
                        posterUrl = candidate.poster.ifBlank { matchedSubject.poster },
                        isTvShow = candidate.isTvShow,
                        provider = provider
                    )
                    prefs.addNotifiedRecommendationId(candidate.id)
                    prefs.addNotifiedRecommendationId(norm)
                    prefs.lastRecommendationNotificationTime = now
                    break
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Background recommendation check failed: ${e.message}")
        }
    }

    private suspend fun findAvailableProviderMatch(
        prefs: PreferencesManager,
        candidate: MovieSubject,
        preferAnime: Boolean
    ): Pair<String, MovieSubject>? {
        val isIndia = try {
            com.example.util.GeoLocationDetector.detectCountryIso(applicationContext).equals("IN", ignoreCase = true)
        } catch (_: Exception) {
            true
        }
        val baseOrder = if (preferAnime) {
            listOf(PreferencesManager.PROVIDER_ANIFAM, PreferencesManager.PROVIDER_MOVIEBOX, PreferencesManager.PROVIDER_CASTLE, PreferencesManager.PROVIDER_MXPLAYER)
        } else {
            listOf(PreferencesManager.PROVIDER_MOVIEBOX, PreferencesManager.PROVIDER_CASTLE, PreferencesManager.PROVIDER_MXPLAYER, PreferencesManager.PROVIDER_ANIFAM)
        }
        val providerOrder = if (isIndia) baseOrder else baseOrder.filter { it != PreferencesManager.PROVIDER_MXPLAYER }

        val normTarget = normalizeTitle(candidate.name)

        for (provider in providerOrder) {
            try {
                when (provider) {
                    PreferencesManager.PROVIDER_MOVIEBOX -> {
                        val mbMatch = MovieBoxDirectSearchClient.searchFirstMatch(
                            context = applicationContext,
                            query = candidate.name,
                            isTvShow = candidate.isTvShow
                        )
                        if (mbMatch != null) return Pair(PreferencesManager.PROVIDER_MOVIEBOX, mbMatch)
                    }
                    PreferencesManager.PROVIDER_CASTLE -> {
                        val castleResults = CastleNetworkClient.search(candidate.name, 1)
                        val matched = castleResults.firstOrNull {
                            val n = normalizeTitle(it.name)
                            n == normTarget || n.contains(normTarget) || normTarget.contains(n)
                        }
                        if (matched != null) return Pair(PreferencesManager.PROVIDER_CASTLE, matched)
                    }
                    PreferencesManager.PROVIDER_MXPLAYER -> {
                        val mxResults = MxPlayerNetworkClient.search(candidate.name)
                        val matched = mxResults.firstOrNull {
                            val n = normalizeTitle(it.name)
                            n == normTarget || n.contains(normTarget) || normTarget.contains(n)
                        }
                        if (matched != null) return Pair(PreferencesManager.PROVIDER_MXPLAYER, matched)
                    }
                    PreferencesManager.PROVIDER_ANIFAM -> {
                        if (!preferAnime && !candidate.isTvShow) continue
                        val resp = AniFamRetrofitClient.getApi(prefs).search(candidate.name, 1)
                        val matchedItem = resp.data.firstOrNull { item ->
                            val itemTitle = item.title ?: item.name ?: ""
                            val n = normalizeTitle(itemTitle)
                            n.isNotEmpty() && (n == normTarget || n.contains(normTarget) || normTarget.contains(n))
                        }
                        if (matchedItem != null) {
                            return Pair(
                                PreferencesManager.PROVIDER_ANIFAM,
                                MovieSubject(
                                    id = "anifam_${matchedItem.id}",
                                    name = matchedItem.title ?: matchedItem.name ?: candidate.name,
                                    poster = matchedItem.poster ?: "",
                                    isTvShow = true
                                )
                            )
                        }
                    }
                }
            } catch (_: Exception) {}
        }
        return null
    }

    private fun normalizeTitle(title: String): String {
        return title.lowercase().replace(Regex("[^a-z0-9]"), "")
    }
}
