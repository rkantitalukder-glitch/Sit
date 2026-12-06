package com.example.ui

import android.app.Application
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.AppSettings
import com.example.data.model.AppTab
import com.example.data.model.BrowserExtension
import com.example.data.model.GmailMode
import com.example.data.model.LogEntry
import com.example.data.model.LogLevel
import com.example.data.model.RunnerStatus
import com.example.data.model.SavedAccount
import com.example.data.storage.AppStorageRepository
import com.example.data.tempmail.TempMailClient
import com.example.engine.ExtensionManager
import com.example.engine.MetaAutomationEngine
import com.example.engine.WebViewAutomationBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class MainUiState(
    val activeTab: AppTab = AppTab.RUNNER,
    val status: RunnerStatus = RunnerStatus.IDLE,
    val currentStep: String = "idle",
    val currentUrl: String = "about:blank",
    val doneCount: Int = 0,
    val settings: AppSettings = AppSettings(),
    val logs: List<LogEntry> = emptyList(),
    val savedAccounts: List<SavedAccount> = emptyList(),
    val extensions: List<BrowserExtension> = emptyList(),
    val isControlsExpanded: Boolean = true,
    val isLogsExpanded: Boolean = true,
    val showLiveBrowser: Boolean = false,
    val statusBannerMessage: String? = null,
    val selfieVersion: Int = 0
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val storage = AppStorageRepository(application)
    val extensionManager = ExtensionManager(application, storage)
    val webViewBridge = WebViewAutomationBridge()
    private val tempMailClient = TempMailClient()

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var logCounter = 0L

    private val engine = MetaAutomationEngine(
        bridge = webViewBridge,
        tempMailClient = tempMailClient,
        storage = storage,
        onProgress = { progress ->
            _uiState.update { state ->
                state.copy(
                    status = progress.status,
                    currentStep = progress.stepName,
                    currentUrl = progress.currentUrl,
                    doneCount = progress.doneCount,
                    showLiveBrowser = progress.status == RunnerStatus.RUNNING ||
                        (progress.currentUrl != "about:blank" && progress.currentUrl.isNotBlank())
                )
            }
        },
        onLog = { message, level -> appendLog(message, level) },
        onAccountSaved = { updatedAccounts ->
            _uiState.update { it.copy(savedAccounts = updatedAccounts) }
        }
    )

    val extensionBridge = extensionManager.AndroidExtensionBridge(
        onLog = { extLog -> appendLog(extLog, LogLevel.INFO) },
        onStorageChanged = { extId, changesJson ->
            webViewBridge.runOnMain {
                webViewBridge.webView?.evaluateJavascript(
                    extensionManager.buildStorageChangedDispatchJs(extId, changesJson),
                    null
                )
            }
        },
        manifestProvider = { extId ->
            _uiState.value.extensions.firstOrNull { it.id == extId }?.manifestJson ?: "{}"
        }
    )

    init {
        runCatching { storage.ensureSelfieUploadFile() }
        val loadedSettings = storage.loadSettings()
        val loadedAccounts = storage.loadSavedAccounts()
        val loadedExtensions = storage.loadExtensions { extensionManager.buildBuiltInExtension() }
        _uiState.update {
            it.copy(
                settings = loadedSettings,
                savedAccounts = loadedAccounts,
                extensions = loadedExtensions
            )
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun toggleControlsExpanded() {
        _uiState.update { it.copy(isControlsExpanded = !it.isControlsExpanded) }
    }

    fun toggleLogsExpanded() {
        _uiState.update { it.copy(isLogsExpanded = !it.isLogsExpanded) }
    }

    fun updatePassword(password: String) {
        val updated = _uiState.value.settings.copy(accountPassword = password)
        storage.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun selectCountry(code: String) {
        val updated = _uiState.value.settings.copy(selectedCountry = code)
        storage.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_uiState.value.settings)
        storage.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun updateGmailMode(mode: GmailMode) {
        updateSettings { it.copy(gmailMode = mode) }
    }

    fun startAutomation() {
        val settings = _uiState.value.settings
        if (settings.accountPassword.length < 6) {
            appendLog("Enter an Account Password (min 6 chars) before starting.", LogLevel.ERROR)
            _uiState.update { it.copy(statusBannerMessage = "Password must be at least 6 characters") }
            return
        }
        _uiState.update { it.copy(showLiveBrowser = true, statusBannerMessage = null) }
        engine.start(viewModelScope) { _uiState.value.settings }
    }

    fun stopAutomation() {
        engine.stop()
    }

    fun wipeBrowser() {
        viewModelScope.launch {
            engine.wipeNow()
            _uiState.update {
                it.copy(
                    currentUrl = "about:blank",
                    showLiveBrowser = false
                )
            }
        }
    }

    fun openUrlInBrowser(url: String) {
        val target = if (url.startsWith("http://") || url.startsWith("https://")) url else "https://$url"
        viewModelScope.launch {
            _uiState.update { it.copy(activeTab = AppTab.RUNNER, showLiveBrowser = true, currentUrl = target) }
            webViewBridge.loadUrl(target)
        }
    }

    fun onWebPageStarted(webView: WebView, url: String) {
        webViewBridge.isPageLoaded = false
        webViewBridge.currentUrl = url
        _uiState.update {
            it.copy(
                currentUrl = url,
                showLiveBrowser = url != "about:blank"
            )
        }
        extensionManager.injectExtensionsIntoWebView(
            webView = webView,
            url = url,
            extensions = _uiState.value.extensions,
            phase = "document_start"
        )
    }

    fun onWebPageFinished(webView: WebView, url: String) {
        webViewBridge.isPageLoaded = true
        webViewBridge.currentUrl = url
        _uiState.update {
            it.copy(
                currentUrl = url,
                showLiveBrowser = url != "about:blank"
            )
        }
        extensionManager.injectExtensionsIntoWebView(
            webView = webView,
            url = url,
            extensions = _uiState.value.extensions,
            phase = "document_idle"
        )
    }

    fun installExtensionFromUri(uri: Uri, fileNameHint: String?) {
        val result = extensionManager.installFromUri(uri, fileNameHint)
        result.onSuccess { ext ->
            val updated = listOf(ext) + _uiState.value.extensions
            storage.saveExtensions(updated)
            _uiState.update {
                it.copy(
                    extensions = updated,
                    statusBannerMessage = "Installed extension: ${ext.name} v${ext.version}"
                )
            }
            appendLog("Installed extension '${ext.name}' v${ext.version}", LogLevel.SUCCESS)
        }.onFailure { err ->
            val msg = err.message ?: "Failed to import extension"
            _uiState.update { it.copy(statusBannerMessage = msg) }
            appendLog("Extension import failed: $msg", LogLevel.ERROR)
        }
    }

    fun addInlineScriptExtension(name: String, matchPattern: String, jsCode: String) {
        val ext = extensionManager.createInlineScriptExtension(name, matchPattern, jsCode)
        val updated = _uiState.value.extensions + ext
        storage.saveExtensions(updated)
        _uiState.update {
            it.copy(
                extensions = updated,
                statusBannerMessage = "Added script extension: ${ext.name}"
            )
        }
        appendLog("Added custom extension '${ext.name}' (${matchPattern})", LogLevel.SUCCESS)
    }

    fun toggleExtension(extId: String, enabled: Boolean) {
        val updated = _uiState.value.extensions.map {
            if (it.id == extId) it.copy(isEnabled = enabled) else it
        }
        storage.saveExtensions(updated)
        _uiState.update { it.copy(extensions = updated) }
    }

    fun shouldInterceptExtensionRequest(request: WebResourceRequest): WebResourceResponse? {
        return extensionManager.shouldInterceptExtensionRequest(request, _uiState.value.extensions)
    }

    fun isAwaitingSelfieUpload(): Boolean = engine.isAwaitingSelfieUpload

    fun consumeSelfieUploadFlag() = engine.consumeSelfieUploadFlag()

    fun getSelfieUploadFile(): java.io.File = storage.ensureSelfieUploadFile()

    fun updateCustomSelfieFromUri(uri: Uri) {
        runCatching {
            val bytes = getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Cannot open selected image")
            storage.saveCustomSelfieBytes(bytes)
            updateSettings { it.copy(useCustomSelfie = true) }
            _uiState.update {
                it.copy(
                    selfieVersion = it.selfieVersion + 1,
                    statusBannerMessage = "Updated verification selfie photo"
                )
            }
            appendLog("Updated selfie photo for Muse human verification.", LogLevel.SUCCESS)
        }.onFailure { err ->
            _uiState.update { it.copy(statusBannerMessage = err.message ?: "Failed to load image") }
        }
    }

    fun resetSelfieToDefault() {
        runCatching {
            storage.resetSelfieToDefault()
            updateSettings { it.copy(useCustomSelfie = false) }
            _uiState.update {
                it.copy(
                    selfieVersion = it.selfieVersion + 1,
                    statusBannerMessage = "Restored default selfie photo"
                )
            }
        }
    }

    fun removeExtension(extId: String) {
        val target = _uiState.value.extensions.firstOrNull { it.id == extId } ?: return
        if (target.isBuiltIn) return
        storage.deleteExtensionDir(target.installDirName)
        val updated = _uiState.value.extensions.filterNot { it.id == extId }
        storage.saveExtensions(updated)
        _uiState.update {
            it.copy(
                extensions = updated,
                statusBannerMessage = "Removed ${target.name}"
            )
        }
    }

    fun deleteAccount(id: String) {
        val updated = storage.deleteAccount(id)
        _uiState.update { it.copy(savedAccounts = updated) }
    }

    fun clearAllAccounts() {
        val updated = storage.clearAllAccounts()
        _uiState.update { it.copy(savedAccounts = updated) }
        appendLog("Cleared all accounts from Vault.", LogLevel.WARN)
    }

    fun buildExportText(): String {
        return _uiState.value.savedAccounts.joinToString("\n") { it.toExportLine() }
    }

    fun clearLogs() {
        _uiState.update { it.copy(logs = emptyList()) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusBannerMessage = null) }
    }

    private fun appendLog(message: String, level: LogLevel) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val entry = LogEntry(++logCounter, ts, message, level)
        _uiState.update { state ->
            state.copy(logs = (state.logs + entry).takeLast(120))
        }
    }

    override fun onCleared() {
        super.onCleared()
        engine.stop()
    }
}
