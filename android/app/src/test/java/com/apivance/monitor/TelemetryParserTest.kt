package com.apivance.monitor

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TelemetryParserTest {
    private fun fixture(): JSONObject = JSONObject(javaClass.getResource("/telemetry.json")!!.readText())

    @Test fun preservesPhysicalUnitsAndCalibrationSign() {
        val root = fixture()
        val packet = root.getJSONObject("reading").getJSONObject("payload")
        val parsed = TelemetryParser.parse(root.toString())!!
        assertEquals(packet.getJSONObject("weight").getDouble("kg"), parsed.weight.kilograms!!, 0.000001)
        assertTrue(parsed.weight.factor!! < 0)
        assertEquals(packet.getJSONObject("brood").getDouble("temperature_c"), parsed.brood.temperature!!, 0.000001)
        assertEquals(packet.getJSONObject("acceleration").getDouble("z_ms2"), parsed.acceleration.z!!, 0.000001)
    }

    @Test fun absentSensorIsNotDisplayedAsZero() {
        val root = fixture()
        val p = root.getJSONObject("reading").getJSONObject("payload")
        p.getJSONObject("brood").put("status", "unavailable").put("temperature_c", JSONObject.NULL).put("humidity_rh", JSONObject.NULL)
        p.getJSONObject("audio").put("status", "no_data").put("rms_channel0", JSONObject.NULL).put("rms_channel1", JSONObject.NULL)
        val parsed = TelemetryParser.parse(root.toString())!!
        assertNull(parsed.brood.temperature)
        assertNull(parsed.brood.humidity)
        assertNull(parsed.audio.channel0)
    }

    @Test fun invalidOrUncalibratedWeightDoesNotShowKilograms() {
        val root = fixture()
        val weight = root.getJSONObject("reading").getJSONObject("payload").getJSONObject("weight")
        weight.put("calibrated", false)
        assertNull(TelemetryParser.parse(root.toString())!!.weight.kilograms)
        weight.put("calibrated", true).put("status", "saturated")
        assertNull(TelemetryParser.parse(root.toString())!!.weight.kilograms)
    }

    @Test fun staleDeviceSampleIsNotLiveEvenWhenServerReceptionIsRecent() {
        val parsed = TelemetryParser.parse(fixture().toString())!!
        val r = parsed.copy(sampledAt = parsed.receivedAt, serverTime = parsed.receivedAt)
        assertTrue(r.isFresh(5000))
        assertFalse(r.isFresh(11000))
        assertFalse(r.copy(sampledAt = r.receivedAt.minusSeconds(40)).isFresh(0))
        assertFalse(r.copy(receivedAt = r.serverTime.minusSeconds(40)).isFresh(0))
    }

    @Test fun freshnessDoesNotDependOnDeviceWallClock() {
        val r = TelemetryParser.parse(fixture().toString())!!
        val shifted = r.copy(
            sampledAt = r.sampledAt.plusSeconds(9 * 86400),
            receivedAt = r.receivedAt.plusSeconds(9 * 86400),
            serverTime = r.serverTime.plusSeconds(9 * 86400),
        )
        assertEquals(r.isFresh(1000), shifted.isFresh(1000))
        assertEquals(r.receptionAgeMs(3000), shifted.receptionAgeMs(3000))
    }

    @Test fun heartbeatAndEmptySnapshotDoNotCreateSensorReadings() {
        assertNull(TelemetryParser.parse("{\"type\":\"heartbeat\"}"))
        assertNull(TelemetryParser.parse("{\"type\":\"snapshot\",\"reading\":null}"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownPacketSchema() {
        val root = fixture()
        root.getJSONObject("reading").getJSONObject("payload").put("schema_version", 99)
        TelemetryParser.parse(root.toString())
    }
}
