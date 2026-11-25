package com.example

import com.example.data.AdminRepository
import com.example.data.Friendship
import com.example.data.PrivateRoom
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
}
