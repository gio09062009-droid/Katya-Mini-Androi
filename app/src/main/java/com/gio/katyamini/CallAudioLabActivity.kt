package com.gio.katyamini

import android.Manifest
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Bundle
import android.content.pm.PackageManager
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

/**
 * Prueba local de micrófono y altavoz.
 * Mantiene el audio solo en memoria: no crea archivos ni envía sonido a la red.
 * No prueba ni captura el audio de llamadas telefónicas.
 */
class CallAudioLabActivity : ComponentActivity() {
    private val status = mutableStateOf("Esta prueba usa tu micrófono durante 3 segundos y guarda el audio solo temporalmente en memoria.")
    @Volatile private var recordedSamples: ShortArray? = null
    private val hasRecording = mutableStateOf(false)
    @Volatile private var isRecording = false

    private val microphonePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startMicrophoneTest()
        else status.value = "No se concedió el permiso de micrófono."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                        "No realiza llamadas, no activa respuestas automáticas y no envía ni guarda grabaciones. Solo comprueba el micrófono y la reproducción local.",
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
                        enabled = !isRecording,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Grabar prueba de 3 segundos")
                    }
                    Button(
                        onClick = { playRecordedAudio() },
                        enabled = hasRecording.value && !isRecording,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Reproducir por el altavoz")
                    }
                    Button(
                        onClick = { finish() },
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
        if (isRecording) return
        val sampleRate = 16000
        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) {
            status.value = "Este dispositivo no pudo iniciar la prueba de micrófono."
            return
        }

        isRecording = true
        recordedSamples = null
        hasRecording.value = false
        status.value = "Hablá normalmente durante 3 segundos…"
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
                val samples = ShortArray(sampleRate * 3)
                recorder.startRecording()
                var offset = 0
                while (offset < samples.size) {
                    val count = recorder.read(samples, offset, samples.size - offset)
                    if (count < 0) throw IllegalStateException("Error al leer el micrófono: $count")
                    offset += count
                }
                recorder.stop()
                recordedSamples = samples
                runOnUiThread {
                    hasRecording.value = true
                    status.value = "Prueba capturada. Tocá «Reproducir por el altavoz» para escucharla."
                }
            } catch (error: Exception) {
                runOnUiThread {
                    status.value = "No se pudo completar la prueba: ${error.message ?: "error desconocido"}"
                }
            } finally {
                try { recorder?.release() } catch (_: Exception) {}
                isRecording = false
            }
        }, "katya-local-audio-test").start()
    }

    private fun playRecordedAudio() {
        val samples = recordedSamples ?: run {
            status.value = "Primero realizá la prueba de micrófono."
            return
        }
        Thread({
            var player: AudioTrack? = null
            try {
                val format = AudioFormat.Builder()
                    .setSampleRate(16000)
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
                Thread.sleep(3200)
                runOnUiThread { status.value = "Reproducción finalizada. Esto confirma solo micrófono y altavoz locales, no audio de llamadas." }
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
