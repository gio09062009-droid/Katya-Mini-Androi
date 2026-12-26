package com.gio.katyamini

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import kotlin.math.log10
import kotlin.math.sqrt

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.graphics.Rect
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import java.text.Normalizer
import java.util.concurrent.atomic.AtomicReference

class KatyaKeyboardAccessibilityService : AccessibilityService() {
    @Volatile private var callProbeRunning = false
    @Volatile private var callProbeStopRequested = false
    @Volatile private var callProbeRecorder: AudioRecord? = null
    @Volatile private var callProbeListener: ((String, Boolean) -> Unit)? = null
    @Volatile private var callProbeOverlay: TextView? = null

    /** A real AccessibilityService window, not an ordinary app overlay. */
    private fun showCallProbeOverlay(): Boolean {
        if (Looper.myLooper() != Looper.getMainLooper()) return false
        if (callProbeOverlay != null) return true
        return try {
            val density = resources.displayMetrics.density
            val banner = TextView(this).apply {
                text = "KATYA · PRUEBA DE MICRÓFONO · TOCÁ PARA DETENER"
                setTextColor(Color.WHITE)
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
                background = GradientDrawable().apply {
                    setColor(0xEE21183A.toInt())
                    cornerRadius = 14 * density
                    setStroke((1 * density).toInt(), 0xFFBDA7F5.toInt())
                }
                isClickable = true
                isFocusable = false
                setOnClickListener { stopCallAudioProbeInternal() }
                contentDescription = "Prueba de micrófono de Katya activa. Tocá para detener."
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = (24 * density).toInt()
            }
            (getSystemService(WINDOW_SERVICE) as WindowManager).addView(banner, params)
            callProbeOverlay = banner
            true
        } catch (_: Exception) {
            callProbeOverlay = null
            false
        }
    }

    private fun removeCallProbeOverlay() {
        val remove = Runnable {
            val banner = callProbeOverlay
            callProbeOverlay = null
            if (banner != null) {
                try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(banner) } catch (_: Exception) {}
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) remove.run()
        else Handler(Looper.getMainLooper()).post(remove)
    }
    companion object {
        @Volatile private var activeInstance: KatyaKeyboardAccessibilityService? = null

        /** Starts a temporary, user-initiated mic-level probe from the accessibility service. */
        fun startCallAudioProbe(listener: (String, Boolean) -> Unit): Boolean =
            activeInstance?.startCallAudioProbeInternal(listener) ?: false

        fun stopCallAudioProbe() {
            activeInstance?.stopCallAudioProbeInternal()
        }

        fun performDeviceAction(action: Int): Boolean =
            activeInstance?.performGlobalAction(action) == true

        fun readVisibleScreen(): String =
            activeInstance?.readVisibleScreenInternal()
                ?: "No tengo acceso a la pantalla. Activá el servicio de Accesibilidad de Katya Mini."

        fun clickVisibleLabel(label: String): String =
            activeInstance?.clickVisibleLabelInternal(label)
                ?: "No tengo acceso a los controles de pantalla. Activá Accesibilidad."

        fun typeIntoFocusedField(value: String): String =
            activeInstance?.typeIntoFocusedFieldInternal(value)
                ?: "No tengo acceso al campo de escritura. Activá Accesibilidad."
    }

    private var lastVisible = false
    private var lastHeight = 0

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        reportCurrentIme()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        reportCurrentIme()
    }

    private fun reportCurrentIme() {
        val imeWindow = try {
            windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        } catch (_: Exception) { null }
        val bounds = Rect()
        val visible = imeWindow != null
        if (imeWindow != null) {
            try { imeWindow.getBoundsInScreen(bounds) } catch (_: Exception) {}
        }
        val height = if (visible) bounds.height().coerceAtLeast(0) else 0
        if (visible != lastVisible || height != lastHeight) {
            lastVisible = visible
            lastHeight = height
            FloatingKatyaService.reportImeWindow(visible, height)
        }
    }

    /** Prefer the foreground app window, never Katya's own floating chat window. */
    private fun externalAppRoot(): AccessibilityNodeInfo? {
        return try {
            windows.firstOrNull { window ->
                window.type == AccessibilityWindowInfo.TYPE_APPLICATION &&
                    window.root?.let { root ->
                        root.packageName?.toString() != packageName && root.isVisibleToUser
                    } == true
            }?.root
        } catch (_: Exception) {
            null
        }
    }

    private fun readVisibleScreenInternal(): String {
        val root = externalAppRoot()
            ?: return "No puedo leer esta pantalla ahora. Puede ser una pantalla protegida o una ventana del sistema."
        val lines = LinkedHashSet<String>()
        collectVisibleLabels(root, lines, 0)
        if (lines.isEmpty()) return "No encontré texto accesible en esta pantalla. Algunas aplicaciones no exponen su contenido a Accesibilidad."
        return lines.take(45).joinToString(". ").take(1800)
    }

    private fun collectVisibleLabels(node: AccessibilityNodeInfo, output: MutableSet<String>, depth: Int) {
        if (depth > 18 || output.size >= 60 || !node.isVisibleToUser) return
        if (!node.isEditable && !node.isPassword) {
            val text = node.text?.toString()?.trim().orEmpty()
            val description = node.contentDescription?.toString()?.trim().orEmpty()
            if (text.length in 2..180) output.add(text)
            if (description.length in 2..120) output.add(description)
        }
        for (index in 0 until node.childCount) {
            val child = try { node.getChild(index) } catch (_: Exception) { null } ?: continue
            collectVisibleLabels(child, output, depth + 1)
            if (output.size >= 60) break
        }
    }

    private fun clickVisibleLabelInternal(rawLabel: String): String {
        val label = rawLabel.trim()
        if (label.isBlank() || label.length > 80) return "Decime el texto visible del botón que querés tocar."
        if (isSensitiveAction(label)) {
            return "Ese control puede enviar, borrar, comprar o modificar algo importante. Por seguridad todavía no lo activo automáticamente."
        }
        val root = externalAppRoot()
            ?: return "No puedo acceder a los controles de esta pantalla."
        val target = findClickableLabel(root, label, 0)
            ?: return "No encontré un botón visible llamado «$label». Decime el texto tal como aparece."
        return if (target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) "Toqué «$label»."
        else "Android no permitió activar «$label»."
    }

    private fun findClickableLabel(node: AccessibilityNodeInfo, label: String, depth: Int): AccessibilityNodeInfo? {
        if (depth > 18 || !node.isVisibleToUser) return null
        val text = node.text?.toString()?.trim().orEmpty()
        val description = node.contentDescription?.toString()?.trim().orEmpty()
        if (normalizeLabel(text) == normalizeLabel(label) || normalizeLabel(description) == normalizeLabel(label)) {
            if (node.isClickable) return node
            var parent = node.parent
            var hops = 0
            while (parent != null && hops++ < 4) {
                if (parent.isClickable) return parent
                parent = parent.parent
            }
        }
        for (index in 0 until node.childCount) {
            val child = try { node.getChild(index) } catch (_: Exception) { null } ?: continue
            val found = findClickableLabel(child, label, depth + 1)
            if (found != null) return found
        }
        return null
    }

    private fun typeIntoFocusedFieldInternal(value: String): String {
        val text = value.take(1000)
        if (text.isBlank()) return "Decime qué texto querés escribir."
        val root = externalAppRoot()
            ?: return "No puedo acceder al campo de escritura de esta pantalla."
        val focused = findFocusedEditable(root, 0)
            ?: return "Primero seleccioná un campo de texto. No encontré un campo editable activo."
        if (focused.isPassword) return "Por seguridad, Katya no escribe en campos de contraseñas."
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return if (focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            "Escribí el texto en el campo seleccionado. Todavía no lo envié."
        } else "La aplicación no permitió escribir en ese campo."
    }

    private fun findFocusedEditable(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (depth > 18 || !node.isVisibleToUser) return null
        if (node.isFocused && node.isEditable) return node
        for (index in 0 until node.childCount) {
            val child = try { node.getChild(index) } catch (_: Exception) { null } ?: continue
            val found = findFocusedEditable(child, depth + 1)
            if (found != null) return found
        }
        return null
    }

    private fun normalizeLabel(value: String): String =
        Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun isSensitiveAction(label: String): Boolean {
        val normalized = label.lowercase()
        val blocked = listOf(
            "enviar", "send", "publicar", "post", "eliminar", "borrar", "delete",
            "comprar", "buy", "pagar", "pay", "transferir", "transfer",
            "confirmar compra", "suscrib", "cancelar suscripcion", "cerrar cuenta",
            "remove", "desinstalar", "aceptar pago", "autorizar", "permitir", "allow",
            "aceptar", "accept", "dar acceso", "allow while using", "permitir siempre",
            "permitir una vez", "agregar al carrito", "add to cart", "iniciar sesion", "log in"
        )
        return blocked.any { normalized.contains(it) }
    }

    /**
     * Measures microphone level only while a call audio mode is active.
     * Uses VOICE_RECOGNITION from this AccessibilityService, stores/transmits no samples,
     * and never accesses the digital call uplink/downlink.
     */
    private fun startCallAudioProbeInternal(listener: (String, Boolean) -> Unit): Boolean {
        if (callProbeRunning) {
            listener("La prueba de llamada ya está activa.", true)
            return false
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            listener("Falta el permiso de micrófono para esta prueba.", false)
            return false
        }
        val audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        val mode = audioManager.mode
        if (mode != AudioManager.MODE_IN_CALL && mode != AudioManager.MODE_IN_COMMUNICATION) {
            listener("Android todavía no informa una llamada activa. Iniciá la llamada y volvé a intentar.", false)
            return false
        }
        val sampleRate = 48000
        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) {
            listener("El teléfono no pudo preparar la captura de voz.", false)
            return false
        }

        if (!showCallProbeOverlay()) {
            listener("Android no permitió mostrar la interfaz de Accesibilidad necesaria para esta prueba. No iniciaré una captura sin ese indicador.", false)
            return false
        }

        callProbeRunning = true
        callProbeStopRequested = false
        callProbeListener = listener
        val modeLabel = if (mode == AudioManager.MODE_IN_CALL) "IN_CALL" else "IN_COMMUNICATION"
        listener("Prueba iniciada · modo Android: " + modeLabel +
            " · fuente: VOICE_RECOGNITION · sin grabar ni guardar audio.", true)

        Thread({
            var recorder: AudioRecord? = null
            var recordingCallback: AudioManager.AudioRecordingCallback? = null
            try {
                val format = AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .build()
                recorder = AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(maxOf(minBuffer * 2, sampleRate / 2))
                    .build()
                callProbeRecorder = recorder
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    throw IllegalStateException("AudioRecord no pudo inicializarse.")
                }
                // Keep Android's capture-policy report separate from the changing level meter.
                // Previously each meter update overwrote the silencing status in the UI.
                val captureStatus = AtomicReference(
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q)
                        "Android todavía no informó la configuración de captura."
                    else
                        "Android no ofrece el estado detallado de captura en esta versión."
                )
                val levelStatus = AtomicReference("Nivel recibido: esperando muestras…")
                fun publishAudioStatus() {
                    listener(captureStatus.get() + " · " + levelStatus.get(), true)
                }

                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    val sessionId = recorder.audioSessionId
                    val callback = object : AudioManager.AudioRecordingCallback() {
                        override fun onRecordingConfigChanged(configs: MutableList<android.media.AudioRecordingConfiguration>) {
                            val config = configs.firstOrNull { it.clientAudioSessionId == sessionId }
                            captureStatus.set(
                                if (config == null) {
                                    "Android no muestra la sesión de captura de Katya (sesión $sessionId)."
                                } else {
                                    describeCallProbeConfiguration(config)
                                }
                            )
                            publishAudioStatus()
                        }
                    }
                    recordingCallback = callback
                    audioManager.registerAudioRecordingCallback(callback, Handler(Looper.getMainLooper()))
                }
                recorder.startRecording()

                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    val config = try { recorder.activeRecordingConfiguration } catch (_: Exception) { null }
                    captureStatus.set(
                        if (config == null) {
                            "Android no expone la configuración activa de Katya (sesión ${recorder.audioSessionId})."
                        } else {
                            describeCallProbeConfiguration(config)
                        }
                    )
                }
                publishAudioStatus()

                val chunk = ShortArray(1024)
                val startedAt = SystemClock.elapsedRealtime()
                var lastUpdateAt = 0L
                while (!callProbeStopRequested) {
                    val elapsed = SystemClock.elapsedRealtime() - startedAt
                    if (elapsed >= 20000L) break
                    val count = recorder.read(chunk, 0, chunk.size)
                    if (count < 0) {
                        if (callProbeStopRequested) break
                        throw IllegalStateException("Error de captura: " + count)
                    }
                    if (count == 0) continue
                    var sumSquares = 0.0
                    for (i in 0 until count) {
                        val sample = chunk[i].toDouble()
                        sumSquares += sample * sample
                    }
                    val rms = sqrt(sumSquares / count)
                    val percent = (rms / 32768.0 * 100.0).coerceIn(0.0, 100.0)
                    val dbfs = if (rms > 0.0) 20.0 * log10(rms / 32768.0) else -120.0
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastUpdateAt >= 300L) {
                        lastUpdateAt = now
                        val seconds = (elapsed / 1000L).toInt()
                        levelStatus.set(
                            "Nivel recibido: " + String.format(java.util.Locale.US, "%.2f", percent) +
                                "% · " + String.format(java.util.Locale.US, "%.1f", dbfs) +
                                " dBFS · " + seconds + "/20 s"
                        )
                        publishAudioStatus()
                    }
                }
                listener(
                    if (callProbeStopRequested) "Prueba detenida. No se guardó ningún audio."
                    else "Prueba finalizada. No se guardó ningún audio.",
                    false
                )
            } catch (error: Exception) {
                listener("No se pudo probar el audio de llamada: " +
                    (error.message ?: "error desconocido") + ". No se guardó ningún audio.", false)
            } finally {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q && recordingCallback != null) {
                    try { audioManager.unregisterAudioRecordingCallback(recordingCallback) } catch (_: Exception) {}
                }
                try { recorder?.stop() } catch (_: Exception) {}
                try { recorder?.release() } catch (_: Exception) {}
                callProbeRecorder = null
                callProbeRunning = false
                callProbeStopRequested = false
                callProbeListener = null
                removeCallProbeOverlay()
            }
        }, "katya-call-mic-probe").start()
        return true
    }

    /** Returns only public Android capture metadata; no audio samples are retained. */
    @androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.Q)
    private fun describeCallProbeConfiguration(
        config: android.media.AudioRecordingConfiguration
    ): String {
        val silenced = if (config.isClientSilenced) "SÍ" else "NO"
        val source = when (config.audioSource) {
            MediaRecorder.AudioSource.MIC -> "MIC"
            MediaRecorder.AudioSource.VOICE_RECOGNITION -> "VOICE_RECOGNITION"
            MediaRecorder.AudioSource.VOICE_COMMUNICATION -> "VOICE_COMMUNICATION"
            MediaRecorder.AudioSource.CAMCORDER -> "CAMCORDER"
            MediaRecorder.AudioSource.UNPROCESSED -> "UNPROCESSED"
            else -> "fuente ${config.audioSource}"
        }
        val device = config.audioDevice
        val input = if (device == null) "entrada no informada" else {
            val kind = when (device.type) {
                android.media.AudioDeviceInfo.TYPE_BUILTIN_MIC -> "micrófono integrado"
                android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth"
                android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET -> "auriculares con cable"
                android.media.AudioDeviceInfo.TYPE_USB_DEVICE,
                android.media.AudioDeviceInfo.TYPE_USB_HEADSET -> "USB"
                else -> "dispositivo tipo ${device.type}"
            }
            val name = device.productName?.toString()?.takeIf { it.isNotBlank() }
            if (name == null) kind else "$kind ($name)"
        }
        return "Android · captura silenciada por política: $silenced · fuente: $source · entrada: $input"
    }

    private fun stopCallAudioProbeInternal() {
        if (!callProbeRunning) return
        callProbeStopRequested = true
        try { callProbeRecorder?.stop() } catch (_: Exception) {}
        callProbeListener?.invoke("Deteniendo la prueba…", true)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        stopCallAudioProbeInternal()
        removeCallProbeOverlay()
        if (activeInstance === this) activeInstance = null
        super.onDestroy()
    }
}
