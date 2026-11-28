package com.example.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.FriendRepository
import com.example.ui.theme.LocalRoomThemePreset
import kotlinx.coroutines.delay

@Composable
fun OnboardingScreen(
    suggestedDisplayName: String,
    userEmail: String?,
    isBusy: Boolean,
    actionError: String?,
    onClearError: () -> Unit,
    onCheckUsername: (String, (Boolean) -> Unit) -> Unit,
    onCompleteOnboarding: (
        displayName: String,
        username: String,
        ageVerified18Plus: Boolean,
        rawPassword: String,
    ) -> Unit,
    onSignOut: () -> Unit,
) {
    val preset = LocalRoomThemePreset.current

    var acceptedTerms by remember { mutableStateOf(false) }

    var usernameInput by remember { mutableStateOf("") }
    var checkingUsername by remember { mutableStateOf(false) }
    var usernameAvailable by remember { mutableStateOf<Boolean?>(null) }

    var passwordInput by remember { mutableStateOf("") }
    var confirmPasswordInput by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    var displayNameInput by remember { mutableStateOf(suggestedDisplayName) }

    val normalizedUsername = remember(usernameInput) {
        FriendRepository.normalizeUsername(usernameInput)
    }
    val usernameSyntaxValid = remember(normalizedUsername) {
        normalizedUsername.matches(FriendRepository.USERNAME_REGEX) &&
            normalizedUsername !in FriendRepository.RESERVED_USERNAMES
    }

    LaunchedEffect(normalizedUsername) {
        usernameAvailable = null
        if (!usernameSyntaxValid) {
            checkingUsername = false
            return@LaunchedEffect
        }
        checkingUsername = true
        delay(350L)
        onCheckUsername(normalizedUsername) { ok ->
            checkingUsername = false
            usernameAvailable = ok
        }
    }

    val passwordValid = passwordInput.length >= 4 && passwordInput == confirmPasswordInput
    val displayNameUnlocked = passwordValid
    val canSubmit = !isBusy &&
        acceptedTerms &&
        usernameSyntaxValid &&
        usernameAvailable == true &&
        passwordValid &&
        displayNameInput.trim().isNotBlank()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(preset.ambientGlowTop, preset.background, preset.ambientGlowBottom)
                )
            )
            .safeDrawingPadding()
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.GppGood,
                            contentDescription = "Setup G Chat",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Column {
                        Text(
                            text = "Complete Your G Chat Setup",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        if (!userEmail.isNullOrBlank()) {
                            Text(
                                text = "Google: $userEmail (Private to you & Admin)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                TextButton(onClick = onSignOut) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Switch account")
                    Spacer(Modifier.width(4.dp))
                    Text("Exit")
                }
            }

            if (!actionError.isNullOrBlank()) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = actionError,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onClearError) { Text("OK") }
                    }
                }
            }

            // 1. Unified Community Terms & Room Rules Agreement
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "1. Terms & Room Rules",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Room rules adapt automatically inside each space: Family Room keeps things friendly for everyone, Normal Chat follows community guidelines, and Private Room allows full freedom and clears all chat & media when you exit. Your real Gmail stays hidden from friends for privacy.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Checkbox(
                            checked = acceptedTerms,
                            onCheckedChange = { acceptedTerms = it },
                            modifier = Modifier.testTag("onboarding_terms_checkbox"),
                        )
                        Text(
                            text = "I accept the G Chat Terms, Privacy & Room Rules",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }

            // 2. Unified G Code (@username)
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "2. Choose Your G Code (@username)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Your unique @username IS your G Code across Normal, Family & Private rooms (3-24 lowercase letters, numbers, dots, or underscores).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = usernameInput,
                        onValueChange = { usernameInput = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '.' || c == '_' } },
                        label = { Text("G Code / Username (e.g. g_chat)") },
                        leadingIcon = { Icon(Icons.Filled.AlternateEmail, contentDescription = null) },
                        trailingIcon = {
                            when {
                                checkingUsername -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                usernameAvailable == true -> Icon(
                                    Icons.Filled.CheckCircle,
                                    contentDescription = "Available",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                usernameInput.isNotBlank() && (usernameAvailable == false || !usernameSyntaxValid) -> Icon(
                                    Icons.Filled.ErrorOutline,
                                    contentDescription = "Unavailable",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("onboarding_username_input"),
                    )
                    if (usernameInput.isNotBlank()) {
                        val helperText = when {
                            !usernameSyntaxValid -> "Use 3-24 characters (a-z, 0-9, . or _) and avoid reserved names."
                            checkingUsername -> "Checking availability..."
                            usernameAvailable == true -> "@$normalizedUsername is available as your G Code!"
                            usernameAvailable == false -> "@$normalizedUsername is already taken. Try another."
                            else -> ""
                        }
                        if (helperText.isNotBlank()) {
                            Text(
                                text = helperText,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (usernameAvailable == true) {
                                    MaterialTheme.colorScheme.primary
                                } else MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            // 3. App Password -> Unlocks Display Name
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "3. Set App Password & Display Name",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Your App auto-locks after 10 minutes of inactivity (changeable in Settings). Unlock anytime with Fingerprint OR your G Code + App Password.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text("App Password (min 4 chars)") },
                        leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = "Toggle password visibility",
                                )
                            }
                        },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("onboarding_password_input"),
                    )

                    OutlinedTextField(
                        value = confirmPasswordInput,
                        onValueChange = { confirmPasswordInput = it },
                        label = { Text("Confirm App Password") },
                        leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("onboarding_confirm_password_input"),
                    )

                    if (passwordInput.isNotBlank() && !passwordValid) {
                        Text(
                            text = if (passwordInput.length < 4) {
                                "Password must be at least 4 characters."
                            } else {
                                "Passwords do not match yet."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    OutlinedTextField(
                        value = displayNameInput,
                        onValueChange = { displayNameInput = it },
                        enabled = displayNameUnlocked,
                        label = {
                            Text(
                                if (displayNameUnlocked) {
                                    "Display Name (e.g. G Chat Member)"
                                } else {
                                    "Set & confirm password above to unlock Display Name"
                                }
                            )
                        },
                        leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("onboarding_display_name_input"),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onSignOut,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("onboarding_cancel_button"),
                ) {
                    Text(
                        text = "Cancel",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Button(
                    onClick = {
                        onCompleteOnboarding(
                            displayNameInput.trim(),
                            normalizedUsername,
                            true,
                            passwordInput,
                        )
                    },
                    enabled = canSubmit,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(52.dp)
                        .testTag("onboarding_submit_button"),
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text(
                            text = "Save & Enter",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            Text(
                text = "By continuing, Google Sign-In remains linked securely while your @username & Display Name protect your privacy.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}
