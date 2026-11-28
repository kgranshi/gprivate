package com.example.ui.room

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.crypto.RoomCrypto
import com.example.data.AdminRepository
import com.example.data.BuiltInTracks
import com.example.data.CallSignal
import com.example.data.CallState
import com.example.data.CatalogGame
import com.example.data.CatalogTheme
import com.example.data.CatalogTrack
import com.example.data.CuratedTrack
import com.example.data.DecryptedMessage
import com.example.data.GameState
import com.example.data.LocalPrivacyStore
import com.example.data.MessageType
import com.example.data.PrivateRoom
import com.example.data.RoomMessage
import com.example.data.RoomRepository
import com.example.data.RoomSnapshotPayload
import com.example.data.SignalType
import com.example.data.UiState
import com.example.data.UserPresence
import com.example.data.WatchState
import com.example.media.AmbientMusicEngine
import com.example.media.CallQualityMode
import com.example.media.IncomingCallSignal
import com.example.media.WebRtcCallEngine
import com.example.media.WebRtcTelemetryState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.webrtc.EglBase
import org.webrtc.VideoTrack
import javax.crypto.spec.SecretKeySpec

enum class RoomTab(val label: String) {
    CHAT("Chat"),
    CALL("Call"),
    MUSIC("Music"),
    GAMES("Games"),
    ROOM("Room"),
}

data class RoomShellUiData(
    val room: PrivateRoom?,
    val isFromCache: Boolean,
    val offlineEpochLocked: Boolean,
    val unlockedPasscode: String?,
    val epochKey: SecretKeySpec?,
    val keyFingerprint: String,
    val messages: List<DecryptedMessage>,
    val callSignals: List<CallSignal>,
    val catalogTracks: List<CatalogTrack>,
    val catalogGames: List<CatalogGame>,
    val catalogThemes: List<CatalogTheme>,
    val partnerPresence: UserPresence?,
    val resetNotice: String?,
)

@OptIn(ExperimentalCoroutinesApi::class)
class RoomViewModel(
    private val repository: RoomRepository,
    private val adminRepository: AdminRepository,
    private val privacyStore: LocalPrivacyStore,
    private val musicEngine: AmbientMusicEngine,
    private val webRtcEngine: WebRtcCallEngine,
    private val currentUserId: String,
    private val currentUserName: String,
) : ViewModel() {

    private val _activeRoomId = MutableStateFlow<String?>(null)
    private val _unlockedPasscodes = MutableStateFlow<Map<String, String>>(emptyMap())
    private val _serverVerifiedEpochs = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val _lastSeenEpochs = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val _resetNotice = MutableStateFlow<String?>(null)

    private val _isActionBusy = MutableStateFlow(false)
    val isActionBusy: StateFlow<Boolean> = _isActionBusy.asStateFlow()

    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _selectedTab = MutableStateFlow(RoomTab.CHAT)
    val selectedTab: StateFlow<RoomTab> = _selectedTab.asStateFlow()

    private val _localSpeakerOn = MutableStateFlow(false)
    val localSpeakerOn: StateFlow<Boolean> = _localSpeakerOn.asStateFlow()

    private val _roomDeletedExitEvent = MutableStateFlow<String?>(null)
    val roomDeletedExitEvent: StateFlow<String?> = _roomDeletedExitEvent.asStateFlow()

    val localVideoTrack: StateFlow<VideoTrack?> = webRtcEngine.localVideoTrack
    val remoteVideoTrack: StateFlow<VideoTrack?> = webRtcEngine.remoteVideoTrack
    val callTelemetry: StateFlow<WebRtcTelemetryState> = webRtcEngine.telemetry
    val eglContext: EglBase.Context get() = webRtcEngine.eglContext

    private val _mediaBytesCache = MutableStateFlow<Map<String, ByteArray>>(emptyMap())
    val mediaBytesCache: StateFlow<Map<String, ByteArray>> = _mediaBytesCache.asStateFlow()

    private val _loadingMediaIds = MutableStateFlow<Set<String>>(emptySet())
    val loadingMediaIds: StateFlow<Set<String>> = _loadingMediaIds.asStateFlow()

    val appLockEnabled: StateFlow<Boolean> = privacyStore.appLockEnabled.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = false,
    )

    val typingIndicatorEnabled: StateFlow<Boolean> = privacyStore.typingIndicatorEnabled.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = true,
    )

    val moodSharingEnabled: StateFlow<Boolean> = privacyStore.moodSharingEnabled.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = true,
    )

    val myMoodStatus: StateFlow<String> = privacyStore.myMoodStatus.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = "",
    )

    private var activeDisplayName: String = currentUserName
    private var _loadedRoomIdInSession: String? = null
    private var _exitingSelfRoomId: String? = null
    private var _cachedCatalogTracks: List<CatalogTrack> = emptyList()
    private var lastTypingSentMs: Long = 0L
    private var lastTypingTarget: String = ""
    private var roomRingingWatchJob: Job? = null
    private var roomRingingWatchedKey: String = ""

    fun updateIdentity(displayName: String) {
        val clean = displayName.trim().takeIf { it.isNotBlank() }
        if (clean != null) {
            activeDisplayName = clean
        }
    }

    fun setActiveRoomId(roomId: String?) {
        val normalized = roomId?.trim()?.takeIf { it.isNotBlank() }
        if (_activeRoomId.value != normalized) {
            _activeRoomId.value = normalized
            _loadedRoomIdInSession = null
            _selectedTab.value = RoomTab.CHAT
            _resetNotice.value = null
            _mediaBytesCache.value = emptyMap()
            _loadingMediaIds.value = emptySet()
            if (lastTypingTarget.isNotBlank()) {
                clearRoomTypingStatus()
            }
            if (normalized == null) {
                musicEngine.syncPlayback("midnight_lofi", false)
                webRtcEngine.endSession()
            }
        }
    }

    fun consumeRoomDeletedExitEvent() {
        _roomDeletedExitEvent.value = null
    }

    private val catalogTracksStream: StateFlow<List<CatalogTrack>> =
        adminRepository.observeActiveCatalogTracks(currentUserId)
            .map { list ->
                _cachedCatalogTracks = list
                list
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = emptyList(),
            )

    private val catalogGamesStream: StateFlow<List<CatalogGame>> =
        adminRepository.observeActiveCatalogGames(currentUserId)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = emptyList(),
            )

    private val catalogThemesStream: StateFlow<List<CatalogTheme>> =
        adminRepository.observeActiveCatalogThemes(currentUserId)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = emptyList(),
            )

    private val roomStream: StateFlow<UiState<RoomSnapshotPayload>> = _activeRoomId
        .flatMapLatest { roomId ->
            if (roomId == null) {
                musicEngine.syncPlayback("midnight_lofi", false)
                flowOf<UiState<RoomSnapshotPayload>>(UiState.Success(RoomSnapshotPayload(null, false)))
            } else {
                repository.observeRoomById(roomId, currentUserId)
                    .map<RoomSnapshotPayload, UiState<RoomSnapshotPayload>> { payload ->
                        val room = payload.room
                        if (room != null) {
                            _loadedRoomIdInSession = room.roomCode
                            handleRoomSideEffects(room, payload.isFromCache, _cachedCatalogTracks)
                        } else {
                            musicEngine.syncPlayback("midnight_lofi", false)
                            if (_loadedRoomIdInSession == roomId && _exitingSelfRoomId != roomId) {
                                viewModelScope.launch {
                                    privacyStore.clearRoomSecrets(roomId)
                                }
                                _unlockedPasscodes.value = _unlockedPasscodes.value - roomId
                                _loadedRoomIdInSession = null
                                _roomDeletedExitEvent.value = roomId
                            }
                        }
                        UiState.Success(payload)
                    }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val rootError = firestoreError ?: error
                        Log.w(TAG, "Error observing private room", rootError)
                        emit(UiState.Error(rootError.message ?: "Failed to sync private room"))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading,
        )

    private val messagesStream: StateFlow<List<RoomMessage>> = roomStream
        .flatMapLatest { state ->
            val room = (state as? UiState.Success)?.data?.room
            if (room == null) flowOf(emptyList())
            else repository.observeMessages(room.roomCode, currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(TAG, "Error observing messages", firestoreError ?: error)
                    emit(emptyList())
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList(),
        )

    private val signalsStream: StateFlow<List<CallSignal>> = roomStream
        .flatMapLatest { state ->
            val room = (state as? UiState.Success)?.data?.room
            if (room == null) flowOf(emptyList())
            else repository.observeCallSignals(room.roomCode, currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(TAG, "Error observing call signals", firestoreError ?: error)
                    emit(emptyList())
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList(),
        )

    private val partnerPresenceStream: StateFlow<UserPresence?> = roomStream
        .map { (it as? UiState.Success)?.data?.room?.partnerUidFor(currentUserId) }
        .distinctUntilChanged()
        .flatMapLatest { partnerUid ->
            repository.observePartnerPresence(partnerUid)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = null,
        )

    private val iceConfigStream = adminRepository.observeWebRtcIceConfig(currentUserId)
        .catch { emit(null) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = null,
        )

    init {
        viewModelScope.launch {
            combine(
                roomStream,
                signalsStream,
                iceConfigStream,
            ) { rState, signals, iceConfig ->
                Triple(rState, signals, iceConfig)
            }.collectLatest { (rState, signals, iceConfig) ->
                val room = (rState as? UiState.Success)?.data?.room
                val call = room?.call
                if (room == null || call == null || call.callStatus == "IDLE") {
                    roomRingingWatchJob?.cancel()
                    roomRingingWatchJob = null
                    roomRingingWatchedKey = ""
                    musicEngine.setVoiceDucking(voiceActive = false, micUnmuted = false)
                    webRtcEngine.endSession()
                } else {
                    val isCaller = call.callerUid == currentUserId
                    if (call.callStatus == "RINGING" && isCaller) {
                        val watchKey = "${room.roomCode}_${call.startedEpochMillis}"
                        if (roomRingingWatchedKey != watchKey || roomRingingWatchJob?.isActive != true) {
                            roomRingingWatchJob?.cancel()
                            roomRingingWatchedKey = watchKey
                            val capturedRoom = room
                            val startedMs = call.startedEpochMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
                            roomRingingWatchJob = viewModelScope.launch {
                                val remainingMs = (startedMs + 28_000L - System.currentTimeMillis()).coerceIn(1_000L, 28_000L)
                                delay(remainingMs)
                                if (isActive) {
                                    _statusBanner.value = "No answer — call ended."
                                    endCall(capturedRoom)
                                }
                            }
                        }
                    } else {
                        roomRingingWatchJob?.cancel()
                        roomRingingWatchJob = null
                        roomRingingWatchedKey = ""
                    }
                    val shouldRunWebRtc = isCaller || call.callStatus == "ACTIVE"
                    val myMuted = if (isCaller) call.callerMuted else call.calleeMuted
                    musicEngine.setVoiceDucking(
                        voiceActive = call.callStatus == "ACTIVE" || call.callStatus == "RINGING",
                        micUnmuted = shouldRunWebRtc && !myMuted,
                    )
                    if (shouldRunWebRtc) {
                        val sessionEpoch = call.startedEpochMillis.takeIf { it > 0L } ?: 1L
                        val sessionKey = "room_${room.roomCode}_$sessionEpoch"
                        val camOn = call.cameraOn && !call.videoPausedForGame
                        webRtcEngine.startOrUpdateSession(
                            sessionKey = sessionKey,
                            sessionEpoch = sessionEpoch,
                            isCaller = isCaller,
                            micMuted = myMuted,
                            cameraOn = camOn,
                            iceConfig = iceConfig,
                            emitSignal = { sigType, payload ->
                                repository.sendRoomCallSignal(room, sigType, payload)
                            },
                        )
                        webRtcEngine.processSignals(
                            signals.map {
                                IncomingCallSignal(
                                    id = it.id,
                                    senderUid = it.senderUid,
                                    type = SignalType.fromRaw(it.signalType),
                                    payload = it.payload,
                                )
                            }
                        )
                    } else {
                        webRtcEngine.endSession()
                    }
                }
            }
        }
    }

    val uiState: StateFlow<UiState<RoomShellUiData>> = combine(
        roomStream,
        messagesStream,
        signalsStream,
        _unlockedPasscodes,
        _serverVerifiedEpochs,
        _resetNotice,
        catalogTracksStream,
        catalogGamesStream,
        catalogThemesStream,
        partnerPresenceStream,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val rState = values[0] as UiState<RoomSnapshotPayload>
        @Suppress("UNCHECKED_CAST")
        val rawMessages = values[1] as List<RoomMessage>
        @Suppress("UNCHECKED_CAST")
        val signals = values[2] as List<CallSignal>
        @Suppress("UNCHECKED_CAST")
        val passcodes = values[3] as Map<String, String>
        @Suppress("UNCHECKED_CAST")
        val verifiedEpochs = values[4] as Map<String, Long>
        val resetNote = values[5] as String?
        @Suppress("UNCHECKED_CAST")
        val catalogTracks = values[6] as List<CatalogTrack>
        @Suppress("UNCHECKED_CAST")
        val catalogGames = values[7] as List<CatalogGame>
        @Suppress("UNCHECKED_CAST")
        val catalogThemes = values[8] as List<CatalogTheme>
        val partnerPresence = values[9] as UserPresence?

        when (rState) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> UiState.Error(rState.message)
            is UiState.Success -> {
                val payload = rState.data
                val room = payload.room
                if (room == null) {
                    UiState.Success(
                        RoomShellUiData(
                            room = null,
                            isFromCache = payload.isFromCache,
                            offlineEpochLocked = false,
                            unlockedPasscode = null,
                            epochKey = null,
                            keyFingerprint = "",
                            messages = emptyList(),
                            callSignals = emptyList(),
                            catalogTracks = catalogTracks,
                            catalogGames = catalogGames,
                            catalogThemes = catalogThemes,
                            partnerPresence = null,
                            resetNotice = resetNote,
                        )
                    )
                } else {
                    val mp3Url = catalogTracks.firstOrNull { it.trackId == room.music.trackId }?.mp3Url
                    val watchActive = room.watch.videoId.isNotBlank() && room.watch.playing
                    val canAutoAdvance = room.music.updatedByUid == currentUserId ||
                        (room.music.updatedByUid.isBlank() && room.ownerUid == currentUserId)
                    musicEngine.syncPlayback(
                        trackId = room.music.trackId,
                        shouldPlay = room.music.playing && !watchActive,
                        mp3Url = mp3Url,
                        onTrackCompleted = if (canAutoAdvance) {
                            { nextMusicTrack(room) }
                        } else null,
                    )

                    val passcode = passcodes[room.roomCode]
                    val verifiedInSession = verifiedEpochs[room.roomCode] == room.epoch
                    val offlineEpochLocked = payload.isFromCache && !verifiedInSession
                    val key = if (passcode != null && !offlineEpochLocked) {
                        RoomCrypto.deriveEpochKey(room.roomCode, passcode, room.epoch)
                    } else null
                    val fingerprint = if (passcode != null) {
                        RoomCrypto.keyFingerprint(room.roomCode, passcode, room.epoch)
                    } else ""

                    val decrypted = if (key != null && !offlineEpochLocked) {
                        decryptMessages(rawMessages, room, key)
                    } else {
                        emptyList()
                    }

                    UiState.Success(
                        RoomShellUiData(
                            room = room,
                            isFromCache = payload.isFromCache,
                            offlineEpochLocked = offlineEpochLocked,
                            unlockedPasscode = passcode,
                            epochKey = key,
                            keyFingerprint = fingerprint,
                            messages = decrypted,
                            callSignals = signals,
                            catalogTracks = catalogTracks,
                            catalogGames = catalogGames,
                            catalogThemes = catalogThemes,
                            partnerPresence = partnerPresence,
                            resetNotice = resetNote,
                        )
                    )
                }
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading,
    )

    private fun handleRoomSideEffects(
        room: PrivateRoom,
        isFromCache: Boolean,
        catalogTracks: List<CatalogTrack>,
    ) {
        viewModelScope.launch {
            val savedPass = privacyStore.getRoomPasscode(room.roomCode)
            if (savedPass != null &&
                RoomCrypto.passcodeVerifierHash(room.roomCode, savedPass) == room.passcodeHash &&
                _unlockedPasscodes.value[room.roomCode] != savedPass
            ) {
                _unlockedPasscodes.value = _unlockedPasscodes.value + (room.roomCode to savedPass)
            }

            if (!isFromCache) {
                val prevVerified = _serverVerifiedEpochs.value[room.roomCode]
                if (prevVerified != room.epoch) {
                    _serverVerifiedEpochs.value = _serverVerifiedEpochs.value + (room.roomCode to room.epoch)
                    privacyStore.saveVerifiedEpoch(room.roomCode, room.epoch)
                }
            }

            val lastEpoch = _lastSeenEpochs.value[room.roomCode]
            if (lastEpoch != null && room.epoch > lastEpoch) {
                _resetNotice.value =
                    "Room was reset to Epoch #${room.epoch}. Previous history and keys were wiped."
            }
            _lastSeenEpochs.value = _lastSeenEpochs.value + (room.roomCode to room.epoch)
        }

        val mp3Url = catalogTracks.firstOrNull { it.trackId == room.music.trackId }?.mp3Url
        val watchActive = room.watch.videoId.isNotBlank() && room.watch.playing
        val canAutoAdvance = room.music.updatedByUid == currentUserId ||
            (room.music.updatedByUid.isBlank() && room.ownerUid == currentUserId)
        musicEngine.syncPlayback(
            trackId = room.music.trackId,
            shouldPlay = room.music.playing && !watchActive,
            mp3Url = mp3Url,
            onTrackCompleted = if (canAutoAdvance) {
                { nextMusicTrack(room) }
            } else null,
        )
    }

    private fun decryptMessages(
        rawMessages: List<RoomMessage>,
        room: PrivateRoom,
        key: SecretKeySpec,
    ): List<DecryptedMessage> {
        return rawMessages
            .filter { it.epoch == room.epoch }
            .map { msg ->
                val type = MessageType.fromRaw(msg.messageType)
                val replyText = if (msg.replyToId.isNotBlank() && msg.replyCiphertext.isNotBlank() && msg.replyIv.isNotBlank()) {
                    runCatching {
                        RoomCrypto.decryptText(msg.replyCiphertext, msg.replyIv, key, room.roomCode, msg.epoch)
                    }.getOrDefault("")
                } else ""
                try {
                    if (type == MessageType.IMAGE) {
                        val bytes = RoomCrypto.decryptBytes(
                            msg.ciphertext,
                            msg.iv,
                            key,
                            room.roomCode,
                            msg.epoch
                        )
                        DecryptedMessage(
                            id = msg.id,
                            senderUid = msg.senderUid,
                            senderName = msg.senderName,
                            epoch = msg.epoch,
                            type = type,
                            textContent = "Private Photo",
                            imageBytes = bytes,
                            createdAt = msg.createdAt,
                            decryptionOk = true,
                            replyToId = msg.replyToId,
                            replyPreview = replyText,
                            reactions = msg.reactions,
                            mediaId = msg.mediaId,
                            chunkCount = msg.chunkCount,
                            mimeType = msg.mimeType,
                            durationSec = msg.durationSec,
                            sizeBytes = msg.sizeBytes,
                        )
                    } else {
                        val text = RoomCrypto.decryptText(
                            msg.ciphertext,
                            msg.iv,
                            key,
                            room.roomCode,
                            msg.epoch
                        )
                        DecryptedMessage(
                            id = msg.id,
                            senderUid = msg.senderUid,
                            senderName = msg.senderName,
                            epoch = msg.epoch,
                            type = type,
                            textContent = text,
                            imageBytes = null,
                            createdAt = msg.createdAt,
                            decryptionOk = true,
                            replyToId = msg.replyToId,
                            replyPreview = replyText,
                            reactions = msg.reactions,
                            mediaId = msg.mediaId,
                            chunkCount = msg.chunkCount,
                            mimeType = msg.mimeType,
                            durationSec = msg.durationSec,
                            sizeBytes = msg.sizeBytes,
                        )
                    }
                } catch (_: Exception) {
                    DecryptedMessage(
                        id = msg.id,
                        senderUid = msg.senderUid,
                        senderName = msg.senderName,
                        epoch = msg.epoch,
                        type = type,
                        textContent = "Encrypted with another key or epoch",
                        imageBytes = null,
                        createdAt = msg.createdAt,
                        decryptionOk = false,
                        replyToId = msg.replyToId,
                        replyPreview = replyText,
                        reactions = msg.reactions,
                        mediaId = msg.mediaId,
                        chunkCount = msg.chunkCount,
                        mimeType = msg.mimeType,
                        durationSec = msg.durationSec,
                        sizeBytes = msg.sizeBytes,
                    )
                }
            }
    }

    fun selectTab(tab: RoomTab) {
        _selectedTab.value = tab
    }

    fun clearError() {
        _actionError.value = null
    }

    fun clearBanner() {
        _statusBanner.value = null
        _resetNotice.value = null
    }

    fun toggleLocalSpeaker() {
        _localSpeakerOn.value = !_localSpeakerOn.value
    }

    fun switchCallCamera() {
        webRtcEngine.switchCamera()
    }

    fun setCallQualityMode(mode: CallQualityMode) {
        webRtcEngine.setQualityMode(mode)
    }

    fun setAppLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            privacyStore.setAppLockEnabled(enabled)
        }
    }

    fun setTypingIndicatorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            privacyStore.setTypingIndicatorEnabled(enabled)
            if (!enabled) {
                clearRoomTypingStatus()
            }
        }
    }

    fun setMoodSharingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            privacyStore.setMoodSharingEnabled(enabled)
            repository.updatePresenceMoodAndTyping(
                mood = if (enabled) myMoodStatus.value else "",
                typingToId = lastTypingTarget,
                typingAtMs = if (lastTypingTarget.isNotBlank()) lastTypingSentMs else 0L,
            )
        }
    }

    fun setMyMoodStatus(mood: String) {
        viewModelScope.launch {
            val clean = mood.trim().take(40)
            privacyStore.setMyMoodStatus(clean)
            if (moodSharingEnabled.value) {
                repository.updatePresenceMoodAndTyping(
                    mood = clean,
                    typingToId = lastTypingTarget,
                    typingAtMs = if (lastTypingTarget.isNotBlank()) lastTypingSentMs else 0L,
                )
            }
        }
    }

    fun onRoomTypingPulse(roomCode: String, hasText: Boolean) {
        if (!typingIndicatorEnabled.value) return
        val now = System.currentTimeMillis()
        if (!hasText) {
            if (lastTypingTarget == roomCode) {
                clearRoomTypingStatus()
            }
            return
        }
        if (lastTypingTarget == roomCode && (now - lastTypingSentMs) < 2500L) return
        lastTypingTarget = roomCode
        lastTypingSentMs = now
        val mood = if (moodSharingEnabled.value) myMoodStatus.value else ""
        viewModelScope.launch {
            repository.updatePresenceMoodAndTyping(
                mood = mood,
                typingToId = roomCode,
                typingAtMs = now,
            )
        }
    }

    private fun clearRoomTypingStatus() {
        lastTypingTarget = ""
        lastTypingSentMs = 0L
        val mood = if (moodSharingEnabled.value) myMoodStatus.value else ""
        viewModelScope.launch {
            repository.updatePresenceMoodAndTyping(
                mood = mood,
                typingToId = "",
                typingAtMs = 0L,
            )
        }
    }

    fun sendTextMessage(
        room: PrivateRoom,
        key: SecretKeySpec,
        text: String,
        replyToId: String = "",
        replyPreview: String = "",
    ) {
        if (text.isBlank()) return
        clearRoomTypingStatus()
        viewModelScope.launch {
            val res = repository.sendEncryptedMessage(
                room = room,
                plaintext = text.trim(),
                key = key,
                senderName = activeDisplayName,
                type = MessageType.TEXT,
                replyToId = replyToId,
                replyPreviewPlaintext = replyPreview,
            )
            res.onFailure { _actionError.value = it.localizedMessage ?: "Failed to send message." }
        }
    }

    fun sendPrivateImage(
        room: PrivateRoom,
        key: SecretKeySpec,
        bytes: ByteArray,
        replyToId: String = "",
        replyPreview: String = "",
    ) {
        clearRoomTypingStatus()
        viewModelScope.launch {
            _isActionBusy.value = true
            val res = repository.sendEncryptedImage(
                room = room,
                imageBytes = bytes,
                key = key,
                senderName = activeDisplayName,
                replyToId = replyToId,
                replyPreviewPlaintext = replyPreview,
            )
            res.onFailure { _actionError.value = it.localizedMessage ?: "Failed to send private photo." }
            _isActionBusy.value = false
        }
    }

    fun sendPrivateVoice(
        room: PrivateRoom,
        key: SecretKeySpec,
        bytes: ByteArray,
        durationSec: Int,
        replyToId: String = "",
        replyPreview: String = "",
    ) {
        clearRoomTypingStatus()
        viewModelScope.launch {
            _isActionBusy.value = true
            val res = repository.sendEncryptedMediaChunks(
                room = room,
                type = MessageType.VOICE,
                rawBytes = bytes,
                mimeType = "audio/mp4",
                durationSec = durationSec,
                key = key,
                senderName = activeDisplayName,
                replyToId = replyToId,
                replyPreviewPlaintext = replyPreview,
            )
            res.onFailure { _actionError.value = it.localizedMessage ?: "Failed to send private voice note." }
            _isActionBusy.value = false
        }
    }

    fun sendPrivateVideo(
        room: PrivateRoom,
        key: SecretKeySpec,
        bytes: ByteArray,
        mimeType: String,
        durationSec: Int,
        replyToId: String = "",
        replyPreview: String = "",
    ) {
        clearRoomTypingStatus()
        viewModelScope.launch {
            _isActionBusy.value = true
            val res = repository.sendEncryptedMediaChunks(
                room = room,
                type = MessageType.VIDEO,
                rawBytes = bytes,
                mimeType = mimeType,
                durationSec = durationSec,
                key = key,
                senderName = activeDisplayName,
                replyToId = replyToId,
                replyPreviewPlaintext = replyPreview,
            )
            res.onFailure { _actionError.value = it.localizedMessage ?: "Failed to send private video clip." }
            _isActionBusy.value = false
        }
    }

    fun loadRoomMedia(
        room: PrivateRoom,
        key: SecretKeySpec,
        msg: DecryptedMessage,
        onLoaded: ((ByteArray) -> Unit)? = null,
    ) {
        val mediaId = msg.mediaId
        if (mediaId.isBlank() || msg.chunkCount <= 0) return
        val existing = _mediaBytesCache.value[mediaId]
        if (existing != null) {
            onLoaded?.invoke(existing)
            return
        }
        if (mediaId in _loadingMediaIds.value) return
        viewModelScope.launch {
            _loadingMediaIds.value = _loadingMediaIds.value + mediaId
            repository.loadEncryptedRoomMediaBytes(room, mediaId, msg.chunkCount, key)
                .onSuccess { bytes ->
                    _mediaBytesCache.value = _mediaBytesCache.value + (mediaId to bytes)
                    onLoaded?.invoke(bytes)
                }
                .onFailure { err ->
                    _actionError.value = err.localizedMessage ?: "Could not decrypt private media."
                }
            _loadingMediaIds.value = _loadingMediaIds.value - mediaId
        }
    }

    fun toggleReaction(room: PrivateRoom, msg: DecryptedMessage, emoji: String) {
        viewModelScope.launch {
            repository.toggleRoomMessageReaction(room.roomCode, msg.id, msg.reactions, emoji)
                .onFailure { _actionError.value = it.localizedMessage ?: "Could not update reaction." }
        }
    }

    fun deleteSelectedMessages(room: PrivateRoom, messages: List<DecryptedMessage>) {
        if (messages.isEmpty()) return
        viewModelScope.launch {
            _isActionBusy.value = true
            repository.deleteRoomMessages(room.roomCode, messages)
                .onFailure { _actionError.value = it.localizedMessage ?: "Could not delete selected messages." }
            _isActionBusy.value = false
        }
    }

    fun syncPreJoinMessagesIfNeeded(room: PrivateRoom) {
        val raw = messagesStream.value
        if (room.memberUids.size == 2 && raw.any { it.memberUids != room.memberUids }) {
            viewModelScope.launch {
                repository.backfillPreJoinMessages(room, raw)
            }
        }
    }

    // --- WATCH TOGETHER (YOUTUBE EMBED INSIDE ROOM) ---
    fun startWatchTogether(room: PrivateRoom, urlOrId: String, title: String = "") {
        val vid = WatchUrlParser.extractYouTubeId(urlOrId)
        if (vid.isNullOrBlank()) {
            _actionError.value = "Please paste a valid YouTube link (youtube.com/watch?v=... or youtu.be/...)."
            return
        }
        val nextWatch = WatchState(
            videoUrl = urlOrId.trim().take(300),
            videoId = vid,
            title = title.trim().ifBlank { "YouTube Together" }.take(80),
            playing = true,
            positionSec = 0L,
            updatedByUid = currentUserId,
            updatedByName = activeDisplayName,
        )
        viewModelScope.launch {
            repository.updateWatchState(room, nextWatch, pauseMusic = true)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun toggleWatchPlayPause(room: PrivateRoom, playing: Boolean, posSec: Long) {
        if (room.watch.videoId.isBlank()) return
        val nextWatch = room.watch.copy(
            playing = playing,
            positionSec = posSec.coerceAtLeast(0L),
            updatedByUid = currentUserId,
            updatedByName = activeDisplayName,
        )
        viewModelScope.launch {
            repository.updateWatchState(room, nextWatch, pauseMusic = playing)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun seekWatchTo(room: PrivateRoom, posSec: Long) {
        if (room.watch.videoId.isBlank()) return
        val nextWatch = room.watch.copy(
            positionSec = posSec.coerceAtLeast(0L),
            updatedByUid = currentUserId,
            updatedByName = activeDisplayName,
        )
        viewModelScope.launch {
            repository.updateWatchState(room, nextWatch)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun stopWatchTogether(room: PrivateRoom) {
        viewModelScope.launch {
            repository.updateWatchState(room, WatchState())
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    // --- SHARED MUSIC CONTROLS (BUILTIN + ADMIN MP3 CATALOG) ---
    fun toggleMusicPlayPause(room: PrivateRoom) {
        val next = room.music.copy(
            playing = !room.music.playing,
            updatedByUid = currentUserId,
            updatedByName = activeDisplayName,
        )
        viewModelScope.launch {
            repository.updateMusicState(room, next)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun stopMusic(room: PrivateRoom) {
        val next = room.music.copy(
            playing = false,
            positionSec = 0L,
            updatedByUid = currentUserId,
            updatedByName = activeDisplayName,
        )
        viewModelScope.launch {
            repository.updateMusicState(room, next)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun selectMusicTrack(room: PrivateRoom, track: CuratedTrack, autoPlay: Boolean = true) {
        val next = room.music.copy(
            trackId = track.id,
            trackTitle = track.title.take(80),
            artist = track.artist.take(80),
            playing = autoPlay,
            positionSec = 0L,
            updatedByUid = currentUserId,
            updatedByName = activeDisplayName,
        )
        viewModelScope.launch {
            repository.updateMusicState(room, next)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun selectCatalogTrack(room: PrivateRoom, track: CatalogTrack) {
        selectMusicTrack(
            room = room,
            track = CuratedTrack(
                id = track.trackId,
                title = track.title,
                artist = track.artist,
                mood = track.mood,
                bpmLabel = "Admin MP3",
                baseFreqHz = 220.0,
                chordHz = listOf(220.0),
                mp3Url = track.mp3Url,
            ),
            autoPlay = true,
        )
    }

    fun nextMusicTrack(room: PrivateRoom) {
        val catalogItems = catalogTracksStream.value.map {
            CuratedTrack(
                id = it.trackId,
                title = it.title,
                artist = it.artist,
                mood = it.mood,
                bpmLabel = "Admin MP3",
                baseFreqHz = 220.0,
                chordHz = listOf(220.0),
                mp3Url = it.mp3Url,
            )
        }
        val combined = if (catalogItems.any { it.id == room.music.trackId } && catalogItems.size > 1) {
            catalogItems
        } else {
            catalogItems + BuiltInTracks.all
        }
        val idx = combined.indexOfFirst { it.id == room.music.trackId }
        val nextTrack = combined[(idx + 1) % combined.size]
        selectMusicTrack(room, nextTrack, autoPlay = true)
    }

    // --- IN-ROOM VOICE & VIDEO CALL CONTROLS ---
    fun startCall(room: PrivateRoom, callType: String) {
        val partnerUid = room.partnerUidFor(currentUserId)
        if (partnerUid.isNullOrBlank()) {
            _actionError.value = "Partner hasn't joined Private Room yet."
            return
        }
        val partnerPresence = partnerPresenceStream.value
        val ageMs = if (partnerPresence != null) System.currentTimeMillis() - partnerPresence.lastSeenMs else Long.MAX_VALUE
        val partnerReachable = partnerPresence != null && (partnerPresence.online || ageMs in 0L..120_000L)
        if (!partnerReachable) {
            val partnerName = partnerPresence?.displayName?.takeIf { it.isNotBlank() }
                ?: room.partnerNameFor(currentUserId)
                ?: "Partner"
            _actionError.value = "$partnerName is offline right now."
            return
        }
        val isVideo = callType == "VIDEO"
        val nextCall = CallState(
            callStatus = "RINGING",
            callType = callType,
            callerUid = currentUserId,
            callerName = activeDisplayName,
            callerMuted = false,
            calleeMuted = false,
            cameraOn = isVideo,
            videoPausedForGame = false,
            wasVideoBeforeGame = false,
            startedEpochMillis = System.currentTimeMillis(),
        )
        viewModelScope.launch {
            runCatching { repository.clearRoomCallSignals(room.roomCode) }
            repository.updateCallState(room, nextCall)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun acceptCall(room: PrivateRoom) {
        val isVideo = room.call.callType == "VIDEO"
        val shouldPauseForActiveGame = isVideo && room.game.gameStatus == "ACTIVE"
        val sessionEpoch = room.call.startedEpochMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
        val nextCall = room.call.copy(
            callStatus = "ACTIVE",
            cameraOn = isVideo && !shouldPauseForActiveGame,
            videoPausedForGame = shouldPauseForActiveGame,
            wasVideoBeforeGame = isVideo && shouldPauseForActiveGame,
            startedEpochMillis = sessionEpoch,
        )
        viewModelScope.launch {
            repository.updateCallState(room, nextCall)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun endCall(room: PrivateRoom) {
        webRtcEngine.endSession()
        val nextCall = CallState()
        viewModelScope.launch {
            repository.updateCallState(room, nextCall)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun toggleCallMute(room: PrivateRoom) {
        val isCaller = room.call.callerUid == currentUserId
        val nextCall = if (isCaller) {
            room.call.copy(callerMuted = !room.call.callerMuted)
        } else {
            room.call.copy(calleeMuted = !room.call.calleeMuted)
        }
        viewModelScope.launch {
            repository.updateCallState(room, nextCall)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun toggleCallCamera(room: PrivateRoom) {
        if (room.call.callStatus == "IDLE") return
        val nextOn = !room.call.cameraOn
        val nextCall = room.call.copy(
            callType = if (nextOn) "VIDEO" else room.call.callType,
            cameraOn = nextOn,
            videoPausedForGame = false,
            wasVideoBeforeGame = false,
        )
        viewModelScope.launch {
            repository.updateCallState(room, nextCall)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    // --- IN-ROOM GAMES (BUILT-IN + HTML5 + ADMIN CUSTOM GAMES) ---
    fun proposeGame(room: PrivateRoom, gameType: String) {
        val initialBoard = when (gameType) {
            "TIC_TAC_TOE" -> "........."
            "CONNECT_FOUR" -> ".".repeat(42)
            "RPS_DUEL" -> "1|0|0|-|-"
            "LUDO", "BAGH_CHAL", "CHESS", "CARROM", "POOL" -> "{}"
            else -> ""
        }
        val nextGame = room.game.copy(
            gameType = gameType,
            gameStatus = "CHALLENGE",
            proposedByUid = currentUserId,
            proposedByName = activeDisplayName,
            turnUid = currentUserId,
            board = initialBoard,
            winnerUid = "",
        )
        viewModelScope.launch {
            repository.updateGameAndOptionalCall(room, nextGame)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun proposeCustomGame(room: PrivateRoom, customGame: CatalogGame) {
        val board = buildInitialCustomBoard(customGame, 0)
        val nextGame = room.game.copy(
            gameType = customGame.templateType,
            gameStatus = "CHALLENGE",
            proposedByUid = currentUserId,
            proposedByName = activeDisplayName,
            turnUid = currentUserId,
            board = board,
            winnerUid = "",
        )
        viewModelScope.launch {
            repository.updateGameAndOptionalCall(room, nextGame)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun acceptOrStartGame(room: PrivateRoom) {
        val g = room.game
        val initialBoard = when (g.gameType) {
            "TIC_TAC_TOE" -> "........."
            "CONNECT_FOUR" -> ".".repeat(42)
            "RPS_DUEL" -> "1|0|0|-|-"
            "LUDO", "BAGH_CHAL", "CHESS", "CARROM", "POOL" -> "{}"
            "HTML_WEB_GAME" -> {
                val gameId = g.board.substringBefore("|")
                "$gameId|{}"
            }
            "COUPLE_QUIZ", "TRUTH_OR_DARE", "WORD_SCRAMBLE" -> {
                val gameId = g.board.substringBefore("|")
                val cg = catalogGamesStream.value.firstOrNull { it.gameId == gameId }
                if (cg != null) buildInitialCustomBoard(cg, 0) else "$gameId|0|READY"
            }
            else -> ""
        }
        val nextGame = g.copy(
            gameStatus = "ACTIVE",
            turnUid = g.proposedByUid.ifBlank { currentUserId },
            board = initialBoard,
            winnerUid = "",
        )
        val activeVideo = room.call.callStatus == "ACTIVE" &&
            (room.call.callType == "VIDEO" || room.call.cameraOn)
        val updatedCall = if (activeVideo) {
            _statusBanner.value = "Video paused for game — voice continues. Video will resume when the game ends."
            room.call.copy(
                cameraOn = false,
                videoPausedForGame = true,
                wasVideoBeforeGame = true,
            )
        } else null

        viewModelScope.launch {
            repository.updateGameAndOptionalCall(room, nextGame, updatedCall)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun closeOrDeclineGame(room: PrivateRoom) {
        val nextGame = room.game.copy(
            gameType = "NONE",
            gameStatus = "IDLE",
            proposedByUid = "",
            proposedByName = "",
            turnUid = "",
            board = "",
            winnerUid = "",
        )
        val resumeCall = maybeResumeVideoAfterGame(room.call)
        viewModelScope.launch {
            repository.updateGameAndOptionalCall(room, nextGame, resumeCall)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun advanceTruthOrDare(room: PrivateRoom, catalogGames: List<CatalogGame>, completed: Boolean) {
        val g = room.game
        if (g.gameStatus != "ACTIVE" || g.gameType != "TRUTH_OR_DARE") return
        val partnerUid = room.partnerUidFor(currentUserId)
        if (partnerUid != null && g.turnUid != currentUserId) return

        val parts = g.board.split("|")
        val gameId = parts.getOrNull(0).orEmpty()
        val idx = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val cg = catalogGames.firstOrNull { it.gameId == gameId } ?: return

        val p1Bonus = if (completed && currentUserId == room.memberOneUid) 1L else 0L
        val p2Bonus = if (completed && currentUserId != room.memberOneUid) 1L else 0L
        val nextIdx = idx + 1
        val isFinished = nextIdx >= cg.prompts.size
        val nextP1 = g.playerOneScore + p1Bonus
        val nextP2 = g.playerTwoScore + p2Bonus
        val winner = if (isFinished) {
            when {
                nextP1 > nextP2 -> room.memberOneUid
                nextP2 > nextP1 -> (room.memberTwoUid ?: currentUserId)
                else -> "DRAW"
            }
        } else ""

        val nextGame = g.copy(
            board = if (isFinished) "$gameId|$idx|DONE" else "$gameId|$nextIdx|READY",
            gameStatus = if (isFinished) "FINISHED" else "ACTIVE",
            turnUid = if (isFinished) "" else (partnerUid ?: currentUserId),
            winnerUid = winner,
            playerOneScore = nextP1,
            playerTwoScore = nextP2,
        )
        val resumeCall = if (isFinished) maybeResumeVideoAfterGame(room.call) else null
        viewModelScope.launch {
            repository.updateGameAndOptionalCall(room, nextGame, resumeCall)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun submitQuizOption(room: PrivateRoom, catalogGames: List<CatalogGame>, optionIdx: Int) {
        val g = room.game
        if (g.gameStatus != "ACTIVE" || g.gameType != "COUPLE_QUIZ") return
        val partnerUid = room.partnerUidFor(currentUserId)
        if (partnerUid != null && g.turnUid != currentUserId) return

        val parts = g.board.split("|")
        val gameId = parts.getOrNull(0).orEmpty()
        val idx = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val cg = catalogGames.firstOrNull { it.gameId == gameId } ?: return
        val rawItem = cg.prompts.getOrNull(idx) ?: return
        val fields = rawItem.split("||")
        val correctIdx = fields.getOrNull(4)?.toIntOrNull() ?: 0
        val isCorrect = optionIdx == correctIdx

        val p1Bonus = if (isCorrect && currentUserId == room.memberOneUid) 1L else 0L
        val p2Bonus = if (isCorrect && currentUserId != room.memberOneUid) 1L else 0L
        val nextP1 = g.playerOneScore + p1Bonus
        val nextP2 = g.playerTwoScore + p2Bonus
        val nextIdx = idx + 1
        val isFinished = nextIdx >= cg.prompts.size
        val winner = if (isFinished) {
            when {
                nextP1 > nextP2 -> room.memberOneUid
                nextP2 > nextP1 -> (room.memberTwoUid ?: currentUserId)
                else -> "DRAW"
            }
        } else ""

        val nextGame = g.copy(
            board = if (isFinished) "$gameId|$idx|DONE" else "$gameId|$nextIdx|${if (isCorrect) "CORRECT" else "MISSED"}",
            gameStatus = if (isFinished) "FINISHED" else "ACTIVE",
            turnUid = if (isFinished) "" else (partnerUid ?: currentUserId),
            winnerUid = winner,
            playerOneScore = nextP1,
            playerTwoScore = nextP2,
        )
        val resumeCall = if (isFinished) maybeResumeVideoAfterGame(room.call) else null
        viewModelScope.launch {
            repository.updateGameAndOptionalCall(room, nextGame, resumeCall)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun submitWordScrambleGuess(room: PrivateRoom, catalogGames: List<CatalogGame>, rawGuess: String) {
        val g = room.game
        if (g.gameStatus != "ACTIVE" || g.gameType != "WORD_SCRAMBLE") return
        val partnerUid = room.partnerUidFor(currentUserId)
        if (partnerUid != null && g.turnUid != currentUserId) return

        val parts = g.board.split("|")
        val gameId = parts.getOrNull(0).orEmpty()
        val idx = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val cg = catalogGames.firstOrNull { it.gameId == gameId } ?: return
        val rawItem = cg.prompts.getOrNull(idx) ?: return
        val answer = rawItem.substringBefore("||").trim()
        val solved = rawGuess.trim().equals(answer, ignoreCase = true)
        if (!solved) {
            _actionError.value = "Not quite — try again!"
            return
        }

        val p1Bonus = if (currentUserId == room.memberOneUid) 1L else 0L
        val p2Bonus = if (currentUserId != room.memberOneUid) 1L else 0L
        val nextP1 = g.playerOneScore + p1Bonus
        val nextP2 = g.playerTwoScore + p2Bonus
        val nextIdx = idx + 1
        val isFinished = nextIdx >= cg.prompts.size
        val winner = if (isFinished) {
            when {
                nextP1 > nextP2 -> room.memberOneUid
                nextP2 > nextP1 -> (room.memberTwoUid ?: currentUserId)
                else -> "DRAW"
            }
        } else ""

        val nextBoard = if (isFinished) "$gameId|$idx|SOLVED" else buildInitialCustomBoard(cg, nextIdx)
        val nextGame = g.copy(
            board = nextBoard,
            gameStatus = if (isFinished) "FINISHED" else "ACTIVE",
            turnUid = if (isFinished) "" else (partnerUid ?: currentUserId),
            winnerUid = winner,
            playerOneScore = nextP1,
            playerTwoScore = nextP2,
        )
        val resumeCall = if (isFinished) maybeResumeVideoAfterGame(room.call) else null
        viewModelScope.launch {
            repository.updateGameAndOptionalCall(room, nextGame, resumeCall)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    private fun buildInitialCustomBoard(game: CatalogGame, idx: Int): String {
        return when (game.templateType) {
            "HTML_WEB_GAME" -> "${game.gameId}|{}"
            "WORD_SCRAMBLE" -> {
                val word = game.prompts.getOrNull(idx)?.substringBefore("||")?.trim().orEmpty()
                val chars = word.toCharArray().toList().shuffled()
                val scrambled = chars.joinToString("")
                "${game.gameId}|$idx|$scrambled"
            }
            else -> "${game.gameId}|$idx|READY"
        }
    }

    fun updateHtmlGameState(room: PrivateRoom, stateJson: String, nextTurnToken: String? = null) {
        val g = room.game
        if (g.gameStatus != "ACTIVE") return
        if (g.gameType !in HTML_GAME_TYPES) return

        val partnerUid = room.partnerUidFor(currentUserId)
        val resolvedNextTurn = when (nextTurnToken?.trim()) {
            null, "" -> g.turnUid.ifBlank { currentUserId }
            "PARTNER" -> partnerUid ?: currentUserId
            "ME" -> currentUserId
            else -> if (nextTurnToken in room.memberUids) nextTurnToken else g.turnUid.ifBlank { currentUserId }
        }

        val cleanJson = stateJson.ifBlank { "{}" }
        val encodedBoard = if (g.gameType == "HTML_WEB_GAME") {
            val gameId = g.board.substringBefore("|")
            "$gameId|$cleanJson"
        } else {
            cleanJson
        }
        if (encodedBoard.length > 16_384) {
            _actionError.value = "Game state exceeded 16 KB sync limit."
            return
        }

        val nextGame = g.copy(
            board = encodedBoard,
            turnUid = resolvedNextTurn,
        )
        viewModelScope.launch {
            repository.updateGameAndOptionalCall(room, nextGame)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun reportHtmlGameResult(room: PrivateRoom, result: String) {
        val g = room.game
        if (g.gameStatus != "ACTIVE") return
        if (g.gameType !in HTML_GAME_TYPES) return

        val partnerUid = room.partnerUidFor(currentUserId)
        val winnerUid = when {
            result.trim() == "DRAW" -> "DRAW"
            result.trim() == "P1" -> room.memberOneUid
            result.trim() == "P2" -> room.memberTwoUid ?: "BOT_AI"
            result.trim() == "ME" -> currentUserId
            result.trim() == "PARTNER" -> partnerUid ?: "BOT_AI"
            result.trim().startsWith("BOT") -> result.trim().take(64)
            result.trim() in room.memberUids -> result.trim()
            else -> currentUserId
        }

        val p1Score = if (winnerUid == room.memberOneUid) g.playerOneScore + 1L else g.playerOneScore
        val p2Score = if (winnerUid != "DRAW" && winnerUid == room.memberTwoUid) g.playerTwoScore + 1L else g.playerTwoScore

        val nextGame = g.copy(
            gameStatus = "FINISHED",
            turnUid = "",
            winnerUid = winnerUid,
            playerOneScore = p1Score,
            playerTwoScore = p2Score,
        )
        val resumeCall = maybeResumeVideoAfterGame(room.call)
        viewModelScope.launch {
            repository.updateGameAndOptionalCall(room, nextGame, resumeCall)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun showGameNotice(message: String) {
        _statusBanner.value = message
    }

    fun makeTicTacToeMove(room: PrivateRoom, index: Int) {
        val g = room.game
        if (g.gameStatus != "ACTIVE" || g.gameType != "TIC_TAC_TOE") return
        val partnerUid = room.partnerUidFor(currentUserId)
        val soloLocal = partnerUid == null
        if (!soloLocal && g.turnUid != currentUserId) return

        val chars = g.board.padEnd(9, '.').toCharArray()
        if (index !in 0..8 || chars[index] != '.') return

        val symbol = if (currentUserId == room.memberOneUid) 'X' else 'O'
        chars[index] = symbol
        val newBoard = String(chars)

        val winnerChar = checkTicTacToeWinner(chars)
        val isDraw = winnerChar == null && !chars.contains('.')
        val isFinished = winnerChar != null || isDraw

        val winnerUid = when {
            winnerChar == 'X' -> room.memberOneUid
            winnerChar == 'O' -> (room.memberTwoUid ?: currentUserId)
            isDraw -> "DRAW"
            else -> ""
        }
        val nextTurn = if (isFinished) "" else (partnerUid ?: currentUserId)

        val p1Score = if (winnerChar == 'X') g.playerOneScore + 1L else g.playerOneScore
        val p2Score = if (winnerChar == 'O') g.playerTwoScore + 1L else g.playerTwoScore

        val nextGame = g.copy(
            board = newBoard,
            gameStatus = if (isFinished) "FINISHED" else "ACTIVE",
            turnUid = nextTurn,
            winnerUid = winnerUid,
            playerOneScore = p1Score,
            playerTwoScore = p2Score,
        )
        val resumeCall = if (isFinished) maybeResumeVideoAfterGame(room.call) else null
        viewModelScope.launch {
            repository.updateGameAndOptionalCall(room, nextGame, resumeCall)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun makeConnectFourMove(room: PrivateRoom, col: Int) {
        val g = room.game
        if (g.gameStatus != "ACTIVE" || g.gameType != "CONNECT_FOUR") return
        val partnerUid = room.partnerUidFor(currentUserId)
        if (partnerUid != null && g.turnUid != currentUserId) return
        if (col !in 0..6) return

        val chars = g.board.padEnd(42, '.').toCharArray()
        var targetRow = -1
        for (r in 5 downTo 0) {
            if (chars[r * 7 + col] == '.') {
                targetRow = r
                break
            }
        }
        if (targetRow == -1) return

        val symbol = if (currentUserId == room.memberOneUid) 'R' else 'Y'
        chars[targetRow * 7 + col] = symbol
        val newBoard = String(chars)

        val won = checkConnectFourWin(chars, symbol)
        val isDraw = !won && !chars.contains('.')
        val isFinished = won || isDraw
        val winnerUid = when {
            won && symbol == 'R' -> room.memberOneUid
            won && symbol == 'Y' -> (room.memberTwoUid ?: currentUserId)
            isDraw -> "DRAW"
            else -> ""
        }

        val nextGame = g.copy(
            board = newBoard,
            gameStatus = if (isFinished) "FINISHED" else "ACTIVE",
            turnUid = if (isFinished) "" else (partnerUid ?: currentUserId),
            winnerUid = winnerUid,
            playerOneScore = if (won && symbol == 'R') g.playerOneScore + 1 else g.playerOneScore,
            playerTwoScore = if (won && symbol == 'Y') g.playerTwoScore + 1 else g.playerTwoScore,
        )
        val resumeCall = if (isFinished) maybeResumeVideoAfterGame(room.call) else null
        viewModelScope.launch {
            repository.updateGameAndOptionalCall(room, nextGame, resumeCall)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun submitRpsChoice(room: PrivateRoom, choice: String) {
        val g = room.game
        if (g.gameStatus != "ACTIVE" || g.gameType != "RPS_DUEL") return
        if (choice !in listOf("R", "P", "S")) return

        val parts = g.board.split("|").toMutableList()
        while (parts.size < 5) parts.add("-")
        var round = parts[0].toIntOrNull() ?: 1
        var s1 = parts[1].toIntOrNull() ?: 0
        var s2 = parts[2].toIntOrNull() ?: 0
        var c1 = parts[3]
        var c2 = parts[4]

        val isPlayerOne = currentUserId == room.memberOneUid
        if (isPlayerOne) c1 = choice else c2 = choice

        if (room.memberTwoUid == null) {
            c2 = listOf("R", "P", "S").random()
        }

        var isFinished = false
        var winnerUid = ""
        if (c1 != "-" && c2 != "-") {
            when {
                c1 == c2 -> Unit
                (c1 == "R" && c2 == "S") || (c1 == "P" && c2 == "R") || (c1 == "S" && c2 == "P") -> s1++
                else -> s2++
            }
            if (s1 >= 3 || s2 >= 3 || round >= 5) {
                isFinished = true
                winnerUid = when {
                    s1 > s2 -> room.memberOneUid
                    s2 > s1 -> room.memberTwoUid ?: currentUserId
                    else -> "DRAW"
                }
            } else {
                round++
                c1 = "-"
                c2 = "-"
            }
        }

        val nextGame = g.copy(
            board = "$round|$s1|$s2|$c1|$c2",
            gameStatus = if (isFinished) "FINISHED" else "ACTIVE",
            winnerUid = winnerUid,
            playerOneScore = if (winnerUid == room.memberOneUid) g.playerOneScore + 1 else g.playerOneScore,
            playerTwoScore = if (winnerUid == room.memberTwoUid && winnerUid.isNotBlank()) g.playerTwoScore + 1 else g.playerTwoScore,
        )
        val resumeCall = if (isFinished) maybeResumeVideoAfterGame(room.call) else null
        viewModelScope.launch {
            repository.updateGameAndOptionalCall(room, nextGame, resumeCall)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    private fun maybeResumeVideoAfterGame(call: CallState): CallState? {
        if (call.callStatus == "ACTIVE" && (call.videoPausedForGame || call.wasVideoBeforeGame)) {
            _statusBanner.value = "Game ended — resuming video call."
            return call.copy(
                cameraOn = true,
                videoPausedForGame = false,
                wasVideoBeforeGame = false,
            )
        }
        return null
    }

    // --- SHARED THEME, SETTINGS & INSTANT ROOM RESET / EXIT ---
    fun updateTheme(room: PrivateRoom, themeId: String) {
        viewModelScope.launch {
            repository.updateRoomSettings(room, room.roomName, themeId, room.notificationPreviewsEnabled)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun updateNotificationPreviews(room: PrivateRoom, enabled: Boolean) {
        viewModelScope.launch {
            repository.updateRoomSettings(room, room.roomName, room.themeId, enabled)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun renameRoom(room: PrivateRoom, newName: String) {
        viewModelScope.launch {
            repository.updateRoomSettings(room, newName, room.themeId, room.notificationPreviewsEnabled)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun updateCustomWallpaper(room: PrivateRoom, url: String) {
        viewModelScope.launch {
            _isActionBusy.value = true
            repository.updateCustomWallpaper(room, url)
                .onSuccess {
                    _statusBanner.value = if (url.isBlank()) {
                        "Private room custom wallpaper cleared."
                    } else {
                        "Private room custom wallpaper updated."
                    }
                }
                .onFailure { _actionError.value = it.localizedMessage }
            _isActionBusy.value = false
        }
    }

    fun triggerInstantRoomReset(room: PrivateRoom, onResetCompleteSignOut: () -> Unit) {
        viewModelScope.launch {
            _isActionBusy.value = true
            _actionError.value = null
            musicEngine.syncPlayback("midnight_lofi", false)
            webRtcEngine.endSession()
            val res = repository.instantRoomReset(room, activeDisplayName)
            if (res.isSuccess) {
                privacyStore.clearRoomSecrets(room.roomCode)
                _unlockedPasscodes.value = _unlockedPasscodes.value - room.roomCode
                _mediaBytesCache.value = emptyMap()
                _loadingMediaIds.value = emptySet()
                _isActionBusy.value = false
                onResetCompleteSignOut()
            } else {
                _actionError.value = res.exceptionOrNull()?.localizedMessage ?: "Reset failed."
                _isActionBusy.value = false
            }
        }
    }

    fun exitAndClearPrivateRoom(room: PrivateRoom, onExitedToNormalChat: () -> Unit) {
        viewModelScope.launch {
            _isActionBusy.value = true
            _actionError.value = null
            _exitingSelfRoomId = room.roomCode
            musicEngine.syncPlayback("midnight_lofi", false)
            webRtcEngine.endSession()
            val res = repository.exitAndClearPrivateRoom(room)
            if (res.isSuccess) {
                privacyStore.clearRoomSecrets(room.roomCode)
                _unlockedPasscodes.value = _unlockedPasscodes.value - room.roomCode
                _lastSeenEpochs.value = _lastSeenEpochs.value - room.roomCode
                _serverVerifiedEpochs.value = _serverVerifiedEpochs.value - room.roomCode
                _mediaBytesCache.value = emptyMap()
                _loadingMediaIds.value = emptySet()
                _loadedRoomIdInSession = null
                _activeRoomId.value = null
                _exitingSelfRoomId = null
                _isActionBusy.value = false
                onExitedToNormalChat()
            } else {
                _exitingSelfRoomId = null
                _actionError.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to exit private room."
                _isActionBusy.value = false
            }
        }
    }

    private fun checkTicTacToeWinner(b: CharArray): Char? {
        val lines = arrayOf(
            intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8),
            intArrayOf(0, 3, 6), intArrayOf(1, 4, 7), intArrayOf(2, 5, 8),
            intArrayOf(0, 4, 8), intArrayOf(2, 4, 6),
        )
        for (l in lines) {
            val c = b[l[0]]
            if (c != '.' && c == b[l[1]] && c == b[l[2]]) return c
        }
        return null
    }

    private fun checkConnectFourWin(b: CharArray, sym: Char): Boolean {
        val rows = 6
        val cols = 7
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if (b[r * cols + c] != sym) continue
                if (c + 3 < cols && (0..3).all { b[r * cols + c + it] == sym }) return true
                if (r + 3 < rows && (0..3).all { b[(r + it) * cols + c] == sym }) return true
                if (r + 3 < rows && c + 3 < cols && (0..3).all { b[(r + it) * cols + c + it] == sym }) return true
                if (r + 3 < rows && c - 3 >= 0 && (0..3).all { b[(r + it) * cols + c - it] == sym }) return true
            }
        }
        return false
    }

    override fun onCleared() {
        super.onCleared()
        musicEngine.release()
        webRtcEngine.release()
    }

    private companion object {
        const val TAG = "RoomViewModel"
        const val STOP_TIMEOUT_MILLIS = 5000L
        val HTML_GAME_TYPES = setOf("LUDO", "BAGH_CHAL", "CHESS", "CARROM", "POOL", "HTML_WEB_GAME")
    }
}
