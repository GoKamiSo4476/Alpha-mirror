package com.example.core.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.StabilitySettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.cineLinkDataStore by preferencesDataStore(name = "cinelink_prefs")

class MonitorPreferences(private val context: Context) {
    private object Keys {
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val BIND_WIFI_NO_NET = booleanPreferencesKey("bind_wifi_no_net")
        val HIGH_PERF_WIFI_LOCK = booleanPreferencesKey("high_perf_wifi_lock")
        val FRAME_TIMEOUT_MS = intPreferencesKey("frame_timeout_ms")
        val MAX_RECONNECT_MS = intPreferencesKey("max_reconnect_ms")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val LOW_LATENCY_MODE = booleanPreferencesKey("low_latency_mode")
    }

    val stabilitySettings: Flow<StabilitySettings> = context.cineLinkDataStore.data.map { prefs ->
        StabilitySettings(
            autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
            bindWifiWithoutInternet = prefs[Keys.BIND_WIFI_NO_NET] ?: true,
            highPerfWifiLock = prefs[Keys.HIGH_PERF_WIFI_LOCK] ?: true,
            frameTimeoutMs = prefs[Keys.FRAME_TIMEOUT_MS] ?: 2500,
            maxReconnectDelayMs = prefs[Keys.MAX_RECONNECT_MS] ?: 5000,
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true,
            lowLatencyMode = prefs[Keys.LOW_LATENCY_MODE] ?: true,
        )
    }

    suspend fun updateStability(settings: StabilitySettings) {
        context.cineLinkDataStore.edit { prefs ->
            prefs[Keys.AUTO_RECONNECT] = settings.autoReconnect
            prefs[Keys.BIND_WIFI_NO_NET] = settings.bindWifiWithoutInternet
            prefs[Keys.HIGH_PERF_WIFI_LOCK] = settings.highPerfWifiLock
            prefs[Keys.FRAME_TIMEOUT_MS] = settings.frameTimeoutMs
            prefs[Keys.MAX_RECONNECT_MS] = settings.maxReconnectDelayMs
            prefs[Keys.KEEP_SCREEN_ON] = settings.keepScreenOn
            prefs[Keys.LOW_LATENCY_MODE] = settings.lowLatencyMode
        }
    }
}
