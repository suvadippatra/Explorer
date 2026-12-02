package com.troikoss.continuum_explorer.ui.editor.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.troikoss.continuum_explorer.ui.components.InAppFilePickerDialog
import com.troikoss.continuum_explorer.utils.toUniversal
import com.troikoss.continuum_explorer.viewarea.AdvancedFileEditingFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Full-Featured PDF Studio (My Suite):
 * - Integrated high-DPI PdfViewerEngine preview
 * - Rotate Page (+90° / -90°)
 * - Extract / Split Page Range or Delete Page
 * - Merge multiple PDFs into a new document
 * - Transparent PNG Text/Signature Stamp via LosslessFactory
 * - Rasterized PDF Compression (with safe Bitmap recycling)
 * - Export PDF pages to PNG images
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfStudioScreen(
    file: File,
    onBackClick: () -> Unit,
    onMenuClick: () -> Unit = {},
    onOpenNewFile: (File) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var currentPdfFile by remember(file.absolutePath) { mutableStateOf(file) }
    var refreshTrigger by remember { mutableIntStateOf(0) }
    var pageCount by remember { mutableIntStateOf(1) }
    var isProcessing by remember { mutableStateOf(false) }

    var showRotateDialog by remember { mutableStateOf(false) }
    var showExtractDialog by remember { mutableStateOf(false) }
    var showSignatureDialog by remember { mutableStateOf(false) }
    var showCompressDialog by remember { mutableStateOf(false) }
    var showMergePicker by remember { mutableStateOf(false) }

    LaunchedEffect(currentPdfFile, refreshTrigger) {
        withContext(Dispatchers.IO) {
            runCatching {
                PDDocument.load(currentPdfFile).use { doc ->
                    pageCount = doc.numberOfPages.coerceAtLeast(1)
                }
            }
        }
    }

    BackHandler { onBackClick() }

    if (showMergePicker) {
        InAppFilePickerDialog(
            title = "Select PDF to Merge With ${currentPdfFile.name}",
            allowMultiSelect = false,
            allowedExtensions = setOf("pdf"),
            onDismiss = { showMergePicker = false },
            onFilesSelected = { picked ->
                showMergePicker = false
                val secondPdf = picked.firstOrNull() ?: return@InAppFilePickerDialog
                isProcessing = true
                scope.launch {
                    val outFile = File(
                        currentPdfFile.parentFile ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                        "${currentPdfFile.nameWithoutExtension}_merged_${System.currentTimeMillis() % 10000}.pdf"
                    )
                    val ok = AdvancedFileEditingFactory.mergePdfFiles(listOf(currentPdfFile, secondPdf), outFile)
                    isProcessing = false
                    if (ok && outFile.exists()) {
                        Toast.makeText(context, "Merged into ${outFile.name}", Toast.LENGTH_SHORT).show()
                        currentPdfFile = outFile
                        onOpenNewFile(outFile)
                        refreshTrigger++
                    } else {
                        Toast.makeText(context, "PDF merge failed", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    if (showRotateDialog) {
        var targetPage by remember { mutableStateOf("1") }
        AlertDialog(
            onDismissRequest = { showRotateDialog = false },
            title = { Text("Rotate PDF Page", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Page number (1 to $pageCount):", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = targetPage,
                        onValueChange = { targetPage = it.filter { ch -> ch.isDigit() } },
                        singleLine = true,
                        label = { Text("Page #") }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val idx = (targetPage.toIntOrNull() ?: 1).coerceIn(1, pageCount) - 1
                        showRotateDialog = false
                        isProcessing = true
                        scope.launch {
                            val ok = AdvancedFileEditingFactory.rotatePdfPage(currentPdfFile, idx, 90)
                            isProcessing = false
                            if (ok) {
                                refreshTrigger++
                                Toast.makeText(context, "Rotated page ${idx + 1} by 90°", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Failed to rotate page", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                ) { Text("Rotate +90°") }
            },
            dismissButton = {
                TextButton(onClick = { showRotateDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showExtractDialog) {
        var rangeSpec by remember { mutableStateOf("1-$pageCount") }
        AlertDialog(
            onDismissRequest = { showExtractDialog = false },
            title = { Text("Split / Extract Pages", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Enter pages or ranges to keep (e.g. 1-3, 5). Total pages: $pageCount",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = rangeSpec,
                        onValueChange = { rangeSpec = it },
                        singleLine = true,
                        label = { Text("Pages") }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val indices = parsePageRangeSpec(rangeSpec, pageCount)
                        if (indices.isEmpty()) {
                            Toast.makeText(context, "Invalid page range", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        showExtractDialog = false
                        isProcessing = true
                        scope.launch {
                            val outFile = File(
                                currentPdfFile.parentFile ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                                "${currentPdfFile.nameWithoutExtension}_extracted_${System.currentTimeMillis() % 10000}.pdf"
                            )
                            val ok = AdvancedFileEditingFactory.extractOrReorderPdfPages(currentPdfFile, indices, outFile)
                            isProcessing = false
                            if (ok && outFile.exists()) {
                                Toast.makeText(context, "Saved ${outFile.name}", Toast.LENGTH_SHORT).show()
                                currentPdfFile = outFile
                                onOpenNewFile(outFile)
                                refreshTrigger++
                            } else {
                                Toast.makeText(context, "Failed to extract pages", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                ) { Text("Extract to New PDF") }
            },
            dismissButton = {
                TextButton(onClick = { showExtractDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showSignatureDialog) {
        var sigText by remember { mutableStateOf("Approved • ${java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())}") }
        var targetPage by remember { mutableStateOf("1") }
        AlertDialog(
            onDismissRequest = { showSignatureDialog = false },
            title = { Text("Stamp Transparent Signature", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = sigText,
                        onValueChange = { sigText = it },
                        singleLine = true,
                        label = { Text("Signature / Stamp Text") }
                    )
                    OutlinedTextField(
                        value = targetPage,
                        onValueChange = { targetPage = it.filter { ch -> ch.isDigit() } },
                        singleLine = true,
                        label = { Text("Page # (1..$pageCount)") }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (sigText.isBlank()) return@Button
                        val idx = (targetPage.toIntOrNull() ?: 1).coerceIn(1, pageCount) - 1
                        showSignatureDialog = false
                        isProcessing = true
                        scope.launch {
                            val bmp = renderTransparentSignatureBitmap(sigText.trim())
                            val ok = try {
                                AdvancedFileEditingFactory.stampImageSignature(
                                    context = context,
                                    pdfFile = currentPdfFile,
                                    signatureBitmap = bmp,
                                    pageIndex = idx,
                                    x = 48f,
                                    y = 48f
                                )
                            } finally {
                                bmp.recycle()
                            }
                            isProcessing = false
                            if (ok) {
                                refreshTrigger++
                                Toast.makeText(context, "Stamped signature on page ${idx + 1}", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Failed to stamp signature", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                ) { Text("Stamp PDF") }
            },
            dismissButton = {
                TextButton(onClick = { showSignatureDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showCompressDialog) {
        var quality by remember { mutableFloatStateOf(65f) }
        AlertDialog(
            onDismissRequest = { showCompressDialog = false },
            title = { Text("Compress PDF", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Target JPEG Raster Quality: ${quality.toInt()}%", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = quality,
                        onValueChange = { quality = it },
                        valueRange = 30f..90f
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCompressDialog = false
                        isProcessing = true
                        scope.launch {
                            val outFile = File(
                                currentPdfFile.parentFile ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                                "${currentPdfFile.nameWithoutExtension}_compressed.pdf"
                            )
                            val ok = AdvancedFileEditingFactory.compressPdfRasterized(
                                context = context,
                                inputFile = currentPdfFile,
                                outputFile = outFile,
                                dpi = 120,
                                qualityPercent = quality.toInt()
                            )
                            isProcessing = false
                            if (ok && outFile.exists()) {
                                Toast.makeText(context, "Saved compressed PDF: ${outFile.name}", Toast.LENGTH_SHORT).show()
                                currentPdfFile = outFile
                                onOpenNewFile(outFile)
                                refreshTrigger++
                            } else {
                                Toast.makeText(context, "PDF compression failed", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                ) { Text("Compress") }
            },
            dismissButton = {
                TextButton(onClick = { showCompressDialog = false }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        // PDF Studio Action Header
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onBackClick, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                IconButton(onClick = onMenuClick, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Menu, contentDescription = "Menu")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentPdfFile.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "PDF Studio • $pageCount pages",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                // Studio Tool Pills
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AssistChip(
                        onClick = { showRotateDialog = true },
                        label = { Text("Rotate", style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = { Icon(Icons.Default.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    AssistChip(
                        onClick = { showExtractDialog = true },
                        label = { Text("Split / Extract", style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = { Icon(Icons.Default.ContentCut, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    AssistChip(
                        onClick = { showMergePicker = true },
                        label = { Text("Merge PDF", style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = { Icon(Icons.Default.MergeType, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    AssistChip(
                        onClick = { showSignatureDialog = true },
                        label = { Text("Sign / Stamp", style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = { Icon(Icons.Default.Draw, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    AssistChip(
                        onClick = { showCompressDialog = true },
                        label = { Text("Compress", style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = { Icon(Icons.Default.Compress, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    AssistChip(
                        onClick = {
                            isProcessing = true
                            scope.launch {
                                val outDir = File(
                                    currentPdfFile.parentFile ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                                    "${currentPdfFile.nameWithoutExtension}_Pages"
                                )
                                val exported = AdvancedFileEditingFactory.exportPdfPagesToImages(currentPdfFile, outDir, 150)
                                isProcessing = false
                                if (exported.isNotEmpty()) {
                                    Toast.makeText(context, "Exported ${exported.size} PNG pages to ${outDir.name}", Toast.LENGTH_LONG).show()
                                } else {
                                    Toast.makeText(context, "Failed to export pages", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        label = { Text("PDF → PNG", style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = { Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
            }
        }

        if (isProcessing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        key(currentPdfFile.absolutePath, refreshTrigger) {
            PdfViewerEngine(
                file = currentPdfFile.toUniversal(),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        }
    }
}

private fun parsePageRangeSpec(spec: String, maxPages: Int): List<Int> {
    val result = mutableListOf<Int>()
    spec.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { token ->
        if ('-' in token) {
            val parts = token.split('-').map { it.trim() }
            val start = parts.getOrNull(0)?.toIntOrNull()
            val end = parts.getOrNull(1)?.toIntOrNull()
            if (start != null && end != null) {
                val range = if (start <= end) start..end else start downTo end
                for (p in range) {
                    if (p in 1..maxPages) result.add(p - 1)
                }
            }
        } else {
            val p = token.toIntOrNull()
            if (p != null && p in 1..maxPages) {
                result.add(p - 1)
            }
        }
    }
    return result.distinct()
}

private fun renderTransparentSignatureBitmap(text: String): Bitmap {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.rgb(20, 83, 180)
        textSize = 28f
        isFakeBoldText = true
    }
    val textWidth = paint.measureText(text).toInt().coerceAtLeast(140)
    val width = textWidth + 44
    val height = 64
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    bmp.eraseColor(AndroidColor.TRANSPARENT)

    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(210, 20, 83, 180)
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    canvas.drawRoundRect(4f, 4f, width - 4f, height - 4f, 12f, 12f, borderPaint)
    canvas.drawText(text, 22f, height / 2f + 10f, paint)
    return bmp
}
