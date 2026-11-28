package com.example.ui.room

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.example.data.DecryptedMessage
import com.example.data.MessageType
import com.example.data.PrivateRoom
import com.example.data.UserPresence
import com.example.media.ChatMediaHelper
import com.example.media.ChatMediaLimits
import com.example.media.InAppVideoPlayerDialog
import com.example.media.InlineVoiceNotePlayer
import com.example.media.VoiceNoteRecorder
import com.example.ui.theme.LocalResolvedRoomTheme
import com.example.ui.theme.ResolvedRoomTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun ChatTab(
    room: PrivateRoom,
    currentUserId: String,
    offlineEpochLocked: Boolean,
    messages: List<DecryptedMessage>,
    mediaBytesCache: Map<String, ByteArray>,
    loadingMediaIds: Set<String>,
    partnerPresence: UserPresence?,
    isBusy: Boolean,
    onTypingChanged: (Boolean) -> Unit,
    onSendText: (text: String, replyToId: String, replyPreview: String) -> Unit,
    onSendImageBytes: (bytes: ByteArray, replyToId: String, replyPreview: String) -> Unit,
    onSendVoice: (bytes: ByteArray, durationSec: Int, replyToId: String, replyPreview: String) -> Unit,
    onSendVideo: (bytes: ByteArray, mimeType: String, durationSec: Int, replyToId: String, replyPreview: String) -> Unit,
    onLoadMedia: (DecryptedMessage, ((ByteArray) -> Unit)?) -> Unit,
    onToggleReaction: (DecryptedMessage, String) -> Unit,
    onDeleteSelectedMessages: (List<DecryptedMessage>) -> Unit,
    onShowNotice: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val theme = LocalResolvedRoomTheme.current
    val listState = rememberLazyListState()

    var draft by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<DecryptedMessage?>(null) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var videoPlayerData by remember { mutableStateOf<Triple<String, String, ByteArray>?>(null) }

    var pendingMicAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var isRecordingVoice by remember { mutableStateOf(false) }
    var recordingSec by remember { mutableIntStateOf(0) }
    val voiceRecorder = remember(context) { VoiceNoteRecorder(context) }

    BackHandler(enabled = selectedIds.isNotEmpty()) {
        selectedIds = emptySet()
    }

    DisposableEffect(Unit) {
        onDispose {
            voiceRecorder.stopAndDiscard()
            ChatMediaHelper.clearPrivateRoomMediaCache(context)
            onTypingChanged(false)
        }
    }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(partnerPresence?.typingAtMs, partnerPresence?.typingToId) {
        nowMs = System.currentTimeMillis()
        if (partnerPresence?.typingToId == room.roomCode) {
            while (System.currentTimeMillis() - partnerPresence.typingAtMs < 9000L) {
                delay(1500L)
                nowMs = System.currentTimeMillis()
            }
        }
    }
    val partnerIsTyping = partnerPresence != null &&
        partnerPresence.typingToId == room.roomCode &&
        (nowMs - partnerPresence.typingAtMs) in 0L..8000L
    val partnerName = partnerPresence?.displayName?.trim()?.takeIf { it.isNotBlank() }
        ?: room.partnerNameFor(currentUserId)
        ?: "Partner"

    LaunchedEffect(isRecordingVoice) {
        if (isRecordingVoice) {
            recordingSec = 0
            while (isRecordingVoice && recordingSec < ChatMediaLimits.MAX_DURATION_SEC) {
                delay(1000L)
                recordingSec += 1
            }
            if (isRecordingVoice) {
                isRecordingVoice = false
                voiceRecorder.stopAndRead()
                    .onSuccess { clip ->
                        val rId = replyTarget?.id.orEmpty()
                        val rPrev = replyPreviewLabel(replyTarget)
                        replyTarget = null
                        onSendVoice(clip.bytes, clip.durationSec, rId, rPrev)
                    }
                    .onFailure { onShowNotice(it.localizedMessage ?: "Voice note failed.") }
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingMicAction
        pendingMicAction = null
        if (granted && action != null) {
            action()
        } else if (!granted) {
            onShowNotice("Microphone permission is needed to record voice notes.")
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val compressed = ChatMediaHelper.compressPhotoBytes(context, uri)
                if (compressed != null) {
                    val rId = replyTarget?.id.orEmpty()
                    val rPrev = replyPreviewLabel(replyTarget)
                    replyTarget = null
                    onSendImageBytes(compressed, rId, rPrev)
                } else {
                    onShowNotice("Could not compress selected photo under 220 KB.")
                }
            }
        }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                ChatMediaHelper.prepareShortVideo(context, uri)
                    .onSuccess { clip ->
                        val rId = replyTarget?.id.orEmpty()
                        val rPrev = replyPreviewLabel(replyTarget)
                        replyTarget = null
                        onSendVideo(clip.bytes, clip.mimeType, clip.durationSec, rId, rPrev)
                    }
                    .onFailure { err ->
                        onShowNotice(err.localizedMessage ?: "Video must be max 15s and 5 MB.")
                    }
            }
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty() && selectedIds.isEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val selectedMessages = remember(messages, selectedIds) {
        messages.filter { it.id in selectedIds }
    }

    if (offlineEpochLocked) {
        Box(
            modifier = modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)
                ),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.WifiOff,
                        contentDescription = "Offline verification required",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp),
                    )
                    Text(
                        text = "Offline Security Check",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "This device is currently offline or reading local cache. Reconnect to verify room authorization and Epoch #${room.epoch} before viewing private history.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        return
    }

    Column(modifier = modifier.fillMaxSize().background(Color.Transparent)) {
        // Contextual Long-Press Action Bar (Reactions, Reply, Delete ONLY — NO Download inside Private Room!)
        if (selectedMessages.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                modifier = Modifier.fillMaxWidth().testTag("private_selection_bar"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { selectedIds = emptySet() }) {
                            Icon(Icons.Filled.Close, contentDescription = "Cancel selection")
                        }
                        Text(
                            text = "${selectedMessages.size}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        if (selectedMessages.size == 1) {
                            val single = selectedMessages.first()
                            ChatMediaLimits.QUICK_REACTIONS.forEach { emoji ->
                                Surface(
                                    shape = CircleShape,
                                    color = Color.Transparent,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable {
                                            onToggleReaction(single, emoji)
                                            selectedIds = emptySet()
                                        },
                                ) {
                                    Text(
                                        text = emoji,
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    replyTarget = single
                                    selectedIds = emptySet()
                                },
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("private_reply_selected_button"),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = "Reply to message")
                            }
                        }

                        IconButton(
                            onClick = {
                                val toDelete = selectedMessages
                                selectedIds = emptySet()
                                onDeleteSelectedMessages(toDelete)
                            },
                            enabled = !isBusy,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("private_delete_selected_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Delete selected private messages",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.Transparent),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = theme.surfaceContainer.copy(alpha = 0.80f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = "End-to-end encrypted",
                            tint = theme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "AES-256-GCM encrypted • Epoch #${room.epoch}. Long-press any message to react, reply, or delete. No downloads allowed here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (messages.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = theme.surfaceContainer.copy(alpha = 0.72f),
                        ) {
                            Text(
                                text = "Your private conversation starts here.\nSend an encrypted note, voice, photo, or short video.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = theme.onSurface,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                            )
                        }
                    }
                }
            }

            items(messages, key = { it.id }) { msg ->
                val isMine = msg.senderUid == currentUserId
                val isSelected = msg.id in selectedIds
                PrivateMessageBubble(
                    message = msg,
                    isMine = isMine,
                    isSelected = isSelected,
                    theme = theme,
                    cachedMediaBytes = msg.mediaId.takeIf { it.isNotBlank() }?.let { mediaBytesCache[it] },
                    isMediaLoading = msg.mediaId.isNotBlank() && msg.mediaId in loadingMediaIds,
                    onClick = {
                        if (selectedIds.isNotEmpty()) {
                            selectedIds = if (isSelected) selectedIds - msg.id else selectedIds + msg.id
                        }
                    },
                    onLongPress = {
                        selectedIds = if (isSelected) selectedIds - msg.id else selectedIds + msg.id
                    },
                    onImageClick = { bmp ->
                        if (selectedIds.isNotEmpty()) {
                            selectedIds = if (isSelected) selectedIds - msg.id else selectedIds + msg.id
                        } else {
                            previewBitmap = bmp
                        }
                    },
                    onLoadVoice = { onLoadMedia(msg, null) },
                    onPlayVideo = {
                        if (selectedIds.isNotEmpty()) {
                            selectedIds = if (isSelected) selectedIds - msg.id else selectedIds + msg.id
                        } else {
                            onLoadMedia(msg) { bytes ->
                                videoPlayerData = Triple(msg.mediaId, "Private Video (${msg.durationSec.coerceAtLeast(1)}s)", bytes)
                            }
                        }
                    },
                    onReactionTap = { emoji -> onToggleReaction(msg, emoji) },
                )
            }
        }

        if (partnerIsTyping) {
            Surface(
                color = theme.surfaceContainer.copy(alpha = 0.85f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.padding(start = 16.dp, bottom = 6.dp),
            ) {
                Text(
                    text = "$partnerName is typing...",
                    style = MaterialTheme.typography.labelMedium,
                    color = theme.primary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }

        if (replyTarget != null) {
            Surface(
                color = theme.surfaceContainerHigh.copy(alpha = 0.94f),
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
                            text = "Replying to ${replyTarget?.senderName ?: ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = replyPreviewLabel(replyTarget),
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onSurfaceVariant,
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

        Surface(
            color = theme.inputBarColor.copy(alpha = 0.94f),
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (isRecordingVoice) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .background(MaterialTheme.colorScheme.error, CircleShape)
                        )
                        Text(
                            text = "Recording private voice... ${recordingSec}s / ${ChatMediaLimits.MAX_DURATION_SEC}s",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IconButton(
                            onClick = {
                                isRecordingVoice = false
                                voiceRecorder.stopAndDiscard()
                            },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Discard voice", tint = MaterialTheme.colorScheme.error)
                        }
                        IconButton(
                            onClick = {
                                isRecordingVoice = false
                                voiceRecorder.stopAndRead()
                                    .onSuccess { clip ->
                                        val rId = replyTarget?.id.orEmpty()
                                        val rPrev = replyPreviewLabel(replyTarget)
                                        replyTarget = null
                                        onSendVoice(clip.bytes, clip.durationSec, rId, rPrev)
                                    }
                                    .onFailure { onShowNotice(it.localizedMessage ?: "Voice note failed.") }
                            },
                            modifier = Modifier
                                .size(46.dp)
                                .background(theme.primary, CircleShape),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send private voice note",
                                tint = theme.onPrimary,
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = !isBusy,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("pick_private_photo_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PhotoLibrary,
                            contentDescription = "Share private photo",
                            tint = theme.primary,
                        )
                    }

                    IconButton(
                        onClick = {
                            videoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                            )
                        },
                        enabled = !isBusy,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("pick_private_video_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VideoFile,
                            contentDescription = "Share short private video (max 15s, 5MB)",
                            tint = theme.secondary,
                        )
                    }

                    OutlinedTextField(
                        value = draft,
                        onValueChange = {
                            draft = it
                            onTypingChanged(it.isNotBlank())
                        },
                        placeholder = { Text("Encrypted message...") },
                        maxLines = 4,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_message_input"),
                    )

                    if (draft.isBlank()) {
                        IconButton(
                            onClick = {
                                val startRec: () -> Unit = {
                                    voiceRecorder.start()
                                        .onSuccess { isRecordingVoice = true }
                                        .onFailure { onShowNotice(it.localizedMessage ?: "Mic unavailable.") }
                                }
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                    startRec()
                                } else {
                                    pendingMicAction = startRec
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            enabled = !isBusy,
                            modifier = Modifier
                                .size(48.dp)
                                .background(theme.primary, CircleShape)
                                .testTag("private_record_voice_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Mic,
                                contentDescription = "Record private voice note (max 15s)",
                                tint = theme.onPrimary,
                            )
                        }
                    } else {
                        IconButton(
                            onClick = {
                                val txt = draft
                                val rId = replyTarget?.id.orEmpty()
                                val rPrev = replyPreviewLabel(replyTarget)
                                draft = ""
                                replyTarget = null
                                onTypingChanged(false)
                                onSendText(txt, rId, rPrev)
                            },
                            enabled = !isBusy,
                            modifier = Modifier
                                .size(48.dp)
                                .background(theme.primary, CircleShape)
                                .testTag("send_message_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send encrypted message",
                                tint = theme.onPrimary,
                            )
                        }
                    }
                }
            }
        }
    }

    previewBitmap?.let { bmp ->
        Dialog(onDismissRequest = { previewBitmap = null }) {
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
                        Text(
                            text = "Private Photo (In-App Only)",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        IconButton(onClick = { previewBitmap = null }) {
                            Icon(Icons.Filled.Close, contentDescription = "Close preview")
                        }
                    }
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Encrypted private photo preview",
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
            isPrivateRoom = true,
            onDismiss = { videoPlayerData = null },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PrivateMessageBubble(
    message: DecryptedMessage,
    isMine: Boolean,
    isSelected: Boolean,
    theme: ResolvedRoomTheme,
    cachedMediaBytes: ByteArray?,
    isMediaLoading: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onImageClick: (Bitmap) -> Unit,
    onLoadVoice: () -> Unit,
    onPlayVideo: () -> Unit,
    onReactionTap: (String) -> Unit,
) {
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val timeText = message.createdAt?.toDate()?.let { timeFormat.format(it) } ?: "Sending"

    val decodedBitmap = remember(message.id, message.imageBytes) {
        message.imageBytes?.let { bytes ->
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
    }

    val bubbleBg = if (isMine) theme.myBubbleColor else theme.partnerBubbleColor
    val bubbleText = if (isMine) theme.myTextColor else theme.partnerTextColor

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isSelected) Modifier.background(theme.primary.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
                else Modifier
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongPress,
            )
            .padding(horizontal = 2.dp, vertical = 1.dp),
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
                .widthIn(max = 296.dp)
                .then(
                    if (isSelected) Modifier.border(2.dp, theme.primary, RoundedCornerShape(18.dp))
                    else Modifier
                ),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (!isMine) {
                    Text(
                        text = message.senderName,
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.primary,
                    )
                }

                if (message.replyPreview.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = bubbleText.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = message.replyPreview,
                            style = MaterialTheme.typography.bodySmall,
                            color = bubbleText.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        )
                    }
                }

                when (message.type) {
                    MessageType.IMAGE -> {
                        if (decodedBitmap != null) {
                            Image(
                                bitmap = decodedBitmap.asImageBitmap(),
                                contentDescription = "Private encrypted photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .combinedClickable(
                                        onClick = { onImageClick(decodedBitmap) },
                                        onLongClick = onLongPress,
                                    ),
                            )
                        } else {
                            Text(message.textContent, style = MaterialTheme.typography.bodyMedium, color = bubbleText)
                        }
                    }

                    MessageType.VOICE -> {
                        InlineVoiceNotePlayer(
                            mediaId = message.mediaId,
                            durationSec = message.durationSec,
                            cachedBytes = cachedMediaBytes,
                            isLoading = isMediaLoading,
                            textColor = bubbleText,
                            accentColor = theme.primary,
                            isPrivateRoom = true,
                            onRequestLoad = onLoadVoice,
                        )
                    }

                    MessageType.VIDEO -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = bubbleText.copy(alpha = 0.12f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .combinedClickable(
                                    onClick = onPlayVideo,
                                    onLongClick = onLongPress,
                                ),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (isMediaLoading) {
                                    CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.dp, color = theme.primary)
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.PlayCircleFilled,
                                        contentDescription = "Play private video",
                                        tint = theme.primary,
                                        modifier = Modifier.size(34.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Private Video (${message.durationSec.coerceAtLeast(1)}s)",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = bubbleText,
                                    )
                                    Text(
                                        text = if (cachedMediaBytes != null) "Encrypted • Ready to play" else "Tap to decrypt & watch",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = bubbleText.copy(alpha = 0.78f),
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        Text(
                            text = message.textContent,
                            style = MaterialTheme.typography.bodyLarge,
                            color = bubbleText,
                        )
                    }
                }

                Spacer(Modifier.height(1.dp))
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = bubbleText.copy(alpha = 0.72f),
                    modifier = Modifier.align(Alignment.End),
                )
            }
        }

        if (message.reactions.isNotEmpty()) {
            val grouped = message.reactions.values.groupingBy { it }.eachCount()
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp),
            ) {
                grouped.forEach { (emoji, count) ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = theme.surfaceContainerHigh.copy(alpha = 0.92f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onReactionTap(emoji) },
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

private fun replyPreviewLabel(msg: DecryptedMessage?): String {
    if (msg == null) return ""
    return when (msg.type) {
        MessageType.IMAGE -> "Photo"
        MessageType.VOICE -> "Voice (${msg.durationSec.coerceAtLeast(1)}s)"
        MessageType.VIDEO -> "Video (${msg.durationSec.coerceAtLeast(1)}s)"
        else -> msg.textContent.take(120)
    }
}
