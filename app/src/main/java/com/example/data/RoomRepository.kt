package com.example.data

import com.example.shared.GChatContract

import android.content.Context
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
import javax.crypto.spec.SecretKeySpec

data class RoomSnapshotPayload(
    val room: PrivateRoom?,
    val isFromCache: Boolean,
)

class RoomRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeRoomById(roomId: String, uid: String): Flow<RoomSnapshotPayload> = flow {
        if (roomId.isBlank() || uid.isBlank()) {
            emit(RoomSnapshotPayload(null, false))
            return@flow
        }
        val path = "rooms/$roomId"
        emitAll(
            db.collection(GChatContract.Collections.Rooms)
                .document(roomId)
                .snapshots()
                .map { snapshot ->
                    val room = if (snapshot.exists()) {
                        snapshot.toObject(
                            PrivateRoom::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                    RoomSnapshotPayload(
                        room = room,
                        isFromCache = snapshot.metadata.isFromCache
                    )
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
                    throw error
                }
        )
    }

    fun observeMessages(roomId: String, uid: String): Flow<List<RoomMessage>> = flow {
        if (roomId.isBlank() || uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "rooms/$roomId/messages"
        emitAll(
            db.collection(GChatContract.Collections.Rooms).document(roomId).collection(GChatContract.Subcollections.Messages)
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        RoomMessage::class.java,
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

    fun observeCallSignals(roomId: String, uid: String): Flow<List<CallSignal>> = flow {
        if (roomId.isBlank() || uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "rooms/$roomId/call_signals"
        emitAll(
            db.collection(GChatContract.Collections.Rooms).document(roomId).collection(GChatContract.Subcollections.CallSignals)
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CallSignal::class.java,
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

    suspend fun sendEncryptedMessage(
        room: PrivateRoom,
        plaintext: String,
        key: SecretKeySpec,
        senderName: String,
        type: MessageType = MessageType.TEXT,
        replyToId: String = "",
        replyPreviewPlaintext: String = "",
    ): Result<Unit> {
        val roomId = room.roomCode
        val path = "rooms/$roomId/messages"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "Not an authorized room member." }
            require(plaintext.isNotBlank()) { "Message cannot be empty." }
            val encrypted = RoomCrypto.encryptText(plaintext, key, roomId, room.epoch)
            val encryptedReply = if (replyToId.isNotBlank() && replyPreviewPlaintext.isNotBlank()) {
                RoomCrypto.encryptText(replyPreviewPlaintext.take(160), key, roomId, room.epoch)
            } else null

            val msgRef = db.collection(GChatContract.Collections.Rooms).document(roomId).collection(GChatContract.Subcollections.Messages).document()
            val payload = mapOf(
                "roomId" to roomId,
                "senderUid" to uid,
                "senderName" to senderName.trim().ifBlank { "Member" }.take(60),
                "memberUids" to room.memberUids,
                "epoch" to room.epoch,
                "messageType" to type.name,
                "ciphertext" to encrypted.ciphertextBase64,
                "iv" to encrypted.ivBase64,
                "replyToId" to replyToId.trim().take(128),
                "replyCiphertext" to (encryptedReply?.ciphertextBase64 ?: ""),
                "replyIv" to (encryptedReply?.ivBase64 ?: ""),
                "reactions" to emptyMap<String, String>(),
                "mediaId" to "",
                "chunkCount" to 0,
                "mimeType" to "",
                "durationSec" to 0,
                "sizeBytes" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
            )
            msgRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendEncryptedImage(
        room: PrivateRoom,
        imageBytes: ByteArray,
        key: SecretKeySpec,
        senderName: String,
        replyToId: String = "",
        replyPreviewPlaintext: String = "",
    ): Result<Unit> {
        val roomId = room.roomCode
        val path = "rooms/$roomId/messages"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "Not an authorized room member." }
            require(imageBytes.isNotEmpty() && imageBytes.size <= 240_000) {
                "Compressed private photo must be under 240 KB."
            }
            val encrypted = RoomCrypto.encryptBytes(imageBytes, key, roomId, room.epoch)
            val encryptedReply = if (replyToId.isNotBlank() && replyPreviewPlaintext.isNotBlank()) {
                RoomCrypto.encryptText(replyPreviewPlaintext.take(160), key, roomId, room.epoch)
            } else null

            val msgRef = db.collection(GChatContract.Collections.Rooms).document(roomId).collection(GChatContract.Subcollections.Messages).document()
            val payload = mapOf(
                "roomId" to roomId,
                "senderUid" to uid,
                "senderName" to senderName.trim().ifBlank { "Member" }.take(60),
                "memberUids" to room.memberUids,
                "epoch" to room.epoch,
                "messageType" to MessageType.IMAGE.name,
                "ciphertext" to encrypted.ciphertextBase64,
                "iv" to encrypted.ivBase64,
                "replyToId" to replyToId.trim().take(128),
                "replyCiphertext" to (encryptedReply?.ciphertextBase64 ?: ""),
                "replyIv" to (encryptedReply?.ivBase64 ?: ""),
                "reactions" to emptyMap<String, String>(),
                "mediaId" to "",
                "chunkCount" to 0,
                "mimeType" to "image/jpeg",
                "durationSec" to 0,
                "sizeBytes" to imageBytes.size.toLong(),
                "createdAt" to FieldValue.serverTimestamp(),
            )
            msgRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendEncryptedMediaChunks(
        room: PrivateRoom,
        type: MessageType,
        rawBytes: ByteArray,
        mimeType: String,
        durationSec: Int,
        key: SecretKeySpec,
        senderName: String,
        replyToId: String = "",
        replyPreviewPlaintext: String = "",
    ): Result<Unit> {
        val roomId = room.roomCode
        val path = "rooms/$roomId/messages"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "Not an authorized room member." }
            require(type == MessageType.VOICE || type == MessageType.VIDEO) { "Unsupported chunked media type." }
            require(rawBytes.isNotEmpty() && rawBytes.size <= ChatMediaLimits.MAX_MEDIA_BYTES) {
                "Private clip must be under 5 MB."
            }
            require(durationSec in 0..ChatMediaLimits.MAX_DURATION_SEC) {
                "Private voice & video clips cannot exceed 15 seconds."
            }

            val mediaId = "rm_${System.currentTimeMillis()}_${(1000..9999).random()}"
            val chunks = rawBytes.asList().chunked(ChatMediaLimits.CHUNK_RAW_BYTES)
            val roomDoc = db.collection(GChatContract.Collections.Rooms).document(roomId)

            chunks.forEachIndexed { idx, slice ->
                val encChunk = RoomCrypto.encryptBytes(slice.toByteArray(), key, roomId, room.epoch)
                roomDoc.collection(GChatContract.Subcollections.MediaChunks)
                    .document("${mediaId}_$idx")
                    .set(
                        mapOf(
                            "roomId" to roomId,
                            "mediaId" to mediaId,
                            "chunkIndex" to idx,
                            "epoch" to room.epoch,
                            "senderUid" to uid,
                            "memberUids" to room.memberUids,
                            "ciphertext" to encChunk.ciphertextBase64,
                            "iv" to encChunk.ivBase64,
                            "createdAt" to FieldValue.serverTimestamp(),
                        )
                    )
                    .await()
            }

            val label = if (type == MessageType.VOICE) "Private Voice (${durationSec}s)" else "Private Video (${durationSec}s)"
            val encryptedLabel = RoomCrypto.encryptText(label, key, roomId, room.epoch)
            val encryptedReply = if (replyToId.isNotBlank() && replyPreviewPlaintext.isNotBlank()) {
                RoomCrypto.encryptText(replyPreviewPlaintext.take(160), key, roomId, room.epoch)
            } else null

            roomDoc.collection(GChatContract.Subcollections.Messages).document().set(
                mapOf(
                    "roomId" to roomId,
                    "senderUid" to uid,
                    "senderName" to senderName.trim().ifBlank { "Member" }.take(60),
                    "memberUids" to room.memberUids,
                    "epoch" to room.epoch,
                    "messageType" to type.name,
                    "ciphertext" to encryptedLabel.ciphertextBase64,
                    "iv" to encryptedLabel.ivBase64,
                    "replyToId" to replyToId.trim().take(128),
                    "replyCiphertext" to (encryptedReply?.ciphertextBase64 ?: ""),
                    "replyIv" to (encryptedReply?.ivBase64 ?: ""),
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

    suspend fun loadEncryptedRoomMediaBytes(
        room: PrivateRoom,
        mediaId: String,
        chunkCount: Int,
        key: SecretKeySpec,
    ): Result<ByteArray> {
        val roomId = room.roomCode
        val path = "rooms/$roomId/media_chunks"
        return try {
            requireUserId()
            require(mediaId.isNotBlank() && chunkCount in 1..20) { "Invalid media reference." }
            val roomDoc = db.collection(GChatContract.Collections.Rooms).document(roomId)
            val buffer = java.io.ByteArrayOutputStream()
            for (idx in 0 until chunkCount) {
                val snap = roomDoc.collection(GChatContract.Subcollections.MediaChunks).document("${mediaId}_$idx").get().await()
                val cipher = snap.getString("ciphertext")
                val iv = snap.getString("iv")
                val epoch = snap.getLong("epoch") ?: room.epoch
                if (cipher.isNullOrBlank() || iv.isNullOrBlank()) {
                    return Result.failure(IllegalStateException("Private media chunk missing or wiped."))
                }
                buffer.write(RoomCrypto.decryptBytes(cipher, iv, key, roomId, epoch))
            }
            Result.success(buffer.toByteArray())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun toggleRoomMessageReaction(
        roomId: String,
        messageId: String,
        currentReactions: Map<String, String>,
        emoji: String,
    ): Result<Unit> {
        val path = "rooms/$roomId/messages/$messageId"
        return try {
            val uid = requireUserId()
            val updated = currentReactions.toMutableMap()
            if (updated[uid] == emoji || emoji.isBlank()) {
                updated.remove(uid)
            } else {
                updated[uid] = emoji.take(8)
            }
            db.collection(GChatContract.Collections.Rooms).document(roomId)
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

    suspend fun deleteRoomMessages(
        roomId: String,
        messages: List<DecryptedMessage>,
    ): Result<Unit> {
        val path = "rooms/$roomId/messages"
        return try {
            requireUserId()
            val roomDoc = db.collection(GChatContract.Collections.Rooms).document(roomId)
            messages.forEach { msg ->
                if (msg.mediaId.isNotBlank() && msg.chunkCount > 0) {
                    for (idx in 0 until msg.chunkCount) {
                        runCatching {
                            roomDoc.collection(GChatContract.Subcollections.MediaChunks).document("${msg.mediaId}_$idx").delete().await()
                        }
                    }
                }
                roomDoc.collection(GChatContract.Subcollections.Messages).document(msg.id).delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun backfillPreJoinMessages(room: PrivateRoom, messages: List<RoomMessage>): Result<Unit> {
        val roomId = room.roomCode
        return try {
            val uid = requireUserId()
            if (room.memberUids.size != 2 || uid !in room.memberUids) return Result.success(Unit)
            val outdated = messages.filter { it.memberUids != room.memberUids }
            if (outdated.isEmpty()) return Result.success(Unit)
            val batch = db.batch()
            outdated.take(50).forEach { msg ->
                val ref = db.collection(GChatContract.Collections.Rooms).document(roomId).collection(GChatContract.Subcollections.Messages).document(msg.id)
                batch.update(ref, mapOf("memberUids" to room.memberUids))
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "rooms/$roomId/messages")
            Result.failure(e)
        }
    }

    suspend fun updateMusicState(room: PrivateRoom, music: MusicState): Result<Unit> {
        val path = "rooms/${room.roomCode}"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "Not an authorized room member." }
            db.collection(GChatContract.Collections.Rooms).document(room.roomCode).update(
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

    suspend fun updateWatchState(room: PrivateRoom, watch: WatchState, pauseMusic: Boolean = false): Result<Unit> {
        val path = "rooms/${room.roomCode}"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "Not an authorized room member." }
            val updates = mutableMapOf<String, Any>(
                "watch" to watch.toMap(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (pauseMusic && room.music.playing) {
                updates["music"] = room.music.copy(playing = false).toMap()
            }
            db.collection(GChatContract.Collections.Rooms).document(room.roomCode).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendRoomCallSignal(
        room: PrivateRoom,
        signalType: SignalType,
        payload: String,
    ): Result<Unit> {
        val path = "rooms/${room.roomCode}/call_signals"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "Not an authorized room member." }
            require(payload.isNotBlank()) { "Signal payload cannot be empty." }
            db.collection(GChatContract.Collections.Rooms).document(room.roomCode)
                .collection(GChatContract.Subcollections.CallSignals).document()
                .set(
                    mapOf(
                        "roomId" to room.roomCode,
                        "senderUid" to uid,
                        "memberUids" to room.memberUids,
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

    suspend fun clearRoomCallSignals(roomId: String): Result<Unit> {
        val path = "rooms/$roomId/call_signals"
        return try {
            val uid = requireUserId()
            val snaps = db.collection(GChatContract.Collections.Rooms).document(roomId)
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

    suspend fun updateCallState(
        room: PrivateRoom,
        call: CallState,
        signalType: SignalType? = null,
        signalPayload: String? = null,
    ): Result<Unit> {
        val path = "rooms/${room.roomCode}"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "Not an authorized room member." }
            db.collection(GChatContract.Collections.Rooms).document(room.roomCode).update(
                mapOf(
                    "call" to call.toMap(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()

            if (signalType != null && !signalPayload.isNullOrBlank()) {
                val signalRef = db.collection(GChatContract.Collections.Rooms).document(room.roomCode)
                    .collection(GChatContract.Subcollections.CallSignals).document()
                signalRef.set(
                    mapOf(
                        "roomId" to room.roomCode,
                        "senderUid" to uid,
                        "memberUids" to room.memberUids,
                        "signalType" to signalType.name,
                        "payload" to signalPayload.take(31_500),
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else if (call.callStatus == "IDLE") {
                runCatching { clearRoomCallSignals(room.roomCode) }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateGameAndOptionalCall(
        room: PrivateRoom,
        game: GameState,
        call: CallState? = null,
    ): Result<Unit> {
        val path = "rooms/${room.roomCode}"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "Not an authorized room member." }
            val updates = mutableMapOf<String, Any>(
                "game" to game.toMap(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (call != null) {
                updates["call"] = call.toMap()
            }
            db.collection(GChatContract.Collections.Rooms).document(room.roomCode).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateRoomSettings(
        room: PrivateRoom,
        roomName: String,
        themeId: String,
        notificationPreviewsEnabled: Boolean,
    ): Result<Unit> {
        val path = "rooms/${room.roomCode}"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "Not an authorized room member." }
            val cleanName = roomName.trim().ifBlank { "Our Private Room" }.take(50)
            db.collection(GChatContract.Collections.Rooms).document(room.roomCode).update(
                mapOf(
                    "roomName" to cleanName,
                    "themeId" to themeId,
                    "notificationPreviewsEnabled" to notificationPreviewsEnabled,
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

    suspend fun updateCustomWallpaper(
        room: PrivateRoom,
        customWallpaperUrl: String,
    ): Result<Unit> {
        val path = "rooms/${room.roomCode}"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "Not an authorized room member." }
            val cleanUrl = customWallpaperUrl.trim()
            require(cleanUrl.isEmpty() || (cleanUrl.startsWith("https://") && cleanUrl.length in 10..500)) {
                "Wallpaper URL must start with https:// or stay blank."
            }
            db.collection(GChatContract.Collections.Rooms).document(room.roomCode).update(
                mapOf(
                    "customWallpaperUrl" to cleanUrl,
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

    suspend fun instantRoomReset(room: PrivateRoom, initiatorName: String): Result<Unit> {
        val roomId = room.roomCode
        val path = "rooms/$roomId"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "Not an authorized room member." }

            // 1. Delete all shared messages in batches
            val msgSnapshots = db.collection(GChatContract.Collections.Rooms).document(roomId)
                .collection(GChatContract.Subcollections.Messages)
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            msgSnapshots.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }

            // 1b. Delete all encrypted media chunks in batches
            val mediaSnapshots = db.collection(GChatContract.Collections.Rooms).document(roomId)
                .collection(GChatContract.Subcollections.MediaChunks)
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            mediaSnapshots.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }

            // 2. Delete all signaling records in batches
            val sigSnapshots = db.collection(GChatContract.Collections.Rooms).document(roomId)
                .collection(GChatContract.Subcollections.CallSignals)
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            sigSnapshots.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }

            // 3. Increment epoch & reset shared music/watch/call/game state atomically
            val defaultTrack = BuiltInTracks.all.first()
            val cleanMusic = MusicState(
                trackId = defaultTrack.id,
                trackTitle = defaultTrack.title,
                artist = defaultTrack.artist,
                playing = false,
                positionSec = 0L,
                updatedByUid = uid,
                updatedByName = initiatorName.trim().ifBlank { "Member" }.take(60),
            )
            db.collection(GChatContract.Collections.Rooms).document(roomId).update(
                mapOf(
                    "epoch" to (room.epoch + 1L),
                    "lastResetByUid" to uid,
                    "music" to cleanMusic.toMap(),
                    "watch" to WatchState().toMap(),
                    "call" to CallState().toMap(),
                    "game" to GameState().toMap(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()

            // 4. Reset linked friendship private invite status so partners can start a fresh session cleanly
            if (room.memberUids.size == 2) {
                val pairId = Friendship.pairIdFor(room.memberUids[0], room.memberUids[1])
                val pairRef = db.collection(GChatContract.Collections.Friendships).document(pairId)
                val pairSnap = try { pairRef.get().await() } catch (_: Exception) { null }
                if (pairSnap != null && pairSnap.exists() && pairSnap.getString("privateRoomId") == roomId) {
                    pairRef.update(
                        mapOf(
                            "privateInviteStatus" to "NONE",
                            "privateInviteByUid" to "",
                            "privateInviteByName" to "",
                            "privateRoomId" to "",
                            "privateAutoKey" to "",
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                }
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun exitAndClearPrivateRoom(room: PrivateRoom): Result<Unit> {
        val roomId = room.roomCode
        val path = "rooms/$roomId"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "Not an authorized room member." }

            // 1. Delete all encrypted messages in batches
            val msgSnapshots = db.collection(GChatContract.Collections.Rooms).document(roomId)
                .collection(GChatContract.Subcollections.Messages)
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            msgSnapshots.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }

            // 1b. Delete all encrypted media chunks in batches
            val mediaSnapshots = db.collection(GChatContract.Collections.Rooms).document(roomId)
                .collection(GChatContract.Subcollections.MediaChunks)
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            mediaSnapshots.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }

            // 2. Delete all signaling packets in batches
            val sigSnapshots = db.collection(GChatContract.Collections.Rooms).document(roomId)
                .collection(GChatContract.Subcollections.CallSignals)
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            sigSnapshots.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }

            // 3. Delete the Private Room document completely so nothing remains
            db.collection(GChatContract.Collections.Rooms).document(roomId).delete().await()

            // 4. Clear private room link on the friendship so both stay in Normal Friend Chat
            if (room.memberUids.size == 2) {
                val pairId = Friendship.pairIdFor(room.memberUids[0], room.memberUids[1])
                val pairRef = db.collection(GChatContract.Collections.Friendships).document(pairId)
                val pairSnap = try { pairRef.get().await() } catch (_: Exception) { null }
                if (pairSnap != null && pairSnap.exists() && pairSnap.getString("privateRoomId") == roomId) {
                    pairRef.update(
                        mapOf(
                            "privateInviteStatus" to "NONE",
                            "privateInviteByUid" to "",
                            "privateInviteByName" to "",
                            "privateRoomId" to "",
                            "privateAutoKey" to "",
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                }
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observePartnerPresence(partnerUid: String?): Flow<UserPresence?> = flow {
        if (partnerUid.isNullOrBlank()) {
            emit(null)
            return@flow
        }
        val path = "presence/$partnerUid"
        emitAll(
            db.collection(GChatContract.Collections.Presence).document(partnerUid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserPresence::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    emit(null)
                }
        )
    }

    suspend fun updatePresenceMoodAndTyping(
        mood: String,
        typingToId: String,
        typingAtMs: Long,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        val path = "presence/$uid"
        return try {
            db.collection(GChatContract.Collections.Presence).document(uid).update(
                mapOf(
                    "mood" to mood.trim().take(40),
                    "typingToId" to typingToId.trim().take(128),
                    "typingAtMs" to typingAtMs.coerceAtLeast(0L),
                    "lastSeenMs" to System.currentTimeMillis(),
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
}
