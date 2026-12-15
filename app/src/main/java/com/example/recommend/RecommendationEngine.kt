package com.example.recommend

import com.example.data.local.FavoriteEntity
import com.example.data.local.HistoryEntity
import com.example.data.local.UserInteractionEntity
import com.example.data.model.MovieSubject
import kotlin.math.exp
import kotlin.math.ln

/**
 * Multi-factor TikTok-style recommendation engine:
 * - Captures implicit & explicit engagement signals (completions, replays, favorites,
 *   trailer dwell >= 5s, actor taps, reminders, and negative quick-skips)
 * - Decays older interactions exponentially with a 14-day half-life
 * - Blends ~80% personalized taste affinity with ~20% diverse novelty discovery
 */
object RecommendationEngine {

    const val ACTION_COMPLETE = "COMPLETE"
    const val ACTION_REPLAY = "REPLAY"
    const val ACTION_LIKE = "LIKE"
    const val ACTION_REMIND = "REMIND"
    const val ACTION_TRAILER_DWELL = "TRAILER_DWELL"
    const val ACTION_ACTOR_TAP = "ACTOR_TAP"
    const val ACTION_SKIP = "SKIP"

    private const val HALF_LIFE_DAYS = 14.0

    data class TasteDnaSummary(
        val topGenres: List<Pair<String, Int>>,
        val preferredFormat: String,
        val movieAffinityPct: Int,
        val seriesAffinityPct: Int,
        val animeAffinityPct: Int,
        val totalSignals: Int
    )

    private val genreNames = mapOf(
        28 to "Action",
        12 to "Adventure",
        16 to "Animation",
        35 to "Comedy",
        80 to "Crime",
        99 to "Documentary",
        18 to "Drama",
        10751 to "Family",
        14 to "Fantasy",
        36 to "History",
        27 to "Horror",
        10402 to "Music",
        9648 to "Mystery",
        10749 to "Romance",
        878 to "Sci-Fi",
        53 to "Thriller",
        10752 to "War",
        37 to "Western",
        10759 to "Action & Adventure",
        10765 to "Sci-Fi & Fantasy"
    )

    private val genreNameToId = genreNames.entries.associate { it.value.lowercase() to it.key }

    fun weightForAction(action: String): Double = when (action) {
        ACTION_REPLAY -> 6.0
        ACTION_COMPLETE -> 5.0
        ACTION_LIKE -> 4.0
        ACTION_REMIND -> 4.0
        ACTION_TRAILER_DWELL -> 3.0
        ACTION_ACTOR_TAP -> 2.0
        ACTION_SKIP -> -3.0
        else -> 1.0
    }

    private fun decayFactor(timestampMs: Long, nowMs: Long): Double {
        val ageDays = ((nowMs - timestampMs).coerceAtLeast(0L)).toDouble() / (24.0 * 3600.0 * 1000.0)
        return exp(-ageDays * ln(2.0) / HALF_LIFE_DAYS)
    }

    data class TasteVector(
        val mediaWeights: Map<String, Double>,
        val genreWeights: Map<Int, Double>,
        val actorWeights: Map<String, Double>,
        val skippedIds: Set<String>
    )

    fun buildTasteVector(
        interactions: List<UserInteractionEntity>,
        history: List<HistoryEntity>,
        favorites: List<FavoriteEntity>,
        nowMs: Long = System.currentTimeMillis()
    ): TasteVector {
        val mediaWeights = mutableMapOf("MOVIE" to 1.0, "SERIES" to 1.0, "ANIME" to 0.5)
        val genreWeights = mutableMapOf<Int, Double>()
        val actorWeights = mutableMapOf<String, Double>()
        val skippedIds = mutableSetOf<String>()

        for (inter in interactions) {
            val base = weightForAction(inter.signalType)
            val decayed = base * decayFactor(inter.timestampMs, nowMs)
            mediaWeights[inter.mediaType] = (mediaWeights[inter.mediaType] ?: 0.0) + decayed
            if (inter.signalType == ACTION_SKIP && (nowMs - inter.timestampMs) < 7L * 24 * 3600 * 1000) {
                skippedIds.add(inter.subjectId)
            }
            inter.genreIdsCsv.split(",").mapNotNull { it.trim().toIntOrNull() }.forEach { gid ->
                genreWeights[gid] = (genreWeights[gid] ?: 0.0) + decayed
            }
            inter.actorIdsCsv.split(",")
                .map { it.trim().lowercase() }
                .filter { it.isNotBlank() }
                .forEach { key ->
                    actorWeights[key] = (actorWeights[key] ?: 0.0) + decayed
                }
        }

        // Reinforce from durable watch history and favorites
        for (h in history.take(40)) {
            val pct = if (h.totalTime > 0L) h.seeTime.toFloat() / h.totalTime.toFloat() else 0.4f
            val mediaKey = when {
                h.subjectId.startsWith("anifam_") -> "ANIME"
                h.isTvShow -> "SERIES"
                else -> "MOVIE"
            }
            val score = when {
                pct >= 0.75f -> 3.5
                pct >= 0.25f -> 1.5
                pct < 0.12f && h.totalTime > 120_000L -> -1.5
                else -> 0.5
            } * decayFactor(h.timestamp, nowMs)
            mediaWeights[mediaKey] = (mediaWeights[mediaKey] ?: 0.0) + score
        }

        for (fav in favorites.take(30)) {
            val mediaKey = when {
                fav.id.startsWith("anifam_") -> "ANIME"
                fav.isTvShow -> "SERIES"
                else -> "MOVIE"
            }
            mediaWeights[mediaKey] = (mediaWeights[mediaKey] ?: 0.0) + 2.8 * decayFactor(fav.addedAt, nowMs)
        }

        return TasteVector(mediaWeights, genreWeights, actorWeights, skippedIds)
    }

    data class RankedSubject(
        val subject: MovieSubject,
        val matchPercent: Int,
        val reasonBadge: String
    )

    fun rankCandidates(
        candidates: List<MovieSubject>,
        interactions: List<UserInteractionEntity>,
        history: List<HistoryEntity>,
        favorites: List<FavoriteEntity>,
        excludeWatched: Boolean = false
    ): List<RankedSubject> {
        if (candidates.isEmpty()) return emptyList()
        val vector = buildTasteVector(interactions, history, favorites)
        val watchedNames = history.map { it.name.lowercase().trim() }.toSet()
        val favIds = favorites.map { it.id }.toSet()

        val scored = candidates
            .distinctBy { it.id }
            .filter { cand ->
                if (excludeWatched && cand.name.lowercase().trim() in watchedNames && cand.id !in favIds) false
                else cand.id !in vector.skippedIds
            }
            .mapIndexed { idx, cand ->
                val mediaType = when {
                    cand.id.startsWith("anifam_") -> "ANIME"
                    cand.isTvShow -> "SERIES"
                    else -> "MOVIE"
                }
                val mediaAffinity = (vector.mediaWeights[mediaType] ?: 0.5).coerceAtLeast(0.0)
                val candGenreIds = resolveGenreIds(cand)
                var bestGenreName: String? = cand.genres.firstOrNull()
                var maxGenreScore = 0.0
                var genreScoreSum = 0.0
                for (gid in candGenreIds) {
                    val gw = vector.genreWeights[gid] ?: 0.0
                    genreScoreSum += gw
                    if (gw > maxGenreScore) {
                        maxGenreScore = gw
                        bestGenreName = genreNames[gid] ?: bestGenreName
                    }
                }
                val ratingBoost = (cand.rating?.toDoubleOrNull() ?: 6.8) * 0.45
                val actorBoost = cand.cast.sumOf { actor ->
                    vector.actorWeights[actor.name.trim().lowercase()] ?: 0.0
                }
                // Deterministic slight novelty jitter (~20% exploration)
                val novelty = (((cand.id.hashCode() xor idx) and 0xFF) / 255.0) * 2.2
                val totalScore = (mediaAffinity * 0.65) + (genreScoreSum * 1.15) + actorBoost + ratingBoost + novelty

                val matchPct = (74 + ((totalScore.coerceIn(0.0, 22.0) / 22.0) * 24.0)).toInt().coerceIn(72, 99)
                val reason = when {
                    actorBoost > 1.5 -> "Featuring a cast you love"
                    bestGenreName != null && maxGenreScore > 1.5 -> "Because you enjoy $bestGenreName"
                    mediaType == "ANIME" && (vector.mediaWeights["ANIME"] ?: 0.0) > 2.0 -> "Picked for your Anime streak"
                    cand.isTvShow -> "Top Series Match"
                    else -> "Trending in your Taste DNA"
                }
                totalScore to RankedSubject(cand, matchPct, reason)
            }
            .sortedByDescending { it.first }
            .map { it.second }

        // Interleave 20% novelty discovery items from the tail every 5th slot
        if (scored.size < 6) return scored
        val coreSize = (scored.size * 0.8).toInt().coerceAtLeast(4)
        val core = scored.take(coreSize).toMutableList()
        val exploration = scored.drop(coreSize).shuffled()
        val blended = mutableListOf<RankedSubject>()
        var eIdx = 0
        core.forEachIndexed { i, item ->
            blended.add(item)
            if ((i + 1) % 4 == 0 && eIdx < exploration.size) {
                val exploreItem = exploration[eIdx++]
                blended.add(exploreItem.copy(reasonBadge = "Fresh Discovery"))
            }
        }
        while (eIdx < exploration.size) {
            blended.add(exploration[eIdx++])
        }
        return blended
    }

    fun computeTasteDnaSummary(
        interactions: List<UserInteractionEntity>,
        history: List<HistoryEntity>,
        favorites: List<FavoriteEntity>
    ): TasteDnaSummary {
        val vec = buildTasteVector(interactions, history, favorites)
        val mTotal = (vec.mediaWeights["MOVIE"] ?: 0.0).coerceAtLeast(0.1) +
            (vec.mediaWeights["SERIES"] ?: 0.0).coerceAtLeast(0.1) +
            (vec.mediaWeights["ANIME"] ?: 0.0).coerceAtLeast(0.1)

        val mvPct = ((vec.mediaWeights["MOVIE"] ?: 0.1).coerceAtLeast(0.1) / mTotal * 100.0).toInt()
        val tvPct = ((vec.mediaWeights["SERIES"] ?: 0.1).coerceAtLeast(0.1) / mTotal * 100.0).toInt()
        val anPct = (100 - mvPct - tvPct).coerceAtLeast(0)

        val preferredFormat = when {
            anPct >= tvPct && anPct >= mvPct -> "Anime"
            tvPct >= mvPct -> "Series"
            else -> "Movies"
        }

        val topGenres = vec.genreWeights.entries
            .filter { it.value > 0.0 }
            .sortedByDescending { it.value }
            .take(4)
            .map { (gid, score) ->
                (genreNames[gid] ?: "Genre $gid") to score.toInt().coerceAtLeast(1)
            }

        return TasteDnaSummary(
            topGenres = topGenres,
            preferredFormat = preferredFormat,
            movieAffinityPct = mvPct,
            seriesAffinityPct = tvPct,
            animeAffinityPct = anPct,
            totalSignals = interactions.size + history.size + favorites.size
        )
    }

    fun resolveGenreIds(subject: MovieSubject): List<Int> {
        val out = mutableListOf<Int>()
        for (g in subject.genres) {
            val clean = g.trim().lowercase()
            genreNameToId[clean]?.let { out.add(it) }
            when {
                clean.contains("sci") -> out.add(878)
                clean.contains("action") -> out.add(28)
                clean.contains("anime") || clean.contains("anim") -> out.add(16)
                clean.contains("drama") -> out.add(18)
                clean.contains("comedy") -> out.add(35)
                clean.contains("thrill") -> out.add(53)
                clean.contains("horror") -> out.add(27)
                clean.contains("rom") -> out.add(10749)
                clean.contains("fant") -> out.add(14)
            }
        }
        return out.distinct()
    }
}
