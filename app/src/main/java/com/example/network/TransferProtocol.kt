package com.example.network

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.zip.CRC32
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object TransferProtocol {
    const val MAGIC_HEADER: Int = 0x42534852 // "BSHR"
    const val PROTOCOL_VERSION: Int = 1
    const val DEFAULT_TRANSFER_PORT: Int = 8988
    const val DISCOVERY_PORT: Int = 8989
    const val BUFFER_SIZE: Int = 256 * 1024 // 256 KB high-throughput buffer

    // Message Types
    const val MSG_HANDSHAKE_REQ: Byte = 0x01
    const val MSG_HANDSHAKE_RESP: Byte = 0x02
    const val MSG_MANIFEST: Byte = 0x03
    const val MSG_MANIFEST_ACK: Byte = 0x04
    const val MSG_FILE_HEADER: Byte = 0x05
    const val MSG_FILE_CHUNK: Byte = 0x06
    const val MSG_FILE_COMPLETE: Byte = 0x07
    const val MSG_TRANSFER_DONE: Byte = 0x08
    const val MSG_PAUSE: Byte = 0x09
    const val MSG_RESUME: Byte = 0x0A
    const val MSG_CANCEL: Byte = 0x0B
    const val MSG_PING: Byte = 0x0C
    const val MSG_PONG: Byte = 0x0D

    data class HandshakeRequest(
        val deviceId: String,
        val deviceName: String,
        val avatarId: Int,
        val pin: String,
        val totalFiles: Int,
        val totalBytes: Long
    )

    data class HandshakeResponse(
        val accepted: Boolean,
        val deviceName: String,
        val avatarId: Int,
        val message: String
    )

    data class ManifestFile(
        val fileIndex: Int,
        val fileName: String,
        val fileSize: Long,
        val mimeType: String,
        val category: String,
        val checksum: String
    )

    data class ManifestAck(
        val accepted: Boolean,
        val resumeOffsets: Map<Int, Long> // fileIndex -> already received bytes
    )

    fun calculateCRC32(data: ByteArray, offset: Int, length: Int): Long {
        val crc = CRC32()
        crc.update(data, offset, length)
        return crc.value
    }

    fun calculateSha256(inputStream: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var read: Int
        while (inputStream.read(buffer).also { read = it } != -1) {
            digest.update(buffer, 0, read)
        }
        val hash = digest.digest()
        return hash.joinToString("") { "%02x".format(it) }
    }

    // Lightweight AES encryption wrapper for sensitive session handshake tokens
    private val DEFAULT_KEY = "BoltShareUltraSpeedTransferKey26".toByteArray(StandardCharsets.UTF_8).copyOf(32)
    private val GCM_IV = "123456789012".toByteArray(StandardCharsets.UTF_8) // 12 bytes IV

    fun encryptPayload(data: ByteArray): ByteArray {
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val keySpec = SecretKeySpec(DEFAULT_KEY, "AES")
            val gcmSpec = GCMParameterSpec(128, GCM_IV)
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, gcmSpec)
            cipher.doFinal(data)
        } catch (e: Exception) {
            data
        }
    }

    fun decryptPayload(data: ByteArray): ByteArray {
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val keySpec = SecretKeySpec(DEFAULT_KEY, "AES")
            val gcmSpec = GCMParameterSpec(128, GCM_IV)
            cipher.init(Cipher.DECRYPT_MODE, keySpec, gcmSpec)
            cipher.doFinal(data)
        } catch (e: Exception) {
            data
        }
    }
}
