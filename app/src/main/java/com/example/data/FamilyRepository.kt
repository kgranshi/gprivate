package com.example.data

import com.example.shared.GChatContract

import android.content.Context
import android.util.Base64
import com.example.R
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
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom

class FamilyRepository(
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

    fun observeMyFamilyRooms(uid: String): Flow<List<FamilyRoom>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "family_rooms"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FamilyRoom::class.java,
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

    fun observeFamilyMessages(familyId: String, uid: String): Flow<List<FamilyMessage>> = flow {
        if (familyId.isBlank() || uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "family_rooms/$familyId/messages"
        emitAll(
            db.collection(GChatContract.Collections.FamilyRooms).document(familyId).collection(GChatContract.Subcollections.Messages)
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FamilyMessage::class.java,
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

    suspend fun resolveUserIdentity(rawQuery: String): Result<Pair<String, String>> {
        val query = rawQuery.trim()
        return try {
            requireUserId()
            require(query.isNotBlank()) { "Enter a G Code (@username) or Gmail." }
            val looksLikeEmail = query.contains("@") &&
                !query.startsWith("@") &&
                query.substringAfter("@").contains(".")
            val targetUid: String
            val targetName: String
            if (looksLikeEmail) {
                val hash = com.example.crypto.RoomCrypto.sha256Hex(query.lowercase())
                val snap = db.collection(GChatContract.Collections.EmailLookup).document(hash).get().await()
                if (!snap.exists()) {
                    return Result.failure(IllegalArgumentException("No account found with that Gmail."))
                }
                targetUid = snap.getString("userId").orEmpty()
                targetName = snap.getString("displayName").orEmpty().ifBlank { "Family Member" }
            } else {
                val clean = FriendRepository.normalizeUsername(query)
                val uSnap = if (clean.matches(FriendRepository.USERNAME_REGEX)) {
                    db.collection(GChatContract.Collections.Usernames).document(clean).get().await()
                } else null
                if (uSnap != null && uSnap.exists()) {
                    targetUid = uSnap.getString("userId").orEmpty()
                    targetName = uSnap.getString("displayName").orEmpty().ifBlank { "Family Member" }
                } else {
                    val code = query.removePrefix("@")
                    require(code.matches(Regex("^[a-zA-Z0-9_.-]{3,32}$"))) {
                        "Enter a valid G Code (@username) or Gmail."
                    }
                    val snap = db.collection(GChatContract.Collections.FriendCodes).document(code).get().await()
                        .let { if (it.exists()) it else db.collection(GChatContract.Collections.FriendCodes).document(code.uppercase()).get().await() }
                    if (!snap.exists()) {
                        return Result.failure(IllegalArgumentException("No user found with G Code $code."))
                    }
                    targetUid = snap.getString("userId").orEmpty()
                    targetName = snap.getString("displayName").orEmpty().ifBlank { "Family Member" }
                }
            }
            if (targetUid.isBlank()) {
                return Result.failure(IllegalStateException("Invalid user lookup record."))
            }
            Result.success(targetUid to targetName.trim().ifBlank { "Family Member" }.take(60))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun loadSupportAdminUid(): String? {
        return runCatching {
            db.collection(GChatContract.Collections.AppConfig).document("support_admin").get().await()
                .getString("adminUid")
                ?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    suspend fun createFamilyRoom(
        roomName: String,
        myDisplayName: String,
        initialMembers: List<Pair<String, String>> = emptyList(),
        initialGCodeQueries: List<String> = emptyList(),
    ): Result<FamilyRoom> {
        val cleanName = roomName.trim().ifBlank { "Family Room" }.take(50)
        val roomCode = generateFamilyCode()
        val path = "family_rooms/$roomCode"
        return try {
            val uid = requireUserId()
            val adminUid = loadSupportAdminUid()
            val safeMyName = myDisplayName.trim().ifBlank { "Member" }.take(60)
            val defaultTrack = BuiltInTracks.all.first()
            val music = MusicState(
                trackId = defaultTrack.id,
                trackTitle = defaultTrack.title,
                artist = defaultTrack.artist,
                playing = false,
                positionSec = 0L,
                updatedByUid = uid,
                updatedByName = safeMyName,
            )
            val game = GameState()
            val names = linkedMapOf(uid to safeMyName)
            initialMembers.forEach { (mUid, mName) ->
                if (mUid.isNotBlank() && mUid != uid) {
                    if (adminUid != null && mUid == adminUid && uid != adminUid) {
                        return Result.failure(IllegalStateException("G Chat Support is available in Normal Chat only, not inside Family Rooms."))
                    }
                    if (names.size >= MAX_FAMILY_MEMBERS) {
                        return Result.failure(IllegalStateException("Family Room supports up to $MAX_FAMILY_MEMBERS members."))
                    }
                    names[mUid] = mName.trim().ifBlank { "Family Member" }.take(60)
                }
            }
            for (q in initialGCodeQueries) {
                if (q.isNotBlank()) {
                    val resolved = resolveUserIdentity(q).getOrElse { return Result.failure(it) }
                    if (adminUid != null && resolved.first == adminUid && uid != adminUid) {
                        return Result.failure(IllegalStateException("G Chat Support is available in Normal Chat only, not inside Family Rooms."))
                    }
                    if (resolved.first != uid && resolved.first !in names) {
                        if (names.size >= MAX_FAMILY_MEMBERS) {
                            return Result.failure(IllegalStateException("Family Room supports up to $MAX_FAMILY_MEMBERS members."))
                        }
                        names[resolved.first] = resolved.second
                    }
                }
            }
            val members = names.keys.toList()
            db.collection(GChatContract.Collections.FamilyRooms).document(roomCode).set(
                mapOf(
                    "roomCode" to roomCode,
                    "roomName" to cleanName,
                    "ownerUid" to uid,
                    "memberUids" to members,
                    "memberNames" to names,
                    "themeId" to "MIDNIGHT_OBSIDIAN",
                    "music" to music.toMap(),
                    "game" to game.toMap(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(
                FamilyRoom(
                    id = roomCode,
                    roomCode = roomCode,
                    roomName = cleanName,
                    ownerUid = uid,
                    memberUids = members,
                    memberNames = names,
                    themeId = "MIDNIGHT_OBSIDIAN",
                    music = music,
                    game = game,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun addMemberByGCode(
        room: FamilyRoom,
        rawQueryOrUid: String,
        knownDisplayName: String? = null,
    ): Result<String> {
        val path = "family_rooms/${room.roomCode}"
        return try {
            val callerUid = requireUserId()
            val adminUid = loadSupportAdminUid()
            val (targetUid, targetName) = if (!knownDisplayName.isNullOrBlank()) {
                rawQueryOrUid.trim() to knownDisplayName.trim().ifBlank { "Family Member" }.take(60)
            } else {
                resolveUserIdentity(rawQueryOrUid).getOrElse { return Result.failure(it) }
            }
            if (adminUid != null && targetUid == adminUid && callerUid != adminUid) {
                return Result.failure(IllegalStateException("G Chat Support is available in Normal Chat only, not inside Family Rooms."))
            }
            if (targetUid in room.memberUids) {
                return Result.failure(IllegalStateException("$targetName is already in this Family Room."))
            }
            val ref = db.collection(GChatContract.Collections.FamilyRooms).document(room.roomCode)
            db.runTransaction { tx ->
                val snap = tx.get(ref)
                if (!snap.exists()) {
                    throw IllegalArgumentException("Family Room no longer exists.")
                }
                val currentMembers = (snap.get("memberUids") as? List<*>)
                    ?.filterIsInstance<String>()
                    ?.toMutableList() ?: mutableListOf()
                if (targetUid in currentMembers) {
                    throw IllegalStateException("$targetName is already in this Family Room.")
                }
                if (currentMembers.size >= MAX_FAMILY_MEMBERS) {
                    throw IllegalStateException("Family Room already has the maximum $MAX_FAMILY_MEMBERS members.")
                }
                currentMembers.add(targetUid)
                val existingNames = (snap.get("memberNames") as? Map<*, *>)
                    ?.entries
                    ?.mapNotNull { (k, v) -> if (k is String && v is String) k to v else null }
                    ?.toMap()
                    ?.toMutableMap() ?: mutableMapOf()
                existingNames[targetUid] = targetName

                tx.update(
                    ref,
                    mapOf(
                        "memberUids" to currentMembers,
                        "memberNames" to existingNames,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }.await()
            Result.success(targetName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinFamilyRoomByCode(rawCode: String, myDisplayName: String): Result<String> {
        val code = rawCode.trim().uppercase()
        val path = "family_rooms/$code"
        return try {
            val uid = requireUserId()
            require(code.matches(Regex("^FAM[A-Z0-9]{6}$"))) {
                "Invalid Family Room reference."
            }
            val safeMyName = myDisplayName.trim().ifBlank { "Member" }.take(60)
            val ref = db.collection(GChatContract.Collections.FamilyRooms).document(code)
            db.runTransaction { tx ->
                val snap = tx.get(ref)
                if (!snap.exists()) {
                    throw IllegalArgumentException("No Family Room found.")
                }
                val currentMembers = (snap.get("memberUids") as? List<*>)
                    ?.filterIsInstance<String>()
                    ?.toMutableList() ?: mutableListOf()
                if (uid in currentMembers) {
                    return@runTransaction code
                }
                if (currentMembers.size >= MAX_FAMILY_MEMBERS) {
                    throw IllegalStateException("Family Room already has the maximum $MAX_FAMILY_MEMBERS members.")
                }
                currentMembers.add(uid)
                val existingNames = (snap.get("memberNames") as? Map<*, *>)
                    ?.entries
                    ?.mapNotNull { (k, v) -> if (k is String && v is String) k to v else null }
                    ?.toMap()
                    ?.toMutableMap() ?: mutableMapOf()
                existingNames[uid] = safeMyName

                tx.update(
                    ref,
                    mapOf(
                        "memberUids" to currentMembers,
                        "memberNames" to existingNames,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                code
            }.await()
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun leaveFamilyRoom(room: FamilyRoom): Result<Unit> {
        val path = "family_rooms/${room.roomCode}"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "You are not a member of this Family Room." }
            runCatching {
                db.collection(GChatContract.Collections.FamilyRooms)
                    .document(room.roomCode)
                    .collection(GChatContract.Subcollections.VoicePeers)
                    .document(uid)
                    .delete()
                    .await()
            }
            val nextMembers = room.memberUids.filter { it != uid }
            if (nextMembers.isEmpty() || uid == room.ownerUid) {
                db.collection(GChatContract.Collections.FamilyRooms).document(room.roomCode).delete().await()
            } else {
                val nextNames = room.memberNames.toMutableMap().apply { remove(uid) }
                db.collection(GChatContract.Collections.FamilyRooms).document(room.roomCode).update(
                    mapOf(
                        "memberUids" to nextMembers,
                        "memberNames" to nextNames,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendFamilyMessage(
        room: FamilyRoom,
        text: String,
        myDisplayName: String,
        myAvatarBase64: String,
        replyToId: String = "",
        replyPreview: String = "",
    ): Result<Unit> {
        val path = "family_rooms/${room.roomCode}/messages"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "Join the Family Room first." }
            val cleanText = text.trim()
            require(cleanText.isNotEmpty()) { "Message cannot be empty." }
            db.collection(GChatContract.Collections.FamilyRooms).document(room.roomCode).collection(GChatContract.Subcollections.Messages).document().set(
                mapOf(
                    "familyId" to room.roomCode,
                    "senderUid" to uid,
                    "senderName" to myDisplayName.trim().ifBlank { "Member" }.take(60),
                    "senderAvatarBase64" to myAvatarBase64.take(40_000),
                    "memberUids" to room.memberUids,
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

    suspend fun sendFamilyMediaMessage(
        room: FamilyRoom,
        myDisplayName: String,
        myAvatarBase64: String,
        messageType: String,
        rawBytes: ByteArray,
        mimeType: String,
        durationSec: Int = 0,
        replyToId: String = "",
        replyPreview: String = "",
    ): Result<Unit> {
        val path = "family_rooms/${room.roomCode}/messages"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "Join the Family Room first." }
            require(rawBytes.isNotEmpty() && rawBytes.size <= ChatMediaLimits.MAX_MEDIA_BYTES) {
                "Media must be between 1 byte and 5 MB."
            }
            require(messageType in listOf("IMAGE", "VOICE", "VIDEO")) { "Unsupported media type." }
            if (messageType in listOf("VOICE", "VIDEO")) {
                require(durationSec in 0..ChatMediaLimits.MAX_DURATION_SEC) {
                    "Audio & video clips cannot exceed 15 seconds."
                }
            }

            val mediaId = "fam_${System.currentTimeMillis()}_${(1000..9999).random()}"
            val chunks = rawBytes.asList().chunked(ChatMediaLimits.CHUNK_RAW_BYTES)
            val famDoc = db.collection(GChatContract.Collections.FamilyRooms).document(room.roomCode)
            chunks.forEachIndexed { idx, slice ->
                val encoded = Base64.encodeToString(slice.toByteArray(), Base64.NO_WRAP)
                famDoc.collection(GChatContract.Subcollections.MediaChunks)
                    .document("${mediaId}_$idx")
                    .set(
                        mapOf(
                            "familyId" to room.roomCode,
                            "mediaId" to mediaId,
                            "chunkIndex" to idx,
                            "senderUid" to uid,
                            "memberUids" to room.memberUids,
                            "data" to encoded,
                            "createdAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
            }
            val label = when (messageType) {
                "IMAGE" -> "Family Photo"
                "VOICE" -> "Voice note (${durationSec}s)"
                "VIDEO" -> "Family Video (${durationSec}s)"
                else -> "Media"
            }
            famDoc.collection(GChatContract.Subcollections.Messages).document().set(
                mapOf(
                    "familyId" to room.roomCode,
                    "senderUid" to uid,
                    "senderName" to myDisplayName.trim().ifBlank { "Member" }.take(60),
                    "senderAvatarBase64" to myAvatarBase64.take(40_000),
                    "memberUids" to room.memberUids,
                    "text" to label,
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

    suspend fun loadFamilyMediaBytes(
        familyId: String,
        mediaId: String,
        chunkCount: Int,
    ): Result<ByteArray> {
        val path = "family_rooms/$familyId/media_chunks"
        return try {
            requireUserId()
            require(mediaId.isNotBlank() && chunkCount in 1..20) { "Invalid media reference." }
            val famDoc = db.collection(GChatContract.Collections.FamilyRooms).document(familyId)
            val buffer = java.io.ByteArrayOutputStream()
            for (idx in 0 until chunkCount) {
                val snap = famDoc.collection(GChatContract.Subcollections.MediaChunks).document("${mediaId}_$idx").get().await()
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

    suspend fun toggleFamilyReaction(
        familyId: String,
        messageId: String,
        currentReactions: Map<String, String>,
        emoji: String,
    ): Result<Unit> {
        val path = "family_rooms/$familyId/messages/$messageId"
        return try {
            val uid = requireUserId()
            val updated = currentReactions.toMutableMap()
            if (updated[uid] == emoji || emoji.isBlank()) updated.remove(uid) else updated[uid] = emoji.take(8)
            db.collection(GChatContract.Collections.FamilyRooms).document(familyId)
                .collection(GChatContract.Subcollections.Messages).document(messageId)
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

    suspend fun deleteOwnFamilyMessages(familyId: String, messages: List<FamilyMessage>): Result<Unit> {
        val path = "family_rooms/$familyId/messages"
        return try {
            val uid = requireUserId()
            val famDoc = db.collection(GChatContract.Collections.FamilyRooms).document(familyId)
            val own = messages.filter { it.senderUid == uid }
            if (own.isEmpty()) return Result.failure(IllegalStateException("Only your own messages can be deleted."))
            own.forEach { msg ->
                if (msg.mediaId.isNotBlank() && msg.chunkCount > 0) {
                    for (idx in 0 until msg.chunkCount) {
                        runCatching {
                            famDoc.collection(GChatContract.Subcollections.MediaChunks).document("${msg.mediaId}_$idx").delete().await()
                        }
                    }
                }
                famDoc.collection(GChatContract.Subcollections.Messages).document(msg.id).delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun updateFamilyMusic(room: FamilyRoom, music: MusicState): Result<Unit> {
        val path = "family_rooms/${room.roomCode}"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "Not authorized." }
            db.collection(GChatContract.Collections.FamilyRooms).document(room.roomCode).update(
                mapOf(
                    "music" to music.toMap(),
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

    suspend fun updateFamilyGame(room: FamilyRoom, game: GameState): Result<Unit> {
        val path = "family_rooms/${room.roomCode}"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "Not authorized." }
            require(game.gameType != "TRUTH_OR_DARE") { "Adult games are blocked in Family Room." }
            db.collection(GChatContract.Collections.FamilyRooms).document(room.roomCode).update(
                mapOf(
                    "game" to game.toMap(),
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

    suspend fun updateFamilyTheme(room: FamilyRoom, themeId: String): Result<Unit> {
        val path = "family_rooms/${room.roomCode}"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "Not authorized." }
            db.collection(GChatContract.Collections.FamilyRooms).document(room.roomCode).update(
                mapOf(
                    "themeId" to themeId.trim().take(64),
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

    fun observeFamilyVoicePeers(familyId: String, currentUid: String): Flow<List<FamilyVoicePeer>> =
        callbackFlow {
            val sub = db.collection(GChatContract.Collections.FamilyRooms)
                .document(familyId)
                .collection(GChatContract.Subcollections.VoicePeers)
                .whereArrayContains("memberUids", currentUid)
                .addSnapshotListener { snap, err ->
                    if (err != null) {
                        close(err)
                        return@addSnapshotListener
                    }
                    val peers = snap?.documents
                        ?.mapNotNull { it.toObject(FamilyVoicePeer::class.java) }
                        .orEmpty()
                    trySend(peers)
                }
            awaitClose { sub.remove() }
        }

    fun observeFamilyVoiceSignals(familyId: String, currentUid: String): Flow<List<FamilyVoiceSignal>> =
        callbackFlow {
            val sub = db.collection(GChatContract.Collections.FamilyRooms)
                .document(familyId)
                .collection(GChatContract.Subcollections.VoiceSignals)
                .whereArrayContains("memberUids", currentUid)
                .addSnapshotListener { snap, err ->
                    if (err != null) {
                        close(err)
                        return@addSnapshotListener
                    }
                    val sigs = snap?.documents
                        ?.mapNotNull { it.toObject(FamilyVoiceSignal::class.java) }
                        ?.sortedBy { it.createdAt?.toDate()?.time ?: 0L }
                        .orEmpty()
                    trySend(sigs)
                }
            awaitClose { sub.remove() }
        }

    suspend fun upsertFamilyVoicePeer(
        room: FamilyRoom,
        displayName: String,
        micMuted: Boolean,
        sessionEpoch: Long,
    ): Result<Unit> {
        val path = "family_rooms/${room.roomCode}/voice_peers"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "Not authorized." }
            db.collection(GChatContract.Collections.FamilyRooms)
                .document(room.roomCode)
                .collection(GChatContract.Subcollections.VoicePeers)
                .document(uid)
                .set(
                    mapOf(
                        "uid" to uid,
                        "displayName" to displayName.trim().ifBlank { "Member" }.take(60),
                        "micMuted" to micMuted,
                        "sessionEpoch" to sessionEpoch.coerceAtLeast(1L),
                        "memberUids" to room.memberUids,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun removeFamilyVoicePeer(familyId: String): Result<Unit> {
        val path = "family_rooms/$familyId/voice_peers"
        return try {
            val uid = requireUserId()
            db.collection(GChatContract.Collections.FamilyRooms)
                .document(familyId)
                .collection(GChatContract.Subcollections.VoicePeers)
                .document(uid)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun sendFamilyVoiceSignal(
        room: FamilyRoom,
        targetUid: String,
        signalType: String,
        payload: String,
    ): Result<Unit> {
        val path = "family_rooms/${room.roomCode}/voice_signals"
        return try {
            val uid = requireUserId()
            if (targetUid == uid || targetUid.isBlank()) return Result.success(Unit)
            db.collection(GChatContract.Collections.FamilyRooms)
                .document(room.roomCode)
                .collection(GChatContract.Subcollections.VoiceSignals)
                .add(
                    mapOf(
                        "familyId" to room.roomCode,
                        "senderUid" to uid,
                        "targetUid" to targetUid.take(128),
                        "memberUids" to room.memberUids,
                        "signalType" to signalType,
                        "payload" to payload.take(32_000),
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun clearMyFamilyVoiceSignals(familyId: String): Result<Unit> {
        val path = "family_rooms/$familyId/voice_signals"
        return try {
            val uid = requireUserId()
            val snap = db.collection(GChatContract.Collections.FamilyRooms)
                .document(familyId)
                .collection(GChatContract.Subcollections.VoiceSignals)
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            val mine = snap.documents.filter { doc ->
                doc.getString("senderUid") == uid || doc.getString("targetUid") == uid
            }
            if (mine.isNotEmpty()) {
                val batch = db.batch()
                mine.forEach { batch.delete(it.reference) }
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

    private fun generateFamilyCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val suffix = (1..6).map { chars[random.nextInt(chars.length)] }.joinToString("")
        return "FAM$suffix"
    }

    companion object {
        const val MAX_FAMILY_MEMBERS = 4
    }
}
