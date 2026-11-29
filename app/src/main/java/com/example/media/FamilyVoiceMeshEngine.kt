package com.example.media

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.FamilyVoicePeer
import com.example.data.FamilyVoiceSignal
import com.example.data.WebRtcIceConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.audio.JavaAudioDeviceModule
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class FamilyVoiceMeshEngine(
    context: Context,
    private val currentUserId: String,
) {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "FamilyVoiceMeshThread").apply { isDaemon = true }
    }
    private val dispatcher = executor.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()

    private var eglBase: EglBase? = null
    private var factory: PeerConnectionFactory? = null
    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null

    private data class PeerSlot(
        val peerUid: String,
        val peerEpoch: Long,
        val pc: PeerConnection,
        var hasSetRemoteDescription: Boolean = false,
        var offerCreated: Boolean = false,
        val pendingRemoteIce: MutableList<IceCandidate> = mutableListOf(),
    )

    private var activeFamilyId: String? = null
    private var activeMyEpoch: Long = 0L
    private var desiredMicMuted: Boolean = false
    private var cachedIceServers: List<PeerConnection.IceServer> = emptyList()
    private var cachedIceConfigKey: String? = null
    private var emitSignalFn: (suspend (targetUid: String, signalType: String, payload: String) -> Unit)? = null

    private val peerSlots = LinkedHashMap<String, PeerSlot>()
    private val processedSignalIds = LinkedHashSet<String>()
    private val queuedSignalIds = LinkedHashSet<String>()
    private val pendingRawSignals = mutableListOf<FamilyVoiceSignal>()

    fun syncSession(
        familyId: String?,
        joined: Boolean,
        mySessionEpoch: Long,
        micMuted: Boolean,
        peers: List<FamilyVoicePeer>,
        iceConfig: WebRtcIceConfig?,
        emitSignal: suspend (targetUid: String, signalType: String, payload: String) -> Unit,
    ) {
        scope.launch {
            if (!joined || familyId.isNullOrBlank()) {
                teardownAllInternal()
                activeFamilyId = null
                activeMyEpoch = 0L
                emitSignalFn = null
                return@launch
            }

            val hasAudioPerm = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasAudioPerm) {
                teardownAllInternal()
                activeFamilyId = null
                activeMyEpoch = 0L
                emitSignalFn = null
                return@launch
            }

            if (activeFamilyId != familyId || activeMyEpoch != mySessionEpoch) {
                teardownAllInternal()
                activeFamilyId = familyId
                activeMyEpoch = mySessionEpoch
                processedSignalIds.clear()
                queuedSignalIds.clear()
                pendingRawSignals.clear()
            }

            emitSignalFn = emitSignal
            desiredMicMuted = micMuted
            ensureLocalAudioTrack()
            localAudioTrack?.setEnabled(!micMuted)

            val configKey = "${iceConfig?.meteredApiUrl}|${iceConfig?.turnUrls?.joinToString(",")}|${iceConfig?.usePublicOpenRelay}"
            if (cachedIceServers.isEmpty() || cachedIceConfigKey != configKey) {
                cachedIceServers = resolveIceServers(iceConfig)
                cachedIceConfigKey = configKey
            }
            if (activeFamilyId != familyId || activeMyEpoch != mySessionEpoch) return@launch

            val remotePeers = peers
                .filter { it.uid.isNotBlank() && it.uid != currentUserId }
                .take(3)
            val remoteByUid = remotePeers.associateBy { it.uid }

            // Remove peers who left or rotated sessionEpoch
            val toRemove = peerSlots.entries
                .filter { (uid, slot) ->
                    val latest = remoteByUid[uid]
                    latest == null || latest.sessionEpoch != slot.peerEpoch
                }
                .map { it.key }
            toRemove.forEach { uid ->
                removePeerSlotInternal(uid)
            }

            // Add new active peers
            for (peer in remotePeers) {
                if (peerSlots.containsKey(peer.uid)) continue
                val slot = createPeerSlotInternal(peer, cachedIceServers) ?: continue
                peerSlots[peer.uid] = slot
                // Deterministic offerer rule prevents SDP glare
                val iAmOfferer = currentUserId < peer.uid
                if (iAmOfferer && !slot.offerCreated) {
                    slot.offerCreated = true
                    createAndSendOffer(slot, familyId)
                }
            }
            drainPendingSignalsInternal()
        }
    }

    fun processSignals(signals: List<FamilyVoiceSignal>) {
        if (signals.isEmpty()) return
        scope.launch {
            for (sig in signals) {
                if (sig.id in processedSignalIds || sig.id in queuedSignalIds) continue
                queuedSignalIds.add(sig.id)
                pendingRawSignals.add(sig)
            }
            drainPendingSignalsInternal()
        }
    }

    private suspend fun drainPendingSignalsInternal() {
        val famId = activeFamilyId ?: return
        if (pendingRawSignals.isEmpty()) return
        val ordered = pendingRawSignals.sortedBy { it.createdAt?.toDate()?.time ?: 0L }
        val deferred = mutableListOf<FamilyVoiceSignal>()
        for (sig in ordered) {
            if (sig.id in processedSignalIds) continue
            if (sig.familyId != famId || sig.senderUid == currentUserId || sig.targetUid != currentUserId) {
                processedSignalIds.add(sig.id)
                continue
            }
            val slot = peerSlots[sig.senderUid]
            if (slot == null) {
                deferred.add(sig)
                continue
            }
            processedSignalIds.add(sig.id)
            val json = runCatching { JSONObject(sig.payload) }.getOrNull() ?: continue
            val sigTargetEpoch = json.optLong("peerEpoch", 0L)
            if (sigTargetEpoch > 0L && sigTargetEpoch != slot.peerEpoch && json.optLong("senderEpoch", 0L) != slot.peerEpoch) {
                val senderEpoch = json.optLong("senderEpoch", 0L)
                if (senderEpoch > 0L && senderEpoch != slot.peerEpoch) continue
            }

            when (sig.signalType) {
                "OFFER" -> {
                    val sdp = json.optString("sdp")
                    if (sdp.isNotBlank()) {
                        val ok = setRemoteDescriptionAwait(
                            slot.pc,
                            SessionDescription(SessionDescription.Type.OFFER, sdp),
                        )
                        if (ok) {
                            slot.hasSetRemoteDescription = true
                            flushPendingIce(slot)
                            createAndSendAnswer(slot, famId)
                        }
                    }
                }

                "ANSWER" -> {
                    val sdp = json.optString("sdp")
                    if (sdp.isNotBlank()) {
                        val ok = setRemoteDescriptionAwait(
                            slot.pc,
                            SessionDescription(SessionDescription.Type.ANSWER, sdp),
                        )
                        if (ok) {
                            slot.hasSetRemoteDescription = true
                            flushPendingIce(slot)
                        }
                    }
                }

                "ICE" -> {
                    val cand = json.optString("candidate")
                    if (cand.isNotBlank()) {
                        val ice = IceCandidate(
                            json.optString("sdpMid"),
                            json.optInt("sdpMLineIndex", 0),
                            cand,
                        )
                        if (slot.hasSetRemoteDescription) {
                            slot.pc.addIceCandidate(ice)
                        } else {
                            slot.pendingRemoteIce.add(ice)
                        }
                    }
                }

                "HANGUP" -> {
                    removePeerSlotInternal(sig.senderUid)
                }
            }
        }
        pendingRawSignals.clear()
        pendingRawSignals.addAll(deferred)
    }

    fun endAll() {
        scope.launch {
            teardownAllInternal()
            activeFamilyId = null
            activeMyEpoch = 0L
            emitSignalFn = null
        }
    }

    fun release() {
        scope.launch {
            teardownAllInternal()
            runCatching { factory?.dispose() }
            factory = null
            runCatching { eglBase?.release() }
            eglBase = null
        }
        scope.cancel()
        executor.shutdown()
    }

    private fun ensureFactory(): PeerConnectionFactory {
        factory?.let { return it }
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(appContext)
                .setEnableInternalTracer(false)
                .createInitializationOptions()
        )
        val egl = eglBase ?: EglBase.create().also { eglBase = it }
        val audioModule = JavaAudioDeviceModule.builder(appContext)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .createAudioDeviceModule()
        val created = PeerConnectionFactory.builder()
            .setAudioDeviceModule(audioModule)
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
            .createPeerConnectionFactory()
        audioModule.release()
        factory = created
        return created
    }

    private fun ensureLocalAudioTrack(): AudioTrack {
        localAudioTrack?.let { return it }
        val pcFactory = ensureFactory()
        val constraints = MediaConstraints().apply {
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
        val src = pcFactory.createAudioSource(constraints)
        val track = pcFactory.createAudioTrack("ARDAMSa0", src).apply {
            setEnabled(!desiredMicMuted)
        }
        audioSource = src
        localAudioTrack = track
        return track
    }

    private fun createPeerSlotInternal(
        peer: FamilyVoicePeer,
        iceServers: List<PeerConnection.IceServer>,
    ): PeerSlot? {
        val pcFactory = ensureFactory()
        val track = ensureLocalAudioTrack()
        val famId = activeFamilyId ?: return null
        val peerUid = peer.uid
        val peerEpoch = peer.sessionEpoch

        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }

        val pc = pcFactory.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState?) = Unit
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                Log.d(TAG, "Peer $peerUid ICE state: $state")
            }
            override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) = Unit
            override fun onIceCandidate(candidate: IceCandidate?) {
                if (candidate == null) return
                scope.launch {
                    if (activeFamilyId != famId) return@launch
                    val payload = JSONObject().apply {
                        put("senderEpoch", activeMyEpoch)
                        put("peerEpoch", peerEpoch)
                        put("sdpMid", candidate.sdpMid ?: "0")
                        put("sdpMLineIndex", candidate.sdpMLineIndex)
                        put("candidate", candidate.sdp)
                    }.toString()
                    emitSignalFn?.invoke(peerUid, "ICE", payload)
                }
            }
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
            override fun onAddStream(stream: MediaStream?) {
                stream?.audioTracks?.forEach { it.setEnabled(true) }
            }
            override fun onRemoveStream(stream: MediaStream?) = Unit
            override fun onDataChannel(channel: DataChannel?) = Unit
            override fun onRenegotiationNeeded() = Unit
            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                val t = receiver?.track()
                if (t is AudioTrack) t.setEnabled(true)
            }
            override fun onTrack(transceiver: RtpTransceiver?) {
                val t = transceiver?.receiver?.track()
                if (t is AudioTrack) t.setEnabled(true)
            }
        }) ?: return null

        runCatching {
            pc.setAudioPlayout(true)
            pc.setAudioRecording(true)
        }
        pc.addTrack(track, listOf("ARDAMS"))
        return PeerSlot(peerUid = peerUid, peerEpoch = peerEpoch, pc = pc)
    }

    private suspend fun createAndSendOffer(slot: PeerSlot, famId: String) {
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
        }
        val offer = createOfferAwait(slot.pc, constraints) ?: return
        val localOk = setLocalDescriptionAwait(slot.pc, offer)
        if (!localOk || activeFamilyId != famId) return
        val payload = JSONObject().apply {
            put("senderEpoch", activeMyEpoch)
            put("peerEpoch", slot.peerEpoch)
            put("sdp", offer.description)
        }.toString()
        emitSignalFn?.invoke(slot.peerUid, "OFFER", payload)
    }

    private suspend fun createAndSendAnswer(slot: PeerSlot, famId: String) {
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
        }
        val answer = createAnswerAwait(slot.pc, constraints) ?: return
        val localOk = setLocalDescriptionAwait(slot.pc, answer)
        if (!localOk || activeFamilyId != famId) return
        val payload = JSONObject().apply {
            put("senderEpoch", activeMyEpoch)
            put("peerEpoch", slot.peerEpoch)
            put("sdp", answer.description)
        }.toString()
        emitSignalFn?.invoke(slot.peerUid, "ANSWER", payload)
    }

    private fun flushPendingIce(slot: PeerSlot) {
        if (slot.pendingRemoteIce.isEmpty()) return
        val copy = slot.pendingRemoteIce.toList()
        slot.pendingRemoteIce.clear()
        copy.forEach { slot.pc.addIceCandidate(it) }
    }

    private fun removePeerSlotInternal(peerUid: String) {
        val slot = peerSlots.remove(peerUid) ?: return
        runCatching { slot.pc.close() }
        runCatching { slot.pc.dispose() }
    }

    private fun teardownAllInternal() {
        peerSlots.values.forEach { slot ->
            runCatching { slot.pc.close() }
            runCatching { slot.pc.dispose() }
        }
        peerSlots.clear()
        runCatching { localAudioTrack?.dispose() }
        localAudioTrack = null
        runCatching { audioSource?.dispose() }
        audioSource = null
    }

    private suspend fun resolveIceServers(config: WebRtcIceConfig?): List<PeerConnection.IceServer> {
        val servers = mutableListOf<PeerConnection.IceServer>()
        if (config != null && config.turnUrls.isNotEmpty()) {
            val builder = PeerConnection.IceServer.builder(config.turnUrls)
            if (config.turnUsername.isNotBlank()) builder.setUsername(config.turnUsername)
            if (config.turnCredential.isNotBlank()) builder.setPassword(config.turnCredential)
            servers.add(builder.createIceServer())
        }
        val meteredUrl = config?.meteredApiUrl?.trim()?.takeIf { it.startsWith("https://") }
            ?: DEFAULT_TURN_ENDPOINT
        if (meteredUrl.startsWith("https://")) {
            fetchDynamicIceServers(meteredUrl).forEach { servers.add(it) }
        }
        servers.add(
            PeerConnection.IceServer.builder(
                listOf(
                    "stun:stun.cloudflare.com:3478",
                    "stun:stun.l.google.com:19302",
                    "stun:stun1.l.google.com:19302",
                )
            ).createIceServer()
        )
        if (config?.usePublicOpenRelay ?: true) {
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
                    val array = if (body.startsWith("[")) JSONArray(body)
                    else JSONObject(body).optJSONArray("iceServers") ?: JSONArray()
                    for (i in 0 until array.length()) {
                        val item = array.optJSONObject(i) ?: continue
                        val urlsList = mutableListOf<String>()
                        when (val urlsAny = item.opt("urls")) {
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
            }
            out
        }

    private suspend fun createOfferAwait(pc: PeerConnection, constraints: MediaConstraints): SessionDescription? =
        suspendCancellableCoroutine { cont ->
            pc.createOffer(object : SdpObserver {
                override fun onCreateSuccess(desc: SessionDescription?) {
                    if (cont.isActive) cont.resumeWith(Result.success(desc))
                }
                override fun onCreateFailure(err: String?) {
                    if (cont.isActive) cont.resumeWith(Result.success(null))
                }
                override fun onSetSuccess() = Unit
                override fun onSetFailure(err: String?) = Unit
            }, constraints)
        }

    private suspend fun createAnswerAwait(pc: PeerConnection, constraints: MediaConstraints): SessionDescription? =
        suspendCancellableCoroutine { cont ->
            pc.createAnswer(object : SdpObserver {
                override fun onCreateSuccess(desc: SessionDescription?) {
                    if (cont.isActive) cont.resumeWith(Result.success(desc))
                }
                override fun onCreateFailure(err: String?) {
                    if (cont.isActive) cont.resumeWith(Result.success(null))
                }
                override fun onSetSuccess() = Unit
                override fun onSetFailure(err: String?) = Unit
            }, constraints)
        }

    private suspend fun setLocalDescriptionAwait(pc: PeerConnection, desc: SessionDescription): Boolean =
        suspendCancellableCoroutine { cont ->
            pc.setLocalDescription(object : SdpObserver {
                override fun onSetSuccess() {
                    if (cont.isActive) cont.resumeWith(Result.success(true))
                }
                override fun onSetFailure(err: String?) {
                    if (cont.isActive) cont.resumeWith(Result.success(false))
                }
                override fun onCreateSuccess(p0: SessionDescription?) = Unit
                override fun onCreateFailure(p0: String?) = Unit
            }, desc)
        }

    private suspend fun setRemoteDescriptionAwait(pc: PeerConnection, desc: SessionDescription): Boolean =
        suspendCancellableCoroutine { cont ->
            pc.setRemoteDescription(object : SdpObserver {
                override fun onSetSuccess() {
                    if (cont.isActive) cont.resumeWith(Result.success(true))
                }
                override fun onSetFailure(err: String?) {
                    if (cont.isActive) cont.resumeWith(Result.success(false))
                }
                override fun onCreateSuccess(p0: SessionDescription?) = Unit
                override fun onCreateFailure(p0: String?) = Unit
            }, desc)
        }

    private companion object {
        const val TAG = "FamilyVoiceMeshEngine"
        const val DEFAULT_TURN_ENDPOINT = "https://gchat-turn.kgranshi.workers.dev/turn-credentials"
    }
}
