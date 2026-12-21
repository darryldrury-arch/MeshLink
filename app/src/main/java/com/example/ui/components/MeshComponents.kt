package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import com.example.data.local.MessageEntity
import com.example.data.local.PeerEntity
import com.example.ui.theme.MeshThemeExtras
import com.example.ui.theme.MonoBodyStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object FormatUtils {
    fun formatClock(timestamp: Long): String {
        val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
        return sdf.format(Date(timestamp))
    }

    fun formatDateTime(timestamp: Long): String {
        val sdf = SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault())
        return sdf.format(Date(timestamp))
    }

    fun formatBytes(bytes: Long): String = when {
        bytes >= 1_048_576L -> String.format(Locale.US, "%.2f MB", bytes / 1_048_576.0)
        bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}

@Composable
fun MeshAvatar(
    name: String,
    avatarB64: String,
    size: Dp = 44.dp,
    borderColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
    modifier: Modifier = Modifier,
) {
    val bitmap = androidx.compose.runtime.remember(avatarB64) {
        if (avatarB64.isBlank()) {
            null
        } else {
            runCatching {
                val bytes = Base64.decode(avatarB64, Base64.NO_WRAP)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
    }
    val initials = androidx.compose.runtime.remember(name) {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        when {
            parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase(Locale.US)
            parts.size == 1 -> parts[0].take(2).uppercase(Locale.US)
            else -> "ML"
        }
    }

    Surface(
        modifier = modifier.size(size),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.5.dp, borderColor),
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "$name profile picture",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Text(
                    text = initials,
                    style = if (size >= 64.dp) MaterialTheme.typography.titleLarge else MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun StatusPill(
    label: String,
    dotColor: Color,
    containerColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = containerColor,
        shape = CircleShape,
        border = BorderStroke(1.dp, dotColor.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = dotColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun RadioMetricCard(
    title: String,
    statusLabel: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MeshThemeExtras.accents.cardBorder),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = tint,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = tint,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Animated radar topology visualization rendering the local node at center and discovered peers
 * placed cleanly around concentric hop rings.
 */
@Composable
fun LiveMeshTopologyCanvas(
    localNodeId: String,
    isScanning: Boolean,
    peers: List<PeerEntity>,
    onPeerClick: (PeerEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MeshThemeExtras.accents.verified
    val ringColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    val bgTop = MaterialTheme.colorScheme.surface
    val bgBottom = MaterialTheme.colorScheme.background

    val infinite = rememberInfiniteTransition(label = "radar_sweep")
    val angle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "sweep_angle",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(216.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.verticalGradient(listOf(bgTop, bgBottom))),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = minOf(size.width, size.height) * 0.42f

            // Concentric hop rings
            listOf(0.36f, 0.68f, 1.0f).forEach { factor ->
                drawCircle(
                    color = ringColor,
                    radius = maxR * factor,
                    center = center,
                    style = Stroke(
                        width = 1.2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)),
                    ),
                )
            }

            // Animated sweep line when scanning
            if (isScanning) {
                val rad = angle * (PI / 180.0)
                val end = Offset(
                    x = center.x + (cos(rad) * maxR).toFloat(),
                    y = center.y + (sin(rad) * maxR).toFloat(),
                )
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(primary.copy(alpha = 0.7f), primary.copy(alpha = 0.0f)),
                        start = center,
                        end = end,
                    ),
                    start = center,
                    end = end,
                    strokeWidth = 3f,
                )
                drawCircle(
                    color = primary.copy(alpha = 0.08f),
                    radius = maxR * ((angle % 180f) / 180f),
                    center = center,
                )
            }

            // Peer connection edges & node markers
            val shown = peers.take(8)
            shown.forEachIndexed { index, peer ->
                val theta = (index.toDouble() / shown.size.coerceAtLeast(1)) * 2.0 * PI - PI / 2.0
                val ringFactor = if (peer.hopDistance <= 1) 0.64f else 0.94f
                val px = center.x + (cos(theta) * maxR * ringFactor).toFloat()
                val py = center.y + (sin(theta) * maxR * ringFactor).toFloat()
                val nodeColor = when {
                    peer.hasInternetAccess -> tertiary
                    peer.hopDistance > 1 -> secondary
                    else -> primary
                }
                drawLine(
                    color = nodeColor.copy(alpha = if (peer.isConnected) 0.75f else 0.35f),
                    start = center,
                    end = Offset(px, py),
                    strokeWidth = if (peer.isConnected) 2.6f else 1.5f,
                    pathEffect = if (peer.isConnected) null else PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
                )
                drawCircle(color = nodeColor.copy(alpha = 0.22f), radius = 18f, center = Offset(px, py))
                drawCircle(color = nodeColor, radius = 9f, center = Offset(px, py))
            }

            // Local device core marker
            drawCircle(color = primary.copy(alpha = 0.18f), radius = 26f, center = center)
            drawCircle(color = primary, radius = 11f, center = center)
        }

        // Top overlay chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "HOP TOPOLOGY",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = localNodeId,
                style = MaterialTheme.typography.labelMedium,
                color = primary,
            )
        }

        // Bottom clickable summary pill
        if (peers.isNotEmpty()) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp)
                    .clickable { onPeerClick(peers.first()) },
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f),
                shape = CircleShape,
                border = BorderStroke(1.dp, MeshThemeExtras.accents.cardBorder),
            ) {
                Text(
                    text = "${peers.size} node(s) mapped • tap peer below to verify",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PacketEnvelopeSheet(
    message: MessageEntity,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Column {
                    Text(
                        text = "Encrypted Packet Envelope",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = message.cipherSuite,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            HorizontalDivider(color = MeshThemeExtras.accents.cardBorder)

            EnvelopeRow("Packet ID", message.packetId.take(24) + "…")
            EnvelopeRow("Sender", "${message.senderName} (${message.senderNodeId})")
            EnvelopeRow("Recipient", if (message.recipientNodeId == "*") "Mesh Broadcast (*)" else message.recipientNodeId)
            EnvelopeRow("Hops / Status", "${message.hopCount} hop(s) • ${message.deliveryStatus}")
            EnvelopeRow("Relay Path", message.relayPathCsv.ifBlank { message.senderNodeId })
            EnvelopeRow("Bridge Flag", if (message.requiresInternetBridge) "Internet Gateway Requested" else "Offline Mesh Only")
            EnvelopeRow("SHA-256 Prefix", message.sha256Prefix.ifBlank { "—" })
            EnvelopeRow("96-bit IV (Base64)", message.ivPreview.ifBlank { "—" })
            EnvelopeRow("Timestamp", FormatUtils.formatDateTime(message.timestamp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MeshThemeExtras.accents.cardBorder),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "CIPHERTEXT + 128-BIT GCM TAG (PREVIEW)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = message.ciphertextPreview.ifBlank { "(encrypted envelope)" } + "…",
                        style = MonoBodyStyle,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Text(
                text = "Intermediate Bluetooth and Wi-Fi Direct relay nodes see only routing headers and this authenticated ciphertext. Header fields are bound via AAD to block tampering.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("close_envelope_sheet_button"),
            ) {
                Text("Done")
            }
        }
    }
}

@Composable
private fun EnvelopeRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(124.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeerDetailSheet(
    peer: PeerEntity,
    onVerifyToggle: (Boolean) -> Unit,
    onOpenDirectChat: () -> Unit,
    onConnectWifiDirect: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MeshAvatar(
                    name = peer.displayName,
                    avatarB64 = peer.avatarB64,
                    size = 50.dp,
                    borderColor = if (peer.hasInternetAccess) MeshThemeExtras.accents.verified else MaterialTheme.colorScheme.primary,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(peer.displayName, style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "${peer.nodeId} • ${peer.hopDistance} hop(s)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (peer.isVerified) {
                    StatusPill(
                        label = "Verified",
                        dotColor = MeshThemeExtras.accents.verified,
                        containerColor = MeshThemeExtras.accents.verifiedContainer,
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MeshThemeExtras.accents.cardBorder),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "ECDH SAFETY NUMBER",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = peer.safetyNumber,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Compare this code in person with the peer to confirm end-to-end encryption without interception.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onOpenDirectChat,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("peer_open_chat_button"),
                ) {
                    Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Message")
                }
                OutlinedButton(
                    onClick = { onVerifyToggle(!peer.isVerified) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("peer_verify_toggle_button"),
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (peer.isVerified) "Unverify" else "Mark Verified")
                }
            }

            if (peer.wifiDirectAddress != null) {
                OutlinedButton(
                    onClick = onConnectWifiDirect,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("peer_wifi_connect_button"),
                ) {
                    Icon(Icons.Rounded.WifiTethering, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open High-Speed Wi-Fi Direct Link")
                }
            }
        }
    }
}
