package com.gio.katyamini

import android.animation.ValueAnimator
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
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
import android.widget.TextView
import androidx.webkit.WebViewAssetLoader
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.Locale
import kotlin.random.Random

class FloatingKatyaService : Service() {
    companion object {
        const val ACTION_STOP = "com.gio.katyamini.action.STOP_FLOATING"
        @Volatile var isRunning: Boolean = false
            private set
        private const val CHANNEL_ID = "katya_mini_companion"
        private const val NOTIFICATION_ID = 4201
    }

    private lateinit var windowManager: WindowManager
    private var floatingRoot: FrameLayout? = null
    private var floatingWebView: WebView? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var tts: TextToSpeech? = null
    @Volatile private var ttsReady = false
    @Volatile private var voiceEnabled = true
    private val handler = Handler(Looper.getMainLooper())
    private var wanderAnimator: ValueAnimator? = null
    private var receiverRegistered = false
    private val notificationReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val appName = intent?.getStringExtra("app_name") ?: "una aplicación"
            val safeName = JSONObject.quote(appName.take(48))
            floatingWebView?.post {
                floatingWebView?.evaluateJavascript(
                    "window.dispatchEvent(new CustomEvent('katya:notification',{detail:{app:$safeName}}));",
                    null
                )
            }
        }
    }
    private val wanderTask = object : Runnable {
        override fun run() {
            val power = getSystemService(POWER_SERVICE) as PowerManager
            if (power.isInteractive && floatingRoot?.isAttachedToWindow == true) {
                wanderToRandomPosition()
            }
            handler.postDelayed(this, Random.nextLong(25_000L, 46_000L))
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
        handler.removeCallbacks(wanderTask)
        handler.postDelayed(wanderTask, Random.nextLong(25_000L, 46_000L))
        return START_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                CHANNEL_ID,
                "Katya Mini flotante",
                android.app.NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Indica cuándo la mascota flotante de Katya está activa."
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
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }.setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Katya Mini está activa")
            .setContentText("Tu mascota está flotando sobre la pantalla.")
            .setContentIntent(openPending)
            .setOngoing(true)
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
    }

    private fun showFloatingKatya() {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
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
            loadUrl("https://appassets.androidplatform.net/assets/katya-overlay.html")
        }
        root.addView(web, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val handle = TextView(this).apply {
            text = "⋮"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                setColor(Color.argb(210, 112, 72, 190))
            }
            elevation = dp(8).toFloat()
        }
        val handleParams = FrameLayout.LayoutParams(dp(30), dp(34), Gravity.TOP or Gravity.END)
        root.addView(handle, handleParams)

        val params = WindowManager.LayoutParams(
            dp(170),
            dp(185),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(18)
            y = dp(150)
        }
        handle.setOnTouchListener(object : View.OnTouchListener {
            private var startX = 0f
            private var startY = 0f
            private var originX = 0
            private var originY = 0
            override fun onTouch(view: View, event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        wanderAnimator?.cancel()
                        handler.removeCallbacks(wanderTask)
                        startX = event.rawX
                        startY = event.rawY
                        originX = params.x
                        originY = params.y
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = originX + (event.rawX - startX).toInt()
                        params.y = originY + (event.rawY - startY).toInt()
                        try { windowManager.updateViewLayout(root, params) } catch (_: Exception) {}
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        handler.postDelayed(wanderTask, Random.nextLong(25_000L, 46_000L))
                        return true
                    }
                }
                return false
            }
        })

        floatingRoot = root
        floatingWebView = web
        windowParams = params
        try {
            windowManager.addView(root, params)
            isRunning = true
        } catch (_: Exception) {
            floatingRoot = null
            floatingWebView = null
            stopFloating()
        }
    }

    private fun wanderToRandomPosition() {
        val root = floatingRoot ?: return
        val params = windowParams ?: return
        val width = resources.displayMetrics.widthPixels
        val height = resources.displayMetrics.heightPixels
        val maxX = (width - root.width).coerceAtLeast(1)
        val maxY = (height - root.height).coerceAtLeast(1)
        val fromX = params.x
        val fromY = params.y
        val toX = Random.nextInt(0, maxX + 1)
        val toY = Random.nextInt((48 * resources.displayMetrics.density).toInt(), maxY + 1)
        wanderAnimator?.cancel()
        wanderAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1_100L
            addUpdateListener { animator ->
                val p = animator.animatedValue as Float
                params.x = (fromX + (toX - fromX) * p).toInt()
                params.y = (fromY + (toY - fromY) * p).toInt()
                try { windowManager.updateViewLayout(root, params) } catch (_: Exception) {}
            }
            start()
        }
    }

    private fun stopFloating() {
        handler.removeCallbacks(wanderTask)
        wanderAnimator?.cancel()
        floatingWebView?.apply {
            removeJavascriptInterface("KatyaNative")
            stopLoading()
            loadUrl("about:blank")
            destroy()
        }
        floatingWebView = null
        floatingRoot?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        floatingRoot = null
        isRunning = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopFloating()
        if (receiverRegistered) {
            try { unregisterReceiver(notificationReceiver) } catch (_: Exception) {}
            receiverRegistered = false
        }
        tts?.stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
