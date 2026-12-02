package com.troikoss.continuum_explorer.ui.editor.photo

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.troikoss.continuum_explorer.managers.SettingsManager
import com.troikoss.continuum_explorer.server.omnios.OmniOSStateEngine
import com.troikoss.continuum_explorer.ui.components.suite.SingleRowCommandBar
import com.troikoss.continuum_explorer.ui.components.suite.SlimStatusStrip
import com.troikoss.continuum_explorer.ui.components.suite.TonalVerticalPaneDivider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Vector geometric shapes supported by DrawingView and Photo Studio.
 */
enum class ShapeType(val label: String) {
    FREEHAND("Brush"),
    LINE("Line"),
    RECTANGLE("Rect"),
    CIRCLE("Circle"),
    ARROW("Arrow")
}

/**
 * Photo filter types supported by PhotoFilterHelper and Photo Studio.
 */
enum class PhotoFilterType(val displayName: String) {
    NONE("Original"),
    AUTO_FIX("Auto Fix"),
    BRIGHTNESS("Bright"),
    CONTRAST("Contrast"),
    SEPIA("Sepia"),
    GRAYSCALE("Grayscale"),
    BLACK_WHITE("B&W"),
    SATURATE("Saturate"),
    TEMPERATURE("Warm"),
    TINT("Tint"),
    VIGNETTE("Vignette"),
    SHARPEN("Sharpen"),
    LOMOISH("Lomo"),
    CROSS_PROCESS("Cross"),
    DOCUMENT("Doc"),
    FILL_LIGHT("Fill Light"),
    FISHEYE("Fisheye"),
    GRAIN("Grain"),
    NEGATIVE("Invert"),
    POSTERIZE("Posterize"),
    ROTATE("Swap RGB")
}

data class StrokeItem(
    val path: Path = Path(),
    val color: Color = Color(0xFFE53935),
    val strokeWidth: Float = 10f,
    val isEraser: Boolean = false,
    val shapeType: ShapeType = ShapeType.FREEHAND,
    val startPoint: Offset = Offset.Zero,
    val endPoint: Offset = Offset.Zero
)

data class TextOverlayItem(
    val text: String,
    val color: Color = Color.White,
    val backgroundColor: Color = Color.Transparent,
    val fontSize: Float = 26f,
    var position: Offset = Offset(160f, 220f)
)

data class StickerOverlayItem(
    val emojiOrSticker: String,
    val scale: Float = 1.0f,
    var position: Offset = Offset(200f, 240f)
)

class PhotoEditorStateController {
    var rotationAngle by mutableIntStateOf(0)
    var isFlipHorizontal by mutableStateOf(false)
    var isFlipVertical by mutableStateOf(false)
    var activeFilter by mutableStateOf(PhotoFilterType.NONE)

    val strokes = mutableStateListOf<StrokeItem>()
    val textOverlays = mutableStateListOf<TextOverlayItem>()
    val stickerOverlays = mutableStateListOf<StickerOverlayItem>()

    var watermarkText by mutableStateOf("")
    var watermarkOpacity by mutableFloatStateOf(60f)
    var watermarkPosition by mutableStateOf("BOTTOM_RIGHT")

    var targetWidthInput by mutableStateOf("")
    var targetHeightInput by mutableStateOf("")
}

@Composable
fun rememberPhotoEditorStateController(): PhotoEditorStateController {
    return remember { PhotoEditorStateController() }
}

private data class PhotoHistorySnapshot(
    val bitmap: Bitmap,
    val preset: FilterPreset,
    val adjustments: ColorAdjustments,
    val drawingPaths: List<DrawingPath>,
    val graphics: List<Graphic>,
    val watermark: String
)

/**
 * Single-Line 48.dp Top Bar for Image Viewer default mode (zero stacked subtitle rows).
 */
@Composable
fun PhotoEditorViewTopBar(
    fileName: String,
    imageWidth: Int,
    imageHeight: Int,
    fileSizeFormatted: String,
    onMenuClick: () -> Unit,
    onEnterEditMode: () -> Unit,
    onShowExifDialog: () -> Unit,
    onShare: () -> Unit,
    onPrint: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onOpenExternal: () -> Unit,
    onCastToOmniOS: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var showMenu by remember { mutableStateOf(false) }

    SingleRowCommandBar(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        navigationContent = {
            IconButton(onClick = onMenuClick, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        titleContent = {
            Text(
                text = fileName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        actionsContent = {
            if (onCastToOmniOS != null) {
                IconButton(onClick = onCastToOmniOS, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Default.Cast,
                        contentDescription = "Cast to OmniOS",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            FilledTonalButton(
                onClick = onEnterEditMode,
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier
                    .height(32.dp)
                    .testTag("photo_viewer_edit_button")
            ) {
                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Edit", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }

            IconButton(onClick = onShowExifDialog, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.Default.Info,
                    contentDescription = "Info ($imageWidth×$imageHeight • $fileSizeFormatted)",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(onClick = onShare, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.Default.Share,
                    contentDescription = "Share",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            Box {
                IconButton(onClick = { showMenu = true }, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = "More",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("Image Info & EXIF") },
                        leadingIcon = { Icon(Icons.Default.Info, contentDescription = null) },
                        onClick = { showMenu = false; onShowExifDialog() }
                    )
                    DropdownMenuItem(
                        text = { Text("Print") },
                        leadingIcon = { Icon(Icons.Default.Print, contentDescription = null) },
                        onClick = { showMenu = false; onPrint() }
                    )
                    DropdownMenuItem(
                        text = { Text("Move To...") },
                        leadingIcon = { Icon(Icons.Default.DriveFileMove, contentDescription = null) },
                        onClick = { showMenu = false; onMove() }
                    )
                    DropdownMenuItem(
                        text = { Text("Copy To...") },
                        leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                        onClick = { showMenu = false; onCopy() }
                    )
                    DropdownMenuItem(
                        text = { Text("Open External") },
                        leadingIcon = { Icon(Icons.Default.OpenInNew, contentDescription = null) },
                        onClick = { showMenu = false; onOpenExternal() }
                    )
                }
            }
        }
    )
}

/**
 * Full-Featured Tonal Flat Material 3 Photo Studio.
 * - Multi-step Undo/Redo history stack across ALL edit operations (crop, rotate, flip, resize, filter, adjust, draw, layers).
 * - Desktop (>= 760.dp): Left 72.dp Vertical M3 Tool Rail + Center Interactive Canvas + Right 288.dp Properties Inspector.
 * - Mobile (< 760.dp): Interactive Canvas + Complete Inspector Tray + Scrollable Icon+Label M3 Tool Bar with Edge-to-Edge insets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoEditorView(
    baseBitmap: Bitmap,
    fileName: String,
    targetSaveFile: File?,
    onExit: () -> Unit,
    onSaveSuccess: (File) -> Unit,
    onMenuClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    androidx.activity.compose.BackHandler(enabled = true) { onExit() }

    var workingBitmap by remember(baseBitmap) { mutableStateOf(baseBitmap) }
    var activeTab by remember { mutableStateOf(PhotoToolTab.FILTER) }
    var selectedPreset by remember { mutableStateOf(FilterPreset.ORIGINAL) }
    var colorAdjustments by remember { mutableStateOf(ColorAdjustments()) }
    var canvasBgColor by remember { mutableStateOf(Color.White) }
    var watermarkText by remember { mutableStateOf("") }
    var showImportImagePicker by remember { mutableStateOf(false) }
    var compareOriginal by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    // Canvas Viewport Tracking & Zoom/Pan
    var stageSize by remember { mutableStateOf(IntSize(1, 1)) }
    var canvasZoom by remember { mutableFloatStateOf(1f) }
    var canvasPan by remember { mutableStateOf(Offset.Zero) }

    val drawingState = rememberDrawingState()
    val cropState = rememberCropTransformState()
    val graphicManager = remember { GraphicManager() }

    // Unified Multi-Step Undo / Redo Stack
    val undoStack = remember(baseBitmap) { mutableStateListOf<PhotoHistorySnapshot>() }
    val redoStack = remember(baseBitmap) { mutableStateListOf<PhotoHistorySnapshot>() }

    fun captureCurrentSnapshot(): PhotoHistorySnapshot = PhotoHistorySnapshot(
        bitmap = workingBitmap,
        preset = selectedPreset,
        adjustments = colorAdjustments,
        drawingPaths = drawingState.createSnapshot(),
        graphics = graphicManager.createSnapshot(),
        watermark = watermarkText
    )

    fun pushUndoSnapshot() {
        undoStack.add(captureCurrentSnapshot())
        if (undoStack.size > 20) undoStack.removeAt(0)
        redoStack.clear()
    }

    fun restoreSnapshot(snap: PhotoHistorySnapshot) {
        workingBitmap = snap.bitmap
        selectedPreset = snap.preset
        colorAdjustments = snap.adjustments
        drawingState.restoreSnapshot(snap.drawingPaths)
        graphicManager.restoreSnapshot(snap.graphics)
        watermarkText = snap.watermark
    }

    fun performUndo() {
        if (undoStack.isEmpty()) return
        redoStack.add(captureCurrentSnapshot())
        val prev = undoStack.removeAt(undoStack.lastIndex)
        restoreSnapshot(prev)
    }

    fun performRedo() {
        if (redoStack.isEmpty()) return
        undoStack.add(captureCurrentSnapshot())
        val next = redoStack.removeAt(redoStack.lastIndex)
        restoreSnapshot(next)
    }

    // Dialog States
    var showSaveDialog by remember { mutableStateOf(false) }
    var showAddTextDialog by remember { mutableStateOf(false) }
    var textDialogInput by remember { mutableStateOf("") }
    var textDialogColor by remember { mutableStateOf(Color.White) }
    var textDialogSize by remember { mutableFloatStateOf(28f) }
    var textDialogHasPill by remember { mutableStateOf(true) }

    var showWatermarkDialog by remember { mutableStateOf(false) }
    var watermarkInput by remember { mutableStateOf("") }

    fun resetAllEdits() {
        pushUndoSnapshot()
        workingBitmap = baseBitmap
        selectedPreset = FilterPreset.ORIGINAL
        colorAdjustments = ColorAdjustments()
        cropState.resetAll()
        drawingState.clear()
        graphicManager.clearAll()
        watermarkText = ""
        canvasZoom = 1f
        canvasPan = Offset.Zero
        Toast.makeText(context, "All edits reset", Toast.LENGTH_SHORT).show()
    }

    fun applyAutoEnhance() {
        pushUndoSnapshot()
        colorAdjustments = colorAdjustments.copy(
            brightness = 8f,
            contrast = 1.14f,
            saturation = 1.18f,
            warmth = 6f
        )
        Toast.makeText(context, "Auto Enhanced", Toast.LENGTH_SHORT).show()
    }

    fun applyQuickRotate90() {
        pushUndoSnapshot()
        val m = android.graphics.Matrix().apply { postRotate(90f) }
        workingBitmap = Bitmap.createBitmap(workingBitmap, 0, 0, workingBitmap.width, workingBitmap.height, m, true)
    }

    fun applyCustomResize(targetW: Int, targetH: Int) {
        val safeW = targetW.coerceIn(32, 4096)
        val safeH = targetH.coerceIn(32, 4096)
        if (safeW == workingBitmap.width && safeH == workingBitmap.height) return
        pushUndoSnapshot()
        workingBitmap = Bitmap.createScaledBitmap(workingBitmap, safeW, safeH, true)
        Toast.makeText(context, "Resized to ${safeW}×${safeH} px", Toast.LENGTH_SHORT).show()
    }

    fun applyCanvasFrame(aspectW: Int, aspectH: Int, padRatio: Float, bgColor: Color) {
        pushUndoSnapshot()
        val src = workingBitmap
        val baseW = (src.width * (1f + padRatio)).toInt().coerceAtLeast(320)
        val baseH = (src.height * (1f + padRatio)).toInt().coerceAtLeast(320)
        val targetW: Int
        val targetH: Int
        if (aspectW > 0 && aspectH > 0) {
            val targetRatio = aspectW.toFloat() / aspectH.toFloat()
            val currentRatio = baseW.toFloat() / baseH.toFloat()
            if (currentRatio > targetRatio) {
                targetW = baseW
                targetH = (baseW / targetRatio).toInt()
            } else {
                targetH = baseH
                targetW = (baseH * targetRatio).toInt()
            }
        } else {
            targetW = baseW
            targetH = baseH
        }
        val out = Bitmap.createBitmap(targetW.coerceAtMost(3840), targetH.coerceAtMost(3840), Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(out)
        c.drawColor(bgColor.toArgb())
        val left = (out.width - src.width) / 2f
        val top = (out.height - src.height) / 2f
        c.drawBitmap(src, left, top, AndroidPaint(AndroidPaint.FILTER_BITMAP_FLAG))
        workingBitmap = out
    }

    if (showImportImagePicker) {
        com.troikoss.continuum_explorer.ui.components.InAppFilePickerDialog(
            title = "Add Image Layer",
            selectFolders = false,
            allowedExtensions = setOf("jpg", "jpeg", "png", "webp", "bmp"),
            onDismiss = { showImportImagePicker = false },
            onSelected = { pickedFile ->
                showImportImagePicker = false
                scope.launch(Dispatchers.IO) {
                    runCatching {
                        val overlayBmp = OcrTextExtractor.decodeBitmapWithExifFix(pickedFile)
                            ?: android.graphics.BitmapFactory.decodeFile(pickedFile.absolutePath)
                        if (overlayBmp != null) {
                            val baseCopy = workingBitmap.copy(Bitmap.Config.ARGB_8888, true)
                            val c = AndroidCanvas(baseCopy)
                            val maxOverlayW = (baseCopy.width * 0.65f).toInt().coerceAtLeast(160)
                            val scale = (maxOverlayW.toFloat() / overlayBmp.width.toFloat()).coerceAtMost(1f)
                            val scaledW = (overlayBmp.width * scale).toInt().coerceAtLeast(1)
                            val scaledH = (overlayBmp.height * scale).toInt().coerceAtLeast(1)
                            val scaledOverlay = Bitmap.createScaledBitmap(overlayBmp, scaledW, scaledH, true)
                            val left = (baseCopy.width - scaledW) / 2f
                            val top = (baseCopy.height - scaledH) / 2f
                            c.drawBitmap(scaledOverlay, left, top, AndroidPaint(AndroidPaint.FILTER_BITMAP_FLAG))
                            if (!scaledOverlay.isRecycled && scaledOverlay !== overlayBmp) scaledOverlay.recycle()
                            if (!overlayBmp.isRecycled) overlayBmp.recycle()
                            withContext(Dispatchers.Main) {
                                pushUndoSnapshot()
                                workingBitmap = baseCopy
                                Toast.makeText(context, "Added ${pickedFile.name}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            }
        )
    }

    val filteredPreviewBitmap by remember(workingBitmap, selectedPreset, colorAdjustments) {
        derivedStateOf {
            FilterEngine.applyFilter(workingBitmap, selectedPreset, colorAdjustments)
        }
    }

    fun renderAndSave(saveAsNew: Boolean, customFileName: String, qualityPercent: Float) {
        val currentStageW = stageSize.width.coerceAtLeast(1).toFloat()
        val currentStageH = stageSize.height.coerceAtLeast(1).toFloat()
        val strokesSnapshot = drawingState.createSnapshot()
        val graphicsSnapshot = graphicManager.createSnapshot()
        val wmSnapshot = watermarkText

        scope.launch(Dispatchers.IO) {
            try {
                val baseFiltered = filteredPreviewBitmap.copy(Bitmap.Config.ARGB_8888, true)
                val bmpW = baseFiltered.width.toFloat()
                val bmpH = baseFiltered.height.toFloat()

                // Compute exact ContentScale.Fit rectangle inside CanvasStage so viewport strokes/text map accurately to native pixels
                val fitScale = min(currentStageW / bmpW, currentStageH / bmpH).coerceAtLeast(0.001f)
                val renderedW = bmpW * fitScale
                val renderedH = bmpH * fitScale
                val offsetX = (currentStageW - renderedW) / 2f
                val offsetY = (currentStageH - renderedH) / 2f
                val invScale = 1f / fitScale

                fun toBmpX(vx: Float): Float = (vx - offsetX) * invScale
                fun toBmpY(vy: Float): Float = (vy - offsetY) * invScale

                val canvas = AndroidCanvas(baseFiltered)

                strokesSnapshot.forEach { dPath ->
                    if (dPath.brushType == BrushType.ERASER) return@forEach
                    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                        color = dPath.color.toArgb()
                        strokeWidth = dPath.strokeWidth * invScale
                        style = AndroidPaint.Style.STROKE
                        strokeCap = if (dPath.brushType == BrushType.HIGHLIGHTER) AndroidPaint.Cap.SQUARE else AndroidPaint.Cap.ROUND
                        strokeJoin = AndroidPaint.Join.ROUND
                        alpha = (dPath.alpha * 255).toInt().coerceIn(0, 255)
                    }
                    when (dPath.shapeType) {
                        ShapeType.FREEHAND -> {
                            val transformed = android.graphics.Path(dPath.path.asAndroidPath())
                            val matrix = android.graphics.Matrix().apply {
                                postTranslate(-offsetX, -offsetY)
                                postScale(invScale, invScale)
                            }
                            transformed.transform(matrix)
                            canvas.drawPath(transformed, paint)
                        }
                        ShapeType.LINE -> canvas.drawLine(
                            toBmpX(dPath.startPoint.x), toBmpY(dPath.startPoint.y),
                            toBmpX(dPath.endPoint.x), toBmpY(dPath.endPoint.y), paint
                        )
                        ShapeType.ARROW -> {
                            val sx = toBmpX(dPath.startPoint.x)
                            val sy = toBmpY(dPath.startPoint.y)
                            val ex = toBmpX(dPath.endPoint.x)
                            val ey = toBmpY(dPath.endPoint.y)
                            canvas.drawLine(sx, sy, ex, ey, paint)
                            val angle = atan2((ey - sy).toDouble(), (ex - sx).toDouble())
                            val arrowLen = (paint.strokeWidth * 3.5f).coerceIn(28f, 90f)
                            val arrowAngle = PI / 6.0
                            canvas.drawLine(ex, ey, ex - (arrowLen * cos(angle - arrowAngle)).toFloat(), ey - (arrowLen * sin(angle - arrowAngle)).toFloat(), paint)
                            canvas.drawLine(ex, ey, ex - (arrowLen * cos(angle + arrowAngle)).toFloat(), ey - (arrowLen * sin(angle + arrowAngle)).toFloat(), paint)
                        }
                        ShapeType.RECTANGLE -> canvas.drawRect(
                            min(toBmpX(dPath.startPoint.x), toBmpX(dPath.endPoint.x)),
                            min(toBmpY(dPath.startPoint.y), toBmpY(dPath.endPoint.y)),
                            kotlin.math.max(toBmpX(dPath.startPoint.x), toBmpX(dPath.endPoint.x)),
                            kotlin.math.max(toBmpY(dPath.startPoint.y), toBmpY(dPath.endPoint.y)),
                            paint
                        )
                        ShapeType.CIRCLE -> canvas.drawOval(
                            android.graphics.RectF(
                                min(toBmpX(dPath.startPoint.x), toBmpX(dPath.endPoint.x)),
                                min(toBmpY(dPath.startPoint.y), toBmpY(dPath.endPoint.y)),
                                kotlin.math.max(toBmpX(dPath.startPoint.x), toBmpX(dPath.endPoint.x)),
                                kotlin.math.max(toBmpY(dPath.startPoint.y), toBmpY(dPath.endPoint.y))
                            ),
                            paint
                        )
                    }
                }

                graphicsSnapshot.forEach { g ->
                    val gx = toBmpX(g.position.x)
                    val gy = toBmpY(g.position.y)
                    canvas.save()
                    canvas.rotate(g.rotation, gx, gy)
                    when (g) {
                        is TextGraphic -> {
                            val textPx = g.fontSize * g.scale * invScale * 2.1f
                            val tp = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                                color = g.textColor.toArgb()
                                textSize = textPx
                                isFakeBoldText = true
                            }
                            if (g.backgroundColor != Color.Transparent) {
                                val textW = tp.measureText(g.text)
                                val pad = textPx * 0.35f
                                val bgPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                                    color = g.backgroundColor.toArgb()
                                }
                                canvas.drawRoundRect(
                                    android.graphics.RectF(gx - pad, gy - textPx, gx + textW + pad, gy + pad * 0.8f),
                                    pad,
                                    pad,
                                    bgPaint
                                )
                            }
                            canvas.drawText(g.text, gx, gy, tp)
                        }
                        is EmojiGraphic -> {
                            val ep = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                                textSize = g.fontSize * g.scale * invScale * 1.8f
                            }
                            canvas.drawText(g.emoji, gx, gy, ep)
                        }
                        else -> {}
                    }
                    canvas.restore()
                }

                // Bake Watermark if present
                if (wmSnapshot.isNotBlank()) {
                    val wmSize = (min(bmpW, bmpH) * 0.042f).coerceIn(22f, 96f)
                    val wmPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.WHITE
                        alpha = 180
                        textSize = wmSize
                        isFakeBoldText = true
                        setShadowLayer(6f, 2f, 2f, android.graphics.Color.BLACK)
                    }
                    val wmWidth = wmPaint.measureText(wmSnapshot)
                    val pad = wmSize * 0.8f
                    canvas.drawText(wmSnapshot, (bmpW - wmWidth - pad).coerceAtLeast(pad), bmpH - pad, wmPaint)
                }

                val parentDir = targetSaveFile?.parentFile
                    ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                if (!parentDir.exists()) parentDir.mkdirs()

                val outName = when {
                    customFileName.isNotBlank() -> customFileName
                    saveAsNew -> {
                        val base = fileName.substringBeforeLast('.')
                        val ext = fileName.substringAfterLast('.', "jpg")
                        "${base}_edited.$ext"
                    }
                    else -> fileName
                }
                val outFile = File(parentDir, outName)
                val outExt = outFile.extension.lowercase()
                val compressFormat = when (outExt) {
                    "png" -> Bitmap.CompressFormat.PNG
                    "webp" -> Bitmap.CompressFormat.WEBP
                    else -> Bitmap.CompressFormat.JPEG
                }
                FileOutputStream(outFile).use { fos ->
                    baseFiltered.compress(compressFormat, qualityPercent.toInt().coerceIn(20, 100), fos)
                }

                withContext(Dispatchers.Main) {
                    showSaveDialog = false
                    Toast.makeText(context, "Saved ${outFile.name}", Toast.LENGTH_SHORT).show()
                    onSaveSuccess(outFile)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "Save error: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Rich Add Text Dialog (Text + Color Swatches + Font Size Slider + Background Pill Toggle)
    if (showAddTextDialog) {
        val textPalette = listOf(Color.White, Color.Black, Color(0xFFFDD835), Color(0xFFE53935), Color(0xFF38BDF8), Color(0xFF4ADE80), Color(0xFFEC407A))
        AlertDialog(
            onDismissRequest = { showAddTextDialog = false },
            title = { Text("Add Text Layer", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = textDialogInput,
                        onValueChange = { textDialogInput = it },
                        label = { Text("Text") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        textPalette.forEach { col ->
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(col)
                                    .border(
                                        width = if (textDialogColor == col) 2.5.dp else 1.dp,
                                        color = if (textDialogColor == col) MaterialTheme.colorScheme.primary else Color.Gray,
                                        shape = CircleShape
                                    )
                                    .clickable { textDialogColor = col }
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Size ${textDialogSize.roundToInt()}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(56.dp))
                        Slider(
                            value = textDialogSize,
                            onValueChange = { textDialogSize = it },
                            valueRange = 16f..64f,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Background Badge", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = textDialogHasPill, onCheckedChange = { textDialogHasPill = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (textDialogInput.isNotBlank()) {
                        pushUndoSnapshot()
                        val spawnX = (stageSize.width * 0.25f).coerceAtLeast(80f)
                        val spawnY = (stageSize.height * 0.4f).coerceAtLeast(120f)
                        graphicManager.addGraphic(
                            TextGraphic(
                                text = textDialogInput.trim(),
                                textColor = textDialogColor,
                                backgroundColor = if (textDialogHasPill) Color.Black.copy(alpha = 0.55f) else Color.Transparent,
                                fontSize = textDialogSize,
                                position = Offset(spawnX, spawnY)
                            )
                        )
                        textDialogInput = ""
                    }
                    showAddTextDialog = false
                }) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddTextDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showWatermarkDialog) {
        AlertDialog(
            onDismissRequest = { showWatermarkDialog = false },
            title = { Text("Watermark", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = watermarkInput,
                    onValueChange = { watermarkInput = it },
                    label = { Text("Watermark text (leave empty to remove)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    pushUndoSnapshot()
                    watermarkText = watermarkInput.trim()
                    showWatermarkDialog = false
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showWatermarkDialog = false }) { Text("Cancel") }
            }
        )
    }

    var showOcrDialog by remember { mutableStateOf(false) }
    var ocrExtractedText by remember { mutableStateOf("") }
    var isRunningOcr by remember { mutableStateOf(false) }

    fun triggerOcrExtraction() {
        if (isRunningOcr) return
        isRunningOcr = true
        Toast.makeText(context, "Scanning image for text (OCR)...", Toast.LENGTH_SHORT).show()
        scope.launch {
            val res = OcrTextExtractor.extractTextFromBitmap(filteredPreviewBitmap)
            isRunningOcr = false
            res.onSuccess { text ->
                if (text.isBlank()) {
                    Toast.makeText(context, "No text detected in image", Toast.LENGTH_SHORT).show()
                } else {
                    ocrExtractedText = text
                    showOcrDialog = true
                }
            }.onFailure { err ->
                Toast.makeText(context, "OCR error: ${err.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    if (showOcrDialog) {
        AlertDialog(
            onDismissRequest = { showOcrDialog = false },
            title = { Text("Extracted Text (OCR)", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = ocrExtractedText,
                    onValueChange = { ocrExtractedText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp, max = 300.dp),
                    label = { Text("Recognized Text") }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("OCR Text", ocrExtractedText))
                        Toast.makeText(context, "Copied OCR text to clipboard", Toast.LENGTH_SHORT).show()
                        showOcrDialog = false
                    }
                ) { Text("Copy Text") }
            },
            dismissButton = {
                TextButton(onClick = { showOcrDialog = false }) { Text("Close") }
            }
        )
    }

    if (showSaveDialog) {
        PhotoSaveDialog(
            originalFileName = fileName,
            onDismiss = { showSaveDialog = false },
            onConfirmSave = { saveAsNew, customName, quality ->
                renderAndSave(saveAsNew, customName, quality)
            }
        )
    }

    @Composable
    fun CanvasStage(modifier: Modifier = Modifier) {
        val allowZoomGestures = activeTab != PhotoToolTab.DRAW && activeTab != PhotoToolTab.CROP
        Box(
            modifier = modifier
                .background(Color(0xFF101216))
                .clipToBounds()
                .onSizeChanged { stageSize = it }
                .pointerInput(allowZoomGestures) {
                    if (!allowZoomGestures) return@pointerInput
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (canvasZoom * zoom).coerceIn(1f, 4.5f)
                        canvasZoom = nextScale
                        if (nextScale > 1.02f) {
                            val maxX = (size.width * (nextScale - 1f)) / 2f
                            val maxY = (size.height * (nextScale - 1f)) / 2f
                            canvasPan = Offset(
                                x = (canvasPan.x + pan.x).coerceIn(-maxX, maxX),
                                y = (canvasPan.y + pan.y).coerceIn(-maxY, maxY)
                            )
                        } else {
                            canvasPan = Offset.Zero
                        }
                    }
                }
                .pointerInput(allowZoomGestures) {
                    if (!allowZoomGestures) return@pointerInput
                    detectTapGestures(
                        onTap = { graphicManager.clearSelection() },
                        onDoubleTap = {
                            if (canvasZoom > 1.15f) {
                                canvasZoom = 1f
                                canvasPan = Offset.Zero
                            } else {
                                canvasZoom = 2.25f
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = canvasZoom,
                        scaleY = canvasZoom,
                        translationX = canvasPan.x,
                        translationY = canvasPan.y
                    ),
                contentAlignment = Alignment.Center
            ) {
                // Live rotation/flip preview while in Crop tab
                val previewRot = if (activeTab == PhotoToolTab.CROP && !compareOriginal) cropState.totalRotation else 0f
                val previewFlipX = if (activeTab == PhotoToolTab.CROP && !compareOriginal && cropState.isFlipHorizontal) -1f else 1f
                val previewFlipY = if (activeTab == PhotoToolTab.CROP && !compareOriginal && cropState.isFlipVertical) -1f else 1f

                Image(
                    bitmap = (if (compareOriginal) baseBitmap else filteredPreviewBitmap).asImageBitmap(),
                    contentDescription = fileName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            rotationZ = previewRot,
                            scaleX = previewFlipX,
                            scaleY = previewFlipY
                        )
                )

                if (!compareOriginal) {
                    DrawingView(
                        state = drawingState,
                        enabled = activeTab == PhotoToolTab.DRAW,
                        onStrokeCompleted = {
                            // Snapshot already captures post-stroke state cleanly; push pre-stroke on next edit or keep drawing history synced
                            undoStack.add(
                                captureCurrentSnapshot().copy(
                                    drawingPaths = drawingState.drawingPaths.dropLast(1)
                                )
                            )
                            if (undoStack.size > 20) undoStack.removeAt(0)
                            redoStack.clear()
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    if (activeTab == PhotoToolTab.CROP) {
                        CropOverlay(
                            cropState = cropState,
                            enabled = true,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    graphicManager.graphics.forEach { graphic ->
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .offset { IntOffset(graphic.position.x.roundToInt(), graphic.position.y.roundToInt()) }
                                .graphicsLayer(rotationZ = graphic.rotation)
                                .pointerInput(graphic.id) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        graphicManager.updateGraphicTranslation(
                                            graphic = graphic,
                                            dragDelta = dragAmount,
                                            canvasWidth = stageSize.width.toFloat().coerceAtLeast(400f),
                                            canvasHeight = stageSize.height.toFloat().coerceAtLeast(400f)
                                        )
                                    }
                                }
                                .clickable { graphicManager.selectGraphic(graphic.id) }
                        ) {
                            when (graphic) {
                                is TextGraphic -> {
                                    Surface(
                                        color = graphic.backgroundColor,
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = graphic.text,
                                            color = graphic.textColor,
                                            fontSize = (graphic.fontSize * graphic.scale).sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                                is EmojiGraphic -> {
                                    Text(
                                        text = graphic.emoji,
                                        fontSize = (graphic.fontSize * graphic.scale).sp,
                                        modifier = Modifier.padding(6.dp)
                                    )
                                }
                                else -> {}
                            }
                            if (graphic.isSelected) {
                                BoxHelperOverlay(
                                    graphic = graphic,
                                    onDelete = {
                                        pushUndoSnapshot()
                                        graphicManager.removeGraphic(graphic)
                                    },
                                    onRotateScale = { scaleDelta, rotDelta ->
                                        graphicManager.updateGraphicTransform(graphic, scaleDelta, rotDelta)
                                    },
                                    modifier = Modifier.matchParentSize()
                                )
                            }
                        }
                    }

                    SnappingGuidesOverlay(
                        isSnappingH = graphicManager.isSnappingCenterH,
                        isSnappingV = graphicManager.isSnappingCenterV,
                        modifier = Modifier.fillMaxSize()
                    )

                    if (watermarkText.isNotBlank()) {
                        Surface(
                            color = Color.Black.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(14.dp)
                        ) {
                            Text(
                                text = watermarkText,
                                color = Color.White.copy(alpha = 0.85f),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            if (compareOriginal) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.9f),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                ) {
                    Text(
                        text = "Original",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }

            if (canvasZoom > 1.05f) {
                FilledTonalButton(
                    onClick = {
                        canvasZoom = 1f
                        canvasPan = Offset.Zero
                    },
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .height(30.dp)
                ) {
                    Text("${(canvasZoom * 100).roundToInt()}% • Reset", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        val isDesktopLayout = maxWidth >= 760.dp
        val isFullScreen by SettingsManager.isFullScreenTabBarHidden

        Column(modifier = Modifier.fillMaxSize()) {
            // Strict Single 48.dp Command Bar
            SingleRowCommandBar(
                navigationContent = {
                    IconButton(
                        onClick = onMenuClick,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("photo_editor_menu_button")
                    ) {
                        Icon(
                            Icons.Default.Menu,
                            contentDescription = "Toggle Sidebar",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                },
                titleContent = {
                    Text(
                        text = fileName.ifBlank { "Photo Studio" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actionsContent = {
                    IconButton(
                        onClick = { performUndo() },
                        enabled = undoStack.isNotEmpty(),
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("photo_editor_undo_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { performRedo() },
                        enabled = redoStack.isNotEmpty(),
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("photo_editor_redo_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { applyQuickRotate90() },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("photo_editor_quick_rotate_button")
                    ) {
                        Icon(Icons.Default.RotateRight, contentDescription = "Rotate 90°", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { compareOriginal = !compareOriginal },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("photo_editor_compare_button")
                    ) {
                        Icon(
                            Icons.Default.Compare,
                            contentDescription = "Compare Original",
                            tint = if (compareOriginal) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                     IconButton(
                        onClick = { triggerOcrExtraction() },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("photo_editor_ocr_button")
                    ) {
                        Icon(
                            Icons.Default.DocumentScanner,
                            contentDescription = "Extract Text (OCR)",
                            tint = if (isRunningOcr) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    if (isDesktopLayout) {
                        IconButton(onClick = { resetAllEdits() }, modifier = Modifier.size(34.dp)) {
                            Icon(
                                Icons.Default.RestartAlt,
                                contentDescription = "Reset",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    FilledTonalButton(
                        onClick = { showSaveDialog = true },
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .height(32.dp)
                            .testTag("photo_editor_save_button")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Box {
                        IconButton(onClick = { showMoreMenu = true }, modifier = Modifier.size(34.dp)) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = "More Options",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Extract Text (OCR)") },
                                leadingIcon = { Icon(Icons.Default.DocumentScanner, contentDescription = null) },
                                onClick = { showMoreMenu = false; triggerOcrExtraction() }
                            )
                            targetSaveFile?.takeIf { it.exists() }?.let { localRef ->
                                DropdownMenuItem(
                                    text = { Text("Cast to OmniOS") },
                                    leadingIcon = { Icon(Icons.Default.Cast, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        OmniOSStateEngine.castFileFromHostExplorer(localRef)
                                        Toast.makeText(context, "Cast to OmniOS: ${localRef.name}", Toast.LENGTH_SHORT).show()
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Auto Enhance") },
                                leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
                                onClick = { showMoreMenu = false; applyAutoEnhance() }
                            )
                            DropdownMenuItem(
                                text = { Text("Reset All Edits") },
                                leadingIcon = { Icon(Icons.Default.RestartAlt, contentDescription = null) },
                                onClick = { showMoreMenu = false; resetAllEdits() }
                            )
                            DropdownMenuItem(
                                text = { Text(if (isFullScreen) "Show Tab Bar" else "Full Screen") },
                                leadingIcon = {
                                    Icon(
                                        if (isFullScreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    SettingsManager.toggleFullScreenTabBar()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Close Studio", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(Icons.Default.Close, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                },
                                onClick = { showMoreMenu = false; onExit() }
                            )
                        }
                    }
                }
            )

            // Main Body: 3-Pane Desktop Studio vs Compact Mobile Bottom Dock
            if (isDesktopLayout) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    PhotoStudioToolRail(
                        activeTab = activeTab,
                        onSelectTab = { activeTab = it }
                    )

                    TonalVerticalPaneDivider()

                    CanvasStage(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )

                    TonalVerticalPaneDivider()

                    PhotoStudioInspectorContent(
                        activeTab = activeTab,
                        isDesktopRail = true,
                        imageWidth = workingBitmap.width,
                        imageHeight = workingBitmap.height,
                        selectedPreset = selectedPreset,
                        onSelectPreset = { preset ->
                            pushUndoSnapshot()
                            selectedPreset = preset
                        },
                        colorAdjustments = colorAdjustments,
                        onAdjustmentsChange = { colorAdjustments = it },
                        onAutoEnhance = { applyAutoEnhance() },
                        cropState = cropState,
                        onApplyCrop = {
                            pushUndoSnapshot()
                            workingBitmap = CropTransformer.applyCropAndTransform(workingBitmap, cropState)
                            cropState.resetAll()
                            activeTab = PhotoToolTab.FILTER
                        },
                        onCancelCrop = {
                            cropState.resetAll()
                            activeTab = PhotoToolTab.FILTER
                        },
                        canvasBgColor = canvasBgColor,
                        onSelectCanvasBg = { canvasBgColor = it },
                        onApplyCanvasFrame = { aw, ah, pad, col -> applyCanvasFrame(aw, ah, pad, col) },
                        onResizeImage = { w, h -> applyCustomResize(w, h) },
                        onImportImageLayer = { showImportImagePicker = true },
                        onResetCanvas = { resetAllEdits() },
                        drawingState = drawingState,
                        onClearStrokes = {
                            pushUndoSnapshot()
                            drawingState.clear()
                        },
                        graphicManager = graphicManager,
                        watermarkText = watermarkText,
                        onOpenWatermarkDialog = {
                            watermarkInput = watermarkText
                            showWatermarkDialog = true
                        },
                        onAddTextClick = { showAddTextDialog = true },
                        onAddEmoji = { emoji ->
                            pushUndoSnapshot()
                            val spawnX = (stageSize.width * 0.35f).coerceAtLeast(90f)
                            val spawnY = (stageSize.height * 0.35f).coerceAtLeast(110f)
                            graphicManager.addGraphic(EmojiGraphic(emoji = emoji, position = Offset(spawnX, spawnY)))
                        },
                        onClearGraphics = {
                            pushUndoSnapshot()
                            graphicManager.clearAll()
                        },
                        onCommitHistorySnapshot = { pushUndoSnapshot() }
                    )
                }
            } else {
                CanvasStage(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        PhotoStudioInspectorContent(
                            activeTab = activeTab,
                            isDesktopRail = false,
                            imageWidth = workingBitmap.width,
                            imageHeight = workingBitmap.height,
                            selectedPreset = selectedPreset,
                            onSelectPreset = { preset ->
                                pushUndoSnapshot()
                                selectedPreset = preset
                            },
                            colorAdjustments = colorAdjustments,
                            onAdjustmentsChange = { colorAdjustments = it },
                            onAutoEnhance = { applyAutoEnhance() },
                            cropState = cropState,
                            onApplyCrop = {
                                pushUndoSnapshot()
                                workingBitmap = CropTransformer.applyCropAndTransform(workingBitmap, cropState)
                                cropState.resetAll()
                                activeTab = PhotoToolTab.FILTER
                            },
                            onCancelCrop = {
                                cropState.resetAll()
                                activeTab = PhotoToolTab.FILTER
                            },
                            canvasBgColor = canvasBgColor,
                            onSelectCanvasBg = { canvasBgColor = it },
                            onApplyCanvasFrame = { aw, ah, pad, col -> applyCanvasFrame(aw, ah, pad, col) },
                            onResizeImage = { w, h -> applyCustomResize(w, h) },
                            onImportImageLayer = { showImportImagePicker = true },
                            onResetCanvas = { resetAllEdits() },
                            drawingState = drawingState,
                            onClearStrokes = {
                                pushUndoSnapshot()
                                drawingState.clear()
                            },
                            graphicManager = graphicManager,
                            watermarkText = watermarkText,
                            onOpenWatermarkDialog = {
                                watermarkInput = watermarkText
                                showWatermarkDialog = true
                            },
                            onAddTextClick = { showAddTextDialog = true },
                            onAddEmoji = { emoji ->
                                pushUndoSnapshot()
                                val spawnX = (stageSize.width * 0.35f).coerceAtLeast(90f)
                                val spawnY = (stageSize.height * 0.35f).coerceAtLeast(110f)
                                graphicManager.addGraphic(EmojiGraphic(emoji = emoji, position = Offset(spawnX, spawnY)))
                            },
                            onClearGraphics = {
                                pushUndoSnapshot()
                                graphicManager.clearAll()
                            },
                            onCommitHistorySnapshot = { pushUndoSnapshot() }
                        )
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
                        )
                        PhotoStudioMobileToolBar(
                            activeTab = activeTab,
                            onSelectTab = { activeTab = it }
                        )
                    }
                }
            }

            // Quiet 26.dp Status Strip
            SlimStatusStrip(
                leftText = "${workingBitmap.width}×${workingBitmap.height} px • ${activeTab.label}",
                rightText = "${selectedPreset.displayName} • ${undoStack.size} undo"
            )
        }
    }
}
