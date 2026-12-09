package com.troikoss.continuum_explorer.server.omnios

import android.annotation.SuppressLint
import android.app.Presentation
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import java.lang.ref.WeakReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ExternalDisplayInfo(
    val displayId: Int,
    val name: String,
    val width: Int,
    val height: Int,
    val refreshRateHz: Float,
    val isPresentationCapable: Boolean
)

/**
 * Manages Wired (USB-C DisplayPort / HDMI secondary Presentation) and Wireless Display
 * (Miracast / Android System Cast) projection for OmniOS.
 *
 * Neither Wired Cast nor Wireless Display requires an extra approval barrier.
 */
object OmniOSDisplayProjectionManager {
    private const val TAG = "OmniOSDisplayProjection"

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var displayManager: DisplayManager? = null

    @Volatile
    private var displayListener: DisplayManager.DisplayListener? = null

    @Volatile
    private var activePresentation: OmniOSExternalPresentation? = null

    @Volatile
    private var appContextRef: WeakReference<Context>? = null

    @Volatile
    private var armedPresentationContextRef: WeakReference<Context>? = null

    @Volatile
    private var armedPresentationPort: Int = OmniOSHostServer.activePort

    @Volatile
    private var autoAttachOnNextDisplay: Boolean = false

    private val _externalDisplays = MutableStateFlow<List<ExternalDisplayInfo>>(emptyList())
    val externalDisplays: StateFlow<List<ExternalDisplayInfo>> = _externalDisplays.asStateFlow()

    private val _activeProjectedDisplayId = MutableStateFlow<Int?>(null)
    val activeProjectedDisplayId: StateFlow<Int?> = _activeProjectedDisplayId.asStateFlow()

    /**
     * Arms instant Presentation takeover so the millisecond a Wireless TV (Miracast / Smart View)
     * or Virtual ADB Display connects, OmniOS claims it directly with the clean Stage 1 waiting screen
     * without showing mirrored phone UI on the TV.
     */
    fun armAutoAttachForExternalDisplay(context: Context, port: Int) {
        armedPresentationContextRef = WeakReference(context)
        armedPresentationPort = port
        autoAttachOnNextDisplay = true
    }

    fun disarmAutoAttach() {
        autoAttachOnNextDisplay = false
    }

    fun init(context: Context) {
        appContextRef = WeakReference(context.applicationContext)
        if (displayManager != null) {
            refreshExternalDisplays()
            return
        }
        val dm = context.applicationContext.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return
        displayManager = dm

        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {
                refreshExternalDisplays()
                if (displayId != Display.DEFAULT_DISPLAY) {
                    val activeMethod = OmniOSAdminConfigStore.settings.value.activeCastMethod
                    val shouldAutoAttach = autoAttachOnNextDisplay ||
                        (OmniOSHostServer.isRunning && (activeMethod == "wireless" || activeMethod == "wired"))
                    if (shouldAutoAttach && _activeProjectedDisplayId.value == null) {
                        val ctx = armedPresentationContextRef?.get() ?: appContextRef?.get()
                        if (ctx != null) {
                            val targetPort = if (OmniOSHostServer.isRunning) OmniOSHostServer.activePort else armedPresentationPort
                            startWiredProjection(ctx, displayId, targetPort)
                            autoAttachOnNextDisplay = false
                            return
                        }
                    }
                    if (OmniOSHostServer.isRunning) {
                        OmniOSStateEngine.notifyRemoteDisplayConnected(isBuiltInPreview = false)
                    }
                }
            }

            override fun onDisplayRemoved(displayId: Int) {
                if (_activeProjectedDisplayId.value == displayId) {
                    stopWiredProjection()
                }
                refreshExternalDisplays()
            }

            override fun onDisplayChanged(displayId: Int) {
                refreshExternalDisplays()
            }
        }
        displayListener = listener
        dm.registerDisplayListener(listener, mainHandler)
        refreshExternalDisplays()
    }

    fun refreshExternalDisplays() {
        val dm = displayManager ?: return
        val presentationIds = dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
            .map { it.displayId }
            .toSet()

        val externals = dm.displays
            .filter { it.displayId != Display.DEFAULT_DISPLAY }
            .map { display ->
                val mode = display.mode
                ExternalDisplayInfo(
                    displayId = display.displayId,
                    name = display.name?.takeIf { it.isNotBlank() } ?: "External Display #${display.displayId}",
                    width = mode?.physicalWidth ?: 1920,
                    height = mode?.physicalHeight ?: 1080,
                    refreshRateHz = mode?.refreshRate ?: display.refreshRate,
                    isPresentationCapable = display.displayId in presentationIds
                )
            }

        _externalDisplays.value = externals
    }

    /**
     * Projects the OmniOS desktop directly onto an attached USB-C / HDMI / Wireless Presentation
     * display with zero approval gate and 100% edge-to-edge full-screen coverage.
     */
    fun startWiredProjection(
        activityContext: Context,
        displayId: Int,
        port: Int = OmniOSHostServer.activePort,
        onResult: ((Result<Unit>) -> Unit)? = null
    ) {
        val dm = displayManager ?: (activityContext.applicationContext.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)
        val targetDisplay = dm?.getDisplay(displayId)
        if (targetDisplay == null) {
            onResult?.invoke(Result.failure(IllegalStateException("Display #$displayId is no longer connected")))
            return
        }

        val preset = OmniOSAdminConfigStore.settings.value.resolutionPreset
        val physW = targetDisplay.mode?.physicalWidth ?: 1920
        val physH = targetDisplay.mode?.physicalHeight ?: 1080
        val url = "http://127.0.0.1:$port/?mode=wired_display&res=${preset.id}&w=$physW&h=$physH"
        mainHandler.post {
            try {
                dismissActivePresentationOnMain()
                val presentation = OmniOSExternalPresentation(activityContext, targetDisplay, url)
                presentation.setOnDismissListener {
                    if (activePresentation === presentation) {
                        presentation.releaseWebView()
                        activePresentation = null
                        _activeProjectedDisplayId.value = null
                    }
                }
                presentation.show()
                activePresentation = presentation
                _activeProjectedDisplayId.value = displayId
                OmniOSStateEngine.notifyRemoteDisplayConnected(isBuiltInPreview = false)
                Log.i(TAG, "Started wired/wireless Presentation on display #$displayId (${targetDisplay.name})")
                onResult?.invoke(Result.success(Unit))
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start wired presentation: ${e.message}", e)
                _activeProjectedDisplayId.value = null
                onResult?.invoke(Result.failure(e))
            }
        }
    }

    fun stopWiredProjection() {
        mainHandler.post {
            dismissActivePresentationOnMain()
        }
    }

    private fun dismissActivePresentationOnMain() {
        val current = activePresentation
        activePresentation = null
        _activeProjectedDisplayId.value = null
        try {
            current?.releaseWebView()
            current?.dismiss()
        } catch (_: Exception) {}
    }

    /**
     * Opens the system Wireless Display / Miracast / Cast picker (no app approval required).
     */
    fun openWirelessDisplaySettings(context: Context): Boolean {
        val candidates = listOf(
            Intent(Settings.ACTION_CAST_SETTINGS),
            Intent("android.settings.WIFI_DISPLAY_SETTINGS"),
            Intent(Settings.ACTION_DISPLAY_SETTINGS)
        )
        for (intent in candidates) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return true
            } catch (_: Exception) {
                // Try next fallback
            }
        }
        return false
    }

    /**
     * Generates the USB ADB reverse command for wired PC/desktop browser casting over USB-C.
     */
    fun getAdbReverseCommand(port: Int = OmniOSHostServer.activePort): String {
        return "adb reverse tcp:$port tcp:$port"
    }

    /**
     * Generates the USB ADB forward command (Phone Host -> PC Browser at http://127.0.0.1:port).
     */
    fun getAdbForwardCommand(port: Int = OmniOSHostServer.activePort): String {
        return "adb forward tcp:$port tcp:$port"
    }

    /**
     * Generates the ADB command to create a virtual 2nd hardware display on Android (`overlay_display_devices`).
     */
    fun getAdbVirtualDisplayCommand(spec: String = OmniOSAdminConfigStore.settings.value.resolutionPreset.adbSpec): String {
        val clean = spec.ifBlank { OmniOSAdminConfigStore.settings.value.resolutionPreset.adbSpec }
        return "adb shell settings put global overlay_display_devices $clean"
    }

    /**
     * Generates the ADB command to remove virtual secondary displays.
     */
    fun getAdbResetVirtualDisplayCommand(): String {
        return "adb shell settings put global overlay_display_devices none"
    }

    /**
     * Generates the scrcpy command to stream a specific secondary display ID to a PC/Mac over USB
     * while the Android host screen remains an independent OLED Touchpad & Physical Keyboard.
     */
    fun getScrcpySecondScreenCommand(displayId: Int = 2): String {
        return "scrcpy --display-id=$displayId -b 16M --max-fps=60"
    }

    /**
     * Attempts to directly create or clear an Android virtual secondary display (`overlay_display_devices`)
     * if `WRITE_SECURE_SETTINGS` was granted via ADB (`adb shell pm grant com.omni.syncbridge android.permission.WRITE_SECURE_SETTINGS`).
     * Returns true if applied directly on-device, or false if the user needs to run the ADB command from PC/LADB.
     */
    fun trySetVirtualSecondaryDisplayDirect(context: Context, spec: String?): Boolean {
        return try {
            val value = if (spec.isNullOrBlank() || spec == "none") null else spec
            Settings.Global.putString(context.contentResolver, "overlay_display_devices", value)
            mainHandler.postDelayed({ refreshExternalDisplays() }, 400L)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Enforces mutually exclusive casting methods (`"web"`, `"wireless"`, `"wired"`, `"receiver"`, `"builtin"`).
     * Switching to a new method automatically stops any incompatible active display projection or outbound invite.
     */
    fun selectExclusiveCastMethod(method: String) {
        val normalized = method.lowercase().trim()
        val prev = OmniOSAdminConfigStore.settings.value.activeCastMethod
        if (prev != normalized) {
            if (normalized != "wired" && normalized != "wireless") {
                stopWiredProjection()
            }
            if (normalized != "receiver") {
                OmniOSPairingManager.resetOutboundInviteState()
            }
            OmniOSAdminConfigStore.setActiveCastMethod(normalized)
        }
    }

    private class OmniOSExternalPresentation(
        outerContext: Context,
        display: Display,
        private val targetUrl: String
    ) : Presentation(outerContext, display, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {

        private var webView: WebView? = null

        @SuppressLint("SetJavaScriptEnabled")
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            val root = FrameLayout(context).apply {
                setBackgroundColor(Color.BLACK)
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }

            val wv = WebView(context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(Color.BLACK)
                setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
                isFocusable = true
                isFocusableInTouchMode = true
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    useWideViewPort = true
                    loadWithOverviewMode = false
                    textZoom = 100
                    builtInZoomControls = false
                    displayZoomControls = false
                    cacheMode = WebSettings.LOAD_NO_CACHE
                }
                var retries = 0
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        retries = 0
                        view?.requestFocus()
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?
                    ) {
                        if (request?.isForMainFrame == true && retries < 6 && webView != null) {
                            retries++
                            view?.postDelayed({
                                if (webView != null) {
                                    view.loadUrl(targetUrl)
                                }
                            }, 350L)
                        }
                    }

                    override fun onRenderProcessGone(
                        view: WebView?,
                        detail: android.webkit.RenderProcessGoneDetail?
                    ): Boolean {
                        Log.w(TAG, "External Presentation WebView renderer crashed; reloading safely")
                        view?.postDelayed({
                            if (webView != null) {
                                view.loadUrl(targetUrl)
                            }
                        }, 250L)
                        return true
                    }
                }
                webChromeClient = WebChromeClient()
                loadUrl(targetUrl)
            }

            webView = wv
            root.addView(wv)
            setContentView(root)
            applyFullBleedWindowBounds()
        }

        override fun onStart() {
            super.onStart()
            applyFullBleedWindowBounds()
        }

        private fun applyFullBleedWindowBounds() {
            window?.apply {
                setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.BLACK))
                decorView.setPadding(0, 0, 0, 0)
                addFlags(
                    android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN
                        or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        or android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                )
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    attributes = attributes.apply {
                        layoutInDisplayCutoutMode =
                            android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                @Suppress("DEPRECATION")
                decorView.systemUiVisibility = (
                    android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        or android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        or android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        or android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                        or android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    )
            }
        }

        fun releaseWebView() {
            try {
                webView?.stopLoading()
                webView?.destroy()
            } catch (_: Exception) {}
            webView = null
        }
    }
}
