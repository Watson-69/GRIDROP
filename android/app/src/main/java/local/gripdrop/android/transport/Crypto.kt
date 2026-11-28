package local.gripdrop.android.transport

import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object Crypto {
    private val HKDF_INFO = "gripdrop-v1".toByteArray(StandardCharsets.UTF_8)
    private val WIFI_HKDF_INFO = "gripdrop-wifi-v1".toByteArray(StandardCharsets.UTF_8)
    const val KEY_LEN = 32
    const val NONCE_LEN = 12
    const val TAG_LEN = 16 // 128-bit authentication tag

    const val ROLE_HOST = 0x01
    const val ROLE_JOINER = 0x02

    /**
     * Derives a 256-bit AES-GCM session key using HKDF-SHA256:
     * key = HKDF-SHA256(ikm=16-digit code, salt=SHA-256(hostSalt || joinerSalt), info="gripdrop-v1")
     */
    fun deriveSessionKey(code: String, hostSalt: String, joinerSalt: String): ByteArray {
        require(code.matches(Regex("^\\d{16}$"))) { "Code must be 16 decimal digits" }

        val md = MessageDigest.getInstance("SHA-256")
        md.update(hostSalt.toByteArray(StandardCharsets.UTF_8))
        md.update(joinerSalt.toByteArray(StandardCharsets.UTF_8))
        val salt = md.digest()

        val ikm = code.toByteArray(StandardCharsets.UTF_8)

        // HKDF-Extract: PRK = HMAC-SHA256(salt, ikm)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)

        // HKDF-Expand: Key = HMAC-SHA256(PRK, info || 0x01)[0..31]
        val expandMac = Mac.getInstance("HmacSHA256")
        expandMac.init(SecretKeySpec(prk, "HmacSHA256"))
        expandMac.update(HKDF_INFO)
        expandMac.update(byteArrayOf(0x01))
        val fullExpanded = expandMac.doFinal()

        return fullExpanded.copyOf(KEY_LEN)
    }

    /**
     * Derives a 256-bit AES-GCM session key for same-Wi-Fi Direct (confirm-tap) sessions.
     */
    fun deriveWifiSessionKey(
        hostDevId: String,
        joinerDevId: String,
        hostSalt: String,
        joinerSalt: String
    ): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(hostSalt.toByteArray(StandardCharsets.UTF_8))
        md.update(joinerSalt.toByteArray(StandardCharsets.UTF_8))
        val salt = md.digest()

        val ikmMd = MessageDigest.getInstance("SHA-256")
        ikmMd.update("gripdrop-wifi:$hostDevId:$joinerDevId".toByteArray(StandardCharsets.UTF_8))
        val ikm = ikmMd.digest()

        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)

        val expandMac = Mac.getInstance("HmacSHA256")
        expandMac.init(SecretKeySpec(prk, "HmacSHA256"))
        expandMac.update(WIFI_HKDF_INFO)
        expandMac.update(byteArrayOf(0x01))
        return expandMac.doFinal().copyOf(KEY_LEN)
    }

    /**
     * Returns a non-reversible 12-hex tag identifying a 16-digit pairing key on the local LAN.
     */
    fun computeKeyTag(code: String): String {
        if (!code.matches(Regex("^\\d{16}$"))) return ""
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("gripdrop-key:$code".toByteArray(StandardCharsets.UTF_8))
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }

    /**
     * Generates a 12-byte nonce: [4 bytes role prefix][8 bytes big-endian counter]
     */
    fun createNonce(role: Int, counter: Long): ByteArray {
        val buf = ByteBuffer.allocate(NONCE_LEN)
        buf.putInt(role)
        buf.putLong(counter)
        return buf.array()
    }

    /**
     * Encrypts plaintext using AES-256-GCM.
     * Returns ciphertext with appended 16-byte authentication tag.
     */
    fun encrypt(plaintext: ByteArray, key: ByteArray, nonce: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val keySpec = SecretKeySpec(key, "AES")
        val gcmSpec = GCMParameterSpec(128, nonce)
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, gcmSpec)
        return cipher.doFinal(plaintext)
    }

    /**
     * Decrypts AES-256-GCM ciphertext containing authentication tag.
     */
    fun decrypt(ciphertextWithTag: ByteArray, key: ByteArray, nonce: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val keySpec = SecretKeySpec(key, "AES")
        val gcmSpec = GCMParameterSpec(128, nonce)
        cipher.init(Cipher.DECRYPT_MODE, keySpec, gcmSpec)
        return cipher.doFinal(ciphertextWithTag)
    }

    /**
     * Packs an encrypted wire frame:
     * [4-byte total payload length][12-byte nonce][16-byte tag][N-byte ciphertext]
     */
    fun packEncryptedFrame(plaintext: ByteArray, key: ByteArray, role: Int, counter: Long): ByteArray {
        val nonce = createNonce(role, counter)
        val ciphertextWithTag = encrypt(plaintext, key, nonce)
        val ciphertextLen = ciphertextWithTag.size - TAG_LEN
        val payloadLen = NONCE_LEN + ciphertextWithTag.size

        val frame = ByteBuffer.allocate(4 + payloadLen)
        frame.putInt(payloadLen)
        frame.put(nonce)
        // Reorder JCE [ciphertext][tag] -> wire [tag][ciphertext] to match Node.js & Windows
        frame.put(ciphertextWithTag, ciphertextLen, TAG_LEN)
        frame.put(ciphertextWithTag, 0, ciphertextLen)
        return frame.array()
    }

    /**
     * Unpacks and decrypts an encrypted wire frame:
     * Expects [12-byte nonce][16-byte tag][N-byte ciphertext]
     */
    fun unpackEncryptedFrame(framePayload: ByteArray, key: ByteArray): ByteArray {
        require(framePayload.size >= NONCE_LEN + TAG_LEN) { "Frame payload too short for AES-GCM" }
        val nonce = framePayload.copyOfRange(0, NONCE_LEN)
        val ciphertextLen = framePayload.size - NONCE_LEN - TAG_LEN
        val ciphertextWithTag = ByteArray(ciphertextLen + TAG_LEN)
        // Reorder wire [tag][ciphertext] -> JCE [ciphertext][tag]
        System.arraycopy(framePayload, NONCE_LEN + TAG_LEN, ciphertextWithTag, 0, ciphertextLen)
        System.arraycopy(framePayload, NONCE_LEN, ciphertextWithTag, ciphertextLen, TAG_LEN)
        return decrypt(ciphertextWithTag, key, nonce)
    }

    /**
     * Packs a plain framing packet (only used during initial hello/welcome per Rule 5).
     */
    fun packPlainFrame(jsonUtf8: ByteArray): ByteArray {
        val frame = ByteBuffer.allocate(4 + jsonUtf8.size)
        frame.putInt(jsonUtf8.size)
        frame.put(jsonUtf8)
        return frame.array()
    }

    fun generateCode(): String {
        val random = SecureRandom()
        val sb = StringBuilder()
        repeat(16) {
            sb.append(random.nextInt(10))
        }
        return sb.toString()
    }

    fun generateSalt(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
