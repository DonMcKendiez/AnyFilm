package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val id: String,
    val name: String,
    val poster: String,
    val isTvShow: Boolean,
    val rating: String? = null,
    val year: String? = null,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "watch_history")
data class HistoryEntity(
    @PrimaryKey val id: String, // format: subjectId or subjectId_S{season}_E{episode}
    val subjectId: String,
    val name: String,
    val poster: String,
    val isTvShow: Boolean,
    val season: Int,
    val episode: Int,
    val seeTime: Long,      // Playback progress position in ms
    val totalTime: Long,    // Total media duration in ms
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "local_playlists")
data class LocalPlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "playlist_tracks", primaryKeys = ["playlistId", "trackUri"])
data class PlaylistTrackCrossRef(
    val playlistId: String,
    val trackUri: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "cached_lyrics")
data class CachedLyricsEntity(
    @PrimaryKey val trackKey: String,
    val title: String,
    val artist: String,
    val lrcContent: String,
    val plainContent: String,
    val source: String, // LRCLIB | LYRICS_OVH | GEMINI_AI | SPEECH | MANUAL
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "vault_items")
data class VaultItemEntity(
    @PrimaryKey val id: String,
    val originalTitle: String,
    val mediaType: String, // VIDEO | AUDIO | PHOTO
    val mimeType: String,
    val internalFilePath: String,
    val sizeBytes: Long,
    val durationMs: Long = 0L,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "download_tasks")
data class DownloadTaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val sourcePlatform: String, // YOUTUBE | MUSIC | SOCIAL | STREAM
    val sourceUrl: String,
    val formatLabel: String, // e.g. "MP4 720p", "MP3 320k"
    val localFilePath: String = "",
    val thumbnailUrl: String = "",
    val progress: Int = 0,
    val status: String = "QUEUED", // QUEUED | DOWNLOADING | PAUSED | COMPLETED | FAILED
    val bytesTotal: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "scheduled_reminders")
data class ScheduledReminderEntity(
    @PrimaryKey val id: String,
    val reminderType: String, // EPG_PROGRAMME | UPCOMING_MOVIE | TRACKED_SERIES
    val title: String,
    val subtitle: String = "",
    val posterOrLogoUrl: String = "",
    val triggerAtMs: Long,
    val channelId: String = "",
    val channelName: String = "",
    val subjectId: String = "",
    val isTvShow: Boolean = false,
    val provider: String = "",
    val isTriggered: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "user_interactions")
data class UserInteractionEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val title: String,
    val mediaType: String, // MOVIE | SERIES | ANIME | LIVE
    val genreIdsCsv: String = "",
    val actorIdsCsv: String = "",
    val signalType: String, // COMPLETE | REPLAY | LIKE | REMIND | TRAILER_DWELL | ACTOR_TAP | SKIP
    val weight: Double,
    val timestampMs: Long = System.currentTimeMillis()
)

