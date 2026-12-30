package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FilterCenterFocus
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Rotate90DegreesCw
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.AspectGuide
import com.example.core.model.CameraRemoteSettings
import com.example.core.model.DesqueezeMode
import com.example.core.model.GridOverlayMode
import com.example.core.model.MonitorToolSettings
import com.example.core.model.ScopeMode
import com.example.core.model.SonyFocusArea
import com.example.core.model.SonyFocusMode
import com.example.core.model.SonySaveDestination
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
import com.example.ui.theme.TelemetryValueStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun MonitorQuickToolsStrip(
    tools: MonitorToolSettings,
    onUpdateTools: ((MonitorToolSettings) -> MonitorToolSettings) -> Unit,
    onPickGhostImage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonitorToolChip(
            icon = Icons.Outlined.FilterCenterFocus,
            label = "Peak",
            active = tools.peakingEnabled,
            accent = CinemaAmber,
            accentBg = CinemaAmberDim,
            testTag = "tool_peaking_btn",
            onClick = { onUpdateTools { it.copy(peakingEnabled = !it.peakingEnabled) } },
        )
        MonitorToolChip(
            icon = Icons.Outlined.Contrast,
            label = "False",
            active = tools.falseColorEnabled,
            accent = SignalCyan,
            accentBg = SignalCyanDim,
            testTag = "tool_false_color_btn",
            onClick = { onUpdateTools { it.copy(falseColorEnabled = !it.falseColorEnabled) } },
        )
        MonitorToolChip(
            icon = Icons.Outlined.WbSunny,
            label = "Zebra ${tools.zebraThresholdIre}%",
            active = tools.zebraEnabled,
            accent = CinemaAmber,
            accentBg = CinemaAmberDim,
            testTag = "tool_zebra_btn",
            onClick = { onUpdateTools { it.copy(zebraEnabled = !it.zebraEnabled) } },
        )
        MonitorToolChip(
            icon = Icons.Outlined.ColorLens,
            label = "LUT",
            active = tools.lutEnabled,
            accent = CinemaAmber,
            accentBg = CinemaAmberDim,
            testTag = "tool_lut_btn",
            onClick = { onUpdateTools { it.copy(lutEnabled = !it.lutEnabled) } },
        )
        MonitorToolChip(
            icon = Icons.Outlined.ShowChart,
            label = if (tools.scopeMode == ScopeMode.OFF) "Scope" else tools.scopeMode.label,
            active = tools.scopeMode != ScopeMode.OFF,
            accent = SignalCyan,
            accentBg = SignalCyanDim,
            testTag = "tool_scope_btn",
            onClick = {
                val modes = ScopeMode.entries
                val next = modes[(modes.indexOf(tools.scopeMode) + 1) % modes.size]
                onUpdateTools { it.copy(scopeMode = next) }
            },
        )
        MonitorToolChip(
            icon = Icons.Outlined.GridOn,
            label = if (tools.gridMode == GridOverlayMode.OFF) "Lưới" else tools.gridMode.label,
            active = tools.gridMode != GridOverlayMode.OFF,
            accent = CinemaAmber,
            accentBg = CinemaAmberDim,
            testTag = "tool_grid_btn",
            onClick = {
                val modes = GridOverlayMode.entries
                val next = modes[(modes.indexOf(tools.gridMode) + 1) % modes.size]
                onUpdateTools { it.copy(gridMode = next) }
            },
        )
        MonitorToolChip(
            icon = Icons.Outlined.Straighten,
            label = if (tools.aspectGuide == AspectGuide.NONE) "Khung" else tools.aspectGuide.label,
            active = tools.aspectGuide != AspectGuide.NONE,
            accent = CinemaAmber,
            accentBg = CinemaAmberDim,
            testTag = "tool_aspect_btn",
            onClick = {
                val modes = AspectGuide.entries
                val next = modes[(modes.indexOf(tools.aspectGuide) + 1) % modes.size]
                onUpdateTools { it.copy(aspectGuide = next) }
            },
        )
        MonitorToolChip(
            icon = Icons.Outlined.Straighten,
            label = "Anam ${tools.desqueezeMode.label}",
            active = tools.desqueezeMode != DesqueezeMode.X1_0,
            accent = SignalCyan,
            accentBg = SignalCyanDim,
            testTag = "tool_desqueeze_btn",
            onClick = {
                val modes = DesqueezeMode.entries
                val next = modes[(modes.indexOf(tools.desqueezeMode) + 1) % modes.size]
                onUpdateTools { it.copy(desqueezeMode = next) }
            },
        )
        MonitorToolChip(
            icon = Icons.Outlined.Flip,
            label = "Lật",
            active = tools.flipHorizontal,
            accent = CinemaAmber,
            accentBg = CinemaAmberDim,
            testTag = "tool_flip_btn",
            onClick = { onUpdateTools { it.copy(flipHorizontal = !it.flipHorizontal) } },
        )
        MonitorToolChip(
            icon = Icons.Outlined.Rotate90DegreesCw,
            label = "${tools.rotationDegrees}°",
            active = tools.rotationDegrees != 0,
            accent = CinemaAmber,
            accentBg = CinemaAmberDim,
            testTag = "tool_rotate_btn",
            onClick = { onUpdateTools { it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360) } },
        )
        MonitorToolChip(
            icon = Icons.Outlined.Layers,
            label = "Ghost",
            active = tools.ghostEnabled,
            accent = SignalCyan,
            accentBg = SignalCyanDim,
            testTag = "tool_ghost_btn",
            onClick = {
                if (tools.ghostImageUri == null) onPickGhostImage()
                else onUpdateTools { it.copy(ghostEnabled = !it.ghostEnabled) }
            },
        )
    }
}

@Composable
private fun MonitorToolChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    accent: Color,
    accentBg: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) accentBg else ElevatedSurface)
            .border(1.dp, if (active) accent else CardStroke, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) accent else TextSecondary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (active) accent else TextPrimary,
        )
    }
}

@Composable
fun CameraRemoteDeck(
    remote: CameraRemoteSettings,
    onCycleIso: () -> Unit,
    onCycleShutter: () -> Unit,
    onCycleAperture: () -> Unit,
    onCycleWb: () -> Unit,
    onTriggerShutter: () -> Unit,
    onToggleRecord: () -> Unit,
    onCaptureSnapshot: () -> Unit,
    onSelectFocusMode: (SonyFocusMode) -> Unit = {},
    onSelectFocusArea: (SonyFocusArea) -> Unit = {},
    onToggleTouchAf: () -> Unit = {},
    onAfOn: () -> Unit = {},
    onResetFocus: () -> Unit = {},
    onRefreshProps: () -> Unit = {},
    onSelectSaveDestination: (SonySaveDestination) -> Unit = {},
    onToggleTether: (Boolean) -> Unit = {},
    onToggleSaveToGallery: () -> Unit = {},
    onPullPendingTether: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var showFocusPanel by remember { mutableStateOf(false) }
    var showTetherPanel by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(GraphiteSurface)
            .border(1.dp, CardStroke, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Exposure Parameter Telemetry Row (clickable steppers, >=48dp height)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            RemoteParamButton(
                label = "ISO",
                value = remote.iso,
                active = false,
                modifier = Modifier.weight(1f).testTag("remote_iso_btn"),
                onClick = onCycleIso,
            )
            RemoteParamButton(
                label = "SS",
                value = remote.shutterSpeed,
                active = false,
                modifier = Modifier.weight(1f).testTag("remote_shutter_btn"),
                onClick = onCycleShutter,
            )
            RemoteParamButton(
                label = "IRIS",
                value = remote.aperture,
                active = false,
                modifier = Modifier.weight(1f).testTag("remote_aperture_btn"),
                onClick = onCycleAperture,
            )
            RemoteParamButton(
                label = "WB",
                value = "${remote.whiteBalanceKelvin}K",
                active = false,
                modifier = Modifier.weight(1f).testTag("remote_wb_btn"),
                onClick = onCycleWb,
            )
            RemoteParamButton(
                label = remote.focusMode.label,
                value = remote.focusArea.shortLabel,
                active = showFocusPanel,
                modifier = Modifier.weight(1.05f).testTag("remote_af_panel_btn"),
                onClick = { showFocusPanel = !showFocusPanel },
            )
        }

        // Collapsible Sony-style Focus Mode & Focus Area Control Panel
        AnimatedVisibility(visible = showFocusPanel) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianBlack.copy(alpha = 0.72f))
                    .border(1.dp, CardStroke, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "CHẾ ĐỘ LẤY NÉT (FOCUS MODE)",
                    style = TelemetryTextStyle.copy(fontSize = 9.sp),
                    color = CinemaAmber,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SonyFocusMode.entries.forEach { mode ->
                        val selected = remote.focusMode == mode
                        SmallAfChip(
                            label = mode.label,
                            selected = selected,
                            accent = CinemaAmber,
                            accentBg = CinemaAmberDim,
                            testTag = "af_mode_${mode.name.lowercase()}",
                            onClick = { onSelectFocusMode(mode) },
                        )
                    }
                }

                Text(
                    text = "VÙNG LẤY NÉT (FOCUS AREA)",
                    style = TelemetryTextStyle.copy(fontSize = 9.sp),
                    color = SignalCyan,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SonyFocusArea.entries.forEach { area ->
                        val selected = remote.focusArea == area
                        SmallAfChip(
                            label = area.shortLabel,
                            selected = selected,
                            accent = SignalCyan,
                            accentBg = SignalCyanDim,
                            testTag = "af_area_${area.name.lowercase()}",
                            onClick = { onSelectFocusArea(area) },
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AfActionChip(
                        icon = Icons.Outlined.TouchApp,
                        label = if (remote.touchAfEnabled) "Touch AF: BẬT" else "Touch AF: TẮT",
                        active = remote.touchAfEnabled,
                        accent = LinkEmerald,
                        accentBg = LinkEmeraldDim,
                        testTag = "af_touch_toggle_btn",
                        onClick = onToggleTouchAf,
                    )
                    AfActionChip(
                        icon = Icons.Outlined.CenterFocusStrong,
                        label = "AF-ON",
                        active = false,
                        accent = CinemaAmber,
                        accentBg = CinemaAmberDim,
                        testTag = "af_on_btn",
                        onClick = onAfOn,
                    )
                    AfActionChip(
                        icon = Icons.Outlined.MyLocation,
                        label = "Về giữa",
                        active = false,
                        accent = TextPrimary,
                        accentBg = ElevatedSurface,
                        testTag = "af_reset_center_btn",
                        onClick = onResetFocus,
                    )
                    AfActionChip(
                        icon = Icons.Outlined.Refresh,
                        label = "Đồng bộ",
                        active = false,
                        accent = SignalCyan,
                        accentBg = SignalCyanDim,
                        testTag = "remote_sync_props_btn",
                        onClick = onRefreshProps,
                    )
                }
            }
        }

        // Slim Tether Toggle Strip (always visible so users know photos from Sony can save straight to phone)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (showTetherPanel || remote.isReceivingTether) SignalCyanDim else ElevatedSurface)
                .border(
                    1.dp,
                    if (showTetherPanel || remote.isReceivingTether) SignalCyan else CardStroke,
                    RoundedCornerShape(10.dp),
                )
                .clickable { showTetherPanel = !showTetherPanel }
                .padding(horizontal = 12.dp)
                .testTag("tether_panel_toggle_btn"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Download,
                    contentDescription = "USB Tethering",
                    tint = if (remote.tetherEnabled) LinkEmerald else TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = if (remote.isReceivingTether) {
                        "Đang nhận ảnh... ${remote.tetherProgressPercent}%"
                    } else if (remote.tetherEnabled) {
                        "Tether: ${remote.saveDestination.label}"
                    } else {
                        "Tether: Đã tắt (Chỉ thẻ)"
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                    color = if (remote.tetherEnabled) TextPrimary else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = if (remote.tetherCount > 0) "${remote.tetherCount} ảnh" else if (showTetherPanel) "Thu gọn" else "Cài đặt",
                style = TelemetryValueStyle.copy(fontSize = 10.sp),
                color = SignalCyan,
            )
        }

        AnimatedVisibility(visible = showTetherPanel) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianBlack.copy(alpha = 0.72f))
                    .border(1.dp, CardStroke, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "NƠI LƯU ẢNH KHI CHỤP (SONY PC REMOTE)",
                    style = TelemetryTextStyle.copy(fontSize = 9.sp),
                    color = SignalCyan,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SonySaveDestination.entries.forEach { dest ->
                        val selected = remote.saveDestination == dest
                        SmallAfChip(
                            label = dest.label,
                            selected = selected,
                            accent = CinemaAmber,
                            accentBg = CinemaAmberDim,
                            testTag = "tether_dest_${dest.name.lowercase()}",
                            onClick = { onSelectSaveDestination(dest) },
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AfActionChip(
                        icon = Icons.Outlined.Download,
                        label = if (remote.tetherEnabled) "Tự nhận: BẬT" else "Tự nhận: TẮT",
                        active = remote.tetherEnabled,
                        accent = LinkEmerald,
                        accentBg = LinkEmeraldDim,
                        testTag = "tether_auto_toggle_btn",
                        onClick = { onToggleTether(!remote.tetherEnabled) },
                    )
                    AfActionChip(
                        icon = Icons.Outlined.PhotoLibrary,
                        label = if (remote.saveToGallery) "Lưu Thư viện: BẬT" else "Lưu Thư viện: TẮT",
                        active = remote.saveToGallery,
                        accent = SignalCyan,
                        accentBg = SignalCyanDim,
                        testTag = "tether_gallery_toggle_btn",
                        onClick = onToggleSaveToGallery,
                    )
                    AfActionChip(
                        icon = Icons.Outlined.Refresh,
                        label = "Kéo ảnh chờ",
                        active = false,
                        accent = CinemaAmber,
                        accentBg = CinemaAmberDim,
                        testTag = "tether_pull_now_btn",
                        onClick = onPullPendingTether,
                    )
                }
            }
        }

        // Primary Shutter / REC / Snapshot Action Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Snapshot Save
            Row(
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(ElevatedSurface)
                    .border(1.dp, CardStroke, RoundedCornerShape(24.dp))
                    .clickable(onClick = onCaptureSnapshot)
                    .padding(horizontal = 16.dp)
                    .testTag("capture_snapshot_btn"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.PhotoCamera,
                    contentDescription = "Chụp lưu ảnh giám sát",
                    tint = TextPrimary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Lưu khung",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                )
            }

            // Record Toggle (Cinema Tally Red)
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(ObsidianBlack)
                    .border(2.5.dp, if (remote.isRecording) TallyRed else Color.White.copy(alpha = 0.7f), CircleShape)
                    .clickable(onClick = onToggleRecord)
                    .testTag("record_toggle_btn"),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(if (remote.isRecording) 22.dp else 38.dp)
                        .clip(if (remote.isRecording) RoundedCornerShape(5.dp) else CircleShape)
                        .background(TallyRed),
                )
            }

            // Remote Shutter Trigger
            Row(
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(CinemaAmberDim)
                    .border(1.dp, CinemaAmber, RoundedCornerShape(24.dp))
                    .clickable(onClick = onTriggerShutter)
                    .padding(horizontal = 16.dp)
                    .testTag("remote_trigger_btn"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.CameraAlt,
                    contentDescription = "Kích chụp máy ảnh",
                    tint = CinemaAmber,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Chụp",
                    style = MaterialTheme.typography.labelLarge,
                    color = CinemaAmber,
                )
            }
        }

        remote.lastCommandStatus?.let { status ->
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenDiagnostics)
                    .padding(horizontal = 10.dp)
                    .testTag("remote_status_diag_btn"),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (remote.lastCommandOk) LinkEmerald else TallyRed),
                    )
                    Text(
                        text = "$status  •  Chi tiết",
                        style = TelemetryTextStyle.copy(fontSize = 10.sp),
                        color = if (remote.lastCommandOk) LinkEmerald else TallyRed,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SmallAfChip(
    label: String,
    selected: Boolean,
    accent: Color,
    accentBg: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) accentBg else ElevatedSurface)
            .border(1.dp, if (selected) accent else CardStroke, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = TelemetryValueStyle.copy(fontSize = 11.sp),
            color = if (selected) accent else TextPrimary,
        )
    }
}

@Composable
private fun AfActionChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    accent: Color,
    accentBg: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) accentBg else ElevatedSurface)
            .border(1.dp, if (active) accent else CardStroke, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, contentDescription = label, tint = if (active) accent else TextSecondary, modifier = Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (active) accent else TextPrimary)
    }
}

@Composable
private fun RemoteParamButton(
    label: String,
    value: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) CinemaAmberDim else ElevatedSurface)
            .border(1.dp, if (active) CinemaAmber else CardStroke, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = label,
            style = TelemetryTextStyle.copy(fontSize = 9.sp),
            color = if (active) CinemaAmber else TextSecondary,
            maxLines = 1,
        )
        Text(
            text = value,
            style = TelemetryValueStyle.copy(fontSize = 11.sp),
            color = if (active) CinemaAmber else TextPrimary,
            maxLines = 1,
        )
    }
}
