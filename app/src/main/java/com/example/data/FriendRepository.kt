package com.example.data

import com.example.shared.GChatContract

import android.content.Context
import android.util.Base64
import com.example.R
import com.example.crypto.RoomCrypto
import com.example.media.ChatMediaLimits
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

data class PrivateInviteBootstrap(
    val roomId: String,
    val autoSecret: String,
)

class FriendRepository(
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
            ?: throw IllegalStateException("User must be signed in with Google.")
    }

    suspend fun registerDirectory(
        displayName: String,
        email: String?,
    ): Result<String> {
        val uid = auth.currentUser?.uid
        val path = "users/${uid ?: "unauthenticated"}"
        return try {
            val resolvedUid = requireUserId()
            val normalizedEmail = email?.trim()?.lowercase().orEmpty().take(120)
            val isPrimaryAdmin = AdminRepository.isPrimaryAdminEmail(normalizedEmail)
            val fallbackName = if (isPrimaryAdmin) {
                "G Chat"
            } else {
                displayName.trim().ifBlank { "Member" }.take(60)
            }
            val userRef = db.collection(GChatContract.Collections.Users).document(resolvedUid)
            val existingUser = userRef.get().await()
            val existingUsername = existingUser.getString("username")
                ?.trim()
                ?.lowercase()
                ?.takeIf { it.matches(USERNAME_REGEX) }

            val targetAdminUsername = existingUsername ?: "g_chat"
            val adminUsernameRef = if (isPrimaryAdmin) db.collection(GChatContract.Collections.Usernames).document(targetAdminUsername) else null
            val existingAdminUsernameSnap = adminUsernameRef?.get()?.await()
            val canClaimAdminUsername = isPrimaryAdmin &&
                adminUsernameRef != null &&
                existingAdminUsernameSnap != null &&
                (!existingAdminUsernameSnap.exists() || existingAdminUsernameSnap.getString("userId") == resolvedUid)

            val friendCode = when {
                isPrimaryAdmin && canClaimAdminUsername -> targetAdminUsername
                existingUsername != null -> existingUsername
                else -> existingUser.getString("friendCode")
                    ?.takeIf { it.matches(Regex("^[a-zA-Z0-9_.-]{3,32}$")) }
                    ?: friendCodeForUid(resolvedUid)
            }

            val persistedName = if (isPrimaryAdmin) {
                "G Chat"
            } else {
                existingUser.getString("displayName")
                    ?.takeIf { it.isNotBlank() }
                    ?: fallbackName
            }

            val friendCodeRef = db.collection(GChatContract.Collections.FriendCodes).document(friendCode)
            val existingCodeSnap = friendCodeRef.get().await()
            val canWriteFriendCode = !existingCodeSnap.exists() || existingCodeSnap.getString("userId") == resolvedUid

            val emailHash = if (normalizedEmail.isNotBlank()) RoomCrypto.sha256Hex(normalizedEmail) else ""
            val emailRef = if (emailHash.isNotBlank()) db.collection(GChatContract.Collections.EmailLookup).document(emailHash) else null
            val existingEmailSnap = emailRef?.get()?.await()
            val canWriteEmailLookup = emailRef != null &&
                existingEmailSnap != null &&
                (!existingEmailSnap.exists() || existingEmailSnap.getString("userId") == resolvedUid)

            val batch = db.batch()
            if (!existingUser.exists()) {
                batch.set(
                    userRef,
                    mapOf(
                        "userId" to resolvedUid,
                        "displayName" to persistedName,
                        "username" to if (isPrimaryAdmin && canClaimAdminUsername) targetAdminUsername else "",
                        "email" to normalizedEmail,
                        "friendCode" to friendCode,
                        "ageVerified18Plus" to true,
                        "acceptedTerms" to isPrimaryAdmin,
                        "onboardingCompleted" to isPrimaryAdmin,
                        "avatarBase64" to "",
                        "passwordSalt" to "",
                        "passwordHash" to "",
                        "privatePresenceMode" to "BUSY",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            } else {
                val updates = mutableMapOf<String, Any>(
                    "friendCode" to friendCode,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (normalizedEmail.isNotBlank() && existingUser.getString("email").isNullOrBlank()) {
                    updates["email"] = normalizedEmail
                }
                if (isPrimaryAdmin) {
                    updates["displayName"] = "G Chat"
                    updates["acceptedTerms"] = true
                    updates["onboardingCompleted"] = true
                    updates["ageVerified18Plus"] = true
                    if (canClaimAdminUsername) {
                        updates["username"] = targetAdminUsername
                    }
                } else if (existingUser.getString("displayName").isNullOrBlank()) {
                    updates["displayName"] = persistedName
                }
                batch.update(userRef, updates)
            }

            if (canClaimAdminUsername && adminUsernameRef != null) {
                batch.set(
                    adminUsernameRef,
                    mapOf(
                        "username" to targetAdminUsername,
                        "userId" to resolvedUid,
                        "displayName" to persistedName,
                        "friendCode" to friendCode,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }

            if (canWriteFriendCode) {
                batch.set(
                    friendCodeRef,
                    mapOf(
                        "friendCode" to friendCode,
                        "userId" to resolvedUid,
                        "displayName" to persistedName,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }

            if (canWriteEmailLookup && emailRef != null) {
                batch.set(
                    emailRef,
                    mapOf(
                        "emailHash" to emailHash,
                        "userId" to resolvedUid,
                        "displayName" to persistedName,
                        "friendCode" to friendCode,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }

            batch.commit().await()
            Result.success(friendCode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun isUsernameAvailable(rawUsername: String): Result<Boolean> {
        val clean = normalizeUsername(rawUsername)
        return try {
            val uid = requireUserId()
            if (!clean.matches(USERNAME_REGEX) || clean in RESERVED_USERNAMES) {
                return Result.success(false)
            }
            val snap = db.collection(GChatContract.Collections.Usernames).document(clean).get().await()
            val owner = snap.getString("userId")
            Result.success(!snap.exists() || owner == uid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun completeOnboardingProfile(
        displayName: String,
        rawUsername: String,
        email: String?,
        ageVerified18Plus: Boolean,
        passwordSalt: String,
        passwordHash: String,
    ): Result<String> {
        val uid = auth.currentUser?.uid
        val path = "users/${uid ?: "unauthenticated"}"
        return try {
            val resolvedUid = requireUserId()
            val cleanUsername = normalizeUsername(rawUsername)
            require(cleanUsername.matches(USERNAME_REGEX) && cleanUsername !in RESERVED_USERNAMES) {
                "Username must be 3-24 lowercase letters, numbers, dots, or underscores."
            }
            val normalizedEmail = email?.trim()?.lowercase().orEmpty().take(120)
            val safeName = if (AdminRepository.isPrimaryAdminEmail(normalizedEmail)) {
                "G Chat"
            } else {
                displayName.trim().ifBlank { cleanUsername }.take(60)
            }
            require(passwordSalt.length == 32 && passwordHash.length == 64) {
                "Set a valid App Password to protect your account."
            }

            val userRef = db.collection(GChatContract.Collections.Users).document(resolvedUid)
            val usernameRef = db.collection(GChatContract.Collections.Usernames).document(cleanUsername)
            val newFriendCodeRef = db.collection(GChatContract.Collections.FriendCodes).document(cleanUsername)
            val emailHash = if (normalizedEmail.isNotBlank()) RoomCrypto.sha256Hex(normalizedEmail) else ""
            val emailRef = if (emailHash.isNotBlank()) db.collection(GChatContract.Collections.EmailLookup).document(emailHash) else null

            val friendCode = db.runTransaction { tx ->
                // Read ALL documents before performing any writes in the transaction
                val userSnap = tx.get(userRef)
                val claimSnap = tx.get(usernameRef)
                val newFriendCodeSnap = tx.get(newFriendCodeRef)
                if (claimSnap.exists() && claimSnap.getString("userId") != resolvedUid) {
                    throw IllegalStateException("G Code @$cleanUsername is already taken. Try another one.")
                }
                if (newFriendCodeSnap.exists() && newFriendCodeSnap.getString("userId") != resolvedUid) {
                    throw IllegalStateException("G Code @$cleanUsername is already taken. Try another one.")
                }

                val code = cleanUsername
                val oldUsername = userSnap.getString("username").orEmpty().trim().lowercase()
                val oldFriendCode = userSnap.getString("friendCode").orEmpty().trim()

                val oldUsernameRef = if (oldUsername.isNotBlank() &&
                    oldUsername != cleanUsername &&
                    oldUsername.matches(USERNAME_REGEX)
                ) {
                    db.collection(GChatContract.Collections.Usernames).document(oldUsername)
                } else null
                val oldUsernameSnap = oldUsernameRef?.let { tx.get(it) }

                val oldFriendCodeRef = if (oldFriendCode.isNotBlank() &&
                    oldFriendCode != code &&
                    oldFriendCode.matches(Regex("^[a-zA-Z0-9_.-]{3,32}$"))
                ) {
                    db.collection(GChatContract.Collections.FriendCodes).document(oldFriendCode)
                } else null
                val oldFriendCodeSnap = oldFriendCodeRef?.let { tx.get(it) }

                val existingEmailSnap = emailRef?.let { tx.get(it) }
                val canWriteEmail = emailRef != null &&
                    existingEmailSnap != null &&
                    (!existingEmailSnap.exists() || existingEmailSnap.getString("userId") == resolvedUid)

                if (!userSnap.exists()) {
                    tx.set(
                        userRef,
                        mapOf(
                            "userId" to resolvedUid,
                            "displayName" to safeName,
                            "username" to cleanUsername,
                            "email" to normalizedEmail,
                            "friendCode" to code,
                            "ageVerified18Plus" to ageVerified18Plus,
                            "acceptedTerms" to true,
                            "onboardingCompleted" to true,
                            "avatarBase64" to "",
                            "passwordSalt" to passwordSalt,
                            "passwordHash" to passwordHash,
                            "privatePresenceMode" to "BUSY",
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                } else {
                    val updates = mutableMapOf<String, Any>(
                        "displayName" to safeName,
                        "username" to cleanUsername,
                        "friendCode" to code,
                        "ageVerified18Plus" to ageVerified18Plus,
                        "acceptedTerms" to true,
                        "onboardingCompleted" to true,
                        "passwordSalt" to passwordSalt,
                        "passwordHash" to passwordHash,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    if (normalizedEmail.isNotBlank()) {
                        updates["email"] = normalizedEmail
                    }
                    tx.update(userRef, updates)
                }

                if (oldUsernameRef != null &&
                    oldUsernameSnap != null &&
                    oldUsernameSnap.exists() &&
                    oldUsernameSnap.getString("userId") == resolvedUid
                ) {
                    tx.delete(oldUsernameRef)
                }
                if (oldFriendCodeRef != null &&
                    oldFriendCodeSnap != null &&
                    oldFriendCodeSnap.exists() &&
                    oldFriendCodeSnap.getString("userId") == resolvedUid
                ) {
                    tx.delete(oldFriendCodeRef)
                }

                tx.set(
                    usernameRef,
                    mapOf(
                        "username" to cleanUsername,
                        "userId" to resolvedUid,
                        "displayName" to safeName,
                        "friendCode" to code,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                tx.set(
                    newFriendCodeRef,
                    mapOf(
                        "friendCode" to code,
                        "userId" to resolvedUid,
                        "displayName" to safeName,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                if (canWriteEmail && emailRef != null) {
                    tx.set(
                        emailRef,
                        mapOf(
                            "emailHash" to emailHash,
                            "userId" to resolvedUid,
                            "displayName" to safeName,
                            "friendCode" to code,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }
                code
            }.await()

            Result.success(friendCode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfileDetails(
        profile: UserProfile,
        newDisplayName: String,
        newAvatarBase64: String,
        newPrivatePresenceMode: String,
        newPasswordSalt: String? = null,
        newPasswordHash: String? = null,
    ): Result<Unit> {
        val path = "users/${profile.userId}"
        return try {
            val uid = requireUserId()
            require(uid == profile.userId) { "Unauthorized profile update." }
            val safeName = if (AdminRepository.isPrimaryAdminEmail(profile.email)) {
                "G Chat"
            } else {
                newDisplayName.trim().ifBlank { "Member" }.take(60)
            }
            val safeAvatar = newAvatarBase64.take(40_000)
            val safeMode = if (newPrivatePresenceMode.uppercase() == "OFFLINE") "OFFLINE" else "BUSY"

            val updates = mutableMapOf<String, Any>(
                "displayName" to safeName,
                "avatarBase64" to safeAvatar,
                "privatePresenceMode" to safeMode,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (!newPasswordSalt.isNullOrBlank() && !newPasswordHash.isNullOrBlank()) {
                updates["passwordSalt"] = newPasswordSalt
                updates["passwordHash"] = newPasswordHash
            }

            val batch = db.batch()
            batch.update(db.collection(GChatContract.Collections.Users).document(uid), updates)

            if (profile.friendCode.isNotBlank()) {
                val fcRef = db.collection(GChatContract.Collections.FriendCodes).document(profile.friendCode)
                val fcSnap = fcRef.get().await()
                if (!fcSnap.exists() || fcSnap.getString("userId") == uid) {
                    batch.set(
                        fcRef,
                        mapOf(
                            "friendCode" to profile.friendCode,
                            "userId" to uid,
                            "displayName" to safeName,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }
            }
            if (profile.username.isNotBlank()) {
                val uRef = db.collection(GChatContract.Collections.Usernames).document(profile.username)
                val uSnap = uRef.get().await()
                if (!uSnap.exists() || uSnap.getString("userId") == uid) {
                    batch.set(
                        uRef,
                        mapOf(
                            "username" to profile.username,
                            "userId" to uid,
                            "displayName" to safeName,
                            "friendCode" to profile.friendCode,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }
            }
            if (profile.email.isNotBlank()) {
                val emailHash = RoomCrypto.sha256Hex(profile.email.trim().lowercase())
                val eRef = db.collection(GChatContract.Collections.EmailLookup).document(emailHash)
                val eSnap = eRef.get().await()
                if (!eSnap.exists() || eSnap.getString("userId") == uid) {
                    batch.set(
                        eRef,
                        mapOf(
                            "emailHash" to emailHash,
                            "userId" to uid,
                            "displayName" to safeName,
                            "friendCode" to profile.friendCode,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun ensureAdminSupportFriendship(
        adminUid: String,
        adminDisplayName: String = "G Chat",
        myDisplayName: String,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        if (adminUid.isBlank() || uid == adminUid) return Result.success(Unit)
        val normalizedAdminName = adminDisplayName.trim().let {
            if (it.isBlank() || it.equals("G", ignoreCase = true) || it.contains("gopal", ignoreCase = true)) {
                "G Chat"
            } else {
                it.take(60)
            }
        }
        val pairId = Friendship.pairIdFor(uid, adminUid)
        val path = "friendships/$pairId"
        return try {
            val pairRef = db.collection(GChatContract.Collections.Friendships).document(pairId)
            val snap = pairRef.get().await()
            if (!snap.exists()) {
                pairRef.set(
                    mapOf(
                        "memberUids" to listOf(uid, adminUid).sorted(),
                        "requesterUid" to uid,
                        "requesterName" to myDisplayName.trim().ifBlank { "Member" }.take(60),
                        "recipientUid" to adminUid,
                        "recipientName" to normalizedAdminName,
                        "status" to "ACCEPTED",
                        "isAdminSupport" to true,
                        "call" to CallState().toMap(),
                        "privateInviteStatus" to "NONE",
                        "privateInviteByUid" to "",
                        "privateInviteByName" to "",
                        "privateRoomId" to "",
                        "privateAutoKey" to "",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun submitUserReport(
        reportedUid: String,
        reportedName: String,
        reporterName: String,
        pairId: String,
        reason: String,
        details: String,
    ): Result<Unit> {
        val path = "reports"
        return try {
            val uid = requireUserId()
            require(reportedUid.isNotBlank() && reportedUid != uid) { "Invalid reported user." }
            val cleanReason = reason.trim().ifBlank { "Harassment / Abuse" }.take(80)
            val cleanDetails = details.trim().take(500)
            db.collection(GChatContract.Collections.Reports).document().set(
                mapOf(
                    "reporterUid" to uid,
                    "reporterName" to reporterName.trim().ifBlank { "Member" }.take(60),
                    "reportedUid" to reportedUid,
                    "reportedName" to reportedName.trim().ifBlank { "User" }.take(60),
                    "pairId" to pairId.trim().take(128),
                    "reason" to cleanReason,
                    "details" to cleanDetails,
                    "status" to "OPEN",
                    "reviewedByUid" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeMyUserProfile(uid: String): Flow<UserProfile?> = flow {
        if (uid.isBlank()) {
            emit(null)
            return@flow
        }
        val path = "users/$uid"
        emitAll(
            db.collection(GChatContract.Collections.Users)
                .document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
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

    suspend fun updatePresence(
        displayName: String,
        online: Boolean,
        friendUids: List<String>,
        mood: String = "",
        typingToId: String = "",
        typingAtMs: Long = 0L,
        username: String = "",
        avatarBase64: String = "",
        activityStatus: String = "",
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        val path = "presence/$uid"
        return try {
            val safeName = displayName.trim().ifBlank { "Member" }.take(60)
            db.collection(GChatContract.Collections.Presence).document(uid).set(
                mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "username" to normalizeUsername(username).take(24),
                    "avatarBase64" to avatarBase64.take(40_000),
                    "activityStatus" to if (activityStatus == "PRIVATE") "PRIVATE" else "",
                    "online" to online,
                    "lastSeenMs" to System.currentTimeMillis(),
                    "friendUids" to friendUids.distinct().take(50),
                    "mood" to mood.trim().take(40),
                    "typingToId" to typingToId.trim().take(128),
                    "typingAtMs" to typingAtMs.coerceAtLeast(0L),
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

    fun observeFriendships(uid: String): Flow<List<Friendship>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "friendships"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Friendship::class.java,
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

    fun observeFriendsPresence(uid: String): Flow<Map<String, UserPresence>> = flow {
        if (uid.isBlank()) {
            emit(emptyMap())
            return@flow
        }
        val path = "presence"
        emitAll(
            db.collection(path)
                .whereArrayContains("friendUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        UserPresence::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).associateBy { it.userId }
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

    fun observeFriendMessages(pairId: String, uid: String): Flow<List<FriendMessage>> = flow {
        if (pairId.isBlank() || uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "friendships/$pairId/messages"
        emitAll(
            db.collection(GChatContract.Collections.Friendships).document(pairId).collection(GChatContract.Subcollections.Messages)
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FriendMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp(0, 0) }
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

    suspend fun sendFriendRequest(rawQuery: String, myDisplayName: String): Result<String> {
        val query = rawQuery.trim()
        return try {
            val myUid = requireUserId()
            require(query.isNotBlank()) { "Enter your friend's G Code (@username) or Gmail." }

            val targetUid: String
            val targetName: String
            val looksLikeEmail = query.contains("@") &&
                !query.startsWith("@") &&
                query.substringAfter("@").contains(".")
            val looksLikeLegacyCode = query.uppercase().matches(Regex("^G-[A-Z0-9]{6}$"))

            if (looksLikeEmail) {
                val hash = RoomCrypto.sha256Hex(query.lowercase())
                val snap = db.collection(GChatContract.Collections.EmailLookup).document(hash).get().await()
                if (!snap.exists()) {
                    return Result.failure(IllegalArgumentException("No account found with that Gmail. Make sure they signed in first."))
                }
                targetUid = snap.getString("userId").orEmpty()
                targetName = snap.getString("displayName").orEmpty().ifBlank { "Friend" }
            } else if (looksLikeLegacyCode) {
                val code = query.uppercase()
                val snap = db.collection(GChatContract.Collections.FriendCodes).document(code).get().await()
                if (!snap.exists()) {
                    return Result.failure(IllegalArgumentException("No user found with G Code $code."))
                }
                targetUid = snap.getString("userId").orEmpty()
                targetName = snap.getString("displayName").orEmpty().ifBlank { "Friend" }
            } else {
                val cleanUsername = normalizeUsername(query)
                if (cleanUsername.matches(USERNAME_REGEX)) {
                    val uSnap = db.collection(GChatContract.Collections.Usernames).document(cleanUsername).get().await()
                    if (uSnap.exists()) {
                        targetUid = uSnap.getString("userId").orEmpty()
                        targetName = uSnap.getString("displayName").orEmpty().ifBlank { "Friend" }
                    } else {
                        val fcSnap = db.collection(GChatContract.Collections.FriendCodes).document(cleanUsername).get().await()
                        val codeUpper = query.uppercase()
                        val upperSnap = if (!fcSnap.exists() && codeUpper.matches(Regex("^[a-zA-Z0-9_.-]{3,32}$"))) {
                            db.collection(GChatContract.Collections.FriendCodes).document(codeUpper).get().await()
                        } else null
                        val resolvedSnap = when {
                            fcSnap.exists() -> fcSnap
                            upperSnap != null && upperSnap.exists() -> upperSnap
                            else -> null
                        }
                        if (resolvedSnap != null) {
                            targetUid = resolvedSnap.getString("userId").orEmpty()
                            targetName = resolvedSnap.getString("displayName").orEmpty().ifBlank { "Friend" }
                        } else {
                            return Result.failure(IllegalArgumentException("No user found with G Code @$cleanUsername."))
                        }
                    }
                } else {
                    val code = query.trim().removePrefix("@")
                    require(code.matches(Regex("^[a-zA-Z0-9_.-]{3,32}$"))) {
                        "Enter a valid G Code (@username) or Gmail."
                    }
                    val snap = db.collection(GChatContract.Collections.FriendCodes).document(code).get().await()
                        .let { if (it.exists()) it else db.collection(GChatContract.Collections.FriendCodes).document(code.uppercase()).get().await() }
                    if (!snap.exists()) {
                        return Result.failure(IllegalArgumentException("No user found with G Code $code."))
                    }
                    targetUid = snap.getString("userId").orEmpty()
                    targetName = snap.getString("displayName").orEmpty().ifBlank { "Friend" }
                }
            }

            if (targetUid.isBlank()) {
                return Result.failure(IllegalStateException("Invalid friend lookup record."))
            }
            if (targetUid == myUid) {
                return Result.failure(IllegalArgumentException("You cannot send a friend request to yourself."))
            }

            val pairId = Friendship.pairIdFor(myUid, targetUid)
            val pairRef = db.collection(GChatContract.Collections.Friendships).document(pairId)
            val existing = try {
                pairRef.get().await()
            } catch (_: Exception) {
                null
            }
            if (existing != null && existing.exists()) {
                val status = existing.getString("status")
                return if (status == "ACCEPTED") {
                    Result.failure(IllegalStateException("You are already friends with $targetName."))
                } else {
                    Result.failure(IllegalStateException("A friend request already exists with $targetName."))
                }
            }

            val safeMyName = myDisplayName.trim().ifBlank { "Member" }.take(60)
            val safeTargetName = targetName.trim().ifBlank { "Friend" }.take(60)
            val payload = mapOf(
                "memberUids" to listOf(myUid, targetUid).sorted(),
                "requesterUid" to myUid,
                "requesterName" to safeMyName,
                "recipientUid" to targetUid,
                "recipientName" to safeTargetName,
                "status" to "PENDING",
                "isAdminSupport" to false,
                "call" to CallState().toMap(),
                "privateInviteStatus" to "NONE",
                "privateInviteByUid" to "",
                "privateInviteByName" to "",
                "privateRoomId" to "",
                "privateAutoKey" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            pairRef.set(payload).await()
            Result.success(safeTargetName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "friendships")
            Result.failure(e)
        }
    }

    suspend fun acceptFriendRequest(friendship: Friendship): Result<Unit> {
        val path = "friendships/${friendship.id}"
        return try {
            val myUid = requireUserId()
            require(friendship.recipientUid == myUid && friendship.status == "PENDING") {
                "Cannot accept this friend request."
            }
            db.collection(GChatContract.Collections.Friendships).document(friendship.id).update(
                mapOf(
                    "status" to "ACCEPTED",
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

    suspend fun declineOrRemoveFriend(pairId: String): Result<Unit> {
        val path = "friendships/$pairId"
        return try {
            requireUserId()
            db.collection(GChatContract.Collections.Friendships).document(pairId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun sendFriendMessage(
        friendship: Friendship,
        text: String,
        myDisplayName: String,
        replyToId: String = "",
        replyPreview: String = "",
    ): Result<Unit> {
        val path = "friendships/${friendship.id}/messages"
        return try {
            val uid = requireUserId()
            require(uid in friendship.memberUids && friendship.status == "ACCEPTED") {
                "You must be friends to send messages."
            }
            val cleanText = text.trim()
            require(cleanText.isNotEmpty()) { "Message cannot be empty." }
            val msgRef = db.collection(GChatContract.Collections.Friendships)
                .document(friendship.id)
                .collection(GChatContract.Subcollections.Messages)
                .document()
            msgRef.set(
                mapOf(
                    "pairId" to friendship.id,
                    "senderUid" to uid,
                    "senderName" to myDisplayName.trim().ifBlank { "Member" }.take(60),
                    "memberUids" to friendship.memberUids,
                    "text" to cleanText.take(4000),
                    "messageType" to "TEXT",
                    "replyToId" to replyToId.trim().take(128),
                    "replyPreview" to replyPreview.trim().take(160),
                    "reactions" to emptyMap<String, String>(),
                    "mediaId" to "",
                    "chunkCount" to 0,
                    "mimeType" to "",
                    "durationSec" to 0,
                    "sizeBytes" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendFriendMediaMessage(
        friendship: Friendship,
        myDisplayName: String,
        messageType: String,
        rawBytes: ByteArray,
        mimeType: String,
        durationSec: Int = 0,
        captionLabel: String = "",
        replyToId: String = "",
        replyPreview: String = "",
    ): Result<Unit> {
        val path = "friendships/${friendship.id}/messages"
        return try {
            val uid = requireUserId()
            require(uid in friendship.memberUids && friendship.status == "ACCEPTED") {
                "You must be friends to send media."
            }
            require(rawBytes.isNotEmpty() && rawBytes.size <= ChatMediaLimits.MAX_MEDIA_BYTES) {
                "Media must be between 1 byte and 5 MB."
            }
            require(messageType in listOf("IMAGE", "VOICE", "VIDEO")) { "Unsupported media type." }
            if (messageType in listOf("VOICE", "VIDEO")) {
                require(durationSec in 0..ChatMediaLimits.MAX_DURATION_SEC) {
                    "Audio & video clips cannot exceed 15 seconds."
                }
            }

            val mediaId = "fm_${System.currentTimeMillis()}_${(1000..9999).random()}"
            val chunks = rawBytes.asList().chunked(ChatMediaLimits.CHUNK_RAW_BYTES)
            val pairDoc = db.collection(GChatContract.Collections.Friendships).document(friendship.id)
            chunks.forEachIndexed { idx, byteSlice ->
                val chunkBytes = byteSlice.toByteArray()
                val encoded = Base64.encodeToString(chunkBytes, Base64.NO_WRAP)
                pairDoc.collection(GChatContract.Subcollections.MediaChunks)
                    .document("${mediaId}_$idx")
                    .set(
                        mapOf(
                            "pairId" to friendship.id,
                            "mediaId" to mediaId,
                            "chunkIndex" to idx,
                            "senderUid" to uid,
                            "memberUids" to friendship.memberUids,
                            "data" to encoded,
                            "createdAt" to FieldValue.serverTimestamp(),
                        )
                    )
                    .await()
            }

            val label = captionLabel.ifBlank {
                when (messageType) {
                    "IMAGE" -> "Photo"
                    "VOICE" -> "Voice note (${durationSec}s)"
                    "VIDEO" -> "Video clip (${durationSec}s)"
                    else -> "Media"
                }
            }
            pairDoc.collection(GChatContract.Subcollections.Messages).document().set(
                mapOf(
                    "pairId" to friendship.id,
                    "senderUid" to uid,
                    "senderName" to myDisplayName.trim().ifBlank { "Member" }.take(60),
                    "memberUids" to friendship.memberUids,
                    "text" to label.take(200),
                    "messageType" to messageType,
                    "replyToId" to replyToId.trim().take(128),
                    "replyPreview" to replyPreview.trim().take(160),
                    "reactions" to emptyMap<String, String>(),
                    "mediaId" to mediaId,
                    "chunkCount" to chunks.size,
                    "mimeType" to mimeType.take(64),
                    "durationSec" to durationSec.coerceIn(0, ChatMediaLimits.MAX_DURATION_SEC),
                    "sizeBytes" to rawBytes.size.toLong(),
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun loadFriendMediaBytes(
        pairId: String,
        mediaId: String,
        chunkCount: Int,
    ): Result<ByteArray> {
        val path = "friendships/$pairId/media_chunks"
        return try {
            requireUserId()
            require(mediaId.isNotBlank() && chunkCount in 1..20) { "Invalid media reference." }
            val pairDoc = db.collection(GChatContract.Collections.Friendships).document(pairId)
            val buffer = java.io.ByteArrayOutputStream()
            for (idx in 0 until chunkCount) {
                val snap = pairDoc.collection(GChatContract.Subcollections.MediaChunks).document("${mediaId}_$idx").get().await()
                val b64 = snap.getString("data")
                    ?: return Result.failure(IllegalStateException("Media chunk missing or deleted."))
                buffer.write(Base64.decode(b64, Base64.NO_WRAP))
            }
            Result.success(buffer.toByteArray())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun toggleFriendMessageReaction(
        pairId: String,
        messageId: String,
        currentReactions: Map<String, String>,
        emoji: String,
    ): Result<Unit> {
        val path = "friendships/$pairId/messages/$messageId"
        return try {
            val uid = requireUserId()
            val updated = currentReactions.toMutableMap()
            if (updated[uid] == emoji || emoji.isBlank()) {
                updated.remove(uid)
            } else {
                updated[uid] = emoji.take(8)
            }
            db.collection(GChatContract.Collections.Friendships)
                .document(pairId)
                .collection(GChatContract.Subcollections.Messages)
                .document(messageId)
                .update(mapOf("reactions" to updated))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteOwnFriendMessages(pairId: String, messages: List<FriendMessage>): Result<Unit> {
        val path = "friendships/$pairId/messages"
        return try {
            val uid = requireUserId()
            val pairDoc = db.collection(GChatContract.Collections.Friendships).document(pairId)
            val ownMsgs = messages.filter { it.senderUid == uid }
            if (ownMsgs.isEmpty()) return Result.failure(IllegalStateException("Only your own messages can be deleted in Normal Chat."))
            ownMsgs.forEach { msg ->
                if (msg.mediaId.isNotBlank() && msg.chunkCount > 0) {
                    for (idx in 0 until msg.chunkCount) {
                        runCatching {
                            pairDoc.collection(GChatContract.Subcollections.MediaChunks).document("${msg.mediaId}_$idx").delete().await()
                        }
                    }
                }
                pairDoc.collection(GChatContract.Subcollections.Messages).document(msg.id).delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeFriendCallSignals(pairId: String, uid: String): Flow<List<FriendCallSignal>> = flow {
        if (pairId.isBlank() || uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "friendships/$pairId/call_signals"
        emitAll(
            db.collection(GChatContract.Collections.Friendships).document(pairId).collection(GChatContract.Subcollections.CallSignals)
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FriendCallSignal::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp(0, 0) }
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

    suspend fun sendFriendCallSignal(
        friendship: Friendship,
        signalType: SignalType,
        payload: String,
    ): Result<Unit> {
        val path = "friendships/${friendship.id}/call_signals"
        return try {
            val uid = requireUserId()
            require(uid in friendship.memberUids && friendship.status == "ACCEPTED") {
                "Not authorized to send call signal."
            }
            require(payload.isNotBlank()) { "Signal payload cannot be empty." }
            db.collection(GChatContract.Collections.Friendships).document(friendship.id)
                .collection(GChatContract.Subcollections.CallSignals).document()
                .set(
                    mapOf(
                        "pairId" to friendship.id,
                        "senderUid" to uid,
                        "memberUids" to friendship.memberUids,
                        "signalType" to signalType.name,
                        "payload" to payload.take(31_500),
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun clearFriendCallSignals(pairId: String): Result<Unit> {
        val path = "friendships/$pairId/call_signals"
        return try {
            val uid = requireUserId()
            val snaps = db.collection(GChatContract.Collections.Friendships).document(pairId)
                .collection(GChatContract.Subcollections.CallSignals)
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            snaps.documents.chunked(200).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun updateFriendCall(friendship: Friendship, call: CallState): Result<Unit> {
        val path = "friendships/${friendship.id}"
        return try {
            val uid = requireUserId()
            require(uid in friendship.memberUids && friendship.status == "ACCEPTED") {
                "Not authorized to update call."
            }
            db.collection(GChatContract.Collections.Friendships).document(friendship.id).update(
                mapOf(
                    "call" to call.toMap(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            if (call.callStatus == "IDLE") {
                runCatching { clearFriendCallSignals(friendship.id) }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendPrivateRoomInvite(
        friendship: Friendship,
        myDisplayName: String,
    ): Result<PrivateInviteBootstrap> {
        val path = "friendships/${friendship.id}"
        return try {
            val uid = requireUserId()
            require(uid in friendship.memberUids && friendship.status == "ACCEPTED") {
                "Only accepted friends can start a Private Room."
            }
            val partnerUid = friendship.partnerUidFor(uid)
            val partnerName = friendship.partnerNameFor(uid).ifBlank { "Partner" }.take(60)
            val safeMyName = myDisplayName.trim().ifBlank { "Member" }.take(60)

            val roomId = generateRoomCode()
            val autoSecret = generateAutoSecret()
            val verifierHash = RoomCrypto.passcodeVerifierHash(roomId, autoSecret)
            val defaultTrack = BuiltInTracks.all.first()
            val initialMusic = MusicState(
                trackId = defaultTrack.id,
                trackTitle = defaultTrack.title,
                artist = defaultTrack.artist,
                playing = false,
                positionSec = 0L,
                updatedByUid = uid,
                updatedByName = safeMyName,
            )

            val batch = db.batch()
            val roomRef = db.collection(GChatContract.Collections.Rooms).document(roomId)
            batch.set(
                roomRef,
                mapOf(
                    "roomCode" to roomId,
                    "roomName" to "$safeMyName & $partnerName".take(50),
                    "ownerUid" to uid,
                    "memberOneUid" to uid,
                    "memberOneName" to safeMyName,
                    "memberTwoUid" to partnerUid,
                    "memberTwoName" to partnerName,
                    "memberUids" to listOf(uid, partnerUid),
                    "passcodeHash" to verifierHash,
                    "epoch" to 1L,
                    "themeId" to "MIDNIGHT_OBSIDIAN",
                    "customWallpaperUrl" to "",
                    "notificationPreviewsEnabled" to false,
                    "music" to initialMusic.toMap(),
                    "call" to CallState().toMap(),
                    "game" to GameState().toMap(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            val pairRef = db.collection(GChatContract.Collections.Friendships).document(friendship.id)
            batch.update(
                pairRef,
                mapOf(
                    "privateInviteStatus" to "PENDING",
                    "privateInviteByUid" to uid,
                    "privateInviteByName" to safeMyName,
                    "privateRoomId" to roomId,
                    "privateAutoKey" to autoSecret,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(PrivateInviteBootstrap(roomId = roomId, autoSecret = autoSecret))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun acceptPrivateRoomInvite(friendship: Friendship): Result<PrivateInviteBootstrap> {
        val path = "friendships/${friendship.id}"
        return try {
            val uid = requireUserId()
            require(uid in friendship.memberUids && friendship.status == "ACCEPTED") {
                "Not authorized to join this Private Room."
            }
            val roomId = friendship.privateRoomId
            val autoSecret = friendship.privateAutoKey
            require(roomId.isNotBlank() && autoSecret.isNotBlank()) {
                "Private room invite has expired."
            }
            db.collection(GChatContract.Collections.Friendships).document(friendship.id).update(
                mapOf(
                    "privateInviteStatus" to "ACTIVE",
                    "privateInviteByUid" to friendship.privateInviteByUid,
                    "privateInviteByName" to friendship.privateInviteByName,
                    "privateRoomId" to roomId,
                    "privateAutoKey" to "",
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(PrivateInviteBootstrap(roomId = roomId, autoSecret = autoSecret))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun clearPrivateRoomInvite(friendship: Friendship): Result<Unit> {
        val path = "friendships/${friendship.id}"
        return try {
            val uid = requireUserId()
            require(uid in friendship.memberUids) { "Not authorized." }
            db.collection(GChatContract.Collections.Friendships).document(friendship.id).update(
                mapOf(
                    "privateInviteStatus" to "NONE",
                    "privateInviteByUid" to "",
                    "privateInviteByName" to "",
                    "privateRoomId" to "",
                    "privateAutoKey" to "",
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

    private fun generateRoomCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val suffix = (1..6).map { chars[random.nextInt(chars.length)] }.joinToString("")
        return "GPR$suffix"
    }

    private fun generateAutoSecret(): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)
    }

    companion object {
        val USERNAME_REGEX = Regex("^[a-z0-9_.]{3,24}$")
        val RESERVED_USERNAMES = setOf("admin", "g", "support", "system", "moderator")

        fun normalizeUsername(raw: String): String {
            return raw.trim().removePrefix("@").lowercase()
        }

        fun friendCodeForUid(uid: String): String {
            val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
            val hash = RoomCrypto.sha256Hex("FC|$uid")
            val code = (0 until 6).map { idx ->
                val hexByte = hash.substring(idx * 2, idx * 2 + 2).toInt(16)
                chars[hexByte % chars.length]
            }.joinToString("")
            return "G-$code"
        }
    }
}
