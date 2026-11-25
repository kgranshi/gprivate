package com.example.ui.friends

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AdminRepository
import com.example.data.CallState
import com.example.data.FriendCallSignal
import com.example.data.FriendMessage
import com.example.data.FriendRepository
import com.example.data.Friendship
import com.example.data.LocalPrivacyStore
import com.example.data.SignalType
import com.example.data.UiState
import com.example.data.UserPresence
import com.example.data.UserProfile
import com.example.media.CallQualityMode
import com.example.media.IncomingCallSignal
import com.example.media.WebRtcCallEngine
import com.example.media.WebRtcTelemetryState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.webrtc.EglBase
import org.webrtc.VideoTrack

data class FriendHubUiData(
    val myFriendCode: String,
    val myOnline: Boolean,
    val isAdmin: Boolean,
    val myProfile: UserProfile?,
    val friendships: List<Friendship>,
    val presenceByUid: Map<String, UserPresence>,
    val selectedFriendship: Friendship?,
    val chatMessages: List<FriendMessage>,
)

@OptIn(ExperimentalCoroutinesApi::class)
class FriendViewModel(
    private val repository: FriendRepository,
    private val adminRepository: AdminRepository,
    private val privacyStore: LocalPrivacyStore,
    private val webRtcEngine: WebRtcCallEngine,
    private val currentUserId: String,
    private val currentUserName: String,
    private val currentUserEmail: String?,
) : ViewModel() {

    private val _myFriendCode = MutableStateFlow(FriendRepository.friendCodeForUid(currentUserId))
    private val _foregroundOnline = MutableStateFlow(true)
    private val _selectedPairId = MutableStateFlow<String?>(null)
    private val _lastKnownFriendUids = MutableStateFlow<List<String>>(emptyList())
    private val _pendingInviteRoomId = MutableStateFlow<String?>(null)
    private var _autoEnteredOnBootRoomId: String? = null

    private val _autoEnterRoomId = MutableStateFlow<String?>(null)
    val autoEnterRoomId: StateFlow<String?> = _autoEnterRoomId.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _localSpeakerOn = MutableStateFlow(false)
    val localSpeakerOn: StateFlow<Boolean> = _localSpeakerOn.asStateFlow()

    val localVideoTrack: StateFlow<VideoTrack?> = webRtcEngine.localVideoTrack
    val remoteVideoTrack: StateFlow<VideoTrack?> = webRtcEngine.remoteVideoTrack
    val callTelemetry: StateFlow<WebRtcTelemetryState> = webRtcEngine.telemetry
    val eglContext: EglBase.Context get() = webRtcEngine.eglContext

    val screenShieldEnabled: StateFlow<Boolean> = privacyStore.screenShieldEnabled.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = true,
    )

    val appLockEnabled: StateFlow<Boolean> = privacyStore.appLockEnabled.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = false,
    )

    init {
        viewModelScope.launch {
            repository.registerDirectory(currentUserName, currentUserEmail)
                .onSuccess { code -> _myFriendCode.value = code }
                .onFailure { err ->
                    Log.w(TAG, "Directory registration warning", err)
                }
            repository.updatePresence(currentUserName, _foregroundOnline.value, _lastKnownFriendUids.value)
        }

        // Foreground online heartbeat every 35s
        viewModelScope.launch {
            while (isActive) {
                delay(35_000L)
                if (_foregroundOnline.value) {
                    repository.updatePresence(currentUserName, true, _lastKnownFriendUids.value)
                }
            }
        }
    }

    private val friendshipsStream: StateFlow<UiState<List<Friendship>>> =
        repository.observeFriendships(currentUserId)
            .map<List<Friendship>, UiState<List<Friendship>>> { list ->
                val acceptedUids = list
                    .filter { it.status == "ACCEPTED" }
                    .map { it.partnerUidFor(currentUserId) }
                    .distinct()
                if (acceptedUids != _lastKnownFriendUids.value) {
                    _lastKnownFriendUids.value = acceptedUids
                    viewModelScope.launch {
                        repository.updatePresence(currentUserName, _foregroundOnline.value, acceptedUids)
                    }
                }

                // Auto-connect if an invite we sent became ACTIVE OR we already have an ACTIVE private room on reopen
                val activePrivate = list.firstOrNull {
                    it.status == "ACCEPTED" &&
                        it.privateInviteStatus == "ACTIVE" &&
                        it.privateRoomId.isNotBlank()
                }
                if (activePrivate != null) {
                    val roomId = activePrivate.privateRoomId
                    val waitingRoomId = _pendingInviteRoomId.value
                    val hasLocalSecret = !privacyStore.getRoomPasscode(roomId).isNullOrBlank()
                    if (waitingRoomId == roomId) {
                        _pendingInviteRoomId.value = null
                        _autoEnterRoomId.value = roomId
                    } else if (hasLocalSecret && _autoEnteredOnBootRoomId != roomId) {
                        _autoEnteredOnBootRoomId = roomId
                        _autoEnterRoomId.value = roomId
                    }
                } else {
                    _autoEnteredOnBootRoomId = null
                    val waitingRoomId = _pendingInviteRoomId.value
                    if (waitingRoomId != null && list.none { it.privateRoomId == waitingRoomId }) {
                        _pendingInviteRoomId.value = null
                    }
                }

                UiState.Success(list)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(UiState.Error((firestoreError ?: error).localizedMessage ?: "Failed to load friends."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading,
            )

    private val presenceStream: StateFlow<Map<String, UserPresence>> =
        repository.observeFriendsPresence(currentUserId)
            .catch { emit(emptyMap()) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = emptyMap(),
            )

    private val messagesStream: StateFlow<List<FriendMessage>> =
        _selectedPairId
            .flatMapLatest { pairId ->
                if (pairId.isNullOrBlank()) flowOf(emptyList())
                else repository.observeFriendMessages(pairId, currentUserId)
                    .catch { emit(emptyList()) }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = emptyList(),
            )

    private val myProfileStream: StateFlow<UserProfile?> =
        repository.observeMyUserProfile(currentUserId)
            .catch { emit(null) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = null,
            )

    private val iceConfigStream = adminRepository.observeWebRtcIceConfig(currentUserId)
        .catch { emit(null) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = null,
        )

    private val activeCallSignalsStream: StateFlow<List<FriendCallSignal>> =
        combine(friendshipsStream, _selectedPairId) { fState, selectedId ->
            val list = (fState as? UiState.Success)?.data.orEmpty()
            list.firstOrNull { f ->
                f.status == "ACCEPTED" && f.call.callStatus != "IDLE" &&
                    (f.id == selectedId || f.call.callerUid == currentUserId || f.call.callStatus == "ACTIVE")
            }?.id ?: selectedId
        }.flatMapLatest { pairId ->
            if (pairId.isNullOrBlank()) flowOf(emptyList())
            else repository.observeFriendCallSignals(pairId, currentUserId)
                .catch { emit(emptyList()) }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList(),
        )

    init {
        viewModelScope.launch {
            combine(
                friendshipsStream,
                _selectedPairId,
                activeCallSignalsStream,
                iceConfigStream,
            ) { fState, selectedId, signals, iceConfig ->
                val list = (fState as? UiState.Success)?.data.orEmpty()
                val activeFriend = list.firstOrNull { f ->
                    f.status == "ACCEPTED" && f.call.callStatus != "IDLE" &&
                        (f.id == selectedId || f.call.callerUid == currentUserId || f.call.callStatus == "ACTIVE")
                }
                Triple(activeFriend, signals, iceConfig)
            }.collectLatest { (activeFriend, signals, iceConfig) ->
                val call = activeFriend?.call
                if (activeFriend == null || call == null || call.callStatus == "IDLE") {
                    webRtcEngine.endSession()
                } else {
                    val isCaller = call.callerUid == currentUserId
                    val shouldRunWebRtc = isCaller || call.callStatus == "ACTIVE"
                    if (shouldRunWebRtc) {
                        val sessionEpoch = call.startedEpochMillis.takeIf { it > 0L } ?: 1L
                        val sessionKey = "friend_${activeFriend.id}_$sessionEpoch"
                        val myMuted = if (isCaller) call.callerMuted else call.calleeMuted
                        webRtcEngine.startOrUpdateSession(
                            sessionKey = sessionKey,
                            sessionEpoch = sessionEpoch,
                            isCaller = isCaller,
                            micMuted = myMuted,
                            cameraOn = call.cameraOn,
                            iceConfig = iceConfig,
                            emitSignal = { sigType, payload ->
                                repository.sendFriendCallSignal(activeFriend, sigType, payload)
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

    val myProfile: StateFlow<UserProfile?> = myProfileStream
    val isAdmin: Boolean = AdminRepository.isPrimaryAdminEmail(currentUserEmail)

    val uiState: StateFlow<UiState<FriendHubUiData>> = combine(
        _myFriendCode,
        _foregroundOnline,
        friendshipsStream,
        presenceStream,
        _selectedPairId,
        messagesStream,
        myProfileStream,
    ) { values ->
        val code = values[0] as String
        val online = values[1] as Boolean
        @Suppress("UNCHECKED_CAST")
        val fState = values[2] as UiState<List<Friendship>>
        @Suppress("UNCHECKED_CAST")
        val presence = values[3] as Map<String, UserPresence>
        val selectedId = values[4] as String?
        @Suppress("UNCHECKED_CAST")
        val messages = values[5] as List<FriendMessage>
        val profile = values[6] as UserProfile?

        when (fState) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> UiState.Error(fState.message)
            is UiState.Success -> {
                val list = fState.data
                val selected = list.firstOrNull { it.id == selectedId }
                UiState.Success(
                    FriendHubUiData(
                        myFriendCode = code,
                        myOnline = online,
                        isAdmin = isAdmin,
                        myProfile = profile,
                        friendships = list,
                        presenceByUid = presence,
                        selectedFriendship = selected,
                        chatMessages = messages,
                    )
                )
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = UiState.Loading,
    )

    fun setForegroundOnline(online: Boolean) {
        _foregroundOnline.value = online
        viewModelScope.launch {
            repository.updatePresence(currentUserName, online, _lastKnownFriendUids.value)
        }
    }

    fun clearError() {
        _actionError.value = null
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun postStatusBanner(message: String) {
        _statusBanner.value = message
    }

    fun consumeAutoEnterRoomId() {
        _autoEnterRoomId.value = null
    }

    fun openFriendChat(pairId: String?) {
        _selectedPairId.value = pairId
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

    fun endActiveWebRtcSession() {
        webRtcEngine.endSession()
    }

    fun setScreenShieldEnabled(enabled: Boolean) {
        viewModelScope.launch {
            privacyStore.setScreenShieldEnabled(enabled)
        }
    }

    fun setAppLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            privacyStore.setAppLockEnabled(enabled)
        }
    }

    fun sendFriendRequest(query: String) {
        viewModelScope.launch {
            _isBusy.value = true
            _actionError.value = null
            repository.sendFriendRequest(query, currentUserName)
                .onSuccess { targetName ->
                    _statusBanner.value = "Friend request sent to $targetName."
                }
                .onFailure { err ->
                    _actionError.value = err.localizedMessage ?: "Could not send friend request."
                }
            _isBusy.value = false
        }
    }

    fun acceptFriendRequest(friendship: Friendship) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.acceptFriendRequest(friendship)
                .onSuccess {
                    _statusBanner.value = "You and ${friendship.partnerNameFor(currentUserId)} are now friends!"
                }
                .onFailure { err ->
                    _actionError.value = err.localizedMessage ?: "Could not accept request."
                }
            _isBusy.value = false
        }
    }

    fun declineOrRemoveFriend(friendship: Friendship) {
        viewModelScope.launch {
            _isBusy.value = true
            if (_selectedPairId.value == friendship.id) {
                _selectedPairId.value = null
            }
            repository.declineOrRemoveFriend(friendship.id)
                .onFailure { err ->
                    _actionError.value = err.localizedMessage ?: "Action failed."
                }
            _isBusy.value = false
        }
    }

    fun sendFriendMessage(friendship: Friendship, text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            repository.sendFriendMessage(friendship, text, currentUserName)
                .onFailure { err ->
                    _actionError.value = err.localizedMessage ?: "Failed to send message."
                }
        }
    }

    fun deleteOwnFriendMessage(pairId: String, messageId: String) {
        viewModelScope.launch {
            repository.deleteOwnFriendMessage(pairId, messageId)
                .onFailure { err ->
                    _actionError.value = err.localizedMessage ?: "Could not delete message."
                }
        }
    }

    // --- NORMAL FRIEND VOICE & VIDEO CALLS ---
    fun startFriendCall(friendship: Friendship, callType: String) {
        val isVideo = callType == "VIDEO"
        val nextCall = CallState(
            callStatus = "RINGING",
            callType = callType,
            callerUid = currentUserId,
            callerName = currentUserName,
            callerMuted = false,
            calleeMuted = false,
            cameraOn = isVideo,
            videoPausedForGame = false,
            wasVideoBeforeGame = false,
            startedEpochMillis = System.currentTimeMillis(),
        )
        viewModelScope.launch {
            runCatching { repository.clearFriendCallSignals(friendship.id) }
            repository.updateFriendCall(friendship, nextCall)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun acceptFriendCall(friendship: Friendship) {
        val isVideo = friendship.call.callType == "VIDEO"
        val sessionEpoch = friendship.call.startedEpochMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
        val nextCall = friendship.call.copy(
            callStatus = "ACTIVE",
            cameraOn = isVideo,
            startedEpochMillis = sessionEpoch,
        )
        viewModelScope.launch {
            repository.updateFriendCall(friendship, nextCall)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun endFriendCall(friendship: Friendship) {
        webRtcEngine.endSession()
        viewModelScope.launch {
            repository.updateFriendCall(friendship, CallState())
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun toggleFriendCallMute(friendship: Friendship) {
        val isCaller = friendship.call.callerUid == currentUserId
        val nextCall = if (isCaller) {
            friendship.call.copy(callerMuted = !friendship.call.callerMuted)
        } else {
            friendship.call.copy(calleeMuted = !friendship.call.calleeMuted)
        }
        viewModelScope.launch {
            repository.updateFriendCall(friendship, nextCall)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    fun toggleFriendCallCamera(friendship: Friendship) {
        if (friendship.call.callStatus == "IDLE") return
        val nextOn = !friendship.call.cameraOn
        val nextCall = friendship.call.copy(
            callType = if (nextOn) "VIDEO" else friendship.call.callType,
            cameraOn = nextOn,
        )
        viewModelScope.launch {
            repository.updateFriendCall(friendship, nextCall)
                .onFailure { _actionError.value = it.localizedMessage }
        }
    }

    // --- ZERO-CODE PRIVATE ROOM AUTO-INVITE & AUTO-CONNECT ---
    fun inviteToPrivateRoom(friendship: Friendship) {
        viewModelScope.launch {
            _isBusy.value = true
            _actionError.value = null
            repository.sendPrivateRoomInvite(friendship, currentUserName)
                .onSuccess { bootstrap ->
                    privacyStore.saveRoomPasscode(bootstrap.roomId, bootstrap.autoSecret)
                    _pendingInviteRoomId.value = bootstrap.roomId
                    _statusBanner.value =
                        "Private Room invite sent to ${friendship.partnerNameFor(currentUserId)}. Both devices will auto-connect as soon as they accept."
                }
                .onFailure { err ->
                    _actionError.value = err.localizedMessage ?: "Failed to send Private Room invite."
                }
            _isBusy.value = false
        }
    }

    fun acceptPrivateRoomInvite(friendship: Friendship) {
        viewModelScope.launch {
            _isBusy.value = true
            _actionError.value = null
            repository.acceptPrivateRoomInvite(friendship)
                .onSuccess { bootstrap ->
                    privacyStore.saveRoomPasscode(bootstrap.roomId, bootstrap.autoSecret)
                    _autoEnterRoomId.value = bootstrap.roomId
                }
                .onFailure { err ->
                    _actionError.value = err.localizedMessage ?: "Could not accept Private Room invite."
                }
            _isBusy.value = false
        }
    }

    fun declineOrCancelPrivateInvite(friendship: Friendship) {
        viewModelScope.launch {
            _isBusy.value = true
            if (_pendingInviteRoomId.value == friendship.privateRoomId) {
                _pendingInviteRoomId.value = null
            }
            repository.clearPrivateRoomInvite(friendship)
                .onFailure { err -> _actionError.value = err.localizedMessage }
            _isBusy.value = false
        }
    }

    fun enterActivePrivateRoom(friendship: Friendship) {
        val roomId = friendship.privateRoomId
        if (roomId.isBlank()) return
        viewModelScope.launch {
            val savedKey = privacyStore.getRoomPasscode(roomId)
            if (!savedKey.isNullOrBlank()) {
                _autoEnterRoomId.value = roomId
            } else {
                // Local device lost Vault secret (e.g. reinstall); start fresh auto-key invite
                _actionError.value =
                    "Local key for this Private Room was cleared. Tap Go Private again to create a fresh encrypted session."
                repository.clearPrivateRoomInvite(friendship)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        webRtcEngine.release()
    }

    private companion object {
        const val TAG = "FriendViewModel"
    }
}
