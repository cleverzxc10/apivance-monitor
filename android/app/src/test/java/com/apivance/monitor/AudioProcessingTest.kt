package com.apivance.monitor

import com.apivance.monitor.audio.Biquad
import com.apivance.monitor.audio.HumCanceller
import com.apivance.monitor.audio.ImaAdpcm
import com.apivance.monitor.audio.ImpulseSuppressor
import com.apivance.monitor.audio.RemoteAudioChunk
import com.apivance.monitor.audio.SpectralDenoiser
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioProcessingTest {
    private val fs = 16000f

    private fun tone(freq: Double, amp: Double, n: Int, phase: Int = 0) =
        FloatArray(n) { (amp * sin(2 * PI * freq * (it + phase) / fs)).toFloat() }

    private fun rms(x: FloatArray, from: Int = 0) =
        sqrt(x.drop(from).sumOf { it.toDouble() * it } / (x.size - from))

    @Test fun adpcmRoundTripKeepsBeeHumWithGoodSnr() {
        val n = 16000
        val src = ShortArray(n) { (6000 * sin(2 * PI * 230 * it / fs) + 2000 * sin(2 * PI * 460 * it / fs)).toInt().toShort() }
        val decoded = ImaAdpcm.decode(ImaAdpcm.encode(src), 0, n, 0, 0)
        var signal = 0.0; var error = 0.0
        for (i in 400 until n) { signal += src[i].toDouble() * src[i]; val e = src[i] - decoded[i]; error += e.toDouble() * e }
        val snr = 10 * log10(signal / error)
        assertTrue("SNR ADPCM = $snr dB", snr > 25)
    }

    @Test fun remoteChunkHeaderIsParsedAndValidated() {
        val frames = 16000
        val ch0 = ShortArray(frames) { (3000 * sin(2 * PI * 250 * it / fs)).toInt().toShort() }
        val ch1 = ShortArray(frames) { (1500 * sin(2 * PI * 500 * it / fs)).toInt().toShort() }
        val header = byteArrayOf('B'.code.toByte(), 'A'.code.toByte(), 1, 2, 7, 0, 0, 0, 0x80.toByte(), 0x3E, 0x80.toByte(), 0x3E) +
            ByteArray(8)
        val bytes = header + ImaAdpcm.encode(ch0) + ImaAdpcm.encode(ch1)
        val chunk = assertNotNull(RemoteAudioChunk.decode(bytes)).let { RemoteAudioChunk.decode(bytes)!! }
        assertEquals(7L, chunk.sequence)
        assertEquals(2, chunk.channels.size)
        assertEquals(frames, chunk.frames)
        assertNull(RemoteAudioChunk.decode(bytes.copyOf(bytes.size - 1)))
    }

    @Test fun humCancellerDetects60HzAndRemovesHarmonics() {
        val hum = HumCanceller(fs)
        val n = 16000 * 4
        val input = FloatArray(n) { i ->
            (800 * sin(2 * PI * 60 * i / fs) + 400 * sin(2 * PI * 180 * i / fs) + 300 * sin(2 * PI * 120 * i / fs)).toFloat()
        }
        val out = FloatArray(n) { hum.process(input[it]) }
        assertEquals(60, hum.detectedHz)
        assertTrue(rms(out, n - 8000) < 0.15 * rms(input, n - 8000))
    }

    @Test fun humCancellerLeavesBeeToneAlone() {
        val hum = HumCanceller(fs)
        val n = 16000 * 3
        val input = tone(237.0, 2000.0, n)
        val out = FloatArray(n) { hum.process(input[it]) }
        assertEquals(0, hum.detectedHz)
        assertTrue(abs(rms(out) - rms(input)) < 1e-3)
    }

    @Test fun impulseSuppressorClipsWifiClicks() {
        val imp = ImpulseSuppressor()
        val x = tone(220.0, 1000.0, 8000)
        x[6000] = 30000f
        val y = FloatArray(x.size) { imp.process(x[it]) }
        assertTrue(y[6000] < 6000f)
        assertEquals(x[5000], y[5000], 1e-3f)
    }

    @Test fun denoiserPreservesLowBandAndAttenuatesHiss() {
        val rnd = java.util.Random(1)
        val n = 16000 * 4
        val bee = tone(250.0, 3000.0, n)
        val hiss = FloatArray(n) { (rnd.nextGaussian() * 200).toFloat() }
        val d = SpectralDenoiser(fs)
        val out = FloatArray(n) { d.process(bee[it] + hiss[it]) }
        // Banda de abejas (<800 Hz) intacta: comparar contra el tono retrasado 512 muestras.
        val lp1 = Biquad().lowPass(700f, 0.7071f, fs); val lp2 = Biquad().lowPass(700f, 0.7071f, fs)
        val lowOut = FloatArray(n) { lp2.process(lp1.process(out[it])) }
        val ratio = rms(lowOut, n / 2) / rms(bee, n / 2)
        assertTrue("ganancia banda baja = $ratio", ratio in 0.9..1.1)
        // Siseo por encima de 2 kHz atenuado al menos ~6 dB.
        val hpA = Biquad().highPass(2000f, 0.7071f, fs); val hpB = Biquad().highPass(2000f, 0.7071f, fs)
        val hpC = Biquad().highPass(2000f, 0.7071f, fs); val hpD = Biquad().highPass(2000f, 0.7071f, fs)
        val hiIn = FloatArray(n) { hpB.process(hpA.process(hiss[it])) }
        val hiOut = FloatArray(n) { hpD.process(hpC.process(out[it])) }
        val hiRatio = rms(hiOut, n / 2) / rms(hiIn, n / 2)
        assertTrue("siseo restante = $hiRatio", hiRatio < 0.5)
    }
}
