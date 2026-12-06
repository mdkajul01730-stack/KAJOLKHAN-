package com.example.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.sqrt

data class RecordingLiveState(
    val isRecording: Boolean = false,
    val elapsedMs: Long = 0L,
    val liveAmplitude: Float = 0f,
    val liveBars: List<Float> = emptyList()
)

class VoiceRecorderManager(private val context: Context) {

    private val _state = MutableStateFlow(RecordingLiveState())
    val state: StateFlow<RecordingLiveState> = _state.asStateFlow()

    private var recordJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var outputFile: File? = null

    @SuppressLint("MissingPermission")
    fun startRecording(
        scope: CoroutineScope,
        onFinished: (File, Long) -> Unit,
        onError: (String) -> Unit
    ) {
        if (_state.value.isRecording) return

        val sampleRate = WavAudioUtils.SAMPLE_RATE
        val channelConfig = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBuf = AudioRecord.getMinBufferSize(sampleRate, channelConfig, encoding)
            .coerceAtLeast(4096)

        val recorder = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                channelConfig,
                encoding,
                minBuf * 2
            )
        }.getOrNull()

        if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder?.release()
            onError("Microphone initialization failed")
            return
        }

        val mediaDir = File(context.filesDir, "media").apply { mkdirs() }
        val wavFile = File(mediaDir, "voice_${System.currentTimeMillis()}.wav")
        outputFile = wavFile
        audioRecord = recorder

        _state.value = RecordingLiveState(isRecording = true, elapsedMs = 0L, liveAmplitude = 0f, liveBars = emptyList())

        recordJob = scope.launch(Dispatchers.IO) {
            var totalBytesWritten = 0L
            val maxBytes = (WavAudioUtils.MAX_DURATION_MS * sampleRate * 2L) / 1000L
            val bars = mutableListOf<Float>()
            var lastUiUpdateMs = 0L

            try {
                RandomAccessFile(wavFile, "rw").use { raf ->
                    raf.setLength(0)
                    WavAudioUtils.writeWavHeader(raf, 0L, sampleRate)
                    raf.seek(44)

                    val shortBuf = ShortArray(minBuf / 2)
                    val byteBuf = ByteArray(shortBuf.size * 2)
                    recorder.startRecording()

                    while (isActive && _state.value.isRecording && totalBytesWritten < maxBytes) {
                        val readShorts = recorder.read(shortBuf, 0, shortBuf.size)
                        if (readShorts > 0) {
                            val remainingShorts = ((maxBytes - totalBytesWritten) / 2L).toInt()
                            val countToWrite = minOf(readShorts, remainingShorts)

                            var sumSq = 0.0
                            for (i in 0 until countToWrite) {
                                val s = shortBuf[i].toInt()
                                byteBuf[i * 2] = (s and 0xFF).toByte()
                                byteBuf[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
                                val n = s / 32768.0
                                sumSq += n * n
                            }
                            raf.write(byteBuf, 0, countToWrite * 2)
                            totalBytesWritten += countToWrite * 2L

                            val elapsed = (totalBytesWritten * 1000L) / (sampleRate * 2L)
                            val rms = sqrt(sumSq / countToWrite.coerceAtLeast(1)).toFloat()
                            val amp = (rms * 4.5f).coerceIn(0.04f, 1f)

                            if (elapsed - lastUiUpdateMs >= 80L) {
                                lastUiUpdateMs = elapsed
                                bars.add(amp)
                                if (bars.size > 48) bars.removeAt(0)
                                _state.value = RecordingLiveState(
                                    isRecording = true,
                                    elapsedMs = elapsed.coerceAtMost(WavAudioUtils.MAX_DURATION_MS),
                                    liveAmplitude = amp,
                                    liveBars = bars.toList()
                                )
                            }
                        }
                    }

                    // Finalize WAV header with actual audio length
                    WavAudioUtils.writeWavHeader(raf, totalBytesWritten, sampleRate)
                }
            } catch (e: Exception) {
                onError(e.message ?: "Recording error")
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                audioRecord = null
                val finalDuration = ((totalBytesWritten * 1000L) / (sampleRate * 2L))
                    .coerceAtMost(WavAudioUtils.MAX_DURATION_MS)
                _state.value = _state.value.copy(isRecording = false, elapsedMs = finalDuration, liveAmplitude = 0f)
                if (totalBytesWritten > 1600L) {
                    onFinished(wavFile, finalDuration)
                }
            }
        }
    }

    fun stopRecording() {
        _state.value = _state.value.copy(isRecording = false)
    }

    fun release() {
        stopRecording()
        recordJob?.cancel()
        runCatching { audioRecord?.release() }
        audioRecord = null
    }
}
