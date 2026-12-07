package com.troikoss.continuum_explorer.ui.components.hosting

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.troikoss.continuum_explorer.server.ServerManager
import com.troikoss.continuum_explorer.server.omnios.OmniOSAdminConfigStore
import com.troikoss.continuum_explorer.server.omnios.OmniOSStateEngine
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class MinimalDeckMode(val label: String) {
    TOUCHPAD("Touchpad"),
    KEYPAD_COMBO("Pad + Keys"),
    MEDIA("Media"),
    PRESENTER("Slides")
}

internal fun ensureRemoteBootAndSendInput(vararg pairs: Pair<String, Any>) {
    if (!OmniOSStateEngine.isRemoteBootActivated.value) {
        OmniOSStateEngine.activateRemoteBootSequence()
    }
    val json = JSONObject()
    for ((k, v) in pairs) {
        json.put(k, v)
    }
    OmniOSStateEngine.dispatchHostRemoteInput(json)
}

/**
 * Root host overlay providing:
 * 1. Minimalist Material 3 full-screen Touchpad & Keyboard+Touchpad controller.
 * 2. Draggable floating Material 3 PiP bubble for 1-tap controller access.
 */
@Composable
fun OmniOSRemoteControlOverlays() {
    val serverState by ServerManager.state.collectAsState()
    val isTouchpadFullScreen by OmniOSStateEngine.touchpadFullScreenVisible.collectAsState()
    val showPipBubble by OmniOSStateEngine.showFloatingPipBubble.collectAsState()
    val isBootActivated by OmniOSStateEngine.isRemoteBootActivated.collectAsState()

    val isOmniOSActive = serverState.isCastingRunning

    Box(modifier = Modifier.fillMaxSize()) {
        if (isOmniOSActive && showPipBubble && !isTouchpadFullScreen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = 20.dp),
                contentAlignment = Alignment.BottomEnd
            ) {
                OmniOSFloatingPipBubble(
                    onExpandTouchpad = {
                        OmniOSStateEngine.setTouchpadFullScreenVisible(true)
                    },
                    onDismissPip = {
                        OmniOSStateEngine.setFloatingPipBubbleVisible(false)
                    }
                )
            }
        }

        AnimatedVisibility(
            visible = isTouchpadFullScreen,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            OmniOSTouchpadFullScreenWindow(
                isBootActivated = isBootActivated,
                onMinimizeToPip = {
                    OmniOSStateEngine.setTouchpadFullScreenVisible(false)
                    OmniOSStateEngine.setFloatingPipBubbleVisible(true)
                },
                onClose = {
                    OmniOSStateEngine.setTouchpadFullScreenVisible(false)
                }
            )
        }
    }
}

@Composable
fun OmniOSTouchpadFullScreenWindow(
    isBootActivated: Boolean,
    onMinimizeToPip: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val adminSettings by OmniOSAdminConfigStore.settings.collectAsState()
    val activeWorkspace by OmniOSStateEngine.activeWorkspaceFlow.collectAsState()
    val keyboardController = LocalSoftwareKeyboardController.current
    val imeFocusRequester = remember { FocusRequester() }

    var activeMode by remember { mutableStateOf(MinimalDeckMode.TOUCHPAD) }
    var showImeInputBar by remember { mutableStateOf(false) }
    var showToolsSheet by remember { mutableStateOf(false) }
    var showDpadPanel by remember { mutableStateOf(false) }
    var isAirMouseLaserActive by remember { mutableStateOf(false) }
    var imeTextBuffer by remember { mutableStateOf("") }

    LaunchedEffect(showImeInputBar) {
        if (showImeInputBar) {
            delay(80L)
            runCatching { imeFocusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    DisposableEffect(isAirMouseLaserActive) {
        if (!isAirMouseLaserActive) {
            OmniOSStateEngine.dispatchLaserPointer(0f, 0f, false)
            onDispose { }
        } else {
            val sensorMgr = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val gyro = sensorMgr?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent?) {
                    val vals = event?.values ?: return
                    if (vals.size >= 3) {
                        val dx = (-vals[2] * 26f).coerceIn(-45f, 45f)
                        val dy = (-vals[0] * 26f).coerceIn(-45f, 45f)
                        if (abs(dx) > 0.35f || abs(dy) > 0.35f) {
                            OmniOSStateEngine.dispatchLaserPointer(dx, dy, true)
                        }
                    }
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            }
            if (gyro != null) {
                sensorMgr.registerListener(listener, gyro, SensorManager.SENSOR_DELAY_GAME)
            }
            OmniOSStateEngine.dispatchLaserPointer(0f, 0f, true)
            onDispose {
                sensorMgr?.unregisterListener(listener)
                OmniOSStateEngine.dispatchLaserPointer(0f, 0f, false)
            }
        }
    }

    BackHandler {
        when {
            showImeInputBar -> {
                showImeInputBar = false
                keyboardController?.hide()
            }
            showToolsSheet -> showToolsSheet = false
            else -> onMinimizeToPip()
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = colors.background
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            val isWideScreen = maxWidth >= 600.dp
            val isLandscapeCompact = maxWidth > maxHeight && maxHeight < 520.dp

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Single Clean Minimalist Material 3 Header Bar
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = colors.surfaceContainer,
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Mode Segmented Pill Switcher
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            MinimalDeckMode.entries.forEach { mode ->
                                val selected = activeMode == mode
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) colors.primaryContainer else colors.surfaceContainerLow,
                                    modifier = Modifier
                                        .height(38.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .testTag("mode_tab_${mode.name.lowercase()}")
                                        .clickable {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            activeMode = mode
                                        }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 12.dp)
                                    ) {
                                        Text(
                                            text = mode.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        // Compact Right Utility Actions
                        val utilityBtnSize = if (isWideScreen) 48.dp else 44.dp
                        IconButton(
                            onClick = {
                                showImeInputBar = !showImeInputBar
                                if (showImeInputBar) showToolsSheet = false
                            },
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = if (showImeInputBar) colors.primaryContainer else colors.surfaceContainer,
                                contentColor = if (showImeInputBar) colors.onPrimaryContainer else colors.onSurfaceVariant
                            ),
                            modifier = Modifier
                                .size(utilityBtnSize)
                                .testTag("touchpad_toggle_ime_bar")
                        ) {
                            Icon(Icons.Default.Keyboard, contentDescription = "System Keyboard Input", modifier = Modifier.size(20.dp))
                        }

                        IconButton(
                            onClick = {
                                showToolsSheet = !showToolsSheet
                                if (showToolsSheet) showImeInputBar = false
                            },
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = if (showToolsSheet) colors.primaryContainer else colors.surfaceContainer,
                                contentColor = if (showToolsSheet) colors.onPrimaryContainer else colors.onSurfaceVariant
                            ),
                            modifier = Modifier
                                .size(utilityBtnSize)
                                .testTag("touchpad_toggle_tools")
                        ) {
                            Icon(Icons.Default.Tune, contentDescription = "Controls & Scale", modifier = Modifier.size(20.dp))
                        }

                        IconButton(
                            onClick = onMinimizeToPip,
                            modifier = Modifier
                                .size(utilityBtnSize)
                                .testTag("touchpad_minimize_pip")
                        ) {
                            Icon(
                                Icons.Default.PictureInPictureAlt,
                                contentDescription = "Minimize to PiP",
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        IconButton(
                            onClick = onClose,
                            modifier = Modifier
                                .size(utilityBtnSize)
                                .testTag("touchpad_close_button")
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Close Controller",
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // On-Demand Minimalist IME Text & Clipboard Bar (hidden by default for zero clutter)
                AnimatedVisibility(visible = showImeInputBar) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = colors.surfaceContainer,
                        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("touchpad_ime_bar")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = imeTextBuffer,
                                onValueChange = { imeTextBuffer = it },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                placeholder = { Text("Type or paste text") },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if (imeTextBuffer.isNotBlank()) {
                                            ensureRemoteBootAndSendInput("type" to "key", "text" to imeTextBuffer, "key" to "")
                                            imeTextBuffer = ""
                                            keyboardController?.hide()
                                        }
                                    }
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(imeFocusRequester)
                            )

                            FilledTonalIconButton(
                                onClick = {
                                    val clip = clipboardManager.getText()?.text.orEmpty()
                                    if (clip.isNotEmpty()) {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        if (imeTextBuffer.isBlank()) {
                                            ensureRemoteBootAndSendInput("type" to "key", "text" to clip, "key" to "")
                                        } else {
                                            imeTextBuffer += clip
                                        }
                                    }
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.ContentPaste, contentDescription = "Paste Clipboard", modifier = Modifier.size(20.dp))
                            }

                            FilledIconButton(
                                onClick = {
                                    if (imeTextBuffer.isNotBlank()) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        ensureRemoteBootAndSendInput("type" to "key", "text" to imeTextBuffer, "key" to "")
                                        imeTextBuffer = ""
                                        keyboardController?.hide()
                                    }
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send Text", modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }

                // On-Demand Minimalist Tools & Pointer Tuning Drawer
                AnimatedVisibility(visible = showToolsSheet) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = colors.surfaceContainer,
                        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("touchpad_tools_sheet")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MinimalActionPill("Beam Clip") {
                                    val clip = clipboardManager.getText()?.text.orEmpty()
                                    if (clip.isNotBlank()) {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        OmniOSStateEngine.dispatchClipboardBeam(clip)
                                    }
                                }
                                MinimalActionPill("Desktop $activeWorkspace") {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    OmniOSStateEngine.dispatchWorkspaceSwitch(delta = 1)
                                }
                                MinimalActionPill("Overview") {
                                    OmniOSStateEngine.dispatchMissionControlToggle()
                                }
                                MinimalActionPill("D-Pad", active = showDpadPanel) {
                                    showDpadPanel = !showDpadPanel
                                }
                                MinimalActionPill("Laser", active = isAirMouseLaserActive) {
                                    isAirMouseLaserActive = !isAirMouseLaserActive
                                }
                                MinimalActionPill("Host Connect") {
                                    OmniOSStateEngine.openAppWindow("host_connect")
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Cursor Speed", style = MaterialTheme.typography.labelMedium, color = colors.onSurface)
                                    Text("${adminSettings.cursorSpeedPercent}%", style = MaterialTheme.typography.labelMedium, color = colors.primary)
                                }
                                Slider(
                                    value = adminSettings.cursorSpeedPercent.toFloat(),
                                    onValueChange = { OmniOSAdminConfigStore.setCursorSpeedPercent(it.roundToInt()) },
                                    valueRange = 50f..250f
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Text Scale", style = MaterialTheme.typography.labelMedium, color = colors.onSurface)
                                    Text("${adminSettings.textScalePercent}%", style = MaterialTheme.typography.labelMedium, color = colors.primary)
                                }
                                Slider(
                                    value = adminSettings.textScalePercent.toFloat(),
                                    onValueChange = { OmniOSAdminConfigStore.setTextScalePercent(it.roundToInt()) },
                                    valueRange = 80f..160f
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("UI Scale", style = MaterialTheme.typography.labelMedium, color = colors.onSurface)
                                    Text("${adminSettings.uiDensityPercent}%", style = MaterialTheme.typography.labelMedium, color = colors.primary)
                                }
                                Slider(
                                    value = adminSettings.uiDensityPercent.toFloat(),
                                    onValueChange = { OmniOSAdminConfigStore.setUiDensityPercent(it.roundToInt()) },
                                    valueRange = 85f..150f
                                )
                            }
                        }
                    }
                }

                // Active Minimalist Deck Body
                when (activeMode) {
                    MinimalDeckMode.TOUCHPAD -> {
                        OmniOSMinimalTrackpadDeck(
                            isBootActivated = isBootActivated,
                            cursorSpeedPercent = adminSettings.cursorSpeedPercent,
                            showDpadPanel = showDpadPanel,
                            compactButtons = false,
                            onUniversalEdgeCrossMinimize = onMinimizeToPip,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }

                    MinimalDeckMode.KEYPAD_COMBO -> {
                        if (isLandscapeCompact) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OmniOSMinimalTrackpadDeck(
                                    isBootActivated = isBootActivated,
                                    cursorSpeedPercent = adminSettings.cursorSpeedPercent,
                                    showDpadPanel = showDpadPanel,
                                    compactButtons = true,
                                    onUniversalEdgeCrossMinimize = onMinimizeToPip,
                                    modifier = Modifier
                                        .weight(0.42f)
                                        .fillMaxHeight()
                                )
                                OmniOSMinimalKeyboardDeck(
                                    compact = true,
                                    onSummonIme = {
                                        showImeInputBar = true
                                        showToolsSheet = false
                                    },
                                    modifier = Modifier
                                        .weight(0.58f)
                                        .fillMaxHeight()
                                )
                            }
                        } else {
                            OmniOSMinimalTrackpadDeck(
                                isBootActivated = isBootActivated,
                                cursorSpeedPercent = adminSettings.cursorSpeedPercent,
                                showDpadPanel = showDpadPanel,
                                compactButtons = true,
                                onUniversalEdgeCrossMinimize = onMinimizeToPip,
                                modifier = Modifier
                                    .weight(if (isWideScreen) 0.48f else 0.44f)
                                    .fillMaxWidth()
                            )
                            OmniOSMinimalKeyboardDeck(
                                compact = !isWideScreen,
                                onSummonIme = {
                                    showImeInputBar = true
                                    showToolsSheet = false
                                },
                                modifier = Modifier
                                    .weight(if (isWideScreen) 0.52f else 0.56f)
                                    .fillMaxWidth()
                            )
                        }
                    }

                    MinimalDeckMode.MEDIA -> {
                        OmniOSMinimalMediaDeck(
                            audioOutputTarget = adminSettings.audioRoute,
                            onSelectAudioOutputTarget = { target ->
                                OmniOSAdminConfigStore.setAudioRoute(target)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }

                    MinimalDeckMode.PRESENTER -> {
                        OmniOSMinimalPresenterDeck(
                            isLaserActive = isAirMouseLaserActive,
                            onToggleLaser = {
                                isAirMouseLaserActive = !isAirMouseLaserActive
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            cinemaModeEnabled = adminSettings.presentationModeEnabled,
                            onToggleCinemaMode = {
                                OmniOSAdminConfigStore.setPresentationModeEnabled(!adminSettings.presentationModeEnabled)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

/**
 * Minimalist Material 3 draggable floating PiP pill for 1-tap Touchpad access.
 */
@Composable
fun OmniOSFloatingPipBubble(
    onExpandTouchpad: () -> Unit,
    onDismissPip: () -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var isExpanded by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    offsetX += dragAmount.x
                    offsetY += dragAmount.y
                }
            }
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = colors.surfaceContainerHigh,
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, colors.outlineVariant)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilledIconButton(
                    onClick = {
                        if (!isExpanded) isExpanded = true else onExpandTouchpad()
                    },
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("pip_touchpad_bubble")
                ) {
                    Icon(
                        imageVector = Icons.Default.TouchApp,
                        contentDescription = "Open Touchpad",
                        modifier = Modifier.size(20.dp)
                    )
                }

                AnimatedVisibility(visible = isExpanded) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onExpandTouchpad,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Text("Touchpad", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }

                        IconButton(
                            onClick = { ensureRemoteBootAndSendInput("type" to "dpad", "key" to "LEFT") },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous")
                        }

                        IconButton(
                            onClick = { ensureRemoteBootAndSendInput("type" to "dpad", "key" to "RIGHT") },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next")
                        }

                        IconButton(
                            onClick = {
                                isExpanded = false
                                onDismissPip()
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
