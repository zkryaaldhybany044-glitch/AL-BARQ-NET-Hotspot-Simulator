package com.albarqnet.hotspotsimulator

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import java.io.File

class SimulatorActivity : Activity() {
    private lateinit var webView: WebView
    private lateinit var server: SimulatorServer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showImmersiveMode()

        val templateRoot = intent.getStringExtra(MainActivity.EXTRA_TEMPLATE_ROOT)?.let { File(it) }
        val hasEntry = templateRoot != null && (
            File(templateRoot, "index.html").isFile ||
                File(templateRoot, "login.html").isFile ||
                File(templateRoot, "redirect.html").isFile
            )
        if (!hasEntry || templateRoot == null) {
            Toast.makeText(this, "قالب Hotspot غير صالح", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        val engine = HotspotEngine()
        server = SimulatorServer(templateRoot, engine)
        try {
            server.start()
        } catch (e: Exception) {
            Toast.makeText(this, "تعذر تشغيل محرك المحاكاة: ${e.message}", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        webView = WebView(this).apply {
            setBackgroundColor(android.graphics.Color.WHITE)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            if (android.os.Build.VERSION.SDK_INT >= 26) settings.safeBrowsingEnabled = true
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val url = request?.url ?: return true
                    return url.host != "127.0.0.1" || url.port != 18765
                }
            }
            webChromeClient = WebChromeClient()
        }

        // The template itself occupies the entire available display area.
        setContentView(webView)
        webView.loadUrl(server.baseUrl + "/")
    }

    private fun showImmersiveMode() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            )
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) showImmersiveMode()
    }

    @Deprecated("Deprecated in Android API")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        if (::server.isInitialized) {
            try { server.stop() } catch (_: Exception) {}
        }
        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.destroy()
        }
        super.onDestroy()
    }
}
