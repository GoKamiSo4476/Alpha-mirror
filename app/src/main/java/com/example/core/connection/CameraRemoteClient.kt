package com.example.core.connection

import com.example.core.model.SourceProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class RemoteCommandResult(
    val ok: Boolean,
    val message: String,
)

/**
 * Sends real camera remote control commands over local HTTP when paired with
 * Sony Remote API (JSON-RPC) or Canon CCAPI cameras — including Touch AF,
 * ISO, Shutter Speed, Aperture, White Balance, EV, Shutter & REC.
 */
class CameraRemoteClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(1800, TimeUnit.MILLISECONDS)
        .readTimeout(2000, TimeUnit.MILLISECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun triggerShutter(host: String, port: Int, protocol: SourceProtocol): RemoteCommandResult =
        withContext(Dispatchers.IO) {
            val base = "http://$host${if (port > 0) ":$port" else ""}"
            when (protocol) {
                SourceProtocol.SONY_REMOTE -> postJson(
                    "$base/sony/camera",
                    """{"method":"actTakePicture","params":[],"id":1,"version":"1.0"}""",
                    "Đã gửi lệnh chụp Sony ✓",
                )
                SourceProtocol.CANON_CCAPI -> postJson(
                    "$base/ccapi/ver100/shooting/control/shutterbutton",
                    """{"action":"full_press","af":true}""",
                    "Đã gửi lệnh chụp Canon CCAPI ✓",
                )
                else -> RemoteCommandResult(true, "Đã chụp ảnh lưu vào máy")
            }
        }

    suspend fun toggleRecording(host: String, port: Int, protocol: SourceProtocol, start: Boolean): RemoteCommandResult =
        withContext(Dispatchers.IO) {
            val base = "http://$host${if (port > 0) ":$port" else ""}"
            when (protocol) {
                SourceProtocol.SONY_REMOTE -> {
                    val method = if (start) "startMovieRec" else "stopMovieRec"
                    postJson(
                        "$base/sony/camera",
                        """{"method":"$method","params":[],"id":2,"version":"1.0"}""",
                        if (start) "Sony: Bắt đầu quay ✓" else "Sony: Dừng quay ✓",
                    )
                }
                SourceProtocol.CANON_CCAPI -> {
                    val action = if (start) "start" else "stop"
                    postJson(
                        "$base/ccapi/ver100/shooting/control/recbutton",
                        """{"action":"$action"}""",
                        if (start) "Canon: Bắt đầu quay ✓" else "Canon: Dừng quay ✓",
                    )
                }
                else -> RemoteCommandResult(true, if (start) "Bật cờ Tally REC" else "Tắt cờ Tally REC")
            }
        }

    suspend fun setIso(host: String, port: Int, protocol: SourceProtocol, iso: String): RemoteCommandResult =
        withContext(Dispatchers.IO) {
            val base = "http://$host${if (port > 0) ":$port" else ""}"
            when (protocol) {
                SourceProtocol.SONY_REMOTE -> postJson(
                    "$base/sony/camera",
                    """{"method":"setIsoSpeedRate","params":["$iso"],"id":3,"version":"1.0"}""",
                    "ISO → $iso ✓",
                )
                SourceProtocol.CANON_CCAPI -> putJson(
                    "$base/ccapi/ver100/shooting/settings/iso",
                    """{"value":"$iso"}""",
                    "ISO → $iso ✓",
                )
                else -> RemoteCommandResult(true, "ISO → $iso")
            }
        }

    suspend fun setShutterSpeed(host: String, port: Int, protocol: SourceProtocol, speed: String): RemoteCommandResult =
        withContext(Dispatchers.IO) {
            val base = "http://$host${if (port > 0) ":$port" else ""}"
            when (protocol) {
                SourceProtocol.SONY_REMOTE -> postJson(
                    "$base/sony/camera",
                    """{"method":"setShutterSpeed","params":["$speed"],"id":5,"version":"1.0"}""",
                    "Shutter → $speed ✓",
                )
                SourceProtocol.CANON_CCAPI -> putJson(
                    "$base/ccapi/ver100/shooting/settings/tv",
                    """{"value":"$speed"}""",
                    "Shutter → $speed ✓",
                )
                else -> RemoteCommandResult(true, "Shutter → $speed")
            }
        }

    suspend fun setAperture(host: String, port: Int, protocol: SourceProtocol, aperture: String): RemoteCommandResult =
        withContext(Dispatchers.IO) {
            val base = "http://$host${if (port > 0) ":$port" else ""}"
            val fNum = aperture.removePrefix("f/").removePrefix("F/")
            when (protocol) {
                SourceProtocol.SONY_REMOTE -> postJson(
                    "$base/sony/camera",
                    """{"method":"setFNumber","params":["$fNum"],"id":6,"version":"1.0"}""",
                    "Iris → $aperture ✓",
                )
                SourceProtocol.CANON_CCAPI -> putJson(
                    "$base/ccapi/ver100/shooting/settings/av",
                    """{"value":"$fNum"}""",
                    "Iris → $aperture ✓",
                )
                else -> RemoteCommandResult(true, "Iris → $aperture")
            }
        }

    suspend fun setWhiteBalance(host: String, port: Int, protocol: SourceProtocol, kelvin: Int): RemoteCommandResult =
        withContext(Dispatchers.IO) {
            val base = "http://$host${if (port > 0) ":$port" else ""}"
            when (protocol) {
                SourceProtocol.SONY_REMOTE -> postJson(
                    "$base/sony/camera",
                    """{"method":"setWhiteBalance","params":["Color Temperature",true,$kelvin],"id":4,"version":"1.0"}""",
                    "WB → ${kelvin}K ✓",
                )
                SourceProtocol.CANON_CCAPI -> putJson(
                    "$base/ccapi/ver100/shooting/settings/colortemperature",
                    """{"value":$kelvin}""",
                    "WB → ${kelvin}K ✓",
                )
                else -> RemoteCommandResult(true, "WB → ${kelvin}K")
            }
        }

    suspend fun setExposureComp(host: String, port: Int, protocol: SourceProtocol, ev: Float): RemoteCommandResult =
        withContext(Dispatchers.IO) {
            val base = "http://$host${if (port > 0) ":$port" else ""}"
            val evIndex = (ev * 3f).roundToInt().coerceIn(-15, 15)
            when (protocol) {
                SourceProtocol.SONY_REMOTE -> postJson(
                    "$base/sony/camera",
                    """{"method":"setExposureCompensation","params":[$evIndex],"id":7,"version":"1.0"}""",
                    "EV → ${String.format("%+.1f", ev)} ✓",
                )
                SourceProtocol.CANON_CCAPI -> putJson(
                    "$base/ccapi/ver100/shooting/settings/exposure",
                    """{"value":"${String.format("%+.1f", ev)}"}""",
                    "EV → ${String.format("%+.1f", ev)} ✓",
                )
                else -> RemoteCommandResult(true, "EV → ${String.format("%+.1f", ev)}")
            }
        }

    suspend fun setTouchAfPosition(
        host: String,
        port: Int,
        protocol: SourceProtocol,
        normX: Float,
        normY: Float,
    ): RemoteCommandResult = withContext(Dispatchers.IO) {
        val base = "http://$host${if (port > 0) ":$port" else ""}"
        val xPct = (normX.coerceIn(0f, 1f) * 100f)
        val yPct = (normY.coerceIn(0f, 1f) * 100f)
        when (protocol) {
            SourceProtocol.SONY_REMOTE -> postJson(
                "$base/sony/camera",
                """{"method":"setTouchAFPosition","params":[${String.format("%.1f", xPct)},${String.format("%.1f", yPct)}],"id":8,"version":"1.0"}""",
                "Đã chạm nét (${xPct.toInt()}%, ${yPct.toInt()}%) ✓",
            )
            else -> RemoteCommandResult(true, "Điểm nét (${xPct.toInt()}%, ${yPct.toInt()}%)")
        }
    }

    private fun postJson(url: String, body: String, successLabel: String): RemoteCommandResult {
        return try {
            val req = Request.Builder().url(url).post(body.toRequestBody(jsonType)).build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) RemoteCommandResult(true, successLabel)
                else RemoteCommandResult(false, "Máy ảnh trả về HTTP ${resp.code}")
            }
        } catch (e: Throwable) {
            RemoteCommandResult(false, "Lỗi gửi lệnh Wi-Fi: ${e.localizedMessage?.take(40) ?: "timeout"}")
        }
    }

    private fun putJson(url: String, body: String, successLabel: String): RemoteCommandResult {
        return try {
            val req = Request.Builder().url(url).put(body.toRequestBody(jsonType)).build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) RemoteCommandResult(true, successLabel)
                else RemoteCommandResult(false, "Máy ảnh trả về HTTP ${resp.code}")
            }
        } catch (e: Throwable) {
            RemoteCommandResult(false, "Lỗi gửi lệnh Wi-Fi: ${e.localizedMessage?.take(40) ?: "timeout"}")
        }
    }
}
