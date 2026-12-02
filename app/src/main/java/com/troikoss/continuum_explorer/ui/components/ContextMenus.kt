package com.troikoss.continuum_explorer.ui.components

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CopyAll
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Splitscreen
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.TextFormat
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.troikoss.continuum_explorer.R
import com.troikoss.continuum_explorer.managers.SettingsManager
import com.troikoss.continuum_explorer.model.FileColumnType
import com.troikoss.continuum_explorer.model.LibraryItem
import com.troikoss.continuum_explorer.model.ViewMode
import com.troikoss.continuum_explorer.utils.*


import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface

@Composable
private fun CtrlShortcut(key: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = RoundedCornerShape(6.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_control),
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "+ $key",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MenuShortcutBadge(label: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

/**
 * Context menu shown when right-clicking or long-pressing a specific file or folder.
 */
@Composable
fun ItemContextMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    appState: FileExplorerState
) {
    val context = LocalContext.current
    val clipboard = remember { context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager }
    var hasClipboardItems by remember { mutableStateOf(false) }

    LaunchedEffect(expanded) {
        if (expanded) {
            hasClipboardItems = clipboard.hasPrimaryClip()
        }
    }
    val selectionManager = appState.selectionManager
    val virtualStorage = listOf(LibraryItem.RecycleBin, LibraryItem.Gallery, LibraryItem.Recent, LibraryItem.VibeArea)
    val isInVirtualStorage = appState.libraryItem in virtualStorage
    val isInRecycleBin = appState.libraryItem == LibraryItem.RecycleBin
    val selectedItems = selectionManager.selectedItems.toList()
    val onlyOneSelected = selectedItems.size == 1
    val hasDirectories = selectedItems.any { it.isDirectory }
    val hasArchive = selectedItems.any { ZipUtils.isArchive(it) }


    val scope = rememberCoroutineScope()

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        // =====================================================================
        // GROUP 1: OPEN & EDIT
        // =====================================================================
        if (onlyOneSelected) {
            val item = selectedItems.first()
            val isEditableFile = com.troikoss.continuum_explorer.domain.logic.FileOpenPolicyEngine.isEditable(item)
            val isApkFile = com.troikoss.continuum_explorer.domain.logic.FileOpenPolicyEngine.isApk(item)

            DropdownMenuItem(
                text = { Text(if (isApkFile) "APK Info & Install" else stringResource(R.string.menu_open)) },
                onClick = {
                    onDismiss()
                    appState.open(item)
                },
                leadingIcon = { Icon(IconHelper.getIconForItem(item), null) },
                trailingIcon = {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardReturn,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp)
                    )
                }
            )

            if (!hasDirectories) {
                if (isEditableFile) {
                    DropdownMenuItem(
                        text = { Text("Edit in My Suite") },
                        onClick = {
                            onDismiss()
                            appState.openInEdit(item)
                        },
                        leadingIcon = { Icon(Icons.Default.Edit, null, tint = MaterialTheme.colorScheme.primary) }
                    )
                }

                if (!isApkFile) {
                    DropdownMenuItem(
                        text = { Text("Quick Preview") },
                        onClick = {
                            onDismiss()
                            appState.showPreview(item)
                        },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.InsertDriveFile, null) }
                    )
                }

                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_open_with)) },
                    onClick = {
                        onDismiss()
                        openWith(context, appState.scope, item)
                    },
                    leadingIcon = { Icon(Icons.Default.FolderOpen, null) }
                )
            }
        }

        if (hasDirectories || hasArchive) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_open_new_tab)) },
                onClick = {
                    onDismiss()
                    appState.openInNewTab(selectedItems)
                },
                leadingIcon = { Icon(Icons.Default.Tab, null) },
                trailingIcon = { MenuShortcutBadge("MMB") }
            )

            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_open_new_window)) },
                onClick = {
                    onDismiss()
                    appState.openInNewWindow(selectedItems)
                },
                leadingIcon = { Icon(Icons.Default.Splitscreen, null) },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_shift),
                            contentDescription = null,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "+ MMB",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        }

        HorizontalDivider()

        // =====================================================================
        // GROUP 2: SUITE & CAST (Convert, Cast to OmniOS, SyncPlay Party)
        // =====================================================================
        if (onlyOneSelected && !hasDirectories) {
            val item = selectedItems.first()
            val itemFileRef = item.fileRef
            if (itemFileRef != null) {
                DropdownMenuItem(
                    text = { Text("Cast to OmniOS") },
                    onClick = {
                        onDismiss()
                        com.troikoss.continuum_explorer.server.omnios.OmniOSStateEngine.castFileFromHostExplorer(itemFileRef)
                        android.widget.Toast.makeText(
                            context,
                            "Cast ${itemFileRef.name} to OmniOS Desktop",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    },
                    leadingIcon = {
                        Icon(
                            androidx.compose.material.icons.Icons.Default.Cast,
                            null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                )
            }

            if (itemFileRef != null && com.troikoss.continuum_explorer.server.SyncPlayManager.isSupportedMedia(itemFileRef)) {
                DropdownMenuItem(
                    text = { Text("SyncPlay Party (Group Watch/Listen)") },
                    onClick = {
                        onDismiss()
                        com.troikoss.continuum_explorer.server.SyncPlayManager.loadMediaFile(
                            context = context,
                            file = itemFileRef,
                            autoStartServer = true
                        )
                        appState.navigateTo(
                            null,
                            null,
                            libraryItem = LibraryItem.FtpServer
                        )
                        android.widget.Toast.makeText(
                            context,
                            "SyncPlay Party started for ${itemFileRef.name}",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    },
                    leadingIcon = {
                        Icon(
                            androidx.compose.material.icons.Icons.Default.Sync,
                            null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                )
            }

            if (itemFileRef != null && com.troikoss.continuum_explorer.ui.converter.ConversionFormatMatrix.isSupportedFile(itemFileRef)) {
                DropdownMenuItem(
                    text = { Text("Convert with File Converter") },
                    onClick = {
                        onDismiss()
                        appState.openInFileConverter(listOf(itemFileRef))
                    },
                    leadingIcon = {
                        Icon(
                            androidx.compose.material.icons.Icons.Default.Transform,
                            null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                )
            }
            HorizontalDivider()
        } else if (!hasDirectories) {
            val convertibleRefs = selectedItems.mapNotNull { it.fileRef }
                .filter { com.troikoss.continuum_explorer.ui.converter.ConversionFormatMatrix.isSupportedFile(it) }
            if (convertibleRefs.isNotEmpty()) {
                DropdownMenuItem(
                    text = { Text("Batch Convert (${convertibleRefs.size}) in File Converter") },
                    onClick = {
                        onDismiss()
                        appState.openInFileConverter(convertibleRefs)
                    },
                    leadingIcon = {
                        Icon(
                            androidx.compose.material.icons.Icons.Default.Transform,
                            null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                )
                HorizontalDivider()
            }
        }

        // =====================================================================
        // GROUP 3: FILE OPS (Copy, Move, Paste, Duplicate, Rename, Compress/Extract, Delete)
        // =====================================================================
        if (!isInRecycleBin) {
            DropdownMenuItem(
                text = { Text("Move") },
                onClick = {
                    appState.cutSelection()
                    onDismiss()
                },
                leadingIcon = { Icon(Icons.Default.ContentCut, null) },
                trailingIcon = { CtrlShortcut("X") }
            )
        }

        DropdownMenuItem(
            text = { Text(stringResource(R.string.menu_copy)) },
            onClick = {
                appState.copySelection()
                onDismiss()
            },
            leadingIcon = { Icon(Icons.Default.CopyAll, null) },
            trailingIcon = { CtrlShortcut("C") }
        )

        if (hasClipboardItems && (!isInVirtualStorage || (appState.libraryItem == LibraryItem.Gallery && appState.currentPath != null))) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_paste)) },
                onClick = {
                    appState.paste()
                    onDismiss()
                },
                leadingIcon = { Icon(Icons.Default.ContentPaste, null) },
                trailingIcon = { CtrlShortcut("V") }
            )
        }

        if (onlyOneSelected && !isInRecycleBin && selectedItems.first().fileRef != null && !selectedItems.first().isDirectory) {
            val srcFile = selectedItems.first().fileRef!!
            DropdownMenuItem(
                text = { Text("Duplicate") },
                onClick = {
                    onDismiss()
                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching {
                            val parent = srcFile.parentFile ?: srcFile
                            val base = srcFile.nameWithoutExtension
                            val ext = if (srcFile.extension.isNotEmpty()) ".${srcFile.extension}" else ""
                            var counter = 1
                            var target = java.io.File(parent, "${base}_copy$ext")
                            while (target.exists()) {
                                counter++
                                target = java.io.File(parent, "${base}_copy_$counter$ext")
                            }
                            srcFile.copyTo(target, overwrite = false)
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                appState.refresh()
                                GlobalEvents.triggerRefresh()
                                android.widget.Toast.makeText(context, "Duplicated to ${target.name}", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                },
                leadingIcon = { Icon(Icons.Default.FileCopy, null) },
                trailingIcon = { CtrlShortcut("D") }
            )
        }

        if (!isInRecycleBin) {
            if (SettingsManager.isBatchRenameEnabled.value && selectedItems.size > 1) {
                DropdownMenuItem(
                    text = { Text("Batch Rename") },
                    onClick = {
                        appState.showBatchRenameDialog = true
                        onDismiss()
                    },
                    leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, null) }
                )
            } else {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_rename)) },
                    onClick = {
                        appState.renameSelection()
                        onDismiss()
                    },
                    leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, null) },
                    trailingIcon = { MenuShortcutBadge("F2") }
                )
            }
        }

        if (!isInVirtualStorage || (appState.libraryItem == LibraryItem.Gallery && appState.currentPath != null)) {
            if (hasArchive) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_extract)) },
                    onClick = {
                        onDismiss()
                        appState.extractSelection()
                    },
                    leadingIcon = { Icon(Icons.Default.Unarchive, null) }
                )
            }

            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_compress)) },
                onClick = {
                    appState.compressSelection()
                    onDismiss()
                },
                leadingIcon = { Icon(Icons.Default.Archive, null) }
            )
        }

        if (!isInRecycleBin) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_delete)) },
                onClick = {
                    appState.deleteSelection()
                    onDismiss()
                },
                leadingIcon = { Icon(Icons.Default.Delete, null) },
                trailingIcon = { MenuShortcutBadge("DEL") }
            )
        } else {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_restore)) },
                onClick = {
                    appState.restoreSelection()
                    onDismiss()
                },
                leadingIcon = { Icon(Icons.Default.Restore, null) }
            )

            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_delete_permanently)) },
                onClick = {
                    appState.deleteSelection(forcePermanent = true)
                    onDismiss()
                },
                leadingIcon = { Icon(Icons.Default.Delete, null) }
            )
        }

        HorizontalDivider()

        // =====================================================================
        // GROUP 4: ORGANIZE & INFO (Share, Favorite, Pin, Copy Path, Properties & Checksum)
        // =====================================================================
        if (!hasDirectories) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_share)) },
                onClick = {
                    shareFiles(context, appState.scope, selectedItems)
                    onDismiss()
                },
                leadingIcon = { Icon(Icons.Default.Share, null) }
            )
        }

        if (onlyOneSelected && selectedItems.first().isDirectory && selectedItems.first().fileRef != null) {
            val path = selectedItems.first().fileRef!!.absolutePath
            val isFav = appState.appConfigs.isFavorite(path)

            DropdownMenuItem(
                text = { Text(if (isFav) stringResource(R.string.menu_remove_favorites) else stringResource(R.string.menu_add_favorites)) },
                onClick = {
                    if (isFav) appState.appConfigs.removeFavorite(path)
                    else appState.appConfigs.addFavorite(path)
                    onDismiss()
                },
                leadingIcon = { Icon(if (isFav) Icons.Default.StarOutline else Icons.Default.Star, null) }
            )
        }

        if (onlyOneSelected) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_add_home)) },
                onClick = {
                    onDismiss()
                    appState.pinSelectionToHome()
                },
                leadingIcon = { Icon(Icons.Default.PushPin, null) }
            )

            val singlePath = selectedItems.first().absolutePath
            DropdownMenuItem(
                text = { Text("Copy Path") },
                onClick = {
                    onDismiss()
                    val clip = android.content.ClipData.newPlainText("File Path", singlePath)
                    clipboard.setPrimaryClip(clip)
                    android.widget.Toast.makeText(context, "Path copied: $singlePath", android.widget.Toast.LENGTH_SHORT).show()
                },
                leadingIcon = { Icon(Icons.Default.Link, null) }
            )
        }

        DropdownMenuItem(
            text = { Text("Properties & Checksum") },
            onClick = {
                onDismiss()
                appState.showProperties()
            },
            leadingIcon = { Icon(Icons.Default.Info, null) }
        )
    }
}

/**
 * Context menu shown when right-clicking the empty background area of the file explorer.
 */
@Composable
fun BackgroundContextMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    appState: FileExplorerState
) {
    val context = LocalContext.current
    val clipboard = remember { context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager }
    var hasClipboardItems by remember { mutableStateOf(false) }

    LaunchedEffect(expanded) {
        if (expanded) {
            hasClipboardItems = clipboard.hasPrimaryClip()
        }
    }

    var currentScreen by remember { mutableStateOf("MAIN") }
    val virtualStorage = listOf(LibraryItem.RecycleBin, LibraryItem.Gallery, LibraryItem.Recent, LibraryItem.VibeArea)
    val isInVirtualStorage = appState.libraryItem in virtualStorage
    val isInRecycleBin = appState.libraryItem == LibraryItem.RecycleBin

    LaunchedEffect(expanded) {
        if (!expanded) {
            currentScreen = "MAIN"
        }
    }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        when (currentScreen) {
            "MAIN" -> {
                if (!isInVirtualStorage || (appState.libraryItem == LibraryItem.Gallery && appState.currentPath != null)) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_new)) },
                        leadingIcon = { Icon(Icons.Default.Add, null) },
                        trailingIcon = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                        onClick = { currentScreen = "NEW" }
                    )
                }

                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_sort)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.List, null) },
                    trailingIcon = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                    onClick = { currentScreen = "SORT" }
                )

                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_view)) },
                    leadingIcon = { Icon(Icons.Default.ViewModule, null) },
                    trailingIcon = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                    onClick = { currentScreen = "VIEW" }
                )

                HorizontalDivider()

                if (isInRecycleBin) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_empty_recycle_bin)) },
                        leadingIcon = { Icon(Icons.Default.DeleteForever, null) },
                        onClick = { appState.emptyRecycleBin() }
                    )
                }

                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_refresh)) },
                    leadingIcon = { Icon(Icons.Default.Refresh, null) },
                    onClick = {
                        appState.refresh()
                        onDismiss()
                    },
                    trailingIcon = { MenuShortcutBadge("F5") }
                )

                if (hasClipboardItems && (!isInVirtualStorage || (appState.libraryItem == LibraryItem.Gallery && appState.currentPath != null))) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_paste)) },
                        leadingIcon = { Icon(Icons.Default.ContentPaste, null) },
                        onClick = {
                            appState.paste()
                            onDismiss()
                        },
                        trailingIcon = { CtrlShortcut("V") }
                    )
                }
            }

            "NEW" -> {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.back), color = MaterialTheme.colorScheme.primary) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = MaterialTheme.colorScheme.primary) },
                    onClick = { currentScreen = "MAIN" }
                )
                HorizontalDivider()

                DropdownMenuItem(
                    text = { Text(stringResource(R.string.folder)) },
                    leadingIcon = { Icon(Icons.Default.Folder, null) },
                    onClick = {
                        appState.createNewFolder()
                        onDismiss()
                    }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_text_document)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.InsertDriveFile, null) },
                    onClick = {
                        appState.createNewFile()
                        onDismiss()
                    }
                )
            }

            "SORT" -> {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.back), color = MaterialTheme.colorScheme.primary) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = MaterialTheme.colorScheme.primary) },
                    onClick = { currentScreen = "MAIN" }
                )
                HorizontalDivider()

                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_by_name)) },
                    leadingIcon = { Icon(Icons.Default.TextFormat, null) },
                    trailingIcon = { appState.folderConfigs.SortArrow(FileColumnType.NAME) },
                    onClick = {
                        appState.folderConfigs.toggleSort(FileColumnType.NAME, appState.getCurrentStorageKey()) { appState.refresh() }
                        onDismiss()
                    }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_by_date)) },
                    leadingIcon = { Icon(Icons.Default.DateRange, null) },
                    trailingIcon = { appState.folderConfigs.SortArrow(FileColumnType.DATE) },
                    onClick = {
                        appState.folderConfigs.toggleSort(FileColumnType.DATE, appState.getCurrentStorageKey()) { appState.refresh() }
                        onDismiss()
                    }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_by_type)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.List, null) },
                    trailingIcon = { appState.folderConfigs.SortArrow(FileColumnType.TYPE) },
                    onClick = {
                        appState.folderConfigs.toggleSort(FileColumnType.TYPE, appState.getCurrentStorageKey()) { appState.refresh() }
                        onDismiss()
                    }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_by_size)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.List, null) },
                    trailingIcon = { appState.folderConfigs.SortArrow(FileColumnType.SIZE) },
                    onClick = {
                        appState.folderConfigs.toggleSort(FileColumnType.SIZE, appState.getCurrentStorageKey()) { appState.refresh() }
                        onDismiss()
                    }
                )
                if (isInRecycleBin) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_by_date_deleted)) },
                        leadingIcon = { Icon(Icons.Default.DateRange, null) },
                        trailingIcon = { appState.folderConfigs.SortArrow(FileColumnType.DATE_DELETED) },
                        onClick = {
                            appState.folderConfigs.toggleSort(FileColumnType.DATE_DELETED, appState.getCurrentStorageKey()) { appState.refresh() }
                            onDismiss()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_by_location)) },
                        leadingIcon = { Icon(Icons.Default.LocationOn, null) },
                        trailingIcon = { appState.folderConfigs.SortArrow(FileColumnType.DELETED_FROM) },
                        onClick = {
                            appState.folderConfigs.toggleSort(FileColumnType.DELETED_FROM, appState.getCurrentStorageKey()) { appState.refresh() }
                            onDismiss()
                        }
                    )
                }

                HorizontalDivider()

                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_group)) },
                    leadingIcon = {
                        if (appState.folderConfigs.isGroupingEnabled) {
                            Icon(Icons.Default.Done, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                    onClick = {
                        appState.folderConfigs.toggleGrouping(appState.getCurrentStorageKey()) { appState.refresh() }
                        onDismiss()
                    }
                )

                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_folders_first)) },
                    leadingIcon = {
                        if (appState.folderConfigs.foldersFirst) {
                            Icon(Icons.Default.Done, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                    onClick = {
                        appState.folderConfigs.toggleFoldersFirst(appState.getCurrentStorageKey()) { appState.refresh() }
                        onDismiss()
                    }
                )
            }

            "VIEW" -> {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.back), color = MaterialTheme.colorScheme.primary) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = MaterialTheme.colorScheme.primary) },
                    onClick = { currentScreen = "MAIN" }
                )
                HorizontalDivider()

                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_details)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.ListAlt, null) },
                    trailingIcon = { if (appState.activeViewMode == ViewMode.DETAILS) { Icon(Icons.Default.Done, null) } },
                    onClick = {
                        appState.folderConfigs.updateViewMode(ViewMode.DETAILS, appState.getCurrentStorageKey())
                        onDismiss()
                    }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_grid)) },
                    leadingIcon = { Icon(Icons.Default.ViewModule, null) },
                    trailingIcon = { if (appState.activeViewMode == ViewMode.GRID) { Icon(Icons.Default.Done, null) } },
                    onClick = {
                        appState.folderConfigs.updateViewMode(ViewMode.GRID, appState.getCurrentStorageKey())
                        onDismiss()
                    }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_gallery)) },
                    leadingIcon = { Icon(Icons.Default.PhotoLibrary, null) },
                    trailingIcon = { if (appState.activeViewMode == ViewMode.GALLERY) { Icon(Icons.Default.Done, null) } },
                    onClick = {
                        appState.folderConfigs.updateViewMode(ViewMode.GALLERY, appState.getCurrentStorageKey())
                        onDismiss()
                    }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_content)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.List, null) },
                    trailingIcon = { if (appState.activeViewMode == ViewMode.CONTENT) { Icon(Icons.Default.Done, null) } },
                    onClick = {
                        appState.folderConfigs.updateViewMode(ViewMode.CONTENT, appState.getCurrentStorageKey())
                        onDismiss()
                    }
                )

                if (!SettingsManager.showHiddenFiles.value) {
                    HorizontalDivider()

                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_show_hidden)) },
                        leadingIcon = {
                            if (appState.folderConfigs.showHiddenFiles) {
                                Icon(Icons.Default.Done, null, tint = MaterialTheme.colorScheme.primary)
                            }
                        },
                        onClick = {
                            appState.folderConfigs.toggleShowHiddenFiles(appState.getCurrentStorageKey()) { appState.refresh() }
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}