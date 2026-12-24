package com.gio.katyamini

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.util.Locale

/**
 * Local-only wake phrase listener. It stops as soon as the phrase is detected,
 * releasing the microphone before the interactive voice capture begins.
 */
class KatyaWakeWordService : Service() {
    companion object {
        const val ACTION_STOP = "com.gio.katyamini.action.STOP_WAKE_WORD"
        const val ACTION_WAKE_DETECTED = "com.gio.katyamini.action.WAKE_WORD_DETECTED"
        const val ACTION_WAKE_STOPPED = "com.gio.katyamini.action.WAKE_WORD_STOPPED"
        const val EXTRA_MODEL_PATH = "com.gio.katyamini.extra.WAKE_MODEL_PATH"
        private const val CHANNEL_ID = "katya_wake_word"
        private const val NOTIFICATION_ID = 7402
        private const val SAMPLE_RATE = 16_000
    }

    @Volatile private var listening = false
    @Volatile private var audioRecord: AudioRecord? = null
    @Volatile private var recognizer: Recognizer? = null
    @Volatile private var model: Model? = null
    private var worker: Thread? = null
    @Volatile private var wakeDetected = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopListening()
            stopSelf()
            return START_NOT_STICKY
        }

        val modelPath = intent?.getStringExtra(EXTRA_MODEL_PATH)
        if (modelPath.isNullOrBlank() || !File(modelPath, "am/final.mdl").isFile) {
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            val notification = buildNotification(
                "Katya está escuchando «Oye Katya»",
                "Detenela desde esta notificación cuando quieras."
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (!listening) {
            listening = true
            getSharedPreferences("katya_wake_word", MODE_PRIVATE)
                .edit().putBoolean("enabled", true).apply()
            worker = Thread({ runDetector(modelPath) }, "katya-vosk-wake-word").also { it.start() }
        }
        return START_NOT_STICKY
    }

    private fun runDetector(modelPath: String) {
        var recorder: AudioRecord? = null
        var localRecognizer: Recognizer? = null
        var localModel: Model? = null
        try {
            localModel = Model(modelPath)
            model = localModel
            // Use the model default graph: not every Vosk small model supports runtime grammar graphs.
            localRecognizer = Recognizer(localModel, SAMPLE_RATE.toFloat())
            recognizer = localRecognizer

            val minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuffer <= 0) throw IllegalStateException("El micrófono no admite audio de 16 kHz.")
            val bufferSize = maxOf(minBuffer * 2, 8_192)
            recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                throw IllegalStateException("No se pudo inicializar el micrófono.")
            }
            audioRecord = recorder
            recorder.startRecording()
            val buffer = ShortArray(bufferSize / 2)

            while (listening) {
                val count = recorder.read(buffer, 0, buffer.size)
                if (count <= 0) continue
                if (localRecognizer.acceptWaveForm(buffer, count)) {
                    val text = JSONObject(localRecognizer.result).optString("text")
                    if (isWakePhrase(text)) {
                        onWakePhraseDetected()
                        break
                    }
                }
            }
        } catch (error: Exception) {
            if (listening) {
                val message = error.message?.take(100) ?: "Error del detector."
                updateNotification("No se pudo mantener la escucha", message)
            }
        } finally {
            listening = false
            try { recorder?.stop() } catch (_: Exception) {}
            try { recorder?.release() } catch (_: Exception) {}
            try { localRecognizer?.close() } catch (_: Exception) {}
            try { localModel?.close() } catch (_: Exception) {}
            audioRecord = null
            recognizer = null
            model = null
            getSharedPreferences("katya_wake_word", MODE_PRIVATE)
                .edit().putBoolean("enabled", false).apply()
            if (wakeDetected) {
                sendBroadcast(Intent(ACTION_WAKE_DETECTED).setPackage(packageName))
            }
            sendBroadcast(Intent(ACTION_WAKE_STOPPED).setPackage(packageName))
            stopSelf()
        }
    }

    private fun isWakePhrase(raw: String): Boolean {
        val normalized = raw.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")
        return normalized == "oye katia" ||
            normalized == "oye katya" ||
            normalized == "oye cata"
    }

    private fun onWakePhraseDetected() {
        wakeDetected = true
        updateNotification(
            "¡Katya te escuchó!",
            "Tocá la notificación para hablar con ella.",
            ongoing = false
        )
        listening = false
    }

    private fun buildNotification(title: String, message: String, ongoing: Boolean = true): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_FLOATING_ACTION, MainActivity.ACTION_START_VOICE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val openPending = PendingIntent.getActivity(
            this, 7403, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, KatyaWakeWordService::class.java).apply { action = ACTION_STOP }
        val stopPending = PendingIntent.getService(
            this, 7404, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(title)
            .setContentText(message)
            .setContentIntent(openPending)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "Desactivar escucha", stopPending)
            .build()
    }

    private fun updateNotification(title: String, message: String, ongoing: Boolean = true) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(title, message, ongoing))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Escucha de Oye Katya",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Indica cuándo Katya está detectando la frase de activación." }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun stopListening() {
        listening = false
        try { audioRecord?.stop() } catch (_: Exception) {}
        worker?.interrupt()
    }

    override fun onDestroy() {
        stopListening()
        getSharedPreferences("katya_wake_word", MODE_PRIVATE)
            .edit().putBoolean("enabled", false).apply()
        if (wakeDetected) stopForeground(STOP_FOREGROUND_DETACH)
        else stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
