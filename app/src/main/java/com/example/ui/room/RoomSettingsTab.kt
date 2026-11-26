package com.example.ui.room

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mood
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.ScreenshotMonitor
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CatalogTheme
import com.example.data.PrivateRoom
import com.example.ui.theme.ResolvedRoomTheme
import com.example.ui.theme.RoomThemePreset

@Composable
fun RoomSettingsTab(
    room: PrivateRoom,
    catalogThemes: List<CatalogTheme>,
    keyFingerprint: String,
    appLockEnabled: Boolean,
    typingIndicatorEnabled: Boolean,
    moodSharingEnabled: Boolean,
    myMoodStatus: String,
    isBusy: Boolean,
    onRenameRoom: (String) -> Unit,
    onSelectTheme: (String) -> Unit,
    onUpdateCustomWallpaper: (String) -> Unit,
    onToggleNotificationPreviews: (Boolean) -> Unit,
    onToggleAppLock: (Boolean) -> Unit,
    onToggleTypingIndicator: (Boolean) -> Unit,
    onToggleMoodSharing: (Boolean) -> Unit,
    onUpdateMyMood: (String) -> Unit,
    onRequestExitPrivate: () -> Unit,
    onInstantReset: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var roomNameDraft by remember(room.roomName) { mutableStateOf(room.roomName) }
    var customWallpaperDraft by remember(room.customWallpaperUrl) { mutableStateOf(room.customWallpaperUrl) }
    var moodDraft by remember(myMoodStatus) { mutableStateOf(myMoodStatus) }
    var showResetConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // 1. Shared Room Themes (Admin Seasonal + Wallpaper Themes + Built-in Presets)
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Palette,
                        contentDescription = "Shared room themes",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column {
                        Text("Shared Room Theme", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Selecting a theme updates wallpaper, chat bubbles & sparkle effects live on both devices.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (catalogThemes.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Seasonal & Admin Curated Themes",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    catalogThemes.forEach { theme ->
                        val selected = room.themeId == theme.themeId
                        val bgCol = ResolvedRoomTheme.parseHexColor(theme.bgHex, MaterialTheme.colorScheme.background)
                        val primCol = ResolvedRoomTheme.parseHexColor(theme.primaryHex, MaterialTheme.colorScheme.primary)
                        val secCol = ResolvedRoomTheme.parseHexColor(theme.secondaryHex, MaterialTheme.colorScheme.secondary)
                        val bubbleCol = ResolvedRoomTheme.parseHexColor(theme.myBubbleHex, MaterialTheme.colorScheme.primaryContainer)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectTheme(theme.themeId) }
                                .minimumInteractiveComponentSize()
                                .testTag("catalog_theme_option_${theme.themeId}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .background(bgCol, CircleShape)
                                                .border(1.dp, primCol, CircleShape)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .background(bubbleCol, CircleShape)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .background(secCol, CircleShape)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = theme.name,
                                                style = MaterialTheme.typography.labelLarge,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                            ) {
                                                Text(
                                                    text = theme.seasonTag,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                        val fxLabel = if (theme.ambientEffect == "NONE") "Crisp Theme" else theme.ambientEffect.replace("_", " ")
                                        val wpLabel = if (theme.wallpaperUrl.isNotBlank()) "Wallpaper • " else ""
                                        Text(
                                            text = "${theme.subtitle} ($wpLabel$fxLabel)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = "Selected theme",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = "Built-in Classic Presets",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                RoomThemePreset.entries.forEach { preset ->
                    val selected = room.themeId == preset.id
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectTheme(preset.id) }
                            .minimumInteractiveComponentSize()
                            .testTag("theme_option_${preset.id}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .background(preset.background, CircleShape)
                                            .border(1.dp, preset.primary, CircleShape)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .background(preset.primary, CircleShape)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .background(preset.secondary, CircleShape)
                                    )
                                }
                                Column {
                                    Text(preset.displayName, style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        preset.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "Selected theme",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 1b. Extra Private Room Custom Wallpaper Override
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Extra Private Wallpaper (Optional)", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Layer your own HTTPS wallpaper behind the chosen theme for just this private chat. Leave empty to use the Admin theme wallpaper.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = customWallpaperDraft,
                    onValueChange = { customWallpaperDraft = it },
                    label = { Text("Wallpaper Image URL (https://...)") },
                    placeholder = { Text("https://.../wallpaper.jpg") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("private_custom_wallpaper_input"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    if (room.customWallpaperUrl.isNotBlank() || customWallpaperDraft.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                customWallpaperDraft = ""
                                onUpdateCustomWallpaper("")
                            },
                            enabled = !isBusy,
                        ) {
                            Text("Clear")
                        }
                    }
                    Button(
                        onClick = { onUpdateCustomWallpaper(customWallpaperDraft) },
                        enabled = !isBusy && (customWallpaperDraft.trim().isEmpty() || customWallpaperDraft.trim().startsWith("https://")),
                        modifier = Modifier.testTag("save_private_wallpaper_btn"),
                    ) {
                        Text("Apply Wallpaper")
                    }
                }
            }
        }

        // 2. Room Name & Identity
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Room Identity", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = roomNameDraft,
                    onValueChange = { roomNameDraft = it },
                    label = { Text("Shared Room Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = { onRenameRoom(roomNameDraft) },
                    enabled = roomNameDraft.isNotBlank() && roomNameDraft.trim() != room.roomName,
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text("Save Name")
                }
            }
        }

        // 3. E2EE, Live Status Toggles & Privacy Guarantees
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Fingerprint,
                        contentDescription = "Key fingerprint",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column {
                        Text("AES-256-GCM Fingerprint (Epoch #${room.epoch})", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = keyFingerprint.ifBlank { "Locked" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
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
                            contentDescription = "Typing indicator",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column {
                            Text("Typing Indicator", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Show \"typing...\" while composing in chat.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Switch(
                        checked = typingIndicatorEnabled,
                        onCheckedChange = onToggleTypingIndicator,
                        modifier = Modifier.testTag("room_typing_indicator_switch"),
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
                            contentDescription = "Live mood sharing",
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                        Column {
                            Text("Share Live Mood Status", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Display your short vibe/mood pill to partner.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Switch(
                        checked = moodSharingEnabled,
                        onCheckedChange = onToggleMoodSharing,
                        modifier = Modifier.testTag("room_mood_sharing_switch"),
                    )
                }

                if (moodSharingEnabled) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("Happy 😊", "Chilling 🎧", "Missing You ❤️", "Game Time 🎮", "Busy ⚡", "Clear").forEach { chip ->
                            FilterChip(
                                selected = chip != "Clear" && myMoodStatus == chip,
                                onClick = {
                                    val next = if (chip == "Clear") "" else chip
                                    moodDraft = next
                                    onUpdateMyMood(next)
                                },
                                label = { Text(chip) },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = moodDraft,
                            onValueChange = { if (it.length <= 40) moodDraft = it },
                            label = { Text("Custom mood (max 40)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = { onUpdateMyMood(moodDraft) },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Text("Save")
                        }
                    }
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
                            imageVector = Icons.Filled.NotificationsOff,
                            contentDescription = "Notification privacy",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Column {
                            Text("Notification Previews", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Disabled by default for private message safety.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Switch(
                        checked = room.notificationPreviewsEnabled,
                        onCheckedChange = onToggleNotificationPreviews,
                        modifier = Modifier.testTag("notification_preview_switch"),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PhotoLibrary,
                        contentDescription = "Gallery protection",
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                    Column {
                        Text("Public Gallery Auto-Save & Download: OFF", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Private photos, voice & video clips stay encrypted inside this room and can never be saved to Downloads or Gallery.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ScreenshotMonitor,
                        contentDescription = "Screenshot protection",
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                    Column {
                        Text("Screenshot & Recording Block: ACTIVE", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Always enforced inside Private Room via Android FLAG_SECURE so screens cannot be captured or recorded.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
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
                            contentDescription = "Biometric app lock",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column {
                            Text("Biometric / PIN App Lock", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Require fingerprint, face, or device PIN whenever reopening G Private Room.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Switch(
                        checked = appLockEnabled,
                        onCheckedChange = onToggleAppLock,
                        modifier = Modifier.testTag("room_app_lock_switch"),
                    )
                }
            }
        }

        // 4. Instant Room Reset & Sign Out
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.error.copy(alpha = 0.4f),
                    RoundedCornerShape(22.dp),
                ),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.reset_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                Text(
                    text = stringResource(R.string.reset_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = { showResetConfirm = true },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("instant_room_reset_button"),
                ) {
                    Icon(Icons.Filled.DeleteForever, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("Trigger Instant Room Reset", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        OutlinedButton(
            onClick = onRequestExitPrivate,
            enabled = !isBusy,
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.error,
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .minimumInteractiveComponentSize()
                .testTag("room_exit_private_button"),
        ) {
            Text("Exit Private Room (Clear All & Return to Normal Chat)", fontWeight = FontWeight.SemiBold)
        }

        OutlinedButton(
            onClick = onSignOut,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .minimumInteractiveComponentSize()
                .testTag("room_sign_out_button"),
        ) {
            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Sign Out")
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Confirm Instant Room Reset?") },
            text = {
                Text(
                    "All shared room history will be cleared, keys will rotate to Epoch #${room.epoch + 1} for both devices, and you will be signed out immediately while your partner remains signed in. Offline devices cannot be wiped until they reconnect and verify the new epoch."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        onInstantReset()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.testTag("confirm_instant_reset_button"),
                ) {
                    Text("Reset & Log Me Out")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}
