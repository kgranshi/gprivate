package com.example.ui.friends

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.crypto.RoomCrypto
import com.example.data.AdminRepository
import com.example.data.AppUpdateChecker
import com.example.data.AppUpdateConfig
import com.example.data.CallState
import com.example.data.CatalogTheme
import com.example.data.FriendCallSignal
import com.example.data.FriendMessage
import com.example.data.FriendRepository
import com.example.data.Friendship
import com.example.data.LocalPrivacyStore
import com.example.data.PresencePolicy
import com.example.data.ResolvedAppUpdate
import com.example.data.SignalType
import com.example.data.SupportAdminConfig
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
import kotlinx.coroutines.Job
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
import kotlinx.coroutines.flow.onEach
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
    private val _sessionOnline = MutableStateFlow(true)
    private val _isInForeground = MutableStateFlow(true)
    @Volatile
    private var lastActivityMs: Long = System.currentTimeMillis()
    @Volatile
    private var offlineMarkedDueToInactivity: Boolean = false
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

    private val _mediaBytesCache = MutableStateFlow<Map<String, ByteArray>>(emptyMap())
    val mediaBytesCache: StateFlow<Map<String, ByteArray>> = _mediaBytesCache.asStateFlow()

    private val _loadingMediaIds = MutableStateFlow<Set<String>>(emptySet())
    val loadingMediaIds: StateFlow<Set<String>> = _loadingMediaIds.asStateFlow()

    private val _isInPrivateRoom = MutableStateFlow(false)
    val isInPrivateRoom: StateFlow<Boolean> = _isInPrivateRoom.asStateFlow()

    private val _directoryReady = MutableStateFlow(false)
    private val _profileSnapshotReceived = MutableStateFlow(false)
    val profileResolved: StateFlow<Boolean> = combine(_directoryReady, _profileSnapshotReceived) { ready, snap ->
        ready && snap
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = false,
    )

    private val _checkingAppUpdate = MutableStateFlow(false)
    val checkingAppUpdate: StateFlow<Boolean> = _checkingAppUpdate.asStateFlow()

    private val _manualUpdateResult = MutableStateFlow<ResolvedAppUpdate?>(null)
    private val _updateCheckMessage = MutableStateFlow<String?>(null)
    val updateCheckMessage: StateFlow<String?> = _updateCheckMessage.asStateFlow()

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
        initialValue = true,
    )

    val autoLockTimeoutMinutes: StateFlow<Int> = privacyStore.autoLockTimeoutMinutes.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = 10,
    )

    val selectedAppThemeId: StateFlow<String> = privacyStore.selectedAppThemeId.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = "MIDNIGHT_OBSIDIAN",
    )

    val privatePresenceMode: StateFlow<String> = privacyStore.privatePresenceMode.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = "BUSY",
    )

    val typingIndicatorEnabled: StateFlow<Boolean> = privacyStore.typingIndicatorEnabled.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = true,
    )

    val moodSharingEnabled: StateFlow<Boolean> = privacyStore.moodSharingEnabled.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = true,
    )

    val myMoodStatus: StateFlow<String> = privacyStore.myMoodStatus.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = "",
    )

    private var lastTypingSentMs: Long = 0L
    private var lastTypingTarget: String = ""
    private var ringingWatchJob: Job? = null
    private var ringingWatchedKey: String = ""

    private fun resolvePartnerDisplayName(friendship: Friendship, presence: UserPresence? = presenceStream.value[friendship.partnerUidFor(currentUserId)]): String {
        if (friendship.isAdminSupport && !isAdmin) return "G Chat"
        return presence?.displayName?.trim()?.takeIf { it.isNotBlank() }
            ?: friendship.partnerNameFor(currentUserId)
    }

    private fun resolvedDisplayName(): String {
        if (isAdmin) return "G Chat"
        return myProfileStream.value?.displayName?.takeIf { it.isNotBlank() } ?: currentUserName
    }

    private fun currentVisibleMood(): String {
        return if (moodSharingEnabled.value) myMoodStatus.value else ""
    }

    private fun effectivePresenceState(): Pair<Boolean, String> {
        return if (_isInPrivateRoom.value) {
            if (privatePresenceMode.value == "OFFLINE") {
                false to ""
            } else {
                _sessionOnline.value to "PRIVATE"
            }
        } else {
            _sessionOnline.value to ""
        }
    }

    private suspend fun pushPresenceSnapshot(
        friendUids: List<String> = _lastKnownFriendUids.value,
        mood: String = currentVisibleMood(),
        typingToId: String = "",
        typingAtMs: Long = 0L,
    ) {
        val (onlineFlag, activityStatus) = effectivePresenceState()
        val prof = myProfileStream.value
        repository.updatePresence(
            displayName = resolvedDisplayName(),
            online = onlineFlag,
            friendUids = friendUids,
            mood = mood,
            typingToId = typingToId,
            typingAtMs = typingAtMs,
            username = prof?.username.orEmpty(),
            avatarBase64 = prof?.avatarBase64.orEmpty(),
            activityStatus = activityStatus,
        )
    }

    init {
        viewModelScope.launch {
            try {
                repository.registerDirectory(currentUserName, currentUserEmail)
                    .onSuccess { code -> _myFriendCode.value = code }
                    .onFailure { err ->
                        Log.w(TAG, "Directory registration warning", err)
                        _actionError.value = err.localizedMessage ?: "Could not initialize account directory."
                    }
                if (AdminRepository.isPrimaryAdminEmail(currentUserEmail)) {
                    adminRepository.ensureSupportAdminConfig()
                }
                pushPresenceSnapshot()
            } finally {
                _directoryReady.value = true
            }
        }

        // Messenger-style heartbeat: stays online across backgrounding until sign-out or 15-min inactivity
        viewModelScope.launch {
            while (isActive) {
                delay(PresencePolicy.HEARTBEAT_INTERVAL_MS)
                val now = System.currentTimeMillis()
                val hasActiveCall = (friendshipsStream.value as? UiState.Success)?.data?.any {
                    it.status == "ACCEPTED" && it.call.callStatus != "IDLE"
                } == true
                if (hasActiveCall) {
                    lastActivityMs = now
                }
                val idleMs = now - lastActivityMs
                if (_sessionOnline.value) {
                    if (idleMs <= PresencePolicy.INACTIVITY_OFFLINE_MS) {
                        offlineMarkedDueToInactivity = false
                        pushPresenceSnapshot()
                    } else if (!offlineMarkedDueToInactivity) {
                        offlineMarkedDueToInactivity = true
                        _sessionOnline.value = false
                        pushPresenceSnapshot()
                    }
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
                        pushPresenceSnapshot(friendUids = acceptedUids)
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
            .onEach { _profileSnapshotReceived.value = true }
            .catch {
                _profileSnapshotReceived.value = true
                emit(null)
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = null,
            )

    val catalogThemes: StateFlow<List<CatalogTheme>> =
        adminRepository.observeActiveCatalogThemes(currentUserId)
            .catch { emit(emptyList()) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = emptyList(),
            )

    private val supportAdminConfigStream: StateFlow<SupportAdminConfig?> =
        adminRepository.observeSupportAdminConfig(currentUserId)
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

    private val appUpdateConfigStream: StateFlow<AppUpdateConfig?> =
        adminRepository.observeAppUpdateConfig(currentUserId)
            .catch { emit(null) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = null,
            )

    val availableAppUpdate: StateFlow<ResolvedAppUpdate?> = combine(
        appUpdateConfigStream,
        _manualUpdateResult,
    ) { serverCfg, manualRes ->
        val fromConfig = AppUpdateChecker.resolveFromConfig(serverCfg)
        when {
            manualRes != null && manualRes.hasUpdate -> manualRes
            fromConfig != null && fromConfig.hasUpdate -> fromConfig
            else -> manualRes ?: fromConfig
        }
    }.stateIn(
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
                    ringingWatchJob?.cancel()
                    ringingWatchJob = null
                    ringingWatchedKey = ""
                    webRtcEngine.endSession()
                } else {
                    val isCaller = call.callerUid == currentUserId
                    if (call.callStatus == "RINGING" && isCaller) {
                        val watchKey = "${activeFriend.id}_${call.startedEpochMillis}"
                        if (ringingWatchedKey != watchKey || ringingWatchJob?.isActive != true) {
                            ringingWatchJob?.cancel()
                            ringingWatchedKey = watchKey
                            val capturedFriend = activeFriend
                            val startedMs = call.startedEpochMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
                            ringingWatchJob = viewModelScope.launch {
                                val partnerUid = capturedFriend.partnerUidFor(currentUserId)
                                val deadline = startedMs + 28_000L
                                while (isActive && System.currentTimeMillis() < deadline) {
                                    delay(2_000L)
                                    val pres = presenceStream.value[partnerUid]
                                    if (pres != null && !PresencePolicy.isOnline(pres)) {
                                        val pName = resolvePartnerDisplayName(capturedFriend, pres)
                                        _actionError.value = "$pName is offline — call ended."
                                        endFriendCall(capturedFriend)
                                        return@launch
                                    }
                                }
                                if (isActive) {
                                    val pName = resolvePartnerDisplayName(capturedFriend)
                                    _statusBanner.value = "No answer from $pName — call ended."
                                    endFriendCall(capturedFriend)
                                }
                            }
                        }
                    } else {
                        ringingWatchJob?.cancel()
                        ringingWatchJob = null
                        ringingWatchedKey = ""
                    }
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

        viewModelScope.launch {
            combine(myProfileStream, supportAdminConfigStream) { profile, supportAdmin ->
                profile to supportAdmin
            }.collectLatest { (profile, supportAdmin) ->
                if (profile != null) {
                    val unifiedCode = profile.username.ifBlank { profile.friendCode }
                    if (unifiedCode.isNotBlank()) {
                        _myFriendCode.value = unifiedCode
                    }
                    if (profile.username.isNotBlank() && profile.passwordHash.isNotBlank()) {
                        privacyStore.saveLocalVaultCredentials(
                            username = profile.username,
                            saltHex = profile.passwordSalt,
                            hashHex = profile.passwordHash,
                        )
                    }
                    if (supportAdmin != null &&
                        supportAdmin.adminUid.isNotBlank() &&
                        supportAdmin.adminUid != currentUserId
                    ) {
                        val adminName = supportAdmin.displayName.trim().let {
                            if (it.isBlank() || it.equals("G", ignoreCase = true) || it.contains("gopal", ignoreCase = true)) {
                                "G Chat"
                            } else {
                                it
                            }
                        }
                        repository.ensureAdminSupportFriendship(
                            adminUid = supportAdmin.adminUid,
                            adminDisplayName = adminName,
                            myDisplayName = profile.displayName.ifBlank { currentUserName },
                        )
                    }
                }
            }
        }
    }

    val myProfile: StateFlow<UserProfile?> = myProfileStream
    val isAdmin: Boolean = AdminRepository.isPrimaryAdminEmail(currentUserEmail)

    val incomingRingingCall: StateFlow<Friendship?> = friendshipsStream
        .map { state ->
            val list = (state as? UiState.Success)?.data.orEmpty()
            list.firstOrNull { f ->
                f.status == "ACCEPTED" &&
                    f.call.callStatus == "RINGING" &&
                    f.call.callerUid != currentUserId
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = null,
        )

    val activeCallFriendship: StateFlow<Friendship?> = friendshipsStream
        .map { state ->
            val list = (state as? UiState.Success)?.data.orEmpty()
            list.firstOrNull { f ->
                f.status == "ACCEPTED" &&
                    f.call.callStatus != "IDLE" &&
                    (f.call.callerUid == currentUserId || f.call.callStatus == "ACTIVE")
            } ?: list.firstOrNull { f ->
                f.status == "ACCEPTED" && f.call.callStatus == "RINGING" && f.call.callerUid != currentUserId
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = null,
        )

    val uiState: StateFlow<UiState<FriendHubUiData>> = combine(
        _myFriendCode,
        _sessionOnline,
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

    fun recordUserActivity() {
        lastActivityMs = System.currentTimeMillis()
        if (!_sessionOnline.value || offlineMarkedDueToInactivity) {
            offlineMarkedDueToInactivity = false
            _sessionOnline.value = true
            viewModelScope.launch {
                pushPresenceSnapshot()
            }
        }
    }

    fun onAppForegrounded() {
        _isInForeground.value = true
        lastActivityMs = System.currentTimeMillis()
        offlineMarkedDueToInactivity = false
        _sessionOnline.value = true
        viewModelScope.launch {
            pushPresenceSnapshot()
        }
    }

    fun onAppBackgrounded() {
        _isInForeground.value = false
        // Keep session online like Messenger; update lastSeenMs right at background transition.
        if (_sessionOnline.value) {
            viewModelScope.launch {
                pushPresenceSnapshot()
            }
        }
    }

    fun setSignedOutOrBanned(onSynced: (() -> Unit)? = null) {
        _isInForeground.value = false
        _sessionOnline.value = false
        ringingWatchJob?.cancel()
        ringingWatchJob = null
        ringingWatchedKey = ""
        webRtcEngine.endSession()
        viewModelScope.launch {
            kotlinx.coroutines.withTimeoutOrNull(1_500L) {
                pushPresenceSnapshot()
            }
            onSynced?.invoke()
        }
    }

    fun setInPrivateRoom(inPrivate: Boolean) {
        if (_isInPrivateRoom.value != inPrivate) {
            _isInPrivateRoom.value = inPrivate
            viewModelScope.launch {
                pushPresenceSnapshot()
            }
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
        recordUserActivity()
        _selectedPairId.value = pairId
        if (pairId == null && lastTypingTarget.isNotBlank()) {
            clearTypingStatus()
        }
    }

    fun openSupportChat() {
        val list = (friendshipsStream.value as? UiState.Success)?.data.orEmpty()
        val existing = list.firstOrNull { it.isAdminSupport && it.status == "ACCEPTED" }
        if (existing != null) {
            _selectedPairId.value = existing.id
            return
        }
        val supportAdmin = supportAdminConfigStream.value
        if (supportAdmin == null || supportAdmin.adminUid.isBlank()) {
            _actionError.value = "G Chat support is connecting. Try again in a moment."
            return
        }
        if (supportAdmin.adminUid == currentUserId) {
            _statusBanner.value = "You are signed in as the G Chat Admin."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            repository.ensureAdminSupportFriendship(
                adminUid = supportAdmin.adminUid,
                adminDisplayName = "G Chat",
                myDisplayName = resolvedDisplayName(),
            ).onSuccess {
                _selectedPairId.value = Friendship.pairIdFor(currentUserId, supportAdmin.adminUid)
            }.onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Could not open G Chat support."
            }
            _isBusy.value = false
        }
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

    fun setAutoLockTimeoutMinutes(minutes: Int) {
        viewModelScope.launch {
            privacyStore.setAutoLockTimeoutMinutes(minutes)
        }
    }

    fun setSelectedAppThemeId(themeId: String) {
        viewModelScope.launch {
            privacyStore.setSelectedAppThemeId(themeId)
        }
    }

    fun setPrivatePresenceMode(mode: String) {
        val clean = if (mode.uppercase() == "OFFLINE") "OFFLINE" else "BUSY"
        viewModelScope.launch {
            privacyStore.setPrivatePresenceMode(clean)
            val profile = myProfileStream.value
            if (profile != null) {
                repository.updateProfileDetails(
                    profile = profile,
                    newDisplayName = profile.displayName,
                    newAvatarBase64 = profile.avatarBase64,
                    newPrivatePresenceMode = clean,
                )
            }
            pushPresenceSnapshot()
        }
    }

    fun checkUsernameAvailability(username: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val res = repository.isUsernameAvailable(username)
            res.onSuccess { available ->
                onResult(available)
            }.onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Could not verify G Code availability."
                onResult(false)
            }
        }
    }

    fun checkForAppUpdate() {
        if (_checkingAppUpdate.value) return
        viewModelScope.launch {
            _checkingAppUpdate.value = true
            _updateCheckMessage.value = null
            val serverCfg = adminRepository.fetchAppUpdateConfigFromServer()
                .getOrElse { err ->
                    _updateCheckMessage.value = err.localizedMessage ?: "Could not reach update server."
                    _checkingAppUpdate.value = false
                    return@launch
                }
            val resolvedServer = AppUpdateChecker.resolveFromConfig(serverCfg)
            if (resolvedServer != null && resolvedServer.hasUpdate) {
                _manualUpdateResult.value = resolvedServer
                _updateCheckMessage.value = "New version v${resolvedServer.latestVersionName} is available!"
                _checkingAppUpdate.value = false
                return@launch
            }

            val repo = serverCfg?.githubRepo.orEmpty()
            val url = serverCfg?.updateUrl.orEmpty()
            val ghResult = AppUpdateChecker.checkGitHubReleases(repo, url)
            if (ghResult != null && ghResult.hasUpdate) {
                _manualUpdateResult.value = ghResult
                _updateCheckMessage.value = "New release v${ghResult.latestVersionName} found!"
            } else {
                _manualUpdateResult.value = resolvedServer ?: ghResult
                _updateCheckMessage.value = "You are on the latest version."
            }
            _checkingAppUpdate.value = false
        }
    }

    fun completeOnboarding(
        displayName: String,
        username: String,
        ageVerified18Plus: Boolean,
        rawPassword: String,
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            _actionError.value = null
            val salt = RoomCrypto.generateSaltHex()
            val hash = RoomCrypto.hashAppPassword(rawPassword, salt)
            repository.completeOnboardingProfile(
                displayName = displayName,
                rawUsername = username,
                email = currentUserEmail,
                ageVerified18Plus = ageVerified18Plus,
                passwordSalt = salt,
                passwordHash = hash,
            ).onSuccess { code ->
                _myFriendCode.value = code
                privacyStore.saveLocalVaultCredentials(
                    username = FriendRepository.normalizeUsername(username),
                    saltHex = salt,
                    hashHex = hash,
                )
                privacyStore.setAutoLockTimeoutMinutes(10)
                pushPresenceSnapshot()
                _statusBanner.value = "Welcome to G Chat, ${displayName.trim()}!"
            }.onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Could not complete profile setup."
            }
            _isBusy.value = false
        }
    }

    fun updateProfileSettings(
        newDisplayName: String,
        newAvatarBase64: String,
        newPrivatePresenceMode: String,
        newRawPassword: String?,
    ) {
        val profile = myProfileStream.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            _actionError.value = null
            val cleanPass = newRawPassword?.trim().orEmpty()
            var salt: String? = null
            var hash: String? = null
            if (cleanPass.isNotEmpty()) {
                if (cleanPass.length < 4) {
                    _actionError.value = "App password must be at least 4 characters."
                    _isBusy.value = false
                    return@launch
                }
                salt = RoomCrypto.generateSaltHex()
                hash = RoomCrypto.hashAppPassword(cleanPass, salt)
            }
            val safeMode = if (newPrivatePresenceMode.uppercase() == "OFFLINE") "OFFLINE" else "BUSY"
            repository.updateProfileDetails(
                profile = profile,
                newDisplayName = newDisplayName,
                newAvatarBase64 = newAvatarBase64,
                newPrivatePresenceMode = safeMode,
                newPasswordSalt = salt,
                newPasswordHash = hash,
            ).onSuccess {
                privacyStore.setPrivatePresenceMode(safeMode)
                if (salt != null && hash != null) {
                    privacyStore.saveLocalVaultCredentials(
                        username = profile.username,
                        saltHex = salt,
                        hashHex = hash,
                    )
                }
                repository.updatePresence(
                    displayName = newDisplayName.trim().ifBlank { profile.displayName },
                    online = effectivePresenceState().first,
                    friendUids = _lastKnownFriendUids.value,
                    mood = currentVisibleMood(),
                    username = profile.username,
                    avatarBase64 = newAvatarBase64,
                    activityStatus = effectivePresenceState().second,
                )
                _statusBanner.value = "Profile & settings saved."
            }.onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Failed to update profile."
            }
            _isBusy.value = false
        }
    }

    fun setTypingIndicatorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            privacyStore.setTypingIndicatorEnabled(enabled)
            if (!enabled) {
                pushPresenceSnapshot(typingToId = "", typingAtMs = 0L)
            }
        }
    }

    fun setMoodSharingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            privacyStore.setMoodSharingEnabled(enabled)
            pushPresenceSnapshot(mood = if (enabled) myMoodStatus.value else "")
        }
    }

    fun setMyMoodStatus(mood: String) {
        viewModelScope.launch {
            val clean = mood.trim().take(40)
            privacyStore.setMyMoodStatus(clean)
            if (moodSharingEnabled.value) {
                pushPresenceSnapshot(mood = clean)
            }
        }
    }

    fun onTypingPulse(targetId: String, hasText: Boolean) {
        if (!typingIndicatorEnabled.value) return
        val now = System.currentTimeMillis()
        if (!hasText) {
            if (lastTypingTarget == targetId) {
                clearTypingStatus()
            }
            return
        }
        if (lastTypingTarget == targetId && (now - lastTypingSentMs) < 2500L) return
        recordUserActivity()
        lastTypingTarget = targetId
        lastTypingSentMs = now
        viewModelScope.launch {
            pushPresenceSnapshot(typingToId = targetId, typingAtMs = now)
        }
    }

    private fun clearTypingStatus() {
        lastTypingTarget = ""
        lastTypingSentMs = 0L
        viewModelScope.launch {
            pushPresenceSnapshot(typingToId = "", typingAtMs = 0L)
        }
    }

    fun sendFriendRequest(query: String) {
        viewModelScope.launch {
            _isBusy.value = true
            _actionError.value = null
            repository.sendFriendRequest(query, resolvedDisplayName())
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
                    _statusBanner.value = "You and ${resolvePartnerDisplayName(friendship)} are now friends!"
                }
                .onFailure { err ->
                    _actionError.value = err.localizedMessage ?: "Could not accept request."
                }
            _isBusy.value = false
        }
    }

    fun declineOrRemoveFriend(friendship: Friendship) {
        if (friendship.isAdminSupport && !isAdmin) {
            _actionError.value = "Official Admin Support (G Chat) cannot be removed."
            return
        }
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

    fun submitUserReport(friendship: Friendship, reason: String, details: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.submitUserReport(
                reportedUid = friendship.partnerUidFor(currentUserId),
                reportedName = resolvePartnerDisplayName(friendship),
                reporterName = resolvedDisplayName(),
                pairId = friendship.id,
                reason = reason,
                details = details,
            ).onSuccess {
                _statusBanner.value = "Report submitted to Admin for review."
            }.onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Could not submit report."
            }
            _isBusy.value = false
        }
    }

    fun sendFriendMessage(
        friendship: Friendship,
        text: String,
        replyToId: String = "",
        replyPreview: String = "",
    ) {
        if (text.isBlank()) return
        recordUserActivity()
        clearTypingStatus()
        viewModelScope.launch {
            repository.sendFriendMessage(friendship, text, resolvedDisplayName(), replyToId, replyPreview)
                .onFailure { err ->
                    _actionError.value = err.localizedMessage ?: "Failed to send message."
                }
        }
    }

    fun sendFriendMediaMessage(
        friendship: Friendship,
        messageType: String,
        bytes: ByteArray,
        mimeType: String,
        durationSec: Int = 0,
        replyToId: String = "",
        replyPreview: String = "",
    ) {
        if (friendship.isAdminSupport && !isAdmin) {
            _actionError.value = "G Chat support allows text messages only."
            return
        }
        recordUserActivity()
        clearTypingStatus()
        viewModelScope.launch {
            _isBusy.value = true
            repository.sendFriendMediaMessage(
                friendship = friendship,
                myDisplayName = resolvedDisplayName(),
                messageType = messageType,
                rawBytes = bytes,
                mimeType = mimeType,
                durationSec = durationSec,
                replyToId = replyToId,
                replyPreview = replyPreview,
            ).onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Failed to upload media."
            }
            _isBusy.value = false
        }
    }

    fun loadFriendMedia(pairId: String, msg: FriendMessage, onLoaded: ((ByteArray) -> Unit)? = null) {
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
            repository.loadFriendMediaBytes(pairId, mediaId, msg.chunkCount)
                .onSuccess { bytes ->
                    _mediaBytesCache.value = _mediaBytesCache.value + (mediaId to bytes)
                    onLoaded?.invoke(bytes)
                }
                .onFailure { err ->
                    _actionError.value = err.localizedMessage ?: "Could not load media."
                }
            _loadingMediaIds.value = _loadingMediaIds.value - mediaId
        }
    }

    fun toggleFriendReaction(pairId: String, msg: FriendMessage, emoji: String) {
        viewModelScope.launch {
            repository.toggleFriendMessageReaction(pairId, msg.id, msg.reactions, emoji)
                .onFailure { err ->
                    _actionError.value = err.localizedMessage ?: "Could not update reaction."
                }
        }
    }

    fun deleteOwnFriendMessages(pairId: String, messages: List<FriendMessage>) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.deleteOwnFriendMessages(pairId, messages)
                .onFailure { err ->
                    _actionError.value = err.localizedMessage ?: "Could not delete selected messages."
                }
            _isBusy.value = false
        }
    }

    // --- NORMAL FRIEND VOICE & VIDEO CALLS ---
    fun startFriendCall(friendship: Friendship, callType: String) {
        recordUserActivity()
        if (friendship.isAdminSupport && !isAdmin) {
            _actionError.value = "Users can send text messages to G Chat. Calls are Admin-initiated."
            return
        }
        val partnerUid = friendship.partnerUidFor(currentUserId)
        val partnerPresence = presenceStream.value[partnerUid]
        val partnerOnlineNow = PresencePolicy.isOnline(partnerPresence)
        if (!partnerOnlineNow) {
            val partnerName = resolvePartnerDisplayName(friendship, partnerPresence)
            _actionError.value = "$partnerName is offline right now."
            return
        }
        val isVideo = callType == "VIDEO"
        val nextCall = CallState(
            callStatus = "RINGING",
            callType = callType,
            callerUid = currentUserId,
            callerName = resolvedDisplayName(),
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
        recordUserActivity()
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
        if (friendship.isAdminSupport) {
            _actionError.value = "G Chat support stays in Normal Chat."
            return
        }
        if (myProfileStream.value?.ageVerified18Plus == false) {
            _actionError.value = "Private Room is restricted to 18+ verified accounts."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            _actionError.value = null
            repository.sendPrivateRoomInvite(friendship, resolvedDisplayName())
                .onSuccess { bootstrap ->
                    privacyStore.saveRoomPasscode(bootstrap.roomId, bootstrap.autoSecret)
                    _pendingInviteRoomId.value = bootstrap.roomId
                    _statusBanner.value =
                        "Private Room invite sent to ${resolvePartnerDisplayName(friendship)}. Both devices will auto-connect as soon as they accept."
                }
                .onFailure { err ->
                    _actionError.value = err.localizedMessage ?: "Failed to send Private Room invite."
                }
            _isBusy.value = false
        }
    }

    fun acceptPrivateRoomInvite(friendship: Friendship) {
        if (myProfileStream.value?.ageVerified18Plus == false) {
            _actionError.value = "Private Room is restricted to 18+ verified accounts."
            return
        }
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
        if (myProfileStream.value?.ageVerified18Plus == false) {
            _actionError.value = "Private Room is restricted to 18+ verified accounts."
            return
        }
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
