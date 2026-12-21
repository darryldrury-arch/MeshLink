package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.MessageEntity
import com.example.mesh.DeliveryStatus
import com.example.mesh.MeshPacket
import com.example.ui.MeshUiState
import com.example.ui.components.FormatUtils
import com.example.ui.components.MeshAvatar
import com.example.ui.theme.MeshThemeExtras

@Composable
fun ChatScreen(
    state: MeshUiState,
    onSelectThread: (String) -> Unit,
    onSendMessage: (String, Boolean) -> Unit,
    onInspectMessage: (MessageEntity) -> Unit,
    onClearThread: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accents = MeshThemeExtras.accents
    var draft by remember { mutableStateOf("") }
    var bridgeMode by remember { mutableStateOf(false) }
    val threadMessages = state.activeThreadMessages
    val listState = rememberLazyListState()

    val selectedPeer = state.peers.firstOrNull { it.nodeId == state.selectedThreadId }

    LaunchedEffect(threadMessages.size) {
        if (threadMessages.isNotEmpty()) {
            listState.animateScrollToItem(threadMessages.lastIndex)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp),
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (selectedPeer != null) {
                        MeshAvatar(
                            name = selectedPeer.displayName,
                            avatarB64 = selectedPeer.avatarB64,
                            size = 38.dp,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedPeer?.displayName ?: stringResource(R.string.channel_broadcast_name),
                            style = MaterialTheme.typography.headlineSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = if (selectedPeer != null) "ECDH P-256 + AES-256-GCM" else stringResource(R.string.channel_broadcast_subtitle),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (threadMessages.isNotEmpty()) {
                    IconButton(
                        onClick = onClearThread,
                        modifier = Modifier.testTag("clear_chat_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Clear conversation",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Thread selector row
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                item {
                    FilterChip(
                        selected = state.selectedThreadId == MeshPacket.BROADCAST_TARGET,
                        onClick = { onSelectThread(MeshPacket.BROADCAST_TARGET) },
                        label = { Text("Broadcast") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Hub,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        modifier = Modifier.testTag("thread_chip_broadcast"),
                    )
                }
                items(state.peers, key = { it.nodeId }) { peer ->
                    FilterChip(
                        selected = state.selectedThreadId == peer.nodeId,
                        onClick = { onSelectThread(peer.nodeId) },
                        label = { Text(peer.displayName, maxLines = 1) },
                        modifier = Modifier.testTag("thread_chip_${peer.nodeId}"),
                    )
                }
            }

            HorizontalDivider(color = accents.cardBorder)

            // Messages list or empty state
            if (threadMessages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(28.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                        Text(
                            text = stringResource(R.string.chat_empty_title),
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = stringResource(R.string.chat_empty_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(threadMessages, key = { it.packetId }) { msg ->
                        val peerAvatar = state.peers.firstOrNull { it.nodeId == msg.senderNodeId }?.avatarB64.orEmpty()
                        MessageBubble(
                            message = msg,
                            senderAvatarB64 = peerAvatar,
                            onInspect = { onInspectMessage(msg) },
                        )
                    }
                }
            }

            // Composer bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, accents.cardBorder),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        FilterChip(
                            selected = bridgeMode,
                            onClick = { bridgeMode = !bridgeMode },
                            label = {
                                Text(
                                    text = if (bridgeMode) "Internet Bridge ON" else stringResource(R.string.chat_bridge_toggle),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Public,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            modifier = Modifier.testTag("bridge_toggle_chip"),
                        )
                        Text(
                            text = "Tap bubble to inspect cipher",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            placeholder = {
                                Text(
                                    stringResource(R.string.chat_input_placeholder),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            },
                            singleLine = false,
                            maxLines = 4,
                            shape = RoundedCornerShape(22.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedBorderColor = accents.cardBorder,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chat_message_input"),
                        )

                        Surface(
                            color = if (draft.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            shape = CircleShape,
                            modifier = Modifier.testTag("chat_send_button"),
                        ) {
                            IconButton(
                                onClick = {
                                    if (draft.isNotBlank()) {
                                        onSendMessage(draft, bridgeMode)
                                        draft = ""
                                    }
                                },
                                enabled = draft.isNotBlank(),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = stringResource(R.string.chat_send_cd),
                                    tint = if (draft.isNotBlank()) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(
    message: MessageEntity,
    senderAvatarB64: String,
    onInspect: () -> Unit,
) {
    val accents = MeshThemeExtras.accents
    val isOut = message.isOutgoing
    val bubbleColor = if (isOut) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val borderColor = if (isOut) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    } else {
        accents.cardBorder
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isOut) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom,
    ) {
        if (!isOut) {
            MeshAvatar(
                name = message.senderName,
                avatarB64 = senderAvatarB64,
                size = 30.dp,
                modifier = Modifier.padding(end = 8.dp, bottom = 2.dp),
            )
        }
        Surface(
            color = bubbleColor,
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isOut) 18.dp else 4.dp,
                bottomEnd = if (isOut) 4.dp else 18.dp,
            ),
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clickable(onClick = onInspect)
                .testTag("message_bubble_${message.packetId}"),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (!isOut) {
                    Text(
                        text = message.senderName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = message.body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = stringResource(R.string.cd_inspect_packet),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = FormatUtils.formatClock(message.timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (message.requiresInternetBridge) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = "Bridge relay",
                            tint = accents.verified,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                    if (message.hopCount > 0) {
                        Text(
                            text = "${message.hopCount} hop",
                            style = MaterialTheme.typography.labelSmall,
                            color = accents.relayAmber,
                        )
                    }
                    Spacer(Modifier.width(2.dp))
                    val statusTint = when (message.deliveryStatus) {
                        DeliveryStatus.DELIVERED.name -> accents.verified
                        DeliveryStatus.SENT.name -> MaterialTheme.colorScheme.primary
                        DeliveryStatus.QUEUED.name -> accents.relayAmber
                        else -> MaterialTheme.colorScheme.error
                    }
                    if (message.deliveryStatus == DeliveryStatus.QUEUED.name) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = "Queued for relay",
                            tint = statusTint,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                    Text(
                        text = message.deliveryStatus,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusTint,
                    )
                }
            }
        }
    }
}
