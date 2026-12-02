package com.troikoss.continuum_explorer.server.omnios

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import androidx.exifinterface.media.ExifInterface
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.plugins.origin
import io.ktor.server.response.header
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Cryptographic session token validator for OmniOS REST endpoints (`/api/`) and WebSocket sessions.
 *
 * Ensures that when `requireHostApproval` is active (or after a session token is issued via
 * cookie / `X-OmniOS-Token` / `?token=`), REST requests are verified before exposing host files
 * or admin settings.
 */
object OmniOSSessionAuth {
    const val COOKIE_NAME = "omnios_session_token"
    const val HEADER_NAME = "X-OmniOS-Token"

    private val approvedTokens = ConcurrentHashMap.newKeySet<String>()
    private val approvedClientIps = ConcurrentHashMap.newKeySet<String>()

    fun issueSessionToken(clientIp: String, existingToken: String? = null): String {
        val token = existingToken?.takeIf { it.isNotBlank() }
            ?: "omnios-${UUID.randomUUID().toString().replace("-", "").take(20)}"
        approvedTokens.add(token)
        approvedClientIps.add(clientIp)
        return token
    }

    fun revokeToken(token: String) {
        approvedTokens.remove(token)
    }

    fun clearAll() {
        approvedTokens.clear()
        approvedClientIps.clear()
    }

    fun attachSessionCookie(call: ApplicationCall, token: String) {
        call.response.header(
            HttpHeaders.SetCookie,
            "$COOKIE_NAME=$token; Path=/; HttpOnly; SameSite=Lax"
        )
    }

    fun extractToken(call: ApplicationCall): String? {
        call.request.headers[HEADER_NAME]?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        call.request.queryParameters["token"]?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val cookieHeader = call.request.headers[HttpHeaders.Cookie].orEmpty()
        for (part in cookieHeader.split(";")) {
            val kv = part.trim().split("=", limit = 2)
            if (kv.size == 2 && kv[0].trim() == COOKIE_NAME) {
                val v = kv[1].trim()
                if (v.isNotEmpty()) return v
            }
        }
        return null
    }

    fun isRequestAuthorized(call: ApplicationCall): Boolean {
        val remoteIp = call.request.origin.remoteHost
        if (remoteIp == "127.0.0.1" || remoteIp == "::1" || remoteIp == "localhost") {
            return true
        }
        val token = extractToken(call)
        if (token != null && approvedTokens.contains(token)) {
            return true
        }
        val requireApproval = OmniOSAdminConfigStore.settings.value.requireHostApproval
        if (!requireApproval) {
            return true
        }
        return approvedClientIps.contains(remoteIp)
    }
}

/**
 * High-performance media & Spotlight endpoints for OmniOS Casting:
 * - `GET /api/files/thumb?path=...&w=360`: Disk-cached, EXIF-rotated WebP/JPEG thumbnails (`inSampleSize`)
 * - `GET /api/files/subtitle?path=...`: Auto-discovers sibling `.srt`/`.vtt` subtitles and converts to WebVTT
 * - `GET /api/files/audio-meta?path=...`: Extracts real ID3 title, artist, album, duration, and sibling `.lrc` lyrics
 * - `GET /api/files/audio-cover?path=...`: Serves embedded album art bytes
 * - `GET /api/files/search?q=...`: Fast Spotlight host file & app search within permitted casting roots
 */
object OmniOSMediaEndpoints {

    fun getOrCreateImageThumbnail(context: Context, file: File, targetWidth: Int = 360): ByteArray? {
        if (!file.exists() || !file.isFile) return null
        val clampedW = targetWidth.coerceIn(120, 960)
        val cacheDir = File(context.cacheDir, "omnios_thumbs").apply { if (!exists()) mkdirs() }
        val keyRaw = "${file.absolutePath}_${file.lastModified()}_${file.length()}_$clampedW"
        val cacheKey = sha1Hex(keyRaw)
        val cachedFile = File(cacheDir, "$cacheKey.jpg")
        if (cachedFile.exists() && cachedFile.length() > 0L) {
            return try { cachedFile.readBytes() } catch (_: Exception) { null }
        }

        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

            var sampleSize = 1
            while ((boundsOpts.outWidth / sampleSize) > clampedW * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            var bitmap = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null

            val rotation = readExifRotationDegrees(file)
            if (rotation != 0) {
                val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                if (rotated !== bitmap) bitmap.recycle()
                bitmap = rotated
            }

            if (bitmap.width > clampedW) {
                val ratio = clampedW.toFloat() / bitmap.width.toFloat()
                val targetH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(bitmap, clampedW, targetH, true)
                if (scaled !== bitmap) bitmap.recycle()
                bitmap = scaled
            }

            val baos = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 82, baos)
            bitmap.recycle()
            val bytes = baos.toByteArray()
            try { cachedFile.writeBytes(bytes) } catch (_: Exception) {}
            bytes
        } catch (_: Throwable) {
            null
        }
    }

    private fun readExifRotationDegrees(file: File): Int {
        return try {
            val exif = ExifInterface(file.absolutePath)
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } catch (_: Exception) {
            0
        }
    }

    /**
     * Resolves either the requested `.vtt`/`.srt` file directly or a sibling subtitle file matching
     * a video path, and converts `.srt` timestamps (`00:01:20,450`) to WebVTT (`00:01:20.450`).
     */
    fun buildWebVttSubtitleForMedia(mediaOrSubFile: File): String? {
        val parent = mediaOrSubFile.parentFile ?: return null
        val baseName = mediaOrSubFile.nameWithoutExtension
        val ext = mediaOrSubFile.extension.lowercase(Locale.ROOT)

        val subFile: File = (when {
            ext == "vtt" || ext == "srt" -> mediaOrSubFile.takeIf { it.exists() && it.isFile }
            else -> {
                val candidates = listOf(
                    File(parent, "$baseName.vtt"),
                    File(parent, "$baseName.srt"),
                    File(parent, "$baseName.en.vtt"),
                    File(parent, "$baseName.en.srt")
                )
                candidates.firstOrNull { it.exists() && it.isFile }
            }
        }) ?: return null

        val raw = try { subFile.readText() } catch (_: Exception) { return null }
        if (subFile.extension.equals("vtt", ignoreCase = true) || raw.trimStart().startsWith("WEBVTT")) {
            return raw
        }

        // Convert SRT -> WebVTT
        val converted = raw
            .replace("\r\n", "\n")
            .replace(Regex("(\\d{2}:\\d{2}:\\d{2}),(\\d{3})"), "$1.$2")
        return "WEBVTT\n\n$converted"
    }

    fun extractAudioMetadataJson(audioFile: File): JSONObject {
        var title = audioFile.nameWithoutExtension
        var artist = "Host Audio"
        var album = audioFile.parentFile?.name ?: "Shared Library"
        var durationMs = 0L
        var hasCover = false

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(audioFile.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }?.let { title = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }?.let { artist = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }?.let { album = it }
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            hasCover = retriever.embeddedPicture != null
        } catch (_: Exception) {
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }

        val lrcFile = audioFile.parentFile?.let { File(it, "${audioFile.nameWithoutExtension}.lrc") }
        val lrcContent = if (lrcFile != null && lrcFile.exists() && lrcFile.isFile && lrcFile.length() < 256_000) {
            try { lrcFile.readText() } catch (_: Exception) { "" }
        } else ""

        val encodedPath = URLEncoder.encode(audioFile.absolutePath, "UTF-8")
        return JSONObject().apply {
            put("success", true)
            put("title", title)
            put("artist", artist)
            put("album", album)
            put("durationMs", durationMs)
            put("hasCover", hasCover)
            put("coverUrl", if (hasCover) "/api/files/audio-cover?path=$encodedPath" else "")
            put("lrc", lrcContent)
        }
    }

    fun extractAudioCoverBytes(audioFile: File): ByteArray? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(audioFile.absolutePath)
            retriever.embeddedPicture
        } catch (_: Exception) {
            null
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    fun searchPermittedHostFiles(query: String, maxResults: Int = 36): JSONObject {
        val q = query.trim().lowercase(Locale.ROOT)
        val matches = JSONArray()
        if (q.isEmpty()) {
            return JSONObject().put("query", query).put("results", matches)
        }

        val settings = OmniOSAdminConfigStore.settings.value
        val roots = mutableListOf<File>()
        if (settings.fullStorageAccessEnabled) {
            val storageRoot = OmniOSAdminConfigStore.getInternalStorageRoot()
            val common = listOf("Download", "Documents", "Pictures", "DCIM", "Movies", "Music")
            for (name in common) {
                val f = File(storageRoot, name)
                if (f.exists()) roots.add(f)
            }
            if (roots.isEmpty() && storageRoot.exists()) roots.add(storageRoot)
        } else {
            for (p in settings.sharedCastPaths) {
                val f = File(p)
                if (f.exists()) roots.add(f)
            }
        }

        val visited = HashSet<String>()
        fun walk(dir: File, depth: Int) {
            if (matches.length() >= maxResults || depth > 4) return
            val children = try { dir.listFiles() } catch (_: Exception) { null } ?: return
            for (child in children) {
                if (matches.length() >= maxResults) return
                if (child.name.startsWith(".")) continue
                val abs = child.absolutePath
                if (!visited.add(abs)) continue
                if (child.name.lowercase(Locale.ROOT).contains(q)) {
                    val enc = URLEncoder.encode(abs, "UTF-8")
                    matches.put(JSONObject().apply {
                        put("name", child.name)
                        put("path", abs)
                        put("type", if (child.isDirectory) "folder" else "file")
                        put("ext", if (child.isDirectory) "" else child.extension.lowercase(Locale.ROOT))
                        put("rawUrl", if (child.isFile) "/api/files/raw?path=$enc" else "")
                    })
                }
                if (child.isDirectory) {
                    walk(child, depth + 1)
                }
            }
        }

        for (root in roots) {
            if (root.isFile) {
                if (root.name.lowercase(Locale.ROOT).contains(q)) {
                    val enc = URLEncoder.encode(root.absolutePath, "UTF-8")
                    matches.put(JSONObject().apply {
                        put("name", root.name)
                        put("path", root.absolutePath)
                        put("type", "file")
                        put("ext", root.extension.lowercase(Locale.ROOT))
                        put("rawUrl", "/api/files/raw?path=$enc")
                    })
                }
            } else {
                walk(root, 0)
            }
        }

        return JSONObject().apply {
            put("query", query)
            put("results", matches)
        }
    }

    private fun sha1Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
