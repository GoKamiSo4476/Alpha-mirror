package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FilterCenterFocus
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import com.example.core.model.ConnectionStatus
import com.example.core.model.GridOverlayMode
import com.example.core.model.ScopeMode
import com.example.core.model.SonyFocusArea
import com.example.core.model.SonyFocusMode
import com.example.core.model.SonySaveDestination
import com.example.core.model.SourceProtocol
import com.example.ui.theme.CardStroke
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CinemaAmberDim
import com.example.ui.theme.ElevatedSurface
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
import com.example.viewmodel.MonitorUiState
import com.example.viewmodel.MonitorViewModel
import java.util.Locale

private enum class FullscreenParamPanel {
    ISO, SHUTTER, IRIS, WB, EV, AF, TETHER, TOOLS
}

private val isoChoices = listOf("AUTO", "100", "200", "400", "800", "1600", "3200", "6400", "12800")
private val shutterChoices = listOf("1/24", "1/25", "1/48", "1/50", "1/60", "1/100", "1/125", "1/250", "1/500", "1/1000")
private val irisChoices = listOf("f/1.4", "f/1.8", "f/2.0", "f/2.8", "f/4.0", "f/5.6", "f/8.0", "f/11", "f/16")
private val wbChoices = listOf(2800, 3200, 4000, 4500, 5000, 5600, 6500, 7500, 8500)
private val evChoices = listOf(-3.0f, -2.0f, -1.3f, -1.0f, -0.7f, -0.3f, 0.0f, 0.3f, 0.7f, 1.0f, 1.3f, 2.0f, 3.0f)

/**
 * Immersive edge-to-edge Fullscreen Cinema Monitor HUD.
 * Provides live adjustment of ISO, Shutter, Iris, White Balance, EV, Focus Peaking,
 * False Color, Zebra, LUT, Scope, Grid, Aspect Matte, REC & Snapshot without leaving fullscreen.
 */
@Composable
fun FullscreenMonitorHud(
    state: MonitorUiState,
    hudVisible: Boolean,
    zoomScale: Float,
    viewModel: MonitorViewModel,
    onResetZoom: () -> Unit,
    onShowHud: () -> Unit,
    onPreviewTether: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    onExitFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var activePanel by remember { mutableStateOf<FullscreenParamPanel?>(null) }

    BackHandler(enabled = true) {
        if (activePanel != null) activePanel = null
        else onExitFullscreen()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        // Top Floating Telemetry & Quick Action Strip
        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianBlack.copy(alpha = 0.76f))
                    .border(1.dp, CardStroke.copy(alpha = 0.9f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Left: Status Dot + Live FPS / Latency / Battery
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    val badgeColor = when {
                        state.activeProtocol == SourceProtocol.CALIBRATION -> CinemaAmber
                        state.connectionStatus == ConnectionStatus.CONNECTED -> LinkEmerald
                        state.connectionStatus == ConnectionStatus.RECONNECTING -> CinemaAmber
                        else -> TallyRed
                    }
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(badgeColor),
                    )
                    Text(
                        text = String.format(Locale.US, "%.0f FPS", state.telemetry.fps),
                        style = TelemetryValueStyle.copy(fontSize = 12.sp),
                        color = if (state.telemetry.fps >= 28f) LinkEmerald else CinemaAmber,
                    )
                    Text(
                        text = if (state.telemetry.latencyMs > 0) "${state.telemetry.latencyMs}ms" else "--ms",
                        style = TelemetryTextStyle.copy(fontSize = 11.sp),
                        color = TextPrimary,
                    )
                    if (state.remote.isRecording) {
                        val secs = state.remote.recordSeconds
                        Text(
                            text = String.format(Locale.US, "REC %02d:%02d", secs / 60, secs % 60),
                            style = TelemetryTextStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            color = Color.White,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(TallyRed)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    } else if (zoomScale > 1.05f) {
                        Text(
                            text = String.format(Locale.US, "%.1f×", zoomScale),
                            style = TelemetryTextStyle.copy(fontSize = 10.sp),
                            color = CinemaAmber,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(CinemaAmberDim)
                                .clickable { onResetZoom() }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Text(
                        text = "${state.telemetry.batteryPercent}%",
                        style = TelemetryTextStyle.copy(fontSize = 10.sp),
                        color = SignalCyan,
                    )
                }

                // Right: Lock + Tools Toggle + Exit Fullscreen
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            activePanel = if (activePanel == FullscreenParamPanel.TOOLS) null else FullscreenParamPanel.TOOLS
                        },
                        modifier = Modifier.testTag("fs_tools_toggle_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = "Mở công cụ màn hình",
                            tint = if (activePanel == FullscreenParamPanel.TOOLS) CinemaAmber else TextPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = { viewModel.toggleTouchLock() },
                        modifier = Modifier.testTag("fs_lock_btn"),
                    ) {
                        Icon(
                            imageVector = if (state.isTouchLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                            contentDescription = "Khóa cảm ứng",
                            tint = if (state.isTouchLocked) CinemaAmber else TextPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = onExitFullscreen,
                        modifier = Modifier.testTag("fs_exit_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FullscreenExit,
                            contentDescription = "Thoát toàn màn hình",
                            tint = TextPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }

        // Minimal floating restore pill when HUD is hidden (always 1 tap back to controls)
        if (!hudVisible) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(ObsidianBlack.copy(alpha = 0.58f))
                    .border(1.dp, CardStroke.copy(alpha = 0.75f), RoundedCornerShape(24.dp))
                    .clickable { onShowHud() }
                    .padding(horizontal = 12.dp)
                    .testTag("fs_restore_hud_btn"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Tune,
                    contentDescription = "Hiện thanh điều khiển",
                    tint = TextPrimary,
                    modifier = Modifier.size(18.dp),
                )
                Text("HUD", style = TelemetryValueStyle.copy(fontSize = 11.sp), color = TextPrimary)
            }
        }

        // Bottom Floating Live Scopes (Above Control Bar when enabled)
        if (state.tools.scopeMode != ScopeMode.OFF && !state.tools.falseColorEnabled && hudVisible && activePanel == null) {
            ScopesPanel(
                scopeMode = state.tools.scopeMode,
                scopeData = state.scopeData,
                onCycleMode = {
                    val modes = ScopeMode.entries
                    val next = modes[(modes.indexOf(state.tools.scopeMode) + 1) % modes.size]
                    viewModel.updateTools { it.copy(scopeMode = next) }
                },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 10.dp, bottom = 78.dp)
                    .width(176.dp),
            )
        }

        if (state.tools.falseColorEnabled) {
            FalseColorLegendStrip(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (hudVisible) 80.dp else 10.dp),
            )
        }

        TetherStatusPill(
            remote = state.remote,
            onPreviewClick = onPreviewTether,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 10.dp, bottom = if (hudVisible) 82.dp else 14.dp),
        )

        // Bottom Floating Control Dock + Expandable Live Parameter Picker
        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                // Compact real-time command response pill (green OK / red PTP error) — tap for Sony PTP diagnostics
                state.remote.lastCommandStatus?.let { msg ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .height(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .clickable(onClick = onOpenDiagnostics)
                            .testTag("fs_status_diag_btn"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(ObsidianBlack.copy(alpha = 0.84f))
                                .border(
                                    1.dp,
                                    if (state.remote.lastCommandOk) LinkEmerald.copy(alpha = 0.8f) else TallyRed,
                                    RoundedCornerShape(20.dp),
                                )
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (state.remote.lastCommandOk) LinkEmerald else TallyRed),
                            )
                            Text(
                                text = "$msg • Chi tiết",
                                style = TelemetryTextStyle.copy(fontSize = 10.sp),
                                color = if (state.remote.lastCommandOk) LinkEmerald else TallyRed,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Expandable Picker Strip right inside Fullscreen
                AnimatedVisibility(visible = activePanel != null) {
                    FullscreenExpandedPanel(
                        panel = activePanel,
                        state = state,
                        viewModel = viewModel,
                    )
                }

                // Slim Camera Parameter Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(ObsidianBlack.copy(alpha = 0.80f))
                        .border(1.dp, CardStroke.copy(alpha = 0.9f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FsParamChip(
                            label = "ISO",
                            value = state.remote.iso,
                            selected = activePanel == FullscreenParamPanel.ISO,
                            testTag = "fs_param_iso",
                            onClick = {
                                activePanel = if (activePanel == FullscreenParamPanel.ISO) null else FullscreenParamPanel.ISO
                            },
                        )
                        FsParamChip(
                            label = "SS",
                            value = state.remote.shutterSpeed,
                            selected = activePanel == FullscreenParamPanel.SHUTTER,
                            testTag = "fs_param_shutter",
                            onClick = {
                                activePanel = if (activePanel == FullscreenParamPanel.SHUTTER) null else FullscreenParamPanel.SHUTTER
                            },
                        )
                        FsParamChip(
                            label = "IRIS",
                            value = state.remote.aperture,
                            selected = activePanel == FullscreenParamPanel.IRIS,
                            testTag = "fs_param_iris",
                            onClick = {
                                activePanel = if (activePanel == FullscreenParamPanel.IRIS) null else FullscreenParamPanel.IRIS
                            },
                        )
                        FsParamChip(
                            label = "WB",
                            value = "${state.remote.whiteBalanceKelvin}K",
                            selected = activePanel == FullscreenParamPanel.WB,
                            testTag = "fs_param_wb",
                            onClick = {
                                activePanel = if (activePanel == FullscreenParamPanel.WB) null else FullscreenParamPanel.WB
                            },
                        )
                        FsParamChip(
                            label = "EV",
                            value = String.format(Locale.US, "%+.1f", state.remote.exposureComp),
                            selected = activePanel == FullscreenParamPanel.EV,
                            testTag = "fs_param_ev",
                            onClick = {
                                activePanel = if (activePanel == FullscreenParamPanel.EV) null else FullscreenParamPanel.EV
                            },
                        )
                        FsParamChip(
                            label = state.remote.focusMode.label,
                            value = state.remote.focusArea.shortLabel,
                            selected = activePanel == FullscreenParamPanel.AF,
                            testTag = "fs_param_af",
                            onClick = {
                                activePanel = if (activePanel == FullscreenParamPanel.AF) null else FullscreenParamPanel.AF
                            },
                        )
                        FsParamChip(
                            label = if (state.remote.isReceivingTether) "${state.remote.tetherProgressPercent}%" else "TETHER",
                            value = if (state.remote.tetherEnabled) state.remote.saveDestination.shortLabel else "TẮT",
                            selected = activePanel == FullscreenParamPanel.TETHER,
                            testTag = "fs_param_tether",
                            onClick = {
                                activePanel = if (activePanel == FullscreenParamPanel.TETHER) null else FullscreenParamPanel.TETHER
                            },
                        )
                    }

                    // Snapshot Button
                    IconButton(
                        onClick = { viewModel.captureSnapshot() },
                        modifier = Modifier.testTag("fs_snapshot_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PhotoCamera,
                            contentDescription = "Chụp lưu ảnh",
                            tint = TextPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    // Record Button
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.Transparent)
                            .clickable { viewModel.toggleRecording() }
                            .testTag("fs_record_btn"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .border(2.dp, if (state.remote.isRecording) TallyRed else Color.White.copy(alpha = 0.8f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(if (state.remote.isRecording) 16.dp else 26.dp)
                                    .clip(if (state.remote.isRecording) RoundedCornerShape(4.dp) else CircleShape)
                                    .background(TallyRed),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FullscreenExpandedPanel(
    panel: FullscreenParamPanel?,
    state: MonitorUiState,
    viewModel: MonitorViewModel,
) {
    if (panel == null) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ObsidianBlack.copy(alpha = 0.88f))
            .border(1.dp, CardStroke, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        when (panel) {
            FullscreenParamPanel.ISO -> {
                val items = state.remote.supportedIsos.ifEmpty { isoChoices }
                Text("ISO", style = TelemetryTextStyle.copy(fontSize = 10.sp), color = CinemaAmber)
                ValueChoiceRow(
                    items = items,
                    selected = state.remote.iso,
                    onSelect = { viewModel.setIso(it) },
                )
            }
            FullscreenParamPanel.SHUTTER -> {
                val items = state.remote.supportedShutters.ifEmpty { shutterChoices }
                Text("SHUTTER SPEED", style = TelemetryTextStyle.copy(fontSize = 10.sp), color = CinemaAmber)
                ValueChoiceRow(
                    items = items,
                    selected = state.remote.shutterSpeed,
                    onSelect = { viewModel.setShutterSpeed(it) },
                )
            }
            FullscreenParamPanel.IRIS -> {
                val items = state.remote.supportedApertures.ifEmpty { irisChoices }
                Text("APERTURE (IRIS)", style = TelemetryTextStyle.copy(fontSize = 10.sp), color = CinemaAmber)
                ValueChoiceRow(
                    items = items,
                    selected = state.remote.aperture,
                    onSelect = { viewModel.setAperture(it) },
                )
            }
            FullscreenParamPanel.WB -> {
                Text("WHITE BALANCE (KELVIN)", style = TelemetryTextStyle.copy(fontSize = 10.sp), color = SignalCyan)
                ValueChoiceRow(
                    items = wbChoices.map { "${it}K" },
                    selected = "${state.remote.whiteBalanceKelvin}K",
                    onSelect = { lbl ->
                        lbl.removeSuffix("K").toIntOrNull()?.let { viewModel.setWhiteBalance(it) }
                    },
                )
            }
            FullscreenParamPanel.EV -> {
                val items = state.remote.supportedEvs.ifEmpty { evChoices }
                Text("EXPOSURE COMPENSATION (EV)", style = TelemetryTextStyle.copy(fontSize = 10.sp), color = CinemaAmber)
                ValueChoiceRow(
                    items = items.map { String.format(Locale.US, "%+.1f", it) },
                    selected = String.format(Locale.US, "%+.1f", state.remote.exposureComp),
                    onSelect = { lbl ->
                        lbl.toFloatOrNull()?.let { viewModel.setExposureComp(it) }
                    },
                )
            }
            FullscreenParamPanel.AF -> {
                Text("CHẾ ĐỘ LẤY NÉT & VÙNG NÉT (SONY AF)", style = TelemetryTextStyle.copy(fontSize = 10.sp), color = CinemaAmber)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SonyFocusMode.entries.forEach { mode ->
                        val isSel = state.remote.focusMode == mode
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSel) CinemaAmber else ElevatedSurface)
                                .border(1.dp, if (isSel) CinemaAmber else CardStroke, RoundedCornerShape(10.dp))
                                .clickable { viewModel.setFocusMode(mode) }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = mode.label,
                                style = TelemetryValueStyle.copy(fontSize = 12.sp),
                                color = if (isSel) ObsidianBlack else TextPrimary,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SonyFocusArea.entries.forEach { area ->
                        val isSel = state.remote.focusArea == area
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSel) SignalCyanDim else ElevatedSurface)
                                .border(1.dp, if (isSel) SignalCyan else CardStroke, RoundedCornerShape(10.dp))
                                .clickable { viewModel.setFocusArea(area) }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = area.shortLabel,
                                style = TelemetryValueStyle.copy(fontSize = 11.sp),
                                color = if (isSel) SignalCyan else TextPrimary,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FsMiniToolButton(
                        Icons.Outlined.TouchApp,
                        if (state.remote.touchAfEnabled) "Chạm nét: BẬT" else "Chạm nét: TẮT",
                        state.remote.touchAfEnabled,
                    ) { viewModel.toggleTouchAf() }
                    FsMiniToolButton(Icons.Outlined.CenterFocusStrong, "AF-ON", false) {
                        viewModel.triggerAfOn()
                    }
                    FsMiniToolButton(Icons.Outlined.MyLocation, "Reset giữa", false) {
                        viewModel.resetFocusToCenter()
                    }
                    FsMiniToolButton(Icons.Outlined.Refresh, "Đồng bộ", false) {
                        viewModel.refreshCameraProperties()
                    }
                }
            }
            FullscreenParamPanel.TETHER -> {
                Text("USB TETHERING & NƠI LƯU ẢNH", style = TelemetryTextStyle.copy(fontSize = 10.sp), color = SignalCyan)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SonySaveDestination.entries.forEach { dest ->
                        val isSel = state.remote.saveDestination == dest
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSel) CinemaAmber else ElevatedSurface)
                                .border(1.dp, if (isSel) CinemaAmber else CardStroke, RoundedCornerShape(10.dp))
                                .clickable { viewModel.setSaveDestination(dest) }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = dest.label,
                                style = TelemetryValueStyle.copy(fontSize = 11.sp),
                                color = if (isSel) ObsidianBlack else TextPrimary,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FsMiniToolButton(
                        Icons.Outlined.Download,
                        if (state.remote.tetherEnabled) "Tự nhận: BẬT" else "Tự nhận: TẮT",
                        state.remote.tetherEnabled,
                    ) { viewModel.setTetherEnabled(!state.remote.tetherEnabled) }
                    FsMiniToolButton(
                        Icons.Outlined.PhotoLibrary,
                        if (state.remote.saveToGallery) "Thư viện: BẬT" else "Thư viện: TẮT",
                        state.remote.saveToGallery,
                    ) { viewModel.toggleSaveToGallery() }
                    FsMiniToolButton(Icons.Outlined.Refresh, "Kéo ảnh chờ", false) {
                        viewModel.pullPendingTetherPhoto()
                    }
                }
            }
            FullscreenParamPanel.TOOLS -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FsMiniToolButton(Icons.Outlined.FilterCenterFocus, "Peak", state.tools.peakingEnabled) {
                        viewModel.updateTools { it.copy(peakingEnabled = !it.peakingEnabled) }
                    }
                    FsMiniToolButton(Icons.Outlined.Contrast, "False", state.tools.falseColorEnabled) {
                        viewModel.updateTools { it.copy(falseColorEnabled = !it.falseColorEnabled) }
                    }
                    FsMiniToolButton(Icons.Outlined.WbSunny, "Zebra", state.tools.zebraEnabled) {
                        viewModel.updateTools { it.copy(zebraEnabled = !it.zebraEnabled) }
                    }
                    FsMiniToolButton(Icons.Outlined.ColorLens, "LUT", state.tools.lutEnabled) {
                        viewModel.updateTools { it.copy(lutEnabled = !it.lutEnabled) }
                    }
                    FsMiniToolButton(Icons.Outlined.ShowChart, state.tools.scopeMode.label, state.tools.scopeMode != ScopeMode.OFF) {
                        val modes = ScopeMode.entries
                        val next = modes[(modes.indexOf(state.tools.scopeMode) + 1) % modes.size]
                        viewModel.updateTools { it.copy(scopeMode = next) }
                    }
                    FsMiniToolButton(Icons.Outlined.GridOn, state.tools.gridMode.label, state.tools.gridMode != GridOverlayMode.OFF) {
                        val modes = GridOverlayMode.entries
                        val next = modes[(modes.indexOf(state.tools.gridMode) + 1) % modes.size]
                        viewModel.updateTools { it.copy(gridMode = next) }
                    }
                    FsMiniToolButton(Icons.Outlined.Tune, if (state.tools.aspectGuide == AspectGuide.NONE) "Khung" else state.tools.aspectGuide.label, state.tools.aspectGuide != AspectGuide.NONE) {
                        val modes = AspectGuide.entries
                        val next = modes[(modes.indexOf(state.tools.aspectGuide) + 1) % modes.size]
                        viewModel.updateTools { it.copy(aspectGuide = next) }
                    }
                }
                if (state.tools.peakingEnabled) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Peak ${(state.tools.peakingThreshold * 100).toInt()}%", style = TelemetryTextStyle, color = CinemaAmber)
                        Slider(
                            value = state.tools.peakingThreshold,
                            onValueChange = { v -> viewModel.updateTools { it.copy(peakingThreshold = v) } },
                            valueRange = 0.1f..0.9f,
                            colors = SliderDefaults.colors(thumbColor = CinemaAmber, activeTrackColor = CinemaAmber),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (state.tools.lutEnabled) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("LUT ${(state.tools.lutIntensity * 100).toInt()}%", style = TelemetryTextStyle, color = SignalCyan)
                        Slider(
                            value = state.tools.lutIntensity,
                            onValueChange = { v -> viewModel.updateTools { it.copy(lutIntensity = v) } },
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(thumbColor = SignalCyan, activeTrackColor = SignalCyan),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Text(
                    text = "Mẹo tăng FPS: Tắt Peak/LUT/False Color khi chỉ canh khung để đạt tốc độ tối đa từ Sony USB.",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                    color = TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun ValueChoiceRow(
    items: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items.forEach { item ->
            val isSel = item == selected
            Box(
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isSel) CinemaAmber else ElevatedSurface)
                    .border(1.dp, if (isSel) CinemaAmber else CardStroke, RoundedCornerShape(10.dp))
                    .clickable { onSelect(item) }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = item,
                    style = TelemetryValueStyle.copy(fontSize = 13.sp),
                    color = if (isSel) ObsidianBlack else TextPrimary,
                )
            }
        }
    }
}

@Composable
private fun FsParamChip(
    label: String,
    value: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) CinemaAmberDim else ElevatedSurface.copy(alpha = 0.85f))
            .border(1.dp, if (selected) CinemaAmber else CardStroke, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = label,
            style = TelemetryTextStyle.copy(fontSize = 8.sp),
            color = if (selected) CinemaAmber else TextSecondary,
        )
        Text(
            text = value,
            style = TelemetryValueStyle.copy(fontSize = 12.sp),
            color = if (selected) CinemaAmber else TextPrimary,
        )
    }
}

@Composable
private fun FsMiniToolButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) SignalCyanDim else ElevatedSurface)
            .border(1.dp, if (active) SignalCyan else CardStroke, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, contentDescription = label, tint = if (active) SignalCyan else TextSecondary, modifier = Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (active) SignalCyan else TextPrimary)
    }
}
