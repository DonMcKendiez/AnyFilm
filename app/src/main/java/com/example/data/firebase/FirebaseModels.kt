package com.example.data.firebase

import androidx.annotation.Keep
import com.example.data.local.FavoriteEntity
import com.example.data.local.HistoryEntity
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class CloudUserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "DMXplay+ User",
    val email: String? = null,
    val photoUrl: String? = null,
    val activeProvider: String = "moviebox",
    val defaultStreamQuality: String = "1080p",
    val localIso: String = "in",
    val isPremium: Boolean = false,
    val subscriptionTier: String = "Standard Free",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "userId" to userId,
            "displayName" to displayName.take(80).ifBlank { "DMXplay+ User" },
            "email" to email?.take(160)?.takeIf { it.isNotBlank() },
            "photoUrl" to photoUrl?.take(500)?.takeIf { it.isNotBlank() },
            "activeProvider" to sanitizeProvider(activeProvider, allowTmdb = false),
            "defaultStreamQuality" to sanitizeQuality(defaultStreamQuality),
            "localIso" to localIso.take(10).ifBlank { "in" },
            "isPremium" to isPremium,
            "subscriptionTier" to subscriptionTier.take(50).ifBlank { "Standard Free" },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class CloudWatchlistItem(
    @DocumentId val id: String = "",
    val subjectId: String = "",
    val provider: String = "moviebox",
    val name: String = "",
    val poster: String = "",
    @get:PropertyName("isTvShow")
    @PropertyName("isTvShow")
    val isTvShow: Boolean = false,
    val rating: String? = null,
    val year: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "subjectId" to subjectId.take(128).ifBlank { "unknown" },
            "provider" to sanitizeProvider(provider, allowTmdb = true),
            "name" to name.take(200).ifBlank { "Untitled" },
            "poster" to poster.take(1000),
            "isTvShow" to isTvShow,
            "rating" to rating?.take(20)?.takeIf { it.isNotBlank() },
            "year" to year?.take(20)?.takeIf { it.isNotBlank() },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }

    fun toUpdateMap(): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "provider" to sanitizeProvider(provider, allowTmdb = true),
            "name" to name.take(200).ifBlank { "Untitled" },
            "poster" to poster.take(1000),
            "isTvShow" to isTvShow,
            "rating" to rating?.take(20)?.takeIf { it.isNotBlank() },
            "year" to year?.take(20)?.takeIf { it.isNotBlank() },
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }

    fun toFavoriteEntity(): FavoriteEntity {
        val prefixedId = when {
            id.startsWith("anifam_") || id.startsWith("castle_") || id.startsWith("mxplayer_") || id.startsWith("tmdb_") -> id
            provider == "anifam" -> "anifam_${subjectId.removePrefix("anifam_")}"
            provider == "castle" -> "castle_${subjectId.removePrefix("castle_")}"
            provider == "mxplayer" -> "mxplayer_${subjectId.removePrefix("mxplayer_")}"
            provider == "tmdb" -> "tmdb_${subjectId.removePrefix("tmdb_")}"
            else -> subjectId.removePrefix("moviebox_")
        }
        return FavoriteEntity(
            id = prefixedId,
            name = name,
            poster = poster,
            isTvShow = isTvShow,
            rating = rating,
            year = year,
            addedAt = (updatedAt ?: createdAt)?.toDate()?.time ?: System.currentTimeMillis()
        )
    }
}

@Keep
@IgnoreExtraProperties
data class CloudWatchHistoryItem(
    @DocumentId val id: String = "",
    val subjectId: String = "",
    val provider: String = "moviebox",
    val name: String = "",
    val poster: String = "",
    @get:PropertyName("isTvShow")
    @PropertyName("isTvShow")
    val isTvShow: Boolean = false,
    val season: Long = 0L,
    val episode: Long = 0L,
    val seeTime: Long = 0L,
    val totalTime: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> {
        return mapOf(
            "subjectId" to subjectId.take(128).ifBlank { "unknown" },
            "provider" to sanitizeProvider(provider, allowTmdb = true),
            "name" to name.take(200).ifBlank { "Untitled" },
            "poster" to poster.take(1000),
            "isTvShow" to isTvShow,
            "season" to season.coerceIn(0L, 200L),
            "episode" to episode.coerceIn(0L, 5000L),
            "seeTime" to seeTime.coerceAtLeast(0L),
            "totalTime" to totalTime.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    fun toUpdateMap(): Map<String, Any> {
        return mapOf(
            "provider" to sanitizeProvider(provider, allowTmdb = true),
            "name" to name.take(200).ifBlank { "Untitled" },
            "poster" to poster.take(1000),
            "isTvShow" to isTvShow,
            "season" to season.coerceIn(0L, 200L),
            "episode" to episode.coerceIn(0L, 5000L),
            "seeTime" to seeTime.coerceAtLeast(0L),
            "totalTime" to totalTime.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    fun toHistoryEntity(): HistoryEntity {
        val cleanSubject = subjectId
            .removePrefix("anifam_")
            .removePrefix("moviebox_")
            .removePrefix("castle_")
            .removePrefix("mxplayer_")
            .removePrefix("tmdb_")
        val prefixedSubject = when (provider) {
            "anifam" -> "anifam_$cleanSubject"
            "castle" -> "castle_$cleanSubject"
            "mxplayer" -> "mxplayer_$cleanSubject"
            "tmdb" -> "tmdb_$cleanSubject"
            else -> subjectId
        }
        val entityId = if (id.isNotBlank()) id else if (isTvShow) {
            "${provider}_${cleanSubject}_S${season}_E${episode}"
        } else {
            "${provider}_${cleanSubject}"
        }
        return HistoryEntity(
            id = entityId,
            subjectId = prefixedSubject,
            name = name,
            poster = poster,
            isTvShow = isTvShow,
            season = season.toInt(),
            episode = episode.toInt(),
            seeTime = seeTime,
            totalTime = totalTime,
            timestamp = (updatedAt ?: createdAt)?.toDate()?.time ?: System.currentTimeMillis()
        )
    }
}

fun sanitizeFirestoreId(raw: String): String {
    val sanitized = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
    return sanitized.ifBlank { "item_${System.currentTimeMillis()}" }
}

fun sanitizeProvider(raw: String, allowTmdb: Boolean = true): String {
    val normalized = raw.lowercase().trim()
    return when {
        normalized == "moviebox" -> "moviebox"
        normalized == "anifam" -> "anifam"
        normalized == "castle" -> "castle"
        normalized == "mxplayer" -> "mxplayer"
        allowTmdb && normalized == "tmdb" -> "tmdb"
        else -> "moviebox"
    }
}

fun sanitizeQuality(raw: String): String {
    return when (raw.trim()) {
        "Auto", "Highest", "1080p", "720p", "480p", "360p" -> raw.trim()
        else -> "1080p"
    }
}
