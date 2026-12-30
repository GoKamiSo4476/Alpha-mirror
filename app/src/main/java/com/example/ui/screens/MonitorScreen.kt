package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.core.model.ConnectionStatus
import com.example.core.model.ScopeMode
import com.example.core.model.SourceProtocol
import com.example.ui.components.CameraRemoteDeck
import com.example.ui.components.CameraXFrameCapturer
import com.example.ui.components.FalseColorLegendStrip
import com.example.ui.components.FocusAreaOverlay
import com.example.ui.components.FrameGuidesOverlay
import com.example.ui.components.MonitorQuickToolsStrip
import com.example.ui.components.ScopesPanel
import com.example.ui.components.SonyDiagnosticsDialog
import com.example.ui.components.TetherQuickReviewDialog
import com.example.ui.components.TetherStatusPill
import com.example.ui.components.computeFittedImageRect
import com.example.ui.theme.CardStroke
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CinemaAmberDim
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
import java.util.Locale

@Composable
fun MonitorScreen(
    state: MonitorUiState,
    viewModel: MonitorViewModel,
    onNavigateToConnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (granted) {
            viewModel.startPhoneCameraTestMode()
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.setGhostImageUri(uri.toString())
    }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var fsHudVisible by remember { mutableStateOf(true) }
    var showTetherReview by remember { mutableStateOf(false) }
    var showPtpDiagnostics by remember { mutableStateOf(false) }

    if (showPtpDiagnostics) {
        SonyDiagnosticsDialog(
            reportText = viewModel.getPtpDiagnostics(),
            onRefresh = { viewModel.refreshCameraProperties() },
            onDismiss = { showPtpDiagnostics = false },
        )
    }

    if (showTetherReview && state.remote.lastTetherFilePath != null) {
        val sizeStr = if (state.remote.lastTetherSizeKb >= 1024) {
            String.format(Locale.US, "%.1f MB", state.remote.lastTetherSizeKb / 1024f)
        } else "${state.remote.lastTetherSizeKb} KB"
        TetherQuickReviewDialog(
            filePath = state.remote.lastTetherFilePath,
            title = state.remote.lastTetherFileName ?: "Ảnh Tether",
            meta = "${state.remote.lastTetherResolution ?: "RAW"} • $sizeStr${if (state.remote.lastTetherSavedToGallery) " • Đã lưu Thư viện" else ""}",
            onDismiss = { showTetherReview = false },
        )
    }

    // CameraX runs strictly for External UVC HAL or explicit phone camera test mode
    if (state.cameraXActive && hasCameraPermission) {
        CameraXFrameCapturer(
            strictExternalOnly = state.strictExternalCameraX,
            useBackCamera = state.useBackLens,
            onFrame = { bmp, fps -> viewModel.onCameraXFrame(bmp, fps) },
            onExternalUnavailable = { viewModel.onExternalCameraXUnavailable() },
        )
    }

    // TRUE IMMERSIVE FULLSCREEN MODE with live floating ISO/SS/Iris/WB/EV & Tool controls
    if (state.isUiHidden) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            val frame = state.processedFrame
            val latestFrame by rememberUpdatedState(frame)
            var fsSize by remember { mutableStateOf(IntSize.Zero) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { fsSize = it }
                    .pointerInput(state.isTouchLocked) {
                        if (state.isTouchLocked) return@pointerInput
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (zoomScale * zoom).coerceIn(1f, 4f)
                            val maxOffset = (nextScale - 1f) * 320f
                            zoomScale = nextScale
                            panX = if (nextScale == 1f) 0f else (panX + pan.x).coerceIn(-maxOffset, maxOffset)
                            panY = if (nextScale == 1f) 0f else (panY + pan.y).coerceIn(-maxOffset, maxOffset)
                        }
                    }
                    .pointerInput(
                        state.isTouchLocked,
                        state.remote.touchAfEnabled,
                        state.telemetry.sourceWidth,
                        state.telemetry.sourceHeight,
                        fsSize,
                    ) {
                        if (state.isTouchLocked) return@pointerInput
                        detectTapGestures(
                            onDoubleTap = {
                                fsHudVisible = !fsHudVisible
                            },
                            onTap = { offset ->
                                val f = latestFrame
                                if (state.remote.touchAfEnabled && f != null && fsSize.width > 0 && fsSize.height > 0) {
                                    val rect = computeFittedImageRect(
                                        fsSize.width.toFloat(),
                                        fsSize.height.toFloat(),
                                        state.telemetry.sourceWidth.takeIf { it > 0 } ?: f.width,
                                        state.telemetry.sourceHeight.takeIf { it > 0 } ?: f.height,
                                    )
                                    val nx = ((offset.x - rect.left) / rect.width.coerceAtLeast(1f)).coerceIn(0.05f, 0.95f)
                                    val ny = ((offset.y - rect.top) / rect.height.coerceAtLeast(1f)).coerceIn(0.05f, 0.95f)
                                    viewModel.touchFocusAt(nx, ny, triggerAf = true)
                                } else {
                                    fsHudVisible = !fsHudVisible
                                }
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (frame != null) {
                    val scaleX = (if (state.tools.flipHorizontal) -1f else 1f) *
                        zoomScale * state.tools.desqueezeMode.factor.coerceAtMost(2f)
                    val scaleY = (if (state.tools.flipVertical) -1f else 1f) * zoomScale
                    val fsBmp = remember(frame, state.frameTick) { frame.asImageBitmap() }
                    Image(
                        bitmap = fsBmp,
                        contentDescription = "Khung hình toàn màn hình",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                this.scaleX = scaleX
                                this.scaleY = scaleY
                                translationX = panX
                                translationY = panY
                                rotationZ = state.tools.rotationDegrees.toFloat()
                            },
                    )
                    if (state.tools.ghostEnabled && state.tools.ghostImageUri != null) {
                        AsyncImage(
                            model = state.tools.ghostImageUri,
                            contentDescription = "Ảnh tham chiếu mờ",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = state.tools.ghostOpacity },
                        )
                    }
                    FrameGuidesOverlay(
                        tools = state.tools,
                        isRecording = state.remote.isRecording,
                    )
                    FocusAreaOverlay(
                        remote = state.remote,
                        imageWidth = state.telemetry.sourceWidth.takeIf { it > 0 } ?: frame.width,
                        imageHeight = state.telemetry.sourceHeight.takeIf { it > 0 } ?: frame.height,
                    )
                } else {
                    Text(
                        text = state.statusDetail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }

            com.example.ui.components.FullscreenMonitorHud(
                state = state,
                hudVisible = fsHudVisible,
                zoomScale = zoomScale,
                viewModel = viewModel,
                onResetZoom = { zoomScale = 1f; panX = 0f; panY = 0f },
                onShowHud = { fsHudVisible = true },
                onPreviewTether = { showTetherReview = true },
                onOpenDiagnostics = { showPtpDiagnostics = true },
                onExitFullscreen = {
                    fsHudVisible = true
                    viewModel.setFullscreen(false)
                },
            )
        }
        return
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBlack),
    ) {
        val isLandscapeOrWide = maxWidth > maxHeight || maxWidth >= 700.dp

        if (isLandscapeOrWide) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(8.dp),
                ) {
                    MonitorViewport(
                        state = state,
                        zoomScale = zoomScale,
                        panX = panX,
                        panY = panY,
                        hasCameraPermission = hasCameraPermission,
                        onRequestCameraPermission = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                        onRetryUsb = { viewModel.connectBestUsbCamera() },
                        onOpenConnect = onNavigateToConnect,
                        onTransform = { z, px, py -> zoomScale = z; panX = px; panY = py },
                        onResetZoom = { zoomScale = 1f; panX = 0f; panY = 0f },
                        onCycleScope = {
                            val modes = ScopeMode.entries
                            val next = modes[(modes.indexOf(state.tools.scopeMode) + 1) % modes.size]
                            viewModel.updateTools { it.copy(scopeMode = next) }
                        },
                        onToggleFullscreen = { viewModel.toggleFullscreenUi() },
                        onToggleLock = { viewModel.toggleTouchLock() },
                        onToggleLens = { viewModel.toggleCameraLens() },
                        onTouchFocus = { nx, ny -> viewModel.touchFocusAt(nx, ny, triggerAf = true) },
                        onPreviewTether = { showTetherReview = true },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                if (!state.isUiHidden) {
                    Column(
                        modifier = Modifier
                            .width(290.dp)
                            .fillMaxHeight()
                            .background(GraphiteSurface)
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TelemetryHeaderBar(state = state, onNavigateToConnect = onNavigateToConnect)
                        ScopesPanel(
                            scopeMode = if (state.tools.scopeMode == ScopeMode.OFF) ScopeMode.WAVEFORM else state.tools.scopeMode,
                            scopeData = state.scopeData,
                            onCycleMode = {
                                val modes = ScopeMode.entries.filter { it != ScopeMode.OFF }
                                val currIdx = modes.indexOf(state.tools.scopeMode)
                                val next = modes[(currIdx + 1) % modes.size]
                                viewModel.updateTools { it.copy(scopeMode = next) }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        CameraRemoteDeck(
                            remote = state.remote,
                            onCycleIso = { viewModel.cycleIso() },
                            onCycleShutter = { viewModel.cycleShutterSpeed() },
                            onCycleAperture = { viewModel.cycleAperture() },
                            onCycleWb = { viewModel.cycleWhiteBalance() },
                            onTriggerShutter = { viewModel.triggerShutter() },
                            onToggleRecord = { viewModel.toggleRecording() },
                            onCaptureSnapshot = { viewModel.captureSnapshot() },
                            onSelectFocusMode = viewModel::setFocusMode,
                            onSelectFocusArea = viewModel::setFocusArea,
                            onToggleTouchAf = viewModel::toggleTouchAf,
                            onAfOn = viewModel::triggerAfOn,
                            onResetFocus = viewModel::resetFocusToCenter,
                            onRefreshProps = viewModel::refreshCameraProperties,
                            onSelectSaveDestination = viewModel::setSaveDestination,
                            onToggleTether = viewModel::setTetherEnabled,
                            onToggleSaveToGallery = viewModel::toggleSaveToGallery,
                            onPullPendingTether = viewModel::pullPendingTetherPhoto,
                            onOpenDiagnostics = { showPtpDiagnostics = true },
                        )
                        MonitorQuickToolsStrip(
                            tools = state.tools,
                            onUpdateTools = viewModel::updateTools,
                            onPickGhostImage = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AnimatedVisibility(visible = !state.isUiHidden) {
                    TelemetryHeaderBar(
                        state = state,
                        onNavigateToConnect = onNavigateToConnect,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }

                // Live Viewport
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (state.isUiHidden) 0.dp else 10.dp)
                        .aspectRatio(if (state.isUiHidden) 9f / 14f else 16f / 10f),
                ) {
                    MonitorViewport(
                        state = state,
                        zoomScale = zoomScale,
                        panX = panX,
                        panY = panY,
                        hasCameraPermission = hasCameraPermission,
                        onRequestCameraPermission = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                        onRetryUsb = { viewModel.connectBestUsbCamera() },
                        onOpenConnect = onNavigateToConnect,
                        onTransform = { z, px, py -> zoomScale = z; panX = px; panY = py },
                        onResetZoom = { zoomScale = 1f; panX = 0f; panY = 0f },
                        onCycleScope = {
                            val modes = ScopeMode.entries
                            val next = modes[(modes.indexOf(state.tools.scopeMode) + 1) % modes.size]
                            viewModel.updateTools { it.copy(scopeMode = next) }
                        },
                        onToggleFullscreen = { viewModel.toggleFullscreenUi() },
                        onToggleLock = { viewModel.toggleTouchLock() },
                        onToggleLens = { viewModel.toggleCameraLens() },
                        onTouchFocus = { nx, ny -> viewModel.touchFocusAt(nx, ny, triggerAf = true) },
                        onPreviewTether = { showTetherReview = true },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // Quick Source Switcher Bar: Sony USB (PTP) | Wi-Fi | Cal/SMPTE
                AnimatedVisibility(visible = !state.isUiHidden) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SourceQuickChip(
                            icon = Icons.Outlined.Usb,
                            label = "Sony USB",
                            active = state.activeProtocol == SourceProtocol.SONY_USB_PTP ||
                                (state.activeProtocol == SourceProtocol.CAMERAX_UVC && state.strictExternalCameraX),
                            modifier = Modifier.weight(1f).testTag("quick_source_usb"),
                            onClick = { viewModel.connectBestUsbCamera() },
                        )
                        SourceQuickChip(
                            icon = Icons.Outlined.Wifi,
                            label = "Wi-Fi",
                            active = state.activeProtocol in listOf(
                                SourceProtocol.SONY_REMOTE,
                                SourceProtocol.CANON_CCAPI,
                                SourceProtocol.MJPEG_HTTP,
                                SourceProtocol.HTTP_SNAPSHOT,
                            ),
                            modifier = Modifier.weight(1f).testTag("quick_source_wifi"),
                            onClick = onNavigateToConnect,
                        )
                        SourceQuickChip(
                            icon = Icons.Outlined.Image,
                            label = if (state.activeProtocol == SourceProtocol.CALIBRATION && state.calibrationUsePhotoScene) "Ảnh LUT" else "SMPTE",
                            active = state.activeProtocol == SourceProtocol.CALIBRATION,
                            modifier = Modifier.weight(1f).testTag("quick_source_calibration"),
                            onClick = {
                                val nextScene = if (state.activeProtocol == SourceProtocol.CALIBRATION) {
                                    !state.calibrationUsePhotoScene
                                } else false
                                viewModel.loadCalibrationFrame(usePhotoScene = nextScene)
                            },
                        )
                    }
                }

                // Clear actionable USB diagnostic hint card when Sony USB needs attention
                AnimatedVisibility(visible = !state.isUiHidden && state.usbDiagnosticHint != null && state.processedFrame == null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(CinemaAmberDim.copy(alpha = 0.55f))
                            .border(1.dp, CinemaAmber.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Hướng dẫn kết nối Sony USB",
                            style = MaterialTheme.typography.titleSmall,
                            color = CinemaAmber,
                        )
                        Text(
                            text = state.usbDiagnosticHint.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                        )
                    }
                }

                // Quick Tools Horizontal Strip
                AnimatedVisibility(visible = !state.isUiHidden) {
                    MonitorQuickToolsStrip(
                        tools = state.tools,
                        onUpdateTools = viewModel::updateTools,
                        onPickGhostImage = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                    )
                }

                // Active LUT / Peaking Fine-Tune Slider
                AnimatedVisibility(
                    visible = !state.isUiHidden && (state.tools.peakingEnabled || state.tools.lutEnabled || state.tools.ghostEnabled)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(ElevatedSurface)
                            .border(1.dp, CardStroke, RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        if (state.tools.peakingEnabled) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("Độ nhạy Focus Peaking", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                Text(
                                    "${(state.tools.peakingThreshold * 100).toInt()}%",
                                    style = TelemetryTextStyle,
                                    color = CinemaAmber,
                                )
                            }
                            Slider(
                                value = state.tools.peakingThreshold,
                                onValueChange = { v -> viewModel.updateTools { it.copy(peakingThreshold = v) } },
                                valueRange = 0.1f..0.9f,
                                colors = SliderDefaults.colors(thumbColor = CinemaAmber, activeTrackColor = CinemaAmber),
                            )
                        }
                        if (state.tools.lutEnabled) {
                            val activeLut = state.availableLuts.firstOrNull { it.id == state.tools.selectedLutId }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    "Cường độ LUT: ${activeLut?.name ?: "Rec.709"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${(state.tools.lutIntensity * 100).toInt()}%",
                                    style = TelemetryTextStyle,
                                    color = CinemaAmber,
                                )
                            }
                            Slider(
                                value = state.tools.lutIntensity,
                                onValueChange = { v -> viewModel.updateTools { it.copy(lutIntensity = v) } },
                                valueRange = 0f..1f,
                                colors = SliderDefaults.colors(thumbColor = CinemaAmber, activeTrackColor = CinemaAmber),
                            )
                        }
                        if (state.tools.ghostEnabled) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("Độ mờ ảnh Ghost", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                Text(
                                    "${(state.tools.ghostOpacity * 100).toInt()}%",
                                    style = TelemetryTextStyle,
                                    color = SignalCyan,
                                )
                            }
                            Slider(
                                value = state.tools.ghostOpacity,
                                onValueChange = { v -> viewModel.updateTools { it.copy(ghostOpacity = v) } },
                                valueRange = 0.1f..0.85f,
                                colors = SliderDefaults.colors(thumbColor = SignalCyan, activeTrackColor = SignalCyan),
                            )
                        }
                    }
                }

                // Remote Camera Deck
                AnimatedVisibility(visible = !state.isUiHidden) {
                    CameraRemoteDeck(
                        remote = state.remote,
                        onCycleIso = { viewModel.cycleIso() },
                        onCycleShutter = { viewModel.cycleShutterSpeed() },
                        onCycleAperture = { viewModel.cycleAperture() },
                        onCycleWb = { viewModel.cycleWhiteBalance() },
                        onTriggerShutter = { viewModel.triggerShutter() },
                        onToggleRecord = { viewModel.toggleRecording() },
                        onCaptureSnapshot = { viewModel.captureSnapshot() },
                        onSelectFocusMode = viewModel::setFocusMode,
                        onSelectFocusArea = viewModel::setFocusArea,
                        onToggleTouchAf = viewModel::toggleTouchAf,
                        onAfOn = viewModel::triggerAfOn,
                        onResetFocus = viewModel::resetFocusToCenter,
                        onRefreshProps = viewModel::refreshCameraProperties,
                        onSelectSaveDestination = viewModel::setSaveDestination,
                        onToggleTether = viewModel::setTetherEnabled,
                        onToggleSaveToGallery = viewModel::toggleSaveToGallery,
                        onPullPendingTether = viewModel::pullPendingTetherPhoto,
                        onOpenDiagnostics = { showPtpDiagnostics = true },
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }

                if (state.isTouchLocked) {
                    Text(
                        text = "Đã khóa cảm ứng. Chạm biểu tượng khóa trên khung hình để mở lại.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CinemaAmber,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MonitorViewport(
    state: MonitorUiState,
    zoomScale: Float,
    panX: Float,
    panY: Float,
    hasCameraPermission: Boolean,
    onRequestCameraPermission: () -> Unit,
    onRetryUsb: () -> Unit,
    onOpenConnect: () -> Unit,
    onTransform: (Float, Float, Float) -> Unit,
    onResetZoom: () -> Unit,
    onCycleScope: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onToggleLock: () -> Unit,
    onToggleLens: () -> Unit,
    onTouchFocus: (Float, Float) -> Unit,
    onPreviewTether: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val latestFrame by rememberUpdatedState(state.processedFrame)
    Box(
        modifier = modifier
            .onSizeChanged { viewportSize = it }
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black)
            .border(
                width = 1.dp,
                color = if (state.remote.isRecording && state.tools.tallyEnabled) TallyRed else CardStroke,
                shape = RoundedCornerShape(14.dp),
            )
            .pointerInput(state.isTouchLocked) {
                if (state.isTouchLocked) return@pointerInput
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (zoomScale * zoom).coerceIn(1f, 4f)
                    val maxOffset = (nextScale - 1f) * 260f
                    val nx = if (nextScale == 1f) 0f else (panX + pan.x).coerceIn(-maxOffset, maxOffset)
                    val ny = if (nextScale == 1f) 0f else (panY + pan.y).coerceIn(-maxOffset, maxOffset)
                    onTransform(nextScale, nx, ny)
                }
            }
            .pointerInput(
                state.isTouchLocked,
                state.remote.touchAfEnabled,
                state.telemetry.sourceWidth,
                state.telemetry.sourceHeight,
                viewportSize,
            ) {
                if (state.isTouchLocked || !state.remote.touchAfEnabled) return@pointerInput
                detectTapGestures { offset ->
                    val f = latestFrame ?: return@detectTapGestures
                    if (viewportSize.width <= 0 || viewportSize.height <= 0) return@detectTapGestures
                    val rect = computeFittedImageRect(
                        viewportSize.width.toFloat(),
                        viewportSize.height.toFloat(),
                        state.telemetry.sourceWidth.takeIf { it > 0 } ?: f.width,
                        state.telemetry.sourceHeight.takeIf { it > 0 } ?: f.height,
                    )
                    val nx = ((offset.x - rect.left) / rect.width.coerceAtLeast(1f)).coerceIn(0.05f, 0.95f)
                    val ny = ((offset.y - rect.top) / rect.height.coerceAtLeast(1f)).coerceIn(0.05f, 0.95f)
                    onTouchFocus(nx, ny)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val frame = state.processedFrame
        val needsCamPerm = state.cameraXActive && !hasCameraPermission

        when {
            needsCamPerm -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(24.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Videocam,
                        contentDescription = null,
                        tint = CinemaAmber,
                        modifier = Modifier.size(38.dp),
                    )
                    Text(
                        text = "Cần quyền Camera để đọc nguồn CameraX / External UVC HAL.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Button(
                        onClick = onRequestCameraPermission,
                        colors = ButtonDefaults.buttonColors(containerColor = CinemaAmber, contentColor = ObsidianBlack),
                        modifier = Modifier.height(48.dp).testTag("grant_camera_perm_btn"),
                    ) {
                        Text("Cấp quyền Camera")
                    }
                }
            }
            frame != null -> {
                val scaleX = (if (state.tools.flipHorizontal) -1f else 1f) *
                    zoomScale * state.tools.desqueezeMode.factor.coerceAtMost(2f)
                val scaleY = (if (state.tools.flipVertical) -1f else 1f) * zoomScale

                val imageBmp = remember(frame, state.frameTick) { frame.asImageBitmap() }
                Image(
                    bitmap = imageBmp,
                    contentDescription = "Khung hình giám sát trực tiếp",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            this.scaleX = scaleX
                            this.scaleY = scaleY
                            translationX = panX
                            translationY = panY
                            rotationZ = state.tools.rotationDegrees.toFloat()
                        },
                )

                if (state.tools.ghostEnabled && state.tools.ghostImageUri != null) {
                    AsyncImage(
                        model = state.tools.ghostImageUri,
                        contentDescription = "Ảnh tham chiếu mờ",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = state.tools.ghostOpacity },
                    )
                }

                FrameGuidesOverlay(
                    tools = state.tools,
                    isRecording = state.remote.isRecording,
                )
                FocusAreaOverlay(
                    remote = state.remote,
                    imageWidth = state.telemetry.sourceWidth.takeIf { it > 0 } ?: frame.width,
                    imageHeight = state.telemetry.sourceHeight.takeIf { it > 0 } ?: frame.height,
                )
            }
            else -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(20.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Usb,
                        contentDescription = null,
                        tint = if (state.connectionStatus == ConnectionStatus.FAILED) TallyRed else CinemaAmber,
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        text = state.statusDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onRetryUsb,
                            colors = ButtonDefaults.buttonColors(containerColor = CinemaAmber, contentColor = ObsidianBlack),
                            modifier = Modifier.height(48.dp).testTag("retry_usb_btn"),
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Thử lại USB")
                        }
                        OutlinedButton(
                            onClick = onOpenConnect,
                            modifier = Modifier.height(48.dp),
                        ) {
                            Text("Cấu hình")
                        }
                    }
                }
            }
        }

        // Top HUD Badges
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val badgeColor = when {
                state.activeProtocol == SourceProtocol.CALIBRATION -> CinemaAmber
                state.connectionStatus == ConnectionStatus.CONNECTED -> LinkEmerald
                state.connectionStatus == ConnectionStatus.RECONNECTING -> CinemaAmber
                state.connectionStatus == ConnectionStatus.FAILED -> TallyRed
                else -> SignalCyan
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(ObsidianBlack.copy(alpha = 0.78f))
                    .border(1.dp, badgeColor.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 7.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(badgeColor),
                )
                Text(
                    text = if (state.activeProtocol == SourceProtocol.CALIBRATION) {
                        "HIỆU CHUẨN"
                    } else {
                        "${state.activeProtocol.shortLabel} • ${state.connectionStatus.label.uppercase()}"
                    },
                    style = TelemetryTextStyle.copy(fontSize = 9.sp),
                    color = badgeColor,
                )
            }

            if (state.remote.isRecording) {
                val secs = state.remote.recordSeconds
                val tc = String.format(
                    Locale.US,
                    "REC %02d:%02d:%02d",
                    secs / 3600,
                    (secs % 3600) / 60,
                    secs % 60,
                )
                Text(
                    text = tc,
                    style = TelemetryTextStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                    color = Color.White,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(TallyRed.copy(alpha = 0.92f))
                        .padding(horizontal = 7.dp, vertical = 4.dp),
                )
            }

            if (zoomScale > 1.05f) {
                Text(
                    text = String.format(Locale.US, "%.1f×", zoomScale),
                    style = TelemetryTextStyle.copy(fontSize = 9.sp),
                    color = CinemaAmber,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(ObsidianBlack.copy(alpha = 0.85f))
                        .border(1.dp, CinemaAmber, RoundedCornerShape(6.dp))
                        .clickable { onResetZoom() }
                        .padding(horizontal = 7.dp, vertical = 4.dp),
                )
            }
        }

        // Top-Right Action Icons
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.cameraXActive && !state.strictExternalCameraX && hasCameraPermission) {
                IconButton(
                    onClick = onToggleLens,
                    modifier = Modifier.testTag("switch_lens_btn"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Cameraswitch,
                        contentDescription = "Chuyển đổi ống kính camera",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            IconButton(
                onClick = onToggleLock,
                modifier = Modifier.testTag("touch_lock_btn"),
            ) {
                Icon(
                    imageVector = if (state.isTouchLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                    contentDescription = "Khóa cảm ứng màn hình",
                    tint = if (state.isTouchLocked) CinemaAmber else Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(
                onClick = onToggleFullscreen,
                modifier = Modifier.testTag("fullscreen_toggle_btn"),
            ) {
                Icon(
                    imageVector = if (state.isUiHidden) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                    contentDescription = "Ẩn hoặc hiện giao diện điều khiển",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        if (state.tools.falseColorEnabled && frame != null) {
            FalseColorLegendStrip(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp),
            )
        }

        if (state.tools.scopeMode != ScopeMode.OFF && !state.tools.falseColorEnabled && frame != null) {
            ScopesPanel(
                scopeMode = state.tools.scopeMode,
                scopeData = state.scopeData,
                onCycleMode = onCycleScope,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .width(172.dp),
            )
        }

        TetherStatusPill(
            remote = state.remote,
            onPreviewClick = onPreviewTether,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 8.dp, bottom = if (state.telemetry.sourceWidth > 0 && frame != null) 34.dp else 8.dp),
        )

        if (state.telemetry.sourceWidth > 0 && frame != null) {
            Text(
                text = "${state.telemetry.sourceWidth}×${state.telemetry.sourceHeight}",
                style = TelemetryTextStyle.copy(fontSize = 9.sp),
                color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(ObsidianBlack.copy(alpha = 0.72f))
                    .padding(horizontal = 6.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun TelemetryHeaderBar(
    state: MonitorUiState,
    onNavigateToConnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(GraphiteSurface)
            .border(1.dp, CardStroke, RoundedCornerShape(12.dp))
            .clickable(onClick = onNavigateToConnect)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = state.activeSourceTitle,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (state.telemetry.wifiBoundToNoInternet) "Wi-Fi Ghim (Chống rớt mạng)" else state.activeProtocol.displayName,
                style = TelemetryTextStyle.copy(fontSize = 10.sp),
                color = if (state.telemetry.wifiBoundToNoInternet) LinkEmerald else TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MiniMetric(
                label = "FPS",
                value = if (state.telemetry.fps > 0f) String.format(Locale.US, "%.0f", state.telemetry.fps) else "--",
                color = if (state.telemetry.fps >= 20f) LinkEmerald else TextPrimary,
            )
            MiniMetric(
                label = "MS",
                value = if (state.telemetry.latencyMs > 0L) "${state.telemetry.latencyMs}" else "--",
                color = when {
                    state.telemetry.latencyMs == 0L -> TextPrimary
                    state.telemetry.latencyMs < 90L -> LinkEmerald
                    state.telemetry.latencyMs < 200L -> CinemaAmber
                    else -> TallyRed
                },
            )
            MiniMetric(
                label = "PIN",
                value = "${state.telemetry.batteryPercent}%",
                color = if (state.telemetry.batteryPercent < 20) TallyRed else SignalCyan,
            )
        }
    }
}

@Composable
private fun MiniMetric(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, style = TelemetryTextStyle.copy(fontSize = 8.sp), color = TextSecondary)
        Text(text = value, style = TelemetryValueStyle.copy(fontSize = 12.sp), color = color)
    }
}

@Composable
private fun SourceQuickChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) LinkEmeraldDim else ElevatedSurface)
            .border(1.dp, if (active) LinkEmerald else CardStroke, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) LinkEmerald else TextSecondary,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
            color = if (active) LinkEmerald else TextPrimary,
            maxLines = 1,
        )
    }
}
