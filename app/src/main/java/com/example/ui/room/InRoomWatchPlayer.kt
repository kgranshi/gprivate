package com.example.ui.room

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.WatchState

object WatchUrlParser {
    private val YT_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")

    fun extractYouTubeId(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (YT_ID_REGEX.matches(trimmed)) return trimmed
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
        val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: return null
        val candidate = when {
            host == "youtu.be" -> uri.pathSegments.firstOrNull()
            host == "youtube.com" || host == "youtube-nocookie.com" -> {
                val segments = uri.pathSegments
                when {
                    segments.isEmpty() -> uri.getQueryParameter("v")
                    segments[0] == "watch" -> uri.getQueryParameter("v")
                    segments[0] in listOf("shorts", "embed", "live", "v") -> segments.getOrNull(1)
                    else -> uri.getQueryParameter("v")
                }
            }
            else -> null
        }
        return candidate?.takeIf { YT_ID_REGEX.matches(it) }
    }
}

private class WatchWebBridge(
    private val onPlayerState: (Boolean, Long) -> Unit,
) {
    @JavascriptInterface
    fun onStateChanged(playing: Boolean, positionSec: Double) {
        onPlayerState(playing, positionSec.toLong().coerceAtLeast(0L))
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InRoomWatchPlayerCard(
    watch: WatchState,
    currentUserId: String,
    onTogglePlayPause: (Boolean, Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onStopWatch: () -> Unit,
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var lastLocalReportMs by remember { mutableStateOf(0L) }

    val youtubeHtml = remember(watch.videoId) {
        val safeId = watch.videoId.replace(Regex("[^A-Za-z0-9_-]"), "")
        """
        <!DOCTYPE html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
          <style>
            html,body { margin:0; padding:0; width:100%; height:100%; background:#000; overflow:hidden; }
            #player { width:100%; height:100%; border:0; }
          </style>
        </head>
        <body>
          <div id="player"></div>
          <script src="https://www.youtube.com/iframe_api"></script>
          <script>
            var ytPlayer = null;
            var ready = false;
            var pendingPlay = ${watch.playing};
            var pendingSeek = ${watch.positionSec};
            function onYouTubeIframeAPIReady() {
              ytPlayer = new YT.Player('player', {
                videoId: '$safeId',
                playerVars: {
                  playsinline: 1,
                  rel: 0,
                  modestbranding: 1,
                  fs: 0,
                  origin: 'https://www.youtube-nocookie.com'
                },
                events: {
                  onReady: function() {
                    ready = true;
                    if (pendingSeek > 0) ytPlayer.seekTo(pendingSeek, true);
                    if (pendingPlay) ytPlayer.playVideo();
                  },
                  onStateChange: function(e) {
                    if (!ytPlayer) return;
                    var sec = 0;
                    try { sec = ytPlayer.getCurrentTime() || 0; } catch (_) {}
                    if (e.data === 1 && window.GWatchBridge) {
                      window.GWatchBridge.onStateChanged(true, sec);
                    } else if (e.data === 2 && window.GWatchBridge) {
                      window.GWatchBridge.onStateChanged(false, sec);
                    }
                  }
                }
              });
            }
            window.syncRoomWatch = function(shouldPlay, posSec, forceSeek) {
              pendingPlay = !!shouldPlay;
              pendingSeek = posSec || 0;
              if (!ready || !ytPlayer) return;
              try {
                var cur = ytPlayer.getCurrentTime ? (ytPlayer.getCurrentTime() || 0) : 0;
                if (forceSeek || Math.abs(cur - pendingSeek) > 3) {
                  ytPlayer.seekTo(pendingSeek, true);
                }
                var st = ytPlayer.getPlayerState ? ytPlayer.getPlayerState() : -1;
                if (pendingPlay && st !== 1) ytPlayer.playVideo();
                if (!pendingPlay && st === 1) ytPlayer.pauseVideo();
              } catch (_) {}
            };
          </script>
        </body>
        </html>
        """.trimIndent()
    }

    LaunchedEffect(watch.videoId, watch.playing, watch.positionSec, watch.updatedByUid) {
        val wv = webViewRef ?: return@LaunchedEffect
        val forceSeek = watch.updatedByUid != currentUserId || (System.currentTimeMillis() - lastLocalReportMs > 1200L)
        wv.post {
            wv.evaluateJavascript("window.syncRoomWatch && window.syncRoomWatch(${watch.playing}, ${watch.positionSec}, $forceSeek);", null)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().testTag("watch_together_player_card"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = watch.title.ifBlank { "Shared YouTube Theater" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = (if (watch.playing) "Playing" else "Paused") +
                            (if (watch.updatedByName.isNotBlank()) " • Synced by ${watch.updatedByName}" else ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onStopWatch,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("watch_stop_button"),
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = "Close video", tint = MaterialTheme.colorScheme.error)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            webViewRef = this
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    // Keep all playback trapped inside the Private Room WebView
                                    val host = request?.url?.host?.lowercase().orEmpty()
                                    val allowed = host.endsWith("youtube.com") ||
                                        host.endsWith("youtube-nocookie.com") ||
                                        host.endsWith("googlevideo.com") ||
                                        host.endsWith("ytimg.com")
                                    return !allowed
                                }
                            }
                            addJavascriptInterface(
                                WatchWebBridge { playing, posSec ->
                                    if (System.currentTimeMillis() - lastLocalReportMs > 900L && playing != watch.playing) {
                                        lastLocalReportMs = System.currentTimeMillis()
                                        post { onTogglePlayPause(playing, posSec) }
                                    }
                                },
                                "GWatchBridge",
                            )
                            loadDataWithBaseURL(
                                "https://www.youtube-nocookie.com",
                                youtubeHtml,
                                "text/html",
                                "UTF-8",
                                null,
                            )
                        }
                    },
                    update = { wv ->
                        val curTag = wv.tag as? String
                        if (curTag != watch.videoId) {
                            wv.tag = watch.videoId
                            wv.loadDataWithBaseURL(
                                "https://www.youtube-nocookie.com",
                                youtubeHtml,
                                "text/html",
                                "UTF-8",
                                null,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { onSeekTo((watch.positionSec - 10L).coerceAtLeast(0L)) },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.Replay10, contentDescription = "Back 10 seconds", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("-10s")
                }
                Button(
                    onClick = {
                        lastLocalReportMs = System.currentTimeMillis()
                        onTogglePlayPause(!watch.playing, watch.positionSec)
                    },
                    modifier = Modifier.weight(1.4f).testTag("watch_play_pause_button"),
                ) {
                    Icon(
                        imageVector = if (watch.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = null,
                    )
                    Spacer(Modifier.size(4.dp))
                    Text(if (watch.playing) "Pause Together" else "Play Together")
                }
                OutlinedButton(
                    onClick = { onSeekTo(watch.positionSec + 10L) },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.Forward10, contentDescription = "Forward 10 seconds", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("+10s")
                }
            }
        }
    }
}
