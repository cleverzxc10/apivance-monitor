package com.apivance.monitor

import android.content.Context
import android.media.MediaPlayer
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class SavedAudioRecording(
    val file: File,
    val name: String,
    val dateFormatted: String,
    val sizeFormatted: String,
    val durationSeconds: Int,
    val isPlaying: Boolean = false,
    val progress: Float = 0f,
    val currentPositionSeconds: Int = 0
)

data class RecordingsManagerState(
    val recordings: List<SavedAudioRecording> = emptyList(),
    val currentlyPlayingPath: String? = null,
    val isPlaying: Boolean = false,
    val playbackProgress: Float = 0f,
    val currentPositionMs: Int = 0,
    val durationMs: Int = 0,
    val statusMessage: String? = null
)

class SavedRecordingsManager(private val context: Context, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(RecordingsManagerState())
    val state: StateFlow<RecordingsManagerState> = _state.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null
    private val dateFormat = SimpleDateFormat("dd MMM yyyy · HH:mm:ss", Locale.forLanguageTag("es-PE"))

    init {
        refreshRecordings()
    }

    fun refreshRecordings() {
        val dir = context.filesDir
        val files = dir.listFiles { f -> f.extension.equals("wav", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()

        val list = files.map { file ->
            val sizeKb = file.length() / 1024
            val sizeStr = if (sizeKb > 1024) String.format(Locale.US, "%.1f MB", sizeKb / 1024f) else "$sizeKb KB"
            // Para WAV PCM 16-bit 16000Hz mono: 32000 bytes/seg
            val durSec = ((file.length() - 44).coerceAtLeast(0) / 32000).toInt().coerceAtLeast(1)
            val isThisPlaying = (_state.value.currentlyPlayingPath == file.absolutePath && _state.value.isPlaying)
            val prog = if (isThisPlaying) _state.value.playbackProgress else 0f
            val curSec = if (isThisPlaying) (_state.value.currentPositionMs / 1000) else 0

            SavedAudioRecording(
                file = file,
                name = file.name,
                dateFormatted = dateFormat.format(Date(file.lastModified())),
                sizeFormatted = sizeStr,
                durationSeconds = durSec,
                isPlaying = isThisPlaying,
                progress = prog,
                currentPositionSeconds = curSec
            )
        }
        _state.value = _state.value.copy(recordings = list)
    }

    fun togglePlay(file: File) {
        if (_state.value.currentlyPlayingPath == file.absolutePath && _state.value.isPlaying) {
            pause()
        } else {
            play(file)
        }
    }

    fun play(file: File) {
        stopPlayback()

        try {
            mediaPlayer = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                setOnCompletionListener {
                    stopPlayback()
                    refreshRecordings()
                }
                start()
            }

            val dur = mediaPlayer?.duration ?: 0
            _state.value = _state.value.copy(
                currentlyPlayingPath = file.absolutePath,
                isPlaying = true,
                durationMs = dur,
                currentPositionMs = 0,
                playbackProgress = 0f
            )

            progressJob = scope.launch(Dispatchers.Main) {
                while (isActive && mediaPlayer?.isPlaying == true) {
                    val pos = mediaPlayer?.currentPosition ?: 0
                    val prog = if (dur > 0) pos.toFloat() / dur.toFloat() else 0f
                    _state.value = _state.value.copy(
                        currentPositionMs = pos,
                        playbackProgress = prog.coerceIn(0f, 1f)
                    )
                    refreshRecordings()
                    delay(80)
                }
            }
        } catch (e: Exception) {
            _state.value = _state.value.copy(statusMessage = "Error al reproducir: ${e.message}")
            stopPlayback()
        }
    }

    fun pause() {
        try {
            mediaPlayer?.pause()
            progressJob?.cancel()
            _state.value = _state.value.copy(isPlaying = false)
            refreshRecordings()
        } catch (_: Exception) {}
    }

    fun stopPlayback() {
        progressJob?.cancel()
        progressJob = null
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) {}
        mediaPlayer = null
        _state.value = _state.value.copy(
            currentlyPlayingPath = null,
            isPlaying = false,
            playbackProgress = 0f,
            currentPositionMs = 0
        )
    }

    fun deleteRecording(file: File): Boolean {
        if (_state.value.currentlyPlayingPath == file.absolutePath) {
            stopPlayback()
        }
        val deleted = file.delete()
        if (deleted) {
            _state.value = _state.value.copy(statusMessage = "Muestra acústica eliminada")
            refreshRecordings()
        }
        return deleted
    }

    fun release() {
        stopPlayback()
    }
}
