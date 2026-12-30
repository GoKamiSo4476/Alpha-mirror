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
import com.example.core.model.StabilitySettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Pure-Kotlin UVC (USB Video Class) Bulk MJPEG capture driver.
 * Parses real USB Video Streaming descriptors, negotiates VS_PROBE_CONTROL &
 * VS_COMMIT_CONTROL via USB control transfers, and reads MJPEG frames directly
 * from Bulk video IN endpoints (zero native .so dependency).
 *
 * For Isochronous-only UVC devices (not exposed by Android Java UsbDeviceConnection),
 * reports a clear diagnostic so the app can check CameraX External HAL or guide Sony
 * users to switch to "PC Remote (PTP)" mode over USB.
 */
class UvcUsbStreamClient(private val usbManager: UsbManager) {

    interface Listener {
        fun onStatus(status: ConnectionStatus, detail: String)
        fun onFrame(event: StreamFrameEvent)
        fun onUnsupportedIsochronous(detail: String)
    }

    private data class UvcNegotiation(
        val vsInterface: UsbInterface,
        val vsInterfaceNumber: Int,
        val bulkInEndpoint: UsbEndpoint?,
        val mjpegFormatIndex: Int,
        val mjpegFrameIndex: Int,
        val frameWidth: Int,
        val frameHeight: Int,
    )

    suspend fun streamBulkUvc(
        device: UsbDevice,
        stability: StabilitySettings,
        listener: Listener,
    ) = withContext(Dispatchers.IO) {
        if (!usbManager.hasPermission(device)) {
            listener.onStatus(ConnectionStatus.FAILED, "Chưa cấp quyền USB cho ${device.productName ?: "thiết bị UVC"}.")
            return@withContext
        }

        val conn = usbManager.openDevice(device)
        if (conn == null) {
            listener.onStatus(ConnectionStatus.FAILED, "Không thể mở kết nối USB tới thiết bị UVC.")
            return@withContext
        }

        val info = inspectDescriptors(device, conn.rawDescriptors)
        if (info == null) {
            conn.close()
            listener.onUnsupportedIsochronous(
                "Không tìm thấy giao diện Video Streaming (UVC) hợp lệ. Nếu dùng máy ảnh Sony, hãy đổi USB Mode sang 'PC Remote'."
            )
            return@withContext
        }

        if (info.bulkInEndpoint == null) {
            conn.close()
            listener.onUnsupportedIsochronous(
                "Thiết bị UVC này dùng đường truyền Isochronous (không có Bulk endpoint) nên Android USB API không đọc trực tiếp được. Hãy đổi máy ảnh Sony sang chế độ 'PC Remote' (PTP) để CineLink bắt Live View ngay qua cáp USB!"
            )
            return@withContext
        }

        var dropped = 0L
        var lastFrameTs = 0L
        var lastDeltaMs = 0L
        var windowStart = System.currentTimeMillis()
        var windowFrames = 0
        var windowBytes = 0L
        var smoothedFps = 0f

        try {
            if (!conn.claimInterface(info.vsInterface, true)) {
                listener.onStatus(ConnectionStatus.FAILED, "Không thể claim giao diện UVC Video Streaming.")
                return@withContext
            }

            // Negotiate UVC VS_PROBE_CONTROL -> VS_COMMIT_CONTROL (26-byte UVC 1.0/1.1 struct)
            val probe = ByteArray(26)
            ByteBuffer.wrap(probe).order(ByteOrder.LITTLE_ENDIAN).apply {
                putShort(0) // bmHint
                put(info.mjpegFormatIndex.toByte())
                put(info.mjpegFrameIndex.toByte())
                putInt(333333) // 30 fps interval (100ns units)
            }

            val reqTypeOut = UsbConstants.USB_TYPE_CLASS or 0x01 // Interface
            val reqTypeIn = UsbConstants.USB_DIR_IN or UsbConstants.USB_TYPE_CLASS or 0x01
            val wIndex = info.vsInterfaceNumber

            conn.controlTransfer(reqTypeOut, SET_CUR, VS_PROBE_CONTROL, wIndex, probe, probe.size, 1000)
            conn.controlTransfer(reqTypeIn, GET_CUR, VS_PROBE_CONTROL, wIndex, probe, probe.size, 1000)
            val commitRes = conn.controlTransfer(reqTypeOut, SET_CUR, VS_COMMIT_CONTROL, wIndex, probe, probe.size, 1000)
            if (commitRes < 0) {
                throw IllegalStateException("UVC VS_COMMIT_CONTROL bị từ chối ($commitRes)")
            }

            listener.onStatus(
                ConnectionStatus.CONNECTED,
                "Đang nhận luồng UVC Bulk MJPEG ${info.frameWidth}×${info.frameHeight}",
            )

            val epIn = info.bulkInEndpoint
            val transferBuf = ByteArray(16 * 1024)
            val frameBuf = ByteArrayOutputStream(256 * 1024)
            var inJpeg = false
            var prev = -1
            var frameStartTs = System.currentTimeMillis()
            val timeoutMs = stability.frameTimeoutMs.coerceIn(1500, 6000)

            while (currentCoroutineContext().isActive) {
                val n = conn.bulkTransfer(epIn, transferBuf, transferBuf.size, timeoutMs)
                if (n < 0) {
                    delay(20L)
                    continue
                }
                if (n <= 2) continue

                // First bytes contain UVC Payload Header (headerLen = byte[0])
                val hdrLen = (transferBuf[0].toInt() and 0xFF).coerceAtLeast(2)
                if (hdrLen >= n) continue
                val bmHeaderInfo = transferBuf[1].toInt() and 0xFF
                val isEof = (bmHeaderInfo and 0x02) != 0

                for (i in hdrLen until n) {
                    val b = transferBuf[i].toInt() and 0xFF
                    if (!inJpeg) {
                        if (prev == 0xFF && b == 0xD8) {
                            inJpeg = true
                            frameStartTs = System.currentTimeMillis()
                            frameBuf.reset()
                            frameBuf.write(0xFF)
                            frameBuf.write(0xD8)
                        }
                    } else {
                        frameBuf.write(b)
                        if (frameBuf.size() > 6 * 1024 * 1024) {
                            inJpeg = false
                            frameBuf.reset()
                            dropped++
                        } else if (prev == 0xFF && b == 0xD9) {
                            val bytes = frameBuf.toByteArray()
                            inJpeg = false
                            frameBuf.reset()
                            val bmp = decodeJpeg(bytes, stability.lowLatencyMode)
                            if (bmp != null) {
                                val now = System.currentTimeMillis()
                                val lat = (now - frameStartTs).coerceAtLeast(1L)
                                val delta = if (lastFrameTs > 0) now - lastFrameTs else lat
                                val jitter = if (lastDeltaMs > 0) abs(delta - lastDeltaMs) else 0L
                                lastDeltaMs = delta
                                lastFrameTs = now
                                windowFrames++
                                windowBytes += bytes.size
                                val elapsed = now - windowStart
                                val kbps = if (elapsed >= 600) {
                                    smoothedFps = (windowFrames * 1000f) / elapsed
                                    val r = ((windowBytes * 8L) / elapsed).toInt()
                                    windowStart = now
                                    windowFrames = 0
                                    windowBytes = 0L
                                    r
                                } else {
                                    ((bytes.size * 8L) / delta.coerceAtLeast(1L)).toInt()
                                }
                                listener.onFrame(StreamFrameEvent(bmp, lat, jitter, smoothedFps, kbps, dropped))
                            } else {
                                dropped++
                            }
                        }
                    }
                    prev = b
                }

                if (isEof && inJpeg && frameBuf.size() > 1000) {
                    val bytes = frameBuf.toByteArray()
                    inJpeg = false
                    frameBuf.reset()
                    decodeJpeg(bytes, stability.lowLatencyMode)?.let { bmp ->
                        listener.onFrame(StreamFrameEvent(bmp, 25L, 0L, smoothedFps, 0, dropped))
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            listener.onStatus(ConnectionStatus.FAILED, "UVC Bulk lỗi: ${e.localizedMessage?.take(80) ?: "unknown"}")
        } finally {
            try {
                conn.releaseInterface(info.vsInterface)
                conn.close()
            } catch (_: Throwable) {
            }
        }
    }

    private fun inspectDescriptors(device: UsbDevice, raw: ByteArray?): UvcNegotiation? {
        var vsIntf: UsbInterface? = null
        var bulkIn: UsbEndpoint? = null

        for (i in 0 until device.interfaceCount) {
            val intf = device.getInterface(i)
            if (intf.interfaceClass == 14 && intf.interfaceSubclass == 2) {
                vsIntf = intf
                for (j in 0 until intf.endpointCount) {
                    val ep = intf.getEndpoint(j)
                    if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK &&
                        ep.direction == UsbConstants.USB_DIR_IN
                    ) {
                        bulkIn = ep
                        break
                    }
                }
                if (bulkIn != null) break
            }
        }
        val selectedIntf = vsIntf ?: return null

        var mjpegFmtIdx = 1
        var mjpegFrameIdx = 1
        var bestW = 1280
        var bestH = 720
        if (raw != null) {
            var pos = 0
            var currentFmt = -1
            var foundMjpegFmt = false
            while (pos + 2 <= raw.size) {
                val len = raw[pos].toInt() and 0xFF
                if (len < 2 || pos + len > raw.size) break
                val descType = raw[pos + 1].toInt() and 0xFF
                if (descType == 0x24 && len >= 4) { // CS_INTERFACE
                    val subType = raw[pos + 2].toInt() and 0xFF
                    if (subType == 0x06) { // VS_FORMAT_MJPEG
                        mjpegFmtIdx = raw[pos + 3].toInt() and 0xFF
                        currentFmt = mjpegFmtIdx
                        foundMjpegFmt = true
                    } else if (subType == 0x07 && len >= 9 && (!foundMjpegFmt || currentFmt == mjpegFmtIdx)) {
                        // VS_FRAME_MJPEG
                        val fIdx = raw[pos + 3].toInt() and 0xFF
                        val w = (raw[pos + 5].toInt() and 0xFF) or ((raw[pos + 6].toInt() and 0xFF) shl 8)
                        val h = (raw[pos + 7].toInt() and 0xFF) or ((raw[pos + 8].toInt() and 0xFF) shl 8)
                        if (w in 320..1920 && h in 240..1080) {
                            mjpegFrameIdx = fIdx
                            bestW = w
                            bestH = h
                            if (w in 640..1280) break
                        }
                    }
                }
                pos += len
            }
        }

        return UvcNegotiation(
            vsInterface = selectedIntf,
            vsInterfaceNumber = selectedIntf.id,
            bulkInEndpoint = bulkIn,
            mjpegFormatIndex = mjpegFmtIdx,
            mjpegFrameIndex = mjpegFrameIdx,
            frameWidth = bestW,
            frameHeight = bestH,
        )
    }

    private fun decodeJpeg(bytes: ByteArray, lowLatency: Boolean): Bitmap? = try {
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = if (lowLatency) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
            inMutable = true
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    } catch (_: Throwable) {
        null
    }

    companion object {
        private const val SET_CUR = 0x01
        private const val GET_CUR = 0x81
        private const val VS_PROBE_CONTROL = 0x0100
        private const val VS_COMMIT_CONTROL = 0x0200
    }
}
