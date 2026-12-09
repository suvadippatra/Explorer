package com.troikoss.continuum_explorer.ui.components.hosting

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.troikoss.continuum_explorer.managers.SettingsManager
import com.troikoss.continuum_explorer.server.ServerManager
import com.troikoss.continuum_explorer.server.SyncPlayRoomState
import com.troikoss.continuum_explorer.server.UnifiedServerState
import com.troikoss.continuum_explorer.server.omnios.OmniOSAdminConfigStore
import com.troikoss.continuum_explorer.server.omnios.OmniOSDiscoveryManager
import com.troikoss.continuum_explorer.server.omnios.OmniOSDisplayProjectionManager
import com.troikoss.continuum_explorer.server.omnios.OmniOSNotificationBridge
import com.troikoss.continuum_explorer.server.omnios.OmniOSPairingManager
import com.troikoss.continuum_explorer.server.omnios.OmniOSQrRole
import com.troikoss.continuum_explorer.server.omnios.OmniOSResolutionPreset
import com.troikoss.continuum_explorer.server.omnios.OmniOSStateEngine
import com.troikoss.continuum_explorer.server.omnios.OmniOSWirelessAdbDesktopManager
import com.troikoss.continuum_explorer.server.omnios.OutboundInviteState
import com.troikoss.continuum_explorer.ui.theme.LocalUiScale
import com.troikoss.continuum_explorer.ui.theme.scaled

/**
 * Pixel-Minimalist Material 3 OmniOS Casting Workbench.
 * - Zero sub-headings (all button descriptions live in Settings -> Help & Reference).
 * - Zero squished buttons or "..." text truncation: grouped text-only action rows and dedicated URL rows.
 * - Distinct Mobile single-column vs Tablet/Foldable 2-column side-by-side layout with smooth resize animations.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostingCastingTab(
    isWideScreen: Boolean,
    unifiedState: UnifiedServerState,
    syncState: SyncPlayRoomState,
    liveSyncPosMs: Long,
    onShowQr: (title: String, qrContent: String, displayAddress: String) -> Unit,
    onLaunchBuiltInScreen: (url: String) -> Unit,
    onAddSharedFile: () -> Unit,
    onAddSharedFolder: () -> Unit,
    onPickSyncPlayMedia: () -> Unit
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current

    // 0 = Host, 1 = Receiver
    var selectedRole by remember { mutableIntStateOf(0) }
    var showQrScanner by remember { mutableStateOf(false) }
    var mobileAdminExpanded by remember { mutableStateOf(false) }
    var manualReceiverInput by remember { mutableStateOf("") }
    var manualHostInput by remember { mutableStateOf("") }

    val discoveredHosts by OmniOSDiscoveryManager.discoveredHosts.collectAsState()
    val discoveredReceivers by OmniOSDiscoveryManager.discoveredReceivers.collectAsState()
    val isScanningHosts by OmniOSDiscoveryManager.isScanningHosts.collectAsState()
    val isScanningReceivers by OmniOSDiscoveryManager.isScanningReceivers.collectAsState()
    val externalDisplays by OmniOSDisplayProjectionManager.externalDisplays.collectAsState()
    val projectedDisplayId by OmniOSDisplayProjectionManager.activeProjectedDisplayId.collectAsState()
    val outboundInvite by OmniOSPairingManager.outboundInviteState.collectAsState()
    val pendingReceiverInvites by OmniOSPairingManager.pendingReceiverInvites.collectAsState()
    val receiverPort by OmniOSPairingManager.receiverListenerPort.collectAsState()
    val isReceiverListening by OmniOSPairingManager.isReceiverListening.collectAsState()

    val isCastingRunning = unifiedState.isCastingRunning
    val castPort = unifiedState.casting.port.takeIf { it > 0 } ?: ServerManager.DEFAULT_CASTING_PORT
    val deviceIp = unifiedState.ipAddress
    val webCastUrl = "http://$deviceIp:$castPort"

    LaunchedEffect(selectedRole) {
        OmniOSDisplayProjectionManager.refreshExternalDisplays()
        if (selectedRole == 0) {
            OmniOSDiscoveryManager.stopDiscoveringHosts()
            OmniOSPairingManager.stopReceiverListener()
            OmniOSDiscoveryManager.startDiscoveringReceivers(context)
        } else {
            OmniOSDiscoveryManager.stopDiscoveringReceivers()
            OmniOSPairingManager.startReceiverListener(context)
            OmniOSDiscoveryManager.startDiscoveringHosts(context)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            OmniOSDiscoveryManager.stopDiscoveringHosts()
            OmniOSDiscoveryManager.stopDiscoveringReceivers()
        }
    }

    val nextInvite = pendingReceiverInvites.firstOrNull()
    if (nextInvite != null) {
        ReceiverPermissionPromptDialog(
            invite = nextInvite,
            onAllow = { OmniOSPairingManager.acceptReceiverInvite(nextInvite.inviteId) },
            onDecline = { OmniOSPairingManager.declineReceiverInvite(nextInvite.inviteId) }
        )
    }

    if (showQrScanner) {
        val scanningAsHost = selectedRole == 0
        QrScannerModalDialog(
            title = if (scanningAsHost) "Scan Receiver QR" else "Scan Host QR",
            manualInputHint = if (scanningAsHost) "192.168.1.20:8091" else "192.168.1.10:8080",
            onScanned = { raw ->
                showQrScanner = false
                val parsed = OmniOSPairingManager.parseQrOrManualAddress(
                    rawInput = raw,
                    defaultRole = if (scanningAsHost) OmniOSQrRole.RECEIVER else OmniOSQrRole.HOST,
                    defaultPort = if (scanningAsHost) OmniOSPairingManager.DEFAULT_RECEIVER_LISTENER_PORT else ServerManager.DEFAULT_CASTING_PORT
                )
                if (parsed == null) {
                    Toast.makeText(context, "Invalid QR or address", Toast.LENGTH_SHORT).show()
                } else if (scanningAsHost) {
                    if (!isCastingRunning) {
                        ServerManager.startCastingServer(context, castPort)
                    }
                    OmniOSPairingManager.sendCastInviteToReceiver(
                        receiverIp = parsed.ip,
                        receiverPort = parsed.port,
                        receiverName = parsed.deviceName,
                        hostPort = castPort
                    )
                } else {
                    OmniOSPairingManager.requestLocalReceiverPermission(
                        hostIp = parsed.ip,
                        hostPort = parsed.port,
                        hostDeviceName = parsed.deviceName
                    )
                }
            },
            onDismiss = { showQrScanner = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // --- ROLE SWITCHER CARD ---
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = cs.surfaceContainerLow,
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SegmentedButton(
                        selected = selectedRole == 0,
                        onClick = { selectedRole = 0 },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        modifier = Modifier.testTag("cast_role_host")
                    ) {
                        Text("Host", fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    SegmentedButton(
                        selected = selectedRole == 1,
                        onClick = { selectedRole = 1 },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        modifier = Modifier.testTag("cast_role_receiver")
                    ) {
                        Text("Receiver", fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
        }

        if (selectedRole == 0) {
            val hostLeftPane: @Composable () -> Unit = {
                Column(
                    modifier = Modifier.animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val savedCastPort by SettingsManager.castingPort
                    val adminSettings by com.troikoss.continuum_explorer.server.omnios.OmniOSAdminConfigStore.settings.collectAsState()
                    val openWindows by OmniOSStateEngine.openWindowsFlow.collectAsState()
                    val activeWorkspace by OmniOSStateEngine.activeWorkspaceFlow.collectAsState()
                    val isBootActivated by OmniOSStateEngine.isRemoteBootActivated.collectAsState()
                    val remoteDisplayConnected by OmniOSStateEngine.remoteDisplayConnected.collectAsState()
                    val activeCastMethod = adminSettings.activeCastMethod
                    var castPortDraft by remember(savedCastPort) { mutableStateOf(savedCastPort.toString()) }
                    var castAdvancedExpanded by remember { mutableStateOf(false) }
                    var showWirelessAdbDialog by remember { mutableStateOf(false) }

                    val isCastDisplayReady = isCastingRunning && (remoteDisplayConnected || projectedDisplayId != null)
                    val openTouchpadIfReady: () -> Unit = {
                        when {
                            !isCastingRunning -> {
                                Toast.makeText(context, "Choose and start a Casting Method first", Toast.LENGTH_SHORT).show()
                            }
                            !isCastDisplayReady -> {
                                Toast.makeText(context, "Connect receiver or external display first", Toast.LENGTH_SHORT).show()
                            }
                            else -> {
                                OmniOSStateEngine.setTouchpadFullScreenVisible(true)
                            }
                        }
                    }

                    if (showWirelessAdbDialog) {
                        WirelessAdbDesktopDialog(
                            localIp = deviceIp,
                            castPort = castPort,
                            isCastingRunning = isCastingRunning,
                            onCopyCommand = { cmd, label ->
                                clipboard.setText(AnnotatedString(cmd))
                                Toast.makeText(context, "Copied $label", Toast.LENGTH_SHORT).show()
                            },
                            onDismiss = { showWirelessAdbDialog = false }
                        )
                    }

                    // Touchpad & Live Desktop Deck composable — shown FIRST right below Host | Receiver once Casting is enabled
                    val touchpadAndMonitorDeck: @Composable () -> Unit = {
                        val statusHaloColor = when {
                            isCastingRunning && isBootActivated -> Color(0xFF22C55E)
                            isCastDisplayReady -> Color(0xFFF59E0B)
                            isCastingRunning -> Color(0xFF38BDF8)
                            else -> Color(0xFF64748B)
                        }
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, statusHaloColor.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pixel_hardware_deck_monitor")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // Primary Material 3 Touchpad & Keyboard Launcher
                                Button(
                                    onClick = {
                                        OmniOSStateEngine.setTouchpadFullScreenVisible(true)
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp.scaled(uiScale))
                                        .testTag("cast_open_touchpad_button")
                                ) {
                                    Text(
                                        text = "Touchpad & Keyboard",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(
                                            Brush.linearGradient(
                                                when (adminSettings.theme) {
                                                    "windows" -> listOf(Color(0xFF091B3A), Color(0xFF103E78), Color(0xFF071326))
                                                    "macos" -> listOf(Color(0xFF1A1038), Color(0xFF2B2E6B), Color(0xFF0D1428))
                                                    "linux" -> listOf(Color(0xFF2D0A22), Color(0xFF5E1B3A), Color(0xFF170B1D))
                                                    else -> listOf(Color(0xFF071022), Color(0xFF0B2748), Color(0xFF040812))
                                                }
                                            )
                                        )
                                        .clickable { OmniOSStateEngine.setTouchpadFullScreenVisible(true) }
                                ) {
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        val w = size.width
                                        val h = size.height

                                        val islandW = w * 0.28f
                                        val islandH = h * 0.085f
                                        drawRoundRect(
                                            color = Color(0xCC03050A),
                                            topLeft = Offset((w - islandW) / 2f, h * 0.045f),
                                            size = Size(islandW, islandH),
                                            cornerRadius = CornerRadius(islandH / 2f, islandH / 2f)
                                        )
                                        drawCircle(
                                            color = statusHaloColor,
                                            radius = islandH * 0.22f,
                                            center = Offset((w - islandW) / 2f + islandH * 0.55f, h * 0.045f + islandH / 2f)
                                        )

                                        val visibleWins = openWindows.filter { !it.isMinimized }
                                        visibleWins.forEachIndexed { idx, win ->
                                            val rx = if (win.isMaximized) 0.03f else (win.x / 1280f).coerceIn(0.04f, 0.52f)
                                            val ry = if (win.isMaximized) 0.16f else (win.y / 720f).coerceIn(0.16f, 0.48f)
                                            val rw = if (win.isMaximized) 0.94f else (win.width / 1280f).coerceIn(0.28f, 0.72f)
                                            val rh = if (win.isMaximized) 0.68f else (win.height / 720f).coerceIn(0.28f, 0.62f)
                                            val isFocused = idx == visibleWins.lastIndex
                                            drawRoundRect(
                                                color = if (isFocused) Color(0x4038BDF8) else Color(0x22FFFFFF),
                                                topLeft = Offset(w * rx, h * ry),
                                                size = Size(w * rw, h * rh),
                                                cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                                            )
                                            drawRoundRect(
                                                color = if (isFocused) statusHaloColor else Color(0x66CBD5E1),
                                                topLeft = Offset(w * rx, h * ry),
                                                size = Size(w * rw, h * rh),
                                                cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                                                style = Stroke(width = if (isFocused) 1.6.dp.toPx() else 1.dp.toPx())
                                            )
                                        }

                                        val dockW = w * 0.56f
                                        val dockH = h * 0.105f
                                        drawRoundRect(
                                            color = Color(0xB30F172A),
                                            topLeft = Offset((w - dockW) / 2f, h - dockH - h * 0.04f),
                                            size = Size(dockW, dockH),
                                            cornerRadius = CornerRadius(dockH / 2f, dockH / 2f)
                                        )
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = Color(0xCC060912),
                                            border = BorderStroke(1.dp, statusHaloColor.copy(alpha = 0.6f))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(7.dp)
                                                        .clip(CircleShape)
                                                        .background(statusHaloColor)
                                                )
                                                Text(
                                                    text = when {
                                                        isCastingRunning && isBootActivated -> "60fps Live"
                                                        isCastDisplayReady -> "Touch to Boot"
                                                        else -> "Casting Active"
                                                    },
                                                    color = Color.White,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }

                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = Color(0xCC060912)
                                        ) {
                                            Text(
                                                text = "D$activeWorkspace · ${openWindows.size} Win",
                                                color = Color(0xFFBAE6FD),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = {
                                            OmniOSStateEngine.openAppWindow("host_connect")
                                            Toast.makeText(context, "Opened Host Connect on OmniOS", Toast.LENGTH_SHORT).show()
                                        },
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = Color(0xFF131B2E),
                                            contentColor = Color(0xFFBAE6FD)
                                        ),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(42.dp)
                                            .testTag("deck_open_host_connect")
                                    ) {
                                        Text("Host Connect", fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    }

                                    FilledTonalButton(
                                        onClick = { ServerManager.restartCastingServer(context, savedCastPort) },
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = Color(0xFF131B2E),
                                            contentColor = Color(0xFFE2E8F0)
                                        ),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .height(42.dp)
                                            .testTag("cast_restart_button")
                                    ) {
                                        Text("Reload", fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    }

                                    Button(
                                        onClick = { ServerManager.stopCastingServer(context, graceful = true) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = cs.errorContainer,
                                            contentColor = cs.onErrorContainer
                                        ),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .height(42.dp)
                                            .testTag("deck_stop_casting_button")
                                    ) {
                                        Text("Stop", fontWeight = FontWeight.Bold, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }

                    // Show Touchpad Deck FIRST right after Host | Receiver toggle once casting is enabled
                    if (isCastingRunning) {
                        touchpadAndMonitorDeck()
                    }

                    // CARD: MUTUALLY EXCLUSIVE 5-WAY CASTING METHOD SELECTOR + START/STOP + PORT
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = cs.surfaceContainerLow,
                        border = BorderStroke(
                            1.dp,
                            if (isCastingRunning) cs.primary.copy(alpha = 0.4f) else cs.outlineVariant.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier.fillMaxWidth()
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
                                            .background(if (isCastingRunning) Color(0xFF10B981) else cs.outlineVariant)
                                    )
                                    Text(
                                        text = "Casting Method",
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
                                    Button(
                                        onClick = {
                                            if (isCastingRunning) {
                                                ServerManager.stopCastingServer(context, graceful = true)
                                            } else {
                                                ServerManager.startCastingServer(context, savedCastPort)
                                            }
                                        },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (isCastingRunning) cs.errorContainer else cs.primary,
                                            contentColor = if (isCastingRunning) cs.onErrorContainer else cs.onPrimary
                                        ),
                                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                                        modifier = Modifier
                                            .height(36.dp.scaled(uiScale))
                                            .testTag("cast_power_switch")
                                    ) {
                                        Text(
                                            text = if (isCastingRunning) "Stop" else "Start",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }

                            // 5 Exclusive Method Pills arranged in 2 clean rows (3-tier adaptive, zero truncation)
                            data class CastMethodOpt(
                                val id: String,
                                val icon: androidx.compose.ui.graphics.vector.ImageVector,
                                val mediumLabel: String,
                                val largeLabel: String
                            )
                            val methodsRow1 = listOf(
                                CastMethodOpt("web", Icons.Default.Language, "Web", "Web Browser"),
                                CastMethodOpt("wireless", Icons.Default.Tv, "Wireless", "Wireless TV"),
                                CastMethodOpt("wired", Icons.Default.Usb, "HDMI/USB", "HDMI / USB")
                            )
                            val methodsRow2 = listOf(
                                CastMethodOpt("receiver", Icons.Default.CastConnected, "Receiver", "App Receiver"),
                                CastMethodOpt("builtin", Icons.Default.PhoneAndroid, "Built-In", "Built-In Screen")
                            )

                            listOf(methodsRow1, methodsRow2).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowItems.forEach { opt ->
                                        val selected = activeCastMethod == opt.id
                                        Surface(
                                            onClick = { OmniOSDisplayProjectionManager.selectExclusiveCastMethod(opt.id) },
                                            shape = CircleShape,
                                            color = if (selected) cs.primary else cs.surfaceContainerHighest.copy(alpha = 0.6f),
                                            contentColor = if (selected) cs.onPrimary else cs.onSurfaceVariant,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(40.dp.scaled(uiScale))
                                        ) {
                                            BoxWithConstraints(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(horizontal = 6.dp)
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
                                                                imageVector = opt.icon,
                                                                contentDescription = opt.largeLabel,
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                        }
                                                        showIconAndText -> {
                                                            Icon(
                                                                imageVector = opt.icon,
                                                                contentDescription = null,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                            Spacer(modifier = Modifier.width(5.dp))
                                                            Text(
                                                                text = opt.largeLabel,
                                                                style = MaterialTheme.typography.labelMedium,
                                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                                                maxLines = 1,
                                                                softWrap = false,
                                                                overflow = TextOverflow.Clip
                                                            )
                                                        }
                                                        else -> {
                                                            Text(
                                                                text = opt.mediumLabel,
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
                                }
                            }

                            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))

                            // Active Method Controls (Mutually Exclusive)
                            when (activeCastMethod) {
                                "wireless" -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        ResponsiveAdaptiveActionButton(
                                            icon = Icons.Default.Tv,
                                            mediumLabel = "Wireless",
                                            largeLabel = "Wireless Display",
                                            isPrimary = true,
                                            onClick = {
                                                if (!isCastingRunning) ServerManager.startCastingServer(context, castPort)
                                                OmniOSDisplayProjectionManager.armAutoAttachForExternalDisplay(context, castPort)
                                                OmniOSDisplayProjectionManager.refreshExternalDisplays()
                                                val wirelessDisp = externalDisplays.firstOrNull()
                                                if (wirelessDisp != null) {
                                                    OmniOSDisplayProjectionManager.startWiredProjection(context, wirelessDisp.displayId, castPort)
                                                } else {
                                                    val launched = OmniOSDisplayProjectionManager.openWirelessDisplaySettings(context)
                                                    if (!launched) {
                                                        Toast.makeText(context, "Wireless Display settings unavailable", Toast.LENGTH_SHORT).show()
                                                    } else {
                                                        Toast.makeText(context, "Auto-Projection armed for TV connect", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            },
                                            modifier = Modifier
                                                .weight(1.25f)
                                                .height(40.dp.scaled(uiScale))
                                                .testTag("cast_wireless_open_button")
                                        )

                                        ResponsiveAdaptiveActionButton(
                                            icon = Icons.Default.Usb,
                                            mediumLabel = "ADB DeX",
                                            largeLabel = "Wireless ADB",
                                            onClick = { showWirelessAdbDialog = true },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(40.dp.scaled(uiScale))
                                                .testTag("cast_wireless_adb_desktop_button")
                                        )

                                        ResponsiveAdaptiveActionButton(
                                            icon = Icons.Default.Refresh,
                                            mediumLabel = "Scan",
                                            largeLabel = "Refresh",
                                            onClick = { OmniOSDisplayProjectionManager.refreshExternalDisplays() },
                                            modifier = Modifier
                                                .weight(0.8f)
                                                .height(40.dp.scaled(uiScale))
                                        )
                                    }

                                    if (externalDisplays.isNotEmpty()) {
                                        externalDisplays.forEach { disp ->
                                            val isProjected = projectedDisplayId == disp.displayId
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = cs.surfaceContainer,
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
                                                        text = disp.name,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    if (isProjected) {
                                                        Button(
                                                            onClick = { OmniOSDisplayProjectionManager.stopWiredProjection() },
                                                            colors = ButtonDefaults.buttonColors(
                                                                containerColor = cs.errorContainer,
                                                                contentColor = cs.onErrorContainer
                                                            ),
                                                            shape = CircleShape,
                                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                                            modifier = Modifier.height(34.dp)
                                                        ) {
                                                            Text("Stop", fontWeight = FontWeight.Bold)
                                                        }
                                                    } else {
                                                        FilledTonalButton(
                                                            onClick = {
                                                                if (!isCastingRunning) ServerManager.startCastingServer(context, castPort)
                                                                OmniOSDisplayProjectionManager.startWiredProjection(context, disp.displayId, castPort)
                                                            },
                                                            shape = CircleShape,
                                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                                            modifier = Modifier.height(34.dp)
                                                        ) {
                                                            Text("Project DeX", fontWeight = FontWeight.SemiBold)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                "wired" -> {
                                    var showAdbGuideDialog by remember { mutableStateOf(false) }

                                    if (showAdbGuideDialog) {
                                        AdbSecondScreenGuideDialog(
                                            port = castPort,
                                            activeDisplayId = projectedDisplayId ?: externalDisplays.firstOrNull()?.displayId ?: 2,
                                            onCopyCommand = { cmd, label ->
                                                clipboard.setText(AnnotatedString(cmd))
                                                Toast.makeText(context, "Copied $label", Toast.LENGTH_SHORT).show()
                                            },
                                            onDismiss = { showAdbGuideDialog = false }
                                        )
                                    }

                                    // Top Row: Wired Touchpad Control + Scan HDMI/2nd Screen + ADB Guide
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                if (!isCastingRunning) {
                                                    ServerManager.startCastingServer(context, castPort)
                                                }
                                                OmniOSStateEngine.setTouchpadFullScreenVisible(true)
                                            },
                                            shape = CircleShape,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color(0xFF0A0E17),
                                                contentColor = Color(0xFF38BDF8)
                                            ),
                                            border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.5f)),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                            modifier = Modifier
                                                .weight(1.25f)
                                                .height(38.dp.scaled(uiScale))
                                                .testTag("cast_wired_touchpad_button")
                                        ) {
                                            Text("Wired Touchpad", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                                        }

                                        FilledTonalButton(
                                            onClick = { OmniOSDisplayProjectionManager.refreshExternalDisplays() },
                                            shape = CircleShape,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                            modifier = Modifier
                                                .weight(0.85f)
                                                .height(38.dp.scaled(uiScale))
                                        ) {
                                            Text("Refresh", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        }

                                        FilledTonalButton(
                                            onClick = { showWirelessAdbDialog = true },
                                            shape = CircleShape,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                            modifier = Modifier
                                                .weight(0.95f)
                                                .height(38.dp.scaled(uiScale))
                                                .testTag("cast_wired_wireless_adb_button")
                                        ) {
                                            Text("Wireless ADB", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                                        }

                                        FilledTonalButton(
                                            onClick = { showAdbGuideDialog = true },
                                            shape = CircleShape,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                            modifier = Modifier
                                                .weight(0.9f)
                                                .height(38.dp.scaled(uiScale))
                                                .testTag("cast_adb_guide_button")
                                        ) {
                                            Text("ADB Guide", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                                        }
                                    }

                                    // Connected HDMI / USB-C DisplayPort / ADB Virtual 2nd Displays
                                    if (externalDisplays.isNotEmpty()) {
                                        externalDisplays.forEach { disp ->
                                            val isProjected = projectedDisplayId == disp.displayId
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = cs.surfaceContainer,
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
                                                        text = "${disp.name} (#${disp.displayId} • ${disp.width}×${disp.height})",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        if (isProjected) {
                                                            FilledTonalButton(
                                                                onClick = { OmniOSStateEngine.setTouchpadFullScreenVisible(true) },
                                                                shape = CircleShape,
                                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                                                modifier = Modifier.height(32.dp)
                                                            ) {
                                                                Text("Touchpad", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                                            }
                                                            Button(
                                                                onClick = { OmniOSDisplayProjectionManager.stopWiredProjection() },
                                                                colors = ButtonDefaults.buttonColors(
                                                                    containerColor = cs.errorContainer,
                                                                    contentColor = cs.onErrorContainer
                                                                ),
                                                                shape = CircleShape,
                                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                                                modifier = Modifier.height(32.dp)
                                                            ) {
                                                                Text("Stop", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                                            }
                                                        } else {
                                                            Button(
                                                                onClick = {
                                                                    if (!isCastingRunning) ServerManager.startCastingServer(context, castPort)
                                                                    OmniOSDisplayProjectionManager.startWiredProjection(context, disp.displayId, castPort)
                                                                },
                                                                shape = CircleShape,
                                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                                                modifier = Modifier.height(32.dp)
                                                            ) {
                                                                Text("Project 2nd Screen", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // 1-Tap ADB Virtual 2nd Screen Presets (1080p / 720p / Reset via Wireless Debugging without PC)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        FilledTonalButton(
                                            onClick = {
                                                if (!isCastingRunning) ServerManager.startCastingServer(context, castPort)
                                                val applied = OmniOSDisplayProjectionManager.trySetVirtualSecondaryDisplayDirect(context, "1920x1080/240")
                                                if (applied) {
                                                    Toast.makeText(context, "Created 1080p Virtual 2nd Screen", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    showWirelessAdbDialog = true
                                                }
                                            },
                                            shape = CircleShape,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(34.dp.scaled(uiScale))
                                                .testTag("cast_adb_virtual_1080p")
                                        ) {
                                            Text("+ 1080p 2nd", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        }

                                        FilledTonalButton(
                                            onClick = {
                                                if (!isCastingRunning) ServerManager.startCastingServer(context, castPort)
                                                val applied = OmniOSDisplayProjectionManager.trySetVirtualSecondaryDisplayDirect(context, "1280x720/160")
                                                if (applied) {
                                                    Toast.makeText(context, "Created 720p Virtual 2nd Screen", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    showWirelessAdbDialog = true
                                                }
                                            },
                                            shape = CircleShape,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(34.dp.scaled(uiScale))
                                                .testTag("cast_adb_virtual_720p")
                                        ) {
                                            Text("+ 720p 2nd", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        }

                                        FilledTonalButton(
                                            onClick = {
                                                OmniOSDisplayProjectionManager.stopWiredProjection()
                                                val cleared = OmniOSDisplayProjectionManager.trySetVirtualSecondaryDisplayDirect(context, null)
                                                if (cleared) {
                                                    Toast.makeText(context, "Removed Virtual 2nd Screen", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    showWirelessAdbDialog = true
                                                }
                                            },
                                            shape = CircleShape,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                            modifier = Modifier
                                                .weight(0.95f)
                                                .height(34.dp.scaled(uiScale))
                                                .testTag("cast_adb_virtual_reset")
                                        ) {
                                            Text("Reset 2nd", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        }
                                    }

                                    // USB Tunnel & scrcpy Quick Copy Rows
                                    val adbForwardCmd = OmniOSDisplayProjectionManager.getAdbForwardCommand(castPort)
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = cs.surfaceContainerHighest.copy(alpha = 0.45f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .horizontalScroll(rememberScrollState())
                                            ) {
                                                Text(
                                                    text = adbForwardCmd,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                    color = cs.onSurfaceVariant,
                                                    maxLines = 1
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            FilledTonalButton(
                                                onClick = {
                                                    clipboard.setText(AnnotatedString(adbForwardCmd))
                                                    Toast.makeText(context, "Copied USB Tunnel command", Toast.LENGTH_SHORT).show()
                                                },
                                                shape = CircleShape,
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                                modifier = Modifier
                                                    .height(34.dp)
                                                    .testTag("cast_adb_copy_button")
                                            ) {
                                                Text("Copy USB", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                            }
                                        }
                                    }
                                }

                                "receiver" -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        ResponsiveAdaptiveActionButton(
                                            icon = Icons.Default.QrCode2,
                                            mediumLabel = "QR",
                                            largeLabel = "Host QR",
                                            onClick = {
                                                if (!isCastingRunning) {
                                                    ServerManager.startCastingServer(context, savedCastPort)
                                                }
                                                onShowQr(
                                                    "Host QR",
                                                    OmniOSPairingManager.buildHostQrPayload(castPort),
                                                    webCastUrl
                                                )
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(40.dp.scaled(uiScale))
                                                .testTag("cast_host_show_qr_button")
                                        )

                                        ResponsiveAdaptiveActionButton(
                                            icon = Icons.Default.QrCodeScanner,
                                            mediumLabel = "Scan",
                                            largeLabel = "Scan QR",
                                            onClick = { showQrScanner = true },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(40.dp.scaled(uiScale))
                                                .testTag("cast_host_scan_qr_button")
                                        )

                                        ResponsiveAdaptiveActionButton(
                                            icon = Icons.Default.Radar,
                                            mediumLabel = "LAN",
                                            largeLabel = "Scan LAN",
                                            onClick = {
                                                OmniOSDiscoveryManager.refreshDiscovery(context, scanHosts = false, scanReceivers = true)
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(40.dp.scaled(uiScale))
                                                .testTag("cast_lan_refresh_receivers")
                                        )
                                    }

                                    OutboundInviteStatusBanner(
                                        state = outboundInvite,
                                        onDismiss = { OmniOSPairingManager.resetOutboundInviteState() }
                                    )

                                    if (discoveredReceivers.isNotEmpty()) {
                                        discoveredReceivers.forEach { rx ->
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = cs.surfaceContainer,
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
                                                        text = "${rx.deviceName} (${rx.ip})",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    FilledTonalButton(
                                                        onClick = {
                                                            if (!isCastingRunning) ServerManager.startCastingServer(context, castPort)
                                                            OmniOSPairingManager.sendCastInviteToReceiver(
                                                                receiverIp = rx.ip,
                                                                receiverPort = rx.port,
                                                                receiverName = rx.deviceName,
                                                                hostPort = castPort
                                                            )
                                                        },
                                                        shape = CircleShape,
                                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                                        modifier = Modifier.height(34.dp)
                                                    ) {
                                                        Text("Cast", fontWeight = FontWeight.SemiBold)
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TextField(
                                            value = manualReceiverInput,
                                            onValueChange = { manualReceiverInput = it },
                                            singleLine = true,
                                            placeholder = { Text("Receiver IP:8091", fontFamily = FontFamily.Monospace) },
                                            shape = RoundedCornerShape(14.dp),
                                            colors = TextFieldDefaults.colors(
                                                focusedContainerColor = cs.surfaceContainerHighest.copy(alpha = 0.65f),
                                                unfocusedContainerColor = cs.surfaceContainerHighest.copy(alpha = 0.5f),
                                                focusedIndicatorColor = Color.Transparent,
                                                unfocusedIndicatorColor = Color.Transparent
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("cast_manual_receiver_ip")
                                        )
                                        FilledTonalButton(
                                            onClick = {
                                                val parsed = OmniOSPairingManager.parseQrOrManualAddress(
                                                    rawInput = manualReceiverInput,
                                                    defaultRole = OmniOSQrRole.RECEIVER,
                                                    defaultPort = OmniOSPairingManager.DEFAULT_RECEIVER_LISTENER_PORT
                                                )
                                                if (parsed != null) {
                                                    if (!isCastingRunning) ServerManager.startCastingServer(context, castPort)
                                                    OmniOSPairingManager.sendCastInviteToReceiver(
                                                        receiverIp = parsed.ip,
                                                        receiverPort = parsed.port,
                                                        receiverName = parsed.deviceName,
                                                        hostPort = castPort
                                                    )
                                                } else {
                                                    Toast.makeText(context, "Enter valid IP", Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                            enabled = manualReceiverInput.isNotBlank(),
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .height(44.dp)
                                                .testTag("cast_send_manual_invite_button")
                                        ) {
                                            Text("Cast", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }

                                "builtin" -> {
                                    Button(
                                        onClick = {
                                            if (!isCastingRunning) ServerManager.startCastingServer(context, castPort)
                                            onLaunchBuiltInScreen("http://127.0.0.1:$castPort/?mode=builtin_screen")
                                        },
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(42.dp.scaled(uiScale))
                                            .testTag("cast_builtin_now_button")
                                    ) {
                                        Text("Launch Built-In OmniOS Desktop", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
                                    }
                                }

                                else -> {
                                    // Default: "web" — Only show web address after turning on Web Casting!
                                    if (isCastingRunning) {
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
                                                    text = webCastUrl,
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = cs.primary,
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
                                                largeLabel = "Copy URL",
                                                onClick = {
                                                    clipboard.setText(AnnotatedString(webCastUrl))
                                                    Toast.makeText(context, "Copied Web Cast URL", Toast.LENGTH_SHORT).show()
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(40.dp.scaled(uiScale))
                                                    .testTag("cast_web_copy_button")
                                            )

                                            ResponsiveAdaptiveActionButton(
                                                icon = Icons.Default.QrCode2,
                                                mediumLabel = "QR",
                                                largeLabel = "Show QR",
                                                onClick = {
                                                    onShowQr("Web Cast QR", webCastUrl, webCastUrl)
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(40.dp.scaled(uiScale))
                                                    .testTag("cast_web_qr_button")
                                            )

                                            ResponsiveAdaptiveActionButton(
                                                icon = Icons.Default.OpenInBrowser,
                                                mediumLabel = "Browser",
                                                largeLabel = "Browser",
                                                onClick = {
                                                    runCatching {
                                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(webCastUrl)))
                                                    }
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(40.dp.scaled(uiScale))
                                                    .testTag("cast_web_open_button")
                                            )
                                        }
                                    } else {
                                        Button(
                                            onClick = {
                                                ServerManager.startCastingServer(context, savedCastPort)
                                            },
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(42.dp.scaled(uiScale))
                                                .testTag("cast_web_turn_on_button")
                                        ) {
                                            Text("Turn On Web Casting", fontWeight = FontWeight.Bold, maxLines = 1)
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))

                            // Live Projection Resolution Selector (TV / Monitor Compatibility: Auto, 720p, 900p, 1080p, 1440p, 4K)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Resolution",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = cs.onSurfaceVariant
                                    )
                                    val activePreset = adminSettings.resolutionPreset
                                    Text(
                                        text = if (activePreset.width > 0) "${activePreset.width}×${activePreset.height}" else "Auto Fit",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = cs.primary
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OmniOSResolutionPreset.entries.forEach { preset ->
                                        val selected = adminSettings.projectionResolution == preset.id
                                        Surface(
                                            onClick = { OmniOSAdminConfigStore.setProjectionResolution(preset.id) },
                                            shape = CircleShape,
                                            color = if (selected) cs.primary else cs.surfaceContainerHighest.copy(alpha = 0.6f),
                                            contentColor = if (selected) cs.onPrimary else cs.onSurfaceVariant,
                                            modifier = Modifier
                                                .height(32.dp.scaled(uiScale))
                                                .testTag("cast_resolution_${preset.id}")
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(horizontal = 12.dp)
                                            ) {
                                                Text(
                                                    text = preset.label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Minimalist OS Bridge Status Row (Notification Bridge + External Display)
                            val notifAccessGranted = remember(isCastingRunning) {
                                OmniOSNotificationBridge.isNotificationAccessEnabled(context)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    onClick = {
                                        if (!OmniOSNotificationBridge.openNotificationAccessSettings(context)) {
                                            Toast.makeText(context, "Notification Access unavailable", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (notifAccessGranted) cs.primaryContainer.copy(alpha = 0.7f) else cs.surfaceContainerHighest.copy(alpha = 0.55f),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(34.dp.scaled(uiScale))
                                        .testTag("cast_notification_bridge_chip")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(if (notifAccessGranted) Color(0xFF10B981) else cs.outline)
                                        )
                                        Text(
                                            text = if (notifAccessGranted) "Notifications On" else "Enable Notifications",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (notifAccessGranted) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Surface(
                                    onClick = { OmniOSDisplayProjectionManager.refreshExternalDisplays() },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (externalDisplays.isNotEmpty()) cs.primaryContainer.copy(alpha = 0.7f) else cs.surfaceContainerHighest.copy(alpha = 0.55f),
                                    modifier = Modifier
                                        .height(34.dp.scaled(uiScale))
                                        .testTag("cast_external_displays_chip")
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 12.dp)
                                    ) {
                                        Text(
                                            text = if (externalDisplays.isNotEmpty()) "${externalDisplays.size} Display" else "USB-C Ready",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (externalDisplays.isNotEmpty()) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }

                            // Collapsible Port Row inside Casting Method card
                            Surface(
                                onClick = { castAdvancedExpanded = !castAdvancedExpanded },
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceContainerHighest.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("cast_advanced_settings_toggle")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Port",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = cs.onSurfaceVariant
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = ":$savedCastPort",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            color = cs.primary
                                        )
                                        Icon(
                                            imageVector = if (castAdvancedExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = "Toggle Port Config",
                                            tint = cs.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            AnimatedVisibility(visible = castAdvancedExpanded) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextField(
                                        value = castPortDraft,
                                        onValueChange = { input ->
                                            if (input.length <= 5 && input.all { it.isDigit() }) {
                                                castPortDraft = input
                                            }
                                        },
                                        label = { Text("Port") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = TextFieldDefaults.colors(
                                            focusedContainerColor = cs.surfaceContainerHighest.copy(alpha = 0.65f),
                                            unfocusedContainerColor = cs.surfaceContainerHighest.copy(alpha = 0.5f),
                                            focusedIndicatorColor = Color.Transparent,
                                            unfocusedIndicatorColor = Color.Transparent
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("cast_port_input")
                                    )
                                    FilledTonalButton(
                                        onClick = {
                                            val parsed = castPortDraft.toIntOrNull()?.coerceIn(1024, 65535)
                                                ?: ServerManager.DEFAULT_CASTING_PORT
                                            castPortDraft = parsed.toString()
                                            SettingsManager.setCastingPort(context, parsed)
                                            if (isCastingRunning) {
                                                ServerManager.restartCastingServer(context, parsed)
                                            }
                                            Toast.makeText(context, "Port set to $parsed", Toast.LENGTH_SHORT).show()
                                        },
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .height(42.dp.scaled(uiScale))
                                            .testTag("cast_apply_port_button")
                                    ) {
                                        Text("Apply", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }

                    // CARD: OMNIOS SHARED FILES (Starts with Blank File List; Host Can Add Files Anytime)
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = cs.surfaceContainerLow,
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cast_shared_files_card")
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
                                Text(
                                    text = "OmniOS Shared Files",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onSurface,
                                    maxLines = 1
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = if (adminSettings.fullStorageAccessEnabled || adminSettings.sharedCastPaths.isNotEmpty())
                                        cs.primaryContainer else cs.surfaceContainerHighest
                                ) {
                                    Text(
                                        text = if (adminSettings.fullStorageAccessEnabled) "Full Storage"
                                        else "${adminSettings.sharedCastPaths.size} shared",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (adminSettings.fullStorageAccessEnabled || adminSettings.sharedCastPaths.isNotEmpty())
                                            cs.onPrimaryContainer else cs.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        maxLines = 1
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onAddSharedFile,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(38.dp.scaled(uiScale))
                                        .testTag("cast_quick_add_files_btn")
                                ) {
                                    Text("+ Add Files", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                                }

                                FilledTonalButton(
                                    onClick = onAddSharedFolder,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(38.dp.scaled(uiScale))
                                        .testTag("cast_quick_add_folder_btn")
                                ) {
                                    Text("+ Add Folder", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }

                                if (adminSettings.sharedCastPaths.isNotEmpty()) {
                                    OutlinedButton(
                                        onClick = { com.troikoss.continuum_explorer.server.omnios.OmniOSAdminConfigStore.clearSharedPaths() },
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                        modifier = Modifier
                                            .height(38.dp.scaled(uiScale))
                                            .testTag("cast_quick_clear_files_btn")
                                    ) {
                                        Text("Clear", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    }
                                }
                            }

                            if (!adminSettings.fullStorageAccessEnabled && adminSettings.sharedCastPaths.isEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = cs.surfaceContainerHighest.copy(alpha = 0.35f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "No files shared yet. Tap + Add Files or + Add Folder anytime to share with OmniOS.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    )
                                }
                            } else if (adminSettings.sharedCastPaths.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    adminSettings.sharedCastPaths.forEach { path ->
                                        val fileObj = remember(path) { java.io.File(path) }
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = cs.surfaceContainer,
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
                                                    text = fileObj.name.ifBlank { path },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                IconButton(
                                                    onClick = {
                                                        com.troikoss.continuum_explorer.server.omnios.OmniOSAdminConfigStore.removeSharedPath(path)
                                                    },
                                                    modifier = Modifier.size(28.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Close,
                                                        contentDescription = "Remove Shared Item",
                                                        modifier = Modifier.size(16.dp)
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

            if (isWideScreen) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(modifier = Modifier.weight(1.08f)) { hostLeftPane() }
                    Box(modifier = Modifier.weight(0.92f)) {
                        HostingAdminInspector(
                            onAddSharedFile = onAddSharedFile,
                            onAddSharedFolder = onAddSharedFolder
                        )
                    }
                }
            } else {
                hostLeftPane()

                Surface(
                    onClick = { mobileAdminExpanded = !mobileAdminExpanded },
                    shape = RoundedCornerShape(20.dp),
                    color = cs.surfaceContainerLow,
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cast_mobile_admin_toggle")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Workspace & Files",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Icon(
                            imageVector = if (mobileAdminExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = "Toggle Workspace & Files"
                        )
                    }
                }

                AnimatedVisibility(visible = mobileAdminExpanded) {
                    HostingAdminInspector(
                        onAddSharedFile = onAddSharedFile,
                        onAddSharedFolder = onAddSharedFolder
                    )
                }
            }
        } else {
            // RECEIVER ROLE
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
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
                                    .background(if (isReceiverListening) Color(0xFF10B981) else cs.outlineVariant)
                            )
                            Text(
                                text = "Receiver Mode",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                        Text(
                            text = "$deviceIp:$receiverPort",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            color = cs.primary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                onShowQr(
                                    "Receiver QR",
                                    OmniOSPairingManager.buildReceiverQrPayload(),
                                    "$deviceIp:$receiverPort"
                                )
                            },
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .testTag("receiver_show_qr_button")
                        ) {
                            Text("My QR", maxLines = 1, fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = { showQrScanner = true },
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .testTag("receiver_scan_host_qr_button")
                        ) {
                            Text("Scan Host QR", maxLines = 1, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Discovered LAN Hosts
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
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
                            text = "Nearby Hosts",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        FilledTonalButton(
                            onClick = {
                                OmniOSDiscoveryManager.refreshDiscovery(context, scanHosts = true, scanReceivers = false)
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(32.dp)
                                .testTag("receiver_refresh_hosts_button")
                        ) {
                            Text("Scan", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (discoveredHosts.isEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isScanningHosts) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            }
                            Text(
                                text = "Searching LAN hosts...",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    } else {
                        discoveredHosts.forEach { host ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${host.deviceName} (${host.ip}:${host.port})",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = {
                                            OmniOSPairingManager.requestLocalReceiverPermission(
                                                hostIp = host.ip,
                                                hostPort = host.port,
                                                hostDeviceName = host.deviceName
                                            )
                                        },
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                        modifier = Modifier.height(34.dp)
                                    ) {
                                        Text("Connect", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = cs.outlineVariant.copy(alpha = 0.35f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextField(
                            value = manualHostInput,
                            onValueChange = { manualHostInput = it },
                            singleLine = true,
                            placeholder = { Text("Host IP:8080", fontFamily = FontFamily.Monospace) },
                            shape = RoundedCornerShape(14.dp),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = cs.surfaceContainerHighest.copy(alpha = 0.65f),
                                unfocusedContainerColor = cs.surfaceContainerHighest.copy(alpha = 0.5f),
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("receiver_manual_host_ip")
                        )
                        Button(
                            onClick = {
                                val parsed = OmniOSPairingManager.parseQrOrManualAddress(
                                    rawInput = manualHostInput,
                                    defaultRole = OmniOSQrRole.HOST,
                                    defaultPort = ServerManager.DEFAULT_CASTING_PORT
                                )
                                if (parsed != null) {
                                    OmniOSPairingManager.requestLocalReceiverPermission(
                                        hostIp = parsed.ip,
                                        hostPort = parsed.port,
                                        hostDeviceName = parsed.deviceName
                                    )
                                } else {
                                    Toast.makeText(context, "Enter valid IP", Toast.LENGTH_SHORT).show()
                                }
                            },
                            enabled = manualHostInput.isNotBlank(),
                            shape = CircleShape,
                            modifier = Modifier
                                .height(44.dp)
                                .testTag("receiver_manual_connect_button")
                        ) {
                            Text("Connect", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OutboundInviteStatusBanner(
    state: OutboundInviteState,
    onDismiss: () -> Unit
) {
    if (state is OutboundInviteState.Idle) return
    val cs = MaterialTheme.colorScheme
    val (bg, fg, label, showSpinner) = when (state) {
        is OutboundInviteState.Sending -> Quad(cs.secondaryContainer, cs.onSecondaryContainer, "Contacting ${state.targetName}...", true)
        is OutboundInviteState.WaitingForReceiver -> Quad(cs.primaryContainer, cs.onPrimaryContainer, "Waiting for ${state.targetName}...", true)
        is OutboundInviteState.Accepted -> Quad(cs.primaryContainer, cs.onPrimaryContainer, "${state.targetName} connected", false)
        is OutboundInviteState.Declined -> Quad(cs.errorContainer, cs.onErrorContainer, "${state.targetName} declined", false)
        is OutboundInviteState.Failed -> Quad(cs.errorContainer, cs.onErrorContainer, state.message, false)
        OutboundInviteState.Idle -> return
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showSpinner) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = fg
                )
            } else {
                Icon(Icons.Default.CastConnected, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = fg,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = fg, modifier = Modifier.size(16.dp))
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun AdbSecondScreenGuideDialog(
    port: Int,
    activeDisplayId: Int,
    onCopyCommand: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val pkgName = context.packageName
    val grantWriteSecureCmd = "adb shell pm grant $pkgName android.permission.WRITE_SECURE_SETTINGS"
    val create1080pCmd = OmniOSDisplayProjectionManager.getAdbVirtualDisplayCommand("1920x1080/240")
    val resetDisplayCmd = OmniOSDisplayProjectionManager.getAdbResetVirtualDisplayCommand()
    val usbForwardCmd = OmniOSDisplayProjectionManager.getAdbForwardCommand(port)
    val scrcpyCmd = OmniOSDisplayProjectionManager.getScrcpySecondScreenCommand(activeDisplayId)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "ADB 2nd Screen Guide",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Method 1: Virtual Secondary Hardware Display
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "1. Create Virtual 2nd Hardware Display",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = cs.primary
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = cs.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = create1080pCmd,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { onCopyCommand(create1080pCmd, "1080p 2nd Screen Command") },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier.weight(1f).height(34.dp)
                            ) {
                                Text("Copy 1080p Cmd", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { onCopyCommand(resetDisplayCmd, "Reset 2nd Screen Command") },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier.weight(1f).height(34.dp)
                            ) {
                                Text("Copy Reset Cmd", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }
                    }
                }

                // Method 2: Grant 1-Tap On-Device Toggle Permission
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "2. Enable 1-Tap On-Device 2nd Screen (One-Time)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = cs.primary
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = cs.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = grantWriteSecureCmd,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        FilledTonalButton(
                            onClick = { onCopyCommand(grantWriteSecureCmd, "1-Tap Permission Command") },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.fillMaxWidth().height(34.dp)
                        ) {
                            Text("Copy 1-Tap Permission Cmd", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }

                // Method 3: Scrcpy Independent 2nd Display Stream
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "3. Stream 2nd Display to PC via Scrcpy",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = cs.primary
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = cs.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = scrcpyCmd,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        FilledTonalButton(
                            onClick = { onCopyCommand(scrcpyCmd, "Scrcpy 2nd Screen Command") },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.fillMaxWidth().height(34.dp)
                        ) {
                            Text("Copy Scrcpy 2nd Screen Cmd", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }

                // Method 4: USB-C ADB Port Forwarding
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "4. USB-C Zero-Latency Localhost Tunnel",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = cs.primary
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = cs.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "$usbForwardCmd\nOpen http://localhost:$port",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        FilledTonalButton(
                            onClick = { onCopyCommand(usbForwardCmd, "ADB Forward Command") },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.fillMaxWidth().height(34.dp)
                        ) {
                            Text("Copy ADB Forward Cmd", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = CircleShape
            ) {
                Text("Done", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun WirelessAdbDesktopDialog(
    localIp: String,
    castPort: Int,
    isCastingRunning: Boolean,
    onCopyCommand: (cmd: String, label: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val status by OmniOSWirelessAdbDesktopManager.status.collectAsState()

    var pairPort by remember { mutableStateOf("") }
    var pairCode by remember { mutableStateOf("") }
    var connectPort by remember { mutableStateOf("") }
    var selectedSpec by remember { mutableStateOf(OmniOSWirelessAdbDesktopManager.PRESET_FHD) }

    DisposableEffect(Unit) {
        OmniOSWirelessAdbDesktopManager.refreshStatus(context)
        OmniOSDisplayProjectionManager.refreshExternalDisplays()
        OmniOSWirelessAdbDesktopManager.startPortDiscovery(context)
        onDispose {
            OmniOSWirelessAdbDesktopManager.stopPortDiscovery()
        }
    }

    LaunchedEffect(status.discoveredPairPort) {
        if (status.discoveredPairPort > 0 && pairPort.isBlank()) {
            pairPort = status.discoveredPairPort.toString()
        }
    }

    LaunchedEffect(status.discoveredConnectPort) {
        if (status.discoveredConnectPort > 0 && connectPort.isBlank()) {
            connectPort = status.discoveredConnectPort.toString()
        }
    }

    val generatedCmd = remember(localIp, pairPort, pairCode, connectPort, selectedSpec, status.discoveredConnectPort) {
        OmniOSWirelessAdbDesktopManager.buildWirelessAdbSetupCommand(
            context = context,
            ip = "127.0.0.1",
            pairPort = pairPort.trim(),
            pairingCode = pairCode.trim(),
            connectPort = connectPort.trim(),
            resolutionSpec = selectedSpec
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Wireless Debugging 2nd Display (No PC)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Status Chips Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (status.hasWriteSecureSettings) Color(0xFF10B981).copy(alpha = 0.18f) else cs.surfaceContainerHighest,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (status.hasWriteSecureSettings) "ADB Grant OK" else "Grant Needed",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (status.hasWriteSecureSettings) Color(0xFF10B981) else cs.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (status.forceDesktopModeEnabled) cs.primaryContainer else cs.surfaceContainerHighest,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (status.forceDesktopModeEnabled) "Desktop ON" else "Desktop OFF",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (status.forceDesktopModeEnabled) cs.onPrimaryContainer else cs.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (status.virtualDisplayDetected) Color(0xFF38BDF8).copy(alpha = 0.2f) else cs.surfaceContainerHighest,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (status.virtualDisplayDetected) "Display #${status.virtualDisplayId}" else "No Display",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (status.virtualDisplayDetected) Color(0xFF38BDF8) else cs.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                // System Wireless Debugging & Status Refresh
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (!OmniOSWirelessAdbDesktopManager.openWirelessDebuggingSettings(context)) {
                                Toast.makeText(context, "Developer Options unavailable", Toast.LENGTH_SHORT).show()
                            }
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(38.dp)
                            .testTag("wadb_open_settings_btn")
                    ) {
                        Text("Wireless Debugging", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = {
                            OmniOSWirelessAdbDesktopManager.refreshStatus(context)
                            OmniOSDisplayProjectionManager.refreshExternalDisplays()
                            OmniOSWirelessAdbDesktopManager.startPortDiscovery(context)
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(0.7f)
                            .height(38.dp)
                            .testTag("wadb_refresh_btn")
                    ) {
                        Text("Refresh", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }

                // Direct 1-Tap Hidden Desktop + Virtual Display Presets (Executes on-device via Wireless Debugging)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            selectedSpec = OmniOSWirelessAdbDesktopManager.PRESET_FHD
                            scope.launch {
                                val (ok, msg) = OmniOSWirelessAdbDesktopManager.executeOnDeviceWirelessAdb2ndDisplay(
                                    context = context,
                                    pairPortInput = pairPort,
                                    pairingCodeInput = pairCode,
                                    connectPortInput = connectPort,
                                    resolutionSpec = selectedSpec
                                )
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                if (ok) OmniOSDisplayProjectionManager.refreshExternalDisplays()
                            }
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .testTag("wadb_enable_1080p")
                    ) {
                        Text("1080p 2nd", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = {
                            selectedSpec = OmniOSWirelessAdbDesktopManager.PRESET_HD
                            scope.launch {
                                val (ok, msg) = OmniOSWirelessAdbDesktopManager.executeOnDeviceWirelessAdb2ndDisplay(
                                    context = context,
                                    pairPortInput = pairPort,
                                    pairingCodeInput = pairCode,
                                    connectPortInput = connectPort,
                                    resolutionSpec = selectedSpec
                                )
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                if (ok) OmniOSDisplayProjectionManager.refreshExternalDisplays()
                            }
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .testTag("wadb_enable_720p")
                    ) {
                        Text("720p 2nd", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val (_, msg) = OmniOSWirelessAdbDesktopManager.executeOnDeviceWirelessAdb2ndDisplay(
                                    context = context,
                                    pairPortInput = pairPort,
                                    pairingCodeInput = pairCode,
                                    connectPortInput = connectPort,
                                    resolutionSpec = ""
                                )
                                OmniOSDisplayProjectionManager.stopWiredProjection()
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(0.9f)
                            .height(36.dp)
                            .testTag("wadb_disable_btn")
                    ) {
                        Text("Disable", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }

                // Cast Virtual Display directly when detected
                if (status.virtualDisplayDetected && status.virtualDisplayId != null) {
                    Button(
                        onClick = {
                            if (!isCastingRunning) ServerManager.startCastingServer(context, castPort)
                            OmniOSDisplayProjectionManager.startWiredProjection(context, status.virtualDisplayId!!, castPort)
                            Toast.makeText(context, "Projecting OmniOS to Display #${status.virtualDisplayId}", Toast.LENGTH_SHORT).show()
                        },
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .testTag("wadb_project_virtual_btn")
                    ) {
                        Text("Cast to Virtual Display #${status.virtualDisplayId}", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }

                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))

                // Zero-PC Wireless Debugging Pair / Connect Fields (Auto-Filled via mDNS when Wireless Debugging is active)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TextField(
                        value = pairPort,
                        onValueChange = { if (it.length <= 5 && it.all { c -> c.isDigit() }) pairPort = it },
                        label = { Text("Pair Port") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = TextFieldDefaults.colors(
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    TextField(
                        value = pairCode,
                        onValueChange = { if (it.length <= 8 && it.all { c -> c.isDigit() }) pairCode = it },
                        label = { Text("Code") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = TextFieldDefaults.colors(
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    TextField(
                        value = connectPort,
                        onValueChange = { if (it.length <= 5 && it.all { c -> c.isDigit() }) connectPort = it },
                        label = { Text("Port") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = TextFieldDefaults.colors(
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                // Primary PC-Free On-Device Execution Button
                Button(
                    onClick = {
                        scope.launch {
                            val (ok, msg) = OmniOSWirelessAdbDesktopManager.executeOnDeviceWirelessAdb2ndDisplay(
                                context = context,
                                pairPortInput = pairPort,
                                pairingCodeInput = pairCode,
                                connectPortInput = connectPort,
                                resolutionSpec = selectedSpec
                            )
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            if (ok) {
                                OmniOSDisplayProjectionManager.refreshExternalDisplays()
                            }
                        }
                    },
                    enabled = !status.isRunningCommand,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .testTag("wadb_run_on_device_btn")
                ) {
                    Text(
                        text = if (status.isRunningCommand) "Running on Device..." else "Run via Wireless Debugging (No PC)",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                if (status.lastExecutionLog.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cs.surfaceContainerHighest.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = status.lastExecutionLog,
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = cs.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = generatedCmd,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                FilledTonalButton(
                    onClick = { onCopyCommand(generatedCmd, "Wireless ADB Desktop Command") },
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .testTag("wadb_copy_cmd_btn")
                ) {
                    Text("Copy Command", fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = CircleShape
            ) {
                Text("Done", fontWeight = FontWeight.Bold)
            }
        }
    )
}


