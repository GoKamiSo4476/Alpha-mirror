package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.ScopeData
import com.example.core.model.ScopeMode
import com.example.ui.theme.CardStroke
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.LinkEmerald
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.TallyRed
import com.example.ui.theme.TelemetryTextStyle
import com.example.ui.theme.TextSecondary
import kotlin.math.min

@Composable
fun ScopesPanel(
    scopeMode: ScopeMode,
    scopeData: ScopeData,
    onCycleMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (scopeMode == ScopeMode.OFF) return

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianBlack.copy(alpha = 0.84f))
            .border(1.dp, CardStroke.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
            .clickable { onCycleMode() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = scopeMode.label.uppercase(),
                style = TelemetryTextStyle.copy(fontSize = 9.sp),
                color = SignalCyan,
            )
            Text(
                text = "AVG ${scopeData.avgIre} • PK ${scopeData.peakIre}" +
                    if (scopeData.clippedPercent > 0.5f) " • CLIP" else "",
                style = TelemetryTextStyle.copy(fontSize = 9.sp),
                color = if (scopeData.clippedPercent > 0.5f) TallyRed else TextSecondary,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
                .padding(top = 4.dp),
        ) {
            when (scopeMode) {
                ScopeMode.WAVEFORM -> WaveformCanvas(scopeData)
                ScopeMode.HISTOGRAM -> HistogramCanvas(scopeData)
                ScopeMode.RGB_PARADE -> RgbParadeCanvas(scopeData)
                ScopeMode.VECTORSCOPE -> VectorscopeCanvas(scopeData)
                ScopeMode.OFF -> Unit
            }
        }
    }
}

@Composable
private fun WaveformCanvas(data: ScopeData) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val gridColor = Color.White.copy(alpha = 0.10f)
        // IRE reference lines (0, 25, 50, 75, 100)
        for (i in 0..4) {
            val y = h * (1f - i / 4f)
            drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
        }
        val cols = data.waveformColumns
        if (cols.isEmpty()) return@Canvas
        val colW = w / cols.size
        val rows = cols[0].size
        val rowH = h / rows
        for (x in cols.indices) {
            val col = cols[x]
            val px = x * colW + colW / 2f
            for (y in col.indices) {
                val intensity = col[y]
                if (intensity > 0.04f) {
                    val py = h - (y + 0.5f) * rowH
                    val dotColor = if (y >= rows - 2) {
                        TallyRed.copy(alpha = (0.4f + intensity * 0.6f).coerceAtMost(1f))
                    } else {
                        SignalCyan.copy(alpha = (0.18f + intensity * 0.82f).coerceAtMost(1f))
                    }
                    drawCircle(
                        color = dotColor,
                        radius = (min(colW, rowH) * 0.72f).coerceAtLeast(1.2f),
                        center = Offset(px, py),
                    )
                }
            }
        }
    }
}

@Composable
private fun HistogramCanvas(data: ScopeData) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val gridColor = Color.White.copy(alpha = 0.10f)
        for (i in 1..3) {
            val x = w * i / 4f
            drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
        }

        fun drawCurve(bins: FloatArray, color: Color, fillAlpha: Float) {
            if (bins.isEmpty()) return
            val path = Path().apply {
                moveTo(0f, h)
                bins.forEachIndexed { idx, v ->
                    val x = (idx.toFloat() / (bins.size - 1)) * w
                    val y = h - (v * h * 0.94f)
                    lineTo(x, y)
                }
                lineTo(w, h)
                close()
            }
            drawPath(path, color.copy(alpha = fillAlpha))
            drawPath(path, color.copy(alpha = 0.9f), style = Stroke(width = 1.6f))
        }

        drawCurve(data.rHistogram, TallyRed, 0.18f)
        drawCurve(data.gHistogram, LinkEmerald, 0.18f)
        drawCurve(data.bHistogram, SignalCyan, 0.18f)
        drawCurve(data.lumaHistogram, Color.White, 0.22f)
    }
}

@Composable
private fun RgbParadeCanvas(data: ScopeData) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val segW = w / 3f
        val gridColor = Color.White.copy(alpha = 0.10f)
        for (i in 1..2) {
            drawLine(gridColor, Offset(segW * i, 0f), Offset(segW * i, h), strokeWidth = 1f)
        }

        fun drawChannel(grid: Array<FloatArray>, xOffset: Float, color: Color) {
            if (grid.isEmpty()) return
            val colW = segW / grid.size
            val rows = grid[0].size
            val rowH = h / rows
            for (x in grid.indices) {
                val col = grid[x]
                val px = xOffset + x * colW + colW / 2f
                for (y in col.indices) {
                    val intensity = col[y]
                    if (intensity > 0.05f) {
                        val py = h - (y + 0.5f) * rowH
                        drawCircle(
                            color = color.copy(alpha = (0.2f + intensity * 0.8f).coerceAtMost(1f)),
                            radius = (min(colW, rowH) * 0.7f).coerceAtLeast(1.1f),
                            center = Offset(px, py),
                        )
                    }
                }
            }
        }

        drawChannel(data.rParade, 0f, TallyRed)
        drawChannel(data.gParade, segW, LinkEmerald)
        drawChannel(data.bParade, segW * 2f, SignalCyan)
    }
}

@Composable
private fun VectorscopeCanvas(data: ScopeData) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = min(size.width, size.height) * 0.46f
        val graticule = Color.White.copy(alpha = 0.18f)

        drawCircle(graticule, r, Offset(cx, cy), style = Stroke(width = 1.2f))
        drawCircle(graticule.copy(alpha = 0.10f), r * 0.5f, Offset(cx, cy), style = Stroke(width = 1f))
        drawLine(graticule, Offset(cx - r, cy), Offset(cx + r, cy), strokeWidth = 1f)
        drawLine(graticule, Offset(cx, cy - r), Offset(cx, cy + r), strokeWidth = 1f)

        // Skin-tone indicator line (~123° I-line)
        drawLine(
            color = CinemaAmber.copy(alpha = 0.65f),
            start = Offset(cx, cy),
            end = Offset(cx - r * 0.45f, cy - r * 0.85f),
            strokeWidth = 1.5f,
            cap = StrokeCap.Round,
        )

        val pts = data.vectorPoints
        var i = 0
        while (i + 1 < pts.size) {
            val cb = pts[i]
            val cr = pts[i + 1]
            drawCircle(
                color = SignalCyan.copy(alpha = 0.55f),
                radius = 1.8f,
                center = Offset(cx + cb * r * 1.45f, cy - cr * r * 1.45f),
            )
            i += 2
        }
    }
}

@Composable
fun FalseColorLegendStrip(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(ObsidianBlack.copy(alpha = 0.82f))
            .border(1.dp, CardStroke, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val stops = listOf(
            "0" to Color(0xFF7B2CBF),
            "15" to Color(0xFF2563EB),
            "35" to Color(0xFF06B6D4),
            "50" to Color(0xFF22C55E),
            "75" to Color(0xFFEAB308),
            "90" to Color(0xFFF97316),
            "100" to Color(0xFFEF4444),
        )
        stops.forEach { (ire, col) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(8.dp)
                        .height(8.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(col),
                )
                Text(
                    text = ire,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                    color = TextSecondary,
                )
            }
        }
    }
}
