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
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

            // Local camera PiP + Flip camera button bottom-end / top-end
            if (showLocalVideo) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .width(96.dp)
                        .height(132.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.5.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(14.dp)),
                ) {
                    WebRtcVideoSurface(
                        track = localTrack,
                        eglContext = eglContext,
                        mirror = telemetry.isFrontCamera,
                        isOverlay = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                IconButton(
                    onClick = onFlipCamera,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(40.dp)
                        .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                        .testTag("call_flip_camera_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Cameraswitch,
                        contentDescription = "Flip camera",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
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
