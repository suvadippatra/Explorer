package com.troikoss.continuum_explorer.ui.components.hosting

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.troikoss.continuum_explorer.managers.SettingsManager
import com.troikoss.continuum_explorer.server.SyncPlayManager
import com.troikoss.continuum_explorer.server.SyncPlayRoomState
import com.troikoss.continuum_explorer.ui.theme.LocalUiScale
import com.troikoss.continuum_explorer.ui.theme.scaled
import java.io.File
import java.util.Locale

enum class HostingWebServiceMode {
    WEB_PORTAL,
    SYNC_PLAY,
    SCREEN_SHARE
}

/**
 * 3-Tier Adaptive Button that strictly avoids ellipsis ("...") truncation:
 * - Small width (< [iconOnlyThreshold]): shows Icon ONLY.
 * - Medium width ([iconOnlyThreshold]..[iconAndTextThreshold]): shows Text ONLY (never "...").
 * - Large width (> [iconAndTextThreshold]): shows Icon + Text (never "...").
 */
@Composable
fun ResponsiveAdaptiveActionButton(
    icon: ImageVector,
    mediumLabel: String,
    largeLabel: String = mediumLabel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPrimary: Boolean = false,
    enabled: Boolean = true,
    iconOnlyThreshold: Dp = 74.dp,
    iconAndTextThreshold: Dp = 116.dp
) {
    val cs = MaterialTheme.colorScheme
    BoxWithConstraints(modifier = modifier) {
        val availWidth = maxWidth
        val showIconOnly = availWidth < iconOnlyThreshold
        val showIconAndText = availWidth >= iconAndTextThreshold
        val padH = when {
            showIconOnly -> 0.dp
            showIconAndText -> 10.dp
            else -> 6.dp
        }

        if (isPrimary) {
            Button(
                onClick = onClick,
                enabled = enabled,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = padH, vertical = 0.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                AdaptiveButtonInnerContent(
                    icon = icon,
                    mediumLabel = mediumLabel,
                    largeLabel = largeLabel,
                    showIconOnly = showIconOnly,
                    showIconAndText = showIconAndText
                )
            }
        } else {
            FilledTonalButton(
                onClick = onClick,
                enabled = enabled,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = padH, vertical = 0.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = cs.surfaceContainerHighest.copy(alpha = 0.72f),
                    contentColor = cs.onSurface
                ),
                modifier = Modifier.fillMaxSize()
            ) {
                AdaptiveButtonInnerContent(
                    icon = icon,
                    mediumLabel = mediumLabel,
                    largeLabel = largeLabel,
                    showIconOnly = showIconOnly,
                    showIconAndText = showIconAndText
                )
            }
        }
    }
}

@Composable
private fun AdaptiveButtonInnerContent(
    icon: ImageVector,
    mediumLabel: String,
    largeLabel: String,
    showIconOnly: Boolean,
    showIconAndText: Boolean
) {
    when {
        showIconOnly -> {
            Icon(
                imageVector = icon,
                contentDescription = largeLabel,
                modifier = Modifier.size(18.dp)
            )
        }
        showIconAndText -> {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = largeLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip
            )
        }
        else -> {
            Text(
                text = mediumLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip
            )
        }
    }
}
@Composable
fun HostingHttpTab(
    isWideScreen: Boolean,
    serviceMode: HostingWebServiceMode = HostingWebServiceMode.WEB_PORTAL,
    isHttpRunning: Boolean,
    httpPort: Int,
    httpPortInput: String,
    onHttpPortChange: (String) -> Unit,
    httpPortalUrl: String,
    screenShareUrl: String,
    syncPlayUrl: String,
    websiteTargetPath: String,
    onSelectWebsiteSource: () -> Unit,
    onClearWebsiteSource: () -> Unit,
    httpRequireAuth: Boolean,
    onHttpRequireAuthChange: (Boolean) -> Unit,
    httpAccessPin: String,
    onHttpAccessPinChange: (String) -> Unit,
    onStartHttp: () -> Unit,
    onStopHttp: () -> Unit,
    onApplyHttpConfig: () -> Unit,
    isScreenShareRunning: Boolean,
    onStartScreenShare: () -> Unit,
    onStopScreenShare: () -> Unit,
    syncRoomState: SyncPlayRoomState,
    liveSyncPosMs: Long,
    onSelectSyncPlayMedia: () -> Unit,
    onStopSyncPlay: () -> Unit,
    onShowQr: (title: String, content: String, address: String) -> Unit,
    isLockedByFtp: Boolean = false,
    onStopFtpToUnlock: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current

    var previewRouteIndex by remember { mutableIntStateOf(0) }
    var webViewReloadNonce by remember { mutableIntStateOf(0) }
    var showPreviewModal by remember { mutableStateOf(false) }

    val localPreviewBaseUrl = "http://127.0.0.1:$httpPort"
    val activeLocalPreviewUrl = remember(previewRouteIndex, localPreviewBaseUrl, websiteTargetPath, serviceMode) {
        if (serviceMode == HostingWebServiceMode.WEB_PORTAL) {
            localPreviewBaseUrl
        } else {
            when (previewRouteIndex) {
                1 -> "$localPreviewBaseUrl/portal"
                2 -> "$localPreviewBaseUrl/screenshare"
                3 -> "$localPreviewBaseUrl/syncplay"
                4 -> "$localPreviewBaseUrl/miniapps"
                else -> localPreviewBaseUrl
            }
        }
    }

    val activeExternalUrl = remember(previewRouteIndex, httpPortalUrl, screenShareUrl, syncPlayUrl) {
        when (previewRouteIndex) {
            1 -> "$httpPortalUrl/portal"
            2 -> screenShareUrl
            3 -> syncPlayUrl
            4 -> "$httpPortalUrl/miniapps"
            else -> httpPortalUrl
        }
    }

    if (showPreviewModal) {
        Dialog(
            onDismissRequest = { showPreviewModal = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.95f)
                    .widthIn(max = 980.dp)
                    .padding(vertical = 16.dp),
                shape = RoundedCornerShape(24.dp),
                color = cs.surfaceContainerHigh
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Live Preview",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(onClick = { showPreviewModal = false }) {
                            Icon(Icons.Default.Close, contentDescription = "Close Preview")
                        }
                    }

                    HttpWorkspacePreviewCard(
                        context = context,
                        isHttpRunning = isHttpRunning,
                        localPreviewUrl = activeLocalPreviewUrl,
                        externalUrl = activeExternalUrl,
                        previewRouteIndex = previewRouteIndex,
                        onPreviewRouteChange = { previewRouteIndex = it },
                        reloadNonce = webViewReloadNonce,
                        onReload = { webViewReloadNonce++ },
                        onStartHttp = onStartHttp,
                        isCustomWebsiteOnly = serviceMode == HostingWebServiceMode.WEB_PORTAL
                    )
                }
            }
        }
    }

    when (serviceMode) {
        HostingWebServiceMode.SYNC_PLAY -> {
            DedicatedSyncPlayTabContent(
                context = context,
                isWideScreen = isWideScreen,
                syncRoomState = syncRoomState,
                syncPlayUrl = syncPlayUrl,
                liveSyncPosMs = liveSyncPosMs,
                onSelectSyncPlayMedia = onSelectSyncPlayMedia,
                onStopSyncPlay = onStopSyncPlay,
                onShowQr = onShowQr,
                onOpenWebPlayer = {
                    if (!isHttpRunning) onStartHttp()
                    previewRouteIndex = 3
                    webViewReloadNonce++
                    showPreviewModal = true
                },
                modifier = modifier
            )
            return
        }

        HostingWebServiceMode.SCREEN_SHARE -> {
            DedicatedScreenShareTabContent(
                context = context,
                isWideScreen = isWideScreen,
                isScreenShareRunning = isScreenShareRunning,
                screenShareUrl = screenShareUrl,
                onStartScreenShare = onStartScreenShare,
                onStopScreenShare = onStopScreenShare,
                onShowQr = onShowQr,
                onOpenStreamPreview = {
                    if (!isHttpRunning) onStartHttp()
                    previewRouteIndex = 2
                    webViewReloadNonce++
                    showPreviewModal = true
                },
                modifier = modifier
            )
            return
        }

        HostingWebServiceMode.WEB_PORTAL -> Unit
    }

    val leftColumn: @Composable () -> Unit = {
        Column(
            modifier = Modifier.animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isLockedByFtp) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = cs.errorContainer.copy(alpha = 0.85f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("http_ftp_lock_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "FTP Portal Active — Stop FTP to start Web Server",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.onErrorContainer,
                            modifier = Modifier.weight(1f).padding(end = 10.dp)
                        )
                        Button(
                            onClick = onStopFtpToUnlock,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = cs.error,
                                contentColor = cs.onError
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(34.dp.scaled(uiScale))
                                .testTag("http_unlock_stop_ftp_button")
                        ) {
                            Text("Stop FTP", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            HttpServerControlCard(
                context = context,
                isWideScreen = isWideScreen,
                isHttpRunning = isHttpRunning,
                isLockedByFtp = isLockedByFtp,
                httpPortalUrl = httpPortalUrl,
                onStartHttp = onStartHttp,
                onStopHttp = onStopHttp,
                onReloadHttp = onApplyHttpConfig,
                onShowQr = { onShowQr("Web Server QR", httpPortalUrl, httpPortalUrl) },
                onOpenPreview = {
                    if (!isHttpRunning && !isLockedByFtp) onStartHttp()
                    previewRouteIndex = 0
                    webViewReloadNonce++
                    showPreviewModal = true
                }
            )

            HttpContentSourceCard(
                websiteTargetPath = websiteTargetPath,
                onSelectWebsiteSource = onSelectWebsiteSource,
                onClearWebsiteSource = onClearWebsiteSource
            )
        }
    }

    val rightColumn: @Composable () -> Unit = {
        Column(
            modifier = Modifier.animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HttpAdvancedPortAndSecurityCard(
                isHttpRunning = isHttpRunning,
                httpPortInput = httpPortInput,
                onHttpPortChange = onHttpPortChange,
                httpRequireAuth = httpRequireAuth,
                onHttpRequireAuthChange = onHttpRequireAuthChange,
                httpAccessPin = httpAccessPin,
                onHttpAccessPinChange = onHttpAccessPinChange,
                onApplyConfig = {
                    onApplyHttpConfig()
                    webViewReloadNonce++
                }
            )
        }
    }

    if (isWideScreen) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(modifier = Modifier.weight(1f)) { leftColumn() }
            Box(modifier = Modifier.weight(1f)) { rightColumn() }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            leftColumn()
            rightColumn()
        }
    }
}

@Composable
private fun HttpServerControlCard(
    context: Context,
    isWideScreen: Boolean,
    isHttpRunning: Boolean,
    isLockedByFtp: Boolean = false,
    httpPortalUrl: String,
    onStartHttp: () -> Unit,
    onStopHttp: () -> Unit,
    onReloadHttp: () -> Unit,
    onShowQr: () -> Unit,
    onOpenPreview: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (isHttpRunning) cs.primary.copy(alpha = 0.4f) else cs.outlineVariant.copy(alpha = 0.25f)
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (isHttpRunning) Color(0xFF10B981) else cs.outlineVariant)
                    )
                    Text(
                        text = "Web Server",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = cs.onSurface,
                        maxLines = 1
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isHttpRunning) {
                        FilledTonalButton(
                            onClick = onReloadHttp,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(40.dp.scaled(uiScale))
                                .testTag("http_reload_server_button")
                        ) {
                            Text("Reload", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }

                    Button(
                        onClick = if (isHttpRunning) onStopHttp else onStartHttp,
                        enabled = isHttpRunning || !isLockedByFtp,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isHttpRunning) cs.errorContainer else cs.primary,
                            contentColor = if (isHttpRunning) cs.onErrorContainer else cs.onPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                        modifier = Modifier
                            .height(40.dp.scaled(uiScale))
                            .testTag("http_toggle_server_button")
                    ) {
                        Text(
                            text = if (isHttpRunning) "Stop" else "Start",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }

            // Dedicated Full-Width Endpoint Pill with Horizontal Scroll
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = cs.surfaceContainerHighest.copy(alpha = 0.55f)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = httpPortalUrl,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        fontWeight = FontWeight.SemiBold,
                        color = if (isHttpRunning) cs.primary else cs.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }

            val openExternalBrowser: () -> Unit = {
                if (!isHttpRunning) onStartHttp()
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(httpPortalUrl)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ResponsiveAdaptiveActionButton(
                    icon = Icons.Default.ContentCopy,
                    mediumLabel = "Copy",
                    largeLabel = "Copy URL",
                    onClick = {
                        copyToClipboard(context, "Web URL", httpPortalUrl)
                        Toast.makeText(context, "Web URL copied", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp.scaled(uiScale))
                        .testTag("http_copy_url_button")
                )

                ResponsiveAdaptiveActionButton(
                    icon = Icons.Default.QrCode2,
                    mediumLabel = "QR",
                    largeLabel = "Show QR",
                    onClick = onShowQr,
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp.scaled(uiScale))
                        .testTag("http_show_qr_button")
                )

                ResponsiveAdaptiveActionButton(
                    icon = Icons.Default.Visibility,
                    mediumLabel = "Preview",
                    largeLabel = "Preview",
                    onClick = onOpenPreview,
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp.scaled(uiScale))
                        .testTag("http_open_preview_modal_button")
                )

                ResponsiveAdaptiveActionButton(
                    icon = Icons.Default.OpenInBrowser,
                    mediumLabel = "Browser",
                    largeLabel = "Browser",
                    onClick = openExternalBrowser,
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp.scaled(uiScale))
                        .testTag("http_open_external_button")
                )
            }
        }
    }
}

@Composable
private fun HttpContentSourceCard(
    websiteTargetPath: String,
    onSelectWebsiteSource: () -> Unit,
    onClearWebsiteSource: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current
    val isCustomSite = websiteTargetPath.isNotBlank()
    val resolvedEntry = remember(websiteTargetPath) {
        if (websiteTargetPath.isNotBlank()) {
            com.troikoss.continuum_explorer.server.KtorEmbeddedServer.resolveCustomWebsiteEntry(File(websiteTargetPath))
        } else null
    }
    val folderName = remember(websiteTargetPath, resolvedEntry) {
        when {
            websiteTargetPath.isBlank() -> "Not selected"
            resolvedEntry?.entryHtml != null -> {
                val base = File(websiteTargetPath)
                if (base.isDirectory) {
                    runCatching { "${base.name}/${resolvedEntry.entryHtml.relativeTo(base).path}" }
                        .getOrDefault(resolvedEntry.entryHtml.name)
                } else {
                    resolvedEntry.entryHtml.name
                }
            }
            else -> File(websiteTargetPath).name.ifBlank { websiteTargetPath }
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Website Folder",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface,
                    maxLines = 1
                )
                Surface(
                    shape = CircleShape,
                    color = if (resolvedEntry?.entryHtml != null) cs.primaryContainer else cs.surfaceContainerHighest.copy(alpha = 0.6f)
                ) {
                    Text(
                        text = folderName,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = if (resolvedEntry?.entryHtml != null) cs.onPrimaryContainer else cs.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        maxLines = 1
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ResponsiveAdaptiveActionButton(
                    icon = Icons.Default.Folder,
                    mediumLabel = if (isCustomSite) "Change" else "Select",
                    largeLabel = if (isCustomSite) "Change Folder" else "Select Website Folder",
                    onClick = onSelectWebsiteSource,
                    isPrimary = !isCustomSite,
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp.scaled(uiScale))
                        .testTag("http_pick_source_button")
                )
                if (isCustomSite) {
                    FilledTonalButton(
                        onClick = onClearWebsiteSource,
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = cs.errorContainer,
                            contentColor = cs.onErrorContainer
                        ),
                        modifier = Modifier
                            .height(38.dp.scaled(uiScale))
                            .testTag("http_clear_source_button")
                    ) {
                        Text("Clear", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
                    }
                }
            }
        }
    }
}

@Composable
private fun HttpMiniAppsStudioCard(
    context: Context,
    httpPortalUrl: String,
    isHttpRunning: Boolean,
    onStartHttp: () -> Unit,
    onOpenMiniAppsPreview: () -> Unit,
    onShowQr: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current
    val allowMiniApps by SettingsManager.ftpAllowMiniApps
    val miniAppsUrl = httpPortalUrl

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Mini-Apps",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface,
                    maxLines = 1
                )

                Switch(
                    checked = allowMiniApps,
                    onCheckedChange = { SettingsManager.setFtpAllowMiniApps(context, it) },
                    modifier = Modifier.testTag("http_miniapps_switch")
                )
            }

            if (allowMiniApps) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ResponsiveAdaptiveActionButton(
                        icon = Icons.Default.Visibility,
                        mediumLabel = "Open",
                        largeLabel = "Open Studio",
                        onClick = onOpenMiniAppsPreview,
                        modifier = Modifier
                            .weight(1.1f)
                            .height(38.dp.scaled(uiScale))
                            .testTag("http_open_miniapps_button")
                    )

                    ResponsiveAdaptiveActionButton(
                        icon = Icons.Default.ContentCopy,
                        mediumLabel = "Copy",
                        largeLabel = "Copy URL",
                        onClick = {
                            copyToClipboard(context, "Mini-Apps URL", miniAppsUrl)
                            Toast.makeText(context, "Mini-Apps URL copied", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp.scaled(uiScale))
                            .testTag("http_miniapps_copy_button")
                    )

                    ResponsiveAdaptiveActionButton(
                        icon = Icons.Default.QrCode2,
                        mediumLabel = "QR",
                        largeLabel = "Show QR",
                        onClick = {
                            if (!isHttpRunning) onStartHttp()
                            onShowQr()
                        },
                        modifier = Modifier
                            .weight(0.9f)
                            .height(38.dp.scaled(uiScale))
                            .testTag("http_miniapps_qr_button")
                    )
                }
            }
        }
    }
}

@Composable
private fun HttpAdvancedPortAndSecurityCard(
    isHttpRunning: Boolean,
    httpPortInput: String,
    onHttpPortChange: (String) -> Unit,
    httpRequireAuth: Boolean,
    onHttpRequireAuthChange: (Boolean) -> Unit,
    httpAccessPin: String,
    onHttpAccessPinChange: (String) -> Unit,
    onApplyConfig: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current
    var expanded by remember { mutableStateOf(false) }

    val tonalFieldColors = TextFieldDefaults.colors(
        focusedContainerColor = cs.surfaceContainerHighest.copy(alpha = 0.65f),
        unfocusedContainerColor = cs.surfaceContainerHighest.copy(alpha = 0.5f),
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent
    )

    Surface(
        onClick = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Port & PIN",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface,
                    maxLines = 1
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = cs.surfaceContainerHighest.copy(alpha = 0.6f)
                    ) {
                        Text(
                            text = ":${httpPortInput.ifBlank { "8080" }}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = "Expand Port & PIN",
                        tint = cs.onSurfaceVariant
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextField(
                            value = httpPortInput,
                            onValueChange = { onHttpPortChange(it.filter { ch -> ch.isDigit() }.take(5)) },
                            label = { Text("Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(14.dp),
                            colors = tonalFieldColors,
                            modifier = Modifier
                                .width(116.dp.scaled(uiScale))
                                .testTag("http_port_input")
                        )

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = cs.surfaceContainerHighest.copy(alpha = 0.45f),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Require PIN",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurface,
                                    maxLines = 1
                                )
                                Switch(
                                    checked = httpRequireAuth,
                                    onCheckedChange = onHttpRequireAuthChange,
                                    modifier = Modifier.testTag("http_require_auth_switch")
                                )
                            }
                        }
                    }

                    if (httpRequireAuth) {
                        TextField(
                            value = httpAccessPin,
                            onValueChange = onHttpAccessPinChange,
                            label = { Text("PIN") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = tonalFieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("http_pin_input")
                        )
                    }

                    Button(
                        onClick = onApplyConfig,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp.scaled(uiScale))
                            .testTag("http_apply_config_button")
                    ) {
                        Text(
                            text = if (isHttpRunning) "Apply & Reload" else "Save",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DedicatedSyncPlayTabContent(
    context: Context,
    isWideScreen: Boolean,
    syncRoomState: SyncPlayRoomState,
    syncPlayUrl: String,
    liveSyncPosMs: Long,
    onSelectSyncPlayMedia: () -> Unit,
    onStopSyncPlay: () -> Unit,
    onShowQr: (title: String, content: String, address: String) -> Unit,
    onOpenWebPlayer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current
    var passcodeDraft by remember(syncRoomState.passcode) { mutableStateOf(syncRoomState.passcode) }

    val effectiveShareUrl = syncPlayUrl

    val tonalFieldColors = TextFieldDefaults.colors(
        focusedContainerColor = cs.surfaceContainerHighest.copy(alpha = 0.65f),
        unfocusedContainerColor = cs.surfaceContainerHighest.copy(alpha = 0.5f),
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent
    )

    val leftColumn: @Composable () -> Unit = {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = cs.surfaceContainerLow,
            border = BorderStroke(
                width = 1.dp,
                color = if (syncRoomState.isActive) cs.primary.copy(alpha = 0.4f) else cs.outlineVariant.copy(alpha = 0.25f)
            )
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(if (syncRoomState.isActive) Color(0xFF10B981) else cs.outlineVariant)
                        )
                        Text(
                            text = "SyncPlay Room",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface,
                            maxLines = 1
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (syncRoomState.isActive) {
                            Surface(
                                shape = CircleShape,
                                color = cs.primaryContainer
                            ) {
                                Text(
                                    text = "${syncRoomState.connectedClients} Viewers",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    maxLines = 1
                                )
                            }
                            Button(
                                onClick = onStopSyncPlay,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = cs.errorContainer,
                                    contentColor = cs.onErrorContainer
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(38.dp.scaled(uiScale))
                                    .testTag("syncplay_stop_button")
                            ) {
                                Text("Stop", fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                }

                // STEP 1: Select Media File
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceContainerHighest.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "1. Media Source",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (syncRoomState.isActive && syncRoomState.fileName.isNotBlank()) {
                                    "${syncRoomState.fileName} (${syncRoomState.mediaType})"
                                } else {
                                    "Choose an audio or video file to start room"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = onSelectSyncPlayMedia,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(38.dp.scaled(uiScale))
                                .testTag("syncplay_select_media_button")
                        ) {
                            Text(
                                text = if (syncRoomState.isActive) "Change" else "Select Media",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }

                // STEP 2: Invite Viewers (Scrollable Endpoint Pill + Action Buttons)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = cs.surfaceContainerHighest.copy(alpha = 0.55f)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = effectiveShareUrl,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            fontWeight = FontWeight.SemiBold,
                            color = if (syncRoomState.isActive) cs.primary else cs.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ResponsiveAdaptiveActionButton(
                        icon = Icons.Default.ContentCopy,
                        mediumLabel = "Copy",
                        largeLabel = "Copy Link",
                        onClick = {
                            copyToClipboard(context, "SyncPlay URL", effectiveShareUrl)
                            Toast.makeText(context, "SyncPlay link copied", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp.scaled(uiScale))
                    )

                    ResponsiveAdaptiveActionButton(
                        icon = Icons.Default.QrCode2,
                        mediumLabel = "QR",
                        largeLabel = "Show QR",
                        onClick = { onShowQr("SyncPlay QR", effectiveShareUrl, effectiveShareUrl) },
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp.scaled(uiScale))
                    )

                    ResponsiveAdaptiveActionButton(
                        icon = Icons.Default.Visibility,
                        mediumLabel = "Player",
                        largeLabel = "Web Player",
                        onClick = onOpenWebPlayer,
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp.scaled(uiScale))
                    )
                }

                // STEP 3: Synchronized Transport Bar
                if (syncRoomState.isActive) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = cs.surfaceContainerHighest.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "3. Master Transport",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = formatDurationMs(liveSyncPosMs),
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                                    fontWeight = FontWeight.Bold,
                                    color = cs.primary
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        SyncPlayManager.triggerScheduledCommand(
                                            context = context,
                                            action = "SEEK",
                                            targetPositionMs = (liveSyncPosMs - 10_000L).coerceAtLeast(0L)
                                        )
                                    },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(38.dp.scaled(uiScale))
                                ) {
                                    Text("-10s", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
                                }

                                Button(
                                    onClick = {
                                        SyncPlayManager.triggerScheduledCommand(
                                            context = context,
                                            action = if (syncRoomState.isPlaying) "PAUSE" else "PLAY",
                                            targetPositionMs = liveSyncPosMs
                                        )
                                    },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .weight(1.3f)
                                        .height(40.dp.scaled(uiScale))
                                ) {
                                    Text(
                                        text = if (syncRoomState.isPlaying) "Pause All" else "Play All",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Clip
                                    )
                                }

                                FilledTonalButton(
                                    onClick = {
                                        SyncPlayManager.triggerScheduledCommand(
                                            context = context,
                                            action = "SEEK",
                                            targetPositionMs = liveSyncPosMs + 10_000L
                                        )
                                    },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(38.dp.scaled(uiScale))
                                ) {
                                    Text("+10s", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
                                }
                            }

                            StreamTuningRow(
                                title = "Speed",
                                options = listOf("0.75x" to 0.75f, "1.0x" to 1.0f, "1.25x" to 1.25f, "1.5x" to 1.5f, "2.0x" to 2.0f),
                                selectedValue = syncRoomState.playbackSpeed,
                                onSelect = { spd ->
                                    SyncPlayManager.triggerScheduledCommand(
                                        context = context,
                                        action = "SPEED",
                                        speed = spd
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    val rightColumn: @Composable () -> Unit = {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = cs.surfaceContainerLow,
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f))
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Room Options",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface,
                    maxLines = 1
                )

                MinimalSwitchRow(
                    label = "Guest Control",
                    checked = syncRoomState.allowGuestControl,
                    onCheckedChange = { SyncPlayManager.updateRoomSecurity(allowGuestControl = it) },
                    testTag = "syncplay_guest_control_switch"
                )

                MinimalSwitchRow(
                    label = "Require PIN",
                    checked = syncRoomState.requirePasscode,
                    onCheckedChange = { SyncPlayManager.updateRoomSecurity(requirePasscode = it) },
                    testTag = "syncplay_require_pin_switch"
                )

                if (syncRoomState.requirePasscode) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextField(
                            value = passcodeDraft,
                            onValueChange = { passcodeDraft = it },
                            label = { Text("PIN") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = tonalFieldColors,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("syncplay_pin_input")
                        )
                        FilledTonalButton(
                            onClick = {
                                SyncPlayManager.updateRoomSecurity(
                                    passcode = passcodeDraft,
                                    requirePasscode = true
                                )
                                Toast.makeText(context, "PIN updated", Toast.LENGTH_SHORT).show()
                            },
                            shape = CircleShape,
                            modifier = Modifier.height(42.dp)
                        ) {
                            Text("Set", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                MinimalSwitchRow(
                    label = "Host Audio",
                    checked = syncRoomState.syncHostAudioPlayer,
                    onCheckedChange = { SyncPlayManager.updateRoomSecurity(syncHostAudioPlayer = it) },
                    testTag = "syncplay_host_audio_switch"
                )
            }
        }
    }

    if (isWideScreen) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(modifier = Modifier.weight(1f)) { leftColumn() }
            Box(modifier = Modifier.weight(1f)) { rightColumn() }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            leftColumn()
            rightColumn()
        }
    }
}

@Composable
private fun DedicatedScreenShareTabContent(
    context: Context,
    isWideScreen: Boolean,
    isScreenShareRunning: Boolean,
    screenShareUrl: String,
    onStartScreenShare: () -> Unit,
    onStopScreenShare: () -> Unit,
    onShowQr: (title: String, content: String, address: String) -> Unit,
    onOpenStreamPreview: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current

    val castResolution by SettingsManager.screenCastResolution
    val castFps by SettingsManager.screenCastFps
    val castQuality by SettingsManager.screenCastQuality
    val castRotation by SettingsManager.screenCastRotation
    val castAudio by SettingsManager.screenCastAudio

    fun applyScreenStreamParams(
        resolution: String = castResolution,
        fps: Int = castFps,
        quality: Int = castQuality,
        rotation: Int = castRotation,
        audio: Boolean = castAudio
    ) {
        SettingsManager.setScreenCastParams(
            context = context,
            resolution = resolution,
            fps = fps,
            rotation = rotation,
            audio = audio,
            quality = quality
        )
    }

    val engineCard: @Composable () -> Unit = {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = cs.surfaceContainerLow,
            border = BorderStroke(
                width = 1.dp,
                color = if (isScreenShareRunning) cs.primary.copy(alpha = 0.4f) else cs.outlineVariant.copy(alpha = 0.25f)
            )
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(if (isScreenShareRunning) Color(0xFF10B981) else cs.outlineVariant)
                        )
                        Text(
                            text = "Screen Share",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface,
                            maxLines = 1
                        )
                    }

                    Button(
                        onClick = if (isScreenShareRunning) onStopScreenShare else onStartScreenShare,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isScreenShareRunning) cs.errorContainer else cs.primary,
                            contentColor = if (isScreenShareRunning) cs.onErrorContainer else cs.onPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                        modifier = Modifier
                            .height(38.dp.scaled(uiScale))
                            .testTag("http_screenshare_toggle_btn")
                    ) {
                        Text(
                            text = if (isScreenShareRunning) "Stop" else "Start",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Dedicated Full-Width Endpoint Pill with Horizontal Scroll
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = cs.surfaceContainerHighest.copy(alpha = 0.55f)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = screenShareUrl,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            fontWeight = FontWeight.SemiBold,
                            color = if (isScreenShareRunning) cs.primary else cs.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }

                // Clean Grouped Action Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ResponsiveAdaptiveActionButton(
                        icon = Icons.Default.ContentCopy,
                        mediumLabel = "Copy",
                        largeLabel = "Copy URL",
                        onClick = {
                            copyToClipboard(context, "Screen Share URL", screenShareUrl)
                            Toast.makeText(context, "Screen Share URL copied", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp.scaled(uiScale))
                    )

                    ResponsiveAdaptiveActionButton(
                        icon = Icons.Default.QrCode2,
                        mediumLabel = "QR",
                        largeLabel = "Show QR",
                        onClick = { onShowQr("Screen Share QR", screenShareUrl, screenShareUrl) },
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp.scaled(uiScale))
                    )

                    ResponsiveAdaptiveActionButton(
                        icon = Icons.Default.Visibility,
                        mediumLabel = "View",
                        largeLabel = "View Stream",
                        onClick = onOpenStreamPreview,
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp.scaled(uiScale))
                    )
                }
            }
        }
    }

    val tuningCard: @Composable () -> Unit = {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = cs.surfaceContainerLow,
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f))
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Stream Settings",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface,
                    maxLines = 1
                )

                StreamTuningRow(
                    title = "Resolution",
                    options = listOf("480p" to "480p", "720p" to "720p", "1080p" to "1080p"),
                    selectedValue = castResolution,
                    onSelect = { applyScreenStreamParams(resolution = it) }
                )

                StreamTuningRow(
                    title = "Rotation",
                    options = listOf("0°" to 0, "90°" to 90, "180°" to 180, "270°" to 270),
                    selectedValue = castRotation,
                    onSelect = { applyScreenStreamParams(rotation = it) }
                )

                StreamTuningRow(
                    title = "FPS",
                    options = listOf("10" to 10, "15" to 15, "24" to 24, "30" to 30),
                    selectedValue = castFps,
                    onSelect = { applyScreenStreamParams(fps = it) }
                )

                StreamTuningRow(
                    title = "Quality",
                    options = listOf("60%" to 60, "75%" to 75, "90%" to 90),
                    selectedValue = castQuality,
                    onSelect = { applyScreenStreamParams(quality = it) }
                )

                MinimalSwitchRow(
                    label = "Device Audio",
                    checked = castAudio,
                    onCheckedChange = { applyScreenStreamParams(audio = it) },
                    testTag = "http_screenshare_audio_switch"
                )
            }
        }
    }

    if (isWideScreen) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(modifier = Modifier.weight(1f)) { engineCard() }
            Box(modifier = Modifier.weight(1f)) { tuningCard() }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            engineCard()
            tuningCard()
        }
    }
}

@Composable
private fun MinimalSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cs.surfaceContainerHighest.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurface,
                maxLines = 1
            )
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.testTag(testTag)
            )
        }
    }
}

@Composable
private fun HttpModePill(
    icon: ImageVector,
    mediumLabel: String,
    largeLabel: String = mediumLabel,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) cs.primary else cs.surfaceContainerHighest.copy(alpha = 0.65f),
        contentColor = if (selected) cs.onPrimary else cs.onSurfaceVariant,
        modifier = modifier.height(38.dp.scaled(uiScale))
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            val showIconOnly = maxWidth < 68.dp
            val showIconAndText = maxWidth >= 122.dp
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                when {
                    showIconOnly -> {
                        Icon(
                            imageVector = icon,
                            contentDescription = largeLabel,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    showIconAndText -> {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = largeLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                    }
                    else -> {
                        Text(
                            text = mediumLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> StreamTuningRow(
    title: String,
    options: List<Pair<String, T>>,
    selectedValue: T,
    onSelect: (T) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurfaceVariant,
            modifier = Modifier.width(76.dp.scaled(uiScale)),
            maxLines = 1
        )

        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { (label, value) ->
                val isSelected = value == selectedValue
                Surface(
                    onClick = { onSelect(value) },
                    shape = CircleShape,
                    color = if (isSelected) cs.primary else cs.surfaceContainerHighest.copy(alpha = 0.65f),
                    contentColor = if (isSelected) cs.onPrimary else cs.onSurfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .height(32.dp.scaled(uiScale))
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun HttpWorkspacePreviewCard(
    context: Context,
    isHttpRunning: Boolean,
    localPreviewUrl: String,
    externalUrl: String,
    previewRouteIndex: Int,
    onPreviewRouteChange: (Int) -> Unit,
    reloadNonce: Int,
    onReload: () -> Unit,
    onStartHttp: () -> Unit,
    isCustomWebsiteOnly: Boolean = false
) {
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var desktopViewport by remember { mutableStateOf(false) }

    LaunchedEffect(isHttpRunning, localPreviewUrl, reloadNonce) {
        if (isHttpRunning) {
            webViewRef?.loadUrl(localPreviewUrl)
        }
    }

    LaunchedEffect(desktopViewport) {
        webViewRef?.let { wv ->
            wv.settings.userAgentString = if (desktopViewport) {
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
            } else {
                WebSettings.getDefaultUserAgent(context)
            }
            if (isHttpRunning) wv.reload()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 460.dp, max = 660.dp),
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isCustomWebsiteOnly) {
                    RoutePreviewPill(
                        label = "Mobile View",
                        selected = !desktopViewport,
                        onClick = { desktopViewport = false },
                        tag = "http_preview_viewport_mobile"
                    )
                    RoutePreviewPill(
                        label = "Desktop View",
                        selected = desktopViewport,
                        onClick = { desktopViewport = true },
                        tag = "http_preview_viewport_desktop"
                    )
                } else {
                    RoutePreviewPill(
                        label = "Portal",
                        selected = previewRouteIndex == 1 || previewRouteIndex == 0,
                        onClick = { onPreviewRouteChange(1) },
                        tag = "http_preview_route_portal"
                    )
                    RoutePreviewPill(
                        label = "Screen",
                        selected = previewRouteIndex == 2,
                        onClick = { onPreviewRouteChange(2) },
                        tag = "http_preview_route_screen"
                    )
                    RoutePreviewPill(
                        label = "SyncPlay",
                        selected = previewRouteIndex == 3,
                        onClick = { onPreviewRouteChange(3) },
                        tag = "http_preview_route_syncplay"
                    )
                    RoutePreviewPill(
                        label = "Mini-Apps",
                        selected = previewRouteIndex == 4,
                        onClick = { onPreviewRouteChange(4) },
                        tag = "http_preview_route_miniapps"
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cs.surfaceContainerHighest.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isHttpRunning) externalUrl else "Offline",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        color = if (isHttpRunning) cs.primary else cs.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IconButton(
                            onClick = onReload,
                            enabled = isHttpRunning,
                            modifier = Modifier
                                .size(30.dp.scaled(uiScale))
                                .testTag("http_preview_reload_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Reload Preview",
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        FilledTonalButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(externalUrl)).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                }
                            },
                            enabled = isHttpRunning,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(28.dp.scaled(uiScale))
                                .testTag("http_open_browser_button")
                        ) {
                            Text("Open", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(cs.surfaceContainerLowest),
                contentAlignment = Alignment.Center
            ) {
                if (isHttpRunning) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    mediaPlaybackRequiresUserGesture = false
                                    loadWithOverviewMode = true
                                    useWideViewPort = true
                                    cacheMode = WebSettings.LOAD_NO_CACHE
                                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                                }
                                webChromeClient = WebChromeClient()
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean = false
                                }
                                loadUrl(localPreviewUrl)
                                webViewRef = this
                            }
                        },
                        update = { view ->
                            webViewRef = view
                        }
                    )
                } else {
                    Button(
                        onClick = onStartHttp,
                        shape = CircleShape,
                        modifier = Modifier.height(40.dp.scaled(uiScale))
                    ) {
                        Text("Start Web Server", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun RoutePreviewPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) cs.primary else cs.surfaceContainerHighest.copy(alpha = 0.6f),
        contentColor = if (selected) cs.onPrimary else cs.onSurfaceVariant,
        modifier = Modifier
            .height(32.dp.scaled(uiScale))
            .testTag(tag)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600
    val mins = (totalSec % 3600) / 60
    val secs = totalSec % 60
    return if (hrs > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

/**
 * Shared Pixel-Minimalist SyncPlay Control Card used inside OmniOS Casting.
 */
@Composable
fun SyncPlayControlCard(
    syncState: SyncPlayRoomState,
    livePositionMs: Long,
    syncPlayWebUrl: String,
    isCastingContext: Boolean = false,
    onPickMediaFile: () -> Unit,
    onShowSyncQr: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val uiScale = LocalUiScale.current

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (syncState.isActive) Color(0xFF10B981) else cs.outlineVariant)
                    )
                    Text(
                        text = "SyncPlay",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = onPickMediaFile,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(34.dp.scaled(uiScale))
                    ) {
                        Text(
                            text = if (syncState.isActive) "Change" else "Select Media",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }

                    FilledTonalButton(
                        onClick = onShowSyncQr,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(34.dp.scaled(uiScale))
                    ) {
                        Text("QR", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }

                    if (syncState.isActive) {
                        Button(
                            onClick = { SyncPlayManager.stopSession(clearMediaHistory = true) },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = cs.errorContainer,
                                contentColor = cs.onErrorContainer
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier.height(34.dp.scaled(uiScale))
                        ) {
                            Text("Stop", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }

            if (syncState.isActive) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatDurationMs(livePositionMs),
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        fontWeight = FontWeight.Bold,
                        color = cs.primary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                SyncPlayManager.triggerScheduledCommand(
                                    context = context,
                                    action = "SEEK",
                                    targetPositionMs = (livePositionMs - 10_000L).coerceAtLeast(0L)
                                )
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(32.dp.scaled(uiScale))
                        ) {
                            Text("-10s", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = {
                                SyncPlayManager.triggerScheduledCommand(
                                    context = context,
                                    action = if (syncState.isPlaying) "PAUSE" else "PLAY",
                                    targetPositionMs = livePositionMs
                                )
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                            modifier = Modifier.height(32.dp.scaled(uiScale))
                        ) {
                            Text(if (syncState.isPlaying) "Pause" else "Play", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                        FilledTonalButton(
                            onClick = {
                                SyncPlayManager.triggerScheduledCommand(
                                    context = context,
                                    action = "SEEK",
                                    targetPositionMs = livePositionMs + 10_000L
                                )
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(32.dp.scaled(uiScale))
                        ) {
                            Text("+10s", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
