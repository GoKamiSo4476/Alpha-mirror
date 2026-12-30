package com.example.core.model

import androidx.compose.runtime.Immutable

enum class SourceProtocol(
    val displayName: String,
    val shortLabel: String,
    val defaultPort: Int,
    val defaultPath: String,
    val description: String,
) {
    SONY_USB_PTP(
        displayName = "Sony USB PC Remote (PTP)",
        shortLabel = "SONY USB",
        defaultPort = 0,
        defaultPath = "",
        description = "Bắt Live View trực tiếp qua cáp USB OTG (chế độ PC Remote trên Sony Alpha / ZV / FX).",
    ),
    MJPEG_HTTP(
        displayName = "Wi-Fi MJPEG Stream",
        shortLabel = "MJPEG",
        defaultPort = 8080,
        defaultPath = "/video",
        description = "Luồng trực tiếp độ trễ thấp từ máy ảnh, GoPro, OBS hoặc bộ phát IP.",
    ),
    SONY_REMOTE(
        displayName = "Sony Alpha Wi-Fi",
        shortLabel = "SONY",
        defaultPort = 8080,
        defaultPath = "/liveview/liveviewstream",
        description = "Kết nối trực tiếp qua Wi-Fi Sony (Imaging Edge / Remote API).",
    ),
    CANON_CCAPI(
        displayName = "Canon CCAPI",
        shortLabel = "CANON",
        defaultPort = 8080,
        defaultPath = "/ccapi/ver100/shooting/liveview/flip",
        description = "Giao thức HTTP chính thức cho Canon EOS R/M/PowerShot bật CCAPI.",
    ),
    HTTP_SNAPSHOT(
        displayName = "HTTP JPEG Snapshot",
        shortLabel = "HTTP",
        defaultPort = 80,
        defaultPath = "/liveview.jpg",
        description = "Kéo khung hình JPEG liên tục, tương thích cao khi mạng yếu.",
    ),
    CAMERAX_UVC(
        displayName = "USB UVC / HDMI Capture",
        shortLabel = "UVC",
        defaultPort = 0,
        defaultPath = "",
        description = "Card capture HDMI-USB (UVC Bulk / External HAL) hoặc Sony USB Streaming.",
    ),
    CALIBRATION(
        displayName = "Bảng hiệu chuẩn",
        shortLabel = "CAL",
        defaultPort = 0,
        defaultPath = "",
        description = "Biểu đồ SMPTE & nét chuẩn để cân chỉnh LUT, Scopes, False Color.",
    ),
}

enum class ConnectionStatus(val label: String) {
    DISCONNECTED("Chưa kết nối"),
    CONNECTING("Đang kết nối..."),
    CONNECTED("Đã kết nối"),
    RECONNECTING("Tự kết nối lại..."),
    FAILED("Mất kết nối"),
}

enum class PeakingColor(val label: String, val argb: Int) {
    RED("Đỏ", 0xFFFF3B30.toInt()),
    GREEN("Xanh lá", 0xFF22C55E.toInt()),
    YELLOW("Vàng", 0xFFFFD60A.toInt()),
    CYAN("Cyan", 0xFF38BDF8.toInt()),
    WHITE("Trắng", 0xFFFFFFFF.toInt()),
}

enum class ScopeMode(val label: String) {
    OFF("Tắt"),
    WAVEFORM("Waveform"),
    HISTOGRAM("Histogram"),
    RGB_PARADE("RGB Parade"),
    VECTORSCOPE("Vectorscope"),
}

enum class AspectGuide(val label: String, val ratio: Float?) {
    NONE("Tắt", null),
    SCOPE_239("2.39:1", 2.39f),
    RATIO_200("2.00:1", 2.0f),
    FLAT_185("1.85:1", 1.85f),
    HD_169("16:9", 16f / 9f),
    RATIO_43("4:3", 4f / 3f),
    SQUARE_11("1:1", 1f),
    VERTICAL_916("9:16", 9f / 16f),
}

enum class GridOverlayMode(val label: String) {
    OFF("Tắt"),
    THIRDS("1/3"),
    NINE_GRID("Lưới 9"),
    GOLDEN("Tỉ lệ vàng"),
    DIAGONAL("Đường chéo"),
}

enum class DesqueezeMode(val label: String, val factor: Float) {
    X1_0("1.0×", 1.0f),
    X1_33("1.33×", 1.33f),
    X1_5("1.5×", 1.5f),
    X1_6("1.6×", 1.6f),
    X1_8("1.8×", 1.8f),
    X2_0("2.0×", 2.0f),
}

@Immutable
data class CameraTelemetry(
    val fps: Float = 0f,
    val latencyMs: Long = 0L,
    val jitterMs: Long = 0L,
    val bitrateKbps: Int = 0,
    val framesReceived: Long = 0L,
    val framesDropped: Long = 0L,
    val reconnectCount: Int = 0,
    val wifiRssiDbm: Int? = null,
    val wifiFreqMhz: Int? = null,
    val wifiBoundToNoInternet: Boolean = false,
    val wifiLockActive: Boolean = false,
    val batteryPercent: Int = 100,
    val sourceWidth: Int = 0,
    val sourceHeight: Int = 0,
    val uptimeSeconds: Long = 0L,
)

@Immutable
data class ScopeData(
    val lumaHistogram: FloatArray = FloatArray(64),
    val rHistogram: FloatArray = FloatArray(64),
    val gHistogram: FloatArray = FloatArray(64),
    val bHistogram: FloatArray = FloatArray(64),
    val waveformColumns: Array<FloatArray> = emptyArray(), // 48 cols x 24 bins
    val rParade: Array<FloatArray> = emptyArray(),         // 16 cols x 20 bins
    val gParade: Array<FloatArray> = emptyArray(),
    val bParade: Array<FloatArray> = emptyArray(),
    val vectorPoints: FloatArray = FloatArray(0),          // pairs of normalized (cb, cr) in -1..1
    val avgIre: Int = 0,
    val peakIre: Int = 0,
    val clippedPercent: Float = 0f,
) {
    override fun equals(other: Any?): Boolean = this === other
    override fun hashCode(): Int = System.identityHashCode(this)
}

enum class SonyFocusMode(val label: String, val ptpCode: Int) {
    AF_S("AF-S", 0x0002),
    AF_C("AF-C", 0x8004),
    AF_A("AF-A", 0x8005),
    DMF("DMF", 0x8006),
    MF("MF", 0x0001),
}

enum class SonyFocusArea(
    val label: String,
    val shortLabel: String,
    val ptpCode: Int,
    val legacyPtpCode: Int = ptpCode,
) {
    WIDE("Rộng (Wide)", "WIDE", 0x0001, 0x0001),
    ZONE("Vùng (Zone)", "ZONE", 0x0002, 0x0002),
    CENTER("Giữa (Center)", "CTR", 0x0003, 0x0003),
    SPOT_S("Điểm nhỏ (Spot S)", "SPOT S", 0x0101, 0x0004),
    SPOT_M("Điểm vừa (Spot M)", "SPOT M", 0x0102, 0x0005),
    SPOT_L("Điểm lớn (Spot L)", "SPOT L", 0x0103, 0x0006),
    EXPAND_SPOT("Điểm mở rộng", "EXP", 0x0104, 0x0007),
    TRACKING_WIDE("Bám nét: Rộng", "TRK W", 0x0201, 0x0008),
    TRACKING_ZONE("Bám nét: Vùng", "TRK Z", 0x0202, 0x0009),
    TRACKING_CENTER("Bám nét: Giữa", "TRK C", 0x0203, 0x000A),
    TRACKING_SPOT_S("Bám nét: Điểm S", "TRK S", 0x0204, 0x000B),
    TRACKING_SPOT("Bám nét: Điểm M", "TRK M", 0x0205, 0x000C),
    TRACKING_SPOT_L("Bám nét: Điểm L", "TRK L", 0x0206, 0x000D),
    TRACKING_EXPAND("Bám nét: Mở rộng", "TRK E", 0x0207, 0x000E),
}

enum class FocusLockState {
    IDLE,
    FOCUSING,
    LOCKED,
}

enum class SonySaveDestination(val shortLabel: String, val label: String, val ptpCode: Int) {
    PC_AND_CAMERA("Máy+ĐT", "Điện thoại + Thẻ nhớ", 0x0011),
    PC_ONLY("Chỉ ĐT", "Chỉ lưu điện thoại", 0x0001),
    CAMERA_ONLY("Chỉ Thẻ", "Chỉ thẻ nhớ máy ảnh", 0x0010),
}

@Immutable
data class CameraRemoteSettings(
    val iso: String = "800",
    val shutterSpeed: String = "1/50",
    val aperture: String = "f/2.8",
    val whiteBalanceKelvin: Int = 5600,
    val exposureComp: Float = 0.0f,
    val focusMode: SonyFocusMode = SonyFocusMode.AF_C,
    val focusArea: SonyFocusArea = SonyFocusArea.SPOT_M,
    val touchAfEnabled: Boolean = true,
    val focusX: Float = 0.5f,          // normalized 0..1 inside image frame
    val focusY: Float = 0.5f,          // normalized 0..1 inside image frame
    val focusLockState: FocusLockState = FocusLockState.IDLE,
    val supportedIsos: List<String> = emptyList(),
    val supportedShutters: List<String> = emptyList(),
    val supportedApertures: List<String> = emptyList(),
    val supportedEvs: List<Float> = emptyList(),
    val tetherEnabled: Boolean = true,
    val saveDestination: SonySaveDestination = SonySaveDestination.PC_AND_CAMERA,
    val saveToGallery: Boolean = true,
    val tetherCount: Int = 0,
    val isReceivingTether: Boolean = false,
    val tetherProgressPercent: Int = 0,
    val lastTetherFileName: String? = null,
    val lastTetherFilePath: String? = null,
    val lastTetherResolution: String? = null,
    val lastTetherSizeKb: Int = 0,
    val lastTetherSavedToGallery: Boolean = false,
    val isRecording: Boolean = false,
    val recordSeconds: Long = 0L,
    val lastCommandStatus: String? = null,
    val lastCommandOk: Boolean = true,
)

@Immutable
data class MonitorToolSettings(
    val peakingEnabled: Boolean = false,
    val peakingColor: PeakingColor = PeakingColor.RED,
    val peakingThreshold: Float = 0.45f,
    val falseColorEnabled: Boolean = false,
    val zebraEnabled: Boolean = false,
    val zebraThresholdIre: Int = 90,
    val lutEnabled: Boolean = false,
    val selectedLutId: String = "rec709",
    val lutIntensity: Float = 1.0f,
    val scopeMode: ScopeMode = ScopeMode.WAVEFORM,
    val gridMode: GridOverlayMode = GridOverlayMode.THIRDS,
    val aspectGuide: AspectGuide = AspectGuide.NONE,
    val guideMatteOpacity: Float = 0.6f,
    val centerMarkerEnabled: Boolean = true,
    val safeAreaEnabled: Boolean = false,
    val desqueezeMode: DesqueezeMode = DesqueezeMode.X1_0,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val rotationDegrees: Int = 0,
    val brightness: Float = 0.0f,    // -0.5..0.5
    val contrast: Float = 1.0f,      // 0.5..1.8
    val saturation: Float = 1.0f,    // 0.0..2.0
    val ghostEnabled: Boolean = false,
    val ghostOpacity: Float = 0.35f,
    val ghostImageUri: String? = null,
    val monochromeCheck: Boolean = false,
    val focusZoom: Float = 1.0f,
    val tallyEnabled: Boolean = true,
)

@Immutable
data class StabilitySettings(
    val autoReconnect: Boolean = true,
    val bindWifiWithoutInternet: Boolean = true,
    val highPerfWifiLock: Boolean = true,
    val frameTimeoutMs: Int = 2500,
    val maxReconnectDelayMs: Int = 5000,
    val keepScreenOn: Boolean = true,
    val lowLatencyMode: Boolean = true,
)

@Immutable
data class UsbDeviceSummary(
    val deviceName: String,
    val productName: String,
    val manufacturerName: String,
    val vendorId: Int,
    val productId: Int,
    val deviceClass: Int,
    val isSony: Boolean = false,
    val isUvcVideo: Boolean = false,
    val isPtpCamera: Boolean = false,
    val isMassStorage: Boolean = false,
    val hasBulkVideoEndpoint: Boolean = false,
    val hasPermission: Boolean = false,
    val usbModeLabel: String = "USB",
    val hintMessage: String = "",
)

@Immutable
data class DiscoveredCamera(
    val ip: String,
    val port: Int,
    val hintLabel: String,
    val protocol: SourceProtocol,
    val responseMs: Long,
)
