package com.apivance.monitor.history

import com.apivance.monitor.BuildConfig
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class HistoryApiException(message: String, val code: Int = 0) : IOException(message)

/** Cliente de la función `bee-history` (capacidad de solo lectura del visor). */
class HistoryApi(
    private val baseUrl: String = BuildConfig.SUPABASE_URL,
    private val deviceId: String = BuildConfig.BEE_DEVICE_ID,
    private val apiKey: String = BuildConfig.SUPABASE_PUBLISHABLE_KEY,
    private val token: String = BuildConfig.BEE_VIEWER_TOKEN,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    val configured = baseUrl.startsWith("https://") && deviceId.isNotBlank() && token.isNotBlank()

    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private fun url(vararg params: Pair<String, String>): HttpUrl {
        val b = (baseUrl.trimEnd('/') + "/functions/v1/bee-history").toHttpUrl().newBuilder()
            .addQueryParameter("device_id", deviceId)
        params.forEach { (k, v) -> b.addQueryParameter(k, v) }
        return b.build()
    }

    private suspend fun call(request: Request): JSONObject = withContext(Dispatchers.IO) {
        if (!configured) throw HistoryApiException("Esta instalación no está vinculada a una colmena")
        val req = request.newBuilder().header("apikey", apiKey).header("X-Bee-Token", token).build()
        http.newCall(req).execute().use { res ->
            val text = res.body?.string().orEmpty()
            val json = runCatching { JSONObject(text) }.getOrNull()
            if (!res.isSuccessful) {
                val message = json?.optString("error")?.takeIf { it.isNotBlank() } ?: when (res.code) {
                    401 -> "Sin autorización para consultar el historial"
                    else -> "El servidor respondió ${res.code}"
                }
                throw HistoryApiException(message, res.code)
            }
            json ?: throw HistoryApiException("Respuesta inválida del servidor")
        }
    }

    private suspend fun get(vararg params: Pair<String, String>) = call(Request.Builder().url(url(*params)).get().build())

    private fun range(r: TimeRange) = arrayOf("from" to r.from.toString(), "to" to r.to.toString())

    suspend fun config(): HistoryConfig {
        val j = get("action" to "config")
        val device = j.getJSONObject("device")
        val last = j.optJSONObject("last_record")
        return HistoryConfig(
            deviceId = device.getString("id"),
            deviceName = device.getString("name"),
            intervalSeconds = j.getInt("history_interval_s"),
            lastRecordAt = last?.optString("sampled_at")?.let(::instant),
            totalRecords = j.optLong("total_records"),
            serverTime = instant(j.getString("server_time")) ?: Instant.now(),
        )
    }

    suspend fun setInterval(seconds: Int): Int {
        val body = JSONObject().put("history_interval_s", seconds).toString()
            .toRequestBody("application/json".toMediaType())
        return call(Request.Builder().url(url()).put(body).build()).getInt("history_interval_s")
    }

    suspend fun series(range: TimeRange, unit: Granularity): List<SeriesPoint> {
        val j = get("action" to "series", "unit" to unit.apiUnit, "tz" to zone.id, *range(range))
        return j.getJSONArray("points").objects().map { p ->
            SeriesPoint(
                bucket = instant(p.getString("bucket")) ?: Instant.EPOCH,
                count = p.optInt("n"),
                values = Metric.entries.associateWith { m ->
                    Agg(p.num("${m.key}_avg"), p.num("${m.key}_min"), p.num("${m.key}_max"))
                },
            )
        }
    }

    suspend fun stats(range: TimeRange): HistoryStats {
        val j = get("action" to "stats", *range(range))
        val s = j.optJSONObject("stats") ?: JSONObject()
        return HistoryStats(
            count = s.optInt("n"),
            firstAt = s.str("first_at")?.let(::instant),
            lastAt = s.str("last_at")?.let(::instant),
            metrics = Metric.entries.associateWith { m ->
                MetricStats(s.optInt("${m.key}_n"), s.num("${m.key}_avg"), s.num("${m.key}_min"), s.num("${m.key}_max"), s.num("${m.key}_sd"))
            },
            sensorsOk = s.optInt("sensors_ok"),
            sensorsTotal = s.optInt("sensors_total"),
            intervalSeconds = j.optInt("history_interval_s", 120),
        )
    }

    suspend fun gaps(range: TimeRange): List<Gap> =
        get("action" to "gaps", *range(range)).getJSONArray("gaps").objects().mapNotNull { g ->
            val start = instant(g.getString("gap_start")) ?: return@mapNotNull null
            val end = instant(g.getString("gap_end")) ?: return@mapNotNull null
            Gap(start, end, g.optLong("seconds"))
        }

    suspend fun rows(range: TimeRange, before: Instant?, limit: Int): RowsPage {
        val params = mutableListOf("action" to "rows", "limit" to limit.toString(), *range(range))
        before?.let { params += "before" to it.toString() }
        val j = get(*params.toTypedArray())
        val rows = j.getJSONArray("rows").objects().map { r ->
            HistoryRow(
                sampledAt = instant(r.getString("sampled_at")) ?: Instant.EPOCH,
                receivedAt = instant(r.getString("received_at")) ?: Instant.EPOCH,
                bootId = r.optString("boot_id"),
                sequence = r.optLong("sequence"),
                statuses = mapOf(
                    Sensor.BROOD_CLIMATE to r.optString("brood_status"),
                    Sensor.UPPER_CLIMATE to r.optString("upper_status"),
                    Sensor.SCALE to r.optString("weight_status"),
                    Sensor.ACCELEROMETER to r.optString("accel_status"),
                    Sensor.MIC_BROOD to r.optString("audio_status"),
                    Sensor.MIC_ENTRANCE to r.optString("audio_status"),
                ),
                values = mapOf(
                    Metric.BROOD_TEMP to r.num("brood_temp_c"),
                    Metric.BROOD_RH to r.num("brood_rh"),
                    Metric.UPPER_TEMP to r.num("upper_temp_c"),
                    Metric.UPPER_RH to r.num("upper_rh"),
                    Metric.THERMAL_DELTA to r.num("brood_temp_c")?.let { b -> r.num("upper_temp_c")?.let { b - it } },
                    Metric.WEIGHT to r.num("weight_kg"),
                    Metric.ACCEL to r.num("accel_mag"),
                    Metric.AUDIO_BROOD to r.num("audio_rms0"),
                    Metric.AUDIO_ENTRANCE to r.num("audio_rms1"),
                    Metric.RSSI to r.num("rssi_dbm"),
                ),
                accelX = r.num("accel_x"), accelY = r.num("accel_y"), accelZ = r.num("accel_z"),
            )
        }
        return RowsPage(rows, j.str("next_before")?.let(::instant))
    }

    private companion object {
        fun instant(text: String): Instant? = runCatching { Instant.parse(text) }.getOrElse {
            runCatching { java.time.OffsetDateTime.parse(text).toInstant() }.getOrNull()
        }
        fun JSONObject.num(name: String): Double? =
            if (!has(name) || isNull(name)) null else optDouble(name).takeIf { it.isFinite() }
        fun JSONObject.str(name: String): String? = if (!has(name) || isNull(name)) null else optString(name)
        fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
    }
}
