package com.example.ui.admin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SettingsInputAntenna
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.data.AppUpdateConfig
import com.example.data.CatalogGame
import com.example.data.CatalogTrack
import com.example.data.UserProfile
import com.example.data.UserReport
import com.example.data.WebRtcIceConfig
import com.example.ui.theme.LocalRoomThemePreset

@Composable
fun AdminPanelScreen(
    viewModel: AdminViewModel,
    currentUserId: String,
    onCloseAdminPanel: () -> Unit,
) {
    BackHandler {
        viewModel.stopPreview()
        onCloseAdminPanel()
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.stopPreview() }
    }

    val state by viewModel.dashboardState.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val actionError by viewModel.actionError.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val previewingUrl by viewModel.previewingUrl.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val preset = LocalRoomThemePreset.current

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

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets.navigationBars,
        containerColor = preset.background,
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                windowInsets = WindowInsets.navigationBars,
            ) {
                AdminTab.entries.forEach { tab ->
                    val icon = when (tab) {
                        AdminTab.USERS -> Icons.Filled.ManageAccounts
                        AdminTab.MUSIC -> Icons.Filled.LibraryMusic
                        AdminTab.GAMES -> Icons.Filled.SportsEsports
                        AdminTab.THEMES -> Icons.Filled.Palette
                        AdminTab.CALL_TURN -> Icons.Filled.SettingsInputAntenna
                    }
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { viewModel.selectTab(tab) },
                        icon = { Icon(icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                        modifier = Modifier.testTag("admin_tab_${tab.name.lowercase()}"),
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
                        listOf(preset.ambientGlowTop, preset.background, preset.ambientGlowBottom)
                    )
                )
                .padding(innerPadding)
                .statusBarsPadding(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        onClick = {
                            viewModel.stopPreview()
                            onCloseAdminPanel()
                        },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("admin_back_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Friends")
                    }
                    Icon(
                        imageVector = Icons.Filled.AdminPanelSettings,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Admin Control Studio", style = MaterialTheme.typography.titleLarge)
                        val openReports = state.reports.count { it.status == "OPEN" }
                        Text(
                            text = "${state.users.size} users • $openReports reports • ${state.tracks.size} MP3s • ${state.games.size} games • ${state.themes.size} themes",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (selectedTab) {
                        AdminTab.USERS -> AdminUsersTab(
                            users = state.users,
                            reports = state.reports,
                            currentUserId = currentUserId,
                            isBusy = isBusy,
                            onBanUser = { uid, reason -> viewModel.setUserBan(uid, true, reason) },
                            onUnbanUser = { uid -> viewModel.setUserBan(uid, false, "") },
                            onUpdateReportStatus = viewModel::updateReportStatus,
                            onBanReportedUser = viewModel::banReportedUser,
                        )

                        AdminTab.MUSIC -> AdminMusicTab(
                            tracks = state.tracks,
                            isBusy = isBusy,
                            previewingUrl = previewingUrl,
                            onPreviewUrl = viewModel::togglePreviewMp3,
                            onAddTrack = viewModel::addMp3Track,
                            onToggleActive = viewModel::toggleTrackActive,
                            onDeleteTrack = viewModel::deleteTrack,
                        )

                        AdminTab.GAMES -> AdminGamesTab(
                            games = state.games,
                            isBusy = isBusy,
                            onAddGame = viewModel::addCustomGame,
                            onToggleActive = viewModel::toggleGameActive,
                            onDeleteGame = viewModel::deleteGame,
                        )

                        AdminTab.THEMES -> AdminThemesTab(
                            themes = state.themes,
                            isBusy = isBusy,
                            onAddTheme = viewModel::saveCustomTheme,
                            onToggleActive = viewModel::toggleThemeActive,
                            onDeleteTheme = viewModel::deleteTheme,
                        )

                        AdminTab.CALL_TURN -> AdminCallTurnTab(
                            config = state.iceConfig,
                            appUpdateConfig = state.appUpdateConfig,
                            isBusy = isBusy,
                            onSaveConfig = viewModel::saveWebRtcIceConfig,
                            onSaveAppUpdate = viewModel::saveAppUpdateConfig,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminUsersTab(
    users: List<UserProfile>,
    reports: List<UserReport>,
    currentUserId: String,
    isBusy: Boolean,
    onBanUser: (String, String) -> Unit,
    onUnbanUser: (String) -> Unit,
    onUpdateReportStatus: (String, String) -> Unit,
    onBanReportedUser: (UserReport) -> Unit,
) {
    var subMode by remember { mutableIntStateOf(0) } // 0 = Users, 1 = Reports
    var search by remember { mutableStateOf("") }
    var banTarget by remember { mutableStateOf<UserProfile?>(null) }
    var banReasonDraft by remember { mutableStateOf("") }

    val openReportsCount = remember(reports) { reports.count { it.status == "OPEN" } }
    val filtered = remember(users, search) {
        val q = search.trim()
        if (q.isEmpty()) users
        else users.filter {
            it.displayName.contains(q, ignoreCase = true) ||
                it.username.contains(q, ignoreCase = true) ||
                it.email.contains(q, ignoreCase = true) ||
                it.friendCode.contains(q, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilterChip(
                    selected = subMode == 0,
                    onClick = { subMode = 0 },
                    label = { Text("Users (${users.size})") },
                    modifier = Modifier.testTag("admin_users_subtab"),
                )
                FilterChip(
                    selected = subMode == 1,
                    onClick = { subMode = 1 },
                    leadingIcon = { Icon(Icons.Filled.Flag, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Reports ($openReportsCount open)") },
                    modifier = Modifier.testTag("admin_reports_subtab"),
                )
            }
        }

        if (subMode == 0) {
            item {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Search by name, @username, email or Friend Code") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_user_search"),
                )
            }

            items(filtered, key = { it.userId }) { user ->
                val isSelf = user.userId == currentUserId
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (user.banned) {
                            MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (user.banned) MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                            RoundedCornerShape(18.dp),
                        ),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = user.displayName + if (isSelf) " (You • Admin)" else "",
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (user.banned) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.tertiary.copy(alpha = 0.2f),
                                ) {
                                    Text(
                                        text = if (user.banned) "BANNED" else "ACTIVE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (user.banned) MaterialTheme.colorScheme.onError
                                        else MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (user.ageVerified18Plus) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    },
                                ) {
                                    Text(
                                        text = if (user.ageVerified18Plus) "18+" else "Under 18",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            if (user.username.isNotBlank()) {
                                Text(
                                    text = "@${user.username}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            if (user.email.isNotBlank()) {
                                Text(
                                    text = "Email: ${user.email}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = "Code: ${user.friendCode}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (user.banned && user.banReason.isNotBlank()) {
                                Text(
                                    text = "Reason: ${user.banReason}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }

                        if (!isSelf) {
                            if (user.banned) {
                                OutlinedButton(
                                    onClick = { onUnbanUser(user.userId) },
                                    enabled = !isBusy,
                                    modifier = Modifier.testTag("unban_user_${user.userId}"),
                                ) {
                                    Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Unban")
                                }
                            } else {
                                Button(
                                    onClick = {
                                        banTarget = user
                                        banReasonDraft = "Violation of room rules"
                                    },
                                    enabled = !isBusy,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError,
                                    ),
                                    modifier = Modifier.testTag("ban_user_${user.userId}"),
                                ) {
                                    Icon(Icons.Filled.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Ban")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (reports.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "No user reports submitted yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(18.dp),
                        )
                    }
                }
            } else {
                items(reports, key = { it.id }) { report ->
                    val isOpen = report.status == "OPEN"
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isOpen) {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.08f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            }
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${report.reporterName} reported ${report.reportedName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isOpen) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Text(
                                        text = report.status,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isOpen) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Text(
                                text = "Reason: ${report.reason}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (report.details.isNotBlank()) {
                                Text(
                                    text = report.details,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (isOpen) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { onBanReportedUser(report) },
                                        enabled = !isBusy,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.error,
                                            contentColor = MaterialTheme.colorScheme.onError,
                                        ),
                                    ) {
                                        Text("Ban User")
                                    }
                                    OutlinedButton(
                                        onClick = { onUpdateReportStatus(report.id, "RESOLVED") },
                                        enabled = !isBusy,
                                    ) {
                                        Text("Resolve")
                                    }
                                    TextButton(
                                        onClick = { onUpdateReportStatus(report.id, "DISMISSED") },
                                        enabled = !isBusy,
                                    ) {
                                        Text("Dismiss")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    banTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { banTarget = null },
            title = { Text("Ban ${target.displayName}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Banned users are immediately blocked from chatting, calling, or entering any Private Room.")
                    OutlinedTextField(
                        value = banReasonDraft,
                        onValueChange = { banReasonDraft = it },
                        label = { Text("Ban reason shown to user") },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onBanUser(target.userId, banReasonDraft)
                        banTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text("Confirm Ban")
                }
            },
            dismissButton = {
                TextButton(onClick = { banTarget = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdminMusicTab(
    tracks: List<CatalogTrack>,
    isBusy: Boolean,
    previewingUrl: String?,
    onPreviewUrl: (String) -> Unit,
    onAddTrack: (String, String, String, String, String) -> Unit,
    onToggleActive: (CatalogTrack) -> Unit,
    onDeleteTrack: (String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }
    var mood by remember { mutableStateOf("Romantic") }
    var mp3Url by remember { mutableStateOf("") }
    var audienceScope by remember { mutableStateOf("BOTH") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Add MP3 Song to Rooms", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Paste any direct HTTPS .mp3 URL (e.g. Cloudflare R2, Firebase Storage, or CDN). Test-play before publishing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Song Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_song_title"),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = artist,
                            onValueChange = { artist = it },
                            label = { Text("Artist") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("admin_song_artist"),
                        )
                        OutlinedTextField(
                            value = mood,
                            onValueChange = { mood = it },
                            label = { Text("Mood") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("admin_song_mood"),
                        )
                    }
                    OutlinedTextField(
                        value = mp3Url,
                        onValueChange = { mp3Url = it },
                        label = { Text("Direct HTTPS MP3 URL (https://...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_song_url"),
                    )
                    Text("Room Availability", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            "BOTH" to "All Rooms",
                            "FAMILY_ONLY" to "Family Safe Only",
                            "PRIVATE_ADULT" to "18+ Private Only",
                        ).forEach { (scopeKey, lbl) ->
                            FilterChip(
                                selected = audienceScope == scopeKey,
                                onClick = { audienceScope = scopeKey },
                                label = { Text(lbl) },
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        val isPreviewingThis = previewingUrl == mp3Url.trim() && mp3Url.isNotBlank()
                        OutlinedButton(
                            onClick = { onPreviewUrl(mp3Url) },
                            enabled = mp3Url.trim().startsWith("https://"),
                            modifier = Modifier.height(48.dp),
                        ) {
                            Icon(
                                imageVector = if (isPreviewingThis) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                contentDescription = null,
                            )
                            Spacer(Modifier.size(4.dp))
                            Text(if (isPreviewingThis) "Stop" else "Test Play")
                        }
                        Button(
                            onClick = {
                                onAddTrack(title, artist, mood, mp3Url, audienceScope)
                                title = ""
                                artist = ""
                                mp3Url = ""
                            },
                            enabled = !isBusy && title.isNotBlank() && mp3Url.trim().startsWith("https://"),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("admin_publish_song_button"),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(Modifier.size(6.dp))
                            Text("Publish MP3")
                        }
                    }
                }
            }
        }

        item {
            Text("Published Admin MP3 Songs (${tracks.size})", style = MaterialTheme.typography.titleMedium)
        }

        items(tracks, key = { it.trackId }) { track ->
            val playingThis = previewingUrl == track.mp3Url
            val scopeLabel = when (track.audienceScope) {
                "FAMILY_ONLY" -> "Family Safe"
                "PRIVATE_ADULT" -> "18+ Private"
                else -> "All Rooms"
            }
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = "${track.artist} • ${track.mood} • $scopeLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onPreviewUrl(track.mp3Url) }) {
                            Icon(
                                imageVector = if (playingThis) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                contentDescription = "Preview MP3",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Switch(
                            checked = track.active,
                            onCheckedChange = { onToggleActive(track) },
                        )
                        IconButton(onClick = { onDeleteTrack(track.trackId) }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete song", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdminGamesTab(
    games: List<CatalogGame>,
    isBusy: Boolean,
    onAddGame: (String, String, String, List<String>, String) -> Unit,
    onToggleActive: (CatalogGame) -> Unit,
    onDeleteGame: (String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var templateType by remember { mutableStateOf("TRUTH_OR_DARE") }
    var audienceScope by remember { mutableStateOf("BOTH") }
    val prompts = remember { mutableStateListOf<String>() }

    // Builder fields per template
    var htmlGameUrl by remember { mutableStateOf("") }

    var tdKind by remember { mutableStateOf("TRUTH") }
    var tdPrompt by remember { mutableStateOf("") }

    var wsWord by remember { mutableStateOf("") }
    var wsHint by remember { mutableStateOf("") }

    var qText by remember { mutableStateOf("") }
    var qOptA by remember { mutableStateOf("") }
    var qOptB by remember { mutableStateOf("") }
    var qOptC by remember { mutableStateOf("") }
    var qCorrectIdx by remember { mutableIntStateOf(0) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Custom Game Builder", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Publish custom card games or your own HTML5 / Cloudflare Pages web-app games directly inside every Private Room.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            "TRUTH_OR_DARE" to "Truth/Dare",
                            "COUPLE_QUIZ" to "Quiz",
                            "WORD_SCRAMBLE" to "Word Game",
                            "HTML_WEB_GAME" to "HTML5 / Cloudflare",
                        ).forEach { (type, label) ->
                            FilterChip(
                                selected = templateType == type,
                                onClick = {
                                    if (templateType != type) {
                                        templateType = type
                                        prompts.clear()
                                    }
                                },
                                label = { Text(label) },
                            )
                        }
                    }

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Game Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_game_title"),
                    )
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Short Description") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    when (templateType) {
                        "HTML_WEB_GAME" -> {
                            OutlinedTextField(
                                value = htmlGameUrl,
                                onValueChange = { htmlGameUrl = it },
                                label = { Text("Cloudflare / HTML5 Web-App URL (https://...)") },
                                placeholder = { Text("https://my-games.pages.dev/chess") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("admin_html_game_url"),
                            )
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "Runs strictly inside the Private Room WebView (external links & downloads blocked). Your web game can sync turns via window.GPrivateRoomBridge.sendState(json, nextTurn), win via reportWin('P1'|'P2'|'DRAW'), and listen on window.onRoomGameState(boardJson, ctx).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }

                        "TRUTH_OR_DARE" -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = tdKind == "TRUTH",
                                    onClick = { tdKind = "TRUTH" },
                                    label = { Text("Truth") },
                                )
                                FilterChip(
                                    selected = tdKind == "DARE",
                                    onClick = { tdKind = "DARE" },
                                    label = { Text("Dare") },
                                )
                            }
                            OutlinedTextField(
                                value = tdPrompt,
                                onValueChange = { tdPrompt = it },
                                label = { Text("Prompt text") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedButton(
                                onClick = {
                                    if (tdPrompt.isNotBlank()) {
                                        prompts.add("$tdKind||${tdPrompt.trim().replace("||", " ")}")
                                        tdPrompt = ""
                                    }
                                },
                                enabled = tdPrompt.isNotBlank() && prompts.size < 30,
                            ) {
                                Text("Add Card (${prompts.size}/30)")
                            }
                        }

                        "WORD_SCRAMBLE" -> {
                            OutlinedTextField(
                                value = wsWord,
                                onValueChange = { wsWord = it },
                                label = { Text("Secret Word (e.g. SUNSET)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = wsHint,
                                onValueChange = { wsHint = it },
                                label = { Text("Hint / Clue") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedButton(
                                onClick = {
                                    if (wsWord.isNotBlank() && wsHint.isNotBlank()) {
                                        prompts.add("${wsWord.trim().uppercase().replace("||", "")}||${wsHint.trim().replace("||", " ")}")
                                        wsWord = ""
                                        wsHint = ""
                                    }
                                },
                                enabled = wsWord.isNotBlank() && wsHint.isNotBlank() && prompts.size < 30,
                            ) {
                                Text("Add Word (${prompts.size}/30)")
                            }
                        }

                        else -> {
                            OutlinedTextField(
                                value = qText,
                                onValueChange = { qText = it },
                                label = { Text("Quiz Question") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = qOptA,
                                onValueChange = { qOptA = it },
                                label = { Text("Option A") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = qOptB,
                                onValueChange = { qOptB = it },
                                label = { Text("Option B") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = qOptC,
                                onValueChange = { qOptC = it },
                                label = { Text("Option C") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text("Correct:", style = MaterialTheme.typography.labelMedium)
                                listOf(0 to "A", 1 to "B", 2 to "C").forEach { (idx, lbl) ->
                                    FilterChip(
                                        selected = qCorrectIdx == idx,
                                        onClick = { qCorrectIdx = idx },
                                        label = { Text(lbl) },
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    if (qText.isNotBlank() && qOptA.isNotBlank() && qOptB.isNotBlank() && qOptC.isNotBlank()) {
                                        prompts.add(
                                            listOf(
                                                qText.trim().replace("||", " "),
                                                qOptA.trim().replace("||", " "),
                                                qOptB.trim().replace("||", " "),
                                                qOptC.trim().replace("||", " "),
                                                qCorrectIdx.toString(),
                                            ).joinToString("||")
                                        )
                                        qText = ""
                                        qOptA = ""
                                        qOptB = ""
                                        qOptC = ""
                                    }
                                },
                                enabled = qText.isNotBlank() && qOptA.isNotBlank() && qOptB.isNotBlank() && qOptC.isNotBlank() && prompts.size < 30,
                            ) {
                                Text("Add Question (${prompts.size}/30)")
                            }
                        }
                    }

                    if (prompts.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Items queued (${prompts.size}):", style = MaterialTheme.typography.labelMedium)
                            prompts.forEachIndexed { idx, p ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = "${idx + 1}. ${p.replace("||", " • ")}",
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(
                                            onClick = { prompts.removeAt(idx) },
                                            modifier = Modifier.size(28.dp),
                                        ) {
                                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove item", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Text("Room Availability (Audience Scope)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            "BOTH" to "All Rooms",
                            "FAMILY_ONLY" to "Family Safe Only",
                            "PRIVATE_ADULT" to "18+ Private Only",
                        ).forEach { (scopeKey, lbl) ->
                            FilterChip(
                                selected = audienceScope == scopeKey,
                                onClick = { audienceScope = scopeKey },
                                label = { Text(lbl) },
                            )
                        }
                    }

                    val canPublish = if (templateType == "HTML_WEB_GAME") {
                        !isBusy && title.isNotBlank() && htmlGameUrl.trim().startsWith("https://")
                    } else {
                        !isBusy && title.isNotBlank() && prompts.isNotEmpty()
                    }
                    Button(
                        onClick = {
                            val finalList = if (templateType == "HTML_WEB_GAME") {
                                listOf(htmlGameUrl.trim())
                            } else {
                                prompts.toList()
                            }
                            onAddGame(title, description, templateType, finalList, audienceScope)
                            title = ""
                            description = ""
                            htmlGameUrl = ""
                            prompts.clear()
                        },
                        enabled = canPublish,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_publish_game_button"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.size(6.dp))
                        Text("Publish Game")
                    }
                }
            }
        }

        item {
            Text("Published Custom Games (${games.size})", style = MaterialTheme.typography.titleMedium)
        }

        items(games, key = { it.gameId }) { game ->
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(game.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val scopeLabel = when (game.audienceScope) {
                            "FAMILY_ONLY" -> "Family Safe"
                            "PRIVATE_ADULT" -> "18+ Private"
                            else -> "All Rooms"
                        }
                        val metaLabel = if (game.templateType == "HTML_WEB_GAME") {
                            "$scopeLabel • HTML5 • ${game.prompts.firstOrNull().orEmpty()}"
                        } else {
                            "$scopeLabel • ${game.templateType.replace('_', ' ')} • ${game.prompts.size} items"
                        }
                        Text(
                            text = metaLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = game.active,
                            onCheckedChange = { onToggleActive(game) },
                        )
                        IconButton(onClick = { onDeleteGame(game.gameId) }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete game", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminCallTurnTab(
    config: WebRtcIceConfig?,
    appUpdateConfig: AppUpdateConfig?,
    isBusy: Boolean,
    onSaveConfig: (String, String, String, String, Boolean) -> Unit,
    onSaveAppUpdate: (String, String, String, String, String, Boolean) -> Unit,
) {
    var meteredApiUrl by remember(config) { mutableStateOf(config?.meteredApiUrl.orEmpty()) }
    var turnUrlsRaw by remember(config) { mutableStateOf(config?.turnUrls?.joinToString("\n").orEmpty()) }
    var turnUsername by remember(config) { mutableStateOf(config?.turnUsername.orEmpty()) }
    var turnCredential by remember(config) { mutableStateOf(config?.turnCredential.orEmpty()) }
    var useOpenRelay by remember(config) { mutableStateOf(config?.usePublicOpenRelay ?: true) }

    var updateVersionCode by remember(appUpdateConfig) {
        mutableStateOf(
            (appUpdateConfig?.latestVersionCode ?: BuildConfig.VERSION_CODE.toLong()).toString()
        )
    }
    var updateVersionName by remember(appUpdateConfig) {
        mutableStateOf(appUpdateConfig?.latestVersionName?.ifBlank { BuildConfig.VERSION_NAME } ?: BuildConfig.VERSION_NAME)
    }
    var updateGithubRepo by remember(appUpdateConfig) {
        mutableStateOf(appUpdateConfig?.githubRepo.orEmpty())
    }
    var updateUrl by remember(appUpdateConfig) {
        mutableStateOf(appUpdateConfig?.updateUrl.orEmpty())
    }
    var updateNotes by remember(appUpdateConfig) {
        mutableStateOf(appUpdateConfig?.releaseNotes.orEmpty())
    }
    var forceUpdate by remember(appUpdateConfig) {
        mutableStateOf(appUpdateConfig?.forceUpdate ?: false)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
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
                            imageVector = Icons.Filled.SystemUpdate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text("In-App Update Publisher", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "Current build: v${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE}). Publish a new version code and release/store link here so users are prompted inside the app automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = updateVersionCode,
                            onValueChange = { updateVersionCode = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Version Code") },
                            placeholder = { Text("e.g. 3") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("admin_update_code"),
                        )
                        OutlinedTextField(
                            value = updateVersionName,
                            onValueChange = { updateVersionName = it },
                            label = { Text("Version Name") },
                            placeholder = { Text("e.g. 1.2") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("admin_update_name"),
                        )
                    }
                    OutlinedTextField(
                        value = updateGithubRepo,
                        onValueChange = { updateGithubRepo = it },
                        label = { Text("GitHub Repo (owner/repo, optional)") },
                        placeholder = { Text("e.g. myuser/g-chat-android") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_update_repo"),
                    )
                    OutlinedTextField(
                        value = updateUrl,
                        onValueChange = { updateUrl = it },
                        label = { Text("Update / Release HTTPS Link") },
                        placeholder = { Text("https://github.com/owner/repo/releases/latest") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_update_url"),
                    )
                    OutlinedTextField(
                        value = updateNotes,
                        onValueChange = { updateNotes = it },
                        label = { Text("What's New / Release Notes") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth().testTag("admin_update_notes"),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Force Update Prompt", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = "Require users on older builds to update before continuing.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = forceUpdate,
                            onCheckedChange = { forceUpdate = it },
                            modifier = Modifier.testTag("admin_force_update_switch"),
                        )
                    }
                    Button(
                        onClick = {
                            onSaveAppUpdate(
                                updateVersionCode,
                                updateVersionName,
                                updateNotes,
                                updateUrl,
                                updateGithubRepo,
                                forceUpdate,
                            )
                        },
                        enabled = !isBusy && updateVersionCode.isNotBlank() && updateVersionName.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_save_update_button"),
                    ) {
                        Icon(Icons.Filled.SystemUpdate, contentDescription = null)
                        Spacer(Modifier.size(6.dp))
                        Text("Publish App Update")
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Cloudflare TURN & Free Call Relay", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Built-in Cloudflare & Google STUN connect most calls P2P for free. Add Cloudflare Realtime TURN (1,000 GB/month FREE) below — either paste static TURN credentials/URLs or a Cloudflare Worker ICE JSON endpoint.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    OutlinedButton(
                        onClick = {
                            turnUrlsRaw = listOf(
                                "turn:turn.cloudflare.com:3478?transport=udp",
                                "turn:turn.cloudflare.com:3478?transport=tcp",
                                "turns:turn.cloudflare.com:443?transport=tcp",
                            ).joinToString("\n")
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("1-Tap Fill Cloudflare TURN URLs")
                    }

                    OutlinedTextField(
                        value = turnUrlsRaw,
                        onValueChange = { turnUrlsRaw = it },
                        label = { Text("Primary TURN URLs (Cloudflare / Coturn, one per line)") },
                        placeholder = { Text("turn:turn.cloudflare.com:3478?transport=udp") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth().testTag("admin_turn_urls"),
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = turnUsername,
                            onValueChange = { turnUsername = it },
                            label = { Text("TURN Username") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("admin_turn_user"),
                        )
                        OutlinedTextField(
                            value = turnCredential,
                            onValueChange = { turnCredential = it },
                            label = { Text("TURN Credential") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("admin_turn_pass"),
                        )
                    }

                    OutlinedTextField(
                        value = meteredApiUrl,
                        onValueChange = { meteredApiUrl = it },
                        label = { Text("Dynamic ICE JSON URL (Cloudflare Worker / Backup, optional)") },
                        placeholder = { Text("https://your-turn-worker.workers.dev/ice") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_metered_url"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Free Public Relay Backup", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = "Automatic public TURN fallback if primary relay is unreachable.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = useOpenRelay,
                            onCheckedChange = { useOpenRelay = it },
                            modifier = Modifier.testTag("admin_openrelay_switch"),
                        )
                    }

                    Button(
                        onClick = {
                            onSaveConfig(
                                turnUrlsRaw,
                                turnUsername,
                                turnCredential,
                                meteredApiUrl,
                                useOpenRelay,
                            )
                        },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_save_turn_button"),
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null)
                        Spacer(Modifier.size(6.dp))
                        Text("Save WebRTC Call Config")
                    }
                }
            }
        }
    }
}
