package com.troikoss.continuum_explorer.ui.components

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.troikoss.continuum_explorer.managers.FtpBucketManager
import com.troikoss.continuum_explorer.managers.FtpHostedMode
import com.troikoss.continuum_explorer.managers.SettingsManager
import com.troikoss.continuum_explorer.model.ScreenSize
import com.troikoss.continuum_explorer.server.ActiveHostingMode
import com.troikoss.continuum_explorer.server.ContinuumHubService
import com.troikoss.continuum_explorer.server.ServerManager
import com.troikoss.continuum_explorer.server.SyncPlayManager
import com.troikoss.continuum_explorer.server.omnios.OmniOSAdminConfigStore
import com.troikoss.continuum_explorer.server.omnios.OmniOSPairingManager
import com.troikoss.continuum_explorer.ui.components.hosting.HostingCastingTab
import com.troikoss.continuum_explorer.ui.components.hosting.HostingFtpTab
import com.troikoss.continuum_explorer.ui.components.hosting.HostingHttpTab
import com.troikoss.continuum_explorer.ui.components.hosting.HostingWebServiceMode
import com.troikoss.continuum_explorer.ui.components.hosting.OmniOSFullscreenSurface
import com.troikoss.continuum_explorer.ui.components.hosting.QrDisplayPopupDialog
import com.troikoss.continuum_explorer.ui.components.suite.SingleRowCommandBar
import com.troikoss.continuum_explorer.utils.FileExplorerState
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

private data class QrPopupPayload(
    val title: String,
    val qrContent: String,
    val displayAddress: String
)

/**
 * Minimalist Material 3 **Hosting** Hub Shell.
 *
 * Clearly differentiates 5 local network services:
 * - Service 0: **Web & Portal** (`HostingHttpTab` with `WEB_PORTAL` — Static Website Folder or Web File Portal + Mini-Apps Studio)
 * - Service 1: **FTP Server** (`HostingFtpTab` — RFC 959 FTP file transfer + modal Files & Scope selector)
 * - Service 2: **SyncPlay** (`HostingHttpTab` with `SYNC_PLAY` — Group watch/listen party with optional PIN & host transport controls)
 * - Service 3: **Screen Share** (`HostingHttpTab` with `SCREEN_SHARE` — Live browser MJPEG screen & audio streamer)
 * - Service 4: **OmniOS Cast** (`HostingCastingTab` — Wireless & wired desktop casting + receiver mode)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FtpServerSettingsPanel(
    appState: FileExplorerState,
    modifier: Modifier = Modifier,
    onMenuClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val cs = MaterialTheme.colorScheme

    val isFullScreen by SettingsManager.isFullScreenTabBarHidden

    val unifiedState by ServerManager.state.collectAsState()
    val syncRoomState by SyncPlayManager.roomState.collectAsState()
    val activeReceiverSession by OmniOSPairingManager.activeReceiverSession.collectAsState()

    var builtInScreenUrl by remember { mutableStateOf<String?>(null) }

    // Full-bleed DeX-style OmniOS surface takes over the entire viewport for Built-In Screen or Receiver Mode
    if (activeReceiverSession != null) {
        val rx = activeReceiverSession!!
        OmniOSFullscreenSurface(
            url = rx.castUrl,
            sessionLabel = rx.hostDeviceName,
            onExit = { OmniOSPairingManager.disconnectReceiverSession() },
            modifier = modifier
        )
        return
    }
    if (builtInScreenUrl != null) {
        OmniOSFullscreenSurface(
            url = builtInScreenUrl!!,
            sessionLabel = "OmniOS",
            onExit = { builtInScreenUrl = null },
            modifier = modifier
        )
        return
    }

    LaunchedEffect(Unit) {
        FtpBucketManager.initialize(context)
        OmniOSAdminConfigStore.init(context)
        ServerManager.refreshIpAddress()
    }

    // Initial tab follows active service if already running
    var selectedTab by remember {
        mutableIntStateOf(
            when {
                syncRoomState.isActive -> 2
                unifiedState.isScreenCasting -> 3
                unifiedState.activeHostingMode == ActiveHostingMode.CASTING -> 4
                unifiedState.activeHostingMode == ActiveHostingMode.FTP -> 1
                else -> 0
            }
        )
    }

    // Persisted FTP & HTTP settings
    val savedPort by SettingsManager.ftpPort
    val savedAnonymous by SettingsManager.isFtpAnonymousAllowed
    val savedUsername by SettingsManager.ftpUsername
    val savedPassword by SettingsManager.ftpPassword
    val savedHostedMode by SettingsManager.ftpHostedMode
    val savedHostedPath by SettingsManager.ftpHostedPath
    val savedUploadPass by SettingsManager.ftpUploadPassword
    val savedAllowUpload by SettingsManager.ftpAllowUpload
    val savedUploadFolder by SettingsManager.ftpUploadFolderPath
    val savedHttpWebsitePath by SettingsManager.httpWebsitePath
    val savedHttpRequireAuth by SettingsManager.httpWebsiteRequireAuth
    val savedHttpPin by SettingsManager.httpWebsiteAccessPin
    val savedHttpPort by SettingsManager.httpPort

    var portInput by remember(savedPort) { mutableStateOf(savedPort.toString()) }
    var httpPortInput by remember(savedHttpPort) { mutableStateOf(savedHttpPort.toString()) }
    var isAnonymousAccess by remember(savedAnonymous) { mutableStateOf(savedAnonymous) }
    var usernameInput by remember(savedUsername) { mutableStateOf(savedUsername) }
    var passwordInput by remember(savedPassword) { mutableStateOf(savedPassword) }
    var uploadPasswordInput by remember(savedUploadPass) { mutableStateOf(savedUploadPass) }
    var allowUploads by remember(savedAllowUpload) { mutableStateOf(savedAllowUpload) }
    var uploadFolderPath by remember(savedUploadFolder) {
        mutableStateOf(
            savedUploadFolder.ifBlank {
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
            }
        )
    }
    var hostedMode by remember(savedHostedMode) { mutableStateOf(savedHostedMode) }
    var customFolderPath by remember(savedHostedPath) { mutableStateOf(savedHostedPath) }
    var websiteTargetPath by remember(savedHttpWebsitePath) { mutableStateOf(savedHttpWebsitePath) }
    var httpRequireAuth by remember(savedHttpRequireAuth) { mutableStateOf(savedHttpRequireAuth) }
    var httpAccessPin by remember(savedHttpPin) { mutableStateOf(savedHttpPin) }

    val hasUnsavedFtpChanges = remember(
        portInput, savedPort,
        isAnonymousAccess, savedAnonymous,
        usernameInput, savedUsername,
        passwordInput, savedPassword,
        uploadPasswordInput, savedUploadPass,
        allowUploads, savedAllowUpload,
        uploadFolderPath, savedUploadFolder,
        hostedMode, savedHostedMode,
        customFolderPath, savedHostedPath
    ) {
        (portInput.toIntOrNull() ?: 2121) != savedPort ||
            isAnonymousAccess != savedAnonymous ||
            usernameInput != savedUsername ||
            passwordInput != savedPassword ||
            uploadPasswordInput != savedUploadPass ||
            allowUploads != savedAllowUpload ||
            uploadFolderPath != savedUploadFolder.ifBlank {
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
            } ||
            hostedMode != savedHostedMode ||
            customFolderPath != savedHostedPath
    }

    // Live uptime & SyncPlay position ticker
    var uptimeFormatted by remember { mutableStateOf("00:00:00") }
    var liveSyncPosMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(unifiedState.isAnyRunning, unifiedState.hubStartedAtMillis, syncRoomState.isActive, syncRoomState.isPlaying) {
        if (!unifiedState.isAnyRunning && !syncRoomState.isActive) {
            uptimeFormatted = "00:00:00"
            return@LaunchedEffect
        }
        while (unifiedState.isAnyRunning || syncRoomState.isActive) {
            if (unifiedState.isAnyRunning && unifiedState.hubStartedAtMillis > 0L) {
                val elapsed = ((System.currentTimeMillis() - unifiedState.hubStartedAtMillis) / 1000L).coerceAtLeast(0L)
                uptimeFormatted = String.format(Locale.US, "%02d:%02d:%02d", elapsed / 3600, (elapsed % 3600) / 60, elapsed % 60)
            } else {
                uptimeFormatted = "00:00:00"
            }
            if (syncRoomState.isActive) {
                liveSyncPosMs = syncRoomState.currentPositionMs()
            }
            delay(if (syncRoomState.isActive && syncRoomState.isPlaying) 500L else 1000L)
        }
    }

    // Modals & Pickers
    var qrPopup by remember { mutableStateOf<QrPopupPayload?>(null) }
    var showLogsDialog by remember { mutableStateOf(false) }
    var showFtpSharedItemsPicker by remember { mutableStateOf(false) }
    var showCustomFtpFolderPicker by remember { mutableStateOf(false) }
    var showWebsiteSourcePicker by remember { mutableStateOf(false) }
    var showUploadFolderPicker by remember { mutableStateOf(false) }
    var showSyncPlayMediaPicker by remember { mutableStateOf(false) }
    var syncPlayFromCasting by remember { mutableStateOf(false) }
    var showCastAddFilePicker by remember { mutableStateOf(false) }
    var showCastAddFolderPicker by remember { mutableStateOf(false) }

    val serverIp = unifiedState.ipAddress
    val ftpPort = unifiedState.ftp.port.takeIf { it > 0 } ?: savedPort
    val httpPort = unifiedState.http.port.takeIf { it > 0 } ?: savedHttpPort
    val castPort = unifiedState.casting.port.takeIf { it > 0 } ?: SettingsManager.castingPort.value

    val ftpUrl = remember(serverIp, ftpPort) { "ftp://$serverIp:$ftpPort" }
    val httpWebUrl = remember(serverIp, httpPort) { "http://$serverIp:$httpPort" }
    val syncPlayWebUrl = httpWebUrl
    val screenShareWebUrl = httpWebUrl
    val castWebUrl = remember(serverIp, castPort) { "http://$serverIp:$castPort" }

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            if (!unifiedState.isFtpRunning) {
                ServerManager.startFtpServer(context)
            }
            ContinuumHubService.startScreenCast(context, result.resultCode, result.data!!)
            Toast.makeText(context, "Screen Share started inside FTP Portal", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Screen capture permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    fun saveFtpSettings(reloadFtpIfActive: Boolean = false) {
        val p = portInput.toIntOrNull()?.coerceIn(1024, 65535) ?: 2121
        portInput = p.toString()
        SettingsManager.setFtpPort(context, p)
        SettingsManager.setFtpAnonymousAllowed(context, isAnonymousAccess)
        SettingsManager.setFtpCredentials(context, usernameInput, passwordInput)
        SettingsManager.setFtpUploadPassword(context, uploadPasswordInput)
        SettingsManager.setFtpAllowUpload(context, allowUploads)
        SettingsManager.setFtpUploadFolderPath(context, uploadFolderPath)
        SettingsManager.setFtpHostedMode(context, hostedMode, customFolderPath)
        if (reloadFtpIfActive && unifiedState.isFtpRunning) {
            ServerManager.restartFtpServer(context)
        }
    }

    fun saveHttpSettings(reloadHttpIfActive: Boolean = false) {
        val p = httpPortInput.toIntOrNull()?.coerceIn(1024, 65535) ?: ServerManager.DEFAULT_HTTP_PORT
        httpPortInput = p.toString()
        SettingsManager.setHttpPort(context, p)
        SettingsManager.setHttpWebsitePath(context, websiteTargetPath)
        SettingsManager.setHttpWebsiteSecurity(context, httpRequireAuth, httpAccessPin)
        if (reloadHttpIfActive && unifiedState.isHttpRunning) {
            ServerManager.restartHttpServer(context)
        }
    }

    // --- FULL-PAGE & MODAL FILE PICKERS ---
    if (showFtpSharedItemsPicker) {
        FullPageFilePicker(
            title = "Select Shared Files",
            isHtmlMode = false,
            onDismiss = {
                showFtpSharedItemsPicker = false
                if (unifiedState.isFtpRunning) ServerManager.restartFtpServer(context)
            },
            onHtmlSelected = { showFtpSharedItemsPicker = false }
        )
        return
    }

    if (showCustomFtpFolderPicker) {
        InAppFilePickerDialog(
            title = "Select Custom FTP Root Folder",
            selectFolders = true,
            initialDirectory = File(customFolderPath).takeIf { it.exists() } ?: Environment.getExternalStorageDirectory(),
            onDismiss = { showCustomFtpFolderPicker = false },
            onSelected = { folder ->
                customFolderPath = folder.absolutePath
                hostedMode = FtpHostedMode.CUSTOM_FOLDER
                SettingsManager.setFtpHostedMode(context, FtpHostedMode.CUSTOM_FOLDER, folder.absolutePath)
                showCustomFtpFolderPicker = false
                if (unifiedState.isFtpRunning) {
                    ServerManager.restartFtpServer(context)
                }
            }
        )
    }

    if (showWebsiteSourcePicker) {
        FullPageFilePicker(
            title = "Select Website Folder or HTML",
            isHtmlMode = true,
            onDismiss = { showWebsiteSourcePicker = false },
            onHtmlSelected = { selected ->
                websiteTargetPath = selected.absolutePath
                SettingsManager.setHttpWebsitePath(context, selected.absolutePath)
                showWebsiteSourcePicker = false
                if (!unifiedState.isHttpRunning) ServerManager.startHttpServer(context)
                else ServerManager.restartHttpServer(context)
            }
        )
        return
    }

    if (showUploadFolderPicker) {
        InAppFilePickerDialog(
            title = "Upload Dropzone Folder",
            selectFolders = true,
            initialDirectory = File(uploadFolderPath).takeIf { it.exists() } ?: Environment.getExternalStorageDirectory(),
            onDismiss = { showUploadFolderPicker = false },
            onSelected = { folder ->
                uploadFolderPath = folder.absolutePath
                SettingsManager.setFtpUploadFolderPath(context, folder.absolutePath)
                showUploadFolderPicker = false
            }
        )
    }

    if (showSyncPlayMediaPicker) {
        InAppFilePickerDialog(
            title = "Select Media",
            selectFolders = false,
            allowedExtensions = setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "mp3", "wav", "flac", "m4a", "ogg", "aac", "opus"),
            initialDirectory = Environment.getExternalStorageDirectory(),
            onDismiss = { showSyncPlayMediaPicker = false },
            onSelected = { file ->
                showSyncPlayMediaPicker = false
                if (syncPlayFromCasting) {
                    if (!unifiedState.isCastingRunning) {
                        ServerManager.startCastingServer(context, castPort)
                    }
                    SyncPlayManager.loadMediaFile(
                        context = context,
                        file = file,
                        passcode = syncRoomState.passcode,
                        allowGuestControl = syncRoomState.allowGuestControl,
                        requirePasscode = syncRoomState.requirePasscode,
                        autoStartServer = false
                    )
                } else {
                    if (!unifiedState.isFtpRunning) {
                        ServerManager.startFtpServer(context)
                    }
                    SyncPlayManager.loadMediaFile(
                        context = context,
                        file = file,
                        passcode = syncRoomState.passcode,
                        allowGuestControl = syncRoomState.allowGuestControl,
                        requirePasscode = syncRoomState.requirePasscode,
                        autoStartServer = true
                    )
                }
                Toast.makeText(context, "SyncPlay loaded: ${file.name}", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showCastAddFilePicker) {
        InAppFilePickerDialog(
            title = "Share Files for Download",
            selectFolders = false,
            allowMultiSelect = true,
            initialDirectory = Environment.getExternalStorageDirectory(),
            onDismiss = { showCastAddFilePicker = false },
            onSelected = { file ->
                OmniOSAdminConfigStore.addSharedPath(file.absolutePath)
                showCastAddFilePicker = false
            },
            onMultipleSelected = { files ->
                files.forEach { OmniOSAdminConfigStore.addSharedPath(it.absolutePath) }
                showCastAddFilePicker = false
            }
        )
    }

    if (showCastAddFolderPicker) {
        InAppFilePickerDialog(
            title = "Share Folder for Download",
            selectFolders = true,
            initialDirectory = Environment.getExternalStorageDirectory(),
            onDismiss = { showCastAddFolderPicker = false },
            onSelected = { folder ->
                OmniOSAdminConfigStore.addSharedPath(folder.absolutePath)
                showCastAddFolderPicker = false
            }
        )
    }

    val isWebPortalRunning = unifiedState.isHttpRunning
    val isFtpModeOn = unifiedState.isFtpRunning
    val isSyncPlayRunning = syncRoomState.isActive
    val isScreenShareRunning = unifiedState.isScreenCasting
    val isCastModeOn = unifiedState.isCastingRunning

    val isAnyHostingActive = isWebPortalRunning || isFtpModeOn || isSyncPlayRunning || isScreenShareRunning || isCastModeOn

    val activeModeTag = when {
        isCastModeOn -> "CAST ON"
        isScreenShareRunning -> "SCREEN ON"
        isSyncPlayRunning -> "SYNCPLAY ON"
        isWebPortalRunning -> "WEB ON"
        isFtpModeOn -> "FTP ON"
        else -> null
    }
    val liveGreen = Color(0xFF10B981)
    val uiScale = com.troikoss.continuum_explorer.ui.theme.LocalUiScale.current

    var showInterfaceMenu by remember { mutableStateOf(false) }
    var availableInterfaces by remember(serverIp) {
        mutableStateOf(ServerManager.getAvailableNetworkInterfaces())
    }

    fun stopAllActiveServices() {
        if (unifiedState.isScreenCasting) ContinuumHubService.stopScreenCast(context)
        if (syncRoomState.isActive) SyncPlayManager.stopSession(clearMediaHistory = true)
        if (unifiedState.isFtpRunning) ServerManager.stopFtpServer(context, graceful = true)
        if (unifiedState.isHttpRunning) ServerManager.stopHttpServer(context, graceful = true)
        if (unifiedState.isCastingRunning) ServerManager.stopCastingServer(context)
    }

    @Composable
    fun NetworkIpSelectorPill() {
        Box {
            Surface(
                onClick = {
                    availableInterfaces = ServerManager.getAvailableNetworkInterfaces()
                    showInterfaceMenu = true
                },
                shape = CircleShape,
                color = cs.surfaceContainerHigh,
                modifier = Modifier.testTag("hosting_network_interface_chip")
            ) {
                Text(
                    text = serverIp,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.primary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    maxLines = 1
                )
            }

            DropdownMenu(
                expanded = showInterfaceMenu,
                onDismissRequest = { showInterfaceMenu = false },
                shape = RoundedCornerShape(16.dp),
                containerColor = cs.surfaceContainerHigh
            ) {
                availableInterfaces.forEach { netIf ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = netIf.label,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (netIf.ipAddress == serverIp) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        onClick = {
                            showInterfaceMenu = false
                            ServerManager.selectPreferredIpAddress(netIf.ipAddress)
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Refresh IP") },
                    onClick = {
                        showInterfaceMenu = false
                        ServerManager.refreshIpAddress()
                        availableInterfaces = ServerManager.getAvailableNetworkInterfaces()
                    }
                )
            }
        }
    }

    @Composable
    fun HostingModeButton(
        label: String,
        selected: Boolean,
        isRunning: Boolean,
        isVerticalRail: Boolean,
        testTag: String,
        onClick: () -> Unit,
        modifier: Modifier = Modifier
    ) {
        val bgColor = when {
            selected -> cs.primary
            isRunning -> liveGreen.copy(alpha = 0.16f)
            else -> cs.surfaceContainerHigh
        }
        val fgColor = when {
            selected -> cs.onPrimary
            isRunning -> cs.onSurface
            else -> cs.onSurfaceVariant
        }

        Surface(
            onClick = onClick,
            shape = if (isVerticalRail) RoundedCornerShape(16.dp) else CircleShape,
            color = bgColor,
            modifier = modifier
                .height((40 * uiScale).dp)
                .testTag(testTag)
        ) {
            Row(
                modifier = Modifier
                    .then(if (isVerticalRail) Modifier.fillMaxWidth() else Modifier)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (isVerticalRail) Arrangement.SpaceBetween else Arrangement.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected || isRunning) FontWeight.Bold else FontWeight.SemiBold,
                    color = fgColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip
                )
                if (isRunning) {
                    Spacer(modifier = Modifier.width(5.dp))
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (selected) cs.onPrimary else liveGreen)
                    )
                }
            }
        }
    }

    @Composable
    fun MobileServicePillsRow(modifier: Modifier = Modifier) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HostingModeButton(
                label = "Web",
                selected = selectedTab == 0,
                isRunning = isWebPortalRunning,
                isVerticalRail = false,
                testTag = "hosting_tab_http",
                onClick = { selectedTab = 0 },
                modifier = Modifier.widthIn(min = 74.dp)
            )
            HostingModeButton(
                label = "FTP",
                selected = selectedTab == 1,
                isRunning = isFtpModeOn,
                isVerticalRail = false,
                testTag = "hosting_tab_ftp",
                onClick = { selectedTab = 1 },
                modifier = Modifier.widthIn(min = 74.dp)
            )
            HostingModeButton(
                label = "SyncPlay",
                selected = selectedTab == 2,
                isRunning = isSyncPlayRunning,
                isVerticalRail = false,
                testTag = "hosting_tab_syncplay",
                onClick = { selectedTab = 2 },
                modifier = Modifier.widthIn(min = 92.dp)
            )
            HostingModeButton(
                label = "Screen",
                selected = selectedTab == 3,
                isRunning = isScreenShareRunning,
                isVerticalRail = false,
                testTag = "hosting_tab_screenshare",
                onClick = { selectedTab = 3 },
                modifier = Modifier.widthIn(min = 82.dp)
            )
            HostingModeButton(
                label = "Cast",
                selected = selectedTab == 4,
                isRunning = isCastModeOn,
                isVerticalRail = false,
                testTag = "hosting_tab_casting",
                onClick = { selectedTab = 4 },
                modifier = Modifier.widthIn(min = 74.dp)
            )
        }
    }

    @Composable
    fun TabletServiceRail(activeClientCount: Int, modifier: Modifier = Modifier) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cs.surfaceContainerLow,
            modifier = modifier
                .width(184.dp)
                .fillMaxHeight()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HostingModeButton(
                    label = "Web Server",
                    selected = selectedTab == 0,
                    isRunning = isWebPortalRunning,
                    isVerticalRail = true,
                    testTag = "hosting_tab_http",
                    onClick = { selectedTab = 0 },
                    modifier = Modifier.fillMaxWidth()
                )
                HostingModeButton(
                    label = "FTP Server",
                    selected = selectedTab == 1,
                    isRunning = isFtpModeOn,
                    isVerticalRail = true,
                    testTag = "hosting_tab_ftp",
                    onClick = { selectedTab = 1 },
                    modifier = Modifier.fillMaxWidth()
                )
                HostingModeButton(
                    label = "SyncPlay",
                    selected = selectedTab == 2,
                    isRunning = isSyncPlayRunning,
                    isVerticalRail = true,
                    testTag = "hosting_tab_syncplay",
                    onClick = { selectedTab = 2 },
                    modifier = Modifier.fillMaxWidth()
                )
                HostingModeButton(
                    label = "Screen Share",
                    selected = selectedTab == 3,
                    isRunning = isScreenShareRunning,
                    isVerticalRail = true,
                    testTag = "hosting_tab_screenshare",
                    onClick = { selectedTab = 3 },
                    modifier = Modifier.fillMaxWidth()
                )
                HostingModeButton(
                    label = "Desktop Cast",
                    selected = selectedTab == 4,
                    isRunning = isCastModeOn,
                    isVerticalRail = true,
                    testTag = "hosting_tab_casting",
                    onClick = { selectedTab = 4 },
                    modifier = Modifier.fillMaxWidth()
                )

                if (selectedTab == 0 || selectedTab == 1) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = cs.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Presets",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurfaceVariant
                            )
                            FilledTonalButton(
                                onClick = {
                                    allowUploads = true
                                    isAnonymousAccess = true
                                    httpRequireAuth = false
                                    websiteTargetPath = ""
                                    SettingsManager.setHttpWebsitePath(context, "")
                                    SettingsManager.setHttpWebsiteSecurity(context, false, httpAccessPin)
                                    SettingsManager.setFtpAllowUpload(context, true)
                                    SettingsManager.setFtpAnonymousAllowed(context, true)
                                    Toast.makeText(context, "Public Dropzone applied", Toast.LENGTH_SHORT).show()
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(34.dp)
                            ) {
                                Text("Dropzone", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            }
                            FilledTonalButton(
                                onClick = {
                                    if (selectedTab == 0) showWebsiteSourcePicker = true else showCustomFtpFolderPicker = true
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(34.dp)
                            ) {
                                Text("Static Site", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            }
                            FilledTonalButton(
                                onClick = {
                                    httpRequireAuth = true
                                    if (httpAccessPin.isBlank()) httpAccessPin = "2468"
                                    isAnonymousAccess = false
                                    allowUploads = false
                                    hostedMode = FtpHostedMode.BATCH_FILES
                                    SettingsManager.setHttpWebsiteSecurity(context, true, httpAccessPin)
                                    SettingsManager.setFtpAnonymousAllowed(context, false)
                                    SettingsManager.setFtpAllowUpload(context, false)
                                    SettingsManager.setFtpHostedMode(context, FtpHostedMode.BATCH_FILES, customFolderPath)
                                    Toast.makeText(context, "Private Vault (PIN $httpAccessPin)", Toast.LENGTH_SHORT).show()
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(34.dp)
                            ) {
                                Text("Private Vault", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = isAnyHostingActive) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = liveGreen.copy(alpha = 0.12f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hosting_active_stats_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "$uptimeFormatted • $activeClientCount Clients",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = liveGreen
                            )
                            FilledTonalButton(
                                onClick = { showLogsDialog = true },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(32.dp)
                            ) {
                                Text("Activity", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            }
                            FilledTonalButton(
                                onClick = { stopAllActiveServices() },
                                shape = CircleShape,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = cs.errorContainer,
                                    contentColor = cs.onErrorContainer
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(32.dp)
                                    .testTag("hosting_stop_all_button")
                            ) {
                                Text("Stop All", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun HostingTopBar(isWideScreen: Boolean) {
        val isFullScreenTabHidden by SettingsManager.isFullScreenTabBarHidden
        val powerManager = remember(context) {
            context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        }
        val isIgnoringBatteryOpt = remember(isAnyHostingActive) {
            runCatching { powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: true }.getOrDefault(true)
        }

        SingleRowCommandBar(
            navigationContent = {
                val showMenuIcon = isFullScreenTabHidden &&
                    (appState.getScreenSize() == ScreenSize.SMALL ||
                        SettingsManager.isWideSidebarCollapsed.value)
                if (showMenuIcon) {
                    IconButton(
                        onClick = onMenuClick,
                        modifier = Modifier.testTag("hosting_menu_button")
                    ) {
                        Icon(Icons.Default.Menu, contentDescription = "Navigation Sidebar")
                    }
                } else {
                    Spacer(modifier = Modifier.width(6.dp))
                }
            },
            titleContent = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isAnyHostingActive) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(liveGreen)
                        )
                    }
                    if (isWideScreen || !isAnyHostingActive) {
                        Text(
                            text = "Hosting",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                    NetworkIpSelectorPill()
                }
            },
            centerContent = {},
            actionsContent = {
                if (isAnyHostingActive) {
                    if (!isIgnoringBatteryOpt) {
                        FilledTonalButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                            data = Uri.parse("package:${context.packageName}")
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                }.onFailure {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        )
                                    }
                                }
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(32.dp)
                                .testTag("hosting_battery_opt_button")
                        ) {
                            Text("Keep Alive", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                    if (!isWideScreen) {
                        FilledTonalButton(
                            onClick = { stopAllActiveServices() },
                            shape = CircleShape,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = cs.errorContainer,
                                contentColor = cs.onErrorContainer
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(32.dp)
                                .testTag("hosting_top_stop_all_button")
                        ) {
                            Text("Stop All", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        IconButton(
                            onClick = { showLogsDialog = true },
                            modifier = Modifier.testTag("hosting_logs_button")
                        ) {
                            Icon(Icons.Default.Assessment, contentDescription = "Activity Logs", tint = cs.onSurfaceVariant)
                        }
                    }
                    IconButton(
                        onClick = {
                            qrPopup = when (selectedTab) {
                                0 -> QrPopupPayload("Web QR", httpWebUrl, httpWebUrl)
                                1 -> QrPopupPayload("FTP QR", ftpUrl, ftpUrl)
                                2 -> QrPopupPayload("SyncPlay QR", syncPlayWebUrl, syncPlayWebUrl)
                                3 -> QrPopupPayload("Screen QR", screenShareWebUrl, screenShareWebUrl)
                                else -> QrPopupPayload("Host QR", OmniOSPairingManager.buildHostQrPayload(castPort), castWebUrl)
                            }
                        },
                        modifier = Modifier.testTag("hosting_quick_qr_button")
                    ) {
                        Icon(Icons.Default.QrCode2, contentDescription = "Quick QR", tint = cs.primary)
                    }
                }
                IconButton(
                    onClick = { SettingsManager.toggleFullScreenTabBar() },
                    modifier = Modifier.testTag("hosting_fullscreen_button")
                ) {
                    Icon(
                        imageVector = if (isFullScreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        contentDescription = if (isFullScreen) "Exit Fullscreen" else "Fullscreen"
                    )
                }
            }
        )
    }

    @Composable
    fun ActiveServiceWorkspace(isWideScreen: Boolean) {
        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "HostingServiceTabTransition"
        ) { tab ->
            when (tab) {
                0, 2, 3 -> {
                    val webServiceMode = when (tab) {
                        2 -> HostingWebServiceMode.SYNC_PLAY
                        3 -> HostingWebServiceMode.SCREEN_SHARE
                        else -> HostingWebServiceMode.WEB_PORTAL
                    }
                    HostingHttpTab(
                        isWideScreen = isWideScreen,
                        isHttpRunning = unifiedState.isHttpRunning,
                        httpPort = httpPort,
                        httpPortInput = httpPortInput,
                        onHttpPortChange = { httpPortInput = it },
                        httpPortalUrl = httpWebUrl,
                        screenShareUrl = screenShareWebUrl,
                        syncPlayUrl = syncPlayWebUrl,
                        websiteTargetPath = websiteTargetPath,
                        onSelectWebsiteSource = { showWebsiteSourcePicker = true },
                        onClearWebsiteSource = {
                            websiteTargetPath = ""
                            SettingsManager.setHttpWebsitePath(context, "")
                            if (unifiedState.isHttpRunning) ServerManager.restartHttpServer(context)
                        },
                        httpRequireAuth = httpRequireAuth,
                        onHttpRequireAuthChange = {
                            httpRequireAuth = it
                            SettingsManager.setHttpWebsiteSecurity(context, it, httpAccessPin)
                        },
                        httpAccessPin = httpAccessPin,
                        onHttpAccessPinChange = {
                            httpAccessPin = it
                            SettingsManager.setHttpWebsiteSecurity(context, httpRequireAuth, it)
                        },
                        onStartHttp = {
                            saveHttpSettings(reloadHttpIfActive = false)
                            ServerManager.startHttpServer(context)
                        },
                        onStopHttp = {
                            ServerManager.stopHttpServer(context, graceful = true)
                        },
                        onApplyHttpConfig = {
                            saveHttpSettings(reloadHttpIfActive = true)
                            Toast.makeText(context, "HTTP configuration applied", Toast.LENGTH_SHORT).show()
                        },
                        isScreenShareRunning = unifiedState.isScreenCasting,
                        onStartScreenShare = {
                            try {
                                val projectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                                screenCaptureLauncher.launch(projectionManager.createScreenCaptureIntent())
                            } catch (e: Exception) {
                                Toast.makeText(context, "Screen Share unavailable: ${e.message}", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onStopScreenShare = {
                            ContinuumHubService.stopScreenCast(context)
                            Toast.makeText(context, "Screen Share stopped", Toast.LENGTH_SHORT).show()
                        },
                        syncRoomState = syncRoomState,
                        liveSyncPosMs = liveSyncPosMs,
                        onSelectSyncPlayMedia = {
                            syncPlayFromCasting = false
                            showSyncPlayMediaPicker = true
                        },
                        onStopSyncPlay = {
                            SyncPlayManager.stopSession(clearMediaHistory = true)
                            Toast.makeText(context, "SyncPlay room closed", Toast.LENGTH_SHORT).show()
                        },
                        onShowQr = { title, content, label ->
                            qrPopup = QrPopupPayload(title, content, label)
                        },
                        isLockedByFtp = unifiedState.isFtpExclusiveLockActive,
                        onStopFtpToUnlock = {
                            ServerManager.stopFtpServer(context, graceful = true)
                        },
                        serviceMode = webServiceMode
                    )
                }

                1 -> HostingFtpTab(
                    isWideScreen = isWideScreen,
                    isFtpRunning = unifiedState.isFtpRunning,
                    ftpUrl = ftpUrl,
                    portInput = portInput,
                    onPortChange = { portInput = it },
                    isAnonymousAccess = isAnonymousAccess,
                    onAnonymousChange = { isAnonymousAccess = it },
                    usernameInput = usernameInput,
                    onUsernameChange = { usernameInput = it },
                    passwordInput = passwordInput,
                    onPasswordChange = { passwordInput = it },
                    hostedMode = hostedMode,
                    onHostedModeChange = { mode ->
                        hostedMode = mode
                        if (mode == FtpHostedMode.CUSTOM_FOLDER && customFolderPath.isBlank()) {
                            showCustomFtpFolderPicker = true
                        } else {
                            SettingsManager.setFtpHostedMode(context, mode, customFolderPath)
                            if (unifiedState.isFtpRunning) ServerManager.restartFtpServer(context)
                        }
                    },
                    customFolderPath = customFolderPath,
                    onSelectCustomFolder = { showCustomFtpFolderPicker = true },
                    onOpenBatchPicker = {
                        hostedMode = FtpHostedMode.BATCH_FILES
                        SettingsManager.setFtpHostedMode(context, FtpHostedMode.BATCH_FILES, customFolderPath)
                        showFtpSharedItemsPicker = true
                    },
                    allowUploads = allowUploads,
                    onAllowUploadsChange = {
                        allowUploads = it
                        SettingsManager.setFtpAllowUpload(context, it)
                        if (unifiedState.isFtpRunning) ServerManager.restartFtpServer(context)
                    },
                    uploadPasswordInput = uploadPasswordInput,
                    onUploadPasswordChange = {
                        uploadPasswordInput = it
                        SettingsManager.setFtpUploadPassword(context, it)
                    },
                    uploadFolderPath = uploadFolderPath,
                    onSelectUploadFolder = { showUploadFolderPicker = true },
                    hasUnsavedChanges = hasUnsavedFtpChanges,
                    onStartFtp = {
                        saveFtpSettings(reloadFtpIfActive = false)
                        ServerManager.startFtpServer(context)
                    },
                    onStopFtp = {
                        ServerManager.stopFtpServer(context, graceful = true)
                    },
                    onApplyAndRestartFtp = {
                        saveFtpSettings(reloadFtpIfActive = true)
                        Toast.makeText(context, "FTP configuration saved", Toast.LENGTH_SHORT).show()
                    },
                    onShowQr = { title, content, address ->
                        qrPopup = QrPopupPayload(title, content, address)
                    },
                    onShowLogs = { showLogsDialog = true },
                    portalWebUrl = httpWebUrl,
                    isScreenShareRunning = unifiedState.isScreenCasting,
                    onStartScreenShare = {
                        try {
                            val projectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                            screenCaptureLauncher.launch(projectionManager.createScreenCaptureIntent())
                        } catch (e: Exception) {
                            Toast.makeText(context, "Screen Share unavailable: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onStopScreenShare = {
                        ContinuumHubService.stopScreenCast(context)
                        Toast.makeText(context, "Screen Share stopped", Toast.LENGTH_SHORT).show()
                    },
                    syncRoomState = syncRoomState,
                    liveSyncPosMs = liveSyncPosMs,
                    onSelectSyncPlayMedia = {
                        syncPlayFromCasting = false
                        showSyncPlayMediaPicker = true
                    }
                )

                else -> HostingCastingTab(
                    isWideScreen = isWideScreen,
                    unifiedState = unifiedState,
                    syncState = syncRoomState,
                    liveSyncPosMs = liveSyncPosMs,
                    onShowQr = { title, qrContent, displayAddress ->
                        qrPopup = QrPopupPayload(title, qrContent, displayAddress)
                    },
                    onLaunchBuiltInScreen = { url ->
                        builtInScreenUrl = url
                    },
                    onAddSharedFile = { showCastAddFilePicker = true },
                    onAddSharedFolder = { showCastAddFolderPicker = true },
                    onPickSyncPlayMedia = {
                        syncPlayFromCasting = true
                        showSyncPlayMediaPicker = true
                    }
                )
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(cs.surface)
    ) {
        // Treat foldables (maxWidth >= 600.dp) and tablets with a distinct 2-pane rail + multi-column dashboard layout
        val isTabletOrFoldable = maxWidth >= 600.dp
        val activeClientCount = ContinuumHubService.clientSessions.size

        Column(
            modifier = Modifier
                .fillMaxSize()
                .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
        ) {
            HostingTopBar(isWideScreen = isTabletOrFoldable)

            if (isTabletOrFoldable) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    TabletServiceRail(activeClientCount = activeClientCount)

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(scrollState)
                            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (unifiedState.lastGlobalError != null) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = cs.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = unifiedState.lastGlobalError!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }

                        ActiveServiceWorkspace(isWideScreen = true)
                        Spacer(modifier = Modifier.height(20.dp))
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MobileServicePillsRow()

                        if (unifiedState.lastGlobalError != null) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = cs.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = unifiedState.lastGlobalError!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }

                        ActiveServiceWorkspace(isWideScreen = false)
                        Spacer(modifier = Modifier.height(20.dp))
                    }
                }
            }
        }
    }

    // Reusable Tonal QR Popup Dialog (with Open URL button)
    qrPopup?.let { payload ->
        QrDisplayPopupDialog(
            title = payload.title,
            qrContent = payload.qrContent,
            displayAddress = payload.displayAddress,
            onDismiss = { qrPopup = null }
        )
    }

    // Tonal Activity & Clients Logs Modal
    if (showLogsDialog) {
        HostingLogsDialog(onDismiss = { showLogsDialog = false })
    }
}

@Composable
private fun HostingLogsDialog(onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val clientSessions = ContinuumHubService.clientSessions.values.toList()
    val logEntries = ContinuumHubService.logEntries.toList()
    var selectedLogTab by remember { mutableIntStateOf(0) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 500.dp),
            shape = RoundedCornerShape(24.dp),
            color = cs.surfaceContainerHigh
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Activity",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (logEntries.isNotEmpty() || clientSessions.isNotEmpty()) {
                            TextButton(
                                onClick = { ContinuumHubService.clearLogs() },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                            ) {
                                Text("Clear", color = cs.error)
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close logs")
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedLogTab == 0,
                        onClick = { selectedLogTab = 0 },
                        label = { Text("Clients (${clientSessions.size})") }
                    )
                    FilterChip(
                        selected = selectedLogTab == 1,
                        onClick = { selectedLogTab = 1 },
                        label = { Text("Logs (${logEntries.size})") }
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp, max = 380.dp)
                ) {
                    if (selectedLogTab == 0) {
                        if (clientSessions.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("No connected clients", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(clientSessions.size) { idx ->
                                    val session = clientSessions[idx]
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = cs.surfaceContainer,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text(session.clientIp, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
                                                Text(
                                                    "${session.requestsCount} req • ${session.bytesTransferred / 1024} KB",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = cs.onSurfaceVariant
                                                )
                                            }
                                            Text(
                                                text = session.protocol,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = FontFamily.Monospace,
                                                color = cs.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        if (logEntries.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("No activity yet", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(logEntries.size) { idx ->
                                    val log = logEntries[idx]
                                    Text(
                                        text = "[${log.protocol}] ${log.clientIp}: ${log.action} ${log.details}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = cs.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
