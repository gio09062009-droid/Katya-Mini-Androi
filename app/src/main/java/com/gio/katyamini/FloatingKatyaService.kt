package com.gio.katyamini

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

class FloatingKatyaService : Service() {
    companion object {
        const val ACTION_STOP = "com.gio.katyamini.action.STOP_FLOATING"
        const val ACTION_VOICE_RESULT = "com.gio.katyamini.action.VOICE_RESULT"
        @Volatile var isRunning: Boolean = false
            private set
        private const val CHANNEL_ID = "katya_mini_companion_quiet_v2"
        private const val NOTIFICATION_ID = 4201
    }

    private lateinit var windowManager: WindowManager
    private var floatingRoot: FrameLayout? = null
    private var floatingWebView: WebView? = null
    private var visualParams: WindowManager.LayoutParams? = null
    private var touchView: View? = null
    private var touchParams: WindowManager.LayoutParams? = null
    private var actionMenuView: View? = null
    private val dismissActionMenu = Runnable { removeActionMenu() }
    private var tts: TextToSpeech? = null
    @Volatile private var ttsReady = false
    @Volatile private var voiceEnabled = true
    private val handler = Handler(Looper.getMainLooper())
    private var receiverRegistered = false
    private var voiceReceiverRegistered = false
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var previousX = 0f
    private var previousY = 0f
    private var previousTime = 0L
    private var moved = false
    private var keyboardVisible = false
    private var velocityX = 0f
    private var velocityY = 0f

    private val notificationReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val appName = intent?.getStringExtra("app_name") ?: "una aplicación"
            dispatchToCharacter("katya:notification", JSONObject().put("app", appName.take(48)))
        }
    }

    private val voiceResultReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val error = intent?.getStringExtra("error")
            val spoken = intent?.getStringExtra("text")?.trim().orEmpty()
            if (error != null || spoken.isBlank()) {
                dispatchToCharacter("katya:speak", JSONObject().put("text", error ?: "No te escuché bien. Probá otra vez."))
                return
            }
            dispatchToCharacter("katya:user-said", JSONObject().put("text", spoken.take(500)))
            Thread({
                try {
                    val reply = KatyaDeviceIdentity.chat(spoken.take(4000))
                    handler.post {
                        dispatchToCharacter("katya:speak", JSONObject().put("text", reply.take(1200)))
                    }
                } catch (e: Exception) {
                    val message = e.message?.take(180) ?: "No pude conectar con Katya Brain."
                    handler.post {
                        dispatchToCharacter("katya:speak", JSONObject().put("text", message))
                    }
                }
            }, "katya-floating-voice-chat").start()
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        ContextCompat.registerReceiver(
            this,
            notificationReceiver,
            IntentFilter(KatyaNotificationListener.ACTION_KATYA_NOTIFICATION),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        receiverRegistered = true
        ContextCompat.registerReceiver(
            this,
            voiceResultReceiver,
            IntentFilter(ACTION_VOICE_RESULT),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        voiceReceiverRegistered = true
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

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopFloating()
            return START_NOT_STICKY
        }
        startAsForeground()
        if (floatingRoot == null) showFloatingKatya()
        return START_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                CHANNEL_ID,
                "Katya Mini flotante",
                android.app.NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "Aviso silencioso y minimizado mientras Katya Mini está activa."
            }
            (getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager)
                .createNotificationChannel(channel)
        }
    }

    private fun startAsForeground() {
        val stopIntent = Intent(this, FloatingKatyaService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this, 4202, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openPending = PendingIntent.getActivity(
            this, 4203, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notification = builder.setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Katya Mini está activa")
            .setContentText("Katya se mueve libremente por la pantalla.")
            .setContentIntent(openPending)
            .setOngoing(true)
            .setSound(null)
            .setVibrate(null)
            .setDefaults(0)
            .setPriority(Notification.PRIORITY_MIN)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Detener", stopPending)
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private inner class KatyaBridge {
        @JavascriptInterface
        fun speak(text: String) {
            handler.post {
                if (voiceEnabled && ttsReady) {
                    tts?.speak(text.take(400), TextToSpeech.QUEUE_FLUSH, null, "katya-floating")
                }
            }
        }

        @JavascriptInterface
        fun setVoiceEnabled(enabled: Boolean) {
            handler.post {
                voiceEnabled = enabled
                if (!enabled) tts?.stop()
            }
        }

        @JavascriptInterface
        fun updateHitbox(x: Float, y: Float, width: Float, height: Float) {
            handler.post { updateTouchWindow(x, y, width, height) }
        }

        @JavascriptInterface
        fun playNativeTap() {
            handler.post { dispatchToCharacter("katya:native-touch", JSONObject()) }
        }
    }

    private fun showFloatingKatya() {
        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
        }
        val web = WebView(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            settings.javaScriptEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.domStorageEnabled = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            addJavascriptInterface(KatyaBridge(), "KatyaNative")
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): WebResourceResponse? {
                    return if (request.url.host == "appassets.androidplatform.net") {
                        assetLoader.shouldInterceptRequest(request.url)
                    } else {
                        WebResourceResponse(
                            "text/plain", "UTF-8",
                            ByteArrayInputStream(ByteArray(0))
                        )
                    }
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest
                ): Boolean = request.url.host != "appassets.androidplatform.net"
            }
        }
        root.addView(
            web,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        // Detecta el teclado del sistema sin capturar ni leer lo que el usuario escribe.
        root.viewTreeObserver.addOnGlobalLayoutListener {
            if (!root.isAttachedToWindow) return@addOnGlobalLayoutListener
            val visibleFrame = Rect()
            root.getWindowVisibleDisplayFrame(visibleFrame)
            val densityNow = resources.displayMetrics.density.coerceAtLeast(1f)
            val hiddenHeight = root.rootView.height - visibleFrame.height()
            val isKeyboardOpen = hiddenHeight > (180f * densityNow)
            if (isKeyboardOpen != keyboardVisible) {
                keyboardVisible = isKeyboardOpen
                dispatchToCharacter(
                    "katya:keyboard",
                    JSONObject()
                        .put("open", isKeyboardOpen)
                        .put("height", if (isKeyboardOpen) (hiddenHeight / densityNow).toDouble() else 0)
                )
            }
        }

        val visual = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            alpha = 0.79f
        }

        val touch = View(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setOnTouchListener { _, event -> handleMascotTouch(event) }
        }
        val density = resources.displayMetrics.density
        val touchLayout = WindowManager.LayoutParams(
            (100 * density).toInt(),
            (145 * density).toInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (18 * density).toInt()
            y = (150 * density).toInt()
        }

        floatingRoot = root
        floatingWebView = web
        visualParams = visual
        touchView = touch
        touchParams = touchLayout

        try {
            windowManager.addView(root, visual)
            windowManager.addView(touch, touchLayout)
            web.loadUrl("https://appassets.androidplatform.net/assets/katya-overlay.html")
            isRunning = true
        } catch (_: Exception) {
            stopFloating()
        }
    }

    private fun updateTouchWindow(x: Float, y: Float, width: Float, height: Float) {
        val view = touchView ?: return
        val params = touchParams ?: return
        if (!view.isAttachedToWindow) return
        val density = resources.displayMetrics.density
        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        val newWidth = (width * density).toInt().coerceIn(1, screenWidth)
        val newHeight = (height * density).toInt().coerceIn(1, screenHeight)
        val newX = (x * density).toInt().coerceIn(0, (screenWidth - newWidth).coerceAtLeast(0))
        val newY = (y * density).toInt().coerceIn(0, (screenHeight - newHeight).coerceAtLeast(0))
        if (abs(params.x - newX) < 2 && abs(params.y - newY) < 2 &&
            abs(params.width - newWidth) < 2 && abs(params.height - newHeight) < 2
        ) return
        params.x = newX
        params.y = newY
        params.width = newWidth
        params.height = newHeight
        try { windowManager.updateViewLayout(view, params) } catch (_: Exception) {}
    }

    private fun handleMascotTouch(event: MotionEvent): Boolean {
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dispatchToCharacter("katya:native-touch", JSONObject())
                touchDownX = event.rawX / density
                touchDownY = event.rawY / density
                previousX = touchDownX
                previousY = touchDownY
                previousTime = event.eventTime
                velocityX = 0f
                velocityY = 0f
                moved = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val x = event.rawX / density
                val y = event.rawY / density
                val distance = hypot(x - touchDownX, y - touchDownY)
                if (!moved && distance > 8f) {
                    moved = true
                    dispatchToCharacter("katya:overlay-drag-start", JSONObject())
                }
                if (moved) {
                    val deltaMs = (event.eventTime - previousTime).coerceAtLeast(1L)
                    val seconds = deltaMs / 1000f
                    velocityX = ((x - previousX) / seconds).coerceIn(-2200f, 2200f)
                    velocityY = ((y - previousY) / seconds).coerceIn(-2200f, 2200f)
                    dispatchToCharacter(
                        "katya:overlay-drag-move",
                        JSONObject()
                            .put("x", x.toDouble())
                            .put("y", y.toDouble())
                            .put("vx", velocityX.toDouble())
                            .put("vy", velocityY.toDouble())
                    )
                    previousX = x
                    previousY = y
                    previousTime = event.eventTime
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (moved) {
                    dispatchToCharacter(
                        "katya:overlay-drag-end",
                        JSONObject()
                            .put("moved", true)
                            .put("vx", velocityX.toDouble())
                            .put("vy", velocityY.toDouble())
                    )
                } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                    showActionMenu()
                    dispatchToCharacter("katya:menu-open", JSONObject())
                }
                return true
            }
        }
        return true
    }

    private fun showActionMenu() {
        removeActionMenu()
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.rgb(30, 22, 48))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.rgb(137, 100, 195))
            }
        }
        fun item(label: String, enabled: Boolean = true, action: (() -> Unit)? = null) {
            val row = TextView(this).apply {
                text = label
                textSize = 14f
                setTextColor(if (enabled) Color.WHITE else Color.rgb(155, 145, 170))
                setPadding(dp(12), dp(13), dp(12), dp(13))
                isClickable = enabled
                isFocusable = enabled
                alpha = if (enabled) 1f else .62f
                if (enabled) setOnClickListener { action?.invoke() }
            }
            panel.addView(row, LinearLayout.LayoutParams(dp(236), ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val title = TextView(this).apply {
            text = "¿Qué hacemos?"
            textSize = 12f
            setTextColor(Color.rgb(194, 170, 245))
            setPadding(dp(12), dp(5), dp(12), dp(8))
        }
        panel.addView(title)
        item("Escribirle") { openMainAction(MainActivity.ACTION_OPEN_CHAT) }
        item("Hablar") { startVoiceCapture() }
        item("¿Ves mi pantalla? · Próximamente", enabled = false)

        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        val width = dp(260)
        val params = WindowManager.LayoutParams(
            width,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (touchDownX * density - width / 2).toInt()
                .coerceIn(0, (screenWidth - width).coerceAtLeast(0))
            y = (touchDownY * density - dp(190)).toInt()
                .coerceIn(dp(24), (screenHeight - dp(210)).coerceAtLeast(dp(24)))
        }
        actionMenuView = panel
        try {
            windowManager.addView(panel, params)
            handler.removeCallbacks(dismissActionMenu)
            handler.postDelayed(dismissActionMenu, 7000L)
        } catch (_: Exception) {
            actionMenuView = null
        }
    }

    private fun removeActionMenu() {
        handler.removeCallbacks(dismissActionMenu)
        actionMenuView?.let { view ->
            try { if (view.isAttachedToWindow) windowManager.removeView(view) } catch (_: Exception) {}
        }
        actionMenuView = null
    }

    private fun startVoiceCapture() {
        removeActionMenu()
        try {
            startActivity(
                Intent(this, KatyaVoiceCaptureActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            dispatchToCharacter("katya:speak", JSONObject().put("text", "No pude iniciar el micrófono."))
        }
    }

    private fun openMainAction(action: String) {
        removeActionMenu()
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_FLOATING_ACTION, action)
        }
        try { startActivity(intent) } catch (_: Exception) {}
    }

    private fun dispatchToCharacter(eventName: String, detail: JSONObject) {
        val safeDetail = detail.toString()
        val script = "window.dispatchEvent(new CustomEvent(" +
            JSONObject.quote(eventName) +
            ",{detail:$safeDetail}));"
        floatingWebView?.post { floatingWebView?.evaluateJavascript(script, null) }
    }

    private fun stopFloating() {
        removeActionMenu()
        floatingWebView?.apply {
            removeJavascriptInterface("KatyaNative")
            stopLoading()
            loadUrl("about:blank")
            destroy()
        }
        floatingWebView = null
        touchView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        touchView = null
        floatingRoot?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        floatingRoot = null
        touchParams = null
        visualParams = null
        isRunning = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onDestroy() {
        stopFloating()
        if (receiverRegistered) {
            try { unregisterReceiver(notificationReceiver) } catch (_: Exception) {}
            receiverRegistered = false
        }
        if (voiceReceiverRegistered) {
            try { unregisterReceiver(voiceResultReceiver) } catch (_: Exception) {}
            voiceReceiverRegistered = false
        }
        tts?.stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
