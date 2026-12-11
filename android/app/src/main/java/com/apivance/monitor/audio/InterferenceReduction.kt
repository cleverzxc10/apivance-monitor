package com.apivance.monitor.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/** Biquad genérico (RBJ) en forma directa I. */
class Biquad {
    private var b0 = 1f; private var b1 = 0f; private var b2 = 0f; private var a1 = 0f; private var a2 = 0f
    private var x1 = 0f; private var x2 = 0f; private var y1 = 0f; private var y2 = 0f

    fun highPass(f: Float, q: Float, fs: Float) = apply {
        val w = 2.0 * PI * f / fs; val c = cos(w).toFloat(); val al = (sin(w) / (2 * q)).toFloat()
        set((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + al, -2 * c, 1 - al)
    }
    fun lowPass(f: Float, q: Float, fs: Float) = apply {
        val w = 2.0 * PI * f / fs; val c = cos(w).toFloat(); val al = (sin(w) / (2 * q)).toFloat()
        set((1 - c) / 2, 1 - c, (1 - c) / 2, 1 + al, -2 * c, 1 - al)
    }
    fun notch(f: Float, q: Float, fs: Float) = apply {
        val w = 2.0 * PI * f / fs; val c = cos(w).toFloat(); val al = (sin(w) / (2 * q)).toFloat()
        set(1f, -2 * c, 1f, 1 + al, -2 * c, 1 - al)
    }
    private fun set(nb0: Float, nb1: Float, nb2: Float, a0: Float, na1: Float, na2: Float) {
        b0 = nb0 / a0; b1 = nb1 / a0; b2 = nb2 / a0; a1 = na1 / a0; a2 = na2 / a0
    }
    fun process(x: Float): Float {
        val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1; x1 = x; y2 = y1; y1 = if (abs(y) < 1e-20f) 0f else y
        return y1
    }
}

/**
 * Detecta zumbido de red eléctrica (50 o 60 Hz) con Goertzel sobre ventanas de 1 s y, solo si
 * está presente, aplica muescas estrechas (Q≈35) en sus armónicos hasta ~500 Hz. Las abejas no
 * emiten en 50/60 Hz exactos, por eso la detección usa el fundamental y armónicos impares.
 */
class HumCanceller(private val fs: Float = 16000f) {
    private val window = fs.toInt()
    private val buffer = FloatArray(window)
    private var filled = 0
    @Volatile var detectedHz: Int = 0
        private set
    private var notches: List<Biquad> = emptyList()
    private var confidence = 0

    fun process(x: Float): Float {
        buffer[filled++] = x
        if (filled == window) { filled = 0; analyze() }
        var y = x
        for (n in notches) y = n.process(y)
        return y
    }

    private fun goertzel(freq: Double): Double {
        val k = 2.0 * cos(2.0 * PI * freq / fs)
        var s1 = 0.0; var s2 = 0.0
        for (v in buffer) { val s = v + k * s1 - s2; s2 = s1; s1 = s }
        return s1 * s1 + s2 * s2 - k * s1 * s2
    }

    private fun humRatio(f0: Double): Double {
        var tone = 0.0; var ref = 0.0
        for (h in intArrayOf(1, 3, 5)) {
            tone += goertzel(f0 * h)
            ref += (goertzel(f0 * h - 6) + goertzel(f0 * h + 6)) / 2
        }
        return tone / (ref + 1e-9)
    }

    private fun analyze() {
        val r50 = humRatio(50.0); val r60 = humRatio(60.0)
        val best = if (r50 >= r60) 50 else 60
        val ratio = maxOf(r50, r60)
        // Histéresis: 2 ventanas consecutivas para activar o desactivar.
        confidence = if (ratio > 10.0) (confidence + 1).coerceAtMost(3) else (confidence - 1).coerceAtLeast(-3)
        val target = when {
            confidence >= 2 -> best
            confidence <= -2 -> 0
            else -> detectedHz
        }
        if (target != detectedHz) {
            detectedHz = target
            notches = if (target == 0) emptyList() else
                (1..(520 / target)).map { Biquad().notch((target * it).toFloat(), 35f, fs) }
        }
    }
}

/** Suprime clics/impulsos (ráfagas de RF del Wi-Fi, golpes eléctricos) limitando a 5× el RMS lento. */
class ImpulseSuppressor(private val factor: Float = 5f) {
    private var meanSquare = 0f
    private var warm = 0

    fun process(x: Float): Float {
        val limit = factor * sqrt(meanSquare)
        val y = if (warm > 1600 && abs(x) > limit && limit > 4f) sign(x) * limit else x
        meanSquare += (y * y - meanSquare) / 3200f   // τ ≈ 200 ms
        if (warm <= 1600) warm++
        return y
    }
}

/**
 * Reducción espectral de ruido de fondo (siseo del micrófono y cuantización) por STFT de 512 puntos,
 * 50 % de solape y ventana raíz de Hann. Solo actúa por encima de [protectBelowHz] para no atenuar el
 * zumbido estacionario de la colmena (100–700 Hz), que un estimador de mínimos confundiría con ruido.
 * Latencia: 512 muestras (32 ms).
 */
class SpectralDenoiser(fs: Float = 16000f, protectBelowHz: Float = 800f) {
    private val n = 512
    private val hop = n / 2
    private val window = FloatArray(n) { sqrt(0.5f - 0.5f * cos(2.0 * PI * it / n).toFloat()) }
    private val history = FloatArray(n)
    private val ola = FloatArray(n)
    private val pending = FloatArray(hop)
    private var index = 0
    private val re = FloatArray(n)
    private val im = FloatArray(n)
    private val bins = n / 2 + 1
    private val smoothed = FloatArray(bins)
    private val noise = FloatArray(bins)
    private val gain = FloatArray(bins) { 1f }
    private val firstBin = (protectBelowHz / fs * n).toInt().coerceAtLeast(1)
    private var frames = 0
    private val fft = Fft(n)

    fun process(x: Float): Float {
        val y = pending[index]
        history[n - hop + index] = x
        if (++index == hop) { index = 0; frame() }
        return y
    }

    private fun frame() {
        for (i in 0 until n) { re[i] = history[i] * window[i]; im[i] = 0f }
        fft.transform(re, im, inverse = false)
        for (k in 0 until bins) {
            val p = re[k] * re[k] + im[k] * im[k]
            smoothed[k] = if (frames == 0) p else 0.7f * smoothed[k] + 0.3f * p
            noise[k] = when {
                frames < 8 -> if (frames == 0) smoothed[k] else minOf(noise[k], smoothed[k])
                smoothed[k] < noise[k] -> 0.9f * noise[k] + 0.1f * smoothed[k]
                else -> noise[k] * 1.003f + 1e-6f   // sube ~0,8 dB/s: sigue cambios lentos del fondo
            }
            val target = if (k < firstBin) 1f else (1f - 3.0f * noise[k] / (smoothed[k] + 1e-9f)).coerceIn(0.3f, 1f)
            // Ataque rápido, liberación lenta: reduce el "ruido musical".
            gain[k] = if (target > gain[k]) 0.5f * gain[k] + 0.5f * target else 0.85f * gain[k] + 0.15f * target
        }
        frames++
        for (k in 0 until bins) {
            re[k] *= gain[k]; im[k] *= gain[k]
            if (k in 1 until n / 2) { re[n - k] *= gain[k]; im[n - k] *= gain[k] }
        }
        fft.transform(re, im, inverse = true)
        for (i in 0 until n) ola[i] += re[i] * window[i]
        System.arraycopy(ola, 0, pending, 0, hop)
        System.arraycopy(ola, hop, ola, 0, n - hop)
        java.util.Arrays.fill(ola, n - hop, n, 0f)
        System.arraycopy(history, hop, history, 0, n - hop)
    }
}

/** FFT compleja radix-2 iterativa en sitio; la inversa queda normalizada por 1/n. */
class Fft(private val n: Int) {
    private val levels = Integer.numberOfTrailingZeros(n)
    private val cosT = FloatArray(n / 2) { cos(2.0 * PI * it / n).toFloat() }
    private val sinT = FloatArray(n / 2) { sin(2.0 * PI * it / n).toFloat() }
    private val rev = IntArray(n) { Integer.reverse(it) ushr (32 - levels) }

    init { require(n >= 2 && n and (n - 1) == 0) { "n debe ser potencia de 2" } }

    fun transform(re: FloatArray, im: FloatArray, inverse: Boolean) {
        for (i in 0 until n) {
            val j = rev[i]
            if (j > i) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
        }
        val s = if (inverse) 1f else -1f
        var size = 2
        while (size <= n) {
            val half = size / 2; val step = n / size
            var start = 0
            while (start < n) {
                var k = 0
                for (j in start until start + half) {
                    val wr = cosT[k]; val wi = s * sinT[k]
                    val l = j + half
                    val tr = re[l] * wr - im[l] * wi
                    val ti = re[l] * wi + im[l] * wr
                    re[l] = re[j] - tr; im[l] = im[j] - ti
                    re[j] += tr; im[j] += ti
                    k += step
                }
                start += size
            }
            size *= 2
        }
        if (inverse) { val inv = 1f / n; for (i in 0 until n) { re[i] *= inv; im[i] *= inv } }
    }
}

/**
 * Cadena de acondicionamiento por canal: pasaaltos 60 Hz → muescas de red (auto) → supresión de
 * impulsos → pasabajos 4º orden 3,6 kHz → [reducción espectral opcional].
 * [clean] es la señal sin reducción espectral ni ganancia: la que debe analizar YAMNet.
 */
class ChannelConditioner(fs: Float = 16000f) {
    private val hp = Biquad().highPass(60f, 0.7071f, fs)
    private val hum = HumCanceller(fs)
    private val impulse = ImpulseSuppressor()
    private val lp1 = Biquad().lowPass(3600f, 0.5412f, fs)
    private val lp2 = Biquad().lowPass(3600f, 1.3066f, fs)
    private val denoiser = SpectralDenoiser(fs)
    var clean = 0f
        private set
    val humHz: Int get() = hum.detectedHz

    fun process(x: Float, reduceNoise: Boolean): Float {
        clean = lp2.process(lp1.process(impulse.process(hum.process(hp.process(x)))))
        // El denoiser procesa siempre para mantener su estimación y una latencia constante.
        val denoised = denoiser.process(clean)
        return if (reduceNoise) denoised else clean
    }
}
