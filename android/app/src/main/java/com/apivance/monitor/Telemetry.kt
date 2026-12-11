package com.apivance.monitor

import java.time.Instant
import org.json.JSONObject

data class ClimateReading(val status: String, val temperature: Double?, val humidity: Double?)
data class WeightReading(
    val status: String, val kilograms: Double?, val raw: Double?, val minimum: Double?,
    val maximum: Double?, val range: Double?, val tare: Long, val factor: Double?,
    val reference: Double, val gain: Int, val calibrated: Boolean, val provisional: Boolean,
    val profileVersion: Int, val profileChecksum: String?,
)
data class AccelerationReading(val status: String, val x: Double?, val y: Double?, val z: Double?, val magnitude: Double?, val rate: Int)
data class AudioReading(val status: String, val channel0: Double?, val channel1: Double?, val rate: Int, val words: Int)
data class TelemetryReading(
    val deviceId: String, val deviceName: String, val receivedAt: Instant, val sampledAt: Instant, val serverTime: Instant,
    val bootId: String, val sequence: Long, val uptimeMs: Long, val intervalMs: Long,
    val brood: ClimateReading, val upper: ClimateReading, val weight: WeightReading,
    val acceleration: AccelerationReading, val audio: AudioReading, val rssi: Double?,
    val stationIp: String? = null,
) {
    fun receptionAgeMs(elapsedSinceMessageMs: Long) =
        (java.time.Duration.between(receivedAt, serverTime).toMillis() + elapsedSinceMessageMs).coerceAtLeast(0)

    fun isFresh(elapsedSinceMessageMs: Long): Boolean {
        val sampleAge = java.time.Duration.between(sampledAt, serverTime).toMillis() + elapsedSinceMessageMs
        return receptionAgeMs(elapsedSinceMessageMs) <= 10_000 && sampleAge in -5_000..15_000
    }
}

private fun JSONObject.finite(name: String): Double? = if (!has(name) || isNull(name)) null else optDouble(name).takeIf { it.isFinite() }
private fun JSONObject.climate(): ClimateReading = ClimateReading(getString("status"), finite("temperature_c"), finite("humidity_rh"))

object TelemetryParser {
    fun parse(message: String): TelemetryReading? {
        val root = JSONObject(message)
        if (root.optString("type") !in setOf("snapshot", "telemetry")) return null
        if (root.isNull("reading") || !root.has("reading")) return null
        val row = root.getJSONObject("reading")
        val p = row.getJSONObject("payload")
        require(p.getInt("schema_version") == 1) { "Versión de lectura no soportada" }
        val w = p.getJSONObject("weight")
        val a = p.getJSONObject("acceleration")
        val sound = p.getJSONObject("audio")
        val weightStatus = w.getString("status")
        val calibrated = w.getBoolean("calibrated")
        return TelemetryReading(
            deviceId = p.getString("device_id"),
            deviceName = root.getJSONObject("device").getString("name"),
            receivedAt = Instant.parse(row.getString("received_at")),
            sampledAt = Instant.parse(p.getString("sampled_at")),
            serverTime = Instant.parse(root.getString("server_time")),
            bootId = p.getString("boot_id"), sequence = p.getLong("sequence"),
            uptimeMs = p.getLong("uptime_ms"), intervalMs = p.getLong("interval_ms"),
            brood = p.getJSONObject("brood").climate(), upper = p.getJSONObject("upper").climate(),
            weight = WeightReading(
                weightStatus, if (weightStatus == "ok" && calibrated) w.finite("kg") else null,
                w.finite("raw"), w.finite("min"), w.finite("max"), w.finite("range"),
                w.getLong("tare"), w.finite("counts_per_kg"), w.getDouble("reference_kg"),
                w.getInt("gain"), calibrated, w.getBoolean("provisional"), w.getInt("profile_version"),
                if (w.isNull("profile_checksum")) null else w.optString("profile_checksum").takeIf { it.isNotEmpty() },
            ),
            acceleration = AccelerationReading(a.getString("status"), a.finite("x_ms2"), a.finite("y_ms2"), a.finite("z_ms2"), a.finite("magnitude_ms2"), a.getInt("output_rate_hz")),
            audio = AudioReading(sound.getString("status"), sound.finite("rms_channel0"), sound.finite("rms_channel1"), sound.getInt("sample_rate_hz"), sound.getInt("words")),
            rssi = p.getJSONObject("network").finite("rssi_dbm"),
            stationIp = p.getJSONObject("network").optString("ip").takeIf { it.isNotBlank() },
        )
    }
}
