package com.example

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.AppTab
import com.example.data.model.RunnerStatus
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.screens.ConfigScreen
import com.example.ui.screens.ExtensionsScreen
import com.example.ui.screens.RunnerScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.theme.CardBorder
import com.example.ui.theme.EmeraldDarkBg
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MetaAutoTaskTheme
import com.example.ui.theme.MidnightBg
import com.example.ui.theme.NavBarSurface
import com.example.ui.theme.TextMuted
import java.io.ByteArrayInputStream

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(MidnightBg.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(NavBarSurface.toArgb())
        )
        setContent {
            MetaAutoTaskTheme {
                MetaAutoTaskRoot()
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MetaAutoTaskRoot(viewModel: MainViewModel = viewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.statusBannerMessage) {
        val msg = uiState.statusBannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    if (uiState.activeTab != AppTab.RUNNER) {
        BackHandler {
            viewModel.selectTab(AppTab.RUNNER)
        }
    }

    val importExtensionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            var fileName: String? = null
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) fileName = cursor.getString(idx)
                    }
                }
            }
            viewModel.installExtensionFromUri(uri, fileName)
        }
    }

    val exportAccountsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(viewModel.buildExportText().toByteArray())
                }
            }
        }
    }

    var pendingWebFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val webManualPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        pendingWebFileCallback?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
        pendingWebFileCallback = null
    }

    val configSelfiePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.updateCustomSelfieFromUri(uri)
        }
    }

    val persistentWebView = remember {
        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                allowFileAccess = true
                javaScriptCanOpenWindowsAutomatically = true
                setSupportMultipleWindows(false)
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                useWideViewPort = true
                loadWithOverviewMode = true
            }
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            addJavascriptInterface(viewModel.extensionBridge, "AndroidExtBridge")
            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    if (filePathCallback == null) return false
                    val isAutoRunning = viewModel.uiState.value.status == RunnerStatus.RUNNING ||
                        viewModel.isAwaitingSelfieUpload()
                    if (isAutoRunning) {
                        val selfieUri = runCatching {
                            val file = viewModel.getSelfieUploadFile()
                            FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                file
                            )
                        }.getOrNull()
                        if (selfieUri != null) {
                            filePathCallback.onReceiveValue(arrayOf(selfieUri))
                            viewModel.consumeSelfieUploadFlag()
                            return true
                        }
                    }
                    pendingWebFileCallback?.onReceiveValue(null)
                    pendingWebFileCallback = filePathCallback
                    webManualPhotoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                    return true
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    viewModel.onWebPageStarted(view, url)
                }

                override fun onPageFinished(view: WebView, url: String) {
                    super.onPageFinished(view, url)
                    viewModel.onWebPageFinished(view, url)
                }

                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): WebResourceResponse? {
                    viewModel.shouldInterceptExtensionRequest(request)?.let { return it }

                    val u = request.url.toString().lowercase()
                    if (viewModel.uiState.value.settings.blockMedia &&
                        (u.endsWith(".mp4") || u.endsWith(".webm") || u.endsWith(".mp3"))
                    ) {
                        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                    }
                    return super.shouldInterceptRequest(view, request)
                }
            }
        }
    }

    LaunchedEffect(uiState.settings.desktopUserAgent) {
        val defaultUa = WebSettings.getDefaultUserAgent(context)
        persistentWebView.settings.userAgentString = if (uiState.settings.desktopUserAgent) {
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        } else {
            defaultUa
        }
    }

    DisposableEffect(persistentWebView) {
        viewModel.webViewBridge.webView = persistentWebView
        onDispose {
            viewModel.webViewBridge.webView = null
            persistentWebView.destroy()
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(MidnightBg),
        containerColor = MidnightBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            BottomTabBar(
                activeTab = uiState.activeTab,
                onSelectTab = { viewModel.selectTab(it) }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            when (uiState.activeTab) {
                AppTab.RUNNER -> RunnerScreen(
                    uiState = uiState,
                    onPasswordChange = viewModel::updatePassword,
                    onCountrySelect = viewModel::selectCountry,
                    onStart = viewModel::startAutomation,
                    onStop = viewModel::stopAutomation,
                    onWipe = viewModel::wipeBrowser,
                    onToggleControls = viewModel::toggleControlsExpanded,
                    onToggleLogs = viewModel::toggleLogsExpanded,
                    onOpenExtensions = { viewModel.selectTab(AppTab.EXTENSIONS) },
                    onOpenUrl = viewModel::openUrlInBrowser,
                    webViewContent = { wvModifier ->
                        AndroidView(
                            factory = {
                                (persistentWebView.parent as? ViewGroup)?.removeView(persistentWebView)
                                persistentWebView
                            },
                            modifier = wvModifier
                        )
                    }
                )

                AppTab.VAULT -> VaultScreen(
                    accounts = uiState.savedAccounts,
                    onExportClick = {
                        exportAccountsLauncher.launch("meta_ai_accounts.txt")
                    },
                    onDeleteAccount = viewModel::deleteAccount,
                    onClearAll = viewModel::clearAllAccounts
                )

                AppTab.EXTENSIONS -> ExtensionsScreen(
                    extensions = uiState.extensions,
                    extensionManager = viewModel.extensionManager,
                    extensionBridge = viewModel.extensionBridge,
                    onPickExtensionFile = {
                        importExtensionLauncher.launch(
                            arrayOf(
                                "application/zip",
                                "application/x-zip-compressed",
                                "application/x-chrome-extension",
                                "application/javascript",
                                "text/javascript",
                                "application/octet-stream",
                                "*/*"
                            )
                        )
                    },
                    onAddInlineScript = viewModel::addInlineScriptExtension,
                    onToggleExtension = viewModel::toggleExtension,
                    onRemoveExtension = viewModel::removeExtension
                )

                AppTab.CONFIG -> ConfigScreen(
                    settings = uiState.settings,
                    selfieFile = viewModel.getSelfieUploadFile(),
                    selfieVersion = uiState.selfieVersion,
                    onPickSelfie = {
                        configSelfiePicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onResetSelfie = viewModel::resetSelfieToDefault,
                    onUpdateSettings = viewModel::updateSettings
                )
            }
        }
    }
}

@Composable
private fun BottomTabBar(
    activeTab: AppTab,
    onSelectTab: (AppTab) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(NavBarSurface)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(color = CardBorder, thickness = 1.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomNavTabItem(
                label = stringResource(R.string.nav_runner),
                selected = activeTab == AppTab.RUNNER,
                selectedIcon = Icons.Filled.PlayCircle,
                unselectedIcon = Icons.Outlined.PlayCircle,
                tag = "nav_runner",
                onClick = { onSelectTab(AppTab.RUNNER) }
            )
            BottomNavTabItem(
                label = stringResource(R.string.nav_vault),
                selected = activeTab == AppTab.VAULT,
                selectedIcon = Icons.Filled.Inventory2,
                unselectedIcon = Icons.Outlined.Inventory2,
                tag = "nav_vault",
                onClick = { onSelectTab(AppTab.VAULT) }
            )
            BottomNavTabItem(
                label = stringResource(R.string.nav_extensions),
                selected = activeTab == AppTab.EXTENSIONS,
                selectedIcon = Icons.Filled.Extension,
                unselectedIcon = Icons.Outlined.Extension,
                tag = "nav_extensions",
                onClick = { onSelectTab(AppTab.EXTENSIONS) }
            )
            BottomNavTabItem(
                label = stringResource(R.string.nav_config),
                selected = activeTab == AppTab.CONFIG,
                selectedIcon = Icons.Filled.Tune,
                unselectedIcon = Icons.Outlined.Tune,
                tag = "nav_config",
                onClick = { onSelectTab(AppTab.CONFIG) }
            )
        }
    }
}

@Composable
private fun BottomNavTabItem(
    label: String,
    selected: Boolean,
    selectedIcon: ImageVector,
    unselectedIcon: ImageVector,
    tag: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .width(54.dp)
                .height(28.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(if (selected) EmeraldDarkBg else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (selected) selectedIcon else unselectedIcon,
                contentDescription = label,
                tint = if (selected) EmeraldPrimary else TextMuted,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = if (selected) EmeraldPrimary else TextMuted,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}
