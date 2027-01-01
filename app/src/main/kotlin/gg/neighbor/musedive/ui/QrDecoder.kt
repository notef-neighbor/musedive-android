// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.ui

import com.google.zxing.Binarizer
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.ResultPoint
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.GridSampler
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.decoder.Decoder
import com.google.zxing.qrcode.decoder.Version
import com.google.zxing.qrcode.detector.Detector
import com.google.zxing.qrcode.detector.FinderPattern
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * One decoder per analyzer. YUV_420_888 has one byte per Y pixel, with optional row padding.
 *
 * Uses a multi-pass pipeline (Hybrid -> GlobalHistogram -> 60% center crop -> moiré-smoothed -> inverted)
 * so dense QR codes displayed on small backlit PC monitors still decode reliably.
 */
internal class QrDecoder {
    private val decoder = Decoder()
    private val hints = mapOf(DecodeHintType.TRY_HARDER to true)
    private var pixels = ByteArray(0)
    private var smoothed = ByteArray(0)

    fun decode(y: ByteBuffer, width: Int, height: Int, rowStride: Int): ByteArray? {
        require(width > 0 && height > 0 && rowStride >= width)
        require((height - 1L) * rowStride + width <= y.remaining())
        val size = width * height
        if (pixels.size != size) pixels = ByteArray(size)
        val plane = y.duplicate()
        try {
            if (width == rowStride) {
                plane.get(pixels)
            } else {
                // Some cameras omit the padding after the very last row.
                repeat(height) { row ->
                    plane.position(y.position() + row * rowStride)
                    plane.get(pixels, row * width, width)
                }
            }
            val full = PlanarYUVLuminanceSource(pixels, width, height, 0, 0, width, height, false)
            decodeBothBinarizers(full)?.let { return it.toByteArray(Charsets.UTF_8) }

            // Center 60% crop acts as optical/digital zoom for small dense QR windows on PC screens.
            if (width >= 300 && height >= 300) {
                val cropW = (width * 3) / 5
                val cropH = (height * 3) / 5
                val cropX = (width - cropW) / 2
                val cropY = (height - cropH) / 2
                val crop = PlanarYUVLuminanceSource(pixels, width, height, cropX, cropY, cropW, cropH, false)
                decodeBothBinarizers(crop)?.let { return it.toByteArray(Charsets.UTF_8) }

                // Gentle 3x3 box blur on the center crop suppresses LCD/OLED subpixel moiré.
                if (smoothed.size != size) smoothed = ByteArray(size)
                boxBlur3x3(pixels, smoothed, width, height, cropX, cropY, cropW, cropH)
                val smoothCrop = PlanarYUVLuminanceSource(smoothed, width, height, cropX, cropY, cropW, cropH, false)
                decodeBothBinarizers(smoothCrop)?.let { return it.toByteArray(Charsets.UTF_8) }
            }

            // Inverted fallback for dark-mode / inverted QR rendering.
            decodeBothBinarizers(full.invert())?.let { return it.toByteArray(Charsets.UTF_8) }
            return null
        } finally {
            pixels.fill(0)
            if (smoothed.isNotEmpty()) smoothed.fill(0)
        }
    }

    private fun decodeBothBinarizers(source: LuminanceSource): String? =
        decodeMatrix(HybridBinarizer(source)) ?: decodeMatrix(GlobalHistogramBinarizer(source))

    private fun decodeMatrix(binarizer: Binarizer): String? {
        return try {
            val matrix = binarizer.blackMatrix
            val detected = Detector(matrix).detect(hints)
            try {
                decoder.decode(detected.bits).text
            } catch (_: ReaderException) {
                readScreen(matrix, detected.points.filterIsInstance<FinderPattern>().toTypedArray())
            }
        } catch (_: ReaderException) {
            null
        }
    }

    // Windows fits the QR into 220 logical pixels. On dense codes uneven pixel rounding
    // can skew the detector's grid size even when it found all three corner markers.
    // For a flat, straight-on screen, retry a few nearby QR versions using those centers.
    private fun readScreen(matrix: BitMatrix, corners: Array<FinderPattern>): String? {
        if (corners.size != 3) return null
        ResultPoint.orderBestPatterns(corners)
        val left = corners[0]
        val top = corners[1]
        val right = corners[2]
        val pitch = (left.estimatedModuleSize + top.estimatedModuleSize + right.estimatedModuleSize) / 3.0
        if (pitch <= 0.0) return null
        val span = (ResultPoint.distance(top, right) + ResultPoint.distance(top, left)) / 2
        // A QR side has 17 + 4v modules. The centers are 3.5 modules in from each edge.
        val version = ((span / pitch - 10) / 4).roundToInt()
        for (candidate in listOf(version, version - 1, version + 1, version - 2, version + 2)) {
            if (candidate !in 1..40) continue
            val size = Version.getVersionForNumber(candidate).dimensionForVersion
            val near = 3.5f
            val far = size - near
            try {
                val grid = GridSampler.getInstance().sampleGrid(
                    matrix, size, size, near, near, far, near, far, far, near, far,
                    top.x, top.y, right.x, right.y,
                    right.x + left.x - top.x, right.y + left.y - top.y, left.x, left.y,
                )
                return decoder.decode(grid).text
            } catch (_: ReaderException) {
                continue
            }
        }
        return null
    }

    private fun boxBlur3x3(
        src: ByteArray, dst: ByteArray, width: Int, height: Int,
        x0: Int, y0: Int, cropW: Int, cropH: Int,
    ) {
        val xStart = maxOf(1, x0)
        val yStart = maxOf(1, y0)
        val xEnd = minOf(width - 2, x0 + cropW - 1)
        val yEnd = minOf(height - 2, y0 + cropH - 1)
        for (y in yStart..yEnd) {
            val row = y * width
            val prev = row - width
            val next = row + width
            for (x in xStart..xEnd) {
                val sum = (src[prev + x - 1].toInt() and 0xFF) +
                    (src[prev + x].toInt() and 0xFF) +
                    (src[prev + x + 1].toInt() and 0xFF) +
                    (src[row + x - 1].toInt() and 0xFF) +
                    (src[row + x].toInt() and 0xFF) +
                    (src[row + x + 1].toInt() and 0xFF) +
                    (src[next + x - 1].toInt() and 0xFF) +
                    (src[next + x].toInt() and 0xFF) +
                    (src[next + x + 1].toInt() and 0xFF)
                dst[row + x] = (sum / 9).toByte()
            }
        }
    }
}
