package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MovieDao {
    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun getAllFavorites(): Flow<List<FavoriteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorite(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE id = :id")
    suspend fun deleteFavoriteById(id: String)

    @Query("DELETE FROM favorites")
    suspend fun deleteAllFavorites()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorites(favorites: List<FavoriteEntity>)

    @androidx.room.Transaction
    suspend fun syncFavorites(favorites: List<FavoriteEntity>) {
        deleteAllFavorites()
        insertFavorites(favorites)
    }

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE id = :id LIMIT 1)")
    fun isFavorite(id: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE id = :id LIMIT 1)")
    suspend fun isFavoriteDirect(id: String): Boolean

    @Query("SELECT * FROM watch_history ORDER BY timestamp DESC")
    fun getAllHistory(): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM watch_history ORDER BY timestamp DESC")
    suspend fun getAllHistoryDirect(): List<HistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(history: HistoryEntity)

    @Query("DELETE FROM watch_history WHERE id = :id")
    suspend fun deleteHistoryById(id: String)

    @Query("DELETE FROM watch_history")
    suspend fun clearAllHistory()

    @Query("DELETE FROM watch_history WHERE subjectId = :subjectId OR subjectId = :altSubjectId OR subjectId = :cleanSubjectId")
    suspend fun deleteHistoryBySubject(subjectId: String, altSubjectId: String, cleanSubjectId: String)

    @Query("SELECT * FROM watch_history WHERE id = :id LIMIT 1")
    suspend fun getHistoryById(id: String): HistoryEntity?

    // Offline Playlists
    @Query("SELECT * FROM local_playlists ORDER BY createdAt DESC")
    fun getAllPlaylists(): Flow<List<LocalPlaylistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(playlist: LocalPlaylistEntity)

    @Query("DELETE FROM local_playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: String)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun clearPlaylistTracks(playlistId: String)

    @Query("SELECT * FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY addedAt DESC")
    fun getPlaylistTracks(playlistId: String): Flow<List<PlaylistTrackCrossRef>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addTrackToPlaylist(track: PlaylistTrackCrossRef)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackUri = :trackUri")
    suspend fun removeTrackFromPlaylist(playlistId: String, trackUri: String)

    // Synced Lyrics Cache
    @Query("SELECT * FROM cached_lyrics WHERE trackKey = :trackKey LIMIT 1")
    suspend fun getCachedLyrics(trackKey: String): CachedLyricsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCachedLyrics(entity: CachedLyricsEntity)

    @Query("DELETE FROM cached_lyrics WHERE trackKey = :trackKey")
    suspend fun deleteCachedLyrics(trackKey: String)

    // Private Vault
    @Query("SELECT * FROM vault_items ORDER BY addedAt DESC")
    fun getAllVaultItems(): Flow<List<VaultItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVaultItem(item: VaultItemEntity)

    @Query("DELETE FROM vault_items WHERE id = :id")
    suspend fun deleteVaultItem(id: String)

    // Downloader Hub Tasks
    @Query("SELECT * FROM download_tasks ORDER BY createdAt DESC")
    fun getAllDownloadTasks(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM download_tasks WHERE id = :id LIMIT 1")
    suspend fun getDownloadTaskById(id: String): DownloadTaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownloadTask(task: DownloadTaskEntity)

    @Query("DELETE FROM download_tasks WHERE id = :id")
    suspend fun deleteDownloadTask(id: String)

    // Scheduled Reminders (Live TV programmes, upcoming movies & series episodes)
    @Query("SELECT * FROM scheduled_reminders ORDER BY triggerAtMs ASC")
    fun getAllReminders(): Flow<List<ScheduledReminderEntity>>

    @Query("SELECT * FROM scheduled_reminders ORDER BY triggerAtMs ASC")
    suspend fun getAllRemindersDirect(): List<ScheduledReminderEntity>

    @Query("SELECT * FROM scheduled_reminders WHERE isTriggered = 0 AND triggerAtMs >= :nowMs ORDER BY triggerAtMs ASC")
    suspend fun getPendingReminders(nowMs: Long = System.currentTimeMillis()): List<ScheduledReminderEntity>

    @Query("SELECT * FROM scheduled_reminders WHERE id = :id LIMIT 1")
    suspend fun getReminderById(id: String): ScheduledReminderEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM scheduled_reminders WHERE id = :id LIMIT 1)")
    fun isReminderSet(id: String): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReminder(reminder: ScheduledReminderEntity)

    @Query("UPDATE scheduled_reminders SET isTriggered = 1 WHERE id = :id")
    suspend fun markReminderTriggered(id: String)

    @Query("DELETE FROM scheduled_reminders WHERE id = :id")
    suspend fun deleteReminder(id: String)

    // TikTok-style Recommendation Engine Interactions
    @Query("SELECT * FROM user_interactions ORDER BY timestampMs DESC LIMIT 500")
    fun getRecentInteractions(): Flow<List<UserInteractionEntity>>

    @Query("SELECT * FROM user_interactions ORDER BY timestampMs DESC LIMIT 500")
    suspend fun getRecentInteractionsDirect(): List<UserInteractionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInteraction(interaction: UserInteractionEntity)

    @Query("DELETE FROM user_interactions WHERE timestampMs < :olderThanMs")
    suspend fun pruneOldInteractions(olderThanMs: Long)
}

