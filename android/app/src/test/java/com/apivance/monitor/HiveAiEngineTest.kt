package com.apivance.monitor

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class HiveAiEngineTest {

    private fun sampleReading(broodTemp: Double?, upperTemp: Double?, kg: Double?): TelemetryReading {
        val now = Instant.now()
        return TelemetryReading(
            deviceId = "test-device",
            deviceName = "Colmena Test",
            receivedAt = now,
            sampledAt = now,
            serverTime = now,
            bootId = "boot-0",
            sequence = 1L,
            uptimeMs = 1000L,
            intervalMs = 2000L,
            brood = ClimateReading(if (broodTemp != null) "ok" else "invalid", broodTemp, 60.0),
            upper = ClimateReading(if (upperTemp != null) "ok" else "invalid", upperTemp, 55.0),
            weight = WeightReading(if (kg != null) "ok" else "invalid", kg, 0.0, 0.0, 0.0, 0.0, 0L, 0.0, 0.0, 64, true, false, 1, "00"),
            acceleration = AccelerationReading("ok", 0.0, 0.0, 9.81, 9.81, 100),
            audio = AudioReading("ok", 2000.0, 2000.0, 16000, 512),
            rssi = -60.0
        )
    }

    @Test
    fun detectsQueenActiveWhenBroodThermoregulationIsOptimal() {
        val reading = sampleReading(broodTemp = 35.0, upperTemp = 24.0, kg = 15.0)
        val diag = HiveAiEngine.analyze(reading, emptyList())
        assertEquals(QueenHealthState.ACTIVE_BROOD, diag.queenState)
        assertTrue(diag.queenConfidence >= 90)
    }

    @Test
    fun detectsQueenlessAlertWhenBroodTemperatureCollapses() {
        val reading = sampleReading(broodTemp = 22.0, upperTemp = 21.8, kg = 10.0)
        val diag = HiveAiEngine.analyze(reading, emptyList())
        assertEquals(QueenHealthState.QUEENLESS_ALERT, diag.queenState)
        assertTrue(diag.healthScore < 75)
    }

    @Test
    fun detectsSwarmingWhenWeightDropsAbruptly() {
        val now = Instant.now()
        val r0 = sampleReading(35.0, 25.0, 15.0).copy(sampledAt = now.minusSeconds(300))
        val r1 = sampleReading(35.0, 25.0, 15.0).copy(sampledAt = now.minusSeconds(240))
        val r2 = sampleReading(35.0, 25.0, 15.0).copy(sampledAt = now.minusSeconds(180))
        val r3 = sampleReading(35.0, 25.0, 15.0).copy(sampledAt = now.minusSeconds(120))
        val r4 = sampleReading(35.0, 25.0, 15.0).copy(sampledAt = now.minusSeconds(60))
        val current = sampleReading(36.0, 28.0, 13.2).copy(sampledAt = now) // Drop of 1.8 kg!

        val history = listOf(r0, r1, r2, r3, r4)
        val diag = HiveAiEngine.analyze(current, history)
        assertEquals(SwarmRiskLevel.SWARMING_NOW, diag.swarmRisk)
        assertEquals(95, diag.swarmProbability)
    }

    @Test
    fun bioAcousticsDetectsSwarmExcitation() {
        val swarmReading = HiveAiEngine.createSimulatedReading(OperationMode.DEMO_SWARM, null)
        val diag = HiveAiEngine.analyze(swarmReading, emptyList())
        assertTrue(diag.acousticAnalysis.swarmSpectralRatio > 0.40)
        assertTrue(diag.acousticAnalysis.isPipingDetected)
        assertTrue(diag.acousticAnalysis.stressIndex > 70)
    }

    @Test
    fun calculatesDewPointAndCondensationAccurately() {
        val reading = sampleReading(35.0, upperTemp = 10.0, kg = 12.0).copy(
            upper = ClimateReading("ok", 10.0, 95.0) // 10°C and 95% RH -> dew point is ~9.2°C, margin 0.8°C (Critical!)
        )
        val diag = HiveAiEngine.analyze(reading, emptyList())
        val cond = diag.condensationDiagnostic
        assertNotNull(cond)
        assertTrue(cond!!.isCritical)
        assertTrue(cond.safetyMarginC < 1.5)
    }

    @Test
    fun calculatesNectarDehydrationAndHoneyYield() {
        val now = Instant.now()
        val history = (0..7).map { i ->
            sampleReading(35.0, 25.0, 15.0 + (i * 0.03)).copy(
                sampledAt = now.minusSeconds((7 - i) * 60L) // 420 seconds, ~210 g gain -> ~1800 g/h
            )
        }
        val current = history.last()
        val diag = HiveAiEngine.analyze(current, history)
        assertTrue(diag.nectarEstimate.hourlyFlowGrams != null)
        assertTrue(diag.nectarEstimate.hourlyFlowGrams!! > 500.0)
        assertTrue(diag.nectarEstimate.waterToEvaporateKg > 0.0)
        assertTrue(diag.nectarEstimate.projectedRipeHoneyKg > 0.0)
    }
}
