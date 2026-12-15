package com.albarqnet.hotspotsimulator

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File

class SimulatorActivity : Activity() {
    private lateinit var webView: WebView
    private lateinit var statusLine: TextView
    private lateinit var engine: HotspotEngine
    private lateinit var server: SimulatorServer
    private val handler = Handler(Looper.getMainLooper())
    private val statusUpdater = object : Runnable {
        override fun run() {
            if (::engine.isInitialized && ::statusLine.isInitialized) {
                val state = engine.snapshot()
                statusLine.text = if (state.connected) {
                    "● متصل تجريبياً: ${state.username}  •  ${state.uptimeText}  •  IP: ${state.ip}  •  ↓ ${state.bytesIn} B / ↑ ${state.bytesOut} B"
                } else "● غير متصل — أدخل رقم الكرت وكلمة المرور في القالب"
            }
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(7, 19, 38)
        window.navigationBarColor = Color.rgb(7, 19, 38)
        val templateRoot = intent.getStringExtra(MainActivity.EXTRA_TEMPLATE_ROOT)?.let { File(it) }
        if (templateRoot == null || !(File(templateRoot, "index.html").isFile || File(templateRoot, "login.html").isFile || File(templateRoot, "redirect.html").isFile)) {
            Toast.makeText(this, "قالب Hotspot غير صالح", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        engine = HotspotEngine()
        server = SimulatorServer(templateRoot, engine)
        try {
            server.start()
        } catch (e: Exception) {
            Toast.makeText(this, "تعذر تشغيل محرك المحاكاة: ${e.message}", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        buildScreen()
        handler.post(statusUpdater)
        webView.loadUrl(server.baseUrl + "/")
    }

    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(7, 19, 38))
        }
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(5), dp(10), dp(5))
            setBackgroundColor(Color.rgb(11, 27, 49))
        }
        val back = textButton("رجوع")
        back.setOnClickListener { finish() }
        toolbar.addView(back, LinearLayout.LayoutParams(dp(68), dp(42)))
        val title = TextView(this).apply {
            text = "معاينة القالب"
            textSize = 16f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        toolbar.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        val reload = textButton("تحديث")
        reload.setOnClickListener { webView.reload() }
        toolbar.addView(reload, LinearLayout.LayoutParams(dp(76), dp(42)))
        page.addView(toolbar)

        statusLine = TextView(this).apply {
            text = "● محرك المحاكاة يعمل"
            textSize = 12f
            setTextColor(Color.rgb(56, 213, 255))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(Color.rgb(10, 24, 43))
        }
        page.addView(statusLine, LinearLayout.LayoutParams(-1, -2))

        webView = WebView(this).apply {
            setBackgroundColor(Color.WHITE)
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
        page.addView(webView, LinearLayout.LayoutParams(-1, 0, 1f))

        val actionsBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(9), dp(8), dp(9), dp(8))
            setBackgroundColor(Color.rgb(11, 27, 49))
        }
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val clear = textButton("مسح الحقول")
        clear.setOnClickListener {
            webView.evaluateJavascript("(function(){document.querySelectorAll('input').forEach(function(e){e.value='';});})()", null)
        }
        actions.addView(clear, LinearLayout.LayoutParams(0, dp(40), 1f))
        val logout = textButton("تسجيل الخروج")
        logout.setOnClickListener {
            webView.evaluateJavascript("if(typeof userLogout==='function'){userLogout();}else{fetch('/logout?var=callBack');}", null)
        }
        actions.addView(logout, LinearLayout.LayoutParams(0, dp(40), 1f))
        actionsBar.addView(actions, LinearLayout.LayoutParams(-1, dp(42)))
        page.addView(actionsBar)
        setContentView(page)
    }

    private fun textButton(value: String) = Button(this).apply {
        text = value
        textSize = 12f
        isAllCaps = false
        setTextColor(Color.WHITE)
        setPadding(dp(8), 0, dp(8), 0)
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(Color.rgb(31, 61, 94))
            cornerRadius = dp(10).toFloat()
            setStroke(dp(1), Color.rgb(51, 100, 143))
        }
        stateListAnimator = null
        minHeight = dp(36)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    @Deprecated("Deprecated in Android API")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        handler.removeCallbacks(statusUpdater)
        if (::server.isInitialized) try { server.stop() } catch (_: Exception) {}
        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.destroy()
        }
        super.onDestroy()
    }
}
