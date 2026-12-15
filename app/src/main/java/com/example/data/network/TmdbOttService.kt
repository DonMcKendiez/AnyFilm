package com.example.data.network

import androidx.compose.ui.graphics.Color
import com.example.R
import com.example.data.model.MovieSubject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.util.concurrent.TimeUnit

data class OttPlatform(
    val id: String,
    val name: String,
    val iconRes: Int,
    val brandColor: Color,
    val bgGradientTop: Color,
    val watchProviderId: Int? = null,
    val networkId: Int? = null,
    val companyId: Int? = null,
    val castlePlatformId: Int? = null
)

object TmdbOttService {
    private val plainClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val dohDns = object : Dns {
        private val fallbackIps = listOf(
            InetAddress.getByName("3.175.86.50"),
            InetAddress.getByName("3.175.86.37"),
            InetAddress.getByName("3.175.86.103"),
            InetAddress.getByName("3.175.86.67")
        )

        override fun lookup(hostname: String): List<InetAddress> {
            try {
                val appDoh = AppDohDns.lookup(hostname)
                if (appDoh.isNotEmpty()) return appDoh
            } catch (_: Exception) {}

            try {
                val sys = Dns.SYSTEM.lookup(hostname)
                if (sys.isNotEmpty()) return sys
            } catch (_: Exception) {}

            if (hostname.contains("themoviedb.org")) {
                try {
                    val req = Request.Builder()
                        .url("https://dns.google/resolve?name=$hostname&type=A")
                        .build()
                    val resp = plainClient.newCall(req).execute().use { r ->
                        if (r.isSuccessful) r.body?.string() else null
                    }
                    if (resp != null) {
                        val obj = JSONObject(resp)
                        val ans = obj.optJSONArray("Answer")
                        val list = mutableListOf<InetAddress>()
                        if (ans != null) {
                            for (i in 0 until ans.length()) {
                                val item = ans.getJSONObject(i)
                                if (item.optInt("type") == 1) {
                                    val ip = item.optString("data")
                                    if (ip.isNotBlank()) {
                                        list.add(InetAddress.getByName(ip))
                                    }
                                }
                            }
                        }
                        if (list.isNotEmpty()) return list
                    }
                } catch (_: Exception) {}

                return fallbackIps
            }

            return Dns.SYSTEM.lookup(hostname)
        }
    }

    private val client = OkHttpClient.Builder()
        .dns(dohDns)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val API_KEYS = listOf(
        "15d2ea6d0dc1d476efbca3eba2b9bbfb",
        "3e20e76d6d210b6cb128d17d233b64dc",
        "203f18d6bdc16a8e9a1fa73a6c6da6bc"
    )

    val movieBoxPlatforms = listOf(
        OttPlatform(
            id = "netflix",
            name = "Netflix",
            iconRes = R.drawable.ic_ott_netflix,
            brandColor = Color(0xFFE50914),
            bgGradientTop = Color(0xFF260608),
            watchProviderId = 8,
            networkId = 213
        ),
        OttPlatform(
            id = "prime",
            name = "Prime Video",
            iconRes = R.drawable.ic_ott_prime,
            brandColor = Color(0xFF00A8E1),
            bgGradientTop = Color(0xFF0C1826),
            watchProviderId = 119,
            networkId = 1024
        ),
        OttPlatform(
            id = "hotstar",
            name = "JioHotstar",
            iconRes = R.drawable.ic_ott_hotstar,
            brandColor = Color(0xFF8338EC),
            bgGradientTop = Color(0xFF1B0E38),
            watchProviderId = 2336,
            networkId = 2739
        ),
        OttPlatform(
            id = "appletv",
            name = "Apple TV+",
            iconRes = R.drawable.ic_ott_appletv,
            brandColor = Color(0xFFFFFFFF),
            bgGradientTop = Color(0xFF1A1A1E),
            watchProviderId = 350,
            networkId = 2552
        ),
        OttPlatform(
            id = "hbo",
            name = "HBO",
            iconRes = R.drawable.ic_ott_hbo,
            brandColor = Color(0xFF5822B4),
            bgGradientTop = Color(0xFF140D2E),
            networkId = 49,
            companyId = 174
        ),
        OttPlatform(
            id = "sonyliv",
            name = "Sony LIV",
            iconRes = R.drawable.ic_ott_sonyliv,
            brandColor = Color(0xFFFF9900),
            bgGradientTop = Color(0xFF1E1408),
            watchProviderId = 237
        ),
        OttPlatform(
            id = "zee5",
            name = "ZEE5",
            iconRes = R.drawable.ic_ott_zee5,
            brandColor = Color(0xFFE81C76),
            bgGradientTop = Color(0xFF1F0815),
            watchProviderId = 232
        )
    )

    val castlePlatforms = listOf(
        OttPlatform(
            id = "castle_netflix",
            name = "Netflix",
            iconRes = R.drawable.ic_ott_netflix,
            brandColor = Color(0xFFE50914),
            bgGradientTop = Color(0xFF260608),
            castlePlatformId = 5
        ),
        OttPlatform(
            id = "castle_disney",
            name = "Disney+ Hotstar",
            iconRes = R.drawable.ic_ott_disney,
            brandColor = Color(0xFF0C2054),
            bgGradientTop = Color(0xFF081232),
            castlePlatformId = 19
        ),
        OttPlatform(
            id = "castle_prime",
            name = "Prime Video",
            iconRes = R.drawable.ic_ott_prime,
            brandColor = Color(0xFF00A8E1),
            bgGradientTop = Color(0xFF0C1826),
            castlePlatformId = 22
        ),
        OttPlatform(
            id = "castle_zee5",
            name = "ZEE5",
            iconRes = R.drawable.ic_ott_zee5,
            brandColor = Color(0xFFE81C76),
            bgGradientTop = Color(0xFF1F0815),
            castlePlatformId = 20
        ),
        OttPlatform(
            id = "castle_mxplayer",
            name = "MX Player",
            iconRes = R.drawable.ic_ott_mxplayer,
            brandColor = Color(0xFF0056FF),
            bgGradientTop = Color(0xFF0A1C40),
            castlePlatformId = 9
        ),
        OttPlatform(
            id = "castle_crunchyroll",
            name = "Crunchyroll",
            iconRes = R.drawable.ic_ott_crunchyroll,
            brandColor = Color(0xFFF47521),
            bgGradientTop = Color(0xFF2E1505),
            castlePlatformId = 26
        )
    )

    val allPlatforms: List<OttPlatform> get() = movieBoxPlatforms

    private fun makeRequest(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.string() else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun queryTmdb(endpoint: String, params: String): List<MovieSubject> {
        var json: String? = null
        for (key in API_KEYS) {
            val url = "https://api.themoviedb.org/3/$endpoint?api_key=$key&$params"
            json = makeRequest(url)
            if (json != null) break
        }
        if (json == null) return emptyList()

        return parseTmdbResults(json, isTv = endpoint.contains("/tv"))
    }

    private fun parseTmdbResults(jsonStr: String, isTv: Boolean): List<MovieSubject> {
        val list = mutableListOf<MovieSubject>()
        try {
            val root = JSONObject(jsonStr)
            val results = root.optJSONArray("results") ?: return emptyList()
            for (i in 0 until results.length()) {
                val item = results.getJSONObject(i)
                val id = item.optLong("id")
                val title = if (isTv) item.optString("name") else item.optString("title")
                val origTitle = if (isTv) item.optString("original_name") else item.optString("original_title")
                val name = if (title.isNotBlank()) title else origTitle
                val posterPath = item.optString("poster_path")
                val backdropPath = item.optString("backdrop_path")
                val overview = item.optString("overview")
                val voteAvg = item.optDouble("vote_average", 0.0)
                val dateStr = if (isTv) item.optString("first_air_date") else item.optString("release_date")
                val year = if (dateStr.length >= 4) dateStr.substring(0, 4) else null

                val posterUrl = if (posterPath.isNotBlank() && posterPath != "null") {
                    "https://image.tmdb.org/t/p/w500$posterPath"
                } else if (backdropPath.isNotBlank() && backdropPath != "null") {
                    "https://image.tmdb.org/t/p/w500$backdropPath"
                } else ""

                val backdropUrl = if (backdropPath.isNotBlank() && backdropPath != "null") {
                    "https://image.tmdb.org/t/p/w1280$backdropPath"
                } else null

                if (name.isNotBlank() && posterUrl.isNotBlank()) {
                    list.add(
                        MovieSubject(
                            id = "tmdb_$id",
                            name = name,
                            poster = posterUrl,
                            description = overview,
                            rating = if (voteAvg > 0.0) String.format("%.1f", voteAvg) else null,
                            year = year,
                            isTvShow = isTv,
                            backdrop = backdropUrl
                        )
                    )
                }
            }
        } catch (_: Exception) {}
        return list
    }

    suspend fun getTopMovies(platform: OttPlatform): List<MovieSubject> = withContext(Dispatchers.IO) {
        val paramBuilder = StringBuilder("sort_by=popularity.desc&page=1")
        if (platform.watchProviderId != null) {
            paramBuilder.append("&watch_region=IN&with_watch_providers=${platform.watchProviderId}")
        } else if (platform.companyId != null) {
            paramBuilder.append("&with_companies=${platform.companyId}")
        }
        queryTmdb("discover/movie", paramBuilder.toString()).take(10)
    }

    suspend fun getTopShows(platform: OttPlatform): List<MovieSubject> = withContext(Dispatchers.IO) {
        val paramBuilder = StringBuilder("sort_by=popularity.desc&page=1")
        if (platform.networkId != null) {
            paramBuilder.append("&with_networks=${platform.networkId}")
        } else if (platform.watchProviderId != null) {
            paramBuilder.append("&watch_region=IN&with_watch_providers=${platform.watchProviderId}")
        }
        queryTmdb("discover/tv", paramBuilder.toString()).take(10)
    }

    suspend fun getRecentlyAdded(platform: OttPlatform, page: Int = 1): List<MovieSubject> = withContext(Dispatchers.IO) {
        val paramBuilder = StringBuilder("sort_by=popularity.desc&page=$page")
        if (platform.watchProviderId != null) {
            paramBuilder.append("&watch_region=IN&with_watch_providers=${platform.watchProviderId}")
        } else if (platform.networkId != null) {
            paramBuilder.append("&with_networks=${platform.networkId}")
        } else if (platform.companyId != null) {
            paramBuilder.append("&with_companies=${platform.companyId}")
        }
        queryTmdb("discover/movie", paramBuilder.toString())
    }

    suspend fun getPopularShows(platform: OttPlatform): List<MovieSubject> = withContext(Dispatchers.IO) {
        val paramBuilder = StringBuilder("sort_by=popularity.desc&page=2")
        if (platform.networkId != null) {
            paramBuilder.append("&with_networks=${platform.networkId}")
        } else if (platform.watchProviderId != null) {
            paramBuilder.append("&watch_region=IN&with_watch_providers=${platform.watchProviderId}")
        }
        queryTmdb("discover/tv", paramBuilder.toString())
    }

    suspend fun getGenreContent(platform: OttPlatform, genreId: Int, isTv: Boolean = false): List<MovieSubject> = withContext(Dispatchers.IO) {
        val endpoint = if (isTv) "discover/tv" else "discover/movie"
        val paramBuilder = StringBuilder("sort_by=popularity.desc&with_genres=$genreId&page=1")
        if (platform.watchProviderId != null) {
            paramBuilder.append("&watch_region=IN&with_watch_providers=${platform.watchProviderId}")
        } else if (platform.networkId != null && isTv) {
            paramBuilder.append("&with_networks=${platform.networkId}")
        } else if (platform.companyId != null) {
            paramBuilder.append("&with_companies=${platform.companyId}")
        }
        queryTmdb(endpoint, paramBuilder.toString())
    }

    suspend fun searchPlatform(platform: OttPlatform, query: String): List<MovieSubject> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
        val movies = queryTmdb("search/movie", "query=$encoded&page=1")
        val shows = queryTmdb("search/tv", "query=$encoded&page=1")
        (movies + shows).sortedByDescending { it.rating?.toDoubleOrNull() ?: 0.0 }
    }

    private val starRatingCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    suspend fun fetchStarRating(title: String, isTv: Boolean): String? = withContext(Dispatchers.IO) {
        val cleanTitle = title.replace(Regex("\\[.*?\\]|\\(.*?\\)"), "").trim()
        if (cleanTitle.isBlank()) return@withContext null
        val cacheKey = "${if (isTv) "tv" else "mv"}_${cleanTitle.lowercase()}"
        starRatingCache[cacheKey]?.let { return@withContext it.ifEmpty { null } }

        val encoded = java.net.URLEncoder.encode(cleanTitle, "UTF-8")
        val endpoint = if (isTv) "search/tv" else "search/movie"
        var json: String? = null
        for (key in API_KEYS) {
            val url = "https://api.themoviedb.org/3/$endpoint?api_key=$key&query=$encoded&language=en-US&page=1"
            json = makeRequest(url)
            if (json != null) break
        }
        if (json == null) return@withContext null
        try {
            val results = JSONObject(json).optJSONArray("results") ?: return@withContext null
            val first = results.optJSONObject(0) ?: return@withContext null
            val voteAvg = first.optDouble("vote_average", 0.0)
            val formatted = if (voteAvg > 0.0) String.format(java.util.Locale.US, "%.1f", voteAvg) else ""
            starRatingCache[cacheKey] = formatted
            formatted.ifEmpty { null }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchTitleMetadata(title: String, isTv: Boolean): Pair<List<Int>, String?> = withContext(Dispatchers.IO) {
        val cleanTitle = title.replace(Regex("\\[.*?\\]|\\(.*?\\)"), "").trim()
        if (cleanTitle.isBlank()) return@withContext Pair(emptyList(), null)
        val encoded = java.net.URLEncoder.encode(cleanTitle, "UTF-8")
        val endpoint = if (isTv) "search/tv" else "search/movie"
        var json: String? = null
        for (key in API_KEYS) {
            val url = "https://api.themoviedb.org/3/$endpoint?api_key=$key&query=$encoded&language=en-US&page=1"
            json = makeRequest(url)
            if (json != null) break
        }
        if (json == null) return@withContext Pair(emptyList(), null)
        try {
            val results = JSONObject(json).optJSONArray("results") ?: return@withContext Pair(emptyList(), null)
            val first = results.optJSONObject(0) ?: return@withContext Pair(emptyList(), null)
            val genreArr = first.optJSONArray("genre_ids")
            val genres = mutableListOf<Int>()
            if (genreArr != null) {
                for (i in 0 until genreArr.length()) {
                    genres.add(genreArr.optInt(i))
                }
            }
            val origLang = first.optString("original_language").takeIf { it.isNotBlank() }
            Pair(genres, origLang)
        } catch (_: Exception) {
            Pair(emptyList(), null)
        }
    }

    suspend fun discoverRecentReleases(
        isTv: Boolean,
        genreIds: List<Int>,
        language: String?,
        isAnime: Boolean
    ): List<MovieSubject> = withContext(Dispatchers.IO) {
        val cal = java.util.Calendar.getInstance()
        cal.add(java.util.Calendar.DAY_OF_YEAR, -30)
        val dateFormat = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val minDate = dateFormat.format(cal.time)
        val today = dateFormat.format(java.util.Date())

        val endpoint = if (isTv) "discover/tv" else "discover/movie"
        val dateParam = if (isTv) "first_air_date" else "primary_release_date"

        val params = StringBuilder("language=en-US&sort_by=popularity.desc&page=1&vote_count.gte=5")
        params.append("&$dateParam.gte=$minDate&$dateParam.lte=$today")

        if (isAnime) {
            params.append("&with_genres=16&with_original_language=ja")
        } else {
            if (genreIds.isNotEmpty()) {
                params.append("&with_genres=${genreIds.take(2).joinToString("|")}")
            }
            if (!language.isNullOrBlank()) {
                params.append("&with_original_language=$language")
            }
        }
        val strictResults = queryTmdb(endpoint, params.toString())
        if (strictResults.size >= 8) return@withContext strictResults

        // Broaden window (180 days) & drop strict language filter if recent niche results are sparse
        val calBroad = java.util.Calendar.getInstance()
        calBroad.add(java.util.Calendar.DAY_OF_YEAR, -180)
        val broadMinDate = dateFormat.format(calBroad.time)
        val broadParams = StringBuilder("language=en-US&sort_by=popularity.desc&page=1&vote_count.gte=20")
        broadParams.append("&$dateParam.gte=$broadMinDate&$dateParam.lte=$today")
        if (isAnime) {
            broadParams.append("&with_genres=16&with_original_language=ja")
        } else if (genreIds.isNotEmpty()) {
            broadParams.append("&with_genres=${genreIds.take(2).joinToString("|")}")
        }
        val broadResults = queryTmdb(endpoint, broadParams.toString())
        val combined = (strictResults + broadResults).distinctBy { it.id }
        if (combined.size >= 5) return@withContext combined

        val trendingEndpoint = if (isTv) "trending/tv/week" else "trending/movie/week"
        val trendingResults = queryTmdb(trendingEndpoint, "language=en-US")
        (combined + trendingResults).distinctBy { it.id }
    }

    data class ActorSummary(
        val personId: Long,
        val name: String,
        val profileUrl: String,
        val knownForTitle: String = "",
        val department: String = "Acting"
    )

    data class ActorProfile(
        val personId: Long,
        val name: String,
        val profileUrl: String,
        val biography: String,
        val birthday: String,
        val placeOfBirth: String,
        val department: String,
        val popularity: Double,
        val galleryUrls: List<String>,
        val credits: List<MovieSubject>
    )

    data class ExploreGenre(
        val id: Int?,
        val name: String
    )

    val exploreGenres = listOf(
        ExploreGenre(null, "All Genres"),
        ExploreGenre(28, "Action"),
        ExploreGenre(878, "Sci-Fi"),
        ExploreGenre(18, "Drama"),
        ExploreGenre(35, "Comedy"),
        ExploreGenre(53, "Thriller"),
        ExploreGenre(16, "Animation"),
        ExploreGenre(27, "Horror"),
        ExploreGenre(10749, "Romance"),
        ExploreGenre(14, "Fantasy")
    )

    private val actorCache = java.util.concurrent.ConcurrentHashMap<String, ActorProfile>()

    private fun requestTmdbRaw(endpoint: String, params: String): String? {
        for (key in API_KEYS) {
            val sep = if (params.isNotBlank()) "&$params" else ""
            val url = "https://api.themoviedb.org/3/$endpoint?api_key=$key$sep"
            val res = makeRequest(url)
            if (res != null) return res
        }
        return null
    }

    suspend fun getPopularActors(): List<ActorSummary> = withContext(Dispatchers.IO) {
        val json = requestTmdbRaw("person/popular", "language=en-US&page=1") ?: return@withContext emptyList()
        val list = mutableListOf<ActorSummary>()
        try {
            val results = JSONObject(json).optJSONArray("results") ?: return@withContext emptyList()
            for (i in 0 until results.length()) {
                val obj = results.getJSONObject(i)
                val id = obj.optLong("id", 0L)
                val name = obj.optString("name").trim()
                val profilePath = obj.optString("profile_path")
                val dept = obj.optString("known_for_department", "Acting")
                val knownArr = obj.optJSONArray("known_for")
                val firstTitle = knownArr?.optJSONObject(0)?.let {
                    it.optString("title").ifBlank { it.optString("name") }
                } ?: ""
                if (id > 0 && name.isNotBlank() && profilePath.isNotBlank() && profilePath != "null") {
                    list.add(
                        ActorSummary(
                            personId = id,
                            name = name,
                            profileUrl = "https://image.tmdb.org/t/p/w342$profilePath",
                            knownForTitle = firstTitle,
                            department = dept
                        )
                    )
                }
            }
        } catch (_: Exception) {}
        list
    }

    suspend fun fetchActorProfile(
        actorName: String,
        personIdHint: Long? = null,
        avatarHint: String = ""
    ): ActorProfile? = withContext(Dispatchers.IO) {
        val cleanName = actorName.trim()
        val cacheKey = if (personIdHint != null && personIdHint > 0) "id_$personIdHint" else "name_${cleanName.lowercase()}"
        actorCache[cacheKey]?.let { return@withContext it }

        var resolvedId = personIdHint ?: 0L
        if (resolvedId <= 0L && cleanName.isNotBlank()) {
            val encoded = java.net.URLEncoder.encode(cleanName, "UTF-8")
            val searchJson = requestTmdbRaw("search/person", "query=$encoded&language=en-US&page=1")
            if (searchJson != null) {
                try {
                    val arr = JSONObject(searchJson).optJSONArray("results")
                    if (arr != null && arr.length() > 0) {
                        var bestObj = arr.getJSONObject(0)
                        for (i in 0 until arr.length()) {
                            val cand = arr.getJSONObject(i)
                            if (cand.optString("name").equals(cleanName, ignoreCase = true)) {
                                bestObj = cand
                                break
                            }
                        }
                        resolvedId = bestObj.optLong("id", 0L)
                    }
                } catch (_: Exception) {}
            }
        }

        if (resolvedId <= 0L) return@withContext null

        val detailJson = requestTmdbRaw(
            "person/$resolvedId",
            "language=en-US&append_to_response=combined_credits,images"
        ) ?: return@withContext null

        try {
            val root = JSONObject(detailJson)
            val name = root.optString("name").ifBlank { cleanName }
            val profilePath = root.optString("profile_path")
            val profileUrl = if (profilePath.isNotBlank() && profilePath != "null") {
                "https://image.tmdb.org/t/p/w500$profilePath"
            } else avatarHint
            val biography = root.optString("biography").trim()
            val birthday = root.optString("birthday").takeIf { it.isNotBlank() && it != "null" } ?: ""
            val placeOfBirth = root.optString("place_of_birth").takeIf { it.isNotBlank() && it != "null" } ?: ""
            val dept = root.optString("known_for_department").ifBlank { "Acting" }
            val popularity = root.optDouble("popularity", 0.0)

            val gallery = mutableListOf<String>()
            val profilesArr = root.optJSONObject("images")?.optJSONArray("profiles")
            if (profilesArr != null) {
                for (i in 0 until minOf(10, profilesArr.length())) {
                    val fp = profilesArr.getJSONObject(i).optString("file_path")
                    if (fp.isNotBlank() && fp != "null") {
                        gallery.add("https://image.tmdb.org/t/p/w500$fp")
                    }
                }
            }

            val creditsRaw = root.optJSONObject("combined_credits")?.optJSONArray("cast")
            val creditsList = mutableListOf<Pair<Double, MovieSubject>>()
            if (creditsRaw != null) {
                val seenIds = mutableSetOf<String>()
                for (i in 0 until creditsRaw.length()) {
                    val c = creditsRaw.getJSONObject(i)
                    val cid = c.optLong("id", 0L)
                    val mediaType = c.optString("media_type", "movie")
                    val isTv = mediaType.equals("tv", ignoreCase = true)
                    val title = if (isTv) c.optString("name") else c.optString("title")
                    val orig = if (isTv) c.optString("original_name") else c.optString("original_title")
                    val finalTitle = title.ifBlank { orig }
                    val posterPath = c.optString("poster_path")
                    val backdropPath = c.optString("backdrop_path")
                    val overview = c.optString("overview")
                    val character = c.optString("character")
                    val voteAvg = c.optDouble("vote_average", 0.0)
                    val popScore = c.optDouble("popularity", 0.0)
                    val dateStr = if (isTv) c.optString("first_air_date") else c.optString("release_date")
                    val year = if (dateStr.length >= 4) dateStr.substring(0, 4) else null
                    val key = "${if (isTv) "tv" else "mv"}_$cid"

                    if (cid > 0 && finalTitle.isNotBlank() && posterPath.isNotBlank() && posterPath != "null" && seenIds.add(key)) {
                        val posterUrl = "https://image.tmdb.org/t/p/w500$posterPath"
                        val backdropUrl = if (backdropPath.isNotBlank() && backdropPath != "null") {
                            "https://image.tmdb.org/t/p/w1280$backdropPath"
                        } else null
                        val rolePrefix = if (character.isNotBlank()) "as $character • " else ""
                        creditsList.add(
                            popScore to MovieSubject(
                                id = "tmdb_$cid",
                                name = finalTitle,
                                poster = posterUrl,
                                description = "$rolePrefix$overview".trim(),
                                rating = if (voteAvg > 0.0) String.format(java.util.Locale.US, "%.1f", voteAvg) else null,
                                year = year,
                                isTvShow = isTv,
                                backdrop = backdropUrl
                            )
                        )
                    }
                }
            }

            val sortedCredits = creditsList
                .sortedByDescending { it.first }
                .map { it.second }

            val profile = ActorProfile(
                personId = resolvedId,
                name = name,
                profileUrl = profileUrl,
                biography = biography,
                birthday = birthday,
                placeOfBirth = placeOfBirth,
                department = dept,
                popularity = popularity,
                galleryUrls = gallery.distinct(),
                credits = sortedCredits
            )
            actorCache[cacheKey] = profile
            actorCache["id_$resolvedId"] = profile
            profile
        } catch (_: Exception) {
            null
        }
    }

    suspend fun discoverExploreCatalog(
        typeFilter: String = "all",
        genreId: Int? = null,
        platform: OttPlatform? = null,
        page: Int = 1
    ): List<MovieSubject> = withContext(Dispatchers.IO) {
        val isAnime = typeFilter.equals("anime", ignoreCase = true)
        val wantSeries = typeFilter.equals("series", ignoreCase = true) || isAnime
        val wantMovies = typeFilter.equals("movies", ignoreCase = true)

        val results = mutableListOf<MovieSubject>()
        if (!wantSeries) {
            val p = StringBuilder("language=en-US&sort_by=popularity.desc&page=$page")
            if (genreId != null) p.append("&with_genres=$genreId")
            if (platform?.watchProviderId != null) p.append("&watch_region=IN&with_watch_providers=${platform.watchProviderId}")
            results.addAll(queryTmdb("discover/movie", p.toString()))
        }
        if (!wantMovies) {
            val p = StringBuilder("language=en-US&sort_by=popularity.desc&page=$page")
            if (isAnime) {
                p.append("&with_genres=16&with_original_language=ja")
            } else if (genreId != null) {
                val mappedGenre = when (genreId) {
                    28 -> 10759
                    878 -> 10765
                    else -> genreId
                }
                p.append("&with_genres=$mappedGenre")
            }
            if (platform?.networkId != null) {
                p.append("&with_networks=${platform.networkId}")
            } else if (platform?.watchProviderId != null) {
                p.append("&watch_region=IN&with_watch_providers=${platform.watchProviderId}")
            }
            results.addAll(queryTmdb("discover/tv", p.toString()))
        }
        results.distinctBy { it.id }.sortedByDescending { it.rating?.toDoubleOrNull() ?: 0.0 }
    }

    data class SeriesEpisodeAirInfo(
        val seriesTitle: String,
        val seasonNumber: Int,
        val episodeNumber: Int,
        val episodeName: String,
        val airDate: String,
        val posterUrl: String
    )

    suspend fun discoverUpcoming(isTv: Boolean = false, page: Int = 1): List<MovieSubject> = withContext(Dispatchers.IO) {
        val dateFormat = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val todayCal = java.util.Calendar.getInstance()
        val today = dateFormat.format(todayCal.time)
        todayCal.add(java.util.Calendar.DAY_OF_YEAR, 90)
        val futureDate = dateFormat.format(todayCal.time)

        val primary = if (isTv) {
            queryTmdb("tv/on_the_air", "language=en-US&page=$page")
        } else {
            queryTmdb("movie/upcoming", "language=en-US&page=$page")
        }
        if (primary.isNotEmpty()) return@withContext primary.distinctBy { it.id }

        val endpoint = if (isTv) "discover/tv" else "discover/movie"
        val dateField = if (isTv) "first_air_date" else "primary_release_date"
        queryTmdb(
            endpoint,
            "language=en-US&sort_by=popularity.desc&$dateField.gte=$today&$dateField.lte=$futureDate&page=$page"
        ).distinctBy { it.id }
    }

    suspend fun fetchLatestSeriesEpisodeInfo(title: String): SeriesEpisodeAirInfo? = withContext(Dispatchers.IO) {
        val cleanTitle = title.replace(Regex("\\[.*?\\]|\\(.*?\\)"), "").trim()
        if (cleanTitle.isBlank()) return@withContext null
        val encoded = java.net.URLEncoder.encode(cleanTitle, "UTF-8")
        val searchJson = requestTmdbRaw("search/tv", "query=$encoded&language=en-US&page=1") ?: return@withContext null
        val tvId = try {
            val arr = JSONObject(searchJson).optJSONArray("results") ?: return@withContext null
            val first = arr.optJSONObject(0) ?: return@withContext null
            first.optLong("id", 0L)
        } catch (_: Exception) {
            0L
        }
        if (tvId <= 0L) return@withContext null

        val detailJson = requestTmdbRaw("tv/$tvId", "language=en-US") ?: return@withContext null
        try {
            val root = JSONObject(detailJson)
            val epObj = root.optJSONObject("last_episode_to_air") ?: return@withContext null
            val season = epObj.optInt("season_number", 0)
            val epNum = epObj.optInt("episode_number", 0)
            val airDate = epObj.optString("air_date", "")
            val epName = epObj.optString("name", "")
            val posterPath = root.optString("poster_path", "")
            val posterUrl = if (posterPath.isNotBlank() && posterPath != "null") {
                "https://image.tmdb.org/t/p/w500$posterPath"
            } else ""
            if (season <= 0 || epNum <= 0 || airDate.isBlank()) return@withContext null
            SeriesEpisodeAirInfo(
                seriesTitle = root.optString("name").ifBlank { cleanTitle },
                seasonNumber = season,
                episodeNumber = epNum,
                episodeName = epName,
                airDate = airDate,
                posterUrl = posterUrl
            )
        } catch (_: Exception) {
            null
        }
    }

    private val trailerCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    suspend fun fetchTrailerYoutubeKey(title: String, isTv: Boolean): String? = withContext(Dispatchers.IO) {
        val cleanTitle = title.replace(Regex("\\[.*?\\]|\\(.*?\\)"), "").trim()
        if (cleanTitle.isBlank()) return@withContext null
        val cacheKey = "${if (isTv) "tv" else "mv"}_${cleanTitle.lowercase()}"
        trailerCache[cacheKey]?.let { return@withContext it.ifEmpty { null } }

        val encoded = java.net.URLEncoder.encode(cleanTitle, "UTF-8")
        val searchEp = if (isTv) "search/tv" else "search/movie"
        val searchJson = requestTmdbRaw(searchEp, "query=$encoded&language=en-US&page=1") ?: return@withContext null
        val tmdbId = try {
            JSONObject(searchJson).optJSONArray("results")?.optJSONObject(0)?.optLong("id", 0L) ?: 0L
        } catch (_: Exception) { 0L }
        if (tmdbId <= 0L) {
            trailerCache[cacheKey] = ""
            return@withContext null
        }

        val videosEp = if (isTv) "tv/$tmdbId/videos" else "movie/$tmdbId/videos"
        val vidJson = requestTmdbRaw(videosEp, "language=en-US") ?: return@withContext null
        val key = try {
            val arr = JSONObject(vidJson).optJSONArray("results")
            var chosen: String? = null
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val v = arr.getJSONObject(i)
                    if (v.optString("site").equals("YouTube", ignoreCase = true)) {
                        val k = v.optString("key")
                        val type = v.optString("type")
                        if (k.isNotBlank() && type.equals("Trailer", ignoreCase = true)) {
                            chosen = k
                            break
                        } else if (chosen == null && k.isNotBlank()) {
                            chosen = k
                        }
                    }
                }
            }
            chosen ?: ""
        } catch (_: Exception) { "" }
        trailerCache[cacheKey] = key
        key.ifEmpty { null }
    }
}
