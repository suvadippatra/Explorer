package com.troikoss.continuum_explorer.server.omnios

import android.content.Context
import android.os.Build
import android.os.Environment
import android.util.Log
import com.troikoss.continuum_explorer.data.db.SuiteActivityType
import com.troikoss.continuum_explorer.data.db.SuiteRecentDatabase
import com.troikoss.continuum_explorer.server.ContinuumHubService
import com.troikoss.continuum_explorer.server.OmniOSCastingBridge
import com.troikoss.continuum_explorer.server.ServerManager
import com.troikoss.continuum_explorer.server.SyncPlayManager
import com.troikoss.continuum_explorer.ui.converter.FileConverterDispatcher
import com.troikoss.continuum_explorer.ui.converter.OutputDestinationMode
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.engine.ApplicationEngine
import io.ktor.server.engine.embeddedServer
import io.ktor.server.cio.CIO
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.plugins.origin
import io.ktor.server.request.receiveStream
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondOutputStream
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.readBytes
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.time.Duration
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

enum class CastingSessionAuthStatus {
    APPROVED,
    PENDING,
    DENIED
}

data class CastingSessionAuthResult(
    val status: CastingSessionAuthStatus,
    val message: String = "",
    val requestId: String? = null
)

/**
 * Embedded Ktor Netty Server powering OmniOS Casting mode.
 *
 * Capabilities:
 * - Serves bundled OmniOS SDUI web client assets from `assets/omnios/`
 * - WebSocket `/ws/sdui` for authoritative state deltas, 10-byte binary touch input, and live Admin push
 * - WebSocket `/ws/syncplay` + `/api/syncplay/...` sharing the exact same [SyncPlayManager] engine
 * - Sandboxed shared file browser & download API (`/api/files/...`) for host-selected files/folders
 * - Live My Suite Mini-App host endpoints (`/api/suite/...`) for Markdown, Code, Table, Photo, and File Converter
 * - Pluggable Host Approval gate invoked before any remote client receives OmniOS desktop state
 */
object OmniOSHostServer : OmniOSCastingBridge {
    private const val TAG = "OmniOSHostServer"

    private val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineName("OmniOSHostServer"))

    @Volatile
    private var engine: ApplicationEngine? = null

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var metricsJob: Job? = null

    private data class ClientWsRecord(
        val sessionId: String,
        val clientIp: String,
        val token: String?,
        val session: WebSocketSession,
        @Volatile var approved: Boolean
    )

    private val activeSessions = ConcurrentHashMap<String, ClientWsRecord>()

    /**
     * Pluggable approval validator hooked by Phase 3's OmniOSPairingManager.
     * Localhost/loopback sessions (Built-In Screen) are always immediately approved.
     */
    @Volatile
    var sessionAuthValidator: ((token: String?, clientIp: String, deviceName: String) -> CastingSessionAuthResult)? = null

    /**
     * Pluggable pairing REST handler hooked by Phase 3's OmniOSPairingManager.
     */
    @Volatile
    var pairingRequestHandler: ((bodyJson: JSONObject, clientIp: String) -> JSONObject)? = null

    @Volatile
    var pairingStatusHandler: ((requestId: String) -> JSONObject)? = null

    @Volatile
    var activePort: Int = ServerManager.DEFAULT_CASTING_PORT
        private set

    override val isRunning: Boolean
        get() = engine != null

    override fun getActiveConnectionsCount(): Int = activeSessions.size

    init {
        OmniOSAdminConfigStore.onConfigChangedListener = { updated ->
            OmniOSStateEngine.handleAdminConfigUpdated(updated)
            OmniOSAudioRoutingManager.syncRouteFromAdmin(updated.audioRoute)
        }
        OmniOSStateEngine.onDeltaBroadcast = { deltaArr ->
            broadcastToApproved(
                JSONObject().apply {
                    put("op", 0x20) // STATE_DELTA
                    put("delta", deltaArr)
                }.toString()
            )
        }
        OmniOSStateEngine.onAdminConfigBroadcast = { configJson ->
            broadcastToApproved(
                JSONObject().apply {
                    put("op", 0x30) // ADMIN_CONFIG
                    put("config", configJson)
                }.toString()
            )
        }
        OmniOSStateEngine.onBootActivatedBroadcast = {
            broadcastToApproved(
                JSONObject().apply {
                    put("op", 0x32) // BOOT_ACTIVATE (4-dot Assistant -> Samsung DeX sweep)
                    put("bootActivated", true)
                }.toString()
            )
        }
        OmniOSStateEngine.onRemoteInputBroadcast = { inputJson ->
            broadcastToApproved(
                JSONObject().apply {
                    put("op", 0x06) // REMOTE_INPUT_EVENT
                    put("input", inputJson)
                }.toString()
            )
        }
        OmniOSStateEngine.onOpenHostBrowserCallback = { url ->
            appContextRef?.let { ctx ->
                OmniOSDocumentPreviewEngine.openInHostDefaultBrowser(ctx, url)
            }
        }
    }

    /**
     * Called by PairingManager when Host approves a pending session token so any waiting
     * WebSocket unlocks immediately without requiring a manual page reload.
     */
    fun notifySessionApproved(token: String) {
        serverScope.launch {
            val fullSync = JSONObject().apply {
                put("op", 0x21)
                put("state", OmniOSStateEngine.buildFullSyncJson())
            }.toString()
            for (rec in activeSessions.values) {
                if (!rec.approved && rec.token == token) {
                    rec.approved = true
                    OmniOSStateEngine.notifyRemoteDisplayConnected(isBuiltInPreview = false)
                    try {
                        rec.session.send(Frame.Text(fullSync))
                    } catch (_: Exception) {}
                }
            }
        }
    }

    /**
     * Called by PairingManager when Host denies a pending session token.
     */
    fun notifySessionDenied(token: String) {
        serverScope.launch {
            val denyPayload = JSONObject().apply {
                put("op", 0x50) // DISCONNECT_BARRIER
                put("reason", "denied")
                put("message", "Connection denied by Host.")
            }.toString()
            for (rec in activeSessions.values) {
                if (rec.token == token) {
                    rec.approved = false
                    try {
                        rec.session.send(Frame.Text(denyPayload))
                    } catch (_: Exception) {}
                }
            }
        }
    }

    override suspend fun startOrThrow(context: Context, port: Int) {
        if (engine != null) return
        val appContext = context.applicationContext
        appContextRef = appContext
        activePort = port
        OmniOSAdminConfigStore.init(appContext)
        OmniOSStateEngine.resetSessionState()
        OmniOSStateEngine.refreshSystemMetrics(appContext)

        val server = embeddedServer(CIO, port = port, host = "0.0.0.0") {
            install(WebSockets) {
                pingPeriod = Duration.ofSeconds(12)
                timeout = Duration.ofSeconds(30)
                maxFrameSize = Long.MAX_VALUE
                masking = false
            }

            install(CORS) {
                anyHost()
                allowMethod(HttpMethod.Get)
                allowMethod(HttpMethod.Post)
                allowMethod(HttpMethod.Options)
                allowHeader(HttpHeaders.ContentType)
                allowHeader(HttpHeaders.Authorization)
            }

            routing {
                // --- 1. STATIC OMNIOS SDUI CLIENT ASSETS ---
                get("/") {
                    serveBundledAsset(call, appContext, "index.html", "text/html; charset=utf-8")
                }
                get("/css/{path...}") {
                    val rel = call.parameters.getAll("path")?.joinToString("/") ?: ""
                    serveBundledAsset(call, appContext, "css/$rel", "text/css; charset=utf-8")
                }
                get("/js/{path...}") {
                    val rel = call.parameters.getAll("path")?.joinToString("/") ?: ""
                    serveBundledAsset(call, appContext, "js/$rel", "application/javascript; charset=utf-8")
                }
                get("/assets/{path...}") {
                    val rel = call.parameters.getAll("path")?.joinToString("/") ?: ""
                    serveBundledAsset(call, appContext, "assets/$rel", guessMimeType(rel))
                }

                // --- 2. HOST INFO & PAIRING ENDPOINTS ---
                get("/api/suite/host-info") {
                    val admin = OmniOSAdminConfigStore.settings.value
                    val info = JSONObject().apply {
                        put("deviceName", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
                        put("ip", ServerManager.resolveLocalIpAddress())
                        put("port", activePort)
                        put("requireApproval", admin.requireHostApproval)
                        put("theme", admin.theme)
                        put("allowedApps", JSONArray(admin.allowedApps.toList()))
                    }
                    call.respondText(info.toString(), ContentType.Application.Json)
                }

                post("/api/pair/request") {
                    val clientIp = call.request.origin.remoteHost
                    val body = try { JSONObject(call.receiveText()) } catch (_: Exception) { JSONObject() }
                    val handler = pairingRequestHandler
                    if (handler != null) {
                        val res = handler(body, clientIp)
                        call.respondText(res.toString(), ContentType.Application.Json)
                    } else {
                        val token = "auto-${System.currentTimeMillis()}"
                        val res = JSONObject().apply {
                            put("status", "APPROVED")
                            put("sessionToken", token)
                        }
                        call.respondText(res.toString(), ContentType.Application.Json)
                    }
                }

                get("/api/pair/status/{requestId}") {
                    val reqId = call.parameters["requestId"].orEmpty()
                    val handler = pairingStatusHandler
                    if (handler != null) {
                        call.respondText(handler(reqId).toString(), ContentType.Application.Json)
                    } else {
                        call.respondText("""{"status":"APPROVED"}""", ContentType.Application.Json)
                    }
                }

                // --- 3. HOST ADMIN GOVERNANCE API ---
                get("/api/admin/config") {
                    call.respondText(
                        OmniOSAdminConfigStore.settings.value.toJson().toString(),
                        ContentType.Application.Json
                    )
                }

                post("/api/admin/config") {
                    try {
                        val json = JSONObject(call.receiveText())
                        if (json.has("touchInputEnabled")) {
                            OmniOSAdminConfigStore.setTouchInputEnabled(json.getBoolean("touchInputEnabled"))
                        }
                        if (json.has("theme")) {
                            OmniOSAdminConfigStore.setTheme(json.getString("theme"))
                        }
                        if (json.has("darkMode")) {
                            OmniOSAdminConfigStore.setDarkMode(json.getBoolean("darkMode"))
                        }
                        if (json.has("brightness")) {
                            OmniOSAdminConfigStore.setBrightness(json.getInt("brightness"))
                        }
                        if (json.has("audioRoute")) {
                            OmniOSAdminConfigStore.setAudioRoute(json.getString("audioRoute"))
                        }
                        if (json.has("animationDuration")) {
                            OmniOSAdminConfigStore.setAnimationDuration(json.getInt("animationDuration"))
                        }
                        if (json.has("textScalePercent")) {
                            OmniOSAdminConfigStore.setTextScalePercent(json.getInt("textScalePercent"))
                        }
                        if (json.has("uiDensityPercent")) {
                            OmniOSAdminConfigStore.setUiDensityPercent(json.getInt("uiDensityPercent"))
                        }
                        if (json.has("cursorSpeedPercent")) {
                            OmniOSAdminConfigStore.setCursorSpeedPercent(json.getInt("cursorSpeedPercent"))
                        }
                        if (json.has("fullStorageAccessEnabled")) {
                            OmniOSAdminConfigStore.setFullStorageAccessEnabled(json.getBoolean("fullStorageAccessEnabled"))
                        }
                        if (json.has("showDesktopIcons")) {
                            OmniOSAdminConfigStore.setShowDesktopIcons(json.getBoolean("showDesktopIcons"))
                        }
                        if (json.has("nightLightEnabled")) {
                            OmniOSAdminConfigStore.setNightLightEnabled(json.getBoolean("nightLightEnabled"))
                        }
                        if (json.has("activeCastMethod")) {
                            OmniOSAdminConfigStore.setActiveCastMethod(json.getString("activeCastMethod"))
                        }
                        if (json.has("allowedApps")) {
                            val arr = json.getJSONArray("allowedApps")
                            val set = mutableSetOf<String>()
                            for (i in 0 until arr.length()) set.add(arr.getString(i))
                            OmniOSAdminConfigStore.setAllowedApps(set)
                        }
                        call.respondText("""{"success":true}""", ContentType.Application.Json)
                    } catch (e: Exception) {
                        call.respondText(
                            JSONObject().put("success", false).put("error", e.message).toString(),
                            ContentType.Application.Json,
                            HttpStatusCode.BadRequest
                        )
                    }
                }

                post("/api/admin/icons") {
                    try {
                        val json = JSONObject(call.receiveText())
                        val iconsObj = json.optJSONObject("icons")
                        if (iconsObj != null) {
                            val keys = iconsObj.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                OmniOSAdminConfigStore.setCustomIcon(k, iconsObj.optString(k))
                            }
                        }
                        call.respondText("""{"success":true}""", ContentType.Application.Json)
                    } catch (e: Exception) {
                        call.respondText(
                            JSONObject().put("success", false).put("error", e.message).toString(),
                            ContentType.Application.Json,
                            HttpStatusCode.BadRequest
                        )
                    }
                }

                // --- 4. SANDBOXED SHARED FILES BROWSER, PDF RENDERER, OFFICE EXTRACTOR & CAST BROWSER ---
                get("/api/files/list") {
                    val requestedPath = call.request.queryParameters["path"]?.trim().orEmpty()
                    val result = buildSharedFilesListingJson(requestedPath)
                    call.respondText(result.toString(), ContentType.Application.Json)
                }

                get("/api/files/download") {
                    val path = call.request.queryParameters["path"]?.trim().orEmpty()
                    val file = File(path)
                    if (!OmniOSAdminConfigStore.isFilePermittedForCasting(file) || !file.isFile) {
                        call.respond(HttpStatusCode.Forbidden, "File is not in host-shared paths")
                        return@get
                    }
                    ContinuumHubService.recordLog(
                        call.request.origin.remoteHost,
                        "CAST",
                        "DOWNLOAD",
                        file.name,
                        file.length()
                    )
                    call.respondFileWithRangeSupport(file, inline = false)
                }

                get("/api/files/raw") {
                    val path = call.request.queryParameters["path"]?.trim().orEmpty()
                    val file = File(path)
                    if (!OmniOSAdminConfigStore.isFilePermittedForCasting(file) || !file.isFile) {
                        call.respond(HttpStatusCode.Forbidden, "File is not in host-shared paths")
                        return@get
                    }
                    call.respondFileWithRangeSupport(file, inline = true)
                }

                post("/api/files/upload") {
                    val clientIp = call.request.origin.remoteHost
                    try {
                        val rawName = call.request.queryParameters["name"]?.trim().orEmpty()
                            .replace(Regex("[/\\\\:*?\"<>|]"), "_")
                            .ifBlank { "OmniOS_Upload_${System.currentTimeMillis()}.bin" }
                        val requestedDir = call.request.queryParameters["dir"]?.trim().orEmpty()

                        val uploadDir: File = if (requestedDir.isNotBlank() && requestedDir != "/") {
                            val candidateDir = File(requestedDir)
                            if (candidateDir.exists() && candidateDir.isDirectory &&
                                OmniOSAdminConfigStore.isFilePermittedForCasting(candidateDir)
                            ) {
                                candidateDir
                            } else {
                                File(
                                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                                    "OmniOS_Uploads"
                                ).apply { if (!exists()) mkdirs() }
                            }
                        } else {
                            File(
                                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                                "OmniOS_Uploads"
                            ).apply { if (!exists()) mkdirs() }
                        }

                        OmniOSAdminConfigStore.addSharedPath(uploadDir.absolutePath)

                        var targetFile = File(uploadDir, rawName)
                        if (targetFile.exists()) {
                            val base = rawName.substringBeforeLast('.', rawName)
                            val ext = rawName.substringAfterLast('.', "")
                            val suffix = if (ext.isNotEmpty() && base != rawName) ".$ext" else ""
                            var counter = 1
                            while (targetFile.exists() && counter < 999) {
                                targetFile = File(uploadDir, "${base}_($counter)$suffix")
                                counter++
                            }
                        }

                        var bytesWritten = 0L
                        call.receiveStream().use { input ->
                            targetFile.outputStream().buffered(64 * 1024).use { output ->
                                bytesWritten = input.copyTo(output)
                            }
                        }

                        ContinuumHubService.recordLog(
                            clientIp,
                            "CAST",
                            "UPLOAD",
                            "${targetFile.name} -> ${uploadDir.name}",
                            bytesWritten
                        )

                        val res = JSONObject().apply {
                            put("success", true)
                            put("fileName", targetFile.name)
                            put("filePath", targetFile.absolutePath)
                            put("directory", uploadDir.absolutePath)
                            put("sizeBytes", bytesWritten)
                            put("sizeFormatted", formatFileSize(bytesWritten))
                        }
                        call.respondText(res.toString(), ContentType.Application.Json)
                    } catch (e: Exception) {
                        call.respondText(
                            JSONObject().put("success", false).put("error", e.message ?: "Upload failed").toString(),
                            ContentType.Application.Json,
                            HttpStatusCode.InternalServerError
                        )
                    }
                }

                post("/api/files/mkdir") {
                    try {
                        val body = JSONObject(call.receiveText())
                        val parentDirPath = body.optString("parentPath", "").trim()
                        val folderName = body.optString("name", "").trim()
                            .replace(Regex("[/\\\\:*?\"<>|]"), "_")
                        if (folderName.isBlank()) {
                            call.respondText("""{"success":false,"error":"Folder name required"}""", ContentType.Application.Json, HttpStatusCode.BadRequest)
                            return@post
                        }
                        val baseDir = if (parentDirPath.isNotBlank() && parentDirPath != "/") {
                            File(parentDirPath)
                        } else {
                            File(
                                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                                "OmniOS_Uploads"
                            ).apply { if (!exists()) mkdirs() }
                        }
                        if (!OmniOSAdminConfigStore.isFilePermittedForCasting(baseDir) || !baseDir.isDirectory) {
                            call.respondText("""{"success":false,"error":"Target directory not permitted"}""", ContentType.Application.Json, HttpStatusCode.Forbidden)
                            return@post
                        }
                        val newDir = File(baseDir, folderName)
                        val created = if (newDir.exists()) true else newDir.mkdirs()
                        OmniOSAdminConfigStore.addSharedPath(newDir.absolutePath)
                        call.respondText(
                            JSONObject().put("success", created).put("path", newDir.absolutePath).put("name", newDir.name).toString(),
                            ContentType.Application.Json
                        )
                    } catch (e: Exception) {
                        call.respondText(
                            JSONObject().put("success", false).put("error", e.message ?: "Failed to create folder").toString(),
                            ContentType.Application.Json,
                            HttpStatusCode.InternalServerError
                        )
                    }
                }

                get("/api/files/pdf/info") {
                    val path = call.request.queryParameters["path"]?.trim().orEmpty()
                    val file = File(path)
                    if (!OmniOSAdminConfigStore.isFilePermittedForCasting(file) || !file.isFile) {
                        call.respondText("""{"success":false,"error":"File is not in host-shared paths"}""", ContentType.Application.Json, HttpStatusCode.Forbidden)
                        return@get
                    }
                    val info = OmniOSDocumentPreviewEngine.getPdfInfoJson(file)
                    call.respondText(info.toString(), ContentType.Application.Json)
                }

                get("/api/files/pdf/page") {
                    val path = call.request.queryParameters["path"]?.trim().orEmpty()
                    val pageIdx = call.request.queryParameters["page"]?.toIntOrNull() ?: 0
                    val width = call.request.queryParameters["width"]?.toIntOrNull() ?: 1440
                    val file = File(path)
                    if (!OmniOSAdminConfigStore.isFilePermittedForCasting(file) || !file.isFile) {
                        call.respond(HttpStatusCode.Forbidden, "File is not in host-shared paths")
                        return@get
                    }
                    val bytes = OmniOSDocumentPreviewEngine.renderPdfPageBytes(file, pageIdx, width)
                    if (bytes == null) {
                        call.respond(HttpStatusCode.NotFound, "Unable to render PDF page")
                    } else {
                        call.respondBytes(bytes, ContentType.Image.JPEG)
                    }
                }

                get("/api/files/office/preview") {
                    val path = call.request.queryParameters["path"]?.trim().orEmpty()
                    val file = File(path)
                    if (!OmniOSAdminConfigStore.isFilePermittedForCasting(file) || !file.isFile) {
                        call.respondText("""{"success":false,"error":"File is not in host-shared paths"}""", ContentType.Application.Json, HttpStatusCode.Forbidden)
                        return@get
                    }
                    val previewJson = OmniOSDocumentPreviewEngine.buildOfficePreviewJson(file)
                    call.respondText(previewJson.toString(), ContentType.Application.Json)
                }

                get("/api/browser/proxy") {
                    val targetUrl = call.request.queryParameters["url"]?.trim().orEmpty()
                    try {
                        val (html, _) = OmniOSDocumentPreviewEngine.fetchProxiedWebPage(targetUrl)
                        call.respondText(html, ContentType.Text.Html)
                    } catch (e: Exception) {
                        val fallbackHtml = """
                            <!DOCTYPE html>
                            <html>
                            <head><meta charset="utf-8"><style>
                              body { font-family: system-ui, sans-serif; background:#0d1322; color:#f1f5f9; padding:32px; }
                              .card { background:rgba(255,255,255,0.06); border:1px solid rgba(255,255,255,0.12); border-radius:14px; padding:24px; max-width:640px; margin:24px auto; }
                              h2 { margin-top:0; color:#60a5fa; }
                              code { color:#93c5fd; word-break:break-all; }
                            </style></head>
                            <body>
                              <div class="card">
                                <h2>Unable to load in embedded frame</h2>
                                <p>Target URL: <code>${targetUrl}</code></p>
                                <p>Error: ${e.message ?: "Connection refused"}</p>
                                <p>Use the <b>Open on Device Browser</b> button in the toolbar to view this site on the host device's default browser.</p>
                              </div>
                            </body>
                            </html>
                        """.trimIndent()
                        call.respondText(fallbackHtml, ContentType.Text.Html)
                    }
                }

                post("/api/browser/open-on-host") {
                    val body = try { JSONObject(call.receiveText()) } catch (_: Exception) { JSONObject() }
                    val url = body.optString("url", "")
                    val ok = OmniOSDocumentPreviewEngine.openInHostDefaultBrowser(appContext, url)
                    call.respondText(JSONObject().put("success", ok).toString(), ContentType.Application.Json)
                }

                // --- 5. MY SUITE MINI-APPS LIVE HOST BRIDGE ---
                get("/api/suite/read") {
                    val path = call.request.queryParameters["path"]?.trim().orEmpty()
                    val file = File(path)
                    if (!OmniOSAdminConfigStore.isFilePermittedForCasting(file) || !file.isFile) {
                        call.respondText("""{"success":false,"error":"Access denied"}""", ContentType.Application.Json, HttpStatusCode.Forbidden)
                        return@get
                    }
                    if (file.length() > 4 * 1024 * 1024) {
                        call.respondText("""{"success":false,"error":"File exceeds 4MB editor limit"}""", ContentType.Application.Json, HttpStatusCode.PayloadTooLarge)
                        return@get
                    }
                    val content = try { file.readText() } catch (e: Exception) {
                        call.respondText(JSONObject().put("success", false).put("error", e.message).toString(), ContentType.Application.Json, HttpStatusCode.InternalServerError)
                        return@get
                    }
                    val res = JSONObject().apply {
                        put("success", true)
                        put("fileName", file.name)
                        put("filePath", file.absolutePath)
                        put("content", content)
                    }
                    call.respondText(res.toString(), ContentType.Application.Json)
                }

                post("/api/suite/save") {
                    try {
                        val body = JSONObject(call.receiveText())
                        val requestedPath = body.optString("filePath", "").trim()
                        val fileName = body.optString("fileName", "untitled.txt").trim()
                            .replace(Regex("[/\\\\:*?\"<>|]"), "_")
                            .ifBlank { "untitled.txt" }
                        val content = body.optString("content", "")
                        val toolId = body.optString("tool", "markdown_studio")

                        val targetFile: File = if (requestedPath.isNotBlank()) {
                            val candidate = File(requestedPath)
                            if (!OmniOSAdminConfigStore.isFilePermittedForCasting(candidate)) {
                                call.respondText("""{"success":false,"error":"Target file is outside host-shared paths"}""", ContentType.Application.Json, HttpStatusCode.Forbidden)
                                return@post
                            }
                            candidate
                        } else {
                            val suiteDir = File(
                                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                                "ContinuumSuite/OmniOS"
                            ).apply { if (!exists()) mkdirs() }
                            File(suiteDir, fileName).also {
                                OmniOSAdminConfigStore.addSharedPath(suiteDir.absolutePath)
                            }
                        }

                        targetFile.writeText(content)
                        try {
                            val (resolvedToolId, resolvedToolName) = when (toolId) {
                                "code_studio" -> "code_studio" to "Code Studio"
                                "table_studio" -> "table_studio" to "Table Studio"
                                "photo_studio" -> "photo_studio" to "Photo Studio"
                                else -> "markdown_studio" to "Markdown Studio"
                            }
                            SuiteRecentDatabase.recordFileActivity(
                                context = appContext,
                                file = targetFile,
                                editorToolId = resolvedToolId,
                                editorToolName = resolvedToolName,
                                activityType = if (requestedPath.isBlank()) SuiteActivityType.CREATED else SuiteActivityType.EDITED
                            )
                        } catch (_: Exception) {}

                        ContinuumHubService.recordLog(call.request.origin.remoteHost, "CAST", "SAVE", targetFile.name, content.length.toLong())
                        val res = JSONObject().apply {
                            put("success", true)
                            put("filePath", targetFile.absolutePath)
                            put("fileName", targetFile.name)
                        }
                        call.respondText(res.toString(), ContentType.Application.Json)
                    } catch (e: Exception) {
                        call.respondText(
                            JSONObject().put("success", false).put("error", e.message ?: "Save failed").toString(),
                            ContentType.Application.Json,
                            HttpStatusCode.InternalServerError
                        )
                    }
                }

                get("/api/suite/converter/targets") {
                    val path = call.request.queryParameters["path"]?.trim().orEmpty()
                    val file = File(path)
                    if (!OmniOSAdminConfigStore.isFilePermittedForCasting(file) || !file.isFile) {
                        call.respondText("""{"success":false,"targets":[]}""", ContentType.Application.Json, HttpStatusCode.Forbidden)
                        return@get
                    }
                    val item = FileConverterDispatcher.createQueueItem(file)
                    val res = JSONObject().apply {
                        put("success", item != null)
                        put("sourceExtension", item?.sourceExtension ?: file.extension)
                        put("targets", JSONArray(item?.availableTargets ?: emptyList<String>()))
                        put("defaultTarget", item?.targetFormat ?: "")
                    }
                    call.respondText(res.toString(), ContentType.Application.Json)
                }

                post("/api/suite/converter/run") {
                    try {
                        val body = JSONObject(call.receiveText())
                        val path = body.optString("path", "").trim()
                        val targetFormat = body.optString("targetFormat", "").trim().lowercase(Locale.ROOT)
                        val file = File(path)
                        if (!OmniOSAdminConfigStore.isFilePermittedForCasting(file) || !file.isFile) {
                            call.respondText("""{"success":false,"error":"Source file is not shared"}""", ContentType.Application.Json, HttpStatusCode.Forbidden)
                            return@post
                        }
                        val queueItem = FileConverterDispatcher.createQueueItem(file)
                        if (queueItem == null || targetFormat !in queueItem.availableTargets) {
                            call.respondText("""{"success":false,"error":"Unsupported conversion format"}""", ContentType.Application.Json, HttpStatusCode.BadRequest)
                            return@post
                        }
                        val prepared = queueItem.copy(targetFormat = targetFormat)
                        val convertedResult = FileConverterDispatcher.convertSingleItem(
                            context = appContext,
                            item = prepared,
                            destinationMode = OutputDestinationMode.CONVERTED_SUBFOLDER,
                            customFolder = null,
                            onProgress = { _, _ -> }
                        )
                        if (convertedResult.isSuccess) {
                            val outFile = convertedResult.getOrThrow()
                            outFile.parentFile?.let { OmniOSAdminConfigStore.addSharedPath(it.absolutePath) }
                            val encodedOut = URLEncoder.encode(outFile.absolutePath, "UTF-8")
                            val res = JSONObject().apply {
                                put("success", true)
                                put("outputName", outFile.name)
                                put("outputPath", outFile.absolutePath)
                                put("downloadUrl", "/api/files/download?path=$encodedOut")
                            }
                            call.respondText(res.toString(), ContentType.Application.Json)
                        } else {
                            call.respondText(
                                JSONObject().put("success", false).put("error", convertedResult.exceptionOrNull()?.message ?: "Conversion failed").toString(),
                                ContentType.Application.Json,
                                HttpStatusCode.InternalServerError
                            )
                        }
                    } catch (e: Exception) {
                        call.respondText(
                            JSONObject().put("success", false).put("error", e.message ?: "Conversion error").toString(),
                            ContentType.Application.Json,
                            HttpStatusCode.InternalServerError
                        )
                    }
                }

                // --- 6. SYNCPLAY ENGINE BRIDGE (SAME ENGINE AS FTP HOSTING) ---
                webSocket("/ws/syncplay") {
                    val clientIp = call.request.origin.remoteHost
                    val peerId = "omnios-${System.currentTimeMillis()}-${(1000..9999).random()}"
                    val initialName = call.request.queryParameters["name"]?.take(28) ?: "OmniOS-${clientIp.substringAfterLast('.')}"
                    SyncPlayManager.handleWebSocketSession(
                        peerId = peerId,
                        clientIp = clientIp,
                        initialName = initialName,
                        session = this,
                        appContext = appContext
                    )
                }

                get("/api/syncplay/state") {
                    call.respondText(SyncPlayManager.buildStateJson("STATE").toString(), ContentType.Application.Json)
                }

                get("/api/syncplay/stream") {
                    val state = SyncPlayManager.roomState.value
                    val file = if (state.isActive && state.mediaFilePath.isNotBlank()) File(state.mediaFilePath) else null
                    if (file == null || !file.exists() || !file.isFile) {
                        call.respondText("No active SyncPlay media", status = HttpStatusCode.NotFound)
                        return@get
                    }
                    call.respondFileWithRangeSupport(file, inline = true)
                }

                post("/api/syncplay/command") {
                    val clientIp = call.request.origin.remoteHost
                    try {
                        val body = JSONObject(call.receiveText())
                        val action = body.optString("action", "PLAY").uppercase(Locale.ROOT)
                        val actorName = body.optString("name", "OmniOS-${clientIp.substringAfterLast('.')}").take(28)
                        val passcode = body.optString("passcode", "").trim()
                        val posMs = if (body.has("positionMs")) body.optLong("positionMs") else null
                        val speed = if (body.has("speed")) body.optDouble("speed", 1.0).toFloat() else null

                        val ok = SyncPlayManager.triggerScheduledCommand(
                            context = appContext,
                            action = action,
                            targetPositionMs = posMs,
                            speed = speed,
                            actorName = actorName,
                            providedPasscode = passcode
                        )
                        if (!ok) {
                            call.respondText(
                                JSONObject().put("success", false).put("message", "Rejected: check passcode or guest permissions.").toString(),
                                ContentType.Application.Json,
                                HttpStatusCode.Forbidden
                            )
                        } else {
                            call.respondText(
                                JSONObject().put("success", true).put("state", SyncPlayManager.buildStateJson("COMMAND")).toString(),
                                ContentType.Application.Json
                            )
                        }
                    } catch (e: Exception) {
                        call.respondText(
                            JSONObject().put("success", false).put("message", e.message ?: "Error").toString(),
                            ContentType.Application.Json,
                            HttpStatusCode.BadRequest
                        )
                    }
                }

                // --- 7. AUTHORITATIVE SDUI & 10-BYTE BINARY TOUCH WEBSOCKET ---
                webSocket("/ws/sdui") {
                    val clientIp = call.request.origin.remoteHost
                    val token = call.request.queryParameters["token"]
                    val mode = call.request.queryParameters["mode"].orEmpty()
                    val deviceName = call.request.queryParameters["name"] ?: "Display ($clientIp)"
                    val isBuiltInPreview = mode == "builtin_screen"

                    // Web Cast, Built-in Screen, Wired Cast, Wireless Display require no host approval;
                    // App-to-App Cast asks permission on the Receiver side before opening this surface.
                    val authResult = sessionAuthValidator?.invoke(token, clientIp, deviceName)
                        ?: CastingSessionAuthResult(CastingSessionAuthStatus.APPROVED)

                    val sessionId = "${System.currentTimeMillis()}_${(1000..9999).random()}"
                    val record = ClientWsRecord(
                        sessionId = sessionId,
                        clientIp = clientIp,
                        token = token,
                        session = this,
                        approved = authResult.status == CastingSessionAuthStatus.APPROVED
                    )
                    activeSessions[sessionId] = record
                    ContinuumHubService.recordLog(clientIp, "CAST", "WS_OPEN", "OmniOS client connected ($deviceName)")

                    try {
                        when (authResult.status) {
                            CastingSessionAuthStatus.APPROVED -> {
                                OmniOSStateEngine.notifyRemoteDisplayConnected(isBuiltInPreview = isBuiltInPreview)
                                sendFullSync(this)
                            }
                            CastingSessionAuthStatus.PENDING -> {
                                val barrier = JSONObject().apply {
                                    put("op", 0x50)
                                    put("reason", "pending_approval")
                                    put("requestId", authResult.requestId ?: "")
                                    put("message", authResult.message.ifBlank { "Waiting for Host Approval..." })
                                }
                                send(Frame.Text(barrier.toString()))
                            }
                            CastingSessionAuthStatus.DENIED -> {
                                val barrier = JSONObject().apply {
                                    put("op", 0x50)
                                    put("reason", "denied")
                                    put("message", authResult.message.ifBlank { "Connection denied by Host." })
                                }
                                send(Frame.Text(barrier.toString()))
                            }
                        }

                        for (frame in incoming) {
                            if (!record.approved) {
                                // Only answer heartbeats while waiting for host approval
                                if (frame is Frame.Text) {
                                    val obj = try { JSONObject(frame.readText()) } catch (_: Exception) { null }
                                    if (obj?.optInt("op") == 0x40) {
                                        val ack = JSONObject().apply {
                                            put("op", 0x41)
                                            put("ts", obj.optLong("ts"))
                                            put("serverTs", System.currentTimeMillis())
                                        }
                                        send(Frame.Text(ack.toString()))
                                    }
                                }
                                continue
                            }

                            when (frame) {
                                is Frame.Binary -> handleBinaryTouchFrame(frame.readBytes())
                                is Frame.Text -> handleSduiJsonFrame(this, frame.readText())
                                else -> Unit
                            }
                        }
                    } catch (_: ClosedReceiveChannelException) {
                        Log.i(TAG, "OmniOS WS closed cleanly: $sessionId")
                    } catch (e: Throwable) {
                        Log.w(TAG, "OmniOS WS error ($sessionId): ${e.message}")
                    } finally {
                        activeSessions.remove(sessionId)
                    }
                }
            }
        }

        server.start(wait = false)
        engine = server
        startMetricsLoop(appContext)
        OmniOSDiscoveryManager.registerHostService(appContext, port)
        Log.i(TAG, "OmniOS Host Server started on :$port")
    }

    override suspend fun stop(graceful: Boolean) {
        OmniOSDiscoveryManager.unregisterHostService()
        OmniOSDisplayProjectionManager.stopWiredProjection()
        OmniOSStateEngine.setTouchpadFullScreenVisible(false)
        OmniOSStateEngine.setFloatingPipBubbleVisible(false)
        metricsJob?.cancel()
        metricsJob = null
        val current = engine
        engine = null
        activeSessions.clear()
        try {
            if (graceful) {
                current?.stop(gracePeriodMillis = 600L, timeoutMillis = 1500L)
            } else {
                current?.stop(gracePeriodMillis = 100L, timeoutMillis = 300L)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Error stopping OmniOS Host Server: ${e.message}")
        }
    }

    private fun startMetricsLoop(appContext: Context) {
        metricsJob?.cancel()
        metricsJob = serverScope.launch {
            while (isActive && engine != null) {
                delay(4000L)
                if (activeSessions.isNotEmpty()) {
                    OmniOSStateEngine.refreshSystemMetrics(appContext)
                }
            }
        }
    }

    private suspend fun sendFullSync(session: WebSocketSession) {
        val fullSync = JSONObject().apply {
            put("op", 0x21) // FULL_SYNC
            put("state", OmniOSStateEngine.buildFullSyncJson())
        }
        session.send(Frame.Text(fullSync.toString()))
    }

    private fun handleBinaryTouchFrame(bytes: ByteArray) {
        if (bytes.size < 10) return
        val buffer = ByteBuffer.wrap(bytes)
        val opcode = buffer.get().toInt() and 0xFF
        val pointerId = buffer.get().toInt() and 0xFF
        val rawX = buffer.short.toInt() and 0xFFFF
        val rawY = buffer.short.toInt() and 0xFFFF
        val normX = rawX / 65535.0f
        val normY = rawY / 65535.0f
        OmniOSStateEngine.recordTouchPacket(opcode, pointerId, normX, normY)
    }

    private suspend fun handleSduiJsonFrame(session: WebSocketSession, text: String) {
        try {
            val json = JSONObject(text)
            when (json.optInt("op", -1)) {
                0x22 -> sendFullSync(session) // SYNC_REQUEST

                0x40 -> { // HEARTBEAT
                    val ack = JSONObject().apply {
                        put("op", 0x41)
                        put("ts", json.optLong("ts"))
                        put("serverTs", System.currentTimeMillis())
                    }
                    session.send(Frame.Text(ack.toString()))
                }

                0x10 -> OmniOSStateEngine.handleWindowAction(json) // WINDOW_ACTION

                0x11 -> OmniOSStateEngine.handleAppAction(json) // APP_ACTION

                0x31 -> handleAdminCommandFromClient(json) // ADMIN_COMMAND

                0x32 -> OmniOSStateEngine.activateRemoteBootSequence() // BOOT_ACTIVATE

                0x06 -> OmniOSStateEngine.dispatchHostRemoteInput(json.optJSONObject("input") ?: json) // REMOTE_INPUT_EVENT
            }
        } catch (e: Exception) {
            Log.w(TAG, "Malformed SDUI JSON: ${e.message}")
        }
    }

    private fun handleAdminCommandFromClient(json: JSONObject) {
        val vis = OmniOSAdminConfigStore.settings.value.settingsVisibility
        when (json.optString("cmd")) {
            "set_theme" -> if (vis["appearance"] == true) OmniOSAdminConfigStore.setTheme(json.optString("theme", "dex"))
            "set_dark_mode" -> if (vis["appearance"] == true) OmniOSAdminConfigStore.setDarkMode(json.optBoolean("darkMode", true))
            "set_brightness" -> if (vis["appearance"] == true) OmniOSAdminConfigStore.setBrightness(json.optInt("brightness", 100))
            "set_animation_duration" -> if (vis["animation"] == true) OmniOSAdminConfigStore.setAnimationDuration(json.optInt("duration", 300))
            "set_text_scale" -> if (vis["appearance"] == true) OmniOSAdminConfigStore.setTextScalePercent(json.optInt("textScalePercent", 100))
            "set_ui_density" -> if (vis["appearance"] == true) OmniOSAdminConfigStore.setUiDensityPercent(json.optInt("uiDensityPercent", 100))
            "set_cursor_speed" -> OmniOSAdminConfigStore.setCursorSpeedPercent(json.optInt("cursorSpeedPercent", 100))
            "set_audio_route" -> if (vis["sound"] == true) OmniOSAdminConfigStore.setAudioRoute(json.optString("route", "receiver"))
            "set_show_desktop_icons" -> OmniOSAdminConfigStore.setShowDesktopIcons(json.optBoolean("showDesktopIcons", false))
            "set_night_light" -> OmniOSAdminConfigStore.setNightLightEnabled(json.optBoolean("nightLightEnabled", false))
            "set_full_storage" -> if (vis["storage"] == true) OmniOSAdminConfigStore.setFullStorageAccessEnabled(json.optBoolean("fullStorageAccessEnabled", true))
            "open_host_browser" -> {
                val url = json.optString("url", "")
                if (url.isNotBlank()) {
                    appContextRef?.let { ctx ->
                        OmniOSDocumentPreviewEngine.openInHostDefaultBrowser(ctx, url)
                    }
                }
            }
            "set_custom_icon" -> if (vis["appearance"] == true) {
                OmniOSAdminConfigStore.setCustomIcon(json.optString("iconId"), json.optString("svg"))
            }
        }
    }

    private fun broadcastToApproved(payload: String) {
        serverScope.launch {
            for (rec in activeSessions.values) {
                if (!rec.approved) continue
                try {
                    rec.session.send(Frame.Text(payload))
                } catch (_: Exception) {}
            }
        }
    }

    private fun buildSharedFilesListingJson(requestedPath: String): JSONObject {
        val filesArr = JSONArray()
        val settings = OmniOSAdminConfigStore.settings.value
        val storageRoot = OmniOSAdminConfigStore.getInternalStorageRoot()
        val defaultUploadDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "OmniOS_Uploads"
        ).apply { if (!exists()) try { mkdirs() } catch (_: Exception) {} }

        var currentDisplayPath = if (settings.fullStorageAccessEnabled) "Host Storage & Shared Folders" else "Shared Files"
        var parentPath: String? = null
        var resolvedCurrentPath = requestedPath

        if (requestedPath == "__full_storage__") {
            resolvedCurrentPath = storageRoot.absolutePath
        }

        if (resolvedCurrentPath.isBlank() || resolvedCurrentPath == "/") {
            val seenPaths = mutableSetOf<String>()
            if (settings.fullStorageAccessEnabled && storageRoot.exists()) {
                seenPaths.add(storageRoot.absolutePath)
                filesArr.put(
                    fileToListingJson(storageRoot).apply {
                        put("name", "Internal Storage (${storageRoot.path})")
                    }
                )
                val quickDirs = listOf(
                    "Downloads" to Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "OmniOS Uploads" to defaultUploadDir,
                    "Documents" to Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                    "Pictures" to Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "DCIM (Camera)" to Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
                    "Movies" to Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "Music" to Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
                )
                for ((label, dir) in quickDirs) {
                    if (dir != null && dir.exists() && seenPaths.add(dir.absolutePath)) {
                        filesArr.put(
                            fileToListingJson(dir).apply {
                                put("name", label)
                            }
                        )
                    }
                }
            }
            for (p in settings.sharedCastPaths) {
                val f = File(p)
                if (!f.exists() || !seenPaths.add(f.absolutePath)) continue
                filesArr.put(fileToListingJson(f))
            }
        } else {
            val dir = File(resolvedCurrentPath)
            if (OmniOSAdminConfigStore.isFilePermittedForCasting(dir) && dir.isDirectory) {
                currentDisplayPath = if (dir.absolutePath == storageRoot.absolutePath) {
                    "Internal Storage"
                } else {
                    dir.name.ifBlank { dir.absolutePath }
                }
                val parent = dir.parentFile
                parentPath = if (parent != null &&
                    dir.absolutePath != storageRoot.absolutePath &&
                    OmniOSAdminConfigStore.isFilePermittedForCasting(parent)
                ) {
                    parent.absolutePath
                } else {
                    ""
                }
                val children = dir.listFiles()
                    ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
                    .orEmpty()
                for (child in children) {
                    if (child.name.startsWith(".")) continue
                    filesArr.put(fileToListingJson(child))
                }
            }
        }

        val activeUploadTarget = if (resolvedCurrentPath.isNotBlank() &&
            resolvedCurrentPath != "/" &&
            File(resolvedCurrentPath).let { it.exists() && it.isDirectory && OmniOSAdminConfigStore.isFilePermittedForCasting(it) }
        ) {
            resolvedCurrentPath
        } else {
            defaultUploadDir.absolutePath
        }

        return JSONObject().apply {
            put("currentPath", resolvedCurrentPath)
            put("displayPath", currentDisplayPath)
            put("parentPath", parentPath ?: "")
            put("fullStorageAccessEnabled", settings.fullStorageAccessEnabled)
            put("storageRootPath", storageRoot.absolutePath)
            put("uploadTargetDir", activeUploadTarget)
            put("files", filesArr)
        }
    }

    private fun fileToListingJson(file: File): JSONObject {
        val encoded = URLEncoder.encode(file.absolutePath, "UTF-8")
        return JSONObject().apply {
            put("name", file.name)
            put("path", file.absolutePath)
            put("type", if (file.isDirectory) "folder" else "file")
            put("ext", if (file.isDirectory) "" else file.extension.lowercase(Locale.ROOT))
            put("sizeBytes", if (file.isDirectory) 0L else file.length())
            put("size", if (file.isDirectory) "${file.listFiles()?.size ?: 0} items" else formatFileSize(file.length()))
            if (file.isFile) {
                put("downloadUrl", "/api/files/download?path=$encoded")
                put("rawUrl", "/api/files/raw?path=$encoded")
            }
        }
    }

    private suspend fun serveBundledAsset(
        call: ApplicationCall,
        appContext: Context,
        relativePath: String,
        mimeType: String
    ) {
        val safePath = relativePath.replace("..", "").trimStart('/')
        try {
            appContext.assets.open("omnios/$safePath").use { input ->
                call.respondBytes(input.readBytes(), ContentType.parse(mimeType))
            }
        } catch (_: Exception) {
            call.respond(HttpStatusCode.NotFound, "OmniOS asset not found: $safePath")
        }
    }

    private suspend fun ApplicationCall.respondFileWithRangeSupport(file: File, inline: Boolean) {
        val totalLen = file.length()
        val mime = guessMimeType(file.name)
        val dispType = if (inline) "inline" else "attachment"
        val safeName = file.name.replace("\"", "")
        response.header(HttpHeaders.AcceptRanges, "bytes")
        response.header(HttpHeaders.ContentDisposition, "$dispType; filename=\"$safeName\"")

        val rangeHeader = request.headers[HttpHeaders.Range]
        if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
            val spec = rangeHeader.removePrefix("bytes=").substringBefore(",")
            val parts = spec.split("-")
            val start = parts.getOrNull(0)?.toLongOrNull() ?: 0L
            val end = (parts.getOrNull(1)?.toLongOrNull() ?: (totalLen - 1)).coerceAtMost(totalLen - 1)
            if (start in 0..end && end < totalLen) {
                val chunkLen = end - start + 1
                response.header(HttpHeaders.ContentRange, "bytes $start-$end/$totalLen")
                response.header(HttpHeaders.ContentLength, chunkLen.toString())
                respondOutputStream(ContentType.parse(mime), HttpStatusCode.PartialContent) {
                    RandomAccessFile(file, "r").use { raf ->
                        raf.seek(start)
                        val buf = ByteArray(64 * 1024)
                        var remaining = chunkLen
                        while (remaining > 0) {
                            val read = raf.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                            if (read <= 0) break
                            write(buf, 0, read)
                            remaining -= read
                        }
                    }
                }
                return
            }
        }

        response.header(HttpHeaders.ContentLength, totalLen.toString())
        respondOutputStream(ContentType.parse(mime), HttpStatusCode.OK) {
            file.inputStream().buffered(64 * 1024).use { it.copyTo(this) }
        }
    }

    private fun guessMimeType(path: String): String = when (path.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "html", "htm" -> "text/html; charset=utf-8"
        "css" -> "text/css; charset=utf-8"
        "js" -> "application/javascript; charset=utf-8"
        "json" -> "application/json; charset=utf-8"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "ogg", "opus" -> "audio/ogg"
        "flac" -> "audio/flac"
        "m4a", "aac" -> "audio/mp4"
        "pdf" -> "application/pdf"
        "woff2" -> "font/woff2"
        "otf" -> "font/otf"
        "ttf" -> "font/ttf"
        "txt", "md", "csv" -> "text/plain; charset=utf-8"
        else -> "application/octet-stream"
    }

    private fun formatFileSize(bytes: Long): String = when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
}
