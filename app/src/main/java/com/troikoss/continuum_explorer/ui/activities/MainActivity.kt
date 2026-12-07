package com.troikoss.continuum_explorer.ui.activities

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.net.toUri
import com.troikoss.continuum_explorer.ui.FileExplorer
import com.troikoss.continuum_explorer.ui.theme.FileExplorerTheme
import com.troikoss.continuum_explorer.utils.GlobalEvents
import com.troikoss.continuum_explorer.utils.PermissionCoordinator
import java.io.File

/**
 * Primary entry point for the Continuum Explorer application.
 * Handles lifecycle, serialized runtime permissions, and sets up the Compose UI.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var permissionCoordinator: PermissionCoordinator
    private var lastResumeRefreshMs: Long = 0L
    private var lastRootModifiedStamp: Long = 0L

    private val manageAllFilesLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            GlobalEvents.triggerRefresh()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        System.setProperty("log4j2.StatusLogger.level", "OFF")
        System.setProperty("org.apache.logging.log4j.simplelog.StatusLogger.level", "OFF")
        super.onCreate(savedInstanceState)

        // Register serialized PermissionCoordinator BEFORE activity reaches STARTED state
        permissionCoordinator = PermissionCoordinator(this) {
            GlobalEvents.triggerRefresh()
        }

        val initialZipUri = if (intent?.action == Intent.ACTION_VIEW) intent.data else null
        val rawPath = intent?.getStringExtra("shortcut_path")
        val shortcutPath = if (rawPath != null && !File(rawPath).exists()) {
            Toast.makeText(this, "Folder does not exist: $rawPath", Toast.LENGTH_SHORT).show()
            null
        } else {
            rawPath
        }
        val shortcutSafUri = intent?.getStringExtra("shortcut_saf_uri")
        val shortcutNetworkId = intent?.getStringExtra("shortcut_network_id")
        handleOmniOSNotificationIntent(intent)

        enableEdgeToEdge()

        setContent {
            FileExplorerTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxSize()) {
                        FileExplorer(
                            initialPath = shortcutPath,
                            initialUri = shortcutSafUri,
                            initialArchiveUri = initialZipUri,
                            initialNetworkConnectionId = shortcutNetworkId
                        )
                        com.troikoss.continuum_explorer.ui.components.hosting.OmniOSRemoteControlOverlays()
                    }
                }
            }
        }

        com.troikoss.continuum_explorer.server.omnios.OmniOSHostFrameStreamEngine.registerHostActivity(this)

        // Defer runtime permission check until after the first UI frame renders
        window.decorView.post {
            requestStorageAndNotificationPermissions()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOmniOSNotificationIntent(intent)
    }

    private fun handleOmniOSNotificationIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(com.troikoss.continuum_explorer.server.ContinuumHubService.EXTRA_OPEN_OMNIOS_TOUCHPAD, false)) {
            com.troikoss.continuum_explorer.server.omnios.OmniOSStateEngine.setTouchpadFullScreenVisible(true)
        }
        if (intent.getBooleanExtra(com.troikoss.continuum_explorer.server.ContinuumHubService.EXTRA_OPEN_OMNIOS_PIP, false)) {
            com.troikoss.continuum_explorer.server.omnios.OmniOSStateEngine.setTouchpadFullScreenVisible(false)
            com.troikoss.continuum_explorer.server.omnios.OmniOSStateEngine.setFloatingPipBubbleVisible(true)
        }
    }

    override fun onResume() {
        super.onResume()
        com.troikoss.continuum_explorer.server.omnios.OmniOSHostFrameStreamEngine.registerHostActivity(this)
        val now = System.currentTimeMillis()
        val rootDir = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        val currentRootMod = runCatching { rootDir?.lastModified() ?: 0L }.getOrDefault(0L)
        if (lastResumeRefreshMs == 0L) {
            lastResumeRefreshMs = now
            lastRootModifiedStamp = currentRootMod
            return
        }
        // Only trigger filesystem reload if root mtime changed or user returned after >15s away
        if (currentRootMod != lastRootModifiedStamp || (now - lastResumeRefreshMs) > 15_000L) {
            lastResumeRefreshMs = now
            lastRootModifiedStamp = currentRootMod
            GlobalEvents.triggerRefresh()
        }
    }

    override fun onDestroy() {
        com.troikoss.continuum_explorer.server.omnios.OmniOSHostFrameStreamEngine.unregisterHostActivity(this)
        super.onDestroy()
    }

    /**
     * Requests storage and notification permissions without ever launching two permission dialogs simultaneously.
     */
    private fun requestStorageAndNotificationPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                try {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        "package:$packageName".toUri()
                    )
                    manageAllFilesLauncher.launch(intent)
                } catch (e: Exception) {
                    Log.w("MainActivity", "App-specific all-files intent unavailable, using fallback", e)
                    val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    manageAllFilesLauncher.launch(intent)
                }
            }
        }
        // Single serialized batch request for READ_MEDIA_* and POST_NOTIFICATIONS
        permissionCoordinator.requestStartupPermissionsIfNeeded()
    }
}