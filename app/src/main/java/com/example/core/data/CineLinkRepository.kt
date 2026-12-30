package com.example.core.data

import com.example.core.model.SourceProtocol
import kotlinx.coroutines.flow.Flow

class CineLinkRepository(
    private val database: CineLinkDatabase,
    private val preferences: MonitorPreferences,
) {
    val profiles: Flow<List<CameraProfileEntity>> = database.cameraProfileDao().observeAll()
    val logs: Flow<List<ConnectionLogEntity>> = database.connectionLogDao().observeRecent()
    val snapshots: Flow<List<SavedSnapshotEntity>> = database.snapshotDao().observeAll()
    val customLuts: Flow<List<CustomLutEntity>> = database.customLutDao().observeAll()
    val stabilitySettings = preferences.stabilitySettings

    suspend fun seedDefaultsIfEmpty() {
        if (database.cameraProfileDao().count() == 0) {
            val defaults = listOf(
                CameraProfileEntity(
                    name = "Sony Alpha (USB PC Remote)",
                    protocol = SourceProtocol.SONY_USB_PTP.name,
                    host = "usb",
                    port = 0,
                    streamPath = "",
                    isDefault = true,
                ),
                CameraProfileEntity(
                    name = "Sony Alpha (Wi-Fi Direct)",
                    protocol = SourceProtocol.SONY_REMOTE.name,
                    host = "192.168.122.1",
                    port = 8080,
                    streamPath = "/liveview/liveviewstream",
                ),
                CameraProfileEntity(
                    name = "Canon EOS CCAPI",
                    protocol = SourceProtocol.CANON_CCAPI.name,
                    host = "192.168.1.1",
                    port = 8080,
                    streamPath = "/ccapi/ver100/shooting/liveview/flip",
                ),
                CameraProfileEntity(
                    name = "GoPro / IP / OBS MJPEG",
                    protocol = SourceProtocol.MJPEG_HTTP.name,
                    host = "192.168.0.10",
                    port = 8080,
                    streamPath = "/video",
                ),
                CameraProfileEntity(
                    name = "Card Capture HDMI-USB / UVC",
                    protocol = SourceProtocol.CAMERAX_UVC.name,
                    host = "local",
                    port = 0,
                    streamPath = "",
                ),
            )
            defaults.forEach { database.cameraProfileDao().upsert(it) }
            addLog("INFO", "Hệ thống", "Khởi tạo CineLink sẵn sàng với Sony USB PTP, Wi-Fi & UVC.")
        }
    }

    suspend fun saveProfile(profile: CameraProfileEntity): Long =
        database.cameraProfileDao().upsert(profile)

    suspend fun markProfileConnected(id: Long) =
        database.cameraProfileDao().markConnected(id, System.currentTimeMillis())

    suspend fun deleteProfile(id: Long) =
        database.cameraProfileDao().deleteById(id)

    suspend fun addLog(level: String, source: String, message: String) {
        database.connectionLogDao().insert(
            ConnectionLogEntity(
                timestampMs = System.currentTimeMillis(),
                level = level,
                source = source,
                message = message,
            )
        )
    }

    suspend fun clearLogs() = database.connectionLogDao().clearAll()

    suspend fun saveSnapshotRecord(record: SavedSnapshotEntity): Long =
        database.snapshotDao().insert(record)

    suspend fun deleteSnapshot(id: Long) =
        database.snapshotDao().deleteById(id)

    suspend fun saveCustomLut(lut: CustomLutEntity) =
        database.customLutDao().upsert(lut)

    suspend fun deleteCustomLut(id: String) =
        database.customLutDao().deleteById(id)

    suspend fun updateStability(settings: com.example.core.model.StabilitySettings) =
        preferences.updateStability(settings)
}
