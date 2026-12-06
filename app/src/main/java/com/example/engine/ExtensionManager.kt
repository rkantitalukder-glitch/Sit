package com.example.engine

import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import com.example.data.model.BrowserExtension
import com.example.data.model.ExtensionContentScript
import com.example.data.storage.AppStorageRepository
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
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
              "description": "Opens Meta AI with Gmail first, clicks Edit number or email on OTP to switch to TempMail Plus, enters Muse AI, handles human verification & selfie, and configures 2FA.",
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
            description = "Gmail-first Meta signup -> Edit email on OTP -> TempMail -> Muse AI + Human Verification + Selfie -> 2FA.",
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
                    <p>Active Workflow: Open Meta AI &rarr; Sign up with Gmail &rarr; On OTP click "Edit number or email" &rarr; TempMail Plus &rarr; Muse AI &rarr; Human Verification / Captcha / Selfie &rarr; 2FA &amp; Vault.</p>
                    <span class="badge">Built-in Engine Active</span>
                  </div>
                </body>
                </html>
            """.trimIndent(),
            manifestJson = manifest,
            fileCount = 1,
            totalBytes = manifest.length.toLong()
        )
    }

    fun installFromUri(uri: Uri, fileNameHint: String?): Result<BrowserExtension> {
        return runCatching {
            val tmpFile = File(context.cacheDir, "ext_import_${System.currentTimeMillis()}.tmp")
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        input.copyTo(output, bufferSize = 65536)
                    }
                } ?: throw IllegalStateException("Unable to read selected file")

                val lowerName = (fileNameHint ?: uri.lastPathSegment ?: "extension.zip").lowercase()
                val header = ByteArray(16)
                val headerLen = FileInputStream(tmpFile).use { it.read(header) }

                when {
                    lowerName.endsWith(".js") && !isZipOrCrxHeader(header, headerLen) -> {
                        val code = tmpFile.readText(StandardCharsets.UTF_8)
                        parseUserScript(code, fileNameHint)
                    }
                    lowerName.endsWith(".crx") || lowerName.endsWith(".zip") || isZipOrCrxHeader(header, headerLen) -> {
                        installZipOrCrxFromFile(tmpFile, fileNameHint)
                    }
                    else -> {
                        val code = tmpFile.readText(StandardCharsets.UTF_8)
                        if (code.trimStart().startsWith("{") && code.contains("manifest_version")) {
                            throw IllegalArgumentException("Please select a .zip, .crx, or .js extension package")
                        }
                        parseUserScript(code, fileNameHint)
                    }
                }
            } finally {
                runCatching { tmpFile.delete() }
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
            manifestJson = manifest,
            fileCount = 2,
            totalBytes = jsCode.length.toLong() + manifest.length.toLong()
        )
    }

    private fun isZipOrCrxHeader(header: ByteArray, len: Int): Boolean {
        if (len < 4) return false
        val isCrx = header[0] == 'C'.code.toByte() && header[1] == 'r'.code.toByte() &&
            header[2] == '2'.code.toByte() && header[3] == '4'.code.toByte()
        val isZip = header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()
        return isCrx || isZip
    }

    private fun findZipStartOffsetInFile(file: File): Long {
        val scanLimit = minOf(file.length(), 131072L).toInt()
        val buf = ByteArray(scanLimit)
        FileInputStream(file).use { fis ->
            var offset = 0
            while (offset < scanLimit) {
                val r = fis.read(buf, offset, scanLimit - offset)
                if (r <= 0) break
                offset += r
            }
        }
        for (i in 0 until buf.size - 3) {
            if (buf[i] == 0x50.toByte() &&
                buf[i + 1] == 0x4B.toByte() &&
                buf[i + 2] == 0x03.toByte() &&
                buf[i + 3] == 0x04.toByte()
            ) {
                return i.toLong()
            }
        }
        return -1L
    }

    private fun installZipOrCrxFromFile(archiveFile: File, fileNameHint: String?): BrowserExtension {
        val zipStart = findZipStartOffsetInFile(archiveFile)
        if (zipStart < 0L) {
            throw IllegalArgumentException("Invalid .zip or .crx archive (ZIP header not found)")
        }

        val extId = "ext_${UUID.randomUUID().toString().take(8)}"
        val stagingDir = storage.getExtensionDir("${extId}_stage")
        val targetDir = storage.getExtensionDir(extId)
        if (stagingDir.exists()) stagingDir.deleteRecursively()
        if (targetDir.exists()) targetDir.deleteRecursively()
        stagingDir.mkdirs()

        try {
            val stagingCanonical = stagingDir.canonicalPath
            FileInputStream(archiveFile).use { fis ->
                var remaining = zipStart
                while (remaining > 0) {
                    val skipped = fis.skip(remaining)
                    if (skipped <= 0) {
                        if (fis.read() == -1) break
                        remaining--
                    } else {
                        remaining -= skipped
                    }
                }
                ZipInputStream(fis).use { zis ->
                    val buffer = ByteArray(32768)
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            val norm = entry.name.replace("\\", "/").trimStart('/')
                            if (norm.isNotBlank() && !norm.startsWith("__MACOSX/")) {
                                val outFile = File(stagingDir, norm)
                                val outCanonical = outFile.canonicalPath
                                if (outCanonical.startsWith(stagingCanonical + File.separator) || outCanonical == stagingCanonical) {
                                    outFile.parentFile?.mkdirs()
                                    FileOutputStream(outFile).use { fos ->
                                        while (true) {
                                            val read = zis.read(buffer)
                                            if (read <= 0) break
                                            fos.write(buffer, 0, read)
                                        }
                                    }
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }

            val manifestFile = findManifestFile(stagingDir)
                ?: throw IllegalArgumentException("Archive does not contain manifest.json")
            val manifestRoot = manifestFile.parentFile ?: stagingDir
            if (manifestRoot.canonicalPath == stagingDir.canonicalPath) {
                stagingDir.renameTo(targetDir)
            } else {
                targetDir.mkdirs()
                manifestRoot.copyRecursively(targetDir, overwrite = true)
                stagingDir.deleteRecursively()
            }
        } catch (e: Exception) {
            stagingDir.deleteRecursively()
            targetDir.deleteRecursively()
            throw e
        }

        val finalManifestFile = File(targetDir, "manifest.json")
        val manifestText = finalManifestFile.readText(StandardCharsets.UTF_8)
        val manifestObj = JSONObject(manifestText)
        val defaultLocale = manifestObj.optString("default_locale", "en").ifBlank { "en" }

        val rawName = manifestObj.optString("name").ifBlank {
            fileNameHint?.substringBeforeLast(".") ?: "Imported Extension"
        }
        val extName = resolveI18nText(rawName, targetDir, defaultLocale)
        val version = manifestObj.optString("version", "1.0.0")
        val rawDesc = manifestObj.optString("description", "Imported browser extension")
        val description = resolveI18nText(rawDesc, targetDir, defaultLocale)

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

            val jsFiles = csObj.optJSONArray("js").toStrList()
                .mapNotNull { resolveRelativeFilePath(targetDir, it) }
            val cssFiles = csObj.optJSONArray("css").toStrList()
                .mapNotNull { resolveRelativeFilePath(targetDir, it) }

            contentScripts.add(
                ExtensionContentScript(
                    matches = matches,
                    excludeMatches = excludeMatches,
                    jsFiles = jsFiles,
                    cssFiles = cssFiles,
                    runAt = runAt,
                    allFrames = allFrames
                )
            )
        }

        val popupRaw = manifestObj.optJSONObject("action")?.optString("default_popup")
            ?.takeIf { it.isNotBlank() }
            ?: manifestObj.optJSONObject("browser_action")?.optString("default_popup")
                ?.takeIf { it.isNotBlank() }
            ?: manifestObj.optJSONObject("page_action")?.optString("default_popup")
                ?.takeIf { it.isNotBlank() }
        val popupPath = popupRaw?.let { resolveRelativeFilePath(targetDir, it) }

        val iconPath = resolveBestIconPath(manifestObj, targetDir)

        val bgRaw = manifestObj.optJSONObject("background")?.optString("service_worker")
            ?.takeIf { it.isNotBlank() }
            ?: manifestObj.optJSONObject("background")?.optJSONArray("scripts")?.optString(0)
                ?.takeIf { it.isNotBlank() }
        val backgroundPath = bgRaw?.let { resolveRelativeFilePath(targetDir, it) }

        val stats = computeDirStats(targetDir)

        return BrowserExtension(
            id = extId,
            name = extName,
            version = version,
            description = description,
            isBuiltIn = false,
            isEnabled = true,
            permissions = permissions,
            hostPermissions = hostPerms,
            contentScripts = contentScripts,
            popupPath = popupPath,
            iconPath = iconPath,
            backgroundPath = backgroundPath,
            manifestJson = manifestText,
            fileCount = stats.first,
            totalBytes = stats.second,
            defaultLocale = defaultLocale,
            installDirName = extId
        )
    }

    private fun findManifestFile(dir: File): File? {
        val rootManifest = File(dir, "manifest.json")
        if (rootManifest.isFile) return rootManifest
        return dir.walkTopDown()
            .filter { it.isFile && it.name.equals("manifest.json", ignoreCase = true) }
            .minByOrNull { it.absolutePath.length }
    }

    private fun resolveRelativeFilePath(rootDir: File, relPath: String): String? {
        val clean = relPath.trim().trimStart('/', '.').trimStart('/')
        if (clean.isBlank()) return null
        val exact = File(rootDir, clean)
        if (exact.isFile) return clean
        val rootCanon = rootDir.canonicalPath
        val match = rootDir.walkTopDown()
            .filter { it.isFile }
            .firstOrNull { f ->
                val rel = f.canonicalPath.removePrefix(rootCanon + File.separator).replace("\\", "/")
                rel.equals(clean, ignoreCase = true)
            }
        return match?.canonicalPath?.removePrefix(rootCanon + File.separator)?.replace("\\", "/")
    }

    private fun resolveBestIconPath(manifestObj: JSONObject, rootDir: File): String? {
        val candidates = mutableListOf<String>()
        val iconsObj = manifestObj.optJSONObject("icons")
            ?: manifestObj.optJSONObject("action")?.optJSONObject("default_icon")
            ?: manifestObj.optJSONObject("browser_action")?.optJSONObject("default_icon")
        if (iconsObj != null) {
            listOf("128", "96", "64", "48", "32", "16").forEach { sizeKey ->
                val p = iconsObj.optString(sizeKey)
                if (p.isNotBlank()) candidates.add(p)
            }
            val keys = iconsObj.keys()
            while (keys.hasNext()) {
                val p = iconsObj.optString(keys.next())
                if (p.isNotBlank()) candidates.add(p)
            }
        }
        val strIcon = manifestObj.optJSONObject("action")?.optString("default_icon")
            ?.takeIf { it.isNotBlank() && !it.startsWith("{") }
        if (strIcon != null) candidates.add(strIcon)

        for (c in candidates) {
            val resolved = resolveRelativeFilePath(rootDir, c)
            if (resolved != null) return resolved
        }
        // Fallback: pick first PNG/JPG/WebP icon image inside extension dir
        val rootCanon = rootDir.canonicalPath
        val imgFile = rootDir.walkTopDown()
            .filter { f ->
                f.isFile && f.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp")
            }
            .sortedByDescending { it.name.contains("icon", ignoreCase = true) || it.name.contains("128") }
            .firstOrNull()
        return imgFile?.canonicalPath?.removePrefix(rootCanon + File.separator)?.replace("\\", "/")
    }

    private fun computeDirStats(rootDir: File): Pair<Int, Long> {
        var count = 0
        var bytes = 0L
        rootDir.walkTopDown().forEach { f ->
            if (f.isFile) {
                count++
                bytes += f.length()
            }
        }
        return count to bytes
    }

    private fun resolveI18nText(raw: String, rootDir: File, defaultLocale: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("__MSG_") || !trimmed.endsWith("__")) return trimmed
        val key = trimmed.removePrefix("__MSG_").removeSuffix("__")
        val messages = loadLocaleMessages(rootDir, defaultLocale)
        val entry = messages?.optJSONObject(key) ?: return trimmed
        return entry.optString("message").ifBlank { trimmed }
    }

    private fun loadLocaleMessages(rootDir: File, defaultLocale: String): JSONObject? {
        val candidates = listOf(
            File(rootDir, "_locales/$defaultLocale/messages.json"),
            File(rootDir, "_locales/en/messages.json"),
            File(rootDir, "_locales/en_US/messages.json")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: File(rootDir, "_locales").takeIf { it.isDirectory }
                ?.walkTopDown()
                ?.firstOrNull { it.isFile && it.name == "messages.json" }
            ?: return null
        return runCatching { JSONObject(file.readText(StandardCharsets.UTF_8)) }.getOrNull()
    }

    fun getExtensionIconFile(ext: BrowserExtension): File? {
        if (ext.installDirName.isBlank() || ext.iconPath.isNullOrBlank()) return null
        val f = File(storage.getExtensionDir(ext.installDirName), ext.iconPath)
        return f.takeIf { it.isFile }
    }

    fun listExtensionFiles(ext: BrowserExtension): List<Pair<String, Long>> {
        if (ext.installDirName.isBlank()) {
            val inline = mutableListOf<Pair<String, Long>>()
            if (ext.manifestJson.isNotBlank()) inline.add("manifest.json" to ext.manifestJson.length.toLong())
            ext.contentScripts.forEach { cs ->
                cs.jsContents.forEach { (name, code) -> inline.add(name to code.length.toLong()) }
                cs.cssContents.forEach { (name, code) -> inline.add(name to code.length.toLong()) }
            }
            return inline
        }
        val dir = storage.getExtensionDir(ext.installDirName)
        if (!dir.isDirectory) return emptyList()
        val canon = dir.canonicalPath
        return dir.walkTopDown()
            .filter { it.isFile }
            .map { f ->
                val rel = f.canonicalPath.removePrefix(canon + File.separator).replace("\\", "/")
                rel to f.length()
            }
            .sortedBy { it.first }
            .toList()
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
            ),
            fileCount = 1,
            totalBytes = code.length.toLong()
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

    private fun readContentScriptJs(ext: BrowserExtension, cs: ExtensionContentScript): List<Pair<String, String>> {
        if (cs.jsContents.isNotEmpty()) return cs.jsContents
        if (ext.installDirName.isBlank() || cs.jsFiles.isEmpty()) return emptyList()
        val rootDir = storage.getExtensionDir(ext.installDirName)
        return cs.jsFiles.mapNotNull { rel ->
            val f = File(rootDir, rel)
            if (f.isFile) rel to f.readText(StandardCharsets.UTF_8) else null
        }
    }

    private fun readContentScriptCss(ext: BrowserExtension, cs: ExtensionContentScript): List<Pair<String, String>> {
        if (cs.cssContents.isNotEmpty()) return cs.cssContents
        if (ext.installDirName.isBlank() || cs.cssFiles.isEmpty()) return emptyList()
        val rootDir = storage.getExtensionDir(ext.installDirName)
        return cs.cssFiles.mapNotNull { rel ->
            val f = File(rootDir, rel)
            if (f.isFile) rel to f.readText(StandardCharsets.UTF_8) else null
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
            val localeJson = loadLocaleJsonForExt(ext)
            ext.contentScripts.forEach { cs ->
                val normalizedRunAt = if (cs.runAt == "document_start") "document_start" else "document_idle"
                if (normalizedRunAt != phase) return@forEach

                val isExcluded = cs.excludeMatches.any { matchesUrl(it, url) }
                if (isExcluded) return@forEach

                val isMatched = cs.matches.any { matchesUrl(it, url) }
                if (!isMatched) return@forEach

                readContentScriptCss(ext, cs).forEach { (_, css) ->
                    val cssB64 = android.util.Base64.encodeToString(css.toByteArray(StandardCharsets.UTF_8), android.util.Base64.NO_WRAP)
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

                readContentScriptJs(ext, cs).forEach { (_, jsCode) ->
                    val wrapped = """
                        (function(){
                          try {
                            ${buildChromePolyfillJs(ext.id, localeJson)}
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

    fun getPopupEntryUrl(ext: BrowserExtension): String? {
        return when {
            ext.installDirName.isNotBlank() && !ext.popupPath.isNullOrBlank() ->
                "https://$LOCAL_EXT_HOST_PREFIX${ext.id}/${ext.popupPath.trimStart('/')}"
            !ext.popupHtml.isNullOrBlank() ->
                "https://$LOCAL_EXT_HOST_PREFIX${ext.id}/__inline_popup.html"
            else -> null
        }
    }

    fun shouldInterceptExtensionRequest(
        request: WebResourceRequest,
        extensions: List<BrowserExtension>
    ): WebResourceResponse? {
        val url = request.url.toString()
        val host = request.url.host.orEmpty()

        // 1. Serve local extension files via https://ext-local.<extId>/<path>
        if (host.startsWith(LOCAL_EXT_HOST_PREFIX)) {
            val extId = host.removePrefix(LOCAL_EXT_HOST_PREFIX)
            val ext = extensions.firstOrNull { it.id == extId } ?: return null
            val relPath = (request.url.path ?: "/").trimStart('/').ifBlank {
                ext.popupPath ?: "__inline_popup.html"
            }

            if (relPath == "__inline_popup.html" && !ext.popupHtml.isNullOrBlank()) {
                val htmlWithShim = injectShimIntoHtml(ext.popupHtml, buildChromePolyfillJs(ext.id, loadLocaleJsonForExt(ext)))
                return WebResourceResponse(
                    "text/html",
                    "utf-8",
                    200,
                    "OK",
                    corsHeaders(),
                    ByteArrayInputStream(htmlWithShim.toByteArray(StandardCharsets.UTF_8))
                )
            }

            if (ext.installDirName.isBlank()) return null
            val rootDir = storage.getExtensionDir(ext.installDirName)
            val rootCanon = rootDir.canonicalPath
            val file = File(rootDir, relPath)
            if (!file.canonicalPath.startsWith(rootCanon + File.separator) && file.canonicalPath != rootCanon) {
                return null
            }
            if (!file.isFile) {
                return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", corsHeaders(), ByteArrayInputStream(ByteArray(0)))
            }

            val mime = guessMimeType(relPath)
            return if (mime == "text/html") {
                val rawHtml = file.readText(StandardCharsets.UTF_8)
                val htmlWithShim = injectShimIntoHtml(rawHtml, buildChromePolyfillJs(ext.id, loadLocaleJsonForExt(ext)))
                WebResourceResponse(
                    "text/html",
                    "utf-8",
                    200,
                    "OK",
                    corsHeaders(),
                    ByteArrayInputStream(htmlWithShim.toByteArray(StandardCharsets.UTF_8))
                )
            } else {
                val encoding = if (mime.startsWith("text/") || mime.contains("javascript") || mime.contains("json") || mime.contains("svg")) "utf-8" else null
                WebResourceResponse(
                    mime,
                    encoding,
                    200,
                    "OK",
                    corsHeaders(),
                    FileInputStream(file)
                )
            }
        }

        // 2. Intercept cross-origin iframe HTML documents (e.g. Google reCAPTCHA / hCaptcha frames)
        // so content scripts with all_frames=true execute inside iframes just like Lemur/Chrome!
        if (!request.isForMainFrame && request.method.equals("GET", ignoreCase = true) &&
            (url.startsWith("https://") || url.startsWith("http://"))
        ) {
            val dest = request.requestHeaders["Sec-Fetch-Dest"]?.lowercase().orEmpty()
            val accept = request.requestHeaders["Accept"]?.lowercase().orEmpty()
            val looksLikeIframeDoc = dest == "iframe" || accept.contains("text/html")
            if (!looksLikeIframeDoc) return null

            val matchingAllFrames = extensions.filter { it.isEnabled }.mapNotNull { ext ->
                val matchedRules = ext.contentScripts.filter { cs ->
                    cs.allFrames &&
                        !cs.excludeMatches.any { matchesUrl(it, url) } &&
                        cs.matches.any { matchesUrl(it, url) }
                }
                if (matchedRules.isEmpty()) null else ext to matchedRules
            }
            if (matchingAllFrames.isEmpty()) return null

            return fetchAndInjectIframeScripts(url, request, matchingAllFrames)
        }

        return null
    }

    private fun fetchAndInjectIframeScripts(
        url: String,
        request: WebResourceRequest,
        matchingAllFrames: List<Pair<BrowserExtension, List<ExtensionContentScript>>>
    ): WebResourceResponse? {
        return runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 6000
                readTimeout = 8000
                requestMethod = "GET"
                request.requestHeaders.forEach { (k, v) ->
                    if (!k.equals("Accept-Encoding", ignoreCase = true) && !k.equals("Host", ignoreCase = true)) {
                        setRequestProperty(k, v)
                    }
                }
                val cookie = CookieManager.getInstance().getCookie(url)
                if (!cookie.isNullOrBlank()) {
                    setRequestProperty("Cookie", cookie)
                }
            }
            val code = conn.responseCode
            val contentType = conn.contentType?.lowercase().orEmpty()
            if (code !in 200..299 || !contentType.contains("text/html")) {
                conn.disconnect()
                return null
            }

            conn.headerFields["Set-Cookie"]?.forEach { setCookie ->
                CookieManager.getInstance().setCookie(url, setCookie)
            }

            val html = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            conn.disconnect()

            val startScripts = StringBuilder()
            val idleScripts = StringBuilder()

            matchingAllFrames.forEach { (ext, rules) ->
                val localeJson = loadLocaleJsonForExt(ext)
                val shim = buildChromePolyfillJs(ext.id, localeJson)
                rules.forEach { cs ->
                    val cssTags = readContentScriptCss(ext, cs).joinToString("\n") { (_, css) ->
                        "<style>${css.replace("</style>", "<\\/style>", ignoreCase = true)}</style>"
                    }
                    val jsCode = readContentScriptJs(ext, cs).joinToString("\n") { (_, codePart) ->
                        "(function(){\ntry{\n$shim\n$codePart\n}catch(e){console.warn('[Ext:${ext.name}]',e);}\n})();"
                    }
                    val scriptTag = if (jsCode.isNotBlank()) {
                        "<script>\n${jsCode.replace("</script>", "<\\/script>", ignoreCase = true)}\n</script>"
                    } else ""
                    if (cs.runAt == "document_start") {
                        startScripts.append(cssTags).append("\n").append(scriptTag).append("\n")
                    } else {
                        idleScripts.append(cssTags).append("\n").append(scriptTag).append("\n")
                    }
                }
            }

            var modified = html
            if (startScripts.isNotEmpty()) {
                modified = injectShimIntoHtml(modified, startScripts.toString(), rawScriptTags = true)
            }
            if (idleScripts.isNotEmpty()) {
                val endBlock = idleScripts.toString()
                modified = when {
                    modified.contains("</body>", ignoreCase = true) ->
                        modified.replaceFirst(Regex("</body>", RegexOption.IGNORE_CASE), "$endBlock\n</body>")
                    modified.contains("</html>", ignoreCase = true) ->
                        modified.replaceFirst(Regex("</html>", RegexOption.IGNORE_CASE), "$endBlock\n</html>")
                    else -> "$modified\n$endBlock"
                }
            }

            val respHeaders = mutableMapOf(
                "Access-Control-Allow-Origin" to "*",
                "Cache-Control" to "no-store"
            )
            WebResourceResponse(
                "text/html",
                "utf-8",
                200,
                "OK",
                respHeaders,
                ByteArrayInputStream(modified.toByteArray(StandardCharsets.UTF_8))
            )
        }.getOrNull()
    }

    private fun injectShimIntoHtml(html: String, scriptOrBlock: String, rawScriptTags: Boolean = false): String {
        val block = if (rawScriptTags) scriptOrBlock else "<script>\n$scriptOrBlock\n</script>"
        val headMatch = Regex("<head[^>]*>", RegexOption.IGNORE_CASE).find(html)
        if (headMatch != null) {
            return html.replaceRange(headMatch.range, "${headMatch.value}\n$block")
        }
        val htmlMatch = Regex("<html[^>]*>", RegexOption.IGNORE_CASE).find(html)
        if (htmlMatch != null) {
            return html.replaceRange(htmlMatch.range, "${htmlMatch.value}\n<head>$block</head>")
        }
        return "$block\n$html"
    }

    private fun corsHeaders(): Map<String, String> = mapOf(
        "Access-Control-Allow-Origin" to "*",
        "Access-Control-Allow-Methods" to "GET, POST, OPTIONS",
        "Access-Control-Allow-Headers" to "*"
    )

    private fun guessMimeType(path: String): String {
        val lower = path.lowercase()
        return when {
            lower.endsWith(".html") || lower.endsWith(".htm") -> "text/html"
            lower.endsWith(".js") || lower.endsWith(".mjs") -> "application/javascript"
            lower.endsWith(".css") -> "text/css"
            lower.endsWith(".json") -> "application/json"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".gif") -> "image/gif"
            lower.endsWith(".svg") -> "image/svg+xml"
            lower.endsWith(".wasm") -> "application/wasm"
            lower.endsWith(".woff2") -> "font/woff2"
            lower.endsWith(".woff") -> "font/woff"
            lower.endsWith(".ttf") -> "font/ttf"
            else -> "application/octet-stream"
        }
    }

    private fun loadLocaleJsonForExt(ext: BrowserExtension): String {
        if (ext.installDirName.isBlank()) return "{}"
        val dir = storage.getExtensionDir(ext.installDirName)
        return loadLocaleMessages(dir, ext.defaultLocale)?.toString() ?: "{}"
    }

    fun buildStorageChangedDispatchJs(extId: String, changesJson: String): String {
        val safeId = extId.replace("'", "")
        return """
            (function(){
              try {
                if (typeof window.__dispatchChromeStorageChanged === 'function') {
                  window.__dispatchChromeStorageChanged('$safeId', $changesJson);
                }
              } catch(e) {}
            })();
        """.trimIndent()
    }

    fun buildChromePolyfillJs(extId: String, localeMessagesJson: String = "{}"): String {
        val safeId = extId.replace("'", "")
        val safeLocale = localeMessagesJson.ifBlank { "{}" }
        return """
            if (!window.chrome) window.chrome = {};
            if (!window.__chromeStorageListeners) window.__chromeStorageListeners = {};
            if (!window.__dispatchChromeStorageChanged) {
              window.__dispatchChromeStorageChanged = function(targetExtId, changes) {
                var list = window.__chromeStorageListeners[targetExtId] || [];
                for (var i = 0; i < list.length; i++) {
                  try { list[i](changes, 'local'); } catch(e) {}
                }
                var globalList = window.__chromeStorageListeners['*'] || [];
                for (var j = 0; j < globalList.length; j++) {
                  try { globalList[j](changes, 'local'); } catch(e) {}
                }
              };
            }
            if (!window.__extLocaleCache) window.__extLocaleCache = {};
            window.__extLocaleCache['$safeId'] = $safeLocale;

            window.chrome.runtime = {
              id: '$safeId',
              lastError: null,
              getURL: function(path) {
                var clean = String(path || '').replace(/^\/+/, '');
                return 'https://${LOCAL_EXT_HOST_PREFIX}$safeId/' + clean;
              },
              getManifest: function() {
                try {
                  var raw = window.AndroidExtBridge ? window.AndroidExtBridge.getManifest('$safeId') : '{}';
                  return JSON.parse(raw || '{}');
                } catch(e) { return {}; }
              },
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
              connect: function() { return { onDisconnect: { addListener: function(){} }, onMessage: { addListener: function(){} }, postMessage: function(){}, disconnect: function(){} }; },
              getPlatformInfo: function(cb) { if (cb) cb({ os: 'android' }); }
            };

            window.chrome.i18n = {
              getMessage: function(key, subs) {
                try {
                  var msgs = window.__extLocaleCache['$safeId'] || {};
                  var entry = msgs[key];
                  if (entry && entry.message) return entry.message;
                } catch(e) {}
                return key || '';
              },
              getUILanguage: function() { return navigator.language || 'en'; }
            };

            (function(){
              function makeArea() {
                return {
                  get: function(keys, cb) {
                    var defaults = null;
                    var keyJson = '';
                    if (keys === null || keys === undefined) {
                      keyJson = '';
                    } else if (typeof keys === 'string') {
                      keyJson = JSON.stringify([keys]);
                    } else if (Array.isArray(keys)) {
                      keyJson = JSON.stringify(keys);
                    } else if (typeof keys === 'object') {
                      defaults = keys;
                      keyJson = JSON.stringify(Object.keys(keys));
                    }
                    var raw = window.AndroidExtBridge ? window.AndroidExtBridge.storageGet('$safeId', keyJson) : '{}';
                    var data = {};
                    try { data = JSON.parse(raw || '{}'); } catch(e) {}
                    if (defaults) {
                      var merged = Object.assign({}, defaults, data);
                      data = merged;
                    }
                    if (typeof cb === 'function') cb(data);
                    return Promise.resolve(data);
                  },
                  set: function(items, cb) {
                    try {
                      if (window.AndroidExtBridge) window.AndroidExtBridge.storageSet('$safeId', JSON.stringify(items || {}));
                      if (typeof window.__dispatchChromeStorageChanged === 'function' && items && typeof items === 'object') {
                        var ch = {};
                        Object.keys(items).forEach(function(k){ ch[k] = { newValue: items[k] }; });
                        setTimeout(function(){ window.__dispatchChromeStorageChanged('$safeId', ch); }, 0);
                      }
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
                  },
                  clear: function(cb) {
                    if (typeof cb === 'function') cb();
                    return Promise.resolve();
                  }
                };
              }
              window.chrome.storage = {
                local: makeArea(),
                sync: makeArea(),
                session: makeArea(),
                onChanged: {
                  addListener: function(fn) {
                    if (typeof fn !== 'function') return;
                    if (!window.__chromeStorageListeners['$safeId']) window.__chromeStorageListeners['$safeId'] = [];
                    window.__chromeStorageListeners['$safeId'].push(fn);
                  },
                  removeListener: function(fn) {
                    var list = window.__chromeStorageListeners['$safeId'] || [];
                    window.__chromeStorageListeners['$safeId'] = list.filter(function(f){ return f !== fn; });
                  }
                }
              };
            })();

            window.chrome.tabs = {
              query: function(q, cb) {
                var arr = [{ id: 1, active: true, url: location.href, title: document.title }];
                if (typeof cb === 'function') cb(arr);
                return Promise.resolve(arr);
              },
              sendMessage: function(tabId, msg, cb) {
                if (typeof cb === 'function') cb({ ok: true });
                return Promise.resolve({ ok: true });
              }
            };
        """.trimIndent()
    }

    inner class AndroidExtensionBridge(
        private val onLog: (String) -> Unit,
        private val onStorageChanged: (extId: String, changesJson: String) -> Unit = { _, _ -> },
        private val manifestProvider: (extId: String) -> String = { "{}" }
    ) {
        @JavascriptInterface
        fun getManifest(extId: String): String = manifestProvider(extId)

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
                val items = JSONObject(itemsJson)
                val oldValues = storage.getExtensionStorageValues(extId, null)
                storage.setExtensionStorageValues(extId, items)
                val changes = JSONObject()
                val keys = items.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val changeEntry = JSONObject().apply {
                        if (oldValues.has(k)) put("oldValue", oldValues.get(k))
                        put("newValue", items.get(k))
                    }
                    changes.put(k, changeEntry)
                }
                onStorageChanged(extId, changes.toString())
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
        fun fetchBase64(targetUrl: String): String {
            return runCatching {
                val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                }
                val mime = conn.contentType ?: "application/octet-stream"
                val bytes = conn.inputStream.use { it.readBytes() }
                conn.disconnect()
                val b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                "data:$mime;base64,$b64"
            }.getOrDefault("")
        }

        @JavascriptInterface
        fun clearSiteCookies() {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
    }

    companion object {
        const val BUILT_IN_ID = "builtin_meta_ai_auto_task"
        const val LOCAL_EXT_HOST_PREFIX = "ext-local."
    }
}
