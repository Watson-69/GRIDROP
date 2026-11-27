package local.gripdrop.android

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import local.gripdrop.android.transport.ConnectionDiagnosticException
import local.gripdrop.android.transport.JoinerClient
import local.gripdrop.android.ui.components.PairingQrUtils
import local.gripdrop.android.ui.components.distributeCodeDigitsAcrossBoxes
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Inet4Address
import java.net.ServerSocket

class QrAndCodeInputTest {

    @Test
    fun pasteIntoFirstBoxDistributesAcrossAllFourBoxes() {
        val result = distributeCodeDigitsAcrossBoxes(
            currentParts = listOf("", "", "", ""),
            startIdx = 0,
            rawInput = "2443165477870937"
        )
        assertEquals(listOf("2443", "1654", "7787", "0937"), result)
    }

    @Test
    fun pasteFormattedCodeWithExistingPrefixStripsPrefixAndFillsAllBoxes() {
        val result = distributeCodeDigitsAcrossBoxes(
            currentParts = listOf("99", "", "", ""),
            startIdx = 0,
            rawInput = "992443-1654-7787-0937"
        )
        assertEquals(listOf("2443", "1654", "7787", "0937"), result)
    }

    @Test
    fun partialMultiBoxOverflowDistributesForwardFromActiveBox() {
        val result = distributeCodeDigitsAcrossBoxes(
            currentParts = listOf("1234", "", "", ""),
            startIdx = 1,
            rawInput = "56789012"
        )
        assertEquals(listOf("1234", "5678", "9012", ""), result)
    }

    @Test
    fun pairingUriRoundTripsThroughZxingQrMatrix() {
        val uri = PairingQrUtils.buildPairingUri("2443165477870937", "192.168.1.42", 52821)
        val bitMatrix = QRCodeWriter().encode(uri, BarcodeFormat.QR_CODE, 256, 256)
        val pixels = IntArray(256 * 256) { i ->
            val x = i % 256
            val y = i / 256
            if (bitMatrix[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        val decoded = MultiFormatReader().decode(
            BinaryBitmap(HybridBinarizer(RGBLuminanceSource(256, 256, pixels)))
        ).text

        val parsed = PairingQrUtils.parsePairingPayload(decoded)
        assertEquals("2443165477870937", parsed.code)
        assertEquals("192.168.1.42", parsed.ip)
        assertEquals(52821, parsed.port)

        val plainParsed = PairingQrUtils.parsePairingPayload("2443 1654 7787 0937")
        assertEquals("2443165477870937", plainParsed.code)
        assertNull(plainParsed.ip)
    }

    @Test
    fun emptyHostTargetThrowsFriendlyDiagnosticInsteadOfLoopback() {
        var caught: ConnectionDiagnosticException? = null
        try {
            JoinerClient.resolveTargetAddress("   ", 52821)
        } catch (e: ConnectionDiagnosticException) {
            caught = e
        }
        assertEquals("No host IP selected", caught?.userTitle)

        val resolved = JoinerClient.resolveTargetAddress("192.168.1.42", 52821)
        assertTrue(resolved.address is Inet4Address)
        assertEquals("192.168.1.42", resolved.address.hostAddress)
        assertEquals(52821, resolved.port)
    }

    @Test
    fun closedPortRaisesActionableDiagnosticInsteadOfRawSocketDump() = runBlocking {
        // Reserve an ephemeral closed port
        val closedPort = ServerSocket(0).use { it.localPort }
        val joiner = JoinerClient(hostIp = "127.0.0.1", hostPort = closedPort)
        var caught: ConnectionDiagnosticException? = null
        try {
            joiner.connectAndHandshake()
        } catch (e: ConnectionDiagnosticException) {
            caught = e
        }
        assertEquals("Couldn't reach host on LAN", caught?.userTitle)
        assertTrue(caught?.userMessage?.contains("127.0.0.1") == true)
    }
}
