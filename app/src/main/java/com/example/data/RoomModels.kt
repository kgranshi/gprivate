package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val username: String = "",
    val email: String = "",
    val friendCode: String = "",
    val ageVerified18Plus: Boolean = true,
    val acceptedTerms: Boolean = false,
    val onboardingCompleted: Boolean = false,
    val avatarBase64: String = "",
    val passwordSalt: String = "",
    val passwordHash: String = "",
    val privatePresenceMode: String = "BUSY", // BUSY | OFFLINE
    val activeRoomId: String? = null,
    val banned: Boolean = false,
    val banReason: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class UsernameLookup(
    @DocumentId val id: String = "",
    val username: String = "",
    val userId: String = "",
    val displayName: String = "",
    val friendCode: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class SupportAdminConfig(
    @DocumentId val id: String = "",
    val configId: String = "support_admin",
    val adminUid: String = "",
    val displayName: String = "G Chat",
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class UserReport(
    @DocumentId val id: String = "",
    val reporterUid: String = "",
    val reporterName: String = "",
    val reportedUid: String = "",
    val reportedName: String = "",
    val pairId: String = "",
    val reason: String = "",
    val details: String = "",
    val status: String = "OPEN", // OPEN, RESOLVED, DISMISSED
    val reviewedByUid: String = "",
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
    val audienceScope: String = "BOTH", // BOTH, FAMILY_ONLY, PRIVATE_ADULT
    val active: Boolean = true,
    val addedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun isAllowedInFamily(): Boolean = audienceScope != "PRIVATE_ADULT"
    fun supportsAge(isAdult: Boolean): Boolean = isAdult || audienceScope != "PRIVATE_ADULT"
}

@Keep
@IgnoreExtraProperties
data class CatalogGame(
    @DocumentId val id: String = "",
    val gameId: String = "",
    val title: String = "",
    val description: String = "",
    val templateType: String = "TRUTH_OR_DARE", // COUPLE_QUIZ, TRUTH_OR_DARE, WORD_SCRAMBLE, HTML_WEB_GAME
    val prompts: List<String> = emptyList(),
    val audienceScope: String = "BOTH", // BOTH, FAMILY_ONLY, PRIVATE_ADULT
    val active: Boolean = true,
    val addedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun isAllowedInFamily(): Boolean =
        audienceScope != "PRIVATE_ADULT" && templateType != "TRUTH_OR_DARE"

    fun supportsAge(isAdult: Boolean): Boolean =
        isAdult || (audienceScope != "PRIVATE_ADULT" && templateType != "TRUTH_OR_DARE")
}

@Keep
@IgnoreExtraProperties
data class CatalogTheme(
    @DocumentId val id: String = "",
    val themeId: String = "",
    val name: String = "",
    val subtitle: String = "",
    val seasonTag: String = "Festival",
    val wallpaperUrl: String = "",
    val ambientEffect: String = "SPARKLES", // NONE, SPARKLES, FESTIVAL_LIGHTS, HEARTS, SNOW
    val audienceScope: String = "BOTH", // BOTH, FAMILY_ONLY, PRIVATE_ADULT
    @get:PropertyName("isDark")
    @field:PropertyName("isDark")
    val isDark: Boolean = true,
    val bgHex: String = "#0B0D14",
    val bgGlowHex: String = "#1B1E36",
    val primaryHex: String = "#A78BFA",
    val secondaryHex: String = "#F472B6",
    val myBubbleHex: String = "#4C1D95",
    val myTextHex: String = "#FFFFFF",
    val partnerBubbleHex: String = "#1E2235",
    val partnerTextHex: String = "#F8FAFC",
    val inputBarHex: String = "#141724",
    val active: Boolean = true,
    val addedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun isAllowedInFamily(): Boolean = audienceScope != "PRIVATE_ADULT"
    fun supportsAge(isAdult: Boolean): Boolean = isAdult || audienceScope != "PRIVATE_ADULT"
}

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
    val username: String = "",
    val avatarBase64: String = "",
    val activityStatus: String = "", // "" or "PRIVATE"
    val online: Boolean = false,
    val lastSeenMs: Long = 0L,
    val friendUids: List<String> = emptyList(),
    val mood: String = "",
    val typingToId: String = "",
    val typingAtMs: Long = 0L,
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
data class WatchState(
    val videoUrl: String = "",
    val videoId: String = "",
    val title: String = "",
    val playing: Boolean = false,
    val positionSec: Long = 0L,
    val updatedByUid: String = "",
    val updatedByName: String = "",
) {
    fun toMap(): Map<String, Any> = mapOf(
        "videoUrl" to videoUrl,
        "videoId" to videoId,
        "title" to title,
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
    @get:PropertyName("isAdminSupport")
    @field:PropertyName("isAdminSupport")
    val isAdminSupport: Boolean = false,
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
    val messageType: String = "TEXT", // TEXT, IMAGE, VOICE, VIDEO
    val replyToId: String = "",
    val replyPreview: String = "",
    val reactions: Map<String, String> = emptyMap(),
    val mediaId: String = "",
    val chunkCount: Int = 0,
    val mimeType: String = "",
    val durationSec: Int = 0,
    val sizeBytes: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class GameState(
    val gameType: String = "NONE",   // NONE, TIC_TAC_TOE, CONNECT_FOUR, RPS_DUEL, COUPLE_QUIZ, TRUTH_OR_DARE, WORD_SCRAMBLE, LUDO, BAGH_CHAL, CHESS, CARROM, POOL, HTML_WEB_GAME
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
    val customWallpaperUrl: String = "",
    val notificationPreviewsEnabled: Boolean = false,
    val music: MusicState = MusicState(),
    val watch: WatchState = WatchState(),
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
    VOICE,
    VIDEO,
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
    val replyToId: String = "",
    val replyCiphertext: String = "",
    val replyIv: String = "",
    val reactions: Map<String, String> = emptyMap(),
    val mediaId: String = "",
    val chunkCount: Int = 0,
    val mimeType: String = "",
    val durationSec: Int = 0,
    val sizeBytes: Long = 0L,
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
    val replyToId: String = "",
    val replyPreview: String = "",
    val reactions: Map<String, String> = emptyMap(),
    val mediaId: String = "",
    val chunkCount: Int = 0,
    val mimeType: String = "",
    val durationSec: Int = 0,
    val sizeBytes: Long = 0L,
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

@Keep
@IgnoreExtraProperties
data class AppUpdateConfig(
    @DocumentId val id: String = "",
    val configId: String = "app_update",
    val latestVersionCode: Long = 1L,
    val latestVersionName: String = "1.0",
    val releaseNotes: String = "",
    val updateUrl: String = "",
    val githubRepo: String = "",
    val forceUpdate: Boolean = false,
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

@Keep
@IgnoreExtraProperties
data class FamilyRoom(
    @DocumentId val id: String = "",
    val roomCode: String = "",
    val roomName: String = "Family Living Room",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val themeId: String = "MIDNIGHT_OBSIDIAN",
    val music: MusicState = MusicState(),
    val game: GameState = GameState(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class FamilyMessage(
    @DocumentId val id: String = "",
    val familyId: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val senderAvatarBase64: String = "",
    val memberUids: List<String> = emptyList(),
    val text: String = "",
    val messageType: String = "TEXT", // TEXT, IMAGE, VOICE, VIDEO
    val replyToId: String = "",
    val replyPreview: String = "",
    val reactions: Map<String, String> = emptyMap(),
    val mediaId: String = "",
    val chunkCount: Int = 0,
    val mimeType: String = "",
    val durationSec: Int = 0,
    val sizeBytes: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class FamilyVoicePeer(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val micMuted: Boolean = false,
    val sessionEpoch: Long = 1L,
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class FamilyVoiceSignal(
    @DocumentId val id: String = "",
    val familyId: String = "",
    val senderUid: String = "",
    val targetUid: String = "",
    val memberUids: List<String> = emptyList(),
    val signalType: String = "OFFER",
    val payload: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
