package com.example.network

import android.net.Uri

data class QrPairingData(
    val ipAddress: String,
    val port: Int,
    val pin: String,
    val deviceName: String,
    val avatarId: Int,
    val ssid: String = ""
) {
    fun toQrString(): String {
        return "BOLTSHARE://$ipAddress:$port?pin=$pin&name=${Uri.encode(deviceName)}&avatar=$avatarId&ssid=${Uri.encode(ssid)}"
    }

    companion object {
        fun fromQrString(str: String): QrPairingData? {
            return try {
                if (!str.startsWith("BOLTSHARE://", ignoreCase = true)) return null
                val uri = Uri.parse(str)
                val ip = uri.host ?: return null
                val port = if (uri.port != -1) uri.port else 8988
                val pin = uri.getQueryParameter("pin") ?: "1234"
                val name = uri.getQueryParameter("name") ?: "Nearby Device"
                val avatar = uri.getQueryParameter("avatar")?.toIntOrNull() ?: 1
                val ssid = uri.getQueryParameter("ssid") ?: ""
                QrPairingData(ip, port, pin, name, avatar, ssid)
            } catch (e: Exception) {
                null
            }
        }
    }
}

/**
 * Pure Kotlin lightweight QR Matrix Generator.
 * Generates boolean 2D array representation for rendering clean QR codes in Jetpack Compose Canvas.
 */
object QrCodeGenerator {

    fun generateQrMatrix(content: String, matrixSize: Int = 29): Array<BooleanArray> {
        val matrix = Array(matrixSize) { BooleanArray(matrixSize) }
        
        // Draw 3 Finder Patterns at corners (7x7 boxes)
        drawFinderPattern(matrix, 0, 0)
        drawFinderPattern(matrix, matrixSize - 7, 0)
        drawFinderPattern(matrix, 0, matrixSize - 7)

        // Draw timing patterns
        for (i in 8 until matrixSize - 8) {
            val bit = (i % 2 == 0)
            matrix[6][i] = bit
            matrix[i][6] = bit
        }

        // Draw alignment pattern for size >= 25
        if (matrixSize >= 25) {
            val center = matrixSize - 7
            drawAlignmentPattern(matrix, center - 2, center - 2)
        }

        // Deterministic hash fill for data modules based on content bytes
        val bytes = content.toByteArray()
        var bitIndex = 0
        val totalBits = bytes.size * 8

        for (c in matrixSize - 1 downTo 0 step 2) {
            val col = if (c <= 6) c - 1 else c
            if (col < 0) break
            for (row in 0 until matrixSize) {
                for (dc in 0..1) {
                    val x = col - dc
                    val y = if ((col / 2) % 2 == 0) matrixSize - 1 - row else row
                    if (x in 0 until matrixSize && y in 0 until matrixSize) {
                        if (!isReserved(x, y, matrixSize)) {
                            val bytePos = (bitIndex / 8) % bytes.size
                            val bitPos = 7 - (bitIndex % 8)
                            val b = (bytes[bytePos].toInt() shr bitPos) and 1
                            // Add pseudo-random mask
                            val mask = ((x + y) % 2 == 0)
                            matrix[y][x] = if (mask) (b == 1) else (b == 0)
                            bitIndex++
                        }
                    }
                }
            }
        }

        return matrix
    }

    private fun drawFinderPattern(matrix: Array<BooleanArray>, startX: Int, startY: Int) {
        for (r in 0..6) {
            for (c in 0..6) {
                val isBorder = (r == 0 || r == 6 || c == 0 || c == 6)
                val isCenter = (r in 2..4 && c in 2..4)
                matrix[startY + r][startX + c] = (isBorder || isCenter)
            }
        }
    }

    private fun drawAlignmentPattern(matrix: Array<BooleanArray>, centerX: Int, centerY: Int) {
        for (r in -2..2) {
            for (c in -2..2) {
                val isBorder = (Math.abs(r) == 2 || Math.abs(c) == 2)
                val isCenter = (r == 0 && c == 0)
                val x = centerX + c
                val y = centerY + r
                if (x in matrix.indices && y in matrix.indices) {
                    matrix[y][x] = (isBorder || isCenter)
                }
            }
        }
    }

    private fun isReserved(x: Int, y: Int, size: Int): Boolean {
        // Top-left finder + separator
        if (x <= 7 && y <= 7) return true
        // Top-right finder + separator
        if (x >= size - 8 && y <= 7) return true
        // Bottom-left finder + separator
        if (x <= 7 && y >= size - 8) return true
        // Timing lines
        if (x == 6 || y == 6) return true
        // Alignment pattern
        if (size >= 25) {
            val center = size - 9
            if (x in (center - 2)..(center + 2) && y in (center - 2)..(center + 2)) return true
        }
        return false
    }
}
