package com.apivance.monitor

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import com.apivance.monitor.ml.NeuralInferenceResult
import com.apivance.monitor.audio.RemoteAudioChunk
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

sealed interface FeedEvent {
    data object Connecting : FeedEvent
    data object Connected : FeedEvent
    data class Disconnected(val message: String) : FeedEvent
    data class Reading(val reading: TelemetryReading) : FeedEvent
}

class TelemetryRepository {
    val configured = BuildConfig.SUPABASE_URL.startsWith("https://") &&
        BuildConfig.BEE_VIEWER_TOKEN.isNotBlank() && BuildConfig.BEE_DEVICE_ID.isNotBlank()
    private val http = OkHttpClient.Builder().readTimeout(0, TimeUnit.MILLISECONDS)
        .connectTimeout(15, TimeUnit.SECONDS).pingInterval(20, TimeUnit.SECONDS).build()

    // --- Audio remoto bajo demanda (llega por el mismo WSS autenticado de bee-live) ---
    private val _audio = MutableSharedFlow<RemoteAudioChunk>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val audio: SharedFlow<RemoteAudioChunk> = _audio.asSharedFlow()
    @Volatile private var socketRef: WebSocket? = null
    @Volatile private var refreshRequested = false
    @Volatile var audioWanted: Boolean = false
        set(value) {
            field = value
            socketRef?.send(if (value) LISTEN else STOP)
        }

    /** Renueva la solicitud de audio (el servidor la mantiene 15 s). */
    fun renewAudioRequest() { if (audioWanted) socketRef?.send(LISTEN) }

    private companion object {
        const val LISTEN = "{\"type\":\"audio_listen\"}"
        const val STOP = "{\"type\":\"audio_stop\"}"
    }

    private fun connection() = callbackFlow<FeedEvent> {
        val url = BuildConfig.SUPABASE_URL.replaceFirst("https://", "wss://").trimEnd('/') +
            "/functions/v1/bee-live?device_id=" + BuildConfig.BEE_DEVICE_ID
        val request = Request.Builder().url(url)
            .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
            .header("X-Bee-Token", BuildConfig.BEE_VIEWER_TOKEN).build()
        val socket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                socketRef = webSocket
                if (audioWanted) webSocket.send(LISTEN)
                trySend(FeedEvent.Connected)
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val json = JSONObject(text)
                    when (json.optString("type")) {
                        "audio" -> {
                            val bytes = android.util.Base64.decode(json.optString("data"), android.util.Base64.DEFAULT)
                            RemoteAudioChunk.decode(bytes)?.let { _audio.tryEmit(it) }
                        }
                        "heartbeat" -> Unit
                        "reconnect" -> { refreshRequested = true; webSocket.close(1000, "refresh") }
                        "error" -> {
                            trySend(FeedEvent.Disconnected("Reconectando con la colmena"))
                            webSocket.close(1000, "retry")
                        }
                        else -> TelemetryParser.parse(text)?.let { trySend(FeedEvent.Reading(it)) }
                    }
                } catch (_: Exception) {
                    trySend(FeedEvent.Disconnected("No se pudo interpretar la lectura"))
                    webSocket.close(1000, "invalid data")
                }
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                trySend(FeedEvent.Disconnected("Reconectando…")); close()
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val message = if (response?.code == 401) "Esta instalación no tiene acceso a la colmena" else "Sin conexión. Reintentando…"
                trySend(FeedEvent.Disconnected(message)); close()
            }
        })
        awaitClose { if (socketRef === socket) socketRef = null; socket.cancel() }
    }

    fun events() = flow<FeedEvent> {
        if (!configured) { emit(FeedEvent.Disconnected("Esta instalación todavía no está vinculada a una colmena")); return@flow }
        var retryDelay = 1500L
        while (currentCoroutineContext().isActive) {
            emit(FeedEvent.Connecting)
            emitAll(connection().onEach { if (it is FeedEvent.Reading) retryDelay = 1500L })
            // La renovación periódica del servidor (~90 s) se reconecta al instante para no cortar el audio.
            if (refreshRequested) { refreshRequested = false; continue }
            delay(retryDelay)
            retryDelay = (retryDelay * 2).coerceAtMost(30000)
        }
    }
}

data class BeeUiState(
    val connected: Boolean = false,
    val connecting: Boolean = true,
    val message: String = "Conectando con la colmena…",
    val reading: TelemetryReading? = null,
    val history: List<TelemetryReading> = emptyList(),
    val receivedElapsedMs: Long? = null,
    val aiDiagnosis: HiveAiDiagnosis = HiveAiEngine.analyze(null, emptyList()),
    val operationMode: OperationMode = OperationMode.LIVE,
    val isDarkTheme: Boolean = true,
    val audioPlayerState: AudioPlayerState = AudioPlayerState(),
    val recordingsState: RecordingsManagerState = RecordingsManagerState(),
    val neuralInference: NeuralInferenceResult = NeuralInferenceResult(),
)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class BeeViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = TelemetryRepository()
    private val retry = MutableStateFlow(0)
    private val operationModeFlow = MutableStateFlow(OperationMode.LIVE)
    private val darkThemeFlow = MutableStateFlow(true)
    val audioPlayer = HiveAudioPlayer(application, repository)
    val recordingsManager = SavedRecordingsManager(application, viewModelScope)

    private val liveStream = retry.flatMapLatest { repository.events() }.scan(BeeUiState()) { state, event ->
        when (event) {
            FeedEvent.Connecting -> state.copy(connected = false, connecting = true)
            FeedEvent.Connected -> state.copy(connected = true, connecting = false, message = "Esperando datos del ESP32")
            is FeedEvent.Disconnected -> state.copy(connected = false, connecting = false, message = event.message)
            is FeedEvent.Reading -> {
                val old = state.reading
                if (old != null && event.reading.receivedAt.isBefore(old.receivedAt)) state
                else {
                    val newHistory = if (old?.receivedAt == event.reading.receivedAt) {
                        state.history
                    } else {
                        (state.history + event.reading).takeLast(60)
                    }
                    val diagnosis = HiveAiEngine.analyze(event.reading, newHistory)
                    state.copy(
                        reading = event.reading,
                        receivedElapsedMs = SystemClock.elapsedRealtime(),
                        history = newHistory,
                        aiDiagnosis = diagnosis,
                    )
                }
            }
        }
    }

    val state = combine(liveStream, operationModeFlow, darkThemeFlow, audioPlayer.state, recordingsManager.state) { liveState, mode, isDark, playerState, recState ->
        if (mode == OperationMode.LIVE) {
            audioPlayer.updateTelemetry(liveState.reading, liveState.aiDiagnosis)
            liveState.copy(
                operationMode = mode,
                isDarkTheme = isDark,
                audioPlayerState = playerState,
                recordingsState = recState,
                neuralInference = playerState.neuralResult
            )
        } else {
            val simReading = HiveAiEngine.createSimulatedReading(mode, liveState.reading)
            val simHistory = buildSimulatedHistory(mode, simReading)
            val simDiagnosis = HiveAiEngine.analyze(simReading, simHistory)
            audioPlayer.updateTelemetry(simReading, simDiagnosis)
            liveState.copy(
                connected = true,
                connecting = false,
                reading = simReading,
                history = simHistory,
                receivedElapsedMs = SystemClock.elapsedRealtime(),
                aiDiagnosis = simDiagnosis,
                operationMode = mode,
                isDarkTheme = isDark,
                audioPlayerState = playerState,
                recordingsState = recState,
                neuralInference = playerState.neuralResult
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BeeUiState())

    fun reconnect() { retry.value += 1 }

    fun setOperationMode(mode: OperationMode) {
        operationModeFlow.value = mode
    }

    fun toggleTheme() {
        darkThemeFlow.value = !darkThemeFlow.value
    }

    fun toggleAudioPlay() {
        if (recordingsManager.state.value.isPlaying) {
            recordingsManager.pause()
        }
        audioPlayer.togglePlay(viewModelScope)
    }

    fun selectAudioChannel(channel: Int) {
        audioPlayer.selectChannel(channel)
    }

    fun setAudioFilter(mode: AudioFilterMode) {
        audioPlayer.setFilterMode(mode)
    }

    fun setAudioVolume(vol: Float) {
        audioPlayer.setVolume(vol)
    }

    fun setNoiseReduction(enabled: Boolean) {
        audioPlayer.setNoiseReduction(enabled)
    }

    fun setAudioGain(gain: Float) {
        audioPlayer.setSoftwareGain(gain)
    }

    fun startAudioRecording() {
        audioPlayer.startRecording()
    }

    fun stopAudioRecording(context: android.content.Context) {
        viewModelScope.launch {
            audioPlayer.stopAndSaveRecording(context)
            recordingsManager.refreshRecordings()
        }
    }

    fun togglePlaySavedRecording(file: File) {
        if (audioPlayer.state.value.isPlaying) {
            audioPlayer.stop()
        }
        recordingsManager.togglePlay(file)
    }

    fun deleteSavedRecording(file: File) {
        recordingsManager.deleteRecording(file)
    }

    fun refreshSavedRecordings() {
        recordingsManager.refreshRecordings()
    }

    fun setStationIp(ip: String) {
        audioPlayer.setStationIp(ip)
    }

    override fun onCleared() {
        super.onCleared()
        audioPlayer.destroy()
        recordingsManager.release()
    }

    private fun buildSimulatedHistory(mode: OperationMode, target: TelemetryReading): List<TelemetryReading> {
        val count = 24
        val now = Instant.now()
        val list = mutableListOf<TelemetryReading>()

        for (i in 0 until count) {
            val pastTime = now.minusSeconds((count - i) * 120L)
            val kg = when (mode) {
                OperationMode.DEMO_SWARM -> {
                    if (i < 16) 13.10 - (i * 0.005)
                    else 13.02 - ((i - 15) * 0.22)
                }
                OperationMode.DEMO_HARVEST -> {
                    18.10 + (i * 0.055)
                }
                OperationMode.DEMO_OPTIMAL -> {
                    15.60 + (if (i % 2 == 0) 0.02 else -0.02)
                }
                OperationMode.DEMO_QUEENLESS -> {
                    8.95 - (i * 0.004)
                }
                OperationMode.LIVE -> target.weight.kilograms ?: 10.0
            }
            val w = target.weight.copy(kilograms = kg)
            list.add(target.copy(sampledAt = pastTime, receivedAt = pastTime, weight = w))
        }
        return list
    }
}
