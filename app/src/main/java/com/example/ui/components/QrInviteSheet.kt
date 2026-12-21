package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.mesh.GeneratedInvite
import com.example.mesh.MeshInviteToken
import com.example.ui.QrSheetTab
import com.example.ui.theme.MeshThemeExtras
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.concurrent.Executors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrInviteSheet(
    selectedTab: QrSheetTab,
    invite: GeneratedInvite?,
    channelKeyFingerprint: String,
    feedback: Pair<Boolean, String>?,
    onSelectTab: (QrSheetTab) -> Unit,
    onRegenerateInvite: () -> Unit,
    onQrScanned: (String) -> Unit,
    onQrImagePicked: (Uri) -> Unit,
    onCopyFeedback: (String) -> Unit,
    onClearFeedback: () -> Unit,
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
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
                        imageVector = Icons.Rounded.QrCode2,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.qr_sheet_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "ECDSA-signed • Trusted-only • 2 min expiry",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            // Tab switcher
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilterChip(
                    selected = selectedTab == QrSheetTab.SHOW_INVITE,
                    onClick = { onSelectTab(QrSheetTab.SHOW_INVITE) },
                    label = { Text(stringResource(R.string.qr_tab_show)) },
                    leadingIcon = {
                        Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("qr_tab_show"),
                )
                FilterChip(
                    selected = selectedTab == QrSheetTab.SCAN_JOIN,
                    onClick = { onSelectTab(QrSheetTab.SCAN_JOIN) },
                    label = { Text(stringResource(R.string.qr_tab_scan)) },
                    leadingIcon = {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("qr_tab_scan"),
                )
            }

            if (selectedTab == QrSheetTab.SHOW_INVITE) {
                ShowInviteContent(
                    invite = invite,
                    channelKeyFingerprint = channelKeyFingerprint,
                    onRegenerate = onRegenerateInvite,
                    onCopyFeedback = onCopyFeedback,
                )
            } else {
                ScanJoinContent(
                    feedback = feedback,
                    onQrScanned = onQrScanned,
                    onQrImagePicked = onQrImagePicked,
                    onClearFeedback = onClearFeedback,
                )
            }
        }
    }
}

@Composable
private fun ShowInviteContent(
    invite: GeneratedInvite?,
    channelKeyFingerprint: String,
    onRegenerate: () -> Unit,
    onCopyFeedback: (String) -> Unit,
) {
    val accents = MeshThemeExtras.accents
    val clipboard = LocalClipboardManager.current
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(invite?.token?.invId) {
        nowMs = System.currentTimeMillis()
        while (true) {
            delay(1_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val remainingMs = remember(invite?.token?.exp, nowMs) {
        if (invite == null) 0L else (invite.token.exp - nowMs).coerceAtLeast(0L)
    }
    val remainingSec = remainingMs / 1000L
    val isExpired = invite != null && remainingMs == 0L
    val progress = (remainingMs.toFloat() / MeshInviteToken.INVITE_TTL_MS.toFloat()).coerceIn(0f, 1f)

    val timerColor = when {
        isExpired -> MaterialTheme.colorScheme.error
        remainingSec <= 30L -> accents.relayAmber
        else -> MaterialTheme.colorScheme.primary
    }

    val formattedTime = String.format(Locale.US, "%02d:%02d", remainingSec / 60L, remainingSec % 60L)

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Countdown Header
        Surface(
            color = timerColor.copy(alpha = 0.14f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, timerColor.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = if (isExpired) Icons.Rounded.ErrorOutline else Icons.Rounded.Timer,
                            contentDescription = null,
                            tint = timerColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (isExpired) stringResource(R.string.qr_expired_label) else "Expires in",
                            style = MaterialTheme.typography.labelLarge,
                            color = timerColor,
                        )
                    }
                    Text(
                        text = formattedTime,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = timerColor,
                        modifier = Modifier.testTag("qr_countdown_text"),
                    )
                }
                LinearProgressIndicator(
                    progress = { progress },
                    color = timerColor,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp)),
                )
            }
        }

        // High-contrast QR container with white quiet zone
        Box(
            modifier = Modifier
                .fillMaxWidth(0.76f)
                .aspectRatio(1f)
                .clip(RoundedCornerShape(22.dp))
                .background(Color.White)
                .padding(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (invite != null) {
                val imgBitmap = remember(invite.qrBitmap) { invite.qrBitmap.asImageBitmap() }
                Image(
                    bitmap = imgBitmap,
                    contentDescription = stringResource(R.string.cd_qr_code),
                    filterQuality = FilterQuality.None,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (isExpired) 0.14f else 1f)
                        .testTag("qr_invite_image"),
                )
            }
            if (isExpired) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        text = stringResource(R.string.qr_expired_label),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.Black,
                    )
                    Text(
                        text = "Generate a fresh 2-minute invite",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.DarkGray,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        if (invite != null) {
            Text(
                text = "Host ${invite.token.nodeId} • Key $channelKeyFingerprint",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onRegenerate,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("qr_regenerate_button"),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.qr_regenerate_action))
            }
            OutlinedButton(
                onClick = {
                    if (invite != null && !isExpired) {
                        clipboard.setText(AnnotatedString(invite.encodedUri))
                        onCopyFeedback("Invite code copied (expires in $formattedTime).")
                    }
                },
                enabled = invite != null && !isExpired,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("qr_copy_button"),
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy invite code", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copy")
            }
        }

        Text(
            text = "Only devices that scan this signed QR before the 2-minute timer expires receive your channel key and are added as trusted peers.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ScanJoinContent(
    feedback: Pair<Boolean, String>?,
    onQrScanned: (String) -> Unit,
    onQrImagePicked: (Uri) -> Unit,
    onClearFeedback: () -> Unit,
) {
    val context = LocalContext.current
    val accents = MeshThemeExtras.accents
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var showPasteInput by remember { mutableStateOf(false) }
    var pasteDraft by remember { mutableStateOf("") }
    var lastDecodedValue by remember { mutableStateOf("") }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted -> hasCameraPermission = granted },
    )

    val qrPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                onClearFeedback()
                onQrImagePicked(uri)
            }
        },
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Inline verification status banner
        AnimatedVisibility(visible = feedback != null) {
            feedback?.let { (success, message) ->
                val tint = if (success) accents.verified else MaterialTheme.colorScheme.error
                val bg = if (success) accents.verifiedContainer else MaterialTheme.colorScheme.errorContainer
                Surface(
                    color = bg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, tint.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = if (success) Icons.Rounded.VerifiedUser else Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = tint,
                        )
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Camera viewfinder or permission prompt
        if (hasCameraPermission) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black),
            ) {
                CameraQrScannerView(
                    onCodeDetected = { raw ->
                        if (raw != lastDecodedValue) {
                            lastDecodedValue = raw
                            onQrScanned(raw)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                ScannerReticleOverlay(modifier = Modifier.fillMaxSize())
                Surface(
                    color = Color.Black.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp),
                ) {
                    Text(
                        text = "Align host's expiring QR code inside frame",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        } else {
            Surface(
                color = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, accents.cardBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        text = stringResource(R.string.qr_camera_permission_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = stringResource(R.string.qr_camera_permission_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Button(
                        onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                        modifier = Modifier.testTag("qr_enable_camera_button"),
                    ) {
                        Text(stringResource(R.string.qr_grant_camera))
                    }
                }
            }
        }

        // Alternative offline import options
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = {
                    qrPhotoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("qr_import_photo_button"),
            ) {
                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.qr_pick_image), maxLines = 1)
            }
            OutlinedButton(
                onClick = { showPasteInput = !showPasteInput },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("qr_toggle_paste_button"),
            ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.qr_paste_code), maxLines = 1)
            }
        }

        AnimatedVisibility(visible = showPasteInput) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = pasteDraft,
                    onValueChange = { pasteDraft = it },
                    placeholder = { Text("meshlink://join?…") },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qr_paste_input"),
                )
                Button(
                    onClick = {
                        if (pasteDraft.isNotBlank()) {
                            onQrScanned(pasteDraft)
                            pasteDraft = ""
                        }
                    },
                    enabled = pasteDraft.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qr_verify_paste_button"),
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Verify & Join Mesh")
                }
            }
        }
    }
}

@Composable
private fun ScannerReticleOverlay(modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val transition = rememberInfiniteTransition(label = "scan_line")
    val lineFraction by transition.animateFloat(
        initialValue = 0.22f,
        targetValue = 0.78f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "scan_y",
    )

    Canvas(modifier = modifier) {
        val boxSize = minOf(size.width, size.height) * 0.66f
        val left = (size.width - boxSize) / 2f
        val top = (size.height - boxSize) / 2f
        val right = left + boxSize
        val bottom = top + boxSize
        val cornerLen = 32f
        val stroke = 5f

        // Corner brackets
        drawLine(accent, Offset(left, top), Offset(left + cornerLen, top), stroke, StrokeCap.Round)
        drawLine(accent, Offset(left, top), Offset(left, top + cornerLen), stroke, StrokeCap.Round)

        drawLine(accent, Offset(right, top), Offset(right - cornerLen, top), stroke, StrokeCap.Round)
        drawLine(accent, Offset(right, top), Offset(right, top + cornerLen), stroke, StrokeCap.Round)

        drawLine(accent, Offset(left, bottom), Offset(left + cornerLen, bottom), stroke, StrokeCap.Round)
        drawLine(accent, Offset(left, bottom), Offset(left, bottom - cornerLen), stroke, StrokeCap.Round)

        drawLine(accent, Offset(right, bottom), Offset(right - cornerLen, bottom), stroke, StrokeCap.Round)
        drawLine(accent, Offset(right, bottom), Offset(right, bottom - cornerLen), stroke, StrokeCap.Round)

        // Animated horizontal laser line
        val y = size.height * lineFraction
        drawLine(
            color = accent.copy(alpha = 0.85f),
            start = Offset(left + 10f, y),
            end = Offset(right - 10f, y),
            strokeWidth = 3f,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun CameraQrScannerView(
    onCodeDetected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val reader = remember {
        MultiFormatReader().apply {
            setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
        }
    }

    val previewView = remember { PreviewView(context) }

    DisposableEffect(lifecycleOwner) {
        var resolvedProvider: ProcessCameraProvider? = null
        var disposed = false
        val future = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            if (disposed) return@Runnable
            val provider = runCatching { future.get() }.getOrNull() ?: return@Runnable
            resolvedProvider = provider
            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }
            val analysis = ImageAnalysis.Builder()
                .setTargetResolution(Size(640, 480))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also { imageAnalysis ->
                    imageAnalysis.setAnalyzer(executor) { proxy ->
                        val decoded = decodeYuvFrame(proxy, reader)
                        if (decoded != null) {
                            ContextCompat.getMainExecutor(context).execute {
                                onCodeDetected(decoded)
                            }
                        }
                        proxy.close()
                    }
                }
            runCatching {
                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis,
                )
            }
        }
        future.addListener(listener, ContextCompat.getMainExecutor(context))

        onDispose {
            disposed = true
            runCatching { resolvedProvider?.unbindAll() }
            executor.shutdown()
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}

private fun decodeYuvFrame(image: ImageProxy, reader: MultiFormatReader): String? {
    return runCatching {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val data = ByteArray(buffer.remaining())
        buffer.get(data)
        val source = PlanarYUVLuminanceSource(
            data,
            plane.rowStride,
            image.height,
            0,
            0,
            image.width,
            image.height,
            false,
        )
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        reader.decodeWithState(bitmap).text
    }.getOrNull().also {
        reader.reset()
    }
}
