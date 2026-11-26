package com.example

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AdminRepository
import com.example.data.FriendRepository
import com.example.data.LocalPrivacyStore
import com.example.data.RoomRepository
import com.example.data.UiState
import com.example.media.AmbientMusicEngine
import com.example.media.WebRtcCallEngine
import com.example.ui.admin.AdminPanelScreen
import com.example.ui.admin.AdminViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.performSafeSignOut
import com.example.ui.friends.FriendChatScreen
import com.example.ui.friends.FriendHubScreen
import com.example.ui.friends.FriendViewModel
import com.example.ui.room.RoomExperienceRoot
import com.example.ui.room.RoomViewModel
import com.example.ui.theme.GPrivateRoomTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GPrivateRoomTheme {
                AppContent()
            }
        }
    }
}

@Composable
private fun AppContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val privacyStore = remember(context) { LocalPrivacyStore(context.applicationContext) }

    val screenShieldEnabled by privacyStore.screenShieldEnabled.collectAsStateWithLifecycle(initialValue = true)
    val appLockEnabledPref by privacyStore.appLockEnabled.collectAsStateWithLifecycle(initialValue = null)

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var forceSecurePrivateMode by remember { mutableStateOf(false) }

    // Biometric / PIN App Lock state
    var hasInitializedLock by remember { mutableStateOf(false) }
    var isAppUnlocked by remember { mutableStateOf(true) }
    var lockAuthError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(appLockEnabledPref) {
        val enabled = appLockEnabledPref ?: return@LaunchedEffect
        if (!hasInitializedLock) {
            hasInitializedLock = true
            isAppUnlocked = !enabled
        } else if (!enabled) {
            isAppUnlocked = true
        }
    }

    // Dynamic FLAG_SECURE: enforced inside Private Room AND whenever Screen Shield is enabled (default ON)
    LaunchedEffect(screenShieldEnabled, forceSecurePrivateMode) {
        val activity = context.findFragmentActivity() ?: return@LaunchedEffect
        if (forceSecurePrivateMode || screenShieldEnabled) {
            activity.window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE,
            )
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, appLockEnabledPref, currentUser) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && appLockEnabledPref == true && currentUser != null) {
                isAppUnlocked = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun launchBiometricUnlock() {
        val activity = context.findFragmentActivity()
        if (activity == null) {
            isAppUnlocked = true
            return
        }
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val canAuth = BiometricManager.from(activity).canAuthenticate(authenticators)
        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
            // No screen lock / biometric enrolled on device
            isAppUnlocked = true
            return
        }
        lockAuthError = null
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    isAppUnlocked = true
                    lockAuthError = null
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                        errorCode != BiometricPrompt.ERROR_CANCELED
                    ) {
                        lockAuthError = errString.toString()
                    }
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock G Private Room")
            .setSubtitle("Verify your fingerprint, face, or device PIN")
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(info)
    }

    val user = currentUser
    if (user == null) {
        forceSecurePrivateMode = false
        AuthScreen(
            onAuthSuccess = {
                currentUser = Firebase.auth.currentUser
            }
        )
    } else if (appLockEnabledPref == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        )
    } else {
        val uid = user.uid
        val email = user.email
        val displayName = user.displayName?.takeIf { it.isNotBlank() }
            ?: email?.substringBefore("@")?.takeIf { it.isNotBlank() }
            ?: "Member"

        key(uid) {
            val friendViewModel: FriendViewModel = viewModel(
                key = "friends_$uid",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                        FriendViewModel(
                            repository = FriendRepository(db),
                            adminRepository = AdminRepository(db),
                            privacyStore = LocalPrivacyStore(app.applicationContext),
                            webRtcEngine = WebRtcCallEngine(app.applicationContext, uid),
                            currentUserId = uid,
                            currentUserName = displayName,
                            currentUserEmail = email,
                        )
                    }
                }
            )

            val roomViewModel: RoomViewModel = viewModel(
                key = "room_$uid",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                        RoomViewModel(
                            repository = RoomRepository(db),
                            adminRepository = AdminRepository(db),
                            privacyStore = LocalPrivacyStore(app.applicationContext),
                            musicEngine = AmbientMusicEngine(),
                            webRtcEngine = WebRtcCallEngine(app.applicationContext, uid),
                            currentUserId = uid,
                            currentUserName = displayName,
                        )
                    }
                }
            )

            DisposableEffect(lifecycleOwner, friendViewModel) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_START -> friendViewModel.setForegroundOnline(true)
                        Lifecycle.Event.ON_STOP -> friendViewModel.setForegroundOnline(false)
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            var enteredPrivateRoomId by remember { mutableStateOf<String?>(null) }
            var showAdminPanel by remember { mutableStateOf(false) }
            val autoEnterRoomId by friendViewModel.autoEnterRoomId.collectAsStateWithLifecycle()
            val myProfile by friendViewModel.myProfile.collectAsStateWithLifecycle()

            LaunchedEffect(enteredPrivateRoomId) {
                forceSecurePrivateMode = enteredPrivateRoomId != null
            }

            LaunchedEffect(myProfile?.banned) {
                if (myProfile?.banned == true) {
                    enteredPrivateRoomId = null
                    showAdminPanel = false
                    roomViewModel.setActiveRoomId(null)
                    friendViewModel.endActiveWebRtcSession()
                    friendViewModel.setForegroundOnline(false)
                }
            }

            LaunchedEffect(autoEnterRoomId, myProfile?.banned) {
                if (myProfile?.banned == true) return@LaunchedEffect
                autoEnterRoomId?.let { roomId ->
                    showAdminPanel = false
                    friendViewModel.endActiveWebRtcSession()
                    enteredPrivateRoomId = roomId
                    roomViewModel.setActiveRoomId(roomId)
                    friendViewModel.consumeAutoEnterRoomId()
                }
            }

            val doSignOut: () -> Unit = {
                friendViewModel.setForegroundOnline(false)
                friendViewModel.endActiveWebRtcSession()
                enteredPrivateRoomId = null
                showAdminPanel = false
                roomViewModel.setActiveRoomId(null)
                performSafeSignOut(
                    credentialManager = credentialManager,
                    scope = scope,
                )
            }

            if (appLockEnabledPref == true && !isAppUnlocked) {
                LaunchedEffect(Unit) {
                    launchBiometricUnlock()
                }
                BiometricLockScreen(
                    errorText = lockAuthError,
                    onUnlockClick = { launchBiometricUnlock() },
                )
            } else if (myProfile?.banned == true) {
                BannedAccountScreen(
                    banReason = myProfile?.banReason.orEmpty(),
                    onSignOut = doSignOut,
                )
            } else if (showAdminPanel && friendViewModel.isAdmin) {
                val adminViewModel: AdminViewModel = viewModel(
                    key = "admin_$uid",
                    factory = viewModelFactory {
                        initializer {
                            val app = checkNotNull(this[APPLICATION_KEY]) {
                                "APPLICATION_KEY missing from CreationExtras"
                            }
                            val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                            AdminViewModel(
                                repository = AdminRepository(db),
                                previewEngine = AmbientMusicEngine(),
                                currentUserId = uid,
                            )
                        }
                    }
                )
                AdminPanelScreen(
                    viewModel = adminViewModel,
                    currentUserId = uid,
                    onCloseAdminPanel = { showAdminPanel = false },
                )
            } else if (enteredPrivateRoomId != null) {
                RoomExperienceRoot(
                    viewModel = roomViewModel,
                    currentUserId = uid,
                    onExitedToNormalChat = {
                        enteredPrivateRoomId = null
                        roomViewModel.setActiveRoomId(null)
                        friendViewModel.postStatusBanner(
                            "Private Room exited & completely cleared for both of you."
                        )
                    },
                    onPartnerExitedRoom = {
                        enteredPrivateRoomId = null
                        roomViewModel.setActiveRoomId(null)
                        friendViewModel.postStatusBanner(
                            "Your friend exited Private Room — all private data cleared. You are back in Normal Chat."
                        )
                    },
                    onSignOut = doSignOut,
                )
            } else {
                val friendUiState by friendViewModel.uiState.collectAsStateWithLifecycle()
                val isBusy by friendViewModel.isBusy.collectAsStateWithLifecycle()
                val actionError by friendViewModel.actionError.collectAsStateWithLifecycle()
                val statusBanner by friendViewModel.statusBanner.collectAsStateWithLifecycle()
                val localSpeakerOn by friendViewModel.localSpeakerOn.collectAsStateWithLifecycle()
                val localVideoTrack by friendViewModel.localVideoTrack.collectAsStateWithLifecycle()
                val remoteVideoTrack by friendViewModel.remoteVideoTrack.collectAsStateWithLifecycle()
                val callTelemetry by friendViewModel.callTelemetry.collectAsStateWithLifecycle()
                val friendAppLockEnabled by friendViewModel.appLockEnabled.collectAsStateWithLifecycle()
                val friendScreenShieldEnabled by friendViewModel.screenShieldEnabled.collectAsStateWithLifecycle()
                val mediaBytesCache by friendViewModel.mediaBytesCache.collectAsStateWithLifecycle()
                val loadingMediaIds by friendViewModel.loadingMediaIds.collectAsStateWithLifecycle()
                val typingIndicatorEnabled by friendViewModel.typingIndicatorEnabled.collectAsStateWithLifecycle()
                val moodSharingEnabled by friendViewModel.moodSharingEnabled.collectAsStateWithLifecycle()
                val myMoodStatus by friendViewModel.myMoodStatus.collectAsStateWithLifecycle()

                val selectedFriendship = (friendUiState as? UiState.Success)?.data?.selectedFriendship
                if (selectedFriendship != null) {
                    val data = (friendUiState as UiState.Success).data
                    val partnerUid = selectedFriendship.partnerUidFor(uid)
                    FriendChatScreen(
                        friendship = selectedFriendship,
                        partnerPresence = data.presenceByUid[partnerUid],
                        messages = data.chatMessages,
                        mediaBytesCache = mediaBytesCache,
                        loadingMediaIds = loadingMediaIds,
                        currentUserId = uid,
                        localSpeakerOn = localSpeakerOn,
                        localVideoTrack = localVideoTrack,
                        remoteVideoTrack = remoteVideoTrack,
                        eglContext = friendViewModel.eglContext,
                        telemetry = callTelemetry,
                        isBusy = isBusy,
                        actionError = actionError,
                        statusBanner = statusBanner,
                        onClearError = friendViewModel::clearError,
                        onClearBanner = friendViewModel::clearBanner,
                        onBack = { friendViewModel.openFriendChat(null) },
                        onTypingChanged = { hasText -> friendViewModel.onTypingPulse(selectedFriendship.id, hasText) },
                        onSendMessage = { txt, replyId, replyPrev ->
                            friendViewModel.sendFriendMessage(selectedFriendship, txt, replyId, replyPrev)
                        },
                        onSendImage = { bytes, replyId, replyPrev ->
                            friendViewModel.sendFriendMediaMessage(
                                friendship = selectedFriendship,
                                messageType = "IMAGE",
                                bytes = bytes,
                                mimeType = "image/jpeg",
                                durationSec = 0,
                                replyToId = replyId,
                                replyPreview = replyPrev,
                            )
                        },
                        onSendVoice = { bytes, dur, replyId, replyPrev ->
                            friendViewModel.sendFriendMediaMessage(
                                friendship = selectedFriendship,
                                messageType = "VOICE",
                                bytes = bytes,
                                mimeType = "audio/mp4",
                                durationSec = dur,
                                replyToId = replyId,
                                replyPreview = replyPrev,
                            )
                        },
                        onSendVideo = { bytes, mime, dur, replyId, replyPrev ->
                            friendViewModel.sendFriendMediaMessage(
                                friendship = selectedFriendship,
                                messageType = "VIDEO",
                                bytes = bytes,
                                mimeType = mime,
                                durationSec = dur,
                                replyToId = replyId,
                                replyPreview = replyPrev,
                            )
                        },
                        onLoadMedia = { msg, cb ->
                            friendViewModel.loadFriendMedia(selectedFriendship.id, msg, cb)
                        },
                        onToggleReaction = { msg, emoji ->
                            friendViewModel.toggleFriendReaction(selectedFriendship.id, msg, emoji)
                        },
                        onDeleteSelectedMessages = { msgs ->
                            friendViewModel.deleteOwnFriendMessages(selectedFriendship.id, msgs)
                        },
                        onPostLocalBanner = friendViewModel::postStatusBanner,
                        onStartVoiceCall = { friendViewModel.startFriendCall(selectedFriendship, "VOICE") },
                        onStartVideoCall = { friendViewModel.startFriendCall(selectedFriendship, "VIDEO") },
                        onAcceptCall = { friendViewModel.acceptFriendCall(selectedFriendship) },
                        onEndCall = { friendViewModel.endFriendCall(selectedFriendship) },
                        onToggleMute = { friendViewModel.toggleFriendCallMute(selectedFriendship) },
                        onToggleCamera = { friendViewModel.toggleFriendCallCamera(selectedFriendship) },
                        onToggleSpeaker = friendViewModel::toggleLocalSpeaker,
                        onFlipCamera = friendViewModel::switchCallCamera,
                        onSelectQualityMode = friendViewModel::setCallQualityMode,
                        onInvitePrivateRoom = { friendViewModel.inviteToPrivateRoom(selectedFriendship) },
                        onAcceptPrivateRoomInvite = { friendViewModel.acceptPrivateRoomInvite(selectedFriendship) },
                        onDeclinePrivateRoomInvite = { friendViewModel.declineOrCancelPrivateInvite(selectedFriendship) },
                        onEnterPrivateRoom = { friendViewModel.enterActivePrivateRoom(selectedFriendship) },
                    )
                } else {
                    FriendHubScreen(
                        uiState = friendUiState,
                        currentUserId = uid,
                        currentUserName = displayName,
                        screenShieldEnabled = friendScreenShieldEnabled,
                        appLockEnabled = friendAppLockEnabled,
                        typingIndicatorEnabled = typingIndicatorEnabled,
                        moodSharingEnabled = moodSharingEnabled,
                        myMoodStatus = myMoodStatus,
                        isBusy = isBusy,
                        actionError = actionError,
                        statusBanner = statusBanner,
                        onClearError = friendViewModel::clearError,
                        onClearBanner = friendViewModel::clearBanner,
                        onToggleScreenShield = friendViewModel::setScreenShieldEnabled,
                        onToggleAppLock = friendViewModel::setAppLockEnabled,
                        onToggleTypingIndicator = friendViewModel::setTypingIndicatorEnabled,
                        onToggleMoodSharing = friendViewModel::setMoodSharingEnabled,
                        onUpdateMyMood = friendViewModel::setMyMoodStatus,
                        onSendFriendRequest = friendViewModel::sendFriendRequest,
                        onAcceptFriendRequest = friendViewModel::acceptFriendRequest,
                        onDeclineOrRemoveFriend = friendViewModel::declineOrRemoveFriend,
                        onOpenFriendChat = { friend -> friendViewModel.openFriendChat(friend.id) },
                        onInvitePrivateRoom = friendViewModel::inviteToPrivateRoom,
                        onAcceptPrivateRoomInvite = friendViewModel::acceptPrivateRoomInvite,
                        onDeclinePrivateRoomInvite = friendViewModel::declineOrCancelPrivateInvite,
                        onEnterPrivateRoom = friendViewModel::enterActivePrivateRoom,
                        onOpenAdminPanel = { showAdminPanel = true },
                        onSignOut = doSignOut,
                    )
                }
            }
        }
    }
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

@Composable
private fun BiometricLockScreen(
    errorText: String?,
    onUnlockClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = "App locked",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(34.dp),
                    )
                }
                Text(
                    text = "G Private Room Locked",
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Verify your fingerprint, face, or device PIN to view chats and private calls.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onUnlockClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("biometric_unlock_button"),
                ) {
                    Icon(Icons.Filled.Fingerprint, contentDescription = null)
                    Text(" Unlock Now")
                }
            }
        }
    }
}

@Composable
private fun BannedAccountScreen(
    banReason: String,
    onSignOut: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Block,
                    contentDescription = "Account suspended",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(48.dp),
                )
                Text(
                    text = "Account Suspended",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                Text(
                    text = if (banReason.isNotBlank()) banReason else "Your account has been restricted by the administrator.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Button(
                    onClick = onSignOut,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("banned_sign_out_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                    Text(" Sign Out")
                }
            }
        }
    }
}
