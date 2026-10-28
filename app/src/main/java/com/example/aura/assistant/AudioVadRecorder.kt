package com.example.aura.assistant

import android.annotation.SuppressLint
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
import kotlin.math.sqrt

/**
 * Captures 16 kHz mono PCM audio from the microphone, converts to float [-1, 1] as required
 * by Whistle (`needle.h`), emits live RMS amplitude for the Siri-style orb, and performs
 * energy-based Voice Activity Detection (VAD) endpointing (~1.0 s silence after speech, 15 s cap).
 */
class AudioVadRecorder(private val scope: CoroutineScope) {

    companion object {
        const val SAMPLE_RATE_HZ = 16_000
        const val SILENCE_ENDPOINT_MS = 1_000L
        const val MAX_RECORD_DURATION_MS = 15_000L
        const val SPEECH_RMS_THRESHOLD = 0.018f
    }

    private val _rmsAmplitude = MutableStateFlow(0f)
    val rmsAmplitude: StateFlow<Float> = _rmsAmplitude.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private var recordJob: Job? = null
    private var collectedSamples = FloatArray(0)

    @SuppressLint("MissingPermission")
    fun startListening(
        onEndpointCaptured: (FloatArray) -> Unit,
        onError: (String) -> Unit
    ) {
        stopListening()
        recordJob = scope.launch(Dispatchers.IO) {
            val minBufBytes = AudioRecord.getMinBufferSize(
                SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(SAMPLE_RATE_HZ / 5 * 2)

            val recorder = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE_HZ,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBufBytes * 2
                )
            }.getOrNull()

            if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                _isRecording.value = false
                onError("Microphone initialization failed or permission missing.")
                return@launch
            }

            val maxSamples = (SAMPLE_RATE_HZ * (MAX_RECORD_DURATION_MS / 1000L)).toInt()
            val pcmFloats = FloatArray(maxSamples)
            var writePos = 0

            val frameShorts = ShortArray(1600) // 100 ms chunks at 16 kHz
            var speechDetected = false
            var lastVoiceTimestampMs = System.currentTimeMillis()
            val startTimestampMs = lastVoiceTimestampMs

            try {
                recorder.startRecording()
                _isRecording.value = true

                while (isActive && writePos < maxSamples) {
                    val readCount = recorder.read(frameShorts, 0, frameShorts.size)
                    if (readCount <= 0) continue

                    var sumSq = 0.0
                    val copyCount = minOf(readCount, maxSamples - writePos)
                    for (i in 0 until copyCount) {
                        val normalized = (frameShorts[i] / 32768.0f).coerceIn(-1.0f, 1.0f)
                        pcmFloats[writePos + i] = normalized
                        sumSq += (normalized * normalized).toDouble()
                    }
                    writePos += copyCount

                    val rms = sqrt(sumSq / readCount).toFloat()
                    _rmsAmplitude.value = (rms * 4.5f).coerceIn(0f, 1f)

                    val now = System.currentTimeMillis()
                    if (rms >= SPEECH_RMS_THRESHOLD) {
                        speechDetected = true
                        lastVoiceTimestampMs = now
                    } else if (speechDetected && (now - lastVoiceTimestampMs) >= SILENCE_ENDPOINT_MS) {
                        // ~1s of silence after speech onset -> endpoint!
                        break
                    } else if (!speechDetected && (now - startTimestampMs) >= 4_500L) {
                        // No speech detected after 4.5 seconds -> endpoint
                        break
                    }

                    if ((now - startTimestampMs) >= MAX_RECORD_DURATION_MS) {
                        break
                    }
                }
            } finally {
                runCatching {
                    recorder.stop()
                    recorder.release()
                }
                _isRecording.value = false
                _rmsAmplitude.value = 0f
            }

            val finalClip = pcmFloats.copyOfRange(0, writePos)
            collectedSamples = finalClip
            onEndpointCaptured(finalClip)
        }
    }

    fun stopListening(): FloatArray {
        recordJob?.cancel()
        recordJob = null
        _isRecording.value = false
        _rmsAmplitude.value = 0f
        return collectedSamples
    }
}
