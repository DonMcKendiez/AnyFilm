package com.example.data.repository

import android.content.Context
import android.util.Xml
import com.example.data.model.EpgProgramme
import com.example.data.model.IptvOrgChannelMeta
import com.example.data.model.UnifiedChannel
import com.example.data.preferences.PreferencesManager
import com.example.util.GeoLocationDetector
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.absoluteValue

/**
 * Fetches geo-matched iptv-org playlists + channel metadata and parses custom XMLTV feeds
 * or generates continuous 24-hour category-aware programme schedules for DStv-style EPG.
 */
object IptvEpgRepository {

    private val client by lazy {
        OkHttpClient.Builder()
            .dns(com.example.data.network.AppDohDns)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val moshi by lazy {
        Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    }

    private const val META_CACHE_MS = 12 * 60 * 60 * 1000L
    private const val XMLTV_CACHE_MS = 2 * 60 * 60 * 1000L

    @Volatile
    private var cachedChannelMetaById: Map<String, IptvOrgChannelMeta>? = null

    @Volatile
    private var cachedChannelMetaByNormName: Map<String, IptvOrgChannelMeta>? = null

    data class ResolvedRegion(
        val code: String,
        val name: String,
        val flag: String,
        val isAutoDetected: Boolean
    )

    suspend fun resolveInitialRegion(context: Context): ResolvedRegion = withContext(Dispatchers.IO) {
        val prefs = PreferencesManager(context)
        val livePrefs = context.getSharedPreferences("livetv_prefs", Context.MODE_PRIVATE)

        if (!prefs.iptvAutoDetectLocation && prefs.iptvCountryIso.isNotBlank()) {
            val code = prefs.iptvCountryIso.uppercase()
            val name = prefs.iptvCountryName.ifBlank { isoToDisplayName(code) }
            val flag = isoToFlagEmoji(code)
            syncLivePrefs(livePrefs, code, name, flag)
            return@withContext ResolvedRegion(code, name, flag, isAutoDetected = false)
        }

        // Check if user manually picked a region previously when auto-detect was turned off
        val detectedIso = runCatching { GeoLocationDetector.detectCountryIso(context) }
            .getOrDefault("IN")
            .uppercase()
            .ifBlank { "IN" }

        val resolvedCode = detectedIso
        val resolvedName = isoToDisplayName(resolvedCode)
        val resolvedFlag = isoToFlagEmoji(resolvedCode)

        prefs.iptvCountryIso = resolvedCode.lowercase()
        prefs.iptvCountryName = resolvedName
        syncLivePrefs(livePrefs, resolvedCode, resolvedName, resolvedFlag)

        ResolvedRegion(resolvedCode, resolvedName, resolvedFlag, isAutoDetected = true)
    }

    private fun syncLivePrefs(
        livePrefs: android.content.SharedPreferences,
        code: String,
        name: String,
        flag: String
    ) {
        livePrefs.edit()
            .putString("selected_country_code", code)
            .putString("selected_country_name", name)
            .putString("selected_country_flag", flag)
            .apply()
    }

    /**
     * Fetches iptv-org metadata (`channels.json`) cached on disk for 12h to enrich logos & categories.
     */
    suspend fun ensureIptvOrgMetadata(context: Context): Pair<Map<String, IptvOrgChannelMeta>, Map<String, IptvOrgChannelMeta>> =
        withContext(Dispatchers.IO) {
            cachedChannelMetaById?.let { byId ->
                cachedChannelMetaByNormName?.let { byName ->
                    return@withContext byId to byName
                }
            }
            val cacheFile = File(context.cacheDir, "iptv_org_channels_meta.json")
            val jsonBody = if (cacheFile.exists() && cacheFile.length() > 0L &&
                (System.currentTimeMillis() - cacheFile.lastModified() < META_CACHE_MS)
            ) {
                runCatching { cacheFile.readText() }.getOrNull()
            } else {
                val fetched = runCatching {
                    val req = Request.Builder()
                        .url("https://iptv-org.github.io/api/channels.json")
                        .header("User-Agent", "DMXplayPlus/4.9")
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) resp.body?.string() else null
                    }
                }.getOrNull()
                if (!fetched.isNullOrBlank()) {
                    runCatching { cacheFile.writeText(fetched) }
                }
                fetched
            }

            if (jsonBody.isNullOrBlank()) {
                return@withContext emptyMap<String, IptvOrgChannelMeta>() to emptyMap()
            }

            val listType = Types.newParameterizedType(List::class.java, IptvOrgChannelMeta::class.java)
            val adapter = moshi.adapter<List<IptvOrgChannelMeta>>(listType)
            val list = runCatching { adapter.fromJson(jsonBody) }.getOrNull().orEmpty()
            val byId = HashMap<String, IptvOrgChannelMeta>(list.size)
            val byName = HashMap<String, IptvOrgChannelMeta>(list.size)
            for (meta in list) {
                if (meta.isNsfw == true) continue
                val id = meta.id?.trim().orEmpty()
                if (id.isNotBlank()) byId[id.lowercase()] = meta
                val normName = meta.name?.lowercase()?.replace(Regex("[^a-z0-9]"), "").orEmpty()
                if (normName.isNotBlank() && !byName.containsKey(normName)) {
                    byName[normName] = meta
                }
            }
            cachedChannelMetaById = byId
            cachedChannelMetaByNormName = byName
            byId to byName
        }

    suspend fun enrichChannelsWithIptvOrgMeta(
        context: Context,
        channels: List<UnifiedChannel>
    ): List<UnifiedChannel> = withContext(Dispatchers.IO) {
        if (channels.isEmpty()) return@withContext channels
        val (byId, byName) = ensureIptvOrgMetadata(context)
        if (byId.isEmpty() && byName.isEmpty()) return@withContext channels

        channels.map { ch ->
            val idMatch = byId[ch.id.lowercase()]
            val normName = ch.name.lowercase().replace(Regex("[^a-z0-9]"), "")
            val meta = idMatch ?: byName[normName]
            if (meta != null) {
                val resolvedCategory = if (ch.category.equals("General", true) || ch.category.isBlank()) {
                    meta.categories?.firstOrNull()?.replaceFirstChar { it.uppercase() } ?: "Entertainment"
                } else {
                    ch.category
                }
                val resolvedLogo = ch.logo?.takeIf { it.isNotBlank() } ?: meta.logo
                ch.copy(
                    logo = resolvedLogo,
                    category = resolvedCategory
                )
            } else {
                ch
            }
        }
    }

    /**
     * Loads and parses a custom M3U playlist URL if configured by the user in Settings.
     */
    suspend fun fetchM3uFromUrl(url: String): List<UnifiedChannel> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "DMXplayPlus/4.9")
            .build()
        val body = client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Playlist HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        parseGenericM3u(body)
    }

    fun parseGenericM3u(content: String): List<UnifiedChannel> {
        val channels = mutableListOf<UnifiedChannel>()
        var currentId = ""
        var currentName = ""
        var currentLogo: String? = null
        var currentGroup = "General"

        val idRegex = Regex("""tvg-id="([^"]*)"""")
        val logoRegex = Regex("""tvg-logo="([^"]*)"""")
        val groupRegex = Regex("""group-title="([^"]*)"""")

        for (rawLine in content.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("#EXTINF:")) {
                currentId = idRegex.find(trimmed)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                currentLogo = logoRegex.find(trimmed)?.groupValues?.getOrNull(1)?.trim()?.ifBlank { null }
                val rawGroup = groupRegex.find(trimmed)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                currentGroup = rawGroup.split(";").firstOrNull()?.trim()?.ifBlank { "General" } ?: "General"
                val commaIdx = trimmed.lastIndexOf(',')
                currentName = if (commaIdx != -1) trimmed.substring(commaIdx + 1).trim() else "Live Channel"
            } else if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                if (currentName.isNotEmpty()) {
                    val safeId = currentId.ifBlank {
                        "ch_${currentName.lowercase().replace(Regex("[^a-z0-9]"), "_")}_${trimmed.hashCode().absoluteValue}"
                    }
                    channels.add(
                        UnifiedChannel(
                            id = safeId,
                            name = currentName,
                            logo = currentLogo,
                            category = currentGroup,
                            streamUrl = trimmed,
                            isJioTv = false
                        )
                    )
                }
                currentId = ""
                currentName = ""
                currentLogo = null
                currentGroup = "General"
            }
        }
        return channels.distinctBy { it.streamUrl to it.name }
    }

    /**
     * Fetches XMLTV EPG feed (if custom XMLTV URL or cached EPG XML exists) and indexes programmes by channel ID.
     */
    suspend fun fetchXmltvProgrammes(
        context: Context,
        xmltvUrl: String
    ): Map<String, List<EpgProgramme>> = withContext(Dispatchers.IO) {
        if (xmltvUrl.isBlank()) return@withContext emptyMap()
        val cacheFile = File(context.cacheDir, "xmltv_${xmltvUrl.hashCode().absoluteValue}.xml")
        val xmlContent = if (cacheFile.exists() && cacheFile.length() > 0L &&
            (System.currentTimeMillis() - cacheFile.lastModified() < XMLTV_CACHE_MS)
        ) {
            runCatching { cacheFile.readText() }.getOrNull()
        } else {
            val fetched = runCatching {
                val req = Request.Builder().url(xmltvUrl).header("User-Agent", "DMXplayPlus/4.9").build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.string() else null
                }
            }.getOrNull()
            if (!fetched.isNullOrBlank()) {
                runCatching { cacheFile.writeText(fetched) }
            }
            fetched
        }
        if (xmlContent.isNullOrBlank()) return@withContext emptyMap()
        parseXmltvContent(xmlContent)
    }

    private fun parseXmltvContent(xml: String): Map<String, List<EpgProgramme>> {
        val result = mutableMapOf<String, MutableList<EpgProgramme>>()
        val now = System.currentTimeMillis()
        val windowStart = now - 2 * 3600_000L
        val windowEnd = now + 26 * 3600_000L

        runCatching {
            val parser = Xml.newPullParser()
            parser.setInput(StringReader(xml))
            var eventType = parser.eventType
            var curChannelId = ""
            var curStartMs = 0L
            var curEndMs = 0L
            var curTitle = ""
            var curDesc = ""
            var curCat = "General"
            var insideProgramme = false

            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        when (parser.name.lowercase()) {
                            "programme" -> {
                                insideProgramme = true
                                curChannelId = parser.getAttributeValue(null, "channel").orEmpty().trim()
                                curStartMs = parseXmltvTime(parser.getAttributeValue(null, "start"))
                                curEndMs = parseXmltvTime(parser.getAttributeValue(null, "stop"))
                                curTitle = ""
                                curDesc = ""
                                curCat = "General"
                            }
                            "title" -> if (insideProgramme) curTitle = parser.nextText().trim()
                            "desc" -> if (insideProgramme) curDesc = parser.nextText().trim()
                            "category" -> if (insideProgramme && curCat == "General") curCat = parser.nextText().trim().ifBlank { "General" }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name.equals("programme", true) && insideProgramme) {
                            insideProgramme = false
                            if (curChannelId.isNotBlank() && curTitle.isNotBlank() && curEndMs > curStartMs &&
                                curEndMs >= windowStart && curStartMs <= windowEnd
                            ) {
                                val prog = EpgProgramme(
                                    id = "xmltv_${curChannelId}_${curStartMs}",
                                    channelId = curChannelId,
                                    title = curTitle,
                                    description = curDesc.ifBlank { "Live broadcast on $curChannelId." },
                                    category = curCat,
                                    startTimeMs = curStartMs,
                                    endTimeMs = curEndMs,
                                    ratingBadge = "LIVE",
                                    isLiveNow = now in curStartMs until curEndMs,
                                    isXmltvVerified = true
                                )
                                result.getOrPut(curChannelId.lowercase()) { mutableListOf() }.add(prog)
                            }
                        }
                    }
                }
                eventType = parser.next()
            }
        }
        return result.mapValues { (_, list) -> list.sortedBy { it.startTimeMs } }
    }

    private fun parseXmltvTime(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val cleaned = raw.trim()
        val formats = listOf("yyyyMMddHHmmss Z", "yyyyMMddHHmmss", "yyyyMMddHHmm Z")
        for (pattern in formats) {
            runCatching {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                if (!pattern.contains("Z")) sdf.timeZone = TimeZone.getTimeZone("UTC")
                val parsed = sdf.parse(cleaned)
                if (parsed != null) return parsed.time
            }
        }
        return 0L
    }

    /**
     * Returns a continuous 24-hour schedule for a channel: uses real XMLTV programmes if available,
     * and generates realistic category-matched 24h DStv broadcast slots otherwise.
     */
    fun buildScheduleForChannel(
        channel: UnifiedChannel,
        xmltvMap: Map<String, List<EpgProgramme>>,
        nowMs: Long = System.currentTimeMillis()
    ): List<EpgProgramme> {
        val exactXml = xmltvMap[channel.id.lowercase()]
            ?: xmltvMap[channel.name.lowercase().replace(Regex("[^a-z0-9]"), "")]
        if (!exactXml.isNullOrEmpty()) {
            return exactXml.map { it.copy(isLiveNow = nowMs in it.startTimeMs until it.endTimeMs) }
        }

        // Align schedule start cleanly to 30-minute boundary at or just before (now - 1 hour)
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs - 3600_000L
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            val mins = get(Calendar.MINUTE)
            set(Calendar.MINUTE, if (mins < 30) 0 else 30)
        }
        var cursorMs = cal.timeInMillis
        val horizonMs = nowMs + 24 * 3600_000L

        val catalog = resolveCategoryTemplates(channel.category, channel.name)
        val seed = (channel.id.hashCode().absoluteValue + channel.name.hashCode().absoluteValue)
        val out = mutableListOf<EpgProgramme>()
        var slotIdx = 0

        while (cursorMs < horizonMs) {
            val template = catalog[(seed + slotIdx) % catalog.size]
            val durationMins = template.durationMins
            val endMs = cursorMs + durationMins * 60_000L
            out.add(
                EpgProgramme(
                    id = "epg_${channel.id}_${cursorMs}",
                    channelId = channel.id,
                    title = template.title,
                    description = template.description.replace("{channel}", channel.name),
                    category = template.categoryLabel,
                    startTimeMs = cursorMs,
                    endTimeMs = endMs,
                    ratingBadge = template.rating,
                    isLiveNow = nowMs in cursorMs until endMs,
                    isXmltvVerified = false
                )
            )
            cursorMs = endMs
            slotIdx++
        }
        return out
    }

    private data class ProgrammeTemplate(
        val title: String,
        val description: String,
        val categoryLabel: String,
        val durationMins: Int,
        val rating: String
    )

    private fun resolveCategoryTemplates(rawCategory: String, channelName: String): List<ProgrammeTemplate> {
        val key = "$rawCategory $channelName".lowercase()
        return when {
            key.contains("sport") || key.contains("cricket") || key.contains("fancode") || key.contains("espn") || key.contains("football") -> listOf(
                ProgrammeTemplate("Live Matchday Build-Up", "Pre-match tactical breakdown, team sheets, and pitchside analysis live on {channel}.", "Sports", 30, "LIVE"),
                ProgrammeTemplate("Championship Live Broadcast", "Full live coverage with real-time commentary and multi-angle replays.", "Sports", 90, "HD"),
                ProgrammeTemplate("Post-Match Highlights & Debate", "Expert panel dissecting key moments, goals, and standout player stats.", "Sports", 60, "PG"),
                ProgrammeTemplate("Classic Sporting Encores", "Relive iconic fixtures and historic comebacks from the archive.", "Sports", 60, "PG"),
                ProgrammeTemplate("World Sports Tonight", "Global scoreboard round-up across football, cricket, motorsport, and tennis.", "Sports", 30, "PG")
            )
            key.contains("news") || key.contains("cnn") || key.contains("bbc") || key.contains("jazeera") || key.contains("aaj") -> listOf(
                ProgrammeTemplate("Prime Bulletin Live", "Breaking national and international headlines, live reports, and weather updates.", "News", 30, "LIVE"),
                ProgrammeTemplate("Global Markets & Business", "Financial briefings, currency movements, and tech industry interviews.", "News", 30, "G"),
                ProgrammeTemplate("The Evening Briefing", "In-depth investigative reporting and roundtable debate on top stories.", "News", 60, "PG"),
                ProgrammeTemplate("World Affairs Special", "Correspondent dispatches from major capitals and geopolitical analysis.", "News", 60, "PG")
            )
            key.contains("kid") || key.contains("cartoon") || key.contains("nick") || key.contains("disney") || key.contains("pogo") || key.contains("anim") -> listOf(
                ProgrammeTemplate("Morning Toons Double Bill", "Back-to-back animated adventures packed with laughs and teamwork.", "Kids", 30, "G"),
                ProgrammeTemplate("Superhero Academy", "Young heroes team up to solve puzzles and protect Metro City.", "Kids", 30, "PG"),
                ProgrammeTemplate("Animated Feature Presentation", "Family-friendly animated blockbuster fun for all ages on {channel}.", "Kids", 90, "G"),
                ProgrammeTemplate("Junior Explorers Club", "Curiosity-driven science, wildlife, and creative DIY quests.", "Kids", 30, "G")
            )
            key.contains("movie") || key.contains("cinema") || key.contains("hbo") || key.contains("star") || key.contains("film") -> listOf(
                ProgrammeTemplate("Action Premiere Showcase", "High-octane thriller featuring edge-of-your-seat stunts and suspense.", "Movies", 120, "13+"),
                ProgrammeTemplate("Cinema Directors Spotlight", "Critically acclaimed drama and behind-the-scenes featurette.", "Movies", 90, "PG13"),
                ProgrammeTemplate("Late Night Sci-Fi Vault", "Futuristic odyssey across uncharted galaxies on {channel}.", "Movies", 120, "16+"),
                ProgrammeTemplate("Weekend Matinee Hit", "Crowd-pleasing adventure comedy perfect for anytime streaming.", "Movies", 90, "PG")
            )
            key.contains("music") || key.contains("mtv") || key.contains("vh1") || key.contains("hits") -> listOf(
                ProgrammeTemplate("Top 40 Global Chart", "Non-stop countdown of today's biggest streaming anthems and videos.", "Music", 60, "PG"),
                ProgrammeTemplate("Afrobeats & Urban Vibes", "Fresh drops, exclusives, and live DJ mixes curated on {channel}.", "Music", 60, "PG"),
                ProgrammeTemplate("Acoustic Sessions Live", "Intimate studio performances and artist stories.", "Music", 30, "G"),
                ProgrammeTemplate("Throwback Classics Hour", "Golden era hits and unforgettable music videos.", "Music", 60, "PG")
            )
            key.contains("doc") || key.contains("discovery") || key.contains("geo") || key.contains("history") || key.contains("science") -> listOf(
                ProgrammeTemplate("Wild Horizons: Untamed Earth", "Ultra-HD wildlife cinematography exploring remote ecosystems.", "Documentary", 60, "G"),
                ProgrammeTemplate("Mega Engineering Frontiers", "Inside the world's boldest bridges, tunnels, and space missions.", "Documentary", 60, "G"),
                ProgrammeTemplate("Secrets of Ancient Civilizations", "Archaeological discoveries uncovering lost cities and empires.", "Documentary", 60, "PG")
            )
            else -> listOf(
                ProgrammeTemplate("Prime Entertainment Live", "Flagship variety, talk segments, and special celebrity guests on {channel}.", "Entertainment", 60, "PG"),
                ProgrammeTemplate("Drama Series Marathon", "Back-to-back gripping episodes from tonight's top-rated drama.", "Series", 60, "13+"),
                ProgrammeTemplate("Spotlight Reality Hour", "Unscripted challenges, surprises, and backstage moments.", "Entertainment", 60, "PG"),
                ProgrammeTemplate("Midnight Showcase", "Curated hits, comedy specials, and trending regional shows.", "Entertainment", 90, "13+")
            )
        }
    }

    fun isoToFlagEmoji(iso: String): String {
        val clean = iso.uppercase().take(2)
        if (clean == "IN") return "🇮🇳"
        if (clean == "AF") return "🎬"
        if (clean.length != 2 || !clean.all { it in 'A'..'Z' }) return "🌐"
        val first = Character.codePointAt(clean, 0) - 'A'.code + 0x1F1E6
        val second = Character.codePointAt(clean, 1) - 'A'.code + 0x1F1E6
        return String(Character.toChars(first)) + String(Character.toChars(second))
    }

    fun isoToDisplayName(iso: String): String {
        return when (iso.uppercase()) {
            "IN_GEO" -> "India Geo-Locked"
            "AF" -> "DMXplay+ TV"
            else -> runCatching { Locale("", iso.uppercase()).displayCountry.ifBlank { iso.uppercase() } }
                .getOrDefault(iso.uppercase())
        }
    }
}
