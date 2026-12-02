package com.troikoss.continuum_explorer.ui.components

import android.os.Environment
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.troikoss.continuum_explorer.ui.components.picker.MaterialFilePickerCore
import java.io.File

/**
 * Adaptive Desktop & Mobile File/Folder Picker Dialog powered by MaterialFilePickerCore (Plan C §C3).
 */
@Composable
fun InAppFilePickerDialog(
    title: String = "Select File or Folder",
    selectFolders: Boolean = false,
    initialDirectory: File? = null,
    allowedExtensions: Set<String> = emptySet(),
    allowMultiSelect: Boolean = false,
    onDismiss: () -> Unit,
    onSelected: (File) -> Unit = {},
    onMultipleSelected: ((List<File>) -> Unit)? = null,
    onFilesSelected: ((List<File>) -> Unit)? = null
) {
    val rootStorage = Environment.getExternalStorageDirectory()
    var currentDir by remember {
        mutableStateOf(
            initialDirectory?.takeIf { it.exists() && it.isDirectory } ?: rootStorage
        )
    }
    var highlightedFile by remember { mutableStateOf<File?>(null) }
    val selectedMultiFiles = remember { mutableStateListOf<File>() }
    val multiCallback = onMultipleSelected ?: onFilesSelected

    fun handleItemClick(file: File) {
        if (file.isDirectory) {
            currentDir = file
            highlightedFile = null
        } else if (!selectFolders) {
            if (allowMultiSelect && multiCallback != null) {
                val exists = selectedMultiFiles.any { it.absolutePath == file.absolutePath }
                if (exists) {
                    selectedMultiFiles.removeAll { it.absolutePath == file.absolutePath }
                } else {
                    selectedMultiFiles.add(file)
                }
            } else {
                highlightedFile = file
                onSelected(file)
                multiCallback?.invoke(listOf(file))
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            val isDesktopLayout = maxWidth >= 660.dp

            Surface(
                shape = RoundedCornerShape(if (isDesktopLayout) 16.dp else 18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth(if (isDesktopLayout) 0.90f else 0.95f)
                    .widthIn(max = 980.dp)
                    .fillMaxHeight(if (isDesktopLayout) 0.84f else 0.88f)
            ) {
                MaterialFilePickerCore(
                    title = title,
                    currentDir = currentDir,
                    onDirectoryChange = { dir ->
                        currentDir = dir
                        highlightedFile = null
                    },
                    selectFolders = selectFolders,
                    allowMultiSelect = allowMultiSelect,
                    allowedExtensions = allowedExtensions,
                    selectedFiles = selectedMultiFiles,
                    highlightedFile = highlightedFile,
                    onFileClick = ::handleItemClick,
                    confirmButtonText = when {
                        selectFolders -> "Select \"${currentDir.name.ifBlank { "Root" }}\""
                        allowMultiSelect -> "Add ${selectedMultiFiles.size} File(s)"
                        else -> "Select"
                    },
                    confirmButtonEnabled = when {
                        selectFolders -> true
                        allowMultiSelect -> selectedMultiFiles.isNotEmpty()
                        else -> highlightedFile != null
                    },
                    onConfirmSelection = {
                        when {
                            selectFolders -> {
                                onSelected(currentDir)
                                multiCallback?.invoke(listOf(currentDir))
                            }
                            allowMultiSelect && multiCallback != null -> {
                                multiCallback.invoke(selectedMultiFiles.toList())
                            }
                            highlightedFile != null -> {
                                onSelected(highlightedFile!!)
                                multiCallback?.invoke(listOf(highlightedFile!!))
                            }
                        }
                    },
                    onDismiss = onDismiss
                )
            }
        }
    }
}
