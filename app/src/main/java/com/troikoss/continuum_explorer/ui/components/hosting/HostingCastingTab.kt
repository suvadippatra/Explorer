package com.troikoss.continuum_explorer.ui.components.hosting

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.unit.dp
import com.troikoss.continuum_explorer.managers.SettingsManager
import com.troikoss.continuum_explorer.server.ServerManager
import com.troikoss.continuum_explorer.server.SyncPlayRoomState
import com.troikoss.continuum_explorer.server.UnifiedServerState
import com.troikoss.continuum_explorer.server.omnios.OmniOSDiscoveryManager
import com.troikoss.continuum_explorer.server.omnios.OmniOSDisplayProjectionManager
import com.troikoss.continuum_explorer.server.omnios.OmniOSPairingManager
import com.troikoss.continuum_explorer.server.omnios.OmniOSQrRole
import com.troikoss.continuum_explorer.server.omnios.OmniOSStateEngine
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
                    val activeCastMethod = adminSettings.activeCastMethod
                    var castPortDraft by remember(savedCastPort) { mutableStateOf(savedCastPort.toString()) }
                    var castAdvancedExpanded by remember { mutableStateOf(false) }

                    // CARD 1: DESKTOP CAST ENGINE & OLED TOUCHPAD LAUNCHER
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
                                        text = "OmniOS DeX Engine",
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
                                    if (isCastingRunning) {
                                        FilledTonalButton(
                                            onClick = { ServerManager.restartCastingServer(context, savedCastPort) },
                                            shape = CircleShape,
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                            modifier = Modifier
                                                .height(36.dp.scaled(uiScale))
                                                .testTag("cast_restart_button")
                                        ) {
                                            Text("Reload", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        }
                                    }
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

                            // Prominent Full-Width OLED Touchpad & Physical Keyboard Deck Launcher
                            Button(
                                onClick = {
                                    if (!isCastingRunning) {
                                        ServerManager.startCastingServer(context, savedCastPort)
                                    }
                                    OmniOSStateEngine.setTouchpadFullScreenVisible(true)
                                },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF0A0E17),
                                    contentColor = Color(0xFF38BDF8)
                                ),
                                border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp.scaled(uiScale))
                                    .testTag("cast_open_touchpad_button")
                            ) {
                                Text(
                                    text = "OLED Touchpad & Physical Keyboard",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }

                            // Collapsible Port Row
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

                    // CARD 2: MUTUALLY EXCLUSIVE 5-WAY CASTING METHOD SELECTOR (Only 1 Method Active at Once)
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
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Casting Method",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onSurface,
                                    maxLines = 1
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = cs.primaryContainer
                                ) {
                                    Text(
                                        text = "1 Active Mode",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = cs.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        maxLines = 1
                                    )
                                }
                            }

                            // 5 Exclusive Method Pills arranged in 2 clean rows (zero truncation)
                            val methodsRow1 = listOf(
                                "web" to "Web Browser",
                                "wireless" to "Wireless TV",
                                "wired" to "Wired HDMI/USB"
                            )
                            val methodsRow2 = listOf(
                                "receiver" to "App Receiver",
                                "builtin" to "Built-In Screen"
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                methodsRow1.forEach { (id, label) ->
                                    val selected = activeCastMethod == id
                                    Surface(
                                        onClick = { OmniOSDisplayProjectionManager.selectExclusiveCastMethod(id) },
                                        shape = CircleShape,
                                        color = if (selected) cs.primary else cs.surfaceContainerHighest.copy(alpha = 0.6f),
                                        contentColor = if (selected) cs.onPrimary else cs.onSurfaceVariant,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(36.dp.scaled(uiScale))
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                methodsRow2.forEach { (id, label) ->
                                    val selected = activeCastMethod == id
                                    Surface(
                                        onClick = { OmniOSDisplayProjectionManager.selectExclusiveCastMethod(id) },
                                        shape = CircleShape,
                                        color = if (selected) cs.primary else cs.surfaceContainerHighest.copy(alpha = 0.6f),
                                        contentColor = if (selected) cs.onPrimary else cs.onSurfaceVariant,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(36.dp.scaled(uiScale))
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                                maxLines = 1
                                            )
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
                                        Button(
                                            onClick = {
                                                if (!isCastingRunning) ServerManager.startCastingServer(context, castPort)
                                                OmniOSDisplayProjectionManager.refreshExternalDisplays()
                                                val wirelessDisp = externalDisplays.firstOrNull()
                                                if (wirelessDisp != null) {
                                                    OmniOSDisplayProjectionManager.startWiredProjection(context, wirelessDisp.displayId, castPort)
                                                } else {
                                                    val launched = OmniOSDisplayProjectionManager.openWirelessDisplaySettings(context)
                                                    if (!launched) {
                                                        Toast.makeText(context, "Wireless Display settings unavailable", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            },
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .weight(1.3f)
                                                .height(38.dp.scaled(uiScale))
                                                .testTag("cast_wireless_open_button")
                                        ) {
                                            Text("Wireless Display", fontWeight = FontWeight.Bold, maxLines = 1)
                                        }

                                        FilledTonalButton(
                                            onClick = { OmniOSDisplayProjectionManager.refreshExternalDisplays() },
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .weight(0.9f)
                                                .height(38.dp.scaled(uiScale))
                                        ) {
                                            Text("Refresh", fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        }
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
                                                        Button(
                                                            onClick = {
                                                                if (!isCastingRunning) ServerManager.startCastingServer(context, castPort)
                                                                OmniOSDisplayProjectionManager.startWiredProjection(context, disp.displayId, castPort)
                                                            },
                                                            shape = CircleShape,
                                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                                            modifier = Modifier.height(34.dp)
                                                        ) {
                                                            Text("Project HDMI", fontWeight = FontWeight.Bold)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    val adbCmd = OmniOSDisplayProjectionManager.getAdbReverseCommand(castPort)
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
                                            Text(
                                                text = adbCmd,
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                color = cs.onSurfaceVariant,
                                                maxLines = 1,
                                                modifier = Modifier.weight(1f)
                                            )
                                            FilledTonalButton(
                                                onClick = {
                                                    clipboard.setText(AnnotatedString(adbCmd))
                                                    Toast.makeText(context, "Copied USB command", Toast.LENGTH_SHORT).show()
                                                },
                                                shape = CircleShape,
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                                modifier = Modifier
                                                    .height(30.dp)
                                                    .testTag("cast_adb_copy_button")
                                            ) {
                                                Text("Copy USB", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }

                                "receiver" -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        FilledTonalButton(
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
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(36.dp.scaled(uiScale))
                                                .testTag("cast_host_show_qr_button")
                                        ) {
                                            Text("Host QR", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        }

                                        FilledTonalButton(
                                            onClick = { showQrScanner = true },
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(36.dp.scaled(uiScale))
                                                .testTag("cast_host_scan_qr_button")
                                        ) {
                                            Text("Scan QR", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        }

                                        FilledTonalButton(
                                            onClick = {
                                                OmniOSDiscoveryManager.refreshDiscovery(context, scanHosts = false, scanReceivers = true)
                                            },
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(36.dp.scaled(uiScale))
                                                .testTag("cast_lan_refresh_receivers")
                                        ) {
                                            Text("Scan LAN", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        }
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
                                        Text("Launch Built-In OmniOS Desktop", fontWeight = FontWeight.Bold, maxLines = 1)
                                    }
                                }

                                else -> {
                                    // Default: "web" (Web Browser Cast)
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp),
                                        color = cs.surfaceContainerHighest.copy(alpha = 0.55f)
                                    ) {
                                        Text(
                                            text = webCastUrl,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isCastingRunning) cs.primary else cs.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                            maxLines = 1
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        FilledTonalButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(webCastUrl))
                                                Toast.makeText(context, "Copied Web Cast URL", Toast.LENGTH_SHORT).show()
                                            },
                                            shape = CircleShape,
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(36.dp.scaled(uiScale))
                                                .testTag("cast_web_copy_button")
                                        ) {
                                            Text("Copy URL", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        }

                                        FilledTonalButton(
                                            onClick = {
                                                if (!isCastingRunning) ServerManager.startCastingServer(context, castPort)
                                                onShowQr("Web Cast QR", webCastUrl, webCastUrl)
                                            },
                                            shape = CircleShape,
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(36.dp.scaled(uiScale))
                                                .testTag("cast_web_qr_button")
                                        ) {
                                            Text("Show QR", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        }

                                        FilledTonalButton(
                                            onClick = {
                                                if (!isCastingRunning) ServerManager.startCastingServer(context, castPort)
                                                runCatching {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(webCastUrl)))
                                                }
                                            },
                                            shape = CircleShape,
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(36.dp.scaled(uiScale))
                                                .testTag("cast_web_open_button")
                                        ) {
                                            Text("Browser", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // CARD 3: SYNCPLAY IN CASTING
                    SyncPlayControlCard(
                        syncState = syncState,
                        livePositionMs = liveSyncPosMs,
                        syncPlayWebUrl = webCastUrl,
                        isCastingContext = true,
                        onPickMediaFile = onPickSyncPlayMedia,
                        onShowSyncQr = { onShowQr("OmniOS Cast QR", webCastUrl, webCastUrl) }
                    )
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
