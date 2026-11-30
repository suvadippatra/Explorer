package com.troikoss.continuum_explorer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.troikoss.continuum_explorer.R
import com.troikoss.continuum_explorer.model.UniversalFile
import com.troikoss.continuum_explorer.utils.FileExplorerState
import com.troikoss.continuum_explorer.utils.IconHelper
import com.troikoss.continuum_explorer.utils.IconHelper.FileThumbnail
import com.troikoss.continuum_explorer.utils.IconHelper.FolderPreview
import com.troikoss.continuum_explorer.utils.getFileType
import com.troikoss.continuum_explorer.utils.getImageResolution
import com.troikoss.continuum_explorer.utils.getMediaDuration
import com.troikoss.continuum_explorer.utils.getVideoResolution
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun rememberMediaMetadata(
    file: UniversalFile,
    fileType: String?,
    context: android.content.Context
): Pair<String?, String?> {
    var resolution by remember { mutableStateOf<String?>(null) }
    var duration by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(file) {
        resolution = null
        duration = null
        withContext(Dispatchers.IO) {
            if (fileType == "Video" || fileType == "Audio") {
                duration = getMediaDuration(context, file)
            }
            when (fileType) {
                "Video" -> resolution = getVideoResolution(context, file)
                "Image" -> resolution = getImageResolution(context, file)
            }
        }
    }

    return Pair(resolution, duration)
}

@Composable
fun DetailsPane(
    appState: FileExplorerState,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val selectedItems = appState.selectionManager.selectedItems
    val selectionCount = selectedItems.size
    val totalFiles = appState.files.size
    val currentPath = appState.currentUniversalPath

    val fileType = if (selectionCount >= 1) getFileType(selectedItems.first(), context) else null

    val detailsShape = RoundedCornerShape(16.dp)

    Surface(
        shape = detailsShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
                    .aspectRatio(1.0F)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                contentAlignment = Alignment.Center
            ) {
                if (currentPath != null) {
                    val file = if (selectedItems.isEmpty()) currentPath else selectedItems.first()
                    IconHelper.ItemIcon(
                        file = file,
                        contentSize = 100.dp,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = stringResource(R.string.msg_invalid_path),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val infoLabel = when {
                selectionCount == 1 -> selectedItems.first().name
                selectionCount > 1 -> stringResource(R.string.prop_selected_count, selectionCount)
                else -> if (totalFiles == 1) stringResource(R.string.details_item_count_singular)
                        else stringResource(R.string.details_item_count_plural, totalFiles)
            }

            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = infoLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (selectionCount == 1) {
                    val file = selectedItems.first()
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = getFileType(file, context),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }

                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.details_date_modified, appState.formatDate(file.lastModified)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val meta = appState.recycleBinMetadata[file.name]
                            if (meta?.deletedAt != null) {
                                Text(
                                    text = stringResource(R.string.details_date_deleted, appState.formatDate(meta.deletedAt)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (meta?.deletedFrom != null) {
                                Text(
                                    text = stringResource(R.string.details_deleted_from, meta.deletedFrom),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!file.isDirectory) {
                                Text(
                                    text = stringResource(R.string.details_size, appState.formatSize(file.length)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            } else {
                                val childCount = remember(file) { file.fileRef?.listFiles()?.size }
                                if (childCount != null) {
                                    Text(
                                        text = if (childCount == 1) stringResource(R.string.details_item_count_singular)
                                               else stringResource(R.string.details_item_count_plural, childCount),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            val (resolution, duration) = rememberMediaMetadata(file, fileType, context)

                            if (resolution != null) {
                                Text(
                                    text = stringResource(R.string.details_resolution, resolution),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (duration != null) {
                                Text(
                                    text = stringResource(R.string.details_duration, duration),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DetailsBar(
    appState: FileExplorerState
) {
    val context = LocalContext.current
    val selectedItems = appState.selectionManager.selectedItems
    val currentPath = appState.currentUniversalPath
    val selectionCount = selectedItems.size
    val totalFiles = appState.files.size

    val fileType = if (selectionCount >= 1) getFileType(selectedItems.first(), context) else null

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(80.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .height(80.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(max = 180.dp)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                if (currentPath != null) {
                    val file = if (selectedItems.isEmpty()) currentPath else selectedItems.first()
                    Box {
                        FileThumbnail(
                            file = file,
                            modifier = Modifier.padding(8.dp),
                            iconSize = 50.dp
                        )
                        FolderPreview(
                            folder = file,
                            thumbSize = 25.dp,
                            modifier = Modifier.align(Alignment.BottomEnd)
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.msg_invalid_path),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            val infoLabel = when {
                selectionCount == 1 -> selectedItems.first().name
                selectionCount > 1 -> stringResource(R.string.prop_selected_count, selectionCount)
                else -> if (totalFiles == 1) stringResource(R.string.details_item_count_singular)
                        else stringResource(R.string.details_item_count_plural, totalFiles)
            }

            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(max = 250.dp)
                    .padding(12.dp)
            ) {
                Text(
                    text = infoLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (selectionCount == 1) {
                    Text(
                        text = getFileType(selectedItems.first(), context),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (selectionCount == 1) {
                val file = selectedItems.first()

                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.details_date_modified, appState.formatDate(file.lastModified)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    val meta = appState.recycleBinMetadata[file.name]
                    if (meta?.deletedAt != null) {
                        Text(
                            text = stringResource(R.string.details_date_deleted, appState.formatDate(meta.deletedAt)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (meta?.deletedFrom != null) {
                        Text(
                            text = stringResource(R.string.details_deleted_from, meta.deletedFrom),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (!file.isDirectory) {
                        Text(
                            text = stringResource(R.string.details_size, appState.formatSize(file.length)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        val childCount = remember(file) { file.fileRef?.listFiles()?.size }
                        if (childCount != null) {
                            Text(
                                text = if (childCount == 1) stringResource(R.string.details_item_count_singular)
                                       else stringResource(R.string.details_item_count_plural, childCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(12.dp)
                ) {
                    val (resolution, duration) = rememberMediaMetadata(file, fileType, context)

                    if (resolution != null) {
                        Text(
                            text = stringResource(R.string.details_resolution, resolution),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (duration != null) {
                        Text(
                            text = stringResource(R.string.details_duration, duration),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}