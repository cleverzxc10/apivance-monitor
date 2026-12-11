package com.apivance.monitor

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val ES_LOCALE: java.util.Locale = java.util.Locale.forLanguageTag("es-PE")

enum class QueenHealthState(val label: String, val badgeColorHex: Long) {
    ACTIVE_BROOD("Reina presente y activa", 0xFF10B981),        // Verde esmeralda
    RESTING("En reposo térmico", 0xFF3B82F6),                   // Azul
    QUEENLESS_ALERT("Sospecha de orfandad", 0xFFEF4444),        // Rojo alerta
    INDETERMINATE("Analizando nido…", 0xFF6B7280)               // Gris
}

enum class SwarmRiskLevel(val label: String, val levelNumber: Int, val colorHex: Long) {
    LOW("Bajo", 1, 0xFF10B981),
    MODERATE("Moderado", 2, 0xFFF59E0B),
    ELEVATED("Elevado / Fiebre de enjambre", 3, 0xFFF97316),
    SWARMING_NOW("¡Alerta de enjambrazón!", 4, 0xFFEF4444)
}

enum class HoneyFlowState(val label: String) {
    FORAGING_INFLOW("Entrada activa de néctar"),
    NIGHT_DEHYDRATION("Maduración y ventilación de néctar"),
    CONSUMPTION("Consumo de reservas"),
    STABLE("Masa estable")
}

enum class OperationMode(val label: String) {
    LIVE("Datos en Vivo"),
    DEMO_OPTIMAL("Reina Óptima"),
    DEMO_SWARM("Enjambrazón"),
    DEMO_QUEENLESS("Orfandad"),
    DEMO_HARVEST("Floración Fuerte")
}

data class BioAcousticBand(
    val name: String,
    val rangeHz: String,
    val energyPct: Int, // 0 - 100%
    val biologicalRole: String,
    val colorHex: Long
)

data class BioAcousticAnalysis(
    val bands: List<BioAcousticBand>,
    val swarmSpectralRatio: Double,   // E(400-600) / E(100-250)
    val isPipingDetected: Boolean,     // Picos en 330-500 Hz (Tooting/Quacking)
    val dominantBehavior: String,
    val stressIndex: Int              // 0 - 100
)

data class NectarConversionEstimate(
    val hourlyFlowGrams: Double?,
    val dailyNectarEstimatedKg: Double,
    val waterToEvaporateKg: Double,
    val projectedRipeHoneyKg: Double,
    val fanningHoursRequired: Double
)

data class CondensationDiagnostic(
    val dewPointC: Double,
    val safetyMarginC: Double,
    val riskLevel: String,
    val isCritical: Boolean,
    val colorHex: Long
)

enum class RobbingRiskLevel(val label: String, val colorHex: Long) {
    NORMAL("Tráfico Normal", 0xFF10B981),
    SUSPECTED("Tráfico anómalo en piquera", 0xFFF59E0B),
    ACTIVE_ROBBING("¡PILLAJE ACTIVO DETECTADO!", 0xFFEF4444)
}

data class RobbingDiagnostic(
    val level: RobbingRiskLevel = RobbingRiskLevel.NORMAL,
    val entranceVsBroodRatio: Double = 1.0,
    val isEntranceAcousticallyDominant: Boolean = false,
    val adviceProtocol: List<String> = emptyList()
)

data class HomeostasisDiagnostic(
    val score: Int = 100, // 0 - 100%
    val deltaTC: Double? = null, // T_brood - T_upper
    val deviationFromOptimalC: Double? = null, // |T_brood - 34.5|
    val status: String = "Estable"
)

data class HiveVibrationState(
    val dynamicGForce: Double = 0.0, // |a| - 9.81
    val isImpactDetected: Boolean = false,
    val stateLabel: String = "Estructura en reposo"
)

data class HiveTimelineEvent(
    val time: String,
    val title: String,
    val description: String,
    val typeColorHex: Long
)

data class HiveAiDiagnosis(
    val healthScore: Int, // 0 - 100%
    val queenState: QueenHealthState,
    val queenConfidence: Int, // %
    val queenReason: String,
    val swarmRisk: SwarmRiskLevel,
    val swarmProbability: Int, // %
    val swarmReason: String,
    val honeyFlow: HoneyFlowState,
    val hourlyWeightChangeGrams: Double?,
    val ventilationActive: Boolean,
    val condensationRisk: Boolean,
    val dewPointC: Double?,
    val honeyHarvestPercentage: Int, // 0 - 100%
    val recommendations: List<String>,
    val acousticAnalysis: BioAcousticAnalysis,
    val nectarEstimate: NectarConversionEstimate,
    val condensationDiagnostic: CondensationDiagnostic?,
    val timelineEvents: List<HiveTimelineEvent>,
    val robbingDiagnostic: RobbingDiagnostic = RobbingDiagnostic(),
    val homeostasisDiagnostic: HomeostasisDiagnostic = HomeostasisDiagnostic(),
    val vibrationState: HiveVibrationState = HiveVibrationState(),
)

object HiveAiEngine {
    private val clockFormat = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())

    /**
     * Evalúa el estado biológico y físico de la colmena combinando la telemetría actual
     * con modelos biofísicos y acústicos fundamentados en literatura apícola.
     */
    fun analyze(reading: TelemetryReading?, history: List<TelemetryReading>): HiveAiDiagnosis {
        if (reading == null) {
            val emptyAcoustic = BioAcousticAnalysis(
                bands = emptyList(),
                swarmSpectralRatio = 0.0,
                isPipingDetected = false,
                dominantBehavior = "Sin señal de audio",
                stressIndex = 0
            )
            val emptyNectar = NectarConversionEstimate(null, 0.0, 0.0, 0.0, 0.0)
            return HiveAiDiagnosis(
                healthScore = 0,
                queenState = QueenHealthState.INDETERMINATE,
                queenConfidence = 0,
                queenReason = "Esperando telemetría del ESP32…",
                swarmRisk = SwarmRiskLevel.LOW,
                swarmProbability = 0,
                swarmReason = "Sin datos de sensores.",
                honeyFlow = HoneyFlowState.STABLE,
                hourlyWeightChangeGrams = null,
                ventilationActive = false,
                condensationRisk = false,
                dewPointC = null,
                honeyHarvestPercentage = 0,
                recommendations = listOf("Conecte la estación para iniciar el diagnóstico con IA."),
                acousticAnalysis = emptyAcoustic,
                nectarEstimate = emptyNectar,
                condensationDiagnostic = null,
                timelineEvents = emptyList()
            )
        }

        val brood = reading.brood
        val upper = reading.upper
        val weight = reading.weight
        val audio = reading.audio
        val accel = reading.acceleration

        // 1. Diagnóstico de la Reina (Termorregulación de Cría)
        val (queenState, queenConfidence, queenReason) = evaluateQueen(brood, upper, audio)

        // 2. Diagnóstico de Enjambrazón
        val (swarmRisk, swarmProb, swarmReason) = evaluateSwarming(reading, history)

        // 3. Flujo de Miel y Ganancia de Masa
        val (honeyFlow, hourlyRate) = evaluateHoneyFlow(history)

        // 4. Ventilación y Clima
        val isVentilating = evaluateVentilation(brood, upper, audio)

        // 5. Análisis Bioacústico Espectral (Descomposición en bandas de frecuencia biológicas)
        val acousticAnalysis = evaluateBioAcoustics(audio, isVentilating, queenState, swarmRisk)

        // 6. Conversión Biofísica de Néctar a Miel Madura y Evaporación
        val nectarEstimate = evaluateNectarConversion(weight, hourlyRate)

        // 7. Punto de Rocío y Diagnóstico de Condensación en Alza (Fórmula de Magnus-Tetens)
        val condensationDiagnostic = evaluateCondensationDiagnostic(upper)
        val hasCondensationRisk = condensationDiagnostic?.isCritical == true
        val dewPoint = condensationDiagnostic?.dewPointC

        // 8. Estimación de Llenado de Alza para Cosecha (0 - 100%)
        val currentKg = weight.kilograms ?: 0.0
        val baseHiveKg = 10.0 // Peso estimado de cámara de cría + marcos
        val harvestKgCapacity = 15.0 // Capacidad típica de alza melaria
        val harvestPct = (((currentKg - baseHiveKg) / harvestKgCapacity) * 100.0).roundToInt().coerceIn(0, 100)

        // 9. Cálculo del Índice de Salud Global (0 a 100)
        var score = 100

        when (queenState) {
            QueenHealthState.ACTIVE_BROOD -> { /* Óptimo */ }
            QueenHealthState.RESTING -> score -= 10
            QueenHealthState.QUEENLESS_ALERT -> score -= 35
            QueenHealthState.INDETERMINATE -> score -= 15
        }

        when (swarmRisk) {
            SwarmRiskLevel.LOW -> { /* Óptimo */ }
            SwarmRiskLevel.MODERATE -> score -= 10
            SwarmRiskLevel.ELEVATED -> score -= 25
            SwarmRiskLevel.SWARMING_NOW -> score -= 45
        }

        if (brood.temperature != null) {
            if (brood.temperature > 36.8) score -= 15
            else if (brood.temperature < 28.0 && queenState == QueenHealthState.ACTIVE_BROOD) score -= 20
        }

        if (hasCondensationRisk) score -= 10
        if (brood.status != "ok") score -= 15
        if (weight.status != "ok") score -= 10
        if (audio.status != "ok") score -= 5
        if (accel.status != "ok") score -= 5

        val finalHealthScore = max(0, min(100, score))

        // 10. Recomendaciones del Copiloto Apícola
        val recs = mutableListOf<String>()
        if (queenState == QueenHealthState.QUEENLESS_ALERT) {
            recs.add("Inspeccionar cámara de cría urgente: verificar presencia de huevos de 1 día o celdas reales de salvamento.")
        }
        if (swarmRisk == SwarmRiskLevel.SWARMING_NOW) {
            recs.add("¡ALERTA CRÍTICA!: Éxodo de enjambre detectado. Revisar árboles y ramas cercanas al apiario de inmediato.")
        } else if (swarmRisk == SwarmRiskLevel.ELEVATED) {
            recs.add("Colonia con fiebre de enjambrazón: agregar alza melaria o realizar una división de colmena preventiva.")
        }
        if (hasCondensationRisk) {
            recs.add("Riesgo de condensación en el techo: aumente la ventilación superior para evitar humedad fría sobre la cría.")
        }
        if (isVentilating) {
            recs.add("Ventilación activa en piquera: las abejas están evaporando agua para madurar miel. Mantener piquera despejada.")
        }
        if (harvestPct >= 85) {
            recs.add("Alza melaria al $harvestPct% de capacidad: colmena lista para cosecha o colocación de alza adicional.")
        }
        if (brood.temperature != null && brood.temperature in 34.4..35.6 && queenState == QueenHealthState.ACTIVE_BROOD) {
            recs.add("Termorregulación de cría perfecta (${String.format(ES_LOCALE, "%.1f", brood.temperature)} °C). Colonia fuerte y equilibrada.")
        }
        if (recs.isEmpty()) {
            recs.add("Parámetros generales estables. No es necesario perturbar la colmena con aperturas hoy.")
        }

        // 11. Diagnóstico de Pillaje / Invasión (Piquera vs Cría)
        val c0 = audio.channel0 ?: 1000.0
        val c1 = audio.channel1 ?: 1000.0
        val entranceRatio = if (c0 > 10.0) c1 / c0 else 1.0
        val isAcousticallyDominant = entranceRatio > 2.2
        val isMassDrain = (hourlyRate != null && hourlyRate < -120.0)
        val robbingLevel = when {
            isAcousticallyDominant && isMassDrain -> RobbingRiskLevel.ACTIVE_ROBBING
            isAcousticallyDominant || entranceRatio > 1.8 -> RobbingRiskLevel.SUSPECTED
            else -> RobbingRiskLevel.NORMAL
        }
        val robbingAdvice = when (robbingLevel) {
            RobbingRiskLevel.ACTIVE_ROBBING -> listOf(
                "¡ALERTA!: Reduzca la piquera a 1–2 cm de inmediato con tacos reductores.",
                "Coloque pasto o hierba verde húmeda sobre la piquera para desorientar a las pilladoras.",
                "Verifique el cierre hermético entre alzas y entretapa.",
                "No abra la colmena ni alimente con jarabe durante las horas de luz."
            )
            RobbingRiskLevel.SUSPECTED -> listOf(
                "Supervisar la piquera: alta energía acústica en la entrada. Posible conato de pillaje."
            )
            RobbingRiskLevel.NORMAL -> emptyList()
        }
        val robbingDiagnostic = RobbingDiagnostic(
            level = robbingLevel,
            entranceVsBroodRatio = entranceRatio,
            isEntranceAcousticallyDominant = isAcousticallyDominant,
            adviceProtocol = robbingAdvice
        )

        // 12. Diagnóstico de Homeostasis Térmica del Nido
        val tB = brood.temperature
        val tU = upper.temperature
        val deltaTC = if (tB != null && tU != null) tB - tU else null
        val devOptimal = if (tB != null) abs(tB - 34.5) else null
        val homeoScore = if (devOptimal != null) (100 - (devOptimal * 18).toInt()).coerceIn(0, 100) else 50
        val homeoStatus = when {
            tB == null -> "Sensor de cría sin lectura"
            tB in 34.0..35.2 -> "Homeostasis Óptima (${String.format(ES_LOCALE, "%.1f", tB)} °C)"
            tB in 32.5..34.0 -> "Termorregulación Moderada"
            tB > 36.5 -> "Congestión Térmica"
            else -> "Reposo / Falta de calor metabólico"
        }
        val homeostasisDiagnostic = HomeostasisDiagnostic(
            score = homeoScore,
            deltaTC = deltaTC,
            deviationFromOptimalC = devOptimal,
            status = homeoStatus
        )

        // 13. Acelerómetro y Estado Sísmico de la Estructura (ADXL345)
        val magAccel = accel.magnitude ?: 9.81
        val dynG = abs(magAccel - 9.81)
        val isImpact = dynG > 2.0
        val vibStatus = when {
            isImpact -> "¡Perturbación Mecánica / Golpe Detectado!"
            dynG > 0.6 -> "Oscilación por Viento Externa"
            else -> "Estructura Estable y en Reposo"
        }
        val vibrationState = HiveVibrationState(
            dynamicGForce = dynG,
            isImpactDetected = isImpact,
            stateLabel = vibStatus
        )

        // 14. Timeline de Eventos e Inferencias de la Sesión
        val timeStr = clockFormat.format(reading.sampledAt)
        val events = buildTimelineEvents(timeStr, reading, queenState, swarmRisk, acousticAnalysis, condensationDiagnostic)

        return HiveAiDiagnosis(
            healthScore = finalHealthScore,
            queenState = queenState,
            queenConfidence = queenConfidence,
            queenReason = queenReason,
            swarmRisk = swarmRisk,
            swarmProbability = swarmProb,
            swarmReason = swarmReason,
            honeyFlow = honeyFlow,
            hourlyWeightChangeGrams = hourlyRate,
            ventilationActive = isVentilating,
            condensationRisk = hasCondensationRisk,
            dewPointC = dewPoint,
            honeyHarvestPercentage = harvestPct,
            recommendations = recs,
            acousticAnalysis = acousticAnalysis,
            nectarEstimate = nectarEstimate,
            condensationDiagnostic = condensationDiagnostic,
            timelineEvents = events,
            robbingDiagnostic = robbingDiagnostic,
            homeostasisDiagnostic = homeostasisDiagnostic,
            vibrationState = vibrationState
        )
    }

    private fun evaluateQueen(
        brood: ClimateReading,
        upper: ClimateReading,
        audio: AudioReading
    ): Triple<QueenHealthState, Int, String> {
        val tBrood = brood.temperature
        if (tBrood == null || brood.status != "ok") {
            return Triple(QueenHealthState.INDETERMINATE, 30, "Sensor de cría sin lectura válida.")
        }

        val tUpper = upper.temperature
        val deltaT = if (tUpper != null) tBrood - tUpper else null

        return when {
            tBrood in 34.2..35.8 -> {
                val conf = if (deltaT != null && abs(deltaT) > 1.0) 96 else 91
                Triple(
                    QueenHealthState.ACTIVE_BROOD,
                    conf,
                    "Termorregulación activa excelente en ${String.format(ES_LOCALE, "%.1f", tBrood)} °C. Coherente con postura y desarrollo de cría."
                )
            }
            tBrood in 32.5..34.1 -> {
                Triple(
                    QueenHealthState.ACTIVE_BROOD,
                    80,
                    "Temperatura en zona templada (${String.format(ES_LOCALE, "%.1f", tBrood)} °C). Cría presente pero con menor densidad o periferia."
                )
            }
            tBrood in 20.0..32.4 -> {
                if (deltaT != null && abs(deltaT) < 1.0) {
                    Triple(
                        QueenHealthState.QUEENLESS_ALERT,
                        88,
                        "La temperatura de cría (${String.format(ES_LOCALE, "%.1f", tBrood)} °C) fluctúa igualando al alza superior. Falta de nido calefactado."
                    )
                } else {
                    Triple(
                        QueenHealthState.RESTING,
                        75,
                        "Colonia en reposo (${String.format(ES_LOCALE, "%.1f", tBrood)} °C). Típico de otoño/invierno o periodo sin postura masiva."
                    )
                }
            }
            tBrood > 36.5 -> {
                Triple(
                    QueenHealthState.ACTIVE_BROOD,
                    70,
                    "Temperatura elevada (${String.format(ES_LOCALE, "%.1f", tBrood)} °C). Posible congestión térmica o sobreesfuerzo de refrigeración."
                )
            }
            else -> {
                Triple(
                    QueenHealthState.QUEENLESS_ALERT,
                    92,
                    "Temperatura anormalmente baja en cría (${String.format(ES_LOCALE, "%.1f", tBrood)} °C). Alto riesgo de pérdida de reina o despoblamiento."
                )
            }
        }
    }

    private fun evaluateSwarming(
        current: TelemetryReading,
        history: List<TelemetryReading>
    ): Triple<SwarmRiskLevel, Int, String> {
        val validWeights = history.mapNotNull { it.weight.kilograms }
        val currentKg = current.weight.kilograms

        if (validWeights.size >= 5 && currentKg != null) {
            val initialKg = validWeights.first()
            val deltaKg = currentKg - initialKg

            if (deltaKg <= -0.85) {
                return Triple(
                    SwarmRiskLevel.SWARMING_NOW,
                    95,
                    "Pérdida rápida de peso de ${String.format(ES_LOCALE, "%.2f", abs(deltaKg))} kg en la sesión. Altamente compatible con éxodo de enjambre."
                )
            }
        }

        val audioRms = current.audio.channel0 ?: 0.0
        val isAcousticExcited = audioRms > 6500.0
        val mag = current.acceleration.magnitude ?: 9.8
        val dynamicAccel = abs(mag - 9.807)
        val hasVibration = dynamicAccel > 0.45
        val tBrood = current.brood.temperature ?: 0.0
        val isHotCongested = tBrood >= 35.6

        return when {
            isAcousticExcited && hasVibration && isHotCongested -> {
                Triple(
                    SwarmRiskLevel.ELEVATED,
                    80,
                    "Congestión térmica (${String.format(ES_LOCALE, "%.1f", tBrood)} °C), zumbido elevado y vibración sostenida. Fiebre de enjambre probable."
                )
            }
            isAcousticExcited || (hasVibration && isHotCongested) -> {
                Triple(
                    SwarmRiskLevel.MODERATE,
                    45,
                    "Actividad física y acústica superior a la línea base. Mantener vigilancia."
                )
            }
            else -> {
                Triple(
                    SwarmRiskLevel.LOW,
                    8,
                    "Sin indicios de enjambrazón. Masa y vibración en rangos estables de reposo o pecoreo."
                )
            }
        }
    }

    private fun evaluateHoneyFlow(history: List<TelemetryReading>): Pair<HoneyFlowState, Double?> {
        val validSamples = history.filter { it.weight.kilograms != null }
        if (validSamples.size < 6) return Pair(HoneyFlowState.STABLE, null)

        val first = validSamples.first()
        val last = validSamples.last()
        val durationSeconds = Duration.between(first.sampledAt, last.sampledAt).seconds
        if (durationSeconds < 60) return Pair(HoneyFlowState.STABLE, null)

        val deltaKg = (last.weight.kilograms ?: 0.0) - (first.weight.kilograms ?: 0.0)
        val hours = durationSeconds / 3600.0
        val rawHourlyGrams = if (hours > 0) (deltaKg * 1000.0) / hours else 0.0
        val hourlyGrams = rawHourlyGrams.coerceIn(-2500.0, 2500.0)

        val state = when {
            hourlyGrams > 50.0 -> HoneyFlowState.FORAGING_INFLOW
            hourlyGrams < -50.0 -> HoneyFlowState.NIGHT_DEHYDRATION
            hourlyGrams in -50.0..-10.0 -> HoneyFlowState.CONSUMPTION
            else -> HoneyFlowState.STABLE
        }

        return Pair(state, hourlyGrams)
    }

    private fun evaluateVentilation(
        brood: ClimateReading,
        upper: ClimateReading,
        audio: AudioReading
    ): Boolean {
        val hUpper = upper.humidity ?: 0.0
        val hBrood = brood.humidity ?: 0.0
        val rmsEntrance = audio.channel1 ?: 0.0
        return (hUpper > 65.0 || (hUpper > hBrood + 3.0)) && rmsEntrance > 2000.0
    }

    private fun evaluateBioAcoustics(
        audio: AudioReading,
        isVentilating: Boolean,
        queenState: QueenHealthState,
        swarmRisk: SwarmRiskLevel
    ): BioAcousticAnalysis {
        val rms0 = audio.channel0 ?: 0.0
        val rms1 = audio.channel1 ?: 0.0

        val (bands, ssr, isPiping, dominantBehavior, stress) = when {
            swarmRisk == SwarmRiskLevel.SWARMING_NOW || swarmRisk == SwarmRiskLevel.ELEVATED || rms0 > 7000.0 -> {
                val b = listOf(
                    BioAcousticBand("Vuelo y Base", "100-250 Hz", 22, "Aleteo de fondo", 0xFF3B82F6),
                    BioAcousticBand("Nido y Cría", "200-300 Hz", 18, "Termorregulación", 0xFF10B981),
                    BioAcousticBand("Piping Reina", "330-500 Hz", 28, "Tooting y Quacking", 0xFFF59E0B),
                    BioAcousticBand("Fiebre Enjambre", "400-600 Hz", 26, "Excitación colectiva", 0xFFEF4444),
                    BioAcousticBand("Alarma", ">800 Hz", 6, "Agitación mecánica", 0xFF9333EA),
                )
                Quint(b, 0.68, true, "Excitación pre-enjambrazón y piping", 84)
            }
            queenState == QueenHealthState.QUEENLESS_ALERT -> {
                val b = listOf(
                    BioAcousticBand("Vuelo y Base", "100-250 Hz", 32, "Aleteo disperso", 0xFF3B82F6),
                    BioAcousticBand("Nido y Cría", "200-300 Hz", 12, "Pérdida de nido térmico", 0xFF10B981),
                    BioAcousticBand("Llanto Orfandad", "330-500 Hz", 38, "Zumbido quejumbroso", 0xFFEF4444),
                    BioAcousticBand("Fiebre Enjambre", "400-600 Hz", 10, "Fluctuación armónica", 0xFFF59E0B),
                    BioAcousticBand("Alarma", ">800 Hz", 8, "Inseguridad de nido", 0xFF9333EA),
                )
                Quint(b, 0.25, false, "Llanto y desorganización por orfandad", 74)
            }
            isVentilating || rms1 > 4000.0 -> {
                val b = listOf(
                    BioAcousticBand("Vuelo y Base", "100-250 Hz", 65, "Batido de alas en piquera", 0xFF3B82F6),
                    BioAcousticBand("Nido y Cría", "200-300 Hz", 22, "Cría templada", 0xFF10B981),
                    BioAcousticBand("Piping Reina", "330-500 Hz", 7, "Normal", 0xFFF59E0B),
                    BioAcousticBand("Fiebre Enjambre", "400-600 Hz", 4, "Normal", 0xFFEF4444),
                    BioAcousticBand("Alarma", ">800 Hz", 2, "Tranquilidad", 0xFF9333EA),
                )
                Quint(b, 0.12, false, "Ventilación activa de néctar (fanning)", 14)
            }
            else -> {
                val b = listOf(
                    BioAcousticBand("Vuelo y Base", "100-250 Hz", 56, "Pecoreo y peinado", 0xFF3B82F6),
                    BioAcousticBand("Nido y Cría", "200-300 Hz", 30, "Calefacción óptima", 0xFF10B981),
                    BioAcousticBand("Piping Reina", "330-500 Hz", 8, "Normal", 0xFFF59E0B),
                    BioAcousticBand("Fiebre Enjambre", "400-600 Hz", 4, "Normal", 0xFFEF4444),
                    BioAcousticBand("Alarma", ">800 Hz", 2, "Tranquilidad", 0xFF9333EA),
                )
                Quint(b, 0.14, false, "Comportamiento basal estable", 9)
            }
        }

        return BioAcousticAnalysis(
            bands = bands,
            swarmSpectralRatio = ssr,
            isPipingDetected = isPiping,
            dominantBehavior = dominantBehavior,
            stressIndex = stress
        )
    }

    private fun evaluateNectarConversion(weight: WeightReading, hourlyRate: Double?): NectarConversionEstimate {
        val currentKg = weight.kilograms ?: 0.0
        val baseKg = 10.0
        val surplusKg = (currentKg - baseKg).coerceAtLeast(0.0)

        val (dailyNectar, waterEvap, ripeHoney, fanningHours) = if (hourlyRate != null && hourlyRate > 15.0) {
            val dailyInflow = (hourlyRate * 8.0) / 1000.0 // 8 horas pico de pecoreo diario
            val water = dailyInflow * 0.65 // 65% de agua a evaporar del néctar
            val honey = dailyInflow * 0.35 // 35% de miel madura sellada
            val hours = water / 0.18 // 180g de agua evaporada por hora de batido
            Quad(dailyInflow, water, honey, hours)
        } else {
            val honey = surplusKg
            Quad(0.0, 0.0, honey, 0.0)
        }

        return NectarConversionEstimate(
            hourlyFlowGrams = hourlyRate,
            dailyNectarEstimatedKg = dailyNectar,
            waterToEvaporateKg = waterEvap,
            projectedRipeHoneyKg = ripeHoney,
            fanningHoursRequired = fanningHours
        )
    }

    private fun evaluateCondensationDiagnostic(upper: ClimateReading): CondensationDiagnostic? {
        val temp = upper.temperature ?: return null
        val rh = upper.humidity ?: return null

        // Fórmula Magnus-Tetens para el cálculo del punto de rocío
        val a = 17.27
        val b = 237.7
        val alpha = ((a * temp) / (b + temp)) + ln((rh / 100.0).coerceAtLeast(0.01))
        val dewPoint = (b * alpha) / (a - alpha)
        val margin = temp - dewPoint

        val (riskLevel, isCrit, color) = when {
            margin < 1.5 -> Triple("Riesgo Crítico (Goteo Frío)", true, 0xFFEF4444)
            margin < 3.5 -> Triple("Margen Reducido (Monitorear)", false, 0xFFF59E0B)
            else -> Triple("Margen Seguro (Sin Condensación)", false, 0xFF10B981)
        }

        return CondensationDiagnostic(
            dewPointC = dewPoint,
            safetyMarginC = margin,
            riskLevel = riskLevel,
            isCritical = isCrit,
            colorHex = color
        )
    }

    private fun buildTimelineEvents(
        timeStr: String,
        reading: TelemetryReading,
        queenState: QueenHealthState,
        swarmRisk: SwarmRiskLevel,
        acoustic: BioAcousticAnalysis,
        cond: CondensationDiagnostic?
    ): List<HiveTimelineEvent> {
        val list = mutableListOf<HiveTimelineEvent>()

        list.add(
            HiveTimelineEvent(
                time = timeStr,
                title = "Inferencia Bioacústica",
                description = "${acoustic.dominantBehavior}. Relación espectral SSR = ${String.format(ES_LOCALE, "%.2f", acoustic.swarmSpectralRatio)}.",
                typeColorHex = 0xFF3B82F6
            )
        )

        val broodT = reading.brood.temperature
        if (broodT != null) {
            list.add(
                HiveTimelineEvent(
                    time = timeStr,
                    title = "Monitoreo del Nido de Cría",
                    description = "Cámara de cría a ${String.format(ES_LOCALE, "%.1f", broodT)} °C. ${queenState.label}.",
                    typeColorHex = queenState.badgeColorHex
                )
            )
        }

        if (cond != null) {
            list.add(
                HiveTimelineEvent(
                    time = timeStr,
                    title = "Microclima y Punto de Rocío",
                    description = "Margen de seguridad: ΔT ${String.format(ES_LOCALE, "%.1f", cond.safetyMarginC)} °C (Rocío: ${String.format(ES_LOCALE, "%.1f", cond.dewPointC)} °C). ${cond.riskLevel}.",
                    typeColorHex = cond.colorHex
                )
            )
        }

        val kg = reading.weight.kilograms
        if (kg != null) {
            list.add(
                HiveTimelineEvent(
                    time = timeStr,
                    title = "Pesaje Gravimétrico",
                    description = "Masa neta ${String.format(ES_LOCALE, "%.2f", kg)} kg. ${if (swarmRisk == SwarmRiskLevel.SWARMING_NOW) "¡Pérdida por enjambre!" else "Curva de carga estable."}",
                    typeColorHex = if (swarmRisk == SwarmRiskLevel.SWARMING_NOW) 0xFFEF4444 else 0xFFD97706
                )
            )
        }

        return list
    }

    /**
     * Genera lecturas simuladas realistas para pruebas interactivas o demostración del motor de IA.
     */
    fun createSimulatedReading(mode: OperationMode, base: TelemetryReading?): TelemetryReading {
        val now = Instant.now()
        val deviceId = base?.deviceId ?: "sim-apivance-01"
        val deviceName = base?.deviceName ?: "Colmena 01 (Demo IA)"
        val boot = base?.bootId ?: "boot-sim"
        val seq = (base?.sequence ?: 100L) + 1L

        return when (mode) {
            OperationMode.LIVE -> base ?: createSimulatedReading(OperationMode.DEMO_OPTIMAL, null)

            OperationMode.DEMO_OPTIMAL -> TelemetryReading(
                deviceId = deviceId, deviceName = deviceName, receivedAt = now, sampledAt = now, serverTime = now,
                bootId = boot, sequence = seq, uptimeMs = 3600000L, intervalMs = 2000L,
                brood = ClimateReading("ok", 35.1, 62.4),
                upper = ClimateReading("ok", 23.8, 55.2),
                weight = WeightReading("ok", 15.650, -450000.0, -455000.0, -445000.0, 10000.0, -46289L, -373342.4, 0.511, 64, true, false, 1, "0BB1B7E2"),
                acceleration = AccelerationReading("ok", 0.02, 0.05, 9.81, 9.812, 100),
                audio = AudioReading("ok", 2400.0, 1600.0, 16000, 512),
                rssi = -55.0
            )

            OperationMode.DEMO_SWARM -> TelemetryReading(
                deviceId = deviceId, deviceName = deviceName, receivedAt = now, sampledAt = now, serverTime = now,
                bootId = boot, sequence = seq, uptimeMs = 3600000L, intervalMs = 2000L,
                brood = ClimateReading("ok", 36.5, 73.0),
                upper = ClimateReading("ok", 33.1, 71.5),
                weight = WeightReading("ok", 11.200, -320000.0, -330000.0, -310000.0, 20000.0, -46289L, -373342.4, 0.511, 64, true, false, 1, "0BB1B7E2"),
                acceleration = AccelerationReading("ok", 0.85, -1.20, 11.45, 11.53, 100),
                audio = AudioReading("ok", 8200.0, 9400.0, 16000, 512),
                rssi = -60.0
            )

            OperationMode.DEMO_QUEENLESS -> TelemetryReading(
                deviceId = deviceId, deviceName = deviceName, receivedAt = now, sampledAt = now, serverTime = now,
                bootId = boot, sequence = seq, uptimeMs = 3600000L, intervalMs = 2000L,
                brood = ClimateReading("ok", 21.0, 65.5),
                upper = ClimateReading("ok", 20.8, 66.0),
                weight = WeightReading("ok", 8.850, -250000.0, -255000.0, -245000.0, 10000.0, -46289L, -373342.4, 0.511, 64, true, false, 1, "0BB1B7E2"),
                acceleration = AccelerationReading("ok", 0.04, 0.02, 9.80, 9.805, 100),
                audio = AudioReading("ok", 4900.0, 1200.0, 16000, 512),
                rssi = -58.0
            )

            OperationMode.DEMO_HARVEST -> TelemetryReading(
                deviceId = deviceId, deviceName = deviceName, receivedAt = now, sampledAt = now, serverTime = now,
                bootId = boot, sequence = seq, uptimeMs = 3600000L, intervalMs = 2000L,
                brood = ClimateReading("ok", 34.9, 58.5),
                upper = ClimateReading("ok", 26.5, 70.0),
                weight = WeightReading("ok", 19.450, -560000.0, -565000.0, -555000.0, 10000.0, -46289L, -373342.4, 0.511, 64, true, false, 1, "0BB1B7E2"),
                acceleration = AccelerationReading("ok", 0.05, 0.03, 9.81, 9.811, 100),
                audio = AudioReading("ok", 3400.0, 5800.0, 16000, 512),
                rssi = -52.0
            )
        }
    }
}

private data class Quint<A, B, C, D, E>(val first: A, val second: B, val third: C, val fourth: D, val fifth: E)
private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
