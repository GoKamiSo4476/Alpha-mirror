package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.usb.UsbDevice
import android.net.Uri
import android.os.BatteryManager
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.core.connection.CameraRemoteClient
import com.example.core.connection.MjpegStreamClient
import com.example.core.connection.NetworkStabilityGuard
import com.example.core.connection.SonyPtpUsbClient
import com.example.core.connection.SonySyncedProperties
import com.example.core.connection.StreamFrameEvent
import com.example.core.connection.SubnetCameraScanner
import com.example.core.connection.UsbCameraDetector
import com.example.core.connection.UvcUsbStreamClient
import com.example.core.data.CameraProfileEntity
import com.example.core.data.CineLinkDatabase
import com.example.core.data.CineLinkRepository
import com.example.core.data.ConnectionLogEntity
import com.example.core.data.CustomLutEntity
import com.example.core.data.MonitorPreferences
import com.example.core.data.SavedSnapshotEntity
import com.example.core.data.TetherStorageHelper
import com.example.core.imaging.CalibrationPattern
import com.example.core.imaging.CinemaLut
import com.example.core.imaging.CubeLutParser
import com.example.core.imaging.FrameProcessor
import com.example.core.imaging.ScopeAnalyzer
import com.example.core.model.CameraRemoteSettings
import com.example.core.model.CameraTelemetry
import com.example.core.model.ConnectionStatus
import com.example.core.model.DiscoveredCamera
import com.example.core.model.FocusLockState
import com.example.core.model.MonitorToolSettings
import com.example.core.model.ScopeData
import com.example.core.model.SonyFocusArea
import com.example.core.model.SonyFocusMode
import com.example.core.model.SonySaveDestination
import com.example.core.model.SourceProtocol
import com.example.core.model.StabilitySettings
import com.example.core.model.UsbDeviceSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

data class MonitorUiState(
    val activeProtocol: SourceProtocol = SourceProtocol.CALIBRATION,
    val activeProfileId: Long? = null,
    val activeSourceTitle: String = "Bảng hiệu chuẩn SMPTE",
    val activeHost: String = "",
    val activePort: Int = 0,
    val activePath: String = "",
    val connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val statusDetail: String = "Chọn nguồn máy ảnh Sony USB / Wi-Fi hoặc dùng bảng hiệu chuẩn.",
    val usbDiagnosticHint: String? = null,
    val telemetry: CameraTelemetry = CameraTelemetry(),
    val latencyHistory: List<Long> = emptyList(),
    val fpsHistory: List<Float> = emptyList(),
    val scopeData: ScopeData = ScopeData(),
    val processedFrame: Bitmap? = null,
    val frameTick: Long = 0L,
    val tools: MonitorToolSettings = MonitorToolSettings(),
    val remote: CameraRemoteSettings = CameraRemoteSettings(),
    val stability: StabilitySettings = StabilitySettings(),
    val usbDevices: List<UsbDeviceSummary> = emptyList(),
    val discoveredCameras: List<DiscoveredCamera> = emptyList(),
    val isScanningNetwork: Boolean = false,
    val strictExternalCameraX: Boolean = false,
    val useBackLens: Boolean = true,
    val cameraXActive: Boolean = false,
    val calibrationUsePhotoScene: Boolean = false,
    val isUiHidden: Boolean = false,
    val isTouchLocked: Boolean = false,
    val snackbarMessage: String? = null,
    val availableLuts: List<CinemaLut> = CubeLutParser.builtInLuts,
    val ptpDiagnosticsText: String = "",
)

class MonitorViewModel(application: Application) : AndroidViewModel(application) {

    private val database = CineLinkDatabase.getInstance(application)
    private val preferences = MonitorPreferences(application)
    private val repository = CineLinkRepository(database, preferences)

    private val streamClient = MjpegStreamClient()
    private val remoteClient = CameraRemoteClient()
    private val networkGuard = NetworkStabilityGuard(application)
    private val usbDetector = UsbCameraDetector(application)
    private val sonyPtpClient = SonyPtpUsbClient(usbDetector.usbManager)
    private val uvcUsbClient = UvcUsbStreamClient(usbDetector.usbManager)
    private val subnetScanner = SubnetCameraScanner(application)

    private val _uiState = MutableStateFlow(MonitorUiState())
    val uiState: StateFlow<MonitorUiState> = _uiState.asStateFlow()

    val profiles: StateFlow<List<CameraProfileEntity>> = repository.profiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val logs: StateFlow<List<ConnectionLogEntity>> = repository.logs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val snapshots: StateFlow<List<SavedSnapshotEntity>> = repository.snapshots
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val customLutRecords: StateFlow<List<CustomLutEntity>> = repository.customLuts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var streamJob: Job? = null
    private var recordingTimerJob: Job? = null
    private var focusResetJob: Job? = null
    private var connectedSinceMs: Long = 0L
    private var pendingAutoConnectUsbDevice: String? = null
    private var rawSourceFrame: Bitmap? = null
    private var smpteBitmap: Bitmap? = null
    private var sceneSampleBitmap: Bitmap? = null
    private var zebraPhase = 0
    private val isProcessingFrame = AtomicBoolean(false)
    private val isAnalyzingScope = AtomicBoolean(false)
    private var lastScopeAnalyzeMs = 0L
    private var frameCounter = 0L

    init {
        networkGuard.onStateChanged = { msg, ok ->
            logEvent(if (ok) "OK" else "WARN", "Mạng Wi-Fi", msg)
            refreshWifiAndBattery()
        }

        usbDetector.register { permissionGrantedDevice, attachedDevice ->
            refreshUsbDevices()
            if (permissionGrantedDevice != null) {
                logEvent("OK", "USB Host", "Đã cấp quyền USB cho ${permissionGrantedDevice.productName ?: "máy ảnh"}")
                if (pendingAutoConnectUsbDevice == permissionGrantedDevice.deviceName || pendingAutoConnectUsbDevice == null) {
                    pendingAutoConnectUsbDevice = null
                    connectUsbDeviceAuto(permissionGrantedDevice)
                }
            } else if (attachedDevice != null) {
                logEvent("INFO", "USB Host", "Đã cắm thiết bị: ${attachedDevice.productName ?: attachedDevice.deviceName}")
                onUsbDeviceAttached(attachedDevice)
            }
        }

        viewModelScope.launch {
            repository.seedDefaultsIfEmpty()
        }

        viewModelScope.launch {
            repository.stabilitySettings.collect { settings ->
                _uiState.update { it.copy(stability = settings) }
            }
        }

        viewModelScope.launch {
            customLutRecords.collect { records ->
                val loaded = withContext(Dispatchers.IO) {
                    records.mapNotNull { rec ->
                        CubeLutParser.parseCubeFile(File(rec.filePath), rec.id, rec.name)
                    }
                }
                _uiState.update { it.copy(availableLuts = CubeLutParser.builtInLuts + loaded) }
            }
        }

        refreshUsbDevices()
        loadCalibrationFrame(usePhotoScene = false)
        startWatchdogTelemetryTicker()
    }

    fun onUsbDeviceAttached(device: UsbDevice?) {
        refreshUsbDevices()
        val target = device ?: usbDetector.findBestCameraDevice() ?: return
        val summary = _uiState.value.usbDevices.firstOrNull { it.deviceName == target.deviceName }
        if (summary != null && (summary.isSony || summary.isPtpCamera || summary.isUvcVideo)) {
            if (!usbDetector.hasPermission(target.deviceName)) {
                pendingAutoConnectUsbDevice = target.deviceName
                usbDetector.requestPermission(target.deviceName)
                showMessage("Đang xin quyền USB cho ${summary.productName}...")
            } else {
                connectUsbDeviceAuto(target)
            }
        }
    }

    fun connectUsbDeviceAuto(device: UsbDevice) {
        val summary = usbDetector.scanDevices().firstOrNull { it.deviceName == device.deviceName }
        if (summary == null) {
            showMessage("Không tìm thấy thiết bị USB.")
            return
        }
        if (!usbDetector.hasPermission(device.deviceName)) {
            pendingAutoConnectUsbDevice = device.deviceName
            usbDetector.requestPermission(device.deviceName)
            _uiState.update {
                it.copy(
                    activeProtocol = if (summary.isPtpCamera || summary.isSony) SourceProtocol.SONY_USB_PTP else SourceProtocol.CAMERAX_UVC,
                    activeSourceTitle = summary.productName,
                    connectionStatus = ConnectionStatus.CONNECTING,
                    statusDetail = "Đang chờ cấp quyền USB cho ${summary.productName}...",
                    usbDiagnosticHint = summary.hintMessage,
                    cameraXActive = false,
                )
            }
            return
        }

        when {
            summary.isPtpCamera -> startSonyPtpStream(device, summary)
            summary.isUvcVideo && summary.hasBulkVideoEndpoint -> startUvcBulkStream(device, summary)
            summary.isUvcVideo -> startUvcWithExternalHalCheck(device, summary)
            summary.isSony && summary.isMassStorage -> {
                stopStream()
                _uiState.update {
                    it.copy(
                        activeProtocol = SourceProtocol.SONY_USB_PTP,
                        activeSourceTitle = summary.productName,
                        connectionStatus = ConnectionStatus.FAILED,
                        cameraXActive = false,
                        statusDetail = "Máy ảnh Sony đang ở chế độ đọc thẻ nhớ (Mass Storage).",
                        usbDiagnosticHint = "Vào Menu máy ảnh Sony → USB Connection / USB Mode → đổi sang 'PC Remote' (và bật PC Remote Function = ON).",
                    )
                }
                logEvent("WARN", "SONY USB", "Phát hiện Sony ở chế độ Mass Storage — cần đổi sang PC Remote.")
            }
            else -> startSonyPtpStream(device, summary)
        }
    }

    fun connectBestUsbCamera() {
        refreshUsbDevices()
        val dev = usbDetector.findBestCameraDevice()
        if (dev == null) {
            stopStream()
            _uiState.update {
                it.copy(
                    activeProtocol = SourceProtocol.SONY_USB_PTP,
                    activeSourceTitle = "Chưa thấy máy ảnh USB",
                    connectionStatus = ConnectionStatus.FAILED,
                    cameraXActive = false,
                    statusDetail = "Chưa phát hiện máy ảnh Sony hoặc Card Capture qua cáp USB OTG.",
                    usbDiagnosticHint = "1) Dùng cáp USB có truyền dữ liệu (không dùng cáp chỉ sạc).\n2) Cắm chặt đầu OTG vào điện thoại.\n3) Trên Sony vào MENU → USB → chọn 'PC Remote'.",
                )
            }
            showMessage("Chưa phát hiện thiết bị USB máy ảnh.")
            return
        }
        connectUsbDeviceAuto(dev)
    }

    private fun startSonyPtpStream(device: UsbDevice, summary: UsbDeviceSummary) {
        val previousJob = streamJob
        stopStream()
        connectedSinceMs = 0L
        rawSourceFrame = null
        _uiState.update {
            it.copy(
                activeProtocol = SourceProtocol.SONY_USB_PTP,
                activeSourceTitle = summary.productName,
                activeHost = "USB ${summary.vendorId.toString(16)}:${summary.productId.toString(16)}",
                activePort = 0,
                activePath = "PTP 0xFFFFC002",
                connectionStatus = ConnectionStatus.CONNECTING,
                statusDetail = "Đang khởi tạo giao thức Sony PTP Live View...",
                usbDiagnosticHint = summary.hintMessage,
                cameraXActive = false,
                strictExternalCameraX = false,
                processedFrame = null,
                latencyHistory = emptyList(),
                fpsHistory = emptyList(),
            )
        }

        val stability = _uiState.value.stability
        sonyPtpClient.tetherEnabled = _uiState.value.remote.tetherEnabled
        val tetherTempDir = TetherStorageHelper.getTetherCacheDir(getApplication())
        streamJob = viewModelScope.launch {
            if (previousJob != null) {
                withTimeoutOrNull(700L) { previousJob.join() }
            }
            sonyPtpClient.streamLoop(
                device = device,
                stability = stability,
                tetherTempDir = tetherTempDir,
                listener = object : SonyPtpUsbClient.Listener {
                    override fun onStatus(status: ConnectionStatus, detail: String, reconnectAttempt: Int) {
                        if (status == ConnectionStatus.CONNECTED && connectedSinceMs == 0L) {
                            connectedSinceMs = System.currentTimeMillis()
                        }
                        _uiState.update { st ->
                            st.copy(
                                connectionStatus = status,
                                statusDetail = detail,
                                usbDiagnosticHint = if (status == ConnectionStatus.CONNECTED) null else {
                                    "Kiểm tra Sony: MENU → Network/USB → USB Connection Mode → 'PC Remote' (và tắt Ctrl w/ Smartphone nếu xung đột)."
                                },
                                telemetry = st.telemetry.copy(
                                    reconnectCount = if (reconnectAttempt > 0) maxOf(st.telemetry.reconnectCount, reconnectAttempt) else st.telemetry.reconnectCount,
                                ),
                            )
                        }
                        val level = when (status) {
                            ConnectionStatus.CONNECTED -> "OK"
                            ConnectionStatus.RECONNECTING -> "WARN"
                            ConnectionStatus.FAILED -> "ERROR"
                            else -> "INFO"
                        }
                        logEvent(level, "SONY USB", detail)
                    }

                    override fun onFrame(event: StreamFrameEvent) {
                        handleIncomingFrame(event)
                    }

                    override fun onPropertiesSynced(props: SonySyncedProperties) {
                        _uiState.update { st ->
                            val r = st.remote
                            st.copy(
                                remote = r.copy(
                                    iso = props.iso ?: r.iso,
                                    shutterSpeed = props.shutterSpeed ?: r.shutterSpeed,
                                    aperture = props.aperture ?: r.aperture,
                                    whiteBalanceKelvin = props.whiteBalanceKelvin ?: r.whiteBalanceKelvin,
                                    exposureComp = props.exposureComp ?: r.exposureComp,
                                    focusMode = props.focusMode ?: r.focusMode,
                                    focusArea = props.focusArea ?: r.focusArea,
                                    saveDestination = props.saveDestination ?: r.saveDestination,
                                    supportedIsos = props.supportedIsos.ifEmpty { r.supportedIsos },
                                    supportedShutters = props.supportedShutters.ifEmpty { r.supportedShutters },
                                    supportedApertures = props.supportedApertures.ifEmpty { r.supportedApertures },
                                    supportedEvs = props.supportedEvs.ifEmpty { r.supportedEvs },
                                )
                            )
                        }
                    }

                    override fun onControlResult(ok: Boolean, message: String) {
                        _uiState.update { st ->
                            st.copy(
                                remote = st.remote.copy(
                                    lastCommandStatus = message,
                                    lastCommandOk = ok,
                                )
                            )
                        }
                        logEvent(if (ok) "OK" else "WARN", "SONY USB", message)
                    }

                    override fun onFocusLockChanged(isLocking: Boolean, locked: Boolean) {
                        val nextState = when {
                            locked -> FocusLockState.LOCKED
                            isLocking -> FocusLockState.FOCUSING
                            else -> FocusLockState.IDLE
                        }
                        _uiState.update { st ->
                            st.copy(remote = st.remote.copy(focusLockState = nextState))
                        }
                        focusResetJob?.cancel()
                        if (locked) {
                            focusResetJob = viewModelScope.launch {
                                delay(2200L)
                                _uiState.update { s ->
                                    if (s.remote.focusLockState == FocusLockState.LOCKED) {
                                        s.copy(remote = s.remote.copy(focusLockState = FocusLockState.IDLE))
                                    } else s
                                }
                            }
                        }
                    }

                    override fun onTetherStarted(fileName: String, expectedBytes: Long) {
                        val mb = expectedBytes / (1024f * 1024f)
                        val sizeStr = if (mb >= 1f) String.format(java.util.Locale.US, "%.1f MB", mb) else "${(expectedBytes / 1024L).coerceAtLeast(1L)} KB"
                        _uiState.update { st ->
                            st.copy(
                                remote = st.remote.copy(
                                    isReceivingTether = true,
                                    tetherProgressPercent = 0,
                                    lastCommandStatus = "Đang nhận $fileName ($sizeStr)...",
                                    lastCommandOk = true,
                                )
                            )
                        }
                        logEvent("INFO", "TETHER", "Bắt đầu nhận $fileName ($sizeStr)")
                    }

                    override fun onTetherProgress(fileName: String, percent: Int) {
                        _uiState.update { st ->
                            st.copy(
                                remote = st.remote.copy(
                                    isReceivingTether = percent < 100,
                                    tetherProgressPercent = percent,
                                    lastCommandStatus = "Tethering $fileName ($percent%)",
                                    lastCommandOk = true,
                                )
                            )
                        }
                    }

                    override fun onTetherCompleted(tempFile: File, fileName: String, objectFormat: Int) {
                        val exportGallery = _uiState.value.remote.saveToGallery
                        val cached = TetherStorageHelper.persistToLocalCache(
                            context = getApplication(),
                            tempFile = tempFile,
                            originalFileName = fileName,
                            objectFormat = objectFormat,
                        )
                        if (cached == null) {
                            onTetherError("Không lưu được ảnh tạm $fileName")
                            return
                        }
                        val sizeText = if (cached.sizeKb >= 1024) {
                            String.format(java.util.Locale.US, "%.1f MB", cached.sizeKb / 1024f)
                        } else {
                            "${cached.sizeKb} KB"
                        }
                        val resText = if (cached.width > 0 && cached.height > 0) "${cached.width}×${cached.height}" else "RAW"
                        val initialTag = if (cached.isRaw) "Tether RAW" else "Tether JPEG"
                        val initialMsg = if (exportGallery) {
                            "Đã nhận ${cached.displayName} ($sizeText) — đang lưu vào Thư viện..."
                        } else {
                            "Đã nhận ${cached.displayName} ($sizeText) ✓"
                        }
                        _uiState.update { st ->
                            st.copy(
                                remote = st.remote.copy(
                                    isReceivingTether = false,
                                    tetherProgressPercent = 100,
                                    tetherCount = st.remote.tetherCount + 1,
                                    lastTetherFileName = cached.displayName,
                                    lastTetherFilePath = cached.localFile.absolutePath,
                                    lastTetherResolution = resText,
                                    lastTetherSizeKb = cached.sizeKb,
                                    lastTetherSavedToGallery = false,
                                    lastCommandStatus = initialMsg,
                                    lastCommandOk = true,
                                )
                            )
                        }
                        viewModelScope.launch(Dispatchers.IO) {
                            val savedToGallery = if (exportGallery) {
                                TetherStorageHelper.exportToGallery(getApplication(), cached)
                            } else false
                            val finalTag = when {
                                cached.isRaw && savedToGallery -> "Tether RAW • Downloads"
                                cached.isRaw -> "Tether RAW"
                                savedToGallery -> "Tether • Thư viện ảnh"
                                else -> initialTag
                            }
                            runCatching {
                                repository.saveSnapshotRecord(
                                    SavedSnapshotEntity(
                                        filePath = cached.localFile.absolutePath,
                                        title = cached.displayName,
                                        width = cached.width,
                                        height = cached.height,
                                        lutName = finalTag,
                                    )
                                )
                            }
                            val finalMsg = when {
                                savedToGallery -> "Đã lưu ${cached.displayName} ($sizeText) vào Thư viện ✓"
                                exportGallery -> "Đã nhận ${cached.displayName} ($sizeText) trong ứng dụng (lỗi xuất Thư viện)"
                                else -> "Đã nhận ${cached.displayName} ($sizeText) ✓"
                            }
                            _uiState.update { st ->
                                val matchesLatest = st.remote.lastTetherFilePath == cached.localFile.absolutePath
                                st.copy(
                                    remote = st.remote.copy(
                                        lastTetherSavedToGallery = if (matchesLatest) savedToGallery else st.remote.lastTetherSavedToGallery,
                                        lastCommandStatus = finalMsg,
                                        lastCommandOk = !exportGallery || savedToGallery,
                                    )
                                )
                            }
                            showMessage(finalMsg)
                            logEvent(if (!exportGallery || savedToGallery) "OK" else "WARN", "TETHER", finalMsg)
                        }
                    }

                    override fun onTetherError(message: String) {
                        _uiState.update { st ->
                            st.copy(
                                remote = st.remote.copy(
                                    isReceivingTether = false,
                                    lastCommandStatus = message,
                                    lastCommandOk = false,
                                )
                            )
                        }
                        logEvent("WARN", "TETHER", message)
                    }

                    override fun onDiagnosticsUpdated(report: String) {
                        _uiState.update { st -> st.copy(ptpDiagnosticsText = report) }
                    }
                },
            )
        }
    }

    private fun startUvcBulkStream(device: UsbDevice, summary: UsbDeviceSummary) {
        stopStream()
        connectedSinceMs = 0L
        rawSourceFrame = null
        _uiState.update {
            it.copy(
                activeProtocol = SourceProtocol.CAMERAX_UVC,
                activeSourceTitle = summary.productName,
                connectionStatus = ConnectionStatus.CONNECTING,
                statusDetail = "Đang thương lượng UVC Bulk MJPEG với ${summary.productName}...",
                usbDiagnosticHint = null,
                cameraXActive = false,
                strictExternalCameraX = false,
                processedFrame = null,
                latencyHistory = emptyList(),
                fpsHistory = emptyList(),
            )
        }

        val stability = _uiState.value.stability
        streamJob = viewModelScope.launch {
            uvcUsbClient.streamBulkUvc(
                device = device,
                stability = stability,
                listener = object : UvcUsbStreamClient.Listener {
                    override fun onStatus(status: ConnectionStatus, detail: String) {
                        if (status == ConnectionStatus.CONNECTED && connectedSinceMs == 0L) {
                            connectedSinceMs = System.currentTimeMillis()
                        }
                        _uiState.update { it.copy(connectionStatus = status, statusDetail = detail) }
                        logEvent(if (status == ConnectionStatus.CONNECTED) "OK" else "ERROR", "UVC BULK", detail)
                    }

                    override fun onFrame(event: StreamFrameEvent) {
                        handleIncomingFrame(event)
                    }

                    override fun onUnsupportedIsochronous(detail: String) {
                        logEvent("WARN", "UVC", detail)
                        startUvcWithExternalHalCheck(device, summary, fallbackMessage = detail)
                    }
                },
            )
        }
    }

    private fun startUvcWithExternalHalCheck(
        device: UsbDevice,
        summary: UsbDeviceSummary,
        fallbackMessage: String? = null,
    ) {
        stopStream()
        _uiState.update {
            it.copy(
                activeProtocol = SourceProtocol.CAMERAX_UVC,
                activeSourceTitle = summary.productName,
                connectionStatus = ConnectionStatus.CONNECTING,
                statusDetail = "Đang kiểm tra CameraX External HAL cho ${device.productName ?: "UVC"}...",
                usbDiagnosticHint = fallbackMessage ?: summary.hintMessage,
                strictExternalCameraX = true,
                cameraXActive = true,
                processedFrame = null,
            )
        }
    }

    fun onExternalCameraXUnavailable() {
        _uiState.update {
            it.copy(
                cameraXActive = false,
                connectionStatus = ConnectionStatus.FAILED,
                statusDetail = "Điện thoại không hỗ trợ UVC Isochronous trực tiếp qua CameraX HAL.",
                usbDiagnosticHint = "Giải pháp cho máy ảnh Sony:\n• Cách 1 (USB - Khuyên dùng): Đổi trên máy ảnh Sony MENU → USB Connection Mode → 'PC Remote' (không chọn USB Streaming hay Mass Storage), sau đó bấm 'Mở Sony USB (PTP)'.\n• Cách 2 (Không dây): Bật Wi-Fi trên Sony và kết nối ở mục Sony Alpha Wi-Fi.",
            )
        }
        logEvent("WARN", "UVC HAL", "Thiết bị Android không có LENS_FACING_EXTERNAL; đã ngừng fallback sang camera điện thoại.")
    }

    fun startPhoneCameraTestMode() {
        stopStream()
        connectedSinceMs = System.currentTimeMillis()
        _uiState.update {
            it.copy(
                activeProtocol = SourceProtocol.CAMERAX_UVC,
                activeProfileId = null,
                activeSourceTitle = "Camera điện thoại (Thử nghiệm)",
                connectionStatus = ConnectionStatus.CONNECTED,
                statusDetail = "Đang dùng camera điện thoại để kiểm thử Peaking, False Color, Zebra, LUT.",
                usbDiagnosticHint = null,
                strictExternalCameraX = false,
                cameraXActive = true,
            )
        }
        logEvent("INFO", "CAM", "Mở camera điện thoại chế độ kiểm thử.")
    }

    private fun handleIncomingFrame(event: StreamFrameEvent) {
        rawSourceFrame = event.bitmap
        _uiState.update { st ->
            val newLat = (st.latencyHistory + event.latencyMs).takeLast(36)
            val newFps = (st.fpsHistory + event.fps).takeLast(36)
            st.copy(
                connectionStatus = ConnectionStatus.CONNECTED,
                latencyHistory = newLat,
                fpsHistory = newFps,
                telemetry = st.telemetry.copy(
                    fps = event.fps,
                    latencyMs = event.latencyMs,
                    jitterMs = event.jitterMs,
                    bitrateKbps = event.bitrateKbps,
                    framesReceived = st.telemetry.framesReceived + 1,
                    framesDropped = event.droppedFrames,
                    sourceWidth = event.bitmap.width,
                    sourceHeight = event.bitmap.height,
                ),
            )
        }
        processFrameAsync(event.bitmap)
    }

    private fun startWatchdogTelemetryTicker() {
        viewModelScope.launch {
            while (isActive) {
                refreshWifiAndBattery()
                val st = _uiState.value
                zebraPhase = (zebraPhase + 2) % 1000
                if (st.activeProtocol == SourceProtocol.CALIBRATION && st.tools.zebraEnabled) {
                    rawSourceFrame?.let { processFrameAsync(it) }
                }
                if (st.connectionStatus == ConnectionStatus.CONNECTED && connectedSinceMs > 0L) {
                    val uptime = (System.currentTimeMillis() - connectedSinceMs) / 1000L
                    _uiState.update { state ->
                        state.copy(telemetry = state.telemetry.copy(uptimeSeconds = uptime))
                    }
                }
                delay(1200L)
            }
        }
    }

    private fun refreshWifiAndBattery() {
        val health = networkGuard.readWifiHealth()
        val batIntent = getApplication<Application>().registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
        )
        val level = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100

        _uiState.update { state ->
            state.copy(
                telemetry = state.telemetry.copy(
                    wifiRssiDbm = health.rssiDbm,
                    wifiFreqMhz = health.freqMhz,
                    wifiBoundToNoInternet = health.isBoundToWifi,
                    wifiLockActive = health.isWifiLockHeld,
                    batteryPercent = pct,
                )
            )
        }
    }

    fun refreshUsbDevices() {
        val devices = usbDetector.scanDevices()
        _uiState.update { it.copy(usbDevices = devices) }
        val sonyOrCam = devices.count { it.isSony || it.isUvcVideo || it.isPtpCamera }
        if (sonyOrCam > 0) {
            val first = devices.first()
            logEvent("OK", "USB Host", "Phát hiện ${first.productName} [${first.usbModeLabel}]")
        }
    }

    fun requestUsbPermission(deviceName: String) {
        pendingAutoConnectUsbDevice = deviceName
        usbDetector.requestPermission(deviceName)
        logEvent("INFO", "USB Host", "Đang yêu cầu quyền truy cập USB cho $deviceName")
    }

    fun connectUsbByName(deviceName: String) {
        val dev = usbDetector.getUsbDevice(deviceName)
        if (dev != null) connectUsbDeviceAuto(dev)
        else connectBestUsbCamera()
    }

    fun scanNetworkForCameras() {
        if (_uiState.value.isScanningNetwork) return
        viewModelScope.launch {
            _uiState.update { it.copy(isScanningNetwork = true) }
            logEvent("INFO", "Quét LAN", "Đang quét các cổng máy ảnh phổ biến trong mạng Wi-Fi...")
            val found = subnetScanner.scan()
            _uiState.update { it.copy(isScanningNetwork = false, discoveredCameras = found) }
            logEvent(
                if (found.isNotEmpty()) "OK" else "WARN",
                "Quét LAN",
                if (found.isNotEmpty()) "Tìm thấy ${found.size} điểm phát máy ảnh." else "Chưa thấy máy ảnh mở cổng HTTP trên mạng hiện tại.",
            )
        }
    }

    fun connectProfile(profile: CameraProfileEntity) {
        val protocol = runCatching { SourceProtocol.valueOf(profile.protocol) }
            .getOrDefault(SourceProtocol.MJPEG_HTTP)
        if (protocol == SourceProtocol.SONY_USB_PTP || protocol == SourceProtocol.CAMERAX_UVC) {
            viewModelScope.launch { repository.markProfileConnected(profile.id) }
            connectBestUsbCamera()
            return
        }
        if (protocol == SourceProtocol.CALIBRATION) {
            loadCalibrationFrame(usePhotoScene = _uiState.value.calibrationUsePhotoScene)
            return
        }

        stopStream()
        val url = buildStreamUrl(profile.host, profile.port, profile.streamPath)
        connectedSinceMs = 0L
        _uiState.update {
            it.copy(
                activeProtocol = protocol,
                activeProfileId = profile.id,
                activeSourceTitle = profile.name,
                activeHost = profile.host,
                activePort = profile.port,
                activePath = profile.streamPath,
                connectionStatus = ConnectionStatus.CONNECTING,
                statusDetail = "Đang kết nối tới $url",
                usbDiagnosticHint = null,
                cameraXActive = false,
                latencyHistory = emptyList(),
                fpsHistory = emptyList(),
            )
        }

        viewModelScope.launch {
            repository.markProfileConnected(profile.id)
        }
        logEvent("INFO", protocol.shortLabel, "Bắt đầu kết nối tới $url")

        val stability = _uiState.value.stability
        networkGuard.acquire(
            bindNoInternetWifi = stability.bindWifiWithoutInternet,
            acquireWifiLock = stability.highPerfWifiLock,
        )

        streamJob = viewModelScope.launch {
            streamClient.streamLoop(
                url = url,
                protocol = protocol,
                stability = stability,
                listener = object : MjpegStreamClient.Listener {
                    override fun onStatus(
                        status: ConnectionStatus,
                        detail: String,
                        reconnectAttempt: Int,
                    ) {
                        if (status == ConnectionStatus.CONNECTED && connectedSinceMs == 0L) {
                            connectedSinceMs = System.currentTimeMillis()
                        }
                        _uiState.update { st ->
                            st.copy(
                                connectionStatus = status,
                                statusDetail = detail,
                                telemetry = st.telemetry.copy(
                                    reconnectCount = if (reconnectAttempt > 0) {
                                        maxOf(st.telemetry.reconnectCount, reconnectAttempt)
                                    } else st.telemetry.reconnectCount,
                                ),
                            )
                        }
                        val level = when (status) {
                            ConnectionStatus.CONNECTED -> "OK"
                            ConnectionStatus.RECONNECTING -> "WARN"
                            ConnectionStatus.FAILED -> "ERROR"
                            else -> "INFO"
                        }
                        logEvent(level, protocol.shortLabel, detail)
                    }

                    override fun onFrame(event: StreamFrameEvent) {
                        handleIncomingFrame(event)
                    }
                },
            )
        }
    }

    fun connectDiscovered(cam: DiscoveredCamera) {
        viewModelScope.launch {
            val profile = CameraProfileEntity(
                name = "${cam.hintLabel} (${cam.ip})",
                protocol = cam.protocol.name,
                host = cam.ip,
                port = cam.port,
                streamPath = cam.protocol.defaultPath,
                lastConnectedAt = System.currentTimeMillis(),
            )
            val id = repository.saveProfile(profile)
            connectProfile(profile.copy(id = id))
        }
    }

    fun onCameraXFrame(bitmap: Bitmap, fps: Float) {
        if (!_uiState.value.cameraXActive) return
        val start = System.currentTimeMillis()
        rawSourceFrame = bitmap
        _uiState.update { st ->
            val lat = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            st.copy(
                connectionStatus = ConnectionStatus.CONNECTED,
                latencyHistory = (st.latencyHistory + lat).takeLast(36),
                fpsHistory = (st.fpsHistory + fps).takeLast(36),
                telemetry = st.telemetry.copy(
                    fps = fps,
                    latencyMs = lat,
                    framesReceived = st.telemetry.framesReceived + 1,
                    sourceWidth = bitmap.width,
                    sourceHeight = bitmap.height,
                ),
            )
        }
        processFrameAsync(bitmap)
    }

    fun toggleCameraLens() {
        _uiState.update { it.copy(useBackLens = !it.useBackLens) }
    }

    fun loadCalibrationFrame(usePhotoScene: Boolean) {
        stopStream()
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.Default) {
                if (usePhotoScene) {
                    sceneSampleBitmap ?: BitmapFactory.decodeResource(
                        getApplication<Application>().resources,
                        R.drawable.img_lut_preview_scene,
                    )?.also { sceneSampleBitmap = it }
                } else {
                    smpteBitmap ?: CalibrationPattern.generate().also { smpteBitmap = it }
                }
            }
            if (bmp != null) {
                rawSourceFrame = bmp
                _uiState.update {
                    it.copy(
                        activeProtocol = SourceProtocol.CALIBRATION,
                        activeProfileId = null,
                        activeSourceTitle = if (usePhotoScene) "Ảnh chuẩn LUT 35mm" else "Bảng hiệu chuẩn SMPTE",
                        calibrationUsePhotoScene = usePhotoScene,
                        connectionStatus = ConnectionStatus.DISCONNECTED,
                        usbDiagnosticHint = null,
                        cameraXActive = false,
                        statusDetail = if (usePhotoScene) {
                            "Ảnh tham chiếu dùng để kiểm thử LUT, False Color và Zebra trước khi cắm máy ảnh."
                        } else {
                            "Bảng màu SMPTE & tâm lấy nét để hiệu chuẩn Scope, Peaking và màn hình."
                        },
                        telemetry = it.telemetry.copy(
                            sourceWidth = bmp.width,
                            sourceHeight = bmp.height,
                            fps = 0f,
                            latencyMs = 0L,
                        ),
                    )
                }
                processFrameAsync(bmp)
            }
        }
    }

    fun stopStream() {
        streamJob?.cancel()
        streamJob = null
        networkGuard.release()
        connectedSinceMs = 0L
        _uiState.update { it.copy(cameraXActive = false) }
    }

    fun updateTools(transform: (MonitorToolSettings) -> MonitorToolSettings) {
        _uiState.update { it.copy(tools = transform(it.tools)) }
        rawSourceFrame?.let { processFrameAsync(it) }
    }

    fun toggleFullscreenUi() {
        _uiState.update { it.copy(isUiHidden = !it.isUiHidden) }
    }

    fun setFullscreen(enabled: Boolean) {
        _uiState.update { it.copy(isUiHidden = enabled) }
    }

    fun toggleTouchLock() {
        _uiState.update { it.copy(isTouchLocked = !it.isTouchLocked) }
    }

    fun updateStabilitySettings(settings: StabilitySettings) {
        viewModelScope.launch {
            repository.updateStability(settings)
            logEvent("INFO", "Ổn định", "Đã cập nhật cấu hình watchdog kết nối.")
        }
    }

    fun saveProfile(profile: CameraProfileEntity) {
        viewModelScope.launch {
            repository.saveProfile(profile)
            logEvent("OK", "Cấu hình", "Đã lưu máy ảnh: ${profile.name}")
            showMessage("Đã lưu cấu hình ${profile.name}")
        }
    }

    fun deleteProfile(id: Long) {
        viewModelScope.launch {
            repository.deleteProfile(id)
            showMessage("Đã xóa cấu hình")
        }
    }

    fun clearLogs() {
        viewModelScope.launch {
            repository.clearLogs()
        }
    }

    fun triggerShutter() {
        val st = _uiState.value
        if (st.activeProtocol == SourceProtocol.SONY_USB_PTP) {
            sonyPtpClient.queueShutter()
            _uiState.update { it.copy(remote = it.remote.copy(lastCommandStatus = "Sony USB: Đang gửi lệnh chụp...", lastCommandOk = true)) }
            logEvent("INFO", "SONY USB", "Đã gửi lệnh chụp qua PTP SDIO_ControlDevice")
            captureSnapshot()
            return
        }
        viewModelScope.launch {
            val res = remoteClient.triggerShutter(st.activeHost, st.activePort, st.activeProtocol)
            _uiState.update { it.copy(remote = it.remote.copy(lastCommandStatus = res.message, lastCommandOk = res.ok)) }
            captureSnapshot()
            logEvent(if (res.ok) "OK" else "WARN", st.activeProtocol.shortLabel, res.message)
        }
    }

    fun toggleRecording() {
        val st = _uiState.value
        val nextRec = !st.remote.isRecording
        _uiState.update {
            it.copy(remote = it.remote.copy(isRecording = nextRec, recordSeconds = 0L))
        }
        recordingTimerJob?.cancel()
        if (nextRec) {
            recordingTimerJob = viewModelScope.launch {
                while (isActive) {
                    delay(1000L)
                    _uiState.update { s ->
                        s.copy(remote = s.remote.copy(recordSeconds = s.remote.recordSeconds + 1L))
                    }
                }
            }
        }
        if (st.activeProtocol == SourceProtocol.SONY_USB_PTP) {
            sonyPtpClient.queueRecord(nextRec)
            val msg = if (nextRec) "Sony USB: Đang gửi lệnh quay..." else "Sony USB: Đang dừng quay..."
            _uiState.update { it.copy(remote = it.remote.copy(lastCommandStatus = msg, lastCommandOk = true)) }
            logEvent("INFO", "SONY USB", msg)
            return
        }
        if (st.activeProtocol == SourceProtocol.SONY_REMOTE || st.activeProtocol == SourceProtocol.CANON_CCAPI) {
            viewModelScope.launch {
                val res = remoteClient.toggleRecording(st.activeHost, st.activePort, st.activeProtocol, nextRec)
                _uiState.update { it.copy(remote = it.remote.copy(lastCommandStatus = res.message, lastCommandOk = res.ok)) }
                logEvent(if (res.ok) "OK" else "WARN", st.activeProtocol.shortLabel, res.message)
            }
        }
    }

    fun setIso(iso: String) {
        val st = _uiState.value
        _uiState.update { it.copy(remote = it.remote.copy(iso = iso, lastCommandStatus = "Đang chỉnh ISO → $iso...", lastCommandOk = true)) }
        if (st.activeProtocol == SourceProtocol.SONY_USB_PTP) {
            sonyPtpClient.queueIso(iso)
            return
        }
        viewModelScope.launch {
            val res = remoteClient.setIso(st.activeHost, st.activePort, st.activeProtocol, iso)
            _uiState.update { it.copy(remote = it.remote.copy(lastCommandStatus = res.message, lastCommandOk = res.ok)) }
        }
    }

    fun cycleIso() {
        val st = _uiState.value
        val options = st.remote.supportedIsos.ifEmpty {
            listOf("AUTO", "100", "200", "400", "800", "1600", "3200", "6400", "12800")
        }
        val idx = options.indexOf(st.remote.iso)
        val next = options[(if (idx >= 0) idx + 1 else 0) % options.size]
        setIso(next)
    }

    fun setShutterSpeed(speed: String) {
        val st = _uiState.value
        _uiState.update { it.copy(remote = it.remote.copy(shutterSpeed = speed, lastCommandStatus = "Đang chỉnh Shutter → $speed...", lastCommandOk = true)) }
        if (st.activeProtocol == SourceProtocol.SONY_USB_PTP) {
            sonyPtpClient.queueShutterSpeed(speed)
            return
        }
        viewModelScope.launch {
            val res = remoteClient.setShutterSpeed(st.activeHost, st.activePort, st.activeProtocol, speed)
            _uiState.update { it.copy(remote = it.remote.copy(lastCommandStatus = res.message, lastCommandOk = res.ok)) }
        }
    }

    fun cycleShutterSpeed() {
        val st = _uiState.value
        val options = st.remote.supportedShutters.ifEmpty {
            listOf("1/24", "1/25", "1/48", "1/50", "1/60", "1/100", "1/125", "1/250", "1/500")
        }
        val idx = options.indexOf(st.remote.shutterSpeed)
        val next = options[(if (idx >= 0) idx + 1 else 0) % options.size]
        setShutterSpeed(next)
    }

    fun setAperture(aperture: String) {
        val st = _uiState.value
        _uiState.update { it.copy(remote = it.remote.copy(aperture = aperture, lastCommandStatus = "Đang chỉnh Iris → $aperture...", lastCommandOk = true)) }
        if (st.activeProtocol == SourceProtocol.SONY_USB_PTP) {
            sonyPtpClient.queueAperture(aperture)
            return
        }
        viewModelScope.launch {
            val res = remoteClient.setAperture(st.activeHost, st.activePort, st.activeProtocol, aperture)
            _uiState.update { it.copy(remote = it.remote.copy(lastCommandStatus = res.message, lastCommandOk = res.ok)) }
        }
    }

    fun cycleAperture() {
        val st = _uiState.value
        val options = st.remote.supportedApertures.ifEmpty {
            listOf("f/1.4", "f/1.8", "f/2.0", "f/2.8", "f/4.0", "f/5.6", "f/8.0", "f/11")
        }
        val idx = options.indexOf(st.remote.aperture)
        val next = options[(if (idx >= 0) idx + 1 else 0) % options.size]
        setAperture(next)
    }

    fun setWhiteBalance(kelvin: Int) {
        val st = _uiState.value
        _uiState.update { it.copy(remote = it.remote.copy(whiteBalanceKelvin = kelvin, lastCommandStatus = "Đang chỉnh WB → ${kelvin}K...", lastCommandOk = true)) }
        if (st.activeProtocol == SourceProtocol.SONY_USB_PTP) {
            sonyPtpClient.queueWhiteBalance(kelvin)
            return
        }
        viewModelScope.launch {
            val res = remoteClient.setWhiteBalance(st.activeHost, st.activePort, st.activeProtocol, kelvin)
            _uiState.update { it.copy(remote = it.remote.copy(lastCommandStatus = res.message, lastCommandOk = res.ok)) }
        }
    }

    fun cycleWhiteBalance() {
        val options = listOf(3200, 4000, 4600, 5200, 5600, 6500, 7500)
        val next = options[(options.indexOf(_uiState.value.remote.whiteBalanceKelvin) + 1) % options.size]
        setWhiteBalance(next)
    }

    fun setExposureComp(ev: Float) {
        val rounded = kotlin.math.round(ev.coerceIn(-3.0f, 3.0f) * 10f) / 10f
        val st = _uiState.value
        val evLabel = String.format(java.util.Locale.US, "%+.1f", rounded)
        _uiState.update {
            it.copy(remote = it.remote.copy(exposureComp = rounded, lastCommandStatus = "Đang chỉnh EV → $evLabel...", lastCommandOk = true))
        }
        if (st.activeProtocol == SourceProtocol.SONY_USB_PTP) {
            sonyPtpClient.queueExposureComp(rounded)
            return
        }
        viewModelScope.launch {
            val res = remoteClient.setExposureComp(st.activeHost, st.activePort, st.activeProtocol, rounded)
            _uiState.update { it.copy(remote = it.remote.copy(lastCommandStatus = res.message, lastCommandOk = res.ok)) }
        }
    }

    fun adjustExposureComp(delta: Float) {
        setExposureComp(_uiState.value.remote.exposureComp + delta)
    }

    fun setFocusMode(mode: SonyFocusMode) {
        val st = _uiState.value
        _uiState.update {
            it.copy(remote = it.remote.copy(focusMode = mode, lastCommandStatus = "Đang đổi lấy nét → ${mode.label}...", lastCommandOk = true))
        }
        if (st.activeProtocol == SourceProtocol.SONY_USB_PTP) {
            sonyPtpClient.queueFocusMode(mode)
        } else {
            _uiState.update { it.copy(remote = it.remote.copy(lastCommandStatus = "Chế độ nét → ${mode.label}", lastCommandOk = true)) }
        }
    }

    fun setFocusArea(area: SonyFocusArea) {
        val st = _uiState.value
        _uiState.update {
            val resetCenter = area == SonyFocusArea.CENTER || area == SonyFocusArea.WIDE
            it.copy(
                remote = it.remote.copy(
                    focusArea = area,
                    focusX = if (resetCenter) 0.5f else it.remote.focusX,
                    focusY = if (resetCenter) 0.5f else it.remote.focusY,
                    focusLockState = FocusLockState.IDLE,
                    lastCommandStatus = "Đang đổi vùng nét → ${area.label}...",
                    lastCommandOk = true,
                )
            )
        }
        if (st.activeProtocol == SourceProtocol.SONY_USB_PTP) {
            sonyPtpClient.queueFocusArea(area)
        } else {
            _uiState.update { it.copy(remote = it.remote.copy(lastCommandStatus = "Vùng nét → ${area.label}", lastCommandOk = true)) }
        }
    }

    fun toggleTouchAf() {
        _uiState.update {
            val next = !it.remote.touchAfEnabled
            it.copy(
                remote = it.remote.copy(
                    touchAfEnabled = next,
                    lastCommandStatus = if (next) "Đã bật Chạm để lấy nét (Touch AF)" else "Đã tắt Chạm để lấy nét",
                    lastCommandOk = true,
                )
            )
        }
    }

    fun touchFocusAt(normX: Float, normY: Float, triggerAf: Boolean = true) {
        val cx = normX.coerceIn(0.05f, 0.95f)
        val cy = normY.coerceIn(0.05f, 0.95f)
        val st = _uiState.value
        val autoArea = when (st.remote.focusArea) {
            SonyFocusArea.WIDE, SonyFocusArea.CENTER -> SonyFocusArea.SPOT_M
            else -> st.remote.focusArea
        }
        _uiState.update {
            it.copy(
                remote = it.remote.copy(
                    focusX = cx,
                    focusY = cy,
                    focusArea = autoArea,
                    focusLockState = if (triggerAf) FocusLockState.FOCUSING else FocusLockState.IDLE,
                    lastCommandStatus = "Chạm nét (${(cx * 100).toInt()}%, ${(cy * 100).toInt()}%)",
                    lastCommandOk = true,
                )
            )
        }

        when (st.activeProtocol) {
            SourceProtocol.SONY_USB_PTP -> {
                sonyPtpClient.queueTouchFocus(cx, cy, triggerAf)
            }
            SourceProtocol.SONY_REMOTE -> {
                viewModelScope.launch {
                    val res = remoteClient.setTouchAfPosition(st.activeHost, st.activePort, st.activeProtocol, cx, cy)
                    _uiState.update {
                        it.copy(
                            remote = it.remote.copy(
                                lastCommandStatus = res.message,
                                lastCommandOk = res.ok,
                                focusLockState = if (res.ok) FocusLockState.LOCKED else FocusLockState.IDLE,
                            )
                        )
                    }
                }
            }
            else -> {
                focusResetJob?.cancel()
                focusResetJob = viewModelScope.launch {
                    delay(350L)
                    _uiState.update { it.copy(remote = it.remote.copy(focusLockState = FocusLockState.LOCKED)) }
                    delay(1800L)
                    _uiState.update { s ->
                        if (s.remote.focusLockState == FocusLockState.LOCKED) {
                            s.copy(remote = s.remote.copy(focusLockState = FocusLockState.IDLE))
                        } else s
                    }
                }
            }
        }
    }

    fun triggerAfOn() {
        val st = _uiState.value
        _uiState.update { it.copy(remote = it.remote.copy(focusLockState = FocusLockState.FOCUSING)) }
        if (st.activeProtocol == SourceProtocol.SONY_USB_PTP) {
            sonyPtpClient.queueAfOn()
        } else {
            focusResetJob?.cancel()
            focusResetJob = viewModelScope.launch {
                delay(300L)
                _uiState.update { it.copy(remote = it.remote.copy(focusLockState = FocusLockState.LOCKED, lastCommandStatus = "AF-ON ✓", lastCommandOk = true)) }
                delay(1500L)
                _uiState.update { it.copy(remote = it.remote.copy(focusLockState = FocusLockState.IDLE)) }
            }
        }
    }

    fun resetFocusToCenter() {
        val st = _uiState.value
        _uiState.update {
            it.copy(
                remote = it.remote.copy(
                    focusX = 0.5f,
                    focusY = 0.5f,
                    focusLockState = FocusLockState.IDLE,
                    lastCommandStatus = "Đã đưa điểm nét về giữa",
                    lastCommandOk = true,
                )
            )
        }
        if (st.activeProtocol == SourceProtocol.SONY_USB_PTP) {
            sonyPtpClient.queueCancelFocus()
        }
    }

    fun refreshCameraProperties() {
        if (_uiState.value.activeProtocol == SourceProtocol.SONY_USB_PTP) {
            sonyPtpClient.queueRefreshProps()
            _uiState.update { it.copy(remote = it.remote.copy(lastCommandStatus = "Đang đồng bộ thông số từ Sony...", lastCommandOk = true)) }
        }
    }

    fun getPtpDiagnostics(): String =
        _uiState.value.ptpDiagnosticsText.ifBlank { sonyPtpClient.getDiagnosticsReport() }

    fun setTetherEnabled(enabled: Boolean) {
        sonyPtpClient.tetherEnabled = enabled
        val st = _uiState.value
        _uiState.update {
            it.copy(
                remote = it.remote.copy(
                    tetherEnabled = enabled,
                    lastCommandStatus = if (enabled) "Đã bật Tethering nhận ảnh từ Sony" else "Đã tắt Tethering (chỉ lưu thẻ nhớ)",
                    lastCommandOk = true,
                )
            )
        }
        if (st.activeProtocol == SourceProtocol.SONY_USB_PTP) {
            if (!enabled) {
                setSaveDestination(SonySaveDestination.CAMERA_ONLY)
            } else if (st.remote.saveDestination == SonySaveDestination.CAMERA_ONLY) {
                setSaveDestination(SonySaveDestination.PC_AND_CAMERA)
            }
        }
    }

    fun setSaveDestination(dest: SonySaveDestination) {
        val st = _uiState.value
        val autoEnable = dest != SonySaveDestination.CAMERA_ONLY
        sonyPtpClient.tetherEnabled = autoEnable
        _uiState.update {
            it.copy(
                remote = it.remote.copy(
                    saveDestination = dest,
                    tetherEnabled = autoEnable,
                    lastCommandStatus = "Đang đổi nơi lưu → ${dest.label}...",
                    lastCommandOk = true,
                )
            )
        }
        if (st.activeProtocol == SourceProtocol.SONY_USB_PTP) {
            sonyPtpClient.queueSaveDestination(dest)
        }
    }

    fun toggleSaveToGallery() {
        _uiState.update {
            val next = !it.remote.saveToGallery
            it.copy(
                remote = it.remote.copy(
                    saveToGallery = next,
                    lastCommandStatus = if (next) "Tự lưu ảnh tether vào Thư viện (Pictures/CineLink Tether)" else "Chỉ lưu ảnh tether trong ứng dụng",
                    lastCommandOk = true,
                )
            )
        }
    }

    fun pullPendingTetherPhoto() {
        if (_uiState.value.activeProtocol == SourceProtocol.SONY_USB_PTP) {
            sonyPtpClient.queuePullTetherNow()
            _uiState.update { it.copy(remote = it.remote.copy(lastCommandStatus = "Đang kiểm tra ảnh chờ trong máy ảnh...", lastCommandOk = true)) }
        } else {
            showMessage("Chức năng kéo ảnh Tether yêu cầu kết nối Sony USB PC Remote.")
        }
    }

    fun captureSnapshot() {
        val src = _uiState.value.processedFrame ?: rawSourceFrame ?: return
        if (src.isRecycled) return
        val bmp = runCatching { src.copy(src.config ?: Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: return
        val w = bmp.width
        val h = bmp.height
        viewModelScope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                try {
                    val dir = File(getApplication<Application>().filesDir, "snapshots").apply { mkdirs() }
                    val file = File(dir, "cinelink_${System.currentTimeMillis()}.jpg")
                    FileOutputStream(file).use { out ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
                    }
                    file.absolutePath
                } catch (_: Throwable) {
                    null
                } finally {
                    runCatching { bmp.recycle() }
                }
            }
            if (savedPath != null) {
                val st = _uiState.value
                val lutName = if (st.tools.lutEnabled) {
                    st.availableLuts.firstOrNull { it.id == st.tools.selectedLutId }?.name ?: "LUT"
                } else {
                    "Gốc"
                }
                repository.saveSnapshotRecord(
                    SavedSnapshotEntity(
                        filePath = savedPath,
                        title = st.activeSourceTitle,
                        width = w,
                        height = h,
                        lutName = lutName,
                    )
                )
                showMessage("Đã lưu ảnh giám sát (${w}×${h})")
            }
        }
    }

    fun deleteSnapshot(entity: SavedSnapshotEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { File(entity.filePath).delete() }
            }
            repository.deleteSnapshot(entity.id)
        }
    }

    fun importCubeLut(uri: Uri) {
        viewModelScope.launch {
            val cr = getApplication<Application>().contentResolver
            val displayName = withContext(Dispatchers.IO) {
                var name = "Custom LUT"
                cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        name = c.getString(0)?.removeSuffix(".cube")?.removeSuffix(".CUBE") ?: name
                    }
                }
                name
            }

            val parsed = withContext(Dispatchers.IO) {
                try {
                    val dir = File(getApplication<Application>().filesDir, "luts").apply { mkdirs() }
                    val id = "lut_${UUID.randomUUID().toString().take(8)}"
                    val dest = File(dir, "$id.cube")
                    cr.openInputStream(uri)?.use { input ->
                        dest.outputStream().use { out -> input.copyTo(out) }
                    }
                    val lut = CubeLutParser.parseCubeFile(dest, id, displayName)
                    if (lut != null) {
                        Pair(lut, dest.absolutePath)
                    } else {
                        dest.delete()
                        null
                    }
                } catch (_: Throwable) {
                    null
                }
            }

            if (parsed != null) {
                val (lut, path) = parsed
                repository.saveCustomLut(
                    CustomLutEntity(
                        id = lut.id,
                        name = lut.name,
                        filePath = path,
                        lutSize = lut.size,
                    )
                )
                updateTools { it.copy(lutEnabled = true, selectedLutId = lut.id) }
                logEvent("OK", "LUT", "Đã nhập tệp .cube: ${lut.name} (${lut.size}³)")
                showMessage("Đã nhập & bật LUT: ${lut.name}")
            } else {
                showMessage("Tệp .cube không hợp lệ (cần LUT_3D_SIZE)")
            }
        }
    }

    fun deleteCustomLut(id: String) {
        viewModelScope.launch {
            repository.deleteCustomLut(id)
            if (_uiState.value.tools.selectedLutId == id) {
                updateTools { it.copy(selectedLutId = "rec709", lutEnabled = false) }
            }
        }
    }

    fun setGhostImageUri(uri: String?) {
        updateTools { it.copy(ghostImageUri = uri, ghostEnabled = uri != null) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun showMessage(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    private fun logEvent(level: String, source: String, message: String) {
        viewModelScope.launch {
            repository.addLog(level, source, message)
        }
    }

    /**
     * High-FPS frame delivery pipeline:
     * 1. When NO pixel-level monitor tool (Peaking/FalseColor/Zebra/LUT/Grade) is enabled,
     *    publishes the decoded Bitmap IMMEDIATELY with zero CPU copy or drop!
     * 2. Runs ScopeAnalyzer asynchronously on a separate non-blocking guard capped at ~10 Hz
     *    so video scopes never throttle or delay live video frames.
     */
    private fun processFrameAsync(source: Bitmap) {
        val toolsSnapshot = _uiState.value.tools
        val needsProcessing = FrameProcessor.needsPixelProcessing(toolsSnapshot)

        if (!needsProcessing) {
            val tick = ++frameCounter
            _uiState.update {
                it.copy(processedFrame = source, frameTick = tick)
            }
            maybeAnalyzeScopeAsync(source, toolsSnapshot.scopeMode)
            return
        }

        if (!isProcessingFrame.compareAndSet(false, true)) return
        val activeLut = _uiState.value.availableLuts.firstOrNull { it.id == toolsSnapshot.selectedLutId }
        val phase = zebraPhase

        viewModelScope.launch(Dispatchers.Default) {
            try {
                val processed = FrameProcessor.processForMonitor(
                    source = source,
                    tools = toolsSnapshot,
                    activeLut = activeLut,
                    zebraPhase = phase,
                )
                val tick = ++frameCounter
                _uiState.update {
                    it.copy(processedFrame = processed, frameTick = tick)
                }
                maybeAnalyzeScopeAsync(processed, toolsSnapshot.scopeMode)
            } catch (_: Throwable) {
            } finally {
                isProcessingFrame.set(false)
            }
        }
    }

    private fun maybeAnalyzeScopeAsync(bitmap: Bitmap, mode: com.example.core.model.ScopeMode) {
        if (mode == com.example.core.model.ScopeMode.OFF) return
        val now = System.currentTimeMillis()
        if (now - lastScopeAnalyzeMs < 100L) return
        if (!isAnalyzingScope.compareAndSet(false, true)) return
        lastScopeAnalyzeMs = now

        viewModelScope.launch(Dispatchers.Default) {
            try {
                val scope = ScopeAnalyzer.analyze(bitmap)
                _uiState.update { it.copy(scopeData = scope) }
            } catch (_: Throwable) {
            } finally {
                isAnalyzingScope.set(false)
            }
        }
    }

    private fun buildStreamUrl(host: String, port: Int, path: String): String {
        val cleanHost = host.trim().removePrefix("http://").removePrefix("https://").trimEnd('/')
        val cleanPath = if (path.startsWith("/") || path.isEmpty()) path else "/$path"
        return if (port > 0) "http://$cleanHost:$port$cleanPath" else "http://$cleanHost$cleanPath"
    }

    override fun onCleared() {
        super.onCleared()
        stopStream()
        recordingTimerJob?.cancel()
        usbDetector.unregister()
    }
}
