package com.example.data.storage

import android.content.Context
import com.example.data.model.AppSettings
import com.example.data.model.BrowserExtension
import com.example.data.model.DobData
import com.example.data.model.ExtensionContentScript
import com.example.data.model.GmailMode
import com.example.data.model.SavedAccount
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class AppStorageRepository(private val context: Context) {
    private val lock = Any()
    private val settingsFile = File(context.filesDir, "app_settings.json")
    private val vaultFile = File(context.filesDir, "vault_accounts.json")
    private val extensionsFile = File(context.filesDir, "extensions_store.json")
    private val extStorageFile = File(context.filesDir, "extension_kv_storage.json")

    fun loadSettings(): AppSettings = synchronized(lock) {
        if (!settingsFile.exists()) return AppSettings()
        return try {
            val obj = JSONObject(settingsFile.readText())
            val modeName = obj.optString("gmailMode", GmailMode.RANDOM_GMAIL.name)
            val mode = GmailMode.entries.firstOrNull { it.name == modeName } ?: GmailMode.RANDOM_GMAIL
            AppSettings(
                accountPassword = obj.optString("accountPassword", ""),
                selectedCountry = obj.optString("selectedCountry", "US"),
                gmailMode = mode,
                baseGmail = obj.optString("baseGmail", ""),
                customGmailPool = obj.optString("customGmailPool", ""),
                desktopUserAgent = obj.optBoolean("desktopUserAgent", false),
                autoLoop = obj.optBoolean("autoLoop", true),
                blockMedia = obj.optBoolean("blockMedia", true),
                pollTimeoutSec = obj.optInt("pollTimeoutSec", 120)
            )
        } catch (_: Exception) {
            AppSettings()
        }
    }

    fun saveSettings(settings: AppSettings) = synchronized(lock) {
        val obj = JSONObject().apply {
            put("accountPassword", settings.accountPassword)
            put("selectedCountry", settings.selectedCountry)
            put("gmailMode", settings.gmailMode.name)
            put("baseGmail", settings.baseGmail)
            put("customGmailPool", settings.customGmailPool)
            put("desktopUserAgent", settings.desktopUserAgent)
            put("autoLoop", settings.autoLoop)
            put("blockMedia", settings.blockMedia)
            put("pollTimeoutSec", settings.pollTimeoutSec)
        }
        settingsFile.writeText(obj.toString(2))
    }

    fun loadSavedAccounts(): List<SavedAccount> = synchronized(lock) {
        if (!vaultFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(vaultFile.readText())
            (0 until arr.length()).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                val dobObj = obj.optJSONObject("dob")
                SavedAccount(
                    id = obj.optString("id", idx.toString()),
                    initialGmail = obj.optString("initialGmail", ""),
                    tempEmail = obj.optString("tempEmail", obj.optString("email", "")),
                    password = obj.optString("password", ""),
                    username = obj.optString("username", ""),
                    displayName = obj.optString("displayName", ""),
                    dob = DobData(
                        month = dobObj?.optInt("month", 6) ?: 6,
                        day = dobObj?.optInt("day", 15) ?: 15,
                        year = dobObj?.optInt("year", 1999) ?: 1999
                    ),
                    phone = obj.optString("phone", ""),
                    country = obj.optString("country", "US"),
                    status = obj.optString("status", "Success"),
                    createdAt = obj.optString("createdAt", "")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveAccount(account: SavedAccount): List<SavedAccount> = synchronized(lock) {
        val current = loadSavedAccounts().toMutableList()
        val existingIdx = current.indexOfFirst { it.tempEmail == account.tempEmail && account.tempEmail.isNotBlank() }
        if (existingIdx >= 0) {
            current[existingIdx] = account
        } else {
            current.add(0, account)
        }
        persistAccounts(current)
        current
    }

    fun deleteAccount(id: String): List<SavedAccount> = synchronized(lock) {
        val filtered = loadSavedAccounts().filterNot { it.id == id }
        persistAccounts(filtered)
        filtered
    }

    fun clearAllAccounts(): List<SavedAccount> = synchronized(lock) {
        persistAccounts(emptyList())
        emptyList()
    }

    private fun persistAccounts(list: List<SavedAccount>) {
        val arr = JSONArray()
        list.forEach { acc ->
            arr.put(JSONObject().apply {
                put("id", acc.id)
                put("initialGmail", acc.initialGmail)
                put("tempEmail", acc.tempEmail)
                put("password", acc.password)
                put("username", acc.username)
                put("displayName", acc.displayName)
                put("dob", JSONObject().apply {
                    put("month", acc.dob.month)
                    put("day", acc.dob.day)
                    put("year", acc.dob.year)
                })
                put("phone", acc.phone)
                put("country", acc.country)
                put("status", acc.status)
                put("createdAt", acc.createdAt)
            })
        }
        vaultFile.writeText(arr.toString(2))
    }

    fun loadExtensions(builtInSeed: () -> BrowserExtension): List<BrowserExtension> = synchronized(lock) {
        if (!extensionsFile.exists()) {
            val builtIn = builtInSeed()
            saveExtensions(listOf(builtIn))
            return listOf(builtIn)
        }
        return try {
            val arr = JSONArray(extensionsFile.readText())
            val list = (0 until arr.length()).mapNotNull { i ->
                parseExtensionJson(arr.optJSONObject(i) ?: return@mapNotNull null)
            }.toMutableList()
            if (list.none { it.isBuiltIn }) {
                list.add(0, builtInSeed())
                saveExtensions(list)
            }
            list
        } catch (_: Exception) {
            val builtIn = builtInSeed()
            saveExtensions(listOf(builtIn))
            listOf(builtIn)
        }
    }

    fun saveExtensions(extensions: List<BrowserExtension>) = synchronized(lock) {
        val arr = JSONArray()
        extensions.forEach { ext ->
            arr.put(serializeExtensionJson(ext))
        }
        extensionsFile.writeText(arr.toString(2))
    }

    fun getExtensionStorageValues(extId: String, keys: List<String>?): JSONObject = synchronized(lock) {
        val root = loadExtStorageRoot()
        val extObj = root.optJSONObject(extId) ?: return JSONObject()
        if (keys == null) return JSONObject(extObj.toString())
        val result = JSONObject()
        keys.forEach { key ->
            if (extObj.has(key)) result.put(key, extObj.get(key))
        }
        result
    }

    fun setExtensionStorageValues(extId: String, items: JSONObject) = synchronized(lock) {
        val root = loadExtStorageRoot()
        val extObj = root.optJSONObject(extId) ?: JSONObject()
        val keys = items.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            extObj.put(k, items.get(k))
        }
        root.put(extId, extObj)
        extStorageFile.writeText(root.toString())
    }

    fun removeExtensionStorageKeys(extId: String, keys: List<String>) = synchronized(lock) {
        val root = loadExtStorageRoot()
        val extObj = root.optJSONObject(extId) ?: return
        keys.forEach { extObj.remove(it) }
        root.put(extId, extObj)
        extStorageFile.writeText(root.toString())
    }

    private fun loadExtStorageRoot(): JSONObject {
        if (!extStorageFile.exists()) return JSONObject()
        return try {
            JSONObject(extStorageFile.readText())
        } catch (_: Exception) {
            JSONObject()
        }
    }

    private fun serializeExtensionJson(ext: BrowserExtension): JSONObject {
        return JSONObject().apply {
            put("id", ext.id)
            put("name", ext.name)
            put("version", ext.version)
            put("description", ext.description)
            put("isBuiltIn", ext.isBuiltIn)
            put("isEnabled", ext.isEnabled)
            put("permissions", JSONArray(ext.permissions))
            put("hostPermissions", JSONArray(ext.hostPermissions))
            put("popupHtml", ext.popupHtml ?: JSONObject.NULL)
            put("backgroundScript", ext.backgroundScript ?: JSONObject.NULL)
            put("manifestJson", ext.manifestJson)
            put("installedAt", ext.installedAt)
            put("popupScriptFiles", JSONObject().apply {
                ext.popupScriptFiles.forEach { (k, v) -> put(k, v) }
            })
            put("contentScripts", JSONArray().apply {
                ext.contentScripts.forEach { cs ->
                    put(JSONObject().apply {
                        put("matches", JSONArray(cs.matches))
                        put("excludeMatches", JSONArray(cs.excludeMatches))
                        put("runAt", cs.runAt)
                        put("allFrames", cs.allFrames)
                        put("jsContents", JSONArray().apply {
                            cs.jsContents.forEach { (name, code) ->
                                put(JSONObject().apply {
                                    put("name", name)
                                    put("code", code)
                                })
                            }
                        })
                        put("cssContents", JSONArray().apply {
                            cs.cssContents.forEach { (name, code) ->
                                put(JSONObject().apply {
                                    put("name", name)
                                    put("code", code)
                                })
                            }
                        })
                    })
                }
            })
        }
    }

    private fun parseExtensionJson(obj: JSONObject): BrowserExtension? {
        val id = obj.optString("id")
        val name = obj.optString("name")
        if (id.isBlank() || name.isBlank()) return null

        fun JSONArray?.toStringList(): List<String> {
            if (this == null) return emptyList()
            return (0 until length()).mapNotNull { optString(it).takeIf { s -> s.isNotBlank() } }
        }

        val scriptsArr = obj.optJSONArray("contentScripts") ?: JSONArray()
        val contentScripts = (0 until scriptsArr.length()).mapNotNull { idx ->
            val csObj = scriptsArr.optJSONObject(idx) ?: return@mapNotNull null
            val jsArr = csObj.optJSONArray("jsContents") ?: JSONArray()
            val cssArr = csObj.optJSONArray("cssContents") ?: JSONArray()
            ExtensionContentScript(
                matches = csObj.optJSONArray("matches").toStringList(),
                excludeMatches = csObj.optJSONArray("excludeMatches").toStringList(),
                runAt = csObj.optString("runAt", "document_idle"),
                allFrames = csObj.optBoolean("allFrames", false),
                jsContents = (0 until jsArr.length()).mapNotNull { j ->
                    val item = jsArr.optJSONObject(j) ?: return@mapNotNull null
                    item.optString("name") to item.optString("code")
                },
                cssContents = (0 until cssArr.length()).mapNotNull { c ->
                    val item = cssArr.optJSONObject(c) ?: return@mapNotNull null
                    item.optString("name") to item.optString("code")
                }
            )
        }

        val popupScriptsObj = obj.optJSONObject("popupScriptFiles")
        val popupScripts = mutableMapOf<String, String>()
        if (popupScriptsObj != null) {
            val keys = popupScriptsObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                popupScripts[k] = popupScriptsObj.optString(k)
            }
        }

        return BrowserExtension(
            id = id,
            name = name,
            version = obj.optString("version", "1.0.0"),
            description = obj.optString("description", ""),
            isBuiltIn = obj.optBoolean("isBuiltIn", false),
            isEnabled = obj.optBoolean("isEnabled", true),
            permissions = obj.optJSONArray("permissions").toStringList(),
            hostPermissions = obj.optJSONArray("hostPermissions").toStringList(),
            contentScripts = contentScripts,
            popupHtml = if (obj.isNull("popupHtml")) null else obj.optString("popupHtml"),
            popupScriptFiles = popupScripts,
            backgroundScript = if (obj.isNull("backgroundScript")) null else obj.optString("backgroundScript"),
            manifestJson = obj.optString("manifestJson", ""),
            installedAt = obj.optLong("installedAt", System.currentTimeMillis())
        )
    }
}
