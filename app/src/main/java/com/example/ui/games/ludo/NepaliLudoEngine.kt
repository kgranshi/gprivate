package com.example.ui.games.ludo

import com.example.ui.games.ludo.NepaliLudoBoard.SAFE_OUTER_INDICES
import com.example.ui.games.ludo.NepaliLudoBoard.globalOuterIndex
import com.example.ui.games.ludo.NepaliLudoBoard.nepaliDiceWord
import com.example.ui.games.ludo.NepaliLudoBoard.tokenCellCenter

data class LudoMoveOutcome(
    val nextState: NepaliLudoState,
    val captured: Boolean,
    val reachedHome: Boolean,
    val winnerUid: String?,
)

object NepaliLudoEngine {
    private val BOT_NAMES = listOf("Bot हिमाल", "Bot सगरमाथा", "Bot लालीगुराँस", "Bot मकालु")

    fun createInitialState(
        participants: List<LudoParticipant>,
        ruleMode: LudoRuleMode = LudoRuleMode.CLASSIC,
        addAiBots: Boolean = participants.size <= 1,
        fourCornerMode: Boolean = participants.size >= 3 || (addAiBots && participants.size >= 2),
    ): NepaliLudoState {
        val cleanHumans = participants.distinctBy { it.uid }.take(4)
        val initialTokens = if (ruleMode == LudoRuleMode.FAST_BLITZ) {
            listOf(0, -1, -1, -1)
        } else {
            listOf(-1, -1, -1, -1)
        }

        val seats = MutableList(4) { LudoSeatState(seatIdx = it) }

        if (cleanHumans.size <= 2 && !fourCornerMode) {
            // Classic 1v1 diagonal corners: Seat 0 (Red BL) vs Seat 2 (Yellow TR)
            val p1 = cleanHumans.getOrNull(0) ?: LudoParticipant("local_p1", "Player 1")
            seats[0] = LudoSeatState(
                seatIdx = 0,
                active = true,
                isBot = false,
                uid = p1.uid,
                name = p1.name.ifBlank { "Player 1" },
                tokens = initialTokens,
            )
            val p2 = cleanHumans.getOrNull(1)
            if (p2 != null) {
                seats[2] = LudoSeatState(
                    seatIdx = 2,
                    active = true,
                    isBot = false,
                    uid = p2.uid,
                    name = p2.name.ifBlank { "Player 2" },
                    tokens = initialTokens,
                )
            } else if (addAiBots) {
                seats[2] = LudoSeatState(
                    seatIdx = 2,
                    active = true,
                    isBot = true,
                    uid = "BOT_2",
                    name = BOT_NAMES[0],
                    tokens = initialTokens,
                )
            }
        } else {
            // 4-Corner Arena: order corners clockwise 0 -> 1 -> 2 -> 3
            val cornerOrder = when (cleanHumans.size) {
                2 -> listOf(0, 2, 1, 3)
                else -> listOf(0, 1, 2, 3)
            }
            cleanHumans.forEachIndexed { idx, human ->
                val seatIdx = cornerOrder[idx]
                seats[seatIdx] = LudoSeatState(
                    seatIdx = seatIdx,
                    active = true,
                    isBot = false,
                    uid = human.uid,
                    name = human.name.ifBlank { "Player ${idx + 1}" },
                    tokens = initialTokens,
                )
            }
            if (addAiBots) {
                var botCounter = 0
                cornerOrder.forEach { seatIdx ->
                    if (!seats[seatIdx].active) {
                        seats[seatIdx] = LudoSeatState(
                            seatIdx = seatIdx,
                            active = true,
                            isBot = true,
                            uid = "BOT_$seatIdx",
                            name = BOT_NAMES[botCounter % BOT_NAMES.size],
                            tokens = initialTokens,
                        )
                        botCounter++
                    }
                }
            }
        }

        val firstSeat = seats.firstOrNull { it.active }?.seatIdx ?: 0
        val firstName = seats[firstSeat].name
        return NepaliLudoState(
            ruleMode = ruleMode,
            fourCornerMode = fourCornerMode || seats.count { it.active } > 2,
            seats = seats,
            turnSeat = firstSeat,
            dice = null,
            rolled = false,
            sixStreak = 0,
            seq = 0L,
            msg = "$firstName को पालो — पासा फाल्नुहोस्!",
        )
    }

    fun legalTokens(state: NepaliLudoState, seatIdx: Int, dice: Int): List<Int> {
        val seat = state.seats.getOrNull(seatIdx) ?: return emptyList()
        if (!seat.active || seat.hasWon()) return emptyList()
        val cutRequiredToEnterHome = state.ruleMode == LudoRuleMode.NEPALI_PRO && seat.cuts < 1

        val result = mutableListOf<Int>()
        for (i in 0 until 4) {
            val pos = seat.tokens[i]
            if (pos >= 56) continue
            if (pos < 0) {
                if (dice == 6) result.add(i)
            } else {
                val target = pos + dice
                if (target > 56) continue
                if (cutRequiredToEnterHome && target > 50) continue
                result.add(i)
            }
        }
        return result
    }

    fun nextActiveSeat(state: NepaliLudoState, fromSeat: Int): Int {
        for (offset in 1..4) {
            val candidate = (fromSeat + offset) % 4
            val s = state.seats[candidate]
            if (s.active && !s.hasWon()) return candidate
        }
        return fromSeat
    }

    fun applyRoll(state: NepaliLudoState, rolledDice: Int): NepaliLudoState {
        if (state.rolled || rolledDice !in 1..6) return state
        val seat = state.seats[state.turnSeat]
        val house = LudoHouseColor.forSeat(seat.seatIdx)
        val newStreak = if (rolledDice == 6) state.sixStreak + 1 else 0

        if (newStreak >= 3) {
            val nextSeat = nextActiveSeat(state, state.turnSeat)
            val nextName = state.seats[nextSeat].name
            return state.copy(
                dice = rolledDice,
                rolled = false,
                sixStreak = 0,
                turnSeat = nextSeat,
                seq = state.seq + 1L,
                lastCut = false,
                msg = "तीन छक्का रद्द! अब $nextName को पालो।",
            )
        }

        val moves = legalTokens(state, state.turnSeat, rolledDice)
        if (moves.isEmpty()) {
            val nextSeat = nextActiveSeat(state, state.turnSeat)
            val nextName = state.seats[nextSeat].name
            val blockedByCutRule = state.ruleMode == LudoRuleMode.NEPALI_PRO &&
                seat.cuts < 1 &&
                seat.tokens.any { it in 45..50 && it + rolledDice > 50 }
            val extraHint = if (blockedByCutRule) " (काट्न बाँकी!)" else ""
            return state.copy(
                dice = rolledDice,
                rolled = false,
                sixStreak = 0,
                turnSeat = nextSeat,
                seq = state.seq + 1L,
                lastCut = false,
                msg = "${seat.name}: ${nepaliDiceWord(rolledDice)} — चल्ने ठाउँ छैन$extraHint। $nextName को पालो!",
            )
        }

        return state.copy(
            dice = rolledDice,
            rolled = true,
            sixStreak = newStreak,
            lastCut = false,
            msg = "${seat.name} ले ${nepaliDiceWord(rolledDice)} हान्यो! (${house.nepaliName}) गोटी छान्नुहोस्",
        )
    }

    fun applyMove(state: NepaliLudoState, tokenIdx: Int): LudoMoveOutcome {
        val dice = state.dice ?: return LudoMoveOutcome(state, captured = false, reachedHome = false, winnerUid = null)
        val legal = legalTokens(state, state.turnSeat, dice)
        if (tokenIdx !in legal) {
            return LudoMoveOutcome(state, captured = false, reachedHome = false, winnerUid = null)
        }

        val updatedSeats = state.seats.toMutableList()
        val mover = updatedSeats[state.turnSeat]
        val fromPos = mover.tokens[tokenIdx]
        val toPos = if (fromPos < 0) 0 else fromPos + dice

        val newTokens = mover.tokens.toMutableList()
        newTokens[tokenIdx] = toPos
        var moverCuts = mover.cuts

        // Check capture on non-safe outer cells
        var capturedAny = false
        var cutRow = -1f
        var cutCol = -1f
        val landingOuter = globalOuterIndex(mover.seatIdx, toPos)
        if (landingOuter >= 0 && landingOuter !in SAFE_OUTER_INDICES) {
            for (otherSeatIdx in 0 until 4) {
                if (otherSeatIdx == mover.seatIdx) continue
                val opp = updatedSeats[otherSeatIdx]
                if (!opp.active) continue
                val oppTokens = opp.tokens.toMutableList()
                var oppChanged = false
                for (j in 0 until 4) {
                    if (globalOuterIndex(otherSeatIdx, oppTokens[j]) == landingOuter) {
                        oppTokens[j] = -1
                        oppChanged = true
                        capturedAny = true
                        moverCuts++
                    }
                }
                if (oppChanged) {
                    updatedSeats[otherSeatIdx] = opp.copy(tokens = oppTokens)
                    val (r, c) = tokenCellCenter(mover.seatIdx, tokenIdx, toPos)
                    cutRow = r
                    cutCol = c
                }
            }
        }

        val movedSeat = mover.copy(tokens = newTokens, cuts = moverCuts)
        updatedSeats[mover.seatIdx] = movedSeat

        val reachedHome = (toPos == 56)
        val updatedFinishOrder = if (movedSeat.hasWon() && mover.seatIdx !in state.finishOrder) {
            state.finishOrder + mover.seatIdx
        } else {
            state.finishOrder
        }

        val remainingUnfinished = updatedSeats.count { it.active && !it.hasWon() }
        val activeTotal = updatedSeats.count { it.active }
        val matchFinished = if (activeTotal <= 2) {
            updatedFinishOrder.isNotEmpty()
        } else {
            remainingUnfinished <= 1 && updatedFinishOrder.isNotEmpty()
        }

        val winnerSeatIdx = updatedFinishOrder.firstOrNull()
        val winnerUid = if (matchFinished && winnerSeatIdx != null) {
            updatedSeats[winnerSeatIdx].uid
        } else null

        if (matchFinished && winnerSeatIdx != null) {
            val winnerName = updatedSeats[winnerSeatIdx].name
            val finalState = state.copy(
                seats = updatedSeats,
                rolled = false,
                sixStreak = 0,
                seq = state.seq + 1L,
                lastMoveSeat = mover.seatIdx,
                lastMoveToken = tokenIdx,
                lastMoveFrom = fromPos,
                lastMoveTo = toPos,
                lastCut = capturedAny,
                lastCutRow = cutRow,
                lastCutCol = cutCol,
                finishOrder = updatedFinishOrder,
                msg = "🏆 $winnerName ले 3D नेपाली लुडो जित्यो!",
            )
            return LudoMoveOutcome(
                nextState = finalState,
                captured = capturedAny,
                reachedHome = reachedHome,
                winnerUid = winnerUid,
            )
        }

        val bonusRoll = !movedSeat.hasWon() && (dice == 6 || capturedAny || reachedHome)
        val nextSeat = if (bonusRoll) mover.seatIdx else nextActiveSeat(
            state.copy(seats = updatedSeats),
            mover.seatIdx,
        )
        val nextName = updatedSeats[nextSeat].name

        val nextMsg = when {
            capturedAny -> "💥 ${mover.name} ले गोटी काट्यो! बोनस पालो!"
            reachedHome -> "✨ ${mover.name} को गोटी घर पुग्यो! बोनस पालो!"
            dice == 6 && bonusRoll -> "🎲 ${mover.name} को छक्का! फेरि पासा फाल्नुहोस्!"
            else -> "$nextName को पालो — पासा फाल्नुहोस्!"
        }

        val nextState = state.copy(
            seats = updatedSeats,
            turnSeat = nextSeat,
            rolled = false,
            sixStreak = if (bonusRoll && dice == 6) state.sixStreak else 0,
            seq = state.seq + 1L,
            lastMoveSeat = mover.seatIdx,
            lastMoveToken = tokenIdx,
            lastMoveFrom = fromPos,
            lastMoveTo = toPos,
            lastCut = capturedAny,
            lastCutRow = cutRow,
            lastCutCol = cutCol,
            finishOrder = updatedFinishOrder,
            msg = nextMsg,
        )

        return LudoMoveOutcome(
            nextState = nextState,
            captured = capturedAny,
            reachedHome = reachedHome,
            winnerUid = null,
        )
    }

    fun chooseBestAiToken(state: NepaliLudoState, seatIdx: Int, dice: Int): Int {
        val legal = legalTokens(state, seatIdx, dice)
        if (legal.size <= 1) return legal.firstOrNull() ?: 0

        val seat = state.seats[seatIdx]
        var bestToken = legal.first()
        var bestScore = Int.MIN_VALUE

        for (tok in legal) {
            val cur = seat.tokens[tok]
            val target = if (cur < 0) 0 else cur + dice
            var score = 0

            // 1. Exact goal entry
            if (target == 56) score += 140

            // 2. Capture opponent on target square
            val targetOuter = globalOuterIndex(seatIdx, target)
            if (targetOuter >= 0 && targetOuter !in SAFE_OUTER_INDICES) {
                val hits = state.seats.count { opp ->
                    opp.seatIdx != seatIdx && opp.active && opp.tokens.any {
                        globalOuterIndex(opp.seatIdx, it) == targetOuter
                    }
                }
                if (hits > 0) score += 115 * hits
            }

            // 3. Bring token out from Yard on 6
            if (cur < 0) score += 55

            // 4. Land on Safe Star
            if (targetOuter in SAFE_OUTER_INDICES) score += 38

            // 5. Escape danger if currently exposed and opponent within 1..6 steps behind
            val curOuter = globalOuterIndex(seatIdx, cur)
            if (curOuter >= 0 && curOuter !in SAFE_OUTER_INDICES) {
                val underThreat = state.seats.any { opp ->
                    opp.seatIdx != seatIdx && opp.active && opp.tokens.any { oppPos ->
                        val oppOuter = globalOuterIndex(opp.seatIdx, oppPos)
                        if (oppOuter < 0) false else {
                            val diff = (curOuter - oppOuter + 52) % 52
                            diff in 1..6
                        }
                    }
                }
                if (underThreat) score += 45
            }

            // 6. Avoid stepping directly in front of opponent unless landing on safe star
            if (targetOuter >= 0 && targetOuter !in SAFE_OUTER_INDICES) {
                val dangerAtTarget = state.seats.any { opp ->
                    opp.seatIdx != seatIdx && opp.active && opp.tokens.any { oppPos ->
                        val oppOuter = globalOuterIndex(opp.seatIdx, oppPos)
                        if (oppOuter < 0) false else {
                            val diff = (targetOuter - oppOuter + 52) % 52
                            diff in 1..6
                        }
                    }
                }
                if (dangerAtTarget) score -= 22
            }

            // 7. Prefer safe home stretch entry and steady lead progression
            if (target in 51..55 && cur <= 50) score += 50
            score += target

            if (score > bestScore) {
                bestScore = score
                bestToken = tok
            }
        }
        return bestToken
    }

    fun computeStepPath(seatIdx: Int, tokenIdx: Int, fromPos: Int, toPos: Int): List<Pair<Float, Float>> {
        if (fromPos < 0 && toPos == 0) {
            return listOf(
                tokenCellCenter(seatIdx, tokenIdx, -1),
                tokenCellCenter(seatIdx, tokenIdx, 0),
            )
        }
        if (fromPos < 0 || toPos <= fromPos) {
            return listOf(tokenCellCenter(seatIdx, tokenIdx, toPos))
        }
        return (fromPos..toPos).map { pos ->
            tokenCellCenter(seatIdx, tokenIdx, pos)
        }
    }

    fun resolveFirestoreTurnUid(
        state: NepaliLudoState,
        hostUid: String,
        humanMemberUids: Set<String>,
    ): String {
        val activeSeat = state.seats.getOrNull(state.turnSeat)
        return when {
            activeSeat == null || !activeSeat.active -> hostUid
            activeSeat.isBot -> hostUid
            activeSeat.uid in humanMemberUids -> activeSeat.uid
            else -> hostUid
        }
    }
}
