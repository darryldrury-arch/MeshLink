package com.example.mesh

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64
import com.example.crypto.MeshCryptoEngine
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Signed, expiring trusted-network invite carried inside a QR code.
 * Expires strictly 2 minutes (120 seconds) after issuance and is cryptographically bound
 * to the host node's EC P-256 identity key via SHA256withECDSA.
 */
@JsonClass(generateAdapter = true)
data class MeshInviteToken(
    val v: Int = PROTOCOL_VERSION,
    val invId: String,
    val nodeId: String,
    val name: String,
    val pubKey: String,
    val passphrase: String,
    val iat: Long,
    val exp: Long,
    val sig: String,
) {
    fun canonicalBytes(): ByteArray {
        val canonical = "$v|$invId|$nodeId|$name|$pubKey|$passphrase|$iat|$exp"
        return canonical.toByteArray(StandardCharsets.UTF_8)
    }

    companion object {
        const val PROTOCOL_VERSION = 1
        const val INVITE_TTL_MS = 120_000L // Strictly 2 minutes
        const val MAX_ACCEPTED_TTL_MS = 125_000L // Small grace for rounding only
        const val MAX_FUTURE_SKEW_MS = 30_000L
        const val MAX_RAW_LENGTH = 4096
        const val URI_PREFIX = "meshlink://join?"
    }
}

data class GeneratedInvite(
    val token: MeshInviteToken,
    val encodedUri: String,
    val qrBitmap: Bitmap,
)

sealed interface InviteVerificationResult {
    data class Valid(val token: MeshInviteToken) : InviteVerificationResult
    data class Expired(val expiredSecondsAgo: Long) : InviteVerificationResult
    data object InvalidSignature : InviteVerificationResult
    data object SelfInvite : InviteVerificationResult
    data object AlreadyUsed : InviteVerificationResult
    data class Malformed(val reason: String) : InviteVerificationResult
}

object MeshQrCodec {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val adapter = moshi.adapter(MeshInviteToken::class.java)

    fun createSignedInvite(
        crypto: MeshCryptoEngine,
        callsign: String,
        channelPassphrase: String,
        qrSizePx: Int = 640,
        nowMs: Long = System.currentTimeMillis(),
    ): GeneratedInvite {
        val identity = crypto.getOrCreateIdentity()
        val unsigned = MeshInviteToken(
            v = MeshInviteToken.PROTOCOL_VERSION,
            invId = UUID.randomUUID().toString(),
            nodeId = identity.nodeId,
            name = callsign.trim().ifBlank { "MeshLink Node" }.take(24),
            pubKey = identity.publicKeyB64,
            passphrase = channelPassphrase.trim().ifBlank { MeshCryptoEngine.DEFAULT_MESH_PASSPHRASE },
            iat = nowMs,
            exp = nowMs + MeshInviteToken.INVITE_TTL_MS,
            sig = "",
        )
        val signature = crypto.signData(unsigned.canonicalBytes())
        val signed = unsigned.copy(sig = signature)
        val jsonBytes = adapter.toJson(signed).toByteArray(StandardCharsets.UTF_8)
        val b64 = Base64.encodeToString(jsonBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val uri = "${MeshInviteToken.URI_PREFIX}$b64"
        val bitmap = renderQrBitmap(uri, qrSizePx)
        return GeneratedInvite(
            token = signed,
            encodedUri = uri,
            qrBitmap = bitmap,
        )
    }

    fun verifyInvite(
        rawInput: String,
        crypto: MeshCryptoEngine,
        usedInviteIds: Set<String>,
        nowMs: Long = System.currentTimeMillis(),
    ): InviteVerificationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed.length > MeshInviteToken.MAX_RAW_LENGTH) {
            return InviteVerificationResult.Malformed("Invite code is empty or too large.")
        }
        if (!trimmed.startsWith(MeshInviteToken.URI_PREFIX)) {
            return InviteVerificationResult.Malformed("Not a MeshLink trusted invite QR.")
        }

        val b64 = trimmed.removePrefix(MeshInviteToken.URI_PREFIX)
        val json = runCatching {
            val bytes = Base64.decode(b64, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            String(bytes, StandardCharsets.UTF_8)
        }.getOrNull() ?: return InviteVerificationResult.Malformed("Corrupted QR payload encoding.")

        val token = runCatching { adapter.fromJson(json) }.getOrNull()
            ?: return InviteVerificationResult.Malformed("Invalid invite format.")

        if (token.v != MeshInviteToken.PROTOCOL_VERSION) {
            return InviteVerificationResult.Malformed("Unsupported invite version (${token.v}).")
        }
        if (token.invId.isBlank() || token.pubKey.isBlank() || token.passphrase.isBlank()) {
            return InviteVerificationResult.Malformed("Missing required invite security fields.")
        }

        // Prevent forged long-lived invites claiming more than 2 minutes.
        if (token.exp <= token.iat || (token.exp - token.iat) > MeshInviteToken.MAX_ACCEPTED_TTL_MS) {
            return InviteVerificationResult.Malformed("Invite lifetime exceeds the 2-minute security limit.")
        }

        if (token.iat > nowMs + MeshInviteToken.MAX_FUTURE_SKEW_MS) {
            return InviteVerificationResult.Malformed("Device clock mismatch — invite timestamp is in the future.")
        }

        if (nowMs > token.exp) {
            val ago = ((nowMs - token.exp) / 1000L).coerceAtLeast(1L)
            return InviteVerificationResult.Expired(ago)
        }

        if (token.nodeId == crypto.getOrCreateIdentity().nodeId) {
            return InviteVerificationResult.SelfInvite
        }

        if (usedInviteIds.contains(token.invId)) {
            return InviteVerificationResult.AlreadyUsed
        }

        // Bind claimed nodeId cryptographically to embedded public key.
        val derivedNodeId = runCatching {
            val pubBytes = Base64.decode(token.pubKey, Base64.NO_WRAP)
            crypto.computeNodeId(pubBytes)
        }.getOrNull()
        if (derivedNodeId == null || derivedNodeId != token.nodeId) {
            return InviteVerificationResult.InvalidSignature
        }

        val validSig = crypto.verifySignature(
            data = token.canonicalBytes(),
            signatureB64 = token.sig,
            peerPubKeyB64 = token.pubKey,
        )
        return if (validSig) {
            InviteVerificationResult.Valid(token)
        } else {
            InviteVerificationResult.InvalidSignature
        }
    }

    fun renderQrBitmap(content: String, sizePx: Int = 640): Bitmap {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 2,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val offset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[offset + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        return Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.ARGB_8888)
    }

    fun decodeQrFromBitmap(bitmap: Bitmap): String? {
        return runCatching {
            val width = bitmap.width
            val height = bitmap.height
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            val source = RGBLuminanceSource(width, height, pixels)
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
            val reader = MultiFormatReader().apply {
                setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
            }
            reader.decode(binaryBitmap).text
        }.getOrNull()
    }
}
