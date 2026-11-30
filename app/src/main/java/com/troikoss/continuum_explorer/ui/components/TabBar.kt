package com.troikoss.continuum_explorer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.ViewSidebar
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.troikoss.continuum_explorer.R
import com.troikoss.continuum_explorer.ui.theme.LocalUiScale
import com.troikoss.continuum_explorer.ui.theme.scaled
import com.troikoss.continuum_explorer.utils.FileExplorerState
import kotlinx.coroutines.launch

private val TAB_SLOT_MIN = 140.dp
private val TAB_SLOT_MAX = 215.dp
private val ADD_BUTTON_WIDTH = 38.dp

@Composable
fun TabBar(
    tabs: List<String>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    onAddTab: () -> Unit,
    onCloseTab: (Int) -> Unit,
    onMenuClick: (() -> Unit)? = null,
    showSidebarExpandButton: Boolean = false,
    modifier: Modifier = Modifier,
    appState: FileExplorerState
) {
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val uiScale = LocalUiScale.current

    val barHeight = 38.dp.scaled(uiScale)
    val slotMin = TAB_SLOT_MIN.scaled(uiScale)
    val slotMax = TAB_SLOT_MAX.scaled(uiScale)
    val addBtnWidth = ADD_BUTTON_WIDTH.scaled(uiScale)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.CenterStart
        ) {
            val leadingAllowance = if (showSidebarExpandButton && onMenuClick != null) 42.dp.scaled(uiScale) else 0.dp
            val slotWidth: Dp = if (tabs.isEmpty()) slotMax else {
                val available = (maxWidth - addBtnWidth - leadingAllowance).coerceAtLeast(slotMin)
                (available / tabs.size).coerceIn(slotMin, slotMax)
            }

            LaunchedEffect(selectedTabIndex, tabs.size) {
                if (selectedTabIndex in tabs.indices && scrollState.viewportSize > 0) {
                    val tabPx = with(density) { slotWidth.toPx() }
                    val tabStartPx = (selectedTabIndex * tabPx).toInt()
                    val tabEndPx = tabStartPx + tabPx.toInt()
                    val viewportStart = scrollState.value
                    val viewportEnd = viewportStart + scrollState.viewportSize
                    if (tabStartPx < viewportStart) {
                        scrollState.animateScrollTo(tabStartPx.coerceAtLeast(0))
                    } else if (tabEndPx > viewportEnd) {
                        val targetScroll = (tabEndPx - scrollState.viewportSize).coerceIn(0, scrollState.maxValue)
                        scrollState.animateScrollTo(targetScroll)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showSidebarExpandButton && onMenuClick != null) {
                    Surface(
                        onClick = onMenuClick,
                        shape = RoundedCornerShape(10.dp.scaled(uiScale)),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
                        modifier = Modifier
                            .size(30.dp.scaled(uiScale))
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.ViewSidebar,
                                contentDescription = "Toggle Sidebar",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp.scaled(uiScale))
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(scrollState)
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.type == PointerEventType.Scroll) {
                                        val delta = event.changes.first().scrollDelta
                                        coroutineScope.launch {
                                            scrollState.scrollBy(delta.y * 60f)
                                        }
                                    }
                                }
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabs.forEachIndexed { index, title ->
                        val isSelected = selectedTabIndex == index
                        val tabIcon = resolveTabMaterialIcon(title, appState, isSelected)

                        TabItem(
                            text = title,
                            icon = tabIcon,
                            slotWidth = slotWidth,
                            selected = isSelected,
                            uiScale = uiScale,
                            onClick = { onTabSelected(index) },
                            onClose = { onCloseTab(index) }
                        )

                        val nextIsSelected = (index + 1 == selectedTabIndex)
                        if (!isSelected && !nextIsSelected && index < tabs.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 2.dp)
                                    .width(1.dp)
                                    .height(14.dp.scaled(uiScale))
                                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    FilledTonalIconButton(
                        onClick = onAddTab,
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .size(28.dp.scaled(uiScale)),
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = stringResource(R.string.new_tab),
                            modifier = Modifier.size(16.dp.scaled(uiScale))
                        )
                    }
                }
            }
        }
    }
}

private fun resolveTabMaterialIcon(
    title: String,
    appState: FileExplorerState,
    isActiveTab: Boolean
): ImageVector {
    val lower = title.lowercase()
    return when {
        isActiveTab && appState.currentArchiveFile != null -> Icons.Default.FolderZip
        lower.endsWith(".zip") || lower.endsWith(".7z") || lower.endsWith(".tar") || lower.endsWith(".rar") -> Icons.Default.FolderZip
        lower.contains("suite") || lower.contains("studio") || lower.contains("converter") -> Icons.Default.AutoAwesome
        lower.contains("hosting") || lower.contains("server") -> Icons.Default.Router
        lower.contains("ftp") -> Icons.Default.Dns
        lower.contains("network") || lower.contains("smb") || lower.contains("sftp") -> Icons.Default.Public
        lower.contains("gallery") -> Icons.Default.Collections
        lower.contains("recycle") || lower.contains("trash") -> Icons.Default.Delete
        lower.contains("recent") -> Icons.Default.History
        lower.contains("storage") || lower == "0" -> Icons.Default.Storage
        else -> Icons.Default.Folder
    }
}

@Composable
private fun TabItem(
    text: String,
    icon: ImageVector,
    slotWidth: Dp,
    selected: Boolean,
    uiScale: Float,
    onClick: () -> Unit,
    onClose: () -> Unit
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        Color.Transparent
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        onClick = onClick,
        modifier = Modifier
            .width(slotWidth)
            .padding(horizontal = 2.dp, vertical = 3.dp)
            .height(30.dp.scaled(uiScale)),
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor
    ) {
        Row(
            modifier = Modifier.padding(
                start = 12.dp.scaled(uiScale),
                end = 10.dp.scaled(uiScale)
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp.scaled(uiScale)),
                tint = contentColor
            )

            Spacer(Modifier.width(7.dp.scaled(uiScale)))

            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = (12.5f * uiScale).sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = contentColor,
                modifier = Modifier.weight(1f)
            )

            if (selected) {
                Spacer(Modifier.width(6.dp.scaled(uiScale)))

                Box(
                    modifier = Modifier
                        .size(18.dp.scaled(uiScale))
                        .clip(CircleShape)
                        .clickable { onClose() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.close),
                        modifier = Modifier.size(13.dp.scaled(uiScale)),
                        tint = contentColor
                    )
                }
            }
        }
    }
}