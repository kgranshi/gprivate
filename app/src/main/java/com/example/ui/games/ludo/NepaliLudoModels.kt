package com.example.ui.games.ludo

import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

enum class LudoRuleMode(
    val id: String,
    val shortLabel: String,
    val nepaliLabel: String,
    val description: String,
) {
    CLASSIC(
        id = "CLASSIC",
        shortLabel = "Classic",
        nepaliLabel = "साधारण",
        description = "Roll 6 to unlock, star squares safe, bonus on 6/cut/home.",
    ),
    FAST_BLITZ(
        id = "FAST",
        shortLabel = "Fast 3D",
        nepaliLabel = "छिटो",
        description = "Starts with 1 token already out on your star square!",
    ),
    NEPALI_PRO(
        id = "NEPALI_PRO",
        shortLabel = "Pro काट्ने",
        nepaliLabel = "नेपाली प्रो",
        description = "Must cut at least 1 opponent token before entering Home path!",
    );

    companion object {
        fun fromId(id: String?): LudoRuleMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: CLASSIC
    }
}

enum class LudoCameraPreset(val label: String, val tiltDegrees: Float, val yawDegrees: Float) {
    ISOMETRIC_3D("3D Tilt", 25f, -3f),
    DRAMATIC_3D("Deep 3D", 35f, -7f),
    TOP_DOWN("Top View", 0f, 0f),
}

enum class LudoHouseColor(
    val seatIdx: Int,
    val nepaliName: String,
    val englishName: String,
    val startOuterIdx: Int,
    val primary: Color,
    val darkShadow: Color,
    val highlight: Color,
    val softTint: Color,
) {
    RED(
        seatIdx = 0,
        nepaliName = "रातो",
        englishName = "Red",
        startOuterIdx = 0,
        primary = Color(0xFFE11D48),
        darkShadow = Color(0xFF881337),
        highlight = Color(0xFFFB7185),
        softTint = Color(0x40E11D48),
    ),
    GREEN(
        seatIdx = 1,
        nepaliName = "हरियो",
        englishName = "Green",
        startOuterIdx = 13,
        primary = Color(0xFF10B981),
        darkShadow = Color(0xFF064E3B),
        highlight = Color(0xFF6EE7B7),
        softTint = Color(0x4010B981),
    ),
    YELLOW(
        seatIdx = 2,
        nepaliName = "पहेंलो",
        englishName = "Gold",
        startOuterIdx = 26,
        primary = Color(0xFFF59E0B),
        darkShadow = Color(0xFF78350F),
        highlight = Color(0xFFFDE047),
        softTint = Color(0x40F59E0B),
    ),
    BLUE(
        seatIdx = 3,
        nepaliName = "नीलो",
        englishName = "Blue",
        startOuterIdx = 39,
        primary = Color(0xFF2563EB),
        darkShadow = Color(0xFF1E3A8A),
        highlight = Color(0xFF60A5FA),
        softTint = Color(0x402563EB),
    );

    companion object {
        fun forSeat(seatIdx: Int): LudoHouseColor =
            entries.getOrElse(seatIdx.coerceIn(0, 3)) { RED }
    }
}

data class LudoParticipant(
    val uid: String,
    val name: String,
)

data class LudoSeatState(
    val seatIdx: Int,
    val active: Boolean = false,
    val isBot: Boolean = false,
    val uid: String = "",
    val name: String = "",
    val tokens: List<Int> = listOf(-1, -1, -1, -1), // -1 yard, 0..50 outer, 51..55 stretch, 56 home
    val cuts: Int = 0,
) {
    fun homeCount(): Int = tokens.count { it == 56 }
    fun hasWon(): Boolean = active && tokens.all { it == 56 }
}

data class NepaliLudoState(
    val ruleMode: LudoRuleMode = LudoRuleMode.CLASSIC,
    val fourCornerMode: Boolean = false,
    val seats: List<LudoSeatState> = listOf(
        LudoSeatState(0), LudoSeatState(1), LudoSeatState(2), LudoSeatState(3)
    ),
    val turnSeat: Int = 0,
    val dice: Int? = null,
    val rolled: Boolean = false,
    val sixStreak: Int = 0,
    val seq: Long = 0L,
    val lastMoveSeat: Int = -1,
    val lastMoveToken: Int = -1,
    val lastMoveFrom: Int = -1,
    val lastMoveTo: Int = -1,
    val lastCut: Boolean = false,
    val lastCutRow: Float = -1f,
    val lastCutCol: Float = -1f,
    val msg: String = "पासा फाल्नुहोस्! Roll the 3D dice!",
    val emote: String = "",
    val emoteBy: String = "",
    val emoteSeq: Long = 0L,
    val finishOrder: List<Int> = emptyList(),
)

object NepaliLudoBoard {
    // 52 outer cells [row, col] clockwise starting at Corner 0 (Bottom-Left Red [13, 6])
    val OUTER: List<Pair<Int, Int>> = listOf(
        13 to 6, 12 to 6, 11 to 6, 10 to 6, 9 to 6,
        8 to 5, 8 to 4, 8 to 3, 8 to 2, 8 to 1, 8 to 0,
        7 to 0, 6 to 0,
        6 to 1, 6 to 2, 6 to 3, 6 to 4, 6 to 5,
        5 to 6, 4 to 6, 3 to 6, 2 to 6, 1 to 6, 0 to 6,
        0 to 7, 0 to 8,
        1 to 8, 2 to 8, 3 to 8, 4 to 8, 5 to 8,
        6 to 9, 6 to 10, 6 to 11, 6 to 12, 6 to 13, 6 to 14,
        7 to 14, 8 to 14,
        8 to 13, 8 to 12, 8 to 11, 8 to 10, 8 to 9,
        9 to 8, 10 to 8, 11 to 8, 12 to 8, 13 to 8, 14 to 8,
        14 to 7, 14 to 6,
    )

    val SAFE_OUTER_INDICES: Set<Int> = setOf(0, 8, 13, 21, 26, 34, 39, 47)

    val HOME_STRETCHES: List<List<Pair<Int, Int>>> = listOf(
        // 0: Red (Bottom-Left -> up col 7)
        listOf(13 to 7, 12 to 7, 11 to 7, 10 to 7, 9 to 7, 8 to 7),
        // 1: Green (Top-Left -> right row 7)
        listOf(7 to 1, 7 to 2, 7 to 3, 7 to 4, 7 to 5, 7 to 6),
        // 2: Yellow (Top-Right -> down col 7)
        listOf(1 to 7, 2 to 7, 3 to 7, 4 to 7, 5 to 7, 6 to 7),
        // 3: Blue (Bottom-Right -> left row 7)
        listOf(7 to 13, 7 to 12, 7 to 11, 7 to 10, 7 to 9, 7 to 8),
    )

    // Exact center coordinates (in 0..15 cell units) for each yard's 4 circular pads
    val YARDS: List<List<Pair<Float, Float>>> = listOf(
        // 0: Red (Bottom-Left rows 9..15, cols 0..6)
        listOf(11.1f to 2.1f, 11.1f to 3.9f, 12.9f to 2.1f, 12.9f to 3.9f),
        // 1: Green (Top-Left rows 0..6, cols 0..6)
        listOf(2.1f to 2.1f, 2.1f to 3.9f, 3.9f to 2.1f, 3.9f to 3.9f),
        // 2: Yellow (Top-Right rows 0..6, cols 9..15)
        listOf(2.1f to 11.1f, 2.1f to 12.9f, 3.9f to 11.1f, 3.9f to 12.9f),
        // 3: Blue (Bottom-Right rows 9..15, cols 9..15)
        listOf(11.1f to 11.1f, 11.1f to 12.9f, 12.9f to 11.1f, 12.9f to 12.9f),
    )

    fun tokenCellCenter(seatIdx: Int, tokenIdx: Int, relPos: Int): Pair<Float, Float> {
        val house = LudoHouseColor.forSeat(seatIdx)
        if (relPos < 0) {
            return YARDS[house.seatIdx][tokenIdx.coerceIn(0, 3)]
        }
        if (relPos <= 50) {
            val gIdx = (house.startOuterIdx + relPos) % 52
            val (r, c) = OUTER[gIdx]
            return (r + 0.5f) to (c + 0.5f)
        }
        val stIdx = (relPos - 51).coerceIn(0, 5)
        val (r, c) = HOME_STRETCHES[house.seatIdx][stIdx]
        return (r + 0.5f) to (c + 0.5f)
    }

    fun globalOuterIndex(seatIdx: Int, relPos: Int): Int {
        if (relPos < 0 || relPos > 50) return -1
        val house = LudoHouseColor.forSeat(seatIdx)
        return (house.startOuterIdx + relPos) % 52
    }

    fun nepaliDiceWord(dice: Int): String = when (dice) {
        1 -> "एक्का (१)"
        2 -> "दुवा (२)"
        3 -> "तिर्की (३)"
        4 -> "चौका (४)"
        5 -> "पञ्जा (५)"
        6 -> "छक्का (६)"
        else -> "$dice"
    }
}

object NepaliLudoSerializer {
    fun toJson(state: NepaliLudoState): String {
        val root = JSONObject()
        root.put("v", 2)
        root.put("mode", state.ruleMode.id)
        root.put("four", state.fourCornerMode)
        root.put("turnSeat", state.turnSeat)
        if (state.dice != null) root.put("dice", state.dice) else root.put("dice", JSONObject.NULL)
        root.put("rolled", state.rolled)
        root.put("sixStreak", state.sixStreak)
        root.put("seq", state.seq)
        root.put("lms", state.lastMoveSeat)
        root.put("lmt", state.lastMoveToken)
        root.put("lmf", state.lastMoveFrom)
        root.put("lmtPos", state.lastMoveTo)
        root.put("lcut", state.lastCut)
        root.put("lcr", state.lastCutRow.toDouble())
        root.put("lcc", state.lastCutCol.toDouble())
        root.put("msg", state.msg)
        root.put("emote", state.emote)
        root.put("emoteBy", state.emoteBy)
        root.put("emoteSeq", state.emoteSeq)

        val seatsArr = JSONArray()
        state.seats.forEach { seat ->
            val obj = JSONObject()
            obj.put("i", seat.seatIdx)
            obj.put("a", seat.active)
            obj.put("b", seat.isBot)
            obj.put("u", seat.uid)
            obj.put("n", seat.name)
            obj.put("c", seat.cuts)
            val tokArr = JSONArray()
            seat.tokens.forEach { tokArr.put(it) }
            obj.put("t", tokArr)
            seatsArr.put(obj)
        }
        root.put("seats", seatsArr)

        val finArr = JSONArray()
        state.finishOrder.forEach { finArr.put(it) }
        root.put("fin", finArr)

        return root.toString()
    }

    fun fromJson(raw: String?): NepaliLudoState? {
        if (raw.isNullOrBlank() || raw.trim() == "{}") return null
        return runCatching {
            val root = JSONObject(raw)
            if (root.optInt("v", 1) < 2 || !root.has("seats")) return@runCatching null
            val seatsJson = root.getJSONArray("seats")
            val seats = (0 until seatsJson.length()).map { idx ->
                val obj = seatsJson.getJSONObject(idx)
                val tokJson = obj.optJSONArray("t")
                val tokens = if (tokJson != null && tokJson.length() == 4) {
                    (0 until 4).map { tokJson.optInt(it, -1) }
                } else {
                    listOf(-1, -1, -1, -1)
                }
                LudoSeatState(
                    seatIdx = obj.optInt("i", idx),
                    active = obj.optBoolean("a", false),
                    isBot = obj.optBoolean("b", false),
                    uid = obj.optString("u", ""),
                    name = obj.optString("n", ""),
                    tokens = tokens,
                    cuts = obj.optInt("c", 0),
                )
            }
            val finArr = root.optJSONArray("fin")
            val finishOrder = if (finArr != null) {
                (0 until finArr.length()).map { finArr.optInt(it, -1) }.filter { it in 0..3 }
            } else emptyList()

            NepaliLudoState(
                ruleMode = LudoRuleMode.fromId(root.optString("mode", "CLASSIC")),
                fourCornerMode = root.optBoolean("four", false),
                seats = seats,
                turnSeat = root.optInt("turnSeat", 0).coerceIn(0, 3),
                dice = if (root.isNull("dice")) null else root.optInt("dice").takeIf { it in 1..6 },
                rolled = root.optBoolean("rolled", false),
                sixStreak = root.optInt("sixStreak", 0),
                seq = root.optLong("seq", 0L),
                lastMoveSeat = root.optInt("lms", -1),
                lastMoveToken = root.optInt("lmt", -1),
                lastMoveFrom = root.optInt("lmf", -1),
                lastMoveTo = root.optInt("lmtPos", -1),
                lastCut = root.optBoolean("lcut", false),
                lastCutRow = root.optDouble("lcr", -1.0).toFloat(),
                lastCutCol = root.optDouble("lcc", -1.0).toFloat(),
                msg = root.optString("msg", ""),
                emote = root.optString("emote", ""),
                emoteBy = root.optString("emoteBy", ""),
                emoteSeq = root.optLong("emoteSeq", 0L),
                finishOrder = finishOrder,
            )
        }.getOrNull()
    }
}
