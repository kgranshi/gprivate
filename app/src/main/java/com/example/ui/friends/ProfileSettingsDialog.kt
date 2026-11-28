package com.example.ui.friends

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.BuildConfig
import com.example.data.CatalogTheme
import com.example.data.ResolvedAppUpdate
import com.example.data.UserProfile
import com.example.media.ChatMediaHelper
import com.example.ui.theme.RoomThemePreset
import kotlinx.coroutines.launch

@Composable
fun UserAvatarCircle(
    avatarBase64: String,
    displayName: String,
    size: Dp,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    modifier: Modifier = Modifier,
) {
    val bitmap = remember(avatarBase64) {
        ChatMediaHelper.decodeAvatarBitmap(avatarBase64)
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(containerColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size).clip(CircleShape),
            )
        } else {
            val initial = displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "G"
            Text(
                text = initial,
                style = if (size >= 52.dp) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = contentColor,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfileSettingsDialog(
    profile: UserProfile?,
    myFriendCode: String,
    fallbackName: String,
    isAdmin: Boolean,
    screenShieldEnabled: Boolean,
    autoLockTimeoutMinutes: Int,
    privatePresenceMode: String,
    typingIndicatorEnabled: Boolean,
    moodSharingEnabled: Boolean,
    selectedAppThemeId: String,
    catalogThemes: List<CatalogTheme>,
    availableAppUpdate: ResolvedAppUpdate?,
    checkingAppUpdate: Boolean,
    updateCheckMessage: String?,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSaveProfile: (
        displayName: String,
        avatarBase64: String,
        privatePresenceMode: String,
        newRawPassword: String?,
    ) -> Unit,
    onToggleScreenShield: (Boolean) -> Unit,
    onSelectAutoLockTimeout: (Int) -> Unit,
    onLockAppNow: () -> Unit,
    onToggleTypingIndicator: (Boolean) -> Unit,
    onToggleMoodSharing: (Boolean) -> Unit,
    onSelectAppTheme: (String) -> Unit,
    onCheckForUpdates: () -> Unit,
    onPostBanner: (String) -> Unit,
    onOpenAdminPanel: () -> Unit,
    onOpenSupportChat: () -> Unit = {},
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    var displayName by remember(profile?.displayName, isAdmin) {
        mutableStateOf(
            if (isAdmin) "G Chat" else (profile?.displayName?.ifBlank { fallbackName } ?: fallbackName)
        )
    }
    var avatarBase64 by remember(profile?.avatarBase64) {
        mutableStateOf(profile?.avatarBase64.orEmpty())
    }
    var compressedKbLabel by remember(avatarBase64) {
        val approxBytes = (avatarBase64.length * 3) / 4
        mutableStateOf(if (avatarBase64.isNotBlank()) "${(approxBytes / 1024).coerceAtLeast(1)} KB" else "")
    }
    var selectedPresenceMode by remember(privatePresenceMode) {
        mutableStateOf(privatePresenceMode)
    }
    var newPassword by remember { mutableStateOf("") }
    var isCompressingAvatar by remember { mutableStateOf(false) }

    val ageAdult = profile?.ageVerified18Plus ?: true
    val filteredCatalogThemes = remember(catalogThemes, ageAdult) {
        catalogThemes.filter { it.supportsAge(ageAdult) }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            isCompressingAvatar = true
            scope.launch {
                val res = ChatMediaHelper.compressAvatarBase64(context, uri)
                isCompressingAvatar = false
                if (res != null) {
                    avatarBase64 = res.first
                    compressedKbLabel = "${(res.second / 1024).coerceAtLeast(1)} KB"
                } else {
                    onPostBanner("Could not compress photo small enough. Try another image.")
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .heightIn(max = 760.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Person, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Profile & App Settings",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close settings")
                    }
                }
                HorizontalDivider()

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Avatar + Username + Friend Code
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Box(
                                    modifier = Modifier.clickable {
                                        photoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }.testTag("settings_avatar_picker")
                                ) {
                                    UserAvatarCircle(
                                        avatarBase64 = avatarBase64,
                                        displayName = displayName,
                                        size = 72.dp,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .size(26.dp)
                                            .background(MaterialTheme.colorScheme.primary, CircleShape)
                                            .border(2.dp, MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.CameraAlt,
                                            contentDescription = "Change profile photo",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }

                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = if (profile?.username?.isNotBlank() == true) "@${profile.username}" else displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    if (profile?.email?.isNotBlank() == true) {
                                        Text(
                                            text = profile.email,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = when {
                                                isCompressingAvatar -> "Compressing photo..."
                                                compressedKbLabel.isNotBlank() -> "Photo: $compressedKbLabel (compressed)"
                                                else -> "Tap circle to upload photo"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        if (avatarBase64.isNotBlank()) {
                                            TextButton(
                                                onClick = { avatarBase64 = ""; compressedKbLabel = "" },
                                            ) {
                                                Text("Remove", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                            }

                            // Unified G Code (@username)
                            val unifiedGCode = profile?.username?.takeIf { it.isNotBlank() }?.let { "@$it" } ?: myFriendCode
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column {
                                        Text(
                                            text = "My G Code (@username)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = unifiedGCode,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(unifiedGCode))
                                            onPostBanner("Copied G Code $unifiedGCode")
                                        },
                                        modifier = Modifier.testTag("settings_copy_code_button"),
                                    ) {
                                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Copy")
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = if (isAdmin) "G Chat" else displayName,
                                onValueChange = { if (!isAdmin) displayName = it },
                                label = { Text(if (isAdmin) "Display Name (Admin is G Chat)" else "Display Name") },
                                enabled = !isAdmin,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("settings_display_name_input"),
                            )

                            OutlinedTextField(
                                value = newPassword,
                                onValueChange = { newPassword = it },
                                label = { Text("New App Lock Password (optional)") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("settings_new_password_input"),
                            )
                        }
                    }

                    // Private Room Presence Mode (Busy vs Offline)
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "When I am active in Private Room",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Choose what other friends see in Normal Chat list while you are inside a Private Room.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = selectedPresenceMode == "BUSY",
                                    onClick = { selectedPresenceMode = "BUSY" },
                                    label = { Text("Show Busy") },
                                    modifier = Modifier.testTag("presence_mode_busy"),
                                )
                                FilterChip(
                                    selected = selectedPresenceMode == "OFFLINE",
                                    onClick = { selectedPresenceMode = "OFFLINE" },
                                    label = { Text("Appear Offline") },
                                    modifier = Modifier.testTag("presence_mode_offline"),
                                )
                            }
                        }
                    }

                    // Security & Auto Lock
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Security & Auto-Lock", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            }
                            Text(
                                text = "Auto-lock timer (unlock via Fingerprint or Username + App Password):",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                listOf(
                                    -1 to "Off",
                                    1 to "1 min",
                                    5 to "5 min",
                                    10 to "10 min (Default)",
                                    30 to "30 min",
                                ).forEach { (mins, label) ->
                                    FilterChip(
                                        selected = autoLockTimeoutMinutes == mins,
                                        onClick = { onSelectAutoLockTimeout(mins) },
                                        label = { Text(label) },
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onLockAppNow()
                                },
                                modifier = Modifier.fillMaxWidth().testTag("settings_lock_now_button"),
                            ) {
                                Icon(Icons.Filled.Security, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Lock App Now")
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Screen Shield", style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        "Block screenshots & screen recording",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = screenShieldEnabled,
                                    onCheckedChange = onToggleScreenShield,
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Show Typing...", style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        "Friends see live typing indicator",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = typingIndicatorEnabled,
                                    onCheckedChange = onToggleTypingIndicator,
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Share Live Mood", style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        "Display mood status badge to friends",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = moodSharingEnabled,
                                    onCheckedChange = onToggleMoodSharing,
                                )
                            }
                        }
                    }

                    // Global Room & Chat Theme Selector (Admin Themes + Built-ins)
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Global Chat & Festival Theme", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            }
                            Text(
                                text = "Applies across Normal Chat & Friends Hub. Admin seasonal themes load automatically below.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                RoomThemePreset.entries.forEach { preset ->
                                    FilterChip(
                                        selected = selectedAppThemeId == preset.id,
                                        onClick = { onSelectAppTheme(preset.id) },
                                        label = { Text(preset.displayName) },
                                    )
                                }
                                filteredCatalogThemes.forEach { theme ->
                                    FilterChip(
                                        selected = selectedAppThemeId == theme.themeId,
                                        onClick = { onSelectAppTheme(theme.themeId) },
                                        label = { Text("${theme.name} (${theme.seasonTag})") },
                                    )
                                }
                            }
                        }
                    }

                    // App Version & In-App Update Check
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("App Updates & Version", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            }
                            Text(
                                text = "Installed: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val updateReady = availableAppUpdate != null && availableAppUpdate.hasUpdate
                            if (updateReady && availableAppUpdate != null) {
                                Text(
                                    text = "Update available: v${availableAppUpdate.latestVersionName} (Build ${availableAppUpdate.latestVersionCode})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (availableAppUpdate.releaseNotes.isNotBlank()) {
                                    Text(
                                        text = availableAppUpdate.releaseNotes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else if (!updateCheckMessage.isNullOrBlank()) {
                                Text(
                                    text = updateCheckMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = onCheckForUpdates,
                                    enabled = !checkingAppUpdate,
                                    modifier = Modifier.weight(1f).testTag("settings_check_updates_button"),
                                ) {
                                    if (checkingAppUpdate) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    Text(if (checkingAppUpdate) "Checking..." else "Check Updates")
                                }
                                if (updateReady && availableAppUpdate != null && availableAppUpdate.updateUrl.startsWith("https://")) {
                                    Button(
                                        onClick = {
                                            runCatching {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(availableAppUpdate.updateUrl))
                                                context.startActivity(intent)
                                            }.onFailure {
                                                onPostBanner("Could not open update link.")
                                            }
                                        },
                                        modifier = Modifier.weight(1f).testTag("settings_update_now_button"),
                                    ) {
                                        Text("Update Now")
                                    }
                                }
                            }
                        }
                    }

                    if (isAdmin) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onOpenAdminPanel()
                            },
                            modifier = Modifier.fillMaxWidth().testTag("settings_admin_panel_button"),
                        ) {
                            Icon(Icons.Filled.AdminPanelSettings, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Open Admin Studio")
                        }
                    } else {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onDismiss()
                                    onOpenSupportChat()
                                }
                                .testTag("settings_talking_with_g_chat_button"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SupportAgent,
                                        contentDescription = "Talking with G Chat",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Talking with G Chat",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "Message official Admin Support directly (Text only)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onSignOut()
                        },
                        modifier = Modifier.fillMaxWidth().testTag("settings_sign_out_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Sign Out")
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Close")
                    }
                    Button(
                        onClick = {
                            onSaveProfile(
                                displayName,
                                avatarBase64,
                                selectedPresenceMode,
                                newPassword.takeIf { it.isNotBlank() },
                            )
                            onDismiss()
                        },
                        enabled = !isBusy && displayName.trim().isNotBlank(),
                        modifier = Modifier.weight(1f).testTag("settings_save_button"),
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Save Profile")
                    }
                }
            }
        }
    }
}
