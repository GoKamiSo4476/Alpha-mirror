package com.example.core.connection

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import com.example.core.model.ConnectionStatus
import com.example.core.model.SonyFocusArea
import com.example.core.model.SonyFocusMode
import com.example.core.model.SonySaveDestination
import com.example.core.model.StabilitySettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

data class SonySyncedProperties(
    val iso: String? = null,
    val shutterSpeed: String? = null,
    val aperture: String? = null,
    val whiteBalanceKelvin: Int? = null,
    val exposureComp: Float? = null,
    val focusMode: SonyFocusMode? = null,
    val focusArea: SonyFocusArea? = null,
    val saveDestination: SonySaveDestination? = null,
    val supportedIsos: List<String> = emptyList(),
    val supportedShutters: List<String> = emptyList(),
    val supportedApertures: List<String> = emptyList(),
    val supportedEvs: List<Float> = emptyList(),
    val isV3Protocol: Boolean = true,
    val parsedPropCount: Int = 0,
)

/**
 * High-FPS Pure-Kotlin PTP-over-USB Bulk driver for Sony Alpha / ZV / FX cameras in "PC Remote" mode.
 *
 * Improvements over naive PTP senders:
 * - Parses Sony SDIO_GetAllExtDevicePropInfo (0x9209) to learn exact camera data types (UINT8/16/32/INT16/32),
 *   exact allowed enum values, and syncs live camera ISO / Shutter / Aperture / WB / EV / Focus Mode / Focus Area.
 * - Switches White Balance Mode (0x5005) to Color Temperature (0x8012) before writing Kelvin (0xD20F).
 * - Tries SDIO_SetExtDevicePropValue (0x9205) AND falls back cleanly to SDIO_ControlDevice (0x9207) when needed.
 * - Supports authentic Sony Touch-to-Focus (0xD2DC packed 640x480 coords + half-press AF 0xD2C1),
 *   Focus Area (0xD22C: Wide/Zone/Center/Spot S-M-L/Expand/Tracking), Focus Mode (0x500A), AF-ON, Shutter & REC.
 * - Reports real PTP response codes back to UI instead of swallowing errors silently.
 */
class SonyPtpUsbClient(private val usbManager: UsbManager) {

    interface Listener {
        fun onStatus(status: ConnectionStatus, detail: String, reconnectAttempt: Int)
        fun onFrame(event: StreamFrameEvent)
        fun onPropertiesSynced(props: SonySyncedProperties)
        fun onControlResult(ok: Boolean, message: String)
        fun onFocusLockChanged(isLocking: Boolean, locked: Boolean)
        fun onTetherStarted(fileName: String, expectedBytes: Long) {}
        fun onTetherProgress(fileName: String, percent: Int) {}
        fun onTetherCompleted(tempFile: File, fileName: String, objectFormat: Int) {}
        fun onTetherError(message: String) {}
        fun onDiagnosticsUpdated(report: String) {}
    }

    private sealed class PendingControl {
        data object ShutterTrigger : PendingControl()
        data class RecordToggle(val start: Boolean) : PendingControl()
        data class SetIso(val isoLabel: String) : PendingControl()
        data class SetShutter(val speedLabel: String) : PendingControl()
        data class SetAperture(val apertureLabel: String) : PendingControl()
        data class SetWhiteBalance(val kelvin: Int) : PendingControl()
        data class SetExposureComp(val ev: Float) : PendingControl()
        data class SetFocusMode(val mode: SonyFocusMode) : PendingControl()
        data class SetFocusArea(val area: SonyFocusArea) : PendingControl()
        data class SetSaveDestination(val dest: SonySaveDestination) : PendingControl()
        data class TouchFocus(val normX: Float, val normY: Float, val triggerAf: Boolean) : PendingControl()
        data object AfOn : PendingControl()
        data object CancelFocus : PendingControl()
        data object PullTetherNow : PendingControl()
        data object RefreshProps : PendingControl()
    }

    private data class PropDescriptor(
        val code: Int,
        val dataType: Int,
        val writable: Boolean,
        val getSetByte: Int = 0,
        val isEnabledByte: Int = 1,
        val formFlag: Int = -1,
        val currentValue: Long,
        val enumValues: List<Long>,
        val rangeMin: Long? = null,
        val rangeMax: Long? = null,
    )

    private val propMap = mutableMapOf<Int, PropDescriptor>()
    private val controlQueue = ConcurrentLinkedQueue<PendingControl>()
    private val txId = AtomicInteger(1)

    // Reusable double-buffered decode bitmaps to avoid GC pauses
    private val decodePool = arrayOfNulls<Bitmap>(2)
    private var poolIdx = 0

    // Reusable USB I/O buffers (16 KB matches Android usbfs max URB size safely across chipsets)
    private val bulkReadChunk = ByteArray(16 * 1024)
    private val headerBytes = ByteArray(12)
    private val headerBuf = ByteBuffer.wrap(headerBytes).order(ByteOrder.LITTLE_ENDIAN)
    private val getObjectCmdBytes = ByteArray(16)
    private val getObjectCmdBuf = ByteBuffer.wrap(getObjectCmdBytes).order(ByteOrder.LITTLE_ENDIAN)

    @Volatile var tetherEnabled: Boolean = true
    @Volatile private var isV3Protocol: Boolean = true
    @Volatile private var sdiVersion: Int = 0
    @Volatile private var lastPropSyncDiag: String = ""
    @Volatile private var diagDeviceLine: String = "Chưa kết nối Sony USB"
    @Volatile private var diagHandshakeLine: String = "-"
    @Volatile private var diag9202Line: String = "-"
    @Volatile private var diag9202PropsLine: String = "-"
    @Volatile private var diag9202CtrlsLine: String = "-"
    @Volatile private var diag9209Line: String = "-"
    @Volatile private var diagParseLine: String = "-"
    @Volatile private var lastDiagnosticsReport: String = "Chưa kết nối Sony USB. Hãy cắm cáp OTG ở chế độ PC Remote."
    @Volatile private var sdiPropertyCodes: Set<Int> = emptySet()
    @Volatile private var sdiControlCodes: Set<Int> = emptySet()
    private val txRxLock = Any()
    private val setTxRxLog = ArrayDeque<String>()
    private val afTxRxLog = ArrayDeque<String>()
    private var lastStdFallbackMs: Long = 0L
    private var pendingShutterDrainUntilMs: Long = 0L

    fun getDiagnosticsReport(): String = lastDiagnosticsReport

    private fun recordSetTxRx(entry: String) {
        synchronized(txRxLock) {
            if (setTxRxLog.size >= 10) setTxRxLog.removeFirst()
            setTxRxLog.addLast(entry)
        }
    }

    private fun recordAfTxRx(entry: String) {
        synchronized(txRxLock) {
            if (afTxRxLog.size >= 6) afTxRxLog.removeFirst()
            afTxRxLog.addLast(entry)
        }
    }

    private fun toHex(data: ByteArray?, maxBytes: Int): String {
        if (data == null || data.isEmpty()) return "empty"
        val limit = min(data.size, maxBytes)
        val sb = StringBuilder(limit * 3)
        for (i in 0 until limit) {
            if (i > 0) sb.append(' ')
            sb.append(String.format("%02x", data[i].toInt() and 0xFF))
        }
        return sb.toString()
    }

    private fun parse9202ExtInfo(data: ByteArray) {
        val props = LinkedHashSet<Int>()
        val ctrls = LinkedHashSet<Int>()
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        if (buf.remaining() >= 6) {
            val ver = buf.short.toInt() and 0xFFFF
            val propCnt = buf.int
            if (propCnt in 0..512 && buf.remaining() >= propCnt * 2) {
                for (i in 0 until propCnt) {
                    props.add(buf.short.toInt() and 0xFFFF)
                }
            }
            if (buf.remaining() >= 4) {
                val ctrlCnt = buf.int
                if (ctrlCnt in 0..512 && buf.remaining() >= ctrlCnt * 2) {
                    for (i in 0 until ctrlCnt) {
                        ctrls.add(buf.short.toInt() and 0xFFFF)
                    }
                } else {
                    // Fallback: inspect remaining uint16 values if 9202 packs controls differently
                    buf.position(buf.position() - 4)
                    val remShorts = buf.remaining() / 2
                    for (i in 0 until remShorts.coerceAtMost(64)) {
                        ctrls.add(buf.short.toInt() and 0xFFFF)
                    }
                }
            }
            sdiPropertyCodes = props
            sdiControlCodes = ctrls
            diag9202PropsLine = "ver=$ver props(${props.size})=[${props.joinToString(",") { "0x${it.toString(16)}" }}]"
            diag9202CtrlsLine = "ctrls(${ctrls.size})=[${ctrls.joinToString(",") { "0x${it.toString(16)}" }}]"
        } else {
            sdiPropertyCodes = emptySet()
            sdiControlCodes = emptySet()
            diag9202PropsLine = "short(${data.size}B)"
            diag9202CtrlsLine = "-"
        }
    }

    private fun buildDiagnosticsReport(): String {
        val sb = StringBuilder(2048)
        sb.appendLine("=== SONY PTP DIAGNOSTICS ===")
        sb.appendLine("Device: $diagDeviceLine")
        sb.appendLine("Handshake: $diagHandshakeLine")
        sb.appendLine("0x9202: $diag9202Line")
        sb.appendLine("0x9202P: $diag9202PropsLine")
        sb.appendLine("0x9202C: $diag9202CtrlsLine")
        sb.appendLine("0x9209: $diag9209Line")
        sb.appendLine("Parser: $diagParseLine")
        sb.appendLine("--- Core Props (${propMap.size}/${KNOWN_PROPS.size}) ---")
        val ordered = listOf(
            PROP_EXPOSURE_PROGRAM to "ExpMode",
            PROP_WB_MODE to "WBMode",
            PROP_F_NUMBER to "Iris",
            PROP_FOCUS_MODE to "AFMode",
            PROP_EXPOSURE_BIAS to "EV",
            PROP_SONY_SHUTTER_SPEED to "Shutter",
            PROP_SONY_COLOR_TEMP to "WB_K",
            PROP_SONY_FOCUS_INDICATION to "AFLock",
            PROP_SONY_OBJECT_IN_MEMORY to "ObjMem",
            PROP_SONY_ISO to "ISO",
            PROP_SONY_SAVE_DESTINATION to "SaveDst",
            PROP_SONY_FOCUS_AREA to "AFArea",
            PROP_SONY_FOCUS_POSITION to "AFPos",
        )
        for ((code, label) in ordered) {
            val d = propMap[code]
            if (d == null) {
                sb.appendLine("0x${code.toString(16)} $label: MISSING")
            } else {
                val maxShow = if (code == PROP_SONY_FOCUS_AREA || code == PROP_EXPOSURE_PROGRAM) d.enumValues.size else 5
                val sampleEnums = d.enumValues.take(maxShow).joinToString(",") { "0x${it.toString(16)}" }
                val rangeStr = if (d.rangeMin != null && d.rangeMax != null) " rng=[0x${d.rangeMin.toString(16)}..0x${d.rangeMax.toString(16)}]" else ""
                sb.appendLine(
                    "0x${code.toString(16)} $label: dt=0x${d.dataType.toString(16)} ff=${d.formFlag} " +
                        "gs=${d.getSetByte}/en=${d.isEnabledByte} cur=0x${d.currentValue.toString(16)}$rangeStr " +
                        "enum(${d.enumValues.size})=[$sampleEnums]"
                )
            }
        }
        val (setSnap, afSnap) = synchronized(txRxLock) { setTxRxLog.toList() to afTxRxLog.toList() }
        sb.appendLine("--- Last SET TX/RX (${setSnap.size}) ---")
        if (setSnap.isEmpty()) {
            sb.appendLine("(chưa chỉnh thông số)")
        } else {
            setSnap.forEach { sb.appendLine(it) }
        }
        sb.appendLine("--- Last AF TX/RX (${afSnap.size}) ---")
        if (afSnap.isEmpty()) {
            sb.appendLine("(chưa chạm lấy nét)")
        } else {
            afSnap.forEach { sb.appendLine(it) }
        }
        val report = sb.toString().trimEnd()
        lastDiagnosticsReport = report
        return report
    }

    private fun emitDiagnostics(listener: Listener) {
        listener.onDiagnosticsUpdated(buildDiagnosticsReport())
    }

    fun queueShutter() { controlQueue.offer(PendingControl.ShutterTrigger) }
    fun queueRecord(start: Boolean) { controlQueue.offer(PendingControl.RecordToggle(start)) }
    fun queueIso(isoLabel: String) { controlQueue.offer(PendingControl.SetIso(isoLabel)) }
    fun queueShutterSpeed(speedLabel: String) { controlQueue.offer(PendingControl.SetShutter(speedLabel)) }
    fun queueAperture(apertureLabel: String) { controlQueue.offer(PendingControl.SetAperture(apertureLabel)) }
    fun queueWhiteBalance(kelvin: Int) { controlQueue.offer(PendingControl.SetWhiteBalance(kelvin)) }
    fun queueExposureComp(ev: Float) { controlQueue.offer(PendingControl.SetExposureComp(ev)) }
    fun queueFocusMode(mode: SonyFocusMode) { controlQueue.offer(PendingControl.SetFocusMode(mode)) }
    fun queueFocusArea(area: SonyFocusArea) { controlQueue.offer(PendingControl.SetFocusArea(area)) }
    fun queueSaveDestination(dest: SonySaveDestination) { controlQueue.offer(PendingControl.SetSaveDestination(dest)) }
    fun queueTouchFocus(normX: Float, normY: Float, triggerAf: Boolean = true) {
        controlQueue.offer(PendingControl.TouchFocus(normX.coerceIn(0f, 1f), normY.coerceIn(0f, 1f), triggerAf))
    }
    fun queueAfOn() { controlQueue.offer(PendingControl.AfOn) }
    fun queueCancelFocus() { controlQueue.offer(PendingControl.CancelFocus) }
    fun queuePullTetherNow() { controlQueue.offer(PendingControl.PullTetherNow) }
    fun queueRefreshProps() { controlQueue.offer(PendingControl.RefreshProps) }

    suspend fun streamLoop(
        device: UsbDevice,
        stability: StabilitySettings,
        tetherTempDir: File? = null,
        listener: Listener,
    ) = withContext(Dispatchers.IO) {
        var attempt = 0
        var dropped = 0L
        var lastFrameTs = 0L
        var lastDeltaMs = 0L
        var windowStart = System.currentTimeMillis()
        var windowFrames = 0
        var windowBytes = 0L
        var smoothedFps = 0f
        var lastPropSyncMs = 0L
        var rawPayload = ByteArray(256 * 1024)

        while (currentCoroutineContext().isActive) {
            var connection: UsbDeviceConnection? = null
            var ptpInterface: UsbInterface? = null
            try {
                if (!usbManager.hasPermission(device)) {
                    listener.onStatus(
                        ConnectionStatus.FAILED,
                        "Chưa có quyền truy cập USB cho ${device.productName ?: "Sony"}. Hãy bấm Cấp quyền USB.",
                        attempt,
                    )
                    return@withContext
                }

                val endpoints = findPtpInterface(device)
                if (endpoints == null) {
                    listener.onStatus(
                        ConnectionStatus.FAILED,
                        "Không tìm thấy giao diện PTP/Still Image (Class 6). Trên Sony hãy đổi USB Connection → PC Remote.",
                        attempt,
                    )
                    return@withContext
                }

                ptpInterface = endpoints.intf
                val epIn = endpoints.epIn
                val epOut = endpoints.epOut
                val conn = usbManager.openDevice(device)
                    ?: throw IllegalStateException("Không thể mở UsbDeviceConnection")
                connection = conn

                if (!conn.claimInterface(ptpInterface, true)) {
                    throw IllegalStateException("Không thể claim giao diện PTP (máy đang bị app khác chiếm USB)")
                }

                val timeoutMs = stability.frameTimeoutMs.coerceIn(1500, 5000)
                txId.set(1)
                propMap.clear()
                sdiPropertyCodes = emptySet()
                sdiControlCodes = emptySet()
                synchronized(txRxLock) {
                    setTxRxLog.clear()
                    afTxRxLog.clear()
                }
                diagDeviceLine = "${device.productName ?: "Sony"} (VID=0x${device.vendorId.toString(16)} PID=0x${device.productId.toString(16)})"
                listener.onStatus(ConnectionStatus.CONNECTING, "Đang bắt tay Sony PTP (${device.productName ?: "Alpha"})...", attempt)

                drainInEndpoint(conn, epIn)

                val openResp = sendCommand(conn, epOut, epIn, OP_OPEN_SESSION, intArrayOf(1), timeoutMs)
                var finalOpenResp = openResp
                if (openResp != RESP_OK && openResp != RESP_SESSION_ALREADY_OPEN) {
                    sendCommand(conn, epOut, epIn, OP_CLOSE_SESSION, EMPTY_PARAMS, timeoutMs)
                    val retry = sendCommand(conn, epOut, epIn, OP_OPEN_SESSION, intArrayOf(1), timeoutMs)
                    finalOpenResp = retry
                    if (retry != RESP_OK && retry != RESP_SESSION_ALREADY_OPEN) {
                        diagHandshakeLine = "Open=0x${finalOpenResp.toString(16)} (FAIL)"
                        emitDiagnostics(listener)
                        throw IllegalStateException("OpenSession lỗi 0x${retry.toString(16)}")
                    }
                }

                val c1 = sendCommand(conn, epOut, epIn, OP_SONY_SDIO_CONNECT, intArrayOf(1, 0, 0), timeoutMs)
                if (c1 != RESP_OK) {
                    diagHandshakeLine = "Open=0x${finalOpenResp.toString(16)} C1=0x${c1.toString(16)}"
                    emitDiagnostics(listener)
                    throw IllegalStateException("Sony SDIO_Connect(1) lỗi 0x${c1.toString(16)}. Hãy bật 'PC Remote' trên Sony.")
                }
                val c2 = sendCommand(conn, epOut, epIn, OP_SONY_SDIO_CONNECT, intArrayOf(2, 0, 0), timeoutMs)
                val (info3Code, info3Data) = sendCommandReadData(conn, epOut, epIn, OP_SONY_SDIO_GET_EXT_DEVICE_INFO, intArrayOf(0x012C), timeoutMs)
                if (info3Code == RESP_OK && info3Data != null && info3Data.size >= 2) {
                    val ver = ByteBuffer.wrap(info3Data, 0, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
                    sdiVersion = ver
                    isV3Protocol = ver >= 300
                    parse9202ExtInfo(info3Data)
                    diag9202Line = "p=0x12c code=0x${info3Code.toString(16)} len=${info3Data.size} ver=$ver hex=[${toHex(info3Data, 16)}]"
                } else {
                    val (info2Code, info2Data) = sendCommandReadData(conn, epOut, epIn, OP_SONY_SDIO_GET_EXT_DEVICE_INFO, intArrayOf(0x00C8), timeoutMs)
                    if (info2Code == RESP_OK && info2Data != null && info2Data.size >= 2) {
                        val ver = ByteBuffer.wrap(info2Data, 0, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
                        sdiVersion = ver
                        isV3Protocol = ver >= 300
                        parse9202ExtInfo(info2Data)
                        diag9202Line = "p=0xc8 code=0x${info2Code.toString(16)} len=${info2Data.size} ver=$ver hex=[${toHex(info2Data, 16)}]"
                    } else {
                        sdiVersion = 0
                        isV3Protocol = false
                        diag9202Line = "0x12c=0x${info3Code.toString(16)} 0xc8=0x${info2Code.toString(16)}"
                        diag9202PropsLine = "-"
                        diag9202CtrlsLine = "-"
                    }
                }
                val c3 = sendCommand(conn, epOut, epIn, OP_SONY_SDIO_CONNECT, intArrayOf(3, 0, 0), timeoutMs)
                diagHandshakeLine = "Open=0x${finalOpenResp.toString(16)} C1=0x${c1.toString(16)} C2=0x${c2.toString(16)} C3=0x${c3.toString(16)} sdi=$sdiVersion"

                delay(180L)
                // Read & parse real Sony device properties right after handshake!
                refreshAndParseProperties(conn, epOut, epIn, timeoutMs, listener)
                emitDiagnostics(listener)
                lastPropSyncMs = System.currentTimeMillis()
                // Drain any captured photo already waiting in Sony RAM buffer so camera never stalls
                if (tetherEnabled && tetherTempDir != null && isObjectPendingInMemory()) {
                    drainPendingTetheredObjects(conn, epOut, epIn, tetherTempDir, maxOf(timeoutMs, 6000), listener, SONY_CAPTURE_OBJECT_HANDLE)
                }

                val verLabel = if (sdiVersion > 0) "v$sdiVersion" else if (isV3Protocol) "v3" else "v2"
                val statusMsg = if (propMap.isNotEmpty()) {
                    "Đã kết nối Sony PTP ($verLabel • ${propMap.size} thông số)"
                } else {
                    "Đã kết nối Sony PTP ($verLabel • 0 thông số [$lastPropSyncDiag])"
                }
                listener.onStatus(
                    ConnectionStatus.CONNECTED,
                    statusMsg,
                    attempt,
                )
                attempt = 0

                var consecutiveBusy = 0
                var consecutiveEmpty = 0
                var loopTick = 0
                val lvParams = intArrayOf(SONY_LIVE_VIEW_HANDLE)

                while (currentCoroutineContext().isActive) {
                    loopTick++
                    // Process queued user commands safely between frames (coalesce rapid TouchFocus taps to stop lag)
                    var cmd = controlQueue.poll()
                    var didControl = false
                    var latestTouchFocus: PendingControl.TouchFocus? = null
                    while (cmd != null) {
                        if (cmd is PendingControl.TouchFocus) {
                            latestTouchFocus = cmd
                        } else {
                            handleControlCommand(conn, epOut, epIn, cmd, timeoutMs, tetherTempDir, listener)
                            didControl = true
                        }
                        cmd = controlQueue.poll()
                    }
                    if (latestTouchFocus != null) {
                        handleControlCommand(conn, epOut, epIn, latestTouchFocus, timeoutMs, tetherTempDir, listener)
                        didControl = true
                    }
                    // Periodically re-sync real camera values (faster after shutter / every 900ms for prompt tether detection)
                    val nowSync = System.currentTimeMillis()
                    val fastTetherPoll = tetherEnabled && nowSync < pendingShutterDrainUntilMs
                    if (didControl || fastTetherPoll || nowSync - lastPropSyncMs > 900L) {
                        refreshAndParseProperties(conn, epOut, epIn, timeoutMs, listener)
                        if (didControl) emitDiagnostics(listener)
                        lastPropSyncMs = nowSync
                        if (tetherTempDir != null && (tetherEnabled || fastTetherPoll) && isObjectPendingInMemory()) {
                            drainPendingTetheredObjects(
                                conn, epOut, epIn, tetherTempDir,
                                maxOf(timeoutMs, 6000), listener, SONY_CAPTURE_OBJECT_HANDLE,
                            )
                        }
                    }

                    // Detect pending tethered photos strictly via PROP_SONY_OBJECT_IN_MEMORY (0xD215)
                    // (avoid bulkTransfer() on USB interrupt endpoint which stalls Qualcomm/MediaTek host drivers).

                    val reqStart = System.currentTimeMillis()
                    val (code, payloadLen, payloadBuf) = sendGetObjectFast(
                        conn = conn,
                        epOut = epOut,
                        epIn = epIn,
                        params = lvParams,
                        targetBuf = rawPayload,
                        timeoutMs = timeoutMs,
                    )
                    rawPayload = payloadBuf

                    if (code == RESP_DEVICE_BUSY || code == RESP_ACCESS_DENIED) {
                        consecutiveBusy++
                        delay(if (consecutiveBusy < 12) 6L else 25L)
                        if (consecutiveBusy > 150) {
                            throw IllegalStateException("Sony liên tục báo Busy — kiểm tra màn hình máy ảnh")
                        }
                        continue
                    }
                    if (code != RESP_OK) {
                        sendCommand(conn, epOut, epIn, OP_GET_OBJECT_INFO, lvParams, timeoutMs)
                        delay(15L)
                        consecutiveEmpty++
                        if (consecutiveEmpty > 40) {
                            throw IllegalStateException("GetObject LiveView lỗi 0x${code.toString(16)}")
                        }
                        continue
                    }
                    consecutiveBusy = 0

                    val slice = locateJpegRange(rawPayload, payloadLen)
                    if (slice == null) {
                        consecutiveEmpty++
                        dropped++
                        if (consecutiveEmpty > 60) {
                            throw IllegalStateException("Máy ảnh trả về dữ liệu Live View rỗng")
                        }
                        continue
                    }
                    consecutiveEmpty = 0

                    val bmp = decodeJpegPooled(rawPayload, slice.first, slice.second, stability.lowLatencyMode)
                    if (bmp != null) {
                        val now = System.currentTimeMillis()
                        val rtt = (now - reqStart).coerceAtLeast(1L)
                        val delta = if (lastFrameTs > 0) now - lastFrameTs else rtt
                        val jitter = if (lastDeltaMs > 0) abs(delta - lastDeltaMs) else 0L
                        lastDeltaMs = delta
                        lastFrameTs = now
                        windowFrames++
                        windowBytes += slice.second
                        val elapsed = now - windowStart
                        val kbps = if (elapsed >= 500) {
                            smoothedFps = (windowFrames * 1000f) / elapsed
                            val rate = ((windowBytes * 8L) / elapsed).toInt()
                            windowStart = now
                            windowFrames = 0
                            windowBytes = 0L
                            rate
                        } else {
                            ((slice.second * 8L) / delta.coerceAtLeast(1L)).toInt()
                        }
                        listener.onFrame(StreamFrameEvent(bmp, rtt, jitter, smoothedFps, kbps, dropped))
                    } else {
                        dropped++
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                if (!currentCoroutineContext().isActive) break
                val msg = e.localizedMessage?.take(100) ?: "Lỗi giao tiếp USB PTP"
                if (!stability.autoReconnect) {
                    listener.onStatus(ConnectionStatus.FAILED, msg, attempt)
                    break
                }
                attempt++
                dropped++
                val backoff = min(350L * (1L shl min(attempt - 1, 3)), stability.maxReconnectDelayMs.toLong())
                listener.onStatus(
                    ConnectionStatus.RECONNECTING,
                    "USB Sony gián đoạn ($msg). Thử lại #$attempt...",
                    attempt,
                )
                delay(backoff)
            } finally {
                val activeConn = connection
                val activeIntf = ptpInterface
                if (activeConn != null && activeIntf != null) {
                    val endpoints = runCatching { findPtpInterface(device) }.getOrNull()
                    if (endpoints != null) {
                        runCatching {
                            sendCommand(activeConn, endpoints.epOut, endpoints.epIn, OP_CLOSE_SESSION, EMPTY_PARAMS, 300)
                        }
                    }
                }
                runCatching { activeIntf?.let { activeConn?.releaseInterface(it) } }
                runCatching { activeConn?.close() }
            }
        }
    }

    private fun handleControlCommand(
        conn: UsbDeviceConnection,
        epOut: UsbEndpoint,
        epIn: UsbEndpoint,
        cmd: PendingControl,
        timeoutMs: Int,
        tetherTempDir: File?,
        listener: Listener,
    ) {
        try {
            when (cmd) {
                PendingControl.RefreshProps -> return
                PendingControl.PullTetherNow -> {
                    if (tetherTempDir != null) {
                        val pulled = drainPendingTetheredObjects(
                            conn, epOut, epIn, tetherTempDir,
                            maxOf(timeoutMs, 6000), listener, SONY_CAPTURE_OBJECT_HANDLE,
                        )
                        if (pulled == 0) {
                            listener.onControlResult(true, "Không có ảnh đang chờ trong bộ nhớ máy ảnh")
                        }
                    }
                }
                PendingControl.ShutterTrigger -> {
                    val r1 = sendPropTyped(conn, epOut, epIn, OP_SONY_SDIO_CONTROL_DEVICE, PROP_SONY_SHUTTER_HALF, 0x0002L, DT_UINT16, timeoutMs)
                    Thread.sleep(100)
                    val r2 = sendPropTyped(conn, epOut, epIn, OP_SONY_SDIO_CONTROL_DEVICE, PROP_SONY_SHUTTER_FULL, 0x0002L, DT_UINT16, timeoutMs)
                    Thread.sleep(70)
                    sendPropTyped(conn, epOut, epIn, OP_SONY_SDIO_CONTROL_DEVICE, PROP_SONY_SHUTTER_FULL, 0x0001L, DT_UINT16, timeoutMs)
                    sendPropTyped(conn, epOut, epIn, OP_SONY_SDIO_CONTROL_DEVICE, PROP_SONY_SHUTTER_HALF, 0x0001L, DT_UINT16, timeoutMs)
                    pendingShutterDrainUntilMs = System.currentTimeMillis() + 6500L
                    reportResult(listener, r1 == RESP_OK || r2 == RESP_OK, "Đã chụp Sony USB (đang chờ ảnh tether...)", "Lỗi chụp", maxOf(r1, r2))
                }
                is PendingControl.RecordToggle -> {
                    val r = sendPropTyped(conn, epOut, epIn, OP_SONY_SDIO_CONTROL_DEVICE, PROP_SONY_MOVIE_REC, 0x0002L, DT_UINT16, timeoutMs)
                    Thread.sleep(80)
                    sendPropTyped(conn, epOut, epIn, OP_SONY_SDIO_CONTROL_DEVICE, PROP_SONY_MOVIE_REC, 0x0001L, DT_UINT16, timeoutMs)
                    reportResult(
                        listener,
                        r == RESP_OK,
                        if (cmd.start) "Sony USB: Đang quay" else "Sony USB: Đã dừng quay",
                        "Lỗi nút REC",
                        r,
                    )
                }
                is PendingControl.SetIso -> {
                    val target = if (cmd.isoLabel.equals("AUTO", ignoreCase = true)) {
                        0x00FFFFFFL
                    } else {
                        (cmd.isoLabel.toLongOrNull() ?: return)
                    }
                    val desc = propMap[PROP_SONY_ISO]
                    val exactVal = pickNearestEnum(desc, target)
                    val dt = desc?.dataType ?: DT_UINT32
                    val r = writeSonyPropertySmart(conn, epOut, epIn, PROP_SONY_ISO, exactVal, dt, timeoutMs)
                    reportResult(listener, r == RESP_OK, "ISO → ${formatIso(exactVal)}", "Lỗi ISO (0x${PROP_SONY_ISO.toString(16)})", r, PROP_SONY_ISO)
                }
                is PendingControl.SetShutter -> {
                    val encoded = encodeShutter(cmd.speedLabel) ?: return
                    val desc = propMap[PROP_SONY_SHUTTER_SPEED]
                    val exactVal = pickNearestShutter(desc, encoded)
                    val dt = desc?.dataType ?: DT_UINT32
                    val r = writeSonyPropertySmart(conn, epOut, epIn, PROP_SONY_SHUTTER_SPEED, exactVal, dt, timeoutMs)
                    reportResult(listener, r == RESP_OK, "Shutter → ${formatShutter(exactVal)}", "Lỗi Shutter (0x${PROP_SONY_SHUTTER_SPEED.toString(16)})", r, PROP_SONY_SHUTTER_SPEED)
                }
                is PendingControl.SetAperture -> {
                    val raw = cmd.apertureLabel.removePrefix("f/").removePrefix("F/").toFloatOrNull() ?: return
                    val target = (raw * 100f).roundToInt().toLong()
                    val desc = propMap[PROP_F_NUMBER]
                    val exactVal = pickNearestEnum(desc, target)
                    val dt = desc?.dataType ?: DT_UINT16
                    val r = writeSonyPropertySmart(conn, epOut, epIn, PROP_F_NUMBER, exactVal, dt, timeoutMs)
                    reportResult(listener, r == RESP_OK, "Iris → ${formatAperture(exactVal)}", "Lỗi Iris (0x${PROP_F_NUMBER.toString(16)})", r, PROP_F_NUMBER)
                }
                is PendingControl.SetWhiteBalance -> {
                    // CRITICAL SONY FIX: Switch WB Mode (0x5005) to Color Temperature (0x8012) first!
                    val wbDesc = propMap[PROP_WB_MODE]
                    val wbDt = wbDesc?.dataType ?: DT_UINT16
                    if (wbDesc == null || wbDesc.currentValue != WB_COLOR_TEMP_MODE) {
                        writeSonyPropertySmart(conn, epOut, epIn, PROP_WB_MODE, WB_COLOR_TEMP_MODE, wbDt, timeoutMs)
                        Thread.sleep(45)
                    }
                    val desc = propMap[PROP_SONY_COLOR_TEMP]
                    val dt = desc?.dataType ?: DT_UINT16
                    val requested = cmd.kelvin.toLong()
                    val clamped = if (desc?.enumValues.isNullOrEmpty() && desc?.rangeMin != null && desc.rangeMax != null && desc.rangeMin <= desc.rangeMax) {
                        requested.coerceIn(desc.rangeMin, desc.rangeMax)
                    } else {
                        pickNearestEnum(desc, requested)
                    }
                    val r = writeSonyPropertySmart(conn, epOut, epIn, PROP_SONY_COLOR_TEMP, clamped, dt, timeoutMs)
                    reportResult(listener, r == RESP_OK, "WB → ${clamped}K", "Lỗi WB (0x${PROP_SONY_COLOR_TEMP.toString(16)})", r, PROP_SONY_COLOR_TEMP)
                }
                is PendingControl.SetExposureComp -> {
                    val target = (cmd.ev * 1000f).roundToInt().toLong()
                    val desc = propMap[PROP_EXPOSURE_BIAS]
                    val exact = pickNearestEnum(desc, target)
                    val dt = desc?.dataType ?: DT_INT16
                    val r = writeSonyPropertySmart(conn, epOut, epIn, PROP_EXPOSURE_BIAS, exact, dt, timeoutMs)
                    reportResult(listener, r == RESP_OK, "EV → ${formatEv(exact)}", "Lỗi EV (0x${PROP_EXPOSURE_BIAS.toString(16)})", r, PROP_EXPOSURE_BIAS)
                }
                is PendingControl.SetFocusMode -> {
                    val desc = propMap[PROP_FOCUS_MODE]
                    val dt = desc?.dataType ?: DT_UINT16
                    val r = writeSonyPropertySmart(conn, epOut, epIn, PROP_FOCUS_MODE, cmd.mode.ptpCode.toLong(), dt, timeoutMs)
                    reportResult(listener, r == RESP_OK, "Chế độ nét → ${cmd.mode.label}", "Lỗi Focus Mode (0x${PROP_FOCUS_MODE.toString(16)})", r, PROP_FOCUS_MODE)
                }
                is PendingControl.SetFocusArea -> {
                    val desc = propMap[PROP_SONY_FOCUS_AREA]
                    val dt = desc?.dataType ?: DT_UINT16
                    val code = resolveFocusAreaCode(cmd.area)
                    val r = writeSonyPropertySmart(conn, epOut, epIn, PROP_SONY_FOCUS_AREA, code, dt, timeoutMs)
                    reportResult(listener, r == RESP_OK, "Vùng nét → ${cmd.area.shortLabel}", "Lỗi vùng nét (0x${PROP_SONY_FOCUS_AREA.toString(16)})", r, PROP_SONY_FOCUS_AREA)
                }
                is PendingControl.SetSaveDestination -> {
                    val desc = propMap[PROP_SONY_SAVE_DESTINATION]
                    val targetCode = cmd.dest.ptpCode.toLong()
                    if (desc != null && desc.enumValues.isNotEmpty() && targetCode !in desc.enumValues) {
                        val avail = desc.enumValues.joinToString("/") { "0x${it.toString(16)}" }
                        recordSetTxRx("SKIP 0xd222 v=0x${targetCode.toString(16)} not in [$avail]")
                        listener.onControlResult(
                            true,
                            "Máy ảnh ở PC Remote chỉ hỗ trợ lưu ($avail) — đã tắt tự tải về ĐT",
                        )
                        return
                    }
                    val dt = desc?.dataType ?: DT_UINT16
                    val r = writeSonyPropertySmart(conn, epOut, epIn, PROP_SONY_SAVE_DESTINATION, targetCode, dt, timeoutMs)
                    reportResult(
                        listener,
                        r == RESP_OK,
                        "Nơi lưu ảnh → ${cmd.dest.label}",
                        "Lỗi nơi lưu (0x${PROP_SONY_SAVE_DESTINATION.toString(16)})",
                        r,
                        PROP_SONY_SAVE_DESTINATION,
                    )
                }
                is PendingControl.TouchFocus -> {
                    val cmdTimeout = min(timeoutMs, 1000)
                    listener.onFocusLockChanged(isLocking = true, locked = false)

                    val fmCur = propMap[PROP_FOCUS_MODE]?.currentValue
                    if (fmCur == SonyFocusMode.MF.ptpCode.toLong()) {
                        listener.onFocusLockChanged(isLocking = false, locked = false)
                        listener.onControlResult(false, "Đang ở chế độ MF — hãy chuyển sang AF-S / AF-C để chạm nét")
                        return
                    }

                    val areaDesc = propMap[PROP_SONY_FOCUS_AREA]
                    val areaDt = areaDesc?.dataType ?: DT_UINT16
                    val curArea = areaDesc?.currentValue
                    val nonMovableAreas = setOf(
                        SonyFocusArea.WIDE.ptpCode.toLong(),
                        SonyFocusArea.WIDE.legacyPtpCode.toLong(),
                        SonyFocusArea.CENTER.ptpCode.toLong(),
                        SonyFocusArea.CENTER.legacyPtpCode.toLong(),
                        SonyFocusArea.TRACKING_WIDE.ptpCode.toLong(),
                        SonyFocusArea.TRACKING_WIDE.legacyPtpCode.toLong(),
                        SonyFocusArea.TRACKING_CENTER.ptpCode.toLong(),
                        SonyFocusArea.TRACKING_CENTER.legacyPtpCode.toLong(),
                    )
                    if (curArea == null || curArea in nonMovableAreas) {
                        val candidateAreas = listOf(
                            SonyFocusArea.SPOT_M,
                            SonyFocusArea.SPOT_S,
                            SonyFocusArea.SPOT_L,
                            SonyFocusArea.EXPAND_SPOT,
                            SonyFocusArea.TRACKING_SPOT_S,
                            SonyFocusArea.TRACKING_SPOT,
                        )
                        val allowedEnums = areaDesc?.enumValues
                        val chosenArea = candidateAreas.firstOrNull { a ->
                            allowedEnums != null && (a.ptpCode.toLong() in allowedEnums || a.legacyPtpCode.toLong() in allowedEnums)
                        } ?: SonyFocusArea.SPOT_M
                        val spotCode = resolveFocusAreaCode(chosenArea)
                        val ar = writeSonyPropertySmart(conn, epOut, epIn, PROP_SONY_FOCUS_AREA, spotCode, areaDt, cmdTimeout)
                        if (ar == RESP_OK) Thread.sleep(70)
                    }

                    val posDesc = propMap[PROP_SONY_FOCUS_POSITION]
                    val posDt = posDesc?.dataType ?: DT_UINT32
                    val maxX = posDesc?.rangeMax?.let { ((it shr 16) and 0xFFFFL).toInt() }
                        ?.takeIf { it in 100..2000 } ?: 639
                    val maxY = posDesc?.rangeMax?.let { (it and 0xFFFFL).toInt() }
                        ?.takeIf { it in 100..2000 } ?: 479
                    val xSony = (cmd.normX * maxX).roundToInt().coerceIn(0, maxX)
                    val ySony = (cmd.normY * maxY).roundToInt().coerceIn(0, maxY)
                    val packedPos = ((xSony shl 16) or (ySony and 0xFFFF)).toLong()
                    val posPayload = encodeTypedValue(packedPos, posDt)

                    val afOpFirst = if (PROP_SONY_FOCUS_POSITION in sdiControlCodes && PROP_SONY_FOCUS_POSITION !in sdiPropertyCodes) {
                        OP_SONY_SDIO_CONTROL_DEVICE
                    } else {
                        OP_SONY_SET_EXT_DEVICE_PROP_VALUE
                    }
                    val afOpAlt = if (afOpFirst == OP_SONY_SDIO_CONTROL_DEVICE) {
                        OP_SONY_SET_EXT_DEVICE_PROP_VALUE
                    } else {
                        OP_SONY_SDIO_CONTROL_DEVICE
                    }

                    // Send single canonical 1-param command (NEVER spam 2-param/0x1016 which stalls A7 III USB!).
                    var r = sendCommandWithData(conn, epOut, epIn, afOpFirst, intArrayOf(PROP_SONY_FOCUS_POSITION), posPayload, cmdTimeout)
                    recordAfTxRx("AF 0x${afOpFirst.toString(16)}(0xd2dc) dt=0x${posDt.toString(16)} ($xSony,$ySony)->0x${r.toString(16)}")
                    if (r == RESP_OPERATION_NOT_SUPPORTED || r == RESP_PARAMETER_NOT_SUPPORTED) {
                        val r2 = sendCommandWithData(conn, epOut, epIn, afOpAlt, intArrayOf(PROP_SONY_FOCUS_POSITION), posPayload, cmdTimeout)
                        recordAfTxRx("AF 0x${afOpAlt.toString(16)}(0xd2dc) dt=0x${posDt.toString(16)} ($xSony,$ySony)->0x${r2.toString(16)}")
                        if (r2 == RESP_OK) r = r2
                    }

                    // Trigger S1 half-press AF cleanly WITHOUT mid-AF 0x1014 query (avoids stalling A7 III USB)
                    var focusLocked = (r == RESP_OK)
                    if (r == RESP_OK && cmd.triggerAf) {
                        Thread.sleep(35)
                        val afResp = sendPropTyped(conn, epOut, epIn, OP_SONY_SDIO_CONTROL_DEVICE, PROP_SONY_SHUTTER_HALF, 0x0002L, DT_UINT16, cmdTimeout)
                        recordAfTxRx("AF S1_DN->0x${afResp.toString(16)}")
                        Thread.sleep(160)
                        sendPropTyped(conn, epOut, epIn, OP_SONY_SDIO_CONTROL_DEVICE, PROP_SONY_SHUTTER_HALF, 0x0001L, DT_UINT16, cmdTimeout)
                        val indVal = propMap[PROP_SONY_FOCUS_INDICATION]?.currentValue
                        if (indVal != null) focusLocked = (indVal == 2L || afResp == RESP_OK)
                    }
                    listener.onFocusLockChanged(isLocking = false, locked = focusLocked)
                    reportResult(
                        listener,
                        r == RESP_OK,
                        if (focusLocked) "Đã đặt & lấy nét ($xSony,$ySony)" else "Đã đặt điểm nét ($xSony,$ySony)",
                        "Lỗi chạm nét (0x${PROP_SONY_FOCUS_POSITION.toString(16)})",
                        r,
                    )
                }
                PendingControl.AfOn -> {
                    val cmdTimeout = min(timeoutMs, 1000)
                    listener.onFocusLockChanged(isLocking = true, locked = false)
                    val r = sendPropTyped(conn, epOut, epIn, OP_SONY_SDIO_CONTROL_DEVICE, PROP_SONY_SHUTTER_HALF, 0x0002L, DT_UINT16, cmdTimeout)
                    recordAfTxRx("AF-ON S1_DN->0x${r.toString(16)}")
                    Thread.sleep(180)
                    sendPropTyped(conn, epOut, epIn, OP_SONY_SDIO_CONTROL_DEVICE, PROP_SONY_SHUTTER_HALF, 0x0001L, DT_UINT16, cmdTimeout)
                    listener.onFocusLockChanged(isLocking = false, locked = r == RESP_OK)
                    reportResult(listener, r == RESP_OK, "AF-ON: Đã gửi lệnh nét", "Lỗi AF-ON", r)
                }
                PendingControl.CancelFocus -> {
                    val cmdTimeout = min(timeoutMs, 1000)
                    val r = sendPropTyped(conn, epOut, epIn, OP_SONY_SDIO_CONTROL_DEVICE, PROP_SONY_FOCUS_HOLD, 0x0001L, DT_UINT16, cmdTimeout)
                    sendPropTyped(conn, epOut, epIn, OP_SONY_SDIO_CONTROL_DEVICE, PROP_SONY_SHUTTER_HALF, 0x0001L, DT_UINT16, cmdTimeout)
                    listener.onFocusLockChanged(isLocking = false, locked = false)
                    reportResult(listener, r == RESP_OK, "Đã reset điểm nét về giữa", "Không thể hủy bám nét", r)
                }
            }
        } catch (e: Throwable) {
            recordSetTxRx("ERR ${cmd::class.simpleName}: ${e.localizedMessage?.take(48) ?: "io"}")
            runCatching { drainInEndpoint(conn, epIn) }
            listener.onFocusLockChanged(isLocking = false, locked = false)
            listener.onControlResult(false, "Lỗi USB: ${e.localizedMessage?.take(50) ?: "timeout"}")
        }
    }

    private fun writeSonyPropertySmart(
        conn: UsbDeviceConnection,
        epOut: UsbEndpoint,
        epIn: UsbEndpoint,
        propCode: Int,
        value: Long,
        dataType: Int,
        timeoutMs: Int,
    ): Int {
        val cmdTimeout = min(timeoutMs, 1200)
        val payload = encodeTypedValue(value, dataType)
        val enTag = propMap[propCode]?.let { "gs=${it.getSetByte}/en=${it.isEnabledByte}" } ?: "nodesc"
        val primaryOp = if (propCode in sdiControlCodes && propCode !in sdiPropertyCodes) {
            OP_SONY_SDIO_CONTROL_DEVICE
        } else {
            OP_SONY_SET_EXT_DEVICE_PROP_VALUE
        }
        val altOp = if (primaryOp == OP_SONY_SDIO_CONTROL_DEVICE) {
            OP_SONY_SET_EXT_DEVICE_PROP_VALUE
        } else {
            OP_SONY_SDIO_CONTROL_DEVICE
        }

        // 1) Primary Sony SDIO setter (1-param [propCode]) — safe across Sony A7 III (v2) & newer v3 bodies
        val r1 = sendCommandWithData(conn, epOut, epIn, primaryOp, intArrayOf(propCode), payload, cmdTimeout)
        recordSetTxRx("SET 0x${propCode.toString(16)} 0x${primaryOp.toString(16)} [$enTag] len=${payload.size} v=0x${value.toString(16)}->0x${r1.toString(16)}")
        if (r1 == RESP_OK) return r1

        // 2) Only try ONE safe fallback when opcode/param format itself isn't accepted.
        //    Do NOT spam 2-param/0x1016 on SDIO v2 (Sony A7 III), which stalls USB bulk pipe.
        if (r1 == RESP_OPERATION_NOT_SUPPORTED || r1 == RESP_PARAMETER_NOT_SUPPORTED) {
            if (isV3Protocol && primaryOp == OP_SONY_SET_EXT_DEVICE_PROP_VALUE) {
                val r2 = sendCommandWithData(conn, epOut, epIn, OP_SONY_SET_EXT_DEVICE_PROP_VALUE, intArrayOf(propCode, 0), payload, cmdTimeout)
                recordSetTxRx("SET 0x${propCode.toString(16)} 0x9205(p,0) len=${payload.size} v=0x${value.toString(16)}->0x${r2.toString(16)}")
                if (r2 == RESP_OK) return r2
            } else {
                val r2 = sendCommandWithData(conn, epOut, epIn, altOp, intArrayOf(propCode), payload, cmdTimeout)
                recordSetTxRx("SET 0x${propCode.toString(16)} 0x${altOp.toString(16)} len=${payload.size} v=0x${value.toString(16)}->0x${r2.toString(16)}")
                if (r2 == RESP_OK) return r2
            }
        }
        return r1
    }

    private fun encodeTypedValue(value: Long, dataType: Int): ByteArray = when (dataType) {
        DT_UINT8, DT_INT8 -> byteArrayOf((value and 0xFF).toByte())
        DT_UINT16, DT_INT16 -> ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(value.toShort()).array()
        DT_UINT64, DT_INT64 -> ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(value).array()
        else -> ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value.toInt()).array()
    }

    private fun sendPropTyped(
        conn: UsbDeviceConnection,
        epOut: UsbEndpoint,
        epIn: UsbEndpoint,
        opCode: Int,
        propCode: Int,
        value: Long,
        dataType: Int,
        timeoutMs: Int,
    ): Int {
        return sendCommandWithData(conn, epOut, epIn, opCode, intArrayOf(propCode), encodeTypedValue(value, dataType), timeoutMs)
    }

    private fun reportResult(
        listener: Listener,
        ok: Boolean,
        okMsg: String,
        errPrefix: String,
        code: Int,
        propCode: Int? = null,
    ) {
        if (ok) {
            listener.onControlResult(true, "$okMsg ✓")
        } else {
            val desc = propCode?.let { propMap[it] }
            val stateHint = when {
                desc?.isEnabledByte == 2 -> " (chỉ hiển thị — xoay chế độ/nút trên máy ảnh)"
                desc != null && desc.getSetByte == 0 -> " (máy báo khóa gs=0)"
                else -> ""
            }
            val reason = when (code) {
                RESP_OPERATION_NOT_SUPPORTED -> "Không hỗ trợ (0x2005)$stateHint"
                RESP_PARAMETER_NOT_SUPPORTED -> "Sai tham số (0x2006)$stateHint"
                RESP_INVALID_PROP_VALUE -> "Giá trị không hợp lệ cho ống kính/chế độ (0x201c)$stateHint"
                RESP_PROP_NOT_SUPPORTED -> "Thuộc tính không hỗ trợ/bị khóa (0x200a)$stateHint"
                RESP_ACCESS_DENIED -> "Bị khóa — kiểm tra chế độ M/A/S hoặc PC Remote (0x200f)$stateHint"
                RESP_DEVICE_BUSY -> "Máy ảnh đang bận (0x2019)"
                else -> "Mã lỗi 0x${code.toString(16)}$stateHint"
            }
            listener.onControlResult(false, "$errPrefix: $reason")
        }
    }

    private fun resolveFocusAreaCode(area: SonyFocusArea): Long {
        val enums = propMap[PROP_SONY_FOCUS_AREA]?.enumValues
        val first = if (isV3Protocol) area.ptpCode.toLong() else area.legacyPtpCode.toLong()
        val second = if (isV3Protocol) area.legacyPtpCode.toLong() else area.ptpCode.toLong()
        if (!enums.isNullOrEmpty()) {
            if (first in enums) return first
            if (second in enums) return second
        }
        return first
    }

    /**
     * Queries Sony SDIO_GetAllExtDevicePropInfo (0x9209) and parses real property descriptors
     * (supporting both v2 single-enum and v3 dual-enum formats plus all PTP scalar/array types).
     */
    private fun refreshAndParseProperties(
        conn: UsbDeviceConnection,
        epOut: UsbEndpoint,
        epIn: UsbEndpoint,
        timeoutMs: Int,
        listener: Listener,
    ) {
        try {
            var usedParam = "none"
            var (code, data) = sendCommandReadData(conn, epOut, epIn, OP_SONY_GET_ALL_EXT_DEVICE_PROP_INFO, EMPTY_PARAMS, timeoutMs)
            if (code != RESP_OK || data == null || data.size < 16) {
                val retry = sendCommandReadData(conn, epOut, epIn, OP_SONY_GET_ALL_EXT_DEVICE_PROP_INFO, intArrayOf(0), timeoutMs)
                code = retry.first
                data = retry.second
                usedParam = "0"
            }
            if (code == RESP_OK && data != null && data.size >= 16) {
                parseSonyPropInfoBlob(data)
                diag9209Line = "p=$usedParam code=0x${code.toString(16)} size=${data.size}B hex=[${toHex(data, 32)}]"
                lastPropSyncDiag = "0x9209 ok ${data.size}B->${propMap.size}"
            } else {
                diag9209Line = "p=$usedParam code=0x${code.toString(16)} size=${data?.size ?: 0}B"
                lastPropSyncDiag = "0x9209 0x${code.toString(16)}"
            }

            // Standard PTP 0x1014 fallback if Sony bulk blob failed or yielded very few known props
            // (throttled to at most once every 5s so Live View FPS never drops)
            val nowMs = System.currentTimeMillis()
            if (propMap.size < 3 && nowMs - lastStdFallbackMs > 5000L) {
                lastStdFallbackMs = nowMs
                for (pc in KNOWN_PROPS) {
                    if (pc in propMap) continue
                    val desc = fetchSinglePropDesc(conn, epOut, epIn, pc, min(timeoutMs, 1000))
                    if (desc != null) propMap[pc] = desc
                }
                if (propMap.isNotEmpty()) {
                    lastPropSyncDiag += "+0x1014->${propMap.size}"
                }
            }

            val isoDesc = propMap[PROP_SONY_ISO]
            val ssDesc = propMap[PROP_SONY_SHUTTER_SPEED]
            val fDesc = propMap[PROP_F_NUMBER]
            val evDesc = propMap[PROP_EXPOSURE_BIAS]
            val wbTempDesc = propMap[PROP_SONY_COLOR_TEMP]
            val fmDesc = propMap[PROP_FOCUS_MODE]
            val faDesc = propMap[PROP_SONY_FOCUS_AREA]
            val sdDesc = propMap[PROP_SONY_SAVE_DESTINATION]

            listener.onPropertiesSynced(
                SonySyncedProperties(
                    iso = isoDesc?.let { formatIso(it.currentValue) },
                    shutterSpeed = ssDesc?.let { formatShutter(it.currentValue) },
                    aperture = fDesc?.let { formatAperture(it.currentValue) },
                    whiteBalanceKelvin = wbTempDesc?.currentValue?.toInt()?.takeIf { it in 2000..12000 },
                    exposureComp = evDesc?.currentValue?.let { it.toShort().toFloat() / 1000f },
                    focusMode = fmDesc?.let { d -> SonyFocusMode.entries.firstOrNull { it.ptpCode.toLong() == d.currentValue } },
                    focusArea = faDesc?.let { d ->
                        SonyFocusArea.entries.firstOrNull {
                            it.ptpCode.toLong() == d.currentValue || it.legacyPtpCode.toLong() == d.currentValue
                        }
                    },
                    saveDestination = sdDesc?.let { d -> SonySaveDestination.entries.firstOrNull { it.ptpCode.toLong() == d.currentValue } },
                    supportedIsos = isoDesc?.enumValues?.map { formatIso(it) }?.distinct().orEmpty(),
                    supportedShutters = ssDesc?.enumValues?.map { formatShutter(it) }?.distinct().orEmpty(),
                    supportedApertures = fDesc?.enumValues?.map { formatAperture(it) }?.distinct().orEmpty(),
                    supportedEvs = evDesc?.enumValues?.map { (it.toShort().toFloat() / 1000f) }?.distinct().orEmpty(),
                    isV3Protocol = isV3Protocol,
                    parsedPropCount = propMap.size,
                )
            )
        } catch (e: Throwable) {
            lastPropSyncDiag = e.localizedMessage?.take(24) ?: "err"
        }
    }

    /**
     * Standard PIMA 15740 GetDevicePropDesc (0x1014) parser — universal fallback when Sony 0x9209 fails.
     * Note: Standard DPD has NO `isEnabled` byte (5-byte header).
     */
    private fun fetchSinglePropDesc(
        conn: UsbDeviceConnection,
        epOut: UsbEndpoint,
        epIn: UsbEndpoint,
        propCode: Int,
        timeoutMs: Int,
    ): PropDescriptor? {
        return try {
            val (code, data) = sendCommandReadData(conn, epOut, epIn, OP_GET_DEVICE_PROP_DESC, intArrayOf(propCode), timeoutMs)
            if (code != RESP_OK || data == null || data.size < 8) return null
            val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
            val parsedCode = buf.short.toInt() and 0xFFFF
            val dataType = buf.short.toInt() and 0xFFFF
            val getSet = buf.get().toInt() and 0xFF
            readTypedValue(buf, dataType) ?: return null // defaultVal
            val currentVal = readTypedValue(buf, dataType) ?: return null
            var rangeMin: Long? = null
            var rangeMax: Long? = null
            val enums = mutableListOf<Long>()
            if (buf.hasRemaining()) {
                when (buf.get().toInt() and 0xFF) {
                    0x01 -> {
                        rangeMin = readTypedValue(buf, dataType)
                        rangeMax = readTypedValue(buf, dataType)
                        readTypedValue(buf, dataType)
                    }
                    0x02 -> {
                        if (buf.remaining() >= 2) {
                            val elemDt = if ((dataType and 0x4000) != 0) (dataType and 0x0FFF) else dataType
                            val n = buf.short.toInt() and 0xFFFF
                            for (k in 0 until n.coerceAtMost(500)) {
                                val v = readTypedValue(buf, elemDt) ?: break
                                enums.add(v)
                            }
                        }
                    }
                }
            }
            PropDescriptor(
                code = parsedCode,
                dataType = dataType,
                writable = (getSet and 0x01) != 0,
                currentValue = currentVal,
                enumValues = enums,
                rangeMin = rangeMin,
                rangeMax = rangeMax,
            )
        } catch (_: Throwable) {
            null
        }
    }

    private data class ParsePassResult(
        val props: Map<Int, PropDescriptor>,
        val isV3: Boolean,
        val header8: Boolean,
        val headerCount: Int,
        val totalPropsParsed: Int,
        val stopReason: String,
    )

    private fun parseSonyPropInfoBlob(blob: ByteArray) {
        val candidates = listOf(
            parseBlobPass(blob, isV3 = isV3Protocol, header8 = true),
            parseBlobPass(blob, isV3 = isV3Protocol, header8 = false),
            parseBlobPass(blob, isV3 = !isV3Protocol, header8 = true),
            parseBlobPass(blob, isV3 = !isV3Protocol, header8 = false),
        )
        val best = candidates.maxWithOrNull(
            compareBy<ParsePassResult> { it.props.size }
                .thenBy { it.totalPropsParsed }
                .thenBy { if (it.isV3 == isV3Protocol) 1 else 0 }
        ) ?: return
        if (best.props.isNotEmpty()) {
            isV3Protocol = best.isV3
            propMap.clear()
            propMap.putAll(best.props)
        }
        diagParseLine = "v3=${best.isV3} hdr8=${best.header8} hdrCnt=${best.headerCount} " +
            "parsed=${best.totalPropsParsed} known=${best.props.size} stop=${best.stopReason}"
    }

    private fun parseBlobPass(blob: ByteArray, isV3: Boolean, header8: Boolean): ParsePassResult {
        val out = mutableMapOf<Int, PropDescriptor>()
        val buf = ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN)
        if (buf.remaining() < 8) {
            return ParsePassResult(out, isV3, header8, 0, 0, "short_blob")
        }
        val count = buf.int
        if (header8) {
            if (buf.remaining() < 4) {
                return ParsePassResult(out, isV3, header8, count, 0, "short_hdr8")
            }
            val hi = buf.int
            if (hi != 0) {
                return ParsePassResult(out, isV3, header8, count, 0, "hi_nonzero=0x${hi.toString(16)}")
            }
        }
        if (count < 0 || count > 2000) {
            return ParsePassResult(out, isV3, header8, count, 0, "bad_count=$count")
        }
        var totalParsed = 0
        var stopReason = "ok"
        for (i in 0 until count) {
            if (buf.remaining() < 6) {
                stopReason = "eof_hdr idx=$i rem=${buf.remaining()}"
                break
            }
            val propCode = buf.short.toInt() and 0xFFFF
            val dataType = buf.short.toInt() and 0xFFFF
            val getSet = buf.get().toInt() and 0xFF
            val isEnabled = if (buf.hasRemaining()) buf.get().toInt() and 0xFF else 1

            if (readTypedValue(buf, dataType) == null) {
                stopReason = "def idx=$i p=0x${propCode.toString(16)} dt=0x${dataType.toString(16)} rem=${buf.remaining()}"
                break
            }
            val currentVal = readTypedValue(buf, dataType)
            if (currentVal == null) {
                stopReason = "cur idx=$i p=0x${propCode.toString(16)} dt=0x${dataType.toString(16)} rem=${buf.remaining()}"
                break
            }
            if (!buf.hasRemaining()) {
                stopReason = "eof_form idx=$i p=0x${propCode.toString(16)}"
                break
            }
            val formFlag = buf.get().toInt() and 0xFF
            var rangeMin: Long? = null
            var rangeMax: Long? = null
            val list1 = mutableListOf<Long>()
            val list2 = mutableListOf<Long>()
            when (formFlag) {
                0x00 -> Unit // None
                0x01 -> {
                    rangeMin = readTypedValue(buf, dataType)
                    rangeMax = readTypedValue(buf, dataType)
                    val step = readTypedValue(buf, dataType)
                    if (rangeMin == null || rangeMax == null || step == null) {
                        stopReason = "range idx=$i p=0x${propCode.toString(16)} dt=0x${dataType.toString(16)}"
                        break
                    }
                }
                0x02 -> {
                    val elemDt = if ((dataType and 0x4000) != 0) (dataType and 0x0FFF) else dataType
                    if (buf.remaining() < 2) {
                        stopReason = "eof_n1 idx=$i p=0x${propCode.toString(16)}"
                        break
                    }
                    val n1 = buf.short.toInt() and 0xFFFF
                    if (n1 > 2048) {
                        stopReason = "bad_n1=$n1 idx=$i p=0x${propCode.toString(16)}"
                        break
                    }
                    var ok = true
                    for (k in 0 until n1) {
                        val v = readTypedValue(buf, elemDt)
                        if (v == null) { ok = false; break }
                        list1.add(v)
                    }
                    if (!ok) {
                        stopReason = "e1 idx=$i p=0x${propCode.toString(16)} n1=$n1 dt=0x${elemDt.toString(16)}"
                        break
                    }
                    if (isV3) {
                        if (buf.remaining() < 2) {
                            stopReason = "eof_n2 idx=$i p=0x${propCode.toString(16)}"
                            break
                        }
                        val n2 = buf.short.toInt() and 0xFFFF
                        if (n2 > 2048) {
                            stopReason = "bad_n2=$n2 idx=$i p=0x${propCode.toString(16)}"
                            break
                        }
                        for (k in 0 until n2) {
                            val v = readTypedValue(buf, elemDt)
                            if (v == null) { ok = false; break }
                            list2.add(v)
                        }
                        if (!ok) {
                            stopReason = "e2 idx=$i p=0x${propCode.toString(16)} n2=$n2 dt=0x${elemDt.toString(16)}"
                            break
                        }
                    }
                }
                else -> {
                    stopReason = "form=0x${formFlag.toString(16)} idx=$i p=0x${propCode.toString(16)} dt=0x${dataType.toString(16)}"
                    break
                }
            }
            totalParsed++
            if (propCode in KNOWN_PROPS) {
                out[propCode] = PropDescriptor(
                    code = propCode,
                    dataType = dataType,
                    writable = (getSet and 0x01) != 0 || isEnabled == 1,
                    getSetByte = getSet,
                    isEnabledByte = isEnabled,
                    formFlag = formFlag,
                    currentValue = currentVal,
                    enumValues = if (list2.isNotEmpty()) list2 else list1,
                    rangeMin = rangeMin,
                    rangeMax = rangeMax,
                )
            }
        }
        return ParsePassResult(out, isV3, header8, count, totalParsed, stopReason)
    }

    private fun readTypedValue(buf: ByteBuffer, dataType: Int): Long? {
        if ((dataType and 0x4000) != 0) {
            // PTP Array type (0x4001..0x400A): uint32 count + count scalars
            if (buf.remaining() < 4) return null
            val len = buf.int.toLong() and 0xFFFFFFFFL
            if (len > 4096L) return null
            val elemDt = dataType and 0x0FFF
            var last = 0L
            for (i in 0 until len.toInt()) {
                last = readScalarValue(buf, elemDt) ?: return null
            }
            return last
        }
        return readScalarValue(buf, dataType)
    }

    private fun readScalarValue(buf: ByteBuffer, dataType: Int): Long? {
        return when (dataType) {
            DT_INT8 -> if (buf.remaining() >= 1) buf.get().toLong() else null
            DT_UINT8 -> if (buf.remaining() >= 1) (buf.get().toInt() and 0xFF).toLong() else null
            DT_INT16 -> if (buf.remaining() >= 2) buf.short.toLong() else null
            DT_UINT16 -> if (buf.remaining() >= 2) (buf.short.toInt() and 0xFFFF).toLong() else null
            DT_INT32 -> if (buf.remaining() >= 4) buf.int.toLong() else null
            DT_UINT32 -> if (buf.remaining() >= 4) (buf.int.toLong() and 0xFFFFFFFFL) else null
            DT_INT64, DT_UINT64 -> if (buf.remaining() >= 8) buf.long else null
            DT_INT128, DT_UINT128 -> if (buf.remaining() >= 16) {
                val low = buf.long
                buf.long // skip high 8 bytes
                low
            } else null
            DT_STR -> {
                if (buf.remaining() < 1) return null
                val len = buf.get().toInt() and 0xFF
                val skip = len * 2
                if (buf.remaining() >= skip) {
                    buf.position(buf.position() + skip)
                    0L
                } else null
            }
            else -> null
        }
    }

    private fun pickNearestEnum(desc: PropDescriptor?, target: Long): Long {
        val enums = desc?.enumValues
        if (enums.isNullOrEmpty()) return target
        if (enums.contains(target)) return target
        return enums.minByOrNull { abs(it - target) } ?: target
    }

    private fun pickNearestShutter(desc: PropDescriptor?, encodedTarget: Long): Long {
        val enums = desc?.enumValues
        if (enums.isNullOrEmpty()) return encodedTarget
        if (enums.contains(encodedTarget)) return encodedTarget
        val targetSec = shutterSeconds(encodedTarget)
        return enums.minByOrNull { abs(shutterSeconds(it) - targetSec) } ?: encodedTarget
    }

    private fun shutterSeconds(encoded: Long): Float {
        val num = ((encoded shr 16) and 0xFFFF).toFloat().coerceAtLeast(1f)
        val den = (encoded and 0xFFFF).toFloat().coerceAtLeast(1f)
        return num / den
    }

    private fun encodeShutter(label: String): Long? {
        val parts = label.split("/")
        return if (parts.size == 2) {
            val num = parts[0].toIntOrNull() ?: return null
            val den = parts[1].toIntOrNull() ?: return null
            ((num.toLong() shl 16) or (den.toLong() and 0xFFFFL))
        } else {
            val secs = label.removeSuffix("\"").toFloatOrNull() ?: return null
            (((secs * 10f).roundToInt().toLong() shl 16) or 10L)
        }
    }

    private fun formatIso(value: Long): String {
        val masked = value and 0x00FFFFFFL
        return if (masked == 0x00FFFFFFL || masked == 0L) "AUTO" else masked.toString()
    }

    private fun formatShutter(encoded: Long): String {
        val num = ((encoded shr 16) and 0xFFFF).toInt()
        val den = (encoded and 0xFFFF).toInt()
        if (den <= 0 || num <= 0) return "1/50"
        return if (num >= den) {
            val sec = num.toFloat() / den.toFloat()
            if (abs(sec - sec.roundToInt()) < 0.05f) "${sec.roundToInt()}\"" else String.format("%.1f\"", sec)
        } else {
            "$num/$den"
        }
    }

    private fun formatAperture(value: Long): String {
        val f = (value and 0xFFFF).toFloat() / 100f
        return if (f <= 0f) "f/2.8" else String.format("f/%.1f", f)
    }

    private fun formatEv(value: Long): String {
        val ev = value.toShort().toFloat() / 1000f
        return String.format("%+.1f", ev)
    }

    private fun sendCommand(
        conn: UsbDeviceConnection,
        epOut: UsbEndpoint,
        epIn: UsbEndpoint,
        opCode: Int,
        params: IntArray,
        timeoutMs: Int,
    ): Int {
        val id = txId.getAndIncrement()
        val len = 12 + params.size * 4
        val buf = ByteBuffer.allocate(len).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(len)
        buf.putShort(TYPE_COMMAND.toShort())
        buf.putShort(opCode.toShort())
        buf.putInt(id)
        params.forEach { buf.putInt(it) }
        val sent = conn.bulkTransfer(epOut, buf.array(), len, timeoutMs)
        if (sent < len) throw IllegalStateException("bulkTransfer OUT thất bại ($sent/$len)")
        return readContainersIgnoreData(conn, epIn, timeoutMs)
    }

    private fun sendCommandReadData(
        conn: UsbDeviceConnection,
        epOut: UsbEndpoint,
        epIn: UsbEndpoint,
        opCode: Int,
        params: IntArray,
        timeoutMs: Int,
    ): Pair<Int, ByteArray?> {
        val id = txId.getAndIncrement()
        val len = 12 + params.size * 4
        val buf = ByteBuffer.allocate(len).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(len)
        buf.putShort(TYPE_COMMAND.toShort())
        buf.putShort(opCode.toShort())
        buf.putInt(id)
        params.forEach { buf.putInt(it) }
        if (conn.bulkTransfer(epOut, buf.array(), len, timeoutMs) < len) {
            throw IllegalStateException("bulkTransfer OUT thất bại")
        }

        var dataPayload: ByteArray? = null
        for (loop in 0 until 6) {
            val n = conn.bulkTransfer(epIn, bulkReadChunk, bulkReadChunk.size, timeoutMs)
            if (n < 0) throw IllegalStateException("bulkTransfer IN timeout ($n)")
            if (n < 12) continue
            System.arraycopy(bulkReadChunk, 0, headerBytes, 0, 12)
            headerBuf.position(0)
            val totalLen = headerBuf.int.toLong() and 0xFFFFFFFFL
            val type = headerBuf.short.toInt() and 0xFFFF
            val code = headerBuf.short.toInt() and 0xFFFF
            if (totalLen < 12L || totalLen > 4L * 1024L * 1024L) {
                throw IllegalStateException("PTP prop blob size bất thường: $totalLen")
            }
            if (type == TYPE_DATA) {
                val bodyLen = (totalLen - 12L).toInt()
                val out = ByteArray(bodyLen)
                var pos = min(n - 12, bodyLen)
                if (pos > 0) System.arraycopy(bulkReadChunk, 12, out, 0, pos)
                var zeroReads = 0
                while (pos < bodyLen) {
                    val r = conn.bulkTransfer(epIn, out, pos, min(bulkReadChunk.size, bodyLen - pos), timeoutMs)
                    if (r < 0) throw IllegalStateException("Đứt đọc prop ($pos/$bodyLen)")
                    if (r == 0) {
                        if (++zeroReads > 100) throw IllegalStateException("USB trả về 0 byte khi đọc prop")
                        continue
                    }
                    zeroReads = 0
                    pos += r
                }
                dataPayload = out
            } else {
                var received = n.toLong()
                while (received < totalLen) {
                    val r = conn.bulkTransfer(epIn, bulkReadChunk, bulkReadChunk.size, timeoutMs)
                    if (r < 0) break
                    received += r.toLong()
                }
                if (type == TYPE_RESPONSE) return code to dataPayload
            }
        }
        return RESP_GENERAL_ERROR to dataPayload
    }

    private fun sendCommandWithData(
        conn: UsbDeviceConnection,
        epOut: UsbEndpoint,
        epIn: UsbEndpoint,
        opCode: Int,
        params: IntArray,
        payload: ByteArray,
        timeoutMs: Int,
    ): Int {
        val id = txId.getAndIncrement()
        val cmdLen = 12 + params.size * 4
        val cmdBuf = ByteBuffer.allocate(cmdLen).order(ByteOrder.LITTLE_ENDIAN)
        cmdBuf.putInt(cmdLen)
        cmdBuf.putShort(TYPE_COMMAND.toShort())
        cmdBuf.putShort(opCode.toShort())
        cmdBuf.putInt(id)
        params.forEach { cmdBuf.putInt(it) }
        if (conn.bulkTransfer(epOut, cmdBuf.array(), cmdLen, timeoutMs) < cmdLen) {
            throw IllegalStateException("bulkTransfer CMD OUT thất bại")
        }

        val dataLen = 12 + payload.size
        val dataBuf = ByteBuffer.allocate(dataLen).order(ByteOrder.LITTLE_ENDIAN)
        dataBuf.putInt(dataLen)
        dataBuf.putShort(TYPE_DATA.toShort())
        dataBuf.putShort(opCode.toShort())
        dataBuf.putInt(id)
        dataBuf.put(payload)
        if (conn.bulkTransfer(epOut, dataBuf.array(), dataLen, timeoutMs) < dataLen) {
            throw IllegalStateException("bulkTransfer DATA OUT thất bại")
        }

        return readContainersIgnoreData(conn, epIn, timeoutMs)
    }

    private fun readContainersIgnoreData(conn: UsbDeviceConnection, epIn: UsbEndpoint, timeoutMs: Int): Int {
        for (loop in 0 until 6) {
            val n = conn.bulkTransfer(epIn, bulkReadChunk, bulkReadChunk.size, timeoutMs)
            if (n < 0) throw IllegalStateException("bulkTransfer IN timeout/lỗi ($n)")
            if (n < 12) continue
            System.arraycopy(bulkReadChunk, 0, headerBytes, 0, 12)
            headerBuf.position(0)
            val totalLen = headerBuf.int.toLong() and 0xFFFFFFFFL
            val type = headerBuf.short.toInt() and 0xFFFF
            val code = headerBuf.short.toInt() and 0xFFFF
            var received = n.toLong()
            while (received < totalLen) {
                val r = conn.bulkTransfer(epIn, bulkReadChunk, bulkReadChunk.size, timeoutMs)
                if (r < 0) throw IllegalStateException("Đứt dữ liệu PTP ($received/$totalLen)")
                received += r.toLong()
            }
            if (type == TYPE_RESPONSE) return code
        }
        throw IllegalStateException("Không nhận được PTP RESPONSE")
    }

    private data class FastObjectResult(val code: Int, val length: Int, val buffer: ByteArray)

    private fun sendGetObjectFast(
        conn: UsbDeviceConnection,
        epOut: UsbEndpoint,
        epIn: UsbEndpoint,
        params: IntArray,
        targetBuf: ByteArray,
        timeoutMs: Int,
    ): FastObjectResult {
        val id = txId.getAndIncrement()
        getObjectCmdBuf.position(0)
        getObjectCmdBuf.putInt(16)
        getObjectCmdBuf.putShort(TYPE_COMMAND.toShort())
        getObjectCmdBuf.putShort(OP_GET_OBJECT.toShort())
        getObjectCmdBuf.putInt(id)
        getObjectCmdBuf.putInt(params[0])

        val sent = conn.bulkTransfer(epOut, getObjectCmdBytes, 16, timeoutMs)
        if (sent < 16) throw IllegalStateException("bulkTransfer OUT thất bại ($sent/16)")

        var buf = targetBuf
        var dataLen = 0
        for (loop in 0 until 4) {
            val n = conn.bulkTransfer(epIn, bulkReadChunk, bulkReadChunk.size, timeoutMs)
            if (n < 0) throw IllegalStateException("bulkTransfer IN timeout/lỗi ($n)")
            if (n == 0) continue
            if (n < 12) throw IllegalStateException("PTP container quá ngắn ($n byte)")

            System.arraycopy(bulkReadChunk, 0, headerBytes, 0, 12)
            headerBuf.position(0)
            val totalLen = headerBuf.int.toLong() and 0xFFFFFFFFL
            val type = headerBuf.short.toInt() and 0xFFFF
            val code = headerBuf.short.toInt() and 0xFFFF

            if (totalLen < 12L || totalLen > 10L * 1024L * 1024L) {
                throw IllegalStateException("PTP length không hợp lệ: $totalLen")
            }

            if (type == TYPE_DATA) {
                val payloadTotal = (totalLen - 12L).toInt()
                if (payloadTotal > buf.size) buf = ByteArray((payloadTotal * 1.25f).toInt())
                var writePos = 0
                val firstCopy = min(n - 12, payloadTotal)
                if (firstCopy > 0) {
                    System.arraycopy(bulkReadChunk, 12, buf, 0, firstCopy)
                    writePos = firstCopy
                }
                var zeroReads = 0
                while (writePos < payloadTotal) {
                    val toRead = min(bulkReadChunk.size, payloadTotal - writePos)
                    val r = conn.bulkTransfer(epIn, buf, writePos, toRead, timeoutMs)
                    if (r < 0) throw IllegalStateException("Đứt dữ liệu PTP ($writePos/$payloadTotal)")
                    if (r == 0) {
                        if (++zeroReads > 100) throw IllegalStateException("USB trả về 0 byte liên tục")
                        continue
                    }
                    zeroReads = 0
                    writePos += r
                }
                dataLen = payloadTotal
            } else {
                var received = n.toLong()
                while (received < totalLen) {
                    val r = conn.bulkTransfer(epIn, bulkReadChunk, bulkReadChunk.size, timeoutMs)
                    if (r < 0) break
                    received += r.toLong()
                }
                if (type == TYPE_RESPONSE) return FastObjectResult(code, dataLen, buf)
            }
        }
        throw IllegalStateException("Không nhận được PTP RESPONSE")
    }

    private fun locateJpegRange(payload: ByteArray, length: Int): Pair<Int, Int>? {
        if (length < 16) return null
        val offset = (payload[0].toInt() and 0xFF) or
            ((payload[1].toInt() and 0xFF) shl 8) or
            ((payload[2].toInt() and 0xFF) shl 16) or
            ((payload[3].toInt() and 0xFF) shl 24)
        val size = (payload[4].toInt() and 0xFF) or
            ((payload[5].toInt() and 0xFF) shl 8) or
            ((payload[6].toInt() and 0xFF) shl 16) or
            ((payload[7].toInt() and 0xFF) shl 24)
        if (offset in 8 until length - 4 && size > 100 && offset + size <= length) {
            if (payload[offset] == 0xFF.toByte() && payload[offset + 1] == 0xD8.toByte()) {
                return offset to size
            }
        }
        var start = -1
        for (i in 0 until min(length - 1, 256)) {
            if (payload[i] == 0xFF.toByte() && payload[i + 1] == 0xD8.toByte()) {
                start = i
                break
            }
        }
        if (start < 0) return null
        var end = length
        for (i in length - 2 downTo start + 2) {
            if (payload[i] == 0xFF.toByte() && payload[i + 1] == 0xD9.toByte()) {
                end = i + 2
                break
            }
        }
        return if (end - start > 100) start to (end - start) else null
    }

    private fun decodeJpegPooled(data: ByteArray, offset: Int, length: Int, lowLatency: Boolean): Bitmap? {
        val targetConfig = if (lowLatency) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
        val candidate = decodePool[poolIdx]
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = targetConfig
            inMutable = true
            inSampleSize = 1
            if (candidate != null && !candidate.isRecycled && candidate.config == targetConfig) {
                inBitmap = candidate
            }
        }
        val decoded = try {
            BitmapFactory.decodeByteArray(data, offset, length, opts)
        } catch (_: IllegalArgumentException) {
            runCatching {
                BitmapFactory.decodeByteArray(
                    data, offset, length,
                    BitmapFactory.Options().apply { inPreferredConfig = targetConfig; inMutable = true }
                )
            }.getOrNull()
        } catch (_: Throwable) {
            null
        }
        if (decoded != null) {
            decodePool[poolIdx] = decoded
            poolIdx = (poolIdx + 1) % decodePool.size
        }
        return decoded
    }

    private fun drainInEndpoint(conn: UsbDeviceConnection, epIn: UsbEndpoint) {
        repeat(3) {
            val n = conn.bulkTransfer(epIn, bulkReadChunk, 4096, 60)
            if (n <= 0) return
        }
    }

    private fun isObjectPendingInMemory(): Boolean {
        val v = propMap[PROP_SONY_OBJECT_IN_MEMORY]?.currentValue ?: return false
        val u16 = v and 0xFFFFL
        // Sony sets bit 0x8000 (e.g. 0x8001) when a captured image is ready in PC Remote RAM buffer
        return u16 >= 0x8000L || (u16 in 1L..0x00FFL)
    }

    private data class PtpObjectInfo(
        val objectFormat: Int,
        val sizeBytes: Long,
        val fileName: String,
    )

    private fun drainPendingTetheredObjects(
        conn: UsbDeviceConnection,
        epOut: UsbEndpoint,
        epIn: UsbEndpoint,
        tempDir: File,
        timeoutMs: Int,
        listener: Listener,
        initialHandle: Int,
    ): Int {
        var pulled = 0
        var handle = initialHandle
        for (attempt in 0 until 8) {
            try {
                val (infoCode, infoData) = sendCommandReadData(
                    conn, epOut, epIn, OP_GET_OBJECT_INFO, intArrayOf(handle), timeoutMs,
                )
                if (infoCode != RESP_OK || infoData == null || infoData.size < 52) break
                val info = parseObjectInfo(infoData) ?: break
                if (info.sizeBytes <= 0L || info.sizeBytes > 200L * 1024L * 1024L) break

                listener.onTetherStarted(info.fileName, info.sizeBytes)
                tempDir.mkdirs()
                val tempFile = File(tempDir, "tmp_${System.currentTimeMillis()}_${attempt}.bin")
                val (objCode, bytesWritten) = sendGetObjectToFile(
                    conn = conn,
                    epOut = epOut,
                    epIn = epIn,
                    objectHandle = handle,
                    destFile = tempFile,
                    expectedBytes = info.sizeBytes,
                    fileName = info.fileName,
                    timeoutMs = timeoutMs,
                    listener = listener,
                )
                if (objCode == RESP_OK && bytesWritten > 0L) {
                    pulled++
                    try {
                        listener.onTetherCompleted(tempFile, info.fileName, info.objectFormat)
                    } catch (cbErr: Throwable) {
                        runCatching { tempFile.delete() }
                        listener.onTetherError("Lỗi xử lý ảnh đã tải: ${cbErr.localizedMessage?.take(50) ?: "error"}")
                    }
                    // Check if more burst frames are still queued in RAM
                    refreshAndParseProperties(conn, epOut, epIn, min(timeoutMs, 2500), listener)
                    if (!isObjectPendingInMemory()) break
                    handle = SONY_CAPTURE_OBJECT_HANDLE
                } else {
                    runCatching { tempFile.delete() }
                    listener.onTetherError("Nhận ảnh ${info.fileName} lỗi (0x${objCode.toString(16)})")
                    break
                }
            } catch (e: Throwable) {
                listener.onTetherError("Lỗi tether USB: ${e.localizedMessage?.take(60) ?: "timeout"}")
                break
            }
        }
        return pulled
    }

    private fun parseObjectInfo(data: ByteArray): PtpObjectInfo? {
        if (data.size < 53) return null
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(4)
        val format = buf.short.toInt() and 0xFFFF
        buf.short // protectionStatus
        val compressedSize = buf.int.toLong() and 0xFFFFFFFFL
        buf.position(52)
        val numChars = buf.get().toInt() and 0xFF
        val fileName = if (numChars > 0 && buf.remaining() >= numChars * 2) {
            val sb = StringBuilder()
            for (i in 0 until numChars) {
                val ch = buf.short.toInt().toChar()
                if (ch != '\u0000') sb.append(ch)
            }
            sb.toString().trim()
        } else ""
        val fallbackExt = when (format) {
            0xB101 -> "ARW"
            0x3812 -> "HIF"
            0x380B -> "PNG"
            else -> "JPG"
        }
        val finalName = fileName.ifEmpty { "SONY_${System.currentTimeMillis() % 100000}.$fallbackExt" }
        return PtpObjectInfo(format, compressedSize, finalName)
    }

    private fun sendGetObjectToFile(
        conn: UsbDeviceConnection,
        epOut: UsbEndpoint,
        epIn: UsbEndpoint,
        objectHandle: Int,
        destFile: File,
        expectedBytes: Long,
        fileName: String,
        timeoutMs: Int,
        listener: Listener,
    ): Pair<Int, Long> {
        val id = txId.getAndIncrement()
        getObjectCmdBuf.position(0)
        getObjectCmdBuf.putInt(16)
        getObjectCmdBuf.putShort(TYPE_COMMAND.toShort())
        getObjectCmdBuf.putShort(OP_GET_OBJECT.toShort())
        getObjectCmdBuf.putInt(id)
        getObjectCmdBuf.putInt(objectHandle)

        val sent = conn.bulkTransfer(epOut, getObjectCmdBytes, 16, timeoutMs)
        if (sent < 16) throw IllegalStateException("bulkTransfer GetObject OUT thất bại")

        var totalWritten = 0L
        var lastPct = -1
        for (loop in 0 until 6) {
            val n = conn.bulkTransfer(epIn, bulkReadChunk, bulkReadChunk.size, timeoutMs)
            if (n < 0) throw IllegalStateException("bulkTransfer GetObject IN timeout ($n)")
            if (n == 0) continue
            if (n < 12) throw IllegalStateException("PTP container quá ngắn ($n byte)")

            System.arraycopy(bulkReadChunk, 0, headerBytes, 0, 12)
            headerBuf.position(0)
            val totalLen = headerBuf.int.toLong() and 0xFFFFFFFFL
            val type = headerBuf.short.toInt() and 0xFFFF
            val code = headerBuf.short.toInt() and 0xFFFF

            if (type == TYPE_DATA) {
                val payloadTotal = (totalLen - 12L).coerceAtLeast(0L)
                if (payloadTotal == 0L || payloadTotal > 200L * 1024L * 1024L) {
                    throw IllegalStateException("Kích thước ảnh không hợp lệ: $payloadTotal byte")
                }
                val denom = if (payloadTotal > 0L) payloadTotal else expectedBytes.coerceAtLeast(1L)
                var zeroReads = 0
                FileOutputStream(destFile).use { fos ->
                    val firstLen = min((n - 12).toLong(), payloadTotal).toInt()
                    if (firstLen > 0) {
                        fos.write(bulkReadChunk, 12, firstLen)
                        totalWritten += firstLen.toLong()
                    }
                    while (totalWritten < payloadTotal) {
                        val toRead = min(bulkReadChunk.size.toLong(), payloadTotal - totalWritten).toInt()
                        val r = conn.bulkTransfer(epIn, bulkReadChunk, toRead, timeoutMs)
                        if (r < 0) throw IllegalStateException("Đứt truyền ảnh ($totalWritten/$payloadTotal)")
                        if (r == 0) {
                            if (++zeroReads > 120) throw IllegalStateException("USB ngừng phản hồi khi tải ảnh")
                            continue
                        }
                        zeroReads = 0
                        fos.write(bulkReadChunk, 0, r)
                        totalWritten += r.toLong()
                        val pct = ((totalWritten * 100L) / denom).toInt().coerceIn(0, 99)
                        if (pct >= lastPct + 5) {
                            lastPct = pct
                            listener.onTetherProgress(fileName, pct)
                        }
                    }
                }
            } else {
                var received = n.toLong()
                while (received < totalLen) {
                    val r = conn.bulkTransfer(epIn, bulkReadChunk, bulkReadChunk.size, timeoutMs)
                    if (r < 0) break
                    received += r.toLong()
                }
                if (type == TYPE_RESPONSE) {
                    if (code == RESP_OK) listener.onTetherProgress(fileName, 100)
                    return code to totalWritten
                }
            }
        }
        return RESP_GENERAL_ERROR to totalWritten
    }

    private data class PtpEndpoints(
        val intf: UsbInterface,
        val epIn: UsbEndpoint,
        val epOut: UsbEndpoint,
        val epInt: UsbEndpoint?,
    )

    private fun findPtpInterface(device: UsbDevice): PtpEndpoints? {
        for (i in 0 until device.interfaceCount) {
            val intf = device.getInterface(i)
            if (intf.interfaceClass == UsbConstants.USB_CLASS_STILL_IMAGE) {
                var epIn: UsbEndpoint? = null
                var epOut: UsbEndpoint? = null
                var epInt: UsbEndpoint? = null
                for (j in 0 until intf.endpointCount) {
                    val ep = intf.getEndpoint(j)
                    when {
                        ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK && ep.direction == UsbConstants.USB_DIR_IN -> epIn = ep
                        ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK && ep.direction == UsbConstants.USB_DIR_OUT -> epOut = ep
                        ep.type == UsbConstants.USB_ENDPOINT_XFER_INT && ep.direction == UsbConstants.USB_DIR_IN -> epInt = ep
                    }
                }
                if (epIn != null && epOut != null) return PtpEndpoints(intf, epIn, epOut, epInt)
            }
        }
        return null
    }

    companion object {
        const val SONY_VENDOR_ID = 0x054C
        private val EMPTY_PARAMS = IntArray(0)

        private const val TYPE_COMMAND = 1
        private const val TYPE_DATA = 2
        private const val TYPE_RESPONSE = 3
        private const val TYPE_EVENT = 4

        private const val EVENT_OBJECT_ADDED = 0x4002
        private const val EVENT_SONY_OBJECT_ADDED = 0xC201

        // Standard PTP Data Types
        private const val DT_INT8 = 0x0001
        private const val DT_UINT8 = 0x0002
        private const val DT_INT16 = 0x0003
        private const val DT_UINT16 = 0x0004
        private const val DT_INT32 = 0x0005
        private const val DT_UINT32 = 0x0006
        private const val DT_INT64 = 0x0007
        private const val DT_UINT64 = 0x0008
        private const val DT_INT128 = 0x0009
        private const val DT_UINT128 = 0x000A
        private const val DT_STR = 0xFFFF

        private const val OP_OPEN_SESSION = 0x1002
        private const val OP_CLOSE_SESSION = 0x1003
        private const val OP_GET_OBJECT_INFO = 0x1008
        private const val OP_GET_OBJECT = 0x1009
        private const val OP_GET_DEVICE_PROP_DESC = 0x1014
        private const val OP_SET_DEVICE_PROP_VALUE = 0x1016

        // Sony SDIO Opcodes
        private const val OP_SONY_SDIO_CONNECT = 0x9201
        private const val OP_SONY_SDIO_GET_EXT_DEVICE_INFO = 0x9202
        private const val OP_SONY_SET_EXT_DEVICE_PROP_VALUE = 0x9205
        private const val OP_SONY_SDIO_CONTROL_DEVICE = 0x9207
        private const val OP_SONY_GET_ALL_EXT_DEVICE_PROP_INFO = 0x9209

        private const val SONY_CAPTURE_OBJECT_HANDLE = 0xFFFFC001.toInt()
        private const val SONY_LIVE_VIEW_HANDLE = 0xFFFFC002.toInt()

        // Sony & Standard PTP Property Codes
        private const val PROP_WB_MODE = 0x5005
        private const val PROP_F_NUMBER = 0x5007              // Standard PTP F-Number / Aperture (UINT16, f*100)
        private const val PROP_FOCUS_MODE = 0x500A
        private const val PROP_EXPOSURE_PROGRAM = 0x500E      // Standard PTP Exposure Program Mode (M/A/S/P/Auto/Movie)
        private const val PROP_EXPOSURE_BIAS = 0x5010
        private const val PROP_SONY_SHUTTER_SPEED = 0xD20D
        private const val PROP_SONY_COLOR_TEMP = 0xD20F
        private const val PROP_SONY_FOCUS_INDICATION = 0xD213 // Read-only AF lock status (1=unlocked, 2=locked)
        private const val PROP_SONY_OBJECT_IN_MEMORY = 0xD215
        private const val PROP_SONY_ISO = 0xD21E
        private const val PROP_SONY_SAVE_DESTINATION = 0xD222
        private const val PROP_SONY_FOCUS_AREA = 0xD22C
        private const val PROP_SONY_SHUTTER_HALF = 0xD2C1
        private const val PROP_SONY_SHUTTER_FULL = 0xD2C2
        private const val PROP_SONY_MOVIE_REC = 0xD2C8
        private const val PROP_SONY_FOCUS_HOLD = 0xD2C9
        private const val PROP_SONY_FOCUS_POSITION = 0xD2DC

        private const val WB_COLOR_TEMP_MODE = 0x8012L

        private val KNOWN_PROPS = setOf(
            PROP_WB_MODE, PROP_F_NUMBER, PROP_FOCUS_MODE, PROP_EXPOSURE_PROGRAM, PROP_EXPOSURE_BIAS,
            PROP_SONY_SHUTTER_SPEED, PROP_SONY_COLOR_TEMP, PROP_SONY_FOCUS_INDICATION,
            PROP_SONY_OBJECT_IN_MEMORY, PROP_SONY_ISO, PROP_SONY_SAVE_DESTINATION,
            PROP_SONY_FOCUS_AREA, PROP_SONY_FOCUS_POSITION,
        )

        private const val RESP_OK = 0x2001
        private const val RESP_GENERAL_ERROR = 0x2002
        private const val RESP_OPERATION_NOT_SUPPORTED = 0x2005
        private const val RESP_PARAMETER_NOT_SUPPORTED = 0x2006
        private const val RESP_PROP_NOT_SUPPORTED = 0x200A
        private const val RESP_INVALID_PROP_VALUE = 0x201C
        private const val RESP_ACCESS_DENIED = 0x200F
        private const val RESP_DEVICE_BUSY = 0x2019
        private const val RESP_SESSION_ALREADY_OPEN = 0x201E
    }
}
