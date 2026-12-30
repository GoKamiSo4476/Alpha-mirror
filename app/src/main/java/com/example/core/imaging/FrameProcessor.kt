package com.example.core.imaging

import android.graphics.Bitmap
import android.graphics.Color
import com.example.core.model.MonitorToolSettings
import kotlin.math.abs

/**
 * High-speed reusable-buffer monitor pixel processor implementing:
 * - LUT grading (built-in & imported .cube 3D LUTs)
 * - Brightness / Contrast / Saturation / Monochrome check
 * - False Color (cinema IRE exposure scale)
 * - Zebra highlight warning stripes (animated diagonal phase)
 * - Focus Peaking (real Sobel gradient edge detection)
 *
 * Reuses working Bitmap & IntArray buffers across frames to keep FPS smooth
 * and eliminate GC pauses during live Sony USB / Wi-Fi monitoring.
 */
object FrameProcessor {

    private const val MAX_PROCESS_WIDTH = 420

    private var cachedWidth = 0
    private var cachedHeight = 0
    private var pixelsBuf = IntArray(0)
    private var outPixelsBuf = IntArray(0)
    private var lumaBuf = IntArray(0)
    private var workingBitmaps = arrayOfNulls<Bitmap>(2)
    private var workingIdx = 0
    private val lutRgb = FloatArray(3)

    fun needsPixelProcessing(tools: MonitorToolSettings): Boolean {
        return tools.peakingEnabled ||
            tools.falseColorEnabled ||
            tools.zebraEnabled ||
            tools.lutEnabled ||
            tools.monochromeCheck ||
            abs(tools.brightness) > 0.01f ||
            abs(tools.contrast - 1f) > 0.02f ||
            abs(tools.saturation - 1f) > 0.02f
    }

    fun processForMonitor(
        source: Bitmap,
        tools: MonitorToolSettings,
        activeLut: CinemaLut?,
        zebraPhase: Int,
    ): Bitmap {
        if (!needsPixelProcessing(tools)) return source

        val scale = if (source.width > MAX_PROCESS_WIDTH) MAX_PROCESS_WIDTH.toFloat() / source.width else 1f
        val w = (source.width * scale).toInt().coerceAtLeast(16)
        val h = (source.height * scale).toInt().coerceAtLeast(16)
        val count = w * h

        if (w != cachedWidth || h != cachedHeight || pixelsBuf.size != count) {
            cachedWidth = w
            cachedHeight = h
            pixelsBuf = IntArray(count)
            outPixelsBuf = IntArray(count)
            lumaBuf = IntArray(count)
            workingBitmaps[0] = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            workingBitmaps[1] = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        }

        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(source, w, h, false)
        } else {
            source
        }
        scaled.getPixels(pixelsBuf, 0, w, 0, 0, w, h)
        if (scaled !== source) scaled.recycle()

        val zebraThreshold = (tools.zebraThresholdIre * 255) / 100
        val useLut = tools.lutEnabled && activeLut != null
        val bright = tools.brightness
        val contrast = tools.contrast
        val sat = if (tools.monochromeCheck) 0f else tools.saturation
        val hasGrade = abs(bright) > 0.01f || abs(contrast - 1f) > 0.02f || abs(sat - 1f) > 0.02f
        val doPeaking = tools.peakingEnabled
        val doFalseColor = tools.falseColorEnabled
        val doZebra = tools.zebraEnabled

        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val idx = rowOff + x
                val px = pixelsBuf[idx]
                var r = ((px shr 16) and 0xFF) / 255f
                var g = ((px shr 8) and 0xFF) / 255f
                var b = (px and 0xFF) / 255f

                if (useLut) {
                    CubeLutParser.applyLutPixel(activeLut!!, r, g, b, tools.lutIntensity, lutRgb)
                    r = lutRgb[0]
                    g = lutRgb[1]
                    b = lutRgb[2]
                }

                if (hasGrade) {
                    r = ((r - 0.5f) * contrast + 0.5f + bright).coerceIn(0f, 1f)
                    g = ((g - 0.5f) * contrast + 0.5f + bright).coerceIn(0f, 1f)
                    b = ((b - 0.5f) * contrast + 0.5f + bright).coerceIn(0f, 1f)
                    val l = 0.2126f * r + 0.7152f * g + 0.0722f * b
                    r = (l + (r - l) * sat).coerceIn(0f, 1f)
                    g = (l + (g - l) * sat).coerceIn(0f, 1f)
                    b = (l + (b - l) * sat).coerceIn(0f, 1f)
                }

                val ri = (r * 255f).toInt().coerceIn(0, 255)
                val gi = (g * 255f).toInt().coerceIn(0, 255)
                val bi = (b * 255f).toInt().coerceIn(0, 255)
                val luma = (54 * ri + 183 * gi + 19 * bi) shr 8

                if (doPeaking) lumaBuf[idx] = luma

                outPixelsBuf[idx] = when {
                    doFalseColor -> mapFalseColorIre(luma)
                    doZebra && luma >= zebraThreshold && ((x + y + zebraPhase) % 10 < 4) -> {
                        if ((x + y + zebraPhase) % 10 < 2) 0xFF101218.toInt() else 0xFFFFB020.toInt()
                    }
                    else -> Color.argb(255, ri, gi, bi)
                }
            }
        }

        if (doPeaking) {
            val edgeThreshold = ((1.0f - tools.peakingThreshold.coerceIn(0.05f, 0.95f)) * 180f + 22f).toInt()
            val peakColor = tools.peakingColor.argb
            for (y in 1 until h - 1) {
                val rPrev = (y - 1) * w
                val rCurr = y * w
                val rNext = (y + 1) * w
                for (x in 1 until w - 1) {
                    val tl = lumaBuf[rPrev + x - 1]
                    val tc = lumaBuf[rPrev + x]
                    val tr = lumaBuf[rPrev + x + 1]
                    val ml = lumaBuf[rCurr + x - 1]
                    val mr = lumaBuf[rCurr + x + 1]
                    val bl = lumaBuf[rNext + x - 1]
                    val bc = lumaBuf[rNext + x]
                    val br = lumaBuf[rNext + x + 1]

                    val gx = -tl + tr - 2 * ml + 2 * mr - bl + br
                    val gy = -tl - 2 * tc - tr + bl + 2 * bc + br
                    if (abs(gx) + abs(gy) > edgeThreshold) {
                        outPixelsBuf[rCurr + x] = peakColor
                    }
                }
            }
        }

        val target = workingBitmaps[workingIdx]
            ?.takeIf { !it.isRecycled && it.width == w && it.height == h }
            ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { workingBitmaps[workingIdx] = it }
        workingIdx = (workingIdx + 1) % 2
        target.setPixels(outPixelsBuf, 0, w, 0, 0, w, h)
        return target
    }

    private fun mapFalseColorIre(luma: Int): Int {
        val ire = (luma * 100) / 255
        return when {
            ire < 6 -> 0xFF7B2CBF.toInt()
            ire < 16 -> 0xFF2563EB.toInt()
            ire < 35 -> 0xFF06B6D4.toInt()
            ire < 43 -> 0xFF3A3F4B.toInt()
            ire <= 55 -> 0xFF22C55E.toInt()
            ire < 68 -> 0xFF8C92A4.toInt()
            ire < 78 -> 0xFFEAB308.toInt()
            ire < 92 -> 0xFFF97316.toInt()
            else -> 0xFFEF4444.toInt()
        }
    }
}
