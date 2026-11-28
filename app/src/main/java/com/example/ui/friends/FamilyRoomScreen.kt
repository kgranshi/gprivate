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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Spellcheck
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.VideoFile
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.example.data.BuiltInTracks
import com.example.data.CatalogGame
import com.example.data.CatalogTheme
import com.example.data.CatalogTrack
import com.example.data.FamilyMessage
import com.example.data.FamilyRoom
import com.example.data.PrivateRoom
import com.example.media.ChatMediaHelper
import com.example.media.ChatMediaLimits
import com.example.media.InAppVideoPlayerDialog
import com.example.media.InlineVoiceNotePlayer
import com.example.media.VoiceNoteRecorder
import com.example.ui.games.baghchal.BaghChal3DArena
import com.example.ui.games.ludo.LudoParticipant
import com.example.ui.games.ludo.NepaliLudo3DArena
import com.example.ui.room.InRoomGameWebView
import com.example.ui.room.RoomThemeBackdrop
import com.example.ui.theme.LocalResolvedRoomTheme
import com.example.ui.theme.ResolvedRoomTheme
import com.example.ui.theme.RoomThemePreset
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

private enum class FamilyRoomTab(val label: String) {
    CHAT("Chat"),
    MUSIC("Music"),
    GAMES("Games"),
    THEME("Theme & Family"),
}

@Composable
fun FamilyRoomScreen(
    uiData: FamilyUiData,
    currentUserId: String,
    availableFriends: List<Pair<String, String>> = emptyList(),
    isBusy: Boolean,
    actionError: String?,
    statusBanner: String?,
    mediaBytesCache: Map<String, ByteArray>,
    loadingMediaIds: Set<String>,
    voiceJoined: Boolean,
    voiceMicMuted: Boolean,
    localSpeakerOn: Boolean,
    onToggleOrJoinVoice: (FamilyRoom) -> Unit,
    onLeaveVoice: (FamilyRoom) -> Unit,
    onToggleSpeaker: () -> Unit,
    onClearError: () -> Unit,
    onClearBanner: () -> Unit,
    onPostBanner: (String) -> Unit,
    onOpenRoom: (String?) -> Unit,
    onCreateRoom: (String, List<Pair<String, String>>, List<String>) -> Unit,
    onAddMember: (FamilyRoom, String, String?) -> Unit,
    onLeaveRoom: (FamilyRoom) -> Unit,
    onSendMessage: (FamilyRoom, String, String, String) -> Unit,
    onSendMediaMessage: (FamilyRoom, String, ByteArray, String, Int, String, String) -> Unit,
    onLoadMedia: (String, FamilyMessage, ((ByteArray) -> Unit)?) -> Unit,
    onToggleReaction: (String, FamilyMessage, String) -> Unit,
    onDeleteMessages: (String, List<FamilyMessage>) -> Unit,
    onPlayCatalogTrack: (FamilyRoom, CatalogTrack) -> Unit,
    onPlayBuiltInTrack: (FamilyRoom, String) -> Unit,
    onToggleMusicPlayPause: (FamilyRoom) -> Unit,
    onStartBuiltInGame: (FamilyRoom, String) -> Unit,
    onStartCatalogGame: (FamilyRoom, CatalogGame) -> Unit,
    onCloseGame: (FamilyRoom) -> Unit,
    onHtmlGameState: (FamilyRoom, String, String?) -> Unit,
    onHtmlGameWin: (FamilyRoom, String) -> Unit,
    onSubmitQuizOption: (FamilyRoom, List<CatalogGame>, Int) -> Unit,
    onSubmitScrambleGuess: (FamilyRoom, List<CatalogGame>, String) -> Unit,
    onUpdateFamilyTheme: (FamilyRoom, CatalogTheme?, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(statusBanner) {
        if (!statusBanner.isNullOrBlank()) {
            onPostBanner(statusBanner)
            onClearBanner()
        }
    }
    LaunchedEffect(actionError) {
        if (!actionError.isNullOrBlank()) {
            onPostBanner(actionError)
            onClearError()
        }
    }

    val room = uiData.selectedRoom
    if (room == null) {
        FamilyLobbyView(
            rooms = uiData.rooms,
            currentUserId = currentUserId,
            availableFriends = availableFriends,
            isBusy = isBusy,
            onCreateRoom = onCreateRoom,
            onEnterRoom = { onOpenRoom(it.roomCode) },
            modifier = modifier,
        )
    } else {
        BackHandler { onOpenRoom(null) }
        ActiveFamilyRoomView(
            room = room,
            uiData = uiData,
            currentUserId = currentUserId,
            availableFriends = availableFriends,
            isBusy = isBusy,
            mediaBytesCache = mediaBytesCache,
            loadingMediaIds = loadingMediaIds,
            voiceJoined = voiceJoined,
            voiceMicMuted = voiceMicMuted,
            localSpeakerOn = localSpeakerOn,
            onToggleOrJoinVoice = { onToggleOrJoinVoice(room) },
            onLeaveVoice = { onLeaveVoice(room) },
            onToggleSpeaker = onToggleSpeaker,
            onBackToLobby = { onOpenRoom(null) },
            onAddMember = { queryOrUid, knownName -> onAddMember(room, queryOrUid, knownName) },
            onLeaveRoom = { onLeaveRoom(room) },
            onPostBanner = onPostBanner,
            onSendMessage = { txt, rId, rPrev -> onSendMessage(room, txt, rId, rPrev) },
            onSendImage = { bytes, rId, rPrev ->
                onSendMediaMessage(room, "IMAGE", bytes, "image/jpeg", 0, rId, rPrev)
            },
            onSendVoice = { bytes, dur, rId, rPrev ->
                onSendMediaMessage(room, "VOICE", bytes, "audio/mp4", dur, rId, rPrev)
            },
            onSendVideo = { bytes, mime, dur, rId, rPrev ->
                onSendMediaMessage(room, "VIDEO", bytes, mime, dur, rId, rPrev)
            },
            onLoadMedia = { msg, cb -> onLoadMedia(room.roomCode, msg, cb) },
            onToggleReaction = { msg, emoji -> onToggleReaction(room.roomCode, msg, emoji) },
            onDeleteMessages = { msgs -> onDeleteMessages(room.roomCode, msgs) },
            onPlayCatalogTrack = { tr -> onPlayCatalogTrack(room, tr) },
            onPlayBuiltInTrack = { id -> onPlayBuiltInTrack(room, id) },
            onToggleMusicPlayPause = { onToggleMusicPlayPause(room) },
            onStartBuiltInGame = { type -> onStartBuiltInGame(room, type) },
            onStartCatalogGame = { cg -> onStartCatalogGame(room, cg) },
            onCloseGame = { onCloseGame(room) },
            onHtmlGameState = { stateJson, nextTurn -> onHtmlGameState(room, stateJson, nextTurn) },
            onHtmlGameWin = { res -> onHtmlGameWin(room, res) },
            onSubmitQuizOption = { opt -> onSubmitQuizOption(room, uiData.catalogGames, opt) },
            onSubmitScrambleGuess = { guess -> onSubmitScrambleGuess(room, uiData.catalogGames, guess) },
            onUpdateFamilyTheme = { catTheme, fallbackId -> onUpdateFamilyTheme(room, catTheme, fallbackId) },
            modifier = modifier,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FamilyLobbyView(
    rooms: List<FamilyRoom>,
    currentUserId: String,
    availableFriends: List<Pair<String, String>>,
    isBusy: Boolean,
    onCreateRoom: (String, List<Pair<String, String>>, List<String>) -> Unit,
    onEnterRoom: (FamilyRoom) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showCreateDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 600.dp),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.FamilyRestroom,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column {
                        Text(
                            text = "Family Rooms (${rooms.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "Family rooms with up to 4 members via G Code.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Button(
                    onClick = { showCreateDialog = true },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("family_new_room_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Create Family Room", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New")
                }
            }
        }

        if (rooms.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.9f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "No Family Rooms yet. Tap + New above to create a room and add members with their G Code.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            }
        } else {
            items(rooms, key = { it.roomCode }) { room ->
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onEnterRoom(room) }
                        .testTag("family_room_card_${room.roomCode}"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Group,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            val memberSummary = remember(room.memberUids, room.memberNames) {
                                room.memberUids.mapNotNull { uid ->
                                    room.memberNames[uid]?.trim()?.takeIf { it.isNotBlank() }
                                }.joinToString(", ")
                            }
                            Column {
                                Text(
                                    text = room.roomName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${room.memberUids.size}/4 members" +
                                        if (room.ownerUid == currentUserId) " • Host" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                if (memberSummary.isNotBlank()) {
                                    Text(
                                        text = memberSummary,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        Text(
                            text = "Open",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var roomNameInput by remember { mutableStateOf("") }
        var selectedFriends by remember { mutableStateOf<Set<Pair<String, String>>>(emptySet()) }
        var gCodeDraft by remember { mutableStateOf("") }
        var gCodeList by remember { mutableStateOf<List<String>>(emptyList()) }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            icon = { Icon(Icons.Filled.FamilyRestroom, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Create Family Room") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = roomNameInput,
                        onValueChange = { roomNameInput = it.take(50) },
                        label = { Text("Room Name (e.g. Home)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("family_create_name_input"),
                    )
                    val maxInvitees = 3
                    Text(
                        text = "Add up to $maxInvitees initial members (4 max including you):",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OutlinedTextField(
                            value = gCodeDraft,
                            onValueChange = { gCodeDraft = it },
                            label = { Text("G Code (@username)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("family_create_gcode_input"),
                        )
                        OutlinedButton(
                            onClick = {
                                val clean = gCodeDraft.trim()
                                if (clean.isNotBlank() && clean !in gCodeList && (gCodeList.size + selectedFriends.size) < maxInvitees) {
                                    gCodeList = gCodeList + clean
                                }
                                gCodeDraft = ""
                            },
                            enabled = gCodeDraft.isNotBlank() && (gCodeList.size + selectedFriends.size) < maxInvitees,
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Add G Code", modifier = Modifier.size(16.dp))
                        }
                    }
                    if (gCodeList.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            gCodeList.forEach { code ->
                                FilterChip(
                                    selected = true,
                                    onClick = { gCodeList = gCodeList - code },
                                    label = { Text(code) },
                                    trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Remove", modifier = Modifier.size(14.dp)) },
                                )
                            }
                        }
                    }
                    if (availableFriends.isNotEmpty()) {
                        Text("Quick pick friends:", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            availableFriends.forEach { pair ->
                                val picked = pair in selectedFriends
                                FilterChip(
                                    selected = picked,
                                    onClick = {
                                        if (picked) {
                                            selectedFriends = selectedFriends - pair
                                        } else if (selectedFriends.size + gCodeList.size < maxInvitees) {
                                            selectedFriends = selectedFriends + pair
                                        }
                                    },
                                    label = { Text(pair.second) },
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val pendingTyped = gCodeDraft.trim().takeIf { it.isNotBlank() }
                        val allGCodes = if (pendingTyped != null && pendingTyped !in gCodeList) gCodeList + pendingTyped else gCodeList
                        onCreateRoom(roomNameInput, selectedFriends.toList(), allGCodes)
                        showCreateDialog = false
                    },
                    enabled = !isBusy && roomNameInput.isNotBlank(),
                    modifier = Modifier.testTag("family_create_button"),
                ) {
                    Text("Create Room")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun ActiveFamilyRoomView(
    room: FamilyRoom,
    uiData: FamilyUiData,
    currentUserId: String,
    availableFriends: List<Pair<String, String>>,
    isBusy: Boolean,
    mediaBytesCache: Map<String, ByteArray>,
    loadingMediaIds: Set<String>,
    voiceJoined: Boolean,
    voiceMicMuted: Boolean,
    localSpeakerOn: Boolean,
    onToggleOrJoinVoice: () -> Unit,
    onLeaveVoice: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onBackToLobby: () -> Unit,
    onAddMember: (String, String?) -> Unit,
    onLeaveRoom: () -> Unit,
    onPostBanner: (String) -> Unit,
    onSendMessage: (String, String, String) -> Unit,
    onSendImage: (ByteArray, String, String) -> Unit,
    onSendVoice: (ByteArray, Int, String, String) -> Unit,
    onSendVideo: (ByteArray, String, Int, String, String) -> Unit,
    onLoadMedia: (FamilyMessage, ((ByteArray) -> Unit)?) -> Unit,
    onToggleReaction: (FamilyMessage, String) -> Unit,
    onDeleteMessages: (List<FamilyMessage>) -> Unit,
    onPlayCatalogTrack: (CatalogTrack) -> Unit,
    onPlayBuiltInTrack: (String) -> Unit,
    onToggleMusicPlayPause: () -> Unit,
    onStartBuiltInGame: (String) -> Unit,
    onStartCatalogGame: (CatalogGame) -> Unit,
    onCloseGame: () -> Unit,
    onHtmlGameState: (String, String?) -> Unit,
    onHtmlGameWin: (String) -> Unit,
    onSubmitQuizOption: (Int) -> Unit,
    onSubmitScrambleGuess: (String) -> Unit,
    onUpdateFamilyTheme: (CatalogTheme?, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var activeTab by remember { mutableStateOf(FamilyRoomTab.CHAT) }
    var showLeaveDialog by remember { mutableStateOf(false) }
    var showAddMemberDialog by remember { mutableStateOf(false) }
    var showMembersDialog by remember { mutableStateOf(false) }

    val voicePermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onToggleOrJoinVoice()
        } else {
            onPostBanner("Microphone permission is needed to talk with family.")
        }
    }

    LaunchedEffect(voiceJoined, localSpeakerOn) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (voiceJoined) {
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = localSpeakerOn
        } else {
            am.mode = AudioManager.MODE_NORMAL
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.mode = AudioManager.MODE_NORMAL
        }
    }

    val safeThemes = remember(uiData.catalogThemes) {
        uiData.catalogThemes.filter { it.isAllowedInFamily() }
    }
    val globalFallbackTheme = LocalResolvedRoomTheme.current
    val roomTheme = remember(room.themeId, safeThemes, globalFallbackTheme) {
        val cat = safeThemes.firstOrNull { it.themeId == room.themeId }
        when {
            cat != null -> ResolvedRoomTheme.fromCatalogTheme(cat)
            room.themeId in RoomThemePreset.entries.map { it.id } && room.themeId != "MIDNIGHT_OBSIDIAN" ->
                ResolvedRoomTheme.fromPreset(RoomThemePreset.fromId(room.themeId))
            room.themeId == "MIDNIGHT_OBSIDIAN" && globalFallbackTheme.id != "MIDNIGHT_OBSIDIAN" ->
                globalFallbackTheme
            else -> ResolvedRoomTheme.resolve(room.themeId, safeThemes)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        RoomThemeBackdrop(theme = roomTheme, modifier = Modifier.fillMaxSize())

        Column(modifier = Modifier.fillMaxSize()) {
            // Room Top Bar
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            IconButton(
                                onClick = onBackToLobby,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("family_room_back"),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Family Lobby")
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = room.roomName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { showMembersDialog = true }
                                        .testTag("family_members_pill"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Group,
                                            contentDescription = "View family members",
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(12.dp),
                                        )
                                        Text(
                                            text = "${room.memberUids.size}/4 members • View list",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { showAddMemberDialog = true },
                                enabled = !isBusy && room.memberUids.size < 4,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("family_add_member_button"),
                            ) {
                                Icon(
                                    Icons.Filled.PersonAdd,
                                    contentDescription = "Add family member",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                            IconButton(
                                onClick = { showLeaveDialog = true },
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("family_leave_button"),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ExitToApp,
                                    contentDescription = if (room.ownerUid == currentUserId) "Close Room" else "Leave Room",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }

                    // Always-visible compact member pills in header so everyone sees who is in ../4
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(top = 6.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        room.memberUids.forEach { memberUid ->
                            val rawName = room.memberNames[memberUid]?.trim().orEmpty().ifBlank { "Member" }
                            val label = if (memberUid == currentUserId) "$rawName (You)" else rawName
                            val voicePeer = uiData.voicePeers.firstOrNull { it.uid == memberUid }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (voicePeer != null && !voicePeer.micMuted) {
                                    Color(0xFF14532D).copy(alpha = 0.85f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f)
                                },
                                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { showMembersDialog = true },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (voicePeer != null) {
                                        Icon(
                                            imageVector = if (voicePeer.micMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                            contentDescription = null,
                                            modifier = Modifier.size(12.dp),
                                            tint = if (voicePeer.micMuted) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF6EE7B7),
                                        )
                                    }
                                    Text(
                                        text = if (memberUid == room.ownerUid) "$label ★" else label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = if (voicePeer != null && !voicePeer.micMuted) Color.White else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FamilyRoomTab.entries.forEach { tab ->
                            FilterChip(
                                selected = activeTab == tab,
                                onClick = { activeTab = tab },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("family_tab_${tab.name.lowercase()}"),
                            )
                        }
                    }
                }
            }

            if (showMembersDialog) {
                AlertDialog(
                    onDismissRequest = { showMembersDialog = false },
                    icon = { Icon(Icons.Filled.Group, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    title = { Text("Family Members (${room.memberUids.size}/4)") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            room.memberUids.forEach { memberUid ->
                                val memberName = room.memberNames[memberUid]?.trim().orEmpty().ifBlank { "Member" }
                                val voicePeer = uiData.voicePeers.firstOrNull { it.uid == memberUid }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            UserAvatarCircle(
                                                avatarBase64 = "",
                                                displayName = memberName,
                                                size = 34.dp,
                                            )
                                            Column {
                                                Text(
                                                    text = memberName + if (memberUid == currentUserId) " (You)" else "",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                Text(
                                                    text = when {
                                                        voicePeer != null && !voicePeer.micMuted -> "Mic On"
                                                        voicePeer != null -> "Mic Muted"
                                                        memberUid == room.ownerUid -> "Room Host"
                                                        else -> "Family Member"
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        if (memberUid == room.ownerUid) {
                                            Text(
                                                text = "Host",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        if (room.memberUids.size < 4) {
                            Button(onClick = {
                                showMembersDialog = false
                                showAddMemberDialog = true
                            }) {
                                Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Add Member")
                            }
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showMembersDialog = false }) { Text("Close") }
                    },
                )
            }

            // Always-visible Live Family Mic bar (especially right in front during games & music)
            Surface(
                color = when {
                    voiceJoined && !voiceMicMuted -> Color(0xFF14532D).copy(alpha = 0.88f)
                    voiceJoined -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f)
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .testTag("family_live_mic_bar"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        val activeSpeakers = uiData.voicePeers
                        val title = when {
                            voiceJoined && !voiceMicMuted -> "Room Mic Live (${activeSpeakers.size}/4)"
                            voiceJoined -> "Your Mic is Muted (${activeSpeakers.size}/4)"
                            activeSpeakers.isNotEmpty() -> "${activeSpeakers.size} in voice • Tap Mic to join"
                            else -> "Family Voice Mic • Tap to Talk"
                        }
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (voiceJoined && !voiceMicMuted) Color.White else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val namesPreview = if (activeSpeakers.isNotEmpty()) {
                            activeSpeakers.joinToString(", ") { peer ->
                                val tag = if (peer.micMuted) "🔇" else "🎙️"
                                "$tag${peer.displayName}"
                            }
                        } else if (room.music.playing) {
                            "Music auto-ducks on mic • No echo loop"
                        } else {
                            "Up to 4 members live voice"
                        }
                        Text(
                            text = namesPreview,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (voiceJoined && !voiceMicMuted) Color(0xFFD1FAE5) else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Button(
                            onClick = {
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                    onToggleOrJoinVoice()
                                } else {
                                    voicePermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = when {
                                    voiceJoined && !voiceMicMuted -> Color(0xFF16A34A)
                                    voiceJoined -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.primary
                                },
                                contentColor = Color.White,
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("family_mic_toggle_button"),
                        ) {
                            Icon(
                                imageVector = if (voiceJoined && voiceMicMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                contentDescription = "Toggle Mic",
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = when {
                                    !voiceJoined -> "Mic On"
                                    voiceMicMuted -> "Muted"
                                    else -> "Mic On"
                                },
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        if (voiceJoined) {
                            IconButton(
                                onClick = onToggleSpeaker,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("family_mic_speaker_button"),
                            ) {
                                Icon(
                                    imageVector = if (localSpeakerOn) Icons.Filled.VolumeUp else Icons.Filled.PhoneInTalk,
                                    contentDescription = if (localSpeakerOn) "Speaker On" else "Earpiece",
                                    tint = if (!voiceMicMuted) Color.White else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            IconButton(
                                onClick = onLeaveVoice,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("family_mic_leave_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CallEnd,
                                    contentDescription = "Leave voice",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (activeTab) {
                    FamilyRoomTab.CHAT -> FamilyChatPane(
                        room = room,
                        messages = uiData.messages,
                        resolvedTheme = roomTheme,
                        currentUserId = currentUserId,
                        isBusy = isBusy,
                        mediaBytesCache = mediaBytesCache,
                        loadingMediaIds = loadingMediaIds,
                        onPostBanner = onPostBanner,
                        onSendMessage = onSendMessage,
                        onSendImage = onSendImage,
                        onSendVoice = onSendVoice,
                        onSendVideo = onSendVideo,
                        onLoadMedia = onLoadMedia,
                        onToggleReaction = onToggleReaction,
                        onDeleteMessages = onDeleteMessages,
                    )

                    FamilyRoomTab.MUSIC -> FamilyMusicPane(
                        room = room,
                        tracks = uiData.catalogTracks,
                        onPlayCatalogTrack = onPlayCatalogTrack,
                        onPlayBuiltInTrack = onPlayBuiltInTrack,
                        onTogglePlayPause = onToggleMusicPlayPause,
                    )

                    FamilyRoomTab.GAMES -> FamilyGamesPane(
                        room = room,
                        currentUserId = currentUserId,
                        catalogGames = uiData.catalogGames,
                        onStartBuiltInGame = onStartBuiltInGame,
                        onStartCatalogGame = onStartCatalogGame,
                        onCloseGame = onCloseGame,
                        onHtmlGameState = onHtmlGameState,
                        onHtmlGameWin = onHtmlGameWin,
                        onSubmitQuizOption = onSubmitQuizOption,
                        onSubmitScrambleGuess = onSubmitScrambleGuess,
                        onShowNotice = onPostBanner,
                    )

                    FamilyRoomTab.THEME -> FamilyThemeAndMembersPane(
                        room = room,
                        safeCatalogThemes = safeThemes,
                        currentUserId = currentUserId,
                        onOpenAddMember = { showAddMemberDialog = true },
                        onSelectTheme = onUpdateFamilyTheme,
                    )
                }
            }
        }
    }

    if (showAddMemberDialog) {
        var gCodeInput by remember { mutableStateOf("") }
        val inviteableFriends = remember(availableFriends, room.memberUids) {
            availableFriends.filter { (uid, _) -> uid !in room.memberUids }
        }
        AlertDialog(
            onDismissRequest = { showAddMemberDialog = false },
            icon = { Icon(Icons.Filled.PersonAdd, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Add Family Member") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Enter a family member's G Code (@username) or Gmail:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = gCodeInput,
                        onValueChange = { gCodeInput = it },
                        label = { Text("G Code (@username) or Gmail") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("family_add_member_input"),
                    )
                    if (inviteableFriends.isNotEmpty()) {
                        Text("Or tap a friend to add:", style = MaterialTheme.typography.labelMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            inviteableFriends.forEach { (uid, name) ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        onAddMember(uid, name)
                                        showAddMemberDialog = false
                                    },
                                    label = { Text("+ $name") },
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddMember(gCodeInput, null)
                        showAddMemberDialog = false
                    },
                    enabled = !isBusy && gCodeInput.isNotBlank(),
                    modifier = Modifier.testTag("family_add_member_confirm"),
                ) {
                    Text("Add Member")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddMemberDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showLeaveDialog) {
        val isHost = room.ownerUid == currentUserId
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            title = { Text(if (isHost) "Close Family Room?" else "Leave Family Room?") },
            text = {
                Text(
                    if (isHost) {
                        "Closing \"${room.roomName}\" removes the room for all family members."
                    } else {
                        "Ask any member to add your G Code again if you want to rejoin \"${room.roomName}\"."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLeaveDialog = false
                        onLeaveRoom()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(if (isHost) "Close Room" else "Leave")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FamilyChatPane(
    room: FamilyRoom,
    messages: List<FamilyMessage>,
    resolvedTheme: ResolvedRoomTheme,
    currentUserId: String,
    isBusy: Boolean,
    mediaBytesCache: Map<String, ByteArray>,
    loadingMediaIds: Set<String>,
    onPostBanner: (String) -> Unit,
    onSendMessage: (String, String, String) -> Unit,
    onSendImage: (ByteArray, String, String) -> Unit,
    onSendVoice: (ByteArray, Int, String, String) -> Unit,
    onSendVideo: (ByteArray, String, Int, String, String) -> Unit,
    onLoadMedia: (FamilyMessage, ((ByteArray) -> Unit)?) -> Unit,
    onToggleReaction: (FamilyMessage, String) -> Unit,
    onDeleteMessages: (List<FamilyMessage>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var draft by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<FamilyMessage?>(null) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var previewImage by remember { mutableStateOf<Pair<FamilyMessage, Bitmap>?>(null) }
    var videoPlayerData by remember { mutableStateOf<Triple<String, String, ByteArray>?>(null) }

    var pendingMicAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var isRecordingVoice by remember { mutableStateOf(false) }
    var recordingSec by remember { mutableIntStateOf(0) }
    val voiceRecorder = remember(context) { VoiceNoteRecorder(context) }

    DisposableEffect(Unit) {
        onDispose { voiceRecorder.stopAndDiscard() }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingMicAction?.invoke()
        } else {
            onPostBanner("Microphone permission is required for voice notes.")
        }
        pendingMicAction = null
    }

    val photoPicker = rememberLauncherForActivityResult(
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
                    onPostBanner("Could not compress selected photo.")
                }
            }
        }
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                ChatMediaHelper.prepareShortVideo(context, uri)
                    .onSuccess { clip ->
                        val reply = replyTarget
                        onSendVideo(clip.bytes, clip.mimeType, clip.durationSec, reply?.id.orEmpty(), reply?.text.orEmpty())
                        replyTarget = null
                    }
                    .onFailure { onPostBanner(it.localizedMessage ?: "Video must be <= 15s and <= 5 MB.") }
            }
        }
    }

    fun startRecording() {
        val fn = {
            voiceRecorder.start()
                .onSuccess {
                    recordingSec = 0
                    isRecordingVoice = true
                }
                .onFailure { onPostBanner(it.localizedMessage ?: "Cannot start recording.") }
            Unit
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            fn()
        } else {
            pendingMicAction = fn
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun finishVoice() {
        isRecordingVoice = false
        voiceRecorder.stopAndRead()
            .onSuccess { clip ->
                val reply = replyTarget
                onSendVoice(clip.bytes, clip.durationSec, reply?.id.orEmpty(), reply?.text.orEmpty())
                replyTarget = null
            }
            .onFailure { onPostBanner(it.localizedMessage ?: "Voice note discarded.") }
    }

    LaunchedEffect(isRecordingVoice) {
        if (isRecordingVoice) {
            while (isRecordingVoice && recordingSec < ChatMediaLimits.MAX_DURATION_SEC) {
                delay(1000L)
                recordingSec++
                if (recordingSec >= ChatMediaLimits.MAX_DURATION_SEC && isRecordingVoice) {
                    finishVoice()
                }
            }
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    fun downloadMedia(msg: FamilyMessage) {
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
                val fileName = "GChat_Family_${msg.mediaId.ifBlank { msg.id }}.$ext"
                ChatMediaHelper.saveToDeviceDownloads(context, fileName, mime, bytes)
                    .onSuccess { onPostBanner(it) }
                    .onFailure { onPostBanner(it.localizedMessage ?: "Download failed.") }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        val selectedMessages = messages.filter { it.id in selectedIds }
        if (selectedMessages.isNotEmpty()) {
            val singleMsg = selectedMessages.singleOrNull()
            val ownSelected = selectedMessages.filter { it.senderUid == currentUserId }
            val canDownloadSingle = singleMsg != null &&
                singleMsg.messageType in listOf("IMAGE", "VOICE", "VIDEO") &&
                singleMsg.mediaId.isNotBlank()

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { selectedIds = emptySet() }) {
                                Icon(Icons.Filled.Close, contentDescription = "Cancel selection")
                            }
                            Text("${selectedMessages.size} selected", style = MaterialTheme.typography.titleSmall)
                        }
                        Row {
                            if (singleMsg != null) {
                                IconButton(onClick = {
                                    replyTarget = singleMsg
                                    selectedIds = emptySet()
                                }) {
                                    Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = "Reply")
                                }
                            }
                            if (canDownloadSingle && singleMsg != null) {
                                IconButton(onClick = {
                                    downloadMedia(singleMsg)
                                    selectedIds = emptySet()
                                }) {
                                    Icon(Icons.Filled.Download, contentDescription = "Download")
                                }
                            }
                            if (ownSelected.isNotEmpty()) {
                                IconButton(onClick = {
                                    onDeleteMessages(ownSelected)
                                    selectedIds = emptySet()
                                }) {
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
                            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ChatMediaLimits.QUICK_REACTIONS.forEach { emoji ->
                                Surface(
                                    shape = CircleShape,
                                    color = if (singleMsg.reactions[currentUserId] == emoji) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.clip(CircleShape).clickable {
                                        onToggleReaction(singleMsg, emoji)
                                        selectedIds = emptySet()
                                    },
                                ) {
                                    Text(emoji, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (messages.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(top = 36.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Welcome to ${room.roomName}! Share photos, messages, 15s voice & video clips with family.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = resolvedTheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                items(messages, key = { it.id }) { msg ->
                    FamilyMessageBubble(
                        msg = msg,
                        isMine = msg.senderUid == currentUserId,
                        isSelected = msg.id in selectedIds,
                        resolvedTheme = resolvedTheme,
                        cachedBytes = mediaBytesCache[msg.mediaId],
                        isMediaLoading = msg.mediaId in loadingMediaIds,
                        hasActiveSelection = selectedIds.isNotEmpty(),
                        onToggleSelection = {
                            selectedIds = if (msg.id in selectedIds) selectedIds - msg.id else selectedIds + msg.id
                        },
                        onSelectOnly = { selectedIds = setOf(msg.id) },
                        onLoadMedia = { onLoadMedia(msg, null) },
                        onOpenImage = { bmp -> previewImage = msg to bmp },
                        onPlayVideo = {
                            onLoadMedia(msg) { bytes ->
                                videoPlayerData = Triple(
                                    msg.mediaId,
                                    "Video (${msg.durationSec.coerceAtLeast(1)}s)",
                                    bytes,
                                )
                            }
                        },
                        onToggleReaction = { emoji -> onToggleReaction(msg, emoji) },
                    )
                }
            }
        }

        AnimatedVisibility(visible = replyTarget != null) {
            replyTarget?.let { rep ->
                Surface(
                    color = resolvedTheme.inputBarColor,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Replying to ${rep.senderName}: ${rep.text}",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { replyTarget = null }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = "Cancel reply", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        if (isRecordingVoice) {
            Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Recording 0:%02d / 0:%02d".format(recordingSec, ChatMediaLimits.MAX_DURATION_SEC),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            isRecordingVoice = false
                            voiceRecorder.stopAndDiscard()
                        }) { Text("Cancel") }
                        Button(onClick = { finishVoice() }) { Text("Send") }
                    }
                }
            }
        } else {
            Surface(
                color = resolvedTheme.inputBarColor.copy(alpha = 0.94f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(
                        onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        enabled = !isBusy,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, contentDescription = "Send photo", tint = resolvedTheme.primary)
                    }
                    IconButton(
                        onClick = {
                            videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                        },
                        enabled = !isBusy,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.Filled.VideoFile, contentDescription = "Send short video", tint = resolvedTheme.secondary)
                    }
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text("Message family...") },
                        maxLines = 4,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.weight(1f).testTag("family_chat_input"),
                    )
                    if (draft.isBlank()) {
                        IconButton(
                            onClick = { startRecording() },
                            enabled = !isBusy,
                            modifier = Modifier.size(48.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                        ) {
                            Icon(Icons.Filled.Mic, contentDescription = "Record voice note")
                        }
                    } else {
                        IconButton(
                            onClick = {
                                val txt = draft.trim()
                                if (txt.isNotEmpty()) {
                                    val rep = replyTarget
                                    onSendMessage(txt, rep?.id.orEmpty(), rep?.text.orEmpty())
                                    draft = ""
                                    replyTarget = null
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .background(resolvedTheme.primary, CircleShape)
                                .testTag("family_chat_send"),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send",
                                tint = resolvedTheme.onPrimary,
                            )
                        }
                    }
                }
            }
        }
    }

    previewImage?.let { (msg, bmp) ->
        Dialog(onDismissRequest = { previewImage = null }) {
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Family Photo", style = MaterialTheme.typography.titleMedium)
                        Row {
                            IconButton(onClick = { downloadMedia(msg) }) {
                                Icon(Icons.Filled.Download, contentDescription = "Download photo")
                            }
                            IconButton(onClick = { previewImage = null }) {
                                Icon(Icons.Filled.Close, contentDescription = "Close")
                            }
                        }
                    }
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Photo preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).clip(RoundedCornerShape(14.dp)),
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
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FamilyMessageBubble(
    msg: FamilyMessage,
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
        LaunchedEffect(msg.id, msg.mediaId) { onLoadMedia() }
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

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom,
    ) {
        if (!isMine) {
            UserAvatarCircle(
                avatarBase64 = msg.senderAvatarBase64,
                displayName = msg.senderName,
                size = 28.dp,
            )
            Spacer(Modifier.width(6.dp))
        }

        Column(horizontalAlignment = if (isMine) Alignment.End else Alignment.Start) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 18.dp,
                    topEnd = 18.dp,
                    bottomStart = if (isMine) 18.dp else 4.dp,
                    bottomEnd = if (isMine) 4.dp else 18.dp,
                ),
                color = bubbleBg,
                modifier = Modifier
                    .widthIn(max = 280.dp)
                    .then(
                        if (isSelected) Modifier.border(2.dp, resolvedTheme.primary, RoundedCornerShape(18.dp))
                        else Modifier
                    )
                    .combinedClickable(
                        onClick = {
                            if (hasActiveSelection) onToggleSelection()
                            else if (msg.messageType == "IMAGE" && decodedBitmap != null) onOpenImage(decodedBitmap)
                            else if (msg.messageType == "VIDEO") onPlayVideo()
                        },
                        onLongClick = { if (hasActiveSelection) onToggleSelection() else onSelectOnly() },
                    ),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (!isMine) {
                        Text(
                            text = msg.senderName,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = resolvedTheme.primary,
                        )
                    }
                    if (msg.replyPreview.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.Black.copy(alpha = 0.18f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "↪ ${msg.replyPreview}",
                                style = MaterialTheme.typography.bodySmall,
                                color = bubbleText.copy(alpha = 0.85f),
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
                                    contentDescription = "Family photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(12.dp)),
                                )
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Text("Loading photo...", color = bubbleText)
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
                                color = Color.Black.copy(alpha = 0.25f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (isMediaLoading) {
                                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(
                                            Icons.Filled.PlayCircleFilled,
                                            contentDescription = "Play video",
                                            tint = resolvedTheme.primary,
                                            modifier = Modifier.size(30.dp),
                                        )
                                    }
                                    Column {
                                        Text(
                                            "Video • ${msg.durationSec.coerceAtLeast(1)}s",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = bubbleText,
                                        )
                                        Text(
                                            if (isMediaLoading) "Loading..." else "Tap to play • Long-press to download",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = bubbleText.copy(alpha = 0.8f),
                                        )
                                    }
                                }
                            }
                        }

                        else -> {
                            Text(text = msg.text, style = MaterialTheme.typography.bodyLarge, color = bubbleText)
                        }
                    }

                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = bubbleText.copy(alpha = 0.68f),
                        modifier = Modifier.align(Alignment.End),
                    )
                }
            }

            if (msg.reactions.isNotEmpty()) {
                val grouped = msg.reactions.values.groupingBy { it }.eachCount()
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 3.dp)) {
                    grouped.forEach { (emoji, count) ->
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.clip(CircleShape).clickable { onToggleReaction(emoji) },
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
}

@Composable
private fun FamilyMusicPane(
    room: FamilyRoom,
    tracks: List<CatalogTrack>,
    onPlayCatalogTrack: (CatalogTrack) -> Unit,
    onPlayBuiltInTrack: (String) -> Unit,
    onTogglePlayPause: () -> Unit,
) {
    val music = room.music
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(music.trackTitle, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = "${music.artist} • ${if (music.playing) "Playing" else "Paused"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier.size(48.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
                ) {
                    Icon(
                        imageVector = if (music.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = "Play or pause",
                        tint = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }

        if (tracks.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.LibraryMusic, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Family MP3 Library (${tracks.size})", style = MaterialTheme.typography.titleMedium)
            }
            tracks.forEach { track ->
                val selected = track.trackId == music.trackId
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
                    else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onPlayCatalogTrack(track) },
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(track.title, style = MaterialTheme.typography.titleSmall)
                            Text("${track.artist} • ${track.mood}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(if (selected && music.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = "Play")
                    }
                }
            }
        }

        Text("Calm Ambient Tracks", style = MaterialTheme.typography.titleMedium)
        BuiltInTracks.all.forEach { track ->
            val selected = track.id == music.trackId
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
                else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onPlayBuiltInTrack(track.id) },
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(track.title, style = MaterialTheme.typography.titleSmall)
                        Text("${track.artist} • ${track.mood}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(if (selected && music.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = "Play")
                }
            }
        }
    }
}

@Composable
private fun FamilyGamesPane(
    room: FamilyRoom,
    currentUserId: String,
    catalogGames: List<CatalogGame>,
    onStartBuiltInGame: (String) -> Unit,
    onStartCatalogGame: (CatalogGame) -> Unit,
    onCloseGame: () -> Unit,
    onHtmlGameState: (String, String?) -> Unit,
    onHtmlGameWin: (String) -> Unit,
    onSubmitQuizOption: (Int) -> Unit,
    onSubmitScrambleGuess: (String) -> Unit,
    onShowNotice: (String) -> Unit,
) {
    val safeGames = remember(catalogGames) { catalogGames.filter { it.isAllowedInFamily() } }
    val game = room.game
    val isHtmlGame = (game.gameStatus == "ACTIVE" || game.gameStatus == "FINISHED") &&
        game.gameType in setOf("LUDO", "BAGH_CHAL", "CHESS", "CARROM", "POOL", "HTML_WEB_GAME")

    if (isHtmlGame) {
        val otherUid = room.memberUids.firstOrNull { it != currentUserId }
        val otherName = otherUid?.let { room.memberNames[it] ?: "Family" }
        val adapterRoom = remember(room, currentUserId) {
            PrivateRoom(
                roomCode = room.roomCode,
                roomName = room.roomName,
                ownerUid = room.ownerUid,
                memberOneUid = room.ownerUid,
                memberOneName = room.memberNames[room.ownerUid] ?: "Host",
                memberTwoUid = otherUid,
                memberTwoName = otherName,
                memberUids = room.memberUids,
                game = game,
            )
        }
        Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val headerText = when {
                    game.gameStatus == "FINISHED" -> {
                        val winnerName = when {
                            game.winnerUid == "DRAW" -> "Match Draw!"
                            game.winnerUid.startsWith("BOT") -> "AI Bot Won!"
                            else -> room.memberNames[game.winnerUid] ?: "Winner"
                        }
                        if (game.winnerUid == "DRAW") winnerName else "🏆 $winnerName Won!"
                    }
                    game.gameType == "LUDO" -> "3D नेपाली लुडो"
                    game.gameType == "BAGH_CHAL" -> "3D बाघ चाल • बुद्धि चाल"
                    else -> "Family Game: ${game.gameType}"
                }
                Text(
                    text = headerText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (game.gameStatus == "FINISHED" && (game.gameType == "LUDO" || game.gameType == "BAGH_CHAL")) {
                        OutlinedButton(onClick = { onStartBuiltInGame(game.gameType) }) {
                            Text("Play Again")
                        }
                    }
                    IconButton(onClick = onCloseGame) {
                        Icon(Icons.Filled.Close, contentDescription = "Close game")
                    }
                }
            }
            if (game.gameType == "LUDO") {
                val ludoParticipants = remember(room.ownerUid, room.memberUids, room.memberNames) {
                    val orderedUids = buildList {
                        add(room.ownerUid)
                        room.memberUids.filter { it != room.ownerUid }.take(3).forEach { add(it) }
                    }
                    orderedUids.mapIndexed { idx, uid ->
                        LudoParticipant(uid, room.memberNames[uid]?.ifBlank { "Member ${idx + 1}" } ?: "Member ${idx + 1}")
                    }
                }
                NepaliLudo3DArena(
                    boardJson = game.board,
                    gameStatus = game.gameStatus,
                    participants = ludoParticipants,
                    currentUserId = currentUserId,
                    hostUid = room.ownerUid,
                    onSendState = onHtmlGameState,
                    onReportWin = onHtmlGameWin,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            } else if (game.gameType == "BAGH_CHAL") {
                val hostName = room.memberNames[room.ownerUid]?.ifBlank { "Host" } ?: "Host"
                val opponentUid = room.memberUids.firstOrNull { it != room.ownerUid }
                val opponentName = opponentUid?.let { room.memberNames[it] }
                BaghChal3DArena(
                    boardJson = game.board,
                    gameStatus = game.gameStatus,
                    p1Uid = room.ownerUid,
                    p1Name = hostName,
                    p2Uid = opponentUid,
                    p2Name = opponentName,
                    currentUserId = currentUserId,
                    hostUid = room.ownerUid,
                    onSendState = onHtmlGameState,
                    onReportWin = onHtmlGameWin,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            } else {
                InRoomGameWebView(
                    room = adapterRoom,
                    currentUserId = currentUserId,
                    catalogGames = safeGames,
                    onSendState = onHtmlGameState,
                    onReportWin = onHtmlGameWin,
                    onShowNotice = onShowNotice,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (game.gameStatus == "ACTIVE" || game.gameStatus == "FINISHED") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Active Family Game", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = onCloseGame) { Text("Back to Games") }
            }
            if (game.gameType == "COUPLE_QUIZ") {
                val parts = game.board.split("|")
                val gameId = parts.getOrNull(0).orEmpty()
                val idx = parts.getOrNull(1)?.toIntOrNull() ?: 0
                val cg = safeGames.firstOrNull { it.gameId == gameId }
                val fields = cg?.prompts?.getOrNull(idx)?.split("||").orEmpty()
                val question = fields.getOrNull(0) ?: "Question ${idx + 1}"
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(question, style = MaterialTheme.typography.titleMedium)
                        listOf(0, 1, 2).forEach { optIdx ->
                            val label = fields.getOrNull(optIdx + 1).orEmpty()
                            if (label.isNotBlank()) {
                                OutlinedButton(
                                    onClick = { onSubmitQuizOption(optIdx) },
                                    enabled = game.gameStatus == "ACTIVE",
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(label) }
                            }
                        }
                        if (game.gameStatus == "FINISHED") {
                            Text("Quiz Finished! Score: ${game.playerOneScore}", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            } else if (game.gameType == "WORD_SCRAMBLE") {
                val parts = game.board.split("|")
                val gameId = parts.getOrNull(0).orEmpty()
                val idx = parts.getOrNull(1)?.toIntOrNull() ?: 0
                val scrambled = parts.getOrNull(2).orEmpty()
                val cg = safeGames.firstOrNull { it.gameId == gameId }
                val hint = cg?.prompts?.getOrNull(idx)?.split("||")?.getOrNull(1) ?: "Unscramble"
                var guess by remember(game.board) { mutableStateOf("") }
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = scrambled.toCharArray().joinToString(" "),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text("Hint: $hint", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(
                            value = guess,
                            onValueChange = { guess = it },
                            label = { Text("Your Guess") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = { onSubmitScrambleGuess(guess) },
                            enabled = game.gameStatus == "ACTIVE" && guess.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Submit") }
                    }
                }
            }
        } else {
            Text(
                text = "Family Arena",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Board games & family activities ready for everyone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            FamilyGameCard("3D नेपाली लुडो", "2–4 players • 3D wood board, Dhaka trim & AI bots", Icons.Filled.Casino) { onStartBuiltInGame("LUDO") }
            FamilyGameCard("3D बाघ चाल • बुद्धि चाल", "5×5 बाघ-बाख्रा & 3×3 बुद्धि चाल • 3D Sal-wood & Smart AI", Icons.Filled.GridOn) { onStartBuiltInGame("BAGH_CHAL") }
            FamilyGameCard("Chess", "Classic strategy board", Icons.Filled.GridOn) { onStartBuiltInGame("CHESS") }
            FamilyGameCard("Carrom Board", "Touch striker & coins", Icons.Filled.RadioButtonChecked) { onStartBuiltInGame("CARROM") }
            FamilyGameCard("8-Ball Pool", "Friendly pocket billiards", Icons.Filled.SportsEsports) { onStartBuiltInGame("POOL") }

            if (safeGames.isNotEmpty()) {
                Text("Family Admin Games (${safeGames.size})", style = MaterialTheme.typography.titleMedium)
                safeGames.forEach { cg ->
                    val icon = when (cg.templateType) {
                        "COUPLE_QUIZ" -> Icons.Filled.Quiz
                        "WORD_SCRAMBLE" -> Icons.Filled.Spellcheck
                        else -> Icons.Filled.Language
                    }
                    FamilyGameCard(
                        title = cg.title,
                        subtitle = cg.description.ifBlank { cg.templateType.replace('_', ' ') },
                        icon = icon,
                    ) { onStartCatalogGame(cg) }
                }
            }
        }
    }
}

@Composable
private fun FamilyGameCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier.size(44.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("Play", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FamilyThemeAndMembersPane(
    room: FamilyRoom,
    safeCatalogThemes: List<CatalogTheme>,
    currentUserId: String,
    onOpenAddMember: () -> Unit,
    onSelectTheme: (CatalogTheme?, String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Group, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Family Members (${room.memberUids.size}/4)", style = MaterialTheme.typography.titleMedium)
                    }
                    if (room.memberUids.size < 4) {
                        OutlinedButton(
                            onClick = onOpenAddMember,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("family_pane_add_member_button"),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add")
                        }
                    }
                }
                room.memberUids.forEach { uid ->
                    val name = room.memberNames[uid] ?: "Family Member"
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = name + if (uid == currentUserId) " (You)" else "",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (uid == room.ownerUid) {
                            Text("Host", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Family Room Wallpapers & Themes", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "Family & seasonal wallpapers are shown here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    RoomThemePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = room.themeId == preset.id,
                            onClick = { onSelectTheme(null, preset.id) },
                            label = { Text(preset.displayName) },
                        )
                    }
                    safeCatalogThemes.forEach { theme ->
                        FilterChip(
                            selected = room.themeId == theme.themeId,
                            onClick = { onSelectTheme(theme, theme.themeId) },
                            label = { Text("${theme.name} (${theme.seasonTag})") },
                        )
                    }
                }
            }
        }
    }
}
