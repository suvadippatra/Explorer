package com.troikoss.continuum_explorer.ui.components.picker

import android.os.Environment
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.troikoss.continuum_explorer.utils.IconHelper
import com.troikoss.continuum_explorer.utils.toUniversal
import java.io.File

enum class PickerCategoryFilter(val label: String, val extensions: Set<String>) {
    ALL("All", emptySet()),
    IMAGES("Images", setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "svg", "heic")),
    VIDEOS("Videos", setOf("mp4", "mkv", "webm", "avi", "mov", "3gp")),
    AUDIO("Audio", setOf("mp3", "wav", "flac", "ogg", "m4a", "aac", "opus")),
    DOCS("Docs", setOf("pdf", "txt", "md", "markdown", "csv", "tsv", "json", "xml", "html", "htm", "doc", "docx", "xls", "xlsx", "ppt", "pptx")),
    ARCHIVES("Archives", setOf("zip", "tar", "gz", "7z", "rar", "apk"))
}

enum class UnifiedPickerSortBy { NAME, DATE, SIZE, TYPE }

data class QuickStorageLocation(
    val label: String,
    val icon: ImageVector,
    val directory: File
)

@Composable
fun rememberQuickStorageLocations(): List<QuickStorageLocation> {
    return remember {
        val internalStorage = Environment.getExternalStorageDirectory()
        val externalVolumes = mutableListOf<File>()
        try {
            val rootMedia = File("/storage")
            if (rootMedia.exists() && rootMedia.isDirectory) {
                rootMedia.listFiles()?.forEach { f ->
                    if (f.isDirectory && f.canRead() && f.name != "emulated" && f.name != "self") {
                        if (f.absolutePath != internalStorage.absolutePath) {
                            externalVolumes.add(f)
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        val docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        val suiteDir = File(docsDir, "ContinuumSuite")

        buildList {
            add(QuickStorageLocation("Internal", Icons.Default.PhoneAndroid, internalStorage))
            externalVolumes.forEach { vol ->
                add(QuickStorageLocation("SD (${vol.name})", Icons.Default.SdCard, vol))
            }
            add(QuickStorageLocation("Downloads", Icons.Default.Download, Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)))
            add(QuickStorageLocation("DCIM", Icons.Default.PhotoCamera, Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM)))
            add(QuickStorageLocation("Documents", Icons.Default.Description, docsDir))
            if (suiteDir.exists()) {
                add(QuickStorageLocation("My Suite", Icons.Default.AutoAwesomeMosaic, suiteDir))
            }
            add(QuickStorageLocation("Pictures", Icons.Default.Image, Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)))
            add(QuickStorageLocation("Movies", Icons.Default.Movie, Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)))
            add(QuickStorageLocation("Music", Icons.Default.MusicNote, Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)))
        }.filter { it.directory.exists() }
    }
}

/**
 * Shared Material 3 File & Folder Picker Core (Plan C §C3).
 * Provides:
 * - Adaptive Desktop Split-Pane (`maxWidth >= 660.dp`) or Mobile Compact Single-Column
 * - Quick Root Storage Chips (`Internal`, `SD`, `Downloads`, `DCIM`, `Documents`, `Movies`, `Music`)
 * - Category Filter Chips (`All`, `Images`, `Videos`, `Audio`, `Docs`, `Archives`)
 * - Breadcrumb Path Bar + Search Box + List/Grid Toggle + Sort Menu
 * - Multi-Column Desktop Tiles (`GridCells.Adaptive(220.dp)`), Icon Grid (`GridCells.Adaptive(130.dp)`), or 40dp List Rows
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaterialFilePickerCore(
    title: String,
    currentDir: File,
    onDirectoryChange: (File) -> Unit,
    selectFolders: Boolean = false,
    allowMultiSelect: Boolean = false,
    allowedExtensions: Set<String> = emptySet(),
    selectedFiles: List<File> = emptyList(),
    highlightedFile: File? = null,
    onFileClick: (File) -> Unit,
    onConfirmSelection: () -> Unit,
    onDismiss: () -> Unit,
    confirmButtonText: String = "Select",
    confirmButtonEnabled: Boolean = true,
    extraSubHeaderContent: (@Composable () -> Unit)? = null,
    itemTrailingAction: (@Composable (File) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val rootStorage = Environment.getExternalStorageDirectory()
    val quickLocations = rememberQuickStorageLocations()

    var searchQuery by remember { mutableStateOf("") }
    var isGridView by remember { mutableStateOf(false) }
    var sortBy by remember { mutableStateOf(UnifiedPickerSortBy.NAME) }
    var sortAscending by remember { mutableStateOf(true) }
    var showSortMenu by remember { mutableStateOf(false) }
    var filterByExtension by remember { mutableStateOf(allowedExtensions.isNotEmpty()) }
    var activeCategory by remember { mutableStateOf(PickerCategoryFilter.ALL) }

    val fileList = remember(
        currentDir,
        searchQuery,
        sortBy,
        sortAscending,
        filterByExtension,
        allowedExtensions,
        activeCategory
    ) {
        val raw = try {
            currentDir.listFiles()?.toList() ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
        val filtered = raw.filter { file ->
            if (file.name.startsWith(".")) return@filter false
            if (searchQuery.isNotBlank() && !file.name.contains(searchQuery.trim(), ignoreCase = true)) {
                return@filter false
            }
            if (!file.isDirectory) {
                val ext = file.extension.lowercase()
                if (filterByExtension && allowedExtensions.isNotEmpty()) {
                    val matchesAllowed = ext in allowedExtensions ||
                        (allowedExtensions.contains("txt") && file.name.endsWith("todo.txt", true))
                    if (!matchesAllowed) return@filter false
                }
                if (activeCategory != PickerCategoryFilter.ALL) {
                    if (ext !in activeCategory.extensions) return@filter false
                }
            }
            true
        }
        when (sortBy) {
            UnifiedPickerSortBy.NAME -> filtered.sortedWith(
                if (sortAscending) compareBy({ !it.isDirectory }, { it.name.lowercase() })
                else compareBy<File>({ !it.isDirectory }).thenByDescending { it.name.lowercase() }
            )
            UnifiedPickerSortBy.DATE -> filtered.sortedWith(
                if (sortAscending) compareBy({ !it.isDirectory }, { it.lastModified() })
                else compareBy<File>({ !it.isDirectory }).thenByDescending { it.lastModified() }
            )
            UnifiedPickerSortBy.SIZE -> filtered.sortedWith(
                if (sortAscending) compareBy({ !it.isDirectory }, { it.length() })
                else compareBy<File>({ !it.isDirectory }).thenByDescending { it.length() }
            )
            UnifiedPickerSortBy.TYPE -> filtered.sortedWith(
                if (sortAscending) compareBy({ !it.isDirectory }, { it.extension.lowercase() }, { it.name.lowercase() })
                else compareBy<File>({ !it.isDirectory }).thenByDescending { it.extension.lowercase() }.thenBy { it.name.lowercase() }
            )
        }
    }

    val breadcrumbs = remember(currentDir) {
        val segments = mutableListOf<Pair<String, File>>()
        var ptr: File? = currentDir
        while (ptr != null && ptr.absolutePath.startsWith(rootStorage.absolutePath)) {
            val label = if (ptr.absolutePath == rootStorage.absolutePath) "Internal" else ptr.name
            segments.add(0, label to ptr)
            if (ptr.absolutePath == rootStorage.absolutePath) break
            ptr = ptr.parentFile
        }
        if (segments.isEmpty()) segments.add(currentDir.name.ifBlank { "/" } to currentDir)
        segments
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isDesktopLayout = maxWidth >= 660.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // 1. Unified Sticky Header Bar
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            IconButton(
                                onClick = {
                                    val parent = currentDir.parentFile
                                    if (parent != null && currentDir != rootStorage) {
                                        onDirectoryChange(parent)
                                    } else {
                                        onDismiss()
                                    }
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Up or Back",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (isDesktopLayout) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier
                                    .width(230.dp)
                                    .height(34.dp)
                                    .padding(horizontal = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.Search,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    BasicTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodySmall.copy(
                                            color = MaterialTheme.colorScheme.onSurface
                                        ),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        modifier = Modifier.weight(1f),
                                        decorationBox = { inner ->
                                            if (searchQuery.isEmpty()) {
                                                Text(
                                                    "Filter ${currentDir.name.ifBlank { "folder" }}...",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            inner()
                                        }
                                    )
                                    if (searchQuery.isNotEmpty()) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Clear",
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clickable { searchQuery = "" },
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            IconButton(
                                onClick = { isGridView = !isGridView },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = if (isGridView) Icons.Default.ViewModule else Icons.Default.GridView,
                                    contentDescription = if (isGridView) "Compact List/Tiles" else "Icon Grid",
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Box {
                                IconButton(
                                    onClick = { showSortMenu = true },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Default.Sort, contentDescription = "Sort", modifier = Modifier.size(18.dp))
                                }
                                DropdownMenu(
                                    expanded = showSortMenu,
                                    onDismissRequest = { showSortMenu = false },
                                    shape = RoundedCornerShape(16.dp),
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Name (${if (sortBy == UnifiedPickerSortBy.NAME && !sortAscending) "Z-A" else "A-Z"})") },
                                        leadingIcon = { Icon(Icons.Default.SortByAlpha, contentDescription = null) },
                                        onClick = {
                                            if (sortBy == UnifiedPickerSortBy.NAME) sortAscending = !sortAscending
                                            else { sortBy = UnifiedPickerSortBy.NAME; sortAscending = true }
                                            showSortMenu = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Date (${if (sortBy == UnifiedPickerSortBy.DATE && sortAscending) "Oldest" else "Newest"})") },
                                        leadingIcon = { Icon(Icons.Default.Schedule, contentDescription = null) },
                                        onClick = {
                                            if (sortBy == UnifiedPickerSortBy.DATE) sortAscending = !sortAscending
                                            else { sortBy = UnifiedPickerSortBy.DATE; sortAscending = false }
                                            showSortMenu = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Size (${if (sortBy == UnifiedPickerSortBy.SIZE && sortAscending) "Smallest" else "Largest"})") },
                                        leadingIcon = { Icon(Icons.Default.Storage, contentDescription = null) },
                                        onClick = {
                                            if (sortBy == UnifiedPickerSortBy.SIZE) sortAscending = !sortAscending
                                            else { sortBy = UnifiedPickerSortBy.SIZE; sortAscending = false }
                                            showSortMenu = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Type (${if (sortBy == UnifiedPickerSortBy.TYPE && !sortAscending) "Z-A" else "A-Z"})") },
                                        leadingIcon = { Icon(Icons.Default.Category, contentDescription = null) },
                                        onClick = {
                                            if (sortBy == UnifiedPickerSortBy.TYPE) sortAscending = !sortAscending
                                            else { sortBy = UnifiedPickerSortBy.TYPE; sortAscending = true }
                                            showSortMenu = false
                                        }
                                    )
                                }
                            }

                            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    // Breadcrumb Path Bar + Category / Extension Filter Chips
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.FolderOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                breadcrumbs.forEachIndexed { idx, (name, dir) ->
                                    Text(
                                        text = name,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (idx == breadcrumbs.lastIndex) FontWeight.Bold else FontWeight.Medium,
                                        color = if (idx == breadcrumbs.lastIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable { onDirectoryChange(dir) }
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                    if (idx < breadcrumbs.lastIndex) {
                                        Icon(
                                            Icons.Default.ChevronRight,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                            tint = MaterialTheme.colorScheme.outline
                                        )
                                    }
                                }
                            }
                        }

                        if (allowedExtensions.isNotEmpty()) {
                            FilterChip(
                                selected = filterByExtension,
                                onClick = { filterByExtension = !filterByExtension },
                                label = {
                                    Text(
                                        if (filterByExtension) ".${allowedExtensions.take(3).joinToString(", .")}"
                                        else "All Types",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                shape = RoundedCornerShape(8.dp)
                            )
                        }
                    }

                    // Category Filter Row (when no strict extension lock is active)
                    if (!selectFolders && allowedExtensions.isEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PickerCategoryFilter.entries.forEach { category ->
                                FilterChip(
                                    selected = activeCategory == category,
                                    onClick = { activeCategory = category },
                                    label = { Text(category.label, fontSize = 11.sp) },
                                    shape = RoundedCornerShape(8.dp)
                                )
                            }
                        }
                    }

                    // Mobile Quick Root Storage Chips & Search Bar
                    if (!isDesktopLayout) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            quickLocations.forEach { loc ->
                                val isActive = currentDir.absolutePath == loc.directory.absolutePath
                                FilterChip(
                                    selected = isActive,
                                    onClick = {
                                        onDirectoryChange(loc.directory)
                                        searchQuery = ""
                                    },
                                    label = { Text(loc.label, fontSize = 11.sp) },
                                    leadingIcon = { Icon(loc.icon, contentDescription = null, modifier = Modifier.size(13.dp)) },
                                    shape = RoundedCornerShape(8.dp)
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(6.dp))
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.weight(1f),
                                    decorationBox = { inner ->
                                        if (searchQuery.isEmpty()) {
                                            Text("Search in ${currentDir.name.ifBlank { "folder" }}...", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        inner()
                                    }
                                )
                                if (searchQuery.isNotEmpty()) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Clear",
                                        modifier = Modifier
                                            .size(15.dp)
                                            .clickable { searchQuery = "" }
                                    )
                                }
                            }
                        }
                    }

                    extraSubHeaderContent?.invoke()
                }
            }

            // 2. Main Split-Pane (Desktop) or Single-Pane (Mobile) File Browser
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (isDesktopLayout) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .width(190.dp)
                            .fillMaxHeight()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "PLACES",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                items(quickLocations) { loc ->
                                    val isSelected = currentDir.absolutePath == loc.directory.absolutePath
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                        else Color.Transparent,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onDirectoryChange(loc.directory)
                                                searchQuery = ""
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = loc.icon,
                                                contentDescription = null,
                                                tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = loc.label,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(10.dp)
                ) {
                    if (fileList.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Default.FolderOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = "No matching files or folders",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else if (isGridView) {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 128.dp),
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(fileList, key = { it.absolutePath }) { file ->
                                val isDir = file.isDirectory
                                val uFile = remember(file.absolutePath) { file.toUniversal() }
                                val isSelected = selectedFiles.any { it.absolutePath == file.absolutePath } ||
                                    highlightedFile?.absolutePath == file.absolutePath
                                Card(
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isSelected) {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerLow
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onFileClick(file) }
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(50.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            IconHelper.FileThumbnail(
                                                file = uFile,
                                                iconSize = 42.dp,
                                                modifier = Modifier.size(42.dp)
                                            )
                                        }
                                        Text(
                                            text = file.name,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = if (isDir) FontWeight.Bold else FontWeight.Medium,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (isDir) "Folder" else Formatter.formatFileSize(context, file.length()),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = if (isDesktopLayout) 220.dp else 280.dp),
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(fileList, key = { it.absolutePath }) { file ->
                                val isDir = file.isDirectory
                                val uFile = remember(file.absolutePath) { file.toUniversal() }
                                val isSelected = selectedFiles.any { it.absolutePath == file.absolutePath } ||
                                    highlightedFile?.absolutePath == file.absolutePath
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onFileClick(file) }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            IconHelper.FileThumbnail(
                                                file = uFile,
                                                iconSize = 30.dp,
                                                modifier = Modifier.size(30.dp)
                                            )
                                        }

                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = file.name,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = if (isDir) FontWeight.SemiBold else FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val dateSpan = remember(file.lastModified()) {
                                                DateUtils.getRelativeTimeSpanString(
                                                    file.lastModified(),
                                                    System.currentTimeMillis(),
                                                    DateUtils.MINUTE_IN_MILLIS
                                                ).toString()
                                            }
                                            Text(
                                                text = if (isDir) "Folder • $dateSpan"
                                                else "${Formatter.formatFileSize(context, file.length())} • $dateSpan",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        if (itemTrailingAction != null) {
                                            itemTrailingAction(file)
                                        } else if (isDir) {
                                            Icon(
                                                Icons.Default.ChevronRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        } else if (isSelected) {
                                            Icon(
                                                Icons.Default.CheckCircle,
                                                contentDescription = "Selected",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Sticky Bottom Status & Action Bar
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 3.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                selectFolders -> "Target Folder: ${currentDir.name.ifBlank { "/" }}"
                                allowMultiSelect && selectedFiles.isNotEmpty() -> "${selectedFiles.size} file(s) selected"
                                highlightedFile != null -> "Selected: ${highlightedFile.name}"
                                else -> "${fileList.size} item(s) in ${currentDir.name.ifBlank { "/" }}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = currentDir.absolutePath,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onDismiss) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = onConfirmSelection,
                            enabled = confirmButtonEnabled,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(confirmButtonText)
                        }
                    }
                }
            }
        }
    }
}
