package com.example.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedBlob(
    val ivB64: String,
    val ciphertextB64: String,
)

data class NodeIdentity(
    val nodeId: String,
    val publicKeyB64: String,
    val fingerprint: String,
    val algorithm: String = "ECDH P-256 + HKDF-SHA256 + AES-256-GCM",
)

data class CryptoSelfTestResult(
    val passed: Boolean,
    val cipherSuite: String,
    val elapsedMs: Long,
    val safetyNumberSample: String,
    val digestPrefix: String,
    val tamperRejected: Boolean,
    val detail: String,
)

/**
 * End-to-end encryption engine backed by Android Keystore.
 *
 * - Identity keys: EC P-256 (secp256r1) generated locally; the PKCS#8 private key is sealed at rest
 *   under a hardware-backed (when available) AndroidKeyStore AES-256-GCM wrapping key. This provides
 *   consistent ECDH key agreement across API 24–37 without exposing plaintext key material on disk.
 * - Direct messages & files: ECDH shared secret -> HKDF-SHA256 -> AES-256-GCM with 96-bit random IV
 *   and header-bound AAD so intermediate relay nodes cannot read or tamper with headers or payloads.
 * - Broadcast mesh channel: PBKDF2-HMAC-SHA256 derived 256-bit group key encrypted with AES-256-GCM.
 */
class MeshCryptoEngine(private val context: Context) {

    private val secureRandom = SecureRandom()
    private val keyStoreAlias = "meshlink_master_wrap_key_v1"
    private val identityFile = File(context.filesDir, "mesh_identity_sealed.bin")
    private val lock = Any()

    @Volatile
    private var cachedKeyPair: KeyPair? = null

    @Volatile
    private var cachedIdentity: NodeIdentity? = null

    fun getOrCreateIdentity(): NodeIdentity {
        cachedIdentity?.let { return it }
        synchronized(lock) {
            cachedIdentity?.let { return it }
            val kp = loadOrGenerateIdentityKeyPairLocked()
            val pubBytes = kp.public.encoded
            val nodeId = computeNodeId(pubBytes)
            val identity = NodeIdentity(
                nodeId = nodeId,
                publicKeyB64 = Base64.encodeToString(pubBytes, Base64.NO_WRAP),
                fingerprint = formatFingerprint(pubBytes),
            )
            cachedKeyPair = kp
            cachedIdentity = identity
            return identity
        }
    }

    private fun getKeyPair(): KeyPair {
        cachedKeyPair?.let { return it }
        getOrCreateIdentity()
        return cachedKeyPair ?: error("Failed to initialize node identity key pair")
    }

    private fun getOrCreateMasterWrapKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(keyStoreAlias, null)
        if (existing is SecretKey) return existing

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore",
        )
        val spec = KeyGenParameterSpec.Builder(
            keyStoreAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun loadOrGenerateIdentityKeyPairLocked(): KeyPair {
        val wrapKey = getOrCreateMasterWrapKey()
        if (identityFile.exists()) {
            try {
                val raw = identityFile.readBytes()
                if (raw.size > 14) {
                    val ivLen = raw[0].toInt() and 0xFF
                    if (ivLen in 12..16 && raw.size > 1 + ivLen + 4) {
                        val iv = raw.copyOfRange(1, 1 + ivLen)
                        val sealed = raw.copyOfRange(1 + ivLen, raw.size)
                        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                        cipher.init(Cipher.DECRYPT_MODE, wrapKey, GCMParameterSpec(128, iv))
                        val payload = cipher.doFinal(sealed)
                        val pubLen = ((payload[0].toInt() and 0xFF) shl 24) or
                            ((payload[1].toInt() and 0xFF) shl 16) or
                            ((payload[2].toInt() and 0xFF) shl 8) or
                            (payload[3].toInt() and 0xFF)
                        val pubBytes = payload.copyOfRange(4, 4 + pubLen)
                        val privBytes = payload.copyOfRange(4 + pubLen, payload.size)
                        val kf = KeyFactory.getInstance("EC")
                        val pub = kf.generatePublic(X509EncodedKeySpec(pubBytes))
                        val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privBytes))
                        return KeyPair(pub, priv)
                    }
                }
            } catch (_: Exception) {
                // Corrupt or invalidated keystore entry; regenerate cleanly below.
            }
        }

        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
        val kp = kpg.generateKeyPair()
        saveSealedKeyPair(kp, wrapKey)
        return kp
    }

    private fun saveSealedKeyPair(kp: KeyPair, wrapKey: SecretKey) {
        val pubBytes = kp.public.encoded
        val privBytes = kp.private.encoded
        val payload = ByteArray(4 + pubBytes.size + privBytes.size)
        payload[0] = (pubBytes.size ushr 24).toByte()
        payload[1] = (pubBytes.size ushr 16).toByte()
        payload[2] = (pubBytes.size ushr 8).toByte()
        payload[3] = pubBytes.size.toByte()
        System.arraycopy(pubBytes, 0, payload, 4, pubBytes.size)
        System.arraycopy(privBytes, 0, payload, 4 + pubBytes.size, privBytes.size)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, wrapKey)
        val iv = cipher.iv
        val sealed = cipher.doFinal(payload)

        val out = ByteArray(1 + iv.size + sealed.size)
        out[0] = iv.size.toByte()
        System.arraycopy(iv, 0, out, 1, iv.size)
        System.arraycopy(sealed, 0, out, 1 + iv.size, sealed.size)
        identityFile.writeBytes(out)

        payload.fill(0)
        privBytes.fill(0)
    }

    fun rotateIdentity(): NodeIdentity {
        synchronized(lock) {
            if (identityFile.exists()) identityFile.delete()
            cachedKeyPair = null
            cachedIdentity = null
            return getOrCreateIdentity()
        }
    }

    fun decodePublicKey(pubKeyB64: String): PublicKey {
        val bytes = Base64.decode(pubKeyB64, Base64.NO_WRAP)
        return KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes))
    }

    fun derivePeerSessionKey(peerPubKeyB64: String, contextInfo: String = "meshlink-e2ee-v1"): ByteArray {
        val kp = getKeyPair()
        val peerPub = decodePublicKey(peerPubKeyB64)
        return deriveEcdhKey(kp.private, kp.public, peerPub, contextInfo)
    }

    private fun deriveEcdhKey(
        localPriv: PrivateKey,
        localPub: PublicKey,
        remotePub: PublicKey,
        contextInfo: String,
    ): ByteArray {
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(localPriv)
        agreement.doPhase(remotePub, true)
        val sharedSecret = agreement.generateSecret()

        // Sort both public keys so both peers derive the identical salt.
        val a = localPub.encoded
        val b = remotePub.encoded
        val salt = sha256(
            if (compareBytes(a, b) <= 0) a + b else b + a
        )
        return hkdfSha256(
            ikm = sharedSecret,
            salt = salt,
            info = contextInfo.toByteArray(StandardCharsets.UTF_8),
            length = 32,
        )
    }

    fun deriveChannelKey(passphrase: String): ByteArray {
        val normalized = passphrase.trim().ifEmpty { DEFAULT_MESH_PASSPHRASE }
        val salt = sha256("meshlink.broadcast.channel.salt.v1".toByteArray(StandardCharsets.UTF_8))
        val spec = PBEKeySpec(normalized.toCharArray(), salt, 60_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    fun derivePassphraseFingerprint(passphrase: String): String {
        val key = deriveChannelKey(passphrase)
        return sha256Hex(key).take(16).uppercase(Locale.US).chunked(4).joinToString(" ")
    }

    fun encryptAesGcm(
        plaintext: ByteArray,
        keyBytes: ByteArray,
        aad: ByteArray = ByteArray(0),
    ): EncryptedBlob {
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val keySpec = SecretKeySpec(keyBytes, "AES")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(128, iv))
        if (aad.isNotEmpty()) cipher.updateAAD(aad)
        val ciphertext = cipher.doFinal(plaintext)
        return EncryptedBlob(
            ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP),
            ciphertextB64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP),
        )
    }

    fun decryptAesGcm(
        ivB64: String,
        ciphertextB64: String,
        keyBytes: ByteArray,
        aad: ByteArray = ByteArray(0),
    ): ByteArray {
        val iv = Base64.decode(ivB64, Base64.NO_WRAP)
        val ciphertext = Base64.decode(ciphertextB64, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val keySpec = SecretKeySpec(keyBytes, "AES")
        cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(128, iv))
        if (aad.isNotEmpty()) cipher.updateAAD(aad)
        return cipher.doFinal(ciphertext)
    }

    /**
     * Signs canonical data (such as expiring QR invite payloads) with this node's EC P-256 key.
     */
    fun signData(data: ByteArray): String {
        val kp = getKeyPair()
        val sig = java.security.Signature.getInstance("SHA256withECDSA")
        sig.initSign(kp.private, secureRandom)
        sig.update(data)
        return Base64.encodeToString(sig.sign(), Base64.NO_WRAP)
    }

    /**
     * Verifies a SHA256withECDSA signature against a peer's Base64-encoded X.509 EC public key.
     */
    fun verifySignature(data: ByteArray, signatureB64: String, peerPubKeyB64: String): Boolean {
        return runCatching {
            val pubKey = decodePublicKey(peerPubKeyB64)
            val sigBytes = Base64.decode(signatureB64, Base64.NO_WRAP)
            val sig = java.security.Signature.getInstance("SHA256withECDSA")
            sig.initVerify(pubKey)
            sig.update(data)
            sig.verify(sigBytes)
        }.getOrDefault(false)
    }

    fun computeSafetyNumber(peerPubKeyB64: String): String {
        val localPub = getKeyPair().public.encoded
        val remotePub = Base64.decode(peerPubKeyB64, Base64.NO_WRAP)
        val ordered = if (compareBytes(localPub, remotePub) <= 0) {
            localPub + remotePub
        } else {
            remotePub + localPub
        }
        val hash = sha256(ordered)
        val groups = (0 until 4).map { idx ->
            val offset = idx * 4
            val v = ((hash[offset].toInt() and 0x7F) shl 24) or
                ((hash[offset + 1].toInt() and 0xFF) shl 16) or
                ((hash[offset + 2].toInt() and 0xFF) shl 8) or
                (hash[offset + 3].toInt() and 0xFF)
            String.format(Locale.US, "%05d", v % 100_000)
        }
        return groups.joinToString(" ")
    }

    fun computeNodeId(publicKeyBytes: ByteArray): String {
        val digest = sha256Hex(publicKeyBytes).uppercase(Locale.US)
        return "ML-${digest.substring(0, 4)}-${digest.substring(4, 8)}"
    }

    fun formatFingerprint(publicKeyBytes: ByteArray): String {
        return sha256Hex(publicKeyBytes)
            .take(32)
            .uppercase(Locale.US)
            .chunked(4)
            .joinToString(" ")
    }

    fun sha256(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(data)

    fun sha256Hex(data: ByteArray): String {
        val bytes = sha256(data)
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            sb.append(String.format(Locale.US, "%02x", b.toInt() and 0xFF))
        }
        return sb.toString()
    }

    private fun hkdfSha256(
        ikm: ByteArray,
        salt: ByteArray,
        info: ByteArray,
        length: Int,
    ): ByteArray {
        val hmac = Mac.getInstance("HmacSHA256")
        val actualSalt = if (salt.isEmpty()) ByteArray(32) else salt
        hmac.init(SecretKeySpec(actualSalt, "HmacSHA256"))
        val prk = hmac.doFinal(ikm)

        hmac.init(SecretKeySpec(prk, "HmacSHA256"))
        val result = ByteArray(length)
        var t = ByteArray(0)
        var copied = 0
        var counter = 1
        while (copied < length) {
            hmac.reset()
            hmac.update(t)
            hmac.update(info)
            hmac.update(counter.toByte())
            t = hmac.doFinal()
            val toCopy = minOf(t.size, length - copied)
            System.arraycopy(t, 0, result, copied, toCopy)
            copied += toCopy
            counter++
        }
        return result
    }

    private fun compareBytes(a: ByteArray, b: ByteArray): Int {
        val len = minOf(a.size, b.size)
        for (i in 0 until len) {
            val diff = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
            if (diff != 0) return diff
        }
        return a.size - b.size
    }

    suspend fun runSelfTest(): CryptoSelfTestResult = withContext(Dispatchers.Default) {
        val startNs = System.nanoTime()
        try {
            val localKp = getKeyPair()
            // Ephemeral peer generated locally only to verify ECDH + AES-GCM round-trip.
            val peerKpg = KeyPairGenerator.getInstance("EC")
            peerKpg.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
            val peerKp = peerKpg.generateKeyPair()

            val kLocal = deriveEcdhKey(localKp.private, localKp.public, peerKp.public, "meshlink-selftest-v1")
            val kPeer = deriveEcdhKey(peerKp.private, peerKp.public, localKp.public, "meshlink-selftest-v1")
            check(kLocal.contentEquals(kPeer)) { "ECDH derived keys diverged" }

            val sample = "MeshLink E2EE payload integrity check • ${System.currentTimeMillis()}"
                .toByteArray(StandardCharsets.UTF_8)
            val aad = "selftest|${getOrCreateIdentity().nodeId}|peer".toByteArray(StandardCharsets.UTF_8)
            val encrypted = encryptAesGcm(sample, kLocal, aad)
            val decrypted = decryptAesGcm(encrypted.ivB64, encrypted.ciphertextB64, kPeer, aad)
            check(sample.contentEquals(decrypted)) { "Decrypted plaintext mismatch" }

            // Verify GCM authentication tag rejects tampered headers (AAD).
            val tamperedRejected = try {
                decryptAesGcm(
                    encrypted.ivB64,
                    encrypted.ciphertextB64,
                    kPeer,
                    "selftest|tampered|peer".toByteArray(StandardCharsets.UTF_8),
                )
                false
            } catch (_: Exception) {
                true
            }
            check(tamperedRejected) { "GCM failed to reject tampered AAD" }

            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            val peerPubB64 = Base64.encodeToString(peerKp.public.encoded, Base64.NO_WRAP)
            CryptoSelfTestResult(
                passed = true,
                cipherSuite = "ECDH P-256 / HKDF-SHA256 / AES-256-GCM",
                elapsedMs = maxOf(1L, elapsedMs),
                safetyNumberSample = computeSafetyNumber(peerPubB64),
                digestPrefix = sha256Hex(sample).take(16).uppercase(Locale.US),
                tamperRejected = tamperedRejected,
                detail = "Keystore wrap, ECDH agreement, AES-GCM seal/open, and tamper rejection verified.",
            )
        } catch (e: Exception) {
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            CryptoSelfTestResult(
                passed = false,
                cipherSuite = "ECDH P-256 / HKDF-SHA256 / AES-256-GCM",
                elapsedMs = elapsedMs,
                safetyNumberSample = "----- ----- ----- -----",
                digestPrefix = "ERROR",
                tamperRejected = false,
                detail = e.message ?: "Encryption self-test failed",
            )
        }
    }

    companion object {
        const val DEFAULT_MESH_PASSPHRASE = "MESHLINK-LOCAL-FIELD-NET"
        const val CHUNK_SIZE_BYTES = 16 * 1024 // 16 KB chunks for reliable BLE/Wi-Fi Direct relay
    }
}
