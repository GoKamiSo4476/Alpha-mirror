package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.example.core.model.CameraRemoteSettings
import com.example.core.model.FocusLockState
import com.example.core.model.SonyFocusArea
import com.example.core.model.SonyFocusMode
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.LinkEmerald
import com.example.ui.theme.SignalCyan
import kotlin.math.min

/**
 * Computes the exact on-screen [Rect] occupied by a ContentScale.Fit image inside a container.
 * Used identically by both [FocusAreaOverlay] rendering and tap-to-focus coordinate mapping.
 */
fun computeFittedImageRect(
    containerW: Float,
    containerH: Float,
    imageW: Int,
    imageH: Int,
): Rect {
    if (containerW <= 0f || containerH <= 0f) return Rect.Zero
    if (imageW <= 0 || imageH <= 0) return Rect(0f, 0f, containerW, containerH)

    val imgAspect = imageW.toFloat() / imageH.toFloat()
    val containerAspect = containerW / containerH
    return if (imgAspect > containerAspect) {
        val drawH = containerW / imgAspect
        val top = (containerH - drawH) * 0.5f
        Rect(0f, top, containerW, top + drawH)
    } else {
        val drawW = containerH * imgAspect
        val left = (containerW - drawW) * 0.5f
        Rect(left, 0f, left + drawW, containerH)
    }
}

/**
 * Authentic Sony Alpha / Monitor & Control style focus area brackets & touch-AF reticle.
 */
@Composable
fun FocusAreaOverlay(
    remote: CameraRemoteSettings,
    imageWidth: Int,
    imageHeight: Int,
    modifier: Modifier = Modifier,
) {
    val targetColor = when {
        remote.focusMode == SonyFocusMode.MF -> CinemaAmber.copy(alpha = 0.72f)
        remote.focusLockState == FocusLockState.LOCKED -> LinkEmerald
        remote.focusLockState == FocusLockState.FOCUSING -> CinemaAmber
        remote.focusArea == SonyFocusArea.TRACKING_WIDE ||
            remote.focusArea == SonyFocusArea.TRACKING_ZONE ||
            remote.focusArea == SonyFocusArea.TRACKING_CENTER ||
            remote.focusArea == SonyFocusArea.TRACKING_SPOT_S ||
            remote.focusArea == SonyFocusArea.TRACKING_SPOT ||
            remote.focusArea == SonyFocusArea.TRACKING_SPOT_L ||
            remote.focusArea == SonyFocusArea.TRACKING_EXPAND -> SignalCyan.copy(alpha = 0.92f)
        else -> Color.White.copy(alpha = 0.88f)
    }

    val strokeColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 160),
        label = "focus_color",
    )

    val bracketScale by animateFloatAsState(
        targetValue = when (remote.focusLockState) {
            FocusLockState.FOCUSING -> 1.14f
            FocusLockState.LOCKED -> 0.96f
            FocusLockState.IDLE -> 1.0f
        },
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "focus_scale",
    )

    val textMeasurer = rememberTextMeasurer()

    Canvas(modifier = modifier.fillMaxSize()) {
        val imgRect = computeFittedImageRect(size.width, size.height, imageWidth, imageHeight)
        if (imgRect.width <= 4f || imgRect.height <= 4f) return@Canvas

        val minDim = min(imgRect.width, imgRect.height)
        val strokePx = (minDim * 0.0055f).coerceIn(2.0f, 4.5f)
        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)

        val fx = imgRect.left + remote.focusX.coerceIn(0.05f, 0.95f) * imgRect.width
        val fy = imgRect.top + remote.focusY.coerceIn(0.05f, 0.95f) * imgRect.height

        val labelRect: Rect = when (remote.focusArea) {
            SonyFocusArea.WIDE -> {
                val insetX = imgRect.width * 0.06f
                val insetY = imgRect.height * 0.08f
                val wideRect = Rect(
                    imgRect.left + insetX,
                    imgRect.top + insetY,
                    imgRect.right - insetX,
                    imgRect.bottom - insetY,
                )
                drawCornerBrackets(wideRect, cornerLen = minDim * 0.065f, color = strokeColor.copy(alpha = 0.72f), strokePx = strokePx)
                if (remote.focusLockState != FocusLockState.IDLE) {
                    val lockedSpot = centeredRect(fx, fy, minDim * 0.14f * bracketScale, minDim * 0.14f * bracketScale, imgRect)
                    drawFullRectOutline(lockedSpot, strokeColor, strokePx)
                    lockedSpot
                } else {
                    wideRect
                }
            }

            SonyFocusArea.ZONE -> {
                val zoneW = imgRect.width * 0.34f * bracketScale
                val zoneH = imgRect.height * 0.38f * bracketScale
                val zoneRect = centeredRect(fx, fy, zoneW, zoneH, imgRect)
                drawRect(
                    color = strokeColor,
                    topLeft = zoneRect.topLeft,
                    size = zoneRect.size,
                    style = Stroke(width = strokePx * 0.8f, pathEffect = dashEffect),
                )
                drawCornerBrackets(zoneRect, cornerLen = minDim * 0.05f, color = strokeColor, strokePx = strokePx * 1.15f)
                // Inner 3x3 zone grid
                for (i in 1..2) {
                    val gx = zoneRect.left + zoneRect.width * (i / 3f)
                    val gy = zoneRect.top + zoneRect.height * (i / 3f)
                    drawLine(strokeColor.copy(alpha = 0.42f), Offset(gx, zoneRect.top), Offset(gx, zoneRect.bottom), strokeWidth = 1.5f)
                    drawLine(strokeColor.copy(alpha = 0.42f), Offset(zoneRect.left, gy), Offset(zoneRect.right, gy), strokeWidth = 1.5f)
                }
                zoneRect
            }

            SonyFocusArea.CENTER -> {
                val boxSize = minDim * 0.18f * bracketScale
                val centerRect = centeredRect(imgRect.center.x, imgRect.center.y, boxSize, boxSize, imgRect)
                drawCornerBrackets(centerRect, cornerLen = boxSize * 0.30f, color = strokeColor, strokePx = strokePx * 1.1f)
                drawLine(strokeColor.copy(alpha = 0.6f), Offset(centerRect.center.x - 8f, centerRect.center.y), Offset(centerRect.center.x + 8f, centerRect.center.y), 1.8f)
                drawLine(strokeColor.copy(alpha = 0.6f), Offset(centerRect.center.x, centerRect.center.y - 8f), Offset(centerRect.center.x, centerRect.center.y + 8f), 1.8f)
                centerRect
            }

            SonyFocusArea.SPOT_S -> {
                val boxSize = minDim * 0.09f * bracketScale
                val r = centeredRect(fx, fy, boxSize, boxSize, imgRect)
                drawFullRectOutline(r, strokeColor, strokePx)
                drawCornerBrackets(r, cornerLen = boxSize * 0.28f, color = strokeColor, strokePx = strokePx * 1.3f)
                r
            }

            SonyFocusArea.SPOT_M -> {
                val boxSize = minDim * 0.145f * bracketScale
                val r = centeredRect(fx, fy, boxSize, boxSize, imgRect)
                drawFullRectOutline(r, strokeColor, strokePx * 0.9f)
                drawCornerBrackets(r, cornerLen = boxSize * 0.26f, color = strokeColor, strokePx = strokePx * 1.25f)
                r
            }

            SonyFocusArea.SPOT_L -> {
                val boxSize = minDim * 0.22f * bracketScale
                val r = centeredRect(fx, fy, boxSize, boxSize, imgRect)
                drawFullRectOutline(r, strokeColor, strokePx * 0.9f)
                drawCornerBrackets(r, cornerLen = boxSize * 0.25f, color = strokeColor, strokePx = strokePx * 1.25f)
                r
            }

            SonyFocusArea.EXPAND_SPOT -> {
                val boxSize = minDim * 0.125f * bracketScale
                val r = centeredRect(fx, fy, boxSize, boxSize, imgRect)
                drawFullRectOutline(r, strokeColor, strokePx)
                // Surrounding 8 expansion points like Sony Expand Flexible Spot
                val spread = boxSize * 0.92f
                val dotR = (minDim * 0.009f).coerceIn(2.8f, 5.5f)
                for (dx in -1..1) {
                    for (dy in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val px = (r.center.x + dx * spread).coerceIn(imgRect.left + 4f, imgRect.right - 4f)
                        val py = (r.center.y + dy * spread).coerceIn(imgRect.top + 4f, imgRect.bottom - 4f)
                        drawCircle(color = strokeColor.copy(alpha = 0.72f), radius = dotR, center = Offset(px, py))
                    }
                }
                r
            }

            SonyFocusArea.TRACKING_WIDE,
            SonyFocusArea.TRACKING_ZONE,
            SonyFocusArea.TRACKING_CENTER,
            SonyFocusArea.TRACKING_SPOT_S,
            SonyFocusArea.TRACKING_SPOT,
            SonyFocusArea.TRACKING_SPOT_L,
            SonyFocusArea.TRACKING_EXPAND -> {
                val baseRatio = when (remote.focusArea) {
                    SonyFocusArea.TRACKING_WIDE, SonyFocusArea.TRACKING_ZONE -> 0.21f
                    SonyFocusArea.TRACKING_SPOT_S -> 0.105f
                    SonyFocusArea.TRACKING_SPOT_L -> 0.20f
                    SonyFocusArea.TRACKING_EXPAND -> 0.15f
                    else -> 0.145f
                }
                val boxSize = baseRatio * minDim * bracketScale
                val r = centeredRect(fx, fy, boxSize, boxSize, imgRect)
                val inner = Rect(r.left + 6f, r.top + 6f, r.right - 6f, r.bottom - 6f)
                drawDoubleTrackingReticle(r, inner, strokeColor, strokePx)
                r
            }
        }

        // Small compact Sony-style tag pill above/below focus box
        val badgeText = when {
            remote.focusMode == SonyFocusMode.MF -> "MF"
            remote.focusLockState == FocusLockState.LOCKED -> "AF • KHÓA"
            remote.focusLockState == FocusLockState.FOCUSING -> "AF..."
            else -> remote.focusArea.shortLabel
        }
        val measured = textMeasurer.measure(
            text = badgeText,
            style = TextStyle(
                color = strokeColor,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            ),
        )
        val padX = 6f
        val padY = 2f
        val tagW = measured.size.width + padX * 2f
        val tagH = measured.size.height + padY * 2f
        val tagX = (labelRect.left).coerceIn(imgRect.left + 4f, (imgRect.right - tagW - 4f).coerceAtLeast(imgRect.left + 4f))
        val preferredY = if (labelRect.top - tagH - 6f >= imgRect.top + 4f) {
            labelRect.top - tagH - 6f
        } else {
            (labelRect.bottom + 6f).coerceAtMost(imgRect.bottom - tagH - 4f)
        }
        drawRect(
            color = Color.Black.copy(alpha = 0.62f),
            topLeft = Offset(tagX, preferredY),
            size = Size(tagW, tagH),
        )
        drawText(
            textLayoutResult = measured,
            topLeft = Offset(tagX + padX, preferredY + padY),
        )
    }
}

private fun centeredRect(cx: Float, cy: Float, w: Float, h: Float, bounds: Rect): Rect {
    val hw = w * 0.5f
    val hh = h * 0.5f
    val clampedX = cx.coerceIn(bounds.left + hw, (bounds.right - hw).coerceAtLeast(bounds.left + hw))
    val clampedY = cy.coerceIn(bounds.top + hh, (bounds.bottom - hh).coerceAtLeast(bounds.top + hh))
    return Rect(clampedX - hw, clampedY - hh, clampedX + hw, clampedY + hh)
}

private fun DrawScope.drawFullRectOutline(rect: Rect, color: Color, strokePx: Float) {
    // Dark halo for legibility over bright skies/highlights
    drawRect(
        color = Color.Black.copy(alpha = 0.45f),
        topLeft = rect.topLeft,
        size = rect.size,
        style = Stroke(width = strokePx + 2.2f),
    )
    drawRect(
        color = color.copy(alpha = 0.85f),
        topLeft = rect.topLeft,
        size = rect.size,
        style = Stroke(width = strokePx * 0.8f),
    )
}

private fun DrawScope.drawCornerBrackets(rect: Rect, cornerLen: Float, color: Color, strokePx: Float) {
    val len = cornerLen.coerceAtMost(min(rect.width, rect.height) * 0.45f)
    val segments = listOf(
        Offset(rect.left, rect.top) to Offset(rect.left + len, rect.top),
        Offset(rect.left, rect.top) to Offset(rect.left, rect.top + len),
        Offset(rect.right, rect.top) to Offset(rect.right - len, rect.top),
        Offset(rect.right, rect.top) to Offset(rect.right, rect.top + len),
        Offset(rect.left, rect.bottom) to Offset(rect.left + len, rect.bottom),
        Offset(rect.left, rect.bottom) to Offset(rect.left, rect.bottom - len),
        Offset(rect.right, rect.bottom) to Offset(rect.right - len, rect.bottom),
        Offset(rect.right, rect.bottom) to Offset(rect.right, rect.bottom - len),
    )
    segments.forEach { (start, end) ->
        drawLine(Color.Black.copy(alpha = 0.55f), start, end, strokeWidth = strokePx + 2.5f, cap = StrokeCap.Square)
        drawLine(color, start, end, strokeWidth = strokePx, cap = StrokeCap.Square)
    }
}

private fun DrawScope.drawDoubleTrackingReticle(outer: Rect, inner: Rect, color: Color, strokePx: Float) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
    drawRect(
        color = Color.Black.copy(alpha = 0.5f),
        topLeft = outer.topLeft,
        size = outer.size,
        style = Stroke(width = strokePx + 2f),
    )
    drawCornerBrackets(outer, cornerLen = min(outer.width, outer.height) * 0.28f, color = color, strokePx = strokePx * 1.15f)
    drawRect(
        color = color.copy(alpha = 0.9f),
        topLeft = inner.topLeft,
        size = inner.size,
        style = Stroke(width = (strokePx * 0.75f).coerceAtLeast(1.8f), pathEffect = dash),
    )
}
