package com.example.ui.games.ludo

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

@Composable
fun NepaliLudo3DArena(
    boardJson: String,
    gameStatus: String,
    participants: List<LudoParticipant>,
    currentUserId: String,
    hostUid: String,
    onSendState: (stateJson: String, nextTurnToken: String?) -> Unit,
    onReportWin: (winnerResult: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val soundEngine = remember { LudoSoundEngine() }

    DisposableEffect(Unit) {
        onDispose { soundEngine.release() }
    }

    var cameraPreset by remember { mutableStateOf(LudoCameraPreset.ISOMETRIC_3D) }
    var muted by remember { mutableStateOf(false) }
    var diceRolling by remember { mutableStateOf(false) }
    var visualDiceFace by remember { mutableStateOf(6) }
    var hopAnim by remember { mutableStateOf<LudoHopAnimationState?>(null) }
    val cutBurstAnim = remember { Animatable(0f) }

    val parsedFromServer = remember(boardJson) { NepaliLudoSerializer.fromJson(boardJson) }
    var localOverrideState by remember { mutableStateOf<NepaliLudoState?>(null) }

    val baseState = remember(parsedFromServer, participants, localOverrideState) {
        val srv = parsedFromServer
        val ovr = localOverrideState
        when {
            srv != null && (ovr == null || srv.seq >= ovr.seq) -> srv
            ovr != null -> ovr
            else -> NepaliLudoEngine.createInitialState(
                participants = participants,
                ruleMode = LudoRuleMode.CLASSIC,
                addAiBots = participants.size <= 1,
                fourCornerMode = participants.size >= 3,
            )
        }
    }

    LaunchedEffect(parsedFromServer?.seq) {
        if (parsedFromServer != null && localOverrideState != null && parsedFromServer.seq >= localOverrideState!!.seq) {
            localOverrideState = null
        }
    }

    val humanUids = remember(participants) { participants.map { it.uid }.toSet() }
    val isBotDriver = currentUserId == hostUid || participants.size <= 1

    fun pushState(nextState: NepaliLudoState, winnerUid: String? = null) {
        localOverrideState = nextState
        val nextTurnUid = NepaliLudoEngine.resolveFirestoreTurnUid(nextState, hostUid, humanUids)
        onSendState(NepaliLudoSerializer.toJson(nextState), nextTurnUid)
        if (winnerUid != null) {
            onReportWin(winnerUid)
        }
    }

    // Step-by-step hop animation + capture particle burst on state seq change
    var lastAnimatedSeq by remember { mutableLongStateOf(0L) }
    LaunchedEffect(baseState.seq) {
        val currentSeq = baseState.seq
        if (currentSeq > lastAnimatedSeq && baseState.lastMoveSeat in 0..3 && baseState.lastMoveToken in 0..3) {
            lastAnimatedSeq = currentSeq
            val steps = NepaliLudoEngine.computeStepPath(
                seatIdx = baseState.lastMoveSeat,
                tokenIdx = baseState.lastMoveToken,
                fromPos = baseState.lastMoveFrom,
                toPos = baseState.lastMoveTo,
            )
            if (steps.size >= 2) {
                for (i in 0 until steps.lastIndex) {
                    val (r1, c1) = steps[i]
                    val (r2, c2) = steps[i + 1]
                    soundEngine.playHop(i)
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    val subFrames = 4
                    for (f in 1..subFrames) {
                        val t = f.toFloat() / subFrames
                        hopAnim = LudoHopAnimationState(
                            seatIdx = baseState.lastMoveSeat,
                            tokenIdx = baseState.lastMoveToken,
                            row = r1 + (r2 - r1) * t,
                            col = c1 + (c2 - c1) * t,
                            hopFraction = t,
                        )
                        delay(22L)
                    }
                }
            }
            hopAnim = null

            if (baseState.lastCut) {
                soundEngine.playCapture()
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                cutBurstAnim.snapTo(0f)
                cutBurstAnim.animateTo(1f, tween(durationMillis = 480))
                cutBurstAnim.snapTo(0f)
            }
            if (baseState.lastMoveTo == 56) {
                soundEngine.playHomeChime()
            }
            if (baseState.finishOrder.isNotEmpty() && gameStatus == "FINISHED") {
                soundEngine.playVictory()
            }
        } else {
            lastAnimatedSeq = currentSeq
        }
    }

    // Keep dice visual face synced
    LaunchedEffect(baseState.dice) {
        baseState.dice?.let { visualDiceFace = it }
    }

    val activeSeat = baseState.seats.getOrNull(baseState.turnSeat) ?: baseState.seats[0]
    val canHumanAct = gameStatus == "ACTIVE" &&
        hopAnim == null &&
        !diceRolling &&
        activeSeat.active &&
        !activeSeat.isBot &&
        (activeSeat.uid == currentUserId || participants.size <= 1)

    val legalTokens = remember(baseState, canHumanAct) {
        if (canHumanAct && baseState.rolled && baseState.dice != null) {
            NepaliLudoEngine.legalTokens(baseState, activeSeat.seatIdx, baseState.dice).toSet()
        } else emptySet()
    }

    fun executeMove(stateBeforeMove: NepaliLudoState, tokenIdx: Int) {
        val outcome = NepaliLudoEngine.applyMove(stateBeforeMove, tokenIdx)
        if (outcome.winnerUid != null) {
            soundEngine.playVictory()
        }
        pushState(outcome.nextState, outcome.winnerUid)
    }

    fun triggerHumanRoll() {
        if (!canHumanAct || baseState.rolled || diceRolling) return
        scope.launch {
            diceRolling = true
            soundEngine.playDiceRoll()
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            repeat(6) {
                visualDiceFace = Random.nextInt(1, 7)
                delay(55L)
            }
            val rolled = Random.nextInt(1, 7)
            visualDiceFace = rolled
            diceRolling = false

            val afterRoll = NepaliLudoEngine.applyRoll(baseState, rolled)
            if (!afterRoll.rolled) {
                pushState(afterRoll)
            } else {
                val legal = NepaliLudoEngine.legalTokens(afterRoll, afterRoll.turnSeat, rolled)
                val distinctPos = legal.map { afterRoll.seats[afterRoll.turnSeat].tokens[it] }.toSet()
                if (legal.size == 1 || distinctPos.size == 1) {
                    localOverrideState = afterRoll
                    delay(260L)
                    executeMove(afterRoll, legal.first())
                } else {
                    pushState(afterRoll)
                }
            }
        }
    }

    // Smart AI Bot Turn Loop (runs strictly on host / solo device)
    LaunchedEffect(gameStatus, baseState.seq, baseState.turnSeat, baseState.rolled, isBotDriver) {
        if (gameStatus != "ACTIVE" || !isBotDriver) return@LaunchedEffect
        val seat = baseState.seats.getOrNull(baseState.turnSeat) ?: return@LaunchedEffect
        if (!seat.active || !seat.isBot) return@LaunchedEffect

        while (hopAnim != null) {
            delay(40L)
        }
        delay(520L)

        var working = baseState
        if (!working.rolled) {
            diceRolling = true
            soundEngine.playDiceRoll()
            repeat(5) {
                visualDiceFace = Random.nextInt(1, 7)
                delay(55L)
            }
            val rolled = Random.nextInt(1, 7)
            visualDiceFace = rolled
            diceRolling = false
            working = NepaliLudoEngine.applyRoll(working, rolled)
            if (!working.rolled) {
                pushState(working)
                return@LaunchedEffect
            }
            localOverrideState = working
            delay(380L)
        }

        val diceVal = working.dice ?: return@LaunchedEffect
        val chosenToken = NepaliLudoEngine.chooseBestAiToken(working, seat.seatIdx, diceVal)
        executeMove(working, chosenToken)
    }

    val canChangeMatchSetup = gameStatus == "ACTIVE" && baseState.seq == 0L && !baseState.rolled && !diceRolling

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF140D0A), Color(0xFF1D120D), Color(0xFF0E0907))
                ),
                RoundedCornerShape(20.dp),
            )
            .padding(8.dp)
            .testTag("nepali_ludo_3d_arena"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // 1. Compact Top Controls: Camera Tilt + Rules + AI Bots + Sound
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(
                selected = cameraPreset != LudoCameraPreset.TOP_DOWN,
                onClick = {
                    val entries = LudoCameraPreset.entries
                    cameraPreset = entries[(entries.indexOf(cameraPreset) + 1) % entries.size]
                },
                label = { Text(cameraPreset.label, style = MaterialTheme.typography.labelSmall) },
                leadingIcon = { Icon(Icons.Filled.Layers, contentDescription = "Camera angle", modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("ludo_camera_toggle"),
            )

            LudoRuleMode.entries.forEach { mode ->
                FilterChip(
                    selected = baseState.ruleMode == mode,
                    enabled = canChangeMatchSetup,
                    onClick = {
                        val updated = NepaliLudoEngine.createInitialState(
                            participants = participants,
                            ruleMode = mode,
                            addAiBots = baseState.seats.any { it.active && it.isBot },
                            fourCornerMode = baseState.fourCornerMode,
                        )
                        pushState(updated)
                    },
                    label = { Text(mode.shortLabel, style = MaterialTheme.typography.labelSmall) },
                )
            }

            FilterChip(
                selected = baseState.fourCornerMode || baseState.seats.any { it.active && it.isBot },
                enabled = canChangeMatchSetup,
                onClick = {
                    val nextFour = !baseState.fourCornerMode
                    val updated = NepaliLudoEngine.createInitialState(
                        participants = participants,
                        ruleMode = baseState.ruleMode,
                        addAiBots = nextFour || participants.size <= 1,
                        fourCornerMode = nextFour,
                    )
                    pushState(updated)
                },
                label = { Text(if (baseState.fourCornerMode) "4P / AI" else "1v1", style = MaterialTheme.typography.labelSmall) },
                leadingIcon = {
                    Icon(
                        if (baseState.seats.any { it.active && it.isBot }) Icons.Filled.SmartToy else Icons.Filled.Groups,
                        contentDescription = "Players mode",
                        modifier = Modifier.size(15.dp),
                    )
                },
                modifier = Modifier.testTag("ludo_players_mode_toggle"),
            )

            IconButton(
                onClick = {
                    muted = !muted
                    soundEngine.muted = muted
                },
                modifier = Modifier.size(36.dp).testTag("ludo_sound_toggle"),
            ) {
                Icon(
                    imageVector = if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = "Toggle game audio",
                    tint = Color(0xFFFDE68A),
                    modifier = Modifier.size(18.dp),
                )
            }

            if (isBotDriver && baseState.seq > 0L && gameStatus == "ACTIVE") {
                IconButton(
                    onClick = {
                        val reset = NepaliLudoEngine.createInitialState(
                            participants = participants,
                            ruleMode = baseState.ruleMode,
                            addAiBots = baseState.seats.any { it.active && it.isBot },
                            fourCornerMode = baseState.fourCornerMode,
                        )
                        pushState(reset)
                    },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Reset board", tint = Color(0xFFFDE68A), modifier = Modifier.size(18.dp))
                }
            }
        }

        // 2. Player Badges Row (up to 4 active corners)
        val activeSeats = remember(baseState.seats) { baseState.seats.filter { it.active } }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            activeSeats.forEach { seat ->
                val house = LudoHouseColor.forSeat(seat.seatIdx)
                val isTurn = baseState.turnSeat == seat.seatIdx && gameStatus == "ACTIVE"
                val needCutLock = baseState.ruleMode == LudoRuleMode.NEPALI_PRO && seat.cuts < 1
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isTurn) house.primary.copy(alpha = 0.28f) else Color(0xFF261913),
                    modifier = Modifier
                        .weight(1f)
                        .border(
                            width = if (isTurn) 1.5.dp else 1.dp,
                            color = if (isTurn) house.highlight else Color(0xFF473024),
                            shape = RoundedCornerShape(12.dp),
                        ),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(house.primary))
                            Text(
                                text = seat.name,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Text(
                            text = "🏠 ${seat.homeCount()}/4 • ⚔${seat.cuts}" + if (needCutLock) " 🔒" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFE7D5C0),
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // 3. Live Nepali Commentary & Floating Reaction Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = baseState.msg,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFFDE68A),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            AnimatedVisibility(visible = baseState.emote.isNotBlank(), enter = fadeIn(), exit = fadeOut()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF3E2723),
                ) {
                    Text(
                        text = "${baseState.emoteBy.take(8)}: ${baseState.emote}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }

        // 4. 3D Isometric Carved Wood & Dhaka Board
        NepaliLudo3DBoard(
            state = baseState,
            legalTokenIndices = legalTokens,
            cameraPreset = cameraPreset,
            hopAnim = hopAnim,
            cutBurstProgress = cutBurstAnim.value,
            canLocalTapToken = canHumanAct && baseState.rolled,
            onTokenTapped = { tokenIdx -> executeMove(baseState, tokenIdx) },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )

        // 5. Quick Nepali Ludo Reaction Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            val myName = participants.firstOrNull { it.uid == currentUserId }?.name ?: "Player"
            listOf("👏 वाह!", "🔥 कडा!", "😂 हाहा!", "🎲 छक्का!", "😭 अरे!").forEach { reaction ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFF2B1D16),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = gameStatus == "ACTIVE") {
                            pushState(
                                baseState.copy(
                                    emote = reaction,
                                    emoteBy = myName,
                                    emoteSeq = baseState.emoteSeq + 1L,
                                )
                            )
                        },
                ) {
                    Text(
                        text = reaction,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFDE68A),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }

        // 6. 3D Tumbling Dice & Roll Action Bar
        val activeHouse = LudoHouseColor.forSeat(activeSeat.seatIdx)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            NepaliLudo3DDice(
                value = visualDiceFace,
                rolling = diceRolling,
                enabled = canHumanAct && !baseState.rolled,
                accentColor = activeHouse.primary,
            )

            Button(
                onClick = ::triggerHumanRoll,
                enabled = canHumanAct && !baseState.rolled && !diceRolling,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = activeHouse.primary,
                    contentColor = Color.White,
                    disabledContainerColor = Color(0xFF3A2820),
                    disabledContentColor = Color(0xFFA8998B),
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("ludo_roll_dice_button"),
            ) {
                Icon(Icons.Filled.Casino, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                val label = when {
                    gameStatus != "ACTIVE" -> "Match Finished"
                    diceRolling -> "पासा घुम्दैछ..."
                    activeSeat.isBot -> "${activeSeat.name} खेल्दैछ..."
                    !canHumanAct -> "${activeSeat.name} को पालो..."
                    baseState.rolled -> "गोटी छान्नुहोस् (${NepaliLudoBoard.nepaliDiceWord(baseState.dice ?: 1)})"
                    else -> "पासा फाल्नुहोस् (${activeHouse.nepaliName})"
                }
                Text(label, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
