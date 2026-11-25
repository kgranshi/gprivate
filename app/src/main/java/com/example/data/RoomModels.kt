package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val friendCode: String = "",
    val activeRoomId: String? = null,
    val banned: Boolean = false,
    val banReason: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CatalogTrack(
    @DocumentId val id: String = "",
    val trackId: String = "",
    val title: String = "",
    val artist: String = "",
    val mood: String = "Chill",
    val mp3Url: String = "",
    val active: Boolean = true,
    val addedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CatalogGame(
    @DocumentId val id: String = "",
    val gameId: String = "",
    val title: String = "",
    val description: String = "",
    val templateType: String = "TRUTH_OR_DARE", // COUPLE_QUIZ, TRUTH_OR_DARE, WORD_SCRAMBLE, HTML_WEB_GAME
    val prompts: List<String> = emptyList(),
    val active: Boolean = true,
    val addedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class EmailLookup(
    @DocumentId val id: String = "",
    val emailHash: String = "",
    val userId: String = "",
    val displayName: String = "",
    val friendCode: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class FriendCodeLookup(
    @DocumentId val id: String = "",
    val friendCode: String = "",
    val userId: String = "",
    val displayName: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class UserPresence(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val online: Boolean = false,
    val lastSeenMs: Long = 0L,
    val friendUids: List<String> = emptyList(),
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class MusicState(
    val trackId: String = "midnight_lofi",
    val trackTitle: String = "Midnight Lo-Fi Drift",
    val artist: String = "G Private Synth",
    val playing: Boolean = false,
    val positionSec: Long = 0L,
    val updatedByUid: String = "",
    val updatedByName: String = "",
) {
    fun toMap(): Map<String, Any> = mapOf(
        "trackId" to trackId,
        "trackTitle" to trackTitle,
        "artist" to artist,
        "playing" to playing,
        "positionSec" to positionSec,
        "updatedByUid" to updatedByUid,
        "updatedByName" to updatedByName,
    )
}

@Keep
@IgnoreExtraProperties
data class CallState(
    val callStatus: String = "IDLE", // IDLE, RINGING, ACTIVE
    val callType: String = "VOICE",  // VOICE, VIDEO
    val callerUid: String = "",
    val callerName: String = "",
    val callerMuted: Boolean = false,
    val calleeMuted: Boolean = false,
    val cameraOn: Boolean = false,
    val videoPausedForGame: Boolean = false,
    val wasVideoBeforeGame: Boolean = false,
    val startedEpochMillis: Long = 0L,
) {
    fun toMap(): Map<String, Any> = mapOf(
        "callStatus" to callStatus,
        "callType" to callType,
        "callerUid" to callerUid,
        "callerName" to callerName,
        "callerMuted" to callerMuted,
        "calleeMuted" to calleeMuted,
        "cameraOn" to cameraOn,
        "videoPausedForGame" to videoPausedForGame,
        "wasVideoBeforeGame" to wasVideoBeforeGame,
        "startedEpochMillis" to startedEpochMillis,
    )
}

@Keep
@IgnoreExtraProperties
data class Friendship(
    @DocumentId val id: String = "",
    val memberUids: List<String> = emptyList(),
    val requesterUid: String = "",
    val requesterName: String = "",
    val recipientUid: String = "",
    val recipientName: String = "",
    val status: String = "PENDING", // PENDING, ACCEPTED
    val call: CallState = CallState(),
    val privateInviteStatus: String = "NONE", // NONE, PENDING, ACTIVE
    val privateInviteByUid: String = "",
    val privateInviteByName: String = "",
    val privateRoomId: String = "",
    val privateAutoKey: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun partnerUidFor(myUid: String): String {
        return if (requesterUid == myUid) recipientUid else requesterUid
    }

    fun partnerNameFor(myUid: String): String {
        return if (requesterUid == myUid) recipientName else requesterName
    }

    companion object {
        fun pairIdFor(uidA: String, uidB: String): String {
            return listOf(uidA, uidB).sorted().joinToString("_")
        }
    }
}

@Keep
@IgnoreExtraProperties
data class FriendMessage(
    @DocumentId val id: String = "",
    val pairId: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val memberUids: List<String> = emptyList(),
    val text: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class GameState(
    val gameType: String = "NONE",   // NONE, TIC_TAC_TOE, CONNECT_FOUR, RPS_DUEL, COUPLE_QUIZ, TRUTH_OR_DARE, WORD_SCRAMBLE, LUDO, CHESS, CARROM, POOL, HTML_WEB_GAME
    val gameStatus: String = "IDLE", // IDLE, CHALLENGE, ACTIVE, FINISHED
    val proposedByUid: String = "",
    val proposedByName: String = "",
    val turnUid: String = "",
    val board: String = "",
    val winnerUid: String = "",
    val playerOneScore: Long = 0L,
    val playerTwoScore: Long = 0L,
) {
    fun toMap(): Map<String, Any> = mapOf(
        "gameType" to gameType,
        "gameStatus" to gameStatus,
        "proposedByUid" to proposedByUid,
        "proposedByName" to proposedByName,
        "turnUid" to turnUid,
        "board" to board,
        "winnerUid" to winnerUid,
        "playerOneScore" to playerOneScore,
        "playerTwoScore" to playerTwoScore,
    )
}

@Keep
@IgnoreExtraProperties
data class PrivateRoom(
    @DocumentId val id: String = "",
    val roomCode: String = "",
    val roomName: String = "Our Private Room",
    val ownerUid: String = "",
    val memberOneUid: String = "",
    val memberOneName: String = "",
    val memberTwoUid: String? = null,
    val memberTwoName: String? = null,
    val memberUids: List<String> = emptyList(),
    val passcodeHash: String = "",
    val lastJoinVerifier: String? = null,
    val epoch: Long = 1L,
    val lastResetByUid: String? = null,
    val themeId: String = "MIDNIGHT_OBSIDIAN",
    val notificationPreviewsEnabled: Boolean = false,
    val music: MusicState = MusicState(),
    val call: CallState = CallState(),
    val game: GameState = GameState(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun partnerNameFor(uid: String): String? {
        return when (uid) {
            memberOneUid -> memberTwoName
            memberTwoUid -> memberOneName
            else -> null
        }
    }

    fun partnerUidFor(uid: String): String? {
        return when (uid) {
            memberOneUid -> memberTwoUid
            memberTwoUid -> memberOneUid
            else -> null
        }
    }
}

enum class MessageType {
    TEXT,
    IMAGE,
    SYSTEM;

    companion object {
        fun fromRaw(raw: String): MessageType {
            return entries.firstOrNull { it.name == raw } ?: TEXT
        }
    }
}

@Keep
@IgnoreExtraProperties
data class RoomMessage(
    @DocumentId val id: String = "",
    val roomId: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val memberUids: List<String> = emptyList(),
    val epoch: Long = 1L,
    val messageType: String = "TEXT",
    val ciphertext: String = "",
    val iv: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

data class DecryptedMessage(
    val id: String,
    val senderUid: String,
    val senderName: String,
    val epoch: Long,
    val type: MessageType,
    val textContent: String,
    val imageBytes: ByteArray?,
    val createdAt: Timestamp?,
    val decryptionOk: Boolean,
)

enum class SignalType {
    OFFER,
    ANSWER,
    ICE,
    HANGUP;

    companion object {
        fun fromRaw(raw: String): SignalType {
            return entries.firstOrNull { it.name == raw } ?: OFFER
        }
    }
}

@Keep
@IgnoreExtraProperties
data class CallSignal(
    @DocumentId val id: String = "",
    val roomId: String = "",
    val senderUid: String = "",
    val memberUids: List<String> = emptyList(),
    val signalType: String = "OFFER",
    val payload: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class FriendCallSignal(
    @DocumentId val id: String = "",
    val pairId: String = "",
    val senderUid: String = "",
    val memberUids: List<String> = emptyList(),
    val signalType: String = "OFFER",
    val payload: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class WebRtcIceConfig(
    @DocumentId val id: String = "",
    val configId: String = "webrtc_ice",
    val turnUrls: List<String> = emptyList(),
    val turnUsername: String = "",
    val turnCredential: String = "",
    val meteredApiUrl: String = "",
    val usePublicOpenRelay: Boolean = true,
    val updatedByUid: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class CuratedTrack(
    val id: String,
    val title: String,
    val artist: String,
    val mood: String,
    val bpmLabel: String,
    val baseFreqHz: Double,
    val chordHz: List<Double>,
    val mp3Url: String? = null,
)

object BuiltInTracks {
    val all = listOf(
        CuratedTrack(
            id = "midnight_lofi",
            title = "Midnight Lo-Fi Drift",
            artist = "G Private Synth",
            mood = "Warm & Slow",
            bpmLabel = "72 BPM",
            baseFreqHz = 220.0,
            chordHz = listOf(220.0, 261.63, 329.63, 392.0),
        ),
        CuratedTrack(
            id = "rain_sanctuary",
            title = "Rain on Sanctuary Glass",
            artist = "Duo Ambient",
            mood = "Calm Rain",
            bpmLabel = "64 BPM",
            baseFreqHz = 196.0,
            chordHz = listOf(196.0, 246.94, 293.66, 369.99),
        ),
        CuratedTrack(
            id = "warm_rhodes",
            title = "Warm Rhodes Dusk",
            artist = "Velvet Keys",
            mood = "Soulful",
            bpmLabel = "80 BPM",
            baseFreqHz = 261.63,
            chordHz = listOf(261.63, 329.63, 392.0, 493.88),
        ),
        CuratedTrack(
            id = "starlight_pulse",
            title = "Starlight Pulse",
            artist = "Nocturne Echo",
            mood = "Dreamy",
            bpmLabel = "92 BPM",
            baseFreqHz = 293.66,
            chordHz = listOf(293.66, 349.23, 440.0, 523.25),
        ),
        CuratedTrack(
            id = "ocean_horizon",
            title = "Ocean Horizon",
            artist = "Blue Hour",
            mood = "Meditative",
            bpmLabel = "60 BPM",
            baseFreqHz = 174.61,
            chordHz = listOf(174.61, 220.0, 261.63, 349.23),
        ),
    )

    fun findById(id: String): CuratedTrack = all.firstOrNull { it.id == id } ?: all.first()
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
