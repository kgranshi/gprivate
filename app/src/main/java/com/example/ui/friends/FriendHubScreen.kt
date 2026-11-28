package com.example.ui.friends

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SupportAgent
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
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CatalogGame
import com.example.data.CatalogTheme
import com.example.data.CatalogTrack
import com.example.data.FamilyMessage
import com.example.data.FamilyRoom
import com.example.data.Friendship
import com.example.data.ResolvedAppUpdate
import com.example.data.UiState
import com.example.data.UserPresence
import com.example.ui.room.RoomThemeBackdrop
import com.example.ui.theme.LocalResolvedRoomTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun FriendHubScreen(
    uiState: UiState<FriendHubUiData>,
    familyUiData: FamilyUiData,
    familyIsBusy: Boolean,
    familyActionError: String?,
    familyStatusBanner: String?,
    familyMediaBytesCache: Map<String, ByteArray>,
    familyLoadingMediaIds: Set<String>,
    familyVoiceJoined: Boolean,
    familyVoiceMicMuted: Boolean,
    familyLocalSpeakerOn: Boolean,
    currentUserId: String,
    currentUserName: String,
    screenShieldEnabled: Boolean,
    autoLockTimeoutMinutes: Int,
    privatePresenceMode: String,
    selectedAppThemeId: String,
    catalogThemes: List<CatalogTheme>,
    typingIndicatorEnabled: Boolean,
    moodSharingEnabled: Boolean,
    myMoodStatus: String,
    availableAppUpdate: ResolvedAppUpdate?,
    checkingAppUpdate: Boolean,
    updateCheckMessage: String?,
    isBusy: Boolean,
    actionError: String?,
    statusBanner: String?,
    onClearError: () -> Unit,
    onClearBanner: () -> Unit,
    onPostLocalBanner: (String) -> Unit,
    onCheckForUpdates: () -> Unit,
    onSaveProfile: (String, String, String, String?) -> Unit,
    onToggleScreenShield: (Boolean) -> Unit,
    onSelectAutoLockTimeout: (Int) -> Unit,
    onLockAppNow: () -> Unit,
    onToggleTypingIndicator: (Boolean) -> Unit,
    onToggleMoodSharing: (Boolean) -> Unit,
    onUpdateMyMood: (String) -> Unit,
    onSelectAppTheme: (String) -> Unit,
    onSendFriendRequest: (String) -> Unit,
    onAcceptFriendRequest: (Friendship) -> Unit,
    onDeclineOrRemoveFriend: (Friendship) -> Unit,
    onReportUser: (Friendship, String, String) -> Unit,
    onOpenFriendChat: (Friendship) -> Unit,
    onAcceptPrivateRoomInvite: (Friendship) -> Unit,
    onDeclinePrivateRoomInvite: (Friendship) -> Unit,
    onToggleOrJoinFamilyVoice: (FamilyRoom) -> Unit,
    onLeaveFamilyVoice: (FamilyRoom) -> Unit,
    onToggleFamilySpeaker: () -> Unit,
    onClearFamilyError: () -> Unit,
    onClearFamilyBanner: () -> Unit,
    onOpenFamilyRoom: (String?) -> Unit,
    onCreateFamilyRoom: (String, List<Pair<String, String>>, List<String>) -> Unit,
    onAddFamilyMember: (FamilyRoom, String, String?) -> Unit,
    onLeaveFamilyRoom: (FamilyRoom) -> Unit,
    onSendFamilyMessage: (FamilyRoom, String, String, String) -> Unit,
    onSendFamilyMedia: (FamilyRoom, String, ByteArray, String, Int, String, String) -> Unit,
    onLoadFamilyMedia: (String, FamilyMessage, ((ByteArray) -> Unit)?) -> Unit,
    onToggleFamilyReaction: (String, FamilyMessage, String) -> Unit,
    onDeleteFamilyMessages: (String, List<FamilyMessage>) -> Unit,
    onPlayFamilyCatalogTrack: (FamilyRoom, CatalogTrack) -> Unit,
    onPlayFamilyBuiltInTrack: (FamilyRoom, String) -> Unit,
    onToggleFamilyMusicPlayPause: (FamilyRoom) -> Unit,
    onStartFamilyBuiltInGame: (FamilyRoom, String) -> Unit,
    onStartFamilyCatalogGame: (FamilyRoom, CatalogGame) -> Unit,
    onCloseFamilyGame: (FamilyRoom) -> Unit,
    onFamilyHtmlGameState: (FamilyRoom, String, String?) -> Unit,
    onFamilyHtmlGameWin: (FamilyRoom, String) -> Unit,
    onSubmitFamilyQuizOption: (FamilyRoom, List<CatalogGame>, Int) -> Unit,
    onSubmitFamilyScrambleGuess: (FamilyRoom, List<CatalogGame>, String) -> Unit,
    onUpdateFamilyTheme: (FamilyRoom, CatalogTheme?, String) -> Unit,
    onOpenAdminPanel: () -> Unit,
    onOpenSupportChat: () -> Unit = {},
    onSignOut: () -> Unit,
) {
    val resolvedTheme = LocalResolvedRoomTheme.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var searchInput by remember { mutableStateOf("") }
    var showProfileSettings by remember { mutableStateOf(false) }
    var hubTabIndex by remember { mutableIntStateOf(0) } // 0 = Friends, 1 = Family Room
    var longPressedFriend by remember { mutableStateOf<Friendship?>(null) }
    var reportingFriend by remember { mutableStateOf<Friendship?>(null) }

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

    Box(modifier = Modifier.fillMaxSize()) {
        RoomThemeBackdrop(
            theme = resolvedTheme,
            modifier = Modifier.fillMaxSize(),
        )

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = Color.Transparent,
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .statusBarsPadding()
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
            ) {
                when (uiState) {
                    is UiState.Loading -> {
                        CircularProgressIndicator(
                            color = resolvedTheme.primary,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }

                    is UiState.Error -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = uiState.message,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            OutlinedButton(onClick = onSignOut) {
                                Text("Sign Out")
                            }
                        }
                    }

                    is UiState.Success -> {
                        val data = uiState.data
                        val myProfile = data.myProfile
                        val effectiveName = if (data.isAdmin) {
                            "G Chat"
                        } else {
                            myProfile?.displayName?.takeIf { it.isNotBlank() } ?: currentUserName
                        }
                        val isAdult = myProfile?.ageVerified18Plus ?: true
                        val acceptedFriends = remember(data.friendships) {
                            data.friendships
                                .filter { it.status == "ACCEPTED" }
                        }
                        val visibleFriends = remember(acceptedFriends, data.isAdmin) {
                            acceptedFriends
                                .filter { data.isAdmin || !it.isAdminSupport }
                        }
                        val incomingRequests = data.friendships.filter {
                            it.status == "PENDING" && it.recipientUid == currentUserId
                        }
                        val outgoingRequests = data.friendships.filter {
                            it.status == "PENDING" && it.requesterUid == currentUserId
                        }
                        val privateInvites = if (isAdult) {
                            visibleFriends.filter { it.privateInviteStatus == "PENDING" }
                        } else emptyList()

                        val insideFamilyRoom = hubTabIndex == 1 && familyUiData.selectedRoom != null

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 620.dp)
                                .align(Alignment.TopCenter),
                        ) {
                            if (!insideFamilyRoom) {
                                // Clean Top Header: Profile Avatar + Name + Username + Settings/Admin
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.82f),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable { showProfileSettings = true }
                                                    .padding(vertical = 2.dp, horizontal = 2.dp)
                                                    .testTag("profile_header_button"),
                                            ) {
                                                Box(contentAlignment = Alignment.BottomEnd) {
                                                    UserAvatarCircle(
                                                        avatarBase64 = myProfile?.avatarBase64.orEmpty(),
                                                        displayName = effectiveName,
                                                        size = 44.dp,
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .size(18.dp)
                                                            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                                                            .border(1.5.dp, MaterialTheme.colorScheme.surfaceContainer, CircleShape),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Filled.Settings,
                                                            contentDescription = "Profile & App Settings",
                                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                            modifier = Modifier.size(11.dp),
                                                        )
                                                    }
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    ) {
                                                        Text(
                                                            text = effectiveName,
                                                            style = MaterialTheme.typography.titleMedium,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                        Box(
                                                            modifier = Modifier
                                                                .size(8.dp)
                                                                .background(
                                                                    if (data.myOnline) Color(0xFF34D399) else Color.Gray,
                                                                    CircleShape,
                                                                )
                                                        )
                                                    }
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    ) {
                                                        if (!myProfile?.username.isNullOrBlank()) {
                                                            Text(
                                                                text = "@${myProfile?.username} • Settings",
                                                                style = MaterialTheme.typography.labelMedium,
                                                                color = MaterialTheme.colorScheme.primary,
                                                            )
                                                        } else {
                                                            Text(
                                                                text = "Tap for Profile & Settings",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            )
                                                        }
                                                        if (moodSharingEnabled && myMoodStatus.isNotBlank()) {
                                                            Surface(
                                                                shape = RoundedCornerShape(8.dp),
                                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                                            ) {
                                                                Text(
                                                                    text = myMoodStatus,
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }

                                            if (data.isAdmin) {
                                                OutlinedButton(
                                                    onClick = onOpenAdminPanel,
                                                    shape = RoundedCornerShape(12.dp),
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                    modifier = Modifier.testTag("open_admin_panel_button"),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.AdminPanelSettings,
                                                        contentDescription = "Open Admin Panel",
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    Spacer(Modifier.size(4.dp))
                                                    Text("Admin")
                                                }
                                            }
                                        }

                                        // Segmented Navigation Tabs: Friends | Family Room
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            FilterChip(
                                                selected = hubTabIndex == 0,
                                                onClick = {
                                                    hubTabIndex = 0
                                                    onOpenFamilyRoom(null)
                                                },
                                                leadingIcon = {
                                                    Icon(Icons.Filled.Group, contentDescription = null, modifier = Modifier.size(18.dp))
                                                },
                                                label = { Text("Friends (${visibleFriends.size})") },
                                                modifier = Modifier.weight(1f).testTag("hub_tab_friends"),
                                            )
                                            FilterChip(
                                                selected = hubTabIndex == 1,
                                                onClick = { hubTabIndex = 1 },
                                                leadingIcon = {
                                                    Icon(Icons.Filled.FamilyRestroom, contentDescription = null, modifier = Modifier.size(18.dp))
                                                },
                                                label = { Text("Family Room (${familyUiData.rooms.size})") },
                                                modifier = Modifier.weight(1f).testTag("hub_tab_family"),
                                            )
                                        }

                                        // Compact Add Friend search right in the top Header Bar when on Friends tab
                                        if (hubTabIndex == 0) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                OutlinedTextField(
                                                    value = searchInput,
                                                    onValueChange = { searchInput = it },
                                                    placeholder = {
                                                        Text(
                                                            text = "Add friend by G Code (@username) or Gmail",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    },
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = Icons.Filled.PersonAdd,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(16.dp),
                                                        )
                                                    },
                                                    singleLine = true,
                                                    textStyle = MaterialTheme.typography.bodySmall,
                                                    shape = RoundedCornerShape(12.dp),
                                                    colors = OutlinedTextFieldDefaults.colors(
                                                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f),
                                                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.80f),
                                                    ),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .testTag("add_friend_input"),
                                                )
                                                Button(
                                                    onClick = {
                                                        onSendFriendRequest(searchInput)
                                                        searchInput = ""
                                                    },
                                                    enabled = !isBusy && searchInput.isNotBlank(),
                                                    shape = RoundedCornerShape(12.dp),
                                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                                    modifier = Modifier
                                                        .height(48.dp)
                                                        .testTag("send_friend_request_button"),
                                                ) {
                                                    Text("Add", fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (hubTabIndex == 1) {
                                val availableFamilyFriends = remember(visibleFriends, data.presenceByUid, currentUserId) {
                                    visibleFriends
                                        .filter { !it.isAdminSupport }
                                        .map {
                                            val pUid = it.partnerUidFor(currentUserId)
                                            val pName = resolveFriendDisplayName(it, data.presenceByUid[pUid], currentUserId, data.isAdmin)
                                            pUid to pName
                                        }
                                }
                                FamilyRoomScreen(
                                    uiData = familyUiData,
                                    currentUserId = currentUserId,
                                    availableFriends = availableFamilyFriends,
                                    isBusy = familyIsBusy,
                                    actionError = familyActionError,
                                    statusBanner = familyStatusBanner,
                                    mediaBytesCache = familyMediaBytesCache,
                                    loadingMediaIds = familyLoadingMediaIds,
                                    voiceJoined = familyVoiceJoined,
                                    voiceMicMuted = familyVoiceMicMuted,
                                    localSpeakerOn = familyLocalSpeakerOn,
                                    onToggleOrJoinVoice = onToggleOrJoinFamilyVoice,
                                    onLeaveVoice = onLeaveFamilyVoice,
                                    onToggleSpeaker = onToggleFamilySpeaker,
                                    onClearError = onClearFamilyError,
                                    onClearBanner = onClearFamilyBanner,
                                    onPostBanner = { msg ->
                                        scope.launch { snackbarHostState.showSnackbar(msg) }
                                    },
                                    onOpenRoom = onOpenFamilyRoom,
                                    onCreateRoom = onCreateFamilyRoom,
                                    onAddMember = onAddFamilyMember,
                                    onLeaveRoom = onLeaveFamilyRoom,
                                    onSendMessage = onSendFamilyMessage,
                                    onSendMediaMessage = onSendFamilyMedia,
                                    onLoadMedia = onLoadFamilyMedia,
                                    onToggleReaction = onToggleFamilyReaction,
                                    onDeleteMessages = onDeleteFamilyMessages,
                                    onPlayCatalogTrack = onPlayFamilyCatalogTrack,
                                    onPlayBuiltInTrack = onPlayFamilyBuiltInTrack,
                                    onToggleMusicPlayPause = onToggleFamilyMusicPlayPause,
                                    onStartBuiltInGame = onStartFamilyBuiltInGame,
                                    onStartCatalogGame = onStartFamilyCatalogGame,
                                    onCloseGame = onCloseFamilyGame,
                                    onHtmlGameState = onFamilyHtmlGameState,
                                    onHtmlGameWin = onFamilyHtmlGameWin,
                                    onSubmitQuizOption = onSubmitFamilyQuizOption,
                                    onSubmitScrambleGuess = onSubmitFamilyScrambleGuess,
                                    onUpdateFamilyTheme = onUpdateFamilyTheme,
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {

                                    // Incoming Private Room Invites Banner (18+ only)
                                    items(privateInvites, key = { "priv_${it.id}" }) { invite ->
                                        val isIncoming = invite.privateInviteByUid != currentUserId
                                        val pUid = invite.partnerUidFor(currentUserId)
                                        val partnerName = resolveFriendDisplayName(invite, data.presenceByUid[pUid], currentUserId, data.isAdmin)
                                        Card(
                                            shape = RoundedCornerShape(18.dp),
                                            colors = CardDefaults.cardColors(
                                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(18.dp)),
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(14.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                                    Text(
                                                        text = if (isIncoming) {
                                                            "$partnerName invited you to Private Room"
                                                        } else {
                                                            "Waiting for $partnerName to accept Private Room..."
                                                        },
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                }
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    modifier = Modifier.fillMaxWidth(),
                                                ) {
                                                    if (isIncoming) {
                                                        Button(
                                                            onClick = { onAcceptPrivateRoomInvite(invite) },
                                                            enabled = !isBusy,
                                                            modifier = Modifier.weight(1f).testTag("accept_private_invite_${invite.id}"),
                                                        ) {
                                                            Icon(Icons.Filled.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                                                            Spacer(Modifier.size(4.dp))
                                                            Text("Accept & Enter")
                                                        }
                                                    }
                                                    OutlinedButton(
                                                        onClick = { onDeclinePrivateRoomInvite(invite) },
                                                        enabled = !isBusy,
                                                        modifier = Modifier.testTag("decline_private_invite_${invite.id}"),
                                                    ) {
                                                        Text(if (isIncoming) "Decline" else "Cancel")
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Incoming Friend Requests
                                    if (incomingRequests.isNotEmpty()) {
                                        item {
                                            Text(
                                                text = "Friend Requests",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = resolvedTheme.onBackground,
                                            )
                                        }
                                        items(incomingRequests, key = { "req_${it.id}" }) { req ->
                                            Card(
                                                shape = RoundedCornerShape(16.dp),
                                                colors = CardDefaults.cardColors(
                                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
                                                ),
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        val reqUid = req.partnerUidFor(currentUserId)
                                                        val reqName = resolveFriendDisplayName(req, data.presenceByUid[reqUid], currentUserId, data.isAdmin)
                                                        Text(
                                                            text = reqName,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                        )
                                                        Text(
                                                            text = "Wants to connect with you",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    }
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        IconButton(
                                                            onClick = { onAcceptFriendRequest(req) },
                                                            modifier = Modifier
                                                                .background(MaterialTheme.colorScheme.tertiary, CircleShape)
                                                                .minimumInteractiveComponentSize()
                                                                .testTag("accept_friend_${req.id}"),
                                                        ) {
                                                            Icon(
                                                                Icons.Filled.Check,
                                                                contentDescription = "Accept friend request",
                                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                            )
                                                        }
                                                        IconButton(
                                                            onClick = { onDeclineOrRemoveFriend(req) },
                                                            modifier = Modifier
                                                                .background(MaterialTheme.colorScheme.error.copy(alpha = 0.2f), CircleShape)
                                                                .minimumInteractiveComponentSize()
                                                                .testTag("decline_friend_${req.id}"),
                                                        ) {
                                                            Icon(
                                                                Icons.Filled.Close,
                                                                contentDescription = "Decline friend request",
                                                                tint = MaterialTheme.colorScheme.error,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Outgoing Requests
                                    if (outgoingRequests.isNotEmpty()) {
                                        item {
                                            Text(
                                                text = "Sent Requests",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = resolvedTheme.onBackground,
                                            )
                                        }
                                        items(outgoingRequests, key = { "sent_${it.id}" }) { req ->
                                            Card(
                                                shape = RoundedCornerShape(16.dp),
                                                colors = CardDefaults.cardColors(
                                                    containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f)
                                                ),
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        val reqUid = req.partnerUidFor(currentUserId)
                                                        val reqName = resolveFriendDisplayName(req, data.presenceByUid[reqUid], currentUserId, data.isAdmin)
                                                        Text(
                                                            text = reqName,
                                                            style = MaterialTheme.typography.bodyLarge,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                        )
                                                        Text(
                                                            text = "Pending approval",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    }
                                                    TextButton(onClick = { onDeclineOrRemoveFriend(req) }) {
                                                        Text("Cancel", color = MaterialTheme.colorScheme.error)
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Clean Friends List (Admin Support moved into Settings -> Talking with G Chat)
                                    if (visibleFriends.isEmpty()) {
                                        item {
                                            Card(
                                                shape = RoundedCornerShape(18.dp),
                                                colors = CardDefaults.cardColors(
                                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f)
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .border(
                                                        1.dp,
                                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                                        RoundedCornerShape(18.dp),
                                                    ),
                                            ) {
                                                Text(
                                                    text = "No friends yet. Enter a friend's G Code (@username) or Gmail in the top bar to connect.",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.padding(18.dp),
                                                )
                                            }
                                        }
                                    } else {
                                        items(visibleFriends, key = { it.id }) { friend ->
                                            val partnerUid = friend.partnerUidFor(currentUserId)
                                            val presence = data.presenceByUid[partnerUid]
                                            val partnerName = resolveFriendDisplayName(friend, presence, currentUserId, data.isAdmin)
                                            val isOnlineNow = isPresenceOnline(presence)
                                            val isBusyInPrivate = isOnlineNow && presence?.activityStatus == "PRIVATE"
                                            val presenceText = formatPresenceText(presence)
                                            val hasActiveCall = friend.call.callStatus != "IDLE"

                                            val dotColor = when {
                                                isBusyInPrivate -> Color(0xFFF59E0B)
                                                isOnlineNow -> Color(0xFF34D399)
                                                else -> Color(0xFF6B7280)
                                            }
                                            val statusColor = when {
                                                isBusyInPrivate -> Color(0xFFF59E0B)
                                                isOnlineNow -> Color(0xFF34D399)
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            }

                                            Card(
                                                shape = RoundedCornerShape(18.dp),
                                                colors = CardDefaults.cardColors(
                                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f)
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .border(
                                                        1.dp,
                                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                                        RoundedCornerShape(18.dp),
                                                    )
                                                    .clip(RoundedCornerShape(18.dp))
                                                    .combinedClickable(
                                                        onClick = { onOpenFriendChat(friend) },
                                                        onLongClick = {
                                                            if (!friend.isAdminSupport) {
                                                                longPressedFriend = friend
                                                            }
                                                        },
                                                    )
                                                    .testTag("friend_card_${friend.id}"),
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                        modifier = Modifier.weight(1f),
                                                    ) {
                                                        Box(contentAlignment = Alignment.BottomEnd) {
                                                            UserAvatarCircle(
                                                                avatarBase64 = presence?.avatarBase64.orEmpty(),
                                                                displayName = partnerName,
                                                                size = 46.dp,
                                                            )
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(13.dp)
                                                                    .background(dotColor, CircleShape)
                                                                    .border(2.dp, MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
                                                            )
                                                        }

                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                            ) {
                                                                Text(
                                                                    text = partnerName,
                                                                    style = MaterialTheme.typography.titleMedium,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = MaterialTheme.colorScheme.onSurface,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                )
                                                                if (friend.isAdminSupport) {
                                                                    Surface(
                                                                        shape = RoundedCornerShape(6.dp),
                                                                        color = MaterialTheme.colorScheme.primaryContainer,
                                                                    ) {
                                                                        Row(
                                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                                            verticalAlignment = Alignment.CenterVertically,
                                                                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                                        ) {
                                                                            Icon(
                                                                                Icons.Filled.SupportAgent,
                                                                                contentDescription = null,
                                                                                modifier = Modifier.size(12.dp),
                                                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                                            )
                                                                            Text(
                                                                                text = "Support",
                                                                                style = MaterialTheme.typography.labelSmall,
                                                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                                            )
                                                                        }
                                                                    }
                                                                } else if (!presence?.username.isNullOrBlank()) {
                                                                    Text(
                                                                        text = "@${presence?.username}",
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        color = MaterialTheme.colorScheme.primary,
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis,
                                                                    )
                                                                }
                                                            }
                                                            Text(
                                                                text = when {
                                                                    hasActiveCall -> "Call ${friend.call.callStatus.lowercase()} • $presenceText"
                                                                    friend.isAdminSupport && !data.isAdmin -> "Admin Support • Text only • $presenceText"
                                                                    else -> presenceText
                                                                },
                                                                style = MaterialTheme.typography.bodySmall,
                                                                fontWeight = FontWeight.Medium,
                                                                color = statusColor,
                                                            )
                                                            if (!presence?.mood.isNullOrBlank()) {
                                                                Text(
                                                                    text = presence?.mood.orEmpty(),
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = MaterialTheme.colorScheme.secondary,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                )
                                                            }
                                                        }
                                                    }

                                                    Icon(
                                                        imageVector = if (hasActiveCall) Icons.Filled.Call else Icons.Filled.ChatBubble,
                                                        contentDescription = "Open chat",
                                                        tint = if (hasActiveCall) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(22.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        longPressedFriend?.let { friend ->
                            val friendName = resolveFriendDisplayName(
                                friend,
                                data.presenceByUid[friend.partnerUidFor(currentUserId)],
                                currentUserId,
                                data.isAdmin,
                            )
                            AlertDialog(
                                onDismissRequest = { longPressedFriend = null },
                                title = { Text(friendName) },
                                text = {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                longPressedFriend = null
                                                reportingFriend = friend
                                            },
                                            modifier = Modifier.fillMaxWidth().testTag("friend_longpress_report"),
                                        ) {
                                            Icon(Icons.Filled.Flag, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text("Report User to Admin")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                longPressedFriend = null
                                                onDeclineOrRemoveFriend(friend)
                                            },
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                            modifier = Modifier.fillMaxWidth().testTag("friend_longpress_remove"),
                                        ) {
                                            Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text("Remove Friend")
                                        }
                                    }
                                },
                                confirmButton = {},
                                dismissButton = {
                                    TextButton(onClick = { longPressedFriend = null }) { Text("Close") }
                                },
                            )
                        }

                        reportingFriend?.let { friend ->
                            val friendName = resolveFriendDisplayName(
                                friend,
                                data.presenceByUid[friend.partnerUidFor(currentUserId)],
                                currentUserId,
                                data.isAdmin,
                            )
                            var selectedReason by remember(friend.id) { mutableStateOf("Spam") }
                            var details by remember(friend.id) { mutableStateOf("") }
                            AlertDialog(
                                onDismissRequest = { reportingFriend = null },
                                icon = { Icon(Icons.Filled.Flag, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                title = { Text("Report $friendName") },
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
                                            onReportUser(friend, selectedReason, details)
                                            reportingFriend = null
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
                                    TextButton(onClick = { reportingFriend = null }) { Text("Cancel") }
                                },
                            )
                        }

                        if (showProfileSettings) {
                            ProfileSettingsDialog(
                                profile = myProfile,
                                myFriendCode = data.myFriendCode,
                                fallbackName = effectiveName,
                                isAdmin = data.isAdmin,
                                screenShieldEnabled = screenShieldEnabled,
                                autoLockTimeoutMinutes = autoLockTimeoutMinutes,
                                privatePresenceMode = privatePresenceMode,
                                typingIndicatorEnabled = typingIndicatorEnabled,
                                moodSharingEnabled = moodSharingEnabled,
                                selectedAppThemeId = selectedAppThemeId,
                                catalogThemes = catalogThemes,
                                availableAppUpdate = availableAppUpdate,
                                checkingAppUpdate = checkingAppUpdate,
                                updateCheckMessage = updateCheckMessage,
                                isBusy = isBusy,
                                onDismiss = { showProfileSettings = false },
                                onSaveProfile = onSaveProfile,
                                onToggleScreenShield = onToggleScreenShield,
                                onSelectAutoLockTimeout = onSelectAutoLockTimeout,
                                onLockAppNow = onLockAppNow,
                                onToggleTypingIndicator = onToggleTypingIndicator,
                                onToggleMoodSharing = onToggleMoodSharing,
                                onSelectAppTheme = onSelectAppTheme,
                                onCheckForUpdates = onCheckForUpdates,
                                onPostBanner = onPostLocalBanner,
                                onOpenAdminPanel = onOpenAdminPanel,
                                onOpenSupportChat = onOpenSupportChat,
                                onSignOut = onSignOut,
                            )
                        }
                    }
                }
            }
        }
    }
}

fun resolveFriendDisplayName(
    friendship: Friendship,
    presence: UserPresence?,
    currentUserId: String,
    isCurrentUserAdmin: Boolean,
): String {
    if (friendship.isAdminSupport && !isCurrentUserAdmin) return "G Chat"
    return presence?.displayName?.trim()?.takeIf { it.isNotBlank() }
        ?: friendship.partnerNameFor(currentUserId)
}

fun isPresenceOnline(presence: UserPresence?): Boolean {
    if (presence == null || !presence.online) return false
    val ageMs = System.currentTimeMillis() - presence.lastSeenMs
    return ageMs in 0L..120_000L
}

fun formatPresenceText(presence: UserPresence?): String {
    if (presence == null) return "Offline"
    if (isPresenceOnline(presence)) {
        return if (presence.activityStatus == "PRIVATE") "Busy in Private" else "Online now"
    }
    val diffMin = ((System.currentTimeMillis() - presence.lastSeenMs) / 60_000L).coerceAtLeast(0L)
    return when {
        presence.lastSeenMs <= 0L -> "Offline"
        diffMin < 1L -> "Last seen just now"
        diffMin < 60L -> "Last seen ${diffMin}m ago"
        diffMin < 1440L -> "Last seen ${diffMin / 60}h ago"
        else -> "Offline"
    }
}
