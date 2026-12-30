package com.example.core.imaging

import android.graphics.Bitmap
import com.example.core.model.ScopeData

/**
 * Computes real-time video scopes directly from live frame pixels:
 * - Luma Waveform (48 columns x 24 IRE bins)
 * - RGB Parade (16 cols x 20 bins per channel)
 * - Luma + R/G/B Histogram (64 bins)
 * - Vectorscope (subsampled YCbCr chrominance coordinates)
 * - Average IRE, Peak IRE, and Clipping %
 */
object ScopeAnalyzer {

    private const val HIST_BINS = 64
    private const val WAVE_COLS = 48
    private const val WAVE_ROWS = 24
    private const val PARADE_COLS = 16
    private const val PARADE_ROWS = 20

    fun analyze(bitmap: Bitmap): ScopeData {
        val sampleW = 96
        val sampleH = 54
        val small = Bitmap.createScaledBitmap(bitmap, sampleW, sampleH, false)
        val pixels = IntArray(sampleW * sampleH)
        small.getPixels(pixels, 0, sampleW, 0, 0, sampleW, sampleH)
        if (small !== bitmap) small.recycle()

        val lumaH = FloatArray(HIST_BINS)
        val rH = FloatArray(HIST_BINS)
        val gH = FloatArray(HIST_BINS)
        val bH = FloatArray(HIST_BINS)

        val wave = Array(WAVE_COLS) { FloatArray(WAVE_ROWS) }
        val rP = Array(PARADE_COLS) { FloatArray(PARADE_ROWS) }
        val gP = Array(PARADE_COLS) { FloatArray(PARADE_ROWS) }
        val bP = Array(PARADE_COLS) { FloatArray(PARADE_ROWS) }

        val vectorPoints = FloatArray(450 * 2)
        var vecCount = 0
        var lumaSum = 0L
        var peakLuma = 0
        var clippedCount = 0
        val total = pixels.size

        for (y in 0 until sampleH) {
            val row = y * sampleW
            for (x in 0 until sampleW) {
                val px = pixels[row + x]
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                val luma = (54 * r + 183 * g + 19 * b) shr 8

                lumaSum += luma
                if (luma > peakLuma) peakLuma = luma
                if (luma >= 246) clippedCount++

                lumaH[(luma * (HIST_BINS - 1)) / 255] += 1f
                rH[(r * (HIST_BINS - 1)) / 255] += 1f
                gH[(g * (HIST_BINS - 1)) / 255] += 1f
                bH[(b * (HIST_BINS - 1)) / 255] += 1f

                val wc = (x * WAVE_COLS) / sampleW
                val wr = (luma * (WAVE_ROWS - 1)) / 255
                wave[wc][wr] += 1f

                val pc = (x * PARADE_COLS) / sampleW
                rP[pc][(r * (PARADE_ROWS - 1)) / 255] += 1f
                gP[pc][(g * (PARADE_ROWS - 1)) / 255] += 1f
                bP[pc][(b * (PARADE_ROWS - 1)) / 255] += 1f

                if ((x + y * 3) % 11 == 0 && vecCount < 450) {
                    // Normalized Cb, Cr in [-1, 1]
                    val cb = (-0.168736f * r - 0.331264f * g + 0.5f * b) / 128f
                    val cr = (0.5f * r - 0.418688f * g - 0.081312f * b) / 128f
                    vectorPoints[vecCount * 2] = cb.coerceIn(-1f, 1f)
                    vectorPoints[vecCount * 2 + 1] = cr.coerceIn(-1f, 1f)
                    vecCount++
                }
            }
        }

        normalize(lumaH)
        normalize(rH)
        normalize(gH)
        normalize(bH)
        normalize2D(wave)
        normalize2D(rP)
        normalize2D(gP)
        normalize2D(bP)

        val avgIre = ((lumaSum.toFloat() / total) * 100f / 255f).toInt().coerceIn(0, 100)
        val peakIre = (peakLuma * 100) / 255
        val clipPct = (clippedCount * 100f) / total

        return ScopeData(
            lumaHistogram = lumaH,
            rHistogram = rH,
            gHistogram = gH,
            bHistogram = bH,
            waveformColumns = wave,
            rParade = rP,
            gParade = gP,
            bParade = bP,
            vectorPoints = vectorPoints.copyOf(vecCount * 2),
            avgIre = avgIre,
            peakIre = peakIre,
            clippedPercent = clipPct,
        )
    }

    private fun normalize(arr: FloatArray) {
        var maxV = 1f
        for (v in arr) if (v > maxV) maxV = v
        for (i in arr.indices) arr[i] = (arr[i] / maxV).coerceIn(0f, 1f)
    }

    private fun normalize2D(grid: Array<FloatArray>) {
        var maxV = 1f
        for (col in grid) {
            for (v in col) if (v > maxV) maxV = v
        }
        for (col in grid) {
            for (i in col.indices) col[i] = (col[i] / maxV).coerceIn(0f, 1f)
        }
    }
}
