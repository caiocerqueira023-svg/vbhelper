package com.tamerslab.pccompanion

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionQrTest {
    @Test fun pairingLinkRoundTripsThroughAQRCode() {
        val link = "vbhelper-companion://f2afd31f-8ade-436e-ac18-7a00250e8c73" +
            "?host=192.168.0.104&port=7428&pin=${"a".repeat(64)}&token=${"B".repeat(43)}"
        val lines = CompanionQr.render(link)
        assertTrue(lines.isNotEmpty())
        assertTrue(lines.any { it.isNotBlank() })
        val matrix = CompanionQr.matrix(link)
        val scale = 4
        val width = matrix.width * scale
        val height = matrix.height * scale
        val pixels = IntArray(width * height) { index ->
            val moduleX = (index % width) / scale
            val moduleY = (index / width) / scale
            if (matrix.get(moduleX, moduleY)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, height, pixels)))
        assertEquals(link, QRCodeReader().decode(bitmap).text)
    }
}
