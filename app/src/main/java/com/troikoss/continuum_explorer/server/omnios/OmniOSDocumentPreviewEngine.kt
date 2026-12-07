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
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.ss.usermodel.DataFormatter
import org.apache.poi.ss.usermodel.WorkbookFactory
import org.apache.poi.xslf.usermodel.XMLSlideShow
import org.apache.poi.xslf.usermodel.XSLFPictureShape
import org.apache.poi.xslf.usermodel.XSLFTable
import org.apache.poi.xslf.usermodel.XSLFTextShape
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import org.apache.poi.xwpf.usermodel.XWPFDocument
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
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
                "csv", "tsv" -> extractCsvPreview(file, if (ext == "tsv") '\t' else ',')
                "md", "markdown" -> JSONObject().apply {
                    put("success", true)
                    put("docType", "markdown")
                    put("fileName", file.name)
                    put("filePath", file.absolutePath)
                    put("content", file.readText(Charsets.UTF_8))
                }
                "txt", "json", "xml", "html", "css", "js", "ts", "kt", "java", "py", "sh", "yaml", "yml", "ini", "log" -> JSONObject().apply {
                    put("success", true)
                    put("docType", "code")
                    put("ext", ext)
                    put("fileName", file.name)
                    put("filePath", file.absolutePath)
                    put("content", file.readText(Charsets.UTF_8))
                }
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
                    val formulasArr = JSONArray()
                    var maxCols = 0
                    val lastRow = minOf(sheet.lastRowNum, 300)
                    for (rIdx in 0..lastRow) {
                        val row = sheet.getRow(rIdx)
                        if (row == null) {
                            rowsArr.put(JSONArray())
                            formulasArr.put(JSONArray())
                            continue
                        }
                        val lastCell = minOf(row.lastCellNum.toInt().coerceAtLeast(0), 52)
                        if (lastCell > maxCols) maxCols = lastCell
                        val rowCells = JSONArray()
                        val rowFormulas = JSONArray()
                        for (cIdx in 0 until lastCell) {
                            val cell = row.getCell(cIdx)
                            val formatted = try {
                                if (cell == null) ""
                                else if (evaluator != null) formatter.formatCellValue(cell, evaluator)
                                else formatter.formatCellValue(cell)
                            } catch (_: Exception) {
                                cell?.toString().orEmpty()
                            }
                            val rawFormula = try {
                                if (cell != null && cell.cellType == CellType.FORMULA) {
                                    "=" + cell.cellFormula
                                } else {
                                    formatted
                                }
                            } catch (_: Exception) {
                                formatted
                            }
                            rowCells.put(formatted)
                            rowFormulas.put(rawFormula)
                        }
                        rowsArr.put(rowCells)
                        formulasArr.put(rowFormulas)
                    }

                    sheetsArr.put(
                        JSONObject().apply {
                            put("name", sheet.sheetName ?: "Sheet ${sIdx + 1}")
                            put("columns", maxCols.coerceAtLeast(8))
                            put("rows", rowsArr)
                            put("formulas", formulasArr)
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

    private fun extractCsvPreview(file: File, delimiter: Char): JSONObject {
        val lines = file.readLines(Charsets.UTF_8).take(400)
        val rowsArr = JSONArray()
        var maxCols = 8
        for (line in lines) {
            val rowCells = JSONArray()
            val cells = parseCsvLine(line, delimiter)
            if (cells.size > maxCols) maxCols = cells.size
            cells.forEach { rowCells.put(it) }
            rowsArr.put(rowCells)
        }
        val sheetObj = JSONObject().apply {
            put("name", file.nameWithoutExtension.ifBlank { "Sheet 1" })
            put("columns", maxCols)
            put("rows", rowsArr)
            put("formulas", rowsArr)
        }
        return JSONObject().apply {
            put("success", true)
            put("docType", "sheets")
            put("fileName", file.name)
            put("filePath", file.absolutePath)
            put("sheetCount", 1)
            put("sheets", JSONArray().put(sheetObj))
        }
    }

    private fun parseCsvLine(line: String, delimiter: Char): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (c == '"') {
                if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                    sb.append('"')
                    i++
                } else {
                    inQuotes = !inQuotes
                }
            } else if (c == delimiter && !inQuotes) {
                out.add(sb.toString())
                sb.clear()
            } else {
                sb.append(c)
            }
            i++
        }
        out.add(sb.toString())
        return out
    }

    /**
     * Fetches an external URL or custom search query for the OmniOS Cast Browser window,
     * injects a `<base>` tag, strips restrictive frame meta tags, optionally converts heavy
     * pages into a crisp distraction-free Reader View, and installs an in-frame navigation
     * and metadata bridge so tabs, address bar, links, and forms stay synchronized.
     */
    fun fetchProxiedWebPage(rawUrl: String, readerMode: Boolean = false): Pair<String, String> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() ||
            trimmed.equals("about:home", ignoreCase = true) ||
            trimmed.equals("#home", ignoreCase = true) ||
            trimmed.startsWith("#search ", ignoreCase = true) ||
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
                .replace("about:home", "", ignoreCase = true)
                .replace("#home", "", ignoreCase = true)
                .trim()
                .ifEmpty { "Technology News" }
            return buildCustomSearchHtml(query) to "text/html; charset=utf-8"
        }

        val normalizedUrl = normalizeHttpUrl(trimmed)
        val conn = (URL(normalizedUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000
            readTimeout = 14000
            instanceFollowRedirects = true
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
            )
            setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            setRequestProperty("Accept-Language", "en-US,en;q=0.9")
        }
        return try {
            val contentType = conn.contentType ?: "text/html; charset=utf-8"
            val charsetName = Regex("""charset=([^\s;]+)""", RegexOption.IGNORE_CASE)
                .find(contentType)
                ?.groupValues?.getOrNull(1)
                ?.trim('"', '\'')
                ?: "UTF-8"
            val charset = try { java.nio.charset.Charset.forName(charsetName) } catch (_: Exception) { Charsets.UTF_8 }
            val stream = if (conn.responseCode in 200..399) conn.inputStream else conn.errorStream
            val rawBytes = stream?.readBytes() ?: ByteArray(0)
            val body = String(rawBytes, charset)
            val finalUrl = conn.url?.toString() ?: normalizedUrl

            // Non-HTML plain text / JSON / XML fallback card
            if (!contentType.contains("html", ignoreCase = true) && !body.trimStart().startsWith("<")) {
                val safePre = escapeHtml(body.take(160_000))
                val preHtml = """
                    <!DOCTYPE html><html><head><meta charset="utf-8"><title>${escapeHtml(finalUrl)}</title>
                    <style>body{margin:0;padding:20px;background:#0b1120;color:#e2e8f0;font-family:ui-monospace,monospace;font-size:13px;}
                    pre{white-space:pre-wrap;word-break:break-word;background:#111827;padding:16px;border-radius:12px;border:1px solid rgba(255,255,255,0.1);}</style>
                    ${buildBrowserBridgeScript(finalUrl, false)}
                    </head><body><pre>$safePre</pre></body></html>
                """.trimIndent()
                return preHtml to "text/html; charset=utf-8"
            }

            if (readerMode) {
                return buildReaderViewHtml(body, finalUrl) to "text/html; charset=utf-8"
            }

            // Strip restrictive CSP & frame-options meta tags that break embedded browsing
            val sanitizedBody = body
                .replace(Regex("""<meta[^>]*http-equiv\s*=\s*["']?(?:Content-Security-Policy|X-Frame-Options)["']?[^>]*>""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\btop\.location\s*=""", RegexOption.IGNORE_CASE), "void 0 && top.location=")
                .replace(Regex("""\bparent\.location\s*=""", RegexOption.IGNORE_CASE), "void 0 && parent.location=")

            val baseTag = "<base href=\"${escapeHtml(finalUrl)}\">"
            val bridgeScript = buildBrowserBridgeScript(finalUrl, false)
            val headRegex = Regex("(?i)<head(\\s[^>]*)?>")
            val headMatch = headRegex.find(sanitizedBody)
            val injected = if (headMatch != null) {
                sanitizedBody.replaceRange(headMatch.range, "${headMatch.value}$baseTag$bridgeScript")
            } else {
                "<!DOCTYPE html><html><head><meta charset=\"utf-8\">$baseTag$bridgeScript</head><body>$sanitizedBody</body></html>"
            }
            injected to "text/html; charset=utf-8"
        } finally {
            conn.disconnect()
        }
    }

    private fun buildBrowserBridgeScript(finalUrl: String, isReader: Boolean): String {
        val escapedJsUrl = finalUrl
            .replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\n", "")
            .replace("\r", "")
        return """
            <script data-omnios-bridge="1">
            (function(){
              var FINAL_URL = '$escapedJsUrl';
              var IS_READER = ${if (isReader) "true" else "false"};
              function reportMeta() {
                try {
                  if (window.parent && window.parent !== window) {
                    window.parent.postMessage({
                      type: 'omnios_browser_meta',
                      url: FINAL_URL,
                      title: (document.title || '').trim(),
                      readerMode: IS_READER
                    }, '*');
                  }
                } catch (_) {}
              }
              if (document.readyState === 'loading') {
                document.addEventListener('DOMContentLoaded', reportMeta);
              } else {
                reportMeta();
              }
              window.addEventListener('load', reportMeta);

              document.addEventListener('click', function(e) {
                var a = e.target && e.target.closest ? e.target.closest('a[href]') : null;
                if (!a) return;
                var rawHref = (a.getAttribute('href') || '').trim();
                if (!rawHref || rawHref.indexOf('javascript:') === 0 || rawHref.indexOf('mailto:') === 0 || rawHref.indexOf('tel:') === 0) return;
                if (rawHref.charAt(0) === '#') {
                  var hashId = rawHref.slice(1);
                  var anchor = hashId ? (document.getElementById(hashId) || document.querySelector('[name="' + hashId + '"]')) : null;
                  if (anchor) {
                    e.preventDefault();
                    anchor.scrollIntoView({ behavior: 'smooth' });
                  }
                  return;
                }
                var resolved = a.href || rawHref;
                if (!resolved || resolved.indexOf('http') !== 0) return;
                e.preventDefault();
                var openNewTab = (a.target === '_blank') || e.ctrlKey || e.metaKey || e.shiftKey;
                if (window.parent && window.parent !== window) {
                  window.parent.postMessage({
                    type: openNewTab ? 'omnios_browser_new_tab' : 'omnios_browser_navigate',
                    url: resolved
                  }, '*');
                } else {
                  window.location.href = '/api/browser/proxy?url=' + encodeURIComponent(resolved);
                }
              }, true);

              document.addEventListener('submit', function(e) {
                var form = e.target;
                if (!form) return;
                var method = (form.getAttribute('method') || 'get').toLowerCase();
                if (method !== 'get') return;
                var actionUrl = form.action || FINAL_URL;
                if (!actionUrl || actionUrl.indexOf('http') !== 0) return;
                e.preventDefault();
                var fd = new FormData(form);
                var params = new URLSearchParams();
                fd.forEach(function(v, k) { params.append(k, String(v)); });
                var sep = actionUrl.indexOf('?') >= 0 ? '&' : '?';
                var target = actionUrl + sep + params.toString();
                if (window.parent && window.parent !== window) {
                  window.parent.postMessage({ type: 'omnios_browser_navigate', url: target }, '*');
                } else {
                  window.location.href = '/api/browser/proxy?url=' + encodeURIComponent(target);
                }
              }, true);

              window.addEventListener('message', function(e) {
                if (e.data && e.data.type === 'omnios_scroll') {
                  window.scrollBy({ left: Number(e.data.dx || 0), top: Number(e.data.dy || 0), behavior: 'auto' });
                }
              });
            })();
            </script>
        """.trimIndent()
    }

    /**
     * Extracts clean readable article typography from heavy or script-locked web pages
     * so users can read articles seamlessly inside OmniOS Reader Mode.
     */
    private fun buildReaderViewHtml(rawHtml: String, finalUrl: String): String {
        val title = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(rawHtml)
            ?.groupValues?.getOrNull(1)
            ?.replace(Regex("<[^>]+>"), "")
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            .orEmpty()
            .ifEmpty { finalUrl }

        val hostDomain = try { URL(finalUrl).host } catch (_: Exception) { finalUrl }
        val cleaned = rawHtml
            .replace(Regex("""<(script|style|noscript|svg|iframe|nav|footer|aside|header)[^>]*>.*?</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL), " ")

        val blockRegex = Regex("""<(h1|h2|h3|h4|p|li|blockquote)[^>]*>(.*?)</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val blocks = StringBuilder()
        var blockCount = 0
        for (m in blockRegex.findAll(cleaned)) {
            val tag = m.groupValues[1].lowercase(Locale.US)
            val innerText = m.groupValues[2]
                .replace(Regex("""<a\s+[^>]*href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))) { lm ->
                    val href = lm.groupValues[1]
                    val label = lm.groupValues[2].replace(Regex("<[^>]+>"), "").trim()
                    if (label.isNotEmpty()) "<a href=\"${escapeHtml(href)}\">${escapeHtml(label)}</a>" else ""
                }
                .replace(Regex("<(?!/?a\\b)[^>]+>"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            val plainLen = innerText.replace(Regex("<[^>]+>"), "").trim().length
            if (plainLen >= (if (tag.startsWith("h")) 4 else 24)) {
                blocks.append("<$tag>$innerText</$tag>\n")
                blockCount++
                if (blockCount >= 180) break
            }
        }

        val contentHtml = if (blocks.isNotEmpty()) {
            blocks.toString()
        } else {
            "<p>This website relies heavily on client-side scripts. Switch off Reader Mode or open directly on your Host Android Browser for full interactive playback.</p>"
        }

        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8">
              <base href="${escapeHtml(finalUrl)}">
              <title>${escapeHtml(title)} · Reader</title>
              ${buildBrowserBridgeScript(finalUrl, true)}
              <style>
                * { box-sizing: border-box; }
                body {
                  margin: 0; padding: 28px 20px 64px;
                  background: #0d1321; color: #e2e8f0;
                  font-family: Georgia, 'Times New Roman', -apple-system, BlinkMacSystemFont, 'Segoe UI', serif;
                  line-height: 1.78; font-size: 17px;
                }
                .reader-wrap {
                  max-width: 760px; margin: 0 auto;
                  background: rgba(17, 24, 39, 0.85);
                  border: 1px solid rgba(255,255,255,0.09);
                  border-radius: 18px; padding: 32px 36px;
                  box-shadow: 0 24px 60px rgba(0,0,0,0.45);
                }
                .reader-meta {
                  display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 10px;
                  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
                  font-size: 12px; color: #94a3b8; padding-bottom: 16px; margin-bottom: 22px;
                  border-bottom: 1px solid rgba(255,255,255,0.1);
                }
                .reader-pill {
                  background: rgba(245, 158, 11, 0.2); color: #fbbf24;
                  border: 1px solid rgba(245, 158, 11, 0.35);
                  padding: 3px 10px; border-radius: 999px; font-weight: 700; font-size: 11px;
                }
                h1 { font-size: 28px; line-height: 1.28; color: #f8fafc; margin: 0 0 18px; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif; }
                h2 { font-size: 21px; color: #f1f5f9; margin: 28px 0 12px; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif; }
                h3, h4 { font-size: 17px; color: #cbd5e1; margin: 20px 0 8px; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif; }
                p { margin: 0 0 16px; color: #dbeafe; }
                li { margin: 0 0 8px; color: #cbd5e1; }
                blockquote {
                  margin: 18px 0; padding: 12px 18px;
                  border-left: 3px solid #38bdf8; background: rgba(56,189,248,0.08);
                  border-radius: 0 10px 10px 0; color: #bae6fd;
                }
                a { color: #38bdf8; text-decoration: none; border-bottom: 1px solid rgba(56,189,248,0.35); }
                a:hover { color: #7dd3fc; border-bottom-color: #7dd3fc; }
              </style>
            </head>
            <body>
              <article class="reader-wrap">
                <div class="reader-meta">
                  <span class="reader-pill">OmniOS Reader View</span>
                  <span>${escapeHtml(hostDomain)}</span>
                </div>
                <h1>${escapeHtml(title)}</h1>
                $contentHtml
              </article>
            </body>
            </html>
        """.trimIndent()
    }

    /**
     * Renders an interactive Search Portal inside OmniOS Browser that queries DuckDuckGo Lite &
     * Wikipedia live, plus provides 1-tap Reader Mode or launch on the Host Device Default Browser.
     */
    private fun buildCustomSearchHtml(query: String): String {
        val encodedQuery = java.net.URLEncoder.encode(query, "UTF-8")
        val ddgUrl = "https://html.duckduckgo.com/html/?q=$encodedQuery"
        val googleUrl = "https://www.google.com/search?q=$encodedQuery"
        val bingUrl = "https://www.bing.com/search?q=$encodedQuery"
        val wikiApiUrl = "https://en.wikipedia.org/w/api.php?action=opensearch&search=$encodedQuery&limit=6&namespace=0&format=json"

        val resultsHtml = StringBuilder()

        // 1. Wikipedia OpenSearch JSON for instant knowledge cards
        try {
            val wikiConn = (URL(wikiApiUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4500
                readTimeout = 4500
                setRequestProperty("User-Agent", "OmniOSBrowser/2.2")
            }
            val rawJson = wikiConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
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
                              <div class="res-badge wiki">Wikipedia</div>
                              <a class="res-title" href="${escapeHtml(u)}">${escapeHtml(t)}</a>
                              <div class="res-url">${escapeHtml(u)}</div>
                              ${if (d.isNotBlank()) "<div class=\"res-desc\">${escapeHtml(d)}</div>" else ""}
                              <div class="res-actions">
                                <button onclick="navInCast('${escapeHtml(u)}', false)">Open</button>
                                <button class="reader-btn" onclick="navInCast('${escapeHtml(u)}', true)">Reader View</button>
                                <button class="host-btn" onclick="openOnHost('${escapeHtml(u)}')">Host Browser ↗</button>
                              </div>
                            </div>
                            """.trimIndent()
                        )
                    }
                }
            }
        } catch (_: Exception) {}

        // 2. DuckDuckGo HTML results
        try {
            val ddgConn = (URL(ddgUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 6000
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                )
            }
            val html = ddgConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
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
                            <button onclick="navInCast('${escapeHtml(href)}', false)">Open</button>
                            <button class="reader-btn" onclick="navInCast('${escapeHtml(href)}', true)">Reader View</button>
                            <button class="host-btn" onclick="openOnHost('${escapeHtml(href)}')">Host Browser ↗</button>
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
                  <div class="res-desc">Launch your search for <b>${escapeHtml(query)}</b> directly on the Host device's default browser or choose a quick portal above.</div>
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
                  margin: 0; padding: 22px 26px 40px;
                  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
                  background: radial-gradient(circle at 20% 0%, #111c33 0%, #090d16 55%);
                  color: #f1f5f9;
                  min-height: 100vh;
                }
                .search-shell { max-width: 860px; margin: 0 auto; }
                .search-header {
                  display: flex; flex-wrap: wrap; gap: 10px; align-items: center;
                  background: rgba(15,23,42,0.88); border: 1px solid rgba(56,189,248,0.22);
                  padding: 12px 14px; border-radius: 16px; margin-bottom: 14px;
                  box-shadow: 0 12px 32px rgba(0,0,0,0.35);
                }
                .search-input {
                  flex: 1; min-width: 220px; background: rgba(6,10,20,0.85);
                  border: 1px solid rgba(255,255,255,0.16); color: #fff;
                  padding: 9px 14px; border-radius: 11px; font-size: 14px; outline: none;
                }
                .search-input:focus { border-color: #38bdf8; }
                button {
                  background: rgba(56,189,248,0.18); border: 1px solid rgba(56,189,248,0.4);
                  color: #e2e8f0; padding: 7px 13px; border-radius: 9px; cursor: pointer;
                  font-size: 12px; font-weight: 600; transition: 0.15s;
                }
                button:hover { background: rgba(56,189,248,0.34); color: #fff; }
                .reader-btn {
                  background: rgba(245,158,11,0.16); border-color: rgba(245,158,11,0.4); color: #fcd34d;
                }
                .reader-btn:hover { background: rgba(245,158,11,0.32); color: #fff; }
                .host-btn {
                  background: rgba(16,185,129,0.18); border-color: rgba(52,211,153,0.42); color: #a7f3d0;
                }
                .host-btn:hover { background: rgba(16,185,129,0.34); color: #fff; }
                .engine-strip {
                  display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 18px;
                }
                .res-card {
                  background: rgba(15,23,42,0.72); border: 1px solid rgba(255,255,255,0.09);
                  border-radius: 14px; padding: 15px 18px; margin-bottom: 12px;
                  transition: border-color 140ms ease;
                }
                .res-card:hover { border-color: rgba(56,189,248,0.35); }
                .res-badge {
                  display: inline-block; font-size: 10px; text-transform: uppercase;
                  letter-spacing: 0.06em; padding: 2px 8px; border-radius: 99px;
                  background: rgba(56,189,248,0.16); color: #7dd3fc; margin-bottom: 6px; font-weight: 700;
                }
                .res-badge.wiki { background: rgba(168,85,247,0.2); color: #d8b4fe; }
                .res-title {
                  display: block; font-size: 16px; font-weight: 700; color: #60a5fa;
                  text-decoration: none; margin-bottom: 4px; cursor: pointer;
                }
                .res-title:hover { text-decoration: underline; }
                .res-url { font-size: 11px; color: #64748b; word-break: break-all; margin-bottom: 8px; }
                .res-desc { font-size: 13px; color: #cbd5e1; line-height: 1.55; margin-bottom: 12px; }
                .res-actions { display: flex; gap: 8px; flex-wrap: wrap; }
              </style>
            </head>
            <body>
              <div class="search-shell">
                <div class="search-header">
                  <input id="q-box" class="search-input" type="text" value="${escapeHtml(query)}" placeholder="Search web or enter URL..." onkeydown="if(event.key==='Enter') runSearch()">
                  <button onclick="runSearch()">Search</button>
                  <button class="host-btn" onclick="openOnHost('${escapeHtml(googleUrl)}')">Google on Host ↗</button>
                </div>
                <div class="engine-strip">
                  <button onclick="navInCast('https://en.m.wikipedia.org/wiki/Special:Search?search=${encodedQuery}', false)">Wikipedia</button>
                  <button onclick="navInCast('https://lite.cnn.com', false)">CNN Lite</button>
                  <button onclick="navInCast('https://news.ycombinator.com', false)">Hacker News</button>
                  <button class="host-btn" onclick="openOnHost('${escapeHtml(bingUrl)}')">Bing ↗</button>
                  <button class="host-btn" onclick="openOnHost('https://www.youtube.com/results?search_query=${encodedQuery}')">YouTube ↗</button>
                </div>
                <div id="results-list">
                  $resultsHtml
                </div>
              </div>
              <script>
                (function() {
                  if (window.parent && window.parent !== window) {
                    window.parent.postMessage({
                      type: 'omnios_browser_meta',
                      url: '#search ' + ${JSONObject.quote(query)},
                      title: 'Search · ' + ${JSONObject.quote(query)},
                      readerMode: false
                    }, '*');
                  }
                })();
                function navInCast(url, reader) {
                  if (window.parent && window.parent !== window) {
                    window.parent.postMessage({ type: 'omnios_browser_navigate', url: url, readerMode: Boolean(reader) }, '*');
                  } else {
                    window.location.href = '/api/browser/proxy?url=' + encodeURIComponent(url) + (reader ? '&reader=1' : '');
                  }
                }
                function openOnHost(url) {
                  if (window.parent && window.parent !== window) {
                    window.parent.postMessage({ type: 'omnios_browser_open_host', url: url }, '*');
                    return;
                  }
                  fetch('/api/browser/open-on-host', {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify({ url: url })
                  });
                }
                function runSearch() {
                  var v = document.getElementById('q-box').value.trim();
                  if (!v) return;
                  navInCast(v, false);
                }
                document.addEventListener('click', function(e) {
                  var a = e.target && e.target.closest ? e.target.closest('a[href]') : null;
                  if (!a) return;
                  e.preventDefault();
                  navInCast(a.getAttribute('href'), false);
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

    /**
     * Saves edits from OmniOS Office Suite back to the real host file (.docx, .xlsx, .csv, .pptx, .md, .txt/code).
     */
    fun saveOfficeDocumentJson(file: File, payload: JSONObject): JSONObject {
        val ext = file.extension.lowercase(Locale.ROOT)
        return try {
            file.parentFile?.let { if (!it.exists()) it.mkdirs() }
            when (ext) {
                "docx" -> saveDocxFile(file, payload)
                "xlsx" -> saveXlsxFile(file, payload)
                "csv", "tsv" -> saveCsvFile(file, payload, if (ext == "tsv") '\t' else ',')
                "pptx" -> savePptxFile(file, payload)
                else -> {
                    val content = payload.optString("content", "")
                    file.writeText(content, Charsets.UTF_8)
                    JSONObject().apply {
                        put("success", true)
                        put("filePath", file.absolutePath)
                        put("fileName", file.name)
                        put("sizeBytes", file.length())
                    }
                }
            }
        } catch (e: Exception) {
            JSONObject().apply {
                put("success", false)
                put("error", e.message ?: "Failed to save document")
            }
        }
    }

    /**
     * Creates a new Office/Markdown/Code file in the target directory and initializes it with valid OOXML or text structure.
     */
    fun createNewOfficeDocument(targetDir: File, rawName: String, docType: String): JSONObject {
        return try {
            if (!targetDir.exists()) targetDir.mkdirs()
            val defaultExt = when (docType.lowercase(Locale.ROOT)) {
                "word", "docx" -> "docx"
                "sheets", "xlsx" -> "xlsx"
                "csv" -> "csv"
                "slides", "pptx" -> "pptx"
                "markdown", "md" -> "md"
                else -> "txt"
            }
            val cleanBase = rawName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "Untitled.$defaultExt" }
            val finalName = if (cleanBase.contains('.')) cleanBase else "$cleanBase.$defaultExt"
            var targetFile = File(targetDir, finalName)
            var counter = 1
            while (targetFile.exists()) {
                val base = finalName.substringBeforeLast('.')
                val ext = finalName.substringAfterLast('.', defaultExt)
                targetFile = File(targetDir, "${base}_$counter.$ext")
                counter++
            }

            val ext = targetFile.extension.lowercase(Locale.ROOT)
            when (ext) {
                "docx" -> {
                    val initPayload = JSONObject().apply {
                        put("blocks", JSONArray().apply {
                            put(JSONObject().put("tag", "h1").put("text", targetFile.nameWithoutExtension))
                            put(JSONObject().put("tag", "p").put("text", "Start typing your document here..."))
                        })
                    }
                    saveDocxFile(targetFile, initPayload)
                }
                "xlsx" -> {
                    val rows = JSONArray().apply {
                        put(JSONArray().put("Item").put("Category").put("Qty").put("Price").put("Total"))
                        put(JSONArray().put("Sample A").put("Core").put("2").put("150").put("=C2*D2"))
                        put(JSONArray().put("Sample B").put("Add-on").put("3").put("80").put("=C3*D3"))
                        put(JSONArray().put("Grand Total").put("").put("=SUM(C2:C3)").put("").put("=SUM(E2:E3)"))
                    }
                    val sheet = JSONObject().apply {
                        put("name", "Sheet 1")
                        put("rows", rows)
                    }
                    saveXlsxFile(targetFile, JSONObject().put("sheets", JSONArray().put(sheet)))
                }
                "pptx" -> {
                    val slides = JSONArray().apply {
                        put(JSONObject().apply {
                            put("title", targetFile.nameWithoutExtension)
                            put("bullets", JSONArray().put("Executive overview & key objectives").put("Created in OmniOS Office Suite"))
                        })
                    }
                    savePptxFile(targetFile, JSONObject().put("slides", slides))
                }
                "md", "markdown" -> {
                    targetFile.writeText("# ${targetFile.nameWithoutExtension}\n\n- [x] Ready to edit in OmniOS\n- [ ] Add notes and tables\n", Charsets.UTF_8)
                }
                else -> {
                    targetFile.writeText("", Charsets.UTF_8)
                }
            }

            buildOfficePreviewJson(targetFile).apply {
                put("created", true)
                put("filePath", targetFile.absolutePath)
                put("fileName", targetFile.name)
            }
        } catch (e: Exception) {
            JSONObject().apply {
                put("success", false)
                put("error", e.message ?: "Unable to create file")
            }
        }
    }

    /**
     * Extracts per-page searchable text from a PDF using PdfBox-Android.
     */
    fun extractPdfSearchTextJson(file: File): JSONObject {
        return try {
            PDDocument.load(file).use { doc ->
                val stripper = PDFTextStripper()
                val pagesArr = JSONArray()
                val total = minOf(doc.numberOfPages, 120)
                for (p in 1..total) {
                    stripper.startPage = p
                    stripper.endPage = p
                    val text = runCatching { stripper.getText(doc).trim() }.getOrDefault("")
                    pagesArr.put(JSONObject().apply {
                        put("page", p - 1)
                        put("text", text)
                    })
                }
                JSONObject().apply {
                    put("success", true)
                    put("pageCount", doc.numberOfPages)
                    put("pages", pagesArr)
                }
            }
        } catch (e: Exception) {
            JSONObject().apply {
                put("success", false)
                put("error", e.message ?: "PDF text extraction failed")
            }
        }
    }

    private fun saveDocxFile(file: File, payload: JSONObject): JSONObject {
        XWPFDocument().use { doc ->
            val blocks = payload.optJSONArray("blocks")
            if (blocks != null && blocks.length() > 0) {
                for (i in 0 until blocks.length()) {
                    val blk = blocks.optJSONObject(i) ?: continue
                    val tag = blk.optString("tag", "p").lowercase(Locale.ROOT)
                    if (tag == "table") {
                        val rows = blk.optJSONArray("rows") ?: continue
                        if (rows.length() == 0) continue
                        val firstRow = rows.optJSONArray(0)
                        val cols = (firstRow?.length() ?: 1).coerceAtLeast(1)
                        val table = doc.createTable(rows.length(), cols)
                        for (r in 0 until rows.length()) {
                            val rArr = rows.optJSONArray(r) ?: continue
                            val tableRow = table.getRow(r)
                            for (c in 0 until minOf(cols, rArr.length())) {
                                tableRow.getCell(c)?.text = rArr.optString(c, "")
                            }
                        }
                    } else {
                        val text = blk.optString("text", "").trim()
                        if (text.isEmpty() && tag == "p") continue
                        val para = doc.createParagraph()
                        val run = para.createRun()
                        when (tag) {
                            "h1" -> {
                                run.isBold = true
                                run.fontSize = 22
                            }
                            "h2" -> {
                                run.isBold = true
                                run.fontSize = 17
                            }
                            "h3" -> {
                                run.isBold = true
                                run.fontSize = 14
                            }
                            "blockquote" -> {
                                run.isItalic = true
                                run.fontSize = 12
                            }
                            "li" -> {
                                run.fontSize = 11
                                run.setText("• $text")
                            }
                            else -> {
                                run.fontSize = 11
                            }
                        }
                        if (tag != "li") {
                            run.setText(text)
                        }
                    }
                }
            } else {
                val plainText = payload.optString("plainText", "")
                plainText.lines().forEach { line ->
                    val p = doc.createParagraph()
                    val r = p.createRun()
                    r.fontSize = 11
                    r.setText(line)
                }
            }
            FileOutputStream(file).use { fos ->
                doc.write(fos)
            }
        }
        return JSONObject().apply {
            put("success", true)
            put("filePath", file.absolutePath)
            put("fileName", file.name)
            put("sizeBytes", file.length())
        }
    }

    private fun saveXlsxFile(file: File, payload: JSONObject): JSONObject {
        XSSFWorkbook().use { wb ->
            val sheets = payload.optJSONArray("sheets") ?: JSONArray()
            if (sheets.length() == 0) {
                wb.createSheet("Sheet 1")
            } else {
                for (sIdx in 0 until sheets.length()) {
                    val sObj = sheets.optJSONObject(sIdx) ?: continue
                    val rawName = sObj.optString("name", "Sheet ${sIdx + 1}").ifBlank { "Sheet ${sIdx + 1}" }
                    val sheet = wb.createSheet(rawName)
                    val rows = sObj.optJSONArray("rows") ?: continue
                    for (rIdx in 0 until rows.length()) {
                        val rArr = rows.optJSONArray(rIdx) ?: continue
                        val row = sheet.createRow(rIdx)
                        for (cIdx in 0 until rArr.length()) {
                            val rawVal = rArr.optString(cIdx, "")
                            if (rawVal.isEmpty()) continue
                            val cell = row.createCell(cIdx)
                            if (rawVal.startsWith("=") && rawVal.length > 1) {
                                val expr = rawVal.substring(1).trim()
                                try {
                                    cell.cellFormula = expr
                                } catch (_: Exception) {
                                    cell.setCellValue(rawVal)
                                }
                            } else {
                                val num = rawVal.toDoubleOrNull()
                                if (num != null) {
                                    cell.setCellValue(num)
                                } else {
                                    cell.setCellValue(rawVal)
                                }
                            }
                        }
                    }
                }
            }
            try {
                wb.creationHelper.createFormulaEvaluator().evaluateAll()
            } catch (_: Exception) {}
            FileOutputStream(file).use { fos ->
                wb.write(fos)
            }
        }
        return JSONObject().apply {
            put("success", true)
            put("filePath", file.absolutePath)
            put("fileName", file.name)
            put("sizeBytes", file.length())
        }
    }

    private fun saveCsvFile(file: File, payload: JSONObject, delimiter: Char): JSONObject {
        val sheets = payload.optJSONArray("sheets")
        val firstSheet = sheets?.optJSONObject(0)
        val rows = firstSheet?.optJSONArray("rows") ?: payload.optJSONArray("rows") ?: JSONArray()
        val sb = StringBuilder()
        for (rIdx in 0 until rows.length()) {
            val rArr = rows.optJSONArray(rIdx) ?: continue
            for (cIdx in 0 until rArr.length()) {
                if (cIdx > 0) sb.append(delimiter)
                val v = rArr.optString(cIdx, "")
                if (v.contains(delimiter) || v.contains('"') || v.contains('\n')) {
                    sb.append('"').append(v.replace("\"", "\"\"")).append('"')
                } else {
                    sb.append(v)
                }
            }
            sb.append('\n')
        }
        file.writeText(sb.toString(), Charsets.UTF_8)
        return JSONObject().apply {
            put("success", true)
            put("filePath", file.absolutePath)
            put("fileName", file.name)
            put("sizeBytes", file.length())
        }
    }

    private fun savePptxFile(file: File, payload: JSONObject): JSONObject {
        XMLSlideShow().use { ppt ->
            val slides = payload.optJSONArray("slides") ?: JSONArray()
            for (i in 0 until slides.length()) {
                val sObj = slides.optJSONObject(i) ?: continue
                val slide = ppt.createSlide()
                val titleText = sObj.optString("title", "Slide ${i + 1}")
                val titleBox = slide.createTextBox()
                val tp = titleBox.addNewTextParagraph()
                val tr = tp.addNewTextRun()
                tr.setText(titleText)
                tr.fontSize = 26.0
                tr.isBold = true

                val bullets = sObj.optJSONArray("bullets")
                if (bullets != null && bullets.length() > 0) {
                    val bodyBox = slide.createTextBox()
                    for (bIdx in 0 until bullets.length()) {
                        val bText = bullets.optString(bIdx, "").trim()
                        if (bText.isEmpty()) continue
                        val bp = bodyBox.addNewTextParagraph()
                        bp.isBullet = true
                        val br = bp.addNewTextRun()
                        br.setText(bText)
                        br.fontSize = 18.0
                    }
                }
            }
            FileOutputStream(file).use { fos ->
                ppt.write(fos)
            }
        }
        return JSONObject().apply {
            put("success", true)
            put("filePath", file.absolutePath)
            put("fileName", file.name)
            put("sizeBytes", file.length())
        }
    }

    private fun escapeHtml(input: String): String = input
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
