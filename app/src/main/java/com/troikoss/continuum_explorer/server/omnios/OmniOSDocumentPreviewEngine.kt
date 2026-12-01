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
     * Fetches an external URL for the OmniOS Cast Browser window and injects a `<base>` tag
     * so relative assets resolve properly.
     */
    fun fetchProxiedWebPage(rawUrl: String): Pair<String, String> {
        val normalizedUrl = normalizeHttpUrl(rawUrl)
        val conn = (URL(normalizedUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 10000
            instanceFollowRedirects = true
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
            )
        }
        return try {
            val contentType = conn.contentType ?: "text/html; charset=utf-8"
            val stream = if (conn.responseCode in 200..399) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val finalUrl = conn.url?.toString() ?: normalizedUrl
            val baseTag = "<base href=\"${escapeHtml(finalUrl)}\" target=\"_blank\">"
            val injected = if (body.contains("<head>", ignoreCase = true)) {
                body.replaceFirst(Regex("(?i)<head>"), "<head>$baseTag")
            } else {
                "<!DOCTYPE html><html><head>$baseTag</head><body>$body</body></html>"
            }
            injected to contentType
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Opens the specified URL in the Android host device's default browser.
     */
    fun openInHostDefaultBrowser(context: Context, rawUrl: String): Boolean {
        return try {
            val normalized = normalizeHttpUrl(rawUrl)
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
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
            "https://duckduckgo.com/?q=${ java.net.URLEncoder.encode(trimmed, "UTF-8") }"
        }
    }

    private fun escapeHtml(input: String): String = input
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
