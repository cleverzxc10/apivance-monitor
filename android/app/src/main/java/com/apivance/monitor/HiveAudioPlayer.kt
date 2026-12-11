package com.apivance.monitor

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import com.apivance.monitor.audio.ChannelConditioner
import com.apivance.monitor.audio.RemoteAudioChunk
import com.apivance.monitor.ml.NeuralInferenceResult
import com.apivance.monitor.ml.YamnetAudioClassifier
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class AudioFilterMode(val label: String, val passRange: String, val centerHz: Float, val qFactor: Float) {
    FULL_SPECTRUM("Directo (Banda Completa)", "60 Hz - 3,6 kHz (acondicionado)", 1000f, 0.707f),
    BROOD_HEATING("Nido de Cría", "100 - 300 Hz (Aislar calentamiento)", 200f, 1.4f),
    QUEEN_PIPING("Canto de Reina / Enjambre", "330 - 550 Hz (Piping & Quacking)", 440f, 2.0f),
    FANNING("Ventilación Piquera", "150 - 250 Hz (Batido de alas)", 190f, 2.5f)
}

/** Origen del audio en reproducción. */
enum class AudioSource(val label: String) {
    NONE("—"),
    LAN("Red local · directo"),
    INTERNET("Internet · vía nube"),
}

data class AudioPlayerState(
    val isPlaying: Boolean = false,
    val isConnecting: Boolean = false,
    val selectedChannel: Int = 0, // 0 = Cría (Interior Mic0), 1 = Piquera (Exterior Mic1), 2 = Estéreo Binaural
    val filterMode: AudioFilterMode = AudioFilterMode.FULL_SPECTRUM,
    val volume: Float = 0.90f,
    val softwareGain: Float = 3.0f, // 1.0x a 8.0x ganancia acústica
    val liveRms: Double = 0.0,
    val waveformPoints: List<Float> = List(48) { 0f },
    val realBandEnergies: List<Int> = List(5) { 0 },
    val stationIp: String = "",
    val connectionStatus: String = "Listo para escuchar",
    val source: AudioSource = AudioSource.NONE,
    val noiseReduction: Boolean = true,
    /** Frecuencia de red eléctrica detectada y cancelada (0 = no hay zumbido de red). */
    val humHz: Int = 0,
    val isRecording: Boolean = false,
    val lastRecordedFile: String? = null,
    val neuralResult: NeuralInferenceResult = NeuralInferenceResult(),
)

/**
 * Filtro IIR Biquad Pasabanda de 2º orden en tiempo real para aislamiento acústico apícola.
 */
class BiquadBandpassFilter(centerFreq: Float, q: Float, sampleRate: Float = 16000f) {
    private var b0 = 1.0f
    private var b2 = 0.0f
    private var a1 = 0.0f
    private var a2 = 0.0f
    private var x1 = 0.0f
    private var x2 = 0.0f
    private var y1 = 0.0f
    private var y2 = 0.0f

    init { configure(centerFreq, q, sampleRate) }

    fun configure(centerFreq: Float, q: Float, sampleRate: Float = 16000f) {
        val omega = (2.0 * PI * centerFreq / sampleRate).toFloat()
        val alpha = sin(omega) / (2.0f * q)
        val a0 = 1.0f + alpha
        b0 = alpha / a0
        b2 = -alpha / a0
        a1 = (-2.0f * cos(omega)) / a0
        a2 = (1.0f - alpha) / a0
        reset()
    }

    fun process(sample: Float): Float {
        val out = b0 * sample + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1; x1 = sample; y2 = y1; y1 = out
        return out
    }

    fun reset() { x1 = 0f; x2 = 0f; y1 = 0f; y2 = 0f }
}

/**
 * Estetoscopio digital de Apivance.
 *
 * Fuentes de audio, por orden de preferencia:
 *  1. Red local: TCP directo al ESP32-S3 (puerto 8080, PCM 16 bits estéreo, ~50 ms de retardo),
 *     solo si la app está en la misma subred que la IP que informa la telemetría.
 *  2. Internet: el ESP32 sube bloques IMA-ADPCM de 1 s a Supabase bajo demanda y llegan por el WSS
 *     de bee-live, desde cualquier red (~3 s de retardo por el búfer anti-cortes).
 *
 * Todo el audio pasa por la misma cadena: acondicionamiento por canal ([ChannelConditioner]:
 * pasaaltos, cancelación de red 50/60 Hz, supresión de impulsos, pasabajos y reducción espectral
 * opcional), filtro biológico elegido, ganancia y saturación suave. YAMNet analiza la señal
 * acondicionada SIN ganancia, sin filtro biológico y sin reducción espectral.
 */
class HiveAudioPlayer(
    private val context: Context? = null,
    private val repository: TelemetryRepository? = null,
) {
    private val _state = MutableStateFlow(AudioPlayerState())
    val state: StateFlow<AudioPlayerState> = _state.asStateFlow()

    private val sampleRate = 16000
    private val classifier = context?.let { YamnetAudioClassifier(it) }
    private val inferenceDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val inferenceScope = CoroutineScope(SupervisorJob() + inferenceDispatcher)
    private val inferenceBusy = AtomicBoolean(false)
    private val yamnetRing = FloatArray(YamnetAudioClassifier.INPUT_SAMPLES)
    private var yamnetIdx = 0
    private var yamnetFilled = 0
    private var lastYamnetRun = 0L

    private var audioJob: Job? = null
    private val isRunning = AtomicBoolean(false)
    private var audioTrack: AudioTrack? = null
    @Volatile private var activeSocket: Socket? = null

    @Volatile private var currentStationIp: String = ""
    @Volatile private var manualStationIp: String? = null

    private val recordingBuffer = ArrayList<Short>(16000 * 10)
    private val isRecordingActive = AtomicBoolean(false)

    // ------------------------------------------------------------------ API pública

    fun updateTelemetry(reading: TelemetryReading?, @Suppress("UNUSED_PARAMETER") diagnosis: HiveAiDiagnosis? = null) {
        reading?.stationIp?.takeIf { it.isNotBlank() && manualStationIp == null }?.let { ip ->
            if (ip != currentStationIp) {
                currentStationIp = ip
                _state.value = _state.value.copy(stationIp = ip)
            }
        }
    }

    fun setStationIp(ip: String) {
        val trimmed = ip.trim()
        manualStationIp = trimmed.ifBlank { null }
        if (trimmed.isNotBlank()) {
            currentStationIp = trimmed
            _state.value = _state.value.copy(stationIp = trimmed)
        }
    }

    fun togglePlay(scope: CoroutineScope) {
        if (_state.value.isPlaying || _state.value.isConnecting) stop() else start(scope)
    }

    fun selectChannel(channel: Int) {
        _state.value = _state.value.copy(selectedChannel = channel.coerceIn(0, 2))
        classifier?.reset()
    }

    fun setFilterMode(mode: AudioFilterMode) {
        _state.value = _state.value.copy(filterMode = mode)
    }

    fun setNoiseReduction(enabled: Boolean) {
        _state.value = _state.value.copy(noiseReduction = enabled)
    }

    fun setVolume(vol: Float) {
        val clamped = vol.coerceIn(0f, 1f)
        _state.value = _state.value.copy(volume = clamped)
        audioTrack?.setVolume(clamped)
    }

    fun setSoftwareGain(gain: Float) {
        _state.value = _state.value.copy(softwareGain = gain.coerceIn(1.0f, 8.0f))
    }

    fun start(scope: CoroutineScope) {
        if (isRunning.getAndSet(true)) return
        _state.value = _state.value.copy(isConnecting = true, connectionStatus = "Conectando con la colmena…")
        audioJob = scope.launch(Dispatchers.IO) {
            try {
                val lan = connectLan()
                if (lan != null) runLan(lan) else runRemote()
            } catch (e: Exception) {
                if (isRunning.get()) {
                    _state.value = _state.value.copy(connectionStatus = "Error de audio: ${e.localizedMessage ?: "fallo de conexión"}")
                }
            } finally {
                cleanup()
            }
        }
    }

    fun stop() {
        isRunning.set(false)
        isRecordingActive.set(false)
        repository?.audioWanted = false
        runCatching { activeSocket?.close() }
        audioJob?.cancel()
        audioJob = null
        _state.value = _state.value.copy(
            isPlaying = false,
            isConnecting = false,
            source = AudioSource.NONE,
            connectionStatus = "Audio detenido",
            waveformPoints = List(48) { 0f },
            isRecording = false,
            neuralResult = NeuralInferenceResult(),
        )
    }

    fun startRecording() {
        synchronized(recordingBuffer) { recordingBuffer.clear() }
        isRecordingActive.set(true)
        _state.value = _state.value.copy(isRecording = true)
    }

    suspend fun stopAndSaveRecording(context: Context): String? = withContext(Dispatchers.IO) {
        isRecordingActive.set(false)
        _state.value = _state.value.copy(isRecording = false)
        val samples: ShortArray
        synchronized(recordingBuffer) {
            samples = recordingBuffer.toShortArray()
            recordingBuffer.clear()
        }
        if (samples.isEmpty()) return@withContext null
        try {
            val file = File(context.filesDir, "apivance_audio_${System.currentTimeMillis() / 1000}.wav")
            saveWavFile(file, samples, sampleRate)
            _state.value = _state.value.copy(lastRecordedFile = file.absolutePath)
            file.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    fun destroy() {
        stop()
        inferenceScope.launch { classifier?.close() }
        inferenceDispatcher.close()
    }

    // ------------------------------------------------------------------ Fuentes

    /** Abre la conexión directa solo si el ESP32 está en la misma subred /24 que este dispositivo. */
    private fun connectLan(): Socket? {
        val ip = currentStationIp
        if (ip.isBlank() || (manualStationIp == null && !sameSubnet(ip))) return null
        _state.value = _state.value.copy(connectionStatus = "Probando conexión directa en la red local…")
        return try {
            Socket().apply {
                tcpNoDelay = true
                soTimeout = 4000
                connect(InetSocketAddress(ip, 8080), 1500)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun sameSubnet(ip: String): Boolean {
        val target = ip.split('.').mapNotNull { it.toIntOrNull() }
        if (target.size != 4) return false
        return NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .any { a -> val b = a.address; (0..2).all { (b[it].toInt() and 255) == target[it] } }
    }

    private suspend fun runLan(socket: Socket) {
        activeSocket = socket
        val ip = currentStationIp
        socket.getOutputStream().apply {
            write("GET /stream HTTP/1.1\r\nHost: $ip\r\nUser-Agent: Apivance-Android\r\nConnection: close\r\n\r\n".toByteArray())
            flush()
        }
        val input = socket.getInputStream()
        skipHttpHeaders(input)
        val track = createTrack(bufferMs = 250)
        track.play()
        _state.value = _state.value.copy(
            isPlaying = true, isConnecting = false, source = AudioSource.LAN,
            connectionStatus = "En vivo · red local ($ip)",
        )
        val raw = ByteArray(1024) // 256 pares estéreo de 16 bits
        val left = ShortArray(256)
        val right = ShortArray(256)
        val pipeline = Pipeline()
        while (isRunning.get() && !socket.isClosed) {
            var total = 0
            while (total < raw.size && isRunning.get()) {
                val read = input.read(raw, total, raw.size - total)
                if (read == -1) break
                total += read
            }
            val pairs = total / 4
            if (pairs == 0) break
            for (i in 0 until pairs) {
                val o = i * 4
                left[i] = ((raw[o + 1].toInt() shl 8) or (raw[o].toInt() and 0xFF)).toShort()
                right[i] = ((raw[o + 3].toInt() shl 8) or (raw[o + 2].toInt() and 0xFF)).toShort()
            }
            pipeline.process(left, right, 0, pairs, track)
            if (total < raw.size) break
        }
        if (isRunning.get()) {
            // La conexión local cayó (cambio de red, reinicio del ESP32): seguir por Internet.
            runCatching { socket.close() }
            activeSocket = null
            releaseTrack()
            runRemote()
        }
    }

    private suspend fun runRemote(): Unit = kotlinx.coroutines.coroutineScope {
        val repo = repository ?: throw IllegalStateException("Audio remoto no disponible")
        if (!repo.configured) throw IllegalStateException("Esta instalación no está vinculada a una colmena")
        val queue = Channel<RemoteAudioChunk>(capacity = 6, onBufferOverflow = BufferOverflow.DROP_OLDEST)
        _state.value = _state.value.copy(
            isConnecting = true, source = AudioSource.INTERNET,
            connectionStatus = "Solicitando audio a la colmena por Internet…",
        )
        repo.audioWanted = true
        val collector = launch { repo.audio.collect { queue.trySend(it) } }
        val keepAlive = launch {
            while (isActive) { delay(5000); repo.renewAudioRequest() }
        }
        val track = createTrack(bufferMs = 2500)
        val pipeline = Pipeline()
        try {
            var lastSeq = -1L
            var prebuffered = false
            val pending = ArrayDeque<RemoteAudioChunk>()
            while (isRunning.get()) {
                val chunk = withTimeoutOrNull(if (prebuffered) 6000L else 20000L) { queue.receive() }
                if (chunk == null) {
                    _state.value = _state.value.copy(
                        isConnecting = !prebuffered,
                        connectionStatus = if (prebuffered) "Señal interrumpida · esperando a la colmena…"
                        else "La colmena no responde: comprueba que el ESP32 esté en línea",
                    )
                    repo.renewAudioRequest()
                    if (prebuffered) { track.pause(); track.flush(); prebuffered = false }
                    continue
                }
                if (chunk.sequence == lastSeq) continue
                lastSeq = chunk.sequence
                if (!prebuffered) {
                    pending.addLast(chunk)
                    // 2 bloques (2 s) de margen absorben la variación de llegada de Internet.
                    if (pending.size < 2) {
                        _state.value = _state.value.copy(connectionStatus = "Recibiendo audio · llenando búfer…")
                        continue
                    }
                    track.play()
                    prebuffered = true
                    _state.value = _state.value.copy(
                        isPlaying = true, isConnecting = false,
                        connectionStatus = "En vivo · Internet (retardo ≈3 s)",
                    )
                    while (pending.isNotEmpty()) playChunk(pending.removeFirst(), pipeline, track)
                } else {
                    playChunk(chunk, pipeline, track)
                }
            }
        } finally {
            collector.cancel(); keepAlive.cancel()
            repo.audioWanted = false
        }
    }

    private fun playChunk(chunk: RemoteAudioChunk, pipeline: Pipeline, track: AudioTrack) {
        val left = chunk.channels[0]
        val right = chunk.channels.getOrElse(1) { left }
        var offset = 0
        while (offset < chunk.frames && isRunning.get()) {
            val count = minOf(256, chunk.frames - offset)
            pipeline.process(left, right, offset, count, track)
            offset += count
        }
    }

    // ------------------------------------------------------------------ Procesamiento

    private inner class Pipeline {
        private val cond0 = ChannelConditioner(sampleRate.toFloat())
        private val cond1 = ChannelConditioner(sampleRate.toFloat())
        private val user0 = BiquadBandpassFilter(440f, 2f, sampleRate.toFloat())
        private val user1 = BiquadBandpassFilter(440f, 2f, sampleRate.toFloat())
        private var userMode: AudioFilterMode? = null
        private val bands = listOf(175f to 2.0f, 250f to 2.5f, 440f to 3.0f, 520f to 3.0f, 900f to 2.0f)
            .map { BiquadBandpassFilter(it.first, it.second, sampleRate.toFloat()) }
        private val bandEnergy = DoubleArray(5)
        private val out = ShortArray(512)
        private val wave = FloatArray(48)
        private var waveCounter = 0
        private var lastPublish = 0L

        fun process(left: ShortArray, right: ShortArray, offset: Int, count: Int, track: AudioTrack) {
            val s = _state.value
            val channel = s.selectedChannel
            val gain = s.softwareGain
            val nr = s.noiseReduction
            if (userMode != s.filterMode) {
                userMode = s.filterMode
                user0.configure(s.filterMode.centerHz, s.filterMode.qFactor, sampleRate.toFloat())
                user1.configure(s.filterMode.centerHz, s.filterMode.qFactor, sampleRate.toFloat())
            }
            val bandFilter = s.filterMode != AudioFilterMode.FULL_SPECTRUM
            var sumSquares = 0.0
            for (i in 0 until count) {
                var a = cond0.process(left[offset + i].toFloat(), nr)
                var b = cond1.process(right[offset + i].toFloat(), nr)
                if (bandFilter) { a = user0.process(a); b = user1.process(b) }
                val la = soft(a * gain)
                val lb = soft(b * gain)
                val (outL, outR) = when (channel) {
                    0 -> la to la
                    1 -> lb to lb
                    else -> la to lb
                }
                out[2 * i] = outL; out[2 * i + 1] = outR
                val mono = if (channel == 1) lb else la
                sumSquares += mono.toDouble() * mono

                // YAMNet: señal acondicionada, sin ganancia ni filtros de usuario, en [-1, 1].
                val clean = (if (channel == 1) cond1.clean else cond0.clean) / 32768f
                yamnetRing[yamnetIdx] = clean.coerceIn(-1f, 1f)
                yamnetIdx = (yamnetIdx + 1) % yamnetRing.size
                if (yamnetFilled < yamnetRing.size) yamnetFilled++

                val analysis = if (channel == 1) b else a
                for (k in bands.indices) { val v = bands[k].process(analysis); bandEnergy[k] += (v * v).toDouble() }

                if (waveCounter % 5 == 0 && waveCounter / 5 < wave.size) wave[waveCounter / 5] = (mono / 32768f).coerceIn(-1f, 1f)
                waveCounter = (waveCounter + 1) % 240

                if (isRecordingActive.get()) synchronized(recordingBuffer) {
                    if (recordingBuffer.size < sampleRate * 15) recordingBuffer.add(mono)
                }
            }
            // Escritura bloqueante: marca el ritmo de reproducción en tiempo real.
            track.write(out, 0, count * 2)

            val now = SystemClock.elapsedRealtime()
            if (now - lastPublish >= 50) {
                lastPublish = now
                val total = bandEnergy.sum().coerceAtLeast(1.0)
                _state.value = _state.value.copy(
                    liveRms = sqrt(sumSquares / count.coerceAtLeast(1)),
                    waveformPoints = wave.toList(),
                    realBandEnergies = bandEnergy.map { ((it / total) * 100).toInt().coerceIn(2, 95) },
                    humHz = maxOf(cond0.humHz, cond1.humHz),
                )
                bandEnergy.fill(0.0)
            }
            maybeClassify(now)
        }

        private fun soft(sample: Float): Short {
            val norm = (sample / 32768f).coerceIn(-3f, 3f)
            return (kotlin.math.tanh(norm) * 32767f).toInt().toShort()
        }
    }

    /** Inferencia YAMNet cada ~1 s sobre los últimos 0,975 s, en un hilo dedicado y sin solaparse. */
    private fun maybeClassify(now: Long) {
        val model = classifier ?: return
        if (!model.isReady || yamnetFilled < yamnetRing.size || now - lastYamnetRun < 1000) return
        if (!inferenceBusy.compareAndSet(false, true)) return
        lastYamnetRun = now
        val snapshot = FloatArray(yamnetRing.size)
        val head = yamnetIdx
        System.arraycopy(yamnetRing, head, snapshot, 0, yamnetRing.size - head)
        System.arraycopy(yamnetRing, 0, snapshot, yamnetRing.size - head, head)
        inferenceScope.launch {
            try {
                val result = model.classify(snapshot)
                if (isRunning.get()) _state.value = _state.value.copy(neuralResult = result)
            } finally {
                inferenceBusy.set(false)
            }
        }
    }

    // ------------------------------------------------------------------ Utilidades

    private fun skipHttpHeaders(input: InputStream) {
        var prev = 0
        var lineLength = 0
        while (true) {
            val b = input.read()
            if (b == -1) return
            if (b == '\n'.code) {
                if (lineLength == 0 || (lineLength == 1 && prev == '\r'.code)) return
                lineLength = 0
            } else lineLength++
            prev = b
        }
    }

    private fun createTrack(bufferMs: Int): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val wanted = sampleRate * 4 * bufferMs / 1000
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBuf, wanted))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track.setVolume(_state.value.volume)
        audioTrack = track
        return track
    }

    private fun releaseTrack() {
        runCatching { audioTrack?.pause(); audioTrack?.flush(); audioTrack?.release() }
        audioTrack = null
    }

    private fun cleanup() {
        runCatching { activeSocket?.close() }
        activeSocket = null
        releaseTrack()
        repository?.audioWanted = false
        isRunning.set(false)
        yamnetFilled = 0
        classifier?.let { m -> inferenceScope.launch { m.reset() } }
        _state.value = _state.value.copy(
            isPlaying = false,
            isConnecting = false,
            source = AudioSource.NONE,
            waveformPoints = List(48) { 0f },
            neuralResult = NeuralInferenceResult(),
        )
    }

    private fun saveWavFile(file: File, samples: ShortArray, sampleRate: Int) {
        val dataLen = samples.size * 2
        val header = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + dataLen); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(sampleRate); putInt(sampleRate * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(dataLen)
        }.array()
        val body = java.nio.ByteBuffer.allocate(dataLen).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        samples.forEach { body.putShort(it) }
        FileOutputStream(file).use { it.write(header); it.write(body.array()) }
    }
}
