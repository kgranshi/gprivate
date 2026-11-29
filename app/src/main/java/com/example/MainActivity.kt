package com.example

import android.content.Context
import android.content.ContextWrapper
import android.Manifest
import android.content.pm.PackageManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebSettings
import android.webkit.ValueCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialException
import com.example.ui.auth.requestGoogleIdTokenForWeb
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.crypto.RoomCrypto
import com.example.data.AdminRepository
import com.example.data.FamilyRepository
import com.example.data.FriendRepository
import com.example.data.LocalPrivacyStore
import com.example.data.RoomRepository
import com.example.data.UiState
import com.example.media.AmbientMusicEngine
import com.example.media.WebRtcCallEngine
import com.example.ui.admin.AdminPanelScreen
import com.example.ui.admin.AdminViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.OnboardingScreen
import com.example.ui.auth.performSafeSignOut
import com.example.ui.friends.FamilyViewModel
import com.example.ui.friends.FriendChatScreen
import com.example.ui.friends.FriendHubScreen
import com.example.ui.friends.FriendViewModel
import com.example.ui.room.RoomExperienceRoot
import com.example.ui.room.RoomViewModel
import com.example.ui.theme.GPrivateRoomTheme
import com.example.ui.theme.ResolvedRoomTheme
import com.example.ui.theme.RoomThemePreset
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private var pendingWebPermissionRequest: PermissionRequest? = null
    private var pendingWebFileChooser: ValueCallback<Array<Uri>>? = null
    private lateinit var webFileChooserLauncher: ActivityResultLauncher<Intent>

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != WEB_MEDIA_PERMISSION_REQUEST) return
        val request = pendingWebPermissionRequest ?: return
        pendingWebPermissionRequest = null
        if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            request.grant(request.resources)
        } else {
            request.deny()
        }
    }

    fun requestWebMediaPermissions(request: PermissionRequest, permissions: Array<String>) {
        pendingWebPermissionRequest = request
        ActivityCompat.requestPermissions(this, permissions, WEB_MEDIA_PERMISSION_REQUEST)
    }

    fun openWebFileChooser(callback: ValueCallback<Array<Uri>>, intent: Intent): Boolean {
        pendingWebFileChooser?.onReceiveValue(null)
        pendingWebFileChooser = callback
        return try {
            webFileChooserLauncher.launch(intent)
            true
        } catch (_: Exception) {
            pendingWebFileChooser = null
            callback.onReceiveValue(null)
            false
        }
    }

    companion object {
        private const val WEB_MEDIA_PERMISSION_REQUEST = 7312
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        webFileChooserLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = pendingWebFileChooser
            pendingWebFileChooser = null
            callback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
        }
        enableEdgeToEdge()
        setContent {
            GPrivateRoomTheme {
                AppContent()
            }
        }
    }
}

@Composable
private fun AppContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val privacyStore = remember(context) { LocalPrivacyStore(context.applicationContext) }

    val screenShieldEnabled by privacyStore.screenShieldEnabled.collectAsStateWithLifecycle(initialValue = true)
    val autoLockTimeoutPref by privacyStore.autoLockTimeoutMinutes.collectAsStateWithLifecycle(initialValue = null)
    val localUsername by privacyStore.localUsername.collectAsStateWithLifecycle(initialValue = "")
    val localPasswordSalt by privacyStore.localPasswordSalt.collectAsStateWithLifecycle(initialValue = "")
    val localPasswordHash by privacyStore.localPasswordHash.collectAsStateWithLifecycle(initialValue = "")

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var nativeGoogleIdToken by remember { mutableStateOf<String?>(null) }
    var initialWebTokenRequestAttempted by remember { mutableStateOf(false) }
    var forceSecurePrivateMode by remember { mutableStateOf(false) }

    // Biometric / Password Auto-Lock state (default 10 min)
    var hasInitializedLock by remember { mutableStateOf(false) }
    var isAppUnlocked by remember { mutableStateOf(true) }
    var lockAuthError by remember { mutableStateOf<String?>(null) }
    var activityTick by remember { mutableLongStateOf(0L) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
            if (auth.currentUser == null) nativeGoogleIdToken = null
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(currentUser?.uid) {
        if (currentUser == null) {
            initialWebTokenRequestAttempted = false
        } else if (nativeGoogleIdToken.isNullOrBlank() && !initialWebTokenRequestAttempted) {
            initialWebTokenRequestAttempted = true
            requestGoogleIdTokenForWeb(context, credentialManager, scope) { token ->
                nativeGoogleIdToken = token
            }
        }
    }

    LaunchedEffect(autoLockTimeoutPref) {
        val mins = autoLockTimeoutPref ?: return@LaunchedEffect
        if (!hasInitializedLock) {
            hasInitializedLock = true
            isAppUnlocked = mins < 0
        } else if (mins < 0) {
            isAppUnlocked = true
        }
    }

    // In-foreground inactivity auto-lock timer
    LaunchedEffect(autoLockTimeoutPref, isAppUnlocked, activityTick, currentUser) {
        val mins = autoLockTimeoutPref ?: return@LaunchedEffect
        if (currentUser != null && isAppUnlocked && mins > 0) {
            delay(mins.toLong() * 60_000L)
            isAppUnlocked = false
        }
    }

    // Dynamic FLAG_SECURE: enforced inside Private Room AND whenever Screen Shield is enabled (default ON)
    LaunchedEffect(screenShieldEnabled, forceSecurePrivateMode) {
        val activity = context.findFragmentActivity() ?: return@LaunchedEffect
        if (forceSecurePrivateMode || screenShieldEnabled) {
            activity.window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE,
            )
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    // Background / leave-app auto-lock tracking (0 = instant, >0 = lock after X minutes away)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, autoLockTimeoutPref, currentUser) {
        val observer = LifecycleEventObserver { _, event ->
            val mins = autoLockTimeoutPref ?: return@LifecycleEventObserver
            val signedIn = currentUser != null
            if (!signedIn || mins < 0) return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    if (mins == 0) {
                        isAppUnlocked = false
                    } else {
                        scope.launch {
                            privacyStore.setLastBackgroundStopMs(System.currentTimeMillis())
                        }
                    }
                }
                Lifecycle.Event.ON_START -> {
                    scope.launch {
                        val lastStop = privacyStore.lastBackgroundStopMs.first()
                        privacyStore.setLastBackgroundStopMs(0L)
                        if (mins > 0 && lastStop > 0L) {
                            val elapsed = System.currentTimeMillis() - lastStop
                            if (elapsed >= mins.toLong() * 60_000L) {
                                isAppUnlocked = false
                            }
                        }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun markUnlocked() {
        isAppUnlocked = true
        lockAuthError = null
        activityTick++
        scope.launch { privacyStore.setLastBackgroundStopMs(0L) }
    }

    fun launchBiometricUnlock() {
        val activity = context.findFragmentActivity()
        if (activity == null) {
            markUnlocked()
            return
        }
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val canAuth = BiometricManager.from(activity).canAuthenticate(authenticators)
        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
            lockAuthError = "No fingerprint or screen lock found on device. Use your Username & App Password below."
            return
        }
        lockAuthError = null
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    markUnlocked()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                        errorCode != BiometricPrompt.ERROR_CANCELED
                    ) {
                        lockAuthError = errString.toString()
                    }
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock G Chat")
            .setSubtitle("Verify your fingerprint, face, or device PIN")
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(info)
    }

    val user = currentUser
    if (user == null) {
        forceSecurePrivateMode = false
        AuthScreen(
            localUsername = localUsername,
            localPasswordSalt = localPasswordSalt,
            localPasswordHash = localPasswordHash,
            onAuthSuccess = { googleIdToken ->
                initialWebTokenRequestAttempted = true
                nativeGoogleIdToken = googleIdToken
                markUnlocked()
                currentUser = Firebase.auth.currentUser
            }
        )
    } else if (autoLockTimeoutPref == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        )
    } else {
        val uid = user.uid
        val email = user.email
        val displayName = if (AdminRepository.isPrimaryAdminEmail(email)) {
            "G Chat"
        } else {
            user.displayName?.takeIf { it.isNotBlank() }
                ?: email?.substringBefore("@")?.takeIf { it.isNotBlank() }
                ?: "Member"
        }

        key(uid) {
            val friendViewModel: FriendViewModel = viewModel(
                key = "friends_$uid",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                        FriendViewModel(
                            repository = FriendRepository(db),
                            adminRepository = AdminRepository(db),
                            privacyStore = LocalPrivacyStore(app.applicationContext),
                            webRtcEngine = WebRtcCallEngine(app.applicationContext, uid),
                            currentUserId = uid,
                            currentUserName = displayName,
                            currentUserEmail = email,
                        )
                    }
                }
            )

            val roomViewModel: RoomViewModel = viewModel(
                key = "room_$uid",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                        RoomViewModel(
                            repository = RoomRepository(db),
                            adminRepository = AdminRepository(db),
                            privacyStore = LocalPrivacyStore(app.applicationContext),
                            musicEngine = AmbientMusicEngine(),
                            webRtcEngine = WebRtcCallEngine(app.applicationContext, uid),
                            currentUserId = uid,
                            currentUserName = displayName,
                        )
                    }
                }
            )

            val familyViewModel: FamilyViewModel = viewModel(
                key = "family_$uid",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                        FamilyViewModel(
                            repository = FamilyRepository(db),
                            adminRepository = AdminRepository(db),
                            musicEngine = AmbientMusicEngine(),
                            voiceMeshEngine = com.example.media.FamilyVoiceMeshEngine(app.applicationContext, uid),
                            currentUserId = uid,
                            currentUserName = displayName,
                        )
                    }
                }
            )

            DisposableEffect(lifecycleOwner, friendViewModel) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_START -> friendViewModel.setForegroundOnline(true)
                        Lifecycle.Event.ON_STOP -> friendViewModel.setForegroundOnline(false)
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            var enteredPrivateRoomId by remember { mutableStateOf<String?>(null) }
            var showAdminPanel by remember { mutableStateOf(false) }
            val autoEnterRoomId by friendViewModel.autoEnterRoomId.collectAsStateWithLifecycle()
            val myProfile by friendViewModel.myProfile.collectAsStateWithLifecycle()
            val profileResolved by friendViewModel.profileResolved.collectAsStateWithLifecycle()
            val friendUiState by friendViewModel.uiState.collectAsStateWithLifecycle()
            val catalogThemes by friendViewModel.catalogThemes.collectAsStateWithLifecycle()
            val selectedAppThemeId by friendViewModel.selectedAppThemeId.collectAsStateWithLifecycle()
            val autoLockTimeoutMinutes by friendViewModel.autoLockTimeoutMinutes.collectAsStateWithLifecycle()
            val privatePresenceMode by friendViewModel.privatePresenceMode.collectAsStateWithLifecycle()
            val isBusy by friendViewModel.isBusy.collectAsStateWithLifecycle()
            val actionError by friendViewModel.actionError.collectAsStateWithLifecycle()
            val availableAppUpdate by friendViewModel.availableAppUpdate.collectAsStateWithLifecycle()
            val checkingAppUpdate by friendViewModel.checkingAppUpdate.collectAsStateWithLifecycle()
            val updateCheckMessage by friendViewModel.updateCheckMessage.collectAsStateWithLifecycle()
            var dismissedUpdateVersion by remember { mutableStateOf<Long?>(null) }

            LaunchedEffect(myProfile?.displayName, myProfile?.avatarBase64, friendViewModel.isAdmin) {
                val liveName = if (friendViewModel.isAdmin) {
                    "G Chat"
                } else {
                    myProfile?.displayName?.takeIf { it.isNotBlank() } ?: displayName
                }
                familyViewModel.updateIdentity(
                    displayName = liveName,
                    avatarBase64 = myProfile?.avatarBase64.orEmpty(),
                )
                roomViewModel.updateIdentity(displayName = liveName)
            }

            LaunchedEffect(enteredPrivateRoomId) {
                forceSecurePrivateMode = enteredPrivateRoomId != null
                friendViewModel.setInPrivateRoom(enteredPrivateRoomId != null)
            }

            LaunchedEffect(myProfile?.banned) {
                if (myProfile?.banned == true) {
                    enteredPrivateRoomId = null
                    showAdminPanel = false
                    roomViewModel.setActiveRoomId(null)
                    friendViewModel.endActiveWebRtcSession()
                    friendViewModel.setForegroundOnline(false)
                }
            }

            LaunchedEffect(autoEnterRoomId, myProfile?.banned, myProfile?.ageVerified18Plus) {
                if (myProfile?.banned == true || myProfile?.ageVerified18Plus == false) return@LaunchedEffect
                autoEnterRoomId?.let { roomId ->
                    showAdminPanel = false
                    friendViewModel.endActiveWebRtcSession()
                    enteredPrivateRoomId = roomId
                    roomViewModel.setActiveRoomId(roomId)
                    friendViewModel.consumeAutoEnterRoomId()
                }
            }

            val doSignOut: () -> Unit = {
                friendViewModel.setForegroundOnline(false)
                friendViewModel.endActiveWebRtcSession()
                enteredPrivateRoomId = null
                showAdminPanel = false
                roomViewModel.setActiveRoomId(null)
                familyViewModel.openFamilyRoom(null)
                performSafeSignOut(
                    credentialManager = credentialManager,
                    scope = scope,
                )
            }

            val ageVerified18Plus = myProfile?.ageVerified18Plus ?: true
            val safeGlobalCatalogThemes = remember(catalogThemes, ageVerified18Plus) {
                catalogThemes.filter { it.supportsAge(ageVerified18Plus) }
            }
            val resolvedGlobalTheme = remember(selectedAppThemeId, safeGlobalCatalogThemes) {
                ResolvedRoomTheme.resolve(selectedAppThemeId, safeGlobalCatalogThemes)
            }
            val globalPreset = remember(resolvedGlobalTheme.id) {
                RoomThemePreset.fromId(resolvedGlobalTheme.id)
            }

            val activeVaultSalt = localPasswordSalt.ifBlank { myProfile?.passwordSalt.orEmpty() }
            val activeVaultHash = localPasswordHash.ifBlank { myProfile?.passwordHash.orEmpty() }
            val activeVaultUsername = localUsername.ifBlank { myProfile?.username.orEmpty() }
            val shouldRequireLock = (autoLockTimeoutPref ?: -1) >= 0 &&
                !isAppUnlocked &&
                (activeVaultHash.isNotBlank() || myProfile == null || myProfile?.onboardingCompleted == true)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial)
                                activityTick++
                            }
                        }
                    }
            ) {
                if (enteredPrivateRoomId != null && !shouldRequireLock && myProfile?.banned != true) {
                    RoomExperienceRoot(
                        viewModel = roomViewModel,
                        currentUserId = uid,
                        ageVerified18Plus = ageVerified18Plus,
                        onExitedToNormalChat = {
                            enteredPrivateRoomId = null
                            roomViewModel.setActiveRoomId(null)
                            friendViewModel.postStatusBanner(
                                "Private Room exited & completely cleared for both of you."
                            )
                        },
                        onPartnerExitedRoom = {
                            enteredPrivateRoomId = null
                            roomViewModel.setActiveRoomId(null)
                            friendViewModel.postStatusBanner(
                                "Your friend exited Private Room — all private data cleared. You are back in Normal Chat."
                            )
                        },
                        onSignOut = doSignOut,
                    )
                } else {
                    GPrivateRoomTheme(preset = globalPreset, resolvedTheme = resolvedGlobalTheme) {
                        if (shouldRequireLock) {
                            LaunchedEffect(Unit) {
                                launchBiometricUnlock()
                            }
                            BiometricAndPasswordLockScreen(
                                expectedUsername = activeVaultUsername,
                                hasAppPassword = activeVaultHash.isNotBlank(),
                                errorText = lockAuthError,
                                onUnlockBiometric = { launchBiometricUnlock() },
                                onVerifyPassword = { typedUser, typedPass ->
                                    val cleanUser = FriendRepository.normalizeUsername(typedUser)
                                    val userMatches = activeVaultUsername.isBlank() || cleanUser == activeVaultUsername
                                    val passMatches = activeVaultHash.isNotBlank() &&
                                        RoomCrypto.verifyAppPassword(typedPass, activeVaultSalt, activeVaultHash)
                                    if (userMatches && passMatches) {
                                        markUnlocked()
                                    } else {
                                        lockAuthError = if (!userMatches) {
                                            "Username does not match @$activeVaultUsername."
                                        } else {
                                            "Incorrect app password."
                                        }
                                    }
                                },
                                onSignOut = doSignOut,
                            )
                        } else if (myProfile?.banned == true) {
                            BannedAccountScreen(
                                banReason = myProfile?.banReason.orEmpty(),
                                onSignOut = doSignOut,
                            )
                        } else if (!profileResolved || (myProfile == null && friendUiState is UiState.Loading)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(resolvedGlobalTheme.background),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(color = resolvedGlobalTheme.primary)
                            }
                        } else if (!friendViewModel.isAdmin && (myProfile == null || !myProfile!!.onboardingCompleted)) {
                            OnboardingScreen(
                                suggestedDisplayName = myProfile?.displayName?.takeIf { it.isNotBlank() } ?: displayName,
                                userEmail = email,
                                isBusy = isBusy,
                                actionError = actionError,
                                onClearError = friendViewModel::clearError,
                                onCheckUsername = friendViewModel::checkUsernameAvailability,
                                onCompleteOnboarding = { chosenName, chosenUser, is18Plus, rawPass ->
                                    friendViewModel.completeOnboarding(chosenName, chosenUser, is18Plus, rawPass)
                                },
                                onSignOut = doSignOut,
                            )
                        } else if (!nativeGoogleIdToken.isNullOrBlank()) {
                            GChatWebShell(
                                googleIdToken = nativeGoogleIdToken!!,
                                onNativeSignOut = {
                                    performSafeSignOut(credentialManager, scope) { nativeGoogleIdToken = null }
                                },
                            )
                        } else if (showAdminPanel && friendViewModel.isAdmin) {
                            val adminViewModel: AdminViewModel = viewModel(
                                key = "admin_$uid",
                                factory = viewModelFactory {
                                    initializer {
                                        val app = checkNotNull(this[APPLICATION_KEY]) {
                                            "APPLICATION_KEY missing from CreationExtras"
                                        }
                                        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                                        AdminViewModel(
                                            repository = AdminRepository(db),
                                            previewEngine = AmbientMusicEngine(),
                                            currentUserId = uid,
                                        )
                                    }
                                }
                            )
                            AdminPanelScreen(
                                viewModel = adminViewModel,
                                currentUserId = uid,
                                onCloseAdminPanel = { showAdminPanel = false },
                            )
                        } else {
                            val statusBanner by friendViewModel.statusBanner.collectAsStateWithLifecycle()
                            val localSpeakerOn by friendViewModel.localSpeakerOn.collectAsStateWithLifecycle()
                            val localVideoTrack by friendViewModel.localVideoTrack.collectAsStateWithLifecycle()
                            val remoteVideoTrack by friendViewModel.remoteVideoTrack.collectAsStateWithLifecycle()
                            val callTelemetry by friendViewModel.callTelemetry.collectAsStateWithLifecycle()
                            val friendScreenShieldEnabled by friendViewModel.screenShieldEnabled.collectAsStateWithLifecycle()
                            val mediaBytesCache by friendViewModel.mediaBytesCache.collectAsStateWithLifecycle()
                            val loadingMediaIds by friendViewModel.loadingMediaIds.collectAsStateWithLifecycle()
                            val typingIndicatorEnabled by friendViewModel.typingIndicatorEnabled.collectAsStateWithLifecycle()
                            val moodSharingEnabled by friendViewModel.moodSharingEnabled.collectAsStateWithLifecycle()
                            val myMoodStatus by friendViewModel.myMoodStatus.collectAsStateWithLifecycle()

                            val familyUiData by familyViewModel.uiData.collectAsStateWithLifecycle()
                            val familyIsBusy by familyViewModel.isBusy.collectAsStateWithLifecycle()
                            val familyActionError by familyViewModel.actionError.collectAsStateWithLifecycle()
                            val familyStatusBanner by familyViewModel.statusBanner.collectAsStateWithLifecycle()
                            val familyMediaBytesCache by familyViewModel.mediaBytesCache.collectAsStateWithLifecycle()
                            val familyLoadingMediaIds by familyViewModel.loadingMediaIds.collectAsStateWithLifecycle()
                            val familyVoiceJoined by familyViewModel.voiceJoined.collectAsStateWithLifecycle()
                            val familyVoiceMicMuted by familyViewModel.voiceMicMuted.collectAsStateWithLifecycle()
                            val familyLocalSpeakerOn by familyViewModel.localSpeakerOn.collectAsStateWithLifecycle()

                            val selectedFriendship = (friendUiState as? UiState.Success)?.data?.selectedFriendship
                            if (selectedFriendship != null) {
                                val data = (friendUiState as UiState.Success).data
                                val partnerUid = selectedFriendship.partnerUidFor(uid)
                                FriendChatScreen(
                                    friendship = selectedFriendship,
                                    partnerPresence = data.presenceByUid[partnerUid],
                                    messages = data.chatMessages,
                                    mediaBytesCache = mediaBytesCache,
                                    loadingMediaIds = loadingMediaIds,
                                    currentUserId = uid,
                                    isCurrentUserAdmin = friendViewModel.isAdmin,
                                    ageVerified18Plus = ageVerified18Plus,
                                    localSpeakerOn = localSpeakerOn,
                                    localVideoTrack = localVideoTrack,
                                    remoteVideoTrack = remoteVideoTrack,
                                    eglContext = friendViewModel.eglContext,
                                    telemetry = callTelemetry,
                                    isBusy = isBusy,
                                    actionError = actionError,
                                    statusBanner = statusBanner,
                                    onClearError = friendViewModel::clearError,
                                    onClearBanner = friendViewModel::clearBanner,
                                    onBack = { friendViewModel.openFriendChat(null) },
                                    onTypingChanged = { hasText ->
                                        friendViewModel.onTypingPulse(selectedFriendship.id, hasText)
                                    },
                                    onSendMessage = { txt, replyId, replyPrev ->
                                        friendViewModel.sendFriendMessage(selectedFriendship, txt, replyId, replyPrev)
                                    },
                                    onSendImage = { bytes, replyId, replyPrev ->
                                        friendViewModel.sendFriendMediaMessage(
                                            friendship = selectedFriendship,
                                            messageType = "IMAGE",
                                            bytes = bytes,
                                            mimeType = "image/jpeg",
                                            durationSec = 0,
                                            replyToId = replyId,
                                            replyPreview = replyPrev,
                                        )
                                    },
                                    onSendVoice = { bytes, dur, replyId, replyPrev ->
                                        friendViewModel.sendFriendMediaMessage(
                                            friendship = selectedFriendship,
                                            messageType = "VOICE",
                                            bytes = bytes,
                                            mimeType = "audio/mp4",
                                            durationSec = dur,
                                            replyToId = replyId,
                                            replyPreview = replyPrev,
                                        )
                                    },
                                    onSendVideo = { bytes, mime, dur, replyId, replyPrev ->
                                        friendViewModel.sendFriendMediaMessage(
                                            friendship = selectedFriendship,
                                            messageType = "VIDEO",
                                            bytes = bytes,
                                            mimeType = mime,
                                            durationSec = dur,
                                            replyToId = replyId,
                                            replyPreview = replyPrev,
                                        )
                                    },
                                    onLoadMedia = { msg, cb ->
                                        friendViewModel.loadFriendMedia(selectedFriendship.id, msg, cb)
                                    },
                                    onToggleReaction = { msg, emoji ->
                                        friendViewModel.toggleFriendReaction(selectedFriendship.id, msg, emoji)
                                    },
                                    onDeleteSelectedMessages = { msgs ->
                                        friendViewModel.deleteOwnFriendMessages(selectedFriendship.id, msgs)
                                    },
                                    onPostLocalBanner = friendViewModel::postStatusBanner,
                                    onStartVoiceCall = { friendViewModel.startFriendCall(selectedFriendship, "VOICE") },
                                    onStartVideoCall = { friendViewModel.startFriendCall(selectedFriendship, "VIDEO") },
                                    onAcceptCall = { friendViewModel.acceptFriendCall(selectedFriendship) },
                                    onEndCall = { friendViewModel.endFriendCall(selectedFriendship) },
                                    onToggleMute = { friendViewModel.toggleFriendCallMute(selectedFriendship) },
                                    onToggleCamera = { friendViewModel.toggleFriendCallCamera(selectedFriendship) },
                                    onToggleSpeaker = friendViewModel::toggleLocalSpeaker,
                                    onFlipCamera = friendViewModel::switchCallCamera,
                                    onSelectQualityMode = friendViewModel::setCallQualityMode,
                                    onInvitePrivateRoom = { friendViewModel.inviteToPrivateRoom(selectedFriendship) },
                                    onAcceptPrivateRoomInvite = { friendViewModel.acceptPrivateRoomInvite(selectedFriendship) },
                                    onDeclinePrivateRoomInvite = { friendViewModel.declineOrCancelPrivateInvite(selectedFriendship) },
                                    onEnterPrivateRoom = { friendViewModel.enterActivePrivateRoom(selectedFriendship) },
                                )
                            } else {
                                FriendHubScreen(
                                    uiState = friendUiState,
                                    familyUiData = familyUiData,
                                    familyIsBusy = familyIsBusy,
                                    familyActionError = familyActionError,
                                    familyStatusBanner = familyStatusBanner,
                                    familyMediaBytesCache = familyMediaBytesCache,
                                    familyLoadingMediaIds = familyLoadingMediaIds,
                                    familyVoiceJoined = familyVoiceJoined,
                                    familyVoiceMicMuted = familyVoiceMicMuted,
                                    familyLocalSpeakerOn = familyLocalSpeakerOn,
                                    currentUserId = uid,
                                    currentUserName = if (friendViewModel.isAdmin) "G Chat" else (myProfile?.displayName?.takeIf { it.isNotBlank() } ?: displayName),
                                    screenShieldEnabled = friendScreenShieldEnabled,
                                    autoLockTimeoutMinutes = autoLockTimeoutMinutes,
                                    privatePresenceMode = privatePresenceMode,
                                    selectedAppThemeId = selectedAppThemeId,
                                    catalogThemes = safeGlobalCatalogThemes,
                                    typingIndicatorEnabled = typingIndicatorEnabled,
                                    moodSharingEnabled = moodSharingEnabled,
                                    myMoodStatus = myMoodStatus,
                                    availableAppUpdate = availableAppUpdate,
                                    checkingAppUpdate = checkingAppUpdate,
                                    updateCheckMessage = updateCheckMessage,
                                    isBusy = isBusy,
                                    actionError = actionError,
                                    statusBanner = statusBanner,
                                    onClearError = friendViewModel::clearError,
                                    onClearBanner = friendViewModel::clearBanner,
                                    onPostLocalBanner = friendViewModel::postStatusBanner,
                                    onCheckForUpdates = friendViewModel::checkForAppUpdate,
                                    onSaveProfile = { nextName, nextAvatar, nextPresence, nextPass ->
                                        friendViewModel.updateProfileSettings(
                                            newDisplayName = nextName,
                                            newAvatarBase64 = nextAvatar,
                                            newPrivatePresenceMode = nextPresence,
                                            newRawPassword = nextPass,
                                        )
                                    },
                                    onToggleScreenShield = friendViewModel::setScreenShieldEnabled,
                                    onSelectAutoLockTimeout = friendViewModel::setAutoLockTimeoutMinutes,
                                    onLockAppNow = { isAppUnlocked = false },
                                    onToggleTypingIndicator = friendViewModel::setTypingIndicatorEnabled,
                                    onToggleMoodSharing = friendViewModel::setMoodSharingEnabled,
                                    onUpdateMyMood = friendViewModel::setMyMoodStatus,
                                    onSelectAppTheme = friendViewModel::setSelectedAppThemeId,
                                    onSendFriendRequest = friendViewModel::sendFriendRequest,
                                    onAcceptFriendRequest = friendViewModel::acceptFriendRequest,
                                    onDeclineOrRemoveFriend = friendViewModel::declineOrRemoveFriend,
                                    onReportUser = friendViewModel::submitUserReport,
                                    onOpenFriendChat = { friend -> friendViewModel.openFriendChat(friend.id) },
                                    onAcceptPrivateRoomInvite = friendViewModel::acceptPrivateRoomInvite,
                                    onDeclinePrivateRoomInvite = friendViewModel::declineOrCancelPrivateInvite,
                                    onToggleOrJoinFamilyVoice = familyViewModel::toggleOrJoinFamilyVoice,
                                    onLeaveFamilyVoice = familyViewModel::leaveFamilyVoice,
                                    onToggleFamilySpeaker = familyViewModel::toggleLocalSpeaker,
                                    onClearFamilyError = familyViewModel::clearError,
                                    onClearFamilyBanner = familyViewModel::clearBanner,
                                    onOpenFamilyRoom = familyViewModel::openFamilyRoom,
                                    onCreateFamilyRoom = familyViewModel::createFamilyRoom,
                                    onAddFamilyMember = familyViewModel::addMemberToRoom,
                                    onLeaveFamilyRoom = familyViewModel::leaveFamilyRoom,
                                    onSendFamilyMessage = familyViewModel::sendFamilyMessage,
                                    onSendFamilyMedia = familyViewModel::sendFamilyMediaMessage,
                                    onLoadFamilyMedia = familyViewModel::loadFamilyMedia,
                                    onToggleFamilyReaction = familyViewModel::toggleReaction,
                                    onDeleteFamilyMessages = familyViewModel::deleteOwnMessages,
                                    onPlayFamilyCatalogTrack = familyViewModel::selectAndPlayTrack,
                                    onPlayFamilyBuiltInTrack = familyViewModel::selectAndPlayBuiltInTrack,
                                    onToggleFamilyMusicPlayPause = familyViewModel::togglePlayPause,
                                    onStartFamilyBuiltInGame = familyViewModel::startBuiltInGame,
                                    onStartFamilyCatalogGame = familyViewModel::startCatalogGame,
                                    onCloseFamilyGame = familyViewModel::closeGame,
                                    onFamilyHtmlGameState = familyViewModel::updateFamilyHtmlGameState,
                                    onFamilyHtmlGameWin = familyViewModel::reportFamilyHtmlGameResult,
                                    onSubmitFamilyQuizOption = familyViewModel::submitFamilyQuizOption,
                                    onSubmitFamilyScrambleGuess = familyViewModel::submitFamilyScrambleGuess,
                                    onUpdateFamilyTheme = familyViewModel::updateFamilyTheme,
                                    onOpenAdminPanel = { showAdminPanel = true },
                                    onOpenSupportChat = friendViewModel::openSupportChat,
                                    onSignOut = doSignOut,
                                )
                            }
                        }

                        val pendingUpdate = availableAppUpdate
                        if (pendingUpdate != null &&
                            pendingUpdate.hasUpdate &&
                            pendingUpdate.updateUrl.startsWith("https://") &&
                            !shouldRequireLock &&
                            enteredPrivateRoomId == null &&
                            myProfile?.banned != true &&
                            (pendingUpdate.forceUpdate || dismissedUpdateVersion != pendingUpdate.latestVersionCode)
                        ) {
                            AlertDialog(
                                onDismissRequest = {
                                    if (!pendingUpdate.forceUpdate) {
                                        dismissedUpdateVersion = pendingUpdate.latestVersionCode
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = Icons.Filled.SystemUpdate,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                },
                                title = {
                                    Text("Update Available (v${pendingUpdate.latestVersionName})")
                                },
                                text = {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = "Current: v${BuildConfig.VERSION_NAME} • New: v${pendingUpdate.latestVersionName}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        if (pendingUpdate.releaseNotes.isNotBlank()) {
                                            Text(
                                                text = pendingUpdate.releaseNotes,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                },
                                confirmButton = {
                                    Button(
                                        onClick = {
                                            runCatching {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(pendingUpdate.updateUrl))
                                                context.startActivity(intent)
                                            }.onFailure {
                                                friendViewModel.postStatusBanner("Could not open update link.")
                                            }
                                            if (!pendingUpdate.forceUpdate) {
                                                dismissedUpdateVersion = pendingUpdate.latestVersionCode
                                            }
                                        },
                                        modifier = Modifier.testTag("in_app_update_now_button"),
                                    ) {
                                        Text("Update Now")
                                    }
                                },
                                dismissButton = {
                                    if (!pendingUpdate.forceUpdate) {
                                        TextButton(
                                            onClick = {
                                                dismissedUpdateVersion = pendingUpdate.latestVersionCode
                                            },
                                            modifier = Modifier.testTag("in_app_update_later_button"),
                                        ) {
                                            Text("Later")
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}


private class GChatAndroidBridge(
    private val signOutAction: () -> Unit,
) {
    @JavascriptInterface
    fun signOutNative() {
        Handler(Looper.getMainLooper()).post { signOutAction() }
    }
}

@Composable
private fun GChatWebShell(
    googleIdToken: String,
    onNativeSignOut: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context.findFragmentActivity()
    val bridge = remember {
        GChatAndroidBridge(
            signOutAction = onNativeSignOut,
        )
    }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                settings.allowFileAccess = false
                settings.allowContentAccess = true
                settings.javaScriptCanOpenWindowsAutomatically = false
                settings.setSupportMultipleWindows(false)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) settings.safeBrowsingEnabled = true
                addJavascriptInterface(bridge, "GChatAndroid")
                var nativeTokenInjected = false
                webViewClient = object : WebViewClient() {
                    private val trustedHosts = setOf(
                        "web-apk-parity.gchat-eli.pages.dev",
                        "gchat-eli.pages.dev",
                    )
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val uri = request.url
                        if (uri.scheme == "https" && uri.host in trustedHosts) return false
                        return true
                    }

                    override fun onPageFinished(view: WebView, pageUrl: String) {
                        super.onPageFinished(view, pageUrl)
                        if (!nativeTokenInjected && Uri.parse(pageUrl).host in trustedHosts) {
                            nativeTokenInjected = true
                            val tokenLiteral = JSONObject.quote(googleIdToken)
                            view.evaluateJavascript(
                                "window.GChatNativeAuth && window.GChatNativeAuth.signInWithGoogleIdToken($tokenLiteral).catch(function(e){console.error('Native Google sign-in handoff failed.',e);});",
                                null,
                            )
                        }
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onShowFileChooser(
                        webView: WebView,
                        filePathCallback: ValueCallback<Array<Uri>>,
                        fileChooserParams: WebChromeClient.FileChooserParams,
                    ): Boolean {
                        val chooserIntent = runCatching { fileChooserParams.createIntent() }.getOrNull()
                            ?: return false
                        return (activity as? MainActivity)?.openWebFileChooser(filePathCallback, chooserIntent) ?: false
                    }

                    override fun onPermissionRequest(request: PermissionRequest) {
                        val host = request.origin.host
                        if (host !in setOf("web-apk-parity.gchat-eli.pages.dev", "gchat-eli.pages.dev")) {
                            request.deny()
                            return
                        }
                        val required = buildList {
                            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE in request.resources) add(Manifest.permission.CAMERA)
                            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE in request.resources) add(Manifest.permission.RECORD_AUDIO)
                        }.distinct()
                        val missing = required.filter {
                            ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED
                        }
                        if (missing.isEmpty()) {
                            request.grant(request.resources)
                        } else if (activity != null) {
                            activity.runOnUiThread {
                                (activity as? MainActivity)?.requestWebMediaPermissions(request, missing.toTypedArray())
                                    ?: request.deny()
                            }
                        } else request.deny()
                    }
                }
                loadUrl(if (BuildConfig.DEBUG) {
                    "https://web-apk-parity.gchat-eli.pages.dev/"
                } else {
                    "https://gchat-eli.pages.dev/"
                })
            }
        },
        update = { view ->
            // The token is read from the bridge only during the trusted page's first load.
        },
    )
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

@Composable
private fun BiometricAndPasswordLockScreen(
    expectedUsername: String,
    hasAppPassword: Boolean,
    errorText: String?,
    onUnlockBiometric: () -> Unit,
    onVerifyPassword: (username: String, password: String) -> Unit,
    onSignOut: () -> Unit,
) {
    var usernameInput by remember(expectedUsername) { mutableStateOf(expectedUsername) }
    var passwordInput by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .imePadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = "App locked",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(32.dp),
                    )
                }
                Text(
                    text = "G Chat Locked",
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Unlock with fingerprint or enter your @username & App Password.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                }
                Button(
                    onClick = onUnlockBiometric,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("biometric_unlock_button"),
                ) {
                    Icon(Icons.Filled.Fingerprint, contentDescription = null)
                    Text(" Unlock with Fingerprint / PIN")
                }

                if (hasAppPassword) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    OutlinedTextField(
                        value = usernameInput,
                        onValueChange = { usernameInput = it },
                        label = { Text("Username") },
                        leadingIcon = { Icon(Icons.Filled.AlternateEmail, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("lock_username_input"),
                    )
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text("App Password") },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = "Toggle password visibility",
                                )
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("lock_password_input"),
                    )
                    OutlinedButton(
                        onClick = { onVerifyPassword(usernameInput, passwordInput) },
                        enabled = passwordInput.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("password_unlock_button"),
                    ) {
                        Text("Unlock with Password")
                    }
                }

                Spacer(Modifier.height(2.dp))
                TextButton(
                    onClick = onSignOut,
                    modifier = Modifier.testTag("lock_sign_out_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" Sign Out / Switch Google Account")
                }
            }
        }
    }
}

@Composable
private fun BannedAccountScreen(
    banReason: String,
    onSignOut: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Block,
                    contentDescription = "Account suspended",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(48.dp),
                )
                Text(
                    text = "Account Suspended",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                Text(
                    text = if (banReason.isNotBlank()) banReason else "Your account has been restricted by the administrator.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Button(
                    onClick = onSignOut,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("banned_sign_out_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                    Text(" Sign Out")
                }
            }
        }
    }
}
