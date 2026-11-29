package com.example

import android.content.Context
import android.content.ContextWrapper
import android.Manifest
import android.media.AudioManager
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
import java.util.UUID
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
import android.widget.Toast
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
import com.example.ui.auth.onGoogleSignInClicked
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
import kotlinx.coroutines.runBlocking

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
    LaunchedEffect(screenShieldEnabled) {
        val activity = context.findFragmentActivity() ?: return@LaunchedEffect
        if (screenShieldEnabled) {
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
    val activeVaultSalt = localPasswordSalt
    val activeVaultHash = localPasswordHash
    val activeVaultUsername = localUsername
    val shouldRequireLock = user != null &&
        (autoLockTimeoutPref ?: -1) >= 0 &&
        !isAppUnlocked

    if (user != null && autoLockTimeoutPref == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        )
    } else if (shouldRequireLock) {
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
            onSignOut = {
                performSafeSignOut(credentialManager, scope) { nativeGoogleIdToken = null }
            },
        )
    } else {
        GChatWebShell(
            googleIdToken = nativeGoogleIdToken,
            onNativeGoogleSignIn = {
                onGoogleSignInClicked(
                    context = context,
                    credentialManager = credentialManager,
                    onAuthSuccess = { googleIdToken ->
                        initialWebTokenRequestAttempted = true
                        nativeGoogleIdToken = googleIdToken
                        markUnlocked()
                        currentUser = Firebase.auth.currentUser
                    },
                    onAuthError = { message ->
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    },
                    scope = scope,
                )
            },
            onNativeSignOut = {
                performSafeSignOut(credentialManager, scope) { nativeGoogleIdToken = null }
            },
            onSaveLocalVaultCredentials = { username, salt, hash ->
                scope.launch {
                    privacyStore.saveLocalVaultCredentials(username, salt, hash)
                }
            },
            onGetDeviceSecuritySettings = {
                runBlocking {
                    JSONObject()
                        .put("screenShieldEnabled", privacyStore.screenShieldEnabled.first())
                        .put("autoLockTimeoutMinutes", privacyStore.autoLockTimeoutMinutes.first())
                        .toString()
                }
            },
            onSetScreenShieldEnabled = { enabled ->
                scope.launch { privacyStore.setScreenShieldEnabled(enabled) }
            },
            onSetAutoLockTimeoutMinutes = { minutes ->
                scope.launch { privacyStore.setAutoLockTimeoutMinutes(minutes) }
            },
        )
    }
}

class GChatAndroidBridge(
    context: Context,
    private val bridgeNonce: String,
    private val signInAction: () -> Unit,
    private val signOutAction: () -> Unit,
    private val saveVaultAction: (String, String, String) -> Unit,
    private val getSecuritySettingsAction: () -> String,
    private val setScreenShieldAction: (Boolean) -> Unit,
    private val setAutoLockTimeoutAction: (Int) -> Unit,
) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var originalAudioMode: Int? = null
    private var originalSpeakerphoneOn: Boolean? = null

    @JavascriptInterface
    fun requestGoogleSignIn(nonce: String) {
        if (nonce != bridgeNonce) return
        Handler(Looper.getMainLooper()).post { signInAction() }
    }

    @JavascriptInterface
    fun signOutNative(nonce: String) {
        if (nonce != bridgeNonce) return
        Handler(Looper.getMainLooper()).post { signOutAction() }
    }

    @JavascriptInterface
    fun saveLocalVaultCredentials(nonce: String, username: String, saltHex: String, hashHex: String) {
        if (nonce != bridgeNonce) return
        Handler(Looper.getMainLooper()).post { saveVaultAction(username, saltHex, hashHex) }
    }

    @JavascriptInterface
    fun getDeviceSecuritySettings(nonce: String): String {
        if (nonce != bridgeNonce) return "{}"
        return getSecuritySettingsAction()
    }

    @JavascriptInterface
    fun setScreenShieldEnabled(nonce: String, enabled: Boolean) {
        if (nonce != bridgeNonce) return
        Handler(Looper.getMainLooper()).post { setScreenShieldAction(enabled) }
    }

    @JavascriptInterface
    fun setAutoLockTimeoutMinutes(nonce: String, minutes: Int) {
        if (nonce != bridgeNonce || minutes !in -1..60) return
        Handler(Looper.getMainLooper()).post { setAutoLockTimeoutAction(minutes) }
    }

    @JavascriptInterface
    fun setSpeakerphoneEnabled(nonce: String, enabled: Boolean) {
        if (nonce != bridgeNonce) return
        Handler(Looper.getMainLooper()).post {
            if (originalAudioMode == null) {
                originalAudioMode = audioManager.mode
                originalSpeakerphoneOn = audioManager.isSpeakerphoneOn
            }
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            audioManager.isSpeakerphoneOn = enabled
        }
    }

    @JavascriptInterface
    fun resetCallAudioRoute(nonce: String) {
        if (nonce != bridgeNonce) return
        Handler(Looper.getMainLooper()).post {
            val mode = originalAudioMode
            val speaker = originalSpeakerphoneOn
            if (mode != null) audioManager.mode = mode
            if (speaker != null) audioManager.isSpeakerphoneOn = speaker
            originalAudioMode = null
            originalSpeakerphoneOn = null
        }
    }
}

@Composable
private fun GChatWebShell(
    googleIdToken: String?,
    onNativeGoogleSignIn: () -> Unit,
    onNativeSignOut: () -> Unit,
    onSaveLocalVaultCredentials: (String, String, String) -> Unit,
    onGetDeviceSecuritySettings: () -> String,
    onSetScreenShieldEnabled: (Boolean) -> Unit,
    onSetAutoLockTimeoutMinutes: (Int) -> Unit,
) {
    val context = LocalContext.current
    val activity = context.findFragmentActivity()
    val trustedWebHosts = remember(BuildConfig.GCHAT_WEB_APP_URL) {
        setOfNotNull(
            Uri.parse(BuildConfig.GCHAT_WEB_APP_URL).host?.lowercase(),
            "gchat-eli.pages.dev",
            "web-apk-parity.gchat-eli.pages.dev",
        )
    }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pageReady by remember { mutableStateOf(false) }
    val bridgeNonce = remember { UUID.randomUUID().toString() }
    val bridge = remember {
        GChatAndroidBridge(
            context = context,
            bridgeNonce = bridgeNonce,
            signInAction = onNativeGoogleSignIn,
            signOutAction = onNativeSignOut,
            saveVaultAction = onSaveLocalVaultCredentials,
            getSecuritySettingsAction = onGetDeviceSecuritySettings,
            setScreenShieldAction = onSetScreenShieldEnabled,
            setAutoLockTimeoutAction = onSetAutoLockTimeoutMinutes,
        )
    }
    LaunchedEffect(googleIdToken, pageReady, webViewRef, bridgeNonce) {
        val webView = webViewRef ?: return@LaunchedEffect
        if (!pageReady) return@LaunchedEffect
        val nonceLiteral = JSONObject.quote(bridgeNonce)
        webView.evaluateJavascript("window.__GCHAT_NATIVE_BRIDGE_NONCE=$nonceLiteral;", null)
        val token = googleIdToken?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        val tokenLiteral = JSONObject.quote(token)
        webView.evaluateJavascript(
            "window.GChatNativeAuth && window.GChatNativeAuth.signInWithGoogleIdToken($tokenLiteral).catch(function(e){console.error('Native Google sign-in handoff failed.',e);});",
            null,
        )
    }
    DisposableEffect(Unit) {
        onDispose {
            bridge.resetCallAudioRoute(bridgeNonce)
            webViewRef?.apply {
                stopLoading()
                removeJavascriptInterface("GChatAndroid")
                destroy()
            }
        }
    }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                webViewRef = this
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
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val uri = request.url
                        if (!request.isForMainFrame) return false
                        if (uri.scheme == "https" && uri.host?.lowercase() in trustedWebHosts) return false
                        if (uri.scheme == "https" || uri.scheme == "mailto") {
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                        }
                        return true
                    }

                    override fun onPageStarted(view: WebView, pageUrl: String, favicon: android.graphics.Bitmap?) {
                        super.onPageStarted(view, pageUrl, favicon)
                        pageReady = false
                    }

                    override fun onPageFinished(view: WebView, pageUrl: String) {
                        super.onPageFinished(view, pageUrl)
                        if (Uri.parse(pageUrl).host?.lowercase() in trustedWebHosts) {
                            val nonceLiteral = JSONObject.quote(bridgeNonce)
                            view.evaluateJavascript(
                                "window.__GCHAT_NATIVE_BRIDGE_NONCE=$nonceLiteral; window.GChatNativeBridgeReady && window.GChatNativeBridgeReady();",
                                null,
                            )
                            pageReady = true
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
                        val origin = request.origin
                        val host = origin.host?.lowercase()
                        if (origin.scheme != "https" || host !in trustedWebHosts) {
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
                loadUrl(BuildConfig.GCHAT_WEB_APP_URL)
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
