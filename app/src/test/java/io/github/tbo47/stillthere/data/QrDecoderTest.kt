package io.github.tbo47.stillthere.data

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Random

class QrDecoderTest {
    private val width = 640
    private val height = 480

    /**
     * A camera frame as the scanner gets it: a grey picture with a QR code of [size] pixels
     * somewhere in it, one byte of brightness per pixel.
     */
    private fun frame(text: String, size: Int = 220, left: Int = 250, top: Int = 130, dark: Int = 30, light: Int = 220): ByteArray {
        val code = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
        val picture = ByteArray(width * height) { 128.toByte() }
        for (y in 0 until code.height) for (x in 0 until code.width) {
            picture[(top + y) * width + left + x] = (if (code[x, y]) dark else light).toByte()
        }
        return picture
    }

    /** The same picture with the camera held a quarter turn round. */
    private fun turned(picture: ByteArray): ByteArray {
        val out = ByteArray(picture.size)
        for (y in 0 until height) for (x in 0 until width) out[x * height + (height - 1 - y)] = picture[y * width + x]
        return out
    }

    @Test
    fun aCodeAnywhereInThePictureIsRead() {
        val url = "https://www.restaurant.example/carte.pdf"
        assertEquals(url, QrDecoder.decode(frame(url), width, height))
        assertEquals(url, QrDecoder.decode(frame(url, size = 150, left = 20, top = 300), width, height))
    }

    @Test
    fun theCameraMayBeHeldAnyWayRound() {
        val url = "HTTPS://QR.EXAMPLE.NET/A1B2C3"
        assertEquals(url, QrDecoder.decode(turned(frame(url)), height, width))
    }

    @Test
    fun aLongAddressWithAccentsSurvives() {
        val url = "https://example.com/crêperie/" + "menu-du-jour/".repeat(12) + "?table=12"
        assertEquals(url, QrDecoder.decode(frame(url, size = 400, left = 100, top = 40), width, height))
    }

    @Test
    fun lightOnDarkIsReadToo() {
        val url = "https://www.instagram.com/troquet"
        assertEquals(url, QrDecoder.decode(frame(url, dark = 230, light = 25), width, height))
    }

    @Test
    fun aDullPrintIsStillRead() {
        val url = "https://example.com/menu"
        assertEquals(url, QrDecoder.decode(frame(url, dark = 90, light = 170), width, height))
    }

    @Test
    fun aPictureWithoutACodeGivesNothing() {
        assertNull(QrDecoder.decode(ByteArray(width * height) { 128.toByte() }, width, height))
        val noise = ByteArray(width * height).also { Random(7).nextBytes(it) }
        assertNull(QrDecoder.decode(noise, width, height))
        // Fewer bytes than the size promises: refused, not a crash.
        assertNull(QrDecoder.decode(ByteArray(100), width, height))
    }
}
