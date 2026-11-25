package com.example.data

import android.content.Context
import com.example.R
import com.example.crypto.RoomCrypto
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
            db.collection("rooms")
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
            db.collection("rooms").document(roomId).collection("messages")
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
            db.collection("rooms").document(roomId).collection("call_signals")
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
    ): Result<Unit> {
        val roomId = room.roomCode
        val path = "rooms/$roomId/messages"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "Not an authorized room member." }
            require(plaintext.isNotBlank()) { "Message cannot be empty." }
            val encrypted = RoomCrypto.encryptText(plaintext, key, roomId, room.epoch)
            val msgRef = db.collection("rooms").document(roomId).collection("messages").document()
            val payload = mapOf(
                "roomId" to roomId,
                "senderUid" to uid,
                "senderName" to senderName.trim().ifBlank { "Member" }.take(60),
                "memberUids" to room.memberUids,
                "epoch" to room.epoch,
                "messageType" to type.name,
                "ciphertext" to encrypted.ciphertextBase64,
                "iv" to encrypted.ivBase64,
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
            val msgRef = db.collection("rooms").document(roomId).collection("messages").document()
            val payload = mapOf(
                "roomId" to roomId,
                "senderUid" to uid,
                "senderName" to senderName.trim().ifBlank { "Member" }.take(60),
                "memberUids" to room.memberUids,
                "epoch" to room.epoch,
                "messageType" to MessageType.IMAGE.name,
                "ciphertext" to encrypted.ciphertextBase64,
                "iv" to encrypted.ivBase64,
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

    suspend fun backfillPreJoinMessages(room: PrivateRoom, messages: List<RoomMessage>): Result<Unit> {
        val roomId = room.roomCode
        return try {
            val uid = requireUserId()
            if (room.memberUids.size != 2 || uid !in room.memberUids) return Result.success(Unit)
            val outdated = messages.filter { it.memberUids != room.memberUids }
            if (outdated.isEmpty()) return Result.success(Unit)
            val batch = db.batch()
            outdated.take(50).forEach { msg ->
                val ref = db.collection("rooms").document(roomId).collection("messages").document(msg.id)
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
            db.collection("rooms").document(room.roomCode).update(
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
            db.collection("rooms").document(room.roomCode)
                .collection("call_signals").document()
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
            val snaps = db.collection("rooms").document(roomId)
                .collection("call_signals")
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
            db.collection("rooms").document(room.roomCode).update(
                mapOf(
                    "call" to call.toMap(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()

            if (signalType != null && !signalPayload.isNullOrBlank()) {
                val signalRef = db.collection("rooms").document(room.roomCode)
                    .collection("call_signals").document()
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
            db.collection("rooms").document(room.roomCode).update(updates).await()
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
            db.collection("rooms").document(room.roomCode).update(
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

    suspend fun instantRoomReset(room: PrivateRoom, initiatorName: String): Result<Unit> {
        val roomId = room.roomCode
        val path = "rooms/$roomId"
        return try {
            val uid = requireUserId()
            require(uid in room.memberUids) { "Not an authorized room member." }

            // 1. Delete all shared messages in batches
            val msgSnapshots = db.collection("rooms").document(roomId)
                .collection("messages")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            msgSnapshots.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }

            // 2. Delete all signaling records in batches
            val sigSnapshots = db.collection("rooms").document(roomId)
                .collection("call_signals")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            sigSnapshots.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }

            // 3. Increment epoch & reset shared music/call/game state atomically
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
            db.collection("rooms").document(roomId).update(
                mapOf(
                    "epoch" to (room.epoch + 1L),
                    "lastResetByUid" to uid,
                    "music" to cleanMusic.toMap(),
                    "call" to CallState().toMap(),
                    "game" to GameState().toMap(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()

            // 4. Reset linked friendship private invite status so partners can start a fresh session cleanly
            if (room.memberUids.size == 2) {
                val pairId = Friendship.pairIdFor(room.memberUids[0], room.memberUids[1])
                val pairRef = db.collection("friendships").document(pairId)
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
            val msgSnapshots = db.collection("rooms").document(roomId)
                .collection("messages")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            msgSnapshots.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }

            // 2. Delete all signaling packets in batches
            val sigSnapshots = db.collection("rooms").document(roomId)
                .collection("call_signals")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            sigSnapshots.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }

            // 3. Delete the Private Room document completely so nothing remains
            db.collection("rooms").document(roomId).delete().await()

            // 4. Clear private room link on the friendship so both stay in Normal Friend Chat
            if (room.memberUids.size == 2) {
                val pairId = Friendship.pairIdFor(room.memberUids[0], room.memberUids[1])
                val pairRef = db.collection("friendships").document(pairId)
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
}
