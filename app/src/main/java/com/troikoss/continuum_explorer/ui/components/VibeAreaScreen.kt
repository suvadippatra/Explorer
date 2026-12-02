package com.troikoss.continuum_explorer.ui.components

import android.os.Environment
import android.text.format.DateUtils
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.troikoss.continuum_explorer.data.db.SuiteActivityType
import com.troikoss.continuum_explorer.data.db.SuiteRecentDatabase
import com.troikoss.continuum_explorer.data.db.SuiteRecentRecord
import com.troikoss.continuum_explorer.domain.logic.FileOpenPolicyEngine
import com.troikoss.continuum_explorer.managers.FtpBucketManager
import com.troikoss.continuum_explorer.managers.SettingsManager
import com.troikoss.continuum_explorer.model.UniversalFile
import com.troikoss.continuum_explorer.rules.MiniAppRegistry
import com.troikoss.continuum_explorer.rules.MiniAppRuleDescriptor
import com.troikoss.continuum_explorer.server.ServerManager
import com.troikoss.continuum_explorer.server.omnios.OmniOSStateEngine
import com.troikoss.continuum_explorer.ui.components.suite.HoverPreviewPopupHost
import com.troikoss.continuum_explorer.ui.components.suite.SingleRowCommandBar
import com.troikoss.continuum_explorer.ui.components.suite.TonalSearchPill
import com.troikoss.continuum_explorer.ui.components.suite.hoverPreviewTarget
import com.troikoss.continuum_explorer.ui.components.suite.rememberHoverPreviewController
import com.troikoss.continuum_explorer.utils.IconHelper
import com.troikoss.continuum_explorer.utils.open
import com.troikoss.continuum_explorer.utils.openInEdit
import com.troikoss.continuum_explorer.utils.openInFileConverter
import com.troikoss.continuum_explorer.utils.toUniversal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private enum class SuiteSortMode(val label: String) {
    RECENT("Recent"),
    NAME("Name"),
    SIZE("Size")
}

data class EditorTool(
    val id: String,
    val title: String,
    val description: String,
    val badge: String,
    val icon: ImageVector,
    val color: Color
)

/**
 * Ultra-Clean Tonal Flat Material 3 Desktop & Mobile "My Suite" Workspace.
 * - Single 48dp command bar with Resume Last File action
 * - Balanced 5-tile horizontal Studio Bento Dock
 * - Pinned Project Folders & Pinned Files Quick-Access Bar
 * - Rich Content Snippets & Inline Quick-Action Menu (Pin, Rename, Host Live, Remove) on every Recent item
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun VibeAreaScreen(
    appState: com.troikoss.continuum_explorer.utils.FileExplorerState? = null,
    modifier: Modifier = Modifier,
    onMenuClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val hoverController = rememberHoverPreviewController()

    var showCreateFileDialog by remember { mutableStateOf(false) }
    var showOpenFilePicker by remember { mutableStateOf(false) }
    var showTargetDirPicker by remember { mutableStateOf(false) }
    var showPinFolderPicker by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var renameTargetFile by remember { mutableStateOf<File?>(null) }
    var renameInputText by remember { mutableStateOf("") }

    var targetDirectory by remember {
        mutableStateOf(
            File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                "ContinuumSuite"
            ).apply { if (!exists()) mkdirs() }.takeIf { it.exists() }
                ?: Environment.getExternalStorageDirectory()
        )
    }

    var newFileNameInput by remember(targetDirectory) {
        mutableStateOf(SuiteRecentDatabase.generateNextAvailableFileName(targetDirectory, "Note.md"))
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilterId by remember { mutableStateOf("all") }
    var selectedFolderFilterPath by remember { mutableStateOf<String?>(null) }
    var isGridView by remember { mutableStateOf(false) }
    var sortMode by remember { mutableStateOf(SuiteSortMode.RECENT) }
    val isFullScreen by SettingsManager.isFullScreenTabBarHidden
    val isWideSidebarCollapsed by SettingsManager.isWideSidebarCollapsed

    LaunchedEffect(Unit) {
        SuiteRecentDatabase.init(context)
        SuiteRecentDatabase.pruneStaleRecords(context)
        FtpBucketManager.initialize(context)
    }

    val activeMiniApps = remember { MiniAppRegistry.activeMiniApps }

    val allValidRecentPairs = remember(SuiteRecentDatabase.records.toList()) {
        SuiteRecentDatabase.getValidUniversalFiles(context)
    }

    val pinnedFoldersList = remember(SuiteRecentDatabase.pinnedFolders.toList()) {
        SuiteRecentDatabase.getValidPinnedFolders(context)
    }

    val pinnedFilePairs = remember(allValidRecentPairs) {
        allValidRecentPairs.filter { it.first.isPinned }
    }

    val suiteRecentPairs = remember(allValidRecentPairs, searchQuery, selectedFilterId, selectedFolderFilterPath, sortMode) {
        val filtered = allValidRecentPairs.filter { (rec, _) ->
            val matchesFilter = when (selectedFilterId) {
                "all" -> true
                "pinned" -> rec.isPinned
                "text_editor" -> rec.editorToolId == "text_editor" || rec.extension in setOf("md", "markdown", "txt", "org", "adoc")
                "code_studio" -> rec.editorToolId == "code_studio" || rec.extension in setOf("kt", "java", "py", "js", "ts", "html", "css", "json", "xml", "yaml", "sh", "sql")
                "csv_editor" -> rec.editorToolId == "csv_editor" || rec.extension in setOf("csv", "tsv")
                "image_studio" -> rec.editorToolId == "image_studio" || rec.extension in setOf("jpg", "jpeg", "png", "webp", "bmp")
                else -> true
            }
            val matchesFolder = selectedFolderFilterPath == null ||
                rec.absolutePath.startsWith(selectedFolderFilterPath!!)
            val q = searchQuery.trim()
            val matchesQuery = q.isEmpty() ||
                rec.fileName.contains(q, ignoreCase = true) ||
                rec.extension.contains(q, ignoreCase = true) ||
                rec.editorToolName.contains(q, ignoreCase = true)
            matchesFilter && matchesFolder && matchesQuery
        }
        when (sortMode) {
            SuiteSortMode.RECENT -> filtered.sortedWith(
                compareByDescending<Pair<SuiteRecentRecord, UniversalFile>> { it.first.isPinned }
                    .thenByDescending { it.first.timestamp }
            )
            SuiteSortMode.NAME -> filtered.sortedWith(
                compareByDescending<Pair<SuiteRecentRecord, UniversalFile>> { it.first.isPinned }
                    .thenBy { it.first.fileName.lowercase() }
            )
            SuiteSortMode.SIZE -> filtered.sortedWith(
                compareByDescending<Pair<SuiteRecentRecord, UniversalFile>> { it.first.isPinned }
                    .thenByDescending { it.second.length }
            )
        }
    }

    fun openFileDirectlyInEditor(file: File, activityType: SuiteActivityType = SuiteActivityType.EDITED) {
        if (!file.exists() || file.isDirectory) return
        hoverController.dismiss()
        val uFile = file.toUniversal()
        if (!FileOpenPolicyEngine.isEditable(uFile)) {
            appState?.open(uFile)
            return
        }
        SuiteRecentDatabase.recordFileActivity(
            context = context,
            file = file,
            activityType = activityType
        )
        appState?.openInEdit(uFile)
    }

    fun hostFileOrFolderLive(file: File) {
        FtpBucketManager.addItem(context, file)
        if (file.extension.lowercase() in setOf("html", "htm")) {
            SettingsManager.setHttpWebsitePath(context, file.absolutePath)
        }
        ServerManager.startHttpServer(context)
        val ip = ServerManager.state.value.ipAddress
        val port = SettingsManager.httpPort.value
        Toast.makeText(context, "Hosted live at http://$ip:$port", Toast.LENGTH_LONG).show()
    }

    fun handleMiniAppClick(descriptor: MiniAppRuleDescriptor) {
        hoverController.dismiss()
        if (descriptor.id == "file_converter") {
            appState?.openInFileConverter(emptyList())
            return
        }
        if (appState != null) {
            appState.activeEditorToolId = descriptor.id
            appState.activeEditorToolTitle = descriptor.title
        } else {
            showOpenFilePicker = true
        }
    }

    if (showOpenFilePicker) {
        InAppFilePickerDialog(
            title = "Open File",
            selectFolders = false,
            initialDirectory = selectedFolderFilterPath?.let { File(it) }?.takeIf { it.exists() }
                ?: Environment.getExternalStorageDirectory(),
            onDismiss = { showOpenFilePicker = false },
            onSelected = { selectedFile ->
                showOpenFilePicker = false
                openFileDirectlyInEditor(selectedFile, SuiteActivityType.EDITED)
            }
        )
    }

    if (showTargetDirPicker) {
        InAppFilePickerDialog(
            title = "Save Folder",
            selectFolders = true,
            initialDirectory = targetDirectory,
            onDismiss = { showTargetDirPicker = false },
            onSelected = { folder ->
                showTargetDirPicker = false
                if (folder.isDirectory) {
                    targetDirectory = folder
                    newFileNameInput = SuiteRecentDatabase.generateNextAvailableFileName(folder, newFileNameInput)
                }
            }
        )
    }

    if (showPinFolderPicker) {
        InAppFilePickerDialog(
            title = "Pin Project Folder to My Suite",
            selectFolders = true,
            initialDirectory = Environment.getExternalStorageDirectory(),
            onDismiss = { showPinFolderPicker = false },
            onSelected = { folder ->
                showPinFolderPicker = false
                if (folder.isDirectory) {
                    SuiteRecentDatabase.addPinnedFolder(context, folder)
                    selectedFolderFilterPath = folder.absolutePath
                    targetDirectory = folder
                    Toast.makeText(context, "Pinned folder: ${folder.name}", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    renameTargetFile?.let { fileToRename ->
        AlertDialog(
            onDismissRequest = { renameTargetFile = null },
            shape = RoundedCornerShape(22.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Rename File", fontWeight = FontWeight.Bold) },
            text = {
                TextField(
                    value = renameInputText,
                    onValueChange = { renameInputText = it },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val renamed = SuiteRecentDatabase.renameRecordFile(context, fileToRename, renameInputText)
                        if (renamed != null) {
                            Toast.makeText(context, "Renamed to ${renamed.name}", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Could not rename file", Toast.LENGTH_SHORT).show()
                        }
                        renameTargetFile = null
                    },
                    shape = CircleShape
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTargetFile = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showCreateFileDialog) {
        val cleanName = newFileNameInput.trim()
        AlertDialog(
            onDismissRequest = { showCreateFileDialog = false },
            shape = RoundedCornerShape(22.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("New File", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextField(
                        value = newFileNameInput,
                        onValueChange = { newFileNameInput = it },
                        label = { Text("File Name") },
                        placeholder = { Text("Note_1.md") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        listOf(".md", ".txt", ".csv", "todo.txt", ".json", ".py", ".kt", ".html").forEach { presetExt ->
                            val isTodo = presetExt == "todo.txt"
                            val isSelected = if (isTodo) {
                                cleanName.equals("todo.txt", ignoreCase = true)
                            } else {
                                cleanName.endsWith(presetExt, ignoreCase = true)
                            }
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    val candidate = if (isTodo) {
                                        "todo.txt"
                                    } else {
                                        val base = newFileNameInput.substringBeforeLast('.', newFileNameInput).ifBlank { "Note" }
                                        "$base$presetExt"
                                    }
                                    newFileNameInput = SuiteRecentDatabase.generateNextAvailableFileName(targetDirectory, candidate)
                                },
                                label = { Text(presetExt, fontSize = 11.sp, fontFamily = FontFamily.Monospace) }
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showTargetDirPicker = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = targetDirectory.absolutePath,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Folder",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val safeName = SuiteRecentDatabase.generateNextAvailableFileName(
                            targetDirectory,
                            cleanName.ifBlank { "Note.md" }
                        )
                        try {
                            if (!targetDirectory.exists()) targetDirectory.mkdirs()
                            val outFile = File(targetDirectory, safeName)
                            if (!outFile.exists()) {
                                outFile.createNewFile()
                                val ext = outFile.extension.lowercase()
                                val seed = when {
                                    safeName.endsWith("todo.txt", ignoreCase = true) -> "(A) New task +Project\n"
                                    ext == "csv" -> "Column 1,Column 2,Column 3\nItem 1,Value,100\n"
                                    ext == "md" -> "# ${outFile.nameWithoutExtension}\n\n"
                                    ext == "html" -> "<!DOCTYPE html>\n<html>\n<head><title>${outFile.nameWithoutExtension}</title></head>\n<body>\n<h1>Hello</h1>\n</body>\n</html>\n"
                                    else -> ""
                                }
                                if (seed.isNotEmpty()) outFile.writeText(seed)
                            }
                            showCreateFileDialog = false
                            openFileDirectlyInEditor(outFile, SuiteActivityType.CREATED)
                        } catch (e: Exception) {
                            Toast.makeText(context, "Create failed: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = CircleShape
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFileDialog = false }) { Text("Cancel") }
            }
        )
    }

    val uiScale = com.troikoss.continuum_explorer.ui.theme.LocalUiScale.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        val containerWidth = maxWidth
        val isDesktop = containerWidth >= 680.dp
        val isMediumTablet = containerWidth in 460.dp..679.dp
        val isNarrow = containerWidth < 520.dp
        val lastRecentFile = allValidRecentPairs.firstOrNull()?.second?.fileRef

        Column(modifier = Modifier.fillMaxSize()) {
            // Unified 46dp Single-Row Command Bar
            SingleRowCommandBar(
                modifier = Modifier.testTag("suite_home_command_bar"),
                navigationContent = {
                    if (isFullScreen && (isNarrow || isWideSidebarCollapsed)) {
                        IconButton(
                            onClick = onMenuClick,
                            modifier = Modifier
                                .size((36f * uiScale).dp)
                                .testTag("suite_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Menu,
                                contentDescription = "Sidebar",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size((20f * uiScale).dp)
                            )
                        }
                    }
                },
                titleContent = {
                    Text(
                        text = "My Suite",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                },
                centerContent = {
                    if (!isNarrow) {
                        TonalSearchPill(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = "Search recent & pinned files",
                            modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth(),
                            testTagName = "suite_search_input"
                        )
                    }
                },
                actionsContent = {
                    if (lastRecentFile != null && !isNarrow) {
                        FilledTonalButton(
                            onClick = { openFileDirectlyInEditor(lastRecentFile, SuiteActivityType.EDITED) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            modifier = Modifier
                                .height((32f * uiScale).dp)
                                .testTag("suite_resume_last_button"),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size((15f * uiScale).dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Resume ${lastRecentFile.name.take(14)}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                    }

                    if (isNarrow) {
                        IconButton(
                            onClick = {
                                newFileNameInput = SuiteRecentDatabase.generateNextAvailableFileName(targetDirectory, "Note.md")
                                showCreateFileDialog = true
                            },
                            modifier = Modifier
                                .size((36f * uiScale).dp)
                                .testTag("suite_new_file_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "New File",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size((20f * uiScale).dp)
                            )
                        }
                        IconButton(
                            onClick = { showOpenFilePicker = true },
                            modifier = Modifier
                                .size((36f * uiScale).dp)
                                .testTag("suite_open_file_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = "Open File",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size((19f * uiScale).dp)
                            )
                        }
                    } else {
                        FilledTonalButton(
                            onClick = {
                                newFileNameInput = SuiteRecentDatabase.generateNextAvailableFileName(targetDirectory, "Note.md")
                                showCreateFileDialog = true
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height((32f * uiScale).dp)
                                .testTag("suite_new_file_button"),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size((16f * uiScale).dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("New", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        TextButton(
                            onClick = { showOpenFilePicker = true },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height((32f * uiScale).dp)
                                .testTag("suite_open_file_button"),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size((16f * uiScale).dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Open", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier.size((36f * uiScale).dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "More",
                                modifier = Modifier.size((19f * uiScale).dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false },
                            shape = RoundedCornerShape(16.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            DropdownMenuItem(
                                text = { Text("Pin Project Folder") },
                                leadingIcon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showPinFolderPicker = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (isGridView) "Table View" else "Grid View") },
                                leadingIcon = {
                                    Icon(
                                        if (isGridView) Icons.Default.ViewList else Icons.Default.GridView,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    isGridView = !isGridView
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (isFullScreen) "Show Tab Bar" else "Fullscreen") },
                                leadingIcon = {
                                    Icon(
                                        if (isFullScreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    SettingsManager.toggleFullScreenTabBar()
                                }
                            )
                        }
                    }
                }
            )

            // Main Workspace Scroll Surface
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    horizontal = if (isDesktop) 24.dp else 14.dp,
                    vertical = if (isDesktop) 18.dp else 12.dp
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Mobile search pill inside body on narrow windows
                if (isNarrow) {
                    item {
                        TonalSearchPill(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = "Search recent & pinned files",
                            modifier = Modifier.fillMaxWidth(),
                            testTagName = "suite_search_input_mobile"
                        )
                    }
                }

                // Balanced Responsive Studio Bento Dock
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Studios",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        when {
                            isDesktop -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    activeMiniApps.forEach { app ->
                                        TonalStudioTile(
                                            descriptor = app,
                                            onClick = { handleMiniAppClick(app) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                            isMediumTablet -> {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        activeMiniApps.take(3).forEach { app ->
                                            TonalStudioTile(
                                                descriptor = app,
                                                onClick = { handleMiniAppClick(app) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        activeMiniApps.drop(3).forEach { app ->
                                            TonalStudioTile(
                                                descriptor = app,
                                                onClick = { handleMiniAppClick(app) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                            else -> {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    activeMiniApps.chunked(2).forEach { rowApps ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            rowApps.forEach { app ->
                                                TonalStudioTile(
                                                    descriptor = app,
                                                    onClick = { handleMiniAppClick(app) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Pinned Project Folders & Pinned Files Quick-Access Bar
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderSpecial,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Workspaces:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            val allSelected = selectedFolderFilterPath == null
                            Surface(
                                onClick = { selectedFolderFilterPath = null },
                                shape = CircleShape,
                                color = if (allSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Text(
                                    text = "All Folders",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (allSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }

                            pinnedFoldersList.forEach { folder ->
                                val isSelected = selectedFolderFilterPath == folder.absolutePath
                                Surface(
                                    onClick = {
                                        selectedFolderFilterPath = if (isSelected) null else folder.absolutePath
                                        targetDirectory = folder
                                    },
                                    shape = CircleShape,
                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Row(
                                        modifier = Modifier.padding(start = 11.dp, end = 7.dp, top = 5.dp, bottom = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Folder,
                                            contentDescription = null,
                                            tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = folder.name,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                        )
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Unpin folder",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .size(15.dp)
                                                .clip(CircleShape)
                                                .clickable {
                                                    if (selectedFolderFilterPath == folder.absolutePath) {
                                                        selectedFolderFilterPath = null
                                                    }
                                                    SuiteRecentDatabase.removePinnedFolder(context, folder.absolutePath)
                                                }
                                        )
                                    }
                                }
                            }

                            Surface(
                                onClick = { showPinFolderPicker = true },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.testTag("suite_pin_folder_chip")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Pin Folder",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        // Pinned Files Horizontal Pill Cards
                        if (pinnedFilePairs.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                pinnedFilePairs.forEach { (rec, uFile) ->
                                    val fileRef = uFile.fileRef ?: File(rec.absolutePath)
                                    Surface(
                                        onClick = { openFileDirectlyInEditor(fileRef, SuiteActivityType.EDITED) },
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Star,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = rec.fileName,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                maxLines = 1
                                            )
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Unpin file",
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                                                modifier = Modifier
                                                    .size(15.dp)
                                                    .clip(CircleShape)
                                                    .clickable {
                                                        SuiteRecentDatabase.togglePin(context, rec.absolutePath)
                                                    }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Recent Files Section Header + Filter Chips + View Toggle
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = "Recent",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                            val filters = listOf(
                                "all" to "All",
                                "pinned" to "Pinned",
                                "text_editor" to "Markdown",
                                "code_studio" to "Code",
                                "csv_editor" to "Table",
                                "image_studio" to "Photo"
                            )
                            filters.forEach { (id, label) ->
                                val selected = selectedFilterId == id
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier
                                        .height((28f * uiScale).dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable { selectedFilterId = id }
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Surface(
                                onClick = {
                                    val all = SuiteSortMode.entries
                                    sortMode = all[(all.indexOf(sortMode) + 1) % all.size]
                                },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .height((28f * uiScale).dp)
                                    .testTag("suite_sort_toggle")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.SwapVert, contentDescription = "Sort", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                                    Text(sortMode.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }

                            IconButton(
                                onClick = { isGridView = !isGridView },
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("suite_recent_view_toggle")
                            ) {
                                Icon(
                                    imageVector = if (isGridView) Icons.Default.ViewList else Icons.Default.GridView,
                                    contentDescription = if (isGridView) "Table View" else "Grid View",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // Recent Files Content (Empty / Grid / Dense Desktop Table)
                if (suiteRecentPairs.isEmpty()) {
                    item {
                        val hasActiveFilter = searchQuery.isNotBlank() || selectedFolderFilterPath != null || selectedFilterId != "all"
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 22.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (hasActiveFilter) "No matching files" else "No recent files yet",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (hasActiveFilter) {
                                        OutlinedButton(
                                            onClick = {
                                                searchQuery = ""
                                                selectedFilterId = "all"
                                                selectedFolderFilterPath = null
                                            },
                                            shape = RoundedCornerShape(999.dp),
                                            modifier = Modifier.testTag("suite_reset_filters_button")
                                        ) {
                                            Text("Reset")
                                        }
                                    }
                                    FilledTonalButton(
                                        onClick = { showCreateFileDialog = true },
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("New File")
                                    }
                                }
                            }
                        }
                    }
                } else if (isGridView) {
                    val cols = if (containerWidth >= 960.dp) 4 else if (containerWidth >= 620.dp) 3 else 2
                    val rows = suiteRecentPairs.chunked(cols)
                    itemsIndexed(rows) { _, rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowItems.forEach { (rec, uFile) ->
                                val fileRef = uFile.fileRef ?: File(rec.absolutePath)
                                SuiteRecentGridTile(
                                    record = rec,
                                    uFile = uFile,
                                    fileRef = fileRef,
                                    hoverController = hoverController,
                                    onClick = { openFileDirectlyInEditor(fileRef, SuiteActivityType.EDITED) },
                                    onTogglePin = { SuiteRecentDatabase.togglePin(context, rec.absolutePath) },
                                    onRename = {
                                        renameInputText = fileRef.name
                                        renameTargetFile = fileRef
                                    },
                                    onDuplicate = {
                                        val copy = SuiteRecentDatabase.duplicateRecordFile(context, fileRef)
                                        if (copy != null) Toast.makeText(context, "Duplicated: ${copy.name}", Toast.LENGTH_SHORT).show()
                                    },
                                    onCastOmniOS = {
                                        OmniOSStateEngine.castFileFromHostExplorer(fileRef)
                                        Toast.makeText(context, "Cast to OmniOS: ${fileRef.name}", Toast.LENGTH_SHORT).show()
                                    },
                                    onHostLive = { hostFileOrFolderLive(fileRef) },
                                    onRemove = { SuiteRecentDatabase.removeRecord(context, rec.absolutePath) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(cols - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    // Dense Tonal Table Header on Desktop
                    if (isDesktop) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Name",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(0.44f)
                                )
                                Text(
                                    text = "Studio",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(0.22f)
                                )
                                Text(
                                    text = "Size",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(0.13f)
                                )
                                Text(
                                    text = "Modified",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(0.15f)
                                )
                                Spacer(modifier = Modifier.width(34.dp))
                            }
                        }
                    }

                    itemsIndexed(
                        items = suiteRecentPairs,
                        key = { _, pair -> pair.first.absolutePath }
                    ) { index, (rec, uFile) ->
                        val fileRef = uFile.fileRef ?: File(rec.absolutePath)
                        SuiteRecentTableRow(
                            record = rec,
                            uFile = uFile,
                            fileRef = fileRef,
                            isDesktop = isDesktop,
                            isAlternate = index % 2 == 1,
                            hoverController = hoverController,
                            onClick = { openFileDirectlyInEditor(fileRef, SuiteActivityType.EDITED) },
                            onTogglePin = { SuiteRecentDatabase.togglePin(context, rec.absolutePath) },
                            onRename = {
                                renameInputText = fileRef.name
                                renameTargetFile = fileRef
                            },
                            onDuplicate = {
                                val copy = SuiteRecentDatabase.duplicateRecordFile(context, fileRef)
                                if (copy != null) Toast.makeText(context, "Duplicated: ${copy.name}", Toast.LENGTH_SHORT).show()
                            },
                            onCastOmniOS = {
                                OmniOSStateEngine.castFileFromHostExplorer(fileRef)
                                Toast.makeText(context, "Cast to OmniOS: ${fileRef.name}", Toast.LENGTH_SHORT).show()
                            },
                            onHostLive = { hostFileOrFolderLive(fileRef) },
                            onRemove = { SuiteRecentDatabase.removeRecord(context, rec.absolutePath) }
                        )
                    }
                }
            }
        }

        // 2-Second Hover Preview Overlay
        HoverPreviewPopupHost(controller = hoverController)
    }
}

@Composable
private fun TonalStudioTile(
    descriptor: MiniAppRuleDescriptor,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .height(92.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("studio_tile_${descriptor.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.Start
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = descriptor.accentColor.copy(alpha = 0.14f),
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = descriptor.icon,
                        contentDescription = descriptor.title,
                        tint = descriptor.accentColor,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            Text(
                text = descriptor.title,
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.5.sp),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SuiteRecentTableRow(
    record: SuiteRecentRecord,
    uFile: UniversalFile,
    fileRef: File,
    isDesktop: Boolean,
    isAlternate: Boolean,
    hoverController: com.troikoss.continuum_explorer.ui.components.suite.HoverPreviewController,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onCastOmniOS: () -> Unit,
    onHostLive: () -> Unit,
    onRemove: () -> Unit
) {
    val context = LocalContext.current
    var rowBounds by remember { mutableStateOf<Rect?>(null) }
    var showRowMenu by remember { mutableStateOf(false) }

    val rowBg = if (isAlternate) MaterialTheme.colorScheme.surfaceContainerLow
    else MaterialTheme.colorScheme.surface

    val modifiedText = remember(record.timestamp) {
        DateUtils.getRelativeTimeSpanString(
            record.timestamp,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS
        ).toString()
    }
    val sizeText = remember(fileRef.length()) {
        Formatter.formatFileSize(context, fileRef.length())
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = rowBg,
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { rowBounds = it.boundsInRoot() }
            .hoverPreviewTarget(fileRef, hoverController)
            .clip(RoundedCornerShape(10.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = { hoverController.showImmediately(fileRef, rowBounds) }
            )
            .testTag("suite_recent_row_${record.fileName}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 46.dp)
                .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isDesktop) {
                Row(
                    modifier = Modifier.weight(0.44f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(modifier = Modifier.size(22.dp)) {
                        IconHelper.FileThumbnail(file = uFile, modifier = Modifier.fillMaxSize())
                    }
                    if (record.isPinned) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = "Pinned",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = record.fileName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(modifier = Modifier.weight(0.22f)) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = record.editorToolName,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }

                Text(
                    text = sizeText,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.weight(0.13f)
                )

                Text(
                    text = modifiedText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(0.15f)
                )
            } else {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(modifier = Modifier.size(28.dp)) {
                        IconHelper.FileThumbnail(file = uFile, modifier = Modifier.fillMaxSize())
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (record.isPinned) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = "Pinned",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                            Text(
                                text = record.fileName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "${record.editorToolName} • $sizeText • $modifiedText",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Inline Quick-Action Menu
            Box {
                IconButton(
                    onClick = { showRowMenu = true },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "File Actions",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                SuiteRecentItemDropdownMenu(
                    expanded = showRowMenu,
                    isPinned = record.isPinned,
                    onDismiss = { showRowMenu = false },
                    onTogglePin = {
                        showRowMenu = false
                        onTogglePin()
                    },
                    onRename = {
                        showRowMenu = false
                        onRename()
                    },
                    onDuplicate = {
                        showRowMenu = false
                        onDuplicate()
                    },
                    onCastOmniOS = {
                        showRowMenu = false
                        onCastOmniOS()
                    },
                    onHostLive = {
                        showRowMenu = false
                        onHostLive()
                    },
                    onRemove = {
                        showRowMenu = false
                        onRemove()
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SuiteRecentGridTile(
    record: SuiteRecentRecord,
    uFile: UniversalFile,
    fileRef: File,
    hoverController: com.troikoss.continuum_explorer.ui.components.suite.HoverPreviewController,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onCastOmniOS: () -> Unit,
    onHostLive: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var tileBounds by remember { mutableStateOf<Rect?>(null) }
    var showTileMenu by remember { mutableStateOf(false) }
    val isImage = record.extension in setOf("jpg", "jpeg", "png", "webp", "bmp")
    val snippet by produceState(initialValue = "", key1 = fileRef.absolutePath, key2 = fileRef.lastModified()) {
        value = withContext(Dispatchers.IO) {
            SuiteRecentDatabase.readContentPreviewSnippet(fileRef)
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .onGloballyPositioned { tileBounds = it.boundsInRoot() }
            .hoverPreviewTarget(fileRef, hoverController)
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = { hoverController.showImmediately(fileRef, tileBounds) }
            )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(86.dp)
            ) {
                if (!isImage && snippet.isNotBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(9.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = snippet,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 13.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Box(contentAlignment = Alignment.Center) {
                        Box(modifier = Modifier.size(46.dp)) {
                            IconHelper.FileThumbnail(file = uFile, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (record.isPinned) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = "Pinned",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Text(
                        text = record.fileName,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box {
                    IconButton(
                        onClick = { showTileMenu = true },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "File Actions",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    SuiteRecentItemDropdownMenu(
                        expanded = showTileMenu,
                        isPinned = record.isPinned,
                        onDismiss = { showTileMenu = false },
                        onTogglePin = {
                            showTileMenu = false
                            onTogglePin()
                        },
                        onRename = {
                            showTileMenu = false
                            onRename()
                        },
                        onDuplicate = {
                            showTileMenu = false
                            onDuplicate()
                        },
                        onCastOmniOS = {
                            showTileMenu = false
                            onCastOmniOS()
                        },
                        onHostLive = {
                            showTileMenu = false
                            onHostLive()
                        },
                        onRemove = {
                            showTileMenu = false
                            onRemove()
                        }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isImage && snippet.isNotBlank()) snippet else ".${record.extension.uppercase()}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = Formatter.formatFileSize(context, fileRef.length()),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SuiteRecentItemDropdownMenu(
    expanded: Boolean,
    isPinned: Boolean,
    onDismiss: () -> Unit,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onCastOmniOS: () -> Unit,
    onHostLive: () -> Unit,
    onRemove: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        DropdownMenuItem(
            text = { Text(if (isPinned) "Unpin from Top" else "Pin to Top") },
            leadingIcon = {
                Icon(
                    imageVector = if (isPinned) Icons.Default.StarOutline else Icons.Default.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            onClick = onTogglePin
        )
        DropdownMenuItem(
            text = { Text("Rename") },
            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
            onClick = onRename
        )
        DropdownMenuItem(
            text = { Text("Duplicate") },
            leadingIcon = { Icon(Icons.Default.FileCopy, contentDescription = null) },
            onClick = onDuplicate
        )
        DropdownMenuItem(
            text = { Text("Cast to OmniOS") },
            leadingIcon = { Icon(Icons.Default.Cast, contentDescription = null) },
            onClick = onCastOmniOS
        )
        DropdownMenuItem(
            text = { Text("Host via Web Portal") },
            leadingIcon = { Icon(Icons.Default.Language, contentDescription = null) },
            onClick = onHostLive
        )
        DropdownMenuItem(
            text = { Text("Remove from Recent", color = MaterialTheme.colorScheme.error) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            onClick = onRemove
        )
    }
}
