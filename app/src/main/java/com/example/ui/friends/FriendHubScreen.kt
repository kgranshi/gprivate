package com.example.ui.friends

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mood
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.ScreenshotMonitor
import androidx.compose.material.icons.filled.Shield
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.data.Friendship
import com.example.data.UiState
import com.example.data.UserPresence
import com.example.ui.theme.LocalRoomThemePreset
import kotlinx.coroutines.launch

@Composable
fun FriendHubScreen(
    uiState: UiState<FriendHubUiData>,
    currentUserId: String,
    currentUserName: String,
    screenShieldEnabled: Boolean,
    appLockEnabled: Boolean,
    typingIndicatorEnabled: Boolean,
    moodSharingEnabled: Boolean,
    myMoodStatus: String,
    isBusy: Boolean,
    actionError: String?,
    statusBanner: String?,
    onClearError: () -> Unit,
    onClearBanner: () -> Unit,
    onToggleScreenShield: (Boolean) -> Unit,
    onToggleAppLock: (Boolean) -> Unit,
    onToggleTypingIndicator: (Boolean) -> Unit,
    onToggleMoodSharing: (Boolean) -> Unit,
    onUpdateMyMood: (String) -> Unit,
    onSendFriendRequest: (String) -> Unit,
    onAcceptFriendRequest: (Friendship) -> Unit,
    onDeclineOrRemoveFriend: (Friendship) -> Unit,
    onOpenFriendChat: (Friendship) -> Unit,
    onInvitePrivateRoom: (Friendship) -> Unit,
    onAcceptPrivateRoomInvite: (Friendship) -> Unit,
    onDeclinePrivateRoomInvite: (Friendship) -> Unit,
    onEnterPrivateRoom: (Friendship) -> Unit,
    onOpenAdminPanel: () -> Unit,
    onSignOut: () -> Unit,
) {
    val preset = LocalRoomThemePreset.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var searchInput by remember { mutableStateOf("") }
    var showPrivacyDialog by remember { mutableStateOf(false) }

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
                .statusBarsPadding(),
        ) {
            when (uiState) {
                is UiState.Loading -> {
                    CircularProgressIndicator(
                        color = preset.primary,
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
                    val acceptedFriends = data.friendships.filter { it.status == "ACCEPTED" }
                    val incomingRequests = data.friendships.filter {
                        it.status == "PENDING" && it.recipientUid == currentUserId
                    }
                    val outgoingRequests = data.friendships.filter {
                        it.status == "PENDING" && it.requesterUid == currentUserId
                    }
                    val privateInvites = acceptedFriends.filter {
                        it.privateInviteStatus == "PENDING"
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 600.dp)
                            .align(Alignment.TopCenter),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        // Header Card
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .background(
                                                    if (data.myOnline) Color(0xFF34D399) else Color.Gray,
                                                    CircleShape,
                                                )
                                        )
                                        Text(
                                            text = currentUserName,
                                            style = MaterialTheme.typography.titleLarge,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    cm.setPrimaryClip(ClipData.newPlainText("Friend Code", data.myFriendCode))
                                                    scope.launch {
                                                        snackbarHostState.showSnackbar("Friend Code ${data.myFriendCode} copied.")
                                                    }
                                                }
                                                .testTag("copy_my_friend_code"),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    text = "My Code: ${data.myFriendCode}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                                Icon(
                                                    imageVector = Icons.Filled.ContentCopy,
                                                    contentDescription = "Copy friend code",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                            }
                                        }
                                        if (moodSharingEnabled && myMoodStatus.isNotBlank()) {
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                                modifier = Modifier.clickable { showPrivacyDialog = true },
                                            ) {
                                                Text(
                                                    text = myMoodStatus,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    IconButton(
                                        onClick = { showPrivacyDialog = true },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("privacy_shield_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Shield,
                                            contentDescription = "Privacy settings",
                                            tint = if (screenShieldEnabled || appLockEnabled) {
                                                MaterialTheme.colorScheme.tertiary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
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
                                    IconButton(
                                        onClick = onSignOut,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("friends_sign_out_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Logout,
                                            contentDescription = "Sign out",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }

                        // Auto-Connect Private Room Invites Banner
                        items(privateInvites, key = { "priv_${it.id}" }) { invite ->
                            val isIncoming = invite.privateInviteByUid != currentUserId
                            val partnerName = invite.partnerNameFor(currentUserId)
                            Card(
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.5.dp,
                                        MaterialTheme.colorScheme.primary,
                                        RoundedCornerShape(20.dp),
                                    ),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Lock,
                                            contentDescription = "Private room invite",
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (isIncoming) {
                                                    "$partnerName invited you to a Private Room"
                                                } else {
                                                    "Waiting for $partnerName to accept Private Room..."
                                                },
                                                style = MaterialTheme.typography.titleMedium,
                                            )
                                            Text(
                                                text = if (isIncoming) {
                                                    "Key is auto-generated. Tap Accept to connect automatically — no manual code needed."
                                                } else {
                                                    "Auto-connect will open the Private Room as soon as $partnerName accepts."
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        if (isIncoming) {
                                            Button(
                                                onClick = { onAcceptPrivateRoomInvite(invite) },
                                                enabled = !isBusy,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .testTag("accept_private_invite_${invite.id}"),
                                            ) {
                                                Icon(Icons.Filled.Shield, contentDescription = null)
                                                Spacer(Modifier.size(6.dp))
                                                Text("Accept & Auto-Connect")
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = { onDeclinePrivateRoomInvite(invite) },
                                            enabled = !isBusy,
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("decline_private_invite_${invite.id}"),
                                        ) {
                                            Text(if (isIncoming) "Decline" else "Cancel Invite")
                                        }
                                    }
                                }
                            }
                        }

                        // Add Friend Card
                        item {
                            Card(
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.PersonAdd,
                                            contentDescription = "Add friend",
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                        Text(
                                            text = "Add a Friend",
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                    }
                                    OutlinedTextField(
                                        value = searchInput,
                                        onValueChange = { searchInput = it },
                                        label = { Text("Partner's Gmail or Friend Code (G-XXXXXX)") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("add_friend_input"),
                                    )
                                    Button(
                                        onClick = {
                                            onSendFriendRequest(searchInput)
                                            searchInput = ""
                                        },
                                        enabled = !isBusy && searchInput.isNotBlank(),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("send_friend_request_button"),
                                    ) {
                                        Text("Send Friend Request", fontWeight = FontWeight.SemiBold)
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
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                            }
                            items(incomingRequests, key = { "req_${it.id}" }) { req ->
                                Card(
                                    shape = RoundedCornerShape(18.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = req.partnerNameFor(currentUserId),
                                                style = MaterialTheme.typography.titleMedium,
                                            )
                                            Text(
                                                text = "Wants to be your friend",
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

                        // Outgoing Sent Requests
                        if (outgoingRequests.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Sent Requests",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                            }
                            items(outgoingRequests, key = { "sent_${it.id}" }) { req ->
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainer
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
                                            Text(
                                                text = req.partnerNameFor(currentUserId),
                                                style = MaterialTheme.typography.bodyLarge,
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

                        // Permanent Friends List
                        item {
                            Text(
                                text = "Friends (${acceptedFriends.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                        }

                        if (acceptedFriends.isEmpty()) {
                            item {
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "No friends added yet. Share your Friend Code (${data.myFriendCode}) or enter your partner's Gmail above to connect permanently.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(18.dp),
                                    )
                                }
                            }
                        } else {
                            items(acceptedFriends, key = { it.id }) { friend ->
                                val partnerUid = friend.partnerUidFor(currentUserId)
                                val partnerName = friend.partnerNameFor(currentUserId)
                                val presence = data.presenceByUid[partnerUid]
                                val isOnlineNow = isPresenceOnline(presence)
                                val presenceText = formatPresenceText(presence)
                                val hasActiveCall = friend.call.callStatus != "IDLE"

                                Card(
                                    shape = RoundedCornerShape(22.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(22.dp))
                                        .clickable { onOpenFriendChat(friend) }
                                        .testTag("friend_card_${friend.id}"),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Box(contentAlignment = Alignment.BottomEnd) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(46.dp)
                                                            .background(
                                                                MaterialTheme.colorScheme.primaryContainer,
                                                                CircleShape,
                                                            ),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Text(
                                                            text = partnerName.take(1).uppercase(),
                                                            style = MaterialTheme.typography.titleLarge,
                                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        )
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .size(14.dp)
                                                            .background(
                                                                if (isOnlineNow) Color(0xFF34D399) else Color(0xFF6B7280),
                                                                CircleShape,
                                                            )
                                                            .border(
                                                                2.dp,
                                                                MaterialTheme.colorScheme.surfaceContainer,
                                                                CircleShape,
                                                            )
                                                    )
                                                }

                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = partnerName,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        text = if (hasActiveCall) {
                                                            "Call ${friend.call.callStatus.lowercase()} • $presenceText"
                                                        } else {
                                                            presenceText
                                                        },
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = if (isOnlineNow) Color(0xFF34D399)
                                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    if (!presence?.mood.isNullOrBlank()) {
                                                        Text(
                                                            text = "Mood: ${presence?.mood}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.secondary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }
                                            }

                                            IconButton(
                                                onClick = { onOpenFriendChat(friend) },
                                                modifier = Modifier.minimumInteractiveComponentSize(),
                                            ) {
                                                Icon(
                                                    imageVector = if (hasActiveCall) Icons.Filled.Call else Icons.Filled.ChatBubble,
                                                    contentDescription = "Open chat and calls",
                                                    tint = if (hasActiveCall) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            OutlinedButton(
                                                onClick = { onOpenFriendChat(friend) },
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.weight(1f).height(44.dp),
                                            ) {
                                                Text("Chat & Call")
                                            }

                                            when (friend.privateInviteStatus) {
                                                "ACTIVE" -> {
                                                    Button(
                                                        onClick = { onEnterPrivateRoom(friend) },
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = MaterialTheme.colorScheme.tertiary,
                                                            contentColor = MaterialTheme.colorScheme.onPrimary,
                                                        ),
                                                        shape = RoundedCornerShape(12.dp),
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .height(44.dp)
                                                            .testTag("enter_private_room_${friend.id}"),
                                                    ) {
                                                        Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.size(4.dp))
                                                        Text("Enter Private")
                                                    }
                                                }

                                                "PENDING" -> {
                                                    OutlinedButton(
                                                        onClick = {
                                                            if (friend.privateInviteByUid != currentUserId) {
                                                                onAcceptPrivateRoomInvite(friend)
                                                            }
                                                        },
                                                        enabled = friend.privateInviteByUid != currentUserId && !isBusy,
                                                        shape = RoundedCornerShape(12.dp),
                                                        modifier = Modifier.weight(1f).height(44.dp),
                                                    ) {
                                                        Text(
                                                            if (friend.privateInviteByUid != currentUserId) "Accept Private"
                                                            else "Invited..."
                                                        )
                                                    }
                                                }

                                                else -> {
                                                    Button(
                                                        onClick = { onInvitePrivateRoom(friend) },
                                                        enabled = !isBusy,
                                                        shape = RoundedCornerShape(12.dp),
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .height(44.dp)
                                                            .testTag("go_private_${friend.id}"),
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
                    }
                }
            }
        }

        if (showPrivacyDialog) {
            var moodDraft by remember(myMoodStatus) { mutableStateOf(myMoodStatus) }
            val quickMoods = listOf("😊 Happy", "🎧 Vibing", "💼 Busy", "❤️ Missing You", "🌙 Late Night")

            AlertDialog(
                onDismissRequest = { showPrivacyDialog = false },
                icon = {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                title = { Text("Privacy & Chat Settings") },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ScreenshotMonitor,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                )
                                Column {
                                    Text("Block Screenshots & Recording", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Enables Android FLAG_SECURE across chats & calls (always forced ON inside Private Room).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Switch(
                                checked = screenShieldEnabled,
                                onCheckedChange = onToggleScreenShield,
                                modifier = Modifier.testTag("hub_screen_shield_switch"),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Column {
                                    Text("Biometric / PIN App Lock", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Require fingerprint, face, or device PIN whenever reopening the app.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Switch(
                                checked = appLockEnabled,
                                onCheckedChange = onToggleAppLock,
                                modifier = Modifier.testTag("hub_app_lock_switch"),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.EditNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                )
                                Column {
                                    Text("Share Typing Indicator", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Show \"typing...\" to your friend while composing a message.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Switch(
                                checked = typingIndicatorEnabled,
                                onCheckedChange = onToggleTypingIndicator,
                                modifier = Modifier.testTag("hub_typing_switch"),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Mood,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Column {
                                    Text("Share Live Mood Status", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Let friends see your quick mood badge in Normal & Private rooms.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Switch(
                                checked = moodSharingEnabled,
                                onCheckedChange = onToggleMoodSharing,
                                modifier = Modifier.testTag("hub_mood_switch"),
                            )
                        }

                        if (moodSharingEnabled) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                quickMoods.forEach { presetMood ->
                                    FilterChip(
                                        selected = myMoodStatus == presetMood,
                                        onClick = {
                                            moodDraft = presetMood
                                            onUpdateMyMood(presetMood)
                                        },
                                        label = { Text(presetMood) },
                                    )
                                }
                                FilterChip(
                                    selected = myMoodStatus.isBlank(),
                                    onClick = {
                                        moodDraft = ""
                                        onUpdateMyMood("")
                                    },
                                    label = { Text("Clear") },
                                )
                            }
                            OutlinedTextField(
                                value = moodDraft,
                                onValueChange = { moodDraft = it.take(40) },
                                label = { Text("Custom mood (max 40 chars)") },
                                singleLine = true,
                                trailingIcon = {
                                    TextButton(onClick = { onUpdateMyMood(moodDraft) }) {
                                        Text("Save")
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showPrivacyDialog = false }) {
                        Text("Done")
                    }
                },
            )
        }
    }
}

fun isPresenceOnline(presence: UserPresence?): Boolean {
    if (presence == null || !presence.online) return false
    val ageMs = System.currentTimeMillis() - presence.lastSeenMs
    return ageMs in 0L..120_000L
}

fun formatPresenceText(presence: UserPresence?): String {
    if (presence == null) return "Offline"
    if (isPresenceOnline(presence)) return "Online now"
    val diffMin = ((System.currentTimeMillis() - presence.lastSeenMs) / 60_000L).coerceAtLeast(0L)
    return when {
        presence.lastSeenMs <= 0L -> "Offline"
        diffMin < 1L -> "Last seen just now"
        diffMin < 60L -> "Last seen ${diffMin}m ago"
        diffMin < 1440L -> "Last seen ${diffMin / 60}h ago"
        else -> "Offline"
    }
}
