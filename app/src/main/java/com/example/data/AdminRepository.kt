package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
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
import java.security.SecureRandom

class AdminRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val random = SecureRandom()

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Admin must be signed in with Google.")
    }

    fun observeAllUsers(uid: String): Flow<List<UserProfile>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users"
        emitAll(
            db.collection(path)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun setUserBanStatus(
        targetUserId: String,
        banned: Boolean,
        reason: String,
    ): Result<Unit> {
        val path = "users/$targetUserId"
        return try {
            val myUid = requireUserId()
            require(targetUserId != myUid) { "Admin cannot ban their own account." }
            val safeReason = if (banned) {
                reason.trim().ifBlank { "Suspended by Administrator" }.take(240)
            } else {
                ""
            }
            db.collection("users").document(targetUserId).update(
                mapOf(
                    "banned" to banned,
                    "banReason" to safeReason,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeAllCatalogTracks(uid: String): Flow<List<CatalogTrack>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "catalog_tracks"
        emitAll(
            db.collection(path)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CatalogTrack::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeActiveCatalogTracks(uid: String): Flow<List<CatalogTrack>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "catalog_tracks"
        emitAll(
            db.collection(path)
                .whereEqualTo("active", true)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CatalogTrack::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    emit(emptyList())
                }
        )
    }

    suspend fun saveCatalogTrack(
        existingTrackId: String?,
        title: String,
        artist: String,
        mood: String,
        mp3Url: String,
        active: Boolean = true,
    ): Result<String> {
        val cleanTitle = title.trim().take(80)
        val cleanArtist = artist.trim().ifBlank { "Admin Studio" }.take(80)
        val cleanMood = mood.trim().ifBlank { "Chill" }.take(40)
        val cleanUrl = mp3Url.trim()

        val id = existingTrackId?.takeIf { it.isNotBlank() } ?: generateCatalogId("trk")
        val path = "catalog_tracks/$id"
        return try {
            val uid = requireUserId()
            require(cleanTitle.isNotBlank()) { "Song title is required." }
            require(cleanUrl.startsWith("https://") && cleanUrl.length in 10..500) {
                "Enter a valid HTTPS MP3 URL (https://...)."
            }
            val ref = db.collection("catalog_tracks").document(id)
            if (existingTrackId.isNullOrBlank()) {
                ref.set(
                    mapOf(
                        "trackId" to id,
                        "title" to cleanTitle,
                        "artist" to cleanArtist,
                        "mood" to cleanMood,
                        "mp3Url" to cleanUrl,
                        "active" to active,
                        "addedByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                ref.update(
                    mapOf(
                        "title" to cleanTitle,
                        "artist" to cleanArtist,
                        "mood" to cleanMood,
                        "mp3Url" to cleanUrl,
                        "active" to active,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleTrackActive(track: CatalogTrack): Result<Unit> {
        return saveCatalogTrack(
            existingTrackId = track.trackId,
            title = track.title,
            artist = track.artist,
            mood = track.mood,
            mp3Url = track.mp3Url,
            active = !track.active,
        ).map { Unit }
    }

    suspend fun deleteCatalogTrack(trackId: String): Result<Unit> {
        val path = "catalog_tracks/$trackId"
        return try {
            requireUserId()
            db.collection("catalog_tracks").document(trackId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeAllCatalogGames(uid: String): Flow<List<CatalogGame>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "catalog_games"
        emitAll(
            db.collection(path)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CatalogGame::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeActiveCatalogGames(uid: String): Flow<List<CatalogGame>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "catalog_games"
        emitAll(
            db.collection(path)
                .whereEqualTo("active", true)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CatalogGame::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    emit(emptyList())
                }
        )
    }

    suspend fun saveCatalogGame(
        existingGameId: String?,
        title: String,
        description: String,
        templateType: String,
        prompts: List<String>,
        active: Boolean = true,
    ): Result<String> {
        val cleanTitle = title.trim().take(80)
        val cleanDesc = description.trim().ifBlank { "Custom game created by Admin." }.take(240)
        val cleanPrompts = prompts.map { it.trim() }.filter { it.isNotBlank() }.take(30)
        val id = existingGameId?.takeIf { it.isNotBlank() } ?: generateCatalogId("gm")
        val path = "catalog_games/$id"
        return try {
            val uid = requireUserId()
            require(cleanTitle.isNotBlank()) { "Game title is required." }
            require(templateType in listOf("COUPLE_QUIZ", "TRUTH_OR_DARE", "WORD_SCRAMBLE", "HTML_WEB_GAME")) {
                "Unsupported game template."
            }
            val finalPrompts = if (templateType == "HTML_WEB_GAME") {
                val url = cleanPrompts.firstOrNull().orEmpty().take(500)
                require(url.startsWith("https://") && url.length >= 10) {
                    "HTML5 / Cloudflare Web Game URL must start with https://"
                }
                listOf(url)
            } else {
                require(cleanPrompts.isNotEmpty()) { "Add at least one prompt/question/word." }
                cleanPrompts
            }

            val ref = db.collection("catalog_games").document(id)
            if (existingGameId.isNullOrBlank()) {
                ref.set(
                    mapOf(
                        "gameId" to id,
                        "title" to cleanTitle,
                        "description" to cleanDesc,
                        "templateType" to templateType,
                        "prompts" to finalPrompts,
                        "active" to active,
                        "addedByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                ref.update(
                    mapOf(
                        "title" to cleanTitle,
                        "description" to cleanDesc,
                        "templateType" to templateType,
                        "prompts" to finalPrompts,
                        "active" to active,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleGameActive(game: CatalogGame): Result<Unit> {
        return saveCatalogGame(
            existingGameId = game.gameId,
            title = game.title,
            description = game.description,
            templateType = game.templateType,
            prompts = game.prompts,
            active = !game.active,
        ).map { Unit }
    }

    suspend fun deleteCatalogGame(gameId: String): Result<Unit> {
        val path = "catalog_games/$gameId"
        return try {
            requireUserId()
            db.collection("catalog_games").document(gameId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeWebRtcIceConfig(uid: String): Flow<WebRtcIceConfig?> = flow {
        if (uid.isBlank()) {
            emit(null)
            return@flow
        }
        val path = "app_config/webrtc_ice"
        emitAll(
            db.collection("app_config").document("webrtc_ice")
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            WebRtcIceConfig::class.java,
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
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    emit(null)
                }
        )
    }

    suspend fun saveWebRtcIceConfig(
        turnUrls: List<String>,
        turnUsername: String,
        turnCredential: String,
        meteredApiUrl: String,
        usePublicOpenRelay: Boolean,
    ): Result<Unit> {
        val path = "app_config/webrtc_ice"
        return try {
            val uid = requireUserId()
            val cleanUrls = turnUrls.map { it.trim() }.filter { it.isNotBlank() }.take(6)
            val cleanMeteredUrl = meteredApiUrl.trim()
            require(cleanMeteredUrl.isEmpty() || cleanMeteredUrl.startsWith("https://")) {
                "Metered/Cloudflare ICE URL must start with https://"
            }
            db.collection("app_config").document("webrtc_ice").set(
                mapOf(
                    "configId" to "webrtc_ice",
                    "turnUrls" to cleanUrls,
                    "turnUsername" to turnUsername.trim().take(256),
                    "turnCredential" to turnCredential.trim().take(256),
                    "meteredApiUrl" to cleanMeteredUrl.take(500),
                    "usePublicOpenRelay" to usePublicOpenRelay,
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private fun generateCatalogId(prefix: String): String {
        val chars = "abcdefghijklmnopqrstuvwxyz0123456789"
        val suffix = (1..10).map { chars[random.nextInt(chars.length)] }.joinToString("")
        return "${prefix}_$suffix"
    }

    companion object {
        const val PRIMARY_ADMIN_EMAIL = "koiralagopalpd@gmail.com"

        fun isPrimaryAdminEmail(email: String?): Boolean {
            return email?.trim()?.equals(PRIMARY_ADMIN_EMAIL, ignoreCase = true) == true
        }
    }
}
