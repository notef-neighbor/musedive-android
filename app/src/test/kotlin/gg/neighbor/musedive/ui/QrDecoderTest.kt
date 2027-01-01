// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.ui

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class QrDecoderTest {
    @Test
    fun decodesDensePayloadWithRowPaddingAndLowContrast() {
        val payload = """{"node_id":"gadget-123456","access_token":"${"a".repeat(120)}","refresh_token":"${"b".repeat(120)}","api_url":"https://api.muse.example"}"""
        val hints = mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 4)
        val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 0, 0, hints)
        val scale = 2
        val qrSize = matrix.width * scale
        val width = qrSize + 240
        val height = qrSize + 240
        val rowStride = width + 32
        val buf = ByteArray(height * rowStride) { 215.toByte() } // light gray monitor background
        val offsetX = (width - qrSize) / 2
        val offsetY = (height - qrSize) / 2
        for (my in 0 until matrix.height) {
            for (mx in 0 until matrix.width) {
                val lum = if (matrix.get(mx, my)) 35.toByte() else 215.toByte()
                for (dy in 0 until scale) {
                    for (dx in 0 until scale) {
                        val px = offsetX + mx * scale + dx
                        val py = offsetY + my * scale + dy
                        buf[py * rowStride + px] = lum
                    }
                }
            }
        }
        val decoded = QrDecoder().decode(ByteBuffer.wrap(buf), width, height, rowStride)
        assertNotNull(decoded)
        assertEquals(payload, decoded!!.decodeToString())
    }
}
