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
import androidx.compose.material.icons.filled.FamilyRestroom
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
    var ageVerified18Plus by remember { mutableStateOf<Boolean?>(null) }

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
        ageVerified18Plus != null &&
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
            .safeDrawingPadding(),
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

            // 1. Terms + 18+ Verification
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "1. Community Terms & Age Check",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Your real email is hidden from friends for privacy and visible only to you & the app administrator for safety, moderation, and support. Abusive accounts reported by users may be suspended.",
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
                            text = "I accept the G Chat Terms & Privacy Rules",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    Text(
                        text = "Select your age group:",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            onClick = { ageVerified18Plus = true },
                            shape = RoundedCornerShape(14.dp),
                            color = if (ageVerified18Plus == true) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = if (ageVerified18Plus == true) {
                                BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                            } else null,
                            modifier = Modifier.weight(1f).testTag("onboarding_age_18plus"),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = ageVerified18Plus == true, onClick = { ageVerified18Plus = true })
                                Column {
                                    Text("18+ Adult", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "All rooms & Private",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        Surface(
                            onClick = { ageVerified18Plus = false },
                            shape = RoundedCornerShape(14.dp),
                            color = if (ageVerified18Plus == false) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = if (ageVerified18Plus == false) {
                                BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary)
                            } else null,
                            modifier = Modifier.weight(1f).testTag("onboarding_age_under18"),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = ageVerified18Plus == false, onClick = { ageVerified18Plus = false })
                                Column {
                                    Text("Under 18", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Family & Safe Chat",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    if (ageVerified18Plus == false) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                                    RoundedCornerShape(12.dp),
                                )
                                .padding(10.dp),
                        ) {
                            Icon(Icons.Filled.FamilyRestroom, contentDescription = null)
                            Text(
                                text = "Kid-safe mode enabled: Family Room, Normal Chat & family-friendly games/themes will be available; Private 18+ rooms stay locked.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }

            // 2. Unique Username
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "2. Choose Unique User ID (@username)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Must be unique (3-24 lowercase letters, numbers, dots, or underscores). Friends can find you with this ID without seeing your Gmail.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = usernameInput,
                        onValueChange = { usernameInput = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '.' || c == '_' } },
                        label = { Text("Unique Username (e.g. gopal_01)") },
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
                            usernameAvailable == true -> "@$normalizedUsername is available!"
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
                        text = "Your App auto-locks after 10 minutes of inactivity (changeable in Settings). Unlock anytime with Fingerprint OR your Username + App Password.",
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
                                    "Display Name (Shown to friends for privacy)"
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

            Button(
                onClick = {
                    onCompleteOnboarding(
                        displayNameInput.trim(),
                        normalizedUsername,
                        ageVerified18Plus == true,
                        passwordInput,
                    )
                },
                enabled = canSubmit,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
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
                        text = "Finish & Enter G Chat",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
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
