package com.troikoss.continuum_explorer.server.omnios

import android.annotation.SuppressLint
import android.content.Context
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
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Android Host Background Full-Screen Frame Streaming Engine.
 *
 * Executes Websites (zero `<iframe>`), Full-Screen Mini-Apps, and Full-Screen PDF Reader
 * natively on the Android Host in the background and streams rendered JPEG frames at full
 * 16:9 edge-to-edge coverage to the OmniOS casting display while forwarding real mouse,
 * touch, wheel, and keyboard/shortcut events back into the Android Host engine.
 */
object OmniOSHostFrameStreamEngine {
    private const val TAG = "OmniOSHostFrameEngine"
    private const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    private val mainHandler = Handler(Looper.getMainLooper())
    private val sessions = ConcurrentHashMap<String, LiveHostSession>()
    private val sessionSeq = AtomicLong(1L)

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
            put("page", page)
            put("pageCount", pageCount)
            put("zoom", zoom.toDouble())
            put("rotation", rotation)
            put("pdfTheme", pdfTheme)
            put("fitMode", fitMode)
            put("frameSeq", frameSeq)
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
        @Volatile var lastTouchedMs: Long = System.currentTimeMillis()
        @Volatile var lastFrameJpeg: ByteArray? = null
        @Volatile var frameSeq: Long = 0L
        @Volatile var closed: Boolean = false
        @Volatile var activeDownTime: Long = 0L
        @Volatile var pointerDown: Boolean = false

        // WebView backing (web & miniapp modes)
        var webView: WebView? = null
        var virtualDisplay: VirtualDisplay? = null
        var imageReader: ImageReader? = null
        var renderBitmap: Bitmap? = null
        var renderCanvas: Canvas? = null
        val frameCaptureRunning = AtomicBoolean(false)

        // Native PDF backing (pdf mode)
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
            page = pdfPage,
            pageCount = pdfPageCount,
            zoom = pdfZoom,
            rotation = pdfRotation,
            pdfTheme = pdfTheme,
            fitMode = pdfFitMode,
            frameSeq = frameSeq
        )
    }

    fun openOrUpdateSession(
        context: Context,
        requestedSessionId: String?,
        mode: String,
        urlOrPath: String,
        width: Int = 1280,
        height: Int = 720
    ): LiveSessionStatus {
        val safeW = width.coerceIn(640, 1920)
        val safeH = height.coerceIn(360, 1080)
        val sid = requestedSessionId?.trim()?.takeIf { it.isNotEmpty() }
            ?: "host-live-${sessionSeq.getAndIncrement()}"

        val existing = sessions[sid]
        if (existing != null && !existing.closed && existing.mode == mode) {
            existing.lastTouchedMs = System.currentTimeMillis()
            if (mode == "pdf") {
                if (urlOrPath.isNotBlank() && existing.pdfFile?.absolutePath != urlOrPath) {
                    openPdfInSession(existing, File(urlOrPath))
                } else {
                    renderPdfFrame(existing)
                }
            } else {
                resizeWebSessionIfNeeded(existing, safeW, safeH)
                if (urlOrPath.isNotBlank()) {
                    navigateWebSession(existing, urlOrPath)
                }
            }
            return existing.toStatus()
        }

        // Replace any stale session with same id
        if (existing != null) {
            closeSession(sid)
        }

        // Cap concurrent background renderers to protect host memory
        if (sessions.size >= 4) {
            sessions.values.minByOrNull { it.lastTouchedMs }?.let { oldest ->
                closeSession(oldest.sessionId)
            }
        }

        val session = LiveHostSession(
            sessionId = sid,
            mode = mode,
            width = safeW,
            height = safeH
        )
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
        s.lastTouchedMs = System.currentTimeMillis()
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
                captureWebViewFrameSync(s)
            }
        }
        return s.lastFrameJpeg
    }

    fun navigate(sessionId: String, urlOrQuery: String): LiveSessionStatus? {
        val s = sessions[sessionId] ?: return null
        if (s.closed) return null
        s.lastTouchedMs = System.currentTimeMillis()
        if (s.mode == "pdf") {
            openPdfInSession(s, File(urlOrQuery))
        } else {
            navigateWebSession(s, urlOrQuery)
        }
        return s.toStatus()
    }

    fun performAction(sessionId: String, action: String, payload: JSONObject): LiveSessionStatus? {
        val s = sessions[sessionId] ?: return null
        if (s.closed) return null
        s.lastTouchedMs = System.currentTimeMillis()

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
                    s.width = payload.optInt("width", s.width).coerceIn(640, 1920)
                    s.height = payload.optInt("height", s.height).coerceIn(360, 1080)
                }
            }
            renderPdfFrame(s)
            return s.toStatus()
        }

        // Web / Mini-App actions
        runOnMainBlocking {
            val wv = s.webView ?: return@runOnMainBlocking
            when (action) {
                "back" -> if (wv.canGoBack()) wv.goBack()
                "forward" -> if (wv.canGoForward()) wv.goForward()
                "reload" -> wv.reload()
                "stop" -> wv.stopLoading()
                "resize" -> {
                    val nw = payload.optInt("width", s.width).coerceIn(640, 1920)
                    val nh = payload.optInt("height", s.height).coerceIn(360, 1080)
                    resizeWebSessionInternal(s, nw, nh)
                }
                "scroll_top" -> wv.scrollTo(0, 0)
            }
            s.canGoBack = wv.canGoBack()
            s.canGoForward = wv.canGoForward()
        }
        captureWebViewFrameAsync(s)
        return s.toStatus()
    }

    fun dispatchInput(sessionId: String, input: JSONObject): Boolean {
        val s = sessions[sessionId] ?: return false
        if (s.closed) return false
        s.lastTouchedMs = System.currentTimeMillis()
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
                }
                "key" -> {
                    val key = input.optString("key", "")
                    when (key) {
                        "ArrowRight", "PageDown", "ArrowDown", " " -> {
                            if (s.pdfPage < s.pdfPageCount - 1) s.pdfPage++
                            renderPdfFrame(s)
                        }
                        "ArrowLeft", "PageUp", "ArrowUp" -> {
                            if (s.pdfPage > 0) s.pdfPage--
                            renderPdfFrame(s)
                        }
                        "+", "=" -> {
                            s.pdfZoom = (s.pdfZoom + 0.25f).coerceIn(0.5f, 4.0f)
                            renderPdfFrame(s)
                        }
                        "-" -> {
                            s.pdfZoom = (s.pdfZoom - 0.25f).coerceIn(0.5f, 4.0f)
                            renderPdfFrame(s)
                        }
                    }
                }
            }
            return true
        }

        mainHandler.post {
            val wv = s.webView ?: return@post
            val nx = input.optDouble("nx", 0.5).toFloat().coerceIn(0f, 1f)
            val ny = input.optDouble("ny", 0.5).toFloat().coerceIn(0f, 1f)
            val px = nx * s.width
            val py = ny * s.height
            val now = SystemClock.uptimeMillis()

            try {
                when (type) {
                    "click" -> {
                        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, px, py, 0)
                        val up = MotionEvent.obtain(now, now + 35L, MotionEvent.ACTION_UP, px, py, 0)
                        wv.dispatchTouchEvent(down)
                        wv.dispatchTouchEvent(up)
                        down.recycle()
                        up.recycle()
                    }
                    "dblclick" -> {
                        repeat(2) { idx ->
                            val t = now + idx * 60L
                            val down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, px, py, 0)
                            val up = MotionEvent.obtain(t, t + 25L, MotionEvent.ACTION_UP, px, py, 0)
                            wv.dispatchTouchEvent(down)
                            wv.dispatchTouchEvent(up)
                            down.recycle()
                            up.recycle()
                        }
                    }
                    "mousedown" -> {
                        s.activeDownTime = now
                        s.pointerDown = true
                        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, px, py, 0)
                        wv.dispatchTouchEvent(down)
                        down.recycle()
                    }
                    "mousemove" -> {
                        if (s.pointerDown) {
                            val move = MotionEvent.obtain(s.activeDownTime, now, MotionEvent.ACTION_MOVE, px, py, 0)
                            wv.dispatchTouchEvent(move)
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
                            wv.dispatchGenericMotionEvent(hover)
                            hover.recycle()
                        }
                    }
                    "mouseup" -> {
                        if (s.pointerDown) {
                            val up = MotionEvent.obtain(s.activeDownTime, now, MotionEvent.ACTION_UP, px, py, 0)
                            wv.dispatchTouchEvent(up)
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
                            setAxisValue(MotionEvent.AXIS_VSCROLL, (-dy / 45f).coerceIn(-6f, 6f))
                            setAxisValue(MotionEvent.AXIS_HSCROLL, (dx / 45f).coerceIn(-6f, 6f))
                        })
                        val scroll = MotionEvent.obtain(
                            now, now, MotionEvent.ACTION_SCROLL, 1, props, coords,
                            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0
                        )
                        wv.dispatchGenericMotionEvent(scroll)
                        scroll.recycle()
                        // Also apply direct JS scroll fallback for sites without generic motion listener
                        val jsDx = dx.toInt()
                        val jsDy = dy.toInt()
                        wv.evaluateJavascript("window.scrollBy($jsDx, $jsDy);", null)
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
            } catch (e: Exception) {
                Log.w(TAG, "Input dispatch error: ${e.message}")
            }
            captureWebViewFrameAsync(s)
        }
        return true
    }

    fun closeSession(sessionId: String) {
        val s = sessions.remove(sessionId) ?: return
        s.closed = true
        synchronized(s.pdfLock) {
            runCatching { s.pdfRenderer?.close() }
            runCatching { s.pdfPfd?.close() }
            s.pdfRenderer = null
            s.pdfPfd = null
        }
        mainHandler.post {
            runCatching { s.webView?.stopLoading() }
            runCatching { s.webView?.destroy() }
            runCatching { s.virtualDisplay?.release() }
            runCatching { s.imageReader?.close() }
            runCatching { s.renderBitmap?.recycle() }
            s.webView = null
            s.virtualDisplay = null
            s.imageReader = null
            s.renderBitmap = null
            s.renderCanvas = null
        }
    }

    fun closeAllSessions() {
        val keys = sessions.keys.toList()
        keys.forEach { closeSession(it) }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun initWebViewSession(appContext: Context, session: LiveHostSession, initialUrl: String) {
        runOnMainBlocking {
            try {
                val wv = WebView(appContext).apply {
                    setBackgroundColor(Color.WHITE)
                    isFocusable = true
                    isFocusableInTouchMode = true
                    setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        databaseEnabled = true
                        useWideViewPort = true
                        loadWithOverviewMode = true
                        mediaPlaybackRequiresUserGesture = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        userAgentString = DESKTOP_USER_AGENT
                        setSupportZoom(true)
                        builtInZoomControls = false
                        displayZoomControls = false
                        allowFileAccess = true
                        allowContentAccess = true
                    }
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            session.progress = newProgress
                            session.isLoading = newProgress < 100
                            captureWebViewFrameAsync(session)
                        }

                        override fun onReceivedTitle(view: WebView?, title: String?) {
                            if (!title.isNullOrBlank()) {
                                session.currentTitle = title
                            }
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
                            return true
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            if (!url.isNullOrBlank()) session.currentUrl = url
                            session.isLoading = true
                            session.canGoBack = view?.canGoBack() == true
                            session.canGoForward = view?.canGoForward() == true
                            captureWebViewFrameAsync(session)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (!url.isNullOrBlank()) session.currentUrl = url
                            if (!view?.title.isNullOrBlank()) session.currentTitle = view?.title.orEmpty()
                            session.isLoading = false
                            session.progress = 100
                            session.canGoBack = view?.canGoBack() == true
                            session.canGoForward = view?.canGoForward() == true
                            captureWebViewFrameAsync(session)
                        }
                    }
                }

                session.webView = wv
                resizeWebSessionInternal(session, session.width, session.height)
                if (initialUrl.isNotBlank()) {
                    val normalized = normalizeUrlOrSearch(initialUrl)
                    session.currentUrl = normalized
                    session.currentTitle = normalized
                    wv.loadUrl(normalized)
                }
                startWebFramePump(session)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize host WebView session: ${e.message}")
            }
        }
    }

    private fun resizeWebSessionIfNeeded(session: LiveHostSession, w: Int, h: Int) {
        if (session.width == w && session.height == h) return
        runOnMainBlocking {
            resizeWebSessionInternal(session, w, h)
        }
    }

    private fun resizeWebSessionInternal(session: LiveHostSession, w: Int, h: Int) {
        session.width = w
        session.height = h
        val wv = session.webView ?: return
        val widthSpec = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        wv.measure(widthSpec, heightSpec)
        wv.layout(0, 0, w, h)

        runCatching { session.renderBitmap?.recycle() }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        session.renderBitmap = bmp
        session.renderCanvas = Canvas(bmp)
    }

    private fun navigateWebSession(session: LiveHostSession, rawUrl: String) {
        val target = normalizeUrlOrSearch(rawUrl)
        runOnMainBlocking {
            session.currentUrl = target
            session.isLoading = true
            session.progress = 10
            session.webView?.loadUrl(target)
        }
        captureWebViewFrameAsync(session)
    }

    private fun startWebFramePump(session: LiveHostSession) {
        if (!session.frameCaptureRunning.compareAndSet(false, true)) return
        val pump = object : Runnable {
            override fun run() {
                if (session.closed) {
                    session.frameCaptureRunning.set(false)
                    return
                }
                val idleMs = System.currentTimeMillis() - session.lastTouchedMs
                if (idleMs > 180_000L) {
                    closeSession(session.sessionId)
                    return
                }
                captureWebViewFrameOnMain(session)
                val interval = if (idleMs < 8_000L || session.isLoading) 80L else 350L
                mainHandler.postDelayed(this, interval)
            }
        }
        mainHandler.postDelayed(pump, 100L)
    }

    private fun captureWebViewFrameAsync(session: LiveHostSession) {
        mainHandler.post { captureWebViewFrameOnMain(session) }
    }

    private fun captureWebViewFrameSync(session: LiveHostSession) {
        runOnMainBlocking { captureWebViewFrameOnMain(session) }
    }

    private fun captureWebViewFrameOnMain(session: LiveHostSession) {
        if (session.closed) return
        val wv = session.webView ?: return
        val bmp = session.renderBitmap ?: return
        val canvas = session.renderCanvas ?: return
        try {
            if (wv.width != session.width || wv.height != session.height) {
                wv.measure(
                    View.MeasureSpec.makeMeasureSpec(session.width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(session.height, View.MeasureSpec.EXACTLY)
                )
                wv.layout(0, 0, session.width, session.height)
            }
            canvas.drawColor(Color.WHITE)
            wv.draw(canvas)
            val baos = ByteArrayOutputStream(64 * 1024)
            bmp.compress(Bitmap.CompressFormat.JPEG, 78, baos)
            session.lastFrameJpeg = baos.toByteArray()
            session.frameSeq++
            session.canGoBack = wv.canGoBack()
            session.canGoForward = wv.canGoForward()
            if (!wv.url.isNullOrBlank()) session.currentUrl = wv.url.orEmpty()
            if (!wv.title.isNullOrBlank()) session.currentTitle = wv.title.orEmpty()
        } catch (e: Exception) {
            Log.w(TAG, "WebView frame capture warning: ${e.message}")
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
            val canvasW = session.width.coerceIn(640, 1920)
            val canvasH = session.height.coerceIn(360, 1080)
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
                    session.lastFrameJpeg = baos.toByteArray()
                    session.frameSeq++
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

        // Also dispatch synthetic KeyboardEvent inside DOM for complex web apps like Photopea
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

    private fun runOnMainBlocking(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
            return
        }
        val latch = CountDownLatch(1)
        mainHandler.post {
            try {
                block()
            } finally {
                latch.countDown()
            }
        }
        latch.await(2500L, TimeUnit.MILLISECONDS)
    }
}
