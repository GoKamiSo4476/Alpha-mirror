package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.data.SavedSnapshotEntity
import com.example.core.model.AspectGuide
import com.example.core.model.DesqueezeMode
import com.example.core.model.GridOverlayMode
import com.example.core.model.PeakingColor
import com.example.ui.components.TetherQuickReviewDialog
import com.example.ui.theme.CardStroke
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CinemaAmberDim
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.LinkEmerald
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SignalCyanDim
import com.example.ui.theme.TallyRed
import com.example.ui.theme.TelemetryTextStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.MonitorUiState
import com.example.viewmodel.MonitorViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ToolsScreen(
    state: MonitorUiState,
    snapshots: List<SavedSnapshotEntity>,
    viewModel: MonitorViewModel,
    onJumpToMonitor: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lutImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importCubeLut(uri)
        }
    }

    var previewSnapshot by remember { mutableStateOf<SavedSnapshotEntity?>(null) }

    previewSnapshot?.let { snap ->
        val fmt = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault())
        val dimText = if (snap.width > 0 && snap.height > 0) "${snap.width}×${snap.height}" else "RAW"
        TetherQuickReviewDialog(
            filePath = snap.filePath,
            title = snap.title,
            meta = "$dimText • ${snap.lutName} • ${fmt.format(Date(snap.createdAtMs))}",
            onDismiss = { previewSnapshot = null },
        )
    }

    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_lut_preview_scene)
    } else null

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBlack),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Màu LUT & Công cụ", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                    Text(
                        "Tất cả tính năng Monitor Pro hoàn toàn miễn phí",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
                Button(
                    onClick = { lutImportLauncher.launch(arrayOf("*/*")) },
                    colors = ButtonDefaults.buttonColors(containerColor = CinemaAmber, contentColor = ObsidianBlack),
                    modifier = Modifier.height(48.dp).testTag("import_cube_lut_btn"),
                ) {
                    Icon(Icons.Outlined.FileUpload, contentDescription = "Nhập tệp LUT .cube", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(".cube")
                }
            }
        }

        // LUT Reference Preview Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 7.5f)
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, CardStroke, RoundedCornerShape(16.dp))
                    .clickable {
                        viewModel.loadCalibrationFrame(usePhotoScene = true)
                        viewModel.updateTools { it.copy(lutEnabled = true) }
                        onJumpToMonitor()
                    },
            ) {
                AsyncImage(
                    model = R.drawable.img_lut_preview_scene,
                    contentDescription = "Cảnh thử nghiệm LUT 35mm",
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(ObsidianBlack.copy(alpha = 0.72f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "Chạm để mở ảnh chuẩn 35mm trên màn hình Giám sát và thử màu LUT trực tiếp",
                        style = MaterialTheme.typography.labelMedium,
                        color = CinemaAmber,
                    )
                }
            }
        }

        // LUT Library Section
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Thư viện LUT 3D (${state.availableLuts.size})", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Bật LUT", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Switch(
                        checked = state.tools.lutEnabled,
                        onCheckedChange = { checked -> viewModel.updateTools { it.copy(lutEnabled = checked) } },
                        colors = SwitchDefaults.colors(checkedThumbColor = ObsidianBlack, checkedTrackColor = CinemaAmber),
                        modifier = Modifier.testTag("tools_lut_switch"),
                    )
                }
            }
        }

        items(state.availableLuts, key = { it.id }) { lut ->
            val selected = state.tools.selectedLutId == lut.id
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) CinemaAmberDim.copy(alpha = 0.65f) else GraphiteSurface)
                    .border(1.dp, if (selected) CinemaAmber else CardStroke, RoundedCornerShape(12.dp))
                    .clickable {
                        viewModel.updateTools { it.copy(selectedLutId = lut.id, lutEnabled = true) }
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(lut.name, style = MaterialTheme.typography.titleSmall, color = if (selected) CinemaAmber else TextPrimary)
                        Text(
                            lut.category,
                            style = TelemetryTextStyle.copy(fontSize = 9.sp),
                            color = SignalCyan,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(SignalCyanDim)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Text(lut.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                if (!lut.isBuiltIn) {
                    IconButton(onClick = { viewModel.deleteCustomLut(lut.id) }) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Xóa LUT tùy chỉnh",
                            tint = TallyRed,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else if (selected) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = "Đang dùng",
                        tint = CinemaAmber,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        // Peaking, Zebra, Color Grading Adjustments
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(GraphiteSurface)
                    .border(1.dp, CardStroke, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Hỗ trợ lấy nét & Phơi sáng", style = MaterialTheme.typography.titleMedium, color = TextPrimary)

                Text("Màu viền Focus Peaking", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PeakingColor.entries.forEach { pc ->
                        val active = state.tools.peakingColor == pc
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(if (active) Color(pc.argb).copy(alpha = 0.25f) else ElevatedSurface)
                                .border(2.dp, if (active) Color(pc.argb) else CardStroke, CircleShape)
                                .clickable {
                                    viewModel.updateTools { it.copy(peakingColor = pc, peakingEnabled = true) }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Color(pc.argb)),
                            )
                        }
                    }
                }

                // Zebra threshold
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Ngưỡng cảnh báo Zebra", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Text("${state.tools.zebraThresholdIre} IRE", style = TelemetryTextStyle, color = CinemaAmber)
                }
                Slider(
                    value = state.tools.zebraThresholdIre.toFloat(),
                    onValueChange = { v -> viewModel.updateTools { it.copy(zebraThresholdIre = v.toInt()) } },
                    valueRange = 70f..100f,
                    colors = SliderDefaults.colors(thumbColor = CinemaAmber, activeTrackColor = CinemaAmber),
                )

                // Image Grading sliders
                SliderRow(
                    label = "Độ sáng (Brightness)",
                    valueText = String.format(Locale.US, "%+.2f", state.tools.brightness),
                    value = state.tools.brightness,
                    range = -0.4f..0.4f,
                    onValueChange = { v -> viewModel.updateTools { it.copy(brightness = v) } },
                )
                SliderRow(
                    label = "Tương phản (Contrast)",
                    valueText = String.format(Locale.US, "%.2f×", state.tools.contrast),
                    value = state.tools.contrast,
                    range = 0.5f..1.8f,
                    onValueChange = { v -> viewModel.updateTools { it.copy(contrast = v) } },
                )
                SliderRow(
                    label = "Bão hòa (Saturation)",
                    valueText = String.format(Locale.US, "%.2f×", state.tools.saturation),
                    value = state.tools.saturation,
                    range = 0f..2f,
                    onValueChange = { v -> viewModel.updateTools { it.copy(saturation = v) } },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Kiểm tra tương phản đen trắng", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    Switch(
                        checked = state.tools.monochromeCheck,
                        onCheckedChange = { v -> viewModel.updateTools { it.copy(monochromeCheck = v) } },
                        colors = SwitchDefaults.colors(checkedThumbColor = ObsidianBlack, checkedTrackColor = CinemaAmber),
                    )
                }

                Button(
                    onClick = {
                        viewModel.updateTools {
                            it.copy(brightness = 0f, contrast = 1f, saturation = 1f, monochromeCheck = false)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ElevatedSurface, contentColor = TextPrimary),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Text("Đặt lại cân chỉnh hình ảnh")
                }
            }
        }

        // Frame Guides, Safe Area, Anamorphic De-squeeze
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
                Text("Khung tỉ lệ & Ống kính Anamorphic", style = MaterialTheme.typography.titleMedium, color = TextPrimary)

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AspectGuide.entries.forEach { guide ->
                        FilterChip(
                            selected = state.tools.aspectGuide == guide,
                            onClick = { viewModel.updateTools { it.copy(aspectGuide = guide) } },
                            label = { Text(guide.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CinemaAmberDim,
                                selectedLabelColor = CinemaAmber,
                            ),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GridOverlayMode.entries.forEach { g ->
                        FilterChip(
                            selected = state.tools.gridMode == g,
                            onClick = { viewModel.updateTools { it.copy(gridMode = g) } },
                            label = { Text(g.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SignalCyanDim,
                                selectedLabelColor = SignalCyan,
                            ),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DesqueezeMode.entries.forEach { d ->
                        FilterChip(
                            selected = state.tools.desqueezeMode == d,
                            onClick = { viewModel.updateTools { it.copy(desqueezeMode = d) } },
                            label = { Text("Anam ${d.label}") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CinemaAmberDim,
                                selectedLabelColor = CinemaAmber,
                            ),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Vùng an toàn (Safe Area 80/90%)", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    Switch(
                        checked = state.tools.safeAreaEnabled,
                        onCheckedChange = { v -> viewModel.updateTools { it.copy(safeAreaEnabled = v) } },
                    )
                }
            }
        }

        // Saved Snapshots & Tethered Photos Gallery (Room DB)
        item {
            Text(
                text = "Ảnh Tether & Giám sát đã lưu (${snapshots.size})",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        if (snapshots.isEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(GraphiteSurface)
                        .border(1.dp, CardStroke, RoundedCornerShape(14.dp))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Outlined.Image, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(28.dp))
                    Text(
                        "Chưa có ảnh nào được lưu. Khi chụp bằng Sony USB PC Remote (Tether) hoặc bấm 'Lưu khung', ảnh sẽ xuất hiện ở đây.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
        } else {
            items(snapshots, key = { it.id }) { snap ->
                val fmt = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault())
                val isTether = snap.lutName.startsWith("Tether")
                val isRaw = snap.lutName.contains("RAW")
                val dimText = if (snap.width > 0 && snap.height > 0) "${snap.width}×${snap.height}" else "RAW"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(GraphiteSurface)
                        .border(1.dp, if (isTether) SignalCyan.copy(alpha = 0.55f) else CardStroke, RoundedCornerShape(12.dp))
                        .clickable { previewSnapshot = snap }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (isRaw) {
                        Box(
                            modifier = Modifier
                                .width(84.dp)
                                .height(54.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(ElevatedSurface),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("RAW", style = TelemetryTextStyle, color = CinemaAmber)
                        }
                    } else {
                        AsyncImage(
                            model = File(snap.filePath),
                            contentDescription = snap.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(84.dp)
                                .height(54.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.Black),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                snap.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (isTether) {
                                Text(
                                    "TETHER",
                                    style = TelemetryTextStyle.copy(fontSize = 8.sp),
                                    color = SignalCyan,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(SignalCyanDim)
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                            }
                        }
                        Text(
                            "$dimText • ${snap.lutName} • ${fmt.format(Date(snap.createdAtMs))}",
                            style = TelemetryTextStyle.copy(fontSize = 10.sp),
                            color = if (isTether) SignalCyan else LinkEmerald,
                        )
                    }
                    IconButton(onClick = { viewModel.deleteSnapshot(snap) }) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Xóa ảnh",
                            tint = TallyRed,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Text(valueText, style = TelemetryTextStyle, color = SignalCyan)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = SignalCyan, activeTrackColor = SignalCyan),
        )
    }
}
