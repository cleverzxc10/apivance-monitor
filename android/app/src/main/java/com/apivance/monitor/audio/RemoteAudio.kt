package com.apivance.monitor.audio

/**
 * Bloque de audio remoto decodificado (16 kHz, uno o dos canales).
 * Formato generado por el firmware (src/audio_streamer.cpp), little-endian:
 *  0 'B' 1 'A' 2 versión=1 3 canales | 4..7 secuencia | 8..9 Hz | 10..11 tramas por canal
 *  12.. por canal: predictor int16, índice uint8, reservado | datos IMA-ADPCM planos por canal.
 */
class RemoteAudioChunk(val sequence: Long, val sampleRate: Int, val channels: Array<ShortArray>) {
    val frames: Int get() = channels[0].size

    companion object {
        fun decode(bytes: ByteArray): RemoteAudioChunk? {
            if (bytes.size < 16 || bytes[0] != 'B'.code.toByte() || bytes[1] != 'A'.code.toByte() || bytes[2].toInt() != 1) return null
            val channelCount = bytes[3].toInt() and 0xFF
            if (channelCount !in 1..2) return null
            val seq = u16(bytes, 4).toLong() or (u16(bytes, 6).toLong() shl 16)
            val rate = u16(bytes, 8)
            val frames = u16(bytes, 10)
            val bytesPerChannel = (frames + 1) / 2
            val header = 12 + 4 * channelCount
            if (rate != 16000 || frames == 0 || bytes.size != header + channelCount * bytesPerChannel) return null
            val out = Array(channelCount) { c ->
                val h = 12 + 4 * c
                ImaAdpcm.decode(
                    bytes, header + c * bytesPerChannel, frames,
                    predictor = u16(bytes, h).toShort().toInt(),
                    index = bytes[h + 2].toInt() and 0xFF,
                )
            }
            return RemoteAudioChunk(seq, rate, out)
        }

        private fun u16(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
    }
}

/** Decodificador IMA/DVI ADPCM de 4 bits (nibble bajo primero), idéntico al codificador del ESP32. */
object ImaAdpcm {
    private val STEP = intArrayOf(
        7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
        50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
        337, 371, 408, 449, 494, 544, 598, 658, 724, 796, 876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
        2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
        15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767,
    )
    private val INDEX = intArrayOf(-1, -1, -1, -1, 2, 4, 6, 8, -1, -1, -1, -1, 2, 4, 6, 8)

    fun decode(data: ByteArray, offset: Int, frames: Int, predictor: Int, index: Int): ShortArray {
        val out = ShortArray(frames)
        var pred = predictor
        var idx = index.coerceIn(0, 88)
        for (i in 0 until frames) {
            val byte = data[offset + (i shr 1)].toInt() and 0xFF
            val code = if (i and 1 == 0) byte and 0x0F else byte shr 4
            val step = STEP[idx]
            var delta = step shr 3
            if (code and 4 != 0) delta += step
            if (code and 2 != 0) delta += step shr 1
            if (code and 1 != 0) delta += step shr 2
            pred = if (code and 8 != 0) pred - delta else pred + delta
            pred = pred.coerceIn(-32768, 32767)
            idx = (idx + INDEX[code]).coerceIn(0, 88)
            out[i] = pred.toShort()
        }
        return out
    }

    /** Codificador de referencia (pruebas). */
    fun encode(samples: ShortArray, predictor: Int = 0, index: Int = 0): ByteArray {
        val out = ByteArray((samples.size + 1) / 2)
        var pred = predictor
        var idx = index
        for (i in samples.indices) {
            var step = STEP[idx]
            var diff = samples[i] - pred
            var code = 0
            if (diff < 0) { code = 8; diff = -diff }
            var delta = step shr 3
            if (diff >= step) { code = code or 4; diff -= step; delta += step }
            step = step shr 1
            if (diff >= step) { code = code or 2; diff -= step; delta += step }
            step = step shr 1
            if (diff >= step) { code = code or 1; delta += step }
            pred = (if (code and 8 != 0) pred - delta else pred + delta).coerceIn(-32768, 32767)
            idx = (idx + INDEX[code]).coerceIn(0, 88)
            if (i and 1 == 0) out[i shr 1] = code.toByte()
            else out[i shr 1] = (out[i shr 1].toInt() or (code shl 4)).toByte()
        }
        return out
    }
}
