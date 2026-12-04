package com.example.model

data class UserProfile(
    val deviceName: String = "Bolt Device",
    val avatarId: Int = 1,
    val pin: String = "8899",
    val requirePin: Boolean = false,
    val autoDisconnect: Boolean = true,
    val verifyChecksum: Boolean = true,
    val darkTheme: Boolean = true,
    val preferWifiDirect: Boolean = true,
    val bufferSizeKb: Int = 256
)

object AvatarAssets {
    val AVATAR_COLORS = listOf(
        0xFF00E5FF, // Electric Cyan
        0xFF7C4DFF, // Electric Violet
        0xFFFF007F, // Neon Pink
        0xFF00E676, // Neon Lime
        0xFFFF9100, // Amber Flame
        0xFFFFD600  // Electric Yellow
    )

    val AVATAR_NAMES = listOf(
        "⚡ Bolt",
        "🚀 Rocket",
        "🦅 Eagle",
        "🐯 Panther",
        "🐺 Wolf",
        "⭐ Nova"
    )
}
