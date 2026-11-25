package com.example.ui.friends

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.FriendMessage
import com.example.data.Friendship
import com.example.data.UserPresence
import com.example.media.CallQualityMode
import com.example.media.WebRtcTelemetryState
import com.example.ui.call.LiveCallStage
import com.example.ui.theme.LocalRoomThemePreset
import org.webrtc.EglBase
import org.webrtc.VideoTrack

@Composable
fun FriendChatScreen(
    friendship: Friendship,
    partnerPresence: UserPresence?,
    messages: List<FriendMessage>,
    currentUserId: String,
    localSpeakerOn: Boolean,
    localVideoTrack: VideoTrack?,
    remoteVideoTrack: VideoTrack?,
    eglContext: EglBase.Context,
    telemetry: WebRtcTelemetryState,
    isBusy: Boolean,
    actionError: String?,
    statusBanner: String?,
    onClearError: () -> Unit,
    onClearBanner: () -> Unit,
    onBack: () -> Unit,
    onSendMessage: (String) -> Unit,
    onDeleteOwnMessage: (String) -> Unit,
    onStartVoiceCall: () -> Unit,
    onStartVideoCall: () -> Unit,
    onAcceptCall: () -> Unit,
    onEndCall: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleCamera: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onFlipCamera: () -> Unit,
    onSelectQualityMode: (CallQualityMode) -> Unit,
    onInvitePrivateRoom: () -> Unit,
    onAcceptPrivateRoomInvite: () -> Unit,
    onDeclinePrivateRoomInvite: () -> Unit,
    onEnterPrivateRoom: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val preset = LocalRoomThemePreset.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    var draft by remember { mutableStateOf("") }
    var pendingCallAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val partnerName = friendship.partnerNameFor(currentUserId)
    val isOnline = isPresenceOnline(partnerPresence)
    val presenceLabel = formatPresenceText(partnerPresence)
    val call = friendship.call
    val isCaller = call.callerUid == currentUserId
    val myMuted = if (isCaller) call.callerMuted else call.calleeMuted

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val audioOk = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (audioOk) {
            pendingCallAction?.invoke()
        }
        pendingCallAction = null
    }

    fun requestPermissionsAndRun(needsCamera: Boolean, action: () -> Unit) {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECORD_AUDIO)
        }
        if (needsCamera && ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.CAMERA)
        }
        if (needed.isEmpty()) {
            action()
        } else {
            pendingCallAction = action
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    LaunchedEffect(localSpeakerOn, call.callStatus, call.callType) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (call.callStatus == "ACTIVE" || call.callStatus == "RINGING") {
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = localSpeakerOn || call.callType == "VIDEO"
        } else {
            am.mode = AudioManager.MODE_NORMAL
        }
    }

    LaunchedEffect(statusBanner) {
        statusBanner?.let {
            snackbarHostState.showSnackbar(it)
            onClearBanner()
        }
    }

    LaunchedEffect(actionError) {
        actionError?.let {
            snackbarHostState.showSnackbar(it)
            onClearError()
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets.navigationBars,
        containerColor = preset.background,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            preset.ambientGlowTop,
                            preset.background,
                            preset.ambientGlowBottom,
                        )
                    )
                )
                .padding(innerPadding)
                .statusBarsPadding()
                .imePadding(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("friend_chat_back"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to Friends",
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = partnerName,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(
                                            if (isOnline) Color(0xFF34D399) else Color.Gray,
                                            CircleShape,
                                        )
                                )
                                Text(
                                    text = presenceLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isOnline) Color(0xFF34D399)
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        IconButton(
                            onClick = { requestPermissionsAndRun(false, onStartVoiceCall) },
                            enabled = call.callStatus == "IDLE",
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("friend_voice_call_btn"),
                        ) {
                            Icon(Icons.Filled.Call, contentDescription = "Voice call")
                        }
                        IconButton(
                            onClick = { requestPermissionsAndRun(true, onStartVideoCall) },
                            enabled = call.callStatus == "IDLE",
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("friend_video_call_btn"),
                        ) {
                            Icon(Icons.Filled.Videocam, contentDescription = "Video call")
                        }
                        when (friendship.privateInviteStatus) {
                            "ACTIVE" -> {
                                Button(
                                    onClick = onEnterPrivateRoom,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.tertiary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("friend_chat_enter_private"),
                                ) {
                                    Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Private")
                                }
                            }
                            "PENDING" -> Unit
                            else -> {
                                Button(
                                    onClick = onInvitePrivateRoom,
                                    enabled = !isBusy,
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("friend_chat_go_private"),
                                ) {
                                    Icon(Icons.Filled.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Go Private")
                                }
                            }
                        }
                    }
                }

                // Private Room Invite Banner
                AnimatedVisibility(visible = friendship.privateInviteStatus == "PENDING") {
                    val isIncoming = friendship.privateInviteByUid != currentUserId
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isIncoming) {
                                        "$partnerName wants to go Private"
                                    } else {
                                        "Private Room invite sent..."
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                Text(
                                    text = if (isIncoming) "Tap Accept to auto-connect" else "Waiting for $partnerName",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (isIncoming) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(
                                        onClick = onAcceptPrivateRoomInvite,
                                        enabled = !isBusy,
                                    ) {
                                        Text("Accept")
                                    }
                                    TextButton(onClick = onDeclinePrivateRoomInvite) {
                                        Text("Decline")
                                    }
                                }
                            } else {
                                TextButton(onClick = onDeclinePrivateRoomInvite) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }
                }

                // Normal Friend Voice / Video Call Banner + Video Preview
                AnimatedVisibility(visible = call.callStatus != "IDLE") {
                    val hasCamPerm = ContextCompat.checkSelfPermission(
                        context, Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                            .border(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f), RoundedCornerShape(20.dp)),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            LiveCallStage(
                                partnerName = partnerName,
                                callStatus = call.callStatus,
                                callType = call.callType,
                                isCaller = isCaller,
                                callerName = call.callerName,
                                cameraOn = call.cameraOn,
                                videoPausedForGame = false,
                                hasCameraPermission = hasCamPerm,
                                localTrack = localVideoTrack,
                                remoteTrack = remoteVideoTrack,
                                eglContext = eglContext,
                                telemetry = telemetry,
                                onFlipCamera = onFlipCamera,
                                onSelectQualityMode = onSelectQualityMode,
                                stageHeightDp = if (call.callType == "VIDEO" || remoteVideoTrack != null || call.cameraOn) 270 else 190,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (call.callStatus == "RINGING" && call.callerUid != currentUserId) {
                                    Button(
                                        onClick = {
                                            requestPermissionsAndRun(call.callType == "VIDEO", onAcceptCall)
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.tertiary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary,
                                        ),
                                    ) {
                                        Icon(Icons.Filled.Call, contentDescription = null)
                                        Spacer(Modifier.size(6.dp))
                                        Text("Answer")
                                    }
                                } else {
                                    IconButton(
                                        onClick = onToggleMute,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .background(
                                                if (myMuted) MaterialTheme.colorScheme.error.copy(alpha = 0.2f)
                                                else MaterialTheme.colorScheme.surfaceContainer,
                                                CircleShape,
                                            ),
                                    ) {
                                        Icon(
                                            imageVector = if (myMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                            contentDescription = "Mute",
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (!call.cameraOn) requestPermissionsAndRun(true, onToggleCamera)
                                            else onToggleCamera()
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .background(
                                                if (call.cameraOn) MaterialTheme.colorScheme.primaryContainer
                                                else MaterialTheme.colorScheme.surfaceContainer,
                                                CircleShape,
                                            ),
                                    ) {
                                        Icon(
                                            imageVector = if (call.cameraOn) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                                            contentDescription = "Camera",
                                        )
                                    }
                                    IconButton(
                                        onClick = onToggleSpeaker,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .background(
                                                if (localSpeakerOn) MaterialTheme.colorScheme.primaryContainer
                                                else MaterialTheme.colorScheme.surfaceContainer,
                                                CircleShape,
                                            ),
                                    ) {
                                        Icon(Icons.Filled.VolumeUp, contentDescription = "Speaker")
                                    }
                                }
                                IconButton(
                                    onClick = onEndCall,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .background(MaterialTheme.colorScheme.error, CircleShape),
                                ) {
                                    Icon(
                                        Icons.Filled.CallEnd,
                                        contentDescription = "End call",
                                        tint = MaterialTheme.colorScheme.onError,
                                    )
                                }
                            }
                        }
                    }
                }

                // Standard Friend Messages (Delete own messages only!)
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (messages.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 40.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Say hello to $partnerName! You can delete your own messages anytime, or tap Go Private for an encrypted room.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        items(messages, key = { it.id }) { msg ->
                            val isMine = msg.senderUid == currentUserId
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (isMine) {
                                    IconButton(
                                        onClick = { onDeleteOwnMessage(msg.id) },
                                        modifier = Modifier
                                            .size(40.dp)
                                            .testTag("delete_own_msg_${msg.id}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = "Delete my message",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(
                                        topStart = 18.dp,
                                        topEnd = 18.dp,
                                        bottomStart = if (isMine) 18.dp else 4.dp,
                                        bottomEnd = if (isMine) 4.dp else 18.dp,
                                    ),
                                    color = if (isMine) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.widthIn(max = 290.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = if (isMine) "You" else msg.senderName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        Text(
                                            text = msg.text,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Message Composer
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text("Message $partnerName...") },
                        singleLine = false,
                        maxLines = 4,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("friend_chat_input"),
                    )
                    IconButton(
                        onClick = {
                            val txt = draft.trim()
                            if (txt.isNotEmpty()) {
                                onSendMessage(txt)
                                draft = ""
                            }
                        },
                        enabled = draft.isNotBlank(),
                        modifier = Modifier
                            .size(50.dp)
                            .background(
                                if (draft.isNotBlank()) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                CircleShape,
                            )
                            .testTag("friend_chat_send"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send message",
                            tint = if (draft.isNotBlank()) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
