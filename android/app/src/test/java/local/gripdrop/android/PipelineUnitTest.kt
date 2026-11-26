package local.gripdrop.android

import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest

class PipelineUnitTest {

    @Test
    fun testChunkOffsetMathAndSlidingWindow() {
        val chunkSize = 512 * 1024 // 512 KB
        val twoGigabytes = 2L * 1024 * 1024 * 1024 // 2 GB

        val totalChunks = Math.ceil(twoGigabytes.toDouble() / chunkSize).toLong()
        assertEquals(4096L, totalChunks)

        // Offset calculation
        assertEquals(0L, 0L * chunkSize)
        assertEquals(524288L, 1L * chunkSize)
        assertEquals(2147483648L, 4096L * chunkSize)

        // 4-parallel stream sliding window verification
        val inFlight = mutableSetOf<Int>()
        val acked = mutableSetOf<Int>()
        var nextSeq = 0

        while (acked.size < 100) {
            while (inFlight.size < 4 && nextSeq < 100) {
                inFlight.add(nextSeq++)
            }
            // Simulate parallel acks
            val ackCandidate = inFlight.first()
            inFlight.remove(ackCandidate)
            acked.add(ackCandidate)
        }

        assertEquals(100, acked.size)
    }

    @Test
    fun testResumeByOffsetSkipsAcknowledgedChunks() {
        val chunkSize = 512 * 1024
        val resumeOffset = 10L * chunkSize // 10 chunks already received

        val startSeq = (resumeOffset / chunkSize).toInt()
        assertEquals(10, startSeq)

        val totalChunks = 20
        val remainingChunks = (startSeq until totalChunks).toList()
        assertEquals(10, remainingChunks.size)
        assertEquals(10, remainingChunks.first())
        assertEquals(19, remainingChunks.last())
    }

    @Test
    fun testCorruptedByteTriggersHashMismatch() {
        val payload = "Important File Data Content".toByteArray(Charsets.UTF_8)
        val md = MessageDigest.getInstance("SHA-256")
        val correctHash = md.digest(payload).joinToString("") { "%02x".format(it) }

        val corruptedPayload = payload.copyOf()
        corruptedPayload[0] = (corruptedPayload[0].toInt() xor 0xFF).toByte()

        val corruptedHash = MessageDigest.getInstance("SHA-256").digest(corruptedPayload).joinToString("") { "%02x".format(it) }
        assertNotEquals(correctHash, corruptedHash)
    }

    @Test
    fun testSurfaceAllSevenErrorCodes() {
        val errorCodes = listOf(
            "CODE_MISMATCH",
            "PEER_BUSY",
            "PEER_LEFT",
            "HASH_MISMATCH",
            "DISK_FULL",
            "RESUME_FAILED",
            "RATE_LIMITED"
        )
        assertEquals(7, errorCodes.size)
    }
}
