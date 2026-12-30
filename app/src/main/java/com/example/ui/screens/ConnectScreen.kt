package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.data.CameraProfileEntity
import com.example.core.model.SourceProtocol
import com.example.core.model.UsbDeviceSummary
import com.example.ui.components.AddProfileSheet
import com.example.ui.theme.CardStroke
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CinemaAmberDim
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.LinkEmerald
import com.example.ui.theme.LinkEmeraldDim
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SignalCyanDim
import com.example.ui.theme.TallyRed
import com.example.ui.theme.TelemetryTextStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.MonitorUiState
import com.example.viewmodel.MonitorViewModel

@Composable
fun ConnectScreen(
    state: MonitorUiState,
    profiles: List<CameraProfileEntity>,
    viewModel: MonitorViewModel,
    onConnectedToMonitor: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAddSheet by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<CameraProfileEntity?>(null) }

    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_connect_hero)
    } else null

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBlack),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Editorial Darkroom Hero Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 8.2f)
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.dp, CardStroke, RoundedCornerShape(18.dp)),
            ) {
                AsyncImage(
                    model = R.drawable.img_connect_hero,
                    contentDescription = "CineLink Camera Field Monitor",
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    ObsidianBlack.copy(alpha = 0.96f),
                                    ObsidianBlack.copy(alpha = 0.72f),
                                    Color.Transparent,
                                )
                            )
                        )
                        .padding(16.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxWidth(0.75f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "SONY USB PTP • WIFI • UVC BULK",
                            style = TelemetryTextStyle.copy(fontSize = 9.sp, letterSpacing = 0.8.sp),
                            color = CinemaAmber,
                        )
                        Text(
                            text = "Kết nối máy ảnh",
                            style = MaterialTheme.typography.headlineSmall,
                            color = TextPrimary,
                        )
                        Text(
                            text = "Bắt Live View Sony trực tiếp qua cáp USB (chế độ PC Remote) hoàn toàn miễn phí.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
            }
        }

        // Action Row: Scan Network & Add Profile
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = { viewModel.scanNetworkForCameras() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SignalCyanDim,
                        contentColor = SignalCyan,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .border(1.dp, SignalCyan.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
                        .testTag("scan_network_btn"),
                ) {
                    if (state.isScanningNetwork) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = SignalCyan,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Radar,
                            contentDescription = "Quét máy ảnh Wi-Fi",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (state.isScanningNetwork) "Đang quét..." else "Quét LAN")
                }

                Button(
                    onClick = {
                        editingProfile = null
                        showAddSheet = true
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CinemaAmber,
                        contentColor = ObsidianBlack,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("add_profile_btn"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = "Thêm cấu hình máy ảnh",
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Thêm máy")
                }
            }
        }

        // Discovered LAN Cameras (if any found)
        if (state.discoveredCameras.isNotEmpty()) {
            item {
                Text(
                    text = "Điểm phát tìm thấy (${state.discoveredCameras.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = LinkEmerald,
                )
            }
            items(state.discoveredCameras) { cam ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(LinkEmeraldDim.copy(alpha = 0.45f))
                        .border(1.dp, LinkEmerald.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                        .clickable {
                            viewModel.connectDiscovered(cam)
                            onConnectedToMonitor()
                        }
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(cam.hintLabel, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Text(
                            "${cam.ip}:${cam.port} • ${cam.protocol.shortLabel} • ${cam.responseMs}ms",
                            style = TelemetryTextStyle,
                            color = LinkEmerald,
                        )
                    }
                    Text("Kết nối", style = MaterialTheme.typography.labelLarge, color = LinkEmerald)
                }
            }
        }

        // Real USB Host / Sony PTP / UVC Capture Card Panel
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Usb,
                        contentDescription = null,
                        tint = CinemaAmber,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Máy ảnh Sony USB / HDMI Capture",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                }
                IconButton(
                    onClick = { viewModel.refreshUsbDevices() },
                    modifier = Modifier.testTag("refresh_usb_btn"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Quét lại thiết bị USB",
                        tint = TextSecondary,
                    )
                }
            }
        }

        if (state.usbDevices.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(GraphiteSurface)
                        .border(1.dp, CardStroke, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Chưa phát hiện cáp USB OTG / máy ảnh Sony",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                    Text(
                        text = "1. Dùng cáp USB-C / Micro-USB có truyền dữ liệu (OTG).\n" +
                            "2. Trên máy ảnh Sony đời cũ (A7III, A6400...): MENU → Setup → USB Connection → chọn 'PC Remote'.\n" +
                            "3. Trên Sony đời mới (A7IV, FX3, FX30, ZV-E10, A6700): MENU → Network → Transfer/Remote → PC Remote Function → ON (chọn USB).\n" +
                            "4. KHÔNG chọn Mass Storage / MTP / USB Streaming nếu muốn bắt trực tiếp qua cổng USB.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.refreshUsbDevices() },
                            colors = ButtonDefaults.buttonColors(containerColor = CinemaAmber, contentColor = ObsidianBlack),
                            modifier = Modifier.height(48.dp).testTag("rescan_sony_usb_btn"),
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Quét USB")
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.startPhoneCameraTestMode()
                                onConnectedToMonitor()
                            },
                            modifier = Modifier.height(48.dp).testTag("phone_cam_test_btn"),
                        ) {
                            Icon(Icons.Outlined.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Thử bằng Cam ĐT")
                        }
                    }
                }
            }
        } else {
            items(state.usbDevices, key = { it.deviceName }) { dev ->
                UsbDeviceCard(
                    device = dev,
                    onRequestPermission = { viewModel.requestUsbPermission(dev.deviceName) },
                    onConnect = {
                        viewModel.connectUsbByName(dev.deviceName)
                        onConnectedToMonitor()
                    },
                )
            }
        }

        // Saved Camera Profiles (Room DB)
        item {
            Text(
                text = "Cấu hình máy ảnh đã lưu (${profiles.size})",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        items(profiles, key = { it.id }) { profile ->
            val proto = runCatching { SourceProtocol.valueOf(profile.protocol) }
                .getOrDefault(SourceProtocol.MJPEG_HTTP)
            val isActive = state.activeProfileId == profile.id
            val isUsb = proto == SourceProtocol.SONY_USB_PTP || proto == SourceProtocol.CAMERAX_UVC

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isActive) ElevatedSurface else GraphiteSurface)
                    .border(
                        width = if (isActive) 1.5.dp else 1.dp,
                        color = if (isActive) CinemaAmber else CardStroke,
                        shape = RoundedCornerShape(14.dp),
                    )
                    .clickable {
                        viewModel.connectProfile(profile)
                        onConnectedToMonitor()
                    }
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isActive) CinemaAmberDim else SignalCyanDim),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isUsb) Icons.Outlined.Usb else Icons.Outlined.Wifi,
                                contentDescription = null,
                                tint = if (isActive) CinemaAmber else SignalCyan,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = profile.name,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (isUsb) {
                                    "Kết nối trực tiếp qua cáp USB OTG"
                                } else {
                                    "${proto.shortLabel} • ${profile.host}:${profile.port}${profile.streamPath}"
                                },
                                style = TelemetryTextStyle.copy(fontSize = 10.sp),
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row {
                        IconButton(
                            onClick = {
                                editingProfile = profile
                                showAddSheet = true
                            },
                            modifier = Modifier.testTag("edit_profile_${profile.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "Chỉnh sửa cấu hình máy ảnh",
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        IconButton(
                            onClick = { viewModel.deleteProfile(profile.id) },
                            modifier = Modifier.testTag("delete_profile_${profile.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Xóa cấu hình máy ảnh",
                                tint = TallyRed.copy(alpha = 0.85f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (isActive) LinkEmerald else TextSecondary.copy(alpha = 0.5f)),
                        )
                        Text(
                            text = if (isActive) "Đang chọn" else "Chạm để kết nối",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isActive) LinkEmerald else TextSecondary,
                        )
                    }
                    Text(
                        text = proto.shortLabel,
                        style = TelemetryTextStyle.copy(fontSize = 10.sp),
                        color = CinemaAmber,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(CinemaAmberDim)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }

    if (showAddSheet) {
        AddProfileSheet(
            editingProfile = editingProfile,
            onDismiss = { showAddSheet = false },
            onSave = { profile ->
                viewModel.saveProfile(profile)
                showAddSheet = false
            },
        )
    }
}

@Composable
private fun UsbDeviceCard(
    device: UsbDeviceSummary,
    onRequestPermission: () -> Unit,
    onConnect: () -> Unit,
) {
    val isReady = (device.isSony && device.isPtpCamera) || device.isPtpCamera || (device.isUvcVideo && device.hasBulkVideoEndpoint)
    val borderColor = when {
        isReady -> LinkEmerald
        device.isSony && device.isMassStorage -> TallyRed
        device.isSony || device.isUvcVideo -> CinemaAmber
        else -> CardStroke
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(GraphiteSurface)
            .border(1.5.dp, borderColor, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(device.productName, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                Text(
                    "${device.manufacturerName} • VID:0x${device.vendorId.toString(16).uppercase()} PID:0x${device.productId.toString(16).uppercase()}",
                    style = TelemetryTextStyle.copy(fontSize = 10.sp),
                    color = TextSecondary,
                )
            }
            Text(
                text = device.usbModeLabel,
                style = TelemetryTextStyle.copy(fontSize = 9.sp),
                color = borderColor,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(borderColor.copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }

        if (device.hintMessage.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(ElevatedSurface)
                    .padding(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = borderColor,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = device.hintMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary,
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!device.hasPermission) {
                OutlinedButton(
                    onClick = onRequestPermission,
                    modifier = Modifier.height(48.dp).testTag("grant_usb_perm_btn"),
                ) {
                    Text("Cấp quyền USB")
                }
            }
            Button(
                onClick = onConnect,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isReady) LinkEmerald else CinemaAmber,
                    contentColor = ObsidianBlack,
                ),
                modifier = Modifier.height(48.dp).testTag("connect_usb_device_btn"),
            ) {
                Text(
                    when {
                        device.isSony && device.isPtpCamera -> "Bắt Live View Sony USB"
                        device.isUvcVideo && device.hasBulkVideoEndpoint -> "Mở UVC Bulk"
                        else -> "Thử kết nối USB"
                    }
                )
            }
        }
    }
}
