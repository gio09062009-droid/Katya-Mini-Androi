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
        const val ACTION_KATYA_WHATSAPP_CALL = "com.gio.katyamini.WHATSAPP_CALL"
        private const val TAG = "KatyaNotifications"
        private const val WHATSAPP_PACKAGE = "com.whatsapp"
        private const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"
    }

    private var tts: TextToSpeech? = null
    @Volatile private var ttsReady = false
    private val lastByPackage = ConcurrentHashMap<String, Long>()
    private val lastCallAnnouncement = ConcurrentHashMap<String, Long>()
    private val activeCallNotifications = ConcurrentHashMap<String, Long>()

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

        // Detect WhatsApp call notifications without answering or capturing audio.
        if (isWhatsAppPackage(sbn.packageName) && looksLikeWhatsAppCall(n)) {
            val now = SystemClock.elapsedRealtime()
            activeCallNotifications[sbn.key] = now
            val previousCall = lastCallAnnouncement.put(sbn.packageName, now)
            if (previousCall == null || now - previousCall > 15_000L) {
                if (ttsReady) {
                    tts?.speak(
                        "Posible llamada de WhatsApp entrante. Revisá la pantalla para confirmar.",
                        TextToSpeech.QUEUE_FLUSH,
                        Bundle(),
                        "katya-whatsapp-call-$now"
                    )
                }
                sendBroadcast(
                    android.content.Intent(ACTION_KATYA_WHATSAPP_CALL)
                        .setPackage(packageName)
                        .putExtra("status", "possible_incoming")
                        .putExtra("source", "whatsapp")
                )
            }
            return
        }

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

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (isWhatsAppPackage(sbn.packageName) && activeCallNotifications.remove(sbn.key) != null) {
            sendBroadcast(
                android.content.Intent(ACTION_KATYA_WHATSAPP_CALL)
                    .setPackage(packageName)
                    .putExtra("status", "notification_removed")
                    .putExtra("source", "whatsapp")
            )
        }
    }

    private fun isWhatsAppPackage(packageName: String): Boolean =
        packageName == WHATSAPP_PACKAGE || packageName == WHATSAPP_BUSINESS_PACKAGE

    private fun looksLikeWhatsAppCall(notification: Notification): Boolean {
        if (notification.category == Notification.CATEGORY_CALL) return true
        val extras = notification.extras ?: return false
        val template = extras.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        if (template.contains("CallStyle", ignoreCase = true)) return true

        // Inspect only short call labels, never message previews or contact content.
        val labels = listOf(
            Notification.EXTRA_TITLE,
            Notification.EXTRA_TEXT,
            Notification.EXTRA_SUB_TEXT,
            Notification.EXTRA_TITLE_BIG
        ).mapNotNull { key -> extras.getCharSequence(key)?.toString() }
        val callTerms = listOf(
            "llamada entrante", "llamada de voz", "videollamada",
            "incoming call", "voice call", "video call"
        )
        return labels.any { label ->
            callTerms.any { term -> label.contains(term, ignoreCase = true) }
        }
    }

    override fun onDestroy() {
        ttsReady = false
        tts?.stop()
        tts?.shutdown()
        tts = null
        lastByPackage.clear()
        lastCallAnnouncement.clear()
        activeCallNotifications.clear()
        super.onDestroy()
    }
}
