package com.example.media

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.SignalType
import com.example.data.WebRtcIceConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpParameters
import org.webrtc.RtpReceiver
import org.webrtc.RtpSender
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

enum class CallQualityMode(
    val label: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val startBitrateBps: Int,
    val minBitrateBps: Int,
    val maxBitrateBps: Int,
) {
    AUTO_ADAPTIVE(
        label = "Auto Smart",
        width = 960,
        height = 540,
        fps = 24,
        startBitrateBps = 700_000,
        minBitrateBps = 140_000,
        maxBitrateBps = 1_300_000,
    ),
    HD_QUALITY(
        label = "HD 720p",
        width = 1280,
        height = 720,
        fps = 30,
        startBitrateBps = 1_600_000,
        minBitrateBps = 450_000,
        maxBitrateBps = 2_200_000,
    ),
    DATA_SAVER(
        label = "Low Data",
        width = 480,
        height = 360,
        fps = 15,
        startBitrateBps = 220_000,
        minBitrateBps = 90_000,
        maxBitrateBps = 280_000,
    ),
}

data class WebRtcTelemetryState(
    val sessionKey: String? = null,
    val iceState: String = "IDLE",
    val qualityMode: CallQualityMode = CallQualityMode.AUTO_ADAPTIVE,
    val rttMs: Int? = null,
    val packetLossPct: Int? = null,
    val bitrateKbps: Int? = null,
    val usingRelay: Boolean = false,
    val isFrontCamera: Boolean = true,
    val localVideoActive: Boolean = false,
    val remoteVideoActive: Boolean = false,
)

data class IncomingCallSignal(
    val id: String,
    val senderUid: String,
    val type: SignalType,
    val payload: String,
)

class WebRtcCallEngine(
    context: Context,
    private val currentUserId: String,
) {
    private val appContext = context.applicationContext
    private val webrtcExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "WebRtcEngineThread").apply { isDaemon = true }
    }
    private val webrtcDispatcher = webrtcExecutor.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + webrtcDispatcher)

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()

    val eglBase: EglBase = EglBase.create()
    val eglContext: EglBase.Context get() = eglBase.eglBaseContext

    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var localVideoTrackInternal: VideoTrack? = null
    private var videoSender: RtpSender? = null

    private val _localVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val localVideoTrack: StateFlow<VideoTrack?> = _localVideoTrack.asStateFlow()

    private val _remoteVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val remoteVideoTrack: StateFlow<VideoTrack?> = _remoteVideoTrack.asStateFlow()

    private val _telemetry = MutableStateFlow(WebRtcTelemetryState())
    val telemetry: StateFlow<WebRtcTelemetryState> = _telemetry.asStateFlow()

    private var activeSessionKey: String? = null
    private var activeSessionEpoch: Long = 0L
    private var isCallerRole: Boolean = false
    private var desiredMicMuted: Boolean = false
    private var desiredCameraOn: Boolean = false
    private var isFrontCam: Boolean = true
    private var hasSetRemoteDescription: Boolean = false
    private var hasCreatedInitialOfferOrAnswer: Boolean = false
    private var onEmitSignal: (suspend (SignalType, String) -> Unit)? = null

    private val processedSignalIds = LinkedHashSet<String>()
    private val queuedRawSignalIds = LinkedHashSet<String>()
    private val bufferedRawSignals = mutableListOf<IncomingCallSignal>()
    private val pendingRemoteCandidates = mutableListOf<IceCandidate>()
    private var cachedDynamicIceUrl: String? = null
    private var cachedDynamicIceFetchedAtMs: Long = 0L
    private var cachedDynamicIceServers: List<PeerConnection.IceServer> = emptyList()
    private var statsJob: Job? = null
    private var prevBytesSent: Long = 0L
    private var prevStatsTimestampMs: Long = 0L
    private var currentAdaptiveTargetBps: Int = CallQualityMode.AUTO_ADAPTIVE.startBitrateBps

    fun startOrUpdateSession(
        sessionKey: String,
        sessionEpoch: Long,
        isCaller: Boolean,
        micMuted: Boolean,
        cameraOn: Boolean,
        iceConfig: WebRtcIceConfig?,
        emitSignal: suspend (SignalType, String) -> Unit,
    ) {
        scope.launch {
            onEmitSignal = emitSignal
            desiredMicMuted = micMuted
            desiredCameraOn = cameraOn

            if (activeSessionKey != sessionKey) {
                teardownPeerOnly()
                activeSessionKey = sessionKey
                activeSessionEpoch = sessionEpoch
                isCallerRole = isCaller
                hasSetRemoteDescription = false
                hasCreatedInitialOfferOrAnswer = false
                processedSignalIds.clear()
                queuedRawSignalIds.clear()
                bufferedRawSignals.clear()
                pendingRemoteCandidates.clear()
                prevBytesSent = 0L
                prevStatsTimestampMs = 0L
                currentAdaptiveTargetBps = _telemetry.value.qualityMode.startBitrateBps
                _telemetry.value = _telemetry.value.copy(
                    sessionKey = sessionKey,
                    iceState = "CONNECTING",
                    rttMs = null,
                    packetLossPct = null,
                    bitrateKbps = null,
                    usingRelay = false,
                    localVideoActive = false,
                    remoteVideoActive = false,
                )

                val iceServers = resolveIceServers(iceConfig)
                if (activeSessionKey != sessionKey) {
                    return@launch
                }
                createPeerConnectionInternal(iceServers, enableVideo = cameraOn)
                startStatsLoop()

                if (isCallerRole && !hasCreatedInitialOfferOrAnswer) {
                    hasCreatedInitialOfferOrAnswer = true
                    createAndSendOffer()
                }
                drainBufferedSignals()
            } else {
                val pc = peerConnection
                val pcFactory = factory
                if (pc != null && pcFactory != null && localAudioTrack == null) {
                    if (attachLocalAudioTrackInternal(pcFactory, pc)) {
                        if (isCallerRole || hasSetRemoteDescription) {
                            createAndSendOffer()
                        }
                    }
                }
                applyMicMuteInternal(micMuted)
                applyCameraEnabledInternal(cameraOn)
                drainBufferedSignals()
            }
        }
    }

    fun processSignals(signals: List<IncomingCallSignal>) {
        if (signals.isEmpty()) return
        scope.launch {
            for (sig in signals) {
                if (sig.id in processedSignalIds || sig.id in queuedRawSignalIds) continue
                if (sig.senderUid == currentUserId) {
                    processedSignalIds.add(sig.id)
                    continue
                }
                queuedRawSignalIds.add(sig.id)
                bufferedRawSignals.add(sig)
            }
            drainBufferedSignals()
        }
    }

    private suspend fun drainBufferedSignals() {
        val pc = peerConnection ?: return
        if (bufferedRawSignals.isEmpty()) return
        val batch = bufferedRawSignals.toList()
        bufferedRawSignals.clear()
        for (sig in batch) {
            if (sig.id in processedSignalIds) continue
            if (sig.senderUid == currentUserId) {
                processedSignalIds.add(sig.id)
                continue
            }
            val parsed = runCatching { JSONObject(sig.payload) }.getOrNull()
            val sigEpoch = parsed?.optLong("session", 0L) ?: 0L
            if (activeSessionEpoch > 0L && sigEpoch > 0L && sigEpoch != activeSessionEpoch) {
                processedSignalIds.add(sig.id)
                continue
            }

            processedSignalIds.add(sig.id)
            when (sig.type) {
                SignalType.OFFER -> {
                    val sdp = parsed?.optString("sdp")?.takeIf { it.isNotBlank() }
                        ?: sig.payload.takeIf { !sig.payload.trimStart().startsWith("{") && it.isNotBlank() }
                        ?: ""
                    if (sdp.isNotBlank()) {
                        val desc = SessionDescription(SessionDescription.Type.OFFER, sdp)
                        val ok = setRemoteDescriptionAwait(pc, desc)
                        if (ok) {
                            hasSetRemoteDescription = true
                            flushPendingIceCandidates(pc)
                            createAndSendAnswer()
                        }
                    }
                }

                SignalType.ANSWER -> {
                    val sdp = parsed?.optString("sdp")?.takeIf { it.isNotBlank() }
                        ?: sig.payload.takeIf { !sig.payload.trimStart().startsWith("{") && it.isNotBlank() }
                        ?: ""
                    if (sdp.isNotBlank()) {
                        val desc = SessionDescription(SessionDescription.Type.ANSWER, sdp)
                        val ok = setRemoteDescriptionAwait(pc, desc)
                        if (ok) {
                            hasSetRemoteDescription = true
                            flushPendingIceCandidates(pc)
                        }
                    }
                }

                SignalType.ICE -> {
                    if (parsed != null) {
                        val sdpMid = parsed.optString("sdpMid")
                        val sdpMLineIndex = parsed.optInt("sdpMLineIndex", 0)
                        val candidateStr = parsed.optString("candidate")
                        if (candidateStr.isNotBlank()) {
                            val ice = IceCandidate(sdpMid, sdpMLineIndex, candidateStr)
                            if (hasSetRemoteDescription) {
                                pc.addIceCandidate(ice)
                            } else {
                                pendingRemoteCandidates.add(ice)
                            }
                        }
                    }
                }

                SignalType.HANGUP -> {
                    _telemetry.value = _telemetry.value.copy(iceState = "ENDED")
                }
            }
        }
    }

    fun setQualityMode(mode: CallQualityMode) {
        scope.launch {
            currentAdaptiveTargetBps = mode.startBitrateBps
            _telemetry.value = _telemetry.value.copy(qualityMode = mode)
            applyVideoBitrateAndFormat(mode, currentAdaptiveTargetBps)
        }
    }

    fun switchCamera() {
        scope.launch {
            val capturer = videoCapturer ?: return@launch
            capturer.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
                override fun onCameraSwitchDone(isFrontCamera: Boolean) {
                    isFrontCam = isFrontCamera
                    _telemetry.value = _telemetry.value.copy(isFrontCamera = isFrontCamera)
                }

                override fun onCameraSwitchError(errorDescription: String?) {
                    Log.w(TAG, "Camera switch error: $errorDescription")
                }
            })
        }
    }

    fun endSession() {
        scope.launch {
            teardownPeerOnly()
            activeSessionKey = null
            activeSessionEpoch = 0L
            onEmitSignal = null
            _telemetry.value = WebRtcTelemetryState(qualityMode = _telemetry.value.qualityMode)
        }
    }

    fun release() {
        scope.launch {
            teardownPeerOnly()
            runCatching { factory?.dispose() }
            factory = null
            runCatching { eglBase.release() }
        }
        scope.cancel()
        webrtcExecutor.shutdown()
    }

    private fun ensureFactory(): PeerConnectionFactory {
        factory?.let { return it }
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(appContext)
                .setEnableInternalTracer(false)
                .createInitializationOptions()
        )
        val audioModule = JavaAudioDeviceModule.builder(appContext)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .setAudioRecordErrorCallback(object : JavaAudioDeviceModule.AudioRecordErrorCallback {
                override fun onWebRtcAudioRecordInitError(errorMessage: String?) {
                    Log.e(TAG, "AudioRecord init error: $errorMessage")
                }
                override fun onWebRtcAudioRecordStartError(
                    errorCode: JavaAudioDeviceModule.AudioRecordStartErrorCode?,
                    errorMessage: String?,
                ) {
                    Log.e(TAG, "AudioRecord start error ($errorCode): $errorMessage")
                }
                override fun onWebRtcAudioRecordError(errorMessage: String?) {
                    Log.e(TAG, "AudioRecord error: $errorMessage")
                }
            })
            .setAudioTrackErrorCallback(object : JavaAudioDeviceModule.AudioTrackErrorCallback {
                override fun onWebRtcAudioTrackInitError(errorMessage: String?) {
                    Log.e(TAG, "AudioTrack init error: $errorMessage")
                }
                override fun onWebRtcAudioTrackStartError(
                    errorCode: JavaAudioDeviceModule.AudioTrackStartErrorCode?,
                    errorMessage: String?,
                ) {
                    Log.e(TAG, "AudioTrack start error ($errorCode): $errorMessage")
                }
                override fun onWebRtcAudioTrackError(errorMessage: String?) {
                    Log.e(TAG, "AudioTrack error: $errorMessage")
                }
            })
            .createAudioDeviceModule()
        val encoderFactory = DefaultVideoEncoderFactory(eglContext, true, true)
        val decoderFactory = DefaultVideoDecoderFactory(eglContext)

        val created = PeerConnectionFactory.builder()
            .setAudioDeviceModule(audioModule)
            .setVideoEncoderFactory(encoderFactory)
            .setVideoDecoderFactory(decoderFactory)
            .createPeerConnectionFactory()
        audioModule.release()
        factory = created
        return created
    }

    private suspend fun resolveIceServers(config: WebRtcIceConfig?): List<PeerConnection.IceServer> {
        val servers = mutableListOf<PeerConnection.IceServer>()

        // 1. Admin custom TURN servers (Cloudflare / self-hosted Coturn / custom)
        if (config != null && config.turnUrls.isNotEmpty()) {
            val builder = PeerConnection.IceServer.builder(config.turnUrls)
            if (config.turnUsername.isNotBlank()) builder.setUsername(config.turnUsername)
            if (config.turnCredential.isNotBlank()) builder.setPassword(config.turnCredential)
            servers.add(builder.createIceServer())
        }

        // 2. Dynamic Cloudflare / Metered TURN endpoint (with default Cloudflare Worker fallback & 4-min cache)
        val meteredUrl = config?.meteredApiUrl?.trim()?.takeIf { it.startsWith("https://") }
            ?: DEFAULT_TURN_ENDPOINT
        if (meteredUrl.startsWith("https://")) {
            val nowMs = System.currentTimeMillis()
            val cacheFresh = cachedDynamicIceUrl == meteredUrl &&
                cachedDynamicIceServers.isNotEmpty() &&
                (nowMs - cachedDynamicIceFetchedAtMs) < ICE_CACHE_TTL_MS
            val dynamic = if (cacheFresh) {
                cachedDynamicIceServers
            } else {
                fetchDynamicIceServers(meteredUrl).also { fetched ->
                    if (fetched.isNotEmpty()) {
                        cachedDynamicIceUrl = meteredUrl
                        cachedDynamicIceFetchedAtMs = nowMs
                        cachedDynamicIceServers = fetched
                    }
                }
            }
            dynamic.forEach { servers.add(it) }
        }

        // 3. Free low-latency STUN servers (Cloudflare + Google)
        servers.add(
            PeerConnection.IceServer.builder(
                listOf(
                    "stun:stun.cloudflare.com:3478",
                    "stun:stun.l.google.com:19302",
                    "stun:stun1.l.google.com:19302",
                    "stun:stun2.l.google.com:19302",
                )
            ).createIceServer()
        )

        // 4. Built-in free public OpenRelay TURN fallback for symmetric mobile NAT
        val useFallback = config?.usePublicOpenRelay ?: true
        if (useFallback) {
            servers.add(
                PeerConnection.IceServer.builder(
                    listOf(
                        "turn:global.relay.metered.ca:80",
                        "turn:global.relay.metered.ca:80?transport=tcp",
                        "turn:global.relay.metered.ca:443",
                        "turns:global.relay.metered.ca:443?transport=tcp",
                    )
                )
                    .setUsername("openrelayproject")
                    .setPassword("openrelayproject")
                    .createIceServer()
            )
        }
        return servers
    }

    private suspend fun fetchDynamicIceServers(url: String): List<PeerConnection.IceServer> =
        withContext(Dispatchers.IO) {
            val out = mutableListOf<PeerConnection.IceServer>()
            runCatching {
                val request = Request.Builder().url(url).get().build()
                httpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string()?.trim().orEmpty()
                    if (body.isEmpty()) return@use
                    val array = if (body.startsWith("[")) {
                        JSONArray(body)
                    } else {
                        JSONObject(body).optJSONArray("iceServers") ?: JSONArray()
                    }
                    for (i in 0 until array.length()) {
                        val item = array.optJSONObject(i) ?: continue
                        val urlsList = mutableListOf<String>()
                        val urlsAny = item.opt("urls")
                        when (urlsAny) {
                            is String -> if (urlsAny.isNotBlank()) urlsList.add(urlsAny)
                            is JSONArray -> {
                                for (j in 0 until urlsAny.length()) {
                                    val u = urlsAny.optString(j)
                                    if (u.isNotBlank()) urlsList.add(u)
                                }
                            }
                        }
                        if (urlsList.isNotEmpty()) {
                            val b = PeerConnection.IceServer.builder(urlsList)
                            val user = item.optString("username")
                            val cred = item.optString("credential")
                            if (user.isNotBlank()) b.setUsername(user)
                            if (cred.isNotBlank()) b.setPassword(cred)
                            out.add(b.createIceServer())
                        }
                    }
                }
            }.onFailure {
                Log.w(TAG, "Dynamic ICE endpoint fetch failed, using STUN/fallback", it)
            }
            out
        }

    private fun createPeerConnectionInternal(
        iceServers: List<PeerConnection.IceServer>,
        enableVideo: Boolean,
    ) {
        val pcFactory = ensureFactory()
        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
            iceCandidatePoolSize = 4
        }

        val pc = pcFactory.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState?) = Unit

            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                val label = when (newState) {
                    PeerConnection.IceConnectionState.NEW -> "INITIALIZING"
                    PeerConnection.IceConnectionState.CHECKING -> "CONNECTING"
                    PeerConnection.IceConnectionState.CONNECTED -> "CONNECTED"
                    PeerConnection.IceConnectionState.COMPLETED -> "CONNECTED"
                    PeerConnection.IceConnectionState.DISCONNECTED -> "RECONNECTING"
                    PeerConnection.IceConnectionState.FAILED -> "POOR / FAILED"
                    PeerConnection.IceConnectionState.CLOSED -> "ENDED"
                    null -> "CONNECTING"
                }
                _telemetry.value = _telemetry.value.copy(iceState = label)
                if (newState == PeerConnection.IceConnectionState.FAILED && isCallerRole) {
                    scope.launch { createAndSendOffer(iceRestart = true) }
                }
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) = Unit

            override fun onIceCandidate(candidate: IceCandidate?) {
                val cand = candidate ?: return
                val payload = JSONObject().apply {
                    put("session", activeSessionEpoch)
                    put("sdpMid", cand.sdpMid ?: "")
                    put("sdpMLineIndex", cand.sdpMLineIndex)
                    put("candidate", cand.sdp)
                }.toString()
                scope.launch {
                    onEmitSignal?.invoke(SignalType.ICE, payload)
                }
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
            override fun onAddStream(stream: MediaStream?) {
                stream?.audioTracks?.forEach { it.setEnabled(true) }
                val vTrack = stream?.videoTracks?.firstOrNull()
                if (vTrack != null) {
                    vTrack.setEnabled(true)
                    _remoteVideoTrack.value = vTrack
                    _telemetry.value = _telemetry.value.copy(remoteVideoActive = true)
                }
            }

            override fun onRemoveStream(stream: MediaStream?) {
                if (stream?.videoTracks?.isNotEmpty() == true) {
                    _remoteVideoTrack.value = null
                    _telemetry.value = _telemetry.value.copy(remoteVideoActive = false)
                }
            }

            override fun onDataChannel(dc: DataChannel?) = Unit
            override fun onRenegotiationNeeded() = Unit

            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                val track = receiver?.track()
                if (track is AudioTrack) {
                    track.setEnabled(true)
                } else if (track is VideoTrack) {
                    track.setEnabled(true)
                    _remoteVideoTrack.value = track
                    _telemetry.value = _telemetry.value.copy(remoteVideoActive = true)
                }
            }

            override fun onTrack(transceiver: RtpTransceiver?) {
                val track = transceiver?.receiver?.track()
                if (track is AudioTrack) {
                    track.setEnabled(true)
                } else if (track is VideoTrack) {
                    track.setEnabled(true)
                    _remoteVideoTrack.value = track
                    _telemetry.value = _telemetry.value.copy(remoteVideoActive = true)
                }
            }
        }) ?: return

        peerConnection = pc
        runCatching {
            pc.setAudioPlayout(true)
            pc.setAudioRecording(true)
        }

        attachLocalAudioTrackInternal(pcFactory, pc)

        if (enableVideo) {
            attachVideoTrackInternal(pcFactory, pc)
        }
    }

    private fun attachLocalAudioTrackInternal(pcFactory: PeerConnectionFactory, pc: PeerConnection): Boolean {
        if (localAudioTrack != null) {
            localAudioTrack?.setEnabled(!desiredMicMuted)
            return false
        }
        val hasAudioPerm = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasAudioPerm) {
            Log.w(TAG, "RECORD_AUDIO not granted yet; remote audio playback remains active")
            return false
        }
        val audioConstraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation2", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googDAEchoCancellation", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression2", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googTypingNoiseDetection", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAudioMirroring", "false"))
        }
        val aSrc = pcFactory.createAudioSource(audioConstraints)
        val aTrack = pcFactory.createAudioTrack("ARDAMSa0", aSrc).apply {
            setEnabled(!desiredMicMuted)
        }
        audioSource = aSrc
        localAudioTrack = aTrack
        pc.addTrack(aTrack, listOf("ARDAMS"))
        return true
    }

    private fun attachVideoTrackInternal(pcFactory: PeerConnectionFactory, pc: PeerConnection): Boolean {
        val hasCamPerm = ContextCompat.checkSelfPermission(
            appContext, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCamPerm) return false

        if (localVideoTrackInternal != null && videoCapturer != null) {
            localVideoTrackInternal?.setEnabled(true)
            val mode = _telemetry.value.qualityMode
            runCatching { videoCapturer?.startCapture(mode.width, mode.height, mode.fps) }
            _localVideoTrack.value = localVideoTrackInternal
            _telemetry.value = _telemetry.value.copy(localVideoActive = true)
            return true
        }

        val enumerator = Camera2Enumerator(appContext)
        val deviceNames = enumerator.deviceNames
        val targetDevice = deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
            ?: deviceNames.firstOrNull()
            ?: return false
        isFrontCam = enumerator.isFrontFacing(targetDevice)

        val capturer = enumerator.createCapturer(targetDevice, null) ?: return false
        val texHelper = SurfaceTextureHelper.create("WebRtcCaptureThread", eglContext)
        val vSrc = pcFactory.createVideoSource(capturer.isScreencast)
        capturer.initialize(texHelper, appContext, vSrc.capturerObserver)

        val mode = _telemetry.value.qualityMode
        runCatching { capturer.startCapture(mode.width, mode.height, mode.fps) }

        val vTrack = pcFactory.createVideoTrack("ARDAMSv0", vSrc).apply {
            setEnabled(true)
        }
        videoCapturer = capturer
        surfaceTextureHelper = texHelper
        videoSource = vSrc
        localVideoTrackInternal = vTrack
        videoSender = pc.addTrack(vTrack, listOf("ARDAMS"))

        _localVideoTrack.value = vTrack
        _telemetry.value = _telemetry.value.copy(
            isFrontCamera = isFrontCam,
            localVideoActive = true,
        )
        applyVideoBitrateAndFormat(mode, currentAdaptiveTargetBps)
        return true
    }

    private fun applyMicMuteInternal(muted: Boolean) {
        localAudioTrack?.setEnabled(!muted)
    }

    private suspend fun applyCameraEnabledInternal(enabled: Boolean) {
        val pc = peerConnection ?: return
        val pcFactory = factory ?: return
        if (enabled) {
            val hadVideoBefore = localVideoTrackInternal != null
            val ok = attachVideoTrackInternal(pcFactory, pc)
            if (ok && !hadVideoBefore) {
                createAndSendOffer()
            }
        } else {
            localVideoTrackInternal?.setEnabled(false)
            runCatching { videoCapturer?.stopCapture() }
            _telemetry.value = _telemetry.value.copy(localVideoActive = false)
        }
    }

    private fun applyVideoBitrateAndFormat(mode: CallQualityMode, targetMaxBps: Int) {
        val sender = videoSender ?: return
        runCatching {
            val params = sender.parameters
            params.degradationPreference = when (mode) {
                CallQualityMode.HD_QUALITY -> RtpParameters.DegradationPreference.MAINTAIN_RESOLUTION
                CallQualityMode.DATA_SAVER -> RtpParameters.DegradationPreference.MAINTAIN_FRAMERATE
                CallQualityMode.AUTO_ADAPTIVE -> RtpParameters.DegradationPreference.BALANCED
            }
            for (enc in params.encodings) {
                enc.maxBitrateBps = targetMaxBps.coerceIn(mode.minBitrateBps, mode.maxBitrateBps)
                enc.minBitrateBps = mode.minBitrateBps
                enc.maxFramerate = mode.fps
            }
            sender.parameters = params
        }
        runCatching {
            videoCapturer?.changeCaptureFormat(mode.width, mode.height, mode.fps)
        }
    }

    private suspend fun createAndSendOffer(iceRestart: Boolean = false) {
        val pc = peerConnection ?: return
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
            if (iceRestart) {
                mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
            }
        }
        val offer = createOfferAwait(pc, constraints) ?: return
        val tunedSdp = SessionDescription(offer.type, tuneOpusSdp(offer.description))
        if (setLocalDescriptionAwait(pc, tunedSdp)) {
            val payload = JSONObject().apply {
                put("session", activeSessionEpoch)
                put("sdp", tunedSdp.description)
            }.toString()
            onEmitSignal?.invoke(SignalType.OFFER, payload)
        }
    }

    private suspend fun createAndSendAnswer() {
        val pc = peerConnection ?: return
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
        }
        val answer = createAnswerAwait(pc, constraints) ?: return
        val tunedSdp = SessionDescription(answer.type, tuneOpusSdp(answer.description))
        if (setLocalDescriptionAwait(pc, tunedSdp)) {
            val payload = JSONObject().apply {
                put("session", activeSessionEpoch)
                put("sdp", tunedSdp.description)
            }.toString()
            onEmitSignal?.invoke(SignalType.ANSWER, payload)
        }
    }

    private fun tuneOpusSdp(sdp: String): String {
        val lines = sdp.split("\r\n").toMutableList()
        var opusPayload: String? = null
        for (line in lines) {
            if (line.startsWith("a=rtpmap:") && line.contains("opus/48000", ignoreCase = true)) {
                opusPayload = line.removePrefix("a=rtpmap:").substringBefore(" ").trim()
                break
            }
        }
        if (opusPayload == null) return sdp
        val fmtpPrefix = "a=fmtp:$opusPayload "
        val idx = lines.indexOfFirst { it.startsWith(fmtpPrefix) }
        val tunedParams = "minptime=10;useinbandfec=1;usedtx=1;maxaveragebitrate=36000"
        if (idx >= 0) {
            val existing = lines[idx]
            if (!existing.contains("useinbandfec=1")) {
                lines[idx] = "$existing;$tunedParams"
            }
        } else {
            val rtpmapIdx = lines.indexOfFirst { it.startsWith("a=rtpmap:$opusPayload ") }
            if (rtpmapIdx >= 0) {
                lines.add(rtpmapIdx + 1, "a=fmtp:$opusPayload $tunedParams")
            }
        }
        return lines.joinToString("\r\n")
    }

    private fun flushPendingIceCandidates(pc: PeerConnection) {
        pendingRemoteCandidates.forEach { pc.addIceCandidate(it) }
        pendingRemoteCandidates.clear()
    }

    private fun startStatsLoop() {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (isActive) {
                delay(2500L)
                val pc = peerConnection ?: break
                pc.getStats { report ->
                    var rttMs: Int? = null
                    var usingRelay = false
                    var totalSentBytes = 0L
                    var packetsLost = 0L
                    var packetsReceived = 0L

                    val statsMap = report.statsMap
                    var activeLocalCandId: String? = null
                    var activeRemoteCandId: String? = null

                    for (stat in statsMap.values) {
                        when (stat.type) {
                            "candidate-pair" -> {
                                val nominated = stat.members["nominated"] as? Boolean ?: false
                                val state = stat.members["state"] as? String
                                if (nominated || state == "succeeded") {
                                    val rttSec = (stat.members["currentRoundTripTime"] as? Number)?.toDouble()
                                    if (rttSec != null) {
                                        rttMs = (rttSec * 1000.0).toInt().coerceAtLeast(1)
                                    }
                                    activeLocalCandId = stat.members["localCandidateId"] as? String
                                    activeRemoteCandId = stat.members["remoteCandidateId"] as? String
                                }
                            }
                            "outbound-rtp" -> {
                                val bytes = (stat.members["bytesSent"] as? Number)?.toLong() ?: 0L
                                totalSentBytes += bytes
                            }
                            "inbound-rtp", "remote-inbound-rtp" -> {
                                val lost = (stat.members["packetsLost"] as? Number)?.toLong() ?: 0L
                                val recv = (stat.members["packetsReceived"] as? Number)?.toLong() ?: 0L
                                if (lost > 0) packetsLost += lost
                                if (recv > 0) packetsReceived += recv
                            }
                        }
                    }

                    val localCandType = activeLocalCandId?.let { statsMap[it]?.members?.get("candidateType") as? String }
                    val remoteCandType = activeRemoteCandId?.let { statsMap[it]?.members?.get("candidateType") as? String }
                    if (localCandType == "relay" || remoteCandType == "relay") {
                        usingRelay = true
                    }

                    val nowMs = System.currentTimeMillis()
                    val bitrateKbps = if (prevStatsTimestampMs > 0L && totalSentBytes >= prevBytesSent) {
                        val dtSec = ((nowMs - prevStatsTimestampMs) / 1000.0).coerceAtLeast(0.5)
                        (((totalSentBytes - prevBytesSent) * 8.0 / 1000.0) / dtSec).toInt()
                    } else null
                    prevBytesSent = totalSentBytes
                    prevStatsTimestampMs = nowMs

                    val totalPackets = packetsLost + packetsReceived
                    val lossPct = if (totalPackets > 20) {
                        ((packetsLost * 100.0) / totalPackets).toInt().coerceIn(0, 100)
                    } else 0

                    val mode = _telemetry.value.qualityMode
                    if (mode == CallQualityMode.AUTO_ADAPTIVE && videoSender != null) {
                        val nextTarget = when {
                            lossPct >= 8 || (rttMs ?: 0) >= 420 ->
                                (currentAdaptiveTargetBps * 0.72).toInt()
                            lossPct <= 2 && (rttMs ?: 0) in 1..160 ->
                                (currentAdaptiveTargetBps * 1.18).toInt()
                            else -> currentAdaptiveTargetBps
                        }.coerceIn(mode.minBitrateBps, mode.maxBitrateBps)
                        if (kotlin.math.abs(nextTarget - currentAdaptiveTargetBps) > 40_000) {
                            currentAdaptiveTargetBps = nextTarget
                            scope.launch {
                                val params = videoSender?.parameters
                                if (params != null) {
                                    for (enc in params.encodings) {
                                        enc.maxBitrateBps = currentAdaptiveTargetBps
                                    }
                                    runCatching { videoSender?.parameters = params }
                                }
                            }
                        }
                    }

                    _telemetry.value = _telemetry.value.copy(
                        rttMs = rttMs,
                        packetLossPct = lossPct,
                        bitrateKbps = bitrateKbps,
                        usingRelay = usingRelay,
                    )
                }
            }
        }
    }

    private fun teardownPeerOnly() {
        statsJob?.cancel()
        statsJob = null
        _localVideoTrack.value = null
        _remoteVideoTrack.value = null
        videoSender = null

        runCatching { videoCapturer?.stopCapture() }
        runCatching { videoCapturer?.dispose() }
        videoCapturer = null

        runCatching { surfaceTextureHelper?.dispose() }
        surfaceTextureHelper = null

        runCatching { localVideoTrackInternal?.dispose() }
        localVideoTrackInternal = null

        runCatching { videoSource?.dispose() }
        videoSource = null

        runCatching { localAudioTrack?.dispose() }
        localAudioTrack = null

        runCatching { audioSource?.dispose() }
        audioSource = null

        runCatching { peerConnection?.close() }
        runCatching { peerConnection?.dispose() }
        peerConnection = null
    }

    private suspend fun createOfferAwait(
        pc: PeerConnection,
        constraints: MediaConstraints,
    ): SessionDescription? = kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        pc.createOffer(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription?) {
                if (cont.isActive) cont.resumeWith(Result.success(desc))
            }
            override fun onCreateFailure(err: String?) {
                Log.w(TAG, "createOffer failed: $err")
                if (cont.isActive) cont.resumeWith(Result.success(null))
            }
            override fun onSetSuccess() = Unit
            override fun onSetFailure(err: String?) = Unit
        }, constraints)
    }

    private suspend fun createAnswerAwait(
        pc: PeerConnection,
        constraints: MediaConstraints,
    ): SessionDescription? = kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        pc.createAnswer(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription?) {
                if (cont.isActive) cont.resumeWith(Result.success(desc))
            }
            override fun onCreateFailure(err: String?) {
                Log.w(TAG, "createAnswer failed: $err")
                if (cont.isActive) cont.resumeWith(Result.success(null))
            }
            override fun onSetSuccess() = Unit
            override fun onSetFailure(err: String?) = Unit
        }, constraints)
    }

    private suspend fun setLocalDescriptionAwait(
        pc: PeerConnection,
        desc: SessionDescription,
    ): Boolean = kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        pc.setLocalDescription(object : SdpObserver {
            override fun onSetSuccess() {
                if (cont.isActive) cont.resumeWith(Result.success(true))
            }
            override fun onSetFailure(err: String?) {
                Log.w(TAG, "setLocalDescription failed: $err")
                if (cont.isActive) cont.resumeWith(Result.success(false))
            }
            override fun onCreateSuccess(p0: SessionDescription?) = Unit
            override fun onCreateFailure(p0: String?) = Unit
        }, desc)
    }

    private suspend fun setRemoteDescriptionAwait(
        pc: PeerConnection,
        desc: SessionDescription,
    ): Boolean = kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        pc.setRemoteDescription(object : SdpObserver {
            override fun onSetSuccess() {
                if (cont.isActive) cont.resumeWith(Result.success(true))
            }
            override fun onSetFailure(err: String?) {
                Log.w(TAG, "setRemoteDescription failed: $err")
                if (cont.isActive) cont.resumeWith(Result.success(false))
            }
            override fun onCreateSuccess(p0: SessionDescription?) = Unit
            override fun onCreateFailure(p0: String?) = Unit
        }, desc)
    }

    private companion object {
        const val TAG = "WebRtcCallEngine"
        const val DEFAULT_TURN_ENDPOINT = "https://gchat-turn.kgranshi.workers.dev/turn-credentials"
        const val ICE_CACHE_TTL_MS = 4 * 60_000L
    }
}
