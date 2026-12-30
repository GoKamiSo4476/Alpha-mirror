package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.data.ConnectionLogEntity
import com.example.ui.theme.CardStroke
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.LinkEmerald
import com.example.ui.theme.LinkEmeraldDim
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.TallyRed
import com.example.ui.theme.TelemetryTextStyle
import com.example.ui.theme.TelemetryValueStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.MonitorUiState
import com.example.viewmodel.MonitorViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StabilityScreen(
    state: MonitorUiState,
    logs: List<ConnectionLogEntity>,
    viewModel: MonitorViewModel,
    modifier: Modifier = Modifier,
) {
    val tel = state.telemetry
    val st = state.stability

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBlack),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text("Trung tâm ổn định kết nối", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                Text(
                    "Giám sát độ trễ thực, khóa Wi-Fi không Internet và cơ chế tự phục hồi",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }

        // Real Telemetry Metrics Grid
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricTile(
                    label = "ĐỘ TRỄ",
                    value = if (tel.latencyMs > 0) "${tel.latencyMs}ms" else "--",
                    color = if (tel.latencyMs in 1..90) LinkEmerald else CinemaAmber,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "JITTER",
                    value = if (tel.jitterMs > 0) "${tel.jitterMs}ms" else "--",
                    color = SignalCyan,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "TỐC ĐỘ",
                    value = if (tel.bitrateKbps > 0) "${tel.bitrateKbps}k" else "--",
                    color = TextPrimary,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricTile(
                    label = "KHUNG NHẬN",
                    value = "${tel.framesReceived}",
                    color = LinkEmerald,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "RỚT KHUNG",
                    value = "${tel.framesDropped}",
                    color = if (tel.framesDropped > 0) CinemaAmber else TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "RECONNECT",
                    value = "${tel.reconnectCount}",
                    color = if (tel.reconnectCount > 0) TallyRed else LinkEmerald,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Live Latency History Chart
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(GraphiteSurface)
                    .border(1.dp, CardStroke, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Biểu đồ độ trễ thực (ms)", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    val bandLabel = when {
                        tel.wifiFreqMhz == null -> "Chưa rõ băng tần"
                        tel.wifiFreqMhz >= 4900 -> "Wi-Fi 5GHz (${tel.wifiRssiDbm ?: "--"} dBm)"
                        else -> "Wi-Fi 2.4GHz (${tel.wifiRssiDbm ?: "--"} dBm)"
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Outlined.Wifi, contentDescription = null, tint = SignalCyan, modifier = Modifier.size(14.dp))
                        Text(bandLabel, style = TelemetryTextStyle.copy(fontSize = 10.sp), color = SignalCyan)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ObsidianBlack)
                        .padding(8.dp),
                ) {
                    if (state.latencyHistory.size < 2) {
                        Text(
                            text = "Kết nối tới máy ảnh Wi-Fi hoặc UVC để ghi nhận biểu đồ độ trễ thực tế.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    } else {
                        LatencyChart(values = state.latencyHistory, modifier = Modifier.fillMaxSize())
                    }
                }

                // Active Protection Status Badges
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ProtectionPill(
                        label = "Ghim Wi-Fi không Net",
                        active = tel.wifiBoundToNoInternet || st.bindWifiWithoutInternet,
                        modifier = Modifier.weight(1f),
                    )
                    ProtectionPill(
                        label = "WifiLock độ trễ thấp",
                        active = tel.wifiLockActive || st.highPerfWifiLock,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Watchdog Resilience Controls
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(GraphiteSurface)
                    .border(1.dp, CardStroke, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.Shield, contentDescription = null, tint = CinemaAmber, modifier = Modifier.size(20.dp))
                    Text("Cơ chế bảo vệ kết nối (Watchdog)", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }

                StabilitySwitchRow(
                    title = "Tự động kết nối lại (Exponential Backoff)",
                    subtitle = "Tự khôi phục luồng khi sóng nhiễu hoặc rớt gói",
                    checked = st.autoReconnect,
                    testTag = "switch_auto_reconnect",
                    onChange = { viewModel.updateStabilitySettings(st.copy(autoReconnect = it)) },
                )
                StabilitySwitchRow(
                    title = "Ghim mạng Wi-Fi máy ảnh không Internet",
                    subtitle = "Ngăn Android tự chuyển sang 4G/5G làm đứt stream",
                    checked = st.bindWifiWithoutInternet,
                    testTag = "switch_bind_wifi",
                    onChange = { viewModel.updateStabilitySettings(st.copy(bindWifiWithoutInternet = it)) },
                )
                StabilitySwitchRow(
                    title = "Giữ khóa WifiLock hiệu năng cao",
                    subtitle = "Chống chip Wi-Fi ngủ đông khi quay lâu",
                    checked = st.highPerfWifiLock,
                    testTag = "switch_wifi_lock",
                    onChange = { viewModel.updateStabilitySettings(st.copy(highPerfWifiLock = it)) },
                )
                StabilitySwitchRow(
                    title = "Ưu tiên giải mã độ trễ thấp (RGB_565)",
                    subtitle = "Giảm tải RAM/CPU giúp hình mượt hơn trên máy yếu",
                    checked = st.lowLatencyMode,
                    testTag = "switch_low_latency",
                    onChange = { viewModel.updateStabilitySettings(st.copy(lowLatencyMode = it)) },
                )
                StabilitySwitchRow(
                    title = "Luôn giữ sáng màn hình khi giám sát",
                    subtitle = "Tránh tắt màn hình giữa cảnh quay",
                    checked = st.keepScreenOn,
                    testTag = "switch_keep_screen_on",
                    onChange = { viewModel.updateStabilitySettings(st.copy(keepScreenOn = it)) },
                )

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Ngưỡng timeout mỗi khung hình", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        Text("${st.frameTimeoutMs} ms", style = TelemetryTextStyle, color = CinemaAmber)
                    }
                    Slider(
                        value = st.frameTimeoutMs.toFloat(),
                        onValueChange = { v -> viewModel.updateStabilitySettings(st.copy(frameTimeoutMs = v.toInt())) },
                        valueRange = 1500f..8000f,
                        colors = SliderDefaults.colors(thumbColor = CinemaAmber, activeTrackColor = CinemaAmber),
                    )
                }
            }
        }

        // Event Logs Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Nhật ký ổn định (${logs.size})", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                IconButton(
                    onClick = { viewModel.clearLogs() },
                    modifier = Modifier.testTag("clear_logs_btn"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteSweep,
                        contentDescription = "Xóa nhật ký kết nối",
                        tint = TextSecondary,
                    )
                }
            }
        }

        if (logs.isEmpty()) {
            item {
                Text(
                    "Chưa có sự kiện kết nối nào được ghi nhận.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        } else {
            items(logs, key = { it.id }) { log ->
                val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                val color = when (log.level) {
                    "OK" -> LinkEmerald
                    "WARN" -> CinemaAmber
                    "ERROR" -> TallyRed
                    else -> SignalCyan
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(GraphiteSurface)
                        .border(1.dp, CardStroke, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 5.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(color),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(log.source, style = TelemetryTextStyle.copy(fontSize = 10.sp), color = color)
                            Text(
                                fmt.format(Date(log.timestampMs)),
                                style = TelemetryTextStyle.copy(fontSize = 10.sp),
                                color = TextSecondary,
                            )
                        }
                        Text(log.message, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(GraphiteSurface)
            .border(1.dp, CardStroke, RoundedCornerShape(12.dp))
            .padding(vertical = 12.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(label, style = TelemetryTextStyle.copy(fontSize = 9.sp), color = TextSecondary)
        Text(value, style = TelemetryValueStyle.copy(fontSize = 17.sp), color = color)
    }
}

@Composable
private fun LatencyChart(values: List<Long>, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val maxV = (values.maxOrNull() ?: 100L).coerceAtLeast(60L).toFloat()

        // Horizontal guide lines
        for (i in 0..2) {
            val y = h * i / 2f
            drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, y), Offset(w, y), 1f)
        }

        val path = Path()
        values.forEachIndexed { idx, v ->
            val x = (idx.toFloat() / (values.size - 1).coerceAtLeast(1)) * w
            val y = h - (v / maxV) * (h * 0.88f) - 4f
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, SignalCyan, style = Stroke(width = 3f))

        values.forEachIndexed { idx, v ->
            val x = (idx.toFloat() / (values.size - 1).coerceAtLeast(1)) * w
            val y = h - (v / maxV) * (h * 0.88f) - 4f
            val dotColor = when {
                v < 90L -> LinkEmerald
                v < 180L -> CinemaAmber
                else -> TallyRed
            }
            drawCircle(dotColor, 3.5f, Offset(x, y))
        }
    }
}

@Composable
private fun ProtectionPill(label: String, active: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) LinkEmeraldDim else ElevatedSurface)
            .border(1.dp, if (active) LinkEmerald.copy(alpha = 0.7f) else CardStroke, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(if (active) LinkEmerald else TextSecondary),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = if (active) LinkEmerald else TextSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun StabilitySwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = ObsidianBlack, checkedTrackColor = LinkEmerald),
            modifier = Modifier.testTag(testTag),
        )
    }
}
