package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mesh.MeshPermissionHelper
import com.example.ui.MeshTab
import com.example.ui.MeshViewModel
import com.example.ui.QrSheetTab
import com.example.ui.components.PacketEnvelopeSheet
import com.example.ui.components.PeerDetailSheet
import com.example.ui.components.QrInviteSheet
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.MeshRadarScreen
import com.example.ui.screens.RelaySecurityScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MeshLinkTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: MeshViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            MeshLinkTheme(
                themeMode = state.settings.themeMode,
                accentPreset = state.settings.accentPreset,
            ) {
                MeshLinkApp(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshStatus()
    }
}

private data class NavDestination(
    val tab: MeshTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val meshDestinations = listOf(
    NavDestination(
        tab = MeshTab.MESH,
        labelRes = R.string.nav_mesh,
        selectedIcon = Icons.Rounded.Hub,
        unselectedIcon = Icons.Outlined.Hub,
        testTag = "nav_mesh_tab",
    ),
    NavDestination(
        tab = MeshTab.CHAT,
        labelRes = R.string.nav_chat,
        selectedIcon = Icons.Rounded.ChatBubble,
        unselectedIcon = Icons.Outlined.ChatBubbleOutline,
        testTag = "nav_chat_tab",
    ),
    NavDestination(
        tab = MeshTab.FILES,
        labelRes = R.string.nav_files,
        selectedIcon = Icons.Rounded.Folder,
        unselectedIcon = Icons.Outlined.Folder,
        testTag = "nav_files_tab",
    ),
    NavDestination(
        tab = MeshTab.RELAY,
        labelRes = R.string.nav_relay,
        selectedIcon = Icons.Rounded.Security,
        unselectedIcon = Icons.Outlined.Security,
        testTag = "nav_relay_tab",
    ),
    NavDestination(
        tab = MeshTab.SETTINGS,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Rounded.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_settings_tab",
    ),
)

@Composable
private fun MeshLinkApp(viewModel: MeshViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val inspectedMessage by viewModel.inspectedMessage.collectAsStateWithLifecycle()
    val inspectedPeer by viewModel.inspectedPeer.collectAsStateWithLifecycle()
    val showQrSheet by viewModel.showQrSheet.collectAsStateWithLifecycle()
    val qrSheetTab by viewModel.qrSheetTab.collectAsStateWithLifecycle()
    val activeInvite by viewModel.activeInvite.collectAsStateWithLifecycle()
    val qrFeedback by viewModel.qrFeedback.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.onPermissionsResult()
    }

    val requestRadioPermissions: () -> Unit = {
        permissionLauncher.launch(MeshPermissionHelper.requiredPermissions().toTypedArray())
    }

    LaunchedEffect(Unit) {
        viewModel.toastEvent.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    // Back gesture returns secondary tabs to the primary Mesh Radar screen.
    BackHandler(enabled = selectedTab != MeshTab.MESH) {
        viewModel.selectTab(MeshTab.MESH)
    }

    val passphraseFp by androidx.compose.runtime.produceState(
        initialValue = "•••• •••• •••• ••••",
        key1 = state.settings.channelPassphrase,
    ) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            viewModel.passphraseFingerprint(state.settings.channelPassphrase)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp,
                    ) {
                        meshDestinations.forEach { dest ->
                            val selected = selectedTab == dest.tab
                            val badgeCount = when (dest.tab) {
                                MeshTab.RELAY -> state.pendingRelayCount
                                MeshTab.MESH -> state.connectedPeerCount
                                else -> 0
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (badgeCount > 0) {
                                                Badge(
                                                    containerColor = if (dest.tab == MeshTab.RELAY) {
                                                        MaterialTheme.colorScheme.secondary
                                                    } else {
                                                        MaterialTheme.colorScheme.primary
                                                    },
                                                ) {
                                                    Text(badgeCount.toString())
                                                }
                                            }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes),
                                        )
                                    }
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                ),
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        meshDestinations.forEach { dest ->
                            val selected = selectedTab == dest.tab
                            val badgeCount = when (dest.tab) {
                                MeshTab.RELAY -> state.pendingRelayCount
                                MeshTab.MESH -> state.connectedPeerCount
                                else -> 0
                            }
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (badgeCount > 0) {
                                                Badge { Text(badgeCount.toString()) }
                                            }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes),
                                        )
                                    }
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag("${dest.testTag}_rail"),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    Crossfade(targetState = selectedTab, label = "tab_crossfade") { tab ->
                        when (tab) {
                            MeshTab.MESH -> MeshRadarScreen(
                                state = state,
                                onRequestPermissions = requestRadioPermissions,
                                onToggleMesh = viewModel::toggleMesh,
                                onRescan = viewModel::rescanPeers,
                                onPeerClick = { viewModel.inspectPeer(it) },
                                onMessagePeer = { viewModel.openThread(it.nodeId) },
                                onInviteQr = { viewModel.openQrSheet(QrSheetTab.SHOW_INVITE) },
                                onScanQr = { viewModel.openQrSheet(QrSheetTab.SCAN_JOIN) },
                                onToggleTheme = viewModel::toggleDarkTheme,
                            )

                            MeshTab.CHAT -> ChatScreen(
                                state = state,
                                onSelectThread = viewModel::selectThread,
                                onSendMessage = viewModel::sendMessage,
                                onInspectMessage = { viewModel.inspectMessage(it) },
                                onClearThread = viewModel::clearActiveThread,
                            )

                            MeshTab.FILES -> FilesScreen(
                                state = state,
                                onShareFileUri = viewModel::shareFile,
                                onDeleteFile = viewModel::deleteFile,
                                onBuildViewIntent = viewModel::buildFileViewIntent,
                                onBuildShareIntent = viewModel::buildFileShareIntent,
                            )

                            MeshTab.RELAY -> RelaySecurityScreen(
                                state = state,
                                passphraseFingerprint = passphraseFp,
                                onFlushRelays = viewModel::flushRelays,
                                onSetAutoRelay = viewModel::setAutoRelay,
                                onSetTrustedOnly = viewModel::setTrustedOnlyMesh,
                                onSetMaxHops = viewModel::setMaxRelayHops,
                                onOpenInviteQr = { viewModel.openQrSheet(QrSheetTab.SHOW_INVITE) },
                                onUpdateCallsign = viewModel::updateCallsign,
                                onUpdatePassphrase = viewModel::updatePassphrase,
                                onRotateIdentity = viewModel::rotateIdentity,
                                onRunSelfTest = viewModel::runCryptoSelfTest,
                                onCopyFeedback = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                },
                            )

                            MeshTab.SETTINGS -> SettingsScreen(
                                state = state,
                                onSaveDisplayName = viewModel::updateCallsign,
                                onPickProfilePhoto = viewModel::updateProfilePicture,
                                onRemoveProfilePhoto = viewModel::removeProfilePicture,
                                onSelectThemeMode = viewModel::setThemeMode,
                                onSelectAccentPreset = viewModel::setAccentPreset,
                                onSetTrustedOnly = viewModel::setTrustedOnlyMesh,
                                onOpenInviteQr = { viewModel.openQrSheet(QrSheetTab.SHOW_INVITE) },
                            )
                        }
                    }
                }
            }
        }
    }

    inspectedMessage?.let { msg ->
        PacketEnvelopeSheet(
            message = msg,
            onDismiss = { viewModel.inspectMessage(null) },
        )
    }

    inspectedPeer?.let { peer ->
        PeerDetailSheet(
            peer = peer,
            onVerifyToggle = { verified -> viewModel.setPeerVerified(peer.nodeId, verified) },
            onOpenDirectChat = {
                viewModel.inspectPeer(null)
                viewModel.openThread(peer.nodeId)
            },
            onConnectWifiDirect = {
                peer.wifiDirectAddress?.let { viewModel.connectWifiPeer(it) }
                viewModel.inspectPeer(null)
            },
            onDismiss = { viewModel.inspectPeer(null) },
        )
    }

    if (showQrSheet) {
        QrInviteSheet(
            selectedTab = qrSheetTab,
            invite = activeInvite,
            channelKeyFingerprint = passphraseFp,
            feedback = qrFeedback,
            onSelectTab = viewModel::selectQrTab,
            onRegenerateInvite = viewModel::regenerateInvite,
            onQrScanned = viewModel::joinWithQrPayload,
            onQrImagePicked = viewModel::joinWithQrImageUri,
            onCopyFeedback = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            },
            onClearFeedback = viewModel::clearQrFeedback,
            onDismiss = viewModel::closeQrSheet,
        )
    }
}
