package com.example.core.imaging

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface

/**
 * Generates an industry-standard SMPTE-style calibration & focus resolution chart
 * for calibrating LUTs, False Color IRE zones, Peaking, and scopes before plugging in a camera.
 */
object CalibrationPattern {

    fun generate(width: Int = 960, height: Int = 540): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Top 67%: SMPTE 75% color bars
        val topColors = intArrayOf(
            Color.rgb(191, 191, 191), // 75% White
            Color.rgb(191, 191, 0),   // Yellow
            Color.rgb(0, 191, 191),   // Cyan
            Color.rgb(0, 191, 0),     // Green
            Color.rgb(191, 0, 191),   // Magenta
            Color.rgb(191, 0, 0),     // Red
            Color.rgb(0, 0, 191),     // Blue
        )
        val topH = height * 0.64f
        val barW = width.toFloat() / topColors.size
        topColors.forEachIndexed { idx, col ->
            p.color = col
            c.drawRect(idx * barW, 0f, (idx + 1) * barW + 1f, topH, p)
        }

        // Mid 10%: Gradient luma ramp (0 -> 100 IRE) for False Color & Waveform check
        val midTop = topH
        val midBottom = height * 0.78f
        val steps = 64
        val stepW = width.toFloat() / steps
        for (i in 0 until steps) {
            val v = (i * 255) / (steps - 1)
            p.color = Color.rgb(v, v, v)
            c.drawRect(i * stepW, midTop, (i + 1) * stepW + 1f, midBottom, p)
        }

        // Bottom 22%: PLUGE & Skin-tone patch + Focus star lines
        val botColors = intArrayOf(
            Color.rgb(0, 33, 76),     // -I
            Color.rgb(255, 255, 255), // 100% White (Zebra test!)
            Color.rgb(218, 165, 132), // Skin tone ~65-70 IRE
            Color.rgb(119, 119, 119), // 50% Gray (Green False Color!)
            Color.rgb(50, 0, 106),    // +Q
            Color.rgb(18, 18, 22),    // Super black
        )
        val botW = width.toFloat() / botColors.size
        botColors.forEachIndexed { idx, col ->
            p.color = col
            c.drawRect(idx * botW, midBottom, (idx + 1) * botW + 1f, height.toFloat(), p)
        }

        // Center focus resolution target (ideal for verifying Sobel Focus Peaking!)
        val cx = width / 2f
        val cy = height * 0.34f
        p.color = Color.argb(215, 10, 12, 16)
        c.drawCircle(cx, cy, 92f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 3f
        p.color = Color.WHITE
        c.drawCircle(cx, cy, 86f, p)
        c.drawCircle(cx, cy, 56f, p)
        c.drawCircle(cx, cy, 24f, p)
        for (deg in 0 until 360 step 15) {
            val rad = Math.toRadians(deg.toDouble())
            val x1 = cx + (Math.cos(rad) * 28f).toFloat()
            val y1 = cy + (Math.sin(rad) * 28f).toFloat()
            val x2 = cx + (Math.cos(rad) * 82f).toFloat()
            val y2 = cy + (Math.sin(rad) * 82f).toFloat()
            p.strokeWidth = if (deg % 45 == 0) 3.5f else 1.5f
            c.drawLine(x1, y1, x2, y2, p)
        }

        p.style = Paint.Style.FILL
        p.color = Color.rgb(255, 176, 32)
        p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        p.textSize = 20f
        c.drawText("CINELINK SMPTE • 100 IRE", cx, midBottom + 34f, p)

        return bmp
    }
}
