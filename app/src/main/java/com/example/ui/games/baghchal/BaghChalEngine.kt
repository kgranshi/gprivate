package com.example.ui.games.baghchal

import kotlin.math.max
import kotlin.math.min

data class BaghChalMove(
    val fromIdx: Int?, // null for placement, non-null for board slide/jump
    val toIdx: Int,
    val capturedIdx: Int? = null,
)

data class BaghChalOutcome(
    val nextState: BaghChalState,
    val valid: Boolean,
    val captured: Boolean = false,
    val winnerUid: String? = null,
)

object BaghChalEngine {
    const val BOT_UID = "BOT_BAGH"

    fun createInitialState(
        variant: StrategyVariant = StrategyVariant.BAGH_CHAL,
        p1Uid: String,
        p1Name: String,
        p2Uid: String?,
        p2Name: String?,
        addAiBot: Boolean = p2Uid.isNullOrBlank(),
        tigerPlayerIndex: Int = 2,
    ): BaghChalState {
        val cleanP1Name = p1Name.ifBlank { "Player 1" }
        val useBot = addAiBot || p2Uid.isNullOrBlank()
        val resolvedP2Uid = if (useBot) BOT_UID else p2Uid.orEmpty()
        val resolvedP2Name = if (useBot) {
            if (variant == StrategyVariant.BAGH_CHAL) {
                if (tigerPlayerIndex == 2) "Bot बाघ" else "Bot बाख्रा"
            } else {
                "Bot गुरु"
            }
        } else {
            p2Name?.ifBlank { "Player 2" } ?: "Player 2"
        }

        val initialTurn = if (variant == StrategyVariant.BAGH_CHAL) 2 else 1
        val initialMsg = if (variant == StrategyVariant.BAGH_CHAL) {
            val starterName = if (tigerPlayerIndex == 1) resolvedP2Name else cleanP1Name
            "बाख्राको पालो ($starterName) — खाली ठाउँमा गोटी राख्नुहोस्!"
        } else {
            val starterName = if (tigerPlayerIndex == 1) cleanP1Name else resolvedP2Name
            "बुद्धि चाल: $starterName को पालो — १ गोटी राख्नुहोस्!"
        }

        return BaghChalState(
            variant = variant,
            board = if (variant == StrategyVariant.BAGH_CHAL) initialBaghChalBoard() else initialBuddhiChalBoard(),
            turnSide = initialTurn,
            p1Uid = p1Uid,
            p1Name = cleanP1Name,
            p2Uid = resolvedP2Uid,
            p2Name = resolvedP2Name,
            p2IsBot = useBot,
            tigerPlayerIndex = tigerPlayerIndex.coerceIn(1, 2),
            goatsInHand = 20,
            goatsCaptured = 0,
            side1InHand = 3,
            side2InHand = 3,
            seq = 0L,
            winnerSide = 0,
            msg = initialMsg,
        )
    }

    fun isPlacementPhase(state: BaghChalState, side: Int = state.turnSide): Boolean = when (state.variant) {
        StrategyVariant.BAGH_CHAL -> side == 2 && state.goatsInHand > 0
        StrategyVariant.BUDDHI_CHAL -> if (side == 1) state.side1InHand > 0 else state.side2InHand > 0
    }

    fun legalPlacementCells(state: BaghChalState): List<Int> {
        if (state.winnerSide != 0 || !isPlacementPhase(state)) return emptyList()
        return state.board.indices.filter { state.board[it] == 0 }
    }

    fun legalDestinations(state: BaghChalState, fromIdx: Int): List<BaghChalMove> {
        if (state.winnerSide != 0) return emptyList()
        if (fromIdx !in state.board.indices) return emptyList()
        val side = state.turnSide
        if (state.board[fromIdx] != side) return emptyList()
        if (isPlacementPhase(state, side)) return emptyList()

        return when (state.variant) {
            StrategyVariant.BUDDHI_CHAL -> {
                BaghChalGraph.neighborsBuddhiChal(fromIdx)
                    .filter { state.board[it] == 0 }
                    .map { BaghChalMove(fromIdx = fromIdx, toIdx = it) }
            }
            StrategyVariant.BAGH_CHAL -> {
                val slides = BaghChalGraph.neighborsBaghChal(fromIdx)
                    .filter { state.board[it] == 0 }
                    .map { BaghChalMove(fromIdx = fromIdx, toIdx = it) }
                if (side == 1) {
                    val jumps = BaghChalGraph.neighborsBaghChal(fromIdx).mapNotNull { over ->
                        if (state.board[over] != 2) return@mapNotNull null
                        val land = BaghChalGraph.jumpTargetBaghChal(fromIdx, over) ?: return@mapNotNull null
                        if (state.board[land] == 0) {
                            BaghChalMove(fromIdx = fromIdx, toIdx = land, capturedIdx = over)
                        } else null
                    }
                    jumps + slides
                } else {
                    slides
                }
            }
        }
    }

    fun allLegalMoves(state: BaghChalState, side: Int = state.turnSide): List<BaghChalMove> {
        if (state.winnerSide != 0) return emptyList()
        val scoped = if (state.turnSide == side) state else state.copy(turnSide = side)
        if (isPlacementPhase(scoped, side)) {
            return scoped.board.indices
                .filter { scoped.board[it] == 0 }
                .map { BaghChalMove(fromIdx = null, toIdx = it) }
        }
        val moves = mutableListOf<BaghChalMove>()
        for (idx in scoped.board.indices) {
            if (scoped.board[idx] == side) {
                moves.addAll(legalDestinations(scoped, idx))
            }
        }
        return moves
    }

    fun trappedTigerCount(state: BaghChalState): Int {
        if (state.variant != StrategyVariant.BAGH_CHAL) return 0
        val tigerView = state.copy(turnSide = 1, winnerSide = 0)
        var trapped = 0
        for (idx in state.board.indices) {
            if (state.board[idx] == 1 && legalDestinations(tigerView, idx).isEmpty()) {
                trapped++
            }
        }
        return trapped
    }

    fun applyAction(state: BaghChalState, fromIdx: Int?, toIdx: Int): BaghChalOutcome {
        if (state.winnerSide != 0) return BaghChalOutcome(state, valid = false)
        if (toIdx !in state.board.indices) return BaghChalOutcome(state, valid = false)

        val move = if (fromIdx == null) {
            if (!isPlacementPhase(state) || state.board[toIdx] != 0) {
                return BaghChalOutcome(state, valid = false)
            }
            BaghChalMove(fromIdx = null, toIdx = toIdx)
        } else {
            legalDestinations(state, fromIdx).firstOrNull { it.toIdx == toIdx }
                ?: return BaghChalOutcome(state, valid = false)
        }

        val updatedBoard = state.board.toMutableList()
        val actingSide = state.turnSide
        var nextGoatsInHand = state.goatsInHand
        var nextGoatsCaptured = state.goatsCaptured
        var nextS1Hand = state.side1InHand
        var nextS2Hand = state.side2InHand

        if (move.fromIdx == null) {
            updatedBoard[move.toIdx] = actingSide
            when (state.variant) {
                StrategyVariant.BAGH_CHAL -> if (actingSide == 2) nextGoatsInHand = (nextGoatsInHand - 1).coerceAtLeast(0)
                StrategyVariant.BUDDHI_CHAL -> if (actingSide == 1) {
                    nextS1Hand = (nextS1Hand - 1).coerceAtLeast(0)
                } else {
                    nextS2Hand = (nextS2Hand - 1).coerceAtLeast(0)
                }
            }
        } else {
            updatedBoard[move.fromIdx] = 0
            updatedBoard[move.toIdx] = actingSide
            if (move.capturedIdx != null) {
                updatedBoard[move.capturedIdx] = 0
                nextGoatsCaptured++
            }
        }

        val otherSide = if (actingSide == 1) 2 else 1
        var winnerSide = 0

        if (state.variant == StrategyVariant.BAGH_CHAL) {
            if (nextGoatsCaptured >= 5) {
                winnerSide = 1
            } else {
                val probeNext = state.copy(
                    board = updatedBoard,
                    turnSide = otherSide,
                    goatsInHand = nextGoatsInHand,
                    goatsCaptured = nextGoatsCaptured,
                    winnerSide = 0,
                )
                if (allLegalMoves(probeNext, otherSide).isEmpty()) {
                    winnerSide = actingSide
                }
            }
        } else {
            val hasLine = BaghChalGraph.BUDDHI_WIN_LINES.any { line ->
                line.all { updatedBoard[it] == actingSide }
            }
            if (hasLine) {
                winnerSide = actingSide
            } else {
                val probeNext = state.copy(
                    board = updatedBoard,
                    turnSide = otherSide,
                    side1InHand = nextS1Hand,
                    side2InHand = nextS2Hand,
                    winnerSide = 0,
                )
                if (allLegalMoves(probeNext, otherSide).isEmpty()) {
                    winnerSide = actingSide
                }
            }
        }

        val nextTurnSide = if (winnerSide != 0) actingSide else otherSide
        val nextName = state.nameForSide(nextTurnSide)
        val actorName = state.nameForSide(actingSide)
        val msg = when {
            winnerSide != 0 -> when (state.variant) {
                StrategyVariant.BAGH_CHAL -> if (winnerSide == 1) {
                    "🐅 बाघको विजय! $actorName ले ५ बाख्रा सिकार गर्‍यो!"
                } else {
                    "🐐 बाख्राको विजय! $actorName ले चारै बाघ थुन्यो!"
                }
                StrategyVariant.BUDDHI_CHAL -> "🏆 बुद्धि चाल विजय! $actorName ले ३ सिधा लाइन मिलायो!"
            }
            move.capturedIdx != null ->
                "💥 बाघले बाख्रा खायो ($nextGoatsCaptured/5)! अब $nextName को पालो"
            state.variant == StrategyVariant.BAGH_CHAL && nextTurnSide == 1 ->
                "🐅 बाघको पालो ($nextName) — चाल वा झम्टाइ गर्नुहोस्"
            state.variant == StrategyVariant.BAGH_CHAL && nextGoatsInHand > 0 ->
                "🐐 बाख्रा राख्नुहोस् ($nextName • बाँकी $nextGoatsInHand)"
            state.variant == StrategyVariant.BAGH_CHAL ->
                "🐐 बाख्रा सार्नुहोस् ($nextName) — बाघको बाटो छेक्नुहोस्"
            else ->
                if (isPlacementPhase(
                        state.copy(
                            board = updatedBoard,
                            turnSide = nextTurnSide,
                            side1InHand = nextS1Hand,
                            side2InHand = nextS2Hand,
                        ),
                        nextTurnSide,
                    )
                ) {
                    "बुद्धि चाल: $nextName गोटी राख्नुहोस्"
                } else {
                    "बुद्धि चाल: $nextName गोटी सार्नुहोस्"
                }
        }

        val nextState = state.copy(
            board = updatedBoard,
            turnSide = nextTurnSide,
            goatsInHand = nextGoatsInHand,
            goatsCaptured = nextGoatsCaptured,
            side1InHand = nextS1Hand,
            side2InHand = nextS2Hand,
            seq = state.seq + 1L,
            lastFrom = move.fromIdx ?: -1,
            lastTo = move.toIdx,
            lastMovedSide = actingSide,
            lastCapturedAt = move.capturedIdx ?: -1,
            winnerSide = winnerSide,
            msg = msg,
        )

        val winnerUid = if (winnerSide != 0) state.uidForSide(winnerSide) else null
        return BaghChalOutcome(
            nextState = nextState,
            valid = true,
            captured = move.capturedIdx != null,
            winnerUid = winnerUid,
        )
    }

    fun resolveFirestoreTurnUid(state: BaghChalState, hostUid: String, p2Uid: String?): String {
        if (state.winnerSide != 0) return ""
        if (state.isBotSide(state.turnSide)) return hostUid
        val uid = state.uidForSide(state.turnSide)
        if (uid.isBlank() || uid == BOT_UID) return hostUid
        return if (p2Uid.isNullOrBlank()) hostUid else uid
    }

    fun chooseBestAiMove(state: BaghChalState): BaghChalMove? {
        val legal = allLegalMoves(state, state.turnSide)
        if (legal.isEmpty()) return null
        return when (state.variant) {
            StrategyVariant.BUDDHI_CHAL -> chooseBuddhiMove(state, legal)
            StrategyVariant.BAGH_CHAL -> if (state.turnSide == 1) {
                chooseBaghTigerMove(state, legal)
            } else {
                chooseBaghGoatMove(state, legal)
            }
        }
    }

    private fun chooseBaghTigerMove(state: BaghChalState, legal: List<BaghChalMove>): BaghChalMove {
        var bestMove = legal.first()
        var bestScore = Int.MIN_VALUE

        for (move in legal) {
            val out = applyAction(state, move.fromIdx, move.toIdx)
            if (!out.valid) continue
            val s1 = out.nextState
            if (s1.winnerSide == 1) return move

            // 1-ply opponent reply lookahead: sample highest-impact goat responses
            val goatReplies = allLegalMoves(s1, 2)
            val evaluatedScore = if (s1.winnerSide == 2) {
                -90_000
            } else if (goatReplies.isEmpty()) {
                90_000
            } else {
                // Assume Goat tries to trap tigers / block captures (sample top heuristic replies for speed)
                val rankedReplies = goatReplies.sortedBy { gMove ->
                    val afterG = applyAction(s1, gMove.fromIdx, gMove.toIdx).nextState
                    evaluateBaghBoardForTiger(afterG)
                }.take(8)
                var worstTigerScore = Int.MAX_VALUE
                for (gMove in rankedReplies) {
                    val afterG = applyAction(s1, gMove.fromIdx, gMove.toIdx).nextState
                    val sc = evaluateBaghBoardForTiger(afterG)
                    if (sc < worstTigerScore) worstTigerScore = sc
                }
                worstTigerScore + (if (move.capturedIdx != null) 250 else 0)
            }

            if (evaluatedScore > bestScore) {
                bestScore = evaluatedScore
                bestMove = move
            }
        }
        return bestMove
    }

    private fun chooseBaghGoatMove(state: BaghChalState, legal: List<BaghChalMove>): BaghChalMove {
        var bestMove = legal.first()
        var bestScore = Int.MIN_VALUE

        // Deduplicate symmetrical early placements to keep branching crisp & instant
        val candidateMoves = if (isPlacementPhase(state, 2) && legal.size > 14) {
            legal.sortedByDescending { cellHeuristicForGoat(state, it.toIdx) }.take(14)
        } else {
            legal
        }

        for (move in candidateMoves) {
            val out = applyAction(state, move.fromIdx, move.toIdx)
            if (!out.valid) continue
            val s1 = out.nextState
            if (s1.winnerSide == 2) return move

            // Evaluate Tiger's strongest reply
            val tigerReplies = allLegalMoves(s1, 1)
            var worstForGoat = Int.MAX_VALUE
            for (tMove in tigerReplies) {
                val afterT = applyAction(s1, tMove.fromIdx, tMove.toIdx).nextState
                val score = -evaluateBaghBoardForTiger(afterT)
                if (score < worstForGoat) worstForGoat = score
            }
            if (tigerReplies.isEmpty()) worstForGoat = 100_000

            val positionalBonus = cellHeuristicForGoat(state, move.toIdx)
            val total = worstForGoat + positionalBonus
            if (total > bestScore) {
                bestScore = total
                bestMove = move
            }
        }
        return bestMove
    }

    private fun cellHeuristicForGoat(state: BaghChalState, idx: Int): Int {
        val r = idx / 5
        val c = idx % 5
        var score = 0
        // Prefer safe edges & corners during early placement so tigers can't jump from behind
        val onRim = (r == 0 || r == 4 || c == 0 || c == 4)
        if (state.goatsInHand > 8 && onRim) score += 28
        if ((r + c) % 2 == 0) score += 10
        // Adjacent friendly goat gives mutual protection
        val adjGoats = BaghChalGraph.neighborsBaghChal(idx).count { state.board[it] == 2 }
        score += adjGoats * 14
        return score
    }

    private fun evaluateBaghBoardForTiger(state: BaghChalState): Int {
        if (state.winnerSide == 1) return 100_000
        if (state.winnerSide == 2) return -100_000

        var score = state.goatsCaptured * 3_500
        val tigerView = state.copy(turnSide = 1, winnerSide = 0)
        var totalTigerMoves = 0
        var immediateJumps = 0
        var trapped = 0

        for (idx in state.board.indices) {
            if (state.board[idx] == 1) {
                val moves = legalDestinations(tigerView, idx)
                if (moves.isEmpty()) {
                    trapped++
                } else {
                    totalTigerMoves += moves.size
                    immediateJumps += moves.count { it.capturedIdx != null }
                }
                val r = idx / 5
                val c = idx % 5
                if ((r + c) % 2 == 0) score += 18
                if (r in 1..3 && c in 1..3) score += 24
            }
        }

        score += totalTigerMoves * 85
        score += immediateJumps * 420
        score -= trapped * 1_100
        return score
    }

    private fun chooseBuddhiMove(state: BaghChalState, legal: List<BaghChalMove>): BaghChalMove {
        val aiSide = state.turnSide
        var bestMove = legal.first()
        var bestVal = Int.MIN_VALUE

        for (move in legal) {
            val out = applyAction(state, move.fromIdx, move.toIdx)
            if (!out.valid) continue
            if (out.nextState.winnerSide == aiSide) return move
            val score = minimaxBuddhi(out.nextState, depth = 3, maximizing = false, aiSide = aiSide, alpha = Int.MIN_VALUE, beta = Int.MAX_VALUE)
            val centerTieBreak = if (move.toIdx == 4) 1 else 0
            if (score + centerTieBreak > bestVal) {
                bestVal = score + centerTieBreak
                bestMove = move
            }
        }
        return bestMove
    }

    private fun minimaxBuddhi(
        state: BaghChalState,
        depth: Int,
        maximizing: Boolean,
        aiSide: Int,
        alpha: Int,
        beta: Int,
    ): Int {
        val oppSide = if (aiSide == 1) 2 else 1
        if (state.winnerSide == aiSide) return 10_000 + depth * 50
        if (state.winnerSide == oppSide) return -10_000 - depth * 50
        if (depth <= 0) return evaluateBuddhi(state, aiSide)

        val moves = allLegalMoves(state, state.turnSide)
        if (moves.isEmpty()) {
            return if (state.turnSide == aiSide) -9_000 else 9_000
        }

        var a = alpha
        var b = beta
        if (maximizing) {
            var value = Int.MIN_VALUE
            for (m in moves) {
                val child = applyAction(state, m.fromIdx, m.toIdx).nextState
                value = max(value, minimaxBuddhi(child, depth - 1, false, aiSide, a, b))
                a = max(a, value)
                if (a >= b) break
            }
            return value
        } else {
            var value = Int.MAX_VALUE
            for (m in moves) {
                val child = applyAction(state, m.fromIdx, m.toIdx).nextState
                value = min(value, minimaxBuddhi(child, depth - 1, true, aiSide, a, b))
                b = min(b, value)
                if (a >= b) break
            }
            return value
        }
    }

    private fun evaluateBuddhi(state: BaghChalState, aiSide: Int): Int {
        val oppSide = if (aiSide == 1) 2 else 1
        var score = 0
        if (state.board[4] == aiSide) score += 35
        else if (state.board[4] == oppSide) score -= 35

        for (line in BaghChalGraph.BUDDHI_WIN_LINES) {
            val aiCount = line.count { state.board[it] == aiSide }
            val oppCount = line.count { state.board[it] == oppSide }
            if (oppCount == 0 && aiCount == 2) score += 80
            if (aiCount == 0 && oppCount == 2) score -= 85
        }
        return score
    }
}
