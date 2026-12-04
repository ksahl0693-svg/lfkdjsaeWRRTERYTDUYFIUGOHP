package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AvatarAssets
import com.example.model.DevicePeer
import com.example.model.FileCategory
import com.example.model.ShareableFile
import com.example.model.TransferSessionState
import com.example.model.TransferStatus
import com.example.network.QrCodeGenerator
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.NeonLime

@Composable
fun PeerAvatar(
    avatarId: Int,
    name: String,
    modifier: Modifier = Modifier,
    size: Int = 56,
    showStatus: Boolean = false,
    isOnline: Boolean = true
) {
    val colorHex = AvatarAssets.AVATAR_COLORS.getOrElse(avatarId.coerceIn(1, 6) - 1) { 0xFF00E5FF }
    val avatarColor = Color(colorHex)
    val initials = if (name.isNotBlank()) name.take(2).uppercase() else "BT"

    Box(
        modifier = modifier.size(size.dp),
        contentAlignment = Alignment.Center
    ) {
        // Glowing outline
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(avatarColor.copy(alpha = 0.85f), avatarColor.copy(alpha = 0.4f))
                    )
                )
                .border(2.dp, avatarColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initials,
                color = Color.White,
                fontSize = (size * 0.35).sp,
                fontWeight = FontWeight.Black
            )
        }

        if (showStatus) {
            Box(
                modifier = Modifier
                    .size((size * 0.28).dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(if (isOnline) NeonLime else Color.Gray)
                    .border(1.5.dp, MaterialTheme.colorScheme.background, CircleShape)
            )
        }
    }
}

@Composable
fun RadarDiscoveryView(
    peers: List<DevicePeer>,
    onPeerClick: (DevicePeer) -> Unit,
    modifier: Modifier = Modifier,
    centerDeviceName: String = "This Device"
) {
    val transition = rememberInfiniteTransition(label = "radar")
    val pulse1 by transition.animateFloat(
        initialValue = 0.1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse1"
    )
    val pulse2 by transition.animateFloat(
        initialValue = 0.1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2800, delayMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse2"
    )
    val pulse3 by transition.animateFloat(
        initialValue = 0.1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2800, delayMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse3"
    )
    val sweepAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(4000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweep"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(340.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2, size.height / 2)
            val maxRadius = Math.min(size.width, size.height) * 0.48f

            // Static grid circles
            for (i in 1..4) {
                drawCircle(
                    color = ElectricCyan.copy(alpha = 0.15f),
                    radius = maxRadius * (i / 4f),
                    center = center,
                    style = Stroke(width = 1.5f)
                )
            }

            // Crosshair lines
            drawLine(
                color = ElectricCyan.copy(alpha = 0.12f),
                start = Offset(center.x, center.y - maxRadius),
                end = Offset(center.x, center.y + maxRadius),
                strokeWidth = 1f
            )
            drawLine(
                color = ElectricCyan.copy(alpha = 0.12f),
                start = Offset(center.x - maxRadius, center.y),
                end = Offset(center.x + maxRadius, center.y),
                strokeWidth = 1f
            )

            // Animated pulse rings
            listOf(pulse1, pulse2, pulse3).forEach { p ->
                drawCircle(
                    color = ElectricCyan.copy(alpha = (1f - p) * 0.45f),
                    radius = maxRadius * p,
                    center = center,
                    style = Stroke(width = 2.5f)
                )
            }

            // Rotating sweep gradient beam
            drawArc(
                brush = Brush.sweepGradient(
                    0.0f to Color.Transparent,
                    0.85f to ElectricCyan.copy(alpha = 0.05f),
                    1.0f to ElectricCyan.copy(alpha = 0.35f),
                    center = center
                ),
                startAngle = sweepAngle - 60f,
                sweepAngle = 60f,
                useCenter = true,
                size = Size(maxRadius * 2, maxRadius * 2),
                topLeft = Offset(center.x - maxRadius, center.y - maxRadius)
            )
        }

        // Center device badge
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(ElectricCyan, ElectricViolet)
                        )
                    )
                    .border(2.dp, Color.White, CircleShape)
                    .shadow(12.dp, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.FlashOn,
                    contentDescription = "This Device",
                    tint = Color.White,
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = centerDeviceName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )
        }

        // Render discovered peer devices in orbit around radar center
        peers.forEachIndexed { index, peer ->
            val angle = (index * (360.0 / Math.max(1, peers.size)) + 45.0) * (Math.PI / 180.0)
            val orbitRadius = 105.0 + (index % 2) * 25.0
            val offsetX = (Math.cos(angle) * orbitRadius).toInt()
            val offsetY = (Math.sin(angle) * orbitRadius).toInt()

            Box(
                modifier = Modifier
                    .offset(x = offsetX.dp, y = offsetY.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f))
                    .border(1.5.dp, ElectricCyan, RoundedCornerShape(16.dp))
                    .clickable { onPeerClick(peer) }
                    .padding(8.dp)
                    .testTag("peer_item_${peer.id}"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(68.dp)
                ) {
                    PeerAvatar(
                        avatarId = peer.avatarId,
                        name = peer.name,
                        size = 42,
                        showStatus = true,
                        isOnline = true
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = peer.name,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Tap to Send",
                        fontSize = 9.sp,
                        color = ElectricCyan,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun QrCodeView(
    qrContent: String,
    modifier: Modifier = Modifier,
    sizeDp: Int = 220
) {
    val matrix = remember(qrContent) {
        QrCodeGenerator.generateQrMatrix(qrContent, matrixSize = 29)
    }

    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White)
            .border(3.dp, ElectricCyan, RoundedCornerShape(20.dp))
            .padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val count = matrix.size
            val cellSize = size.width / count

            for (row in 0 until count) {
                for (col in 0 until count) {
                    if (matrix[row][col]) {
                        drawRect(
                            color = Color(0xFF0F172A),
                            topLeft = Offset(col * cellSize, row * cellSize),
                            size = Size(cellSize + 0.3f, cellSize + 0.3f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SpeedSparkline(
    speedHistory: List<Float>,
    modifier: Modifier = Modifier,
    lineColor: Color = ElectricCyan
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (speedHistory.size < 2) {
                // Flat line if no data yet
                drawLine(
                    color = lineColor.copy(alpha = 0.3f),
                    start = Offset(0f, size.height * 0.7f),
                    end = Offset(size.width, size.height * 0.7f),
                    strokeWidth = 2f
                )
                return@Canvas
            }

            val maxSpeed = (speedHistory.maxOrNull() ?: 10f).coerceAtLeast(5f)
            val stepX = size.width / (speedHistory.size - 1)
            val strokePath = Path()
            val fillPath = Path()

            fillPath.moveTo(0f, size.height)

            speedHistory.forEachIndexed { i, speed ->
                val x = i * stepX
                val y = size.height - ((speed / maxSpeed) * (size.height * 0.85f)).coerceIn(0f, size.height)

                if (i == 0) {
                    strokePath.moveTo(x, y)
                    fillPath.lineTo(x, y)
                } else {
                    strokePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }

            fillPath.lineTo(size.width, size.height)
            fillPath.close()

            // Draw gradient area under the line
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(lineColor.copy(alpha = 0.35f), lineColor.copy(alpha = 0.0f))
                )
            )

            // Draw sparkline stroke
            drawPath(
                path = strokePath,
                color = lineColor,
                style = Stroke(width = 3f, cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
fun CategoryTile(
    category: FileCategory,
    count: Int,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (icon, color) = when (category) {
        FileCategory.ALL -> Icons.Default.Folder to Color(0xFF64748B)
        FileCategory.APP -> Icons.Default.Android to NeonLime
        FileCategory.PHOTO -> Icons.Default.Image to ElectricCyan
        FileCategory.VIDEO -> Icons.Default.Videocam to Color(0xFFFF5252)
        FileCategory.AUDIO -> Icons.Default.MusicNote to ElectricViolet
        FileCategory.DOCUMENT -> Icons.Default.Description to Color(0xFFFFB300)
        FileCategory.DOWNLOAD -> Icons.Default.Download to Color(0xFF00E5FF)
        FileCategory.ARCHIVE -> Icons.Default.FolderZip to Color(0xFFAB47BC)
    }

    Card(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) color else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                shape = RoundedCornerShape(16.dp)
            )
            .testTag("category_tile_${category.name}"),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) color.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.Start
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(color.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = category.label,
                    tint = color,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = category.label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "$count files",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
