package com.example

import com.example.data.AdminRepository
import com.example.data.Friendship
import com.example.data.PrivateRoom
import com.example.media.Mp3MetadataExtractor
import com.example.ui.games.baghchal.BaghChalEngine
import com.example.ui.games.baghchal.BaghChalGraph
import com.example.ui.games.baghchal.BaghChalState
import com.example.ui.games.baghchal.StrategyVariant
import com.example.ui.games.ludo.LudoParticipant
import com.example.ui.games.ludo.LudoRuleMode
import com.example.ui.games.ludo.NepaliLudoEngine
import org.junit.Assert.*
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun admin_email_and_room_helpers_work() {
    assertTrue(AdminRepository.isPrimaryAdminEmail("koiralagopalpd@gmail.com"))
    assertFalse(AdminRepository.isPrimaryAdminEmail("guest@example.com"))
    assertEquals("alice_bob", Friendship.pairIdFor("bob", "alice"))

    val room = PrivateRoom(
      roomCode = "GPR12345",
      memberOneUid = "u1",
      memberOneName = "A",
      memberTwoUid = "u2",
      memberTwoName = "B",
    )
    assertEquals("u2", room.partnerUidFor("u1"))
    assertEquals("A", room.partnerNameFor("u2"))
  }

  @Test
  fun room_crypto_key_and_password_helpers_work() {
    val key1 = com.example.crypto.RoomCrypto.deriveEpochKey("GPR7X4K2", "auto_secret_1234", 1L)
    val key2 = com.example.crypto.RoomCrypto.deriveEpochKey("gpr7x4k2", " auto_secret_1234 ", 1L)
    assertArrayEquals(key1.encoded, key2.encoded)
    assertEquals(
      com.example.crypto.RoomCrypto.passcodeVerifierHash("GPR7X4K2", "1234"),
      com.example.crypto.RoomCrypto.passcodeVerifierHash("gpr7x4k2", " 1234 ")
    )
    val salt = com.example.crypto.RoomCrypto.generateSaltHex()
    val hash = com.example.crypto.RoomCrypto.hashAppPassword("Secret@123", salt)
    assertTrue(com.example.crypto.RoomCrypto.verifyAppPassword("Secret@123", salt, hash))
    assertFalse(com.example.crypto.RoomCrypto.verifyAppPassword("WrongPass", salt, hash))
  }

  @Test
  fun mp3_metadata_extractor_parses_urls_and_bulk_lines() {
    val splitGuess = Mp3MetadataExtractor.guessFromUrl("https://songs.pages.dev/01%20-%20Sajjan%20Raj%20Vaidya%20-%20Chitthi%20Bhitra.mp3")
    assertEquals("Sajjan Raj Vaidya", splitGuess.artist)
    assertEquals("Chitthi Bhitra", splitGuess.title)

    val folderGuess = Mp3MetadataExtractor.guessFromUrl("https://songs.pages.dev/arijit_singh/tum_hi_ho.mp3")
    assertEquals("Arijit Singh", folderGuess.artist)
    assertEquals("Tum Hi Ho", folderGuess.title)

    val bulkText = """
      https://songs.pages.dev/Arijit%20Singh%20-%20Kesariya.mp3
      https://songs.pages.dev/Arijit%20Singh%20-%20Kesariya.mp3
      Resham Firiri | Nepathya | Party | https://songs.pages.dev/resham.mp3
    """.trimIndent()
    val parsed = Mp3MetadataExtractor.parseBulkInput(
      rawText = bulkText,
      existingUrls = setOf("https://songs.pages.dev/already.mp3"),
    )
    assertEquals(2, parsed.size)
    assertEquals("Arijit Singh", parsed[0].artist)
    assertEquals("Kesariya", parsed[0].title)
    assertEquals("Resham Firiri", parsed[1].title)
    assertEquals("Nepathya", parsed[1].artist)
    assertEquals("Party", parsed[1].mood)
  }

  @Test
  fun nepali_ludo_engine_enforces_rules_and_pro_cut_gate() {
    val state = NepaliLudoEngine.createInitialState(
      participants = listOf(LudoParticipant("u1", "Ram"), LudoParticipant("u2", "Sita")),
      ruleMode = LudoRuleMode.NEPALI_PRO,
      addAiBots = false,
      fourCornerMode = false,
    )
    // In Classic/Nepali Pro, rolling 4 with all tokens in yard passes turn to seat 2
    val afterFour = NepaliLudoEngine.applyRoll(state, 4)
    assertFalse(afterFour.rolled)
    assertEquals(2, afterFour.turnSeat)

    // With Seat 0 token at pos 49 and cuts == 0 in NEPALI_PRO, rolling 3 cannot enter home stretch (> 50)
    val nearGate = state.copy(
      seats = state.seats.map {
        if (it.seatIdx == 0) it.copy(tokens = listOf(49, -1, -1, -1), cuts = 0) else it
      }
    )
    assertTrue(NepaliLudoEngine.legalTokens(nearGate, 0, 3).isEmpty())
    assertEquals(listOf(0), NepaliLudoEngine.legalTokens(nearGate, 0, 1))

    // Once cuts >= 1, home stretch unlocks!
    val unlocked = nearGate.copy(
      seats = nearGate.seats.map {
        if (it.seatIdx == 0) it.copy(cuts = 1) else it
      }
    )
    assertEquals(listOf(0), NepaliLudoEngine.legalTokens(unlocked, 0, 3))

    // Three sixes forfeits turn
    val twoSixes = state.copy(sixStreak = 2)
    val threeSixes = NepaliLudoEngine.applyRoll(twoSixes, 6)
    assertFalse(threeSixes.rolled)
    assertEquals(2, threeSixes.turnSeat)
    assertEquals(0, threeSixes.sixStreak)
  }

  @Test
  fun bagh_chal_graph_captures_trapping_and_ai_work() {
    // Even (r+c) intersections allow diagonals; odd ones do not
    assertTrue(BaghChalGraph.isAdjacentBaghChal(0, 6))
    assertFalse(BaghChalGraph.isAdjacentBaghChal(1, 5))
    assertEquals(12, BaghChalGraph.jumpTargetBaghChal(0, 6))
    assertNull(BaghChalGraph.jumpTargetBaghChal(1, 5))

    val init = BaghChalEngine.createInitialState(
      variant = StrategyVariant.BAGH_CHAL,
      p1Uid = "u1",
      p1Name = "Asha",
      p2Uid = null,
      p2Name = null,
      addAiBot = true,
      tigerPlayerIndex = 2,
    )
    assertEquals(4, listOf(0, 4, 20, 24).count { init.board[it] == 1 })
    assertEquals(2, init.turnSide)
    assertEquals(20, init.goatsInHand)

    // Goat places at 6 (diagonal neighbor of Tiger at 0), next is Tiger turn
    val afterPlace = BaghChalEngine.applyAction(init, null, 6)
    assertTrue(afterPlace.valid)
    assertEquals(19, afterPlace.nextState.goatsInHand)
    assertEquals(1, afterPlace.nextState.turnSide)

    // Tiger at 0 jumps over Goat at 6 to empty center 12
    val afterJump = BaghChalEngine.applyAction(afterPlace.nextState, 0, 12)
    assertTrue(afterJump.valid)
    assertTrue(afterJump.captured)
    assertEquals(0, afterJump.nextState.board[0])
    assertEquals(0, afterJump.nextState.board[6])
    assertEquals(1, afterJump.nextState.board[12])
    assertEquals(1, afterJump.nextState.goatsCaptured)

    // Winning 5th capture triggers Tiger victory (winnerSide == 1)
    val nearTigerWin = afterJump.nextState.copy(goatsCaptured = 4, turnSide = 1, board = MutableList(25) { 0 }.apply {
      this[0] = 1
      this[1] = 2
      this[4] = 1
      this[20] = 1
      this[24] = 1
    })
    val fifthCapture = BaghChalEngine.applyAction(nearTigerWin, 0, 2)
    assertTrue(fifthCapture.valid)
    assertEquals(5, fifthCapture.nextState.goatsCaptured)
    assertEquals(1, fifthCapture.nextState.winnerSide)
    assertEquals(BaghChalEngine.BOT_UID, fifthCapture.winnerUid)

    // Fully surrounded Tigers trigger Goat victory (winnerSide == 2)
    val trapBoard = MutableList(25) { 0 }.apply {
      // Corner tigers at 0, 4, 20, 24; goats fill all ring/jump landings around them
      this[0] = 1; this[4] = 1; this[20] = 1; this[24] = 1
      listOf(1, 2, 3, 5, 6, 8, 9, 10, 12, 14, 15, 16, 18, 19, 21, 22, 23).forEach { this[it] = 2 }
    }
    val trappedState = BaghChalState(
      variant = StrategyVariant.BAGH_CHAL,
      board = trapBoard,
      turnSide = 2,
      p1Uid = "u1",
      p2Uid = "u2",
      p2IsBot = false,
      tigerPlayerIndex = 2,
      goatsInHand = 1,
    )
    val winningTrap = BaghChalEngine.applyAction(trappedState, null, 7)
    assertTrue(winningTrap.valid)
    assertEquals(4, BaghChalEngine.trappedTigerCount(winningTrap.nextState))
    assertEquals(2, winningTrap.nextState.winnerSide)
    assertEquals("u1", winningTrap.winnerUid)

    // Buddhi Chal 3-in-a-row win and AI winning move check
    val buddhiAlmostWin = BaghChalState(
      variant = StrategyVariant.BUDDHI_CHAL,
      board = listOf(1, 1, 0, 2, 2, 0, 0, 0, 0),
      turnSide = 1,
      p1Uid = "u1",
      p2Uid = BaghChalEngine.BOT_UID,
      p2IsBot = true,
      tigerPlayerIndex = 1,
      side1InHand = 1,
      side2InHand = 1,
    )
    val aiWinMove = BaghChalEngine.chooseBestAiMove(buddhiAlmostWin)
    assertNotNull(aiWinMove)
    assertEquals(2, aiWinMove?.toIdx)
    val buddhiWin = BaghChalEngine.applyAction(buddhiAlmostWin, aiWinMove?.fromIdx, aiWinMove!!.toIdx)
    assertEquals(1, buddhiWin.nextState.winnerSide)
  }
}
