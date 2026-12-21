package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.crypto.CryptoSelfTestResult
import com.example.crypto.MeshCryptoEngine
import com.example.crypto.NodeIdentity
import com.example.data.MeshSettings
import com.example.data.local.FileTransferEntity
import com.example.data.local.MessageEntity
import com.example.data.local.PeerEntity
import com.example.data.local.RelayPacketEntity
import com.example.mesh.GeneratedInvite
import com.example.mesh.InviteVerificationResult
import com.example.mesh.MeshNetworkManager
import com.example.mesh.MeshPacket
import com.example.mesh.MeshRadioSnapshot
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.MeshAccentPreset
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class MeshTab {
    MESH,
    CHAT,
    FILES,
    RELAY,
    SETTINGS,
}

enum class QrSheetTab {
    SHOW_INVITE,
    SCAN_JOIN,
}

data class MeshUiState(
    val identity: NodeIdentity,
    val radio: MeshRadioSnapshot,
    val settings: MeshSettings,
    val peers: List<PeerEntity>,
    val messages: List<MessageEntity>,
    val fileTransfers: List<FileTransferEntity>,
    val relayPackets: List<RelayPacketEntity>,
    val lastSelfTest: CryptoSelfTestResult?,
    val selectedThreadId: String,
    val isBusy: Boolean,
) {
    val pendingRelayCount: Int
        get() = relayPackets.count { !it.isRelayed }

    val connectedPeerCount: Int
        get() = peers.count { it.isConnected }

    val gatewayPeerCount: Int
        get() = peers.count { it.hasInternetAccess }

    val activeThreadMessages: List<MessageEntity>
        get() = messages
            .filter { it.threadId == selectedThreadId }
            .sortedBy { it.timestamp }
}

class MeshViewModel(application: Application) : AndroidViewModel(application) {

    private val manager = MeshNetworkManager(application)

    private val _selectedTab = MutableStateFlow(MeshTab.MESH)
    val selectedTab: StateFlow<MeshTab> = _selectedTab.asStateFlow()

    private val _selectedThreadId = MutableStateFlow(MeshPacket.BROADCAST_TARGET)
    private val _isBusy = MutableStateFlow(false)

    private val _inspectedMessage = MutableStateFlow<MessageEntity?>(null)
    val inspectedMessage: StateFlow<MessageEntity?> = _inspectedMessage.asStateFlow()

    private val _inspectedPeer = MutableStateFlow<PeerEntity?>(null)
    val inspectedPeer: StateFlow<PeerEntity?> = _inspectedPeer.asStateFlow()

    private val _showQrSheet = MutableStateFlow(false)
    val showQrSheet: StateFlow<Boolean> = _showQrSheet.asStateFlow()

    private val _qrSheetTab = MutableStateFlow(QrSheetTab.SHOW_INVITE)
    val qrSheetTab: StateFlow<QrSheetTab> = _qrSheetTab.asStateFlow()

    private val _activeInvite = MutableStateFlow<GeneratedInvite?>(null)
    val activeInvite: StateFlow<GeneratedInvite?> = _activeInvite.asStateFlow()

    private val _qrFeedback = MutableStateFlow<Pair<Boolean, String>?>(null)
    val qrFeedback: StateFlow<Pair<Boolean, String>?> = _qrFeedback.asStateFlow()

    private val _toastEvent = MutableSharedFlow<String>()
    val toastEvent: SharedFlow<String> = _toastEvent.asSharedFlow()

    private val defaultSettings = MeshSettings(
        callsign = Build.MODEL?.takeIf { it.isNotBlank() }?.take(20) ?: "Field-Node",
        avatarB64 = "",
        channelPassphrase = MeshCryptoEngine.DEFAULT_MESH_PASSPHRASE,
        autoRelayEnabled = true,
        maxRelayHops = 5,
        themeMode = AppThemeMode.SYSTEM,
        accentPreset = MeshAccentPreset.CYAN,
    )

    private data class CoreBundle(
        val identity: NodeIdentity,
        val radio: MeshRadioSnapshot,
        val settings: MeshSettings,
        val peers: List<PeerEntity>,
        val messages: List<MessageEntity>,
    )

    private val coreFlow = combine(
        manager.identity,
        manager.radioState,
        manager.settings,
        manager.peers,
        manager.allMessages,
    ) { identity, radio, settings, peers, messages ->
        CoreBundle(identity, radio, settings, peers, messages)
    }

    val uiState: StateFlow<MeshUiState> = combine(
        coreFlow,
        manager.fileTransfers,
        manager.relayPackets,
        manager.lastSelfTest,
        combine(_selectedThreadId, _isBusy) { tid, busy -> tid to busy },
    ) { core, files, relays, selfTest, (tid, busy) ->
        MeshUiState(
            identity = core.identity,
            radio = core.radio,
            settings = core.settings,
            peers = core.peers,
            messages = core.messages,
            fileTransfers = files,
            relayPackets = relays,
            lastSelfTest = selfTest,
            selectedThreadId = tid,
            isBusy = busy,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MeshUiState(
            identity = manager.identity.value,
            radio = manager.radioState.value,
            settings = defaultSettings,
            peers = emptyList(),
            messages = emptyList(),
            fileTransfers = emptyList(),
            relayPackets = emptyList(),
            lastSelfTest = null,
            selectedThreadId = MeshPacket.BROADCAST_TARGET,
            isBusy = false,
        ),
    )

    fun selectTab(tab: MeshTab) {
        _selectedTab.value = tab
    }

    fun openThread(threadId: String) {
        _selectedThreadId.value = threadId
        _selectedTab.value = MeshTab.CHAT
    }

    fun selectThread(threadId: String) {
        _selectedThreadId.value = threadId
    }

    fun inspectMessage(message: MessageEntity?) {
        _inspectedMessage.value = message
    }

    fun inspectPeer(peer: PeerEntity?) {
        _inspectedPeer.value = peer
    }

    fun openQrSheet(tab: QrSheetTab) {
        _qrFeedback.value = null
        _qrSheetTab.value = tab
        _showQrSheet.value = true
        if (tab == QrSheetTab.SHOW_INVITE) {
            regenerateInvite()
        }
    }

    fun selectQrTab(tab: QrSheetTab) {
        _qrFeedback.value = null
        _qrSheetTab.value = tab
        if (tab == QrSheetTab.SHOW_INVITE && _activeInvite.value == null) {
            regenerateInvite()
        }
    }

    fun closeQrSheet() {
        _showQrSheet.value = false
        _qrFeedback.value = null
    }

    fun regenerateInvite() {
        viewModelScope.launch {
            _activeInvite.value = manager.generateInviteQr()
        }
    }

    fun joinWithQrPayload(rawText: String) {
        viewModelScope.launch {
            val res = manager.joinFromQrPayload(rawText)
            when (res) {
                is InviteVerificationResult.Valid -> {
                    val msg = "Joined trusted mesh with ${res.token.name} (${res.token.nodeId})."
                    _qrFeedback.value = true to msg
                    emitToast(msg)
                }
                is InviteVerificationResult.Expired -> {
                    _qrFeedback.value = false to "Invite expired ${res.expiredSecondsAgo}s ago (2-minute limit). Ask host to refresh."
                }
                InviteVerificationResult.InvalidSignature -> {
                    _qrFeedback.value = false to "Signature check failed — invite may be tampered or forged."
                }
                InviteVerificationResult.AlreadyUsed -> {
                    _qrFeedback.value = false to "This invite QR was already used. Request a fresh QR code."
                }
                InviteVerificationResult.SelfInvite -> {
                    _qrFeedback.value = false to "That is your own node's invite QR."
                }
                is InviteVerificationResult.Malformed -> {
                    _qrFeedback.value = false to res.reason
                }
            }
        }
    }

    fun joinWithQrImageUri(uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            val decoded = manager.decodeQrFromUri(uri)
            _isBusy.value = false
            if (decoded == null) {
                _qrFeedback.value = false to "No readable QR code found in the selected photo."
            } else {
                joinWithQrPayload(decoded)
            }
        }
    }

    fun setTrustedOnlyMesh(enabled: Boolean) {
        viewModelScope.launch {
            manager.setTrustedOnlyMesh(enabled)
        }
    }

    fun clearQrFeedback() {
        _qrFeedback.value = null
    }

    fun onPermissionsResult() {
        manager.refreshRadioStatus()
        if (manager.radioState.value.permissionsGranted) {
            manager.startMesh()
            emitToast("Nearby radio access granted. Mesh discovery active.")
        } else {
            emitToast("Some radio permissions were denied. Offline vault remains available.")
        }
    }

    fun refreshStatus() {
        manager.refreshRadioStatus()
    }

    fun toggleMesh() {
        if (manager.radioState.value.isMeshRunning) {
            manager.pauseMesh()
            emitToast("Mesh radios paused.")
        } else {
            manager.startMesh()
            emitToast("Starting Bluetooth & Wi-Fi Direct discovery.")
        }
    }

    fun rescanPeers() {
        manager.rescanPeers()
        emitToast("Scanning for nearby MeshLink nodes…")
    }

    fun connectWifiPeer(deviceAddress: String) {
        manager.connectWifiDirectPeer(deviceAddress)
        emitToast("Sending Wi-Fi Direct invite…")
    }

    fun sendMessage(text: String, requiresInternetBridge: Boolean) {
        val threadId = _selectedThreadId.value
        viewModelScope.launch {
            val ok = if (threadId == MeshPacket.BROADCAST_TARGET) {
                manager.sendBroadcastMessage(text, requiresInternetBridge)
            } else {
                manager.sendDirectMessage(threadId, text, requiresInternetBridge)
            }
            if (ok) {
                val activeLinks = manager.radioState.value.activeLinksCount
                emitToast(
                    if (activeLinks > 0) "Encrypted & transmitted to mesh."
                    else "Encrypted & queued for store-and-forward relay.",
                )
            }
        }
    }

    fun shareFile(uri: Uri, targetNodeId: String = MeshPacket.BROADCAST_TARGET) {
        viewModelScope.launch {
            _isBusy.value = true
            val ok = manager.stageAndSendFile(uri, targetNodeId)
            _isBusy.value = false
            emitToast(
                if (ok) "File encrypted into 16 KB AES-GCM chunks."
                else "Could not stage file (check 10 MB limit).",
            )
        }
    }

    fun deleteFile(transfer: FileTransferEntity) {
        viewModelScope.launch {
            manager.deleteFileTransfer(transfer)
            emitToast("Removed '${transfer.fileName}' from vault.")
        }
    }

    fun buildFileViewIntent(transfer: FileTransferEntity): Intent? =
        manager.buildSafeFileIntent(transfer, Intent.ACTION_VIEW)

    fun buildFileShareIntent(transfer: FileTransferEntity): Intent? =
        manager.buildSafeFileIntent(transfer, Intent.ACTION_SEND)

    fun flushRelays() {
        viewModelScope.launch {
            val count = manager.flushPendingRelays()
            emitToast(
                if (count > 0) "Forwarded $count packet(s) to connected peers."
                else "No peers connected yet — packets remain safely queued.",
            )
        }
    }

    fun setPeerVerified(nodeId: String, verified: Boolean) {
        viewModelScope.launch {
            manager.verifyPeer(nodeId, verified)
            _inspectedPeer.value = _inspectedPeer.value?.let {
                if (it.nodeId == nodeId) it.copy(isVerified = verified) else it
            }
            emitToast(if (verified) "Peer safety number marked verified." else "Verification cleared.")
        }
    }

    fun clearActiveThread() {
        viewModelScope.launch {
            manager.clearThread(_selectedThreadId.value)
            emitToast("Conversation cleared from local device.")
        }
    }

    fun updateCallsign(name: String) {
        viewModelScope.launch {
            manager.updateDisplayName(name)
            emitToast("Mesh username updated & broadcast.")
        }
    }

    fun updateProfilePicture(uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            val ok = manager.updateProfilePicture(uri)
            _isBusy.value = false
            emitToast(
                if (ok) "Profile picture updated & synced to mesh."
                else "Could not process selected photo.",
            )
        }
    }

    fun removeProfilePicture() {
        viewModelScope.launch {
            manager.clearProfilePicture()
            emitToast("Profile picture removed.")
        }
    }

    fun updatePassphrase(passphrase: String) {
        viewModelScope.launch {
            manager.preferences.updatePassphrase(passphrase)
            emitToast("Mesh broadcast channel key rotated.")
        }
    }

    fun passphraseFingerprint(passphrase: String): String =
        manager.crypto.derivePassphraseFingerprint(passphrase)

    fun setAutoRelay(enabled: Boolean) {
        viewModelScope.launch {
            manager.preferences.setAutoRelay(enabled)
        }
    }

    fun setMaxRelayHops(hops: Int) {
        viewModelScope.launch {
            manager.preferences.setMaxRelayHops(hops)
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            manager.preferences.setThemeMode(mode)
        }
    }

    fun setAccentPreset(preset: MeshAccentPreset) {
        viewModelScope.launch {
            manager.preferences.setAccentPreset(preset)
        }
    }

    fun toggleDarkTheme() {
        val next = when (uiState.value.settings.themeMode) {
            AppThemeMode.DARK -> AppThemeMode.LIGHT
            AppThemeMode.LIGHT -> AppThemeMode.SYSTEM
            AppThemeMode.SYSTEM -> AppThemeMode.DARK
        }
        setThemeMode(next)
    }

    fun rotateIdentity() {
        viewModelScope.launch {
            manager.rotateDeviceIdentity()
            emitToast("Generated new EC P-256 node identity key.")
        }
    }

    fun runCryptoSelfTest() {
        viewModelScope.launch {
            _isBusy.value = true
            val result = manager.runCryptoSelfTest()
            _isBusy.value = false
            emitToast(
                if (result.passed) "ECDH + AES-256-GCM verified in ${result.elapsedMs} ms."
                else "Crypto self-test failed.",
            )
        }
    }

    private fun emitToast(message: String) {
        viewModelScope.launch {
            _toastEvent.emit(message)
        }
    }

    override fun onCleared() {
        super.onCleared()
        manager.shutdown()
    }
}
