package com.troikoss.continuum_explorer.ui.editor

import android.os.Environment
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import com.troikoss.continuum_explorer.ui.adaptive.rememberAdaptiveWindowInfo
import com.troikoss.continuum_explorer.ui.editor.pdf.PdfStudioScreen
import com.troikoss.continuum_explorer.utils.toUniversal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Master Editor Container featuring:
 * - Collapsible multi-structure side file tree (defaults open on desktop >=840dp)
 * - >2MB Read-Only Data-Loss Guard (never overwrites truncated files)
 * - Off-main-thread atomic temporary-file save (`file.tmp` -> `renameTo`)
 * - Binary-first routing order so PDFs/Images/Media never open as raw text
 * - Unsaved changes confirmation dialog on file switch or back navigation
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorContainer(
    initialFile: File? = null,
    editorToolId: String? = null,
    appState: com.troikoss.continuum_explorer.utils.FileExplorerState? = null,
    onMenuClick: () -> Unit = {},
    onBackToSuite: () -> Unit = {
        appState?.activeEditorToolId = null
        appState?.activeEditorToolTitle = null
    },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val adaptiveInfo = rememberAdaptiveWindowInfo()

    var activeFile by remember(initialFile) { mutableStateOf(initialFile) }
    var showFileTree by remember(adaptiveInfo.isDesktopLayout) { mutableStateOf(adaptiveInfo.isDesktopLayout) }
    var fileContent by remember { mutableStateOf("") }
    var lastDiskContent by remember { mutableStateOf("") }
    var isTruncatedReadOnly by remember { mutableStateOf(false) }
    var isLoadingFile by remember { mutableStateOf(false) }
    var pendingTargetFile by remember { mutableStateOf<File?>(null) }
    var showUnsavedSwitchDialog by remember { mutableStateOf(false) }

    val hasUnsavedChanges = activeFile != null && !isTruncatedReadOnly && fileContent != lastDiskContent

    val rootDir = remember(activeFile) {
        activeFile?.parentFile ?: Environment.getExternalStorageDirectory()
    }

    val binaryExtensions = remember {
        setOf(
            "pdf", "png", "jpg", "jpeg", "webp", "gif", "bmp", "svg", "ico", "heic", "heif",
            "mp4", "mkv", "webm", "avi", "mov", "mp3", "wav", "ogg", "flac", "m4a", "aac", "opus",
            "zip", "jar", "apk", "tar", "gz", "7z", "rar", "exe", "bin", "so", "class"
        )
    }

    // Load content when active file changes with crash safety and max 2MB size cap
    LaunchedEffect(activeFile) {
        val file = activeFile
        if (file != null && file.exists() && file.isFile) {
            isLoadingFile = true
            isTruncatedReadOnly = false
            try {
                val ext = file.extension.lowercase()
                val length = file.length()

                withContext(Dispatchers.IO) {
                    if (ext in binaryExtensions) {
                        fileContent = ""
                        lastDiskContent = ""
                        isTruncatedReadOnly = false
                    } else if (length > 2 * 1024 * 1024) {
                        file.bufferedReader().use { reader ->
                            val buffer = CharArray(1024 * 1024)
                            val readCount = reader.read(buffer, 0, 1024 * 1024)
                            val loaded = if (readCount > 0) String(buffer, 0, readCount) else ""
                            fileContent = loaded
                            lastDiskContent = loaded
                            isTruncatedReadOnly = true
                        }
                    } else {
                        val loaded = file.readText()
                        fileContent = loaded
                        lastDiskContent = loaded
                        isTruncatedReadOnly = false
                    }
                }
            } catch (e: Exception) {
                Log.w("EditorContainer", "Error reading file ${file.name}: ${e.message}")
                fileContent = "Error reading file content: ${e.message}"
                lastDiskContent = fileContent
                isTruncatedReadOnly = true
            } finally {
                isLoadingFile = false
            }
        } else {
            fileContent = ""
            lastDiskContent = ""
            isTruncatedReadOnly = false
            isLoadingFile = false
        }
    }

    fun saveActiveFile(contentToWrite: String = fileContent, onCompleted: (() -> Unit)? = null) {
        val file = activeFile
        if (isTruncatedReadOnly) {
            Toast.makeText(
                context,
                "Read-only: File exceeds 2MB safety cap. Full save disabled to prevent data loss.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        if (file == null || !file.canWrite()) {
            Toast.makeText(context, "File is read-only or temporary", Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val parent = file.parentFile ?: context.cacheDir
                    val tmpFile = File(parent, ".${file.name}.atomic.tmp")
                    tmpFile.writeText(contentToWrite)
                    if (!tmpFile.renameTo(file)) {
                        tmpFile.copyTo(file, overwrite = true)
                        tmpFile.delete()
                    }
                    com.troikoss.continuum_explorer.data.db.SuiteRecentDatabase.recordFileActivity(
                        context = context,
                        file = file,
                        activityType = com.troikoss.continuum_explorer.data.db.SuiteActivityType.EDITED
                    )
                }
            }
            result.onSuccess {
                fileContent = contentToWrite
                lastDiskContent = contentToWrite
                Toast.makeText(context, "Saved ${file.name}", Toast.LENGTH_SHORT).show()
                onCompleted?.invoke()
            }.onFailure { err ->
                Log.w("EditorContainer", "Atomic save failed for ${file.name}: ${err.message}")
                Toast.makeText(context, "Error saving: ${err.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun requestSwitchOrCloseFile(nextFile: File?) {
        if (hasUnsavedChanges) {
            pendingTargetFile = nextFile
            showUnsavedSwitchDialog = true
        } else {
            activeFile = nextFile
        }
    }

    BackHandler(enabled = activeFile != null) {
        requestSwitchOrCloseFile(null)
    }

    if (showUnsavedSwitchDialog) {
        val currentName = activeFile?.name ?: "Document"
        AlertDialog(
            onDismissRequest = { showUnsavedSwitchDialog = false },
            icon = { Icon(Icons.Default.Save, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Unsaved Changes", fontWeight = FontWeight.Bold) },
            text = { Text("Save your changes to \"$currentName\" before closing?") },
            confirmButton = {
                Button(
                    onClick = {
                        val target = pendingTargetFile
                        showUnsavedSwitchDialog = false
                        saveActiveFile {
                            activeFile = target
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = {
                            val target = pendingTargetFile
                            showUnsavedSwitchDialog = false
                            activeFile = target
                        }
                    ) { Text("Discard") }
                    TextButton(onClick = { showUnsavedSwitchDialog = false }) { Text("Cancel") }
                }
            }
        )
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        // Collapsible Multi-Structure Side File Tree Navigation
        AnimatedVisibility(visible = showFileTree && activeFile != null) {
            FileTreeNavigation(
                rootDirectory = rootDir,
                activeFile = activeFile,
                onFileSelected = { selected ->
                    if (selected.absolutePath != activeFile?.absolutePath) {
                        requestSwitchOrCloseFile(selected)
                    }
                },
                modifier = Modifier.width(220.dp)
            )
        }

        // Main Studio Area
        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            val currentFile = activeFile
            if (currentFile != null && isTruncatedReadOnly) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Read-Only Preview (File > 2 MB): Saving is disabled to protect full file integrity.",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (currentFile == null) {
                com.troikoss.continuum_explorer.ui.components.MiniAppLandingScreen(
                    toolId = editorToolId ?: "text_editor",
                    appState = appState,
                    onBackToSuite = onBackToSuite,
                    onMenuClick = onMenuClick,
                    onOpenFileInStudio = { chosenFile ->
                        val ext = chosenFile.extension.lowercase()
                        if (ext in listOf("jpg", "jpeg", "png", "webp", "bmp") && appState != null) {
                            appState.openInEditMode = true
                            appState.viewingFile = chosenFile.toUniversal()
                        } else {
                            activeFile = chosenFile
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else if (isLoadingFile) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator()
                        Text("Loading Document...", style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else {
                // ACTIVE FILE EDITOR DISPATCH — Binary formats checked FIRST before tool fallbacks
                val ext = currentFile.extension.lowercase()
                when {
                    ext == "pdf" || editorToolId == "pdf_studio" -> {
                        PdfStudioScreen(
                            file = currentFile,
                            onBackClick = { activeFile = null },
                            onMenuClick = onMenuClick,
                            onOpenNewFile = { newPdf -> activeFile = newPdf },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    ext in listOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "svg") -> {
                        if (appState != null) {
                            com.troikoss.continuum_explorer.ui.components.ViewOnlyFileViewer(
                                file = currentFile.toUniversal(),
                                appState = appState,
                                startInEditMode = true,
                                onClose = { activeFile = null },
                                onMenuClick = onMenuClick,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    ext in listOf("mp4", "mkv", "webm", "avi", "mov", "mp3", "wav", "ogg", "flac", "m4a", "aac", "opus") -> {
                        MediaViewer(file = currentFile)
                    }
                    ext in listOf("csv", "tsv") || editorToolId == "csv_editor" -> {
                        CsvEditorView(
                            file = currentFile,
                            content = fileContent,
                            onContentChange = { if (!isTruncatedReadOnly) fileContent = it },
                            onSave = { saveActiveFile() },
                            onMenuClick = { showFileTree = !showFileTree },
                            onBackClick = { requestSwitchOrCloseFile(null) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    ext in listOf(
                        "kt", "kts", "java", "json", "json5", "jsonc", "xml", "html", "htm", "xhtml", "css", "scss", "less", "sass",
                        "js", "jsx", "ts", "tsx", "py", "pyw", "c", "cpp", "cc", "cxx", "h", "hpp", "hxx", "sh", "bash", "zsh", "bat", "cmd",
                        "gradle", "properties", "yaml", "yml", "ini", "conf", "toml", "env", "sql", "php", "rb", "go", "rs", "swift", "m", "mm",
                        "r", "lua", "pl", "dart", "cs", "vb", "fs", "asm", "diff", "patch"
                    ) || editorToolId == "code_studio" -> {
                        CodeEditorView(
                            file = currentFile,
                            content = fileContent,
                            onContentChange = { if (!isTruncatedReadOnly) fileContent = it },
                            onSave = { saveActiveFile() },
                            onMenuClick = { showFileTree = !showFileTree },
                            onBackClick = { requestSwitchOrCloseFile(null) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    else -> {
                        com.troikoss.continuum_explorer.ui.editor.text.MarkorTextEngine(
                            fileName = currentFile.name,
                            initialContent = fileContent,
                            onSaveContent = { newContent ->
                                saveActiveFile(newContent)
                            },
                            fileRef = currentFile,
                            onMenuClick = { showFileTree = !showFileTree },
                            onExitEditor = { requestSwitchOrCloseFile(null) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

