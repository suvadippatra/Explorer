package com.troikoss.continuum_explorer.ui.components.hosting

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.troikoss.continuum_explorer.server.ServerManager
import com.troikoss.continuum_explorer.server.omnios.OmniOSAdminConfigStore
import com.troikoss.continuum_explorer.server.omnios.OmniOSDocumentPreviewEngine
import com.troikoss.continuum_explorer.server.omnios.OmniOSStateEngine
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private val OledPureBlack = Color(0xFF000000)
private val OledSurfaceDark = Color(0xFF07090E)
private val OledKeycapBg = Color(0xFF0D1017)
private val OledKeycapSpecialBg = Color(0xFF131824)
private val OledKeycapBorder = Color(0xFF22293A)
private val OledAccentCyan = Color(0xFF38BDF8)
private val OledAccentEmerald = Color(0xFF10B981)

private enum class OledDeckMode {
    TOUCHPAD_ONLY,
    KEYBOARD_ONLY,
    TABLET_COMBO
}

private fun ensureRemoteBootAndSendInput(vararg pairs: Pair<String, Any>) {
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
 * Root host overlay that provides:
 * 1. The full-screen Pure OLED Black (#000000) 60fps OmniOS Touchpad + Physical Keyboard Controller window.
 * 2. The draggable Floating PiP Control Bubble with quick actions for Touchpad, Physical Keyboard, and D-Pad.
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
                    .padding(end = 16.dp, bottom = 24.dp),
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
    val adminSettings by OmniOSAdminConfigStore.settings.collectAsState()
    val keyboardController = LocalSoftwareKeyboardController.current
    val gboardFocusRequester = remember { FocusRequester() }

    var showDpadPanel by remember { mutableStateOf(false) }
    var showDisplayScalePanel by remember { mutableStateOf(false) }
    var showGboardPasteBar by remember { mutableStateOf(false) }
    var gboardTextBuffer by remember { mutableStateOf("") }
    var mobileMode by remember { mutableStateOf(OledDeckMode.TOUCHPAD_ONLY) }
    var tabletMode by remember { mutableStateOf(OledDeckMode.TABLET_COMBO) }

    BackHandler {
        onMinimizeToPip()
    }

    // Pure OLED Black (#000000) Full-Screen Surface for AMOLED power efficiency & zero light bleed
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = OledPureBlack
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(OledPureBlack)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            val isTabletOrFoldable = maxWidth >= 600.dp || (maxWidth >= 540.dp && maxHeight >= 540.dp)
            val activeMode = if (isTabletOrFoldable) tabletMode else mobileMode

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Top Pure OLED Control Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(OledSurfaceDark)
                        .border(1.dp, OledKeycapBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Left: Status Dot + Mode Switcher Pills
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(if (isBootActivated) OledAccentEmerald else OledAccentCyan)
                        )

                        if (isTabletOrFoldable) {
                            // Tablet / Foldable supports Combined Keyboard + Touchpad Deck OR individual full modes
                            OledModePill(
                                label = "Deck",
                                selected = activeMode == OledDeckMode.TABLET_COMBO,
                                onClick = { tabletMode = OledDeckMode.TABLET_COMBO }
                            )
                            OledModePill(
                                label = "Touchpad",
                                selected = activeMode == OledDeckMode.TOUCHPAD_ONLY,
                                onClick = { tabletMode = OledDeckMode.TOUCHPAD_ONLY }
                            )
                            OledModePill(
                                label = "Keyboard",
                                selected = activeMode == OledDeckMode.KEYBOARD_ONLY,
                                onClick = { tabletMode = OledDeckMode.KEYBOARD_ONLY }
                            )
                        } else {
                            // Mobile shows EITHER Full Touchpad OR Full Physical Keyboard at once
                            OledModePill(
                                label = "Touchpad",
                                selected = activeMode == OledDeckMode.TOUCHPAD_ONLY,
                                onClick = { mobileMode = OledDeckMode.TOUCHPAD_ONLY }
                            )
                            OledModePill(
                                label = "Keyboard",
                                selected = activeMode == OledDeckMode.KEYBOARD_ONLY,
                                onClick = { mobileMode = OledDeckMode.KEYBOARD_ONLY }
                            )
                        }
                    }

                    // Right: Quick Action Icons (Gboard Paste / URL, D-Pad, Display Scale, PiP, Close)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = { showGboardPasteBar = !showGboardPasteBar },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentPaste,
                                contentDescription = "Gboard Paste & Browser Bar",
                                tint = if (showGboardPasteBar) OledAccentCyan else Color(0xFF94A3B8),
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = { showDpadPanel = !showDpadPanel },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Gamepad,
                                contentDescription = "Toggle D-Pad",
                                tint = if (showDpadPanel) OledAccentEmerald else Color(0xFF94A3B8),
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = { showDisplayScalePanel = !showDisplayScalePanel },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Display Scale & Speed",
                                tint = if (showDisplayScalePanel) OledAccentCyan else Color(0xFF94A3B8),
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = onMinimizeToPip,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PictureInPictureAlt,
                                contentDescription = "Minimize to PiP",
                                tint = Color(0xFFE2E8F0),
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close Controller",
                                tint = Color(0xFF94A3B8),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Gboard Paste / Text Stream / Custom Browser Search & URL Bar
                AnimatedVisibility(visible = showGboardPasteBar || activeMode == OledDeckMode.KEYBOARD_ONLY || activeMode == OledDeckMode.TABLET_COMBO) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(OledSurfaceDark)
                            .border(1.dp, OledKeycapBorder, RoundedCornerShape(12.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = gboardTextBuffer,
                            onValueChange = { gboardTextBuffer = it },
                            singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                            placeholder = {
                                Text(
                                    "Type/Paste with Gboard or enter URL / #search...",
                                    color = Color(0xFF64748B),
                                    fontSize = 12.sp
                                )
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = OledAccentCyan,
                                unfocusedBorderColor = OledKeycapBorder,
                                focusedContainerColor = OledPureBlack,
                                unfocusedContainerColor = OledPureBlack
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (gboardTextBuffer.isNotBlank()) {
                                        ensureRemoteBootAndSendInput("type" to "key", "text" to gboardTextBuffer, "key" to "")
                                        gboardTextBuffer = ""
                                        keyboardController?.hide()
                                    }
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .focusRequester(gboardFocusRequester)
                        )

                        // Paste from Host Gboard Clipboard & Send immediately
                        FilledTonalButton(
                            onClick = {
                                val clip = clipboardManager.getText()?.text.orEmpty()
                                if (clip.isNotEmpty()) {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (gboardTextBuffer.isBlank()) {
                                        ensureRemoteBootAndSendInput("type" to "key", "text" to clip, "key" to "")
                                    } else {
                                        gboardTextBuffer += clip
                                    }
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = OledKeycapSpecialBg,
                                contentColor = OledAccentCyan
                            ),
                            modifier = Modifier.height(42.dp)
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = "Paste Clipboard", modifier = Modifier.size(15.dp))
                            Text(" Paste", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }

                        // Send typed/pasted Gboard text to active OmniOS window
                        Button(
                            onClick = {
                                if (gboardTextBuffer.isNotBlank()) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    ensureRemoteBootAndSendInput("type" to "key", "text" to gboardTextBuffer, "key" to "")
                                    gboardTextBuffer = ""
                                    keyboardController?.hide()
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = OledAccentCyan,
                                contentColor = OledPureBlack
                            ),
                            modifier = Modifier.height(42.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send Text", modifier = Modifier.size(15.dp))
                            Text(" Send", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }

                        // Open URL or Custom Search in Cast Browser AND/OR Host Device Browser
                        FilledTonalButton(
                            onClick = {
                                val targetQuery = gboardTextBuffer.trim().ifEmpty {
                                    clipboardManager.getText()?.text?.trim().orEmpty()
                                }.ifEmpty { "https://en.m.wikipedia.org" }
                                ensureRemoteBootAndSendInput("type" to "move", "dx" to 0.0, "dy" to 0.0)
                                OmniOSStateEngine.handleWindowAction(
                                    JSONObject().apply {
                                        put("action", "open")
                                        put("appId", "browser")
                                        put("title", "Web Browser")
                                        put("appData", JSONObject().apply {
                                            put("url", targetQuery)
                                        })
                                    }
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = OledKeycapSpecialBg,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.height(42.dp)
                        ) {
                            Text("Cast Web", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }

                        FilledTonalButton(
                            onClick = {
                                val targetQuery = gboardTextBuffer.trim().ifEmpty {
                                    clipboardManager.getText()?.text?.trim().orEmpty()
                                }.ifEmpty { "https://www.google.com" }
                                OmniOSDocumentPreviewEngine.openInHostDefaultBrowser(context, targetQuery)
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = Color(0xFF064E3B),
                                contentColor = Color(0xFFA7F3D0)
                            ),
                            modifier = Modifier.height(42.dp)
                        ) {
                            Icon(Icons.Default.OpenInBrowser, contentDescription = "Host Browser", modifier = Modifier.size(15.dp))
                            Text(" Host", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Live Display Scale & Cursor Speed Drawer
                AnimatedVisibility(visible = showDisplayScalePanel) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = OledSurfaceDark),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, OledKeycapBorder, RoundedCornerShape(14.dp))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Cursor Speed", color = Color(0xFFE2E8F0), fontSize = 12.sp)
                                Text("${adminSettings.cursorSpeedPercent}%", color = OledAccentCyan, fontSize = 12.sp)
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
                                Text("Cast Text Scale", color = Color(0xFFE2E8F0), fontSize = 12.sp)
                                Text("${adminSettings.textScalePercent}%", color = OledAccentCyan, fontSize = 12.sp)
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
                                Text("Cast UI Density", color = Color(0xFFE2E8F0), fontSize = 12.sp)
                                Text("${adminSettings.uiDensityPercent}%", color = OledAccentCyan, fontSize = 12.sp)
                            }
                            Slider(
                                value = adminSettings.uiDensityPercent.toFloat(),
                                onValueChange = { OmniOSAdminConfigStore.setUiDensityPercent(it.roundToInt()) },
                                valueRange = 85f..150f
                            )
                        }
                    }
                }

                // Main Content Body: Adaptive Tablet Combo vs Single Fullscreen Mode
                when (activeMode) {
                    OledDeckMode.TOUCHPAD_ONLY -> {
                        OmniOSOledTrackpadDeck(
                            isBootActivated = isBootActivated,
                            cursorSpeedPercent = adminSettings.cursorSpeedPercent,
                            showDpadPanel = showDpadPanel,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }

                    OledDeckMode.KEYBOARD_ONLY -> {
                        OmniOSPhysicalKeyboardDeck(
                            showMouseStrip = true,
                            onSummonGboard = {
                                showGboardPasteBar = true
                                gboardFocusRequester.requestFocus()
                                keyboardController?.show()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }

                    OledDeckMode.TABLET_COMBO -> {
                        // Tablet / Foldable DeX Deck: Both OLED Multi-Touch Trackpad AND Physical Keyboard
                        OmniOSOledTrackpadDeck(
                            isBootActivated = isBootActivated,
                            cursorSpeedPercent = adminSettings.cursorSpeedPercent,
                            showDpadPanel = showDpadPanel,
                            modifier = Modifier
                                .weight(0.48f)
                                .fillMaxWidth()
                        )
                        OmniOSPhysicalKeyboardDeck(
                            showMouseStrip = false,
                            onSummonGboard = {
                                showGboardPasteBar = true
                                gboardFocusRequester.requestFocus()
                                keyboardController?.show()
                            },
                            modifier = Modifier
                                .weight(0.52f)
                                .fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OledModePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) OledAccentCyan.copy(alpha = 0.2f) else OledPureBlack)
            .border(
                width = 1.dp,
                color = if (selected) OledAccentCyan else OledKeycapBorder,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) OledAccentCyan else Color(0xFF94A3B8),
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun OmniOSOledTrackpadDeck(
    isBootActivated: Boolean,
    cursorSpeedPercent: Int,
    showDpadPanel: Boolean,
    modifier: Modifier = Modifier
) {
    var lastTouchPoint by remember { mutableStateOf<Offset?>(null) }
    var isLeftDragLocked by remember { mutableStateOf(false) }
    val speedMult = (cursorSpeedPercent / 100f).coerceIn(0.5f, 2.5f)

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Pure OLED Black Trackpad Surface
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(20.dp))
                    .background(OledPureBlack)
                    .border(
                        width = 1.2.dp,
                        color = if (!isBootActivated) OledAccentCyan.copy(alpha = 0.7f) else OledKeycapBorder,
                        shape = RoundedCornerShape(20.dp)
                    )
                    .pointerInput(speedMult) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downTime = System.currentTimeMillis()
                            var prevPos = down.position
                            var totalDistance = 0f
                            var maxPointers = 1
                            lastTouchPoint = down.position

                            if (!OmniOSStateEngine.isRemoteBootActivated.value) {
                                OmniOSStateEngine.activateRemoteBootSequence()
                            }

                            do {
                                val event = awaitPointerEvent()
                                val activeChanges = event.changes.filter { it.pressed }
                                if (activeChanges.size > maxPointers) {
                                    maxPointers = activeChanges.size
                                }
                                if (activeChanges.size == 1) {
                                    val change = activeChanges.first()
                                    val delta = change.position - prevPos
                                    prevPos = change.position
                                    lastTouchPoint = change.position
                                    val dist = hypot(delta.x, delta.y)
                                    totalDistance += dist

                                    if (dist > 0.15f) {
                                        val accel = (1.2f + (dist * 0.05f)).coerceAtMost(3.4f) * speedMult
                                        ensureRemoteBootAndSendInput(
                                            "type" to "move",
                                            "dx" to (delta.x * accel).toDouble(),
                                            "dy" to (delta.y * accel).toDouble()
                                        )
                                    }
                                    change.consume()
                                } else if (activeChanges.size >= 2) {
                                    val change = activeChanges.first()
                                    val delta = change.position - prevPos
                                    prevPos = change.position
                                    val dist = hypot(delta.x, delta.y)
                                    totalDistance += dist
                                    if (abs(delta.x) > 0.4f || abs(delta.y) > 0.4f) {
                                        ensureRemoteBootAndSendInput(
                                            "type" to "scroll",
                                            "dx" to (-delta.x * 1.8f).toDouble(),
                                            "dy" to (-delta.y * 1.8f).toDouble()
                                        )
                                    }
                                    activeChanges.forEach { it.consume() }
                                }
                            } while (event.changes.any { it.pressed })

                            lastTouchPoint = null
                            val elapsed = System.currentTimeMillis() - downTime
                            if (totalDistance < 16f && elapsed < 260L) {
                                if (maxPointers >= 2) {
                                    ensureRemoteBootAndSendInput("type" to "right_click")
                                } else {
                                    ensureRemoteBootAndSendInput("type" to "click")
                                }
                            }
                        }
                    }
            ) {
                // Ultra-subtle OLED laser grid & active touch ring
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val step = 52.dp.toPx()
                    var x = step
                    while (x < size.width) {
                        drawLine(
                            color = Color.White.copy(alpha = 0.022f),
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = 1f
                        )
                        x += step
                    }
                    var y = step
                    while (y < size.height) {
                        drawLine(
                            color = Color.White.copy(alpha = 0.022f),
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1f
                        )
                        y += step
                    }
                    lastTouchPoint?.let { pt ->
                        drawCircle(
                            color = OledAccentCyan.copy(alpha = 0.18f),
                            radius = 36.dp.toPx(),
                            center = pt
                        )
                        drawCircle(
                            color = OledAccentCyan.copy(alpha = 0.85f),
                            radius = 7.dp.toPx(),
                            center = pt
                        )
                    }
                }

                if (!isBootActivated) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.TouchApp,
                            contentDescription = "Touch to Start",
                            tint = OledAccentCyan,
                            modifier = Modifier.size(38.dp)
                        )
                        Text(
                            text = "Touch OLED Pad to Start DeX Stream",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                }

                if (showDpadPanel) {
                    OmniOSDpadOverlay(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(12.dp)
                    )
                }
            }

            // Dedicated Right-Edge Vertical Scrollbar Strip
            Box(
                modifier = Modifier
                    .width(34.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(16.dp))
                    .background(OledSurfaceDark)
                    .border(1.dp, OledKeycapBorder, RoundedCornerShape(16.dp))
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            ensureRemoteBootAndSendInput(
                                "type" to "scroll",
                                "dx" to 0.0,
                                "dy" to (dragAmount.y * 2.5f).toDouble()
                            )
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowUp,
                        contentDescription = "Scroll Up",
                        tint = Color(0xFF64748B),
                        modifier = Modifier.size(18.dp)
                    )
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(44.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(OledAccentCyan.copy(alpha = 0.55f))
                    )
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Scroll Down",
                        tint = Color(0xFF64748B),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Tactile Mouse Buttons Row: Left Click, Drag/Resize Lock, Right Click
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1.25f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(OledKeycapBg)
                    .border(1.dp, OledKeycapBorder, RoundedCornerShape(14.dp))
                    .clickable {
                        ensureRemoteBootAndSendInput("type" to "click")
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("LEFT CLICK", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }

            Box(
                modifier = Modifier
                    .weight(1.0f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isLeftDragLocked) OledAccentCyan.copy(alpha = 0.24f) else OledSurfaceDark)
                    .border(
                        width = 1.dp,
                        color = if (isLeftDragLocked) OledAccentCyan else OledKeycapBorder,
                        shape = RoundedCornerShape(14.dp)
                    )
                    .clickable {
                        isLeftDragLocked = !isLeftDragLocked
                        ensureRemoteBootAndSendInput("type" to if (isLeftDragLocked) "down" else "up")
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isLeftDragLocked) "RELEASE DRAG" else "DRAG / RESIZE",
                    color = if (isLeftDragLocked) OledAccentCyan else Color(0xFFCBD5E1),
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            }

            Box(
                modifier = Modifier
                    .weight(1.25f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(OledKeycapBg)
                    .border(1.dp, OledKeycapBorder, RoundedCornerShape(14.dp))
                    .clickable {
                        ensureRemoteBootAndSendInput("type" to "right_click")
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("RIGHT CLICK", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

private data class PhysicalKeySpec(
    val label: String,
    val shiftLabel: String = label,
    val weight: Float = 1f,
    val specialKey: String? = null,
    val isAccent: Boolean = false
)

/**
 * Physical-Style Mechanical/Laptop Tactile Keyboard built with the Pure OLED Black theme.
 * Supports Shift, Caps Lock, Function shortcuts, Arrow cluster, and 1-tap Gboard summoning.
 */
@Composable
private fun OmniOSPhysicalKeyboardDeck(
    showMouseStrip: Boolean,
    onSummonGboard: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    var isShiftActive by remember { mutableStateOf(false) }
    var isCapsLocked by remember { mutableStateOf(false) }
    var isCtrlActive by remember { mutableStateOf(false) }

    val effectiveUpper = isShiftActive xor isCapsLocked

    val row0 = remember {
        listOf(
            PhysicalKeySpec("Esc", weight = 1.1f, specialKey = "ESCAPE"),
            PhysicalKeySpec("Tab", weight = 1.1f, specialKey = "TAB"),
            PhysicalKeySpec("Home", weight = 1.1f, specialKey = "HOME"),
            PhysicalKeySpec("End", weight = 1.1f, specialKey = "END"),
            PhysicalKeySpec("PgUp", weight = 1.1f, specialKey = "PAGE_UP"),
            PhysicalKeySpec("PgDn", weight = 1.1f, specialKey = "PAGE_DOWN"),
            PhysicalKeySpec("Launcher", weight = 1.35f, specialKey = "DEX_LAUNCHER", isAccent = true),
            PhysicalKeySpec("Gboard", weight = 1.35f, specialKey = "GBOARD_SUMMON", isAccent = true),
            PhysicalKeySpec("Del", weight = 1.1f, specialKey = "DELETE")
        )
    }

    val row1 = remember {
        listOf(
            PhysicalKeySpec("`", "~"),
            PhysicalKeySpec("1", "!"),
            PhysicalKeySpec("2", "@"),
            PhysicalKeySpec("3", "#"),
            PhysicalKeySpec("4", "$"),
            PhysicalKeySpec("5", "%"),
            PhysicalKeySpec("6", "^"),
            PhysicalKeySpec("7", "&"),
            PhysicalKeySpec("8", "*"),
            PhysicalKeySpec("9", "("),
            PhysicalKeySpec("0", ")"),
            PhysicalKeySpec("-", "_"),
            PhysicalKeySpec("=", "+"),
            PhysicalKeySpec("⌫", weight = 1.55f, specialKey = "BACKSPACE")
        )
    }

    val row2 = remember {
        listOf(
            PhysicalKeySpec("Tab", weight = 1.35f, specialKey = "TAB"),
            PhysicalKeySpec("q", "Q"),
            PhysicalKeySpec("w", "W"),
            PhysicalKeySpec("e", "E"),
            PhysicalKeySpec("r", "R"),
            PhysicalKeySpec("t", "T"),
            PhysicalKeySpec("y", "Y"),
            PhysicalKeySpec("u", "U"),
            PhysicalKeySpec("i", "I"),
            PhysicalKeySpec("o", "O"),
            PhysicalKeySpec("p", "P"),
            PhysicalKeySpec("[", "{"),
            PhysicalKeySpec("]", "}"),
            PhysicalKeySpec("\\", "|", weight = 1.2f)
        )
    }

    val row3 = remember {
        listOf(
            PhysicalKeySpec("Caps", weight = 1.55f, specialKey = "CAPS"),
            PhysicalKeySpec("a", "A"),
            PhysicalKeySpec("s", "S"),
            PhysicalKeySpec("d", "D"),
            PhysicalKeySpec("f", "F"),
            PhysicalKeySpec("g", "G"),
            PhysicalKeySpec("h", "H"),
            PhysicalKeySpec("j", "J"),
            PhysicalKeySpec("k", "K"),
            PhysicalKeySpec("l", "L"),
            PhysicalKeySpec(";", ":"),
            PhysicalKeySpec("'", "\""),
            PhysicalKeySpec("Enter ↵", weight = 1.85f, specialKey = "ENTER", isAccent = true)
        )
    }

    val row4 = remember {
        listOf(
            PhysicalKeySpec("Shift ⇧", weight = 1.85f, specialKey = "SHIFT"),
            PhysicalKeySpec("z", "Z"),
            PhysicalKeySpec("x", "X"),
            PhysicalKeySpec("c", "C"),
            PhysicalKeySpec("v", "V"),
            PhysicalKeySpec("b", "B"),
            PhysicalKeySpec("n", "N"),
            PhysicalKeySpec("m", "M"),
            PhysicalKeySpec(",", "<"),
            PhysicalKeySpec(".", ">"),
            PhysicalKeySpec("/", "?"),
            PhysicalKeySpec("▲", weight = 1.15f, specialKey = "UP"),
            PhysicalKeySpec("⇧", weight = 1.25f, specialKey = "SHIFT")
        )
    }

    val row5 = remember {
        listOf(
            PhysicalKeySpec("Ctrl", weight = 1.25f, specialKey = "CTRL"),
            PhysicalKeySpec("DeX", weight = 1.25f, specialKey = "DEX_LAUNCHER"),
            PhysicalKeySpec("Alt", weight = 1.2f, specialKey = "ALT"),
            PhysicalKeySpec("SPACE", weight = 4.6f, specialKey = "SPACE"),
            PhysicalKeySpec("◄", weight = 1.15f, specialKey = "LEFT"),
            PhysicalKeySpec("▼", weight = 1.15f, specialKey = "DOWN"),
            PhysicalKeySpec("►", weight = 1.15f, specialKey = "RIGHT")
        )
    }

    fun onPhysicalKeyPressed(spec: PhysicalKeySpec) {
        haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
        when (spec.specialKey) {
            "SHIFT" -> {
                isShiftActive = !isShiftActive
                return
            }
            "CAPS" -> {
                isCapsLocked = !isCapsLocked
                return
            }
            "CTRL" -> {
                isCtrlActive = !isCtrlActive
                return
            }
            "ALT" -> return
            "GBOARD_SUMMON" -> {
                onSummonGboard()
                return
            }
            "DEX_LAUNCHER" -> {
                ensureRemoteBootAndSendInput("type" to "key", "text" to "", "key" to "META")
                return
            }
            "SPACE" -> {
                ensureRemoteBootAndSendInput("type" to "key", "text" to " ", "key" to "")
            }
            "UP", "DOWN", "LEFT", "RIGHT" -> {
                ensureRemoteBootAndSendInput("type" to "dpad", "key" to spec.specialKey)
            }
            "BACKSPACE", "ENTER", "ESCAPE", "TAB", "DELETE", "HOME", "END", "PAGE_UP", "PAGE_DOWN" -> {
                ensureRemoteBootAndSendInput("type" to "key", "text" to "", "key" to spec.specialKey)
            }
            else -> {
                val outText = if (spec.label.length == 1 && spec.label[0].isLetter()) {
                    if (effectiveUpper) spec.shiftLabel else spec.label
                } else {
                    if (isShiftActive) spec.shiftLabel else spec.label
                }
                ensureRemoteBootAndSendInput(
                    "type" to "key",
                    "text" to outText,
                    "key" to "",
                    "ctrl" to isCtrlActive
                )
                if (isShiftActive) isShiftActive = false
                if (isCtrlActive) isCtrlActive = false
            }
        }
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(OledPureBlack)
            .border(1.dp, OledKeycapBorder, RoundedCornerShape(18.dp))
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (showMouseStrip) {
            // Quick Mouse & Scrollbar strip when in Fullscreen Keyboard Mode on Mobile
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .background(OledKeycapSpecialBg)
                        .border(1.dp, OledKeycapBorder, RoundedCornerShape(10.dp))
                        .clickable { ensureRemoteBootAndSendInput("type" to "click") },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Left Click", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .background(OledKeycapSpecialBg)
                        .border(1.dp, OledKeycapBorder, RoundedCornerShape(10.dp))
                        .clickable { ensureRemoteBootAndSendInput("type" to "right_click") },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Right Click", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    modifier = Modifier
                        .weight(1.1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .background(OledAccentCyan.copy(alpha = 0.16f))
                        .border(1.dp, OledAccentCyan.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .clickable { onSummonGboard() },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.Keyboard, contentDescription = "Gboard", tint = OledAccentCyan, modifier = Modifier.size(14.dp))
                        Text("Gboard Paste", color = OledAccentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        val allRows = listOf(row0, row1, row2, row3, row4, row5)
        for ((rowIdx, rowSpecs) in allRows.withIndex()) {
            Row(
                modifier = Modifier
                    .weight(if (rowIdx == 0) 0.82f else 1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (spec in rowSpecs) {
                    val isModifierActive = (spec.specialKey == "SHIFT" && isShiftActive) ||
                        (spec.specialKey == "CAPS" && isCapsLocked) ||
                        (spec.specialKey == "CTRL" && isCtrlActive)

                    val displayLabel = when {
                        spec.specialKey != null -> spec.label
                        spec.label.length == 1 && spec.label[0].isLetter() -> {
                            if (effectiveUpper) spec.shiftLabel else spec.label
                        }
                        else -> if (isShiftActive) spec.shiftLabel else spec.label
                    }

                    val keyBg = when {
                        isModifierActive -> OledAccentCyan.copy(alpha = 0.28f)
                        spec.isAccent -> OledAccentCyan.copy(alpha = 0.16f)
                        spec.specialKey != null -> OledKeycapSpecialBg
                        else -> OledKeycapBg
                    }

                    val keyBorder = when {
                        isModifierActive -> OledAccentCyan
                        spec.isAccent -> OledAccentCyan.copy(alpha = 0.55f)
                        else -> OledKeycapBorder
                    }

                    Box(
                        modifier = Modifier
                            .weight(spec.weight)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                            .background(keyBg)
                            .border(1.dp, keyBorder, RoundedCornerShape(8.dp))
                            .clickable { onPhysicalKeyPressed(spec) },
                        contentAlignment = Alignment.Center
                    ) {
                        // Subtle secondary shift character in top-right corner for number/symbol keys
                        if (spec.specialKey == null && spec.shiftLabel != spec.label && !spec.label[0].isLetter()) {
                            Text(
                                text = if (isShiftActive) spec.label else spec.shiftLabel,
                                color = Color(0xFF64748B),
                                fontSize = 8.sp,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 2.dp, end = 4.dp)
                            )
                        }

                        Text(
                            text = displayLabel,
                            color = if (isModifierActive || spec.isAccent) OledAccentCyan else Color(0xFFF1F5F9),
                            fontSize = if (displayLabel.length > 3) 10.sp else 13.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = if (spec.specialKey != null) FontWeight.Bold else FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OmniOSDpadOverlay(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = OledSurfaceDark.copy(alpha = 0.96f),
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .border(1.dp, OledKeycapBorder, RoundedCornerShape(16.dp))
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = { ensureRemoteBootAndSendInput("type" to "dpad", "key" to "UP") },
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(OledKeycapBg)
                    .border(1.dp, OledKeycapBorder, RoundedCornerShape(10.dp))
            ) {
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Up", tint = Color.White)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(
                    onClick = { ensureRemoteBootAndSendInput("type" to "dpad", "key" to "LEFT") },
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(OledKeycapBg)
                        .border(1.dp, OledKeycapBorder, RoundedCornerShape(10.dp))
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Left", tint = Color.White)
                }
                Button(
                    onClick = { ensureRemoteBootAndSendInput("type" to "dpad", "key" to "ENTER") },
                    modifier = Modifier.size(38.dp),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(0.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = OledAccentCyan, contentColor = OledPureBlack)
                ) {
                    Text("OK", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                IconButton(
                    onClick = { ensureRemoteBootAndSendInput("type" to "dpad", "key" to "RIGHT") },
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(OledKeycapBg)
                        .border(1.dp, OledKeycapBorder, RoundedCornerShape(10.dp))
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Right", tint = Color.White)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(
                    onClick = {
                        ensureRemoteBootAndSendInput("type" to "key", "text" to "", "key" to "BACKSPACE")
                    },
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(OledKeycapBg)
                        .border(1.dp, OledKeycapBorder, RoundedCornerShape(10.dp))
                ) {
                    Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Backspace", tint = Color(0xFF94A3B8), modifier = Modifier.size(16.dp))
                }
                IconButton(
                    onClick = { ensureRemoteBootAndSendInput("type" to "dpad", "key" to "DOWN") },
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(OledKeycapBg)
                        .border(1.dp, OledKeycapBorder, RoundedCornerShape(10.dp))
                ) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Down", tint = Color.White)
                }
                IconButton(
                    onClick = {
                        ensureRemoteBootAndSendInput("type" to "key", "text" to "", "key" to "ENTER")
                    },
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(OledKeycapBg)
                        .border(1.dp, OledKeycapBorder, RoundedCornerShape(10.dp))
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardReturn, contentDescription = "Enter", tint = OledAccentCyan, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/**
 * Floating PiP Control Bubble that stays accessible while OmniOS casting is active and opens
 * the full-screen Pure OLED Touchpad & Physical Keyboard controller with one tap.
 */
@Composable
fun OmniOSFloatingPipBubble(
    onExpandTouchpad: () -> Unit,
    onDismissPip: () -> Unit = {}
) {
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
            shape = RoundedCornerShape(28.dp),
            color = OledPureBlack.copy(alpha = 0.96f),
            tonalElevation = 10.dp,
            shadowElevation = 10.dp,
            modifier = Modifier.border(
                width = 1.5.dp,
                color = OledAccentCyan.copy(alpha = 0.7f),
                shape = RoundedCornerShape(28.dp)
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF0284C7), Color(0xFF2563EB))
                            )
                        )
                        .clickable {
                            if (!isExpanded) {
                                isExpanded = true
                            } else {
                                onExpandTouchpad()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.TouchApp,
                        contentDescription = "OmniOS OLED Touchpad",
                        tint = Color.White,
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
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Text("OLED Pad & Keys", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }

                        IconButton(
                            onClick = {
                                ensureRemoteBootAndSendInput("type" to "dpad", "key" to "LEFT")
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Prev", tint = Color.White)
                        }

                        IconButton(
                            onClick = {
                                ensureRemoteBootAndSendInput("type" to "dpad", "key" to "RIGHT")
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next", tint = Color.White)
                        }

                        IconButton(
                            onClick = {
                                isExpanded = false
                                onDismissPip()
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Dismiss PiP Bubble",
                                tint = Color(0xFF94A3B8),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

