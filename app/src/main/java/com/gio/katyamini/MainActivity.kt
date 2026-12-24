package com.gio.katyamini

import android.annotation.SuppressLint
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.provider.Settings
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.webkit.WebViewAssetLoader
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val pairingStatus = mutableStateOf("Dispositivo todavía no vinculado")
    private val wakeWordEnabled = mutableStateOf(false)
    private val wakeWordStatus = mutableStateOf("Escucha desactivada")
    private var wakeWordReceiverRegistered = false
    companion object {
        @Volatile var isVisible: Boolean = false
            private set
        const val EXTRA_FLOATING_ACTION = "com.gio.katyamini.extra.FLOATING_ACTION"
        const val ACTION_OPEN_CHAT = "open_chat"
        const val ACTION_START_VOICE = "start_voice"
    }
    private var katyaWebView: WebView? = null
    private var pendingFloatingAction: String? = null
    private var waitingForOverlayPermission = false
    private val speechRecognitionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = if (result.resultCode == RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        } else null
        if (!spoken.isNullOrBlank()) dispatchVoiceEvent("katya:voice-result", spoken)
        else dispatchVoiceEvent("katya:voice-error", "No se reconoció ninguna frase.")
    }
    private val microphonePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchSpeechRecognition()
        else dispatchVoiceEvent("katya:voice-error", "El permiso del micrófono no fue concedido.")
    }
    private val wakeWordPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) prepareAndStartWakeWord()
        else wakeWordStatus.value = "Necesitás conceder el permiso del micrófono."
    }
    private val wakeWordReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                KatyaWakeWordService.ACTION_WAKE_DETECTED -> {
                    wakeWordStatus.value = "¡Katya te escuchó!"
                    if (isVisible) startVoiceInput()
                }
                KatyaWakeWordService.ACTION_WAKE_STOPPED -> {
                    wakeWordEnabled.value = false
                    if (wakeWordStatus.value != "¡Katya te escuchó!") {
                        wakeWordStatus.value = "Escucha desactivada"
                    }
                }
            }
        }
    }
    private var textToSpeech: TextToSpeech? = null
    @Volatile private var ttsReady = false
    @Volatile private var voiceEnabled = true
    private var notificationReceiverRegistered = false
    private val notificationReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (!isVisible || FloatingKatyaService.isRunning) return
            val appName = intent?.getStringExtra("app_name") ?: "una aplicación"
            val safeName = JSONObject.quote(appName.take(48))
            katyaWebView?.post {
                katyaWebView?.evaluateJavascript(
                    "window.dispatchEvent(new CustomEvent('katya:notification',{detail:{app:$safeName}}));",
                    null
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingFloatingAction = intent?.getStringExtra(EXTRA_FLOATING_ACTION)
        ContextCompat.registerReceiver(
            this,
            notificationReceiver,
            IntentFilter(KatyaNotificationListener.ACTION_KATYA_NOTIFICATION),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        notificationReceiverRegistered = true
        ContextCompat.registerReceiver(
            this,
            wakeWordReceiver,
            IntentFilter().apply {
                addAction(KatyaWakeWordService.ACTION_WAKE_DETECTED)
                addAction(KatyaWakeWordService.ACTION_WAKE_STOPPED)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        wakeWordReceiverRegistered = true
        textToSpeech = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = textToSpeech
                val result = engine?.setLanguage(Locale("es", "PY"))
                if (result == TextToSpeech.LANG_MISSING_DATA ||
                    result == TextToSpeech.LANG_NOT_SUPPORTED
                ) engine?.setLanguage(Locale("es", "ES"))
                engine?.setSpeechRate(1.0f)
                engine?.setPitch(1.08f)
                ttsReady = true
            }
        }

        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        setContent {
            MaterialTheme {
                KatyaMiniScreen(
                    assetLoader = assetLoader,
                    onWebViewCreated = { katyaWebView = it },
                    onStartFloating = { startFloatingKatya() },
                    onStopFloating = { stopService(Intent(this, FloatingKatyaService::class.java)) },
                    onOpenNotificationSettings = { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                    onPairDevice = { pairDevice() },
                    onOpenAccessibilitySettings = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    pairingStatus = pairingStatus.value,
                    wakeWordEnabled = wakeWordEnabled.value,
                    wakeWordStatus = wakeWordStatus.value,
                    onToggleWakeWord = { toggleWakeWord() }
                )
            }
        }
    }

    private fun dispatchVoiceEvent(eventName: String, value: String) {
        val safeValue = JSONObject.quote(value.take(500))
        runOnUiThread {
            katyaWebView?.evaluateJavascript(
                "window.dispatchEvent(new CustomEvent('$eventName',{detail:{text:$safeValue}}));",
                null
            )
        }
    }

    private fun launchSpeechRecognition() {
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) {
            dispatchVoiceEvent("katya:voice-error", "El reconocimiento de voz no está disponible en este teléfono.")
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-PY")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "es-PY")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Hablale a Katya")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        try {
            speechRecognitionLauncher.launch(intent)
        } catch (_: Exception) {
            dispatchVoiceEvent("katya:voice-error", "No se pudo abrir el reconocimiento de voz.")
        }
    }

    private fun startVoiceInput() {
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            launchSpeechRecognition()
        } else {
            microphonePermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun pairDevice() {
        pairingStatus.value = "Conectando con Katya Brain…"
        Thread({
            try {
                val result = KatyaDeviceIdentity.pairAndVerify()
                runOnUiThread { pairingStatus.value = result }
            } catch (error: Exception) {
                val message = error.message?.take(180) ?: "Error de conexión."
                runOnUiThread { pairingStatus.value = "No se pudo vincular: $message" }
            }
        }, "katya-brain-pairing").start()
    }

    private fun toggleWakeWord() {
        if (wakeWordEnabled.value) {
            stopWakeWord()
            return
        }
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            prepareAndStartWakeWord()
        } else {
            wakeWordPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun prepareAndStartWakeWord() {
        wakeWordStatus.value = "Preparando el modelo de voz en español…"
        Thread({
            try {
                val modelDirectory = WakeWordModelInstaller.ensureInstalled(this)
                runOnUiThread {
                    try {
                        val serviceIntent = Intent(this, KatyaWakeWordService::class.java).apply {
                            putExtra(KatyaWakeWordService.EXTRA_MODEL_PATH, modelDirectory.absolutePath)
                        }
                        ContextCompat.startForegroundService(this, serviceIntent)
                        wakeWordEnabled.value = true
                        wakeWordStatus.value = "Escucha activada. Decí «Oye Katya»."
                    } catch (error: Exception) {
                        wakeWordEnabled.value = false
                        wakeWordStatus.value = error.message?.take(120) ?: "No se pudo iniciar la escucha."
                    }
                }
            } catch (error: Exception) {
                val message = error.message?.take(140) ?: "No se pudo preparar el modelo."
                runOnUiThread {
                    wakeWordEnabled.value = false
                    wakeWordStatus.value = message
                }
            }
        }, "katya-vosk-model-setup").start()
    }

    private fun stopWakeWord() {
        stopService(Intent(this, KatyaWakeWordService::class.java))
        getSharedPreferences("katya_wake_word", MODE_PRIVATE)
            .edit().putBoolean("enabled", false).apply()
        wakeWordEnabled.value = false
        wakeWordStatus.value = "Escucha desactivada"
    }

    private fun startFloatingKatya() {
        if (!Settings.canDrawOverlays(this)) {
            waitingForOverlayPermission = true
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            return
        }
        startForegroundService(Intent(this, FloatingKatyaService::class.java))
    }

    private inner class KatyaJavascriptBridge {
        @JavascriptInterface
        fun speak(text: String) {
            runOnUiThread {
                if (voiceEnabled && ttsReady) {
                    textToSpeech?.speak(
                        text.take(500),
                        TextToSpeech.QUEUE_FLUSH,
                        null,
                        "katya-mini-voice"
                    )
                }
            }
        }

        @JavascriptInterface
        fun askBrain(text: String) {
            val message = text.trim().take(4000)
            if (message.isEmpty()) return
            runOnUiThread {
                val localReply = DeviceCommandRouter.tryHandle(this@MainActivity, message)
                if (localReply != null) {
                    val safeReply = JSONObject.quote(localReply)
                    katyaWebView?.evaluateJavascript(
                        "window.dispatchEvent(new CustomEvent('katya:brain-reply',{detail:{reply:$safeReply}}));",
                        null
                    )
                    return@runOnUiThread
                }
                Thread({
                    try {
                        val reply = KatyaDeviceIdentity.chat(message)
                        val safeReply = JSONObject.quote(reply)
                        runOnUiThread {
                            katyaWebView?.evaluateJavascript(
                                "window.dispatchEvent(new CustomEvent('katya:brain-reply',{detail:{reply:$safeReply}}));",
                                null
                            )
                        }
                    } catch (error: Exception) {
                        val safeError = JSONObject.quote(
                            error.message?.take(180) ?: "No se pudo conectar con Katya Brain."
                        )
                        runOnUiThread {
                            katyaWebView?.evaluateJavascript(
                                "window.dispatchEvent(new CustomEvent('katya:brain-error',{detail:{error:$safeError}}));",
                                null
                            )
                        }
                    }
                }, "katya-brain-chat").start()
            }
        }

        @JavascriptInterface
        fun startVoiceInput() {
            runOnUiThread { this@MainActivity.startVoiceInput() }
        }

        @JavascriptInterface
        fun setVoiceEnabled(enabled: Boolean) {
            runOnUiThread {
                voiceEnabled = enabled
                if (!enabled) textToSpeech?.stop()
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    private fun KatyaMiniScreen(
        assetLoader: WebViewAssetLoader,
        onWebViewCreated: (WebView) -> Unit,
        onStartFloating: () -> Unit,
        onStopFloating: () -> Unit,
        onOpenNotificationSettings: () -> Unit,
        onPairDevice: () -> Unit,
        onOpenAccessibilitySettings: () -> Unit,
        pairingStatus: String,
        wakeWordEnabled: Boolean,
        wakeWordStatus: String,
        onToggleWakeWord: () -> Unit
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(androidx.compose.ui.graphics.Color(0xFF150F24))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = onStartFloating) {
                    Text("Activar mascota flotante")
                }
                Button(onClick = onStopFloating) {
                    Text("Detener")
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = onToggleWakeWord) {
                    Text(if (wakeWordEnabled) "Desactivar Oye Katya" else "Activar Oye Katya")
                }
                Text(
                    text = wakeWordStatus,
                    color = androidx.compose.ui.graphics.Color(0xFFBDA7F5),
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = onOpenNotificationSettings) {
                    Text("Activar avisos")
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = onPairDevice) {
                    Text("Vincular Brain")
                }
                Button(onClick = onOpenAccessibilitySettings) {
                    Text("Activar control y teclado")
                }
            }
            Text(
                text = pairingStatus,
                color = androidx.compose.ui.graphics.Color(0xFFBDA7F5),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 3.dp)
            )
            Text(
                text = "Accesibilidad permite detectar el teclado, leer etiquetas y textos visibles cuando se lo pedís, tocar botones visibles por su nombre y escribir en el campo seleccionado sin enviarlo. No lee contraseñas ni activa botones sensibles como Enviar, Eliminar o Comprar. También permite Inicio, Atrás y Recientes. Android requiere que habilites el servicio manualmente. Para la mascota, habilitá Mostrar sobre otras apps; para los avisos, habilitá Acceso a notificaciones.",
                color = androidx.compose.ui.graphics.Color(0xFFD8CCF5),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
            )
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                factory = { context ->
                    WebView(context).apply {
                        setBackgroundColor(Color.rgb(21, 15, 36))
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = false
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        settings.setSupportMultipleWindows(false)
                        settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        addJavascriptInterface(KatyaJavascriptBridge(), "KatyaNative")
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                handlePendingFloatingAction()
                            }

                            override fun shouldInterceptRequest(
                                view: WebView,
                                request: WebResourceRequest
                            ): WebResourceResponse? {
                                return if (request.url.host == "appassets.androidplatform.net") {
                                    assetLoader.shouldInterceptRequest(request.url)
                                } else {
                                    WebResourceResponse(
                                        "text/plain",
                                        "UTF-8",
                                        ByteArrayInputStream(ByteArray(0))
                                    )
                                }
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView,
                                request: WebResourceRequest
                            ): Boolean = request.url.host != "appassets.androidplatform.net"
                        }
                        onWebViewCreated(this)
                        loadUrl("https://appassets.androidplatform.net/assets/katya-mini.html")
                    }
                },
                update = { onWebViewCreated(it) }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingFloatingAction = intent.getStringExtra(EXTRA_FLOATING_ACTION)
        handlePendingFloatingAction()
    }

    private fun handlePendingFloatingAction() {
        val action = pendingFloatingAction ?: return
        val web = katyaWebView ?: return
        pendingFloatingAction = null
        when (action) {
            ACTION_OPEN_CHAT -> web.post {
                web.evaluateJavascript("window.dispatchEvent(new CustomEvent('katya:open-chat'));", null)
            }
            ACTION_START_VOICE -> web.post { startVoiceInput() }
        }
    }

    override fun onResume() {
        super.onResume()
        isVisible = true
        val wakeActive = getSharedPreferences("katya_wake_word", MODE_PRIVATE)
            .getBoolean("enabled", false)
        wakeWordEnabled.value = wakeActive
        if (wakeActive) wakeWordStatus.value = "Escucha activada. Decí «Oye Katya»."
        if (waitingForOverlayPermission) {
            waitingForOverlayPermission = false
            if (Settings.canDrawOverlays(this)) {
                startForegroundService(Intent(this, FloatingKatyaService::class.java))
            }
        }
    }

    override fun onPause() {
        isVisible = false
        super.onPause()
    }

    override fun onDestroy() {
        if (notificationReceiverRegistered) {
            try { unregisterReceiver(notificationReceiver) } catch (_: Exception) {}
            notificationReceiverRegistered = false
        }
        if (wakeWordReceiverRegistered) {
            try { unregisterReceiver(wakeWordReceiver) } catch (_: Exception) {}
            wakeWordReceiverRegistered = false
        }
        katyaWebView?.apply {
            removeJavascriptInterface("KatyaNative")
            stopLoading()
            loadUrl("about:blank")
            destroy()
        }
        katyaWebView = null
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
        ttsReady = false
        super.onDestroy()
    }
}
