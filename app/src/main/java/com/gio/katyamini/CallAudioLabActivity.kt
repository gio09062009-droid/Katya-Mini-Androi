package com.gio.katyamini

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Prueba local de micrófono y altavoz.
 * Graba hasta 60 segundos y guarda el WAV en el almacenamiento privado de la app.
 * No sube audio a Internet ni captura el audio de llamadas telefónicas.
 */
class CallAudioLabActivity : ComponentActivity() {
    private val sampleRate = 16000
    private val maxDurationSeconds = 60
    private val status = mutableStateOf("Podés grabar hasta 1 minuto. El audio se guarda solo en este teléfono.")
    @Volatile private var recordedSamples: ShortArray? = null
    private val hasRecording = mutableStateOf(false)
    private val recordingState = mutableStateOf(false)
    @Volatile private var recordingInProgress = false
    @Volatile private var stopRequested = false

    private val recordingFile: File
        get() = File(filesDir, "katya_audio_diagnostic.wav")

    private val microphonePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startMicrophoneTest()
        else status.value = "No se concedió el permiso de micrófono."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadSavedRecording()

        setContent {
            MaterialTheme {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF150F24))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("Diagnóstico local de audio", color = Color(0xFFEDE5FF), style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Grabación de hasta 1 minuto. Se guarda en el almacenamiento privado de Katya Mini; no se envía a Internet y no graba llamadas.",
                        color = Color(0xFFD8CCF5)
                    )
                    Button(
                        onClick = {
                            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                startMicrophoneTest()
                            } else {
                                microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        enabled = !recordingState.value,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Iniciar grabación (máx. 1 minuto)")
                    }
                    Button(
                        onClick = { stopRecording() },
                        enabled = recordingState.value,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Detener y guardar grabación")
                    }
                    Button(
                        onClick = { playRecordedAudio() },
                        enabled = hasRecording.value && !recordingState.value,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Reproducir audio guardado")
                    }
                    Button(
                        onClick = { finish() },
                        enabled = !recordingState.value,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Volver a Katya Mini")
                    }
                    Text(status.value, color = Color(0xFFBDA7F5))
                }
            }
        }
    }

    private fun startMicrophoneTest() {
        if (recordingInProgress) return

        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) {
            status.value = "Este dispositivo no pudo iniciar la prueba de micrófono."
            return
        }

        recordingInProgress = true
        recordingState.value = true
        stopRequested = false
        status.value = "Grabando: 0/$maxDurationSeconds segundos. Hablá normalmente…"

        Thread({
            var recorder: AudioRecord? = null
            try {
                recorder = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minBuffer * 2, sampleRate * 2)
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    throw IllegalStateException("AudioRecord no pudo inicializarse.")
                }

                val samples = ShortArray(sampleRate * maxDurationSeconds)
                val chunk = ShortArray(1024)
                var offset = 0
                var lastShownSecond = -1
                val startedAt = android.os.SystemClock.elapsedRealtime()

                recorder.startRecording()
                while (offset < samples.size && !stopRequested) {
                    val count = recorder.read(chunk, 0, minOf(chunk.size, samples.size - offset))
                    if (count < 0) throw IllegalStateException("Error al leer el micrófono: $count")
                    if (count == 0) continue

                    System.arraycopy(chunk, 0, samples, offset, count)
                    offset += count

                    val elapsedSeconds = ((android.os.SystemClock.elapsedRealtime() - startedAt) / 1000L).toInt()
                    if (elapsedSeconds != lastShownSecond) {
                        lastShownSecond = elapsedSeconds
                        runOnUiThread {
                            if (recordingInProgress) {
                                status.value = "Grabando: ${elapsedSeconds.coerceAtMost(maxDurationSeconds)}/$maxDurationSeconds segundos…"
                            }
                        }
                    }
                }

                recorder.stop()
                if (offset <= 0) throw IllegalStateException("No se capturó audio.")

                val captured = samples.copyOf(offset)
                saveWav(captured)
                recordedSamples = captured

                runOnUiThread {
                    hasRecording.value = true
                    val seconds = (captured.size / sampleRate.toFloat())
                    status.value = "¡Audio guardado! Duración: ${"%.1f".format(java.util.Locale.US, seconds)} s. Podés reproducirlo cuando quieras."
                }
            } catch (error: Exception) {
                runOnUiThread {
                    status.value = "No se pudo completar la grabación: ${error.message ?: "error desconocido"}"
                }
            } finally {
                try { recorder?.release() } catch (_: Exception) {}
                recordingInProgress = false
                runOnUiThread { recordingState.value = false }
            }
        }, "katya-local-audio-test").start()
    }

    private fun stopRecording() {
        if (!recordingInProgress) return
        stopRequested = true
        status.value = "Deteniendo y guardando el audio…"
    }

    private fun saveWav(samples: ShortArray) {
        val pcmBytes = ByteArrayOutputStream(samples.size * 2)
        for (sample in samples) {
            pcmBytes.write(sample.toInt() and 0xFF)
            pcmBytes.write((sample.toInt() shr 8) and 0xFF)
        }
        val pcm = pcmBytes.toByteArray()
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + pcm.size)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcm.size)
        }.array()

        FileOutputStream(recordingFile).use { output ->
            output.write(header)
            output.write(pcm)
            output.flush()
        }
    }

    private fun loadSavedRecording() {
        try {
            if (!recordingFile.exists() || recordingFile.length() <= 44L) return
            val bytes = FileInputStream(recordingFile).use { it.readBytes() }
            if (bytes.size <= 44) return
            val pcmLength = bytes.size - 44
            val samples = ShortArray(pcmLength / 2)
            ByteBuffer.wrap(bytes, 44, samples.size * 2)
                .order(ByteOrder.LITTLE_ENDIAN)
                .asShortBuffer()
                .get(samples)
            recordedSamples = samples
            hasRecording.value = true
            status.value = "Hay una grabación guardada en este teléfono. Podés reproducirla o hacer otra."
        } catch (_: Exception) {
            status.value = "No se pudo cargar la grabación anterior."
        }
    }

    private fun playRecordedAudio() {
        val samples = recordedSamples ?: run {
            status.value = "Primero realizá una grabación."
            return
        }
        Thread({
            var player: AudioTrack? = null
            try {
                val format = AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
                val attributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                player = AudioTrack.Builder()
                    .setAudioAttributes(attributes)
                    .setAudioFormat(format)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(samples.size * 2)
                    .build()
                val written = player.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
                if (written <= 0) throw IllegalStateException("No se pudo preparar la reproducción.")
                player.play()
                val durationMs = (samples.size * 1000L) / sampleRate
                Thread.sleep(durationMs + 250L)
                runOnUiThread {
                    status.value = "Reproducción finalizada. El archivo sigue guardado en este teléfono."
                }
            } catch (error: Exception) {
                runOnUiThread {
                    status.value = "No se pudo reproducir el audio: ${error.message ?: "error desconocido"}"
                }
            } finally {
                try { player?.stop() } catch (_: Exception) {}
                try { player?.release() } catch (_: Exception) {}
            }
        }, "katya-local-audio-playback").start()
    }
}
