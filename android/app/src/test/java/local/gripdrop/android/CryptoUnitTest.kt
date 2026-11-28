package local.gripdrop.android

import local.gripdrop.android.transport.Crypto
import org.junit.Assert.*
import org.junit.Test
import java.nio.charset.StandardCharsets

class CryptoUnitTest {

    @Test
    fun testDeriveSessionKeyGenerates32Bytes() {
        val code = "1234567890123456"
        val hostSalt = "d3b07384d113edec49eaa6238ad5ff00b7e289f8d55a6d0c4fa48d61f8876c4a"
        val joinerSalt = "2c70e12b7a0640b9ec6e2e98a72c1c1f4e1f727abac613b5ef21e6462725dd78"

        val key1 = Crypto.deriveSessionKey(code, hostSalt, joinerSalt)
        val key2 = Crypto.deriveSessionKey(code, hostSalt, joinerSalt)

        assertEquals(32, key1.size)
        assertArrayEquals(key1, key2)

        // Wrong code generates completely different key
        val wrongCode = "9999888877776666"
        val wrongKey = Crypto.deriveSessionKey(wrongCode, hostSalt, joinerSalt)
        assertFalse(key1.contentEquals(wrongKey))
    }

    @Test
    fun testEncryptDecryptRoundTrip() {
        val key = ByteArray(32) { (it * 7).toByte() }
        val nonce = Crypto.createNonce(Crypto.ROLE_HOST, 1L)
        val plaintext = "GripDrop AES-256-GCM Secure Payload Test String".toByteArray(StandardCharsets.UTF_8)

        val ciphertext = Crypto.encrypt(plaintext, key, nonce)
        // Ciphertext should contain 16-byte authentication tag
        assertEquals(plaintext.size + 16, ciphertext.size)

        val decrypted = Crypto.decrypt(ciphertext, key, nonce)
        assertArrayEquals(plaintext, decrypted)
    }

    @Test
    fun testNonceUniquenessByCounter() {
        val nonce1 = Crypto.createNonce(Crypto.ROLE_HOST, 1L)
        val nonce2 = Crypto.createNonce(Crypto.ROLE_HOST, 2L)
        val nonceJoiner = Crypto.createNonce(Crypto.ROLE_JOINER, 1L)

        assertFalse(nonce1.contentEquals(nonce2))
        assertFalse(nonce1.contentEquals(nonceJoiner))
        assertEquals(12, nonce1.size)
    }

    @Test
    fun testCodeGenerationIs16Digits() {
        val code = Crypto.generateCode()
        assertEquals(16, code.length)
        assertTrue(code.all { it.isDigit() })
    }

    @Test
    fun testWifiSessionKeyAndKeyTagDeterminism() {
        val k1 = Crypto.deriveWifiSessionKey("host-1", "join-2", "saltA", "saltB")
        val k2 = Crypto.deriveWifiSessionKey("host-1", "join-2", "saltA", "saltB")
        val diff = Crypto.deriveWifiSessionKey("host-1", "join-3", "saltA", "saltB")
        assertEquals(32, k1.size)
        assertArrayEquals(k1, k2)
        assertFalse(k1.contentEquals(diff))

        val tag = Crypto.computeKeyTag("1234567890123456")
        assertEquals(12, tag.length)
        assertEquals(tag, Crypto.computeKeyTag("1234567890123456"))
        assertNotEquals(tag, Crypto.computeKeyTag("9999888877776666"))
        assertEquals("", Crypto.computeKeyTag("short"))
    }
}
