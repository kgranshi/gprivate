package com.example.ui.games.baghchal

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

enum class StrategyVariant(
    val id: String,
    val nepaliLabel: String,
    val shortLabel: String,
) {
    BAGH_CHAL("BAGH_CHAL", "बाघ चाल (5×5)", "बाघ चाल"),
    BUDDHI_CHAL("BUDDHI_CHAL", "बुद्धि चाल (3×3)", "बुद्धि चाल");

    companion object {
        fun fromId(raw: String?): StrategyVariant =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: BAGH_CHAL
    }
}

enum class BaghCameraPreset(val label: String, val tiltDegrees: Float, val yawDegrees: Float) {
    ISOMETRIC_3D("3D Tilt", 26f, -3f),
    DRAMATIC_3D("Deep 3D", 36f, -7f),
    TOP_DOWN("Top View", 0f, 0f),
}

data class BaghChalState(
    val variant: StrategyVariant = StrategyVariant.BAGH_CHAL,
    val board: List<Int> = initialBaghChalBoard(), // 0=Empty, 1=Tiger/Side1, 2=Goat/Side2
    val turnSide: Int = 2, // In Bagh Chal, Goat (2) moves first; in Buddhi Chal, Side 1 moves first
    val p1Uid: String = "",
    val p1Name: String = "Player 1",
    val p2Uid: String = "BOT_BAGH",
    val p2Name: String = "Bot बाघ",
    val p2IsBot: Boolean = true,
    val tigerPlayerIndex: Int = 2, // 1 = P1 plays Side1(Tiger/Red), 2 = P2 plays Side1(Tiger/Red)
    val goatsInHand: Int = 20, // Bagh Chal remaining placements (0..20)
    val goatsCaptured: Int = 0, // Bagh Chal eaten goats (0..5)
    val side1InHand: Int = 3, // Buddhi Chal remaining placements (0..3)
    val side2InHand: Int = 3, // Buddhi Chal remaining placements (0..3)
    val seq: Long = 0L,
    val lastFrom: Int = -1,
    val lastTo: Int = -1,
    val lastMovedSide: Int = 0,
    val lastCapturedAt: Int = -1,
    val winnerSide: Int = 0, // 0=none, 1=Tiger/Red, 2=Goat/Gold
    val msg: String = "बाख्राको पालो — खाली ठाउँमा गोटी राख्नुहोस्!",
    val emote: String = "",
    val emoteBy: String = "",
    val emoteSeq: Long = 0L,
) {
    fun uidForSide(side: Int): String {
        val p1Side = if (tigerPlayerIndex == 1) 1 else 2
        return if (side == p1Side) p1Uid else p2Uid
    }

    fun nameForSide(side: Int): String {
        val p1Side = if (tigerPlayerIndex == 1) 1 else 2
        return if (side == p1Side) p1Name else p2Name
    }

    fun isBotSide(side: Int): Boolean {
        val p1Side = if (tigerPlayerIndex == 1) 1 else 2
        return if (side == p1Side) false else p2IsBot
    }
}

fun initialBaghChalBoard(): List<Int> {
    val cells = MutableList(25) { 0 }
    // 4 Tigers at corners: (0,0)=0, (0,4)=4, (4,0)=20, (4,4)=24
    cells[0] = 1
    cells[4] = 1
    cells[20] = 1
    cells[24] = 1
    return cells
}

fun initialBuddhiChalBoard(): List<Int> = List(9) { 0 }

object BaghChalGraph {
    fun isAdjacentBaghChal(a: Int, b: Int): Boolean {
        if (a !in 0..24 || b !in 0..24 || a == b) return false
        val ar = a / 5
        val ac = a % 5
        val br = b / 5
        val bc = b % 5
        val dr = abs(ar - br)
        val dc = abs(ac - bc)
        if (dr > 1 || dc > 1) return false
        // Orthogonal always valid; diagonal only if BOTH endpoints have even (r + c)
        return (dr + dc == 1) || ((ar + ac) % 2 == 0 && (br + bc) % 2 == 0)
    }

    fun jumpTargetBaghChal(from: Int, over: Int): Int? {
        if (!isAdjacentBaghChal(from, over)) return null
        val fr = from / 5
        val fc = from % 5
        val or = over / 5
        val oc = over % 5
        val tr = or + (or - fr)
        val tc = oc + (oc - fc)
        if (tr !in 0..4 || tc !in 0..4) return null
        val to = tr * 5 + tc
        return if (isAdjacentBaghChal(over, to)) to else null
    }

    fun neighborsBaghChal(idx: Int): List<Int> =
        (0..24).filter { isAdjacentBaghChal(idx, it) }

    fun isAdjacentBuddhiChal(a: Int, b: Int): Boolean {
        if (a !in 0..8 || b !in 0..8 || a == b) return false
        val ar = a / 3
        val ac = a % 3
        val br = b / 3
        val bc = b % 3
        val dr = abs(ar - br)
        val dc = abs(ac - bc)
        if (dr > 1 || dc > 1) return false
        // Orthogonal always valid; diagonal only along the two main diagonals through center (4)
        return (dr + dc == 1) || (a == 4 || b == 4) && ((ar + ac) % 2 == 0 && (br + bc) % 2 == 0)
    }

    fun neighborsBuddhiChal(idx: Int): List<Int> =
        (0..8).filter { isAdjacentBuddhiChal(idx, it) }

    val BUDDHI_WIN_LINES = listOf(
        listOf(0, 1, 2),
        listOf(3, 4, 5),
        listOf(6, 7, 8),
        listOf(0, 3, 6),
        listOf(1, 4, 7),
        listOf(2, 5, 8),
        listOf(0, 4, 8),
        listOf(2, 4, 6),
    )
}

object BaghChalSerializer {
    fun toJson(state: BaghChalState): String {
        val obj = JSONObject()
        obj.put("v", 1)
        obj.put("var", state.variant.id)
        val bArr = JSONArray()
        state.board.forEach { bArr.put(it) }
        obj.put("b", bArr)
        obj.put("ts", state.turnSide)
        obj.put("p1u", state.p1Uid)
        obj.put("p1n", state.p1Name)
        obj.put("p2u", state.p2Uid)
        obj.put("p2n", state.p2Name)
        obj.put("bot", state.p2IsBot)
        obj.put("tpi", state.tigerPlayerIndex)
        obj.put("gh", state.goatsInHand)
        obj.put("gc", state.goatsCaptured)
        obj.put("s1h", state.side1InHand)
        obj.put("s2h", state.side2InHand)
        obj.put("seq", state.seq)
        obj.put("lf", state.lastFrom)
        obj.put("lt", state.lastTo)
        obj.put("lms", state.lastMovedSide)
        obj.put("lca", state.lastCapturedAt)
        obj.put("win", state.winnerSide)
        obj.put("msg", state.msg)
        obj.put("em", state.emote)
        obj.put("emb", state.emoteBy)
        obj.put("ems", state.emoteSeq)
        return obj.toString()
    }

    fun fromJson(raw: String?): BaghChalState? {
        if (raw.isNullOrBlank() || raw.trim() == "{}") return null
        return runCatching {
            val obj = JSONObject(raw)
            if (!obj.has("b")) return@runCatching null
            val variant = StrategyVariant.fromId(obj.optString("var", "BAGH_CHAL"))
            val expectedLen = if (variant == StrategyVariant.BAGH_CHAL) 25 else 9
            val arr = obj.getJSONArray("b")
            val board = (0 until expectedLen).map { idx ->
                if (idx < arr.length()) arr.optInt(idx, 0) else 0
            }
            BaghChalState(
                variant = variant,
                board = board,
                turnSide = obj.optInt("ts", 2).coerceIn(1, 2),
                p1Uid = obj.optString("p1u", ""),
                p1Name = obj.optString("p1n", "Player 1"),
                p2Uid = obj.optString("p2u", "BOT_BAGH"),
                p2Name = obj.optString("p2n", "Bot बाघ"),
                p2IsBot = obj.optBoolean("bot", false),
                tigerPlayerIndex = obj.optInt("tpi", 2).coerceIn(1, 2),
                goatsInHand = obj.optInt("gh", 20),
                goatsCaptured = obj.optInt("gc", 0),
                side1InHand = obj.optInt("s1h", 3),
                side2InHand = obj.optInt("s2h", 3),
                seq = obj.optLong("seq", 0L),
                lastFrom = obj.optInt("lf", -1),
                lastTo = obj.optInt("lt", -1),
                lastMovedSide = obj.optInt("lms", 0),
                lastCapturedAt = obj.optInt("lca", -1),
                winnerSide = obj.optInt("win", 0),
                msg = obj.optString("msg", ""),
                emote = obj.optString("em", ""),
                emoteBy = obj.optString("emb", ""),
                emoteSeq = obj.optLong("ems", 0L),
            )
        }.getOrNull()
    }
}
