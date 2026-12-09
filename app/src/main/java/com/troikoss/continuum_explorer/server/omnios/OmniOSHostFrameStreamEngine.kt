package com.troikoss.continuum_explorer.server.omnios

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.pdf.PdfRenderer
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

/**
 * Hardware-Accelerated Android Host Frame Streaming Engine.
 *
 * Architecture:
 * 1. Zero-Copy GPU Hardware H.264 (AVC) Pipeline:
 *    Mounts a 160 dpi (1.0x desktop CSS scale) hardware-accelerated WebView inside an off-screen
 *    VirtualDisplay + Presentation and feeds the VirtualDisplay directly into a MediaCodec
 *    hardware H.264 encoder InputSurface. Emits Annex-B NAL packets prefixed with [0x48, flags]
 *    for ultra-low-latency WebCodecs VideoDecoder playback on the receiver browser.
 *    When the page is static, the GPU does not swap buffers and MediaCodec encodes 0 FPS (0% CPU).
 * 2. Automatic Binary JPEG Fallback:
 *    If a receiver browser lacks WebCodecs VideoDecoder (or requests JPEG mode), seamlessly
 *    attaches an ImageReader surface to the VirtualDisplay and streams binary JPEG frames.
 * 3. Background Power & Visibility Hibernation:
 *    Automatically pauses WebView timers/rendering when no active viewer is connected or when
 *    the receiver window/tab is minimized/hidden, reducing background host CPU usage to near zero.
 */
object OmniOSHostFrameStreamEngine {
    private const val TAG = "OmniOSHostFrameEngine"
    private const val DESKTOP_DENSITY_DPI = DisplayMetrics.DENSITY_MEDIUM // 160 dpi => 1.0x CSS scale
    private const val H264_MAGIC_BYTE: Byte = 0x48 // 'H'
    private const val H264_FLAG_DELTA: Byte = 0x00
    private const val H264_FLAG_KEYFRAME: Byte = 0x01

    private const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
    private const val MOBILE_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"

    private val mainHandler = Handler(Looper.getMainLooper())
    private val captureThread = HandlerThread("OmniOS-FrameCapture", Process.THREAD_PRIORITY_MORE_FAVORABLE).apply {
        start()
    }
    private val captureHandler = Handler(captureThread.looper)
    private val encodeExecutor = Executors.newFixedThreadPool(2)

    private val sessions = ConcurrentHashMap<String, LiveHostSession>()
    private val sessionSeq = AtomicLong(1L)

    @Volatile
    private var hostActivityRef: WeakReference<Activity>? = null

    fun registerHostActivity(activity: Activity) {
        hostActivityRef = WeakReference(activity)
    }

    fun unregisterHostActivity(activity: Activity) {
        val cur = hostActivityRef?.get()
        if (cur === activity) {
            hostActivityRef = null
        }
    }

    data class LiveSessionStatus(
        val sessionId: String,
        val mode: String, // "web" | "miniapp" | "pdf"
        val url: String,
        val title: String,
        val width: Int,
        val height: Int,
        val canGoBack: Boolean = false,
        val canGoForward: Boolean = false,
        val isLoading: Boolean = false,
        val progress: Int = 100,
        val desktopMode: Boolean = true,
        val hardwareAccelerated: Boolean = true,
        val codec: String = "h264",
        val hibernated: Boolean = false,
        val pageZoomPercent: Int = 100,
        val findMatches: Int = 0,
        val findActiveIndex: Int = 0,
        val page: Int = 0,
        val pageCount: Int = 0,
        val zoom: Float = 1.0f,
        val rotation: Int = 0,
        val pdfTheme: String = "day",
        val fitMode: String = "width",
        val frameSeq: Long = 0L
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("sessionId", sessionId)
            put("mode", mode)
            put("url", url)
            put("title", title)
            put("width", width)
            put("height", height)
            put("canGoBack", canGoBack)
            put("canGoForward", canGoForward)
            put("isLoading", isLoading)
            put("progress", progress)
            put("desktopMode", desktopMode)
            put("hardwareAccelerated", hardwareAccelerated)
            put("codec", codec)
            put("hibernated", hibernated)
            put("pageZoomPercent", pageZoomPercent)
            put("findMatches", findMatches)
            put("findActiveIndex", findActiveIndex)
            put("page", page)
            put("pageCount", pageCount)
            put("zoom", zoom.toDouble())
            put("rotation", rotation)
            put("pdfTheme", pdfTheme)
            put("fitMode", fitMode)
            put("frameSeq", frameSeq)
        }
    }

    private class OffscreenWebPresentation(
        outerContext: Context,
        display: Display,
        val rootContainer: FrameLayout,
        private val useOverlayWindowType: Boolean
    ) : Presentation(outerContext, display, android.R.style.Theme_Material_Light_NoActionBar) {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            window?.apply {
                if (useOverlayWindowType && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
                }
                addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
                addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
                addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
                setDimAmount(0f)
                setBackgroundDrawableResource(android.R.color.white)
            }
            setContentView(
                rootContainer,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }
    }

    private class LiveHostSession(
        val sessionId: String,
        val mode: String,
        @Volatile var width: Int,
        @Volatile var height: Int
    ) {
        @Volatile var currentUrl: String = ""
        @Volatile var currentTitle: String = ""
        @Volatile var canGoBack: Boolean = false
        @Volatile var canGoForward: Boolean = false
        @Volatile var isLoading: Boolean = false
        @Volatile var progress: Int = 100
        @Volatile var desktopMode: Boolean = true
        @Volatile var hardwareAccelerated: Boolean = false
        @Volatile var preferH264: Boolean = true
        @Volatile var h264Active: Boolean = false
        @Volatile var isHibernated: Boolean = false
        @Volatile var clientVisible: Boolean = true
        @Volatile var pageZoomPercent: Int = 100
        @Volatile var findMatches: Int = 0
        @Volatile var findActiveIndex: Int = 0
        @Volatile var lastTouchedMs: Long = System.currentTimeMillis()
        @Volatile var lastFrameJpeg: ByteArray? = null
        @Volatile var h264ConfigNal: ByteArray? = null
        @Volatile var lastH264KeyframePacket: ByteArray? = null
        @Volatile var frameSeq: Long = 0L
        @Volatile var closed: Boolean = false
        @Volatile var activeDownTime: Long = 0L
        @Volatile var pointerDown: Boolean = false
        @Volatile var lastEncodedMs: Long = 0L
        @Volatile var lastHwFrameMs: Long = 0L

        // WebView + VirtualDisplay + Hardware H.264 / ImageReader pipeline
        var appContext: Context? = null
        var webView: WebView? = null
        var rootContainer: FrameLayout? = null
        var customVideoView: View? = null
        var customViewCallback: WebChromeClient.CustomViewCallback? = null
        var presentation: OffscreenWebPresentation? = null
        var virtualDisplay: VirtualDisplay? = null

        // Hardware MediaCodec H.264 encoder
        var h264Encoder: MediaCodec? = null
        var h264InputSurface: Surface? = null
        val encoderLock = Any()

        // ImageReader JPEG fallback
        var imageReader: ImageReader? = null
        var hwCopyBitmap: Bitmap? = null
        var softwareBitmap: Bitmap? = null
        var softwareCanvas: Canvas? = null
        val readerLock = Any()
        val encodingInFlight = AtomicBoolean(false)
        val fallbackPumpRunning = AtomicBoolean(false)

        // Real-time binary WS frame listeners & JSON status listeners
        val frameListeners = CopyOnWriteArraySet<(ByteArray) -> Unit>()
        val statusListeners = CopyOnWriteArraySet<(String) -> Unit>()

        // Native PDF backing
        var pdfFile: File? = null
        var pdfPfd: ParcelFileDescriptor? = null
        var pdfRenderer: PdfRenderer? = null
        @Volatile var pdfPage: Int = 0
        @Volatile var pdfPageCount: Int = 0
        @Volatile var pdfZoom: Float = 1.0f
        @Volatile var pdfRotation: Int = 0
        @Volatile var pdfTheme: String = "day"
        @Volatile var pdfFitMode: String = "width"
        @Volatile var pdfPanX: Float = 0f
        @Volatile var pdfPanY: Float = 0f
        val pdfLock = Any()

        fun publishBinaryFrame(packet: ByteArray, isJpeg: Boolean) {
            if (closed) return
            if (isJpeg) {
                lastFrameJpeg = packet
            }
            frameSeq++
            for (listener in frameListeners) {
                try {
                    listener(packet)
                } catch (_: Throwable) {
                }
            }
        }

        fun publishStatusUpdate() {
            if (closed || statusListeners.isEmpty()) return
            val payload = JSONObject().apply {
                put("kind", "status")
                put("status", toStatus().toJson())
            }.toString()
            for (listener in statusListeners) {
                try {
                    listener(payload)
                } catch (_: Throwable) {
                }
            }
        }

        fun toStatus(): LiveSessionStatus = LiveSessionStatus(
            sessionId = sessionId,
            mode = mode,
            url = currentUrl,
            title = currentTitle,
            width = width,
            height = height,
            canGoBack = canGoBack,
            canGoForward = canGoForward,
            isLoading = isLoading,
            progress = progress,
            desktopMode = desktopMode,
            hardwareAccelerated = hardwareAccelerated,
            codec = if (h264Active) "h264" else "jpeg",
            hibernated = isHibernated,
            pageZoomPercent = pageZoomPercent,
            findMatches = findMatches,
            findActiveIndex = findActiveIndex,
            page = pdfPage,
            pageCount = pdfPageCount,
            zoom = pdfZoom,
            rotation = pdfRotation,
            pdfTheme = pdfTheme,
            fitMode = pdfFitMode,
            frameSeq = frameSeq
        )
    }

    private fun alignEven(value: Int, minVal: Int, maxVal: Int): Int {
        val clamped = value.coerceIn(minVal, maxVal)
        return clamped and 1.inv()
    }

    private fun clampToActiveResolutionPreset(width: Int, height: Int): Pair<Int, Int> {
        val preset = OmniOSAdminConfigStore.settings.value.resolutionPreset
        val maxW = preset.streamMaxWidth.coerceIn(640, 1920)
        val maxH = preset.streamMaxHeight.coerceIn(360, 1200)
        var targetW = width.coerceAtLeast(360)
        var targetH = height.coerceAtLeast(260)
        if (targetW > maxW || targetH > maxH) {
            val ratio = minOf(maxW.toFloat() / targetW.toFloat(), maxH.toFloat() / targetH.toFloat())
            targetW = (targetW * ratio).toInt()
            targetH = (targetH * ratio).toInt()
        }
        return alignEven(targetW, 360, maxW) to alignEven(targetH, 260, maxH)
    }

    /**
     * Re-caps any active live streaming sessions when the host changes the Projection Resolution preset.
     */
    fun applyProjectionResolutionPreset(preset: OmniOSResolutionPreset) {
        val maxW = preset.streamMaxWidth.coerceIn(640, 1920)
        val maxH = preset.streamMaxHeight.coerceIn(360, 1200)
        for (session in sessions.values) {
            if (session.closed || session.mode == "pdf") continue
            if (session.width > maxW || session.height > maxH) {
                val (nw, nh) = clampToActiveResolutionPreset(session.width, session.height)
                mainHandler.post {
                    if (!session.closed) {
                        resizeWebSessionInternal(session, nw, nh)
                    }
                }
            }
        }
    }

    fun addFrameListener(
        sessionId: String,
        listener: (ByteArray) -> Unit,
        statusListener: ((String) -> Unit)? = null,
        preferCodec: String = "h264"
    ): Boolean {
        val s = sessions[sessionId] ?: return false
        if (s.closed) return false
        s.lastTouchedMs = System.currentTimeMillis()
        s.clientVisible = true
        if (s.isHibernated) {
            setSessionHibernated(s, false)
        }

        if (s.mode != "pdf") {
            val clientWantsH264 = preferCodec.equals("h264", ignoreCase = true)
            if (!clientWantsH264 && s.h264Active) {
                switchSessionCodecSurface(s, useH264 = false)
            } else if (clientWantsH264 && !s.h264Active && s.hardwareAccelerated && s.preferH264) {
                switchSessionCodecSurface(s, useH264 = true)
            }
        }

        s.frameListeners.add(listener)
        if (statusListener != null) {
            s.statusListeners.add(statusListener)
            try {
                statusListener(
                    JSONObject().apply {
                        put("kind", "status")
                        put("status", s.toStatus().toJson())
                    }.toString()
                )
            } catch (_: Throwable) {}
        }

        if (s.h264Active) {
            s.lastH264KeyframePacket?.let { keyPacket ->
                try {
                    listener(keyPacket)
                } catch (_: Throwable) {}
            }
            requestH264SyncFrame(s)
            mainHandler.post { s.webView?.postInvalidateOnAnimation() }
        } else {
            s.lastFrameJpeg?.let { existing ->
                try {
                    listener(existing)
                } catch (_: Throwable) {}
            } ?: run {
                if (s.mode == "pdf") {
                    renderPdfFrame(s)
                } else {
                    triggerWebFrameRefresh(s)
                }
            }
        }
        return true
    }

    fun removeFrameListener(
        sessionId: String,
        listener: (ByteArray) -> Unit,
        statusListener: ((String) -> Unit)? = null
    ) {
        val s = sessions[sessionId] ?: return
        s.frameListeners.remove(listener)
        if (statusListener != null) {
            s.statusListeners.remove(statusListener)
        }
    }

    fun openOrUpdateSession(
        context: Context,
        requestedSessionId: String?,
        mode: String,
        urlOrPath: String,
        width: Int = 1280,
        height: Int = 720,
        preferCodec: String = "h264"
    ): LiveSessionStatus {
        val (safeW, safeH) = clampToActiveResolutionPreset(width, height)
        val wantH264 = mode != "pdf" && preferCodec.equals("h264", ignoreCase = true)
        val sid = requestedSessionId?.trim()?.takeIf { it.isNotEmpty() }
            ?: "host-live-${sessionSeq.getAndIncrement()}"

        val existing = sessions[sid]
        if (existing != null && !existing.closed && existing.mode == mode) {
            existing.lastTouchedMs = System.currentTimeMillis()
            existing.preferH264 = wantH264
            if (existing.isHibernated) {
                setSessionHibernated(existing, false)
            }
            if (mode == "pdf") {
                if (abs(existing.width - safeW) >= 4 || abs(existing.height - safeH) >= 4) {
                    existing.width = safeW
                    existing.height = safeH
                }
                if (urlOrPath.isNotBlank() && existing.pdfFile?.absolutePath != urlOrPath) {
                    openPdfInSession(existing, File(urlOrPath))
                } else {
                    renderPdfFrame(existing)
                }
            } else {
                if (wantH264 != existing.h264Active && existing.hardwareAccelerated) {
                    switchSessionCodecSurface(existing, useH264 = wantH264)
                }
                resizeWebSessionIfNeeded(existing, safeW, safeH)
                if (urlOrPath.isNotBlank()) {
                    navigateWebSession(existing, urlOrPath)
                }
            }
            return existing.toStatus()
        }

        if (existing != null) {
            closeSession(sid)
        }

        if (sessions.size >= 6) {
            sessions.values
                .sortedWith(compareByDescending<LiveHostSession> { it.isHibernated }.thenBy { it.lastTouchedMs })
                .firstOrNull()
                ?.let { oldest -> closeSession(oldest.sessionId) }
        }

        val session = LiveHostSession(
            sessionId = sid,
            mode = mode,
            width = safeW,
            height = safeH
        ).apply {
            appContext = context.applicationContext
            preferH264 = wantH264
        }
        sessions[sid] = session

        if (mode == "pdf") {
            openPdfInSession(session, File(urlOrPath))
        } else {
            initWebViewSession(context.applicationContext, session, urlOrPath)
        }
        return session.toStatus()
    }

    fun getStatus(sessionId: String): LiveSessionStatus? {
        val s = sessions[sessionId] ?: return null
        if (s.closed) return null
        return s.toStatus()
    }

    fun getLatestFrame(sessionId: String): ByteArray? {
        val s = sessions[sessionId] ?: return null
        if (s.closed) return null
        s.lastTouchedMs = System.currentTimeMillis()
        if (s.lastFrameJpeg == null) {
            if (s.mode == "pdf") {
                renderPdfFrame(s)
            } else {
                captureSoftwareFrameAsync(s)
            }
        }
        return s.lastFrameJpeg
    }

    fun navigate(sessionId: String, urlOrQuery: String): LiveSessionStatus? {
        val s = sessions[sessionId] ?: return null
        if (s.closed) return null
        s.lastTouchedMs = System.currentTimeMillis()
        if (s.isHibernated) setSessionHibernated(s, false)
        if (s.mode == "pdf") {
            openPdfInSession(s, File(urlOrQuery))
        } else {
            navigateWebSession(s, urlOrQuery)
        }
        s.publishStatusUpdate()
        return s.toStatus()
    }

    fun performAction(sessionId: String, action: String, payload: JSONObject): LiveSessionStatus? {
        val s = sessions[sessionId] ?: return null
        if (s.closed) return null
        s.lastTouchedMs = System.currentTimeMillis()

        when (action) {
            "set_visible" -> {
                val visible = payload.optBoolean("visible", true)
                s.clientVisible = visible
                if (visible && s.isHibernated) {
                    setSessionHibernated(s, false)
                } else if (!visible && !s.isHibernated) {
                    setSessionHibernated(s, true)
                }
                return s.toStatus()
            }
            "prefer_codec" -> {
                val requested = payload.optString("codec", "jpeg")
                val wantH264 = requested.equals("h264", ignoreCase = true)
                s.preferH264 = wantH264
                if (s.mode != "pdf") {
                    switchSessionCodecSurface(s, useH264 = wantH264)
                }
                s.publishStatusUpdate()
                return s.toStatus()
            }
            "request_keyframe" -> {
                if (s.h264Active) {
                    requestH264SyncFrame(s)
                    mainHandler.post { s.webView?.postInvalidateOnAnimation() }
                } else {
                    triggerWebFrameRefresh(s)
                }
                return s.toStatus()
            }
        }

        if (s.isHibernated) {
            setSessionHibernated(s, false)
        }

        if (s.mode == "pdf") {
            when (action) {
                "next_page" -> {
                    if (s.pdfPageCount > 0) {
                        s.pdfPage = (s.pdfPage + 1).coerceAtMost(s.pdfPageCount - 1)
                        s.pdfPanX = 0f
                        s.pdfPanY = 0f
                    }
                }
                "prev_page" -> {
                    if (s.pdfPageCount > 0) {
                        s.pdfPage = (s.pdfPage - 1).coerceAtLeast(0)
                        s.pdfPanX = 0f
                        s.pdfPanY = 0f
                    }
                }
                "goto_page" -> {
                    if (s.pdfPageCount > 0) {
                        val target = payload.optInt("page", s.pdfPage)
                        s.pdfPage = target.coerceIn(0, s.pdfPageCount - 1)
                        s.pdfPanX = 0f
                        s.pdfPanY = 0f
                    }
                }
                "zoom_in" -> s.pdfZoom = (s.pdfZoom + 0.25f).coerceIn(0.5f, 4.0f)
                "zoom_out" -> s.pdfZoom = (s.pdfZoom - 0.25f).coerceIn(0.5f, 4.0f)
                "set_zoom" -> s.pdfZoom = payload.optDouble("zoom", 1.0).toFloat().coerceIn(0.5f, 4.0f)
                "rotate" -> s.pdfRotation = (s.pdfRotation + 90) % 360
                "set_theme" -> s.pdfTheme = payload.optString("theme", "day")
                "set_fit" -> {
                    s.pdfFitMode = payload.optString("fitMode", "width")
                    s.pdfZoom = 1.0f
                    s.pdfPanX = 0f
                    s.pdfPanY = 0f
                }
                "pan" -> {
                    s.pdfPanX = (s.pdfPanX + payload.optDouble("dx", 0.0).toFloat()).coerceIn(-1200f, 1200f)
                    s.pdfPanY = (s.pdfPanY + payload.optDouble("dy", 0.0).toFloat()).coerceIn(-1800f, 1800f)
                }
                "resize" -> {
                    s.width = alignEven(payload.optInt("width", s.width), 360, 1920)
                    s.height = alignEven(payload.optInt("height", s.height), 260, 1200)
                }
            }
            renderPdfFrame(s)
            s.publishStatusUpdate()
            return s.toStatus()
        }

        runOnMainBlocking {
            val wv = s.webView ?: return@runOnMainBlocking
            when (action) {
                "back" -> if (wv.canGoBack()) wv.goBack()
                "forward" -> if (wv.canGoForward()) wv.goForward()
                "reload" -> wv.reload()
                "stop" -> wv.stopLoading()
                "toggle_ua" -> {
                    s.desktopMode = !s.desktopMode
                    wv.settings.userAgentString = if (s.desktopMode) DESKTOP_USER_AGENT else MOBILE_USER_AGENT
                    wv.reload()
                }
                "set_zoom" -> {
                    val z = payload.optInt("zoom", 100).coerceIn(50, 200)
                    s.pageZoomPercent = z
                    wv.settings.textZoom = z
                    wv.evaluateJavascript("document.documentElement.style.zoom='${z}%';", null)
                }
                "zoom_in" -> {
                    val z = (s.pageZoomPercent + 10).coerceIn(50, 200)
                    s.pageZoomPercent = z
                    wv.settings.textZoom = z
                    wv.evaluateJavascript("document.documentElement.style.zoom='${z}%';", null)
                }
                "zoom_out" -> {
                    val z = (s.pageZoomPercent - 10).coerceIn(50, 200)
                    s.pageZoomPercent = z
                    wv.settings.textZoom = z
                    wv.evaluateJavascript("document.documentElement.style.zoom='${z}%';", null)
                }
                "reset_zoom" -> {
                    s.pageZoomPercent = 100
                    wv.settings.textZoom = 100
                    wv.evaluateJavascript("document.documentElement.style.zoom='100%';", null)
                }
                "find_in_page" -> {
                    val query = payload.optString("query", "")
                    if (query.isBlank()) {
                        wv.clearMatches()
                        s.findMatches = 0
                        s.findActiveIndex = 0
                    } else {
                        wv.findAllAsync(query)
                    }
                }
                "find_next" -> {
                    val forward = payload.optBoolean("forward", true)
                    wv.findNext(forward)
                }
                "find_clear" -> {
                    wv.clearMatches()
                    s.findMatches = 0
                    s.findActiveIndex = 0
                }
                "clipboard_paste" -> {
                    val txt = payload.optString("text", "")
                    if (txt.isNotEmpty()) {
                        val escaped = JSONObject.quote(txt)
                        wv.evaluateJavascript(
                            "(function(){var el=document.activeElement;if(el&&(el.tagName==='INPUT'||el.tagName==='TEXTAREA')){var st=el.selectionStart||0,en=el.selectionEnd||st;el.value=el.value.slice(0,st)+$escaped+el.value.slice(en);el.selectionStart=el.selectionEnd=st+$escaped.length;el.dispatchEvent(new Event('input',{bubbles:true}));}else if(el&&el.isContentEditable){document.execCommand('insertText',false,$escaped);}})();",
                            null
                        )
                    }
                }
                "select_all" -> {
                    wv.evaluateJavascript(
                        "(function(){var el=document.activeElement;if(el&&(el.tagName==='INPUT'||el.tagName==='TEXTAREA')){el.select();}else{document.execCommand('selectAll');}})();",
                        null
                    )
                }
                "resize" -> {
                    val (nw, nh) = clampToActiveResolutionPreset(
                        payload.optInt("width", s.width),
                        payload.optInt("height", s.height)
                    )
                    resizeWebSessionInternal(s, nw, nh)
                }
                "scroll_top" -> wv.scrollTo(0, 0)
            }
            s.canGoBack = wv.canGoBack()
            s.canGoForward = wv.canGoForward()
        }
        triggerWebFrameRefresh(s)
        s.publishStatusUpdate()
        return s.toStatus()
    }

    /**
     * Copies (or cuts) the active selection inside the isolated Host WebView, mirrors it to
     * Android's system ClipboardManager, and returns the selected text to the projected desktop.
     */
    fun extractSelectionForClipboard(context: Context, sessionId: String, cut: Boolean = false): String {
        val s = sessions[sessionId] ?: return ""
        if (s.closed || s.mode == "pdf") return ""
        s.lastTouchedMs = System.currentTimeMillis()
        val latch = CountDownLatch(1)
        var captured = ""
        val js = if (cut) {
            """
            (function(){
              var el=document.activeElement;
              if(el&&(el.tagName==='INPUT'||el.tagName==='TEXTAREA')){
                var st=el.selectionStart||0,en=el.selectionEnd||st;
                var sel=el.value.slice(st,en);
                if(sel){
                  el.value=el.value.slice(0,st)+el.value.slice(en);
                  el.selectionStart=el.selectionEnd=st;
                  el.dispatchEvent(new Event('input',{bubbles:true}));
                }
                return sel||'';
              }
              var t=(window.getSelection&&window.getSelection().toString())||'';
              if(t){try{document.execCommand('cut');}catch(e){}}
              return t;
            })();
            """.trimIndent()
        } else {
            """
            (function(){
              var el=document.activeElement;
              if(el&&(el.tagName==='INPUT'||el.tagName==='TEXTAREA')){
                var st=el.selectionStart||0,en=el.selectionEnd||st;
                return el.value.slice(st,en)||'';
              }
              return (window.getSelection&&window.getSelection().toString())||'';
            })();
            """.trimIndent()
        }
        mainHandler.post {
            val wv = s.webView
            if (wv == null) {
                latch.countDown()
                return@post
            }
            try {
                wv.evaluateJavascript(js) { raw ->
                    try {
                        if (raw != null && raw != "null") {
                            captured = org.json.JSONTokener(raw).nextValue()?.toString().orEmpty()
                        }
                    } catch (_: Exception) {}
                    if (captured.isNotEmpty()) {
                        runCatching {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                            cm?.setPrimaryClip(android.content.ClipData.newPlainText("OmniOS Web", captured))
                        }
                    }
                    latch.countDown()
                }
            } catch (_: Throwable) {
                latch.countDown()
            }
        }
        runCatching { latch.await(800, TimeUnit.MILLISECONDS) }
        if (cut) triggerWebFrameRefresh(s)
        return captured
    }

    fun dispatchInput(sessionId: String, input: JSONObject): Boolean {
        val s = sessions[sessionId] ?: return false
        if (s.closed) return false
        s.lastTouchedMs = System.currentTimeMillis()
        if (s.isHibernated) {
            setSessionHibernated(s, false)
        }
        val type = input.optString("type", "")

        if (s.mode == "pdf") {
            when (type) {
                "wheel" -> {
                    val dy = input.optDouble("dy", 0.0).toFloat()
                    if (s.pdfZoom <= 1.05f) {
                        if (dy > 20f && s.pdfPage < s.pdfPageCount - 1) {
                            s.pdfPage++
                        } else if (dy < -20f && s.pdfPage > 0) {
                            s.pdfPage--
                        }
                    } else {
                        s.pdfPanY = (s.pdfPanY - dy).coerceIn(-1800f, 1800f)
                    }
                    renderPdfFrame(s)
                    s.publishStatusUpdate()
                }
                "key" -> {
                    val key = input.optString("key", "")
                    when (key) {
                        "ArrowRight", "PageDown", "ArrowDown", " " -> {
                            if (s.pdfPage < s.pdfPageCount - 1) s.pdfPage++
                            renderPdfFrame(s)
                            s.publishStatusUpdate()
                        }
                        "ArrowLeft", "PageUp", "ArrowUp" -> {
                            if (s.pdfPage > 0) s.pdfPage--
                            renderPdfFrame(s)
                            s.publishStatusUpdate()
                        }
                        "+", "=" -> {
                            s.pdfZoom = (s.pdfZoom + 0.25f).coerceIn(0.5f, 4.0f)
                            renderPdfFrame(s)
                            s.publishStatusUpdate()
                        }
                        "-" -> {
                            s.pdfZoom = (s.pdfZoom - 0.25f).coerceIn(0.5f, 4.0f)
                            renderPdfFrame(s)
                            s.publishStatusUpdate()
                        }
                    }
                }
            }
            return true
        }

        mainHandler.post {
            val wv = s.webView ?: return@post
            val targetView: View = s.customVideoView ?: wv
            val nx = input.optDouble("nx", 0.5).toFloat().coerceIn(0f, 1f)
            val ny = input.optDouble("ny", 0.5).toFloat().coerceIn(0f, 1f)
            val px = nx * s.width
            val py = ny * s.height
            val now = SystemClock.uptimeMillis()

            try {
                when (type) {
                    "click" -> {
                        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, px, py, 0)
                        val up = MotionEvent.obtain(now, now + 18L, MotionEvent.ACTION_UP, px, py, 0)
                        targetView.dispatchTouchEvent(down)
                        targetView.dispatchTouchEvent(up)
                        down.recycle()
                        up.recycle()
                    }
                    "dblclick" -> {
                        repeat(2) { idx ->
                            val t = now + idx * 45L
                            val down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, px, py, 0)
                            val up = MotionEvent.obtain(t, t + 18L, MotionEvent.ACTION_UP, px, py, 0)
                            targetView.dispatchTouchEvent(down)
                            targetView.dispatchTouchEvent(up)
                            down.recycle()
                            up.recycle()
                        }
                    }
                    "mousedown" -> {
                        s.activeDownTime = now
                        s.pointerDown = true
                        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, px, py, 0)
                        targetView.dispatchTouchEvent(down)
                        down.recycle()
                    }
                    "mousemove" -> {
                        if (s.pointerDown) {
                            val move = MotionEvent.obtain(s.activeDownTime, now, MotionEvent.ACTION_MOVE, px, py, 0)
                            targetView.dispatchTouchEvent(move)
                            move.recycle()
                        } else {
                            val props = arrayOf(MotionEvent.PointerProperties().apply {
                                id = 0
                                toolType = MotionEvent.TOOL_TYPE_MOUSE
                            })
                            val coords = arrayOf(MotionEvent.PointerCoords().apply {
                                x = px
                                y = py
                                pressure = 0f
                                size = 1f
                            })
                            val hover = MotionEvent.obtain(
                                now, now, MotionEvent.ACTION_HOVER_MOVE, 1, props, coords,
                                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0
                            )
                            targetView.dispatchGenericMotionEvent(hover)
                            hover.recycle()
                        }
                    }
                    "mouseup" -> {
                        if (s.pointerDown) {
                            val up = MotionEvent.obtain(s.activeDownTime, now, MotionEvent.ACTION_UP, px, py, 0)
                            targetView.dispatchTouchEvent(up)
                            up.recycle()
                            s.pointerDown = false
                        }
                    }
                    "wheel" -> {
                        val dx = input.optDouble("dx", 0.0).toFloat()
                        val dy = input.optDouble("dy", 0.0).toFloat()
                        val props = arrayOf(MotionEvent.PointerProperties().apply {
                            id = 0
                            toolType = MotionEvent.TOOL_TYPE_MOUSE
                        })
                        val coords = arrayOf(MotionEvent.PointerCoords().apply {
                            x = px
                            y = py
                            setAxisValue(MotionEvent.AXIS_VSCROLL, (-dy / 42f).coerceIn(-8f, 8f))
                            setAxisValue(MotionEvent.AXIS_HSCROLL, (dx / 42f).coerceIn(-8f, 8f))
                        })
                        val scroll = MotionEvent.obtain(
                            now, now, MotionEvent.ACTION_SCROLL, 1, props, coords,
                            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0
                        )
                        val handled = targetView.dispatchGenericMotionEvent(scroll)
                        scroll.recycle()
                        if (!handled && targetView === wv) {
                            wv.evaluateJavascript("window.scrollBy(${dx.toInt()}, ${dy.toInt()});", null)
                        }
                    }
                    "key" -> {
                        dispatchKeyToWebView(
                            wv = wv,
                            key = input.optString("key", ""),
                            ctrl = input.optBoolean("ctrl", false),
                            alt = input.optBoolean("alt", false),
                            shift = input.optBoolean("shift", false),
                            meta = input.optBoolean("meta", false)
                        )
                    }
                    "text" -> {
                        val txt = input.optString("text", "")
                        if (txt.isNotEmpty()) {
                            val kcm = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD)
                            val events = kcm.getEvents(txt.toCharArray())
                            if (events != null) {
                                events.forEach { ev -> wv.dispatchKeyEvent(ev) }
                            } else {
                                val escaped = JSONObject.quote(txt)
                                wv.evaluateJavascript(
                                    "(function(){var el=document.activeElement;if(el&&(el.tagName==='INPUT'||el.tagName==='TEXTAREA')){var s=el.selectionStart||el.value.length;el.value=el.value.slice(0,s)+$escaped+el.value.slice(el.selectionEnd||s);el.dispatchEvent(new Event('input',{bubbles:true}));}})();",
                                    null
                                )
                            }
                        }
                    }
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Input dispatch error: ${e.message}")
            }
            if (!s.hardwareAccelerated) {
                triggerWebFrameRefresh(s)
            } else {
                s.webView?.postInvalidateOnAnimation()
            }
        }
        return true
    }

    fun closeSession(sessionId: String) {
        val s = sessions.remove(sessionId) ?: return
        s.closed = true
        s.frameListeners.clear()
        s.statusListeners.clear()
        synchronized(s.pdfLock) {
            runCatching { s.pdfRenderer?.close() }
            runCatching { s.pdfPfd?.close() }
            s.pdfRenderer = null
            s.pdfPfd = null
        }
        mainHandler.post {
            // Detach VirtualDisplay surface and dismiss Presentation BEFORE releasing MediaCodec/ImageReader surfaces
            // to prevent native BufferQueue/EGL SIGABRT crashes on Android 14-16.
            runCatching { CookieManager.getInstance().flush() }
            runCatching { s.customViewCallback?.onCustomViewHidden() }
            runCatching { s.webView?.onPause() }
            runCatching { s.webView?.stopLoading() }
            runCatching { s.rootContainer?.removeAllViews() }
            runCatching { s.presentation?.dismiss() }
            runCatching { s.virtualDisplay?.surface = null }
            runCatching { s.virtualDisplay?.release() }
            runCatching { s.webView?.destroy() }
            stopH264Encoder(s)
            synchronized(s.readerLock) {
                runCatching { s.imageReader?.close() }
                runCatching { s.hwCopyBitmap?.recycle() }
                s.imageReader = null
                s.hwCopyBitmap = null
            }
            runCatching { s.softwareBitmap?.recycle() }
            s.presentation = null
            s.rootContainer = null
            s.customVideoView = null
            s.customViewCallback = null
            s.webView = null
            s.virtualDisplay = null
            s.softwareBitmap = null
            s.softwareCanvas = null
        }
    }

    fun closeAllSessions() {
        val keys = sessions.keys.toList()
        keys.forEach { closeSession(it) }
    }

    /**
     * Puts an idle/minimized/hidden session into zero-CPU hibernation or wakes it back up.
     */
    private fun setSessionHibernated(session: LiveHostSession, hibernate: Boolean) {
        if (session.closed || session.mode == "pdf" || session.isHibernated == hibernate) return
        session.isHibernated = hibernate
        mainHandler.post {
            if (session.closed) return@post
            val wv = session.webView ?: return@post
            if (hibernate) {
                runCatching { wv.onPause() }
                if (sessions.values.none { !it.closed && it.mode != "pdf" && !it.isHibernated }) {
                    runCatching { wv.pauseTimers() }
                }
            } else {
                runCatching { wv.resumeTimers() }
                runCatching { wv.onResume() }
                if (session.h264Active) {
                    requestH264SyncFrame(session)
                }
                wv.postInvalidateOnAnimation()
            }
        }
    }

    private data class PreparedEncoder(
        val encoder: MediaCodec,
        val inputSurface: Surface
    )

    /**
     * Creates and starts a new Hardware MediaCodec H.264 (video/avc) encoder without destroying
     * the currently attached VirtualDisplay surface first. Caller must swap vd.surface before
     * releasing the previous encoder/surface.
     */
    private fun createStartedH264Encoder(session: LiveHostSession, width: Int, height: Int): PreparedEncoder? {
        val safeW = alignEven(width, 360, 1920)
        val safeH = alignEven(height, 260, 1200)
        val bitrate = (safeW * safeH * 3).coerceIn(1_400_000, 4_800_000)

        fun buildFormat(includeOptionalKeys: Boolean): MediaFormat {
            return MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, safeW, safeH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, 30)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                if (includeOptionalKeys) {
                    setInteger(
                        MediaFormat.KEY_PROFILE,
                        MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        setInteger(MediaFormat.KEY_PRIORITY, 0) // Real-time priority
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
                    }
                    setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 90_000L)
                }
            }
        }

        val callback = object : MediaCodec.Callback() {
            override fun onInputBufferAvailable(codec: MediaCodec, index: Int) {}

            override fun onOutputBufferAvailable(
                codec: MediaCodec,
                index: Int,
                info: MediaCodec.BufferInfo
            ) {
                if (session.closed || session.h264Encoder !== codec) {
                    runCatching { codec.releaseOutputBuffer(index, false) }
                    return
                }
                try {
                    if (info.size > 0) {
                        val outBuf = codec.getOutputBuffer(index)
                        if (outBuf != null) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val nalBytes = ByteArray(info.size)
                            outBuf.get(nalBytes)

                            val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            val isKey = (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0

                            if (isConfig) {
                                session.h264ConfigNal = nalBytes
                            } else {
                                val cfg = session.h264ConfigNal
                                val packet: ByteArray
                                if (isKey && cfg != null) {
                                    packet = ByteArray(2 + cfg.size + nalBytes.size)
                                    packet[0] = H264_MAGIC_BYTE
                                    packet[1] = H264_FLAG_KEYFRAME
                                    System.arraycopy(cfg, 0, packet, 2, cfg.size)
                                    System.arraycopy(nalBytes, 0, packet, 2 + cfg.size, nalBytes.size)
                                    session.lastH264KeyframePacket = packet
                                } else {
                                    packet = ByteArray(2 + nalBytes.size)
                                    packet[0] = H264_MAGIC_BYTE
                                    packet[1] = if (isKey) H264_FLAG_KEYFRAME else H264_FLAG_DELTA
                                    System.arraycopy(nalBytes, 0, packet, 2, nalBytes.size)
                                    if (isKey) {
                                        session.lastH264KeyframePacket = packet
                                    }
                                }
                                session.lastHwFrameMs = SystemClock.uptimeMillis()
                                session.publishBinaryFrame(packet, isJpeg = false)
                            }
                        }
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "H.264 output buffer warning: ${e.message}")
                } finally {
                    runCatching { codec.releaseOutputBuffer(index, false) }
                }
            }

            override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) {
                Log.w(TAG, "H.264 MediaCodec error, falling back to ImageReader JPEG: ${e.message}")
                if (!session.closed && session.h264Encoder === codec) {
                    session.preferH264 = false
                    mainHandler.post { switchSessionCodecSurface(session, useH264 = false) }
                }
            }

            override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) {
                if (session.h264Encoder !== codec) return
                try {
                    val csd0 = format.getByteBuffer("csd-0")
                    val csd1 = format.getByteBuffer("csd-1")
                    if (csd0 != null) {
                        val b0 = ByteArray(csd0.remaining())
                        csd0.duplicate().get(b0)
                        val b1 = if (csd1 != null) {
                            ByteArray(csd1.remaining()).also { csd1.duplicate().get(it) }
                        } else {
                            ByteArray(0)
                        }
                        val combined = ByteArray(b0.size + b1.size)
                        System.arraycopy(b0, 0, combined, 0, b0.size)
                        System.arraycopy(b1, 0, combined, b0.size, b1.size)
                        session.h264ConfigNal = combined
                    }
                } catch (_: Throwable) {}
            }
        }

        // First attempt with optional low-latency keys, then clean minimal fallback if HAL rejects optional keys
        for (withOptional in listOf(true, false)) {
            var encoder: MediaCodec? = null
            var inputSurface: Surface? = null
            try {
                encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                encoder.setCallback(callback, captureHandler)
                encoder.configure(buildFormat(withOptional), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                inputSurface = encoder.createInputSurface()
                encoder.start()
                return PreparedEncoder(encoder, inputSurface)
            } catch (e: Throwable) {
                Log.w(TAG, "H.264 MediaCodec init (optional=$withOptional) failed: ${e.message}")
                runCatching { encoder?.stop() }
                runCatching { encoder?.release() }
                runCatching { inputSurface?.release() }
            }
        }
        return null
    }

    private fun releaseEncoderObjects(enc: MediaCodec?, surf: Surface?) {
        runCatching { enc?.stop() }
        runCatching { enc?.release() }
        runCatching { surf?.release() }
    }

    private fun startH264Encoder(session: LiveHostSession, width: Int, height: Int): Surface? {
        val prepared = createStartedH264Encoder(session, width, height) ?: return null
        val oldEnc: MediaCodec?
        val oldSurf: Surface?
        synchronized(session.encoderLock) {
            oldEnc = session.h264Encoder
            oldSurf = session.h264InputSurface
            session.h264Encoder = prepared.encoder
            session.h264InputSurface = prepared.inputSurface
            session.h264ConfigNal = null
            session.lastH264KeyframePacket = null
            session.h264Active = true
        }
        releaseEncoderObjects(oldEnc, oldSurf)
        return prepared.inputSurface
    }

    private fun stopH264Encoder(session: LiveHostSession) {
        val oldEnc: MediaCodec?
        val oldSurf: Surface?
        synchronized(session.encoderLock) {
            session.h264Active = false
            oldEnc = session.h264Encoder
            oldSurf = session.h264InputSurface
            session.h264Encoder = null
            session.h264InputSurface = null
        }
        releaseEncoderObjects(oldEnc, oldSurf)
    }

    private fun requestH264SyncFrame(session: LiveHostSession) {
        synchronized(session.encoderLock) {
            val enc = session.h264Encoder ?: return
            try {
                val params = Bundle().apply {
                    putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
                }
                enc.setParameters(params)
            } catch (_: Throwable) {}
        }
    }

    private fun switchSessionCodecSurface(session: LiveHostSession, useH264: Boolean) {
        if (session.closed || !session.hardwareAccelerated) return
        val vd = session.virtualDisplay ?: return
        try {
            if (useH264) {
                val prepared = createStartedH264Encoder(session, session.width, session.height)
                if (prepared != null) {
                    val oldEnc: MediaCodec?
                    val oldSurf: Surface?
                    synchronized(session.encoderLock) {
                        oldEnc = session.h264Encoder
                        oldSurf = session.h264InputSurface
                        session.h264Encoder = prepared.encoder
                        session.h264InputSurface = prepared.inputSurface
                        session.h264ConfigNal = null
                        session.lastH264KeyframePacket = null
                        session.h264Active = true
                    }
                    // Swap VirtualDisplay surface FIRST before closing old ImageReader / old encoder
                    runOnMainBlocking {
                        if (!session.closed) {
                            vd.surface = prepared.inputSurface
                            session.webView?.invalidate()
                            session.webView?.postInvalidateOnAnimation()
                        }
                    }
                    releaseEncoderObjects(oldEnc, oldSurf)
                    synchronized(session.readerLock) {
                        runCatching { session.imageReader?.close() }
                        session.imageReader = null
                    }
                    requestH264SyncFrame(session)
                    return
                }
            }
            // Switch to ImageReader JPEG surface: create & attach BEFORE stopping old H.264 encoder!
            val newReader = ImageReader.newInstance(session.width, session.height, PixelFormat.RGBA_8888, 3)
            newReader.setOnImageAvailableListener({ r ->
                processImageReaderFrame(session, r)
            }, captureHandler)
            runOnMainBlocking {
                if (!session.closed) {
                    vd.surface = newReader.surface
                    session.webView?.invalidate()
                    session.webView?.postInvalidateOnAnimation()
                }
            }
            stopH264Encoder(session)
            synchronized(session.readerLock) {
                val old = session.imageReader
                session.imageReader = newReader
                runCatching { old?.close() }
            }
            if (!session.closed && session.lastFrameJpeg == null) {
                mainHandler.post { captureSoftwareFrameAsync(session) }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Failed switching codec surface: ${e.message}")
        }
    }

    private fun createSafeSoftwareWebViewContext(appContext: Context): Context {
        val themed = android.view.ContextThemeWrapper(appContext, android.R.style.Theme_Material_Light_NoActionBar)
        return try {
            val config = Configuration(themed.resources.configuration).apply {
                densityDpi = DESKTOP_DENSITY_DPI
                fontScale = 1.0f
            }
            android.view.ContextThemeWrapper(
                themed.createConfigurationContext(config),
                android.R.style.Theme_Material_Light_NoActionBar
            )
        } catch (_: Throwable) {
            themed
        }
    }

    private fun teardownHardwarePresentation(session: LiveHostSession) {
        runCatching { session.rootContainer?.removeAllViews() }
        runCatching { session.presentation?.dismiss() }
        runCatching { session.virtualDisplay?.surface = null }
        runCatching { session.virtualDisplay?.release() }
        stopH264Encoder(session)
        synchronized(session.readerLock) {
            runCatching { session.imageReader?.close() }
            session.imageReader = null
        }
        session.presentation = null
        session.rootContainer = null
        session.virtualDisplay = null
        session.hardwareAccelerated = false
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun initWebViewSession(appContext: Context, session: LiveHostSession, initialUrl: String) {
        runOnMainBlocking {
            try {
                var mountedInPresentation = false
                var createdWebView: WebView? = null

                try {
                    val activeActivity = hostActivityRef?.get()?.takeUnless { it.isFinishing || it.isDestroyed }
                    val canUseOverlay = Settings.canDrawOverlays(appContext)
                    if (activeActivity != null || canUseOverlay) {
                        val dm = appContext.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
                        val h264Surface = if (session.preferH264) {
                            startH264Encoder(session, session.width, session.height)
                        } else {
                            null
                        }

                        val targetSurface: Surface = if (h264Surface != null) {
                            h264Surface
                        } else {
                            val reader = ImageReader.newInstance(session.width, session.height, PixelFormat.RGBA_8888, 3)
                            reader.setOnImageAvailableListener({ r ->
                                processImageReaderFrame(session, r)
                            }, captureHandler)
                            synchronized(session.readerLock) {
                                session.imageReader = reader
                            }
                            reader.surface
                        }

                        val flags = DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
                        val vd = dm.createVirtualDisplay(
                            "OmniOS-Web-${session.sessionId}",
                            session.width,
                            session.height,
                            DESKTOP_DENSITY_DPI,
                            targetSurface,
                            flags
                        )

                        if (vd != null && vd.display != null) {
                            session.virtualDisplay = vd
                            val presOuterContext: Context = activeActivity ?: appContext
                            val useOverlayType = activeActivity == null
                            // Build Presentation first so we use Presentation's own display-bound themed UiContext
                            // (prevents Android 14-16 Chromium WebView DisplayContext crashes).
                            val placeholderRoot = FrameLayout(presOuterContext).apply {
                                setBackgroundColor(Color.WHITE)
                                layoutParams = ViewGroup.LayoutParams(session.width, session.height)
                            }
                            val pres = OffscreenWebPresentation(
                                outerContext = presOuterContext,
                                display = vd.display,
                                rootContainer = placeholderRoot,
                                useOverlayWindowType = useOverlayType
                            )
                            pres.show()
                            pres.window?.setLayout(session.width, session.height)
                            val presCtx = pres.context
                            val realRoot = FrameLayout(presCtx).apply {
                                setBackgroundColor(Color.WHITE)
                                layoutParams = ViewGroup.LayoutParams(session.width, session.height)
                            }
                            pres.setContentView(
                                realRoot,
                                ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            )
                            session.rootContainer = realRoot
                            session.presentation = pres

                            // Construct WebView safely with Presentation context (fallback to themed Activity context)
                            createdWebView = try {
                                WebView(presCtx)
                            } catch (wvErr: Throwable) {
                                Log.w(TAG, "WebView(presCtx) failed (${wvErr.message}), trying themed outer context")
                                WebView(
                                    android.view.ContextThemeWrapper(
                                        presOuterContext,
                                        android.R.style.Theme_Material_Light_NoActionBar
                                    )
                                )
                            }

                            mountedInPresentation = true
                            session.hardwareAccelerated = true
                            Log.i(
                                TAG,
                                "Started Hardware VirtualDisplay WebView (${session.width}x${session.height} @ ${DESKTOP_DENSITY_DPI}dpi, h264=${session.h264Active})"
                            )
                        } else {
                            teardownHardwarePresentation(session)
                        }
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "Hardware Presentation unavailable, using 160dpi offscreen WebView fallback: ${e.message}")
                    teardownHardwarePresentation(session)
                    createdWebView = null
                    mountedInPresentation = false
                }

                val wv = (createdWebView ?: try {
                    WebView(createSafeSoftwareWebViewContext(appContext))
                } catch (_: Throwable) {
                    WebView(android.view.ContextThemeWrapper(appContext, android.R.style.Theme_Material_Light_NoActionBar))
                }).apply {
                    setBackgroundColor(Color.WHITE)
                    isFocusable = true
                    isFocusableInTouchMode = true
                    setInitialScale(100)
                    if (mountedInPresentation) {
                        setLayerType(View.LAYER_TYPE_HARDWARE, null)
                    } else {
                        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                    }
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        databaseEnabled = true
                        cacheMode = WebSettings.LOAD_DEFAULT
                        useWideViewPort = true
                        loadWithOverviewMode = false
                        mediaPlaybackRequiresUserGesture = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        userAgentString = if (session.desktopMode) DESKTOP_USER_AGENT else MOBILE_USER_AGENT
                        setSupportZoom(true)
                        builtInZoomControls = false
                        displayZoomControls = false
                        allowFileAccess = true
                        allowContentAccess = true
                        textZoom = 100
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            offscreenPreRaster = true
                        }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        runCatching { setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true) }
                    }
                    runCatching {
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    }

                    setFindListener { activeMatchOrdinal, numberOfMatches, isDoneCounting ->
                        if (isDoneCounting) {
                            session.findMatches = numberOfMatches
                            session.findActiveIndex = if (numberOfMatches > 0) activeMatchOrdinal + 1 else 0
                            session.publishStatusUpdate()
                        }
                    }

                    setDownloadListener { downloadUrl, userAgent, contentDisposition, mimeType, _ ->
                        handleWebViewDownload(downloadUrl, userAgent, contentDisposition, mimeType)
                    }

                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            session.progress = newProgress
                            session.isLoading = newProgress < 100
                            session.publishStatusUpdate()
                            if (!session.hardwareAccelerated) triggerWebFrameRefresh(session)
                        }

                        override fun onReceivedTitle(view: WebView?, title: String?) {
                            if (!title.isNullOrBlank()) {
                                session.currentTitle = title
                                session.publishStatusUpdate()
                            }
                        }

                        override fun onPermissionRequest(request: PermissionRequest?) {
                            request ?: return
                            val allowed = request.resources.filter {
                                it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID ||
                                    it == PermissionRequest.RESOURCE_VIDEO_CAPTURE ||
                                    it == PermissionRequest.RESOURCE_AUDIO_CAPTURE
                            }.toTypedArray()
                            if (allowed.isNotEmpty()) {
                                request.grant(allowed)
                            } else {
                                request.deny()
                            }
                        }

                        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                            val root = session.rootContainer
                            if (view == null || root == null) {
                                callback?.onCustomViewHidden()
                                return
                            }
                            session.customVideoView?.let { old -> root.removeView(old) }
                            session.customVideoView = view
                            session.customViewCallback = callback
                            root.addView(
                                view,
                                FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            )
                            view.bringToFront()
                        }

                        override fun onHideCustomView() {
                            val root = session.rootContainer
                            session.customVideoView?.let { v ->
                                root?.removeView(v)
                            }
                            session.customVideoView = null
                            session.customViewCallback?.onCustomViewHidden()
                            session.customViewCallback = null
                        }
                    }

                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val target = request?.url?.toString() ?: return false
                            if (target.startsWith("http://") || target.startsWith("https://")) {
                                session.currentUrl = target
                                return false
                            }
                            if (target.startsWith("intent://")) {
                                val fallbackUrl = Regex("S\\.browser_fallback_url=([^;]+)")
                                    .find(target)
                                    ?.groupValues?.getOrNull(1)
                                    ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull() }
                                if (!fallbackUrl.isNullOrBlank()) {
                                    view?.loadUrl(fallbackUrl)
                                }
                                return true
                            }
                            return true
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            if (!url.isNullOrBlank()) session.currentUrl = url
                            session.isLoading = true
                            session.canGoBack = view?.canGoBack() == true
                            session.canGoForward = view?.canGoForward() == true
                            session.publishStatusUpdate()
                            if (!session.hardwareAccelerated) triggerWebFrameRefresh(session)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (!url.isNullOrBlank()) session.currentUrl = url
                            if (!view?.title.isNullOrBlank()) session.currentTitle = view?.title.orEmpty()
                            session.isLoading = false
                            session.progress = 100
                            session.canGoBack = view?.canGoBack() == true
                            session.canGoForward = view?.canGoForward() == true
                            runCatching { CookieManager.getInstance().flush() }
                            if (session.pageZoomPercent != 100) {
                                view?.evaluateJavascript("document.documentElement.style.zoom='${session.pageZoomPercent}%';", null)
                            }
                            if (session.desktopMode) {
                                view?.evaluateJavascript(
                                    "(function(){if(document.getElementById('omnios-desktop-polish'))return;var s=document.createElement('style');s.id='omnios-desktop-polish';s.textContent='html{-webkit-text-size-adjust:none;}::-webkit-scrollbar{width:10px;height:10px;}::-webkit-scrollbar-thumb{background:rgba(148,163,184,0.45);border-radius:6px;}::-webkit-scrollbar-track{background:transparent;}';(document.head||document.documentElement).appendChild(s);})();",
                                    null
                                )
                            }
                            session.publishStatusUpdate()
                            if (!session.hardwareAccelerated) {
                                triggerWebFrameRefresh(session)
                            } else {
                                if (session.h264Active) requestH264SyncFrame(session)
                                view?.postInvalidateOnAnimation()
                            }
                        }

                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: android.webkit.RenderProcessGoneDetail?
                        ): Boolean {
                            Log.w(TAG, "WebView render process gone (didCrash=${detail?.didCrash()}), recovering cleanly without crashing host app")
                            val failedWv = view ?: session.webView
                            runCatching { session.rootContainer?.removeView(failedWv) }
                            runCatching { failedWv?.destroy() }
                            if (session.webView === failedWv) {
                                session.webView = null
                            }
                            if (!session.closed) {
                                val recoverUrl = session.currentUrl.ifBlank { "https://www.google.com" }
                                session.preferH264 = false
                                teardownHardwarePresentation(session)
                                mainHandler.postDelayed({
                                    if (!session.closed) {
                                        initWebViewSession(appContext, session, recoverUrl)
                                    }
                                }, 180L)
                            }
                            return true
                        }
                    }
                }

                session.webView = wv
                if (mountedInPresentation) {
                    session.rootContainer?.addView(
                        wv,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                    wv.onResume()
                    wv.resumeTimers()
                } else {
                    allocateSoftwareSurface(session, session.width, session.height)
                }

                if (initialUrl.isNotBlank()) {
                    val normalized = normalizeUrlOrSearch(initialUrl)
                    session.currentUrl = normalized
                    session.currentTitle = normalized
                    wv.loadUrl(normalized)
                }

                startSessionWatchdogAndFallbackPump(session)
            } catch (e: Throwable) {
                Log.e(TAG, "Failed to initialize host WebView session: ${e.message}", e)
            }
        }
    }

    /**
     * Background-thread GPU frame reader for VirtualDisplay + ImageReader fallback.
     */
    private fun processImageReaderFrame(session: LiveHostSession, reader: ImageReader) {
        if (session.closed || session.isHibernated) return
        val image = try {
            reader.acquireLatestImage()
        } catch (_: Throwable) {
            null
        } ?: return

        try {
            val now = SystemClock.uptimeMillis()
            if (now - session.lastEncodedMs < 32L) {
                return
            }
            if (!session.encodingInFlight.compareAndSet(false, true)) {
                return
            }

            val imgW = image.width
            val imgH = image.height
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * imgW
            val strideWidth = imgW + rowPadding / pixelStride

            val snapshotBmp = synchronized(session.readerLock) {
                if (session.closed) null
                else {
                    var reusable = session.hwCopyBitmap
                    if (reusable == null || reusable.isRecycled || reusable.width != strideWidth || reusable.height != imgH) {
                        runCatching { reusable?.recycle() }
                        reusable = Bitmap.createBitmap(strideWidth, imgH, Bitmap.Config.ARGB_8888)
                        session.hwCopyBitmap = reusable
                    }
                    reusable.copyPixelsFromBuffer(buffer)
                    if (strideWidth == imgW) {
                        reusable.copy(Bitmap.Config.ARGB_8888, false)
                    } else {
                        Bitmap.createBitmap(reusable, 0, 0, imgW, imgH)
                    }
                }
            }

            session.lastHwFrameMs = now
            session.lastEncodedMs = now

            if (snapshotBmp == null) {
                session.encodingInFlight.set(false)
                return
            }

            val quality = if (now - session.lastTouchedMs < 1500L) 74 else 82
            encodeExecutor.execute {
                try {
                    if (!session.closed) {
                        val baos = ByteArrayOutputStream(64 * 1024)
                        snapshotBmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                        session.publishBinaryFrame(baos.toByteArray(), isJpeg = true)
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "HW JPEG encode warning: ${e.message}")
                } finally {
                    runCatching { snapshotBmp.recycle() }
                    session.encodingInFlight.set(false)
                }
            }
        } catch (e: Throwable) {
            session.encodingInFlight.set(false)
            Log.w(TAG, "ImageReader frame warning: ${e.message}")
        } finally {
            runCatching { image.close() }
        }
    }

    private fun allocateSoftwareSurface(session: LiveHostSession, w: Int, h: Int) {
        val wv = session.webView ?: return
        val widthSpec = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        wv.measure(widthSpec, heightSpec)
        wv.layout(0, 0, w, h)
        runCatching { session.softwareBitmap?.recycle() }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        session.softwareBitmap = bmp
        session.softwareCanvas = Canvas(bmp)
    }

    private fun resizeWebSessionIfNeeded(session: LiveHostSession, w: Int, h: Int) {
        if (abs(session.width - w) < 4 && abs(session.height - h) < 4) return
        runOnMainBlocking {
            resizeWebSessionInternal(session, w, h)
        }
    }

    private fun resizeWebSessionInternal(session: LiveHostSession, w: Int, h: Int) {
        if (session.closed) return
        val (safeW, safeH) = clampToActiveResolutionPreset(w, h)
        if (session.width == safeW && session.height == safeH) return
        session.width = safeW
        session.height = safeH

        val vd = session.virtualDisplay
        val pres = session.presentation
        if (session.hardwareAccelerated && vd != null && pres != null) {
            try {
                vd.resize(safeW, safeH, DESKTOP_DENSITY_DPI)
                if (session.preferH264) {
                    val prepared = createStartedH264Encoder(session, safeW, safeH)
                    if (prepared != null) {
                        val oldEnc: MediaCodec?
                        val oldSurf: Surface?
                        synchronized(session.encoderLock) {
                            oldEnc = session.h264Encoder
                            oldSurf = session.h264InputSurface
                            session.h264Encoder = prepared.encoder
                            session.h264InputSurface = prepared.inputSurface
                            session.h264ConfigNal = null
                            session.lastH264KeyframePacket = null
                            session.h264Active = true
                        }
                        // Swap VirtualDisplay surface FIRST before stopping/releasing old encoder
                        vd.surface = prepared.inputSurface
                        releaseEncoderObjects(oldEnc, oldSurf)
                    } else {
                        switchSessionCodecSurface(session, useH264 = false)
                    }
                } else {
                    val newReader = ImageReader.newInstance(safeW, safeH, PixelFormat.RGBA_8888, 3)
                    newReader.setOnImageAvailableListener({ r ->
                        processImageReaderFrame(session, r)
                    }, captureHandler)
                    vd.surface = newReader.surface
                    synchronized(session.readerLock) {
                        val oldReader = session.imageReader
                        session.imageReader = newReader
                        runCatching { oldReader?.close() }
                    }
                }
                pres.window?.setLayout(safeW, safeH)
                session.rootContainer?.layoutParams = ViewGroup.LayoutParams(safeW, safeH)
                session.rootContainer?.requestLayout()
                session.webView?.requestLayout()
                session.webView?.postInvalidateOnAnimation()
                session.publishStatusUpdate()
                return
            } catch (e: Throwable) {
                Log.w(TAG, "VirtualDisplay resize warning: ${e.message}")
            }
        }
        allocateSoftwareSurface(session, safeW, safeH)
        triggerWebFrameRefresh(session)
        session.publishStatusUpdate()
    }

    private fun navigateWebSession(session: LiveHostSession, rawUrl: String) {
        val target = normalizeUrlOrSearch(rawUrl)
        runOnMainBlocking {
            session.currentUrl = target
            session.isLoading = true
            session.progress = 10
            session.webView?.loadUrl(target)
        }
        if (!session.hardwareAccelerated) {
            triggerWebFrameRefresh(session)
        }
    }

    /**
     * Handles background hibernation when no client is watching, idle session cleanup,
     * and software fallback capture ONLY when Hardware VirtualDisplay is unavailable.
     */
    private fun startSessionWatchdogAndFallbackPump(session: LiveHostSession) {
        if (!session.fallbackPumpRunning.compareAndSet(false, true)) return
        val runnable = object : Runnable {
            override fun run() {
                if (session.closed) {
                    session.fallbackPumpRunning.set(false)
                    return
                }
                val idleMs = System.currentTimeMillis() - session.lastTouchedMs
                if (idleMs > 300_000L && session.frameListeners.isEmpty()) {
                    closeSession(session.sessionId)
                    return
                }

                // Automatic Background Hibernation: if no frame listeners are attached or client is hidden for >3s
                if ((session.frameListeners.isEmpty() || !session.clientVisible) && idleMs > 3_000L) {
                    if (!session.isHibernated) {
                        setSessionHibernated(session, true)
                    }
                    mainHandler.postDelayed(this, 1800L)
                    return
                } else if (session.isHibernated && session.frameListeners.isNotEmpty() && session.clientVisible) {
                    setSessionHibernated(session, false)
                }

                session.webView?.let { wv ->
                    val prevUrl = session.currentUrl
                    val prevTitle = session.currentTitle
                    session.canGoBack = wv.canGoBack()
                    session.canGoForward = wv.canGoForward()
                    if (!wv.url.isNullOrBlank()) session.currentUrl = wv.url.orEmpty()
                    if (!wv.title.isNullOrBlank()) session.currentTitle = wv.title.orEmpty()
                    if (session.currentUrl != prevUrl || session.currentTitle != prevTitle) {
                        session.publishStatusUpdate()
                    }
                }

                if (session.hardwareAccelerated) {
                    if (session.lastHwFrameMs == 0L || session.isLoading) {
                        session.webView?.postInvalidateOnAnimation()
                    }
                    mainHandler.postDelayed(this, 1000L)
                } else {
                    captureSoftwareFrameAsync(session)
                    val interval = if (idleMs < 6_000L || session.isLoading) 75L else 350L
                    mainHandler.postDelayed(this, interval)
                }
            }
        }
        mainHandler.postDelayed(runnable, 220L)
    }

    private fun triggerWebFrameRefresh(session: LiveHostSession) {
        if (session.closed || session.isHibernated) return
        mainHandler.post {
            if (session.hardwareAccelerated) {
                session.webView?.postInvalidateOnAnimation()
            } else {
                captureSoftwareFrameAsync(session)
            }
        }
    }

    private fun captureSoftwareFrameAsync(session: LiveHostSession) {
        if (session.closed || session.isHibernated) return
        if (!session.encodingInFlight.compareAndSet(false, true)) return
        val wv = session.webView
        if (wv == null) {
            session.encodingInFlight.set(false)
            return
        }
        try {
            if (session.softwareBitmap == null || session.softwareBitmap!!.isRecycled ||
                session.softwareBitmap!!.width != session.width || session.softwareBitmap!!.height != session.height
            ) {
                allocateSoftwareSurface(session, session.width, session.height)
            }
            val bmp = session.softwareBitmap ?: run {
                session.encodingInFlight.set(false)
                return
            }
            val canvas = session.softwareCanvas ?: run {
                session.encodingInFlight.set(false)
                return
            }
            canvas.drawColor(Color.WHITE)
            wv.draw(canvas)
            val copy = bmp.copy(Bitmap.Config.ARGB_8888, false)
            encodeExecutor.execute {
                try {
                    if (!session.closed) {
                        val baos = ByteArrayOutputStream(64 * 1024)
                        copy.compress(Bitmap.CompressFormat.JPEG, 78, baos)
                        session.publishBinaryFrame(baos.toByteArray(), isJpeg = true)
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "SW JPEG encode warning: ${e.message}")
                } finally {
                    runCatching { copy.recycle() }
                    session.encodingInFlight.set(false)
                }
            }
        } catch (e: Throwable) {
            session.encodingInFlight.set(false)
            Log.w(TAG, "Software capture warning: ${e.message}")
        }
    }

    private fun openPdfInSession(session: LiveHostSession, file: File) {
        synchronized(session.pdfLock) {
            runCatching { session.pdfRenderer?.close() }
            runCatching { session.pdfPfd?.close() }
            session.pdfRenderer = null
            session.pdfPfd = null
            if (!file.exists() || !file.isFile) {
                session.pdfPageCount = 0
                session.currentTitle = "PDF not found"
                return
            }
            try {
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                session.pdfFile = file
                session.pdfPfd = pfd
                session.pdfRenderer = renderer
                session.pdfPageCount = renderer.pageCount
                session.pdfPage = 0
                session.pdfZoom = 1.0f
                session.pdfRotation = 0
                session.pdfPanX = 0f
                session.pdfPanY = 0f
                session.currentUrl = file.absolutePath
                session.currentTitle = file.name
                session.isLoading = false
                session.progress = 100
            } catch (e: Exception) {
                Log.e(TAG, "Failed opening PDF on host: ${e.message}")
                session.pdfPageCount = 0
            }
        }
        renderPdfFrame(session)
    }

    private fun renderPdfFrame(session: LiveHostSession) {
        synchronized(session.pdfLock) {
            val renderer = session.pdfRenderer ?: return
            if (session.pdfPageCount <= 0) return
            val pageIdx = session.pdfPage.coerceIn(0, session.pdfPageCount - 1)
            val canvasW = alignEven(session.width, 360, 1920)
            val canvasH = alignEven(session.height, 260, 1200)
            try {
                renderer.openPage(pageIdx).use { page ->
                    val rotated = session.pdfRotation % 180 != 0
                    val srcW = if (rotated) page.height else page.width
                    val srcH = if (rotated) page.width else page.height
                    val baseScale = if (session.pdfFitMode == "page") {
                        minOf(canvasW.toFloat() / srcW, canvasH.toFloat() / srcH)
                    } else {
                        (canvasW.toFloat() * 0.94f) / srcW
                    }
                    val effectiveScale = (baseScale * session.pdfZoom).coerceIn(0.35f, 4.5f)
                    val renderW = (page.width * effectiveScale).toInt().coerceIn(200, 2600)
                    val renderH = (page.height * effectiveScale).toInt().coerceIn(200, 3200)

                    val pageBmp = Bitmap.createBitmap(renderW, renderH, Bitmap.Config.ARGB_8888)
                    pageBmp.eraseColor(Color.WHITE)
                    page.render(pageBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                    val frameBmp = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(frameBmp)
                    val bgColor = when (session.pdfTheme) {
                        "night" -> Color.parseColor("#0F1117")
                        "sepia" -> Color.parseColor("#E9DEC8")
                        else -> Color.parseColor("#181C24")
                    }
                    canvas.drawColor(bgColor)

                    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    when (session.pdfTheme) {
                        "night" -> {
                            paint.colorFilter = ColorMatrixColorFilter(
                                ColorMatrix(
                                    floatArrayOf(
                                        -1f, 0f, 0f, 0f, 245f,
                                        0f, -1f, 0f, 0f, 245f,
                                        0f, 0f, -1f, 0f, 245f,
                                        0f, 0f, 0f, 1f, 0f
                                    )
                                )
                            )
                        }
                        "sepia" -> {
                            paint.colorFilter = ColorMatrixColorFilter(
                                ColorMatrix(
                                    floatArrayOf(
                                        0.96f, 0f, 0f, 0f, 8f,
                                        0f, 0.91f, 0f, 0f, 4f,
                                        0f, 0f, 0.78f, 0f, -6f,
                                        0f, 0f, 0f, 1f, 0f
                                    )
                                )
                            )
                        }
                    }

                    canvas.save()
                    canvas.translate(canvasW / 2f + session.pdfPanX, canvasH / 2f + session.pdfPanY)
                    canvas.rotate(session.pdfRotation.toFloat())
                    canvas.drawBitmap(pageBmp, -renderW / 2f, -renderH / 2f, paint)
                    canvas.restore()

                    val baos = ByteArrayOutputStream(96 * 1024)
                    frameBmp.compress(Bitmap.CompressFormat.JPEG, 88, baos)
                    session.publishBinaryFrame(baos.toByteArray(), isJpeg = true)
                    pageBmp.recycle()
                    frameBmp.recycle()
                }
            } catch (e: Exception) {
                Log.w(TAG, "PDF frame render error: ${e.message}")
            }
        }
    }

    private fun dispatchKeyToWebView(
        wv: WebView,
        key: String,
        ctrl: Boolean,
        alt: Boolean,
        shift: Boolean,
        meta: Boolean
    ) {
        var metaState = 0
        if (ctrl) metaState = metaState or KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        if (alt) metaState = metaState or KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        if (shift) metaState = metaState or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        if (meta) metaState = metaState or KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON

        val keyCode = mapJsKeyToAndroidKeyCode(key)
        val now = SystemClock.uptimeMillis()
        if (keyCode != KeyEvent.KEYCODE_UNKNOWN) {
            val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, metaState)
            val up = KeyEvent(now, now + 20L, KeyEvent.ACTION_UP, keyCode, 0, metaState)
            wv.dispatchKeyEvent(down)
            wv.dispatchKeyEvent(up)
        } else if (key.length == 1 && !ctrl && !alt && !meta) {
            val kcm = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD)
            kcm.getEvents(key.toCharArray())?.forEach { ev -> wv.dispatchKeyEvent(ev) }
        }

        val safeKey = JSONObject.quote(key)
        wv.evaluateJavascript(
            """
            (function(){
                var target = document.activeElement || document.body || window;
                var init = { key: $safeKey, ctrlKey: $ctrl, altKey: $alt, shiftKey: $shift, metaKey: $meta, bubbles: true, cancelable: true };
                target.dispatchEvent(new KeyboardEvent('keydown', init));
                target.dispatchEvent(new KeyboardEvent('keyup', init));
            })();
            """.trimIndent(),
            null
        )
    }

    private fun mapJsKeyToAndroidKeyCode(key: String): Int {
        return when (key.lowercase(Locale.ROOT)) {
            "enter" -> KeyEvent.KEYCODE_ENTER
            "backspace" -> KeyEvent.KEYCODE_DEL
            "delete" -> KeyEvent.KEYCODE_FORWARD_DEL
            "tab" -> KeyEvent.KEYCODE_TAB
            "escape", "esc" -> KeyEvent.KEYCODE_ESCAPE
            "arrowup", "up" -> KeyEvent.KEYCODE_DPAD_UP
            "arrowdown", "down" -> KeyEvent.KEYCODE_DPAD_DOWN
            "arrowleft", "left" -> KeyEvent.KEYCODE_DPAD_LEFT
            "arrowright", "right" -> KeyEvent.KEYCODE_DPAD_RIGHT
            " ", "space" -> KeyEvent.KEYCODE_SPACE
            "home" -> KeyEvent.KEYCODE_MOVE_HOME
            "end" -> KeyEvent.KEYCODE_MOVE_END
            "pageup" -> KeyEvent.KEYCODE_PAGE_UP
            "pagedown" -> KeyEvent.KEYCODE_PAGE_DOWN
            else -> {
                if (key.length == 1) {
                    val ch = key[0].uppercaseChar()
                    when (ch) {
                        in 'A'..'Z' -> KeyEvent.KEYCODE_A + (ch - 'A')
                        in '0'..'9' -> KeyEvent.KEYCODE_0 + (ch - '0')
                        else -> KeyEvent.KEYCODE_UNKNOWN
                    }
                } else {
                    KeyEvent.KEYCODE_UNKNOWN
                }
            }
        }
    }

    private fun normalizeUrlOrSearch(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "https://www.google.com"
        if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) return trimmed
        if (!trimmed.contains(" ") && trimmed.contains(".")) return "https://$trimmed"
        val encoded = java.net.URLEncoder.encode(trimmed, "UTF-8")
        return "https://www.google.com/search?q=$encoded"
    }

    private fun handleWebViewDownload(
        downloadUrl: String?,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?
    ) {
        if (downloadUrl.isNullOrBlank() || !(downloadUrl.startsWith("http://") || downloadUrl.startsWith("https://"))) return
        encodeExecutor.execute {
            try {
                val guessedName = android.webkit.URLUtil.guessFileName(downloadUrl, contentDisposition, mimeType)
                    .replace(Regex("[/\\\\:*?\"<>|]"), "_")
                    .ifBlank { "OmniOS_Download_${System.currentTimeMillis()}" }
                val dlDir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
                if (!dlDir.exists()) dlDir.mkdirs()
                var target = File(dlDir, guessedName)
                if (target.exists()) {
                    val base = guessedName.substringBeforeLast('.', guessedName)
                    val ext = guessedName.substringAfterLast('.', "")
                    val suffix = if (ext.isNotEmpty() && base != guessedName) ".$ext" else ""
                    var idx = 1
                    while (target.exists() && idx < 200) {
                        target = File(dlDir, "${base}_($idx)$suffix")
                        idx++
                    }
                }
                val conn = (java.net.URL(downloadUrl).openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    if (!userAgent.isNullOrBlank()) setRequestProperty("User-Agent", userAgent)
                    val cookies = runCatching { CookieManager.getInstance().getCookie(downloadUrl) }.getOrNull()
                    if (!cookies.isNullOrBlank()) setRequestProperty("Cookie", cookies)
                }
                conn.inputStream.use { input ->
                    target.outputStream().buffered(64 * 1024).use { output ->
                        input.copyTo(output)
                    }
                }
                conn.disconnect()
                OmniOSAdminConfigStore.addSharedPath(dlDir.absolutePath)
                OmniOSStateEngine.pushNotification(
                    title = "Download Complete",
                    body = "${target.name} saved to Downloads.",
                    actionLabel = "Show in Files",
                    actionAppId = "files",
                    actionFilePath = target.absolutePath
                )
            } catch (e: Throwable) {
                Log.w(TAG, "WebView download failed: ${e.message}")
                OmniOSStateEngine.pushNotification(
                    title = "Download Failed",
                    body = e.message ?: "Unable to download file."
                )
            }
        }
    }

    private fun runOnMainBlocking(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            try {
                block()
            } catch (t: Throwable) {
                Log.e(TAG, "Main thread operation failed safely: ${t.message}", t)
            }
            return
        }
        val latch = CountDownLatch(1)
        mainHandler.post {
            try {
                block()
            } catch (t: Throwable) {
                Log.e(TAG, "Main thread operation failed safely: ${t.message}", t)
            } finally {
                latch.countDown()
            }
        }
        try {
            latch.await(2500L, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }
}
