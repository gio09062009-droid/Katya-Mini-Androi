package com.gio.katyamini

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Build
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
import androidx.compose.material3.AlertDialog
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
import kotlin.math.sqrt
import java.util.concurrent.Executor

/** Local microphone/speaker diagnostic. The live meter never stores or transmits samples. */
class CallAudioLabActivity : ComponentActivity() {
    private val sampleRate = 16000
    private val maxDurationSeconds = 60
    private val meterDurationSeconds = 20
    private val status = mutableStateOf("Podés grabar hasta 1 minuto. El audio se guarda solo en este teléfono.")
    private val meterStatus = mutableStateOf("El medidor no graba ni guarda audio.")
    private val meterConfigStatus = mutableStateOf("Estado de captura Android: todavía sin consultar.")
    private val meterRunning = mutableStateOf(false)
    private val callProbeRunning = mutableStateOf(false)
    private val callProbeStatus = mutableStateOf("La prueba de llamada no escucha hasta que la inicies manualmente.")
    @Volatile private var meterInProgress = false
    @Volatile private var meterStopRequested = false
    @Volatile private var recordedSamples: ShortArray? = null
    private val hasRecording = mutableStateOf(false)
    private val confirmDeleteRecording = mutableStateOf(false)
    private val recordingState = mutableStateOf(false)
    @Volatile private var recordingInProgress = false
    @Volatile private var stopRequested = false
    private val playbackState = mutableStateOf(false)
    @Volatile private var playbackInProgress = false
    @Volatile private var playbackStopRequested = false
    @Volatile private var activePlayer: AudioTrack? = null
    @Volatile private var activeRecorder: AudioRecord? = null
    @Volatile private var activeMeterRecorder: AudioRecord? = null
    private val recordingFile: File get() = File(filesDir, "katya_audio_diagnostic.wav")
    private val audioManager: AudioManager by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }

    private val recordingPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startMicrophoneTest() else status.value = "No se concedió el permiso de micrófono."
    }
    private val meterPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startLiveMicMeter() else meterStatus.value = "No se concedió el permiso de micrófono."
    }
    private val callProbePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCallAudioProbe() else callProbeStatus.value = "No se concedió el permiso de micrófono."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadSavedRecording()
        setContent {
            MaterialTheme {
                Column(Modifier.fillMaxSize().background(Color(0xFF150F24)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Diagnóstico local de audio", color = Color(0xFFEDE5FF), style = MaterialTheme.typography.headlineSmall)
                    Text("Grabación de hasta 1 minuto. Se guarda en el almacenamiento privado de Katya Mini; no se envía a Internet y no graba llamadas.", color = Color(0xFFD8CCF5))
                    Button(onClick = {
                        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startMicrophoneTest()
                        else recordingPermission.launch(Manifest.permission.RECORD_AUDIO)
                    }, enabled = !recordingState.value && !meterRunning.value, modifier = Modifier.fillMaxWidth()) { Text("Iniciar grabación (máx. 1 minuto)") }
                    Button(onClick = { stopRecording() }, enabled = recordingState.value, modifier = Modifier.fillMaxWidth()) { Text("Detener y guardar grabación") }
                    Button(onClick = { playRecordedAudio() }, enabled = hasRecording.value && !recordingState.value && !meterRunning.value && !playbackState.value, modifier = Modifier.fillMaxWidth()) { Text("Reproducir audio guardado") }
                    Button(onClick = { stopPlayback() }, enabled = playbackState.value, modifier = Modifier.fillMaxWidth()) { Text("Detener reproducción") }
                    Button(onClick = { confirmDeleteRecording.value = true }, enabled = hasRecording.value && !recordingState.value && !playbackState.value, modifier = Modifier.fillMaxWidth()) { Text("Eliminar grabación guardada") }
                    Text("Prueba de entrada del micrófono", color = Color(0xFFEDE5FF), style = MaterialTheme.typography.titleMedium)
                    Text("Medición de 20 segundos. No graba ni guarda voz: solo muestra el nivel que recibe el micrófono. Si probás durante una llamada, avisá a la otra persona y usá altavoz.", color = Color(0xFFD8CCF5))
                    Button(onClick = {
                        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startLiveMicMeter()
                        else meterPermission.launch(Manifest.permission.RECORD_AUDIO)
                    }, enabled = !recordingState.value && !meterRunning.value, modifier = Modifier.fillMaxWidth()) { Text("Medir nivel del micrófono (20 s)") }
                    Button(onClick = { stopLiveMicMeter() }, enabled = meterRunning.value, modifier = Modifier.fillMaxWidth()) { Text("Detener medición") }
                    Text(meterStatus.value, color = Color(0xFFBDA7F5))
                    Text(meterConfigStatus.value, color = Color(0xFFD8CCF5))
                    Text("Prueba de escucha durante una llamada", color = Color(0xFFEDE5FF), style = MaterialTheme.typography.titleMedium)
                    Text("Con una llamada activa y el altavoz encendido, esta prueba mide durante 20 segundos lo que recibe el micrófono del servicio de Accesibilidad. Avisá a la otra persona. No graba, guarda, transcribe ni envía audio.", color = Color(0xFFD8CCF5))
                    Button(
                        onClick = {
                            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startCallAudioProbe()
                            else callProbePermission.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        enabled = !recordingState.value && !meterRunning.value && !playbackState.value && !callProbeRunning.value,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Probar micrófono durante llamada (20 s)") }
                    Button(
                        onClick = { KatyaKeyboardAccessibilityService.stopCallAudioProbe() },
                        enabled = callProbeRunning.value,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Detener prueba de llamada") }
                    Text(callProbeStatus.value, color = Color(0xFFBDA7F5))
                    Button(onClick = { finish() }, enabled = !recordingState.value && !meterRunning.value && !playbackState.value && !callProbeRunning.value, modifier = Modifier.fillMaxWidth()) { Text("Volver a Katya Mini") }
                    Text(status.value, color = Color(0xFFBDA7F5))
                    if (confirmDeleteRecording.value) {
                        AlertDialog(
                            onDismissRequest = { confirmDeleteRecording.value = false },
                            title = { Text("Eliminar grabación") },
                            text = { Text("¿Querés eliminar definitivamente el archivo de audio guardado en este teléfono?") },
                            confirmButton = {
                                Button(onClick = {
                                    confirmDeleteRecording.value = false
                                    deleteSavedRecording()
                                }) { Text("Eliminar") }
                            },
                            dismissButton = {
                                Button(onClick = { confirmDeleteRecording.value = false }) { Text("Cancelar") }
                            }
                        )
                    }
                }
            }
        }
    }

    private fun startCallAudioProbe() {
        if (recordingInProgress || meterInProgress || playbackInProgress || callProbeRunning.value) return
        callProbeStatus.value = "Comprobando servicio de Accesibilidad y estado de llamada…"
        val started = KatyaKeyboardAccessibilityService.startCallAudioProbe { message, running ->
            runOnUiThread {
                callProbeStatus.value = message
                callProbeRunning.value = running
            }
        }
        if (started) {
            callProbeRunning.value = true
        } else if (!callProbeRunning.value) {
            callProbeStatus.value = "No se inició. Verificá que Accesibilidad de Katya Mini esté activada y que haya una llamada en curso."
        }
    }

    private fun startLiveMicMeter() {
        if (meterInProgress || recordingInProgress) return
        val minBuffer = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuffer <= 0) { meterStatus.value = "Este dispositivo no pudo iniciar el medidor."; return }
        meterInProgress = true
        meterRunning.value = true
        meterStopRequested = false
        meterStatus.value = "Midiendo la entrada del micrófono…"
        Thread({
            var recorder: AudioRecord? = null
            var recordingCallback: AudioManager.AudioRecordingCallback? = null
            try {
                recorder = AudioRecord(MediaRecorder.AudioSource.MIC, sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuffer * 2, sampleRate))
                activeMeterRecorder = recorder
                if (recorder.state != AudioRecord.STATE_INITIALIZED) throw IllegalStateException("AudioRecord no pudo inicializarse.")
                val activeRecorder = recorder
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val sessionId = activeRecorder.audioSessionId
                    val callback = object : AudioManager.AudioRecordingCallback() {
                        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
                            val config = configs.firstOrNull { it.clientAudioSessionId == sessionId }
                            val line = describeAudioEnvironment(config, configs.size)
                            runOnUiThread { meterConfigStatus.value = line }
                        }
                    }
                    recordingCallback = callback
                    activeRecorder.registerAudioRecordingCallback(Executor { command -> runOnUiThread(command) }, callback)
                } else {
                    runOnUiThread { meterConfigStatus.value = "Android no ofrece este diagnóstico detallado en esta versión." }
                }
                val chunk = ShortArray(512)
                val startedAt = android.os.SystemClock.elapsedRealtime()
                var lastUpdateAt = 0L
                activeRecorder.startRecording()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val initialConfig = activeRecorder.activeRecordingConfiguration
                    val activeConfigs = try { audioManager.activeRecordingConfigurations } catch (_: Exception) { emptyList() }
                    runOnUiThread {
                        meterConfigStatus.value = describeAudioEnvironment(initialConfig, activeConfigs.size)
                    }
                }
                while (!meterStopRequested) {
                    val elapsed = android.os.SystemClock.elapsedRealtime() - startedAt
                    if (elapsed >= meterDurationSeconds * 1000L) break
                    val count = activeRecorder.read(chunk, 0, chunk.size)
                    if (count < 0) {
                        if (meterStopRequested) break
                        throw IllegalStateException("Error al leer el micrófono: " + count)
                    }
                    if (count == 0) continue
                    var sumSquares = 0.0
                    for (i in 0 until count) { val sample = chunk[i].toDouble(); sumSquares += sample * sample }
                    val rms = sqrt(sumSquares / count)
                    val percent = (rms / 32768.0 * 100.0).coerceIn(0.0, 100.0)
                    val dbfs = if (rms > 0.0) 20.0 * kotlin.math.log10(rms / 32768.0) else -120.0
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now - lastUpdateAt >= 200L) {
                        lastUpdateAt = now
                        val seconds = (elapsed / 1000L).toInt()
                        val line = "Micrófono: " + String.format(java.util.Locale.US, "%.2f", percent) + "% de escala completa · " + String.format(java.util.Locale.US, "%.1f", dbfs) + " dBFS · " + seconds + "/" + meterDurationSeconds + " s"
                        runOnUiThread { meterStatus.value = line }
                    }
                }
                try { activeRecorder.stop() } catch (_: Exception) {}
                runOnUiThread { meterStatus.value = if (meterStopRequested) "Medición detenida. No se guardó ningún audio." else "Medición finalizada. No se guardó ningún audio." }
            } catch (error: Exception) {
                runOnUiThread { meterStatus.value = "No se pudo medir el micrófono: " + (error.message ?: "error desconocido") }
            } finally {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && recorder != null && recordingCallback != null) {
                    try { recorder.unregisterAudioRecordingCallback(recordingCallback) } catch (_: Exception) {}
                }
                try { recorder?.release() } catch (_: Exception) {}
                activeMeterRecorder = null
                meterInProgress = false
                runOnUiThread { meterRunning.value = false }
            }
        }, "katya-live-mic-meter").start()
    }


    /**
     * Reports only Android audio-routing metadata. It never reads or stores another app's audio.
     * A missing client configuration is not proof that a call is active or that capture is silenced.
     */
    private fun describeAudioEnvironment(
        ownConfig: AudioRecordingConfiguration?,
        activeConfigCount: Int
    ): String {
        val mode = when (audioManager.mode) {
            AudioManager.MODE_NORMAL -> "NORMAL"
            AudioManager.MODE_RINGTONE -> "RINGTONE"
            AudioManager.MODE_IN_CALL -> "IN_CALL"
            AudioManager.MODE_IN_COMMUNICATION -> "IN_COMMUNICATION (VoIP posible)"
            else -> "modo " + audioManager.mode
        }
        val own = if (ownConfig == null) {
            "Katya: Android no expone una configuración activa para esta sesión."
        } else {
            describeRecordingConfiguration(ownConfig)
        }
        return "AudioManager: $mode · sesiones de captura activas informadas: $activeConfigCount. $own"
    }

    private fun describeRecordingConfiguration(config: AudioRecordingConfiguration): String {
        val silenced = if (config.isClientSilenced) "SÍ" else "NO"
        val source = when (config.audioSource) {
            MediaRecorder.AudioSource.MIC -> "MIC"
            MediaRecorder.AudioSource.VOICE_RECOGNITION -> "VOICE_RECOGNITION"
            MediaRecorder.AudioSource.VOICE_COMMUNICATION -> "VOICE_COMMUNICATION"
            MediaRecorder.AudioSource.CAMCORDER -> "CAMCORDER"
            MediaRecorder.AudioSource.UNPROCESSED -> "UNPROCESSED"
            MediaRecorder.AudioSource.VOICE_CALL -> "VOICE_CALL"
            MediaRecorder.AudioSource.VOICE_UPLINK -> "VOICE_UPLINK"
            MediaRecorder.AudioSource.VOICE_DOWNLINK -> "VOICE_DOWNLINK"
            else -> "código " + config.audioSource
        }
        val device = config.audioDevice
        val deviceName = if (device == null) "no informado" else {
            val kind = when (device.type) {
                AudioDeviceInfo.TYPE_BUILTIN_MIC -> "micrófono integrado"
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth"
                AudioDeviceInfo.TYPE_WIRED_HEADSET -> "auriculares con cable"
                AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB"
                else -> "tipo " + device.type
            }
            val product = device.productName?.toString()?.takeIf { it.isNotBlank() }
            if (product == null) kind else "$kind ($product)"
        }
        return "Android · captura silenciada por política: $silenced · fuente activa: $source · entrada: $deviceName. Esto no identifica por sí solo una llamada ni da acceso al audio remoto."
    }

    private fun stopLiveMicMeter() {
        if (meterInProgress) {
            meterStopRequested = true
            try { activeMeterRecorder?.stop() } catch (_: Exception) {}
            meterStatus.value = "Deteniendo medición…"
        }
    }

    private fun deleteSavedRecording() {
        if (recordingInProgress || playbackInProgress) return
        stopPlayback()
        val deleted = try { !recordingFile.exists() || recordingFile.delete() } catch (_: Exception) { false }
        if (deleted) {
            recordedSamples = null
            hasRecording.value = false
            status.value = "Grabación eliminada del almacenamiento privado de Katya Mini."
        } else {
            status.value = "No se pudo eliminar la grabación. Intentá nuevamente."
        }
    }

    override fun onDestroy() {
        stopRequested = true
        meterStopRequested = true
        playbackStopRequested = true
        KatyaKeyboardAccessibilityService.stopCallAudioProbe()
        try { activeRecorder?.stop() } catch (_: Exception) {}
        try { activeMeterRecorder?.stop() } catch (_: Exception) {}
        try { activePlayer?.pause() } catch (_: Exception) {}
        try { activePlayer?.flush() } catch (_: Exception) {}
        try { activePlayer?.stop() } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun startMicrophoneTest() {
        if (recordingInProgress || meterInProgress) return
        val minBuffer = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuffer <= 0) { status.value = "Este dispositivo no pudo iniciar la prueba de micrófono."; return }
        recordingInProgress = true
        recordingState.value = true
        stopRequested = false
        status.value = "Grabando: 0/" + maxDurationSeconds + " segundos. Hablá normalmente…"
        Thread({
            var recorder: AudioRecord? = null
            try {
                recorder = AudioRecord(MediaRecorder.AudioSource.MIC, sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuffer * 2, sampleRate * 2))
                activeRecorder = recorder
                if (recorder.state != AudioRecord.STATE_INITIALIZED) throw IllegalStateException("AudioRecord no pudo inicializarse.")
                val samples = ShortArray(sampleRate * maxDurationSeconds)
                val chunk = ShortArray(1024)
                var offset = 0
                var lastShownSecond = -1
                val startedAt = android.os.SystemClock.elapsedRealtime()
                recorder.startRecording()
                while (offset < samples.size && !stopRequested) {
                    val count = recorder.read(chunk, 0, minOf(chunk.size, samples.size - offset))
                    if (count < 0) throw IllegalStateException("Error al leer el micrófono: " + count)
                    if (count == 0) continue
                    System.arraycopy(chunk, 0, samples, offset, count)
                    offset += count
                    val elapsedSeconds = ((android.os.SystemClock.elapsedRealtime() - startedAt) / 1000L).toInt()
                    if (elapsedSeconds != lastShownSecond) {
                        lastShownSecond = elapsedSeconds
                        runOnUiThread { if (recordingInProgress) status.value = "Grabando: " + elapsedSeconds.coerceAtMost(maxDurationSeconds) + "/" + maxDurationSeconds + " segundos…" }
                    }
                }
                recorder.stop()
                if (offset <= 0) throw IllegalStateException("No se capturó audio.")
                val captured = samples.copyOf(offset)
                saveWav(captured)
                recordedSamples = captured
                runOnUiThread {
                    hasRecording.value = true
                    val seconds = captured.size / sampleRate.toFloat()
                    status.value = "¡Audio guardado! Duración: " + String.format(java.util.Locale.US, "%.1f", seconds) + " s. Podés reproducirlo cuando quieras."
                }
            } catch (error: Exception) {
                runOnUiThread { status.value = "No se pudo completar la grabación: " + (error.message ?: "error desconocido") }
            } finally {
                try { recorder?.release() } catch (_: Exception) {}
                activeRecorder = null
                recordingInProgress = false
                runOnUiThread { recordingState.value = false }
            }
        }, "katya-local-audio-test").start()
    }

    private fun stopRecording() { if (recordingInProgress) { stopRequested = true; status.value = "Deteniendo y guardando el audio…" } }

    private fun saveWav(samples: ShortArray) {
        val pcmBytes = ByteArrayOutputStream(samples.size * 2)
        for (sample in samples) { pcmBytes.write(sample.toInt() and 0xFF); pcmBytes.write((sample.toInt() shr 8) and 0xFF) }
        val pcm = pcmBytes.toByteArray()
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII)); putInt(36 + pcm.size); put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII)); putInt(16); putShort(1); putShort(1); putInt(sampleRate)
            putInt(sampleRate * 2); putShort(2); putShort(16); put("data".toByteArray(Charsets.US_ASCII)); putInt(pcm.size)
        }.array()
        FileOutputStream(recordingFile).use { it.write(header); it.write(pcm); it.flush() }
    }

    private fun loadSavedRecording() {
        try {
            if (!recordingFile.exists() || recordingFile.length() <= 44L) return
            val bytes = FileInputStream(recordingFile).use { it.readBytes() }
            if (bytes.size <= 44) return
            val samples = ShortArray((bytes.size - 44) / 2)
            ByteBuffer.wrap(bytes, 44, samples.size * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
            recordedSamples = samples
            hasRecording.value = true
            status.value = "Hay una grabación guardada en este teléfono. Podés reproducirla o hacer otra."
        } catch (_: Exception) { status.value = "No se pudo cargar la grabación anterior." }
    }

    private fun stopPlayback() {
        if (!playbackInProgress) return
        playbackStopRequested = true
        try { activePlayer?.stop() } catch (_: Exception) {}
        playbackState.value = false
        status.value = "Deteniendo reproducción…"
    }

    private fun playRecordedAudio() {
        if (playbackInProgress || recordingInProgress || meterInProgress) return
        val samples = recordedSamples ?: run { status.value = "Primero realizá una grabación."; return }
        playbackInProgress = true
        playbackStopRequested = false
        playbackState.value = true
        status.value = "Reproduciendo grabación guardada…"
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
                val minOutputBuffer = AudioTrack.getMinBufferSize(
                    sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
                )
                if (minOutputBuffer <= 0) throw IllegalStateException("No se pudo preparar la salida de audio.")
                player = AudioTrack.Builder()
                    .setAudioAttributes(attributes)
                    .setAudioFormat(format)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(maxOf(minOutputBuffer, 4096))
                    .build()
                activePlayer = player
                if (player.state != AudioTrack.STATE_INITIALIZED) throw IllegalStateException("AudioTrack no pudo inicializarse.")
                player.play()
                var offset = 0
                val chunkSize = 2048
                while (offset < samples.size && !playbackStopRequested) {
                    val count = minOf(chunkSize, samples.size - offset)
                    val written = player.write(samples, offset, count, AudioTrack.WRITE_BLOCKING)
                    if (written < 0) throw IllegalStateException("Error al reproducir audio: $written")
                    if (written == 0) continue
                    offset += written
                }
                if (!playbackStopRequested) {
                    // Drain the stream so the final buffered samples are heard before completion.
                    while (player.playbackHeadPosition.toLong() < samples.size.toLong() && !playbackStopRequested) {
                        Thread.sleep(20)
                    }
                }
                runOnUiThread {
                    status.value = if (playbackStopRequested) "Reproducción detenida." else "Reproducción finalizada. El archivo sigue guardado en este teléfono."
                }
            } catch (error: Exception) {
                runOnUiThread { status.value = "No se pudo reproducir el audio: " + (error.message ?: "error desconocido") }
            } finally {
                try { player?.pause() } catch (_: Exception) {}
                try { player?.flush() } catch (_: Exception) {}
                try { player?.stop() } catch (_: Exception) {}
                try { player?.release() } catch (_: Exception) {}
                activePlayer = null
                playbackInProgress = false
                runOnUiThread { playbackState.value = false }
            }
        }, "katya-local-audio-playback").start()
    }
}
