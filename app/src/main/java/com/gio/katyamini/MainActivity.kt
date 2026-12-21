package com.gio.katyamini

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import java.io.ByteArrayInputStream
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var katyaWebView: WebView? = null
    private var textToSpeech: TextToSpeech? = null
    @Volatile private var ttsReady = false
    @Volatile private var voiceEnabled = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        textToSpeech = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = textToSpeech
                val result = engine?.setLanguage(Locale("es", "PY"))
                if (result == TextToSpeech.LANG_MISSING_DATA ||
                    result == TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    engine?.setLanguage(Locale("es", "ES"))
                }
                engine?.setSpeechRate(1.0f)
                engine?.setPitch(1.08f)
                ttsReady = true
            }
        }

        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        setContent {
            KatyaMiniScreen(
                assetLoader = assetLoader,
                onWebViewCreated = { katyaWebView = it }
            )
        }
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
        onWebViewCreated: (WebView) -> Unit
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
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

    override fun onDestroy() {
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
