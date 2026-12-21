package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PeerEntity
import com.example.mesh.RadioState
import com.example.ui.MeshUiState
import com.example.ui.components.FormatUtils
import com.example.ui.components.LiveMeshTopologyCanvas
import com.example.ui.components.MeshAvatar
import com.example.ui.components.RadioMetricCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.MeshThemeExtras

@Composable
fun MeshRadarScreen(
    state: MeshUiState,
    onRequestPermissions: () -> Unit,
    onToggleMesh: () -> Unit,
    onRescan: () -> Unit,
    onPeerClick: (PeerEntity) -> Unit,
    onMessagePeer: (PeerEntity) -> Unit,
    onInviteQr: () -> Unit,
    onScanQr: () -> Unit,
    onToggleTheme: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accents = MeshThemeExtras.accents
    val statusDot = when {
        !state.radio.permissionsGranted -> accents.relayAmber
        state.radio.isMeshRunning -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusLabel = when {
        !state.radio.permissionsGranted -> stringResource(R.string.mesh_status_permissions)
        state.radio.isMeshRunning -> stringResource(R.string.mesh_status_online)
        else -> stringResource(R.string.mesh_status_idle)
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Hero Banner Card
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .clip(RoundedCornerShape(24.dp)),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_mesh_hero_1797763484695),
                        contentDescription = stringResource(R.string.cd_hero_banner),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.background.copy(alpha = 0.25f),
                                        MaterialTheme.colorScheme.background.copy(alpha = 0.88f),
                                    ),
                                ),
                            ),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StatusPill(
                                label = statusLabel,
                                dotColor = statusDot,
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                                shape = CircleShape,
                            ) {
                                IconButton(
                                    onClick = onToggleTheme,
                                    modifier = Modifier.testTag("theme_toggle_button"),
                                ) {
                                    Icon(
                                        imageVector = when (state.settings.themeMode) {
                                            com.example.ui.theme.AppThemeMode.DARK -> Icons.Rounded.DarkMode
                                            com.example.ui.theme.AppThemeMode.LIGHT -> Icons.Rounded.LightMode
                                            com.example.ui.theme.AppThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                                        },
                                        contentDescription = stringResource(R.string.cd_theme_toggle),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            MeshAvatar(
                                name = state.settings.callsign,
                                avatarB64 = state.settings.avatarB64,
                                size = 46.dp,
                                borderColor = MaterialTheme.colorScheme.primary,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.displaySmall,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = "${state.settings.callsign} • ${state.identity.nodeId}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Permissions CTA Banner when needed
            if (!state.radio.permissionsGranted) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = accents.relayAmberContainer,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, accents.relayAmber.copy(alpha = 0.4f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = null,
                                    tint = accents.relayAmber,
                                )
                                Text(
                                    text = stringResource(R.string.permission_banner_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            Text(
                                text = stringResource(R.string.permission_banner_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = onRequestPermissions,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accents.relayAmber,
                                    contentColor = MaterialTheme.colorScheme.background,
                                ),
                                modifier = Modifier.testTag("grant_permissions_button"),
                            ) {
                                Text(stringResource(R.string.action_grant_permissions))
                            }
                        }
                    }
                }
            }

            // Radio telemetry trio
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RadioMetricCard(
                        title = stringResource(R.string.label_bluetooth),
                        statusLabel = state.radio.bluetoothState.label,
                        icon = Icons.Rounded.Bluetooth,
                        tint = if (state.radio.bluetoothState == RadioState.SCANNING || state.radio.bluetoothState == RadioState.ACTIVE) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.weight(1f),
                    )
                    RadioMetricCard(
                        title = stringResource(R.string.label_wifi_direct),
                        statusLabel = state.radio.wifiDirectState.label,
                        icon = Icons.Rounded.WifiTethering,
                        tint = if (state.radio.wifiDirectState == RadioState.SCANNING || state.radio.wifiDirectState == RadioState.ACTIVE) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.weight(1f),
                    )
                    RadioMetricCard(
                        title = stringResource(R.string.label_gateway_bridge),
                        statusLabel = if (state.radio.hasInternetAccess) "Ready" else "Offline",
                        icon = Icons.Rounded.Public,
                        tint = if (state.radio.hasInternetAccess) accents.verified else accents.relayAmber,
                        subtitle = if (state.gatewayPeerCount > 0) "${state.gatewayPeerCount} peer(s)" else null,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Mesh Radio Primary Action Row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            if (!state.radio.permissionsGranted) onRequestPermissions()
                            else onToggleMesh()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("toggle_mesh_button"),
                    ) {
                        Icon(
                            imageVector = if (state.radio.isMeshRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (state.radio.isMeshRunning) {
                                stringResource(R.string.action_stop_scan)
                            } else {
                                stringResource(R.string.action_start_scan)
                            },
                        )
                    }
                    OutlinedButton(
                        onClick = onRescan,
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("rescan_mesh_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.action_refresh_scan),
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_refresh_scan))
                    }
                }
            }

            // Trusted QR Invite / Join Card
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Trusted Join via QR",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = if (state.settings.trustedOnlyMesh) {
                                        "Trusted-only ON • Invites expire in 2 min"
                                    } else {
                                        "Signed invites expire after 2 minutes"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            StatusPill(
                                label = "2m TTL",
                                dotColor = accents.relayAmber,
                                containerColor = accents.relayAmberContainer,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = onInviteQr,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("mesh_invite_qr_button"),
                            ) {
                                Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.qr_action_invite))
                            }
                            Button(
                                onClick = onScanQr,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("mesh_scan_qr_button"),
                            ) {
                                Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.qr_action_scan))
                            }
                        }
                    }
                }
            }

            // Animated Topology Canvas
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, accents.cardBorder),
                ) {
                    LiveMeshTopologyCanvas(
                        localNodeId = state.identity.nodeId,
                        isScanning = state.radio.isMeshRunning,
                        peers = state.peers,
                        onPeerClick = onPeerClick,
                    )
                }
            }

            // Peers section header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.peers_section_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "${state.peers.size} found • ${state.pendingRelayCount} queued",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (state.peers.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, accents.cardBorder),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_radar_empty_1797763485111),
                                contentDescription = stringResource(R.string.cd_empty_radar),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(150.dp)
                                    .clip(RoundedCornerShape(14.dp)),
                            )
                            Text(
                                text = stringResource(R.string.empty_peers_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = stringResource(R.string.empty_peers_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(state.peers, key = { it.nodeId }) { peer ->
                    PeerListCard(
                        peer = peer,
                        onClick = { onPeerClick(peer) },
                        onMessage = { onMessagePeer(peer) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PeerListCard(
    peer: PeerEntity,
    onClick: () -> Unit,
    onMessage: () -> Unit,
) {
    val accents = MeshThemeExtras.accents
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("peer_card_${peer.nodeId}"),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            1.dp,
            if (peer.isConnected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else accents.cardBorder,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MeshAvatar(
                name = peer.displayName,
                avatarB64 = peer.avatarB64,
                size = 44.dp,
                borderColor = if (peer.hasInternetAccess) accents.verified else MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = peer.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (peer.isVerified) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = "Verified peer",
                            tint = accents.verified,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                Text(
                    text = "${peer.transport} • ${peer.hopDistance} hop • ${FormatUtils.formatClock(peer.lastSeenAt)}" +
                        (peer.rssi?.let { " • ${it}dBm" } ?: ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (peer.hasInternetAccess) {
                    Text(
                        text = "Internet Gateway Bridge",
                        style = MaterialTheme.typography.labelSmall,
                        color = accents.verified,
                    )
                }
            }

            IconButton(
                onClick = onMessage,
                modifier = Modifier.testTag("message_peer_${peer.nodeId}"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChatBubbleOutline,
                    contentDescription = "Message ${peer.displayName}",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
