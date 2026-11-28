package com.example.ui.call

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.media.CallQualityMode
import com.example.media.WebRtcTelemetryState
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

@Composable
fun WebRtcVideoSurface(
    track: VideoTrack?,
    eglContext: EglBase.Context,
    mirror: Boolean,
    isOverlay: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var initialized by remember { mutableStateOf(false) }
    val renderer = remember(context) { SurfaceViewRenderer(context) }

    DisposableEffect(renderer, eglContext) {
        if (!initialized) {
            runCatching {
                renderer.init(eglContext, null)
                renderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                renderer.setEnableHardwareScaler(true)
                renderer.setZOrderMediaOverlay(isOverlay)
                initialized = true
            }
        }
        onDispose {
            runCatching { track?.removeSink(renderer) }
            runCatching { renderer.release() }
        }
    }

    LaunchedEffect(mirror) {
        if (initialized) {
            renderer.setMirror(mirror)
        }
    }

    DisposableEffect(track, renderer, initialized) {
        if (initialized && track != null) {
            runCatching { track.addSink(renderer) }
        }
        onDispose {
            if (initialized && track != null) {
                runCatching { track.removeSink(renderer) }
            }
        }
    }

    AndroidView(
        factory = { renderer },
        modifier = modifier,
    )
}

@Composable
fun LiveCallStage(
    partnerName: String,
    callStatus: String,
    callType: String,
    isCaller: Boolean,
    callerName: String,
    cameraOn: Boolean,
    videoPausedForGame: Boolean,
    hasCameraPermission: Boolean,
    localTrack: VideoTrack?,
    remoteTrack: VideoTrack?,
    eglContext: EglBase.Context,
    telemetry: WebRtcTelemetryState,
    onFlipCamera: () -> Unit,
    onSelectQualityMode: (CallQualityMode) -> Unit,
    onExpandFullScreen: (() -> Unit)? = null,
    stageHeightDp: Int = 300,
    modifier: Modifier = Modifier,
) {
    val showRemoteVideo = remoteTrack != null && callStatus == "ACTIVE" && !videoPausedForGame
    val showLocalVideo = localTrack != null && cameraOn && hasCameraPermission && !videoPausedForGame

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(stageHeightDp.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                    RoundedCornerShape(22.dp),
                ),
        ) {
            if (showRemoteVideo) {
                WebRtcVideoSurface(
                    track = remoteTrack,
                    eglContext = eglContext,
                    mirror = false,
                    isOverlay = false,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(74.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = when {
                                videoPausedForGame -> Icons.Filled.VideocamOff
                                callStatus == "ACTIVE" -> Icons.Filled.GraphicEq
                                else -> Icons.Filled.PhoneInTalk
                            },
                            contentDescription = "Call status",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = when {
                            callStatus == "RINGING" && !isCaller ->
                                "Incoming ${callType.lowercase()} call from $callerName"
                            callStatus == "RINGING" ->
                                "Calling $partnerName..."
                            videoPausedForGame ->
                                "Video paused for game • Voice Active"
                            else ->
                                "Connected with $partnerName"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = when {
                            videoPausedForGame ->
                                "Camera off while playing. Video resumes automatically when game ends."
                            callStatus == "ACTIVE" && callType == "VIDEO" ->
                                "Waiting for partner camera or low-bandwidth audio mode"
                            else ->
                                "End-to-end DTLS-SRTP media encryption • Opus HD voice"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            // Telemetry badge top-start
            NetworkTelemetryPill(
                telemetry = telemetry,
                callStatus = callStatus,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
            )

            // Expand to full screen button (top-end when video active)
            if (onExpandFullScreen != null && callStatus == "ACTIVE" && !videoPausedForGame) {
                IconButton(
                    onClick = onExpandFullScreen,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(34.dp)
                        .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                        .testTag("call_expand_fullscreen_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Fullscreen,
                        contentDescription = "Full screen video",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // Compact local camera PiP + small Flip camera button inside corner
            if (showLocalVideo) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .width(74.dp)
                        .height(102.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.5.dp, Color.White.copy(alpha = 0.78f), RoundedCornerShape(12.dp)),
                ) {
                    WebRtcVideoSurface(
                        track = localTrack,
                        eglContext = eglContext,
                        mirror = telemetry.isFrontCamera,
                        isOverlay = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                    IconButton(
                        onClick = onFlipCamera,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(26.dp)
                            .background(Color.Black.copy(alpha = 0.62f), CircleShape)
                            .testTag("call_flip_camera_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Cameraswitch,
                            contentDescription = "Flip camera",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }

        // Bandwidth / Quality Mode Selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CallQualityMode.entries.forEach { mode ->
                FilterChip(
                    selected = telemetry.qualityMode == mode,
                    onClick = { onSelectQualityMode(mode) },
                    label = { Text(mode.label, style = MaterialTheme.typography.labelMedium) },
                    modifier = Modifier.testTag("quality_chip_${mode.name.lowercase()}"),
                )
            }
        }
    }
}

@Composable
private fun NetworkTelemetryPill(
    telemetry: WebRtcTelemetryState,
    callStatus: String,
    modifier: Modifier = Modifier,
) {
    val isConnected = telemetry.iceState == "CONNECTED"
    val dotColor = when {
        isConnected && (telemetry.packetLossPct ?: 0) < 5 -> Color(0xFF34D399)
        isConnected -> Color(0xFFFBBF24)
        telemetry.iceState.contains("POOR") -> Color(0xFFEF4444)
        else -> MaterialTheme.colorScheme.primary
    }

    val routeText = if (telemetry.usingRelay) "TURN" else "P2P"
    val statusText = if (callStatus == "RINGING" && !isConnected) "RINGING" else telemetry.iceState
    val statsDetails = buildList {
        add(statusText)
        if (isConnected) add(routeText)
        telemetry.rttMs?.let { add("${it}ms") }
        telemetry.bitrateKbps?.let { add("${it}kbps") }
        telemetry.packetLossPct?.takeIf { it > 0 }?.let { add("${it}% loss") }
    }.joinToString(" • ")

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.Black.copy(alpha = 0.62f),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(dotColor, CircleShape)
            )
            Icon(
                imageVector = Icons.Filled.NetworkCheck,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = statsDetails,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = Color.White,
            )
        }
    }
}

@Composable
fun FullScreenVideoCallOverlay(
    partnerName: String,
    callStatus: String,
    cameraOn: Boolean,
    videoPausedForGame: Boolean,
    hasCameraPermission: Boolean,
    myMuted: Boolean,
    localSpeakerOn: Boolean,
    localTrack: VideoTrack?,
    remoteTrack: VideoTrack?,
    eglContext: EglBase.Context,
    telemetry: WebRtcTelemetryState,
    onMinimize: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleCamera: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onFlipCamera: () -> Unit,
    onEndCall: () -> Unit,
) {
    val showRemoteVideo = remoteTrack != null && callStatus == "ACTIVE" && !videoPausedForGame
    val showLocalVideo = localTrack != null && cameraOn && hasCameraPermission && !videoPausedForGame

    Dialog(
        onDismissRequest = onMinimize,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            if (showRemoteVideo) {
                WebRtcVideoSurface(
                    track = remoteTrack,
                    eglContext = eglContext,
                    mirror = false,
                    isOverlay = false,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f), CircleShape)
                            .border(1.5.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PhoneInTalk,
                            contentDescription = partnerName,
                            tint = Color.White,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                    Text(
                        text = partnerName,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = "Connected • Waiting for partner video",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.78f),
                    )
                }
            }

            // Top Overlay: Telemetry + Partner Name + Minimize button
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Black.copy(alpha = 0.56f),
                    ) {
                        Text(
                            text = partnerName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                    NetworkTelemetryPill(
                        telemetry = telemetry,
                        callStatus = callStatus,
                    )
                }

                IconButton(
                    onClick = onMinimize,
                    modifier = Modifier
                        .size(40.dp)
                        .background(Color.Black.copy(alpha = 0.58f), CircleShape)
                        .testTag("fullscreen_call_minimize_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.FullscreenExit,
                        contentDescription = "Minimize full screen video",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Small corner self-preview (top-right / above controls on bottom-end) with tiny flip button
            if (showLocalVideo) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 14.dp, bottom = 96.dp)
                        .width(82.dp)
                        .height(114.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.5.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(14.dp)),
                ) {
                    WebRtcVideoSurface(
                        track = localTrack,
                        eglContext = eglContext,
                        mirror = telemetry.isFrontCamera,
                        isOverlay = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                    IconButton(
                        onClick = onFlipCamera,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(26.dp)
                            .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                            .testTag("fullscreen_flip_camera_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Cameraswitch,
                            contentDescription = "Flip camera",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }

            // Bottom floating control bar
            Surface(
                shape = RoundedCornerShape(30.dp),
                color = Color.Black.copy(alpha = 0.68f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onToggleMute,
                        modifier = Modifier
                            .size(48.dp)
                            .background(
                                if (myMuted) MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
                                else Color.White.copy(alpha = 0.16f),
                                CircleShape,
                            )
                            .testTag("fullscreen_call_mute_button"),
                    ) {
                        Icon(
                            imageVector = if (myMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                            contentDescription = if (myMuted) "Unmute" else "Mute",
                            tint = Color.White,
                        )
                    }

                    IconButton(
                        onClick = onToggleCamera,
                        modifier = Modifier
                            .size(48.dp)
                            .background(
                                if (cameraOn) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                                else Color.White.copy(alpha = 0.16f),
                                CircleShape,
                            )
                            .testTag("fullscreen_call_camera_button"),
                    ) {
                        Icon(
                            imageVector = if (cameraOn) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                            contentDescription = "Toggle camera",
                            tint = Color.White,
                        )
                    }

                    IconButton(
                        onClick = onToggleSpeaker,
                        modifier = Modifier
                            .size(48.dp)
                            .background(
                                if (localSpeakerOn) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                                else Color.White.copy(alpha = 0.16f),
                                CircleShape,
                            )
                            .testTag("fullscreen_call_speaker_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VolumeUp,
                            contentDescription = "Toggle speaker",
                            tint = Color.White,
                        )
                    }

                    IconButton(
                        onClick = onEndCall,
                        modifier = Modifier
                            .size(52.dp)
                            .background(MaterialTheme.colorScheme.error, CircleShape)
                            .testTag("fullscreen_call_end_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CallEnd,
                            contentDescription = "End call",
                            tint = Color.White,
                        )
                    }
                }
            }
        }
    }
}
