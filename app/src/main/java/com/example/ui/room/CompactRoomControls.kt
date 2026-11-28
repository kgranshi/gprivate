package com.example.ui.room

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CallState
import com.example.data.MusicState
import com.example.data.PrivateRoom
import com.example.data.UserPresence
import kotlinx.coroutines.delay

@Composable
fun UnifiedRoomHeader(
    room: PrivateRoom,
    currentUserId: String,
    offlineEpochLocked: Boolean,
    partnerPresence: UserPresence? = null,
    onRoomCodeCopied: () -> Unit,
    onRequestExitPrivate: () -> Unit,
) {
    val context = LocalContext.current
    val partnerName = partnerPresence?.displayName?.trim()?.takeIf { it.isNotBlank() }
        ?: room.partnerNameFor(currentUserId)

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(partnerPresence?.typingAtMs, partnerPresence?.typingToId) {
        nowMs = System.currentTimeMillis()
        if (partnerPresence?.typingToId == room.roomCode) {
            while (System.currentTimeMillis() - (partnerPresence.typingAtMs) < 9000L) {
                delay(1500L)
                nowMs = System.currentTimeMillis()
            }
        }
    }
    val partnerIsTyping = partnerPresence != null &&
        partnerPresence.typingToId == room.roomCode &&
        (nowMs - partnerPresence.typingAtMs) in 0L..8000L
    val partnerMood = partnerPresence?.mood?.trim().orEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(
                    onClick = onRequestExitPrivate,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("header_exit_private"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                        contentDescription = "Exit Private Room",
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = room.roomName,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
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
                                    if (partnerName != null) MaterialTheme.colorScheme.tertiary
                                    else MaterialTheme.colorScheme.primary,
                                    CircleShape,
                                )
                        )
                        val subtitleText = when {
                            partnerIsTyping -> "${partnerName ?: "Partner"} is typing..."
                            partnerName != null && partnerMood.isNotBlank() -> "$partnerName • $partnerMood"
                            partnerName != null -> "Shared with $partnerName"
                            else -> "Waiting for partner to join"
                        }
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (partnerIsTyping) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Room ID", room.roomCode))
                            onRoomCodeCopied()
                        }
                        .testTag("copy_room_code_chip"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = room.roomCode,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = "Copy room ID",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = if (offlineEpochLocked) Icons.Filled.WifiOff else Icons.Filled.Lock,
                            contentDescription = "Encryption epoch",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = "E${room.epoch}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CompactCallStrip(
    call: CallState,
    currentUserId: String,
    isCaller: Boolean,
    onAcceptCall: () -> Unit,
    onEndCall: () -> Unit,
    onToggleMute: () -> Unit,
    onOpenCallTab: () -> Unit,
) {
    AnimatedVisibility(visible = call.callStatus != "IDLE") {
        var elapsedSec by remember(call.startedEpochMillis, call.callStatus) { mutableLongStateOf(0L) }
        LaunchedEffect(call.callStatus, call.startedEpochMillis) {
            if (call.callStatus == "ACTIVE" && call.startedEpochMillis > 0L) {
                while (true) {
                    elapsedSec = ((System.currentTimeMillis() - call.startedEpochMillis) / 1000L).coerceAtLeast(0L)
                    delay(1000L)
                }
            }
        }

        val myMuted = if (isCaller) call.callerMuted else call.calleeMuted
        val isIncomingRinging = call.callStatus == "RINGING" && call.callerUid != currentUserId

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f),
                    RoundedCornerShape(16.dp),
                )
                .clickable { onOpenCallTab() }
                .testTag("compact_call_strip"),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.2f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (call.videoPausedForGame) Icons.Filled.VideocamOff else Icons.Filled.PhoneInTalk,
                            contentDescription = "Active call",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Column {
                        val title = when {
                            isIncomingRinging -> "Incoming ${call.callType.lowercase()} call"
                            call.callStatus == "RINGING" -> "Calling partner..."
                            call.videoPausedForGame -> "Voice active (video paused for game)"
                            else -> "${call.callType.lowercase().replaceFirstChar { it.uppercase() }} call • %02d:%02d".format(
                                elapsedSec / 60,
                                elapsedSec % 60
                            )
                        }
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isIncomingRinging) {
                        TextButton(
                            onClick = onAcceptCall,
                            modifier = Modifier.testTag("compact_accept_call_button"),
                        ) {
                            Text("Answer", color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        IconButton(
                            onClick = onToggleMute,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("compact_mute_button"),
                        ) {
                            Icon(
                                imageVector = if (myMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                contentDescription = if (myMuted) "Unmute" else "Mute",
                                tint = if (myMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    IconButton(
                        onClick = onEndCall,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("compact_end_call_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CallEnd,
                            contentDescription = "End call",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CompactMusicStrip(
    music: MusicState,
    visible: Boolean,
    onTogglePlayPause: () -> Unit,
    onStop: () -> Unit,
    onNextTrack: () -> Unit,
    onOpenMusicTab: () -> Unit,
) {
    AnimatedVisibility(visible = visible) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                    RoundedCornerShape(16.dp),
                )
                .clickable { onOpenMusicTab() }
                .testTag("compact_music_strip"),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MusicNote,
                            contentDescription = "Shared music",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Column {
                        Text(
                            text = music.trackTitle,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (music.playing) "Playing • ${music.updatedByName}" else "Paused • ${music.updatedByName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("compact_music_play_pause"),
                    ) {
                        Icon(
                            imageVector = if (music.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (music.playing) "Pause music" else "Play music",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(
                        onClick = onNextTrack,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("compact_music_next"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipNext,
                            contentDescription = "Next track",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(
                        onClick = onStop,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("compact_music_stop"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Stop,
                            contentDescription = "Stop music",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
