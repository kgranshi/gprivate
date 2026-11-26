package com.example.ui.friends

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.example.data.FriendMessage
import com.example.data.Friendship
import com.example.data.UserPresence
import com.example.media.CallQualityMode
import com.example.media.ChatMediaHelper
import com.example.media.ChatMediaLimits
import com.example.media.InAppVideoPlayerDialog
import com.example.media.InlineVoiceNotePlayer
import com.example.media.VoiceNoteRecorder
import com.example.media.WebRtcTelemetryState
import com.example.ui.call.LiveCallStage
import com.example.ui.room.RoomThemeBackdrop
import com.example.ui.theme.LocalResolvedRoomTheme
import com.example.ui.theme.ResolvedRoomTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.webrtc.EglBase
import org.webrtc.VideoTrack
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun FriendChatScreen(
    friendship: Friendship,
    partnerPresence: UserPresence?,
    messages: List<FriendMessage>,
    mediaBytesCache: Map<String, ByteArray>,
    loadingMediaIds: Set<String>,
    currentUserId: String,
    isCurrentUserAdmin: Boolean,
    ageVerified18Plus: Boolean,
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
    onTypingChanged: (Boolean) -> Unit,
    onSendMessage: (text: String, replyToId: String, replyPreview: String) -> Unit,
    onSendImage: (bytes: ByteArray, replyToId: String, replyPreview: String) -> Unit,
    onSendVoice: (bytes: ByteArray, durationSec: Int, replyToId: String, replyPreview: String) -> Unit,
    onSendVideo: (bytes: ByteArray, mimeType: String, durationSec: Int, replyToId: String, replyPreview: String) -> Unit,
    onLoadMedia: (FriendMessage, ((ByteArray) -> Unit)?) -> Unit,
    onToggleReaction: (FriendMessage, String) -> Unit,
    onDeleteSelectedMessages: (List<FriendMessage>) -> Unit,
    onReportUser: (reason: String, details: String) -> Unit,
    onPostLocalBanner: (String) -> Unit,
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
    val resolvedTheme = LocalResolvedRoomTheme.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    val textOnlySupportChat = friendship.isAdminSupport && !isCurrentUserAdmin
    val canUsePrivateRoom = !friendship.isAdminSupport && ageVerified18Plus

    var draft by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<FriendMessage?>(null) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var previewImage by remember { mutableStateOf<Pair<FriendMessage, Bitmap>?>(null) }
    var videoPlayerData by remember { mutableStateOf<Triple<String, String, ByteArray>?>(null) }
    var showReportDialog by remember { mutableStateOf(false) }

    var pendingCallAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingMicAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var isRecordingVoice by remember { mutableStateOf(false) }
    var recordingSec by remember { mutableIntStateOf(0) }
    val voiceRecorder = remember(context) { VoiceNoteRecorder(context) }

    BackHandler {
        if (selectedIds.isNotEmpty()) {
            selectedIds = emptySet()
        } else {
            onBack()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            voiceRecorder.stopAndDiscard()
            onTypingChanged(false)
        }
    }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(partnerPresence?.typingAtMs) {
        nowMs = System.currentTimeMillis()
        if (partnerPresence != null && partnerPresence.typingToId == friendship.id) {
            delay(8_500L)
            nowMs = System.currentTimeMillis()
        }
    }

    val isPartnerTyping = partnerPresence != null &&
        partnerPresence.typingToId == friendship.id &&
        (nowMs - partnerPresence.typingAtMs) in 0L..8_000L

    val partnerName = if (friendship.isAdminSupport && !isCurrentUserAdmin) {
        "G"
    } else {
        friendship.partnerNameFor(currentUserId)
    }
    val isOnline = isPresenceOnline(partnerPresence)
    val isBusyInPrivate = isOnline && partnerPresence?.activityStatus == "PRIVATE"
    val presenceLabel = formatPresenceText(partnerPresence)
    val call = friendship.call
    val isCaller = call.callerUid == currentUserId
    val myMuted = if (isCaller) call.callerMuted else call.calleeMuted

    val callPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val audioOk = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (audioOk) {
            pendingCallAction?.invoke()
        }
        pendingCallAction = null
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingMicAction?.invoke()
        } else {
            onPostLocalBanner("Microphone permission is needed for voice notes.")
        }
        pendingMicAction = null
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val compressed = ChatMediaHelper.compressPhotoBytes(context, uri)
                if (compressed != null) {
                    val reply = replyTarget
                    onSendImage(compressed, reply?.id.orEmpty(), reply?.text.orEmpty())
                    replyTarget = null
                } else {
                    onPostLocalBanner("Could not compress selected image.")
                }
            }
        }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val prep = ChatMediaHelper.prepareShortVideo(context, uri)
                prep.onSuccess { clip ->
                    val reply = replyTarget
                    onSendVideo(clip.bytes, clip.mimeType, clip.durationSec, reply?.id.orEmpty(), reply?.text.orEmpty())
                    replyTarget = null
                }.onFailure { err ->
                    onPostLocalBanner(err.localizedMessage ?: "Video must be <= 15s and <= 5 MB.")
                }
            }
        }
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
            callPermissionLauncher.launch(needed.toTypedArray())
        }
    }

    fun startVoiceRecording() {
        val startFn: () -> Unit = {
            voiceRecorder.start()
                .onSuccess {
                    recordingSec = 0
                    isRecordingVoice = true
                }
                .onFailure { err ->
                    onPostLocalBanner(err.localizedMessage ?: "Could not start recording.")
                }
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startFn()
        } else {
            pendingMicAction = startFn
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun finishAndSendVoiceRecording() {
        isRecordingVoice = false
        voiceRecorder.stopAndRead()
            .onSuccess { clip ->
                val reply = replyTarget
                onSendVoice(clip.bytes, clip.durationSec, reply?.id.orEmpty(), reply?.text.orEmpty())
                replyTarget = null
            }
            .onFailure { err ->
                onPostLocalBanner(err.localizedMessage ?: "Voice note discarded.")
            }
    }

    LaunchedEffect(isRecordingVoice) {
        if (isRecordingVoice) {
            while (isRecordingVoice && recordingSec < ChatMediaLimits.MAX_DURATION_SEC) {
                delay(1000L)
                recordingSec++
                if (recordingSec >= ChatMediaLimits.MAX_DURATION_SEC && isRecordingVoice) {
                    finishAndSendVoiceRecording()
                }
            }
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

    // Keep selection clean if messages are removed
    LaunchedEffect(messages) {
        val existingIds = messages.map { it.id }.toSet()
        if (selectedIds.any { it !in existingIds }) {
            selectedIds = selectedIds.intersect(existingIds)
        }
    }

    fun downloadFriendMedia(msg: FriendMessage) {
        onLoadMedia(msg) { bytes ->
            scope.launch {
                val ext = when (msg.messageType) {
                    "IMAGE" -> "jpg"
                    "VOICE" -> "m4a"
                    "VIDEO" -> "mp4"
                    else -> "bin"
                }
                val mime = msg.mimeType.ifBlank {
                    when (msg.messageType) {
                        "IMAGE" -> "image/jpeg"
                        "VOICE" -> "audio/mp4"
                        "VIDEO" -> "video/mp4"
                        else -> "application/octet-stream"
                    }
                }
                val fileName = "GChat_${msg.mediaId.ifBlank { msg.id }}.$ext"
                ChatMediaHelper.saveToDeviceDownloads(context, fileName, mime, bytes)
                    .onSuccess { msgOk -> onPostLocalBanner(msgOk) }
                    .onFailure { err -> onPostLocalBanner(err.localizedMessage ?: "Download failed.") }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        RoomThemeBackdrop(
            theme = resolvedTheme,
            modifier = Modifier.fillMaxSize(),
        )

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.navigationBars,
            containerColor = Color.Transparent,
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .statusBarsPadding()
                    .imePadding(),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                // Top Bar OR Long-Press Selection Bar
                val selectedMessages = messages.filter { it.id in selectedIds }
                if (selectedMessages.isNotEmpty()) {
                    val singleMsg = selectedMessages.singleOrNull()
                    val ownSelected = selectedMessages.filter { it.senderUid == currentUserId }
                    val canDownloadSingle = singleMsg != null &&
                        singleMsg.messageType in listOf("IMAGE", "VOICE", "VIDEO") &&
                        singleMsg.mediaId.isNotBlank()

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 4.dp,
                        modifier = Modifier.fillMaxWidth().testTag("friend_selection_bar"),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { selectedIds = emptySet() },
                                        modifier = Modifier.minimumInteractiveComponentSize(),
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = "Cancel selection")
                                    }
                                    Text(
                                        text = "${selectedMessages.size} selected",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (singleMsg != null) {
                                        IconButton(
                                            onClick = {
                                                replyTarget = singleMsg
                                                selectedIds = emptySet()
                                            },
                                            modifier = Modifier.minimumInteractiveComponentSize().testTag("friend_sel_reply"),
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = "Reply")
                                        }
                                    }
                                    if (canDownloadSingle && singleMsg != null) {
                                        IconButton(
                                            onClick = {
                                                downloadFriendMedia(singleMsg)
                                                selectedIds = emptySet()
                                            },
                                            modifier = Modifier.minimumInteractiveComponentSize().testTag("friend_sel_download"),
                                        ) {
                                            Icon(Icons.Filled.Download, contentDescription = "Download media")
                                        }
                                    }
                                    if (ownSelected.isNotEmpty()) {
                                        IconButton(
                                            onClick = {
                                                onDeleteSelectedMessages(ownSelected)
                                                selectedIds = emptySet()
                                            },
                                            modifier = Modifier.minimumInteractiveComponentSize().testTag("friend_sel_delete"),
                                        ) {
                                            Icon(
                                                Icons.Filled.DeleteOutline,
                                                contentDescription = "Delete selected",
                                                tint = MaterialTheme.colorScheme.error,
                                            )
                                        }
                                    }
                                }
                            }
                            if (singleMsg != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    ChatMediaLimits.QUICK_REACTIONS.forEach { emoji ->
                                        Surface(
                                            shape = CircleShape,
                                            color = if (singleMsg.reactions[currentUserId] == emoji) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainer
                                            },
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .clickable {
                                                    onToggleReaction(singleMsg, emoji)
                                                    selectedIds = emptySet()
                                                },
                                        ) {
                                            Text(
                                                text = emoji,
                                                style = MaterialTheme.typography.titleMedium,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.84f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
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
                                UserAvatarCircle(
                                    avatarBase64 = partnerPresence?.avatarBase64.orEmpty(),
                                    displayName = partnerName,
                                    size = 36.dp,
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = partnerName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (!partnerPresence?.mood.isNullOrBlank()) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                            ) {
                                                Text(
                                                    text = partnerPresence?.mood.orEmpty(),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .background(
                                                    when {
                                                        isBusyInPrivate -> Color(0xFFF59E0B)
                                                        isOnline -> Color(0xFF34D399)
                                                        else -> Color.Gray
                                                    },
                                                    CircleShape,
                                                )
                                        )
                                        Text(
                                            text = when {
                                                isPartnerTyping -> "typing..."
                                                textOnlySupportChat -> "Admin Support • Text only"
                                                else -> presenceLabel
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = when {
                                                isPartnerTyping -> resolvedTheme.primary
                                                isBusyInPrivate -> Color(0xFFF59E0B)
                                                isOnline -> Color(0xFF34D399)
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                    }
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                if (!textOnlySupportChat) {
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
                                }
                                if (!friendship.isAdminSupport) {
                                    IconButton(
                                        onClick = { showReportDialog = true },
                                        modifier = Modifier.minimumInteractiveComponentSize().testTag("friend_report_user_btn"),
                                    ) {
                                        Icon(
                                            Icons.Filled.Flag,
                                            contentDescription = "Report user",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (canUsePrivateRoom) {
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
                        }
                    }
                }

                // Private Room Invite Banner (18+ only)
                AnimatedVisibility(visible = canUsePrivateRoom && friendship.privateInviteStatus == "PENDING") {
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
                                    text = if (isIncoming) "$partnerName wants to go Private" else "Private Room invite sent...",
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
                                    Button(onClick = onAcceptPrivateRoomInvite, enabled = !isBusy) {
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

                // Normal Friend Voice / Video Call Banner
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
                                        onClick = { requestPermissionsAndRun(call.callType == "VIDEO", onAcceptCall) },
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

                // Messages List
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
                                    text = "Say hello to $partnerName! Long-press any message to react, reply, download media, or select-delete your messages.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        items(messages, key = { it.id }) { msg ->
                            val isMine = msg.senderUid == currentUserId
                            val isSelected = msg.id in selectedIds
                            FriendMessageBubble(
                                msg = msg,
                                isMine = isMine,
                                isSelected = isSelected,
                                resolvedTheme = resolvedTheme,
                                cachedBytes = mediaBytesCache[msg.mediaId],
                                isMediaLoading = msg.mediaId in loadingMediaIds,
                                onToggleSelection = {
                                    selectedIds = if (isSelected) selectedIds - msg.id else selectedIds + msg.id
                                },
                                onSelectOnly = {
                                    selectedIds = setOf(msg.id)
                                },
                                hasActiveSelection = selectedIds.isNotEmpty(),
                                onLoadMedia = { onLoadMedia(msg, null) },
                                onOpenImage = { bmp -> previewImage = msg to bmp },
                                onPlayVideo = {
                                    onLoadMedia(msg) { bytes ->
                                        videoPlayerData = Triple(
                                            msg.mediaId,
                                            "Video Clip (${msg.durationSec.coerceAtLeast(1)}s)",
                                            bytes,
                                        )
                                    }
                                },
                                onToggleReaction = { emoji -> onToggleReaction(msg, emoji) },
                            )
                        }
                    }
                }

                // Reply Preview Bar
                AnimatedVisibility(visible = replyTarget != null) {
                    val reply = replyTarget
                    if (reply != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Replying to ${if (reply.senderUid == currentUserId) "You" else reply.senderName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = reply.text,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(onClick = { replyTarget = null }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Cancel reply")
                                }
                            }
                        }
                    }
                }

                // Composer OR Voice Recorder Bar
                if (isRecordingVoice) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    Icons.Filled.Mic,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                                Text(
                                    text = "Recording 0:%02d / 0:%02d".format(recordingSec, ChatMediaLimits.MAX_DURATION_SEC),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = {
                                    isRecordingVoice = false
                                    voiceRecorder.stopAndDiscard()
                                }) {
                                    Text("Cancel")
                                }
                                Button(
                                    onClick = { finishAndSendVoiceRecording() },
                                    modifier = Modifier.testTag("friend_send_voice_btn"),
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Send")
                                }
                            }
                        }
                    }
                } else {
                    Surface(
                        color = resolvedTheme.inputBarColor.copy(alpha = 0.94f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (textOnlySupportChat) {
                                Text(
                                    text = "Admin Support (G) • Text messages only",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = resolvedTheme.primary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (!textOnlySupportChat) {
                                    IconButton(
                                        onClick = {
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        enabled = !isBusy,
                                        modifier = Modifier.minimumInteractiveComponentSize().testTag("friend_pick_photo_btn"),
                                    ) {
                                        Icon(
                                            Icons.Filled.PhotoLibrary,
                                            contentDescription = "Send photo",
                                            tint = resolvedTheme.primary,
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            videoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                            )
                                        },
                                        enabled = !isBusy,
                                        modifier = Modifier.minimumInteractiveComponentSize().testTag("friend_pick_video_btn"),
                                    ) {
                                        Icon(
                                            Icons.Filled.VideoFile,
                                            contentDescription = "Send short video (max 15s, 5MB)",
                                            tint = resolvedTheme.secondary,
                                        )
                                    }
                                }
                                OutlinedTextField(
                                    value = draft,
                                    onValueChange = {
                                        draft = it
                                        onTypingChanged(it.isNotBlank())
                                    },
                                    placeholder = { Text("Message $partnerName...") },
                                    singleLine = false,
                                    maxLines = 4,
                                    shape = RoundedCornerShape(22.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("friend_chat_input"),
                                )
                                if (draft.isBlank() && !textOnlySupportChat) {
                                    IconButton(
                                        onClick = { startVoiceRecording() },
                                        enabled = !isBusy,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
                                            .testTag("friend_record_voice_btn"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Mic,
                                            contentDescription = "Record voice note (max 15s)",
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                    }
                                } else {
                                    IconButton(
                                        onClick = {
                                            val txt = draft.trim()
                                            if (txt.isNotEmpty()) {
                                                val reply = replyTarget
                                                onSendMessage(txt, reply?.id.orEmpty(), reply?.text.orEmpty())
                                                draft = ""
                                                replyTarget = null
                                                onTypingChanged(false)
                                            }
                                        },
                                        enabled = draft.isNotBlank() && !isBusy,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .background(
                                                if (draft.isNotBlank()) resolvedTheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                                CircleShape,
                                            )
                                            .testTag("friend_chat_send"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Send,
                                            contentDescription = "Send message",
                                            tint = if (draft.isNotBlank()) resolvedTheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }

    previewImage?.let { (msg, bmp) ->
        Dialog(onDismissRequest = { previewImage = null }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Shared Photo", style = MaterialTheme.typography.titleMedium)
                        Row {
                            IconButton(onClick = { downloadFriendMedia(msg) }) {
                                Icon(Icons.Filled.Download, contentDescription = "Save to Downloads")
                            }
                            IconButton(onClick = { previewImage = null }) {
                                Icon(Icons.Filled.Close, contentDescription = "Close preview")
                            }
                        }
                    }
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Photo preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .clip(RoundedCornerShape(14.dp)),
                    )
                }
            }
        }
    }

    videoPlayerData?.let { (mediaId, title, bytes) ->
        InAppVideoPlayerDialog(
            title = title,
            mediaId = mediaId,
            bytes = bytes,
            isPrivateRoom = false,
            onDismiss = { videoPlayerData = null },
        )
    }

    if (showReportDialog) {
        var selectedReason by remember { mutableStateOf("Spam") }
        var details by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showReportDialog = false },
            icon = { Icon(Icons.Filled.Flag, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Report $partnerName") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Reports go directly to the app Admin for review.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("Spam", "Harassment", "Inappropriate Content", "Fake Account").forEach { reason ->
                            FilterChip(
                                selected = selectedReason == reason,
                                onClick = { selectedReason = reason },
                                label = { Text(reason) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = details,
                        onValueChange = { details = it.take(300) },
                        label = { Text("Extra details (optional)") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onReportUser(selectedReason, details)
                        showReportDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text("Submit Report")
                }
            },
            dismissButton = {
                TextButton(onClick = { showReportDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FriendMessageBubble(
    msg: FriendMessage,
    isMine: Boolean,
    isSelected: Boolean,
    resolvedTheme: ResolvedRoomTheme,
    cachedBytes: ByteArray?,
    isMediaLoading: Boolean,
    hasActiveSelection: Boolean,
    onToggleSelection: () -> Unit,
    onSelectOnly: () -> Unit,
    onLoadMedia: () -> Unit,
    onOpenImage: (Bitmap) -> Unit,
    onPlayVideo: () -> Unit,
    onToggleReaction: (String) -> Unit,
) {
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val timeText = msg.createdAt?.toDate()?.let { timeFormat.format(it) } ?: "Sending"

    if (msg.messageType == "IMAGE" && msg.mediaId.isNotBlank() && cachedBytes == null && !isMediaLoading) {
        LaunchedEffect(msg.id, msg.mediaId) {
            onLoadMedia()
        }
    }

    val decodedBitmap = remember(msg.id, cachedBytes) {
        if (msg.messageType == "IMAGE" && cachedBytes != null) {
            BitmapFactory.decodeByteArray(cachedBytes, 0, cachedBytes.size)
        } else null
    }

    val bubbleBg = when {
        isSelected -> MaterialTheme.colorScheme.secondaryContainer
        isMine -> resolvedTheme.myBubbleColor
        else -> resolvedTheme.partnerBubbleColor
    }
    val bubbleText = when {
        isSelected -> MaterialTheme.colorScheme.onSecondaryContainer
        isMine -> resolvedTheme.myTextColor
        else -> resolvedTheme.partnerTextColor
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isMine) 18.dp else 4.dp,
                bottomEnd = if (isMine) 4.dp else 18.dp,
            ),
            color = bubbleBg,
            modifier = Modifier
                .widthIn(max = 295.dp)
                .then(
                    if (isSelected) {
                        Modifier.border(
                            2.dp,
                            MaterialTheme.colorScheme.primary,
                            RoundedCornerShape(
                                topStart = 18.dp,
                                topEnd = 18.dp,
                                bottomStart = if (isMine) 18.dp else 4.dp,
                                bottomEnd = if (isMine) 4.dp else 18.dp,
                            ),
                        )
                    } else Modifier
                )
                .combinedClickable(
                    onClick = {
                        if (hasActiveSelection) {
                            onToggleSelection()
                        } else if (msg.messageType == "IMAGE" && decodedBitmap != null) {
                            onOpenImage(decodedBitmap)
                        } else if (msg.messageType == "VIDEO") {
                            onPlayVideo()
                        }
                    },
                    onLongClick = {
                        if (hasActiveSelection) onToggleSelection() else onSelectOnly()
                    },
                )
                .testTag("friend_msg_bubble_${msg.id}"),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!isMine) {
                    Text(
                        text = msg.senderName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                if (msg.replyPreview.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "↪ ${msg.replyPreview}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }

                when (msg.messageType) {
                    "IMAGE" -> {
                        if (decodedBitmap != null) {
                            Image(
                                bitmap = decodedBitmap.asImageBitmap(),
                                contentDescription = "Shared photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                                    .clip(RoundedCornerShape(12.dp)),
                            )
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(vertical = 8.dp),
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text("Loading photo...", style = MaterialTheme.typography.bodyMedium, color = bubbleText)
                            }
                        }
                    }

                    "VOICE" -> {
                        InlineVoiceNotePlayer(
                            mediaId = msg.mediaId,
                            durationSec = msg.durationSec,
                            cachedBytes = cachedBytes,
                            isLoading = isMediaLoading,
                            textColor = bubbleText,
                            accentColor = resolvedTheme.primary,
                            isPrivateRoom = false,
                            onRequestLoad = onLoadMedia,
                        )
                    }

                    "VIDEO" -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.Black.copy(alpha = 0.28f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (isMediaLoading) {
                                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.PlayCircleFilled,
                                        contentDescription = "Play video",
                                        tint = resolvedTheme.primary,
                                        modifier = Modifier.size(34.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Video Clip • ${msg.durationSec.coerceAtLeast(1)}s",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = bubbleText,
                                    )
                                    Text(
                                        text = if (isMediaLoading) "Loading clip..." else "Tap to play • Long-press to download",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = bubbleText.copy(alpha = 0.8f),
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        Text(
                            text = msg.text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = bubbleText,
                        )
                    }
                }

                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = bubbleText.copy(alpha = 0.72f),
                    modifier = Modifier.align(Alignment.End),
                )
            }
        }

        if (msg.reactions.isNotEmpty()) {
            val grouped = msg.reactions.values.groupingBy { it }.eachCount()
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(top = 3.dp, start = 4.dp, end = 4.dp),
            ) {
                grouped.forEach { (emoji, count) ->
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onToggleReaction(emoji) },
                    ) {
                        Text(
                            text = if (count > 1) "$emoji $count" else emoji,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
    }
}
