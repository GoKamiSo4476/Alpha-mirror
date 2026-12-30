package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.core.model.AspectGuide
import com.example.core.model.GridOverlayMode
import com.example.core.model.MonitorToolSettings
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.TallyRed

@Composable
fun FrameGuidesOverlay(
    tools: MonitorToolSettings,
    isRecording: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val lineColor = Color.White.copy(alpha = 0.42f)

        // Aspect ratio matte guides
        val targetRatio = tools.aspectGuide.ratio
        if (targetRatio != null && tools.aspectGuide != AspectGuide.NONE) {
            val viewRatio = w / h
            val matteColor = Color.Black.copy(alpha = tools.guideMatteOpacity.coerceIn(0f, 0.95f))
            if (targetRatio > viewRatio) {
                val innerH = w / targetRatio
                val barH = (h - innerH) / 2f
                drawRect(matteColor, Offset.Zero, Size(w, barH))
                drawRect(matteColor, Offset(0f, h - barH), Size(w, barH))
                drawLine(CinemaAmber.copy(alpha = 0.7f), Offset(0f, barH), Offset(w, barH), 1.5f)
                drawLine(CinemaAmber.copy(alpha = 0.7f), Offset(0f, h - barH), Offset(w, h - barH), 1.5f)
            } else {
                val innerW = h * targetRatio
                val barW = (w - innerW) / 2f
                drawRect(matteColor, Offset.Zero, Size(barW, h))
                drawRect(matteColor, Offset(w - barW, 0f), Size(barW, h))
                drawLine(CinemaAmber.copy(alpha = 0.7f), Offset(barW, 0f), Offset(barW, h), 1.5f)
                drawLine(CinemaAmber.copy(alpha = 0.7f), Offset(w - barW, 0f), Offset(w - barW, h), 1.5f)
            }
        }

        // Composition grid
        when (tools.gridMode) {
            GridOverlayMode.OFF -> Unit
            GridOverlayMode.THIRDS -> {
                for (i in 1..2) {
                    val x = w * i / 3f
                    val y = h * i / 3f
                    drawLine(lineColor, Offset(x, 0f), Offset(x, h), 1.1f)
                    drawLine(lineColor, Offset(0f, y), Offset(w, y), 1.1f)
                }
            }
            GridOverlayMode.NINE_GRID -> {
                for (i in 1..3) {
                    val x = w * i / 4f
                    val y = h * i / 4f
                    drawLine(lineColor.copy(alpha = 0.30f), Offset(x, 0f), Offset(x, h), 1f)
                    drawLine(lineColor.copy(alpha = 0.30f), Offset(0f, y), Offset(w, y), 1f)
                }
            }
            GridOverlayMode.GOLDEN -> {
                val p1 = 0.382f
                val p2 = 0.618f
                drawLine(CinemaAmber.copy(alpha = 0.45f), Offset(w * p1, 0f), Offset(w * p1, h), 1.1f)
                drawLine(CinemaAmber.copy(alpha = 0.45f), Offset(w * p2, 0f), Offset(w * p2, h), 1.1f)
                drawLine(CinemaAmber.copy(alpha = 0.45f), Offset(0f, h * p1), Offset(w, h * p1), 1.1f)
                drawLine(CinemaAmber.copy(alpha = 0.45f), Offset(0f, h * p2), Offset(w, h * p2), 1.1f)
            }
            GridOverlayMode.DIAGONAL -> {
                drawLine(lineColor.copy(alpha = 0.35f), Offset.Zero, Offset(w, h), 1f)
                drawLine(lineColor.copy(alpha = 0.35f), Offset(w, 0f), Offset(0f, h), 1f)
            }
        }

        // Action/Title Safe area (90% / 80%)
        if (tools.safeAreaEnabled) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
            drawRect(
                color = Color.White.copy(alpha = 0.45f),
                topLeft = Offset(w * 0.05f, h * 0.05f),
                size = Size(w * 0.90f, h * 0.90f),
                style = Stroke(width = 1.2f, pathEffect = dash),
            )
            drawRect(
                color = CinemaAmber.copy(alpha = 0.40f),
                topLeft = Offset(w * 0.10f, h * 0.10f),
                size = Size(w * 0.80f, h * 0.80f),
                style = Stroke(width = 1f, pathEffect = dash),
            )
        }

        // Center crosshair
        if (tools.centerMarkerEnabled) {
            val cx = w / 2f
            val cy = h / 2f
            val arm = 18f
            drawLine(CinemaAmber.copy(alpha = 0.85f), Offset(cx - arm, cy), Offset(cx + arm, cy), 1.6f)
            drawLine(CinemaAmber.copy(alpha = 0.85f), Offset(cx, cy - arm), Offset(cx, cy + arm), 1.6f)
            drawCircle(CinemaAmber.copy(alpha = 0.45f), 4f, Offset(cx, cy), style = Stroke(1.2f))
        }

        // Cinema Tally recording frame border
        if (isRecording && tools.tallyEnabled) {
            drawRect(
                color = TallyRed,
                topLeft = Offset(2f, 2f),
                size = Size(w - 4f, h - 4f),
                style = Stroke(width = 6f),
            )
        }
    }
}
