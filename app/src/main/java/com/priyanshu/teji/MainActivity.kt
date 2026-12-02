package com.priyanshu.teji

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.graphics.Bitmap
import org.json.JSONObject
import android.widget.FrameLayout
import java.io.ByteArrayInputStream

/**
 * Teji: the paper trading web app inside a WebView.
 * The page is served from the APK's assets at https://teji.app/ and every
 * request to https://teji.app/api/... is answered on the phone by [LiveApi],
 * so live NSE and crypto prices work without a laptop.
 */
class MainActivity : Activity() {

    companion object {
        const val HOST = "teji.app"
        private const val LIGHT_BG = 0xFFEDF0F4.toInt()
        private const val DARK_BG = 0xFF0A0F17.toInt()
        private const val SPLASH_BG = 0xFF121826.toInt()
    }

    private lateinit var root: FrameLayout
    private lateinit var web: WebView
    private val api = LiveApi()
    private lateinit var billing: Billing
    /** The app's current light / dark look, so splash screens and reloads match it. */
    @Volatile private var themeDark = true

    private fun splashBg() = if (themeDark) SPLASH_BG else LIGHT_BG
    private fun paintSplash() = paintBars(splashBg(), !themeDark)
    private var backCallback: Any? = null

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        themeDark = getSharedPreferences("teji_ui", Context.MODE_PRIVATE).getBoolean("dark", isSystemDark())
        Net.init(this)
        billing = Billing(this) { ev -> sendToPage(ev) }

        root = FrameLayout(this)
        root.setBackgroundColor(splashBg())
        web = WebView(this)
        web.setBackgroundColor(splashBg())
        root.addView(
            web,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        setContentView(root)

        // Draw behind the system bars and pad the content ourselves, so the
        // status bar takes the app's background colour on every Android version.
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            root.setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                WindowInsets.CONSUMED
            }
        }

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            textZoom = 100
            mediaPlaybackRequiresUserGesture = true
        }
        web.overScrollMode = View.OVER_SCROLL_NEVER
        web.addJavascriptInterface(Bridge(), "TejiNative")
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                // every page load (first open or switching Stocks / Crypto) starts on the splash colour
                paintSplash()
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val url = request.url
                // the app's fonts are built in, so text looks the same with no internet
                if (url.host == "fonts.googleapis.com" && hasFonts) return fontCss()
                if (url.host != HOST) return null
                val path = url.path ?: "/"
                return if (path.startsWith("/api/")) api.handle(path, url) else asset(path)
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (url.host == HOST) return false
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, url))
                } catch (e: Exception) {
                    // no app can open this link
                }
                return true
            }
        }
        paintSplash()
        web.loadUrl("https://$HOST/index.html")
        billing.start()

        if (Build.VERSION.SDK_INT >= 33) {
            val cb = OnBackInvokedCallback { handleBack() }
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
            backCallback = cb
        }
    }

    private fun rememberTheme(dark: Boolean) {
        if (themeDark == dark) return
        themeDark = dark
        getSharedPreferences("teji_ui", Context.MODE_PRIVATE).edit().putBoolean("dark", dark).apply()
    }

    private fun isSystemDark(): Boolean =
        (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        val dark = (newConfig.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        web.evaluateJavascript("window.tejiSystemTheme&&window.tejiSystemTheme($dark)", null)
    }

    private fun sendToPage(ev: JSONObject) {
        runOnUiThread {
            if (!isFinishing) web.evaluateJavascript("window.tejiBilling&&window.tejiBilling(${JSONObject.quote(ev.toString())})", null)
        }
    }

    private fun handleBack() {
        web.evaluateJavascript("(window.tejiBack && window.tejiBack()) ? 'yes' : 'no'") { result ->
            if (result == null || !result.contains("yes")) finish()
        }
    }

    private val hasFonts: Boolean by lazy {
        try { assets.list("fonts")?.contains("fonts.css") == true } catch (e: Exception) { false }
    }

    private fun fontCss(): WebResourceResponse? = try {
        WebResourceResponse(
            "text/css", "utf-8", 200, "OK",
            mapOf("Access-Control-Allow-Origin" to "*", "Cache-Control" to "max-age=31536000"),
            assets.open("fonts/fonts.css")
        )
    } catch (e: Exception) {
        null
    }

    private fun asset(path: String): WebResourceResponse {
        val name = path.trimStart('/').ifEmpty { "index.html" }
        val mime = when (name.substringAfterLast('.', "").lowercase()) {
            "html" -> "text/html"
            "js" -> "application/javascript"
            "css" -> "text/css"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "json" -> "application/json"
            "csv" -> "text/csv"
            "woff2" -> "font/woff2"
            "woff" -> "font/woff"
            "ttf" -> "font/ttf"
            else -> "application/octet-stream"
        }
        return try {
            WebResourceResponse(mime, "utf-8", assets.open(name))
        } catch (e: Exception) {
            WebResourceResponse(
                "text/plain", "utf-8", 404, "Not Found",
                mapOf("Cache-Control" to "no-store"), ByteArrayInputStream("Not found".toByteArray())
            )
        }
    }

    private fun applyBars(dark: Boolean) {
        paintBars(if (dark) DARK_BG else LIGHT_BG, !dark)
    }

    private fun paintBars(bg: Int, lightBars: Boolean) {
        val dark = !lightBars
        root.setBackgroundColor(bg)
        web.setBackgroundColor(bg)
        if (Build.VERSION.SDK_INT < 35) {
            @Suppress("DEPRECATION")
            window.statusBarColor = bg
            @Suppress("DEPRECATION")
            window.navigationBarColor = bg
        }
        if (Build.VERSION.SDK_INT >= 30) {
            val flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (dark) 0 else flags, flags)
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = if (dark) 0 else
                (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
        }
    }

    private val lastSync = HashMap<String, String>()

    inner class Bridge {
        @JavascriptInterface
        fun setTheme(dark: Boolean) {
            rememberTheme(dark)
            runOnUiThread { applyBars(dark) }
        }

        /** The web app hands over its stop losses, targets, liquidation levels and pending orders. */
        @JavascriptInterface
        fun syncTriggers(part: String, json: String) {
            synchronized(lastSync) {
                if (lastSync[part] == json) return
                lastSync[part] = json
            }
            TriggerStore.setTriggers(this@MainActivity, part, json)
            if (json.length > 2) runOnUiThread {
                if (!TriggerService.isRunning) TriggerService.ensureRunning(this@MainActivity)
                askBackgroundPermissions()
            }
        }

        /** Light or dark follows the phone's own setting. */
        @JavascriptInterface
        fun systemDark(): Boolean = isSystemDark()

        @JavascriptInterface
        fun splashTheme(dark: Boolean) {
            rememberTheme(dark)
            runOnUiThread { paintSplash() }
        }

        @JavascriptInterface
        fun splash() {
            runOnUiThread { paintSplash() }
        }

        @JavascriptInterface
        fun plan(): String = billing.plan()

        @JavascriptInterface
        fun isDebug(): Boolean = billing.isDebug()

        @JavascriptInterface
        fun offers(): String = billing.offers()

        @JavascriptInterface
        fun buy(product: String, base: String) = billing.buy(product, base)

        @JavascriptInterface
        fun restore() = billing.refresh(true)

        @JavascriptInterface
        fun manage(product: String) {
            runOnUiThread { billing.manage(product) }
        }

        @JavascriptInterface
        fun batteryRestricted(): Boolean {
            val pm = getSystemService(PowerManager::class.java) ?: return false
            return !pm.isIgnoringBatteryOptimizations(packageName)
        }

        @JavascriptInterface
        fun openBatterySettings() {
            runOnUiThread {
                try {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                } catch (e: Exception) {
                }
            }
        }

        @JavascriptInterface
        fun hasEvents(part: String): Boolean = TriggerStore.hasEvents(this@MainActivity, part)

        @JavascriptInterface
        fun takeEvents(part: String): String = TriggerStore.takeEvents(this@MainActivity, part)
    }

    /** Once: allow order alerts (Android 13+). */
    private fun askBackgroundPermissions() {
        val prefs = getSharedPreferences("teji_bg", Context.MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("asked_notif", false)) {
            prefs.edit().putBoolean("asked_notif", true).apply()
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 11)
            }
        }
    }

    @Deprecated("Used only below Android 13; newer versions use OnBackInvokedCallback")
    override fun onBackPressed() {
        handleBack()
    }

    override fun onStart() {
        super.onStart()
        TriggerService.appVisible = true
    }

    override fun onStop() {
        TriggerService.appVisible = false
        if (TriggerStore.total(this) > 0 && !TriggerService.isRunning) TriggerService.ensureRunning(this)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        web.resumeTimers()
        web.onResume()
        billing.refresh(false)
    }

    override fun onPause() {
        web.onPause()
        web.pauseTimers()
        super.onPause()
    }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= 33) {
            (backCallback as? OnBackInvokedCallback)?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        }
        billing.end()
        api.shutdown()
        web.destroy()
        super.onDestroy()
    }
}
