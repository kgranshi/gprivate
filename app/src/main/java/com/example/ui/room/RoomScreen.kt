package com.example.ui.room

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.UiState
import com.example.ui.theme.GPrivateRoomTheme
import com.example.ui.theme.LocalRoomThemePreset
import com.example.ui.theme.RoomThemePreset
import kotlinx.coroutines.launch

@Composable
fun RoomExperienceRoot(
    viewModel: RoomViewModel,
    currentUserId: String,
    onExitedToNormalChat: () -> Unit,
    onPartnerExitedRoom: () -> Unit,
    onSignOut: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isActionBusy.collectAsStateWithLifecycle()
    val actionError by viewModel.actionError.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val localSpeakerOn by viewModel.localSpeakerOn.collectAsStateWithLifecycle()
    val roomDeletedExitEvent by viewModel.roomDeletedExitEvent.collectAsStateWithLifecycle()
    val localVideoTrack by viewModel.localVideoTrack.collectAsStateWithLifecycle()
    val remoteVideoTrack by viewModel.remoteVideoTrack.collectAsStateWithLifecycle()
    val callTelemetry by viewModel.callTelemetry.collectAsStateWithLifecycle()
    val appLockEnabled by viewModel.appLockEnabled.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showExitConfirmDialog by remember { mutableStateOf(false) }

    LaunchedEffect(roomDeletedExitEvent) {
        if (roomDeletedExitEvent != null) {
            showExitConfirmDialog = false
            viewModel.consumeRoomDeletedExitEvent()
            viewModel.setActiveRoomId(null)
            onPartnerExitedRoom()
        }
    }

    LaunchedEffect(statusBanner) {
        statusBanner?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearBanner()
        }
    }

    LaunchedEffect(actionError) {
        actionError?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearError()
        }
    }

    val roomPreset = when (val state = uiState) {
        is UiState.Success -> RoomThemePreset.fromId(state.data.room?.themeId)
        else -> RoomThemePreset.MIDNIGHT_OBSIDIAN
    }

    GPrivateRoomTheme(preset = roomPreset) {
        val preset = LocalRoomThemePreset.current
        when (val state = uiState) {
            is UiState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(preset.background),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = preset.primary)
                }
            }

            is UiState.Error -> {
                PrivateRoomFallbackPane(
                    title = "Unable to Open Private Room",
                    message = state.message,
                    onReturnToNormalChat = onPartnerExitedRoom,
                )
            }

            is UiState.Success -> {
                val data = state.data
                val room = data.room
                val key = data.epochKey

                if (room == null) {
                    PrivateRoomFallbackPane(
                        title = "Private Room Cleared",
                        message = "All Private Room data has been cleared. You can continue chatting normally with your friend.",
                        onReturnToNormalChat = onPartnerExitedRoom,
                    )
                } else if (key == null && !data.offlineEpochLocked) {
                    PrivateRoomFallbackPane(
                        title = "Preparing Encryption Key...",
                        message = "Syncing auto-generated room key or waiting for partner invitation.",
                        onReturnToNormalChat = onPartnerExitedRoom,
                        showSpinner = true,
                    )
                } else {
                    LaunchedEffect(room.memberUids.size, data.messages.size) {
                        viewModel.syncPreJoinMessagesIfNeeded(room)
                    }

                    // Never silently leave Private Room on system Back; require Exit Private confirmation
                    BackHandler {
                        if (selectedTab != RoomTab.CHAT) {
                            viewModel.selectTab(RoomTab.CHAT)
                        } else {
                            showExitConfirmDialog = true
                        }
                    }

                    val showCompactMusicStrip = (room.music.playing || room.music.updatedByUid.isNotBlank()) &&
                        selectedTab != RoomTab.MUSIC

                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        contentWindowInsets = WindowInsets.navigationBars,
                        containerColor = preset.background,
                        bottomBar = {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                windowInsets = WindowInsets.navigationBars,
                            ) {
                                RoomTab.entries.forEach { tab ->
                                    val selected = selectedTab == tab
                                    val icon = when (tab) {
                                        RoomTab.CHAT -> if (selected) Icons.Filled.ChatBubble else Icons.Outlined.ChatBubbleOutline
                                        RoomTab.CALL -> if (selected) Icons.Filled.Call else Icons.Outlined.Call
                                        RoomTab.MUSIC -> if (selected) Icons.Filled.MusicNote else Icons.Outlined.MusicNote
                                        RoomTab.GAMES -> if (selected) Icons.Filled.SportsEsports else Icons.Outlined.SportsEsports
                                        RoomTab.ROOM -> if (selected) Icons.Filled.Tune else Icons.Outlined.Tune
                                    }
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { viewModel.selectTab(tab) },
                                        icon = { Icon(icon, contentDescription = tab.label) },
                                        label = { Text(tab.label) },
                                        modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
                                    )
                                }
                            }
                        },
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
                                .statusBarsPadding(),
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                UnifiedRoomHeader(
                                    room = room,
                                    currentUserId = currentUserId,
                                    offlineEpochLocked = data.offlineEpochLocked,
                                    onRoomCodeCopied = {
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Room ID ${room.roomCode} copied.")
                                        }
                                    },
                                    onRequestExitPrivate = { showExitConfirmDialog = true },
                                )

                                AnimatedVisibility(visible = data.resetNotice != null) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 4.dp),
                                    ) {
                                        Text(
                                            text = data.resetNotice ?: "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(12.dp),
                                        )
                                    }
                                }

                                CompactCallStrip(
                                    call = room.call,
                                    currentUserId = currentUserId,
                                    isCaller = room.call.callerUid == currentUserId,
                                    onAcceptCall = { viewModel.acceptCall(room) },
                                    onEndCall = { viewModel.endCall(room) },
                                    onToggleMute = { viewModel.toggleCallMute(room) },
                                    onOpenCallTab = { viewModel.selectTab(RoomTab.CALL) },
                                )

                                CompactMusicStrip(
                                    music = room.music,
                                    visible = showCompactMusicStrip,
                                    onTogglePlayPause = { viewModel.toggleMusicPlayPause(room) },
                                    onStop = { viewModel.stopMusic(room) },
                                    onNextTrack = { viewModel.nextMusicTrack(room) },
                                    onOpenMusicTab = { viewModel.selectTab(RoomTab.MUSIC) },
                                )

                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    when (selectedTab) {
                                        RoomTab.CHAT -> ChatTab(
                                            room = room,
                                            currentUserId = currentUserId,
                                            offlineEpochLocked = data.offlineEpochLocked,
                                            messages = data.messages,
                                            onSendText = { txt ->
                                                if (key != null) viewModel.sendTextMessage(room, key, txt)
                                            },
                                            onSendImageBytes = { bytes ->
                                                if (key != null) viewModel.sendPrivateImage(room, key, bytes)
                                            },
                                        )

                                        RoomTab.CALL -> CallTab(
                                            room = room,
                                            currentUserId = currentUserId,
                                            localSpeakerOn = localSpeakerOn,
                                            callSignals = data.callSignals,
                                            localVideoTrack = localVideoTrack,
                                            remoteVideoTrack = remoteVideoTrack,
                                            eglContext = viewModel.eglContext,
                                            telemetry = callTelemetry,
                                            onStartVoiceCall = { viewModel.startCall(room, "VOICE") },
                                            onStartVideoCall = { viewModel.startCall(room, "VIDEO") },
                                            onAcceptCall = { viewModel.acceptCall(room) },
                                            onEndCall = { viewModel.endCall(room) },
                                            onToggleMute = { viewModel.toggleCallMute(room) },
                                            onToggleCamera = { viewModel.toggleCallCamera(room) },
                                            onToggleSpeaker = viewModel::toggleLocalSpeaker,
                                            onFlipCamera = viewModel::switchCallCamera,
                                            onSelectQualityMode = viewModel::setCallQualityMode,
                                        )

                                        RoomTab.MUSIC -> MusicTab(
                                            room = room,
                                            catalogTracks = data.catalogTracks,
                                            onTogglePlayPause = { viewModel.toggleMusicPlayPause(room) },
                                            onStop = { viewModel.stopMusic(room) },
                                            onNextTrack = { viewModel.nextMusicTrack(room) },
                                            onSelectTrack = { track -> viewModel.selectMusicTrack(room, track) },
                                            onSelectCatalogTrack = { track -> viewModel.selectCatalogTrack(room, track) },
                                        )

                                        RoomTab.GAMES -> GamesTab(
                                            room = room,
                                            currentUserId = currentUserId,
                                            catalogGames = data.catalogGames,
                                            onProposeGame = { type -> viewModel.proposeGame(room, type) },
                                            onProposeCustomGame = { cg -> viewModel.proposeCustomGame(room, cg) },
                                            onAcceptOrStartGame = { viewModel.acceptOrStartGame(room) },
                                            onCloseOrDeclineGame = { viewModel.closeOrDeclineGame(room) },
                                            onTicTacToeMove = { idx -> viewModel.makeTicTacToeMove(room, idx) },
                                            onConnectFourMove = { col -> viewModel.makeConnectFourMove(room, col) },
                                            onRpsChoice = { choice -> viewModel.submitRpsChoice(room, choice) },
                                            onAdvanceTruthOrDare = { completed ->
                                                viewModel.advanceTruthOrDare(room, data.catalogGames, completed)
                                            },
                                            onSubmitQuizOption = { optIdx ->
                                                viewModel.submitQuizOption(room, data.catalogGames, optIdx)
                                            },
                                            onSubmitWordScrambleGuess = { guess ->
                                                viewModel.submitWordScrambleGuess(room, data.catalogGames, guess)
                                            },
                                            onHtmlGameState = { stateJson, nextTurn ->
                                                viewModel.updateHtmlGameState(room, stateJson, nextTurn)
                                            },
                                            onHtmlGameWin = { result ->
                                                viewModel.reportHtmlGameResult(room, result)
                                            },
                                            onShowGameNotice = viewModel::showGameNotice,
                                        )

                                        RoomTab.ROOM -> RoomSettingsTab(
                                            room = room,
                                            keyFingerprint = data.keyFingerprint,
                                            appLockEnabled = appLockEnabled,
                                            isBusy = isBusy,
                                            onRenameRoom = { name -> viewModel.renameRoom(room, name) },
                                            onSelectTheme = { themeId -> viewModel.updateTheme(room, themeId) },
                                            onToggleNotificationPreviews = { enabled ->
                                                viewModel.updateNotificationPreviews(room, enabled)
                                            },
                                            onToggleAppLock = viewModel::setAppLockEnabled,
                                            onRequestExitPrivate = { showExitConfirmDialog = true },
                                            onInstantReset = {
                                                viewModel.triggerInstantRoomReset(room, onSignOut)
                                            },
                                            onSignOut = onSignOut,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (showExitConfirmDialog) {
                        AlertDialog(
                            onDismissRequest = { if (!isBusy) showExitConfirmDialog = false },
                            icon = {
                                Icon(
                                    imageVector = Icons.Filled.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            },
                            title = { Text("Exit Private Room?") },
                            text = {
                                Text(
                                    "Warning: Exiting will permanently wipe ALL messages, photos, call/music/game history, and keys from this Private Room for BOTH of you.\n\nNothing will remain inside the Private Room, and both of you will return to Normal Friend Chat."
                                )
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        showExitConfirmDialog = false
                                        viewModel.exitAndClearPrivateRoom(room, onExitedToNormalChat)
                                    },
                                    enabled = !isBusy,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError,
                                    ),
                                    modifier = Modifier.testTag("confirm_exit_private_button"),
                                ) {
                                    Text("Confirm Exit & Clear All", fontWeight = FontWeight.SemiBold)
                                }
                            },
                            dismissButton = {
                                TextButton(
                                    onClick = { showExitConfirmDialog = false },
                                    enabled = !isBusy,
                                ) {
                                    Text("Stay in Private")
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivateRoomFallbackPane(
    title: String,
    message: String,
    onReturnToNormalChat: () -> Unit,
    showSpinner: Boolean = false,
) {
    val preset = LocalRoomThemePreset.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(preset.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (showSpinner) {
                CircularProgressIndicator(color = preset.primary)
            } else {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = null,
                    tint = preset.primary,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (showSpinner) {
                OutlinedButton(onClick = onReturnToNormalChat) {
                    Text("Return to Normal Chat")
                }
            } else {
                Button(onClick = onReturnToNormalChat) {
                    Text("Return to Normal Chat")
                }
            }
        }
    }
}
