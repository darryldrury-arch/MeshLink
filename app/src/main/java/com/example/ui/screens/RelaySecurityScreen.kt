package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.RelayPacketEntity
import com.example.ui.MeshUiState
import com.example.ui.components.FormatUtils
import com.example.ui.components.StatusPill
import com.example.ui.theme.MeshThemeExtras
import com.example.ui.theme.MonoBodyStyle

@Composable
fun RelaySecurityScreen(
    state: MeshUiState,
    passphraseFingerprint: String,
    onFlushRelays: () -> Unit,
    onSetAutoRelay: (Boolean) -> Unit,
    onSetTrustedOnly: (Boolean) -> Unit,
    onSetMaxHops: (Int) -> Unit,
    onOpenInviteQr: () -> Unit,
    onUpdateCallsign: (String) -> Unit,
    onUpdatePassphrase: (String) -> Unit,
    onRotateIdentity: () -> Unit,
    onRunSelfTest: () -> Unit,
    onCopyFeedback: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accents = MeshThemeExtras.accents
    val clipboard = LocalClipboardManager.current
    var showCallsignDialog by remember { mutableStateOf(false) }
    var showPassphraseDialog by remember { mutableStateOf(false) }
    var showRotateConfirm by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Text(stringResource(R.string.relay_title), style = MaterialTheme.typography.headlineMedium)
            }

            // Store-and-Forward Relay Control Card
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, accents.cardBorder),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.relay_queue_title),
                                style = MaterialTheme.typography.titleLarge,
                            )
                            StatusPill(
                                label = "${state.pendingRelayCount} pending",
                                dotColor = if (state.pendingRelayCount > 0) accents.relayAmber else accents.verified,
                                containerColor = if (state.pendingRelayCount > 0) accents.relayAmberContainer else accents.verifiedContainer,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Automatic Multi-Hop Relay", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Forward encrypted packets for out-of-range peers",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state.settings.autoRelayEnabled,
                                onCheckedChange = onSetAutoRelay,
                                modifier = Modifier.testTag("auto_relay_switch"),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.qr_trusted_only_title), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    stringResource(R.string.qr_trusted_only_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state.settings.trustedOnlyMesh,
                                onCheckedChange = onSetTrustedOnly,
                                modifier = Modifier.testTag("trusted_only_switch"),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text("Max Hop TTL", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Bounds flooding across mesh",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                IconButton(
                                    onClick = { onSetMaxHops(state.settings.maxRelayHops - 1) },
                                    modifier = Modifier.testTag("decrease_hops_button"),
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease max hops")
                                }
                                Text(
                                    text = "${state.settings.maxRelayHops}",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                IconButton(
                                    onClick = { onSetMaxHops(state.settings.maxRelayHops + 1) },
                                    modifier = Modifier.testTag("increase_hops_button"),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Increase max hops")
                                }
                            }
                        }

                        Button(
                            onClick = onFlushRelays,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("flush_relays_button"),
                        ) {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.relay_flush_action))
                        }

                        if (state.relayPackets.isEmpty()) {
                            Text(
                                text = stringResource(R.string.relay_queue_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            HorizontalDivider(color = accents.cardBorder)
                            state.relayPackets.take(5).forEach { pkt ->
                                RelayPacketRow(pkt)
                            }
                        }
                    }
                }
            }

            // Node Identity & Keystore Key Card
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, accents.cardBorder),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = stringResource(R.string.relay_identity_title),
                                style = MaterialTheme.typography.titleLarge,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Callsign", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(state.settings.callsign, style = MaterialTheme.typography.titleMedium)
                            }
                            IconButton(
                                onClick = { showCallsignDialog = true },
                                modifier = Modifier.testTag("edit_callsign_button"),
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit callsign")
                            }
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, accents.cardBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "${state.identity.nodeId} • ${state.identity.algorithm}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = state.identity.fingerprint,
                                        style = MonoBodyStyle,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(state.identity.fingerprint))
                                        onCopyFeedback("Node fingerprint copied.")
                                    },
                                    modifier = Modifier.testTag("copy_fingerprint_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = stringResource(R.string.cd_copy_fingerprint),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { showPassphraseDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("edit_passphrase_button"),
                            ) {
                                Text("Channel Key")
                            }
                            OutlinedButton(
                                onClick = { showRotateConfirm = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("rotate_identity_button"),
                            ) {
                                Text("Rotate Node Key")
                            }
                        }
                        Text(
                            text = "Broadcast key ID: $passphraseFingerprint (PBKDF2-HMAC-SHA256)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = onOpenInviteQr,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("relay_show_invite_qr_button"),
                        ) {
                            Text("Show 2-Minute Invite QR")
                        }
                    }
                }
            }

            // Live Crypto Self-Test Card
            item {
                val result = state.lastSelfTest
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(
                        1.dp,
                        if (result?.passed == true) accents.verified.copy(alpha = 0.5f) else accents.cardBorder,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (result?.passed == true) Icons.Rounded.VerifiedUser else Icons.Rounded.Security,
                                contentDescription = null,
                                tint = if (result?.passed == true) accents.verified else MaterialTheme.colorScheme.primary,
                            )
                            Text(stringResource(R.string.relay_self_test_title), style = MaterialTheme.typography.titleLarge)
                        }
                        Text(
                            text = "Runs a real local ECDH P-256 handshake, HKDF-SHA256 derivation, AES-256-GCM seal/open, and tampered-AAD rejection check.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (result != null) {
                            Surface(
                                color = if (result.passed) accents.verifiedContainer else MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = if (result.passed) "PASSED • ${result.elapsedMs} ms" else "FAILED",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (result.passed) accents.verified else MaterialTheme.colorScheme.error,
                                    )
                                    Text(
                                        text = result.detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "Digest: ${result.digestPrefix} • Safety # ${result.safetyNumberSample}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = onRunSelfTest,
                            enabled = !state.isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("run_crypto_selftest_button"),
                        ) {
                            Text(stringResource(R.string.relay_self_test_action))
                        }
                    }
                }
            }

            // Live Radio Diagnostics Log
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(stringResource(R.string.relay_diagnostics_title), style = MaterialTheme.typography.titleMedium)
                }
            }

            item {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, accents.cardBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (state.radio.logs.isEmpty()) {
                            Text(
                                text = "Radio telemetry events appear here when MeshLink scans, encrypts, or relays packets.",
                                style = MonoBodyStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            state.radio.logs.take(10).forEach { entry ->
                                Text(
                                    text = "[${FormatUtils.formatClock(entry.timestamp)}] ${entry.message}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCallsignDialog) {
        var input by remember { mutableStateOf(state.settings.callsign) }
        AlertDialog(
            onDismissRequest = { showCallsignDialog = false },
            title = { Text("Node Callsign") },
            text = {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(24) },
                    singleLine = true,
                    label = { Text("Visible name on mesh") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateCallsign(input)
                    showCallsignDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showCallsignDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showPassphraseDialog) {
        var input by remember { mutableStateOf(state.settings.channelPassphrase) }
        AlertDialog(
            onDismissRequest = { showPassphraseDialog = false },
            title = { Text("Mesh Broadcast Key") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Devices with the same passphrase share the PBKDF2-derived AES-256-GCM key for broadcast channel messages.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it.take(128) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        label = { Text("Shared Passphrase") },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdatePassphrase(input)
                    showPassphraseDialog = false
                }) { Text("Rotate Key") }
            },
            dismissButton = {
                TextButton(onClick = { showPassphraseDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showRotateConfirm) {
        AlertDialog(
            onDismissRequest = { showRotateConfirm = false },
            title = { Text("Rotate EC P-256 Identity?") },
            text = {
                Text("This generates a new Keystore-protected identity key pair and node ID. Previously verified peers will need to re-verify your new safety number.")
            },
            confirmButton = {
                TextButton(onClick = {
                    onRotateIdentity()
                    showRotateConfirm = false
                }) { Text("Rotate") }
            },
            dismissButton = {
                TextButton(onClick = { showRotateConfirm = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun RelayPacketRow(packet: RelayPacketEntity) {
    val accents = MeshThemeExtras.accents
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            if (packet.requiresInternetBridge) {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = "Internet bridge packet",
                    tint = accents.verified,
                    modifier = Modifier.size(16.dp),
                )
            }
            Column {
                Text(
                    text = "${packet.packetType} • ${packet.packetId.take(8)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "TTL ${packet.ttlRemaining} • hop ${packet.hopCount} • attempts ${packet.forwardAttempts}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = if (packet.isRelayed) "Sent" else "Queued",
            style = MaterialTheme.typography.labelSmall,
            color = if (packet.isRelayed) accents.verified else accents.relayAmber,
        )
    }
}
