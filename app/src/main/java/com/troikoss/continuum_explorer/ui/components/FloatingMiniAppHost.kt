package com.troikoss.continuum_explorer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Minimize
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Splitscreen
import androidx.compose.material.icons.filled.WebAsset
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.troikoss.continuum_explorer.rules.FloatingPanelSession
import com.troikoss.continuum_explorer.utils.FileExplorerState
import kotlin.math.roundToInt

private enum class FloatingWindowSnapState {
    FREE,
    LEFT_HALF,
    RIGHT_HALF
}

/**
 * Renders a movable, resizable, minimizable, and snappable floating desktop panel on Tablet & DeX
 * when the user selects WorkspaceWindowMode.FLOATING_PANELS_DEX_TABLET_TABS_MOBILE in Settings.
 */
@Composable
fun FloatingMiniAppHost(
    session: FloatingPanelSession,
    appState: FileExplorerState,
    onExpandToFullTab: (FloatingPanelSession) -> Unit,
    onClose: () -> Unit
) {
    var offsetX by remember(session.id) { mutableFloatStateOf(48f) }
    var offsetY by remember(session.id) { mutableFloatStateOf(40f) }
    var panelWidthDp by remember(session.id) { mutableStateOf(720.dp) }
    var panelHeightDp by remember(session.id) { mutableStateOf(520.dp) }
    var isMinimized by remember(session.id) { mutableStateOf(false) }
    var snapState by remember(session.id) { mutableStateOf(FloatingWindowSnapState.FREE) }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize()
    ) {
        val viewportWidthDp = maxWidth
        val viewportHeightDp = maxHeight
        val density = LocalDensity.current

        if (isMinimized) {
            // Minimized Bottom-Right Pill Dock
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 20.dp)
                    .shadow(12.dp, CircleShape)
                    .clip(CircleShape)
                    .clickable { isMinimized = false }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.WebAsset,
                        contentDescription = "Restore Window",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = session.title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(22.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Window",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
            return@BoxWithConstraints
        }

        val activeWidth = when (snapState) {
            FloatingWindowSnapState.LEFT_HALF,
            FloatingWindowSnapState.RIGHT_HALF -> (viewportWidthDp / 2) - 12.dp
            FloatingWindowSnapState.FREE -> panelWidthDp.coerceAtMost(viewportWidthDp - 16.dp)
        }
        val activeHeight = when (snapState) {
            FloatingWindowSnapState.LEFT_HALF,
            FloatingWindowSnapState.RIGHT_HALF -> viewportHeightDp - 16.dp
            FloatingWindowSnapState.FREE -> panelHeightDp.coerceAtMost(viewportHeightDp - 16.dp)
        }
        val activeOffsetX = when (snapState) {
            FloatingWindowSnapState.LEFT_HALF -> with(density) { 8.dp.toPx() }
            FloatingWindowSnapState.RIGHT_HALF -> with(density) { ((viewportWidthDp / 2) + 4.dp).toPx() }
            FloatingWindowSnapState.FREE -> offsetX
        }
        val activeOffsetY = when (snapState) {
            FloatingWindowSnapState.LEFT_HALF,
            FloatingWindowSnapState.RIGHT_HALF -> with(density) { 8.dp.toPx() }
            FloatingWindowSnapState.FREE -> offsetY
        }

        Surface(
            modifier = Modifier
                .offset { IntOffset(activeOffsetX.roundToInt(), activeOffsetY.roundToInt()) }
                .size(width = activeWidth, height = activeHeight)
                .shadow(18.dp, RoundedCornerShape(18.dp))
                .clip(RoundedCornerShape(18.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Draggable Window Title Bar with Minimize, Snap Left/Right, Dock to Tab, and Close
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .pointerInput(session.id) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                if (snapState != FloatingWindowSnapState.FREE) {
                                    snapState = FloatingWindowSnapState.FREE
                                }
                                offsetX = (offsetX + dragAmount.x).coerceAtLeast(0f)
                                offsetY = (offsetY + dragAmount.y).coerceAtLeast(0f)
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Default.DragIndicator,
                                contentDescription = "Drag Window",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = session.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            // Cycle Half-Screen Snap (Free -> Left 50% -> Right 50% -> Free)
                            IconButton(
                                onClick = {
                                    snapState = when (snapState) {
                                        FloatingWindowSnapState.FREE -> FloatingWindowSnapState.LEFT_HALF
                                        FloatingWindowSnapState.LEFT_HALF -> FloatingWindowSnapState.RIGHT_HALF
                                        FloatingWindowSnapState.RIGHT_HALF -> FloatingWindowSnapState.FREE
                                    }
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.Default.Splitscreen,
                                    contentDescription = "Snap Window Left/Right",
                                    tint = if (snapState != FloatingWindowSnapState.FREE)
                                        MaterialTheme.colorScheme.primary
                                    else
                                        MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(
                                onClick = { isMinimized = true },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.Default.Minimize,
                                    contentDescription = "Minimize to Pill Dock",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(
                                onClick = { onExpandToFullTab(session) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.Default.OpenInFull,
                                    contentDescription = "Dock to Tab",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(
                                onClick = onClose,
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Close Window",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // Window Body
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        session.toolId == "file_converter" -> {
                            com.troikoss.continuum_explorer.ui.converter.FileConverterScreen(
                                appState = appState,
                                initialFiles = session.initialFiles,
                                onBack = onClose,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        session.file != null -> {
                            ViewOnlyFileViewer(
                                file = session.file,
                                appState = appState,
                                startInEditMode = session.openInEditMode,
                                onClose = onClose
                            )
                        }
                    }
                }

                // Bottom-Right Resize Grip (active when in FREE mode)
                if (snapState == FloatingWindowSnapState.FREE) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .pointerInput(session.id) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    val d = this.density
                                    panelWidthDp = (panelWidthDp + (dragAmount.x / d).dp).coerceIn(380.dp, 1280.dp)
                                    panelHeightDp = (panelHeightDp + (dragAmount.y / d).dp).coerceIn(300.dp, 960.dp)
                                }
                            }
                    )
                }
            }
        }
    }
}
