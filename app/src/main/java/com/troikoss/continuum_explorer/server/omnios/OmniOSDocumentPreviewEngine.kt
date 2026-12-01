package com.troikoss.continuum_explorer.server.omnios

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Base64
import org.apache.poi.ss.usermodel.DataFormatter
import org.apache.poi.ss.usermodel.WorkbookFactory
import org.apache.poi.xslf.usermodel.XMLSlideShow
import org.apache.poi.xslf.usermodel.XSLFPictureShape
import org.apache.poi.xslf.usermodel.XSLFTable
import org.apache.poi.xslf.usermodel.XSLFTextShape
import org.apache.poi.xwpf.usermodel.XWPFDocument
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Presentation-ready document, spreadsheet, slide deck, PDF page renderer, and browser proxy
 * engine for OmniOS Casting.
 */
object OmniOSDocumentPreviewEngine {

    private val pdfLock = Any()

    /**
     * Returns metadata and page count for a PDF file using Android's native [PdfRenderer].
     */
    fun getPdfInfoJson(file: File): JSONObject {
        synchronized(pdfLock) {
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            return try {
                pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(pfd)
                val count = renderer.pageCount
                val pageDims = JSONArray()
                val sampleCount = minOf(count, 50)
                for (i in 0 until sampleCount) {
                    renderer.openPage(i).use { page ->
                        pageDims.put(
                            JSONObject().apply {
                                put("index", i)
                                put("width", page.width)
                                put("height", page.height)
                            }
                        )
                    }
                }
                JSONObject().apply {
                    put("success", true)
                    put("fileName", file.name)
                    put("filePath", file.absolutePath)
                    put("pageCount", count)
                    put("pages", pageDims)
                }
            } catch (e: Exception) {
                JSONObject().apply {
                    put("success", false)
                    put("error", e.message ?: "Failed to read PDF")
                    put("pageCount", 0)
                }
            } finally {
                try { renderer?.close() } catch (_: Exception) {}
                try { pfd?.close() } catch (_: Exception) {}
            }
        }
    }

    /**
     * Renders a single 0-indexed PDF page into a high-resolution JPEG/PNG byte array
     * suitable for the OmniOS 3D Page-Curl canvas viewer.
     */
    fun renderPdfPageBytes(file: File, pageIndex: Int, targetWidth: Int = 1440): ByteArray? {
        synchronized(pdfLock) {
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            return try {
                pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(pfd)
                if (pageIndex < 0 || pageIndex >= renderer.pageCount) return null
                renderer.openPage(pageIndex).use { page ->
                    val safeWidth = targetWidth.coerceIn(600, 2200)
                    val aspect = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.414f
                    val bmpW = safeWidth
                    val bmpH = (bmpW * aspect).toInt().coerceIn(400, 3200)
                    val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    canvas.drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val out = ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                    bitmap.recycle()
                    out.toByteArray()
                }
            } catch (_: Exception) {
                null
            } finally {
                try { renderer?.close() } catch (_: Exception) {}
                try { pfd?.close() } catch (_: Exception) {}
            }
        }
    }

    /**
     * Extracts structured presentation/preview content from Word (.docx/.doc),
     * PowerPoint (.pptx/.ppt), or Excel/Sheet (.xlsx/.xls/.csv) files.
     */
    fun buildOfficePreviewJson(file: File): JSONObject {
        val ext = file.extension.lowercase(Locale.ROOT)
        return try {
            when (ext) {
                "docx" -> extractDocxPreview(file)
                "doc" -> extractLegacyDocPreview(file)
                "pptx", "ppt" -> extractPptxPreview(file)
                "xlsx", "xls" -> extractExcelPreview(file)
                else -> JSONObject().apply {
                    put("success", false)
                    put("error", "Unsupported office format: .$ext")
                }
            }
        } catch (e: Exception) {
            JSONObject().apply {
                put("success", false)
                put("fileName", file.name)
                put("ext", ext)
                put("error", e.message ?: "Failed to parse document")
            }
        }
    }

    private fun extractDocxPreview(file: File): JSONObject {
        FileInputStream(file).use { fis ->
            XWPFDocument(fis).use { doc ->
                val pagesArr = JSONArray()
                val currentBlocks = StringBuilder()
                var blockCount = 0

                fun flushPage() {
                    if (currentBlocks.isNotEmpty()) {
                        pagesArr.put(currentBlocks.toString())
                        currentBlocks.clear()
                        blockCount = 0
                    }
                }

                for (element in doc.bodyElements) {
                    when (element) {
                        is org.apache.poi.xwpf.usermodel.XWPFParagraph -> {
                            val text = element.text?.trim().orEmpty()
                            if (text.isEmpty()) continue
                            val style = element.style?.lowercase(Locale.ROOT).orEmpty()
                            val tag = when {
                                style.contains("heading1") || style.contains("title") -> "h1"
                                style.contains("heading2") || style.contains("subtitle") -> "h2"
                                style.contains("heading3") -> "h3"
                                else -> "p"
                            }
                            currentBlocks.append("<$tag>${escapeHtml(text)}</$tag>")
                            blockCount++
                            if (blockCount >= 14 || element.isPageBreak) {
                                flushPage()
                            }
                        }
                        is org.apache.poi.xwpf.usermodel.XWPFTable -> {
                            currentBlocks.append("<table class='office-doc-table'>")
                            for ((rIdx, row) in element.rows.withIndex()) {
                                currentBlocks.append("<tr>")
                                val cellTag = if (rIdx == 0) "th" else "td"
                                for (cell in row.tableCells) {
                                    currentBlocks.append("<$cellTag>${escapeHtml(cell.text.orEmpty())}</$cellTag>")
                                }
                                currentBlocks.append("</tr>")
                            }
                            currentBlocks.append("</table>")
                            blockCount += 3
                            if (blockCount >= 14) flushPage()
                        }
                    }
                }
                flushPage()
                if (pagesArr.length() == 0) {
                    pagesArr.put("<p class='muted'>Empty Word document.</p>")
                }

                return JSONObject().apply {
                    put("success", true)
                    put("docType", "word")
                    put("fileName", file.name)
                    put("filePath", file.absolutePath)
                    put("pageCount", pagesArr.length())
                    put("pages", pagesArr)
                }
            }
        }
    }

    private fun extractLegacyDocPreview(file: File): JSONObject {
        val rawBytes = file.readBytes().take(512_000).toByteArray()
        val printable = buildString {
            var run = StringBuilder()
            for (b in rawBytes) {
                val c = b.toInt() and 0xFF
                if (c in 32..126 || c == 10 || c == 13 || c == 9) {
                    run.append(c.toChar())
                } else {
                    if (run.length >= 5) {
                        append(run).append('\n')
                    }
                    run.clear()
                }
            }
            if (run.length >= 5) append(run)
        }
        val lines = printable.lines().map { it.trim() }.filter { it.length >= 3 }
        val pagesArr = JSONArray()
        lines.chunked(18).forEach { chunk ->
            val html = chunk.joinToString("") { "<p>${escapeHtml(it)}</p>" }
            pagesArr.put(html)
        }
        if (pagesArr.length() == 0) {
            pagesArr.put("<p>${escapeHtml(file.name)}</p>")
        }
        return JSONObject().apply {
            put("success", true)
            put("docType", "word")
            put("fileName", file.name)
            put("filePath", file.absolutePath)
            put("pageCount", pagesArr.length())
            put("pages", pagesArr)
        }
    }

    private fun extractPptxPreview(file: File): JSONObject {
        FileInputStream(file).use { fis ->
            XMLSlideShow(fis).use { ppt ->
                val slidesArr = JSONArray()
                for ((idx, slide) in ppt.slides.withIndex()) {
                    var title = slide.title?.trim().orEmpty()
                    val bullets = JSONArray()
                    val tables = JSONArray()
                    val images = JSONArray()
                    val bodyHtmlBuilder = StringBuilder()

                    for (shape in slide.shapes) {
                        when (shape) {
                            is XSLFTextShape -> {
                                val rawText = shape.text?.trim().orEmpty()
                                if (rawText.isNotEmpty()) {
                                    val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                                    if (title.isEmpty() && lines.isNotEmpty()) {
                                        title = lines.first()
                                        lines.drop(1).forEach { bullets.put(it) }
                                    } else {
                                        lines.forEach { line ->
                                            if (line != title) bullets.put(line)
                                        }
                                    }
                                }
                            }
                            is XSLFTable -> {
                                val rowsArr = JSONArray()
                                bodyHtmlBuilder.append("<table class=\"office-word-table\" style=\"margin-top:12px;\">")
                                for ((rIdx, row) in shape.rows.withIndex()) {
                                    val cellArr = JSONArray()
                                    bodyHtmlBuilder.append("<tr>")
                                    for (cell in row.cells) {
                                        val txt = cell.text?.trim().orEmpty()
                                        cellArr.put(txt)
                                        val tag = if (rIdx == 0) "th" else "td"
                                        bodyHtmlBuilder.append("<$tag>${escapeHtml(txt)}</$tag>")
                                    }
                                    bodyHtmlBuilder.append("</tr>")
                                    rowsArr.put(cellArr)
                                }
                                bodyHtmlBuilder.append("</table>")
                                tables.put(rowsArr)
                            }
                            is XSLFPictureShape -> {
                                try {
                                    val picData = shape.pictureData
                                    val bytes = picData.data
                                    if (bytes != null && bytes.size <= 350_000 && images.length() < 2) {
                                        val mime = picData.contentType ?: "image/png"
                                        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                                        images.put("data:$mime;base64,$b64")
                                    }
                                } catch (_: Exception) {}
                            }
                        }
                    }

                    if (title.isEmpty()) {
                        title = "Slide ${idx + 1}"
                    }

                    if (bullets.length() > 0) {
                        bodyHtmlBuilder.insert(0, "</ul>")
                        for (bIdx in bullets.length() - 1 downTo 0) {
                            bodyHtmlBuilder.insert(0, "<li style=\"margin-bottom:8px;\">${escapeHtml(bullets.optString(bIdx))}</li>")
                        }
                        bodyHtmlBuilder.insert(0, "<ul style=\"padding-left:20px; margin:0;\">")
                    }

                    slidesArr.put(
                        JSONObject().apply {
                            put("index", idx)
                            put("title", title)
                            put("bullets", bullets)
                            put("tables", tables)
                            put("images", images)
                            put("bodyHtml", bodyHtmlBuilder.toString())
                            if (images.length() > 0) {
                                put("imageDataUrl", images.optString(0))
                            }
                        }
                    )
                }

                return JSONObject().apply {
                    put("success", true)
                    put("docType", "slides")
                    put("fileName", file.name)
                    put("filePath", file.absolutePath)
                    put("slideWidth", 960)
                    put("slideHeight", 540)
                    put("pageCount", slidesArr.length())
                    put("slides", slidesArr)
                }
            }
        }
    }

    private fun extractExcelPreview(file: File): JSONObject {
        FileInputStream(file).use { fis ->
            WorkbookFactory.create(fis).use { workbook ->
                val formatter = DataFormatter()
                val evaluator = try { workbook.creationHelper.createFormulaEvaluator() } catch (_: Exception) { null }
                val sheetsArr = JSONArray()

                for (sIdx in 0 until workbook.numberOfSheets) {
                    val sheet = workbook.getSheetAt(sIdx) ?: continue
                    val rowsArr = JSONArray()
                    var maxCols = 0
                    val lastRow = minOf(sheet.lastRowNum, 250)
                    for (rIdx in 0..lastRow) {
                        val row = sheet.getRow(rIdx)
                        if (row == null) continue
                        val lastCell = minOf(row.lastCellNum.toInt().coerceAtLeast(0), 40)
                        if (lastCell > maxCols) maxCols = lastCell
                        val rowCells = JSONArray()
                        for (cIdx in 0 until lastCell) {
                            val cell = row.getCell(cIdx)
                            val formatted = try {
                                if (cell == null) ""
                                else if (evaluator != null) formatter.formatCellValue(cell, evaluator)
                                else formatter.formatCellValue(cell)
                            } catch (_: Exception) {
                                cell?.toString().orEmpty()
                            }
                            rowCells.put(formatted)
                        }
                        rowsArr.put(rowCells)
                    }

                    sheetsArr.put(
                        JSONObject().apply {
                            put("name", sheet.sheetName ?: "Sheet ${sIdx + 1}")
                            put("columns", maxCols)
                            put("rows", rowsArr)
                        }
                    )
                }

                return JSONObject().apply {
                    put("success", true)
                    put("docType", "sheets")
                    put("fileName", file.name)
                    put("filePath", file.absolutePath)
                    put("sheetCount", sheetsArr.length())
                    put("sheets", sheetsArr)
                }
            }
        }
    }

    /**
     * Fetches an external URL or custom search query for the OmniOS Cast Browser window,
     * injects a `<base>` tag and an in-frame navigation bridge so clicking links stays
     * inside the OmniOS Cast Browser or dispatches to the Host device browser.
     */
    fun fetchProxiedWebPage(rawUrl: String): Pair<String, String> {
        val trimmed = rawUrl.trim()
        if (trimmed.startsWith("#search ", ignoreCase = true) ||
            trimmed.startsWith("search:", ignoreCase = true) ||
            (!trimmed.startsWith("http://", ignoreCase = true) &&
                !trimmed.startsWith("https://", ignoreCase = true) &&
                (!trimmed.contains('.') || trimmed.contains(' ')))
        ) {
            val query = trimmed
                .removePrefix("#search ")
                .removePrefix("#SEARCH ")
                .removePrefix("search:")
                .removePrefix("SEARCH:")
                .trim()
                .ifEmpty { "OmniOS Desktop Experience" }
            return buildCustomSearchHtml(query) to "text/html; charset=utf-8"
        }

        val normalizedUrl = normalizeHttpUrl(trimmed)
        val conn = (URL(normalizedUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 9000
            readTimeout = 12000
            instanceFollowRedirects = true
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
            )
            setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            setRequestProperty("Accept-Language", "en-US,en;q=0.9")
        }
        return try {
            val contentType = conn.contentType ?: "text/html; charset=utf-8"
            val stream = if (conn.responseCode in 200..399) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val finalUrl = conn.url?.toString() ?: normalizedUrl
            val baseTag = "<base href=\"${escapeHtml(finalUrl)}\">"
            val bridgeScript = """
                <script>
                (function(){
                  document.addEventListener('click', function(e) {
                    var a = e.target && e.target.closest ? e.target.closest('a[href]') : null;
                    if (!a) return;
                    var href = a.href || a.getAttribute('href');
                    if (!href || href.indexOf('javascript:') === 0 || href.indexOf('#') === 0) return;
                    e.preventDefault();
                    if (window.parent && window.parent !== window) {
                      window.parent.postMessage({ type: 'omnios_browser_navigate', url: href }, '*');
                    } else {
                      window.location.href = '/api/browser/proxy?url=' + encodeURIComponent(href);
                    }
                  }, true);
                  document.addEventListener('submit', function(e) {
                    var form = e.target;
                    if (!form || !form.action) return;
                    e.preventDefault();
                    var actionUrl = form.action;
                    var fd = new FormData(form);
                    var params = new URLSearchParams();
                    fd.forEach(function(v, k) { params.append(k, v); });
                    var target = actionUrl + (actionUrl.indexOf('?') >= 0 ? '&' : '?') + params.toString();
                    if (window.parent && window.parent !== window) {
                      window.parent.postMessage({ type: 'omnios_browser_navigate', url: target }, '*');
                    } else {
                      window.location.href = '/api/browser/proxy?url=' + encodeURIComponent(target);
                    }
                  }, true);
                })();
                </script>
            """.trimIndent()
            val injected = if (body.contains("<head>", ignoreCase = true)) {
                body.replaceFirst(Regex("(?i)<head>"), "<head>$baseTag$bridgeScript")
            } else {
                "<!DOCTYPE html><html><head><meta charset=\"utf-8\">$baseTag$bridgeScript</head><body>$body</body></html>"
            }
            injected to contentType
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Renders an interactive Search Portal inside OmniOS Browser that queries DuckDuckGo Lite &
     * Wikipedia live, plus provides 1-tap launch on the Host Device Default Browser.
     */
    private fun buildCustomSearchHtml(query: String): String {
        val encodedQuery = java.net.URLEncoder.encode(query, "UTF-8")
        val ddgUrl = "https://html.duckduckgo.com/html/?q=$encodedQuery"
        val googleUrl = "https://www.google.com/search?q=$encodedQuery"
        val bingUrl = "https://www.bing.com/search?q=$encodedQuery"
        val wikiApiUrl = "https://en.wikipedia.org/w/api.php?action=opensearch&search=$encodedQuery&limit=8&namespace=0&format=json"

        val resultsHtml = StringBuilder()

        // 1. Try Wikipedia OpenSearch JSON for instant knowledge cards
        try {
            val wikiConn = (URL(wikiApiUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4500
                readTimeout = 4500
                setRequestProperty("User-Agent", "OmniOSBrowser/2.0")
            }
            val rawJson = wikiConn.inputStream.bufferedReader().use { it.readText() }
            wikiConn.disconnect()
            val arr = JSONArray(rawJson)
            val titles = arr.optJSONArray(1)
            val descs = arr.optJSONArray(2)
            val links = arr.optJSONArray(3)
            if (titles != null && links != null) {
                for (i in 0 until titles.length()) {
                    val t = titles.optString(i)
                    val d = descs?.optString(i).orEmpty()
                    val u = links.optString(i)
                    if (t.isNotBlank() && u.isNotBlank()) {
                        resultsHtml.append(
                            """
                            <div class="res-card">
                              <div class="res-badge">Wikipedia</div>
                              <a class="res-title" href="${escapeHtml(u)}">${escapeHtml(t)}</a>
                              <div class="res-url">${escapeHtml(u)}</div>
                              ${if (d.isNotBlank()) "<div class=\"res-desc\">${escapeHtml(d)}</div>" else ""}
                              <div class="res-actions">
                                <button onclick="navInCast('${escapeHtml(u)}')">Open in OmniOS</button>
                                <button class="host-btn" onclick="openOnHost('${escapeHtml(u)}')">Open on Host Browser ↗</button>
                              </div>
                            </div>
                            """.trimIndent()
                        )
                    }
                }
            }
        } catch (_: Exception) {}

        // 2. Try DuckDuckGo HTML results
        try {
            val ddgConn = (URL(ddgUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 6000
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
                )
            }
            val html = ddgConn.inputStream.bufferedReader().use { it.readText() }
            ddgConn.disconnect()
            val linkRegex = Regex("""<a[^>]*class="result__a"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
            val snippetRegex = Regex("""<a[^>]*class="result__snippet"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
            val links = linkRegex.findAll(html).toList()
            val snippets = snippetRegex.findAll(html).toList()
            for ((idx, m) in links.take(10).withIndex()) {
                var href = m.groupValues[1]
                if (href.contains("uddg=")) {
                    val encodedTarget = href.substringAfter("uddg=").substringBefore("&")
                    href = try { java.net.URLDecoder.decode(encodedTarget, "UTF-8") } catch (_: Exception) { href }
                } else if (href.startsWith("//")) {
                    href = "https:$href"
                }
                val titleClean = m.groupValues[2].replace(Regex("<.*?>"), "").trim()
                val snippetClean = snippets.getOrNull(idx)?.groupValues?.getOrNull(1)?.replace(Regex("<.*?>"), "")?.trim().orEmpty()
                if (titleClean.isNotBlank() && href.startsWith("http")) {
                    resultsHtml.append(
                        """
                        <div class="res-card">
                          <div class="res-badge">Web Result</div>
                          <a class="res-title" href="${escapeHtml(href)}">${escapeHtml(titleClean)}</a>
                          <div class="res-url">${escapeHtml(href)}</div>
                          ${if (snippetClean.isNotBlank()) "<div class=\"res-desc\">${escapeHtml(snippetClean)}</div>" else ""}
                          <div class="res-actions">
                            <button onclick="navInCast('${escapeHtml(href)}')">Open in OmniOS</button>
                            <button class="host-btn" onclick="openOnHost('${escapeHtml(href)}')">Open on Host Browser ↗</button>
                          </div>
                        </div>
                        """.trimIndent()
                    )
                }
            }
        } catch (_: Exception) {}

        if (resultsHtml.isEmpty()) {
            resultsHtml.append(
                """
                <div class="res-card">
                  <div class="res-title" style="color:#93c5fd;">Direct Search Dispatch Ready</div>
                  <div class="res-desc">Launch your search for <b>${escapeHtml(query)}</b> directly on the Host device's default browser or choose a search engine below.</div>
                </div>
                """.trimIndent()
            )
        }

        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8">
              <title>Search: ${escapeHtml(query)}</title>
              <style>
                * { box-sizing: border-box; }
                body {
                  margin: 0; padding: 24px 28px;
                  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
                  background: #090d16; color: #f1f5f9;
                }
                .search-header {
                  display: flex; flex-wrap: wrap; gap: 10px; align-items: center;
                  background: rgba(255,255,255,0.05); border: 1px solid rgba(255,255,255,0.12);
                  padding: 14px 18px; border-radius: 14px; margin-bottom: 20px;
                }
                .search-input {
                  flex: 1; min-width: 220px; background: rgba(0,0,0,0.45);
                  border: 1px solid rgba(255,255,255,0.18); color: #fff;
                  padding: 10px 14px; border-radius: 10px; font-size: 14px; outline: none;
                }
                button {
                  background: rgba(59,130,246,0.22); border: 1px solid rgba(96,165,250,0.4);
                  color: #e2e8f0; padding: 8px 14px; border-radius: 9px; cursor: pointer;
                  font-size: 12px; font-weight: 600; transition: 0.15s;
                }
                button:hover { background: rgba(59,130,246,0.38); color: #fff; }
                .host-btn {
                  background: rgba(16,185,129,0.22); border-color: rgba(52,211,153,0.45); color: #a7f3d0;
                }
                .host-btn:hover { background: rgba(16,185,129,0.38); color: #fff; }
                .engine-strip {
                  display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 18px;
                }
                .res-card {
                  background: rgba(255,255,255,0.04); border: 1px solid rgba(255,255,255,0.09);
                  border-radius: 14px; padding: 16px 18px; margin-bottom: 12px;
                }
                .res-badge {
                  display: inline-block; font-size: 10px; text-transform: uppercase;
                  letter-spacing: 0.06em; padding: 2px 8px; border-radius: 99px;
                  background: rgba(96,165,250,0.16); color: #93c5fd; margin-bottom: 6px;
                }
                .res-title {
                  display: block; font-size: 16px; font-weight: 700; color: #60a5fa;
                  text-decoration: none; margin-bottom: 4px; cursor: pointer;
                }
                .res-title:hover { text-decoration: underline; }
                .res-url { font-size: 11px; color: #64748b; word-break: break-all; margin-bottom: 8px; }
                .res-desc { font-size: 13px; color: #cbd5e1; line-height: 1.5; margin-bottom: 12px; }
                .res-actions { display: flex; gap: 8px; flex-wrap: wrap; }
              </style>
            </head>
            <body>
              <div class="search-header">
                <input id="q-box" class="search-input" type="text" value="${escapeHtml(query)}" placeholder="Search web or enter custom URL..." onkeydown="if(event.key==='Enter') runSearch()">
                <button onclick="runSearch()">Search in Cast</button>
                <button class="host-btn" onclick="openOnHost('${escapeHtml(googleUrl)}')">Google on Host Browser ↗</button>
                <button class="host-btn" onclick="openOnHost('${escapeHtml(ddgUrl)}')">DuckDuckGo on Host ↗</button>
              </div>
              <div class="engine-strip">
                <button onclick="navInCast('https://en.m.wikipedia.org/wiki/Special:Search?search=${encodedQuery}')">Wikipedia Cast View</button>
                <button onclick="openOnHost('${escapeHtml(bingUrl)}')">Bing on Host Device ↗</button>
                <button onclick="openOnHost('https://www.youtube.com/results?search_query=${encodedQuery}')">YouTube on Host Device ↗</button>
              </div>
              <div id="results-list">
                $resultsHtml
              </div>
              <script>
                function navInCast(url) {
                  if (window.parent && window.parent !== window) {
                    window.parent.postMessage({ type: 'omnios_browser_navigate', url: url }, '*');
                  } else {
                    window.location.href = '/api/browser/proxy?url=' + encodeURIComponent(url);
                  }
                }
                function openOnHost(url) {
                  fetch('/api/browser/open-on-host', {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify({ url: url })
                  });
                }
                function runSearch() {
                  var v = document.getElementById('q-box').value.trim();
                  if (!v) return;
                  navInCast(v);
                }
                document.addEventListener('click', function(e) {
                  var a = e.target && e.target.closest ? e.target.closest('a[href]') : null;
                  if (!a) return;
                  e.preventDefault();
                  navInCast(a.getAttribute('href'));
                });
              </script>
            </body>
            </html>
        """.trimIndent()
    }

    /**
     * Opens the specified URL or search query in the Android host device's default browser.
     */
    fun openInHostDefaultBrowser(context: Context, rawUrl: String): Boolean {
        return try {
            val normalized = normalizeHttpUrlForHostBrowser(rawUrl)
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun normalizeHttpUrlForHostBrowser(raw: String): String {
        val trimmed = raw.trim()
            .removePrefix("#search ")
            .removePrefix("#SEARCH ")
            .removePrefix("search:")
            .trim()
        if (trimmed.isEmpty()) return "https://www.google.com"
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return trimmed
        }
        return if (trimmed.contains('.') && !trimmed.contains(' ')) {
            "https://$trimmed"
        } else {
            "https://www.google.com/search?q=${java.net.URLEncoder.encode(trimmed, "UTF-8")}"
        }
    }

    fun normalizeHttpUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "https://en.m.wikipedia.org"
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return trimmed
        }
        return if (trimmed.contains('.') && !trimmed.contains(' ')) {
            "https://$trimmed"
        } else {
            "https://html.duckduckgo.com/html/?q=${java.net.URLEncoder.encode(trimmed, "UTF-8")}"
        }
    }

    private fun escapeHtml(input: String): String = input
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
