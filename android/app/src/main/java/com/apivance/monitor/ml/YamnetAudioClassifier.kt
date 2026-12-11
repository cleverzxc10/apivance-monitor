package com.apivance.monitor.ml

import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.io.FileInputStream
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import org.tensorflow.lite.Interpreter

data class LabelScore(val label: String, val score: Float)

data class NeuralInferenceResult(
    val modelName: String = YamnetAudioClassifier.MODEL_NAME,
    /** true solo cuando el resultado procede de audio real analizado por la red. */
    val active: Boolean = false,
    val beeConfidence: Float = 0f,
    val buzzConfidence: Float = 0f,
    val insectConfidence: Float = 0f,
    val vibrationConfidence: Float = 0f,
    val topClassLabel: String = "Inactivo · pulsa ▶ para analizar audio real",
    val topClassConfidence: Float = 0f,
    val topClasses: List<LabelScore> = emptyList(),
    val isBeeConfirmed: Boolean = false,
    val latencyMs: Long = 0L,
    val windowsAnalyzed: Int = 0,
)

/**
 * YAMNet (AudioSet, 521 clases) en TFLite, ejecutado en el dispositivo.
 * Contrato del modelo incluido (assets/yamnet.tflite, verificado): entrada `waveform` float32 de
 * forma [15600] (0,975 s a 16 kHz mono en [-1, 1]); salida de puntuaciones [1, 521].
 * Las puntuaciones son sigmoides independientes por clase (no suman 1).
 */
class YamnetAudioClassifier(context: Context) {
    companion object {
        const val MODEL_NAME = "YAMNet · TFLite float32"
        const val INPUT_SAMPLES = 15600
        private const val TAG = "Yamnet"
        private const val BEE = 126
        private const val BUZZ = 125
        private const val INSECT = 121
        private const val VIBRATION = 517

        private val SPANISH = mapOf(
            "Bee, wasp, etc." to "Abeja / avispa", "Buzz" to "Zumbido", "Insect" to "Insecto",
            "Fly, housefly" to "Mosca", "Mosquito" to "Mosquito", "Cricket" to "Grillo",
            "Silence" to "Silencio", "Speech" to "Voz humana", "Wind" to "Viento",
            "Wind noise (microphone)" to "Ruido de viento en micrófono", "Rain" to "Lluvia",
            "Hum" to "Zumbido grave", "Mains hum" to "Zumbido eléctrico (red)",
            "White noise" to "Ruido blanco", "Pink noise" to "Ruido rosa", "Noise" to "Ruido",
            "Static" to "Estática", "Vibration" to "Vibración", "Music" to "Música",
            "Vehicle" to "Vehículo", "Engine" to "Motor", "Bird" to "Ave", "Animal" to "Animal",
            "Mechanical fan" to "Ventilador", "Inside, small room" to "Interior, cuarto pequeño",
            "Outside, rural or natural" to "Exterior rural", "Throbbing" to "Pulsación", "Rustle" to "Crujido",
            "Tap" to "Golpeteo", "Knock" to "Golpe", "Electric shaver, electric razor" to "Máquina eléctrica",
        )
        fun spanish(label: String) = SPANISH[label] ?: label
    }

    private val labels: List<String>
    private val interpreter: Interpreter?
    private val input = FloatArray(INPUT_SAMPLES)
    private val output = Array(1) { FloatArray(521) }
    private val smoothed = FloatArray(521)
    private var windows = 0

    init {
        labels = runCatching {
            context.assets.open("yamnet_labels.txt").bufferedReader().readLines().map { it.trim() }
        }.getOrDefault(emptyList())
        interpreter = runCatching {
            val fd = context.assets.openFd("yamnet.tflite")
            val buffer: MappedByteBuffer = FileInputStream(fd.fileDescriptor).channel
                .map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
            Interpreter(buffer, Interpreter.Options().setNumThreads(2)).also { tfl ->
                val inShape = tfl.getInputTensor(0).shape()
                val outShape = tfl.getOutputTensor(0).shape()
                check(inShape.contentEquals(intArrayOf(INPUT_SAMPLES))) { "Entrada inesperada ${inShape.contentToString()}" }
                check(outShape.last() == 521 && labels.size == 521) { "Salida/etiquetas inesperadas" }
            }
        }.onFailure { Log.e(TAG, "No se pudo cargar YAMNet", it) }.getOrNull()
    }

    val isReady: Boolean get() = interpreter != null

    fun reset() {
        smoothed.fill(0f); windows = 0
    }

    /** Clasifica las últimas [INPUT_SAMPLES] muestras de [samples] (float en [-1, 1]). No es reentrante. */
    fun classify(samples: FloatArray): NeuralInferenceResult {
        val tfl = interpreter ?: return NeuralInferenceResult(topClassLabel = "Modelo YAMNet no disponible")
        val start = SystemClock.elapsedRealtime()
        val from = (samples.size - INPUT_SAMPLES).coerceAtLeast(0)
        java.util.Arrays.fill(input, 0f)
        System.arraycopy(samples, from, input, INPUT_SAMPLES - (samples.size - from), samples.size - from)
        try {
            tfl.run(input, output)
        } catch (e: Exception) {
            Log.e(TAG, "Inferencia fallida", e)
            return NeuralInferenceResult(topClassLabel = "Error en la inferencia de YAMNet")
        }
        val latency = SystemClock.elapsedRealtime() - start
        // Media exponencial (~3 ventanas) para estabilizar la lectura sin ocultar cambios reales.
        val alpha = if (windows == 0) 1f else 0.4f
        val scores = output[0]
        for (i in smoothed.indices) smoothed[i] += alpha * (scores[i] - smoothed[i])
        windows++

        val top = smoothed.indices.sortedByDescending { smoothed[it] }.take(3)
            .map { LabelScore(spanish(labels[it]), smoothed[it]) }
        val bee = smoothed[BEE]; val buzz = smoothed[BUZZ]; val insect = smoothed[INSECT]
        return NeuralInferenceResult(
            active = true,
            beeConfidence = bee,
            buzzConfidence = buzz,
            insectConfidence = insect,
            vibrationConfidence = smoothed[VIBRATION],
            topClassLabel = top.first().label,
            topClassConfidence = top.first().score,
            topClasses = top,
            // Umbral heurístico sobre puntuaciones de AudioSet; no es un diagnóstico apícola.
            isBeeConfirmed = bee >= 0.15f || (buzz >= 0.2f && insect >= 0.1f),
            latencyMs = latency,
            windowsAnalyzed = windows,
        )
    }

    fun close() {
        runCatching { interpreter?.close() }
    }
}
