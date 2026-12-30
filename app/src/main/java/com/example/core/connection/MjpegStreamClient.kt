package com.example.core.connection

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.core.model.ConnectionStatus
import com.example.core.model.SourceProtocol
import com.example.core.model.StabilitySettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.min
import kotlin.random.Random

data class StreamFrameEvent(
    val bitmap: Bitmap,
    val latencyMs: Long,
    val jitterMs: Long,
    val fps: Float,
    val bitrateKbps: Int,
    val droppedFrames: Long,
)

/**
 * High-stability MJPEG & HTTP Snapshot live-view client supporting:
 * - Standard multipart/x-mixed-replace MJPEG streams
 * - Raw JPEG SOI (0xFF 0xD8) .. EOI (0xFF 0xD9) scanner (Sony/custom streams)
 * - Automatic fallback to polled HTTP snapshot (Canon CCAPI / IP JPEG cams)
 * - Exponential backoff with jitter and stalled-frame watchdog
 */
class MjpegStreamClient {

    interface Listener {
        fun onStatus(status: ConnectionStatus, detail: String, reconnectAttempt: Int)
        fun onFrame(event: StreamFrameEvent)
    }

    private fun buildClient(timeoutMs: Int): OkHttpClient {
        val safeTimeout = timeoutMs.coerceIn(1000, 15000).toLong()
        return OkHttpClient.Builder()
            .connectTimeout(safeTimeout, TimeUnit.MILLISECONDS)
            .readTimeout(safeTimeout, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    suspend fun streamLoop(
        url: String,
        protocol: SourceProtocol,
        stability: StabilitySettings,
        listener: Listener,
    ) = withContext(Dispatchers.IO) {
        val client = buildClient(stability.frameTimeoutMs)
        var attempt = 0
        var totalDropped = 0L
        var lastFrameTs = 0L
        var lastDeltaMs = 0L
        var windowStart = System.currentTimeMillis()
        var windowFrames = 0
        var windowBytes = 0L
        var smoothedFps = 0f

        listener.onStatus(ConnectionStatus.CONNECTING, "Đang mở luồng $url", 0)

        while (currentCoroutineContext().isActive) {
            try {
                if (protocol == SourceProtocol.HTTP_SNAPSHOT || protocol == SourceProtocol.CANON_CCAPI) {
                    runSnapshotPolling(
                        client = client,
                        url = url,
                        listener = listener,
                        onConnected = {
                            if (attempt > 0 || lastFrameTs == 0L) {
                                listener.onStatus(ConnectionStatus.CONNECTED, "Luồng HTTP ổn định", attempt)
                            }
                            attempt = 0
                        },
                        onFrameBytes = { bytes, rttMs ->
                            val bmp = decodeJpeg(bytes, stability.lowLatencyMode)
                            if (bmp != null) {
                                val now = System.currentTimeMillis()
                                val delta = if (lastFrameTs > 0) now - lastFrameTs else rttMs
                                val jitter = if (lastDeltaMs > 0) abs(delta - lastDeltaMs) else 0L
                                lastDeltaMs = delta
                                lastFrameTs = now
                                windowFrames++
                                windowBytes += bytes.size
                                val elapsed = now - windowStart
                                if (elapsed >= 750) {
                                    smoothedFps = (windowFrames * 1000f) / elapsed
                                    val kbps = ((windowBytes * 8L) / elapsed).toInt()
                                    windowStart = now
                                    windowFrames = 0
                                    windowBytes = 0L
                                    listener.onFrame(
                                        StreamFrameEvent(bmp, rttMs, jitter, smoothedFps, kbps, totalDropped)
                                    )
                                } else {
                                    listener.onFrame(
                                        StreamFrameEvent(bmp, rttMs, jitter, smoothedFps, ((bytes.size * 8L) / delta.coerceAtLeast(1L)).toInt(), totalDropped)
                                    )
                                }
                            } else {
                                totalDropped++
                            }
                        },
                    )
                } else {
                    val req = Request.Builder()
                        .url(url)
                        .header("Connection", "keep-alive")
                        .header("Accept", "multipart/x-mixed-replace, image/jpeg, */*")
                        .build()

                    val reqStart = System.currentTimeMillis()
                    client.newCall(req).execute().use { response ->
                        if (!response.isSuccessful) {
                            throw IllegalStateException("HTTP ${response.code}: ${response.message}")
                        }
                        val contentType = response.header("Content-Type").orEmpty().lowercase()
                        val body = response.body ?: throw IllegalStateException("Phản hồi rỗng từ máy ảnh")

                        // If camera returned a single JPEG image instead of multipart stream, switch seamlessly to polling
                        if (contentType.contains("image/jpeg") && !contentType.contains("multipart")) {
                            val firstBytes = body.bytes()
                            val rtt = System.currentTimeMillis() - reqStart
                            decodeJpeg(firstBytes, stability.lowLatencyMode)?.let { bmp ->
                                listener.onStatus(ConnectionStatus.CONNECTED, "Chế độ kéo JPEG trực tiếp", attempt)
                                attempt = 0
                                listener.onFrame(StreamFrameEvent(bmp, rtt, 0L, 1f, 0, totalDropped))
                            }
                            runSnapshotPolling(
                                client = client,
                                url = url,
                                listener = listener,
                                onConnected = {},
                                onFrameBytes = { bytes, pollRtt ->
                                    val bmp = decodeJpeg(bytes, stability.lowLatencyMode)
                                    if (bmp != null) {
                                        val now = System.currentTimeMillis()
                                        val delta = if (lastFrameTs > 0) now - lastFrameTs else pollRtt
                                        val jitter = if (lastDeltaMs > 0) abs(delta - lastDeltaMs) else 0L
                                        lastDeltaMs = delta
                                        lastFrameTs = now
                                        windowFrames++
                                        windowBytes += bytes.size
                                        val elapsed = now - windowStart
                                        if (elapsed >= 750) {
                                            smoothedFps = (windowFrames * 1000f) / elapsed
                                            windowStart = now
                                            windowFrames = 0
                                            windowBytes = 0L
                                        }
                                        listener.onFrame(
                                            StreamFrameEvent(bmp, pollRtt, jitter, smoothedFps, ((bytes.size * 8L) / delta.coerceAtLeast(1L)).toInt(), totalDropped)
                                        )
                                    } else {
                                        totalDropped++
                                    }
                                },
                            )
                            return@use
                        }

                        listener.onStatus(ConnectionStatus.CONNECTED, "Luồng MJPEG trực tiếp đang chạy", attempt)
                        attempt = 0

                        val bis = BufferedInputStream(body.byteStream(), 32 * 1024)
                        val frameBuffer = ByteArrayOutputStream(128 * 1024)
                        var prev = -1
                        var inJpeg = false
                        var frameStartTs = System.currentTimeMillis()

                        while (currentCoroutineContext().isActive) {
                            val b = bis.read()
                            if (b == -1) {
                                throw IllegalStateException("Máy ảnh đã đóng luồng video")
                            }
                            if (!inJpeg) {
                                if (prev == 0xFF && b == 0xD8) {
                                    inJpeg = true
                                    frameStartTs = System.currentTimeMillis()
                                    frameBuffer.reset()
                                    frameBuffer.write(0xFF)
                                    frameBuffer.write(0xD8)
                                }
                            } else {
                                frameBuffer.write(b)
                                if (frameBuffer.size() > 6 * 1024 * 1024) {
                                    // Guard against corrupted boundary
                                    inJpeg = false
                                    frameBuffer.reset()
                                    totalDropped++
                                } else if (prev == 0xFF && b == 0xD9) {
                                    val bytes = frameBuffer.toByteArray()
                                    inJpeg = false
                                    val now = System.currentTimeMillis()
                                    val decodeStart = now
                                    val bmp = decodeJpeg(bytes, stability.lowLatencyMode)
                                    if (bmp != null) {
                                        val latency = (System.currentTimeMillis() - decodeStart) + (now - frameStartTs).coerceAtLeast(1L)
                                        val delta = if (lastFrameTs > 0) now - lastFrameTs else 33L
                                        val jitter = if (lastDeltaMs > 0) abs(delta - lastDeltaMs) else 0L
                                        lastDeltaMs = delta
                                        lastFrameTs = now
                                        windowFrames++
                                        windowBytes += bytes.size
                                        val elapsed = now - windowStart
                                        if (elapsed >= 600) {
                                            smoothedFps = (windowFrames * 1000f) / elapsed
                                            val kbps = ((windowBytes * 8L) / elapsed).toInt()
                                            windowStart = now
                                            windowFrames = 0
                                            windowBytes = 0L
                                            listener.onFrame(
                                                StreamFrameEvent(bmp, latency, jitter, smoothedFps, kbps, totalDropped)
                                            )
                                        } else {
                                            val instantKbps = ((bytes.size * 8L) / delta.coerceAtLeast(1L)).toInt()
                                            listener.onFrame(
                                                StreamFrameEvent(bmp, latency, jitter, smoothedFps, instantKbps, totalDropped)
                                            )
                                        }
                                    } else {
                                        totalDropped++
                                    }
                                }
                            }
                            prev = b
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                if (!currentCoroutineContext().isActive) break
                val msg = e.localizedMessage?.take(80) ?: "Lỗi kết nối"
                if (!stability.autoReconnect) {
                    listener.onStatus(ConnectionStatus.FAILED, msg, attempt)
                    break
                }
                attempt++
                totalDropped++
                val baseDelay = min(500L * (1L shl min(attempt - 1, 4)), stability.maxReconnectDelayMs.toLong())
                val jitterDelay = baseDelay + Random.nextLong(80L, 280L)
                listener.onStatus(
                    ConnectionStatus.RECONNECTING,
                    "Mất tín hiệu ($msg). Thử lại lần #$attempt sau ${jitterDelay}ms...",
                    attempt,
                )
                delay(jitterDelay)
            }
        }
    }

    private suspend fun runSnapshotPolling(
        client: OkHttpClient,
        url: String,
        listener: Listener,
        onConnected: () -> Unit,
        onFrameBytes: (ByteArray, Long) -> Unit,
    ) {
        var connectedNotified = false
        while (currentCoroutineContext().isActive) {
            val start = System.currentTimeMillis()
            val req = Request.Builder()
                .url(url)
                .header("Cache-Control", "no-cache")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("HTTP ${resp.code}")
                }
                val bytes = resp.body?.bytes() ?: throw IllegalStateException("JPEG rỗng")
                val rtt = System.currentTimeMillis() - start
                if (!connectedNotified) {
                    connectedNotified = true
                    onConnected()
                }
                onFrameBytes(bytes, rtt)
            }
            // Minimal pacing yield for maximum live-view FPS
            delay(4L)
        }
    }

    private fun decodeJpeg(bytes: ByteArray, lowLatency: Boolean): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = if (lowLatency) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
                inMutable = true
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: Throwable) {
            null
        }
    }
}
