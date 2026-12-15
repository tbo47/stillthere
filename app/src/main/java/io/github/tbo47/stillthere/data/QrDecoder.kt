package io.github.tbo47.stillthere.data

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/**
 * Finds a QR code in a greyscale picture and returns its text. This is the ZXing library with
 * the settings the app uses; it has no Android import, so it is tested with generated pictures.
 */
object QrDecoder {
    private val HINTS = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.TRY_HARDER to true,
    )

    /**
     * @param luminance one byte of brightness per pixel, row by row: the Y plane of a camera
     *                  frame. The code may be anywhere in the picture and turned any way round.
     * @return the text of the code, or null when no code could be read
     */
    fun decode(luminance: ByteArray, width: Int, height: Int): String? {
        if (width <= 0 || height <= 0 || luminance.size < width * height) return null
        val source = PlanarYUVLuminanceSource(luminance, width, height, 0, 0, width, height, false)
        // Light on dark is not allowed by the standard but common on dark menus and windows.
        return read(source) ?: read(source.invert())
    }

    private fun read(source: LuminanceSource): String? =
        try {
            QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), HINTS).text
        } catch (e: ReaderException) {
            null // nothing found in this picture, or a code that failed its checksum
        }
}
