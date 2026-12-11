package com.apivance.monitor.settings

import android.content.Context
import com.apivance.monitor.analytics.Threshold
import com.apivance.monitor.history.Metric
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    val darkTheme: Boolean = true,
    val notificationsEnabled: Boolean = false,
    val thresholds: Map<Metric, Threshold> = SettingsStore.defaultThresholds(),
)

/**
 * Preferencias locales (SharedPreferences). Los límites de alerta son del usuario: los valores
 * iniciales son orientativos y vienen desactivados salvo los de climatización de cría.
 */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("apivance_settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    companion object {
        fun defaultThresholds(): Map<Metric, Threshold> = Metric.entries.associateWith { m ->
            when (m) {
                Metric.BROOD_TEMP -> Threshold(m, true, 32.0, 37.0)
                Metric.BROOD_RH -> Threshold(m, true, 40.0, 85.0)
                Metric.UPPER_TEMP -> Threshold(m, false, 10.0, 40.0)
                Metric.UPPER_RH -> Threshold(m, false, 30.0, 90.0)
                Metric.THERMAL_DELTA -> Threshold(m, false, null, 12.0)
                Metric.WEIGHT -> Threshold(m, false, 5.0, 150.0)
                Metric.ACCEL -> Threshold(m, false, null, 12.0)
                Metric.AUDIO_BROOD, Metric.AUDIO_ENTRANCE -> Threshold(m, false, null, 8000.0)
                Metric.RSSI -> Threshold(m, true, -80.0, null)
            }
        }
    }

    private fun load(): AppSettings {
        val defaults = defaultThresholds()
        return AppSettings(
            darkTheme = prefs.getBoolean("dark_theme", true),
            notificationsEnabled = prefs.getBoolean("notifications", false),
            thresholds = Metric.entries.associateWith { m ->
                val d = defaults.getValue(m)
                Threshold(
                    m,
                    prefs.getBoolean("th_${m.key}_on", d.enabled),
                    readDouble("th_${m.key}_min", d.min),
                    readDouble("th_${m.key}_max", d.max),
                )
            },
        )
    }

    private fun readDouble(key: String, default: Double?): Double? = when {
        !prefs.contains(key) -> default
        prefs.getString(key, null).isNullOrBlank() -> null
        else -> prefs.getString(key, null)?.toDoubleOrNull() ?: default
    }

    fun setDarkTheme(enabled: Boolean) {
        prefs.edit().putBoolean("dark_theme", enabled).apply()
        _settings.value = _settings.value.copy(darkTheme = enabled)
    }

    fun setNotifications(enabled: Boolean) {
        prefs.edit().putBoolean("notifications", enabled).apply()
        _settings.value = _settings.value.copy(notificationsEnabled = enabled)
    }

    fun setThreshold(t: Threshold) {
        val k = t.metric.key
        prefs.edit()
            .putBoolean("th_${k}_on", t.enabled)
            .putString("th_${k}_min", t.min?.toString() ?: "")
            .putString("th_${k}_max", t.max?.toString() ?: "")
            .apply()
        _settings.value = _settings.value.copy(thresholds = _settings.value.thresholds + (t.metric to t))
    }

    fun resetThresholds() {
        val e = prefs.edit()
        Metric.entries.forEach { m -> listOf("_on", "_min", "_max").forEach { e.remove("th_${m.key}$it") } }
        e.apply()
        _settings.value = _settings.value.copy(thresholds = defaultThresholds())
    }
}
