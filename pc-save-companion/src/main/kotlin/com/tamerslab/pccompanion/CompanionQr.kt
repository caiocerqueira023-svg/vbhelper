package com.tamerslab.pccompanion

import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder

/**
 * Renders a pairing link as a terminal QR code. Two module rows share one text row through the
 * upper/lower half-block glyphs, so a ~60-module QR fits a widened console without a GUI dependency.
 */
object CompanionQr {
    fun matrix(value: String): BitMatrix {
        val encoded = Encoder.encode(value, ErrorCorrectionLevel.L,
            mapOf(EncodeHintType.CHARACTER_SET to "UTF-8"))
        val source = encoded.matrix
        val margin = 2
        val size = source.width + margin * 2
        val padded = BitMatrix(size, size)
        for (y in 0 until source.height) {
            for (x in 0 until source.width) {
                if (source.get(x, y).toInt() != 0) padded.set(x + margin, y + margin)
            }
        }
        return padded
    }

    fun render(value: String): List<String> {
        val matrix = matrix(value)
        val lines = mutableListOf<String>()
        var y = 0
        while (y < matrix.height) {
            val line = StringBuilder(matrix.width)
            for (x in 0 until matrix.width) {
                val top = matrix.get(x, y)
                val bottom = y + 1 < matrix.height && matrix.get(x, y + 1)
                line.append(when {
                    top && bottom -> '█'
                    top -> '▀'
                    bottom -> '▄'
                    else -> ' '
                })
            }
            lines += line.toString()
            y += 2
        }
        return lines
    }
}
