package com.example.ui.room

import android.annotation.SuppressLint
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.CatalogGame
import com.example.data.PrivateRoom
import org.json.JSONObject

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun InRoomGameWebView(
    room: PrivateRoom,
    currentUserId: String,
    catalogGames: List<CatalogGame>,
    onSendState: (stateJson: String, nextTurnToken: String?) -> Unit,
    onReportWin: (result: String) -> Unit,
    onShowNotice: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val game = room.game

    val resolvedTarget = remember(game.gameType, game.board, catalogGames) {
        resolveGameTarget(game.gameType, game.board, catalogGames)
    }

    if (resolvedTarget is GameWebTarget.Unavailable) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = resolvedTarget.reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    val rawBoardJson = remember(game.gameType, game.board) {
        if (game.gameType == "HTML_WEB_GAME") {
            game.board.substringAfter("|", "{}").ifBlank { "{}" }
        } else {
            game.board.ifBlank { "{}" }
        }
    }

    val contextJsonString = remember(
        room.roomCode,
        game.gameType,
        game.gameStatus,
        game.turnUid,
        game.winnerUid,
        game.playerOneScore,
        game.playerTwoScore,
        rawBoardJson,
        currentUserId,
        room.memberOneUid,
        room.memberOneName,
        room.memberTwoUid,
        room.memberTwoName,
    ) {
        buildBridgeContextJson(
            room = room,
            currentUserId = currentUserId,
            rawBoardJson = rawBoardJson,
        )
    }

    val latestContextJson by rememberUpdatedState(contextJsonString)
    val latestOnSendState by rememberUpdatedState(onSendState)
    val latestOnReportWin by rememberUpdatedState(onReportWin)
    val latestOnShowNotice by rememberUpdatedState(onShowNotice)

    var isPageLoaded by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }

    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val webView = remember(resolvedTarget) {
        val allowedHost = when (resolvedTarget) {
            is GameWebTarget.LocalAsset -> "gprivate.local"
            is GameWebTarget.RemoteHttps -> runCatching { Uri.parse(resolvedTarget.url).host }.getOrNull().orEmpty()
            is GameWebTarget.Unavailable -> ""
        }

        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(Color.TRANSPARENT)

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                setSupportMultipleWindows(false)
                javaScriptCanOpenWindowsAutomatically = false
                mediaPlaybackRequiresUserGesture = false
                useWideViewPort = true
                loadWithOverviewMode = true
                cacheMode = WebSettings.LOAD_DEFAULT
            }

            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                        view.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        view.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                }
                false
            }

            setDownloadListener { _, _, _, _, _ ->
                mainHandler.post {
                    latestOnShowNotice("Downloads are disabled inside Private Room games.")
                }
            }

            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val uri = request?.url ?: return true
                    val isSameAllowedOrigin =
                        uri.scheme.equals("https", ignoreCase = true) &&
                            allowedHost.isNotBlank() &&
                            uri.host.equals(allowedHost, ignoreCase = true)
                    if (isSameAllowedOrigin) {
                        return false
                    }
                    mainHandler.post {
                        latestOnShowNotice("External links stay inside Private Room and are blocked.")
                    }
                    return true
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    isPageLoaded = true
                    pushRoomStateToWebView(view, latestContextJson)
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: android.webkit.WebResourceError?,
                ) {
                    if (request?.isForMainFrame == true) {
                        loadError = error?.description?.toString() ?: "Unable to load in-room game."
                    }
                }
            }

            addJavascriptInterface(
                object {
                    @JavascriptInterface
                    fun getContext(): String = latestContextJson

                    @JavascriptInterface
                    fun sendState(stateJson: String) {
                        mainHandler.post {
                            latestOnSendState(stateJson, null)
                        }
                    }

                    @JavascriptInterface
                    fun sendState(stateJson: String, nextTurnToken: String) {
                        mainHandler.post {
                            latestOnSendState(stateJson, nextTurnToken)
                        }
                    }

                    @JavascriptInterface
                    fun reportWin(result: String) {
                        mainHandler.post {
                            latestOnReportWin(result)
                        }
                    }
                },
                "GPrivateRoomBridge",
            )

            when (resolvedTarget) {
                is GameWebTarget.LocalAsset -> {
                    val html = runCatching {
                        context.assets.open("games/${resolvedTarget.fileName}").bufferedReader().use { it.readText() }
                    }.getOrNull()
                    if (html == null) {
                        loadError = "Bundled game asset missing: ${resolvedTarget.fileName}"
                    } else {
                        loadDataWithBaseURL(
                            "https://gprivate.local/games/${resolvedTarget.fileName}",
                            html,
                            "text/html",
                            "UTF-8",
                            null,
                        )
                    }
                }
                is GameWebTarget.RemoteHttps -> {
                    loadUrl(resolvedTarget.url)
                }
                is GameWebTarget.Unavailable -> Unit
            }
        }
    }

    LaunchedEffect(isPageLoaded, contextJsonString) {
        if (isPageLoaded) {
            pushRoomStateToWebView(webView, contextJsonString)
        }
    }

    DisposableEffect(webView) {
        onDispose {
            webView.stopLoading()
            webView.removeJavascriptInterface("GPrivateRoomBridge")
            webView.destroy()
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .testTag("in_room_game_webview"),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { webView },
            modifier = Modifier.fillMaxSize(),
        )

        if (!isPageLoaded && loadError == null) {
            CircularProgressIndicator()
        }

        loadError?.let { err ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.padding(16.dp),
            ) {
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }
    }
}

private sealed interface GameWebTarget {
    data class LocalAsset(val fileName: String) : GameWebTarget
    data class RemoteHttps(val url: String) : GameWebTarget
    data class Unavailable(val reason: String) : GameWebTarget
}

private fun resolveGameTarget(
    gameType: String,
    board: String,
    catalogGames: List<CatalogGame>,
): GameWebTarget {
    return when (gameType) {
        "LUDO" -> GameWebTarget.LocalAsset("ludo.html")
        "CHESS" -> GameWebTarget.LocalAsset("chess.html")
        "CARROM" -> GameWebTarget.LocalAsset("carrom.html")
        "POOL" -> GameWebTarget.LocalAsset("pool.html")
        "BAGH_CHAL" -> GameWebTarget.LocalAsset("bagh_chal.html")
        "HTML_WEB_GAME" -> {
            val gameId = board.substringBefore("|")
            val cg = catalogGames.firstOrNull { it.gameId == gameId }
            val url = cg?.prompts?.firstOrNull()?.trim().orEmpty()
            if (url.startsWith("https://")) {
                GameWebTarget.RemoteHttps(url)
            } else {
                GameWebTarget.Unavailable("Waiting for game URL from Admin Studio catalog...")
            }
        }
        else -> GameWebTarget.Unavailable("Unsupported HTML5 game type.")
    }
}

private fun buildBridgeContextJson(
    room: PrivateRoom,
    currentUserId: String,
    rawBoardJson: String,
): String {
    val g = room.game
    val partnerUid = room.partnerUidFor(currentUserId).orEmpty()
    val partnerName = room.partnerNameFor(currentUserId).orEmpty().ifBlank { "Partner" }
    val myName = when (currentUserId) {
        room.memberOneUid -> room.memberOneName
        room.memberTwoUid -> room.memberTwoName.orEmpty()
        else -> "Player"
    }.ifBlank { "Player" }
    val isSolo = partnerUid.isBlank()
    val isMyTurn = isSolo || g.turnUid == currentUserId

    return JSONObject().apply {
        put("roomCode", room.roomCode)
        put("gameType", g.gameType)
        put("gameId", if (g.gameType == "HTML_WEB_GAME") g.board.substringBefore("|") else g.gameType.lowercase())
        put("gameStatus", g.gameStatus)
        put("myUid", currentUserId)
        put("myName", myName)
        put("partnerUid", partnerUid)
        put("partnerName", partnerName)
        put("isPlayerOne", currentUserId == room.memberOneUid)
        put("isSolo", isSolo)
        put("isMyTurn", isMyTurn)
        put("turnUid", g.turnUid)
        put("winnerUid", g.winnerUid)
        put("playerOneUid", room.memberOneUid)
        put("playerOneName", room.memberOneName)
        put("playerTwoUid", room.memberTwoUid.orEmpty())
        put("playerTwoName", room.memberTwoName.orEmpty())
        put("playerOneScore", g.playerOneScore)
        put("playerTwoScore", g.playerTwoScore)
        put("board", rawBoardJson)
    }.toString()
}

private fun pushRoomStateToWebView(webView: WebView?, contextJson: String) {
    if (webView == null) return
    val boardRaw = runCatching { JSONObject(contextJson).optString("board", "{}") }.getOrDefault("{}")
    val js = """
        (function() {
            try {
                var ctx = JSON.parse(${JSONObject.quote(contextJson)});
                var boardStr = ${JSONObject.quote(boardRaw)};
                if (typeof window.onRoomGameState === 'function') {
                    window.onRoomGameState(boardStr, ctx);
                }
            } catch (e) {}
        })();
    """.trimIndent()
    webView.evaluateJavascript(js, null)
}
