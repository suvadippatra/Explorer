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
import androidx.compose.runtime.mutableLongStateOf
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
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.geometry.Size
import com.troikoss.continuum_explorer.server.ServerManager
import com.troikoss.continuum_explorer.server.omnios.OmniOSAdminConfigStore
import com.troikoss.continuum_explorer.server.omnios.OmniOSDocumentPreviewEngine
import com.troikoss.continuum_explorer.server.omnios.OmniOSStateEngine
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.delay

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
    TABLET_COMBO,
    MEDIA_REMOTE,
    PRESENTER_REMOTE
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
    val focusedAppId by OmniOSStateEngine.focusedAppIdFlow.collectAsState()
    val activeWorkspace by OmniOSStateEngine.activeWorkspaceFlow.collectAsState()
    val keyboardController = LocalSoftwareKeyboardController.current
    val gboardFocusRequester = remember { FocusRequester() }

    var showDpadPanel by remember { mutableStateOf(false) }
    var showDisplayScalePanel by remember { mutableStateOf(false) }
    var showGboardPasteBar by remember { mutableStateOf(false) }
    var isAirMouseLaserActive by remember { mutableStateOf(false) }
    var contextBarOverride by remember { mutableStateOf<String?>(null) }
    var gboardTextBuffer by remember { mutableStateOf("") }
    var mobileMode by remember { mutableStateOf(OledDeckMode.TOUCHPAD_ONLY) }
    var tabletMode by remember { mutableStateOf(OledDeckMode.TABLET_COMBO) }

    // Android 8 (API 26)+ compatible Gyroscope Air-Mouse & Presentation Red Laser Pointer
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
                    // Left: Status Dot + 4-Mode Remote Deck Switcher Pills (Touchpad, Deck, Media, Presenter)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(if (isBootActivated) OledAccentEmerald else OledAccentCyan)
                        )

                        val setDeckMode: (OledDeckMode) -> Unit = { newMode ->
                            if (isTabletOrFoldable) tabletMode = newMode else mobileMode = newMode
                        }

                        OledModePill(
                            label = "Touchpad",
                            selected = activeMode == OledDeckMode.TOUCHPAD_ONLY,
                            onClick = { setDeckMode(OledDeckMode.TOUCHPAD_ONLY) }
                        )
                        OledModePill(
                            label = "Deck",
                            selected = activeMode == OledDeckMode.TABLET_COMBO || activeMode == OledDeckMode.KEYBOARD_ONLY,
                            onClick = {
                                setDeckMode(if (isTabletOrFoldable) OledDeckMode.TABLET_COMBO else OledDeckMode.KEYBOARD_ONLY)
                            }
                        )
                        if (isTabletOrFoldable) {
                            OledModePill(
                                label = "Keys",
                                selected = activeMode == OledDeckMode.KEYBOARD_ONLY,
                                onClick = { setDeckMode(OledDeckMode.KEYBOARD_ONLY) }
                            )
                        }
                        OledModePill(
                            label = "Media",
                            selected = activeMode == OledDeckMode.MEDIA_REMOTE,
                            onClick = { setDeckMode(OledDeckMode.MEDIA_REMOTE) }
                        )
                        OledModePill(
                            label = "Presenter",
                            selected = activeMode == OledDeckMode.PRESENTER_REMOTE,
                            onClick = { setDeckMode(OledDeckMode.PRESENTER_REMOTE) }
                        )
                    }

                    // Right: Quick Action Icons (Air-Mouse Laser, Gboard, D-Pad, Scale, PiP, Close)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = {
                                isAirMouseLaserActive = !isAirMouseLaserActive
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.MyLocation,
                                contentDescription = "Gyro Air-Mouse & Laser",
                                tint = if (isAirMouseLaserActive) Color(0xFFFF3B30) else Color(0xFF94A3B8),
                                modifier = Modifier.size(18.dp)
                            )
                        }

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

                // Dynamic Context Bar (Morphs automatically by focused OmniOS window: Web, Media, Slides + Dropzone Ring)
                val effectiveContext = contextBarOverride ?: when (focusedAppId) {
                    "video", "music", "syncplay" -> "media"
                    "pdf", "office_viewer" -> "slides"
                    else -> "web"
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Glowing Dropzone Ring: Instant Android Clipboard Beam to OmniOS
                    OledContextChip(
                        label = "Beam Clip",
                        accent = OledAccentEmerald,
                        onClick = {
                            val clip = clipboardManager.getText()?.text.orEmpty()
                            if (clip.isNotBlank()) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                OmniOSStateEngine.dispatchClipboardBeam(clip)
                            }
                        }
                    )
                    OledContextChip(
                        label = "Host Connect",
                        accent = OledAccentCyan,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            OmniOSStateEngine.openAppWindow("host_connect")
                        }
                    )
                    OledContextChip(
                        label = "D$activeWorkspace",
                        accent = Color(0xFFA855F7),
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            OmniOSStateEngine.dispatchWorkspaceSwitch(delta = 1)
                        }
                    )
                    OledContextChip(
                        label = "Overview",
                        accent = Color(0xFF94A3B8),
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            OmniOSStateEngine.dispatchMissionControlToggle()
                        }
                    )

                    when (effectiveContext) {
                        "media" -> {
                            OledContextChip("-10s", OledAccentCyan) { OmniOSStateEngine.dispatchMediaContextCommand("seek_back") }
                            OledContextChip("Play/Pause", OledAccentEmerald) { OmniOSStateEngine.dispatchMediaContextCommand("play_pause") }
                            OledContextChip("+10s", OledAccentCyan) { OmniOSStateEngine.dispatchMediaContextCommand("seek_fwd") }
                            OledContextChip("Mute", Color(0xFFF59E0B)) { OmniOSStateEngine.dispatchMediaContextCommand("mute") }
                        }
                        "slides" -> {
                            OledContextChip("Prev Slide", OledAccentCyan) { OmniOSStateEngine.dispatchMediaContextCommand("prev_slide") }
                            OledContextChip("Next Slide", OledAccentCyan) { OmniOSStateEngine.dispatchMediaContextCommand("next_slide") }
                            OledContextChip(
                                label = if (isAirMouseLaserActive) "Laser ON" else "Laser",
                                accent = if (isAirMouseLaserActive) Color(0xFFFF3B30) else Color(0xFFF43F5E)
                            ) { isAirMouseLaserActive = !isAirMouseLaserActive }
                        }
                        else -> {
                            OledContextChip("https://", Color(0xFF94A3B8)) { ensureRemoteBootAndSendInput("type" to "key", "text" to "https://", "key" to "") }
                            OledContextChip(".com", Color(0xFF94A3B8)) { ensureRemoteBootAndSendInput("type" to "key", "text" to ".com", "key" to "") }
                            OledContextChip("#search", OledAccentCyan) {
                                showGboardPasteBar = true
                                gboardTextBuffer = "#search "
                            }
                        }
                    }

                    // Manual context switcher pill
                    OledContextChip(
                        label = when (effectiveContext) {
                            "media" -> "Mode: Media"
                            "slides" -> "Mode: Slides"
                            else -> "Mode: Web"
                        },
                        accent = Color(0xFF64748B),
                        onClick = {
                            contextBarOverride = when (effectiveContext) {
                                "web" -> "media"
                                "media" -> "slides"
                                else -> "web"
                            }
                        }
                    )
                }

                // Persistent Native Gboard Text Stream / Clipboard Paste / Custom Browser Search & URL Bar
                AnimatedVisibility(
                    visible = showGboardPasteBar ||
                        activeMode == OledDeckMode.TOUCHPAD_ONLY ||
                        activeMode == OledDeckMode.KEYBOARD_ONLY ||
                        activeMode == OledDeckMode.TABLET_COMBO
                ) {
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
                                    "Type/Paste with System Keyboard or enter URL / #search...",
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

                // Main Content Body: 4-Mode Remote Deck (Touchpad, Deck, Media, Presenter)
                when (activeMode) {
                    OledDeckMode.TOUCHPAD_ONLY -> {
                        OmniOSOledTrackpadDeck(
                            isBootActivated = isBootActivated,
                            cursorSpeedPercent = adminSettings.cursorSpeedPercent,
                            showDpadPanel = showDpadPanel,
                            onUniversalEdgeCrossMinimize = onMinimizeToPip,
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
                            onUniversalEdgeCrossMinimize = onMinimizeToPip,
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

                    OledDeckMode.MEDIA_REMOTE -> {
                        OmniOSMediaRemoteDeck(
                            audioOutputTarget = adminSettings.audioRoute,
                            onSelectAudioOutputTarget = { target ->
                                OmniOSAdminConfigStore.setAudioRoute(target)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }

                    OledDeckMode.PRESENTER_REMOTE -> {
                        OmniOSPresenterRemoteDeck(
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

@Composable
private fun OmniOSMediaRemoteDeck(
    audioOutputTarget: String,
    onSelectAudioOutputTarget: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    var masterVolumePercent by remember { mutableFloatStateOf(100f) }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(OledSurfaceDark)
            .border(1.dp, OledKeycapBorder, RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Media & SyncPlay Remote Deck",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OledContextChip("Video App", OledAccentCyan) {
                    OmniOSStateEngine.openAppWindow("video")
                }
                OledContextChip("Music App", OledAccentEmerald) {
                    OmniOSStateEngine.openAppWindow("music")
                }
            }
        }

        // Primary Tactile Transport Row (-10s, Play/Pause, +10s)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FilledTonalButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    OmniOSStateEngine.dispatchMediaContextCommand("seek_back")
                },
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = OledKeycapSpecialBg,
                    contentColor = OledAccentCyan
                ),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                Text("-10s", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }

            Button(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    OmniOSStateEngine.dispatchMediaContextCommand("play_pause")
                },
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = OledAccentEmerald,
                    contentColor = OledPureBlack
                ),
                modifier = Modifier
                    .weight(1.4f)
                    .fillMaxHeight()
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Play or Pause", modifier = Modifier.size(28.dp))
                Text(" Play / Pause", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            }

            FilledTonalButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    OmniOSStateEngine.dispatchMediaContextCommand("seek_fwd")
                },
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = OledKeycapSpecialBg,
                    contentColor = OledAccentCyan
                ),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                Text("+10s", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Volume & Mute Controls
        Card(
            colors = CardDefaults.cardColors(containerColor = OledPureBlack),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, OledKeycapBorder, RoundedCornerShape(14.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "OmniOS Master Volume: ${masterVolumePercent.roundToInt()}%",
                        color = Color(0xFFE2E8F0),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    OledContextChip("Toggle Mute", Color(0xFFF59E0B)) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        OmniOSStateEngine.dispatchMediaContextCommand("mute")
                    }
                }
                Slider(
                    value = masterVolumePercent,
                    onValueChange = { nextVal ->
                        masterVolumePercent = nextVal
                        OmniOSStateEngine.dispatchHostRemoteInput(JSONObject().apply {
                            put("type", "media_control")
                            put("command", "set_volume")
                            put("value", nextVal.roundToInt())
                        })
                    },
                    valueRange = 0f..100f
                )
            }
        }

        // Audio Output Route Selector (Receiver Display / Host Phone / Simultaneous Dual)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Audio Route:",
                color = Color(0xFF94A3B8),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            listOf(
                "receiver" to "TV / Web",
                "host" to "Host Phone",
                "both" to "Both Sync"
            ).forEach { (key, label) ->
                OledModePill(
                    label = label,
                    selected = audioOutputTarget.equals(key, ignoreCase = true),
                    onClick = { onSelectAudioOutputTarget(key) }
                )
            }
        }
    }
}

@Composable
private fun OmniOSPresenterRemoteDeck(
    isLaserActive: Boolean,
    onToggleLaser: () -> Unit,
    cinemaModeEnabled: Boolean,
    onToggleCinemaMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    var timerRunning by remember { mutableStateOf(false) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }

    LaunchedEffect(timerRunning) {
        while (timerRunning) {
            delay(1000L)
            elapsedSeconds += 1
        }
    }

    val mins = elapsedSeconds / 60
    val secs = elapsedSeconds % 60
    val formattedTimer = "%02d:%02d".format(mins, secs)

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(OledSurfaceDark)
            .border(1.dp, OledKeycapBorder, RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Top Presenter Timer & Document Launch Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = formattedTimer,
                    color = OledAccentEmerald,
                    fontSize = 22.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.ExtraBold
                )
                OledContextChip(
                    label = if (timerRunning) "Pause" else "Start Timer",
                    accent = OledAccentEmerald
                ) {
                    timerRunning = !timerRunning
                }
                OledContextChip(
                    label = "Reset",
                    accent = Color(0xFF94A3B8)
                ) {
                    timerRunning = false
                    elapsedSeconds = 0
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OledContextChip("PDF", OledAccentCyan) {
                    OmniOSStateEngine.openAppWindow("pdf")
                }
                OledContextChip("Slides", Color(0xFFA855F7)) {
                    OmniOSStateEngine.openAppWindow("office_viewer")
                }
            }
        }

        // Large Previous / Next Slide Cards
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FilledTonalButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    OmniOSStateEngine.dispatchMediaContextCommand("prev_slide")
                },
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = OledKeycapSpecialBg,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous Slide", modifier = Modifier.size(30.dp))
                Text(" Prev Slide", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }

            Button(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    OmniOSStateEngine.dispatchMediaContextCommand("next_slide")
                },
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = OledAccentCyan,
                    contentColor = OledPureBlack
                ),
                modifier = Modifier
                    .weight(1.25f)
                    .fillMaxHeight()
            ) {
                Text("Next Slide ", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next Slide", modifier = Modifier.size(30.dp))
            }
        }

        // Gyro Red Laser Pointer & Cinema / Presentation Mode Toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onToggleLaser,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isLaserActive) Color(0xFFFF3B30) else Color(0xFF3F1D24),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Icon(Icons.Default.MyLocation, contentDescription = "Gyro Laser Pointer", modifier = Modifier.size(18.dp))
                Text(
                    text = if (isLaserActive) " Gyro Laser ACTIVE" else " Enable Gyro Laser",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            FilledTonalButton(
                onClick = onToggleCinemaMode,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (cinemaModeEnabled) OledAccentEmerald.copy(alpha = 0.24f) else OledKeycapSpecialBg,
                    contentColor = if (cinemaModeEnabled) OledAccentEmerald else Color(0xFFE2E8F0)
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Text(
                    text = if (cinemaModeEnabled) "Cinema Mode: ON" else "Cinema Mode: OFF",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun OledContextChip(
    label: String,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = accent.copy(alpha = 0.95f),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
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
    onUniversalEdgeCrossMinimize: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    var lastTouchPoint by remember { mutableStateOf<Offset?>(null) }
    var activeEdgeGlow by remember { mutableStateOf("") } // "left", "right", "top", "bottom"
    var isLeftDragLocked by remember { mutableStateOf(false) }
    var isDoubleTapDragging by remember { mutableStateOf(false) }
    var lastSingleTapUpTime by remember { mutableLongStateOf(0L) }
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
            // Pure OLED Black Trackpad Surface with Micro-Dot Matrix & Edge Horizon Glow
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(20.dp))
                    .background(OledPureBlack)
                    .border(
                        width = if (isDoubleTapDragging || isLeftDragLocked) 1.8.dp else 1.2.dp,
                        color = when {
                            isDoubleTapDragging || isLeftDragLocked -> Color(0xFFF59E0B)
                            !isBootActivated -> OledAccentCyan.copy(alpha = 0.7f)
                            else -> OledKeycapBorder
                        },
                        shape = RoundedCornerShape(20.dp)
                    )
                    .pointerInput(speedMult) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downTime = System.currentTimeMillis()
                            var prevPos = down.position
                            var prevPointerCount = 1
                            var primaryPointerId = down.id
                            var threeFingerAccumX = 0f
                            var threeFingerAccumY = 0f
                            var threeFingerTriggered = false
                            var totalDistance = 0f
                            var maxPointers = 1
                            var lastEdge = ""
                            var engagedTapDrag = false
                            lastTouchPoint = down.position

                            if (!OmniOSStateEngine.isRemoteBootActivated.value) {
                                OmniOSStateEngine.activateRemoteBootSequence()
                            }

                            // Double-Tap-and-Drag detection: touching down within 270ms of a tap locks LMB while dragging
                            val withinTapDragWindow = (downTime - lastSingleTapUpTime) in 1L..270L

                            do {
                                val event = awaitPointerEvent()
                                val activeChanges = event.changes.filter { it.pressed }
                                if (activeChanges.isEmpty()) break

                                if (activeChanges.size > maxPointers) {
                                    maxPointers = activeChanges.size
                                }

                                // Prevent violent cursor jump whenever finger count or primary pointer ID changes
                                val primaryChange = activeChanges.firstOrNull { it.id == primaryPointerId } ?: activeChanges.first()
                                if (activeChanges.size != prevPointerCount || primaryChange.id != primaryPointerId) {
                                    prevPointerCount = activeChanges.size
                                    primaryPointerId = primaryChange.id
                                    prevPos = primaryChange.position
                                    activeChanges.forEach { it.consume() }
                                    continue
                                }

                                if (activeChanges.size >= 3) {
                                    // 3-Finger Multi-Touch Gestures (Mission Control, Full-Screen & Virtual Desktops)
                                    val delta = primaryChange.position - prevPos
                                    prevPos = primaryChange.position
                                    threeFingerAccumX += delta.x
                                    threeFingerAccumY += delta.y
                                    totalDistance += hypot(delta.x, delta.y)
                                    if (!threeFingerTriggered) {
                                        if (threeFingerAccumY < -58f) {
                                            threeFingerTriggered = true
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            OmniOSStateEngine.dispatchMissionControlToggle()
                                        } else if (threeFingerAccumY > 64f) {
                                            threeFingerTriggered = true
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            ensureRemoteBootAndSendInput("type" to "toggle_host_fullscreen")
                                        } else if (abs(threeFingerAccumX) > 68f) {
                                            threeFingerTriggered = true
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            OmniOSStateEngine.dispatchWorkspaceSwitch(
                                                delta = if (threeFingerAccumX > 0f) -1 else 1
                                            )
                                        }
                                    }
                                    activeChanges.forEach { it.consume() }
                                } else if (activeChanges.size == 2) {
                                    // 2-Finger Smooth Natural Scroll (centroid delta for ultra-smooth scrolling)
                                    val delta = primaryChange.position - prevPos
                                    prevPos = primaryChange.position
                                    val dist = hypot(delta.x, delta.y)
                                    totalDistance += dist
                                    if (abs(delta.x) > 0.35f || abs(delta.y) > 0.35f) {
                                        ensureRemoteBootAndSendInput(
                                            "type" to "scroll",
                                            "dx" to (-delta.x * 2.1f).toDouble(),
                                            "dy" to (-delta.y * 2.1f).toDouble()
                                        )
                                    }
                                    activeChanges.forEach { it.consume() }
                                } else if (activeChanges.size == 1) {
                                    val delta = primaryChange.position - prevPos
                                    prevPos = primaryChange.position
                                    lastTouchPoint = primaryChange.position
                                    val dist = hypot(delta.x, delta.y)
                                    totalDistance += dist

                                    // Engage double-tap-and-drag once user starts moving on the 2nd touch
                                    if (withinTapDragWindow && !engagedTapDrag && !isLeftDragLocked && maxPointers == 1 && totalDistance > 5f) {
                                        engagedTapDrag = true
                                        isDoubleTapDragging = true
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        ensureRemoteBootAndSendInput("type" to "down")
                                    }

                                    // Edge Horizon Glow detection + Haptic Snap Tick
                                    val padW = size.width.toFloat().coerceAtLeast(1f)
                                    val padH = size.height.toFloat().coerceAtLeast(1f)
                                    val edgeMargin = 26f
                                    val newEdge = when {
                                        primaryChange.position.x <= edgeMargin -> "left"
                                        primaryChange.position.x >= padW - edgeMargin -> "right"
                                        primaryChange.position.y <= edgeMargin -> "top"
                                        primaryChange.position.y >= padH - 16f && delta.y > 4f -> "bottom"
                                        else -> ""
                                    }
                                    if (newEdge != lastEdge) {
                                        activeEdgeGlow = newEdge
                                        lastEdge = newEdge
                                        if (newEdge.isNotEmpty()) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }

                                    // Universal Edge-Cross: sliding firmly past bottom edge minimizes deck to floating bar
                                    if (!engagedTapDrag && !isLeftDragLocked && newEdge == "bottom" && totalDistance > 120f && delta.y > 14f) {
                                        activeEdgeGlow = ""
                                        lastTouchPoint = null
                                        primaryChange.consume()
                                        onUniversalEdgeCrossMinimize()
                                        return@awaitEachGesture
                                    }

                                    if (dist > 0.12f) {
                                        // Precision ballistic acceleration: fine micro-control at slow speed, rapid glide on flicks
                                        val ballistic = when {
                                            dist < 1.8f -> 0.88f
                                            dist < 6f -> 1.05f + (dist - 1.8f) * 0.14f
                                            else -> (1.64f + (dist - 6f) * 0.085f).coerceAtMost(3.6f)
                                        }
                                        val accel = ballistic * speedMult
                                        ensureRemoteBootAndSendInput(
                                            "type" to "move",
                                            "dx" to (delta.x * accel).toDouble(),
                                            "dy" to (delta.y * accel).toDouble(),
                                            "scaled" to true
                                        )
                                    }
                                    primaryChange.consume()
                                }
                            } while (event.changes.any { it.pressed })

                            lastTouchPoint = null
                            activeEdgeGlow = ""

                            if (engagedTapDrag) {
                                isDoubleTapDragging = false
                                lastSingleTapUpTime = 0L
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                ensureRemoteBootAndSendInput("type" to "up")
                            } else {
                                val elapsed = System.currentTimeMillis() - downTime
                                if (maxPointers >= 3 && totalDistance < 28f && elapsed < 340L && !threeFingerTriggered) {
                                    lastSingleTapUpTime = 0L
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    ensureRemoteBootAndSendInput("type" to "toggle_host_fullscreen")
                                } else if (totalDistance < 18f && elapsed < 270L && !threeFingerTriggered) {
                                    if (maxPointers == 2) {
                                        lastSingleTapUpTime = 0L
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        ensureRemoteBootAndSendInput("type" to "right_click")
                                    } else {
                                        lastSingleTapUpTime = System.currentTimeMillis()
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        ensureRemoteBootAndSendInput("type" to "click")
                                    }
                                } else {
                                    lastSingleTapUpTime = 0L
                                }
                            }
                        }
                    }
            ) {
                // Pure OLED Micro-Dot Matrix (4% opacity) + Radial Touch Ripple + Cyan Edge Horizon Glow
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val dotSpacing = 24.dp.toPx()
                    val touchPt = lastTouchPoint
                    val rippleRadius = 110.dp.toPx()

                    var x = dotSpacing * 0.6f
                    while (x < size.width) {
                        var y = dotSpacing * 0.6f
                        while (y < size.height) {
                            val pt = Offset(x, y)
                            if (touchPt != null) {
                                val d = hypot(pt.x - touchPt.x, pt.y - touchPt.y)
                                if (d < rippleRadius) {
                                    val factor = (1f - d / rippleRadius).coerceIn(0f, 1f)
                                    drawCircle(
                                        color = OledAccentCyan.copy(alpha = 0.06f + factor * 0.34f),
                                        radius = (1.3f + factor * 1.4f).dp.toPx(),
                                        center = pt
                                    )
                                } else {
                                    drawCircle(
                                        color = Color.White.copy(alpha = 0.04f),
                                        radius = 1.1.dp.toPx(),
                                        center = pt
                                    )
                                }
                            } else {
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.04f),
                                    radius = 1.1.dp.toPx(),
                                    center = pt
                                )
                            }
                            y += dotSpacing
                        }
                        x += dotSpacing
                    }

                    // Edge Horizon Cyan Glow when approaching Left / Right / Top Snap Edges
                    when (activeEdgeGlow) {
                        "left" -> drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(OledAccentCyan.copy(alpha = 0.55f), Color.Transparent),
                                startX = 0f,
                                endX = 36.dp.toPx()
                            ),
                            size = Size(36.dp.toPx(), size.height)
                        )
                        "right" -> drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, OledAccentCyan.copy(alpha = 0.55f)),
                                startX = size.width - 36.dp.toPx(),
                                endX = size.width
                            ),
                            topLeft = Offset(size.width - 36.dp.toPx(), 0f),
                            size = Size(36.dp.toPx(), size.height)
                        )
                        "top" -> drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(OledAccentCyan.copy(alpha = 0.55f), Color.Transparent),
                                startY = 0f,
                                endY = 32.dp.toPx()
                            ),
                            size = Size(size.width, 32.dp.toPx())
                        )
                        "bottom" -> drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.Transparent, OledAccentEmerald.copy(alpha = 0.55f)),
                                startY = size.height - 32.dp.toPx(),
                                endY = size.height
                            ),
                            topLeft = Offset(0f, size.height - 32.dp.toPx()),
                            size = Size(size.width, 32.dp.toPx())
                        )
                    }

                    touchPt?.let { pt ->
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(OledAccentCyan.copy(alpha = 0.28f), Color.Transparent),
                                center = pt,
                                radius = 44.dp.toPx()
                            ),
                            radius = 44.dp.toPx(),
                            center = pt
                        )
                        drawCircle(
                            color = OledAccentCyan.copy(alpha = 0.9f),
                            radius = 6.dp.toPx(),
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
    var isAltActive by remember { mutableStateOf(false) }

    val effectiveUpper = isShiftActive xor isCapsLocked

    val row0 = remember {
        listOf(
            PhysicalKeySpec("Esc", weight = 1.05f, specialKey = "ESCAPE"),
            PhysicalKeySpec("Tab", weight = 1.0f, specialKey = "TAB"),
            PhysicalKeySpec("F4", weight = 0.95f, specialKey = "F4"),
            PhysicalKeySpec("F11", weight = 1.05f, specialKey = "F11", isAccent = true),
            PhysicalKeySpec("Home", weight = 1.05f, specialKey = "HOME"),
            PhysicalKeySpec("End", weight = 0.95f, specialKey = "END"),
            PhysicalKeySpec("PgUp", weight = 1.05f, specialKey = "PAGE_UP"),
            PhysicalKeySpec("PgDn", weight = 1.05f, specialKey = "PAGE_DOWN"),
            PhysicalKeySpec("Apps", weight = 1.15f, specialKey = "DEX_LAUNCHER", isAccent = true),
            PhysicalKeySpec("System IME", weight = 1.25f, specialKey = "GBOARD_SUMMON", isAccent = true),
            PhysicalKeySpec("Del", weight = 1.0f, specialKey = "DELETE")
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
            PhysicalKeySpec("OS", weight = 1.25f, specialKey = "DEX_LAUNCHER"),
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
            "ALT" -> {
                isAltActive = !isAltActive
                return
            }
            "GBOARD_SUMMON" -> {
                onSummonGboard()
                return
            }
            "DEX_LAUNCHER" -> {
                ensureRemoteBootAndSendInput("type" to "key", "text" to "", "key" to "META")
                return
            }
            "SPACE" -> {
                ensureRemoteBootAndSendInput(
                    "type" to "key",
                    "text" to " ",
                    "key" to "",
                    "ctrl" to isCtrlActive,
                    "alt" to isAltActive,
                    "shift" to isShiftActive
                )
                isCtrlActive = false
                isAltActive = false
                isShiftActive = false
            }
            "UP", "DOWN", "LEFT", "RIGHT" -> {
                if (isCtrlActive || isAltActive || isShiftActive) {
                    ensureRemoteBootAndSendInput(
                        "type" to "key",
                        "text" to "",
                        "key" to spec.specialKey,
                        "ctrl" to isCtrlActive,
                        "alt" to isAltActive,
                        "shift" to isShiftActive
                    )
                    isCtrlActive = false
                    isAltActive = false
                    isShiftActive = false
                } else {
                    ensureRemoteBootAndSendInput("type" to "dpad", "key" to spec.specialKey)
                }
            }
            "BACKSPACE", "ENTER", "ESCAPE", "TAB", "DELETE", "HOME", "END", "PAGE_UP", "PAGE_DOWN", "F4", "F11" -> {
                ensureRemoteBootAndSendInput(
                    "type" to "key",
                    "text" to "",
                    "key" to spec.specialKey,
                    "ctrl" to isCtrlActive,
                    "alt" to isAltActive,
                    "shift" to isShiftActive
                )
                isCtrlActive = false
                isAltActive = false
                isShiftActive = false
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
                    "ctrl" to isCtrlActive,
                    "alt" to isAltActive,
                    "shift" to isShiftActive
                )
                if (isShiftActive) isShiftActive = false
                if (isCtrlActive) isCtrlActive = false
                if (isAltActive) isAltActive = false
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
        // 1-Tap Desktop Shortcut Bar (Real Ctrl/Alt/F11 Shortcuts)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val quickShortcuts = listOf(
                Triple("Ctrl+C", "c", "ctrl"),
                Triple("Ctrl+V", "v", "ctrl"),
                Triple("Ctrl+Z", "z", "ctrl"),
                Triple("Ctrl+L", "l", "ctrl"),
                Triple("Alt+Tab", "TAB", "alt"),
                Triple("FullScr", "F11", "fn")
            )
            quickShortcuts.forEach { (label, code, kind) ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (kind == "fn") OledAccentCyan.copy(alpha = 0.16f) else OledKeycapSpecialBg)
                        .border(1.dp, if (kind == "fn") OledAccentCyan.copy(alpha = 0.48f) else OledKeycapBorder, RoundedCornerShape(8.dp))
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                            when (kind) {
                                "ctrl" -> ensureRemoteBootAndSendInput("type" to "key", "text" to code, "key" to "", "ctrl" to true)
                                "alt" -> ensureRemoteBootAndSendInput("type" to "key", "text" to "", "key" to code, "alt" to true)
                                else -> ensureRemoteBootAndSendInput("type" to "toggle_host_fullscreen")
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (kind == "fn") OledAccentCyan else Color(0xFFCBD5E1),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        if (showMouseStrip) {
            // Quick Mouse & Scrollbar strip when in Fullscreen Keyboard Mode on Mobile
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp),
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
                        Icon(Icons.Default.Keyboard, contentDescription = "System Keyboard", tint = OledAccentCyan, modifier = Modifier.size(14.dp))
                        Text("IME Paste", color = OledAccentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
                        (spec.specialKey == "CTRL" && isCtrlActive) ||
                        (spec.specialKey == "ALT" && isAltActive)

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

