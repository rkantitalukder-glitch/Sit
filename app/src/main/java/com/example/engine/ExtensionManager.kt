package com.example.engine

import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import com.example.data.model.BrowserExtension
import com.example.data.model.ExtensionContentScript
import com.example.data.storage.AppStorageRepository
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.zip.ZipInputStream

class ExtensionManager(
    private val context: Context,
    private val storage: AppStorageRepository
) {
    fun buildBuiltInExtension(): BrowserExtension {
        val manifest = """
            {
              "manifest_version": 3,
              "name": "Meta AI Auto Task (Gmail -> TempMail -> Muse)",
              "version": "1.0.3",
              "description": "Opens Meta AI with Gmail first, clicks Edit number or email on OTP to switch to TempMail Plus, enters Muse AI, and configures 2FA.",
              "permissions": ["tabs", "scripting", "storage", "cookies", "browsingData", "downloads"],
              "host_permissions": [
                "https://*.meta.ai/*",
                "https://*.meta.com/*",
                "https://*.facebook.com/*",
                "https://*.muse.ai/*",
                "https://tempmail.plus/*"
              ]
            }
        """.trimIndent()

        val helperBadgeJs = """
            (function() {
              if (window.__metaAutoTaskBuiltInInjected) return;
              window.__metaAutoTaskBuiltInInjected = true;
              const host = location.hostname || '';
              if (!host) return;
              if (typeof chrome !== 'undefined' && chrome.storage && chrome.storage.local) {
                chrome.storage.local.set({ lastVisitedHost: host, lastVisitedAt: Date.now() });
              }
            })();
        """.trimIndent()

        return BrowserExtension(
            id = BUILT_IN_ID,
            name = "Meta AI Auto Task",
            version = "1.0.3",
            description = "Gmail-first Meta signup -> Edit number/email on OTP -> TempMail Plus -> Muse AI -> 2FA & Vault.",
            isBuiltIn = true,
            isEnabled = true,
            permissions = listOf("tabs", "scripting", "storage", "cookies", "browsingData", "downloads"),
            hostPermissions = listOf(
                "https://*.meta.ai/*",
                "https://*.meta.com/*",
                "https://*.facebook.com/*",
                "https://*.muse.ai/*",
                "https://tempmail.plus/*"
            ),
            contentScripts = listOf(
                ExtensionContentScript(
                    matches = listOf(
                        "https://*.meta.ai/*",
                        "https://*.meta.com/*",
                        "https://*.facebook.com/*",
                        "https://*.muse.ai/*"
                    ),
                    jsContents = listOf("meta_autotask_hook.js" to helperBadgeJs),
                    runAt = "document_idle"
                )
            ),
            popupHtml = """
                <!DOCTYPE html>
                <html>
                <head>
                  <meta charset="utf-8" />
                  <style>
                    body { background:#0A101D; color:#F1F5F9; font-family:sans-serif; padding:16px; margin:0; }
                    .card { background:#111A2E; border:1px solid #1E2D47; border-radius:12px; padding:14px; }
                    h3 { margin:0 0 6px 0; color:#10B981; font-size:15px; }
                    p { margin:0 0 8px 0; color:#94A3B8; font-size:12px; line-height:1.45; }
                    .badge { display:inline-block; background:#0D352B; color:#10B981; border:1px solid #10B981; border-radius:999px; padding:3px 10px; font-size:11px; font-weight:600; }
                  </style>
                </head>
                <body>
                  <div class="card">
                    <h3>Meta AI Auto Task v1.0.3</h3>
                    <p>Active Workflow: Open Meta AI &rarr; Sign up with Gmail &rarr; On OTP screen click "Edit number or email" &rarr; Fill TempMail Plus &rarr; Enter Muse AI &rarr; 2FA &amp; Save.</p>
                    <span class="badge">Built-in Engine Active</span>
                  </div>
                </body>
                </html>
            """.trimIndent(),
            manifestJson = manifest
        )
    }

    fun installFromUri(uri: Uri, fileNameHint: String?): Result<BrowserExtension> {
        return runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Unable to read selected file")
            val lowerName = (fileNameHint ?: uri.lastPathSegment ?: "extension.zip").lowercase()

            when {
                lowerName.endsWith(".js") -> parseUserScript(bytes.toString(StandardCharsets.UTF_8), fileNameHint)
                lowerName.endsWith(".crx") || lowerName.endsWith(".zip") || isZipOrCrx(bytes) ->
                    parseZipOrCrxArchive(bytes, fileNameHint)
                else -> {
                    val text = bytes.toString(StandardCharsets.UTF_8)
                    if (text.trimStart().startsWith("{") && text.contains("manifest_version")) {
                        throw IllegalArgumentException("Please select a .zip, .crx, or .js extension package")
                    }
                    parseUserScript(text, fileNameHint)
                }
            }
        }
    }

    fun createInlineScriptExtension(
        name: String,
        matchPattern: String,
        jsCode: String,
        description: String = "Custom inline WebView extension script"
    ): BrowserExtension {
        val cleanName = name.trim().ifBlank { "Custom Script" }
        val cleanMatch = matchPattern.trim().ifBlank { "<all_urls>" }
        val manifest = JSONObject().apply {
            put("manifest_version", 3)
            put("name", cleanName)
            put("version", "1.0.0")
            put("description", description)
            put("content_scripts", JSONArray().apply {
                put(JSONObject().apply {
                    put("matches", JSONArray(listOf(cleanMatch)))
                    put("js", JSONArray(listOf("content.js")))
                    put("run_at", "document_idle")
                })
            })
        }.toString(2)

        return BrowserExtension(
            id = "ext_${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            version = "1.0.0",
            description = description,
            isBuiltIn = false,
            isEnabled = true,
            permissions = listOf("storage", "activeTab"),
            hostPermissions = listOf(cleanMatch),
            contentScripts = listOf(
                ExtensionContentScript(
                    matches = listOf(cleanMatch),
                    jsContents = listOf("content.js" to jsCode),
                    runAt = "document_idle"
                )
            ),
            manifestJson = manifest
        )
    }

    private fun isZipOrCrx(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val isCrx = bytes[0] == 'C'.code.toByte() && bytes[1] == 'r'.code.toByte() &&
            bytes[2] == '2'.code.toByte() && bytes[3] == '4'.code.toByte()
        val isZip = bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()
        return isCrx || isZip
    }

    private fun findZipStartOffset(bytes: ByteArray): Int {
        for (i in 0 until bytes.size - 3) {
            if (bytes[i] == 0x50.toByte() &&
                bytes[i + 1] == 0x4B.toByte() &&
                bytes[i + 2] == 0x03.toByte() &&
                bytes[i + 3] == 0x04.toByte()
            ) {
                return i
            }
        }
        return -1
    }

    private fun parseZipOrCrxArchive(bytes: ByteArray, fileNameHint: String?): BrowserExtension {
        val zipStart = findZipStartOffset(bytes)
        if (zipStart < 0) {
            throw IllegalArgumentException("Invalid .zip or .crx archive (ZIP header not found)")
        }

        val entries = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes, zipStart, bytes.size - zipStart)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val norm = entry.name.replace("\\", "/").trimStart('/')
                    val lower = norm.lowercase()
                    if (lower.endsWith(".json") ||
                        lower.endsWith(".js") ||
                        lower.endsWith(".css") ||
                        lower.endsWith(".html") ||
                        lower.endsWith(".htm")
                    ) {
                        val content = zis.readBytes().toString(StandardCharsets.UTF_8)
                        entries[norm] = content
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val manifestEntry = entries.entries.firstOrNull { (path, _) ->
            path.equals("manifest.json", ignoreCase = true) ||
                path.lowercase().endsWith("/manifest.json")
        } ?: throw IllegalArgumentException("Archive does not contain manifest.json")

        val rootPrefix = if (manifestEntry.key.contains("/")) {
            manifestEntry.key.substringBeforeLast("/") + "/"
        } else {
            ""
        }

        fun resolveTextFile(relPath: String): Pair<String, String>? {
            val clean = relPath.trimStart('/', '.')
            val candidates = listOf(rootPrefix + clean, clean)
            for (c in candidates) {
                val matched = entries.entries.firstOrNull { it.key.equals(c, ignoreCase = true) }
                if (matched != null) return clean to matched.value
            }
            return null
        }

        val manifestObj = JSONObject(manifestEntry.value)
        val extName = manifestObj.optString("name").ifBlank {
            fileNameHint?.substringBeforeLast(".") ?: "Imported Extension"
        }
        val version = manifestObj.optString("version", "1.0.0")
        val description = manifestObj.optString("description", "Imported browser extension")

        fun JSONArray?.toStrList(): List<String> {
            if (this == null) return emptyList()
            return (0 until length()).mapNotNull { optString(it).takeIf { s -> s.isNotBlank() } }
        }

        val permissions = manifestObj.optJSONArray("permissions").toStrList()
        val hostPerms = manifestObj.optJSONArray("host_permissions").toStrList()

        val contentScripts = mutableListOf<ExtensionContentScript>()
        val csArray = manifestObj.optJSONArray("content_scripts") ?: JSONArray()
        for (i in 0 until csArray.length()) {
            val csObj = csArray.optJSONObject(i) ?: continue
            val matches = csObj.optJSONArray("matches").toStrList().ifEmpty { listOf("<all_urls>") }
            val excludeMatches = csObj.optJSONArray("exclude_matches").toStrList()
            val runAt = csObj.optString("run_at", "document_idle")
            val allFrames = csObj.optBoolean("all_frames", false)

            val jsList = csObj.optJSONArray("js").toStrList().mapNotNull { resolveTextFile(it) }
            val cssList = csObj.optJSONArray("css").toStrList().mapNotNull { resolveTextFile(it) }

            contentScripts.add(
                ExtensionContentScript(
                    matches = matches,
                    excludeMatches = excludeMatches,
                    jsContents = jsList,
                    cssContents = cssList,
                    runAt = runAt,
                    allFrames = allFrames
                )
            )
        }

        val popupPath = manifestObj.optJSONObject("action")?.optString("default_popup")
            ?.takeIf { it.isNotBlank() }
            ?: manifestObj.optJSONObject("browser_action")?.optString("default_popup")
                ?.takeIf { it.isNotBlank() }

        val popupHtml = popupPath?.let { resolveTextFile(it)?.second }
        val popupScriptFiles = mutableMapOf<String, String>()
        entries.forEach { (k, v) ->
            val rel = if (rootPrefix.isNotEmpty() && k.startsWith(rootPrefix)) k.removePrefix(rootPrefix) else k
            if (rel.endsWith(".js", ignoreCase = true) || rel.endsWith(".css", ignoreCase = true)) {
                popupScriptFiles[rel] = v
            }
        }

        val bgPath = manifestObj.optJSONObject("background")?.optString("service_worker")
            ?.takeIf { it.isNotBlank() }
            ?: manifestObj.optJSONObject("background")?.optJSONArray("scripts")?.optString(0)
                ?.takeIf { it.isNotBlank() }
        val bgScript = bgPath?.let { resolveTextFile(it)?.second }

        return BrowserExtension(
            id = "ext_${UUID.randomUUID().toString().take(8)}",
            name = extName,
            version = version,
            description = description,
            isBuiltIn = false,
            isEnabled = true,
            permissions = permissions,
            hostPermissions = hostPerms,
            contentScripts = contentScripts,
            popupHtml = popupHtml,
            popupScriptFiles = popupScriptFiles,
            backgroundScript = bgScript,
            manifestJson = manifestEntry.value
        )
    }

    private fun parseUserScript(code: String, fileNameHint: String?): BrowserExtension {
        var name = fileNameHint?.substringBeforeLast(".") ?: "Userscript Extension"
        var version = "1.0.0"
        var description = "Imported JS userscript"
        var runAt = "document_idle"
        val matches = mutableListOf<String>()

        val metaBlock = Regex("//\\s*==UserScript==([\\s\\S]*?)//\\s*==/UserScript==")
            .find(code)?.groupValues?.getOrNull(1)

        if (metaBlock != null) {
            metaBlock.lines().forEach { line ->
                val trimmed = line.trim().removePrefix("//").trim()
                when {
                    trimmed.startsWith("@name ") -> name = trimmed.removePrefix("@name ").trim()
                    trimmed.startsWith("@version ") -> version = trimmed.removePrefix("@version ").trim()
                    trimmed.startsWith("@description ") -> description = trimmed.removePrefix("@description ").trim()
                    trimmed.startsWith("@match ") -> matches.add(trimmed.removePrefix("@match ").trim())
                    trimmed.startsWith("@include ") -> matches.add(trimmed.removePrefix("@include ").trim())
                    trimmed.startsWith("@run-at ") -> {
                        val r = trimmed.removePrefix("@run-at ").trim()
                        runAt = if (r.contains("start")) "document_start" else "document_idle"
                    }
                }
            }
        }

        val resolvedMatches = matches.ifEmpty { listOf("<all_urls>") }
        return BrowserExtension(
            id = "ext_${UUID.randomUUID().toString().take(8)}",
            name = name,
            version = version,
            description = description,
            isBuiltIn = false,
            isEnabled = true,
            permissions = listOf("storage"),
            hostPermissions = resolvedMatches,
            contentScripts = listOf(
                ExtensionContentScript(
                    matches = resolvedMatches,
                    jsContents = listOf((fileNameHint ?: "script.js") to code),
                    runAt = runAt
                )
            )
        )
    }

    fun matchesUrl(pattern: String, url: String): Boolean {
        val p = pattern.trim()
        if (p == "<all_urls>" || p == "*" || p == "*://*/*" || p == "https://*/*" || p == "http://*/*") {
            return url.startsWith("http://") || url.startsWith("https://")
        }
        return try {
            val regexStr = buildString {
                append("^")
                p.forEach { ch ->
                    when (ch) {
                        '*' -> append(".*")
                        '.', '?', '+', '(', ')', '[', ']', '{', '}', '^', '$', '|', '\\' -> append("\\").append(ch)
                        else -> append(ch)
                    }
                }
                append("$")
            }
            Regex(regexStr, RegexOption.IGNORE_CASE).containsMatchIn(url)
        } catch (_: Exception) {
            false
        }
    }

    fun injectExtensionsIntoWebView(
        webView: WebView,
        url: String,
        extensions: List<BrowserExtension>,
        phase: String
    ) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return

        if (phase == "document_start") {
            webView.evaluateJavascript(buildChromePolyfillJs("global"), null)
        }

        extensions.filter { it.isEnabled }.forEach { ext ->
            ext.contentScripts.forEach { cs ->
                val normalizedRunAt = if (cs.runAt == "document_start") "document_start" else "document_idle"
                if (normalizedRunAt != phase) return@forEach

                val isExcluded = cs.excludeMatches.any { matchesUrl(it, url) }
                if (isExcluded) return@forEach

                val isMatched = cs.matches.any { matchesUrl(it, url) }
                if (!isMatched) return@forEach

                cs.cssContents.forEach { (_, css) ->
                    val cssB64 = android.util.Base64.encodeToString(css.toByteArray(), android.util.Base64.NO_WRAP)
                    val injectCssJs = """
                        (function(){
                          try {
                            var s = document.createElement('style');
                            s.textContent = decodeURIComponent(escape(atob('$cssB64')));
                            (document.head || document.documentElement).appendChild(s);
                          } catch(e) {}
                        })();
                    """.trimIndent()
                    webView.evaluateJavascript(injectCssJs, null)
                }

                cs.jsContents.forEach { (_, jsCode) ->
                    val wrapped = """
                        (function(){
                          try {
                            ${buildChromePolyfillJs(ext.id)}
                            $jsCode
                          } catch(e) {
                            console.warn('[Ext:${ext.name}]', e && e.message ? e.message : e);
                          }
                        })();
                    """.trimIndent()
                    webView.evaluateJavascript(wrapped, null)
                }
            }
        }
    }

    fun buildPopupHtmlWithChromePolyfill(ext: BrowserExtension): String {
        var html = ext.popupHtml ?: """
            <html><body style="background:#0A101D;color:#F1F5F9;font-family:sans-serif;padding:16px;">
            <h3>${ext.name} v${ext.version}</h3>
            <p>${ext.description}</p>
            </body></html>
        """.trimIndent()

        // Inline relative <script src="..."> and <link href="..."> from archive
        ext.popupScriptFiles.forEach { (fileName, code) ->
            if (fileName.endsWith(".js", ignoreCase = true)) {
                val escapedName = Regex.escape(fileName.substringAfterLast("/"))
                val scriptTagRegex = Regex(
                    "<script[^>]+src=[\"'][^\"']*$escapedName[\"'][^>]*>\\s*</script>",
                    RegexOption.IGNORE_CASE
                )
                if (scriptTagRegex.containsMatchIn(html)) {
                    html = html.replace(scriptTagRegex, "<script>\n$code\n</script>")
                }
            }
        }

        val shimTag = "<script>\n${buildChromePolyfillJs(ext.id)}\n</script>"
        return if (html.contains("<head>", ignoreCase = true)) {
            html.replaceFirst(Regex("<head>", RegexOption.IGNORE_CASE), "<head>\n$shimTag")
        } else {
            "$shimTag\n$html"
        }
    }

    fun buildChromePolyfillJs(extId: String): String {
        val safeId = extId.replace("'", "")
        return """
            if (!window.chrome) window.chrome = {};
            if (!window.chrome.runtime) {
              window.chrome.runtime = {
                id: '$safeId',
                lastError: null,
                sendMessage: function(msg, cb) {
                  try {
                    var res = window.AndroidExtBridge ? JSON.parse(window.AndroidExtBridge.onMessage('$safeId', JSON.stringify(msg || {}))) : { ok: true };
                    if (typeof cb === 'function') cb(res);
                    return Promise.resolve(res);
                  } catch(e) {
                    if (typeof cb === 'function') cb({ ok: false, error: String(e) });
                    return Promise.resolve({ ok: false });
                  }
                },
                onMessage: { addListener: function() {}, removeListener: function() {} },
                onInstalled: { addListener: function() {} },
                onStartup: { addListener: function() {} },
                connect: function() { return { onDisconnect: { addListener: function(){} }, disconnect: function(){} }; },
                getPlatformInfo: function(cb) { if (cb) cb({ os: 'android' }); }
              };
            }
            if (!window.chrome.storage) {
              window.chrome.storage = {
                local: {
                  get: function(keys, cb) {
                    var keyJson = keys ? JSON.stringify(Array.isArray(keys) ? keys : (typeof keys === 'string' ? [keys] : Object.keys(keys))) : '';
                    var raw = window.AndroidExtBridge ? window.AndroidExtBridge.storageGet('$safeId', keyJson) : '{}';
                    var data = {};
                    try { data = JSON.parse(raw || '{}'); } catch(e) {}
                    if (typeof cb === 'function') cb(data);
                    return Promise.resolve(data);
                  },
                  set: function(items, cb) {
                    try {
                      if (window.AndroidExtBridge) window.AndroidExtBridge.storageSet('$safeId', JSON.stringify(items || {}));
                    } catch(e) {}
                    if (typeof cb === 'function') cb();
                    return Promise.resolve();
                  },
                  remove: function(keys, cb) {
                    try {
                      var arr = Array.isArray(keys) ? keys : [keys];
                      if (window.AndroidExtBridge) window.AndroidExtBridge.storageRemove('$safeId', JSON.stringify(arr));
                    } catch(e) {}
                    if (typeof cb === 'function') cb();
                    return Promise.resolve();
                  }
                },
                onChanged: { addListener: function() {} }
              };
            }
        """.trimIndent()
    }

    inner class AndroidExtensionBridge(
        private val onLog: (String) -> Unit
    ) {
        @JavascriptInterface
        fun storageGet(extId: String, keysJson: String): String {
            val keys = if (keysJson.isBlank()) null else runCatching {
                val arr = JSONArray(keysJson)
                (0 until arr.length()).map { arr.optString(it) }
            }.getOrNull()
            return storage.getExtensionStorageValues(extId, keys).toString()
        }

        @JavascriptInterface
        fun storageSet(extId: String, itemsJson: String) {
            runCatching {
                storage.setExtensionStorageValues(extId, JSONObject(itemsJson))
            }
        }

        @JavascriptInterface
        fun storageRemove(extId: String, keysJson: String) {
            runCatching {
                val arr = JSONArray(keysJson)
                val keys = (0 until arr.length()).map { arr.optString(it) }
                storage.removeExtensionStorageKeys(extId, keys)
            }
        }

        @JavascriptInterface
        fun onMessage(extId: String, msgJson: String): String {
            val obj = runCatching { JSONObject(msgJson) }.getOrNull()
            val action = obj?.optString("action").orEmpty()
            if (action == "log" && obj != null) {
                onLog("[Ext:$extId] ${obj.optString("message")}")
            }
            return JSONObject().apply { put("ok", true) }.toString()
        }

        @JavascriptInterface
        fun clearSiteCookies() {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
    }

    companion object {
        const val BUILT_IN_ID = "builtin_meta_ai_auto_task"
    }
}
