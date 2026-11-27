package local.gripdrop.android

import local.gripdrop.android.transfer.ChunkReceiver
import org.junit.Assert.*
import org.junit.Test

/**
 * Phase 8 Android Hardening Tests:
 * Verifies receive-side filename sanitization, path traversal blocking,
 * null-byte removal, oversized filename truncation, and executable quarantine.
 */
class Phase8HardeningTest {

    @Test
    fun testSanitizeBlocksPathTraversalAndNullBytes() {
        val evil = "../../Windows/System32/cmd.exe\u0000.png"
        val safe = ChunkReceiver.sanitizeFilename(evil)
        assertFalse(safe.contains(".."))
        assertFalse(safe.contains("/"))
        assertFalse(safe.contains("\\"))
        assertFalse(safe.contains("\u0000"))
    }

    @Test
    fun testSanitizeTruncatesOversizedFilename() {
        val huge = "a".repeat(500) + ".jpg"
        val safe = ChunkReceiver.sanitizeFilename(huge)
        assertTrue(safe.length <= ChunkReceiver.MAX_FILENAME_LENGTH)
        assertTrue(safe.endsWith(".jpg"))
    }

    @Test
    fun testSanitizeQuarantinesExecutableExtensions() {
        val apkDrop = ChunkReceiver.sanitizeFilename("malware.apk")
        assertTrue(apkDrop.endsWith(".gripdrop_quarantine"))

        val exeDrop = ChunkReceiver.sanitizeFilename("trojan.exe")
        assertTrue(exeDrop.endsWith(".gripdrop_quarantine"))
    }
}
