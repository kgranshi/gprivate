package com.example.ui.games.baghchal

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.SwapHoriz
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
import com.example.ui.games.ludo.LudoSoundEngine
import kotlinx.coroutines.delay

@Composable
fun BaghChal3DArena(
    boardJson: String,
    gameStatus: String,
    p1Uid: String,
    p1Name: String,
    p2Uid: String?,
    p2Name: String?,
    currentUserId: String,
    hostUid: String,
    onSendState: (stateJson: String, nextTurnToken: String?) -> Unit,
    onReportWin: (winnerResult: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val soundEngine = remember { LudoSoundEngine() }

    DisposableEffect(Unit) {
        onDispose { soundEngine.release() }
    }

    var cameraPreset by remember { mutableStateOf(BaghCameraPreset.ISOMETRIC_3D) }
    var muted by remember { mutableStateOf(false) }
    var selectedCell by remember { mutableStateOf<Int?>(null) }
    var hopAnim by remember { mutableStateOf<BaghHopAnimState?>(null) }
    val captureBurstAnim = remember { Animatable(0f) }

    val parsedFromServer = remember(boardJson) { BaghChalSerializer.fromJson(boardJson) }
    var localOverrideState by remember { mutableStateOf<BaghChalState?>(null) }

    val baseState = remember(parsedFromServer, localOverrideState, p1Uid, p1Name, p2Uid, p2Name) {
        val srv = parsedFromServer
        val ovr = localOverrideState
        when {
            srv != null && (ovr == null || srv.seq >= ovr.seq) -> srv
            ovr != null -> ovr
            else -> BaghChalEngine.createInitialState(
                variant = StrategyVariant.BAGH_CHAL,
                p1Uid = p1Uid,
                p1Name = p1Name,
                p2Uid = p2Uid,
                p2Name = p2Name,
                addAiBot = p2Uid.isNullOrBlank(),
                tigerPlayerIndex = 2,
            )
        }
    }

    LaunchedEffect(parsedFromServer?.seq) {
        if (parsedFromServer != null && localOverrideState != null && parsedFromServer.seq >= localOverrideState!!.seq) {
            localOverrideState = null
        }
        selectedCell = null
    }

    val isSoloOrHost = currentUserId == hostUid || p2Uid.isNullOrBlank()
    val canHumanInteract = gameStatus == "ACTIVE" &&
        baseState.winnerSide == 0 &&
        hopAnim == null &&
        !baseState.isBotSide(baseState.turnSide) &&
        (baseState.uidForSide(baseState.turnSide) == currentUserId || p2Uid.isNullOrBlank() || baseState.p2IsBot)

    fun pushState(nextState: BaghChalState, winnerUid: String? = null) {
        localOverrideState = nextState
        selectedCell = null
        val nextTurnUid = BaghChalEngine.resolveFirestoreTurnUid(nextState, hostUid, p2Uid)
        onSendState(BaghChalSerializer.toJson(nextState), nextTurnUid)
        if (winnerUid != null) {
            onReportWin(winnerUid)
        }
    }

    fun executeMove(stateBefore: BaghChalState, fromIdx: Int?, toIdx: Int) {
        val outcome = BaghChalEngine.applyAction(stateBefore, fromIdx, toIdx)
        if (!outcome.valid) return
        if (outcome.captured) {
            soundEngine.playCapture()
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        } else {
            soundEngine.playHop(outcome.nextState.seq.toInt())
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        if (outcome.winnerUid != null) {
            soundEngine.playVictory()
        }
        pushState(outcome.nextState, outcome.winnerUid)
    }

    // Animate slide / jump / drop-in & capture burst whenever board sequence advances
    var lastAnimatedSeq by remember { mutableLongStateOf(0L) }
    LaunchedEffect(baseState.seq) {
        val curSeq = baseState.seq
        if (curSeq > lastAnimatedSeq && baseState.lastTo in baseState.board.indices) {
            lastAnimatedSeq = curSeq
            val gridN = if (baseState.variant == StrategyVariant.BAGH_CHAL) 5 else 3
            val tr = (baseState.lastTo / gridN).toFloat()
            val tc = (baseState.lastTo % gridN).toFloat()
            val isDrop = baseState.lastFrom !in baseState.board.indices
            val fr = if (isDrop) tr else (baseState.lastFrom / gridN).toFloat()
            val fc = if (isDrop) tc else (baseState.lastFrom % gridN).toFloat()
            val side = baseState.lastMovedSide.takeIf { it in 1..2 } ?: baseState.board[baseState.lastTo]

            val frames = if (isDrop) 5 else 8
            for (f in 1..frames) {
                hopAnim = BaghHopAnimState(
                    side = side,
                    fromRow = fr,
                    fromCol = fc,
                    toRow = tr,
                    toCol = tc,
                    progress = f.toFloat() / frames,
                    isDropIn = isDrop,
                )
                delay(20L)
            }
            hopAnim = null

            if (baseState.lastCapturedAt in baseState.board.indices) {
                captureBurstAnim.snapTo(0f)
                captureBurstAnim.animateTo(1f, tween(durationMillis = 440))
                captureBurstAnim.snapTo(0f)
            }
            if (baseState.winnerSide != 0 && gameStatus == "FINISHED") {
                soundEngine.playVictory()
            }
        } else {
            lastAnimatedSeq = curSeq
        }
    }

    // AI Bot turn execution loop (driven deterministically by host / solo client)
    LaunchedEffect(gameStatus, baseState.seq, baseState.turnSide, baseState.winnerSide, isSoloOrHost) {
        if (gameStatus != "ACTIVE" || baseState.winnerSide != 0 || !isSoloOrHost) return@LaunchedEffect
        if (!baseState.isBotSide(baseState.turnSide)) return@LaunchedEffect

        while (hopAnim != null) {
            delay(35L)
        }
        delay(480L)
        val aiMove = BaghChalEngine.chooseBestAiMove(baseState) ?: return@LaunchedEffect
        executeMove(baseState, aiMove.fromIdx, aiMove.toIdx)
    }

    val isPlacement = remember(baseState) { BaghChalEngine.isPlacementPhase(baseState) }
    val placementTargets = remember(baseState, canHumanInteract, isPlacement) {
        if (canHumanInteract && isPlacement) {
            BaghChalEngine.legalPlacementCells(baseState).toSet()
        } else emptySet()
    }
    val legalMovesFromSelected = remember(baseState, selectedCell, canHumanInteract, isPlacement) {
        val sel = selectedCell
        if (canHumanInteract && !isPlacement && sel != null) {
            BaghChalEngine.legalDestinations(baseState, sel)
        } else emptyList()
    }
    val movablePieceIndices = remember(baseState, canHumanInteract, isPlacement) {
        if (canHumanInteract && !isPlacement) {
            baseState.board.indices.filter { idx ->
                baseState.board[idx] == baseState.turnSide &&
                    BaghChalEngine.legalDestinations(baseState, idx).isNotEmpty()
            }.toSet()
        } else emptySet()
    }

    val canChangeSetup = gameStatus == "ACTIVE" && baseState.seq == 0L && hopAnim == null

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF160E0A), Color(0xFF21140E), Color(0xFF100A07))
                ),
                RoundedCornerShape(20.dp),
            )
            .padding(8.dp)
            .testTag("baghchal_3d_arena"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // 1. Top Controls Bar: Variant Switch + Camera Tilt + Swap Side + Bot Toggle + Audio + Reset
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StrategyVariant.entries.forEach { variant ->
                FilterChip(
                    selected = baseState.variant == variant,
                    enabled = canChangeSetup,
                    onClick = {
                        val updated = BaghChalEngine.createInitialState(
                            variant = variant,
                            p1Uid = p1Uid,
                            p1Name = p1Name,
                            p2Uid = p2Uid,
                            p2Name = p2Name,
                            addAiBot = baseState.p2IsBot,
                            tigerPlayerIndex = baseState.tigerPlayerIndex,
                        )
                        pushState(updated)
                    },
                    label = { Text(variant.shortLabel, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("bagh_variant_${variant.id.lowercase()}"),
                )
            }

            FilterChip(
                selected = cameraPreset != BaghCameraPreset.TOP_DOWN,
                onClick = {
                    val list = BaghCameraPreset.entries
                    cameraPreset = list[(list.indexOf(cameraPreset) + 1) % list.size]
                },
                label = { Text(cameraPreset.label, style = MaterialTheme.typography.labelSmall) },
                leadingIcon = { Icon(Icons.Filled.Layers, contentDescription = "Camera angle", modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("bagh_camera_toggle"),
            )

            FilterChip(
                selected = baseState.tigerPlayerIndex == 1,
                enabled = canChangeSetup,
                onClick = {
                    val nextIdx = if (baseState.tigerPlayerIndex == 1) 2 else 1
                    val updated = BaghChalEngine.createInitialState(
                        variant = baseState.variant,
                        p1Uid = p1Uid,
                        p1Name = p1Name,
                        p2Uid = p2Uid,
                        p2Name = p2Name,
                        addAiBot = baseState.p2IsBot,
                        tigerPlayerIndex = nextIdx,
                    )
                    pushState(updated)
                },
                label = {
                    val roleLabel = if (baseState.variant == StrategyVariant.BAGH_CHAL) {
                        if (baseState.tigerPlayerIndex == 1) "म: बाघ" else "म: बाख्रा"
                    } else {
                        if (baseState.tigerPlayerIndex == 1) "म: रातो" else "म: सुनौलो"
                    }
                    Text(roleLabel, style = MaterialTheme.typography.labelSmall)
                },
                leadingIcon = { Icon(Icons.Filled.SwapHoriz, contentDescription = "Swap side", modifier = Modifier.size(15.dp)) },
                modifier = Modifier.testTag("bagh_swap_side"),
            )

            if (!p2Uid.isNullOrBlank()) {
                FilterChip(
                    selected = baseState.p2IsBot,
                    enabled = canChangeSetup,
                    onClick = {
                        val updated = BaghChalEngine.createInitialState(
                            variant = baseState.variant,
                            p1Uid = p1Uid,
                            p1Name = p1Name,
                            p2Uid = p2Uid,
                            p2Name = p2Name,
                            addAiBot = !baseState.p2IsBot,
                            tigerPlayerIndex = baseState.tigerPlayerIndex,
                        )
                        pushState(updated)
                    },
                    label = { Text(if (baseState.p2IsBot) "vs Bot" else "2P Live", style = MaterialTheme.typography.labelSmall) },
                    leadingIcon = {
                        Icon(
                            if (baseState.p2IsBot) Icons.Filled.SmartToy else Icons.Filled.Groups,
                            contentDescription = "Opponent mode",
                            modifier = Modifier.size(15.dp),
                        )
                    },
                )
            }

            IconButton(
                onClick = {
                    muted = !muted
                    soundEngine.muted = muted
                },
                modifier = Modifier.size(36.dp).testTag("bagh_sound_toggle"),
            ) {
                Icon(
                    imageVector = if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = "Toggle game audio",
                    tint = Color(0xFFFDE68A),
                    modifier = Modifier.size(18.dp),
                )
            }

            if (isSoloOrHost && baseState.seq > 0L && gameStatus == "ACTIVE") {
                IconButton(
                    onClick = {
                        val reset = BaghChalEngine.createInitialState(
                            variant = baseState.variant,
                            p1Uid = p1Uid,
                            p1Name = p1Name,
                            p2Uid = p2Uid,
                            p2Name = p2Name,
                            addAiBot = baseState.p2IsBot,
                            tigerPlayerIndex = baseState.tigerPlayerIndex,
                        )
                        pushState(reset)
                    },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Reset board", tint = Color(0xFFFDE68A), modifier = Modifier.size(18.dp))
                }
            }
        }

        // 2. Asymmetric Strategy Status Cards
        val trappedCount = remember(baseState) { BaghChalEngine.trappedTigerCount(baseState) }
        val goatsOnBoard = remember(baseState) { baseState.board.count { it == 2 } }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val side1Active = baseState.turnSide == 1 && baseState.winnerSide == 0 && gameStatus == "ACTIVE"
            val side2Active = baseState.turnSide == 2 && baseState.winnerSide == 0 && gameStatus == "ACTIVE"

            StrategySideCard(
                title = if (baseState.variant == StrategyVariant.BAGH_CHAL) "🐅 बाघ (${baseState.nameForSide(1)})" else "🔴 रातो (${baseState.nameForSide(1)})",
                statText = if (baseState.variant == StrategyVariant.BAGH_CHAL) {
                    "खाएको: ${baseState.goatsCaptured}/5 • 🔒 थुनिएको: $trappedCount/4"
                } else {
                    if (baseState.side1InHand > 0) "हातमा: ${baseState.side1InHand}/3" else "३ लाइन लक्ष्य"
                },
                accent = Color(0xFFEF4444),
                highlight = Color(0xFFFCA5A5),
                isTurn = side1Active,
                modifier = Modifier.weight(1f),
            )

            StrategySideCard(
                title = if (baseState.variant == StrategyVariant.BAGH_CHAL) "🐐 बाख्रा (${baseState.nameForSide(2)})" else "🟡 सुनौलो (${baseState.nameForSide(2)})",
                statText = if (baseState.variant == StrategyVariant.BAGH_CHAL) {
                    if (baseState.goatsInHand > 0) "हातमा: ${baseState.goatsInHand}/20 • बोर्ड: $goatsOnBoard" else "चाल फेज • बाँकी: $goatsOnBoard"
                } else {
                    if (baseState.side2InHand > 0) "हातमा: ${baseState.side2InHand}/3" else "३ लाइन लक्ष्य"
                },
                accent = Color(0xFF10B981),
                highlight = Color(0xFFA7F3D0),
                isTurn = side2Active,
                modifier = Modifier.weight(1f),
            )
        }

        // 3. Nepali Commentary & Floating Reaction Pill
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

        // 4. 3D Sculpted Sal-Wood & Dhaka Strategy Board
        BaghChal3DBoard(
            state = baseState,
            cameraPreset = cameraPreset,
            selectedCell = selectedCell,
            placementTargets = placementTargets,
            legalMovesFromSelected = legalMovesFromSelected,
            movablePieceIndices = movablePieceIndices,
            hopAnim = hopAnim,
            captureBurstProgress = captureBurstAnim.value,
            canInteract = canHumanInteract,
            onNodeTapped = { tappedIdx ->
                if (!canHumanInteract) return@BaghChal3DBoard
                if (isPlacement) {
                    if (baseState.board[tappedIdx] == 0) {
                        executeMove(baseState, fromIdx = null, toIdx = tappedIdx)
                    }
                } else {
                    val destMove = legalMovesFromSelected.firstOrNull { it.toIdx == tappedIdx }
                    if (destMove != null && selectedCell != null) {
                        executeMove(baseState, fromIdx = selectedCell, toIdx = tappedIdx)
                    } else if (baseState.board[tappedIdx] == baseState.turnSide) {
                        selectedCell = if (selectedCell == tappedIdx) null else tappedIdx
                    } else {
                        selectedCell = null
                    }
                }
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )

        // 5. Quick Nepali Reaction Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            val myName = if (currentUserId == p1Uid) p1Name else (p2Name ?: "Player")
            listOf("👏 वाह!", "🐅 बाघ आयो!", "🐐 बच्यो!", "🔥 कडा!", "🧠 चाल!").forEach { reaction ->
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

        // 6. Strategy Helper Bar
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF291A13),
            modifier = Modifier.fillMaxWidth(),
        ) {
            val tipText = when {
                baseState.winnerSide != 0 -> if (baseState.variant == StrategyVariant.BAGH_CHAL) {
                    if (baseState.winnerSide == 1) "🏆 बाघले खेल जित्यो!" else "🏆 बाख्राले चारै बाघ थुनेर जित्यो!"
                } else {
                    "🏆 बुद्धि चाल खेल समाप्त!"
                }
                baseState.isBotSide(baseState.turnSide) -> "🤖 AI ले उत्तम चाल सोच्दैछ..."
                !canHumanInteract -> "⏳ विपक्षीको चालको प्रतीक्षा गर्दै..."
                isPlacement -> "💡 हरियो बिन्दुमा ट्याप गरी गोटी राख्नुहोस्"
                selectedCell == null -> "💡 सार्नको लागि आफ्नो गोटीमा ट्याप गर्नुहोस्"
                else -> "💡 हरियो = चाल • रातो गोलो = बाख्रा खाने झम्टाइ"
            }
            Text(
                text = tipText,
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFFFDE68A),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun StrategySideCard(
    title: String,
    statText: String,
    accent: Color,
    highlight: Color,
    isTurn: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isTurn) accent.copy(alpha = 0.26f) else Color(0xFF261913),
        modifier = modifier.border(
            width = if (isTurn) 1.5.dp else 1.dp,
            color = if (isTurn) highlight else Color(0xFF473024),
            shape = RoundedCornerShape(12.dp),
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(accent))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = statText,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFE7D5C0),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
