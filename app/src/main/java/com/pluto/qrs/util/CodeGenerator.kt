package com.pluto.qrs.util

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter

enum class CodeType {
    QR_CODE,
    BARCODE_128
}

object CodeGenerator {

    /**
     * Generates an ImageBitmap for the given content in the specified barcode format.
     */
    fun generateCode(
        content: String,
        type: CodeType,
        width: Int = 800,
        height: Int = if (type == CodeType.QR_CODE) 800 else 350
    ): ImageBitmap? {
        if (content.isBlank()) return null
        return try {
            val format = when (type) {
                CodeType.QR_CODE -> BarcodeFormat.QR_CODE
                CodeType.BARCODE_128 -> BarcodeFormat.CODE_128
            }

            val hints = mutableMapOf<EncodeHintType, Any>()
            hints[EncodeHintType.MARGIN] = if (type == CodeType.QR_CODE) 1 else 2

            val bitMatrix = MultiFormatWriter().encode(content, format, width, height, hints)
            val matrixWidth = bitMatrix.width
            val matrixHeight = bitMatrix.height
            val pixels = IntArray(matrixWidth * matrixHeight)

            for (y in 0 until matrixHeight) {
                val offset = y * matrixWidth
                for (x in 0 until matrixWidth) {
                    pixels[offset + x] = if (bitMatrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }

            val bitmap = Bitmap.createBitmap(matrixWidth, matrixHeight, Bitmap.Config.ARGB_8888)
            bitmap.setPixels(pixels, 0, matrixWidth, 0, 0, matrixWidth, matrixHeight)
            bitmap.asImageBitmap()
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}
