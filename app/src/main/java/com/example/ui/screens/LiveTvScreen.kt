package com.example.ui.screens

import android.content.Context
import androidx.annotation.OptIn
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.zIndex
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.model.*
import com.example.data.network.ClearKeyHelper
import com.example.ui.theme.*
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

private val liveHttpClient = OkHttpClient.Builder()
    .dns(com.example.data.network.AppDohDns)
    .connectionPool(com.example.data.network.AppDohDns.registerConnectionPool(okhttp3.ConnectionPool(32, 5, TimeUnit.MINUTES)))
    .connectTimeout(12, TimeUnit.SECONDS)
    .readTimeout(18, TimeUnit.SECONDS)
    .addInterceptor { chain ->
        val original = chain.request()
        val builder = original.newBuilder()
        if (original.header("User-Agent").isNullOrBlank()) {
            builder.header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36")
        }
        chain.proceed(builder.build())
    }
    .build()

private val moshi = Moshi.Builder()
    .add(KotlinJsonAdapterFactory())
    .build()

private var fallbackKeysCache: List<FallbackChannelKey>? = null
private var cachedCountries: List<CountryItem>? = null
private var cachedDynamicJioCookie: String? = null
private var jioCookieFetchTime: Long = 0L

private fun getActiveDynamicJioCookie(): String? {
    val now = System.currentTimeMillis()
    if (!cachedDynamicJioCookie.isNullOrBlank() && (now - jioCookieFetchTime < 15 * 60 * 1000L)) {
        return cachedDynamicJioCookie
    }
    return try {
        val cReq = Request.Builder()
            .url("https://allinonereborn2.online/jstrweb2/cookies.json?t=$now")
            .header("User-Agent", "Mozilla/5.0")
            .build()
        val cResp = liveHttpClient.newCall(cReq).execute()
        val cBody = cResp.body?.string() ?: ""
        val listType = Types.newParameterizedType(List::class.java, Map::class.java)
        val mapAdapter = moshi.adapter<List<Map<String, Any>>>(listType)
        val cookieList = mapAdapter.fromJson(cBody)
        val fullCookie = cookieList?.firstNotNullOfOrNull { it["cookie"] as? String }
        val token = if (!fullCookie.isNullOrBlank()) {
            fullCookie.substringAfter("__hdnea__=").trim()
        } else null
        if (!token.isNullOrBlank()) {
            cachedDynamicJioCookie = token
            jioCookieFetchTime = now
        }
        cachedDynamicJioCookie
    } catch (_: Exception) {
        cachedDynamicJioCookie
    }
}

// 6 Hours Cache Expiration Policy
private const val CHANNELS_CACHE_EXPIRY_MS = 6 * 60 * 60 * 1000L // 6 hours in milliseconds

// In-memory cache for ultra-fast instant tab switching
private val cachedChannelsByCountry = java.util.concurrent.ConcurrentHashMap<String, List<UnifiedChannel>>()
private val channelsMemoryFetchTime = java.util.concurrent.ConcurrentHashMap<String, Long>()

// Persistent disk cache helpers
private fun getChannelsCacheFile(context: Context, countryCode: String): java.io.File {
    return java.io.File(context.cacheDir, "channels_cache_${countryCode.lowercase()}.json")
}

private fun loadChannelsFromDisk(context: Context, countryCode: String): List<UnifiedChannel>? {
    return try {
        val file = getChannelsCacheFile(context, countryCode)
        if (!file.exists() || file.length() == 0L) return null
        
        // Auto-remove and expire cache if older than 6 hours
        val age = System.currentTimeMillis() - file.lastModified()
        if (age > CHANNELS_CACHE_EXPIRY_MS) {
            file.delete()
            return null
        }
        
        val json = file.readText()
        val listType = Types.newParameterizedType(List::class.java, UnifiedChannel::class.java)
        val adapter = moshi.adapter<List<UnifiedChannel>>(listType)
        adapter.fromJson(json)
    } catch (_: Exception) {
        null
    }
}

private fun saveChannelsToDisk(context: Context, countryCode: String, channels: List<UnifiedChannel>) {
    try {
        if (channels.isEmpty()) return
        val file = getChannelsCacheFile(context, countryCode)
        val listType = Types.newParameterizedType(List::class.java, UnifiedChannel::class.java)
        val adapter = moshi.adapter<List<UnifiedChannel>>(listType)
        val json = adapter.toJson(channels)
        file.writeText(json)
        file.setLastModified(System.currentTimeMillis())
    } catch (_: Exception) {}
}

@Composable
fun ChannelLogoImage(
    logoUrl: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    placeholderColor: Color = Color(0xFF1E1E22),
    contentScale: ContentScale = ContentScale.Fit
) {
    if (!logoUrl.isNullOrBlank()) {
        val context = LocalContext.current
        val imageRequest = remember(logoUrl) {
            val referer = when {
                logoUrl.contains("lyngsat", ignoreCase = true) -> "https://www.lyngsat.com/"
                logoUrl.contains("wikimedia", ignoreCase = true) -> "https://commons.wikimedia.org/"
                logoUrl.contains("wikia", ignoreCase = true) || logoUrl.contains("fandom", ignoreCase = true) -> "https://www.fandom.com/"
                else -> "https://google.com/"
            }
            coil.request.ImageRequest.Builder(context)
                .data(logoUrl)
                .setHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36")
                .setHeader("Referer", referer)
                .memoryCacheKey(logoUrl)
                .diskCacheKey(logoUrl)
                .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
                .diskCachePolicy(coil.request.CachePolicy.ENABLED)
                .networkCachePolicy(coil.request.CachePolicy.ENABLED)
                .crossfade(false)
                .build()
        }
        AsyncImage(
            model = imageRequest,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale,
            placeholder = androidx.compose.ui.graphics.painter.ColorPainter(placeholderColor),
            error = androidx.compose.ui.graphics.painter.ColorPainter(placeholderColor)
        )
    }
}

private data class ZioChannelInfo(
    val id: String,
    val name: String,
    val url: String,
    val keysMap: Map<String, String>,
    val token: String?,
    val logo: String? = null,
    val category: String = "General"
)

private var cachedZioChannels: Map<String, ZioChannelInfo>? = null
private var cachedZioChannelsByName: Map<String, ZioChannelInfo>? = null
private var zioCacheFetchTime: Long = 0L

private fun fetchZioChannels(): Pair<Map<String, ZioChannelInfo>, Map<String, ZioChannelInfo>> {
    val now = System.currentTimeMillis()
    val existingById = cachedZioChannels
    val existingByName = cachedZioChannelsByName
    if (existingById != null && existingByName != null && (now - zioCacheFetchTime < 10 * 60 * 1000L)) {
        return Pair(existingById, existingByName)
    }

    val byId = mutableMapOf<String, ZioChannelInfo>()
    val byName = mutableMapOf<String, ZioChannelInfo>()

    try {
        val req = Request.Builder()
            .url("https://raw.githubusercontent.com/sportlive18/sportlink-update/main/zio.m3u?t=$now")
            .header("Cache-Control", "no-cache")
            .build()
        val resp = liveHttpClient.newCall(req).execute()
        if (resp.isSuccessful) {
            val content = resp.body?.string() ?: ""
            var currentId = ""
            var currentName = ""
            var currentLogo: String? = null
            var currentCategory = "General"
            var currentKeys = mutableMapOf<String, String>()
            var currentToken: String? = null

            for (line in content.lines()) {
                val trimmed = line.trim()
                if (trimmed.startsWith("#EXTINF:")) {
                    currentId = Regex("""tvg-id="([^"]*)"""").find(trimmed)?.groupValues?.getOrNull(1)?.trim() ?: ""
                    currentName = Regex("""tvg-name="([^"]*)"""").find(trimmed)?.groupValues?.getOrNull(1)?.trim()
                        ?: trimmed.substringAfterLast(",").trim()
                    currentLogo = Regex("""tvg-logo="([^"]*)"""").find(trimmed)?.groupValues?.getOrNull(1)?.trim()?.ifBlank { null }
                    currentCategory = Regex("""group-title="([^"]*)"""").find(trimmed)?.groupValues?.getOrNull(1)?.trim()?.ifBlank { "General" } ?: "General"
                    currentKeys = mutableMapOf()
                    currentToken = null
                } else if (trimmed.startsWith("#KODIPROP:inputstream.adaptive.license_key=")) {
                    val keyVal = trimmed.substringAfter("=").trim()
                    keyVal.split(",").forEach { pair ->
                        val parts = pair.split(":")
                        if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                            currentKeys[parts[0].trim()] = parts[1].trim()
                        }
                    }
                } else if (trimmed.contains("__hdnea__=")) {
                    if (currentToken == null) {
                        currentToken = trimmed.substringAfter("__hdnea__=").substringBefore("\"").substringBefore("&").substringBefore(" ").trim()
                    }
                } else if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                    if (currentId.isNotBlank() || currentName.isNotBlank()) {
                        val tokenInUrl = if (trimmed.contains("__hdnea__=")) {
                            trimmed.substringAfter("__hdnea__=").substringBefore("&").trim()
                        } else currentToken

                        val info = ZioChannelInfo(
                            id = currentId,
                            name = currentName,
                            url = trimmed,
                            keysMap = currentKeys,
                            token = tokenInUrl,
                            logo = currentLogo,
                            category = currentCategory
                        )
                        if (currentId.isNotBlank()) byId[currentId] = info
                        if (currentName.isNotBlank()) {
                            val normName = currentName.lowercase().replace(Regex("[^a-z0-9]"), "")
                            byName[normName] = info
                        }
                    }
                    currentId = ""
                    currentName = ""
                    currentLogo = null
                    currentCategory = "General"
                    currentKeys = mutableMapOf()
                    currentToken = null
                }
            }
            cachedZioChannels = byId
            cachedZioChannelsByName = byName
            zioCacheFetchTime = now
        }
    } catch (_: Exception) {}

    return Pair(cachedZioChannels ?: emptyMap(), cachedZioChannelsByName ?: emptyMap())
}

private var cachedManishChannels: List<ManishWorkerChannelItem>? = null
private var cachedManishById: Map<String, ManishWorkerChannelItem>? = null
private var cachedManishByName: Map<String, ManishWorkerChannelItem>? = null
private var manishCacheFetchTime: Long = 0L

private fun fetchManishWorkerChannels(): Triple<List<ManishWorkerChannelItem>, Map<String, ManishWorkerChannelItem>, Map<String, ManishWorkerChannelItem>> {
    val now = System.currentTimeMillis()
    val existingList = cachedManishChannels
    val existingById = cachedManishById
    val existingByName = cachedManishByName
    if (existingList != null && existingById != null && existingByName != null && (now - manishCacheFetchTime < 10 * 60 * 1000L)) {
        return Triple(existingList, existingById, existingByName)
    }

    try {
        val req = Request.Builder()
            .url("https://jiotv-api.manishjaiswal.workers.dev/?t=$now")
            .header("Cache-Control", "no-cache")
            .build()
        val resp = liveHttpClient.newCall(req).execute()
        if (resp.isSuccessful) {
            val body = resp.body?.string() ?: ""
            val listType = Types.newParameterizedType(List::class.java, ManishWorkerChannelItem::class.java)
            val adapter = moshi.adapter<List<ManishWorkerChannelItem>>(listType)
            val list = adapter.fromJson(body) ?: emptyList()
            val byId = mutableMapOf<String, ManishWorkerChannelItem>()
            val byName = mutableMapOf<String, ManishWorkerChannelItem>()
            for (item in list) {
                val itemId = item.id?.trim()
                if (!itemId.isNullOrBlank()) {
                    byId[itemId] = item
                }
                val itemName = item.name?.trim()
                if (!itemName.isNullOrBlank()) {
                    val norm = itemName.lowercase().replace(Regex("[^a-z0-9]"), "")
                    byName[norm] = item
                }
            }
            cachedManishChannels = list
            cachedManishById = byId
            cachedManishByName = byName
            manishCacheFetchTime = now
            return Triple(list, byId, byName)
        }
    } catch (_: Exception) {}

    return Triple(cachedManishChannels ?: emptyList(), cachedManishById ?: emptyMap(), cachedManishByName ?: emptyMap())
}

@OptIn(UnstableApi::class)
@Composable
fun LiveTvScreen(viewModel: com.example.ui.viewmodel.MovieViewModel? = null) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("livetv_prefs", Context.MODE_PRIVATE) }
    val appPrefs = remember { com.example.data.preferences.PreferencesManager(context) }
    val dao = remember(context) { com.example.data.local.MovieDatabase.getDatabase(context).movieDao() }
    val appIcon = remember(context) {
        try {
            context.packageManager.getApplicationIcon(context.packageName)
        } catch (_: Exception) {
            null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel?.isLiveTvPlaying = false
        }
    }

    // Region state: respects PreferencesManager auto-detection or Settings manual override
    var selectedCountryCode by remember {
        mutableStateOf(
            if (!appPrefs.iptvAutoDetectLocation && appPrefs.iptvCountryIso.isNotBlank()) {
                appPrefs.iptvCountryIso.uppercase()
            } else {
                prefs.getString("selected_country_code", appPrefs.iptvCountryIso.ifBlank { "IN" }.uppercase()) ?: "IN"
            }
        )
    }
    var selectedCountryName by remember {
        mutableStateOf(
            if (!appPrefs.iptvAutoDetectLocation && appPrefs.iptvCountryName.isNotBlank()) {
                appPrefs.iptvCountryName
            } else {
                prefs.getString("selected_country_name", com.example.data.repository.IptvEpgRepository.isoToDisplayName(selectedCountryCode))
                    ?: com.example.data.repository.IptvEpgRepository.isoToDisplayName(selectedCountryCode)
            }
        )
    }
    var selectedCountryFlag by remember {
        mutableStateOf(
            com.example.data.repository.IptvEpgRepository.isoToFlagEmoji(selectedCountryCode)
        )
    }
    var isAutoDetectedRegion by remember { mutableStateOf(appPrefs.iptvAutoDetectLocation) }

    val reloadTrigger = viewModel?.liveTvReloadVersion ?: 0

    // Re-resolve region whenever Settings changes auto-detect or country
    LaunchedEffect(reloadTrigger) {
        val resolved = com.example.data.repository.IptvEpgRepository.resolveInitialRegion(context)
        isAutoDetectedRegion = resolved.isAutoDetected
        selectedCountryCode = resolved.code
        selectedCountryName = resolved.name
        selectedCountryFlag = resolved.flag
    }

    var channels by remember(selectedCountryCode, reloadTrigger) {
        val memTime = channelsMemoryFetchTime[selectedCountryCode] ?: 0L
        val isMemValid = (System.currentTimeMillis() - memTime) <= CHANNELS_CACHE_EXPIRY_MS && appPrefs.iptvCustomM3uUrl.isBlank()
        val initialList = if (isMemValid) {
            cachedChannelsByCountry[selectedCountryCode] ?: emptyList()
        } else {
            cachedChannelsByCountry.remove(selectedCountryCode)
            emptyList()
        }
        mutableStateOf<List<UnifiedChannel>>(initialList)
    }
    var xmltvMap by remember { mutableStateOf<Map<String, List<com.example.data.model.EpgProgramme>>>(emptyMap()) }
    var isLoading by remember(selectedCountryCode, reloadTrigger) { mutableStateOf(channels.isEmpty()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var selectedCategory by remember { mutableStateOf("All") }
    var searchQuery by remember { mutableStateOf("") }
    var showSearchBar by remember { mutableStateOf(false) }
    var isEpgGuideMode by remember { mutableStateOf(true) }
    var showCountryDialog by remember { mutableStateOf(false) }

    // Favorite channel IDs persisted in livetv_prefs
    var favoriteChannelIds by remember {
        mutableStateOf(prefs.getStringSet("favorite_channel_ids", emptySet())?.toSet() ?: emptySet())
    }

    // Active reminders from Room for glowing bell badges in DStv EPG
    val allReminders by dao.getAllReminders().collectAsState(initial = emptyList())
    val remindedProgrammeIds = remember(allReminders) {
        allReminders.filter { it.reminderType == "EPG_PROGRAMME" }.map { it.id }.toSet()
    }

    // Live clock ticking every 30s so EPG timeline needle & progress bars stay accurate
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    // Active streaming channel & highlighted hero channel + Programme Info sheet state
    var activePlayingChannel by remember { mutableStateOf<UnifiedChannel?>(null) }
    var featuredChannel by remember { mutableStateOf<UnifiedChannel?>(null) }
    var selectedProgrammePair by remember { mutableStateOf<Pair<com.example.data.model.IptvGuideChannel, com.example.data.model.EpgProgramme>?>(null) }

    // Pre-warm ClearKey database in background
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            if (fallbackKeysCache == null) {
                try {
                    val fReq = Request.Builder().url("https://jjtvxweb.pages.dev/jstr4web.json").build()
                    val fResp = liveHttpClient.newCall(fReq).execute()
                    val fBody = fResp.body?.string() ?: ""
                    val listType = Types.newParameterizedType(List::class.java, FallbackChannelKey::class.java)
                    val fAdapter = moshi.adapter<List<FallbackChannelKey>>(listType)
                    fallbackKeysCache = fAdapter.fromJson(fBody)
                } catch (_: Exception) {}
            }
        }
    }

    // Load channels + iptv-org metadata + custom XMLTV EPG whenever region or custom URL changes
    LaunchedEffect(selectedCountryCode, reloadTrigger) {
        errorMessage = null
        selectedCategory = "All"
        val customM3u = appPrefs.iptvCustomM3uUrl
        val customXmltv = appPrefs.iptvCustomXmltvUrl

        if (channels.isEmpty() && customM3u.isBlank()) {
            val diskCached = withContext(Dispatchers.IO) { loadChannelsFromDisk(context, selectedCountryCode) }
            if (!diskCached.isNullOrEmpty()) {
                cachedChannelsByCountry[selectedCountryCode] = diskCached
                channelsMemoryFetchTime[selectedCountryCode] = System.currentTimeMillis()
                channels = diskCached
                isLoading = false
            } else {
                isLoading = true
            }
        }

        try {
            val xmlDeferred = coroutineScope.async(Dispatchers.IO) {
                com.example.data.repository.IptvEpgRepository.fetchXmltvProgrammes(context, customXmltv)
            }
            val fetchedChannels = withContext(Dispatchers.IO) {
                if (customM3u.isNotBlank()) {
                    val customList = com.example.data.repository.IptvEpgRepository.fetchM3uFromUrl(customM3u)
                    com.example.data.repository.IptvEpgRepository.enrichChannelsWithIptvOrgMeta(context, customList)
                } else if (selectedCountryCode == "IN_GEO") {
                    val jioDeferred = async {
                        try {
                            val timestamp = System.currentTimeMillis()
                            val jioUrls = listOf(
                                "https://still-haze-50d5.lindahicks827.workers.dev/playlist.m3u?t=$timestamp",
                                "https://livetgtv.lovable.app/api/public/playlist.m3u?t=$timestamp"
                            )
                            var parsedChannels = emptyList<UnifiedChannel>()
                            for (jUrl in jioUrls) {
                                try {
                                    val req = Request.Builder()
                                        .url(jUrl)
                                        .header("Cache-Control", "no-cache, no-store, must-revalidate")
                                        .header("Pragma", "no-cache")
                                        .build()
                                    val resp = liveHttpClient.newCall(req).execute()
                                    if (resp.isSuccessful) {
                                        val body = resp.body?.string() ?: ""
                                        val res = parseJioM3uChannels(body)
                                        if (res.isNotEmpty()) {
                                            parsedChannels = res
                                            break
                                        }
                                    }
                                } catch (_: Exception) {}
                            }
                            if (parsedChannels.isEmpty()) {
                                try {
                                    val (manishList, _, _) = fetchManishWorkerChannels()
                                    parsedChannels = manishList.mapNotNull { item ->
                                        val name = item.name?.trim() ?: return@mapNotNull null
                                        val id = item.id?.trim()?.ifBlank { null }
                                            ?: "mw-${name.lowercase().replace(Regex("[^a-z0-9]"), "-")}"
                                        val url = item.url?.trim() ?: ""
                                        if (url.isBlank()) return@mapNotNull null
                                        val rawCategory = item.category?.trim()?.ifBlank { null }
                                            ?: item.cat?.trim()?.ifBlank { null }
                                            ?: "General"
                                        UnifiedChannel(
                                            id = id,
                                            name = name,
                                            logo = item.logo?.trim(),
                                            category = rawCategory,
                                            streamUrl = url,
                                            isJioTv = true,
                                            directKeyId = item.keyId?.trim(),
                                            directKey = item.key?.trim(),
                                            directCookie = item.cookie?.trim(),
                                            isDirectWorker = true
                                        )
                                    }
                                } catch (_: Exception) {}
                            }
                            parsedChannels
                        } catch (_: Exception) {
                            emptyList()
                        }
                    }

                    val fancodeDeferred = async {
                        try {
                            val timestamp = System.currentTimeMillis()
                            val fcUrl = "https://raw.githubusercontent.com/sayanpal514-hue/FANCODE-AUTO-UPDATED-PLAYLIST/main/fancode.m3u?t=$timestamp"
                            val fcReq = Request.Builder().url(fcUrl).header("Cache-Control", "no-cache").build()
                            val fcResp = liveHttpClient.newCall(fcReq).execute()
                            if (fcResp.isSuccessful) {
                                parseM3uChannels(fcResp.body?.string() ?: "").map { it.copy(category = "Sports", isJioTv = false) }
                            } else emptyList()
                        } catch (_: Exception) { emptyList() }
                    }

                    val sonyDeferred = async {
                        try {
                            val timestamp = System.currentTimeMillis()
                            val sonyUrl = "https://raw.githubusercontent.com/sportlive18/Sonyliv-Playlist-Autoupdate/main/sony.m3u?t=$timestamp"
                            val sonyReq = Request.Builder().url(sonyUrl).header("Cache-Control", "no-cache").build()
                            val sonyResp = liveHttpClient.newCall(sonyReq).execute()
                            if (sonyResp.isSuccessful) {
                                parseM3uChannels(sonyResp.body?.string() ?: "").map { ch ->
                                    ch.copy(
                                        category = "Sony LIV",
                                        logo = ch.logo?.takeIf { it.isNotBlank() } ?: getSonyChannelLogo(ch.name),
                                        isJioTv = false
                                    )
                                }
                            } else emptyList()
                        } catch (_: Exception) { emptyList() }
                    }

                    sonyDeferred.await() + fancodeDeferred.await() + jioDeferred.await()
                } else if (selectedCountryCode == "AF") {
                    val urls = listOf(
                        "https://tv-api.isplay.my.id/api/v1/playlist.m3u",
                        "https://raw.githubusercontent.com/dhasap/dhanytv/main/dhanytv.m3u"
                    )
                    var channelsList = emptyList<UnifiedChannel>()
                    for (u in urls) {
                        try {
                            val req = Request.Builder().url(u).header("User-Agent", "Mozilla/5.0").build()
                            val resp = liveHttpClient.newCall(req).execute()
                            if (resp.isSuccessful) {
                                val parsed = parseAnyFilmTvM3u(resp.body?.string().orEmpty())
                                if (parsed.isNotEmpty()) {
                                    channelsList = parsed
                                    break
                                }
                            }
                        } catch (_: Exception) {}
                    }
                    channelsList
                } else {
                    // Geo-matched iptv-org country M3U + channels.json metadata enrichment
                    val countryParam = selectedCountryCode.lowercase()
                    val url = "https://iptv-org.github.io/iptv/countries/$countryParam.m3u"
                    val req = Request.Builder().url(url).build()
                    val resp = liveHttpClient.newCall(req).execute()
                    val rawList = if (resp.isSuccessful) {
                        parseM3uChannels(resp.body?.string() ?: "").distinctBy { it.id to it.name }
                    } else {
                        // Graceful fallback to global DMXplay+ TV playlist if country playlist is empty
                        val fbReq = Request.Builder().url("https://iptv-org.github.io/iptv/index.category.m3u").build()
                        val fbResp = liveHttpClient.newCall(fbReq).execute()
                        if (fbResp.isSuccessful) {
                            parseM3uChannels(fbResp.body?.string() ?: "").take(180)
                        } else {
                            throw Exception("No iptv-org playlist available for $selectedCountryName")
                        }
                    }
                    com.example.data.repository.IptvEpgRepository.enrichChannelsWithIptvOrgMeta(context, rawList)
                }
            }
            xmltvMap = xmlDeferred.await()
            if (fetchedChannels.isNotEmpty()) {
                channels = fetchedChannels
                if (customM3u.isBlank()) {
                    cachedChannelsByCountry[selectedCountryCode] = fetchedChannels
                    channelsMemoryFetchTime[selectedCountryCode] = System.currentTimeMillis()
                    withContext(Dispatchers.IO) { saveChannelsToDisk(context, selectedCountryCode, fetchedChannels) }
                }
            }
        } catch (e: Exception) {
            if (channels.isEmpty()) {
                errorMessage = e.localizedMessage ?: "Failed to load channels"
            }
        } finally {
            isLoading = false
        }
    }

    // Handle notification deep-link tuning into specific channel
    val pendingTargetChannel = viewModel?.pendingLiveChannelId
    LaunchedEffect(pendingTargetChannel, channels) {
        if (!pendingTargetChannel.isNullOrBlank() && channels.isNotEmpty()) {
            val match = channels.firstOrNull {
                it.id == pendingTargetChannel || it.name.equals(pendingTargetChannel, ignoreCase = true)
            }
            if (match != null) {
                featuredChannel = match
                viewModel?.isLiveTvPlaying = true
                activePlayingChannel = match
                viewModel?.pendingLiveChannelId = null
            }
        }
    }

    val categories = remember(channels) {
        val list = mutableListOf("All", "★ Favorites")
        val parsedCategories = channels.map { it.category }
            .filter { it.isNotBlank() && !it.equals("general", ignoreCase = true) }
            .distinct()
            .sorted()
        list.addAll(parsedCategories)
        list
    }

    val filteredChannels = remember(channels, selectedCategory, searchQuery, favoriteChannelIds) {
        channels.filter { ch ->
            val matchesCategory = when (selectedCategory) {
                "All" -> true
                "★ Favorites" -> ch.id in favoriteChannelIds
                "Kids" -> ch.category.equals("Kids", ignoreCase = true) ||
                        ch.name.contains("cartoon", ignoreCase = true) ||
                        ch.name.contains("disney", ignoreCase = true) ||
                        ch.name.contains("nick", ignoreCase = true) ||
                        ch.name.contains("pogo", ignoreCase = true)
                else -> ch.category.equals(selectedCategory, ignoreCase = true)
            }
            val matchesSearch = searchQuery.isBlank() || ch.name.contains(searchQuery, ignoreCase = true)
            matchesCategory && matchesSearch
        }
    }

    // Build 24-hour DStv EPG Guide entries for filtered channels (capped smoothly at 180 rows for instant 60fps scroll)
    val guideChannels = remember(filteredChannels, xmltvMap, nowMs / 1_800_000L) {
        filteredChannels.take(180).mapIndexed { index, ch ->
            com.example.data.model.IptvGuideChannel(
                channel = ch,
                channelNumber = 101 + index,
                epgChannelId = ch.id,
                programmes = com.example.data.repository.IptvEpgRepository.buildScheduleForChannel(ch, xmltvMap, nowMs)
            )
        }
    }

    val heroGuideChannel = remember(guideChannels, featuredChannel) {
        val targetId = featuredChannel?.id
        guideChannels.firstOrNull { it.channel.id == targetId } ?: guideChannels.firstOrNull()
    }

    val epgHorizontalScroll = androidx.compose.foundation.rememberScrollState()

    val toggleProgrammeReminder: (com.example.data.model.IptvGuideChannel, com.example.data.model.EpgProgramme) -> Unit = { gCh, prog ->
        coroutineScope.launch {
            if (prog.id in remindedProgrammeIds) {
                com.example.util.ReminderScheduler.cancelReminder(context, prog.id)
                android.widget.Toast.makeText(context, "Reminder removed", android.widget.Toast.LENGTH_SHORT).show()
            } else {
                val reminder = com.example.data.local.ScheduledReminderEntity(
                    id = prog.id,
                    reminderType = "EPG_PROGRAMME",
                    title = prog.title,
                    subtitle = "Starting at ${formatClockTime(prog.startTimeMs)} on CH ${gCh.channelNumber} ${gCh.channel.name}",
                    posterOrLogoUrl = gCh.channel.logo.orEmpty(),
                    triggerAtMs = (prog.startTimeMs - 5 * 60_000L).coerceAtLeast(System.currentTimeMillis() + 5_000L),
                    channelId = gCh.channel.id,
                    channelName = gCh.channel.name
                )
                com.example.util.ReminderScheduler.scheduleReminder(context, reminder)
                android.widget.Toast.makeText(context, "Reminder set for ${prog.title}", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = 6.dp)
        ) {
            // DStv Top Bar: Live TV Badge + Channel count + Search/Grid toggles + Geo Region Pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(22.dp)
                            .background(OneUiBlue, CircleShape)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Live TV Guide",
                            fontSize = 21.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = TextPrimary
                        )
                        Text(
                            text = "${channels.size} channels • ${if (isAutoDetectedRegion) "Auto Geo" else "Selected"}",
                            fontSize = 11.5.sp,
                            color = OneUiCyan
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = { showSearchBar = !showSearchBar },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (showSearchBar) OneUiBlue.copy(alpha = 0.25f) else ObsidianCard
                        ),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            Icons.Filled.Search,
                            contentDescription = "Search Channels",
                            tint = if (showSearchBar) OneUiCyan else TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    FilledTonalIconButton(
                        onClick = { isEpgGuideMode = !isEpgGuideMode },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = ObsidianCard
                        ),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = if (isEpgGuideMode) Icons.Filled.GridView else Icons.Filled.ViewTimeline,
                            contentDescription = if (isEpgGuideMode) "Grid View" else "DStv Guide View",
                            tint = OneUiCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    // Country Selector Pill (Auto-detected Flag + ISO Code)
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(ObsidianCard)
                            .clickable { showCountryDialog = true }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (selectedCountryCode == "AF") {
                            AsyncImage(
                                model = appIcon ?: com.example.R.mipmap.ic_launcher_fg,
                                contentDescription = "DMXplay+ TV",
                                modifier = Modifier.size(16.dp).clip(CircleShape),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "AF", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        } else {
                            Text(text = selectedCountryFlag, fontSize = 14.sp)
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (selectedCountryCode == "IN_GEO") "IN (GEO)" else selectedCountryCode,
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Expandable Search Pill
            AnimatedVisibility(visible = showSearchBar || searchQuery.isNotEmpty()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    placeholder = { Text("Search channels or genres...", color = TextSecondary, fontSize = 13.sp) },
                    leadingIcon = {
                        Icon(Icons.Filled.Search, contentDescription = "Search", tint = OneUiCyan, modifier = Modifier.size(20.dp))
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear", tint = TextSecondary)
                            }
                        }
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = OneUiBlue,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                        focusedContainerColor = ObsidianCard,
                        unfocusedContainerColor = ObsidianCard,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    shape = CircleShape
                )
            }

            // Category Capsule Chips
            if (categories.size > 1) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(categories) { cat ->
                        val isSelected = selectedCategory == cat
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (isSelected) OneUiBlue else ObsidianCard)
                                .clickable { selectedCategory = cat }
                                .padding(horizontal = 16.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = cat,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) Color.White else TextSecondary
                            )
                        }
                    }
                }
            }

            // DStv Featured Channel Hero Card
            if (!isLoading && errorMessage == null && heroGuideChannel != null && isEpgGuideMode) {
                val nextProg = heroGuideChannel.nextProgramme(nowMs)
                DStvFeaturedHeroCard(
                    guideChannel = heroGuideChannel,
                    nowMs = nowMs,
                    isNextReminded = nextProg?.id in remindedProgrammeIds,
                    onWatchNow = {
                        viewModel?.isLiveTvPlaying = true
                        activePlayingChannel = heroGuideChannel.channel
                    },
                    onToggleRemindNext = { prog ->
                        toggleProgrammeReminder(heroGuideChannel, prog)
                    }
                )
            }

            // Main Body: Loading / Error / Empty / DStv EPG Guide or Grid
            if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    com.example.ui.components.DmxWaveformLoader(
                        caption = "Loading $selectedCountryName TV Guide..."
                    )
                }
            } else if (errorMessage != null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = CoralRed, modifier = Modifier.size(46.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Could Not Load TV Guide", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(errorMessage ?: "", color = TextSecondary, fontSize = 13.sp, textAlign = TextAlign.Center)
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = { viewModel?.let { it.liveTvReloadVersion++ } },
                            colors = ButtonDefaults.buttonColors(containerColor = OneUiBlue),
                            shape = CircleShape
                        ) {
                            Text("Retry", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else if (filteredChannels.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    com.example.ui.components.DmxEmptyState(
                        title = "No Channels Matched",
                        subtitle = "Try another category or change your IPTV country in Settings."
                    )
                }
            } else if (isEpgGuideMode) {
                DStvEpgGuideGrid(
                    guideChannels = guideChannels,
                    favoriteIds = favoriteChannelIds,
                    remindedProgrammeIds = remindedProgrammeIds,
                    nowMs = nowMs,
                    horizontalScrollState = epgHorizontalScroll,
                    selectedChannelId = heroGuideChannel?.channel?.id,
                    onToggleFavorite = { ch ->
                        val updated = favoriteChannelIds.toMutableSet()
                        if (!updated.add(ch.id)) updated.remove(ch.id)
                        favoriteChannelIds = updated
                        prefs.edit().putStringSet("favorite_channel_ids", updated).apply()
                    },
                    onSelectChannel = { gCh ->
                        featuredChannel = gCh.channel
                        viewModel?.isLiveTvPlaying = true
                        activePlayingChannel = gCh.channel
                    },
                    onSelectProgramme = { gCh, prog ->
                        featuredChannel = gCh.channel
                        val isLiveNow = nowMs in prog.startTimeMs until prog.endTimeMs
                        if (isLiveNow) {
                            viewModel?.isLiveTvPlaying = true
                            activePlayingChannel = gCh.channel
                        } else {
                            selectedProgrammePair = gCh to prog
                        }
                    }
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 110.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(filteredChannels, key = { index, channel -> "${channel.id}_${channel.name}_$index" }) { _, channel ->
                        ChannelItemCard(
                            channel = channel,
                            onClick = {
                                featuredChannel = channel
                                viewModel?.isLiveTvPlaying = true
                                activePlayingChannel = channel
                            }
                        )
                    }
                }
            }
        }

        // DStv Programme Info + Remind Me Bottom Sheet
        val sheetPair = selectedProgrammePair
        if (sheetPair != null) {
            DStvProgrammeDetailSheet(
                guideChannel = sheetPair.first,
                programme = sheetPair.second,
                nowMs = nowMs,
                isReminded = sheetPair.second.id in remindedProgrammeIds,
                onTuneChannel = {
                    val ch = sheetPair.first.channel
                    selectedProgrammePair = null
                    featuredChannel = ch
                    viewModel?.isLiveTvPlaying = true
                    activePlayingChannel = ch
                },
                onToggleReminder = {
                    toggleProgrammeReminder(sheetPair.first, sheetPair.second)
                },
                onDismiss = { selectedProgrammePair = null }
            )
        }

        // Country Selector Dialog
        if (showCountryDialog) {
            SelectCountryDialog(
                currentSelectedCode = selectedCountryCode,
                onDismiss = { showCountryDialog = false },
                onSelectCountry = { country ->
                    selectedCountryCode = country.code
                    selectedCountryName = country.name
                    selectedCountryFlag = country.flag ?: "🌐"
                    isAutoDetectedRegion = false
                    appPrefs.iptvAutoDetectLocation = false
                    appPrefs.iptvCountryIso = country.code.lowercase()
                    appPrefs.iptvCountryName = country.name
                    prefs.edit()
                        .putString("selected_country_code", country.code)
                        .putString("selected_country_name", country.name)
                        .putString("selected_country_flag", country.flag ?: "🌐")
                        .putBoolean("livetv_user_manually_set", true)
                        .apply()
                    showCountryDialog = false
                }
            )
        }

        // Fullscreen Live Stream Player Overlay
        AnimatedVisibility(
            visible = activePlayingChannel != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            val channel = activePlayingChannel
            if (channel != null) {
                UnifiedLiveTvPlayerDialog(
                    channel = channel,
                    channels = filteredChannels,
                    onSelectChannel = { activePlayingChannel = it },
                    onDismiss = {
                        activePlayingChannel = null
                        viewModel?.isLiveTvPlaying = false
                    }
                )
            }
        }
    }
}

private fun parseJioM3uChannels(content: String): List<UnifiedChannel> {
    val channels = mutableListOf<UnifiedChannel>()
    val lines = content.lines()
    var currentName = ""
    var currentId = ""
    var currentLogo: String? = null
    var currentGroup = "General"
    var currentKey: String? = null
    var currentCookie: String? = null

    val logoRegex = Regex("""tvg-logo="([^"]*)"""")
    val groupRegex = Regex("""group-title="([^"]*)"""")
    val idRegex = Regex("""tvg-id="([^"]*)"""")

    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.startsWith("#EXTINF:")) {
            currentId = idRegex.find(trimmed)?.groupValues?.getOrNull(1)?.trim() ?: ""
            currentLogo = logoRegex.find(trimmed)?.groupValues?.getOrNull(1)?.trim()?.ifBlank { null }
            val rawGroup = groupRegex.find(trimmed)?.groupValues?.getOrNull(1)?.trim() ?: ""
            currentGroup = rawGroup.split(";").firstOrNull()?.trim()?.ifBlank { "General" } ?: "General"
            val commaIdx = trimmed.lastIndexOf(',')
            currentName = if (commaIdx != -1) trimmed.substring(commaIdx + 1).trim() else "Live Channel"
            currentKey = null
            currentCookie = null
        } else if (trimmed.startsWith("#KODIPROP:inputstream.adaptive.license_key=")) {
            currentKey = trimmed.substringAfter("=").trim()
        } else if (trimmed.contains("__hdnea__=")) {
            currentCookie = trimmed.substringAfter("__hdnea__=").substringBefore("\"").substringBefore("}").substringBefore(";").trim()
        } else if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            if (currentName.isNotEmpty()) {
                val isKids = currentName.contains("cartoon", ignoreCase = true) ||
                        currentName.contains("pogo", ignoreCase = true) ||
                        currentName.contains("hungama", ignoreCase = true) ||
                        currentName.contains("disney", ignoreCase = true) ||
                        currentName.contains("nick", ignoreCase = true) ||
                        currentName.contains("sonic", ignoreCase = true) ||
                        currentName.contains("animax", ignoreCase = true) ||
                        currentName.contains("power kids", ignoreCase = true) ||
                        currentName.contains("gubbare", ignoreCase = true) ||
                        currentGroup.contains("kid", ignoreCase = true)
                val cleanGroup = if (isKids) "Kids" else currentGroup

                channels.add(
                    UnifiedChannel(
                        id = currentId.ifBlank { "jio-${currentName.lowercase().replace(Regex("[^a-z0-9]"), "-")}" },
                        name = currentName,
                        logo = currentLogo ?: "https://jiotv.catchup.cdn.jio.com/dare_images/images/${currentName.replace(" ", "")}.png",
                        category = cleanGroup,
                        streamUrl = trimmed,
                        isJioTv = true,
                        directKeyId = currentKey,
                        directCookie = currentCookie,
                        isDirectWorker = true
                    )
                )
            }
            currentName = ""
            currentId = ""
            currentLogo = null
            currentGroup = "General"
            currentKey = null
            currentCookie = null
        }
    }
    return channels.distinctBy { it.id to it.name }
}

/**
 * Fast M3U Parser for IPTV-org playlists
 */
private fun parseM3uChannels(content: String): List<UnifiedChannel> {
    val channels = mutableListOf<UnifiedChannel>()
    val lines = content.lines()
    var currentName = ""
    var currentLogo: String? = null
    var currentGroup = "General"

    val logoRegex = Regex("""tvg-logo="([^"]*)"""")
    val groupRegex = Regex("""group-title="([^"]*)"""")

    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.startsWith("#EXTINF:")) {
            currentLogo = logoRegex.find(trimmed)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
            val rawGroup = groupRegex.find(trimmed)?.groupValues?.get(1)?.trim() ?: ""
            // Clean multi-group titles (take the first if separated by semicolon)
            currentGroup = rawGroup.split(";").firstOrNull()?.trim()?.ifBlank { "General" } ?: "General"
            val commaIdx = trimmed.lastIndexOf(',')
            currentName = if (commaIdx != -1) trimmed.substring(commaIdx + 1).trim() else "Live Channel"
        } else if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            if (currentName.isNotEmpty()) {
                var streamUrl = trimmed
                if (streamUrl.contains("cid=") && (streamUrl.contains("jp-primehome") || streamUrl.contains(":8000"))) {
                    val cid = Regex("""cid=([a-zA-Z0-9_-]+)""").find(streamUrl)?.groupValues?.getOrNull(1)
                    if (!cid.isNullOrBlank()) {
                        streamUrl = "http://103.255.250.188:5002/$cid.m3u8?channel=zhongying&gid=$cid&token=guoziyun"
                    }
                } else if (streamUrl.startsWith("https://cdns.jp-primehome.com:8000")) {
                    streamUrl = streamUrl.replace("https://", "http://")
                }

                channels.add(
                    UnifiedChannel(
                        id = streamUrl,
                        name = currentName,
                        logo = currentLogo,
                        category = currentGroup,
                        streamUrl = streamUrl,
                        isJioTv = false
                    )
                )
            }
            currentName = ""
            currentLogo = null
            currentGroup = "General"
        }
    }
    return channels.distinctBy { it.id to it.name }
}

private fun resolveSonyLogoFromJio(name: String, jioList: List<LiveChannelItem>): String? {
    val clean = name.lowercase().filter { it.isLetterOrDigit() }
    
    // 1. Direct exact clean match from Jio TV channel list
    for (ch in jioList) {
        val jClean = ch.name.lowercase().filter { it.isLetterOrDigit() }
        if (jClean == clean && !ch.logo.isNullOrBlank()) {
            return ch.logo
        }
    }

    // 2. Filter Sony/SET channels in Jio catalog
    val sonyJio = jioList.filter { 
        (it.name.contains("Sony", ignoreCase = true) || it.name.contains("SET", ignoreCase = true)) && !it.logo.isNullOrBlank() 
    }

    // Numbered sports channels ("Ten 1", "Ten 2", "Ten 3", "Ten 4", "Ten 5")
    for (d in listOf("1", "2", "3", "4", "5")) {
        if ("ten$d" in clean || "ten $d" in name.lowercase()) {
            for (ch in sonyJio) {
                val jn = ch.name.lowercase()
                if ("ten $d" in jn || "ten$d" in jn || "sports $d" in jn || "sports$d" in jn) {
                    return ch.logo
                }
            }
        }
    }

    // Keywords among Sony Jio channels
    val keywords = listOf("marathi", "pal", "aath", "yay", "max2", "max", "wah", "pix", "sab", "set", "earth", "bbc")
    for (kw in keywords) {
        if (kw in clean) {
            for (ch in sonyJio) {
                val jClean = ch.name.lowercase().filter { it.isLetterOrDigit() }
                if (kw in jClean) {
                    return ch.logo
                }
            }
        }
    }
    return null
}

private fun getSonyChannelLogo(name: String): String {
    val n = name.lowercase()
    return when {
        "set hd" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/Sony_HD.png"
        "sab" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonySAB.png"
        "marathi" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyMarathi.png"
        "pal" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyPAL.png"
        "aath" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyAATH.png"
        "yay" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyYAYHin.png"
        "max 2" in n || "max2" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyMAX2.png"
        "max" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyMAX.png"
        "wah" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyWAH.png"
        "pix" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyPIX.png"
        "ten 1" in n -> "https://jiotvimages.cdn.jio.com/dare_images/images/Ten_HD.png"
        "ten 2" in n -> "https://jiotvimages.cdn.jio.com/dare_images/images/Ten2_HD.png"
        "ten 3" in n -> "https://jiotvimages.cdn.jio.com/dare_images/images/Ten3_HD.png"
        "ten 4" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyLivSports4Kan.png"
        "ten 5" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyLIV_Sports_5.png"
        "bbc" in n || "earth" in n -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/SonyBBCEarthEng.png"
        else -> "https://jiotv.catchup.cdn.jio.com/dare_images/images/Sony_HD.png"
    }
}

@Composable
fun ChannelItemCard(
    channel: UnifiedChannel,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(125.dp)
            .clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Channel Logo Area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                if (!channel.logo.isNullOrBlank()) {
                    ChannelLogoImage(
                        logoUrl = channel.logo,
                        contentDescription = channel.name,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp),
                        contentScale = ContentScale.Fit
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Tv,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Channel Name
            Text(
                text = channel.name,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Select Country Dialog (Alphabetical, India and India Geo-Locked in natural position)
 */
@Composable
fun SelectCountryDialog(
    currentSelectedCode: String,
    onDismiss: () -> Unit,
    onSelectCountry: (CountryItem) -> Unit
) {
    val context = LocalContext.current
    val appIcon = remember(context) {
        try {
            context.packageManager.getApplicationIcon(context.packageName)
        } catch (_: Exception) {
            null
        }
    }
    var countries by remember { mutableStateOf<List<CountryItem>>(cachedCountries ?: emptyList()) }
    var isLoading by remember { mutableStateOf(countries.isEmpty()) }
    var countrySearch by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        if (countries.isEmpty()) {
            try {
                val list = withContext(Dispatchers.IO) {
                    val req = Request.Builder().url("https://iptv-org.github.io/api/countries.json").build()
                    val resp = liveHttpClient.newCall(req).execute()
                    val body = resp.body?.string() ?: ""
                    val listType = Types.newParameterizedType(List::class.java, CountryItem::class.java)
                    val adapter = moshi.adapter<List<CountryItem>>(listType)
                    val rawList = adapter.fromJson(body) ?: emptyList()

                    // Build list with exact requested names:
                    // 'DMXplay+ TV' for ISTV 1088+ catalog, 'India' for in.m3u, and 'India Geo-Locked' for Jio TV
                    val result = mutableListOf<CountryItem>()
                    result.add(CountryItem(name = "DMXplay+ TV", code = "AF", flag = "🎬"))
                    rawList.forEach { c ->
                        if (c.code.equals("IN", ignoreCase = true)) {
                            result.add(CountryItem(name = "India", code = "IN", flag = "🇮🇳"))
                            result.add(CountryItem(name = "India Geo-Locked", code = "IN_GEO", flag = "🇮🇳"))
                        } else if (!c.code.equals("AF", ignoreCase = true)) {
                            result.add(c)
                        }
                    }
                    // Sort other countries alphabetically, keeping DMXplay+ TV pinned at the top
                    val anyFilmItem = result.first { it.code == "AF" }
                    val othersSorted = result.filter { it.code != "AF" }.sortedBy { it.name }
                    listOf(anyFilmItem) + othersSorted
                }
                cachedCountries = list
                countries = list
            } catch (_: Exception) {}
            isLoading = false
        }
    }

    val filtered = remember(countries, countrySearch) {
        if (countrySearch.isBlank()) countries else {
            countries.filter {
                it.name.contains(countrySearch, ignoreCase = true) || it.code.contains(countrySearch, ignoreCase = true)
            }
        }
    }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .fillMaxHeight(0.85f),
            colors = CardDefaults.cardColors(containerColor = ObsidianCard),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                Text(
                    text = "Select Country",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = countrySearch,
                    onValueChange = { countrySearch = it },
                    placeholder = { Text("Search country...", color = TextSecondary, fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CinematicRed,
                        unfocusedBorderColor = Color.DarkGray,
                        focusedContainerColor = Color.Black.copy(alpha = 0.3f),
                        unfocusedContainerColor = Color.Black.copy(alpha = 0.3f),
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )

                Spacer(modifier = Modifier.height(12.dp))

                if (isLoading) {
                    Box(modifier = Modifier.fillMaxSize().weight(1f), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = CinematicRed, modifier = Modifier.size(32.dp))
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(filtered, key = { index, country -> "${country.code}_${country.name}_$index" }) { _, country ->
                            val isSelected = currentSelectedCode == country.code
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSelected) OneUiBlue.copy(alpha = 0.18f) else Color.Transparent)
                                    .clickable { onSelectCountry(country) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (country.code == "AF") {
                                        AsyncImage(
                                            model = appIcon ?: com.example.R.mipmap.ic_launcher_fg,
                                            contentDescription = "DMXplay+ TV",
                                            modifier = Modifier.size(24.dp).clip(CircleShape),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else {
                                        Text(
                                            text = country.flag ?: "🌐",
                                            fontSize = 20.sp
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = country.name,
                                        fontSize = 15.sp,
                                        color = if (isSelected) OneUiCyan else TextPrimary,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = country.code,
                                    fontSize = 13.sp,
                                    color = if (isSelected) OneUiCyan else TextSecondary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = "Close",
                            color = OneUiCyan,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                }
            }
        }
    }
}

data class LiveAudioTrackItem(
    val language: String,
    val displayName: String,
    val isSelected: Boolean
)

/**
 * Advanced Live TV Player:
 * - PiP (Picture in Picture)
 * - Channel Surfing (Next / Previous buttons & Double-Tap gestures)
 * - Touch Lock mode (locks controls against accidental touches)
 * - Stream Reload / Reconnect button
 * - Audio Track Selector (Hindi, English, Regional languages)
 * - Video Stream Resolution badge (1080p FHD, 720p HD, etc.)
 * - Aspect Ratio toggle (Fit / Zoom / Stretch)
 * - Immersive Landscape Fullscreen (hides Android system bars)
 * - In-Player Searchable Quick Channel Drawer
 * - Keep Screen Awake
 * - Zero timing & zero scrub bars
 */
@OptIn(UnstableApi::class)
@Composable
fun UnifiedLiveTvPlayerDialog(
    channel: UnifiedChannel,
    channels: List<UnifiedChannel> = emptyList(),
    onSelectChannel: (UnifiedChannel) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember { context as? android.app.Activity }
    val dialogView = LocalView.current
    val playerCoroutineScope = rememberCoroutineScope()

    var attemptCount by remember(channel.id) { mutableStateOf(1) }
    var streamResolutionKey by remember { mutableStateOf(0L) }

    LaunchedEffect(channel.id) {
        attemptCount = 1
    }

    var isResolving by remember { mutableStateOf(true) }
    var resolveError by remember { mutableStateOf<String?>(null) }
    var areControlsVisible by remember { mutableStateOf(true) }
    var liveHudInteractionToken by remember { mutableStateOf(0L) }
    var isMuted by remember { mutableStateOf(false) }
    var isPlayingStream by remember { mutableStateOf(true) }
    var showChannelDrawer by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var resizeMode by remember { mutableStateOf(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT) }

    // Stream info & audio tracks
    var videoResolution by remember { mutableStateOf<String?>(null) }
    var availableAudioTracks by remember { mutableStateOf<List<LiveAudioTrackItem>>(emptyList()) }
    var showAudioDialog by remember { mutableStateOf(false) }


    // Channel surfing calculation
    val currentIndex = remember(channel.id, channels) {
        channels.indexOfFirst { it.id == channel.id }
    }
    val prevChannel = remember(currentIndex, channels) {
        if (channels.isNotEmpty() && currentIndex != -1) {
            val pIdx = if (currentIndex > 0) currentIndex - 1 else channels.size - 1
            channels[pIdx]
        } else null
    }
    val nextChannel = remember(currentIndex, channels) {
        if (channels.isNotEmpty() && currentIndex != -1) {
            val nIdx = if (currentIndex < channels.size - 1) currentIndex + 1 else 0
            channels[nIdx]
        } else null
    }

    // Double tap feedback state
    var doubleTapActionText by remember { mutableStateOf<String?>(null) }
    var doubleTapActionSide by remember { mutableStateOf<String?>(null) }
    var gestureAnimTrigger by remember { mutableStateOf(0L) }

    val exoPlayer = remember {
        val loadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 30000,
                /* maxBufferMs = */ 60000,
                /* bufferForPlaybackMs = */ 2500,
                /* bufferForPlaybackAfterRebufferMs = */ 4000
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
            .build().apply {
                playWhenReady = true
            }
    }

    // Keep screen awake flag on dialog window
    DisposableEffect(dialogView) {
        val window = activity?.window
        window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // System bars immersive mode handling
    fun updateSystemBars(immersive: Boolean) {
        activity?.window?.let { window ->
            WindowCompat.setDecorFitsSystemWindows(window, !immersive)
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            if (immersive) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Handle orientation and immersive mode changes
    LaunchedEffect(isFullscreen) {
        if (isFullscreen) {
            activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            updateSystemBars(true)
        } else {
            activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            updateSystemBars(false)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            updateSystemBars(false)
            exoPlayer.stop()
            exoPlayer.release()
        }
    }

    // Feedback badge dismiss timer
    LaunchedEffect(gestureAnimTrigger) {
        if (gestureAnimTrigger > 0L) {
            kotlinx.coroutines.delay(850)
            doubleTapActionSide = null
            doubleTapActionText = null
        }
    }

    // Auto-hide controls after 2s of inactivity while playing
    LaunchedEffect(areControlsVisible, isPlayingStream, showChannelDrawer, showAudioDialog, isLocked, liveHudInteractionToken) {
        if (areControlsVisible && isPlayingStream && !showChannelDrawer && !showAudioDialog && !isLocked) {
            kotlinx.coroutines.delay(2000L)
            areControlsVisible = false
        }
    }

    // Single registered player listener to avoid memory leaks & duplicate callbacks
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) {
                    isResolving = false
                    isPlayingStream = true
                    attemptCount = 1
                    resolveError = null
                } else if (state == Player.STATE_BUFFERING) {
                    isResolving = true
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                if (attemptCount < 3) {
                    attemptCount++
                    isResolving = true
                    playerCoroutineScope.launch {
                        // Allow 3.5s before requesting a fresh API token & stream manifest
                        kotlinx.coroutines.delay(3500)
                        streamResolutionKey = System.currentTimeMillis()
                    }
                } else {
                    resolveError = "Unable to connect to live stream (${error.message ?: "Network error"}). Please check connection or try again."
                    isResolving = false
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.height > 0) {
                    videoResolution = when {
                        videoSize.height >= 1080 -> "1080p FHD"
                        videoSize.height >= 720 -> "720p HD"
                        videoSize.height >= 480 -> "480p"
                        else -> "${videoSize.height}p"
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val audioList = mutableListOf<LiveAudioTrackItem>()
                for (group in tracks.groups) {
                    if (group.type == C.TRACK_TYPE_AUDIO) {
                        val trackGroup = group.mediaTrackGroup
                        for (i in 0 until trackGroup.length) {
                            val format = trackGroup.getFormat(i)
                            val lang = format.language ?: "und"
                            val label = format.label ?: when (lang) {
                                "hi", "hin" -> "Hindi"
                                "en", "eng" -> "English"
                                "ta", "tam" -> "Tamil"
                                "te", "tel" -> "Telugu"
                                "bn", "ben" -> "Bengali"
                                "mr", "mar" -> "Marathi"
                                "pa", "pan" -> "Punjabi"
                                "gu", "guj" -> "Gujarati"
                                "kn", "kan" -> "Kannada"
                                "ml", "mal" -> "Malayalam"
                                else -> if (lang != "und") lang.uppercase() else "Audio Track ${audioList.size + 1}"
                            }
                            audioList.add(
                                LiveAudioTrackItem(
                                    language = lang,
                                    displayName = label,
                                    isSelected = group.isTrackSelected(i)
                                )
                            )
                        }
                    }
                }
                availableAudioTracks = audioList
            }
        }

        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
        }
    }

    // Reconnect / Reload stream function
    fun reloadCurrentStream() {
        attemptCount = 1
        streamResolutionKey = System.currentTimeMillis()
    }

    // Resolve stream and initiate playback whenever channel changes or retry/reload triggered
    LaunchedEffect(channel.id, streamResolutionKey) {
        isResolving = true
        resolveError = null
        videoResolution = null
        availableAudioTracks = emptyList()
        exoPlayer.stop()
        exoPlayer.clearMediaItems()

        var resolvedData: Pair<String, Map<String, String>>? = null
        var lastException: Exception? = null

        try {
            resolvedData = withContext(Dispatchers.IO) {
                if (channel.isJioTv) {
                    var url: String? = null
                    val keysMap = mutableMapOf<String, String>()
                    var primaryApiSucceeded = false
                    var primaryApiError: Exception? = null

                    // Branch A: Direct Worker / M3U channel (Has direct streamUrl, ClearKey & token embedded)
                    if (channel.isDirectWorker && channel.streamUrl.isNotBlank()) {
                        url = channel.streamUrl

                        // Parse DRM ClearKey(s)
                        val dKeyId = channel.directKeyId
                        val dKey = channel.directKey
                        if (!dKeyId.isNullOrBlank() && dKeyId.contains(":")) {
                            dKeyId.split(",").forEach { pair ->
                                val parts = pair.split(":")
                                if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                                    keysMap[parts[0].trim()] = parts[1].trim()
                                }
                            }
                        } else if (!dKeyId.isNullOrBlank() && !dKey.isNullOrBlank()) {
                            keysMap[dKeyId] = dKey
                        }

                        // Fallback to ClearKey database lookup if empty
                        if (keysMap.isEmpty()) {
                            val match = fallbackKeysCache?.find { it.id == channel.id }
                            if (match != null) {
                                if (!match.keyId.isNullOrBlank() && !match.key.isNullOrBlank()) {
                                    keysMap[match.keyId] = match.key
                                }
                                match.keys?.forEach { pair ->
                                    if (!pair.keyId.isNullOrBlank() && !pair.key.isNullOrBlank()) {
                                        keysMap[pair.keyId] = pair.key
                                    }
                                }
                            }
                        }

                        // Extract token or borrow active token for Jio CDN streams
                        var token = if (url.contains("__hdnea__=")) {
                            url.substringAfter("__hdnea__=").substringBefore("&")
                        } else if (!channel.directCookie.isNullOrBlank() && !channel.directCookie.contains("error code")) {
                            if (channel.directCookie.contains("__hdnea__=")) {
                                channel.directCookie.substringAfter("__hdnea__=").substringBefore(";").trim()
                            } else {
                                channel.directCookie.substringBefore(";").trim()
                            }
                        } else ""

                        if (token.isBlank() && (url.contains("jio.com") || url.contains("bpk-tv"))) {
                            val liveDynToken = getActiveDynamicJioCookie()
                            if (!liveDynToken.isNullOrBlank()) {
                                token = liveDynToken
                            } else {
                                val (zioById, _) = fetchZioChannels()
                                val liveZioToken = zioById.values.firstNotNullOfOrNull { it.token?.takeIf { t -> t.isNotBlank() } }
                                if (!liveZioToken.isNullOrBlank()) {
                                    token = liveZioToken
                                }
                            }
                        }

                        if (token.isNotBlank() && !url.contains("__hdnea__")) {
                            val sep = if (url.contains("?")) "&" else "?"
                            url = "$url${sep}__hdnea__=$token"
                        }

                        primaryApiSucceeded = true
                    }

                    // Secondary fallback 1: Manish Worker API (if direct streamUrl was empty or failed)
                    if (!primaryApiSucceeded || url == null) {
                        try {
                            val (_, mById, mByName) = fetchManishWorkerChannels()
                            val normName = channel.name.lowercase().replace(Regex("[^a-z0-9]"), "")
                            val matchedManish = mById[channel.id] ?: mByName[normName]

                            if (matchedManish != null && !matchedManish.url.isNullOrBlank()) {
                                var mUrl = matchedManish.url.trim()
                                val mKeyId = matchedManish.keyId?.trim()
                                val mKey = matchedManish.key?.trim()

                                if (!mKeyId.isNullOrBlank() && mKeyId.contains(":")) {
                                    mKeyId.split(",").forEach { pair ->
                                        val parts = pair.split(":")
                                        if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                                            keysMap[parts[0].trim()] = parts[1].trim()
                                        }
                                    }
                                } else if (!mKeyId.isNullOrBlank() && !mKey.isNullOrBlank()) {
                                    keysMap[mKeyId] = mKey
                                }

                                var token = if (mUrl.contains("__hdnea__=")) {
                                    mUrl.substringAfter("__hdnea__=").substringBefore("&")
                                } else if (!matchedManish.cookie.isNullOrBlank() && !matchedManish.cookie.contains("error code")) {
                                    if (matchedManish.cookie.contains("__hdnea__=")) {
                                        matchedManish.cookie.substringAfter("__hdnea__=").substringBefore(";").trim()
                                    } else {
                                        matchedManish.cookie.substringBefore(";").trim()
                                    }
                                } else ""

                                if (token.isBlank() && (mUrl.contains("jio.com") || mUrl.contains("bpk-tv"))) {
                                    val liveDynToken = getActiveDynamicJioCookie()
                                    if (!liveDynToken.isNullOrBlank()) {
                                        token = liveDynToken
                                    } else {
                                        val (zioById, _) = fetchZioChannels()
                                        val liveZioToken = zioById.values.firstNotNullOfOrNull { it.token?.takeIf { t -> t.isNotBlank() } }
                                        if (!liveZioToken.isNullOrBlank()) {
                                            token = liveZioToken
                                        }
                                    }
                                }

                                if (token.isNotBlank() && !mUrl.contains("__hdnea__")) {
                                    val sep = if (mUrl.contains("?")) "&" else "?"
                                    mUrl = "$mUrl${sep}__hdnea__=$token"
                                }

                                url = mUrl
                                primaryApiSucceeded = true
                            }
                        } catch (_: Exception) {}
                    }

                    // Secondary fallback 2: zio.m3u
                    if (!primaryApiSucceeded || url == null) {
                        val (zioById, zioByName) = fetchZioChannels()
                        val normName = channel.name.lowercase().replace(Regex("[^a-z0-9]"), "")
                        val matchedZio = zioById[channel.id] ?: zioByName[normName]

                        if (matchedZio != null && matchedZio.url.isNotBlank()) {
                            var zioUrl = matchedZio.url
                            val token = matchedZio.token ?: ""
                            if (token.isNotBlank() && !zioUrl.contains("__hdnea__")) {
                                val sep = if (zioUrl.contains("?")) "&" else "?"
                                zioUrl = "$zioUrl${sep}__hdnea__=$token"
                            }
                            url = zioUrl
                            keysMap.clear()
                            keysMap.putAll(matchedZio.keysMap)
                        } else {
                            throw primaryApiError ?: Exception("Failed to resolve channel from primary API, backup worker, and zio.m3u")
                        }
                    }

                    Pair(url, keysMap)
                } else {
                    val kMap = mutableMapOf<String, String>()
                    if (!channel.directKeyId.isNullOrBlank()) {
                        val parts = channel.directKeyId.split(":")
                        if (parts.size >= 2) {
                            kMap[parts[0].trim()] = parts[1].trim()
                        }
                    }
                    Pair(channel.streamUrl, kMap)
                }
            }
        } catch (e: Exception) {
            lastException = e
        }

        if (resolvedData == null) {
            if (attemptCount < 3) {
                attemptCount++
                kotlinx.coroutines.delay(3500)
                streamResolutionKey = System.currentTimeMillis()
                return@LaunchedEffect
            } else {
                resolveError = lastException?.localizedMessage ?: "Failed to connect to stream"
                isResolving = false
                return@LaunchedEffect
            }
        }

        val (resolvedUrl, resolvedKeysMap) = resolvedData

        try {
            // HTTP DataSource with targeted User-Agent
            val isJioCdn = resolvedUrl.contains("jio.com") || resolvedUrl.contains("bpk-tv")
            val defaultUa = if (isJioCdn) {
                "PlayTV/7.1.5 (Linux;Android 8.1.0) ExoPlayerLib/2.11.7"
            } else {
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"
            }

            val httpDataSourceFactory = DefaultHttpDataSource.Factory()
                .setUserAgent(defaultUa)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(25000)
                .setReadTimeoutMs(25000)

            val token = if (resolvedUrl.contains("__hdnea__")) {
                resolvedUrl.substringAfter("__hdnea__=").substringBefore("&")
            } else null

            if (channel.headers != null && channel.headers.isNotEmpty()) {
                val h = channel.headers.toMutableMap()
                val ua = h.remove("User-Agent") ?: h.remove("user-agent")
                if (!ua.isNullOrBlank()) {
                    httpDataSourceFactory.setUserAgent(ua)
                }
                if (!token.isNullOrBlank()) {
                    h["Cookie"] = "__hdnea__=$token"
                }
                httpDataSourceFactory.setDefaultRequestProperties(h)
            } else if (resolvedUrl.contains("slivcdn.com") || channel.category.equals("Sony", ignoreCase = true)) {
                val defaultHeaders = mutableMapOf(
                    "Referer" to "https://www.sonyliv.com/",
                    "Origin" to "https://www.sonyliv.com",
                    "User-Agent" to "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                )
                if (resolvedUrl.contains("hdnea=")) {
                    val sToken = resolvedUrl.substringAfter("hdnea=").substringBefore("&")
                    if (sToken.isNotBlank()) {
                        defaultHeaders["Cookie"] = "hdnea=$sToken"
                    }
                }
                httpDataSourceFactory.setDefaultRequestProperties(defaultHeaders)
            } else if (!token.isNullOrBlank()) {
                httpDataSourceFactory.setDefaultRequestProperties(
                    mapOf("Cookie" to "__hdnea__=$token")
                )
            }

            // Wrap in ResolvingDataSource so relative DASH/HLS segments also get ?__hdnea__=... appended
            val dataSourceFactory: androidx.media3.datasource.DataSource.Factory = if (!token.isNullOrBlank()) {
                ResolvingDataSource.Factory(
                    httpDataSourceFactory,
                    object : ResolvingDataSource.Resolver {
                        override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
                            val uriStr = dataSpec.uri.toString()
                            if (!uriStr.contains("__hdnea__")) {
                                val sep = if (uriStr.contains("?")) "&" else "?"
                                val newUri = android.net.Uri.parse("$uriStr${sep}__hdnea__=$token")
                                return dataSpec.buildUpon().setUri(newUri).build()
                            }
                            return dataSpec
                        }
                    }
                )
            } else {
                httpDataSourceFactory
            }

            val loadErrorHandlingPolicy = DefaultLoadErrorHandlingPolicy(8)

            val isDash = resolvedUrl.contains(".mpd")
            val liveConfiguration = MediaItem.LiveConfiguration.Builder()
                .setTargetOffsetMs(5000L) // 5 seconds safe buffer behind live edge to prevent stutter and voice repeating
                .setMinOffsetMs(2000L)
                .setMaxOffsetMs(12000L)
                .build()

            val mediaItem = MediaItem.Builder()
                .setUri(resolvedUrl)
                .setMimeType(if (isDash) MimeTypes.APPLICATION_MPD else MimeTypes.APPLICATION_M3U8)
                .setLiveConfiguration(liveConfiguration)
                .build()

            val mediaSource = if (isDash) {
                val dashFactory = DashMediaSource.Factory(dataSourceFactory)
                    .setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
                if (resolvedKeysMap.isNotEmpty()) {
                    val clearKeyBytes = ClearKeyHelper.createClearKeyJson(resolvedKeysMap)
                    val drmCallback = LocalMediaDrmCallback(clearKeyBytes)
                    val drmSessionManager = DefaultDrmSessionManager.Builder()
                        .setUuidAndExoMediaDrmProvider(C.CLEARKEY_UUID, androidx.media3.exoplayer.drm.FrameworkMediaDrm.DEFAULT_PROVIDER)
                        .setMultiSession(true)
                        .build(drmCallback)
                    dashFactory.setDrmSessionManagerProvider { drmSessionManager }
                }
                dashFactory.createMediaSource(mediaItem)
            } else {
                HlsMediaSource.Factory(dataSourceFactory)
                    .setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
                    .createMediaSource(mediaItem)
            }

            // Prioritize Hindi then English audio tracks
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
                .setPreferredAudioLanguages("hi", "hin", "en", "eng")
                .build()

            exoPlayer.setMediaSource(mediaSource)
            exoPlayer.prepare()
            exoPlayer.play()

        } catch (e: Exception) {
            resolveError = e.localizedMessage ?: "Failed to load stream"
            isResolving = false
        }
    }

    BackHandler {
        onDismiss()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .zIndex(100f)
    ) {
            // Player View with keepScreenOn & dynamic aspect ratio
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = false
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        this.keepScreenOn = true
                        this.resizeMode = resizeMode
                        layoutParams = android.widget.FrameLayout.LayoutParams(
                            android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                            android.widget.FrameLayout.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view ->
                    view.resizeMode = resizeMode
                    view.keepScreenOn = true
                },
                modifier = Modifier.fillMaxSize()
            )

            // Touch Gestures Layer (Single-tap toggles UI, Double-tap left/right for channel switch, Center for play/pause)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isLocked, prevChannel, nextChannel, isPlayingStream) {
                        detectTapGestures(
                            onTap = {
                                if (showChannelDrawer || areControlsVisible) {
                                    showChannelDrawer = false
                                    showAudioDialog = false
                                    areControlsVisible = false
                                } else {
                                    areControlsVisible = true
                                    liveHudInteractionToken = System.currentTimeMillis()
                                }
                            },
                            onDoubleTap = { tapOffset ->
                                if (!isLocked) {
                                    val width = size.width.toFloat()
                                    val x = tapOffset.x
                                    val leftBoundary = width * 0.32f
                                    val rightBoundary = width * 0.68f

                                    when {
                                        x < leftBoundary -> {
                                            if (prevChannel != null) {
                                                onSelectChannel(prevChannel)
                                                doubleTapActionSide = "left"
                                                doubleTapActionText = "⏮ ${prevChannel.name}"
                                                gestureAnimTrigger = System.currentTimeMillis()
                                            }
                                        }
                                        x > rightBoundary -> {
                                            if (nextChannel != null) {
                                                onSelectChannel(nextChannel)
                                                doubleTapActionSide = "right"
                                                doubleTapActionText = "⏭ ${nextChannel.name}"
                                                gestureAnimTrigger = System.currentTimeMillis()
                                            }
                                        }
                                        else -> {
                                            if (isPlayingStream) {
                                                exoPlayer.pause()
                                                isPlayingStream = false
                                                doubleTapActionSide = "center"
                                                doubleTapActionText = "PAUSE"
                                            } else {
                                                exoPlayer.play()
                                                isPlayingStream = true
                                                doubleTapActionSide = "center"
                                                doubleTapActionText = "PLAY"
                                            }
                                            gestureAnimTrigger = System.currentTimeMillis()
                                        }
                                    }
                                }
                            }
                        )
                    }
            )

            // Double-Tap Animated Feedback Badges
            AnimatedVisibility(
                visible = doubleTapActionSide != null,
                enter = fadeIn() + scaleIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.85f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = doubleTapActionText ?: "",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }

            // Locked Screen Floating Unlock Button
            if (isLocked) {
                AnimatedVisibility(
                    visible = areControlsVisible,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.TopStart)
                ) {
                    Box(
                        modifier = Modifier
                            .padding(20.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color.Black.copy(alpha = 0.75f))
                            .clickable { isLocked = false }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Lock, contentDescription = "Locked", tint = CinematicRed, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Screen Locked (Tap to Unlock)", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Normal Animated Live Controls Overlay (When not locked)
            if (!isLocked) {
                AnimatedVisibility(
                    visible = areControlsVisible,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        // Top Bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Black.copy(alpha = 0.92f), Color.Transparent)
                                    )
                                )
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            // Left: Back button + Logo + Channel Name & Category
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                IconButton(
                                    onClick = onDismiss,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                ) {
                                    Icon(Icons.Filled.ArrowBack, contentDescription = "Close", tint = Color.White)
                                }
                                Spacer(modifier = Modifier.width(10.dp))

                                if (!channel.logo.isNullOrBlank()) {
                                    ChannelLogoImage(
                                        logoUrl = channel.logo,
                                        contentDescription = channel.name,
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color.White.copy(alpha = 0.1f)),
                                        contentScale = ContentScale.Fit
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                }

                                Column {
                                    Text(
                                        text = channel.name,
                                        color = Color.White,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "LIVE • ${channel.category}",
                                            color = CinematicRed,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (videoResolution != null) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Box(
                                                modifier = Modifier
                                                    .background(Color.White.copy(alpha = 0.15f), RoundedCornerShape(3.dp))
                                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                                            ) {
                                                Text(
                                                    text = videoResolution ?: "",
                                                    color = Color.White,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Top Action Controls: Audio Tracks, Reload, Aspect Ratio, PiP, Screen Lock, Fullscreen
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                // Audio Track Picker Button (if multiple tracks exist)
                                if (availableAudioTracks.size > 1) {
                                    IconButton(
                                        onClick = { showAudioDialog = true },
                                        modifier = Modifier
                                            .size(34.dp)
                                            .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                    ) {
                                        Icon(
                                            Icons.Filled.Audiotrack,
                                            contentDescription = "Audio Tracks",
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                // Quick Reload / Reconnect Stream Button
                                IconButton(
                                    onClick = {
                                        liveHudInteractionToken = System.currentTimeMillis()
                                        reloadCurrentStream()
                                    },
                                    modifier = Modifier
                                        .size(34.dp)
                                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                ) {
                                    Icon(
                                        Icons.Filled.Refresh,
                                        contentDescription = "Reload",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                // Aspect Ratio Toggle (FIT / ZOOM / STRETCH)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color.Black.copy(alpha = 0.6f))
                                        .clickable {
                                            liveHudInteractionToken = System.currentTimeMillis()
                                            resizeMode = when (resizeMode) {
                                                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
                                                else -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                                            }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = when (resizeMode) {
                                            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "ZOOM"
                                            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL -> "STRETCH"
                                            else -> "FIT"
                                        },
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                // Picture in Picture Button
                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                    IconButton(
                                        onClick = {
                                            liveHudInteractionToken = System.currentTimeMillis()
                                            try {
                                                val pipParams = android.app.PictureInPictureParams.Builder()
                                                    .setAspectRatio(android.util.Rational(16, 9))
                                                    .build()
                                                activity?.enterPictureInPictureMode(pipParams)
                                            } catch (_: Exception) {}
                                        },
                                        modifier = Modifier
                                            .size(34.dp)
                                            .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                    ) {
                                        Icon(Icons.Filled.PictureInPictureAlt, contentDescription = "PiP", tint = Color.White, modifier = Modifier.size(18.dp))
                                    }
                                }

                                // Lock Screen Controls Button
                                IconButton(
                                    onClick = {
                                        liveHudInteractionToken = System.currentTimeMillis()
                                        isLocked = true
                                        showChannelDrawer = false
                                        showAudioDialog = false
                                    },
                                    modifier = Modifier
                                        .size(34.dp)
                                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                ) {
                                    Icon(Icons.Filled.LockOpen, contentDescription = "Lock Controls", tint = Color.White, modifier = Modifier.size(18.dp))
                                }

                                // Fullscreen / Landscape Rotation Button
                                IconButton(
                                    onClick = {
                                        liveHudInteractionToken = System.currentTimeMillis()
                                        isFullscreen = !isFullscreen
                                    },
                                    modifier = Modifier
                                        .size(34.dp)
                                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                ) {
                                    Icon(
                                        imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                                        contentDescription = "Fullscreen",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        // Center Channel Surfing Controls: [⏮ Prev Channel] [▶ Play/Pause] [⏭ Next Channel]
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(28.dp)
                        ) {
                            // Previous Channel Button
                            IconButton(
                                onClick = {
                                    if (prevChannel != null) {
                                        onSelectChannel(prevChannel)
                                        doubleTapActionSide = "left"
                                        doubleTapActionText = "⏮ ${prevChannel.name}"
                                        gestureAnimTrigger = System.currentTimeMillis()
                                    }
                                },
                                enabled = prevChannel != null,
                                modifier = Modifier
                                    .size(46.dp)
                                    .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SkipPrevious,
                                    contentDescription = "Previous Channel",
                                    tint = if (prevChannel != null) Color.White else Color.Gray,
                                    modifier = Modifier.size(28.dp)
                                )
                            }

                            // Center Play / Pause Action Button
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .background(Color.Black.copy(alpha = 0.7f), CircleShape)
                                    .clickable {
                                        if (isPlayingStream) {
                                            exoPlayer.pause()
                                            isPlayingStream = false
                                        } else {
                                            exoPlayer.play()
                                            isPlayingStream = true
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isPlayingStream) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = if (isPlayingStream) "Pause" else "Play",
                                    tint = CinematicRed,
                                    modifier = Modifier.size(38.dp)
                                )
                            }

                            // Next Channel Button
                            IconButton(
                                onClick = {
                                    if (nextChannel != null) {
                                        onSelectChannel(nextChannel)
                                        doubleTapActionSide = "right"
                                        doubleTapActionText = "⏭ ${nextChannel.name}"
                                        gestureAnimTrigger = System.currentTimeMillis()
                                    }
                                },
                                enabled = nextChannel != null,
                                modifier = Modifier
                                    .size(46.dp)
                                    .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SkipNext,
                                    contentDescription = "Next Channel",
                                    tint = if (nextChannel != null) Color.White else Color.Gray,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }

                        // Bottom Section: Channel Switcher Drawer + Status Bar
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.94f))
                                    )
                                )
                        ) {
                            // In-Player Quick Channel Switcher Drawer
                            AnimatedVisibility(
                                visible = showChannelDrawer && channels.isNotEmpty(),
                                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color.Black.copy(alpha = 0.88f))
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "Quick Channels (${channels.size})",
                                        color = TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(bottom = 8.dp)
                                    )

                                    // Channels Horizontal Row
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        contentPadding = PaddingValues(horizontal = 2.dp)
                                    ) {
                                        itemsIndexed(channels, key = { index, ch -> "${ch.id}_${ch.name}_$index" }) { _, ch ->
                                            val isCurrent = ch.id == channel.id
                                            Card(
                                                modifier = Modifier
                                                    .width(115.dp)
                                                    .height(72.dp)
                                                    .clickable {
                                                        attemptCount = 1
                                                        onSelectChannel(ch)
                                                        showChannelDrawer = false
                                                    },
                                                colors = CardDefaults.cardColors(
                                                    containerColor = if (isCurrent) CinematicRed.copy(alpha = 0.35f) else ObsidianCard
                                                ),
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .padding(6.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.Center
                                                ) {
                                                    if (!ch.logo.isNullOrBlank()) {
                                                        ChannelLogoImage(
                                                            logoUrl = ch.logo,
                                                            contentDescription = ch.name,
                                                            modifier = Modifier.size(26.dp),
                                                            contentScale = ContentScale.Fit
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Text(
                                                        text = ch.name,
                                                        fontSize = 10.sp,
                                                        color = if (isCurrent) CinematicRed else TextPrimary,
                                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Bottom Status Bar
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .background(CinematicRed, CircleShape)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "LIVE BROADCAST",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.sp
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    // Channel Drawer Toggle Button
                                    if (channels.isNotEmpty()) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(if (showChannelDrawer) CinematicRed else Color.Black.copy(alpha = 0.6f))
                                                .clickable {
                                                    liveHudInteractionToken = System.currentTimeMillis()
                                                    showChannelDrawer = !showChannelDrawer
                                                }
                                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                        ) {
                                            Text(
                                                text = "CHANNELS (${channels.size})",
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }

                                    // Mute / Unmute Button
                                    IconButton(
                                        onClick = {
                                            liveHudInteractionToken = System.currentTimeMillis()
                                            isMuted = !isMuted
                                            exoPlayer.volume = if (isMuted) 0f else 1f
                                        },
                                        modifier = Modifier
                                            .size(34.dp)
                                            .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                    ) {
                                        Icon(
                                            imageVector = if (isMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                                            contentDescription = if (isMuted) "Unmute" else "Mute",
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Audio Track Selection Dialog
            if (showAudioDialog && availableAudioTracks.isNotEmpty()) {
                AlertDialog(
                    onDismissRequest = { showAudioDialog = false },
                    title = {
                        Text("Audio Language Tracks", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    },
                    text = {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(availableAudioTracks) { track ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (track.isSelected) CinematicRed.copy(alpha = 0.2f) else ObsidianCard)
                                        .clickable {
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .setPreferredAudioLanguage(track.language)
                                                .build()
                                            showAudioDialog = false
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = track.displayName,
                                        color = if (track.isSelected) CinematicRed else TextPrimary,
                                        fontWeight = if (track.isSelected) FontWeight.Bold else FontWeight.Normal,
                                        fontSize = 14.sp
                                    )
                                    if (track.isSelected) {
                                        Icon(Icons.Filled.Check, contentDescription = "Selected", tint = CinematicRed, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showAudioDialog = false }) {
                            Text("Close", color = CinematicRed)
                        }
                    },
                    containerColor = ObsidianCard
                )
            }

            // Buffering Indicator
            if (isResolving && resolveError == null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.75f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator(color = CinematicRed, modifier = Modifier.size(36.dp))
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = if (attemptCount > 1) "Connecting to Live Stream (Attempt $attemptCount/3)..." else "Connecting to Live Stream...",
                                color = Color.White,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }

            // Error Message Overlay
            if (resolveError != null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = CinematicRed, modifier = Modifier.size(40.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Stream Unavailable", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(resolveError ?: "", color = TextSecondary, fontSize = 13.sp, textAlign = TextAlign.Center)
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = onDismiss) {
                                    Text("Back", color = TextSecondary)
                                }
                                if (nextChannel != null) {
                                    OutlinedButton(onClick = { onSelectChannel(nextChannel) }) {
                                        Text("Next Channel", color = TextPrimary)
                                    }
                                }
                                Button(
                                    onClick = { reloadCurrentStream() },
                                    colors = ButtonDefaults.buttonColors(containerColor = CinematicRed)
                                ) {
                                    Text("Retry")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

/**
 * M3U Parser for AnyFilm TV (1,088+ Global Channels) supporting ClearKey DRM, Pipe Headers, and EXTVLCOPT
 */
private fun parseAnyFilmTvM3u(content: String): List<UnifiedChannel> {
    val channels = mutableListOf<UnifiedChannel>()
    val lines = content.lines()
    var currentName = ""
    var currentId = ""
    var currentLogo: String? = null
    var currentGroup = "General"
    var currentKey: String? = null
    val currentHeaders = mutableMapOf<String, String>()

    val logoRegex = Regex("""tvg-logo="([^"]*)"""")
    val groupRegex = Regex("""group-title="([^"]*)"""")
    val idRegex = Regex("""tvg-id="([^"]*)"""")

    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.startsWith("#EXTINF:")) {
            currentId = idRegex.find(trimmed)?.groupValues?.getOrNull(1)?.trim() ?: ""
            currentLogo = logoRegex.find(trimmed)?.groupValues?.getOrNull(1)?.trim()?.ifBlank { null }
            val rawGroup = groupRegex.find(trimmed)?.groupValues?.getOrNull(1)?.trim() ?: ""
            currentGroup = rawGroup.split(";").firstOrNull()?.trim()?.ifBlank { "General" } ?: "General"
            val commaIdx = trimmed.lastIndexOf(',')
            currentName = if (commaIdx != -1) trimmed.substring(commaIdx + 1).trim() else "Live Channel"
            // Note: Do not clear currentKey or currentHeaders here as #KODIPROP and #EXTVLCOPT can precede #EXTINF
        } else if (trimmed.startsWith("#KODIPROP:inputstream.adaptive.license_key=")) {
            currentKey = trimmed.substringAfter("=").trim()
        } else if (trimmed.startsWith("#EXTVLCOPT:")) {
            val opt = trimmed.substringAfter("#EXTVLCOPT:")
            val eqIdx = opt.indexOf('=')
            if (eqIdx > 0) {
                val k = opt.substring(0, eqIdx).trim().lowercase()
                val v = opt.substring(eqIdx + 1).trim()
                when (k) {
                    "http-user-agent" -> currentHeaders["User-Agent"] = v
                    "http-referrer", "http-referer" -> currentHeaders["Referer"] = v
                    "http-origin" -> currentHeaders["Origin"] = v
                    else -> currentHeaders[k] = v
                }
            }
        } else if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            if (currentName.isNotEmpty()) {
                val parts = trimmed.split("|")
                var streamUrl = parts[0].trim()
                if (parts.size > 1) {
                    parts[1].split("&").forEach { kv ->
                        val eq = kv.indexOf('=')
                        if (eq > 0) {
                            currentHeaders[kv.substring(0, eq).trim()] = kv.substring(eq + 1).trim()
                        }
                    }
                }

                // Rewrite Japanese TV relay URLs (jp-primehome :8000) to live active streaming edge
                if (streamUrl.contains("cid=") && (streamUrl.contains("jp-primehome") || streamUrl.contains(":8000"))) {
                    val cid = Regex("""cid=([a-zA-Z0-9_-]+)""").find(streamUrl)?.groupValues?.getOrNull(1)
                    if (!cid.isNullOrBlank()) {
                        streamUrl = "http://103.255.250.188:5002/$cid.m3u8?channel=zhongying&gid=$cid&token=guoziyun"
                    }
                } else if (streamUrl.startsWith("https://cdns.jp-primehome.com:8000")) {
                    streamUrl = streamUrl.replace("https://", "http://")
                }

                channels.add(
                    UnifiedChannel(
                        id = if (currentId.isNotBlank()) "af-$currentId" else "af-${currentName.lowercase().replace(Regex("[^a-z0-9]"), "-")}",
                        name = currentName,
                        logo = currentLogo,
                        category = currentGroup,
                        streamUrl = streamUrl,
                        isJioTv = false,
                        directKeyId = currentKey,
                        headers = if (currentHeaders.isNotEmpty()) currentHeaders.toMap() else null
                    )
                )
            }
            currentName = ""
            currentId = ""
            currentLogo = null
            currentGroup = "General"
            currentKey = null
            currentHeaders.clear()
        }
    }
    return channels.distinctBy { it.id to it.name }
}
