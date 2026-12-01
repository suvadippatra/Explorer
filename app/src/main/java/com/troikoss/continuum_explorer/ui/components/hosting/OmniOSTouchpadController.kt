package com.troikoss.continuum_explorer.ui.components.hosting

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.troikoss.continuum_explorer.server.ServerManager
import com.troikoss.continuum_explorer.server.omnios.OmniOSAdminConfigStore
import com.troikoss.continuum_explorer.server.omnios.OmniOSStateEngine
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private fun sendRemoteInputJson(vararg pairs: Pair<String, Any>) {
    val json = JSONObject()
    for ((k, v) in pairs) {
        json.put(k, v)
    }
    OmniOSStateEngine.dispatchHostRemoteInput(json)
}

/**
 * Root host overlay that provides:
 * 1. The full-screen 60fps OmniOS Touchpad Controller window (automatically shown when a remote,
 *    wireless, or wired display connects, or opened anytime via the active notification / PiP button).
 * 2. The draggable Floating PiP Control Bubble (like a screen-recorder floating pill) with quick
 *    actions for Touchpad, Device Keyboard, D-Pad, Scrollbar, and Cast Display Scaling.
 */
@Composable
fun OmniOSRemoteControlOverlays() {
    val serverState by ServerManager.state.collectAsState()
    val isTouchpadFullScreen by OmniOSStateEngine.touchpadFullScreenVisible.collectAsState()
    val showPipBubble by OmniOSStateEngine.showFloatingPipBubble.collectAsState()
    val isBootActivated by OmniOSStateEngine.isRemoteBootActivated.collectAsState()

    val isOmniOSActive = serverState.isCastingRunning

    Box(modifier = Modifier.fillMaxSize()) {
        // Floating PiP Controller Bubble anchored at bottom-right when enabled or minimized from fullscreen touchpad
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

        // Full-Screen 60fps Touchpad & Controls Window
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
    val adminSettings by OmniOSAdminConfigStore.settings.collectAsState()
    val keyboardController = LocalSoftwareKeyboardController.current
    val keyboardFocusRequester = remember { FocusRequester() }

    var showDpadPanel by remember { mutableStateOf(false) }
    var showDisplayScalePanel by remember { mutableStateOf(false) }
    var showBrowserLauncherBar by remember { mutableStateOf(false) }
    var hiddenKeyboardBuffer by remember { mutableStateOf("") }
    var browserUrlText by remember { mutableStateOf("https://en.wikipedia.org") }
    var lastTouchPoint by remember { mutableStateOf<Offset?>(null) }
    var isLeftDragLocked by remember { mutableStateOf(false) }

    BackHandler {
        onMinimizeToPip()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF060911)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Hidden text field to capture Android soft keyboard input and stream live to OmniOS
            BasicTextField(
                value = hiddenKeyboardBuffer,
                onValueChange = { newValue ->
                    if (newValue.length > hiddenKeyboardBuffer.length) {
                        val added = newValue.substring(hiddenKeyboardBuffer.length)
                        sendRemoteInputJson("type" to "key", "text" to added, "key" to "")
                    } else if (newValue.length < hiddenKeyboardBuffer.length) {
                        sendRemoteInputJson("type" to "key", "text" to "", "key" to "BACKSPACE")
                    }
                    hiddenKeyboardBuffer = newValue
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        sendRemoteInputJson("type" to "key", "text" to "", "key" to "ENTER")
                    },
                    onDone = {
                        sendRemoteInputJson("type" to "key", "text" to "", "key" to "ENTER")
                    }
                ),
                modifier = Modifier
                    .size(1.dp)
                    .alpha(0f)
                    .focusRequester(keyboardFocusRequester)
            )

            // Top Control Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF111827))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (isBootActivated) Color(0xFF22C55E) else Color(0xFF38BDF8))
                    )
                    Text(
                        text = if (isBootActivated) "OmniOS Touchpad" else "Touch Pad to Start DeX Stream",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    // Summon Android Device Soft Keyboard
                    IconButton(
                        onClick = {
                            keyboardFocusRequester.requestFocus()
                            keyboardController?.show()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Keyboard,
                            contentDescription = "Device Keyboard",
                            tint = Color(0xFF38BDF8)
                        )
                    }

                    // Toggle D-Pad Overlay
                    IconButton(onClick = { showDpadPanel = !showDpadPanel }) {
                        Icon(
                            imageVector = Icons.Default.Gamepad,
                            contentDescription = "Toggle D-Pad",
                            tint = if (showDpadPanel) Color(0xFF22C55E) else Color(0xFF94A3B8)
                        )
                    }

                    // Toggle Browser Cast Sync Bar
                    IconButton(onClick = { showBrowserLauncherBar = !showBrowserLauncherBar }) {
                        Icon(
                            imageVector = Icons.Default.OpenInBrowser,
                            contentDescription = "Cast Browser Sync",
                            tint = if (showBrowserLauncherBar) Color(0xFF38BDF8) else Color(0xFF94A3B8)
                        )
                    }

                    // Toggle Live Text Size / UI Density Panel
                    IconButton(onClick = { showDisplayScalePanel = !showDisplayScalePanel }) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Display Text & UI Scale",
                            tint = if (showDisplayScalePanel) Color(0xFF38BDF8) else Color(0xFF94A3B8)
                        )
                    }

                    // Minimize to Floating PiP Bubble
                    IconButton(onClick = onMinimizeToPip) {
                        Icon(
                            imageVector = Icons.Default.PictureInPictureAlt,
                            contentDescription = "Floating PiP Mode",
                            tint = Color(0xFFE2E8F0)
                        )
                    }

                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Touchpad",
                            tint = Color(0xFF94A3B8)
                        )
                    }
                }
            }

            // Optional Cast Browser Quick Bar (Open URL on Cast or Android Default Browser)
            AnimatedVisibility(visible = showBrowserLauncherBar) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF111827)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = browserUrlText,
                            onValueChange = { browserUrlText = it },
                            singleLine = true,
                            placeholder = { Text("https://...") },
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = {
                                OmniOSStateEngine.handleWindowAction(
                                    JSONObject().apply {
                                        put("action", "open")
                                        put("appId", "browser")
                                        put("title", "Web Browser")
                                        put("appData", JSONObject().apply {
                                            put("url", browserUrlText)
                                        })
                                    }
                                )
                            }
                        ) {
                            Text("Cast", fontSize = 12.sp)
                        }
                        Button(
                            onClick = {
                                try {
                                    val normalized = if (browserUrlText.startsWith("http")) browserUrlText else "https://$browserUrlText"
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                } catch (_: Exception) {}
                            }
                        ) {
                            Text("Device", fontSize = 12.sp)
                        }
                    }
                }
            }

            // Optional Live Display Text & UI Scaling Panel
            AnimatedVisibility(visible = showDisplayScalePanel) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF111827)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Cast Text Scale", color = Color(0xFFE2E8F0), fontSize = 12.sp)
                            Text("${adminSettings.textScalePercent}%", color = Color(0xFF38BDF8), fontSize = 12.sp)
                        }
                        Slider(
                            value = adminSettings.textScalePercent.toFloat(),
                            onValueChange = {
                                OmniOSAdminConfigStore.setTextScalePercent(it.roundToInt())
                            },
                            valueRange = 80f..160f
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Cast UI Density", color = Color(0xFFE2E8F0), fontSize = 12.sp)
                            Text("${adminSettings.uiDensityPercent}%", color = Color(0xFF38BDF8), fontSize = 12.sp)
                        }
                        Slider(
                            value = adminSettings.uiDensityPercent.toFloat(),
                            onValueChange = {
                                OmniOSAdminConfigStore.setUiDensityPercent(it.roundToInt())
                            },
                            valueRange = 85f..150f
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Touchpad Cursor Speed", color = Color(0xFFE2E8F0), fontSize = 12.sp)
                            Text("${adminSettings.cursorSpeedPercent}%", color = Color(0xFF38BDF8), fontSize = 12.sp)
                        }
                        Slider(
                            value = adminSettings.cursorSpeedPercent.toFloat(),
                            onValueChange = {
                                OmniOSAdminConfigStore.setCursorSpeedPercent(it.roundToInt())
                            },
                            valueRange = 50f..250f
                        )
                    }
                }
            }

            // Main Trackpad Surface + Right-Edge Vertical Scrollbar
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 60fps Multi-Touch Velocity Trackpad Area
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color(0xFF131C31), Color(0xFF0A0F1D))
                            )
                        )
                        .border(
                            width = 1.dp,
                            color = if (!isBootActivated) Color(0xFF38BDF8).copy(alpha = 0.65f)
                            else Color.White.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(22.dp)
                        )
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val downTime = System.currentTimeMillis()
                                var prevPos = down.position
                                var totalDistance = 0f
                                lastTouchPoint = down.position

                                // Touching the trackpad immediately activates the 4-dot -> Samsung DeX animation if waiting
                                if (!OmniOSStateEngine.isRemoteBootActivated.value) {
                                    OmniOSStateEngine.activateRemoteBootSequence()
                                }

                                do {
                                    val event = awaitPointerEvent()
                                    val activeChanges = event.changes.filter { it.pressed }
                                    if (activeChanges.size == 1) {
                                        val change = activeChanges.first()
                                        val delta = change.position - prevPos
                                        prevPos = change.position
                                        lastTouchPoint = change.position
                                        val dist = hypot(delta.x, delta.y)
                                        totalDistance += dist

                                        if (dist > 0.25f) {
                                            // Smooth velocity acceleration curve for 60fps desktop pointer precision
                                            val accel = (1.15f + (dist * 0.045f)).coerceAtMost(3.2f)
                                            sendRemoteInputJson(
                                                "type" to "move",
                                                "dx" to (delta.x * accel).toDouble(),
                                                "dy" to (delta.y * accel).toDouble()
                                            )
                                        }
                                        change.consume()
                                    } else if (activeChanges.size >= 2) {
                                        // Two-finger trackpad scroll
                                        val change = activeChanges.first()
                                        val delta = change.position - prevPos
                                        prevPos = change.position
                                        if (abs(delta.x) > 0.5f || abs(delta.y) > 0.5f) {
                                            sendRemoteInputJson(
                                                "type" to "scroll",
                                                "dx" to (-delta.x * 1.6f).toDouble(),
                                                "dy" to (-delta.y * 1.6f).toDouble()
                                            )
                                        }
                                        activeChanges.forEach { it.consume() }
                                    }
                                } while (event.changes.any { it.pressed })

                                lastTouchPoint = null
                                val elapsed = System.currentTimeMillis() - downTime
                                if (totalDistance < 14f && elapsed < 240L) {
                                    sendRemoteInputJson("type" to "click")
                                }
                            }
                        }
                ) {
                    // Subtle grid & touch ripple visualization
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val step = 44.dp.toPx()
                        var x = step
                        while (x < size.width) {
                            drawLine(
                                color = Color.White.copy(alpha = 0.03f),
                                start = Offset(x, 0f),
                                end = Offset(x, size.height),
                                strokeWidth = 1f
                            )
                            x += step
                        }
                        var y = step
                        while (y < size.height) {
                            drawLine(
                                color = Color.White.copy(alpha = 0.03f),
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1f
                            )
                            y += step
                        }
                        lastTouchPoint?.let { pt ->
                            drawCircle(
                                color = Color(0xFF38BDF8).copy(alpha = 0.22f),
                                radius = 34.dp.toPx(),
                                center = pt
                            )
                            drawCircle(
                                color = Color(0xFF38BDF8).copy(alpha = 0.75f),
                                radius = 8.dp.toPx(),
                                center = pt
                            )
                        }
                    }

                    // Center prompt before first touch
                    if (!isBootActivated) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.TouchApp,
                                contentDescription = "Touch to Start",
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = "Touch Trackpad to Launch DeX Workspace",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                        }
                    }

                    // Optional D-Pad Overlay inside Trackpad bottom-left
                    if (showDpadPanel) {
                        OmniOSDpadOverlay(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(14.dp)
                        )
                    }
                }

                // Dedicated Vertical Scrollbar Strip
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF111827))
                        .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(16.dp))
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                sendRemoteInputJson(
                                    "type" to "scroll",
                                    "dx" to 0.0,
                                    "dy" to (dragAmount.y * 2.2f).toDouble()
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
                                .height(48.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color(0xFF38BDF8).copy(alpha = 0.5f))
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

            // Dedicated Horizontal Scrollbar Strip
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF111827))
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            sendRemoteInputJson(
                                "type" to "scroll",
                                "dx" to (dragAmount.x * 2.2f).toDouble(),
                                "dy" to 0.0
                            )
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Scroll Left",
                        tint = Color(0xFF64748B),
                        modifier = Modifier.size(16.dp)
                    )
                    Box(
                        modifier = Modifier
                            .width(64.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0xFF38BDF8).copy(alpha = 0.45f))
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Scroll Right",
                        tint = Color(0xFF64748B),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Bottom Row: Left Click, Drag Lock (for Window Snapping), Right Click
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Left Mouse Button
                Button(
                    onClick = {
                        sendRemoteInputJson("type" to "click")
                    },
                    modifier = Modifier
                        .weight(1.25f)
                        .fillMaxHeight(),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1E293B),
                        contentColor = Color.White
                    )
                ) {
                    Text("LEFT CLICK", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }

                // Drag Hold Toggle (for dragging & snapping windows to screen halves/quadrants)
                Button(
                    onClick = {
                        isLeftDragLocked = !isLeftDragLocked
                        sendRemoteInputJson("type" to if (isLeftDragLocked) "down" else "up")
                    },
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxHeight(),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isLeftDragLocked) Color(0xFF0284C7) else Color(0xFF111827),
                        contentColor = Color.White
                    )
                ) {
                    Text(
                        text = if (isLeftDragLocked) "DROP WIN" else "DRAG / SNAP",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp
                    )
                }

                // Right Mouse Button
                Button(
                    onClick = {
                        sendRemoteInputJson("type" to "right_click")
                    },
                    modifier = Modifier
                        .weight(1.25f)
                        .fillMaxHeight(),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1E293B),
                        contentColor = Color.White
                    )
                ) {
                    Text("RIGHT CLICK", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun OmniOSDpadOverlay(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF0F172A).copy(alpha = 0.92f),
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = { sendRemoteInputJson("type" to "dpad", "key" to "UP") },
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF1E293B))
            ) {
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Up", tint = Color.White)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(
                    onClick = { sendRemoteInputJson("type" to "dpad", "key" to "LEFT") },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1E293B))
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Left", tint = Color.White)
                }
                Button(
                    onClick = { sendRemoteInputJson("type" to "dpad", "key" to "ENTER") },
                    modifier = Modifier.size(40.dp),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                ) {
                    Text("OK", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                IconButton(
                    onClick = { sendRemoteInputJson("type" to "dpad", "key" to "RIGHT") },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1E293B))
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Right", tint = Color.White)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(
                    onClick = {
                        sendRemoteInputJson("type" to "key", "text" to "", "key" to "BACKSPACE")
                    },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1E293B))
                ) {
                    Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Backspace", tint = Color(0xFF94A3B8), modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = { sendRemoteInputJson("type" to "dpad", "key" to "DOWN") },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1E293B))
                ) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Down", tint = Color.White)
                }
                IconButton(
                    onClick = {
                        sendRemoteInputJson("type" to "key", "text" to "", "key" to "ENTER")
                    },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1E293B))
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardReturn, contentDescription = "Enter", tint = Color(0xFF38BDF8), modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

/**
 * Floating PiP Control Bubble (similar to a screen-recorder floating controller)
 * that stays accessible while OmniOS casting is active and opens the full-screen
 * Touchpad, Keyboard, Scrollbar, or D-Pad controls with one tap.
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
            color = Color(0xFF0F172A).copy(alpha = 0.94f),
            tonalElevation = 10.dp,
            shadowElevation = 10.dp,
            modifier = Modifier.border(
                width = 1.5.dp,
                color = Color(0xFF38BDF8).copy(alpha = 0.65f),
                shape = RoundedCornerShape(28.dp)
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Primary Bubble Trigger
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
                        contentDescription = "OmniOS PiP Controls",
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
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Text("Touchpad", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }

                        IconButton(
                            onClick = {
                                sendRemoteInputJson("type" to "dpad", "key" to "LEFT")
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Prev Slide", tint = Color.White)
                        }

                        IconButton(
                            onClick = {
                                sendRemoteInputJson("type" to "dpad", "key" to "RIGHT")
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next Slide", tint = Color.White)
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
