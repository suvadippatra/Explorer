package com.troikoss.continuum_explorer.ui.components.hosting

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Environment
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.troikoss.continuum_explorer.managers.FtpBucketManager
import com.troikoss.continuum_explorer.managers.FtpHostedMode
import com.troikoss.continuum_explorer.ui.theme.LocalUiScale
import com.troikoss.continuum_explorer.ui.theme.scaled
import java.io.File

/**
 * Pixel-Minimalist Material 3 FTP Server Tab.
 * - Zero sub-headings (all button descriptions live in Settings -> Help & Reference).
 * - Zero text truncation ("...") by dedicating full width to the FTP URL and using short grouped buttons.
 * - Distinct Mobile single-column vs Tablet/Foldable 2-column Bento layout with smooth resize animations.
 */
@Composable
fun HostingFtpTab(
    isWideScreen: Boolean,
    isFtpRunning: Boolean,
    ftpUrl: String,
    portInput: String,
    onPortChange: (String) -> Unit,
    isAnonymousAccess: Boolean,
    onAnonymousChange: (Boolean) -> Unit,
    usernameInput: String,
    onUsernameChange: (String) -> Unit,
    passwordInput: String,
    onPasswordChange: (String) -> Unit,
    hostedMode: FtpHostedMode,
    onHostedModeChange: (FtpHostedMode) -> Unit,
    customFolderPath: String,
    onSelectCustomFolder: () -> Unit,
    onOpenBatchPicker: () -> Unit,
    allowUploads: Boolean,
    onAllowUploadsChange: (Boolean) -> Unit,
    uploadPasswordInput: String,
    onUploadPasswordChange: (String) -> Unit,
    uploadFolderPath: String,
    onSelectUploadFolder: () -> Unit,
    hasUnsavedChanges: Boolean,
    onStartFtp: () -> Unit,
    onStopFtp: () -> Unit,
    onApplyAndRestartFtp: () -> Unit,
    onShowQr: (title: String, content: String, address: String) -> Unit,
    onShowLogs: () -> Unit,
    portalWebUrl: String = "",
    screenShareUrl: String = "",
    syncPlayUrl: String = "",
    isScreenShareRunning: Boolean = false,
    onStartScreenShare: () -> Unit = {},
    onStopScreenShare: () -> Unit = {},
    syncRoomState: com.troikoss.continuum_explorer.server.SyncPlayRoomState = com.troikoss.continuum_explorer.server.SyncPlayRoomState(),
    liveSyncPosMs: Long = 0L,
    onSelectSyncPlayMedia: () -> Unit = {},
    onStopSyncPlay: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme

    var showScopeAndFilesModal by remember { mutableStateOf(false) }
    var directoryRefreshNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        FtpBucketManager.initialize(context)
    }

    val batchItems = FtpBucketManager.bucketItems.toList()

    if (showScopeAndFilesModal) {
        Dialog(
            onDismissRequest = { showScopeAndFilesModal = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.95f)
                    .widthIn(max = 780.dp)
                    .padding(vertical = 16.dp),
                shape = RoundedCornerShape(24.dp),
                color = cs.surfaceContainerHigh
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "FTP Files & Scope",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(onClick = { showScopeAndFilesModal = false }) {
                            Icon(Icons.Default.Close, contentDescription = "Close Scope Manager")
                        }
                    }

                    FtpScopeAndFilesManagerModalContent(
                        context = context,
                        hostedMode = hostedMode,
                        onHostedModeChange = onHostedModeChange,
                        customFolderPath = customFolderPath,
                        onSelectCustomFolder = onSelectCustomFolder,
                        batchItems = batchItems,
                        onOpenBatchPicker = onOpenBatchPicker,
                        onClearBatch = { FtpBucketManager.clearBucket(context) },
                        onRemoveBatchItem = { FtpBucketManager.removeItem(context, it) },
                        refreshNonce = directoryRefreshNonce,
                        onRefresh = { directoryRefreshNonce++ }
                    )
                }
            }
        }
    }

    val leftColumn: @Composable () -> Unit = {
        Column(
            modifier = Modifier.animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FtpServerControlCard(
                context = context,
                isFtpRunning = isFtpRunning,
                ftpUrl = ftpUrl,
                portalWebUrl = portalWebUrl,
                onStartFtp = onStartFtp,
                onStopFtp = onStopFtp,
                onReloadFtp = onApplyAndRestartFtp,
                onShowQr = { onShowQr("FTP Server QR", ftpUrl, ftpUrl) },
                onShowPortalQr = { onShowQr("FTP Web Portal QR", portalWebUrl, portalWebUrl) },
                onShowLogs = onShowLogs
            )

            FtpCompanionSyncPlayCard(
                context = context,
                syncRoomState = syncRoomState,
                syncPlayUrl = syncPlayUrl.ifBlank { portalWebUrl },
                onSelectSyncPlayMedia = onSelectSyncPlayMedia,
                onStopSyncPlay = onStopSyncPlay,
                onShowQr = {
                    val targetUrl = syncPlayUrl.ifBlank { portalWebUrl }
                    onShowQr("SyncPlay Room QR", targetUrl, targetUrl)
                }
            )

            FtpCompanionScreenShareCard(
                context = context,
                isScreenShareRunning = isScreenShareRunning,
                screenShareUrl = screenShareUrl.ifBlank { portalWebUrl },
                onStartScreenShare = onStartScreenShare,
                onStopScreenShare = onStopScreenShare,
                onShowQr = {
                    val targetUrl = screenShareUrl.ifBlank { portalWebUrl }
                    onShowQr("Screen Share QR", targetUrl, targetUrl)
                }
            )
        }
    }

    val rightColumn: @Composable () -> Unit = {
        Column(
            modifier = Modifier.animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FtpStorageScopeCard(
                hostedMode = hostedMode,
                customFolderPath = customFolderPath,
                batchCount = batchItems.size,
                onHostedModeChange = onHostedModeChange,
                onSelectCustomFolder = onSelectCustomFolder,
                onOpenBatchPicker = onOpenBatchPicker,
                onOpenScopeModal = { showScopeAndFilesModal = true }
            )

            FtpAdvancedConfigCard(
                isFtpRunning = isFtpRunning,
                portInput = portInput,
                onPortChange = onPortChange,
                isAnonymousAccess = isAnonymousAccess,
                onAnonymousChange = onAnonymousChange,
                usernameInput = usernameInput,
                onUsernameChange = onUsernameChange,
                passwordInput = passwordInput,
                onPasswordChange = onPasswordChange,
                allowUploads = allowUploads,
                onAllowUploadsChange = onAllowUploadsChange,
                uploadPasswordInput = uploadPasswordInput,
                onUploadPasswordChange = onUploadPasswordChange,
                uploadFolderPath = uploadFolderPath,
                onSelectUploadFolder = onSelectUploadFolder,
                hasUnsavedChanges = hasUnsavedChanges,
                onApplyAndRestartFtp = onApplyAndRestartFtp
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
private fun FtpServerControlCard(
    context: Context,
    isFtpRunning: Boolean,
    ftpUrl: String,
    portalWebUrl: String,
    onStartFtp: () -> Unit,
    onStopFtp: () -> Unit,
    onReloadFtp: () -> Unit,
    onShowQr: () -> Unit,
    onShowPortalQr: () -> Unit,
    onShowLogs: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (isFtpRunning) cs.primary.copy(alpha = 0.4f) else cs.outlineVariant.copy(alpha = 0.25f)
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
                            .background(if (isFtpRunning) Color(0xFF10B981) else cs.outlineVariant)
                    )
                    Text(
                        text = "FTP Portal",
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
                    if (isFtpRunning) {
                        FilledTonalButton(
                            onClick = onReloadFtp,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(38.dp.scaled(uiScale))
                                .testTag("ftp_reload_server_button")
                        ) {
                            Text("Reload", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Button(
                        onClick = if (isFtpRunning) onStopFtp else onStartFtp,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isFtpRunning) cs.errorContainer else cs.primary,
                            contentColor = if (isFtpRunning) cs.onErrorContainer else cs.onPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                        modifier = Modifier
                            .height(38.dp.scaled(uiScale))
                            .testTag("ftp_toggle_server_button")
                    ) {
                        Text(
                            text = if (isFtpRunning) "Stop" else "Start",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Dedicated Full-Width Endpoint Pill (Zero "..." Truncation)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = cs.surfaceContainerHighest.copy(alpha = 0.55f)
            ) {
                Text(
                    text = ftpUrl,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    fontWeight = FontWeight.SemiBold,
                    color = if (isFtpRunning) cs.primary else cs.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    maxLines = 1
                )
            }

            if (portalWebUrl.isNotBlank()) {
                Surface(
                    onClick = {
                        copyToClipboard(context, "FTP Web Portal URL", portalWebUrl)
                        Toast.makeText(context, "Web Portal URL copied", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth().testTag("ftp_web_portal_url_pill"),
                    shape = RoundedCornerShape(14.dp),
                    color = cs.primaryContainer.copy(alpha = if (isFtpRunning) 0.55f else 0.25f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = portalWebUrl,
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                            fontWeight = FontWeight.Bold,
                            color = if (isFtpRunning) cs.onPrimaryContainer else cs.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "WEB",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = cs.primary
                        )
                    }
                }
            }

            // Clean Grouped Button Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        copyToClipboard(context, "FTP URL", ftpUrl)
                        Toast.makeText(context, "FTP URL copied", Toast.LENGTH_SHORT).show()
                    },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp.scaled(uiScale))
                        .testTag("ftp_copy_url_button")
                ) {
                    Text("Copy", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }

                FilledTonalButton(
                    onClick = if (portalWebUrl.isNotBlank() && isFtpRunning) onShowPortalQr else onShowQr,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp.scaled(uiScale))
                        .testTag("ftp_show_qr_button")
                ) {
                    Text("QR", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }

                FilledTonalButton(
                    onClick = onShowLogs,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp.scaled(uiScale))
                ) {
                    Text("Activity", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun FtpCompanionSyncPlayCard(
    context: Context,
    syncRoomState: com.troikoss.continuum_explorer.server.SyncPlayRoomState,
    syncPlayUrl: String,
    onSelectSyncPlayMedia: () -> Unit,
    onStopSyncPlay: () -> Unit,
    onShowQr: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current
    val isSyncPlayActive = syncRoomState.isActive && syncRoomState.mediaFileName.isNotBlank()

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ftp_companion_syncplay_card"),
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (isSyncPlayActive) cs.primary.copy(alpha = 0.4f) else cs.outlineVariant.copy(alpha = 0.25f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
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
                            .background(if (isSyncPlayActive) Color(0xFF10B981) else cs.outlineVariant)
                    )
                    Text(
                        text = "SyncPlay",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isSyncPlayActive) {
                        FilledTonalButton(
                            onClick = onSelectSyncPlayMedia,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(34.dp.scaled(uiScale))
                                .testTag("ftp_syncplay_change_media_btn")
                        ) {
                            Text("Change", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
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
                                .height(34.dp.scaled(uiScale))
                                .testTag("ftp_syncplay_stop_btn")
                        ) {
                            Text("Stop", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = onSelectSyncPlayMedia,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(34.dp.scaled(uiScale))
                                .testTag("ftp_syncplay_choose_media_btn")
                        ) {
                            Text("Choose Media", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (isSyncPlayActive) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cs.surfaceContainerHighest.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = syncRoomState.mediaFileName,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.primary,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                        if (syncPlayUrl.isNotBlank()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilledTonalButton(
                                    onClick = {
                                        copyToClipboard(context, "SyncPlay URL", syncPlayUrl)
                                        Toast.makeText(context, "Copied SyncPlay URL", Toast.LENGTH_SHORT).show()
                                    },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                    modifier = Modifier.height(30.dp.scaled(uiScale))
                                ) {
                                    Text("Copy", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                }
                                FilledTonalButton(
                                    onClick = onShowQr,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                    modifier = Modifier.height(30.dp.scaled(uiScale))
                                ) {
                                    Text("QR", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FtpCompanionScreenShareCard(
    context: Context,
    isScreenShareRunning: Boolean,
    screenShareUrl: String,
    onStartScreenShare: () -> Unit,
    onStopScreenShare: () -> Unit,
    onShowQr: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ftp_companion_screenshare_card"),
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (isScreenShareRunning) cs.primary.copy(alpha = 0.4f) else cs.outlineVariant.copy(alpha = 0.25f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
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
                            .background(if (isScreenShareRunning) Color(0xFF10B981) else cs.outlineVariant)
                    )
                    Text(
                        text = "Screen Share",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isScreenShareRunning && screenShareUrl.isNotBlank()) {
                        FilledTonalButton(
                            onClick = {
                                copyToClipboard(context, "Screen Share URL", screenShareUrl)
                                Toast.makeText(context, "Copied Screen Share URL", Toast.LENGTH_SHORT).show()
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(34.dp.scaled(uiScale))
                        ) {
                            Text("Copy", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                        FilledTonalButton(
                            onClick = onShowQr,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(34.dp.scaled(uiScale))
                        ) {
                            Text("QR", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Button(
                        onClick = if (isScreenShareRunning) onStopScreenShare else onStartScreenShare,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isScreenShareRunning) cs.errorContainer else cs.primary,
                            contentColor = if (isScreenShareRunning) cs.onErrorContainer else cs.onPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                        modifier = Modifier
                            .height(34.dp.scaled(uiScale))
                            .testTag("ftp_companion_screen_share_toggle")
                    ) {
                        Text(
                            text = if (isScreenShareRunning) "Stop" else "Start",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FtpStorageScopeCard(
    hostedMode: FtpHostedMode,
    customFolderPath: String,
    batchCount: Int,
    onHostedModeChange: (FtpHostedMode) -> Unit,
    onSelectCustomFolder: () -> Unit,
    onOpenBatchPicker: () -> Unit,
    onOpenScopeModal: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current

    val activeScopeTag = when (hostedMode) {
        FtpHostedMode.FULL_STORAGE -> "Internal"
        FtpHostedMode.CUSTOM_FOLDER -> File(customFolderPath).name.ifBlank { "Folder" }
        FtpHostedMode.BATCH_FILES -> "$batchCount Items"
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
                    text = "Storage Scope",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface,
                    maxLines = 1
                )

                Surface(
                    shape = CircleShape,
                    color = cs.surfaceContainerHighest.copy(alpha = 0.6f)
                ) {
                    Text(
                        text = activeScopeTag,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        maxLines = 1
                    )
                }
            }

            // Grouped Scope Mode Pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FtpScopePill(
                    label = "Full Storage",
                    selected = hostedMode == FtpHostedMode.FULL_STORAGE,
                    onClick = { onHostedModeChange(FtpHostedMode.FULL_STORAGE) },
                    modifier = Modifier.weight(1.1f)
                )
                FtpScopePill(
                    label = "Folder",
                    selected = hostedMode == FtpHostedMode.CUSTOM_FOLDER,
                    onClick = { onHostedModeChange(FtpHostedMode.CUSTOM_FOLDER) },
                    modifier = Modifier.weight(0.95f)
                )
                FtpScopePill(
                    label = "Files",
                    selected = hostedMode == FtpHostedMode.BATCH_FILES,
                    onClick = { onHostedModeChange(FtpHostedMode.BATCH_FILES) },
                    modifier = Modifier.weight(0.95f)
                )
            }

            // Secondary Grouped Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (hostedMode == FtpHostedMode.CUSTOM_FOLDER) {
                    FilledTonalButton(
                        onClick = onSelectCustomFolder,
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp.scaled(uiScale))
                    ) {
                        Text("Choose Folder", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                } else if (hostedMode == FtpHostedMode.BATCH_FILES) {
                    FilledTonalButton(
                        onClick = onOpenBatchPicker,
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp.scaled(uiScale))
                    ) {
                        Text("Add Files", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }

                FilledTonalButton(
                    onClick = onOpenScopeModal,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp.scaled(uiScale))
                        .testTag("ftp_manage_scope_button")
                ) {
                    Text("Browse Files", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun FtpScopePill(
    label: String,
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
        modifier = modifier.height(36.dp.scaled(uiScale))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun FtpAdvancedConfigCard(
    isFtpRunning: Boolean,
    portInput: String,
    onPortChange: (String) -> Unit,
    isAnonymousAccess: Boolean,
    onAnonymousChange: (Boolean) -> Unit,
    usernameInput: String,
    onUsernameChange: (String) -> Unit,
    passwordInput: String,
    onPasswordChange: (String) -> Unit,
    allowUploads: Boolean,
    onAllowUploadsChange: (Boolean) -> Unit,
    uploadPasswordInput: String,
    onUploadPasswordChange: (String) -> Unit,
    uploadFolderPath: String,
    onSelectUploadFolder: () -> Unit,
    hasUnsavedChanges: Boolean,
    onApplyAndRestartFtp: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current
    var expanded by remember { mutableStateOf(false) }
    var showLoginPassword by remember { mutableStateOf(false) }

    val tonalFieldColors = TextFieldDefaults.colors(
        focusedContainerColor = cs.surfaceContainerHighest.copy(alpha = 0.65f),
        unfocusedContainerColor = cs.surfaceContainerHighest.copy(alpha = 0.5f),
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent
    )

    val dropzoneName = remember(uploadFolderPath) {
        if (uploadFolderPath.isBlank()) "Default" else File(uploadFolderPath).name.ifBlank { "Custom" }
    }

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
                    text = "Port & Access",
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
                            text = ":${portInput.ifBlank { "2121" }}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = "Expand Port & Access",
                        tint = cs.onSurfaceVariant
                    )
                }
            }

            AnimatedVisibility(visible = expanded || hasUnsavedChanges) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextField(
                            value = portInput,
                            onValueChange = { onPortChange(it.filter { ch -> ch.isDigit() }.take(5)) },
                            label = { Text("Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(14.dp),
                            colors = tonalFieldColors,
                            modifier = Modifier
                                .width(116.dp.scaled(uiScale))
                                .testTag("ftp_port_input")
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
                                    text = "Anonymous",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurface,
                                    maxLines = 1
                                )
                                Switch(
                                    checked = isAnonymousAccess,
                                    onCheckedChange = onAnonymousChange,
                                    modifier = Modifier.testTag("ftp_anonymous_switch")
                                )
                            }
                        }
                    }

                    if (!isAnonymousAccess) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextField(
                                value = usernameInput,
                                onValueChange = onUsernameChange,
                                label = { Text("Username") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = tonalFieldColors,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("ftp_username_input")
                            )

                            TextField(
                                value = passwordInput,
                                onValueChange = onPasswordChange,
                                label = { Text("Password") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = tonalFieldColors,
                                visualTransformation = if (showLoginPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showLoginPassword = !showLoginPassword }) {
                                        Icon(
                                            imageVector = if (showLoginPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = "Toggle password"
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("ftp_password_input")
                            )
                        }
                    }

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
                                text = "Client Uploads",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurface,
                                maxLines = 1
                            )
                            Switch(
                                checked = allowUploads,
                                onCheckedChange = onAllowUploadsChange,
                                modifier = Modifier.testTag("ftp_allow_uploads_switch")
                            )
                        }
                    }

                    if (allowUploads) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextField(
                                value = uploadPasswordInput,
                                onValueChange = onUploadPasswordChange,
                                label = { Text("Dropzone PIN") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = tonalFieldColors,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("ftp_upload_pin_input")
                            )

                            FilledTonalButton(
                                onClick = onSelectUploadFolder,
                                shape = CircleShape,
                                modifier = Modifier
                                    .height(42.dp.scaled(uiScale))
                                    .testTag("ftp_pick_dropzone_folder_button")
                            ) {
                                Text("Folder: $dropzoneName", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }
                    }

                    Button(
                        onClick = onApplyAndRestartFtp,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp.scaled(uiScale))
                            .testTag("ftp_apply_restart_button")
                    ) {
                        Text(
                            text = if (isFtpRunning) "Apply & Restart" else "Save",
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
private fun FtpScopeAndFilesManagerModalContent(
    context: Context,
    hostedMode: FtpHostedMode,
    onHostedModeChange: (FtpHostedMode) -> Unit,
    customFolderPath: String,
    onSelectCustomFolder: () -> Unit,
    batchItems: List<File>,
    onOpenBatchPicker: () -> Unit,
    onClearBatch: () -> Unit,
    onRemoveBatchItem: (File) -> Unit,
    refreshNonce: Int,
    onRefresh: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FtpScopePill(
                label = "Full Storage",
                selected = hostedMode == FtpHostedMode.FULL_STORAGE,
                onClick = { onHostedModeChange(FtpHostedMode.FULL_STORAGE) },
                modifier = Modifier.weight(1f)
            )
            FtpScopePill(
                label = "Folder",
                selected = hostedMode == FtpHostedMode.CUSTOM_FOLDER,
                onClick = { onHostedModeChange(FtpHostedMode.CUSTOM_FOLDER) },
                modifier = Modifier.weight(1f)
            )
            FtpScopePill(
                label = "Files (${batchItems.size})",
                selected = hostedMode == FtpHostedMode.BATCH_FILES,
                onClick = { onHostedModeChange(FtpHostedMode.BATCH_FILES) },
                modifier = Modifier.weight(1f)
            )
        }

        if (hostedMode == FtpHostedMode.CUSTOM_FOLDER) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = customFolderPath.ifBlank { "No folder selected" },
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                    color = cs.primary,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(
                    onClick = onSelectCustomFolder,
                    shape = CircleShape,
                    modifier = Modifier.height(34.dp.scaled(uiScale))
                ) {
                    Text("Change", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (hostedMode == FtpHostedMode.BATCH_FILES) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onOpenBatchPicker,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp.scaled(uiScale))
                ) {
                    Text("Add Files", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
                if (batchItems.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = onClearBatch,
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = cs.errorContainer,
                            contentColor = cs.onErrorContainer
                        ),
                        modifier = Modifier.height(36.dp.scaled(uiScale))
                    ) {
                        Text("Clear", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        FtpDirectoryPreviewBrowser(
            context = context,
            hostedMode = hostedMode,
            customFolderPath = customFolderPath,
            batchItems = batchItems,
            onRemoveBatchItem = onRemoveBatchItem,
            refreshNonce = refreshNonce,
            onRefresh = onRefresh
        )
    }
}

@Composable
private fun FtpDirectoryPreviewBrowser(
    context: Context,
    hostedMode: FtpHostedMode,
    customFolderPath: String,
    batchItems: List<File>,
    onRemoveBatchItem: (File) -> Unit,
    refreshNonce: Int,
    onRefresh: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current

    val rootDir = remember(hostedMode, customFolderPath) {
        when (hostedMode) {
            FtpHostedMode.FULL_STORAGE -> Environment.getExternalStorageDirectory()
            FtpHostedMode.CUSTOM_FOLDER -> {
                if (customFolderPath.isNotBlank()) File(customFolderPath) else Environment.getExternalStorageDirectory()
            }
            FtpHostedMode.BATCH_FILES -> null
        }
    }

    var currentDir by remember(rootDir) { mutableStateOf(rootDir) }

    val displayedEntries = remember(hostedMode, currentDir, batchItems, refreshNonce) {
        when (hostedMode) {
            FtpHostedMode.BATCH_FILES -> batchItems.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
            else -> {
                val dir = currentDir ?: Environment.getExternalStorageDirectory()
                dir.listFiles()?.toList()
                    ?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
                    ?: emptyList()
            }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 260.dp, max = 420.dp),
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (hostedMode != FtpHostedMode.BATCH_FILES && currentDir != null && rootDir != null) {
                val canGoUp = currentDir!!.absolutePath != rootDir.absolutePath && currentDir!!.parentFile != null
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (canGoUp) {
                            IconButton(
                                onClick = { currentDir = currentDir?.parentFile ?: rootDir },
                                modifier = Modifier.size(28.dp.scaled(uiScale))
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Parent Folder",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Text(
                            text = currentDir!!.name.ifEmpty { "/" },
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                            fontWeight = FontWeight.SemiBold,
                            color = cs.primary,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = "${displayedEntries.size} items",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant
                    )
                }
            }

            if (displayedEntries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No files in current scope",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(displayedEntries, key = { it.absolutePath }) { item ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = cs.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = item.isDirectory && hostedMode != FtpHostedMode.BATCH_FILES) {
                                    currentDir = item
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (item.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                                        contentDescription = null,
                                        tint = if (item.isDirectory) cs.primary else cs.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = item.name,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        color = cs.onSurface,
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (!item.isDirectory) {
                                        Text(
                                            text = Formatter.formatShortFileSize(context, item.length()),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = cs.onSurfaceVariant
                                        )
                                    }
                                    if (hostedMode == FtpHostedMode.BATCH_FILES) {
                                        IconButton(
                                            onClick = { onRemoveBatchItem(item) },
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = "Remove file",
                                                tint = cs.error,
                                                modifier = Modifier.size(15.dp)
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
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
