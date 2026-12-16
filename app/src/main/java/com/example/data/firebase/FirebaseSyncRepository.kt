package com.example.data.firebase

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FirebaseSyncRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeUserProfile(userId: String): Flow<CloudUserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user profile observation" }
        val docRef = db.collection("users").document(uid)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            CloudUserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeWatchlist(userId: String): Flow<List<CloudWatchlistItem>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user watchlist observation" }
        val colRef = db.collection("users").document(uid).collection("watchlist")
        emitAll(
            colRef.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudWatchlistItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, colRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeWatchHistory(userId: String): Flow<List<CloudWatchHistoryItem>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user history observation" }
        val colRef = db.collection("users").document(uid).collection("history")
        emitAll(
            colRef.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudWatchHistoryItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, colRef.path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(
        displayName: String,
        email: String?,
        photoUrl: String?,
        activeProvider: String,
        defaultStreamQuality: String,
        localIso: String
    ): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val safeUid = sanitizeFirestoreId(uid)
            val docRef = db.collection("users").document(safeUid)
            docPath = docRef.path
            val existing = docRef.get().await()
            val cleanName = displayName.trim().take(80).ifBlank { "DMXplay+ User" }
            val cleanProvider = sanitizeProvider(activeProvider, allowTmdb = false)
            val cleanQuality = sanitizeQuality(defaultStreamQuality)
            val cleanIso = localIso.trim().take(10).ifBlank { "in" }.let { if (it.length < 2) "in" else it }

            if (!existing.exists()) {
                val profile = CloudUserProfile(
                    userId = safeUid,
                    displayName = cleanName,
                    email = email?.trim()?.take(160)?.takeIf { it.isNotBlank() },
                    photoUrl = photoUrl?.trim()?.take(500)?.takeIf { it.isNotBlank() },
                    activeProvider = cleanProvider,
                    defaultStreamQuality = cleanQuality,
                    localIso = cleanIso
                )
                docRef.set(profile.toCreateMap()).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                val existingName = existing.getString("displayName") ?: ""
                if (existingName.isBlank() && cleanName.isNotBlank()) {
                    updates["displayName"] = cleanName
                }
                if (!email.isNullOrBlank()) {
                    updates["email"] = email.trim().take(160)
                }
                if (!photoUrl.isNullOrBlank()) {
                    updates["photoUrl"] = photoUrl.trim().take(500)
                }
                if (updates.size > 1) {
                    docRef.update(updates).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateUserProfilePreferences(
        displayName: String? = null,
        photoUrl: String? = null,
        activeProvider: String? = null,
        defaultStreamQuality: String? = null,
        localIso: String? = null
    ): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = sanitizeFirestoreId(requireUserId())
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            displayName?.trim()?.take(80)?.takeIf { it.isNotBlank() }?.let {
                updates["displayName"] = it
            }
            photoUrl?.trim()?.take(500)?.takeIf { it.isNotBlank() }?.let {
                updates["photoUrl"] = it
            }
            activeProvider?.let {
                updates["activeProvider"] = sanitizeProvider(it, allowTmdb = false)
            }
            defaultStreamQuality?.let {
                updates["defaultStreamQuality"] = sanitizeQuality(it)
            }
            localIso?.trim()?.take(10)?.takeIf { it.length >= 2 }?.let {
                updates["localIso"] = it
            }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateSubscriptionTier(
        isPremium: Boolean,
        subscriptionTier: String
    ): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = sanitizeFirestoreId(requireUserId())
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val updates = mapOf(
                "isPremium" to isPremium,
                "subscriptionTier" to subscriptionTier.trim().take(50).ifBlank { "Standard Free" },
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertWatchlistItem(itemId: String, item: CloudWatchlistItem): Result<Unit> {
        var docPath = "users/unauthenticated/watchlist/$itemId"
        return try {
            val uid = sanitizeFirestoreId(requireUserId())
            val safeId = sanitizeFirestoreId(itemId)
            val docRef = db.collection("users").document(uid).collection("watchlist").document(safeId)
            docPath = docRef.path
            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                docRef.update(item.toUpdateMap()).await()
            } else {
                docRef.set(item.toCreateMap()).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun removeWatchlistItem(itemId: String): Result<Unit> {
        var docPath = "users/unauthenticated/watchlist/$itemId"
        return try {
            val uid = sanitizeFirestoreId(requireUserId())
            val safeId = sanitizeFirestoreId(itemId)
            val docRef = db.collection("users").document(uid).collection("watchlist").document(safeId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertHistoryItem(historyId: String, item: CloudWatchHistoryItem): Result<Unit> {
        var docPath = "users/unauthenticated/history/$historyId"
        return try {
            val uid = sanitizeFirestoreId(requireUserId())
            val safeId = sanitizeFirestoreId(historyId)
            val docRef = db.collection("users").document(uid).collection("history").document(safeId)
            docPath = docRef.path
            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                docRef.update(item.toUpdateMap()).await()
            } else {
                docRef.set(item.toCreateMap()).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun removeHistoryItem(historyId: String): Result<Unit> {
        var docPath = "users/unauthenticated/history/$historyId"
        return try {
            val uid = sanitizeFirestoreId(requireUserId())
            val safeId = sanitizeFirestoreId(historyId)
            val docRef = db.collection("users").document(uid).collection("history").document(safeId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun removeHistoryBySubject(subjectId: String): Result<Unit> {
        var colPath = "users/unauthenticated/history"
        return try {
            val uid = sanitizeFirestoreId(requireUserId())
            val cleanSubject = subjectId.removePrefix("anifam_").removePrefix("moviebox_").removePrefix("castle_").removePrefix("mxplayer_")
            val colRef = db.collection("users").document(uid).collection("history")
            colPath = colRef.path
            val docs = colRef.get().await()
            val batch = db.batch()
            var count = 0
            docs.documents.forEach { doc ->
                val sId = doc.getString("subjectId") ?: ""
                val cleanDocSubject = sId.removePrefix("anifam_").removePrefix("moviebox_").removePrefix("castle_").removePrefix("mxplayer_")
                if (sId == subjectId || cleanDocSubject == cleanSubject || doc.id.startsWith("${cleanSubject}_")) {
                    batch.delete(doc.reference)
                    count++
                }
            }
            if (count > 0) {
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, colPath)
            Result.failure(e)
        }
    }
}
