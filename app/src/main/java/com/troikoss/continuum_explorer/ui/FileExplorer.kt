package com.troikoss.continuum_explorer.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.troikoss.continuum_explorer.managers.DetailsMode
import com.troikoss.continuum_explorer.managers.FileOperationsManager
import com.troikoss.continuum_explorer.managers.SettingsManager
import com.troikoss.continuum_explorer.model.LibraryItem
import com.troikoss.continuum_explorer.model.NavSection
import com.troikoss.continuum_explorer.model.NetworkConnection
import com.troikoss.continuum_explorer.model.ScreenSize
import com.troikoss.continuum_explorer.model.UniversalFile
import com.troikoss.continuum_explorer.providers.LocalProvider
import com.troikoss.continuum_explorer.providers.StorageProviders
import com.troikoss.continuum_explorer.rules.MiniAppRegistry
import com.troikoss.continuum_explorer.rules.WorkspaceWindowController
import com.troikoss.continuum_explorer.ui.activities.PopUpActivity
import com.troikoss.continuum_explorer.ui.components.*
import com.troikoss.continuum_explorer.ui.dialogs.ApkInstallerSheet
import com.troikoss.continuum_explorer.ui.dialogs.NonEditableFileInfoSheet
import com.troikoss.continuum_explorer.ui.theme.LocalUiScale
import com.troikoss.continuum_explorer.ui.theme.scaled
import com.troikoss.continuum_explorer.utils.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File

/**
 * The main layout container for the File Explorer.
 * Enforces:
 * - Direct Editor & Preview Tab Lifecycle with Origin Tab Memory (zero memory leaks)
 * - Unified Single Sidebar Rule (Collapsible Rail/Drawer on Tablet & DeX, Modal Drawer on Mobile)
 * - APK Info & Package Installer Sheet + Non-Editable File Info Sheet
 * - Workspace Windowing Modes (DeX Multi-Window, Animated In-App Tabs, or Floating Resizable Panels)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileExplorer(
    initialPath: String? = null,
    initialUri: String? = null,
    initialArchive: File? = null,
    initialArchiveUri: Uri? = null,
    initialLibraryItem: LibraryItem = LibraryItem.None,
    initialNetworkConnectionId: String? = null,
    initialOpenFilePath: String? = null,
    initialOpenInEditMode: Boolean = false,
    initialEditorToolId: String? = null,
    initialConverterFilePaths: List<String> = emptyList(),
    isSingleAppWindow: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // --- Tab Management with Origin Tab Memory ---
    val tabs = remember { mutableStateListOf<FileExplorerState>() }
    var selectedTabIndex by remember { mutableIntStateOf(0) }

    fun closeTabAndReturnToOrigin(tabToClose: FileExplorerState) {
        val idx = tabs.indexOf(tabToClose)
        if (idx == -1) return
        val originIdx = tabToClose.originTabIndex
        if (tabs.size > 1) {
            // Clear heavy references before removing tab to prevent any memory retention
            tabToClose.viewingFile = null
            tabToClose.openInEditMode = false
            tabToClose.activeEditorToolId = null
            tabToClose.activeEditorToolTitle = null
            tabToClose.converterInitialFiles.clear()
            tabs.removeAt(idx)
            selectedTabIndex = if (originIdx != null) {
                val adjustedOrigin = if (originIdx > idx) originIdx - 1 else originIdx
                adjustedOrigin.coerceIn(0, tabs.lastIndex)
            } else {
                (idx - 1).coerceIn(0, tabs.lastIndex)
            }
        } else {
            tabToClose.viewingFile = null
            tabToClose.openInEditMode = false
            tabToClose.activeEditorToolId = null
            tabToClose.activeEditorToolTitle = null
            tabToClose.converterInitialFiles.clear()
        }
    }

    fun createNewTabState(ctx: Context, scp: CoroutineScope): FileExplorerState {
        return FileExplorerState(ctx, scp).apply {
            onCloseCurrentTabAndReturnToOrigin = {
                closeTabAndReturnToOrigin(this)
            }

            onOpenFileConverterTab = { files ->
                val originIdx = selectedTabIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
                val newState = createNewTabState(ctx, scp).apply {
                    originTabIndex = originIdx
                    isDedicatedViewerTab = true
                    libraryItem = LibraryItem.VibeArea
                    activeEditorToolId = "file_converter"
                    activeEditorToolTitle = "File Converter"
                    converterInitialFiles.addAll(files)
                }
                tabs.add(newState)
                selectedTabIndex = tabs.size - 1
            }

            onOpenInNewEditTab = { item ->
                val originIdx = selectedTabIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
                val newState = createNewTabState(ctx, scp).apply {
                    originTabIndex = originIdx
                    isDedicatedViewerTab = true
                    openInEditMode = true
                    viewingFile = item
                }
                tabs.add(newState)
                selectedTabIndex = tabs.size - 1
            }

            onOpenInNewTab = { item ->
                val originIdx = selectedTabIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
                val newState = createNewTabState(ctx, scp).apply {
                    originTabIndex = originIdx
                }
                val tabFileRef = item.fileRef
                val tabDocRef = item.documentFileRef
                when {
                    item.providerId.startsWith("editor://") -> {
                        newState.activeEditorToolId = item.providerId.removePrefix("editor://")
                        newState.activeEditorToolTitle = item.name
                        newState.libraryItem = LibraryItem.VibeArea
                        newState.isDedicatedViewerTab = true
                    }
                    item.provider.capabilities.isRemote -> newState.navigateTo(
                        null, null, addToHistory = false,
                        networkProvider = item.provider, networkId = item.providerId,
                        networkConnectionId = item.provider.connectionId.ifEmpty { null }
                    )
                    item.absolutePath == "recent_suites://" -> {
                        newState.activeEditorToolTitle = "Recent Suites"
                        newState.navigateTo(null, null, addToHistory = false, libraryItem = LibraryItem.Recent)
                    }
                    item.absolutePath == "recent://" -> newState.navigateTo(null, null, addToHistory = false, libraryItem = LibraryItem.Recent)
                    item.absolutePath == "gallery://" -> newState.navigateTo(null, null, addToHistory = false, libraryItem = LibraryItem.Gallery)
                    item.absolutePath == "vibe_area://" -> newState.navigateTo(null, null, addToHistory = false, libraryItem = LibraryItem.VibeArea)
                    item.absolutePath == "ftp_server://" -> newState.navigateTo(null, null, addToHistory = false, libraryItem = LibraryItem.FtpServer)
                    item.absolutePath == "external_ftp://" -> newState.navigateTo(null, null, addToHistory = false, libraryItem = LibraryItem.ExternalFtp)
                    item.absolutePath == "trash://" -> {
                        val trashDir = File(Environment.getExternalStorageDirectory(), ".Trash")
                        if (!trashDir.exists()) trashDir.mkdirs()
                        newState.navigateTo(trashDir, null, addToHistory = false, libraryItem = LibraryItem.RecycleBin)
                    }
                    ZipUtils.isArchive(item) && tabFileRef != null && SettingsManager.isDefaultArchiveViewerEnabled.value -> newState.navigateTo(
                        newPath = null,
                        newUri = null,
                        addToHistory = false,
                        archiveFile = tabFileRef,
                        archivePath = ""
                    )
                    tabFileRef != null -> {
                        if (item.isDirectory) {
                            newState.navigateTo(tabFileRef, null, addToHistory = false)
                        } else {
                            newState.isDedicatedViewerTab = true
                            newState.openInEditMode = false
                            newState.viewingFile = item
                        }
                    }
                    tabDocRef != null -> {
                        if (item.isDirectory) {
                            newState.navigateTo(null, tabDocRef.uri, addToHistory = false)
                        } else {
                            newState.isDedicatedViewerTab = true
                            newState.openInEditMode = false
                            newState.viewingFile = item
                        }
                    }
                    !item.isDirectory -> {
                        newState.isDedicatedViewerTab = true
                        newState.openInEditMode = false
                        newState.viewingFile = item
                    }
                }
                tabs.add(newState)
                selectedTabIndex = tabs.size - 1
            }
        }
    }

    // Initialize first tab if empty
    LaunchedEffect(Unit) {
        if (tabs.isEmpty()) {
            val firstState = createNewTabState(context, scope)
            when {
                !initialEditorToolId.isNullOrBlank() -> {
                    firstState.libraryItem = LibraryItem.VibeArea
                    firstState.activeEditorToolId = initialEditorToolId
                    firstState.activeEditorToolTitle = if (initialEditorToolId == "file_converter") "File Converter" else initialEditorToolId
                    if (initialConverterFilePaths.isNotEmpty()) {
                        firstState.converterInitialFiles.addAll(
                            initialConverterFilePaths.map { File(it) }.filter { it.exists() && it.isFile }
                        )
                    }
                }
                !initialOpenFilePath.isNullOrBlank() -> {
                    val targetFile = File(initialOpenFilePath)
                    if (targetFile.exists()) {
                        firstState.openInEditMode = initialOpenInEditMode
                        firstState.viewingFile = targetFile.toUniversal()
                    }
                }
                initialArchive != null -> firstState.navigateTo(null, null, addToHistory = false, archiveFile = initialArchive, archivePath = "")
                initialArchiveUri != null -> firstState.navigateTo(null, null, addToHistory = false, archiveUri = initialArchiveUri, archivePath = "")
                initialLibraryItem == LibraryItem.RecycleBin -> {
                    val trashDir = File(Environment.getExternalStorageDirectory(), ".Trash")
                    if (!trashDir.exists()) trashDir.mkdirs()
                    firstState.navigateTo(trashDir, null, addToHistory = false, libraryItem = LibraryItem.RecycleBin)
                }
                initialNetworkConnectionId != null -> {
                    val conn = firstState.appConfigs.networkConnections.find { it.id == initialNetworkConnectionId }
                    if (conn != null) {
                        val provider = StorageProviders.network(conn)
                        firstState.navigateTo(null, null, addToHistory = false, networkProvider = provider, networkId = provider.rootId(), networkConnectionId = conn.id)
                    }
                }
                initialLibraryItem != LibraryItem.None -> firstState.navigateTo(null, null, addToHistory = false, libraryItem = initialLibraryItem)
                initialPath != null -> firstState.navigateTo(File(initialPath), null, addToHistory = false)
                initialUri != null -> firstState.navigateTo(null, Uri.parse(initialUri), addToHistory = false)
            }
            tabs.add(firstState)
        }
    }

    if (tabs.isEmpty()) return // Wait for initialization

    val safeIndex = selectedTabIndex.coerceIn(0, tabs.lastIndex)
    val appState = tabs[safeIndex]
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val screenSize = appState.getScreenSize()
    val isMobileScreen = screenSize == ScreenSize.SMALL
    val isWideSidebarCollapsed by SettingsManager.isWideSidebarCollapsed

    // --- Storage Access Framework Launcher ---
    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        appState.handleSafResult(uri)
    }

    // --- Network Storage Launcher ---
    val networkScope = rememberCoroutineScope()
    val onAddNetwork: () -> Unit = {
        networkScope.launch {
            val result = FileOperationsManager.requestNetworkConnection()
            if (result != null) {
                appState.appConfigs.addNetworkConnection(result)
            }
        }
        context.startActivity(Intent(context, PopUpActivity::class.java))
    }
    val onEditNetwork: (NetworkConnection) -> Unit = { existing ->
        networkScope.launch {
            val result = FileOperationsManager.requestNetworkConnection(existing)
            if (result != null) {
                appState.appConfigs.updateNetworkConnection(result)
            }
        }
        context.startActivity(Intent(context, PopUpActivity::class.java))
    }

    // --- Side Effects ---
    LaunchedEffect(appState.currentPath, appState.currentSafUri, appState.folderConfigs.sortParams,
                   appState.currentArchiveFile, appState.currentArchiveUri, appState.currentArchivePath, appState.libraryItem,
                   appState.currentNetworkProvider, appState.currentNetworkId) {
        if (appState.files.isEmpty() || appState.loadedPathKey == "initial") {
            appState.triggerLoad()
        }
    }

    val isSpecialSubpageTab = appState.libraryItem in listOf(LibraryItem.VibeArea, LibraryItem.FtpServer, LibraryItem.ExternalFtp)
    val canCloseSubpageTabToOrigin = isSpecialSubpageTab && appState.backStack.isEmpty() && tabs.size > 1

    BackHandler(
        enabled = com.troikoss.continuum_explorer.ui.audio.AudioPlayerManager.displayMode == com.troikoss.continuum_explorer.ui.audio.AudioPlayerDisplayMode.FULLSCREEN_SPOTIFY ||
            appState.activeApkInstallerFile != null ||
            appState.activeNonEditableInfoFile != null ||
            WorkspaceWindowController.activeFloatingPanel != null ||
            drawerState.isOpen ||
            appState.viewingFile != null ||
            appState.activeEditorToolId != null ||
            appState.isVideoFullScreen ||
            appState.isPreviewFullScreen ||
            (appState.isPreviewPaneVisible && isMobileScreen) ||
            appState.selectionManager.selectedItems.isNotEmpty() ||
            appState.backStack.isNotEmpty() ||
            canCloseSubpageTabToOrigin ||
            appState.canGoUp
    ) {
        when {
            com.troikoss.continuum_explorer.ui.audio.AudioPlayerManager.displayMode == com.troikoss.continuum_explorer.ui.audio.AudioPlayerDisplayMode.FULLSCREEN_SPOTIFY -> {
                com.troikoss.continuum_explorer.ui.audio.AudioPlayerManager.displayMode = com.troikoss.continuum_explorer.ui.audio.AudioPlayerDisplayMode.BOTTOM_BAR
            }
            appState.activeApkInstallerFile != null -> appState.activeApkInstallerFile = null
            appState.activeNonEditableInfoFile != null -> appState.activeNonEditableInfoFile = null
            WorkspaceWindowController.activeFloatingPanel != null -> WorkspaceWindowController.closeFloatingPanel()
            drawerState.isOpen -> scope.launch { drawerState.close() }
            appState.isVideoFullScreen -> appState.isVideoFullScreen = false
            appState.viewingFile != null -> {
                if (appState.isPreviewFullScreen) {
                    appState.isPreviewFullScreen = false
                } else if (isSingleAppWindow && tabs.size <= 1) {
                    (context as? android.app.Activity)?.finish()
                } else {
                    appState.closeViewerOrReturnToOrigin()
                }
            }
            appState.activeEditorToolId != null -> {
                if (isSingleAppWindow && tabs.size <= 1) {
                    (context as? android.app.Activity)?.finish()
                } else if (appState.isDedicatedViewerTab && tabs.size > 1) {
                    closeTabAndReturnToOrigin(appState)
                } else {
                    appState.activeEditorToolId = null
                    appState.activeEditorToolTitle = null
                }
            }
            appState.isPreviewFullScreen -> appState.isPreviewFullScreen = false
            appState.selectionManager.selectedItems.isNotEmpty() -> appState.selectionManager.clear()
            appState.isPreviewPaneVisible && isMobileScreen -> appState.closePreview()
            appState.backStack.isNotEmpty() -> appState.goBack()
            canCloseSubpageTabToOrigin -> closeTabAndReturnToOrigin(appState)
            appState.canGoUp -> appState.goUp()
        }
    }

    val isViewingMediaOrPdf = appState.viewingFile != null ||
        appState.isPreviewFullScreen ||
        appState.isPreviewPaneVisible ||
        (appState.previewFile != null && (
            appState.previewFile!!.name.lowercase().endsWith(".pdf") ||
            com.troikoss.continuum_explorer.utils.IconHelper.isMimeTypePreviewable(appState.previewFile!!)
        ))

    // Unified Sidebar Toggle:
    // - On Mobile (ScreenSize.SMALL): Opens/closes the ModalNavigationDrawer
    // - On Tablet & DeX (ScreenSize.MEDIUM / LARGE): Expands/collapses the single PermanentDrawerSheet (never opens a second overlapping modal drawer)
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current

    val handleUnifiedSidebarToggle: () -> Unit = {
        keyboardController?.hide()
        focusManager.clearFocus()
        if (isMobileScreen) {
            scope.launch {
                if (drawerState.isOpen) drawerState.close() else drawerState.open()
            }
        } else {
            SettingsManager.toggleWideSidebarCollapsed()
        }
    }

    // Close mobile modal drawer if screen transitions to wide layout, but keep wide sidebar open
    val previousScreenSizeState = remember { androidx.compose.runtime.mutableStateOf(screenSize) }
    LaunchedEffect(screenSize) {
        val prev = previousScreenSizeState.value
        if (prev != screenSize) {
            if (drawerState.isOpen) {
                drawerState.close()
            }
            previousScreenSizeState.value = screenSize
        }
    }

    // Hide sidebar by default ONLY when a Mini-App enters Create or Edit mode; keep it visible otherwise
    val isMiniAppInCreateOrEdit = appState.viewingFile != null && appState.openInEditMode
    LaunchedEffect(isMiniAppInCreateOrEdit) {
        if (isMiniAppInCreateOrEdit) {
            SettingsManager.setWideSidebarCollapsed(true)
        } else {
            SettingsManager.setWideSidebarCollapsed(false)
        }
    }

    // Listen for global navigation requests (e.g., "Open Server Hub" from SettingsActivity)
    LaunchedEffect(Unit) {
        com.troikoss.continuum_explorer.utils.GlobalEvents.openLibraryItemEvent.collect { targetItem ->
            val existingIdx = tabs.indexOfFirst { it.libraryItem == targetItem && it.viewingFile == null }
            if (existingIdx >= 0) {
                selectedTabIndex = existingIdx
            } else {
                val activeTab = tabs.getOrNull(selectedTabIndex.coerceIn(0, tabs.lastIndex))
                if (activeTab != null) {
                    activeTab.viewingFile = null
                    activeTab.openInEditMode = false
                    activeTab.activeEditorToolId = null
                    activeTab.navigateTo(null, null, addToHistory = true, libraryItem = targetItem)
                }
            }
        }
    }

    // --- Main Layout ---
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    var lastShift = false
                    var lastIsMouse = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val eventType = event.type
                        if (eventType == PointerEventType.Press || eventType == PointerEventType.Enter || eventType == PointerEventType.Release) {
                            val shift = event.keyboardModifiers.isShiftPressed
                            if (lastShift != shift) {
                                lastShift = shift
                                appState.isShiftPressed = shift
                            }
                            val firstChange = event.changes.firstOrNull()
                            if (firstChange != null) {
                                val isMouse = (firstChange.type == PointerType.Mouse)
                                if (lastIsMouse != isMouse) {
                                    lastIsMouse = isMouse
                                    appState.isMouseInteraction = isMouse
                                }
                            }
                        }
                    }
                }
            }
            .fileDropTarget(appState)
    ) {
        LaunchedEffect(drawerState.isOpen, drawerState.targetValue) {
            if (drawerState.isOpen || drawerState.targetValue == DrawerValue.Open) {
                keyboardController?.hide()
                focusManager.clearFocus()
            }
        }

        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = isMobileScreen && !isViewingMediaOrPdf && (SettingsManager.isSidebarSwipeEnabled.value || drawerState.isOpen),
            drawerContent = {
                if (isMobileScreen) {
                    ModalDrawerSheet(
                        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        drawerShape = RoundedCornerShape(topEnd = 26.dp, bottomEnd = 26.dp)
                    ) {
                        NavigationContent(
                            appState = appState,
                            onCloseDrawer = { scope.launch { drawerState.close() } },
                            onAddStorage = { safLauncher.launch(null) },
                            onAddNetwork = onAddNetwork,
                            onEditNetwork = onEditNetwork
                        )
                    }
                }
            }
        ) {
            ExplorerShell(
                tabs = tabs,
                selectedTabIndex = safeIndex,
                onTabSelected = { selectedTabIndex = it },
                onAddTab = {
                    val originIdx = safeIndex
                    val newTab = createNewTabState(context, scope).apply {
                        originTabIndex = originIdx
                        isNewTabHub = true
                    }
                    tabs.add(newTab)
                    selectedTabIndex = tabs.size - 1
                },
                onCloseTab = { index ->
                    if (tabs.size > 1 && index in tabs.indices) {
                        closeTabAndReturnToOrigin(tabs[index])
                    }
                },
                appState = appState,
                isSingleAppWindow = isSingleAppWindow,
                isWideSidebarCollapsed = isWideSidebarCollapsed,
                onAddStorage = { safLauncher.launch(null) },
                onAddNetwork = onAddNetwork,
                onEditNetwork = onEditNetwork,
                onMenuClick = handleUnifiedSidebarToggle
            )
        }

        // Batch Rename Dialog
        if (appState.showBatchRenameDialog) {
            com.troikoss.continuum_explorer.ui.components.BatchRenameDialog(
                selectedFiles = appState.selectionManager.selectedItems.toList(),
                onDismiss = { appState.showBatchRenameDialog = false },
                onSuccess = {
                    appState.showBatchRenameDialog = false
                    appState.selectionManager.clear()
                }
            )
        }

        // APK Package Info & Installer Sheet (Never opens APK as a folder structure)
        appState.activeApkInstallerFile?.let { apkFile ->
            ApkInstallerSheet(
                apkUniversalFile = apkFile,
                scope = scope,
                onDismiss = { appState.activeApkInstallerFile = null }
            )
        }

        // Non-Editable Binary File Info & Preferred App Sheet
        appState.activeNonEditableInfoFile?.let { binaryFile ->
            NonEditableFileInfoSheet(
                file = binaryFile,
                scope = scope,
                onDismiss = { appState.activeNonEditableInfoFile = null }
            )
        }

        // Floating Resizable Mini-App Panel Host (Option 3 on DeX & Tablet)
        WorkspaceWindowController.activeFloatingPanel?.let { floatingSession ->
            FloatingMiniAppHost(
                session = floatingSession,
                appState = appState,
                onExpandToFullTab = { sess ->
                    WorkspaceWindowController.closeFloatingPanel()
                    when {
                        sess.toolId == "file_converter" -> {
                            appState.onOpenFileConverterTab?.invoke(sess.initialFiles)
                        }
                        sess.file != null -> {
                            if (sess.openInEditMode) {
                                appState.onOpenInNewEditTab?.invoke(sess.file)
                            } else {
                                appState.onOpenInNewTab?.invoke(sess.file)
                            }
                        }
                    }
                },
                onClose = { WorkspaceWindowController.closeFloatingPanel() }
            )
        }

        // Full Screen Preview Overlay
        if (appState.isPreviewPaneVisible && appState.isPreviewFullScreen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF121212))
                    .statusBarsPadding()
            ) {
                WorkspacePreviewPane(appState = appState)
            }
        }

        // 3-Mode Audio Player Overlay (Bottom Mini-Bar, Draggable Floating PiP, Fullscreen Spotify Player)
        com.troikoss.continuum_explorer.ui.audio.SpotifyAudioPlayerOverlay(
            appState = appState
        )
    }
}

@Composable
private fun NavigationContent(
    appState: FileExplorerState,
    onCloseDrawer: () -> Unit,
    onAddStorage: () -> Unit,
    onAddNetwork: () -> Unit = {},
    onEditNetwork: (NetworkConnection) -> Unit = {}
) {
    val context = LocalContext.current
    NavigationPane(
        appState = appState,
        onItemSelected = { section ->
            navigateToSection(appState, context, section)
            onCloseDrawer()
        },
        onSafItemSelected = { uri ->
            appState.navigateTo(null, uri)
            onCloseDrawer()
        },
        onAddStorageClick = onAddStorage,
        onAddNetworkClick = onAddNetwork,
        onEditNetworkClick = onEditNetwork,
        onNavigate = onCloseDrawer
    )
}

@Composable
private fun ExplorerShell(
    tabs: List<FileExplorerState>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    onAddTab: () -> Unit,
    onCloseTab: (Int) -> Unit,
    appState: FileExplorerState,
    isSingleAppWindow: Boolean = false,
    isWideSidebarCollapsed: Boolean,
    onAddStorage: () -> Unit,
    onAddNetwork: () -> Unit = {},
    onEditNetwork: (NetworkConnection) -> Unit = {},
    onMenuClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val screenSize = appState.getScreenSize()
    val isMobileScreen = screenSize == ScreenSize.SMALL
    val uiScale = LocalUiScale.current
    val isFullScreenTabHidden by SettingsManager.isFullScreenTabBarHidden
    val isSidebarCompressedToRail by SettingsManager.isSidebarCompressedToRail
    val navPaneWidth = appState.appConfigs.navPaneWidth
    val detailsPaneWidth = appState.appConfigs.detailsPaneWidth

    val showPermanentSidebar = !isMobileScreen &&
        !isWideSidebarCollapsed &&
        !appState.isVideoFullScreen

    val maxExpandedSidebarWidth = if (screenSize == ScreenSize.MEDIUM) 210.dp else 310.dp
    val targetSidebarWidth = if (isSidebarCompressedToRail) {
        56.dp.scaled(uiScale)
    } else {
        navPaneWidth.coerceIn(176.dp, maxExpandedSidebarWidth).scaled(uiScale)
    }
    val animatedSidebarWidth by animateDpAsState(
        targetValue = targetSidebarWidth,
        animationSpec = tween(180),
        label = "SidebarWidthAnimation"
    )

    val isSpecialPageOrEditor = appState.isNewTabHub ||
        appState.libraryItem == LibraryItem.FtpServer ||
        appState.libraryItem == LibraryItem.VibeArea ||
        appState.libraryItem == LibraryItem.ExternalFtp ||
        appState.viewingFile != null ||
        appState.isPreviewFullScreen

    val needsTabBarSidebarButton = appState.isNewTabHub ||
        appState.viewingFile != null ||
        appState.isPreviewFullScreen

    val tabNames by remember(tabs) { derivedStateOf { tabs.map { it.currentName } } }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Left Full-Height Sidebar on Tablet & Desktop (Seamless outer surfaceContainer chrome)
        AnimatedVisibility(
            visible = showPermanentSidebar,
            enter = expandHorizontally(animationSpec = tween(200)) + fadeIn(animationSpec = tween(180)),
            exit = shrinkHorizontally(animationSpec = tween(200)) + fadeOut(animationSpec = tween(150))
        ) {
            Row(modifier = Modifier.fillMaxHeight()) {
                Surface(
                    modifier = Modifier
                        .width(animatedSidebarWidth)
                        .fillMaxHeight(),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    NavigationPane(
                        appState = appState,
                        onItemSelected = { section ->
                            navigateToSection(
                                appState,
                                context,
                                section
                            )
                        },
                        onSafItemSelected = { appState.navigateTo(null, it) },
                        onAddStorageClick = onAddStorage,
                        onAddNetworkClick = onAddNetwork,
                        onEditNetworkClick = onEditNetwork,
                        onNavigate = {},
                        isCompressedRail = isSidebarCompressedToRail,
                        onToggleCompressRail = { SettingsManager.toggleSidebarCompressedToRail(context) }
                    )
                }
                if (!isSidebarCompressedToRail) {
                    VerticalResizeHandle(
                        showDivider = false,
                        onResize = { delta ->
                            appState.appConfigs.navPaneWidth =
                                (appState.appConfigs.navPaneWidth + delta).coerceIn(176.dp, maxExpandedSidebarWidth)
                            appState.appConfigs.savePaneWidths()
                        }
                    )
                }
            }
        }

        // Right Column: TabBar across top + Smooth Circular-Cornered Workspace Sheet below
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            if (!appState.isVideoFullScreen && !isFullScreenTabHidden && !isSingleAppWindow) {
                TabBar(
                    tabs = tabNames,
                    selectedTabIndex = selectedTabIndex,
                    onTabSelected = onTabSelected,
                    onAddTab = onAddTab,
                    onCloseTab = onCloseTab,
                    onMenuClick = onMenuClick,
                    showSidebarExpandButton = needsTabBarSidebarButton,
                    appState = appState
                )
            }

            // Smooth Circular-Cornered Inner Workspace Sheet matching the reference screenshot
            val sheetShape = if (appState.isVideoFullScreen) {
                RoundedCornerShape(0.dp)
            } else if (isMobileScreen) {
                RoundedCornerShape(
                    topStart = 24.dp,
                    topEnd = 24.dp,
                    bottomStart = 18.dp,
                    bottomEnd = 18.dp
                )
            } else {
                RoundedCornerShape(
                    topStart = 26.dp,
                    topEnd = 26.dp,
                    bottomStart = 20.dp,
                    bottomEnd = 20.dp
                )
            }

            val sheetModifier = if (appState.isVideoFullScreen) {
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            } else if (isMobileScreen) {
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 4.dp, bottom = 4.dp)
            } else {
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(
                        start = if (showPermanentSidebar) 0.dp else 8.dp,
                        end = 8.dp,
                        bottom = 8.dp
                    )
            }

            Surface(
                modifier = sheetModifier.clip(sheetShape),
                shape = sheetShape,
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (!appState.isVideoFullScreen && !isSpecialPageOrEditor) {
                        TopBar(
                            onMenuClick = onMenuClick,
                            appState = appState
                        )
                        if (SettingsManager.isCommandBarVisible.value) {
                            CommandBar(appState = appState)
                        }
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        // Main Content Area with Smooth Transitions
                        Box(modifier = Modifier.weight(1f)) {
                            val contentKey = remember(
                                appState.isNewTabHub,
                                appState.viewingFile?.absolutePath,
                                appState.openInEditMode,
                                appState.libraryItem,
                                appState.activeEditorToolId
                            ) {
                                when {
                                    appState.isNewTabHub -> "new_tab_hub"
                                    appState.viewingFile != null -> "viewer:${appState.viewingFile?.absolutePath}:${appState.openInEditMode}"
                                    appState.libraryItem == LibraryItem.FtpServer -> "ftp_server"
                                    appState.libraryItem == LibraryItem.VibeArea -> "vibe_area:${appState.activeEditorToolId}"
                                    appState.libraryItem == LibraryItem.ExternalFtp -> "external_ftp"
                                    else -> "explorer_files"
                                }
                            }

                            AnimatedContent(
                                targetState = contentKey,
                                transitionSpec = {
                                    fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(140))
                                },
                                label = "ExplorerMainContentTransition"
                            ) { stateKey ->
                                when {
                                    stateKey == "new_tab_hub" -> {
                                        com.troikoss.continuum_explorer.ui.components.NewTabHubScreen(
                                            appState = appState,
                                            onMenuClick = onMenuClick,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    stateKey.startsWith("viewer:") && appState.viewingFile != null -> {
                                        com.troikoss.continuum_explorer.ui.components.ViewOnlyFileViewer(
                                            file = appState.viewingFile!!,
                                            appState = appState,
                                            startInEditMode = appState.openInEditMode,
                                            onClose = { appState.closeViewerOrReturnToOrigin() },
                                            onMenuClick = onMenuClick,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    stateKey == "ftp_server" -> com.troikoss.continuum_explorer.ui.components.FtpServerSettingsPanel(
                                        appState = appState,
                                        onMenuClick = onMenuClick
                                    )
                                    stateKey.startsWith("vibe_area:") -> {
                                        when (appState.activeEditorToolId) {
                                            "file_converter" -> {
                                                com.troikoss.continuum_explorer.ui.converter.FileConverterScreen(
                                                    appState = appState,
                                                    onBack = {
                                                        if (appState.isDedicatedViewerTab && appState.onCloseCurrentTabAndReturnToOrigin != null) {
                                                            appState.onCloseCurrentTabAndReturnToOrigin?.invoke()
                                                        } else {
                                                            appState.activeEditorToolId = null
                                                            appState.activeEditorToolTitle = null
                                                        }
                                                    },
                                                    onMenuClick = onMenuClick,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                            null -> {
                                                com.troikoss.continuum_explorer.ui.components.VibeAreaScreen(
                                                    appState = appState,
                                                    onMenuClick = onMenuClick
                                                )
                                            }
                                            else -> {
                                                com.troikoss.continuum_explorer.ui.editor.EditorContainer(
                                                    editorToolId = appState.activeEditorToolId,
                                                    appState = appState,
                                                    onMenuClick = onMenuClick,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                        }
                                    }
                                    stateKey == "external_ftp" -> com.troikoss.continuum_explorer.ui.components.ExternalFtpViewerPanel(
                                        appState = appState,
                                        onMenuClick = onMenuClick
                                    )
                                    else -> FileContent(appState = appState)
                                }
                            }
                        }

                        // Homepage Quick Preview Area (ViewAreaWindow on the right side)
                        if (appState.viewingFile == null && appState.isPreviewPaneVisible && !appState.isPreviewFullScreen) {
                            VerticalResizeHandle(
                                showDivider = false,
                                onResize = { delta ->
                                    appState.previewPaneWidth =
                                        (appState.previewPaneWidth - delta).coerceIn(280.dp, 800.dp)
                                }
                            )
                            Box(
                                modifier = Modifier
                                    .width(appState.previewPaneWidth)
                                    .padding(start = 8.dp)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(12.dp))
                            ) {
                                WorkspacePreviewPane(appState = appState)
                            }
                        }

                        // Details Pane
                        if (appState.viewingFile == null && !appState.isPreviewPaneVisible && screenSize == ScreenSize.LARGE && SettingsManager.detailsMode.value == DetailsMode.PANE) {
                            VerticalResizeHandle(
                                showDivider = false,
                                onResize = { delta ->
                                    appState.appConfigs.detailsPaneWidth =
                                        (appState.appConfigs.detailsPaneWidth - delta).coerceIn(200.dp, 300.dp)
                                    appState.appConfigs.savePaneWidths()
                                }
                            )
                            DetailsPane(
                                appState = appState,
                                modifier = Modifier
                                    .width(detailsPaneWidth)
                                    .padding(start = 8.dp)
                                    .fillMaxHeight()
                            )
                        }
                    }

                    // Details Bar (Bottom) - Borderless Material 3 tonal separation
                    if (appState.viewingFile == null && screenSize == ScreenSize.LARGE && SettingsManager.detailsMode.value == DetailsMode.BAR) {
                        DetailsBar(appState = appState)
                    }
                }
            }
        }
    }
}

private fun navigateToSection(appState: FileExplorerState, context: Context, section: NavSection) {
    val internalRoot = Environment.getExternalStorageDirectory()
    when (section) {
        is NavSection.InternalStorage -> appState.navigateTo(internalRoot, null, newRoot = internalRoot)
        is NavSection.RecycleBin -> {
            val trashDir = File(internalRoot, ".Trash")
            if (!trashDir.exists()) trashDir.mkdirs()
            appState.navigateTo(trashDir, null, newRoot = internalRoot, libraryItem = LibraryItem.RecycleBin)
        }
        is NavSection.Recent -> appState.navigateTo(null, null, libraryItem = LibraryItem.Recent)
        is NavSection.Gallery -> appState.navigateTo(null, null, libraryItem = LibraryItem.Gallery)
        is NavSection.VibeArea -> {
            val mode = SettingsManager.workspaceWindowMode.value
            if (mode == com.troikoss.continuum_explorer.rules.WorkspaceWindowMode.DEX_WINDOWS_TABLET_MOBILE_TABS &&
                WorkspaceWindowController.isDesktopOrDexEnvironment(context)
            ) {
                if (!WorkspaceWindowController.launchSeparateDeXWindow(context, isVibeArea = true)) {
                    appState.onOpenInNewTab?.invoke(
                        UniversalFile(name = "My suite", isDirectory = true, lastModified = 0, length = 0, provider = LocalProvider, providerId = "vibe_area://")
                    ) ?: appState.navigateTo(null, null, libraryItem = LibraryItem.VibeArea)
                }
            } else {
                appState.onOpenInNewTab?.invoke(
                    UniversalFile(name = "My suite", isDirectory = true, lastModified = 0, length = 0, provider = LocalProvider, providerId = "vibe_area://")
                ) ?: appState.navigateTo(null, null, libraryItem = LibraryItem.VibeArea)
            }
        }
        is NavSection.FtpServer -> {
            val mode = SettingsManager.workspaceWindowMode.value
            if (mode == com.troikoss.continuum_explorer.rules.WorkspaceWindowMode.DEX_WINDOWS_TABLET_MOBILE_TABS &&
                WorkspaceWindowController.isDesktopOrDexEnvironment(context)
            ) {
                if (!WorkspaceWindowController.launchSeparateDeXWindow(context, isFtpServer = true)) {
                    appState.onOpenInNewTab?.invoke(
                        UniversalFile(name = "Hosting", isDirectory = true, lastModified = 0, length = 0, provider = LocalProvider, providerId = "ftp_server://")
                    ) ?: appState.navigateTo(null, null, libraryItem = LibraryItem.FtpServer)
                }
            } else {
                appState.onOpenInNewTab?.invoke(
                    UniversalFile(name = "Hosting", isDirectory = true, lastModified = 0, length = 0, provider = LocalProvider, providerId = "ftp_server://")
                ) ?: appState.navigateTo(null, null, libraryItem = LibraryItem.FtpServer)
            }
        }
        is NavSection.ExternalFtp -> {
            appState.onOpenInNewTab?.invoke(
                UniversalFile(name = "External FTP", isDirectory = true, lastModified = 0, length = 0, provider = LocalProvider, providerId = "external_ftp://")
            ) ?: appState.navigateTo(null, null, libraryItem = LibraryItem.ExternalFtp)
        }
        is NavSection.BookmarkFolder -> appState.navigateTo(File(section.path), null)
        is NavSection.NetworkStorage -> {
            val conn = appState.appConfigs.networkConnections.find { it.id == section.connectionId } ?: return
            val provider = StorageProviders.network(conn)
            appState.navigateTo(
                newPath = null, newUri = null,
                networkProvider = provider, networkId = provider.rootId(),
                networkConnectionId = conn.id,
                addToHistory = true,
            )
        }
        is NavSection.RemovableVolume -> {
            val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
            val volumes = storageManager.storageVolumes
            val volumeIndex = section.volumeIndex

            if (volumeIndex < volumes.size) {
                val volume = volumes[volumeIndex]
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    volume.directory?.let { appState.navigateTo(it, null, newRoot = it) }
                } else {
                    val externalDirs = context.getExternalFilesDirs(null)
                    if (volumeIndex < externalDirs.size) {
                        externalDirs[volumeIndex]?.let { dir ->
                            val root = File(dir.absolutePath.split("/Android")[0])
                            appState.navigateTo(root, null, newRoot = root)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WorkspacePreviewPane(
    appState: FileExplorerState,
    modifier: Modifier = Modifier
) {
    val previewFile = appState.previewFile

    if (previewFile != null) {
        FilePreviewer(
            file = previewFile,
            appState = appState,
            isFullScreen = appState.isPreviewFullScreen,
            onFullScreenToggle = { full ->
                appState.isPreviewFullScreen = full
            },
            onClose = {
                appState.closePreview()
            },
            modifier = modifier
        )
    } else {
        FilePreviewerPlaceholder(
            onClose = { appState.closePreview() },
            modifier = modifier
        )
    }
}
