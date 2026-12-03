package com.troikoss.continuum_explorer.ui.components

import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.troikoss.continuum_explorer.managers.FtpBucketManager
import com.troikoss.continuum_explorer.ui.components.picker.MaterialFilePickerCore
import java.io.File

enum class PickerSortBy { NAME, SIZE, DATE }

/**
 * Full-page File & Folder Picker powered by unified MaterialFilePickerCore (Plan C §C3).
 */
@Composable
fun FullPageFilePicker(
    title: String = "Select Files",
    isHtmlMode: Boolean = false,
    onDismiss: () -> Unit,
    onHtmlSelected: ((File) -> Unit)? = null
) {
    val context = LocalContext.current
    val internalStorage = Environment.getExternalStorageDirectory()
    var currentDir by remember { mutableStateOf(internalStorage) }
    val bucketList = FtpBucketManager.bucketItems

    BackHandler {
        val parent = currentDir.parentFile
        if (parent != null && currentDir.absolutePath != internalStorage.absolutePath) {
            currentDir = parent
        } else {
            onDismiss()
        }
    }

    val isRawStorageRoot = currentDir.absolutePath == internalStorage.absolutePath
    val resolvedWebsite = remember(currentDir, isHtmlMode) {
        if (isHtmlMode && !isRawStorageRoot) {
            com.troikoss.continuum_explorer.server.KtorEmbeddedServer.resolveCustomWebsiteEntry(currentDir)
        } else null
    }
    val canHostCurrentDir = !isHtmlMode || !isRawStorageRoot

    MaterialFilePickerCore(
        title = if (isHtmlMode) "Select Website Folder or HTML File" else title,
        currentDir = currentDir,
        onDirectoryChange = { currentDir = it },
        selectFolders = isHtmlMode,
        allowMultiSelect = !isHtmlMode,
        selectedFiles = bucketList,
        onFileClick = { file ->
            if (file.isDirectory) {
                currentDir = file
            } else if (isHtmlMode) {
                onHtmlSelected?.invoke(file)
                onDismiss()
            } else {
                val isSelectedInBucket = bucketList.any { it.absolutePath == file.absolutePath }
                if (isSelectedInBucket) FtpBucketManager.removeItem(context, file)
                else FtpBucketManager.addItem(context, file)
            }
        },
        confirmButtonText = when {
            isHtmlMode -> if (isRawStorageRoot) "Open a Website Folder" else "Host This Folder"
            bucketList.isNotEmpty() -> "Done (${bucketList.size})"
            else -> "Done"
        },
        confirmButtonEnabled = canHostCurrentDir,
        onConfirmSelection = {
            if (isHtmlMode) {
                if (!isRawStorageRoot) {
                    onHtmlSelected?.invoke(currentDir)
                    onDismiss()
                }
            } else {
                onDismiss()
            }
        },
        onDismiss = onDismiss,
        extraSubHeaderContent = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isHtmlMode && bucketList.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Default.Inventory2,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "${bucketList.size} item(s) staged for FTP share",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            TextButton(
                                onClick = { FtpBucketManager.clearBucket(context) },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.height(24.dp)
                            ) {
                                Text(
                                    "Clear All",
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                } else if (isHtmlMode) {
                    val statusLabel = when {
                        isRawStorageRoot -> "Navigate into an unzipped website folder"
                        resolvedWebsite?.entryHtml != null -> {
                            val rel = runCatching {
                                resolvedWebsite.entryHtml.relativeTo(currentDir).path
                            }.getOrDefault(resolvedWebsite.entryHtml.name)
                            "Found $rel"
                        }
                        else -> "No index.html found yet"
                    }
                    val statusBg = when {
                        resolvedWebsite?.entryHtml != null -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                        else -> MaterialTheme.colorScheme.surfaceContainerHighest
                    }
                    val statusFg = when {
                        resolvedWebsite?.entryHtml != null -> MaterialTheme.colorScheme.onPrimaryContainer
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(
                        color = statusBg,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    ) {
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = statusFg,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }

                if (isHtmlMode) {
                    FilledTonalButton(
                        onClick = {
                            if (!isRawStorageRoot) {
                                onHtmlSelected?.invoke(currentDir)
                                onDismiss()
                            }
                        },
                        enabled = !isRawStorageRoot,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Icon(Icons.Default.Public, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Host This Folder", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                } else {
                    val inBucket = bucketList.any { it.absolutePath == currentDir.absolutePath }
                    FilledTonalButton(
                        onClick = {
                            if (inBucket) FtpBucketManager.removeItem(context, currentDir)
                            else FtpBucketManager.addItem(context, currentDir)
                        },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Icon(
                            if (inBucket) Icons.Default.RemoveCircleOutline else Icons.Default.AddCircleOutline,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (inBucket) "Remove Folder" else "+ Stage Folder", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        },
        itemTrailingAction = { file ->
            val isSelectedInBucket = bucketList.any { it.absolutePath == file.absolutePath }
            val isHtmlFile = file.name.endsWith(".html", ignoreCase = true) || file.name.endsWith(".htm", ignoreCase = true)
            if (isHtmlMode && isHtmlFile) {
                FilledTonalButton(
                    onClick = {
                        onHtmlSelected?.invoke(file)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier.height(28.dp)
                ) {
                    Text("Host HTML", style = MaterialTheme.typography.labelSmall)
                }
            } else if (!isHtmlMode) {
                IconButton(
                    onClick = {
                        if (isSelectedInBucket) FtpBucketManager.removeItem(context, file)
                        else FtpBucketManager.addItem(context, file)
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = if (isSelectedInBucket) Icons.Default.CheckCircle else Icons.Default.AddCircleOutline,
                        contentDescription = null,
                        tint = if (isSelectedInBucket) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        },
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    )
}
