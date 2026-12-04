package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.ShareableFile
import com.example.network.QrPairingData
import com.example.network.TransferProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("BoltShare", appName)
  }

  @Test
  fun `test file size formatter`() {
    assertEquals("0 B", ShareableFile.formatFileSize(0))
    assertEquals("1.0 KB", ShareableFile.formatFileSize(1024))
    assertEquals("1.5 MB", ShareableFile.formatFileSize(1572864))
    assertEquals("2.0 GB", ShareableFile.formatFileSize(2147483648L))
  }

  @Test
  fun `test qr pairing data serialization`() {
    val original = QrPairingData(
      ipAddress = "192.168.1.50",
      port = 8988,
      pin = "4321",
      deviceName = "Pixel 8 Pro",
      avatarId = 3,
      ssid = "FastWiFi_5G"
    )

    val qrString = original.toQrString()
    assertTrue(qrString.startsWith("BOLTSHARE://"))

    val parsed = QrPairingData.fromQrString(qrString)
    assertNotNull(parsed)
    assertEquals(original.ipAddress, parsed?.ipAddress)
    assertEquals(original.port, parsed?.port)
    assertEquals(original.pin, parsed?.pin)
    assertEquals(original.deviceName, parsed?.deviceName)
    assertEquals(original.avatarId, parsed?.avatarId)
  }

  @Test
  fun `test transfer protocol encryption and decryption`() {
    val secretMessage = "BOLTSHARE_HIGH_SPEED_TOKEN_TEST_12345"
    val encrypted = TransferProtocol.encryptPayload(secretMessage.toByteArray(Charsets.UTF_8))
    val decrypted = TransferProtocol.decryptPayload(encrypted)
    assertEquals(secretMessage, String(decrypted, Charsets.UTF_8))
  }
}

