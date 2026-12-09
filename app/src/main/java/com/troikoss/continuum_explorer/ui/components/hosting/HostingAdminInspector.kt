package com.troikoss.continuum_explorer.ui.components.hosting

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.troikoss.continuum_explorer.server.omnios.OmniOSAdminConfigStore
import com.troikoss.continuum_explorer.server.omnios.OmniOSAppCatalog
import com.troikoss.continuum_explorer.server.omnios.OmniOSResolutionPreset
import com.troikoss.continuum_explorer.ui.theme.LocalUiScale
import com.troikoss.continuum_explorer.ui.theme.scaled
import java.io.File

/**
 * Right Stage for Tab 2 (**Casting / OmniOS**):
 * **Actual OmniOS Desktop Workspace & Admin Console** with 3 organized workspace views:
 * - Tab 0: **Workspace Apps** (Allowed My Suite Mini-Apps & OmniOS Core Desktop Apps)
 * - Tab 1: **Cast Shared Files** (Files & Folders downloadable by connected OmniOS clients)
 * - Tab 2: **Display & Governance** (Desktop Theme, Dark Mode, Brightness, Audio Routing, Touch Input & Host Approval)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HostingAdminInspector(
    onAddSharedFile: () -> Unit,
    onAddSharedFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current
    val settings by OmniOSAdminConfigStore.settings.collectAsState()

    var activeSection by remember { mutableIntStateOf(0) }

    val suiteApps = OmniOSAppCatalog.mySuiteApps
    val coreApps = OmniOSAppCatalog.coreApps
    val allAppsCount = OmniOSAppCatalog.allApps.size

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Workspace Header & Segmented Section Pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Workspace",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface,
                    maxLines = 1
                )
                Surface(
                    shape = CircleShape,
                    color = cs.primaryContainer
                ) {
                    Text(
                        text = "${settings.allowedApps.size}/$allAppsCount Apps",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = cs.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        maxLines = 1
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AdminTabPill(
                    label = "Apps",
                    selected = activeSection == 0,
                    onClick = { activeSection = 0 },
                    tag = "omnios_workspace_tab_apps",
                    modifier = Modifier.weight(1f)
                )
                AdminTabPill(
                    label = "Files (${settings.sharedCastPaths.size})",
                    selected = activeSection == 1,
                    onClick = { activeSection = 1 },
                    tag = "omnios_workspace_tab_files",
                    modifier = Modifier.weight(1f)
                )
                AdminTabPill(
                    label = "Display",
                    selected = activeSection == 2,
                    onClick = { activeSection = 2 },
                    tag = "omnios_workspace_tab_settings",
                    modifier = Modifier.weight(1f)
                )
            }

            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))

            when (activeSection) {
                0 -> {
                    // Section 0: Allowed My Suite Mini-Apps + OmniOS Core Desktop Apps
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "My Suite Mini-Apps",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilledTonalButton(
                                onClick = {
                                    OmniOSAdminConfigStore.setAllowedApps(OmniOSAppCatalog.defaultAllowedIds)
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier = Modifier.height(28.dp.scaled(uiScale))
                            ) {
                                Text("Enable All", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = {
                                    OmniOSAdminConfigStore.setAllowedApps(setOf("files"))
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier = Modifier.height(28.dp.scaled(uiScale))
                            ) {
                                Text("Minimal", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        suiteApps.forEach { app ->
                            val enabled = settings.allowedApps.contains(app.id)
                            FilterChip(
                                selected = enabled,
                                onClick = { OmniOSAdminConfigStore.setAppAllowed(app.id, !enabled) },
                                label = {
                                    Text(
                                        text = app.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (enabled) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            )
                        }
                    }

                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))

                    Text(
                        text = "OmniOS Core Desktop Apps",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = cs.onSurface
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        coreApps.forEach { app ->
                            val enabled = settings.allowedApps.contains(app.id)
                            FilterChip(
                                selected = enabled,
                                onClick = { OmniOSAdminConfigStore.setAppAllowed(app.id, !enabled) },
                                label = {
                                    Text(
                                        text = app.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (enabled) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            )
                        }
                    }
                }

                1 -> {
                    // Section 1: Full Storage Access + Quick Preset Folders + Custom Files/Folders
                    GovernanceSwitchRow(
                        label = "Full Storage Access (/storage/emulated/0)",
                        checked = settings.fullStorageAccessEnabled,
                        onCheckedChange = { OmniOSAdminConfigStore.setFullStorageAccessEnabled(it) }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Quick Folders",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = onAddSharedFile,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(32.dp.scaled(uiScale))
                                    .testTag("omnios_add_shared_file_btn")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add File", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            }
                            FilledTonalButton(
                                onClick = onAddSharedFolder,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(32.dp.scaled(uiScale))
                                    .testTag("omnios_add_shared_folder_btn")
                            ) {
                                Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add Folder", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    val quickFolders = remember {
                        listOf(
                            "Downloads" to "Download",
                            "Documents" to "Documents",
                            "Pictures" to "Pictures",
                            "Movies" to "Movies",
                            "Music" to "Music",
                            "Camera" to "DCIM"
                        )
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        quickFolders.forEach { (label, folderKey) ->
                            val targetPath = "/storage/emulated/0/$folderKey"
                            val isAdded = settings.sharedCastPaths.contains(targetPath)
                            FilterChip(
                                selected = isAdded || settings.fullStorageAccessEnabled,
                                onClick = {
                                    if (isAdded) {
                                        OmniOSAdminConfigStore.removeSharedPath(targetPath)
                                    } else {
                                        OmniOSAdminConfigStore.addQuickPresetFolder(folderKey)
                                    }
                                },
                                label = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isAdded || settings.fullStorageAccessEnabled) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            )
                        }
                    }

                    if (settings.sharedCastPaths.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(84.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(cs.surfaceContainerHighest.copy(alpha = 0.35f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (settings.fullStorageAccessEnabled) {
                                    "Full internal storage + uploads active on OmniOS"
                                } else {
                                    "Select quick folders or add custom files"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = cs.onSurfaceVariant
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            settings.sharedCastPaths.forEach { path ->
                                val f = File(path)
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = cs.surfaceContainerHighest.copy(alpha = 0.5f),
                                    modifier = Modifier.fillMaxWidth()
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
                                                imageVector = if (f.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                                                contentDescription = null,
                                                tint = cs.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = f.name.ifBlank { path },
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = cs.onSurface,
                                                maxLines = 1,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        IconButton(
                                            onClick = { OmniOSAdminConfigStore.removeSharedPath(path) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = "Remove shared path",
                                                tint = cs.error,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = { OmniOSAdminConfigStore.clearSharedPaths() },
                                shape = CircleShape,
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Text("Clear Custom Paths", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                else -> {
                    // Section 2: Display, Desktop Theme, Audio & Security Governance
                    GovernanceSwitchRow(
                        label = "Allow Remote Touch & Mouse Input",
                        checked = settings.touchInputEnabled,
                        onCheckedChange = { OmniOSAdminConfigStore.setTouchInputEnabled(it) }
                    )

                    GovernanceSwitchRow(
                        label = "Show Desktop Homepage Icons",
                        checked = settings.showDesktopIcons,
                        onCheckedChange = { OmniOSAdminConfigStore.setShowDesktopIcons(it) }
                    )

                    GovernanceSwitchRow(
                        label = "Eye Comfort Shield (Night Light)",
                        checked = settings.nightLightEnabled,
                        onCheckedChange = { OmniOSAdminConfigStore.setNightLightEnabled(it) }
                    )

                    GovernanceSwitchRow(
                        label = "OmniOS Desktop Dark Mode",
                        checked = settings.darkMode,
                        onCheckedChange = { OmniOSAdminConfigStore.setDarkMode(it) }
                    )

                    GovernanceSwitchRow(
                        label = "Require Host Approval on Connect",
                        checked = settings.requireHostApproval,
                        onCheckedChange = { OmniOSAdminConfigStore.setRequireHostApproval(it) }
                    )

                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))

                    // Desktop Environment Shell Preset Pills
                    AdminOptionPillRow(
                        title = "Desktop Shell",
                        options = listOf(
                            "dex" to "DeX",
                            "windows" to "Windows",
                            "macos" to "macOS",
                            "linux" to "Linux"
                        ),
                        selectedValue = settings.theme,
                        onSelect = { OmniOSAdminConfigStore.setTheme(it) }
                    )

                    // Projection Resolution Pills (TV / Monitor compatibility)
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
                            val activePreset = settings.resolutionPreset
                            Text(
                                text = if (activePreset.width > 0) "${activePreset.width}×${activePreset.height}" else "Auto Fit",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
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
                                val isSelected = settings.projectionResolution == preset.id
                                Surface(
                                    onClick = { OmniOSAdminConfigStore.setProjectionResolution(preset.id) },
                                    shape = CircleShape,
                                    color = if (isSelected) cs.primary else cs.surfaceContainerHighest.copy(alpha = 0.65f),
                                    contentColor = if (isSelected) cs.onPrimary else cs.onSurfaceVariant,
                                    modifier = Modifier
                                        .height(30.dp.scaled(uiScale))
                                        .testTag("admin_resolution_${preset.id}")
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 11.dp)) {
                                        Text(
                                            text = preset.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Audio Routing Pills
                    AdminOptionPillRow(
                        title = "Audio Route",
                        options = listOf(
                            "receiver" to "Receiver",
                            "host" to "Host",
                            "both" to "Both"
                        ),
                        selectedValue = settings.audioRoute,
                        onSelect = { OmniOSAdminConfigStore.setAudioRoute(it) }
                    )

                    // Display Brightness Slider
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Remote Display Brightness",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurfaceVariant
                            )
                            Text(
                                text = "${settings.brightness}%",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                fontWeight = FontWeight.Bold,
                                color = cs.primary
                            )
                        }
                        Slider(
                            value = settings.brightness.toFloat(),
                            onValueChange = { OmniOSAdminConfigStore.setBrightness(it.toInt()) },
                            valueRange = 15f..100f
                        )
                    }

                    // Cast Text Scale Slider (80% - 160%)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Cast Display Text Size",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurfaceVariant
                            )
                            Text(
                                text = "${settings.textScalePercent}%",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                fontWeight = FontWeight.Bold,
                                color = cs.primary
                            )
                        }
                        Slider(
                            value = settings.textScalePercent.toFloat(),
                            onValueChange = {
                                OmniOSAdminConfigStore.setTextScalePercent(it.toInt())
                            },
                            valueRange = 80f..160f
                        )
                    }

                    // Cast UI Density Slider (85% - 150%)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Cast UI Window & Dock Scale",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurfaceVariant
                            )
                            Text(
                                text = "${settings.uiDensityPercent}%",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                fontWeight = FontWeight.Bold,
                                color = cs.primary
                            )
                        }
                        Slider(
                            value = settings.uiDensityPercent.toFloat(),
                            onValueChange = {
                                OmniOSAdminConfigStore.setUiDensityPercent(it.toInt())
                            },
                            valueRange = 85f..150f
                        )
                    }

                    // Touchpad Cursor Speed Slider (50% - 250%)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Touchpad Pointer Speed",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurfaceVariant
                            )
                            Text(
                                text = "${settings.cursorSpeedPercent}%",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                fontWeight = FontWeight.Bold,
                                color = cs.primary
                            )
                        }
                        Slider(
                            value = settings.cursorSpeedPercent.toFloat(),
                            onValueChange = {
                                OmniOSAdminConfigStore.setCursorSpeedPercent(it.toInt())
                            },
                            valueRange = 50f..250f
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminTabPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) cs.primary else cs.surfaceContainerHighest.copy(alpha = 0.6f),
        contentColor = if (selected) cs.onPrimary else cs.onSurfaceVariant,
        modifier = modifier
            .height(34.dp.scaled(uiScale))
            .testTag(tag)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 8.dp),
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
private fun <T> AdminOptionPillRow(
    title: String,
    options: List<Pair<T, String>>,
    selectedValue: T,
    onSelect: (T) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val uiScale = LocalUiScale.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurfaceVariant,
            modifier = Modifier.width(88.dp.scaled(uiScale))
        )

        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { (value, label) ->
                val isSelected = value == selectedValue
                Surface(
                    onClick = { onSelect(value) },
                    shape = CircleShape,
                    color = if (isSelected) cs.primary else cs.surfaceContainerHighest.copy(alpha = 0.65f),
                    contentColor = if (isSelected) cs.onPrimary else cs.onSurfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp.scaled(uiScale))
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GovernanceSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = cs.surfaceContainerHighest.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = cs.onSurface,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        }
    }
}
