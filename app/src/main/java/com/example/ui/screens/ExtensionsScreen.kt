package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.BrowserExtension
import com.example.engine.ExtensionManager
import com.example.ui.theme.CardBorder
import com.example.ui.theme.CardSurface
import com.example.ui.theme.DangerRed
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.EmeraldDarkBg
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.InnerSurface
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MidnightBg
import com.example.ui.theme.SkyBlueAccent
import com.example.ui.theme.SkyBlueButton
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ExtensionsScreen(
    extensions: List<BrowserExtension>,
    extensionManager: ExtensionManager,
    extensionBridge: ExtensionManager.AndroidExtensionBridge,
    onPickExtensionFile: () -> Unit,
    onAddInlineScript: (name: String, match: String, code: String) -> Unit,
    onToggleExtension: (String, Boolean) -> Unit,
    onRemoveExtension: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var popupPreviewExt by remember { mutableStateOf<BrowserExtension?>(null) }
    var filesInspectorExt by remember { mutableStateOf<BrowserExtension?>(null) }

    val activeCount = extensions.count { it.isEnabled }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBg)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header matching screenshot
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Browser Extensions",
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Lemur-style MV3/MV2 runtime active across WebView",
                    color = TextSecondary,
                    fontSize = 12.5.sp
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = EmeraldDarkBg,
                border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.6f))
            ) {
                Text(
                    text = "$activeCount Active",
                    color = EmeraldPrimary,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }

        // Primary Add Extension (.zip / .crx) Button + Secondary Custom JS button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onPickExtensionFile,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("add_extension_file_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmeraldPrimary,
                    contentColor = MidnightBg
                ),
                contentPadding = PaddingValues(horizontal = 14.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.AddCircleOutline,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Add Extension (.zip / .crx)",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            OutlinedButton(
                onClick = { showCreateDialog = true },
                modifier = Modifier
                    .height(48.dp)
                    .testTag("create_script_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CardSurface,
                    contentColor = SkyBlueAccent
                ),
                border = BorderStroke(1.dp, SubtleBorder),
                contentPadding = PaddingValues(horizontal = 12.dp)
            ) {
                Icon(Icons.Filled.Code, contentDescription = "Add inline JS", modifier = Modifier.size(17.dp))
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 8.dp)
        ) {
            items(extensions, key = { it.id }) { ext ->
                ExtensionItemCard(
                    ext = ext,
                    extensionManager = extensionManager,
                    onToggle = { onToggleExtension(ext.id, it) },
                    onOpenSettings = { popupPreviewExt = ext },
                    onOpenFiles = { filesInspectorExt = ext },
                    onRemove = { onRemoveExtension(ext.id) }
                )
            }
        }
    }

    if (showCreateDialog) {
        CreateInlineExtensionDialog(
            onDismiss = { showCreateDialog = false },
            onSave = { name, match, code ->
                onAddInlineScript(name, match, code)
                showCreateDialog = false
            }
        )
    }

    popupPreviewExt?.let { ext ->
        ExtensionPopupModal(
            ext = ext,
            allExtensions = extensions,
            extensionManager = extensionManager,
            extensionBridge = extensionBridge,
            onDismiss = { popupPreviewExt = null }
        )
    }

    filesInspectorExt?.let { ext ->
        ExtensionFilesDialog(
            ext = ext,
            extensionManager = extensionManager,
            onDismiss = { filesInspectorExt = null }
        )
    }
}

@Composable
private fun ExtensionItemCard(
    ext: BrowserExtension,
    extensionManager: ExtensionManager,
    onToggle: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenFiles: () -> Unit,
    onRemove: () -> Unit
) {
    val iconBitmap = remember(ext.id, ext.iconPath) {
        extensionManager.getExtensionIconFile(ext)?.let { file ->
            runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()
        }
    }
    val hasPopup = extensionManager.getPopupEntryUrl(ext) != null

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = CardSurface,
        border = BorderStroke(
            1.dp,
            if (ext.isEnabled) EmeraldPrimary.copy(alpha = 0.55f) else CardBorder
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            // Top Row: Icon + Name + Version + Switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ElevatedSurface,
                    border = BorderStroke(1.dp, SubtleBorder),
                    modifier = Modifier.size(46.dp)
                ) {
                    if (iconBitmap != null) {
                        Image(
                            bitmap = iconBitmap,
                            contentDescription = ext.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(12.dp))
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Extension,
                                contentDescription = ext.name,
                                tint = if (ext.isBuiltIn) EmeraldPrimary else SkyBlueAccent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Text(
                            text = ext.name,
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color(0xFF1A2942)
                        ) {
                            Text(
                                text = "v${ext.version}",
                                color = SkyBlueAccent,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = ext.description.ifBlank { "WebView extension package" },
                        color = TextSecondary,
                        fontSize = 12.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Switch(
                    checked = ext.isEnabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MidnightBg,
                        checkedTrackColor = EmeraldPrimary,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = InnerSurface
                    ),
                    modifier = Modifier.testTag("toggle_ext_${ext.id}")
                )
            }

            // Stat Pills Row matching screenshot
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (ext.isEnabled) EmeraldDarkBg else InnerSurface,
                    border = BorderStroke(
                        1.dp,
                        if (ext.isEnabled) EmeraldPrimary.copy(alpha = 0.45f) else SubtleBorder
                    )
                ) {
                    Text(
                        text = if (ext.isEnabled) "Active" else "Disabled",
                        color = if (ext.isEnabled) EmeraldPrimary else TextMuted,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                val ruleCount = ext.contentScripts.size
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = InnerSurface,
                    border = BorderStroke(1.dp, SubtleBorder)
                ) {
                    Text(
                        text = "$ruleCount Script Rule(s)",
                        color = TextSecondary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                val filesLabel = if (ext.fileCount > 0) {
                    "${ext.fileCount} Files • ${formatExtensionBytes(ext.totalBytes)}"
                } else {
                    "${ext.contentScripts.sumOf { it.jsFiles.size + it.jsContents.size }} Script(s)"
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = InnerSurface,
                    border = BorderStroke(1.dp, SubtleBorder)
                ) {
                    Text(
                        text = filesLabel,
                        color = TextSecondary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Bottom Action Row: Settings + Files + Trash
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasPopup) {
                    Button(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .testTag("ext_settings_${ext.id}"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF163556),
                            contentColor = Color(0xFF93C5FD)
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Settings", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }

                OutlinedButton(
                    onClick = onOpenFiles,
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .testTag("ext_files_${ext.id}"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = InnerSurface,
                        contentColor = Color(0xFFA78BFA)
                    ),
                    border = BorderStroke(1.dp, SubtleBorder),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Files", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }

                if (!ext.isBuiltIn) {
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("ext_delete_${ext.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Remove extension",
                            tint = DangerRed,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ExtensionPopupModal(
    ext: BrowserExtension,
    allExtensions: List<BrowserExtension>,
    extensionManager: ExtensionManager,
    extensionBridge: ExtensionManager.AndroidExtensionBridge,
    onDismiss: () -> Unit
) {
    val popupUrl = remember(ext.id) { extensionManager.getPopupEntryUrl(ext) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.93f)
                .heightIn(min = 320.dp, max = 560.dp),
            shape = RoundedCornerShape(18.dp),
            color = CardSurface,
            border = BorderStroke(1.dp, SubtleBorder)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF161F33))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${ext.name} • Popup",
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Changes sync live to WebView",
                            color = EmeraldPrimary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close popup",
                            tint = TextSecondary
                        )
                    }
                }

                HorizontalDivider(color = CardBorder, thickness = 1.dp)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(430.dp)
                        .background(Color(0xFF151E31))
                ) {
                    if (popupUrl != null) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.useWideViewPort = true
                                    settings.loadWithOverviewMode = true
                                    addJavascriptInterface(extensionBridge, "AndroidExtBridge")
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldInterceptRequest(
                                            view: WebView,
                                            request: WebResourceRequest
                                        ): WebResourceResponse? {
                                            return extensionManager.shouldInterceptExtensionRequest(request, allExtensions)
                                                ?: super.shouldInterceptRequest(view, request)
                                        }
                                    }
                                    loadUrl(popupUrl)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtensionFilesDialog(
    ext: BrowserExtension,
    extensionManager: ExtensionManager,
    onDismiss: () -> Unit
) {
    val files = remember(ext.id) { extensionManager.listExtensionFiles(ext) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        titleContentColor = TextPrimary,
        title = {
            Column {
                Text("${ext.name} Files (${files.size})", fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "Total: ${formatExtensionBytes(ext.totalBytes)}",
                    color = EmeraldPrimary,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.5.sp
                )
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(files) { (relPath, sizeBytes) ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = InnerSurface,
                        border = BorderStroke(1.dp, CardBorder)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = relPath,
                                color = TextPrimary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = formatExtensionBytes(sizeBytes),
                                color = SkyBlueAccent,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.5.sp
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = EmeraldPrimary)
            }
        }
    )
}

@Composable
private fun CreateInlineExtensionDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("Custom Helper") }
    var matchPattern by remember { mutableStateOf("<all_urls>") }
    var jsCode by remember { mutableStateOf("console.log('Custom extension injected on', location.href);") }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        focusedBorderColor = EmeraldPrimary,
        unfocusedBorderColor = SubtleBorder,
        focusedLabelColor = EmeraldPrimary,
        unfocusedLabelColor = TextSecondary
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        title = {
            Text("Add Custom JS Extension", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Extension Name") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = matchPattern,
                    onValueChange = { matchPattern = it },
                    label = { Text("URL Match Pattern (e.g. *://*.meta.ai/*)") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = jsCode,
                    onValueChange = { jsCode = it },
                    label = { Text("JavaScript Content Script") },
                    minLines = 4,
                    maxLines = 7,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, matchPattern, jsCode) },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = MidnightBg)
            ) {
                Text("Install", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}

private fun formatExtensionBytes(bytes: Long): String {
    return when {
        bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> "%.1f KB".format(bytes / 1024.0)
        else -> "$bytes B"
    }
}
