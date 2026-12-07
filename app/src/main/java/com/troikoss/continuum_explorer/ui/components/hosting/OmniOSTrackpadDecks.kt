package com.troikoss.continuum_explorer.ui.components.hosting

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.troikoss.continuum_explorer.server.omnios.OmniOSStateEngine
import kotlinx.coroutines.delay
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Material 3 minimalist multi-touch trackpad deck.
 * Supports 1-finger ballistic glide, tap-to-click, double-tap-and-drag,
 * 2-finger smooth scroll, 2-finger tap right-click, 3-finger Mission Control / Workspaces / Fullscreen,
 * edge-horizon tactile feedback, dedicated vertical scroll rail, and a clean Left / Drag / Right split bar.
 */
@Composable
internal fun OmniOSMinimalTrackpadDeck(
    isBootActivated: Boolean,
    cursorSpeedPercent: Int,
    showDpadPanel: Boolean,
    compactButtons: Boolean = false,
    onUniversalEdgeCrossMinimize: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    var lastTouchPoint by remember { mutableStateOf<Offset?>(null) }
    var activeEdgeGlow by remember { mutableStateOf("") }
    var isLeftDragLocked by remember { mutableStateOf(false) }
    var isDoubleTapDragging by remember { mutableStateOf(false) }
    var lastSingleTapUpTime by remember { mutableLongStateOf(0L) }
    val speedMult = (cursorSpeedPercent / 100f).coerceIn(0.5f, 2.5f)
    val isDragging = isDoubleTapDragging || isLeftDragLocked

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Minimalist Material 3 Trackpad Surface
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = colors.surfaceContainerLow,
                tonalElevation = 2.dp,
                border = BorderStroke(
                    width = if (isDragging) 1.5.dp else 1.dp,
                    color = when {
                        isDragging -> colors.primary
                        !isBootActivated -> colors.primary.copy(alpha = 0.55f)
                        else -> colors.outlineVariant.copy(alpha = 0.7f)
                    }
                ),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .testTag("touchpad_surface")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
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

                                val withinTapDragWindow = (downTime - lastSingleTapUpTime) in 1L..270L

                                do {
                                    val event = awaitPointerEvent()
                                    val activeChanges = event.changes.filter { it.pressed }
                                    if (activeChanges.isEmpty()) break

                                    if (activeChanges.size > maxPointers) {
                                        maxPointers = activeChanges.size
                                    }

                                    val primaryChange = activeChanges.firstOrNull { it.id == primaryPointerId } ?: activeChanges.first()
                                    if (activeChanges.size != prevPointerCount || primaryChange.id != primaryPointerId) {
                                        prevPointerCount = activeChanges.size
                                        primaryPointerId = primaryChange.id
                                        prevPos = primaryChange.position
                                        activeChanges.forEach { it.consume() }
                                        continue
                                    }

                                    if (activeChanges.size >= 3) {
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
                                        val delta = primaryChange.position - prevPos
                                        prevPos = primaryChange.position
                                        totalDistance += hypot(delta.x, delta.y)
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

                                        if (withinTapDragWindow && !engagedTapDrag && !isLeftDragLocked && maxPointers == 1 && totalDistance > 5f) {
                                            engagedTapDrag = true
                                            isDoubleTapDragging = true
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            ensureRemoteBootAndSendInput("type" to "down")
                                        }

                                        val padW = size.width.toFloat().coerceAtLeast(1f)
                                        val padH = size.height.toFloat().coerceAtLeast(1f)
                                        val edgeMargin = 24f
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

                                        if (!engagedTapDrag && !isLeftDragLocked && newEdge == "bottom" && totalDistance > 120f && delta.y > 14f) {
                                            activeEdgeGlow = ""
                                            lastTouchPoint = null
                                            primaryChange.consume()
                                            onUniversalEdgeCrossMinimize()
                                            return@awaitEachGesture
                                        }

                                        if (dist > 0.12f) {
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
                    val dotColor = colors.onSurfaceVariant
                    val accentColor = colors.primary
                    val edgeSecondary = colors.tertiary

                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val dotSpacing = 28.dp.toPx()
                        val touchPt = lastTouchPoint
                        val rippleRadius = 104.dp.toPx()

                        var x = dotSpacing * 0.65f
                        while (x < size.width) {
                            var y = dotSpacing * 0.65f
                            while (y < size.height) {
                                val pt = Offset(x, y)
                                if (touchPt != null) {
                                    val d = hypot(pt.x - touchPt.x, pt.y - touchPt.y)
                                    if (d < rippleRadius) {
                                        val factor = (1f - d / rippleRadius).coerceIn(0f, 1f)
                                        drawCircle(
                                            color = accentColor.copy(alpha = 0.08f + factor * 0.34f),
                                            radius = (1.1f + factor * 1.4f).dp.toPx(),
                                            center = pt
                                        )
                                    } else {
                                        drawCircle(
                                            color = dotColor.copy(alpha = 0.12f),
                                            radius = 1.dp.toPx(),
                                            center = pt
                                        )
                                    }
                                } else {
                                    drawCircle(
                                        color = dotColor.copy(alpha = 0.12f),
                                        radius = 1.dp.toPx(),
                                        center = pt
                                    )
                                }
                                y += dotSpacing
                            }
                            x += dotSpacing
                        }

                        when (activeEdgeGlow) {
                            "left" -> drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(accentColor.copy(alpha = 0.35f), Color.Transparent),
                                    startX = 0f,
                                    endX = 30.dp.toPx()
                                ),
                                size = Size(30.dp.toPx(), size.height)
                            )
                            "right" -> drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(Color.Transparent, accentColor.copy(alpha = 0.35f)),
                                    startX = size.width - 30.dp.toPx(),
                                    endX = size.width
                                ),
                                topLeft = Offset(size.width - 30.dp.toPx(), 0f),
                                size = Size(30.dp.toPx(), size.height)
                            )
                            "top" -> drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(accentColor.copy(alpha = 0.35f), Color.Transparent),
                                    startY = 0f,
                                    endY = 26.dp.toPx()
                                ),
                                size = Size(size.width, 26.dp.toPx())
                            )
                            "bottom" -> drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, edgeSecondary.copy(alpha = 0.35f)),
                                    startY = size.height - 26.dp.toPx(),
                                    endY = size.height
                                ),
                                topLeft = Offset(0f, size.height - 26.dp.toPx()),
                                size = Size(size.width, 26.dp.toPx())
                            )
                        }

                        touchPt?.let { pt ->
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(accentColor.copy(alpha = 0.22f), Color.Transparent),
                                    center = pt,
                                    radius = 40.dp.toPx()
                                ),
                                radius = 40.dp.toPx(),
                                center = pt
                            )
                            drawCircle(
                                color = accentColor,
                                radius = 5.dp.toPx(),
                                center = pt
                            )
                        }
                    }

                    if (!isBootActivated) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = colors.primaryContainer,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.TouchApp,
                                        contentDescription = "Touch to Start",
                                        tint = colors.onPrimaryContainer,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Touch to wake desktop",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onSurface,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    if (isDragging) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = colors.primaryContainer,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 12.dp)
                        ) {
                            Text(
                                text = "Drag Active",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onPrimaryContainer,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (showDpadPanel) {
                        OmniOSMinimalDpadOverlay(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(12.dp)
                        )
                    }
                }
            }

            // Minimalist Right-Edge Scroll Rail
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.surfaceContainer,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier
                    .width(34.dp)
                    .fillMaxHeight()
                    .testTag("touchpad_scroll_rail")
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            ensureRemoteBootAndSendInput(
                                "type" to "scroll",
                                "dx" to 0.0,
                                "dy" to (dragAmount.y * 2.5f).toDouble()
                            )
                        }
                    }
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowUp,
                        contentDescription = "Scroll Up",
                        tint = colors.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(36.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.primary.copy(alpha = 0.45f))
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Scroll Down",
                        tint = colors.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Minimalist Tactile Split Click Bar: Left | Drag | Right
        val btnHeight = if (compactButtons) 44.dp else 52.dp
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(btnHeight),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceContainerHigh,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier
                    .weight(1.3f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(16.dp))
                    .testTag("touchpad_left_click")
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (isLeftDragLocked) {
                            isLeftDragLocked = false
                            ensureRemoteBootAndSendInput("type" to "up")
                        } else {
                            ensureRemoteBootAndSendInput("type" to "click")
                        }
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "Left",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurface,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isLeftDragLocked) colors.primaryContainer else colors.surfaceContainer,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isLeftDragLocked) colors.primary else colors.outlineVariant.copy(alpha = 0.55f)
                ),
                modifier = Modifier
                    .weight(0.95f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(16.dp))
                    .testTag("touchpad_drag_lock")
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        isLeftDragLocked = !isLeftDragLocked
                        ensureRemoteBootAndSendInput("type" to if (isLeftDragLocked) "down" else "up")
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = if (isLeftDragLocked) "Release" else "Drag",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isLeftDragLocked) colors.onPrimaryContainer else colors.onSurfaceVariant,
                        fontWeight = if (isLeftDragLocked) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceContainerHigh,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier
                    .weight(1.3f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(16.dp))
                    .testTag("touchpad_right_click")
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        ensureRemoteBootAndSendInput("type" to "right_click")
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "Right",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurface,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
internal fun OmniOSMinimalMediaDeck(
    audioOutputTarget: String,
    onSelectAudioOutputTarget: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    var masterVolumePercent by remember { mutableFloatStateOf(100f) }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier.testTag("media_remote_deck")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Media",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MinimalActionPill("Video") { OmniOSStateEngine.openAppWindow("video") }
                    MinimalActionPill("Music") { OmniOSStateEngine.openAppWindow("music") }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        OmniOSStateEngine.dispatchMediaContextCommand("seek_back")
                    },
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Text("-10s", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        OmniOSStateEngine.dispatchMediaContextCommand("play_pause")
                    },
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .fillMaxHeight()
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Play or Pause", modifier = Modifier.size(28.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Play", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }

                FilledTonalButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        OmniOSStateEngine.dispatchMediaContextCommand("seek_fwd")
                    },
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Text("+10s", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Volume ${masterVolumePercent.roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurface
                        )
                        MinimalActionPill("Mute") {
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf("receiver" to "Receiver", "host" to "Host", "both" to "Both").forEach { (key, label) ->
                    val selected = audioOutputTarget.equals(key, ignoreCase = true)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectAudioOutputTarget(key) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun OmniOSMinimalPresenterDeck(
    isLaserActive: Boolean,
    onToggleLaser: () -> Unit,
    cinemaModeEnabled: Boolean,
    onToggleCinemaMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    var timerRunning by remember { mutableStateOf(false) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }

    LaunchedEffect(timerRunning) {
        while (timerRunning) {
            delay(1000L)
            elapsedSeconds += 1
        }
    }

    val formattedTimer = "%02d:%02d".format(elapsedSeconds / 60, elapsedSeconds % 60)

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier.testTag("presenter_remote_deck")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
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
                    Text(
                        text = formattedTimer,
                        style = MaterialTheme.typography.titleLarge,
                        fontFamily = FontFamily.Monospace,
                        color = colors.primary,
                        fontWeight = FontWeight.Bold
                    )
                    MinimalActionPill(if (timerRunning) "Pause" else "Start") {
                        timerRunning = !timerRunning
                    }
                    MinimalActionPill("Reset") {
                        timerRunning = false
                        elapsedSeconds = 0
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MinimalActionPill("PDF") { OmniOSStateEngine.openAppWindow("pdf") }
                    MinimalActionPill("Slides") { OmniOSStateEngine.openAppWindow("office_viewer") }
                }
            }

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
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous Slide", modifier = Modifier.size(28.dp))
                    Text("Prev", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        OmniOSStateEngine.dispatchMediaContextCommand("next_slide")
                    },
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .weight(1.25f)
                        .fillMaxHeight()
                ) {
                    Text("Next", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next Slide", modifier = Modifier.size(28.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onToggleLaser,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isLaserActive) colors.error else colors.surfaceContainerHigh,
                        contentColor = if (isLaserActive) colors.onError else colors.onSurface
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Default.MyLocation, contentDescription = "Laser Pointer", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isLaserActive) "Laser On" else "Laser", fontWeight = FontWeight.SemiBold)
                }

                FilledTonalButton(
                    onClick = onToggleCinemaMode,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (cinemaModeEnabled) colors.primaryContainer else colors.surfaceContainerHigh,
                        contentColor = if (cinemaModeEnabled) colors.onPrimaryContainer else colors.onSurface
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(if (cinemaModeEnabled) "Cinema On" else "Cinema", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
internal fun OmniOSMinimalDpadOverlay(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerHigh.copy(alpha = 0.96f),
        tonalElevation = 6.dp,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FilledTonalIconButton(
                onClick = { ensureRemoteBootAndSendInput("type" to "dpad", "key" to "UP") },
                modifier = Modifier.size(40.dp)
            ) {
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Up")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilledTonalIconButton(
                    onClick = { ensureRemoteBootAndSendInput("type" to "dpad", "key" to "LEFT") },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Left")
                }
                Button(
                    onClick = { ensureRemoteBootAndSendInput("type" to "dpad", "key" to "ENTER") },
                    modifier = Modifier.size(40.dp),
                    shape = CircleShape,
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Text("OK", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                FilledTonalIconButton(
                    onClick = { ensureRemoteBootAndSendInput("type" to "dpad", "key" to "RIGHT") },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Right")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilledTonalIconButton(
                    onClick = { ensureRemoteBootAndSendInput("type" to "key", "text" to "", "key" to "BACKSPACE") },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = colors.surfaceContainer),
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Backspace", modifier = Modifier.size(16.dp))
                }
                FilledTonalIconButton(
                    onClick = { ensureRemoteBootAndSendInput("type" to "dpad", "key" to "DOWN") },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Down")
                }
                FilledTonalIconButton(
                    onClick = { ensureRemoteBootAndSendInput("type" to "key", "text" to "", "key" to "ENTER") },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer
                    ),
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardReturn, contentDescription = "Enter", modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
internal fun MinimalActionPill(
    label: String,
    active: Boolean = false,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (active) colors.primaryContainer else colors.surfaceContainerHigh,
        border = BorderStroke(
            width = 1.dp,
            color = if (active) colors.primary.copy(alpha = 0.6f) else colors.outlineVariant.copy(alpha = 0.5f)
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (active) colors.onPrimaryContainer else colors.onSurface,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}
