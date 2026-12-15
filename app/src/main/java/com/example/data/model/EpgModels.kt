package com.example.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

data class EpgProgramme(
    val id: String,
    val channelId: String,
    val title: String,
    val description: String,
    val category: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val ratingBadge: String = "PG",
    val isLiveNow: Boolean = false,
    val isXmltvVerified: Boolean = false
) {
    val durationMinutes: Int
        get() = ((endTimeMs - startTimeMs) / 60_000L).toInt().coerceAtLeast(15)

    fun progressFraction(nowMs: Long = System.currentTimeMillis()): Float {
        val total = (endTimeMs - startTimeMs).coerceAtLeast(1L)
        return ((nowMs - startTimeMs).toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }
}

data class IptvGuideChannel(
    val channel: UnifiedChannel,
    val channelNumber: Int,
    val epgChannelId: String,
    val programmes: List<EpgProgramme>
) {
    fun currentProgramme(nowMs: Long = System.currentTimeMillis()): EpgProgramme? {
        return programmes.firstOrNull { nowMs in it.startTimeMs until it.endTimeMs }
            ?: programmes.firstOrNull()
    }

    fun nextProgramme(nowMs: Long = System.currentTimeMillis()): EpgProgramme? {
        val cur = currentProgramme(nowMs) ?: return null
        return programmes.firstOrNull { it.startTimeMs >= cur.endTimeMs }
            ?: programmes.firstOrNull { it.startTimeMs > nowMs }
    }
}

@JsonClass(generateAdapter = true)
data class IptvOrgChannelMeta(
    @Json(name = "id") val id: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "country") val country: String? = null,
    @Json(name = "categories") val categories: List<String>? = null,
    @Json(name = "logo") val logo: String? = null,
    @Json(name = "is_nsfw") val isNsfw: Boolean? = false
)

@JsonClass(generateAdapter = true)
data class IptvOrgGuideMeta(
    @Json(name = "channel") val channel: String? = null,
    @Json(name = "feed") val feed: String? = null,
    @Json(name = "site") val site: String? = null,
    @Json(name = "site_id") val siteId: String? = null,
    @Json(name = "site_name") val siteName: String? = null,
    @Json(name = "lang") val lang: String? = null
)
