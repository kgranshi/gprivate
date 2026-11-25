package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Block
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
import androidx.credentials.CredentialManager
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

class MainActivity : ComponentActivity() {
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

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = {
                currentUser = Firebase.auth.currentUser
            }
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
                            privacyStore = LocalPrivacyStore(app.applicationContext),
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
                            currentUserId = uid,
                            currentUserName = displayName,
                        )
                    }
                }
            )

            val lifecycleOwner = LocalLifecycleOwner.current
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

            LaunchedEffect(myProfile?.banned) {
                if (myProfile?.banned == true) {
                    enteredPrivateRoomId = null
                    showAdminPanel = false
                    roomViewModel.setActiveRoomId(null)
                    friendViewModel.setForegroundOnline(false)
                }
            }

            LaunchedEffect(autoEnterRoomId, myProfile?.banned) {
                if (myProfile?.banned == true) return@LaunchedEffect
                autoEnterRoomId?.let { roomId ->
                    showAdminPanel = false
                    enteredPrivateRoomId = roomId
                    roomViewModel.setActiveRoomId(roomId)
                    friendViewModel.consumeAutoEnterRoomId()
                }
            }

            val doSignOut: () -> Unit = {
                friendViewModel.setForegroundOnline(false)
                enteredPrivateRoomId = null
                showAdminPanel = false
                roomViewModel.setActiveRoomId(null)
                performSafeSignOut(
                    credentialManager = credentialManager,
                    scope = scope,
                )
            }

            if (myProfile?.banned == true) {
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

                val selectedFriendship = (friendUiState as? UiState.Success)?.data?.selectedFriendship
                if (selectedFriendship != null) {
                    val data = (friendUiState as UiState.Success).data
                    val partnerUid = selectedFriendship.partnerUidFor(uid)
                    FriendChatScreen(
                        friendship = selectedFriendship,
                        partnerPresence = data.presenceByUid[partnerUid],
                        messages = data.chatMessages,
                        currentUserId = uid,
                        localSpeakerOn = localSpeakerOn,
                        isBusy = isBusy,
                        actionError = actionError,
                        statusBanner = statusBanner,
                        onClearError = friendViewModel::clearError,
                        onClearBanner = friendViewModel::clearBanner,
                        onBack = { friendViewModel.openFriendChat(null) },
                        onSendMessage = { txt -> friendViewModel.sendFriendMessage(selectedFriendship, txt) },
                        onDeleteOwnMessage = { msgId ->
                            friendViewModel.deleteOwnFriendMessage(selectedFriendship.id, msgId)
                        },
                        onStartVoiceCall = { friendViewModel.startFriendCall(selectedFriendship, "VOICE") },
                        onStartVideoCall = { friendViewModel.startFriendCall(selectedFriendship, "VIDEO") },
                        onAcceptCall = { friendViewModel.acceptFriendCall(selectedFriendship) },
                        onEndCall = { friendViewModel.endFriendCall(selectedFriendship) },
                        onToggleMute = { friendViewModel.toggleFriendCallMute(selectedFriendship) },
                        onToggleCamera = { friendViewModel.toggleFriendCallCamera(selectedFriendship) },
                        onToggleSpeaker = friendViewModel::toggleLocalSpeaker,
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
                        isBusy = isBusy,
                        actionError = actionError,
                        statusBanner = statusBanner,
                        onClearError = friendViewModel::clearError,
                        onClearBanner = friendViewModel::clearBanner,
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
