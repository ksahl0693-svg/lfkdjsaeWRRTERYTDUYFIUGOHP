package com.example.model

import android.net.Uri

enum class FileCategory(val label: String, val iconName: String) {
    ALL("All", "folder"),
    APP("Apps", "android"),
    PHOTO("Photos", "image"),
    VIDEO("Videos", "videocam"),
    AUDIO("Music", "music_note"),
    DOCUMENT("Docs", "description"),
    DOWNLOAD("Downloads", "download"),
    ARCHIVE("Archives", "folder_zip")
}

data class ShareableFile(
    val id: String,
    val name: String,
    val size: Long,
    val mimeType: String,
    val category: FileCategory,
    val uri: Uri? = null,
    val path: String? = null,
    val packageName: String? = null,
    val versionName: String? = null,
    val dateModified: Long = System.currentTimeMillis(),
    val isDirectory: Boolean = false,
    val childCount: Int = 0
) {
    val formattedSize: String
        get() = formatFileSize(size)

    companion object {
        fun formatFileSize(bytes: Long): String {
            if (bytes <= 0) return "0 B"
            val units = arrayOf("B", "KB", "MB", "GB", "TB")
            val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt().coerceIn(0, units.size - 1)
            return String.format("%.1f %s", bytes / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
        }
    }
}

enum class ConnectionType(val displayName: String) {
    WIFI_DIRECT("Wi-Fi Direct (5GHz P2P)"),
    LOCAL_WIFI("High-Speed Wi-Fi"),
    HOTSPOT("Local Hotspot")
}

enum class PeerStatus {
    AVAILABLE,
    CONNECTING,
    CONNECTED,
    TRANSFERRING,
    BUSY
}

data class DevicePeer(
    val id: String,
    val name: String,
    val ipAddress: String,
    val port: Int = 8988,
    val deviceType: String = "Android",
    val avatarId: Int = 1,
    val connectionType: ConnectionType = ConnectionType.LOCAL_WIFI,
    val status: PeerStatus = PeerStatus.AVAILABLE,
    val signalStrength: Int = 100,
    val pin: String = ""
)

enum class TransferStatus {
    IDLE,
    CONNECTING,
    PREPARING,
    TRANSFERRING,
    PAUSED,
    VERIFYING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class TransferFileItem(
    val id: String,
    val name: String,
    val size: Long,
    val mimeType: String,
    val category: FileCategory,
    val localUri: Uri? = null,
    val localPath: String? = null,
    var transferredBytes: Long = 0L,
    var checksum: String = "",
    var status: TransferStatus = TransferStatus.IDLE,
    var errorMessage: String? = null
) {
    val progress: Float
        get() = if (size > 0) (transferredBytes.toFloat() / size.toFloat()).coerceIn(0f, 1f) else 0f
}

data class TransferSessionState(
    val sessionId: String = "",
    val peer: DevicePeer? = null,
    val isSender: Boolean = true,
    val status: TransferStatus = TransferStatus.IDLE,
    val files: List<TransferFileItem> = emptyList(),
    val currentFileIndex: Int = 0,
    val totalBytes: Long = 0L,
    val transferredBytes: Long = 0L,
    val currentSpeedBps: Long = 0L, // Bytes per second
    val peakSpeedBps: Long = 0L,
    val avgSpeedBps: Long = 0L,
    val speedHistory: List<Float> = emptyList(), // in MB/s for sparkline graph
    val etaSeconds: Long = 0L,
    val startTime: Long = 0L,
    val endTime: Long = 0L,
    val errorMessage: String? = null,
    val isEncrypted: Boolean = true,
    val isChecksumVerified: Boolean = true,
    val connectionMethod: String = "Wi-Fi High-Throughput (AES-256-GCM)"
) {
    val overallProgress: Float
        get() = if (totalBytes > 0) (transferredBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val formattedSpeed: String
        get() {
            val mbps = currentSpeedBps / (1024.0 * 1024.0)
            return if (mbps >= 1.0) {
                String.format("%.1f MB/s", mbps)
            } else {
                val kbps = currentSpeedBps / 1024.0
                String.format("%.1f KB/s", kbps)
            }
        }

    val formattedEta: String
        get() {
            if (etaSeconds <= 0) return "--"
            val mins = etaSeconds / 60
            val secs = etaSeconds % 60
            return if (mins > 0) "${mins}m ${secs}s" else "${secs}s"
        }
}
