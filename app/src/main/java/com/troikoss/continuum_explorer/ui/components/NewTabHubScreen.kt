package com.troikoss.continuum_explorer.ui.components

import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.troikoss.continuum_explorer.data.db.SuiteRecentDatabase
import com.troikoss.continuum_explorer.managers.RecentFilesManager
import com.troikoss.continuum_explorer.managers.SearchManager
import com.troikoss.continuum_explorer.managers.SettingsManager
import com.troikoss.continuum_explorer.model.LibraryItem
import com.troikoss.continuum_explorer.model.ScreenSize
import com.troikoss.continuum_explorer.model.UniversalFile
import com.troikoss.continuum_explorer.providers.LocalProvider
import com.troikoss.continuum_explorer.rules.MiniAppRegistry
import com.troikoss.continuum_explorer.server.ServerManager
import com.troikoss.continuum_explorer.utils.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

private data class HubPinTool(
    val id: String,
    val title: String,
    val badge: String,
    val category: String, // "suite" or "hosting"
    val icon: ImageVector,
    val accentColor: Color,
    val hostingTabIndex: Int? = null,
    val editorToolId: String? = null,
    val isLive: Boolean = false
)

private enum class HubSearchFilter(val id: String, val label: String, val queryToken: String, val icon: ImageVector) {
    ALL("all", "All Files", "", Icons.Default.Search),
    FOLDERS("folder", "Folders", "kind:folder", Icons.Default.Folder),
    IMAGES("image", "Images", "kind:image", Icons.Default.Image),
    VIDEOS("video", "Videos", "kind:video", Icons.Default.Movie),
    AUDIO("audio", "Audio", "kind:audio", Icons.Default.MusicNote),
    DOCS("document", "Documents", "kind:document", Icons.Default.Description),
    ARCHIVES("archive", "Archives", "kind:archive", Icons.Default.FolderZip),
    APKS("apk", "APKs", "*.apk", Icons.Default.Android),
    LARGE("large", "> 50 MB", "size:50m", Icons.Default.Storage),
    TODAY("today", "Today", "date:today", Icons.Default.Schedule)
}

private const val PREFS_NEW_TAB_HUB = "continuum_new_tab_hub_prefs"
private const val KEY_PINNED_TOOL_IDS = "pinned_tool_ids"

private val DEFAULT_PINNED_IDS = setOf(
    "suite_file_converter",
    "suite_text_editor",
    "suite_code_studio",
    "suite_csv_editor",
    "suite_image_studio",
    "suite_pdf_studio",
    "host_omnios",
    "host_web",
    "host_ftp",
    "host_syncplay",
    "host_screenshare"
)

@Composable
fun NewTabHubScreen(
    appState: FileExplorerState,
    onMenuClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val searchFocusRequester = remember { FocusRequester() }
    val serverState by ServerManager.state.collectAsState()

    val prefs = remember(context) {
        context.getSharedPreferences(PREFS_NEW_TAB_HUB, Context.MODE_PRIVATE)
    }

    var pinnedIds by remember {
        mutableStateOf(
            prefs.getStringSet(KEY_PINNED_TOOL_IDS, DEFAULT_PINNED_IDS)?.toSet() ?: DEFAULT_PINNED_IDS
        )
    }
    var isEditingPins by remember { mutableStateOf(false) }

    fun togglePin(toolId: String) {
        val next = if (toolId in pinnedIds) pinnedIds - toolId else pinnedIds + toolId
        pinnedIds = next
        prefs.edit().putStringSet(KEY_PINNED_TOOL_IDS, next).apply()
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(HubSearchFilter.ALL) }
    var isSearching by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<UniversalFile>>(emptyList()) }

    var recentFiles by remember { mutableStateOf<List<UniversalFile>>(emptyList()) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            SuiteRecentDatabase.init(context)
            val suiteFiles = SuiteRecentDatabase.getValidUniversalFiles(context).map { it.second }
            val mediaRecent = RecentFilesManager.getRecentFiles(context)
            val merged = (suiteFiles + mediaRecent)
                .distinctBy { it.absolutePath }
                .take(24)
            withContext(Dispatchers.Main) {
                recentFiles = merged
            }
        }
    }

    // Live Universal File Manager Search across storage when typing or selecting a filter chip
    LaunchedEffect(searchQuery, selectedFilter) {
        val trimmed = searchQuery.trim()
        if (trimmed.isEmpty() && selectedFilter == HubSearchFilter.ALL) {
            searchResults = emptyList()
            isSearching = false
            return@LaunchedEffect
        }
        delay(180)
        isSearching = true
        val results = withContext(Dispatchers.IO) {
            val rootDir = Environment.getExternalStorageDirectory()
            when (selectedFilter) {
                HubSearchFilter.LARGE -> {
                    RecentFilesManager.getRecentFiles(context, forceRefresh = false)
                        .filter { it.length >= 50L * 1024L * 1024L && (trimmed.isEmpty() || it.name.contains(trimmed, ignoreCase = true)) }
                }
                HubSearchFilter.TODAY -> {
                    val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
                    RecentFilesManager.getRecentFiles(context, forceRefresh = false)
                        .filter { it.lastModified >= cutoff && (trimmed.isEmpty() || it.name.contains(trimmed, ignoreCase = true)) }
                }
                else -> {
                    val effectiveQuery = buildString {
                        if (selectedFilter.queryToken.isNotEmpty()) {
                            append(selectedFilter.queryToken)
                            if (trimmed.isNotEmpty()) append(" ")
                        }
                        append(trimmed)
                    }.trim()
                    if (effectiveQuery.isEmpty()) {
                        emptyList()
                    } else {
                        SearchManager.search(
                            context = context,
                            query = effectiveQuery,
                            currentPath = rootDir,
                            currentSafUri = null,
                            currentNetworkProvider = null,
                            currentNetworkId = null,
                            searchSubfolders = true,
                            archiveCache = null,
                            currentArchivePath = ""
                        ).take(60)
                    }
                }
            }
        }
        searchResults = results
        isSearching = false
    }

    val allAvailableTools = remember(
        serverState.http.isRunning,
        serverState.ftp.isRunning,
        serverState.casting.isRunning
    ) {
        val suiteTools = MiniAppRegistry.activeMiniApps.map { app ->
            HubPinTool(
                id = "suite_${app.id}",
                title = app.title,
                badge = app.badge,
                category = "suite",
                icon = app.icon,
                accentColor = app.accentColor,
                editorToolId = app.id
            )
        }
        val hostingTools = listOf(
            HubPinTool(
                id = "host_omnios",
                title = "OmniOS Desktop",
                badge = "Cast",
                category = "hosting",
                icon = Icons.Default.DesktopWindows,
                accentColor = Color(0xFF0EA5E9),
                hostingTabIndex = 4,
                isLive = serverState.casting.isRunning
            ),
            HubPinTool(
                id = "host_web",
                title = "Web Portal",
                badge = "HTTP",
                category = "hosting",
                icon = Icons.Default.Language,
                accentColor = Color(0xFF2563EB),
                hostingTabIndex = 0,
                isLive = serverState.http.isRunning
            ),
            HubPinTool(
                id = "host_ftp",
                title = "FTP Server",
                badge = "FTP",
                category = "hosting",
                icon = Icons.Default.Dns,
                accentColor = Color(0xFF059669),
                hostingTabIndex = 1,
                isLive = serverState.ftp.isRunning
            ),
            HubPinTool(
                id = "host_syncplay",
                title = "SyncPlay Room",
                badge = "Media",
                category = "hosting",
                icon = Icons.Default.PlayCircle,
                accentColor = Color(0xFF7C3AED),
                hostingTabIndex = 2,
                isLive = serverState.http.isRunning
            ),
            HubPinTool(
                id = "host_screenshare",
                title = "Screen Share",
                badge = "Live",
                category = "hosting",
                icon = Icons.Default.ScreenShare,
                accentColor = Color(0xFFE11D48),
                hostingTabIndex = 3,
                isLive = serverState.http.isRunning
            )
        )
        suiteTools + hostingTools
    }

    val visibleTools = remember(allAvailableTools, pinnedIds, isEditingPins) {
        if (isEditingPins) {
            allAvailableTools
        } else {
            allAvailableTools.filter { it.id in pinnedIds }
        }
    }

    val storageSummary = remember {
        try {
            val root = Environment.getExternalStorageDirectory()
            val stat = StatFs(root.absolutePath)
            val total = stat.totalBytes
            val free = stat.availableBytes
            val usedPct = if (total > 0) (((total - free).toDouble() / total.toDouble()) * 100).toInt() else 0
            "${Formatter.formatShortFileSize(context, free)} free ($usedPct% used)"
        } catch (_: Exception) {
            "/storage/emulated/0"
        }
    }

    fun executeOmniboxGo() {
        val raw = searchQuery.trim()
        if (raw.isEmpty()) return
        val resolvedPath = when {
            raw == "0" || raw.equals("internal", ignoreCase = true) -> "/storage/emulated/0"
            raw.startsWith("0/") -> "/storage/emulated/0/" + raw.removePrefix("0/")
            raw.startsWith("/storage/") || raw.startsWith("/sdcard") -> raw
            else -> null
        }
        if (resolvedPath != null) {
            val f = File(resolvedPath)
            if (f.exists() && f.isDirectory) {
                focusManager.clearFocus()
                appState.navigateTo(f, null)
                return
            }
        }
        // Otherwise jump into Internal Storage with full search executed
        focusManager.clearFocus()
        appState.isNewTabHub = false
        appState.performSearch(raw, true)
    }

    fun launchTool(tool: HubPinTool) {
        if (isEditingPins) {
            togglePin(tool.id)
            return
        }
        appState.isNewTabHub = false
        if (tool.category == "suite" && tool.editorToolId != null) {
            if (tool.editorToolId == "file_converter") {
                appState.libraryItem = LibraryItem.VibeArea
                appState.activeEditorToolId = "file_converter"
                appState.activeEditorToolTitle = "File Converter"
            } else {
                appState.libraryItem = LibraryItem.VibeArea
                appState.activeEditorToolId = tool.editorToolId
                appState.activeEditorToolTitle = tool.title
            }
        } else if (tool.category == "hosting" && tool.hostingTabIndex != null) {
            appState.requestedHostingSubTab = tool.hostingTabIndex
            appState.navigateTo(null, null, libraryItem = LibraryItem.FtpServer)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        val isWide = maxWidth >= 700.dp
        val isMedium = maxWidth >= 480.dp
        val gridCols = when {
            maxWidth >= 960.dp -> 5
            maxWidth >= 680.dp -> 4
            maxWidth >= 460.dp -> 3
            else -> 2
        }

        Column(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    horizontal = if (isWide) 32.dp else 16.dp,
                    vertical = if (isWide) 20.dp else 12.dp
                ),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 1. Chrome-Style Universal File Manager Omnibox + Quick Filter Chips
                item {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("new_tab_hub_omnibox"),
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            tonalElevation = 2.dp
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Search",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 15.sp
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { executeOmniboxGo() }),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .focusRequester(searchFocusRequester),
                                    decorationBox = { innerTextField ->
                                        Box(
                                            modifier = Modifier.fillMaxWidth(),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            if (searchQuery.isEmpty()) {
                                                Text(
                                                    text = "Search files, folders, *.ext, kind:image, or jump to /path...",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            innerTextField()
                                        }
                                    }
                                )
                                if (searchQuery.isNotEmpty() || selectedFilter != HubSearchFilter.ALL) {
                                    IconButton(
                                        onClick = {
                                            searchQuery = ""
                                            selectedFilter = HubSearchFilter.ALL
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Clear search",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                if (searchQuery.isNotEmpty()) {
                                    FilledIconButton(
                                        onClick = { executeOmniboxGo() },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                            contentDescription = "Open in Explorer",
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Filter Chips Row (All possible file manager search filters)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HubSearchFilter.entries.forEach { filter ->
                                val selected = selectedFilter == filter
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        selectedFilter = if (selected && filter != HubSearchFilter.ALL) {
                                            HubSearchFilter.ALL
                                        } else {
                                            filter
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = filter.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = filter.icon,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    shape = RoundedCornerShape(999.dp)
                                )
                            }
                        }
                    }
                }

                // Live Search Results Panel when user types or selects a filter chip
                if (searchQuery.trim().isNotEmpty() || selectedFilter != HubSearchFilter.ALL) {
                    item {
                        Surface(
                            modifier = Modifier
                                .widthIn(max = 880.dp)
                                .fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isSearching) "Searching..." else "${searchResults.size} matching items",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (searchQuery.trim().isNotEmpty()) {
                                        TextButton(onClick = { executeOmniboxGo() }) {
                                            Text("Full Search in Explorer")
                                        }
                                    }
                                }

                                if (isSearching) {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                } else if (searchResults.isEmpty()) {
                                    Text(
                                        text = "No matching files found.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 12.dp)
                                    )
                                } else {
                                    searchResults.take(15).forEach { item ->
                                        Surface(
                                            onClick = {
                                                if (item.isDirectory && item.fileRef != null) {
                                                    appState.navigateTo(item.fileRef, null)
                                                } else {
                                                    appState.isNewTabHub = false
                                                    appState.open(item)
                                                }
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainer
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (item.isDirectory) Icons.Default.Folder else Icons.Default.InsertDriveFile,
                                                    contentDescription = null,
                                                    tint = if (item.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = item.name,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = item.parentId ?: item.absolutePath,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontFamily = FontFamily.Monospace,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                if (!item.isDirectory) {
                                                    Text(
                                                        text = Formatter.formatShortFileSize(context, item.length),
                                                        style = MaterialTheme.typography.labelSmall,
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
                }

                // 2. Quick Locations Strip (1-tap transition to Internal Storage, Downloads, Gallery, Recycle Bin)
                item {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 880.dp)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Locations",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            QuickLocationPill(
                                title = "Internal Storage",
                                badge = storageSummary,
                                icon = Icons.Default.PhoneAndroid,
                                accent = MaterialTheme.colorScheme.primary,
                                onClick = {
                                    appState.navigateTo(Environment.getExternalStorageDirectory(), null)
                                }
                            )
                            QuickLocationPill(
                                title = "Downloads",
                                badge = "Folder",
                                icon = Icons.Default.Download,
                                accent = Color(0xFF0EA5E9),
                                onClick = {
                                    val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                                    appState.navigateTo(dl, null)
                                }
                            )
                            QuickLocationPill(
                                title = "Gallery",
                                badge = "Media",
                                icon = Icons.Default.PhotoLibrary,
                                accent = Color(0xFF059669),
                                onClick = {
                                    appState.navigateTo(null, null, libraryItem = LibraryItem.Gallery)
                                }
                            )
                            QuickLocationPill(
                                title = "Documents",
                                badge = "Folder",
                                icon = Icons.Default.FolderSpecial,
                                accent = Color(0xFFD97706),
                                onClick = {
                                    val docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                                    appState.navigateTo(docs, null)
                                }
                            )
                            QuickLocationPill(
                                title = "Recycle Bin",
                                badge = "Trash",
                                icon = Icons.Default.DeleteOutline,
                                accent = Color(0xFFE11D48),
                                onClick = {
                                    val trashDir = File(Environment.getExternalStorageDirectory(), ".Trash")
                                    if (!trashDir.exists()) trashDir.mkdirs()
                                    appState.navigateTo(trashDir, null, libraryItem = LibraryItem.RecycleBin)
                                }
                            )
                        }
                    }
                }

                // 3. Recently Accessed Files Arranged in a Horizontal Row
                if (recentFiles.isNotEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 880.dp)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Recently Accessed",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "See All",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            appState.navigateTo(null, null, libraryItem = LibraryItem.Recent)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }

                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(recentFiles, key = { it.absolutePath }) { file ->
                                    RecentFileRowCard(
                                        file = file,
                                        context = context,
                                        onClick = {
                                            appState.isNewTabHub = false
                                            appState.open(file)
                                        },
                                        onOpenFolder = {
                                            val parent = file.fileRef?.parentFile
                                            if (parent != null && parent.exists()) {
                                                appState.navigateTo(parent, null)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // 4. Pinned Tools (From My Suite & Hosting Pages)
                item {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 880.dp)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isEditingPins) "Tap Tools to Pin or Unpin" else "Pinned Tools",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "My Suite",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            appState.navigateTo(null, null, libraryItem = LibraryItem.VibeArea)
                                        }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                                Text(
                                    text = "Hosting",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            appState.navigateTo(null, null, libraryItem = LibraryItem.FtpServer)
                                        }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                                Surface(
                                    onClick = { isEditingPins = !isEditingPins },
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (isEditingPins) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isEditingPins) Icons.Default.Check else Icons.Default.PushPin,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                            tint = if (isEditingPins) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = if (isEditingPins) "Done" else "Edit Pins",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isEditingPins) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        val chunkedTools = remember(visibleTools, gridCols) {
                            visibleTools.chunked(gridCols)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            chunkedTools.forEach { rowTools ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    rowTools.forEach { tool ->
                                        val isPinned = tool.id in pinnedIds
                                        PinnedToolCard(
                                            tool = tool,
                                            isEditing = isEditingPins,
                                            isPinned = isPinned,
                                            onClick = { launchTool(tool) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    repeat(gridCols - rowTools.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickLocationPill(
    title: String,
    badge: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun RecentFileRowCard(
    file: UniversalFile,
    context: Context,
    onClick: () -> Unit,
    onOpenFolder: () -> Unit
) {
    val ext = file.name.substringAfterLast('.', "").uppercase().take(4).ifEmpty { "FILE" }
    val relTime = remember(file.lastModified) {
        if (file.lastModified > 0L) {
            DateUtils.getRelativeTimeSpanString(
                file.lastModified,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS,
                DateUtils.FORMAT_ABBREV_RELATIVE
            ).toString()
        } else ""
    }
    val sizeStr = remember(file.length) {
        Formatter.formatShortFileSize(context, file.length)
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.width(210.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = ext,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                IconButton(
                    onClick = onOpenFolder,
                    modifier = Modifier.size(26.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = "Open Parent Folder",
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = file.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$sizeStr • $relTime",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PinnedToolCard(
    tool: HubPinTool,
    isEditing: Boolean,
    isPinned: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val alpha = if (isEditing && !isPinned) 0.48f else 1f
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = alpha),
        modifier = modifier.then(
            if (isEditing && isPinned) {
                Modifier.border(1.5.dp, tool.accentColor, RoundedCornerShape(16.dp))
            } else {
                Modifier
            }
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(tool.accentColor.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = tool.icon,
                        contentDescription = null,
                        tint = tool.accentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }

                when {
                    isEditing -> {
                        Icon(
                            imageVector = if (isPinned) Icons.Default.PushPin else Icons.Default.AddCircleOutline,
                            contentDescription = if (isPinned) "Pinned" else "Pin",
                            tint = if (isPinned) tool.accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    tool.isLive -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0xFF10B981).copy(alpha = 0.16f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF10B981))
                            )
                            Text(
                                text = "LIVE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF10B981),
                                fontSize = 10.sp
                            )
                        }
                    }
                    else -> {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest
                        ) {
                            Text(
                                text = tool.badge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }

            Text(
                text = tool.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
