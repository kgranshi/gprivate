package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.crypto.RoomCrypto
import com.example.data.AdminRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("G Private Room", appName)
  }

  @Test
  fun `room crypto roundtrip and admin check work`() {
    val key = RoomCrypto.deriveEpochKey("GPR7X4K2", "auto_secret_1234", 1L)
    val encrypted = RoomCrypto.encryptText("Hello Private Room", key, "GPR7X4K2", 1L)
    val decrypted = RoomCrypto.decryptText(encrypted.ciphertextBase64, encrypted.ivBase64, key, "GPR7X4K2", 1L)
    assertEquals("Hello Private Room", decrypted)
    assertTrue(AdminRepository.isPrimaryAdminEmail("koiralagopalpd@gmail.com"))
    assertFalse(AdminRepository.isPrimaryAdminEmail("other@gmail.com"))
  }
}
