package com.gio.katyamini

import android.app.Notification
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class KatyaNotificationListener : NotificationListenerService() {
    companion object {
        const val ACTION_KATYA_NOTIFICATION = "com.gio.katyamini.NEW_NOTIFICATION"
        private const val TAG = "KatyaNotifications"
    }

    private var tts: TextToSpeech? = null
    @Volatile private var ttsReady = false
    private val lastByPackage = ConcurrentHashMap<String, Long>()

    override fun onCreate() {
        super.onCreate()
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts
                val result = engine?.setLanguage(Locale("es", "PY"))
                if (result == TextToSpeech.LANG_MISSING_DATA ||
                    result == TextToSpeech.LANG_NOT_SUPPORTED
                ) engine?.setLanguage(Locale("es", "ES"))
                engine?.setSpeechRate(1.0f)
                engine?.setPitch(1.08f)
                ttsReady = true
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification ?: return
        val ignoredFlags = Notification.FLAG_GROUP_SUMMARY or
            Notification.FLAG_ONGOING_EVENT or
            Notification.FLAG_FOREGROUND_SERVICE
        if ((n.flags and ignoredFlags) != 0) return

        val now = SystemClock.elapsedRealtime()
        val previous = lastByPackage.put(sbn.packageName, now)
        if (previous != null && now - previous < 900L) return
        if (lastByPackage.size > 60) {
            lastByPackage.entries.removeIf { now - it.value > 60_000L }
        }

        val appName = try {
            val app = packageManager.getApplicationInfo(sbn.packageName, 0)
            packageManager.getApplicationLabel(app).toString().take(48)
        } catch (_: Exception) {
            "una aplicación"
        }
        val announcement = "Tenés una notificación de $appName"

        // Only announce the app name. Private notification text, previews and OTPs
        // are deliberately not read or stored.
        if (!FloatingKatyaService.isRunning && !MainActivity.isVisible && ttsReady) {
            tts?.speak(
                announcement,
                TextToSpeech.QUEUE_ADD,
                Bundle(),
                "katya-notification-$now"
            )
        }

        sendBroadcast(
            android.content.Intent(ACTION_KATYA_NOTIFICATION)
                .setPackage(packageName)
                .putExtra("app_name", appName)
        )
    }

    override fun onDestroy() {
        ttsReady = false
        tts?.stop()
        tts?.shutdown()
        tts = null
        lastByPackage.clear()
        super.onDestroy()
    }
}
