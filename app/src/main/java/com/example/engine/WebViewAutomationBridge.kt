package com.example.engine

import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

class WebViewAutomationBridge {
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    var webView: WebView? = null

    @Volatile
    var currentUrl: String = "about:blank"

    @Volatile
    var isPageLoaded: Boolean = true

    suspend fun evaluateJs(script: String): String = withContext(Dispatchers.Main) {
        val wv = webView ?: return@withContext ""
        suspendCancellableCoroutine { cont ->
            wv.evaluateJavascript(script) { value ->
                if (cont.isActive) {
                    cont.resume(value ?: "")
                }
            }
        }
    }

    suspend fun evaluateJson(script: String): JSONObject? {
        val raw = evaluateJs(script)
        val unquoted = decodeJsStringResult(raw)
        if (unquoted.isBlank() || unquoted == "null") return null
        return runCatching { JSONObject(unquoted) }.getOrNull()
    }

    fun decodeJsStringResult(raw: String): String {
        if (raw.isBlank() || raw == "null" || raw == "undefined") return ""
        return runCatching {
            if (raw.startsWith("\"") && raw.endsWith("\"")) {
                JSONArray("[$raw]").getString(0)
            } else {
                raw
            }
        }.getOrDefault(raw)
    }

    suspend fun loadUrl(url: String) = withContext(Dispatchers.Main) {
        val wv = webView ?: return@withContext
        isPageLoaded = false
        currentUrl = url
        wv.loadUrl(url)
    }

    suspend fun wipeAllBrowserData() = withContext(Dispatchers.Main) {
        val wv = webView
        val cm = CookieManager.getInstance()
        cm.removeAllCookies(null)
        cm.flush()
        runCatching { WebStorage.getInstance().deleteAllData() }
        if (wv != null) {
            runCatching {
                wv.evaluateJavascript(
                    """
                    (function(){
                      try { localStorage.clear(); } catch(e){}
                      try { sessionStorage.clear(); } catch(e){}
                      try {
                        if (window.indexedDB && indexedDB.databases) {
                          indexedDB.databases().then(function(dbs){ dbs.forEach(function(d){ if(d && d.name) indexedDB.deleteDatabase(d.name); }); });
                        }
                      } catch(e){}
                      try {
                        if (navigator.serviceWorker && navigator.serviceWorker.getRegistrations) {
                          navigator.serviceWorker.getRegistrations().then(function(rs){ rs.forEach(function(r){ r.unregister(); }); });
                        }
                      } catch(e){}
                    })();
                    """.trimIndent(),
                    null
                )
            }
            wv.clearCache(true)
            wv.clearHistory()
            wv.clearFormData()
            wv.loadUrl("about:blank")
        }
        currentUrl = "about:blank"
    }

    suspend fun getPageUrl(): String = withContext(Dispatchers.Main) {
        webView?.url ?: currentUrl
    }

    suspend fun isDocumentReady(): Boolean = withContext(Dispatchers.Main) {
        val raw = evaluateJs(
            """
            (function(){
              var ready = document.readyState === 'complete';
              var interactive = document.readyState === 'interactive';
              var txt = (document.body && document.body.innerText) ? document.body.innerText.trim() : '';
              return JSON.stringify({ ready: ready || (interactive && txt.length > 20), len: txt.length });
            })();
            """.trimIndent()
        )
        val json = runCatching { JSONObject(decodeJsStringResult(raw)) }.getOrNull()
        json?.optBoolean("ready", false) ?: isPageLoaded
    }

    suspend fun tapCssPoint(cssX: Float, cssY: Float) = withContext(Dispatchers.Main) {
        val wv = webView ?: return@withContext
        val density = wv.resources.displayMetrics.density
        val x = (cssX * density).coerceIn(1f, (wv.width - 1).coerceAtLeast(1).toFloat())
        val y = (cssY * density).coerceIn(1f, (wv.height - 1).coerceAtLeast(1).toFloat())
        val downTime = android.os.SystemClock.uptimeMillis()
        val down = android.view.MotionEvent.obtain(
            downTime, downTime, android.view.MotionEvent.ACTION_DOWN, x, y, 0
        )
        val up = android.view.MotionEvent.obtain(
            downTime, downTime + 60L, android.view.MotionEvent.ACTION_UP, x, y, 0
        )
        wv.dispatchTouchEvent(down)
        wv.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
    }

    fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }
}
