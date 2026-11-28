package com.example.ui.room

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.QuestionAnswer
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Spellcheck
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.data.CatalogGame
import com.example.data.PrivateRoom
import com.example.ui.games.baghchal.BaghChal3DArena
import com.example.ui.games.ludo.LudoParticipant
import com.example.ui.games.ludo.NepaliLudo3DArena

@Composable
fun GamesTab(
    room: PrivateRoom,
    currentUserId: String,
    catalogGames: List<CatalogGame>,
    localSpeakerOn: Boolean,
    onStartVoiceCall: () -> Unit,
    onAcceptCall: () -> Unit,
    onEndCall: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onProposeGame: (String) -> Unit,
    onProposeCustomGame: (CatalogGame) -> Unit,
    onAcceptOrStartGame: () -> Unit,
    onCloseOrDeclineGame: () -> Unit,
    onTicTacToeMove: (Int) -> Unit,
    onConnectFourMove: (Int) -> Unit,
    onRpsChoice: (String) -> Unit,
    onAdvanceTruthOrDare: (Boolean) -> Unit,
    onSubmitQuizOption: (Int) -> Unit,
    onSubmitWordScrambleGuess: (String) -> Unit,
    onHtmlGameState: (String, String?) -> Unit,
    onHtmlGameWin: (String) -> Unit,
    onShowGameNotice: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val game = room.game
    val partnerName = room.partnerNameFor(currentUserId) ?: "Partner"
    val call = room.call
    val isCaller = call.callerUid == currentUserId
    val myMuted = if (isCaller) call.callerMuted else call.calleeMuted
    val videoActive = call.callStatus == "ACTIVE" && (call.callType == "VIDEO" || call.cameraOn)
    val resolvedTitle = gameTitle(game.gameType, game.board, catalogGames)
    val isMyTurnOrSolo = room.partnerUidFor(currentUserId) == null || game.turnUid == currentUserId
    val isHtmlGameActive = (game.gameStatus == "ACTIVE" || game.gameStatus == "FINISHED") &&
        game.gameType in setOf("LUDO", "BAGH_CHAL", "CHESS", "CARROM", "POOL", "HTML_WEB_GAME")

    var pendingVoiceAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val audioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingVoiceAction?.invoke()
        } else {
            onShowGameNotice("Microphone permission is needed to talk during games.")
        }
        pendingVoiceAction = null
    }
    fun runWithMicPermission(action: () -> Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            action()
        } else {
            pendingVoiceAction = action
            audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val rootModifier = if (isHtmlGameActive) {
        modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    } else {
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    }

    Column(
        modifier = rootModifier,
        verticalArrangement = Arrangement.spacedBy(if (isHtmlGameActive) 8.dp else 16.dp),
    ) {
        // Always-visible live voice mic bar right in front of players during games
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = when {
                call.callStatus == "ACTIVE" && !myMuted -> Color(0xFF14532D).copy(alpha = 0.88f)
                call.callStatus == "ACTIVE" -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f)
                call.callStatus == "RINGING" -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)
                else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f)
            },
            modifier = Modifier.fillMaxWidth().testTag("game_live_mic_bar"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val statusTitle = when (call.callStatus) {
                        "ACTIVE" -> if (myMuted) "Game Mic Muted" else "Game Mic Live • $partnerName"
                        "RINGING" -> if (isCaller) "Calling $partnerName..." else "Incoming Voice from ${call.callerName}"
                        else -> "Game Voice Mic"
                    }
                    Text(
                        text = statusTitle,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (call.callStatus == "ACTIVE" && !myMuted) Color.White else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitleText = when {
                        call.callStatus == "ACTIVE" && room.music.playing -> "Music auto-ducked • Echo-safe"
                        call.callStatus == "ACTIVE" -> "Talk live with echo cancellation"
                        else -> "Tap Mic to talk while playing"
                    }
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (call.callStatus == "ACTIVE" && !myMuted) Color(0xFFD1FAE5) else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    when (call.callStatus) {
                        "IDLE" -> {
                            Button(
                                onClick = { runWithMicPermission(onStartVoiceCall) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("game_mic_start_button"),
                            ) {
                                Icon(Icons.Filled.Mic, contentDescription = "Start Mic", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Mic On")
                            }
                        }
                        "RINGING" -> {
                            if (!isCaller) {
                                Button(
                                    onClick = { runWithMicPermission(onAcceptCall) },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.minimumInteractiveComponentSize().testTag("game_mic_accept_button"),
                                ) {
                                    Icon(Icons.Filled.Mic, contentDescription = "Answer Mic", modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Answer")
                                }
                            } else {
                                OutlinedButton(
                                    onClick = onToggleMute,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.minimumInteractiveComponentSize().testTag("game_mic_toggle_button"),
                                ) {
                                    Icon(
                                        imageVector = if (myMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                        contentDescription = if (myMuted) "Unmute Mic" else "Mute Mic",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            IconButton(
                                onClick = onEndCall,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("game_mic_end_button"),
                            ) {
                                Icon(Icons.Filled.CallEnd, contentDescription = "End voice", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                        else -> {
                            Button(
                                onClick = { runWithMicPermission(onToggleMute) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (myMuted) MaterialTheme.colorScheme.error else Color(0xFF16A34A),
                                    contentColor = Color.White,
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("game_mic_toggle_button"),
                            ) {
                                Icon(
                                    imageVector = if (myMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                    contentDescription = if (myMuted) "Unmute Mic" else "Mute Mic",
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.size(4.dp))
                                Text(if (myMuted) "Muted" else "Mic On")
                            }
                            IconButton(
                                onClick = onToggleSpeaker,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("game_mic_speaker_button"),
                            ) {
                                Icon(
                                    imageVector = if (localSpeakerOn) Icons.Filled.VolumeUp else Icons.Filled.PhoneInTalk,
                                    contentDescription = if (localSpeakerOn) "Speaker On" else "Earpiece",
                                    tint = if (!myMuted) Color.White else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            IconButton(
                                onClick = onEndCall,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("game_mic_end_button"),
                            ) {
                                Icon(Icons.Filled.CallEnd, contentDescription = "Leave voice", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }

        when (game.gameStatus) {
            "IDLE" -> {
                Text(
                    text = "Play Inside Your Room",
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    text = "Games open right here in your shared room while compact music and call controls stay available above.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (videoActive) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Video call active: accepting a game pauses video while keeping voice running, and automatically resumes video after the game ends.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                Text(
                    text = "Board & Table Arena",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                GameChoiceCard(
                    title = "3D नेपाली लुडो (Nepali Ludo)",
                    subtitle = "3D wood & Dhaka board, Classic/Fast/Pro काट्ने & AI bots",
                    icon = Icons.Filled.Casino,
                    onClick = { onProposeGame("LUDO") },
                    testTag = "propose_ludo_button",
                )
                GameChoiceCard(
                    title = "3D बाघ चाल • बुद्धि चाल",
                    subtitle = "5×5 बाघ-बाख्रा & 3×3 बुद्धि चाल • Carved 3D Sal-wood & Smart AI",
                    icon = Icons.Filled.GridOn,
                    onClick = { onProposeGame("BAGH_CHAL") },
                    testTag = "propose_baghchal_button",
                )
                GameChoiceCard(
                    title = "Chess",
                    subtitle = "Full legal-move 1v1 chess with castling & promotion",
                    icon = Icons.Filled.GridOn,
                    onClick = { onProposeGame("CHESS") },
                    testTag = "propose_chess_button",
                )
                GameChoiceCard(
                    title = "Carrom Board",
                    subtitle = "Touch physics striker, 18 coins & Queen cover",
                    icon = Icons.Filled.RadioButtonChecked,
                    onClick = { onProposeGame("CARROM") },
                    testTag = "propose_carrom_button",
                )
                GameChoiceCard(
                    title = "8-Ball Pool",
                    subtitle = "6-pocket physics billiards with solids & stripes",
                    icon = Icons.Filled.SportsEsports,
                    onClick = { onProposeGame("POOL") },
                    testTag = "propose_pool_button",
                )

                if (catalogGames.isNotEmpty()) {
                    Text(
                        text = "From Admin Studio (${catalogGames.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    catalogGames.forEach { cg ->
                        val icon = when (cg.templateType) {
                            "COUPLE_QUIZ" -> Icons.Filled.Quiz
                            "WORD_SCRAMBLE" -> Icons.Filled.Spellcheck
                            "HTML_WEB_GAME" -> Icons.Filled.Language
                            else -> Icons.Filled.QuestionAnswer
                        }
                        val subtitle = cg.description.ifBlank {
                            if (cg.templateType == "HTML_WEB_GAME") {
                                "Cloudflare HTML5 Web-App • Plays inside room"
                            } else {
                                "${cg.templateType.replace('_', ' ')} • ${cg.prompts.size} rounds"
                            }
                        }
                        GameChoiceCard(
                            title = cg.title,
                            subtitle = subtitle,
                            icon = icon,
                            onClick = { onProposeCustomGame(cg) },
                            testTag = "propose_custom_game_${cg.gameId}",
                        )
                    }
                }

                Text(
                    text = "Quick Classics",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                GameChoiceCard(
                    title = "Tic-Tac-Toe",
                    subtitle = "Fast 3x3 synced duel inside your room",
                    icon = Icons.Filled.GridOn,
                    onClick = { onProposeGame("TIC_TAC_TOE") },
                    testTag = "propose_ttt_button",
                )
                GameChoiceCard(
                    title = "Connect Four",
                    subtitle = "6x7 strategic disc drop for two",
                    icon = Icons.Filled.ViewModule,
                    onClick = { onProposeGame("CONNECT_FOUR") },
                    testTag = "propose_c4_button",
                )
                GameChoiceCard(
                    title = "Rock • Paper • Scissors",
                    subtitle = "Best-of-5 quick simultaneous showdown",
                    icon = Icons.Filled.SportsEsports,
                    onClick = { onProposeGame("RPS_DUEL") },
                    testTag = "propose_rps_button",
                )

                if (game.playerOneScore > 0 || game.playerTwoScore > 0) {
                    ScoreCard(room = room, currentUserId = currentUserId)
                }
            }

            "CHALLENGE" -> {
                val iProposed = game.proposedByUid == currentUserId
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SportsEsports,
                            contentDescription = "Game challenge",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp),
                        )
                        Text(
                            text = resolvedTitle,
                            style = MaterialTheme.typography.headlineMedium,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = if (iProposed) {
                                "Challenge sent to $partnerName. You can also start right away if you're testing solo."
                            } else {
                                "${game.proposedByName} invited you to play $resolvedTitle!"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        if (videoActive) {
                            Text(
                                text = "Starting pauses video while keeping your voice call active.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OutlinedButton(
                                onClick = onCloseOrDeclineGame,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("decline_game_button"),
                            ) {
                                Text("Cancel")
                            }
                            Button(
                                onClick = onAcceptOrStartGame,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("accept_game_button"),
                            ) {
                                Text(if (iProposed) "Start Now" else "Accept")
                            }
                        }
                    }
                }
            }

            "ACTIVE", "FINISHED" -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = resolvedTitle,
                            style = MaterialTheme.typography.titleLarge,
                        )
                        val turnLabel = when {
                            game.gameStatus == "FINISHED" -> when {
                                game.winnerUid == "DRAW" -> "Match ended in a draw!"
                                game.winnerUid == currentUserId -> "You won this round!"
                                game.winnerUid.startsWith("BOT") -> "AI Bot won this round!"
                                else -> "$partnerName won this round!"
                            }
                            room.partnerUidFor(currentUserId) == null -> "Your move (Solo test mode)"
                            game.turnUid == currentUserId -> "Your turn"
                            else -> "Waiting for $partnerName..."
                        }
                        Text(
                            text = turnLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    IconButton(
                        onClick = onCloseOrDeclineGame,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("close_active_game_button"),
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Exit game")
                    }
                }

                when (game.gameType) {
                    "TIC_TAC_TOE" -> TicTacToeBoard(
                        board = game.board,
                        enabled = game.gameStatus == "ACTIVE" && isMyTurnOrSolo,
                        onCellClick = onTicTacToeMove,
                    )
                    "CONNECT_FOUR" -> ConnectFourBoard(
                        board = game.board,
                        enabled = game.gameStatus == "ACTIVE" && isMyTurnOrSolo,
                        onColumnClick = onConnectFourMove,
                    )
                    "RPS_DUEL" -> RpsDuelBoard(
                        board = game.board,
                        isPlayerOne = currentUserId == room.memberOneUid,
                        isActive = game.gameStatus == "ACTIVE",
                        onChoice = onRpsChoice,
                    )
                    "TRUTH_OR_DARE" -> TruthOrDareBoard(
                        board = game.board,
                        catalogGames = catalogGames,
                        enabled = game.gameStatus == "ACTIVE" && isMyTurnOrSolo,
                        onAdvance = onAdvanceTruthOrDare,
                    )
                    "COUPLE_QUIZ" -> CoupleQuizBoard(
                        board = game.board,
                        catalogGames = catalogGames,
                        enabled = game.gameStatus == "ACTIVE" && isMyTurnOrSolo,
                        onSelectOption = onSubmitQuizOption,
                    )
                    "WORD_SCRAMBLE" -> WordScrambleBoard(
                        board = game.board,
                        catalogGames = catalogGames,
                        enabled = game.gameStatus == "ACTIVE" && isMyTurnOrSolo,
                        onSubmitGuess = onSubmitWordScrambleGuess,
                    )
                    "LUDO" -> {
                        val ludoParticipants = remember(room.memberOneUid, room.memberOneName, room.memberTwoUid, room.memberTwoName) {
                            buildList {
                                add(LudoParticipant(room.memberOneUid, room.memberOneName.ifBlank { "Player 1" }))
                                val p2 = room.memberTwoUid
                                if (!p2.isNullOrBlank()) {
                                    add(LudoParticipant(p2, room.memberTwoName?.ifBlank { "Player 2" } ?: "Player 2"))
                                }
                            }
                        }
                        NepaliLudo3DArena(
                            boardJson = game.board,
                            gameStatus = game.gameStatus,
                            participants = ludoParticipants,
                            currentUserId = currentUserId,
                            hostUid = room.memberOneUid,
                            onSendState = onHtmlGameState,
                            onReportWin = onHtmlGameWin,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        )
                    }
                    "BAGH_CHAL" -> BaghChal3DArena(
                        boardJson = game.board,
                        gameStatus = game.gameStatus,
                        p1Uid = room.memberOneUid,
                        p1Name = room.memberOneName.ifBlank { "Player 1" },
                        p2Uid = room.memberTwoUid,
                        p2Name = room.memberTwoName,
                        currentUserId = currentUserId,
                        hostUid = room.memberOneUid,
                        onSendState = onHtmlGameState,
                        onReportWin = onHtmlGameWin,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                    "CHESS", "CARROM", "POOL", "HTML_WEB_GAME" -> InRoomGameWebView(
                        room = room,
                        currentUserId = currentUserId,
                        catalogGames = catalogGames,
                        onSendState = onHtmlGameState,
                        onReportWin = onHtmlGameWin,
                        onShowNotice = onShowGameNotice,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }

                ScoreCard(room = room, currentUserId = currentUserId)

                if (game.gameStatus == "FINISHED") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(
                            onClick = onCloseOrDeclineGame,
                            modifier = Modifier.weight(1f).height(48.dp),
                        ) {
                            Text("Back to Games")
                        }
                        Button(
                            onClick = onAcceptOrStartGame,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("play_again_button"),
                        ) {
                            Text("Play Again")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GameChoiceCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                RoundedCornerShape(20.dp),
            )
            .clip(RoundedCornerShape(20.dp))
            .clickable { onClick() }
            .minimumInteractiveComponentSize()
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "Play",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun TicTacToeBoard(
    board: String,
    enabled: Boolean,
    onCellClick: (Int) -> Unit,
) {
    val cells = board.padEnd(9, '.')
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (r in 0..2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (c in 0..2) {
                    val idx = r * 3 + c
                    val ch = cells[idx]
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(enabled = enabled && ch == '.') { onCellClick(idx) }
                            .testTag("ttt_cell_$idx"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = if (ch == '.') "" else ch.toString(),
                                fontSize = 34.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (ch == 'X') MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectFourBoard(
    board: String,
    enabled: Boolean,
    onColumnClick: (Int) -> Unit,
) {
    val cells = board.padEnd(42, '.')
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(20.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (r in 0 until 6) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (c in 0 until 7) {
                    val ch = cells[r * 7 + c]
                    val discColor = when (ch) {
                        'R' -> MaterialTheme.colorScheme.secondary
                        'Y' -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.background.copy(alpha = 0.7f)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(CircleShape)
                            .background(discColor)
                            .clickable(enabled = enabled) { onColumnClick(c) }
                            .testTag("c4_col_$c"),
                    )
                }
            }
        }
    }
}

@Composable
private fun RpsDuelBoard(
    board: String,
    isPlayerOne: Boolean,
    isActive: Boolean,
    onChoice: (String) -> Unit,
) {
    val parts = board.split("|")
    val round = parts.getOrNull(0) ?: "1"
    val s1 = parts.getOrNull(1) ?: "0"
    val s2 = parts.getOrNull(2) ?: "0"
    val c1 = parts.getOrNull(3) ?: "-"
    val c2 = parts.getOrNull(4) ?: "-"
    val myChoice = if (isPlayerOne) c1 else c2

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Round $round of 5 (First to 3)", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Round Score: $s1 — $s2",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            if (myChoice != "-" && isActive) {
                Text(
                    text = "You locked in ${rpsLabel(myChoice)}. Waiting for partner...",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                listOf("R" to "Rock", "P" to "Paper", "S" to "Scissors").forEach { (code, label) ->
                    Button(
                        onClick = { onChoice(code) },
                        enabled = isActive && myChoice == "-",
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("rps_$code"),
                    ) {
                        Text(label)
                    }
                }
            }
        }
    }
}

@Composable
private fun TruthOrDareBoard(
    board: String,
    catalogGames: List<CatalogGame>,
    enabled: Boolean,
    onAdvance: (Boolean) -> Unit,
) {
    val parts = board.split("|")
    val gameId = parts.getOrNull(0).orEmpty()
    val idx = parts.getOrNull(1)?.toIntOrNull() ?: 0
    val cg = catalogGames.firstOrNull { it.gameId == gameId }
    val rawItem = cg?.prompts?.getOrNull(idx)
    val fields = rawItem?.split("||").orEmpty()
    val kind = fields.getOrNull(0)?.uppercase() ?: "CARD"
    val promptText = fields.getOrNull(1) ?: "Waiting for game card..."

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (kind == "DARE") MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        text = kind,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (kind == "DARE") MaterialTheme.colorScheme.onSecondaryContainer
                        else MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                Text(
                    text = "Card ${idx + 1} / ${(cg?.prompts?.size ?: 1).coerceAtLeast(1)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(
                text = promptText,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = { onAdvance(false) },
                    enabled = enabled,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("tod_skip_button"),
                ) {
                    Text("Skip")
                }
                Button(
                    onClick = { onAdvance(true) },
                    enabled = enabled,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("tod_complete_button"),
                ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Done (+1)")
                }
            }
        }
    }
}

@Composable
private fun CoupleQuizBoard(
    board: String,
    catalogGames: List<CatalogGame>,
    enabled: Boolean,
    onSelectOption: (Int) -> Unit,
) {
    val parts = board.split("|")
    val gameId = parts.getOrNull(0).orEmpty()
    val idx = parts.getOrNull(1)?.toIntOrNull() ?: 0
    val status = parts.getOrNull(2).orEmpty()
    val cg = catalogGames.firstOrNull { it.gameId == gameId }
    val rawItem = cg?.prompts?.getOrNull(idx)
    val fields = rawItem?.split("||").orEmpty()
    val question = fields.getOrNull(0) ?: "Loading question..."
    val options = listOf(
        fields.getOrNull(1).orEmpty(),
        fields.getOrNull(2).orEmpty(),
        fields.getOrNull(3).orEmpty(),
    )

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Question ${idx + 1} / ${(cg?.prompts?.size ?: 1).coerceAtLeast(1)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (status == "CORRECT" || status == "MISSED") {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (status == "CORRECT") MaterialTheme.colorScheme.tertiary.copy(alpha = 0.2f)
                        else MaterialTheme.colorScheme.error.copy(alpha = 0.18f),
                    ) {
                        Text(
                            text = if (status == "CORRECT") "Last: Correct (+1)" else "Last: Missed",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (status == "CORRECT") MaterialTheme.colorScheme.tertiary
                            else MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Text(
                text = question,
                style = MaterialTheme.typography.titleLarge,
            )

            val labels = listOf("A", "B", "C")
            options.forEachIndexed { optIdx, text ->
                if (text.isNotBlank()) {
                    OutlinedButton(
                        onClick = { onSelectOption(optIdx) },
                        enabled = enabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("quiz_opt_$optIdx"),
                    ) {
                        Text("${labels[optIdx]}. $text")
                    }
                }
            }
        }
    }
}

@Composable
private fun WordScrambleBoard(
    board: String,
    catalogGames: List<CatalogGame>,
    enabled: Boolean,
    onSubmitGuess: (String) -> Unit,
) {
    val parts = board.split("|")
    val gameId = parts.getOrNull(0).orEmpty()
    val idx = parts.getOrNull(1)?.toIntOrNull() ?: 0
    val scrambled = parts.getOrNull(2).orEmpty()
    val cg = catalogGames.firstOrNull { it.gameId == gameId }
    val rawItem = cg?.prompts?.getOrNull(idx)
    val hint = rawItem?.split("||")?.getOrNull(1) ?: "Unscramble the letters"

    var guess by remember(board) { mutableStateOf("") }
    LaunchedEffect(board) {
        guess = ""
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Word ${idx + 1} / ${(cg?.prompts?.size ?: 1).coerceAtLeast(1)}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = scrambled.toCharArray().joinToString(" "),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(vertical = 18.dp, horizontal = 12.dp),
                )
            }
            Text(
                text = "Hint: $hint",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            OutlinedTextField(
                value = guess,
                onValueChange = { guess = it },
                enabled = enabled,
                label = { Text("Your Answer") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("word_scramble_input"),
            )
            Button(
                onClick = { onSubmitGuess(guess) },
                enabled = enabled && guess.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("word_scramble_submit"),
            ) {
                Text("Submit Guess")
            }
        }
    }
}

@Composable
private fun ScoreCard(room: PrivateRoom, currentUserId: String) {
    val g = room.game
    val p1Name = if (room.memberOneUid == currentUserId) "You" else room.memberOneName
    val p2Name = when {
        room.memberTwoUid == currentUserId -> "You"
        !room.memberTwoName.isNullOrBlank() -> room.memberTwoName
        else -> "Partner"
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.EmojiEvents,
                    contentDescription = "Scoreboard",
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text("Room Wins", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                text = "$p1Name ${g.playerOneScore} : ${g.playerTwoScore} $p2Name",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

private fun gameTitle(type: String, board: String, catalogGames: List<CatalogGame>): String {
    if (type in listOf("COUPLE_QUIZ", "TRUTH_OR_DARE", "WORD_SCRAMBLE", "HTML_WEB_GAME")) {
        val gameId = board.substringBefore("|")
        val found = catalogGames.firstOrNull { it.gameId == gameId }?.title
        if (!found.isNullOrBlank()) return found
    }
    return when (type) {
        "LUDO" -> "3D नेपाली लुडो"
        "BAGH_CHAL" -> "3D बाघ चाल • बुद्धि चाल"
        "CHESS" -> "Chess"
        "CARROM" -> "Carrom Board"
        "POOL" -> "8-Ball Pool"
        "HTML_WEB_GAME" -> "Custom Web-App Game"
        "TIC_TAC_TOE" -> "Tic-Tac-Toe"
        "CONNECT_FOUR" -> "Connect Four"
        "RPS_DUEL" -> "Rock • Paper • Scissors"
        "COUPLE_QUIZ" -> "Custom Quiz"
        "TRUTH_OR_DARE" -> "Truth or Dare"
        "WORD_SCRAMBLE" -> "Word Scramble"
        else -> "In-Room Game"
    }
}

private fun rpsLabel(code: String): String = when (code) {
    "R" -> "Rock"
    "P" -> "Paper"
    "S" -> "Scissors"
    else -> "-"
}
