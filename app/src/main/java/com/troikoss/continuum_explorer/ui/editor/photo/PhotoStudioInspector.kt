package com.troikoss.continuum_explorer.ui.editor.photo

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt

internal enum class PhotoToolTab(val label: String, val icon: ImageVector) {
    FILTER("Filters", Icons.Default.AutoFixHigh),
    ADJUST("Adjust", Icons.Default.Tune),
    CROP("Crop", Icons.Default.Crop),
    CANVAS("Canvas", Icons.Default.AspectRatio),
    DRAW("Draw", Icons.Default.Brush),
    TEXT("Text", Icons.Default.TextFields)
}

private enum class AdjustChannel(val label: String) {
    BRIGHTNESS("Bright"),
    CONTRAST("Contrast"),
    SATURATION("Saturate"),
    WARMTH("Warmth"),
    HUE("Hue"),
    VIGNETTE("Vignette")
}

/**
 * Left 72.dp Vertical Tonal Tool Rail for Desktop Photo Studio.
 */
@Composable
internal fun PhotoStudioToolRail(
    activeTab: PhotoToolTab,
    onSelectTab: (PhotoToolTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        modifier = modifier
            .width(72.dp)
            .fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 10.dp, horizontal = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PhotoToolTab.entries.forEach { tab ->
                val selected = activeTab == tab
                Surface(
                    onClick = { onSelectTab(tab) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("photo_rail_${tab.name.lowercase()}")
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Scrollable M3 Icon + Full-Label Bottom Tool Bar for Mobile Photo Studio (zero truncated labels).
 */
@Composable
internal fun PhotoStudioMobileToolBar(
    activeTab: PhotoToolTab,
    onSelectTab: (PhotoToolTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PhotoToolTab.entries.forEach { tab ->
            val selected = activeTab == tab
            Surface(
                onClick = { onSelectTab(tab) },
                shape = RoundedCornerShape(14.dp),
                color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .height(44.dp)
                    .testTag("photo_mobile_tab_${tab.name.lowercase()}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(tab.icon, contentDescription = tab.label, modifier = Modifier.size(18.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Borderless tonal selectable pill used inside the Photo Studio Inspector & mobile tool tray.
 */
@Composable
private fun TonalInspectorPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    leadingIcon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        modifier = modifier.height(34.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 11.dp)
        ) {
            if (leadingIcon != null) {
                Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(15.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Complete Photo Studio Properties Inspector for both Desktop (288.dp right rail) and Mobile (compact bottom tray).
 * Exposes every filter, color adjustment, crop/rotate/flip/straighten, resize/frame/layer, draw brush/shape/eraser,
 * and text/watermark/sticker/layer-transform control cleanly.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PhotoStudioInspectorContent(
    activeTab: PhotoToolTab,
    isDesktopRail: Boolean,
    imageWidth: Int,
    imageHeight: Int,
    selectedPreset: FilterPreset,
    onSelectPreset: (FilterPreset) -> Unit,
    colorAdjustments: ColorAdjustments,
    onAdjustmentsChange: (ColorAdjustments) -> Unit,
    onAutoEnhance: () -> Unit,
    cropState: CropTransformState,
    onApplyCrop: () -> Unit,
    onCancelCrop: () -> Unit,
    canvasBgColor: Color,
    onSelectCanvasBg: (Color) -> Unit,
    onApplyCanvasFrame: (Int, Int, Float, Color) -> Unit,
    onResizeImage: (Int, Int) -> Unit,
    onImportImageLayer: () -> Unit,
    onResetCanvas: () -> Unit,
    drawingState: DrawingState,
    onClearStrokes: () -> Unit,
    graphicManager: GraphicManager,
    watermarkText: String,
    onOpenWatermarkDialog: () -> Unit,
    onAddTextClick: () -> Unit,
    onAddEmoji: (String) -> Unit,
    onClearGraphics: () -> Unit,
    onCommitHistorySnapshot: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeAdjustChannel by remember { mutableStateOf(AdjustChannel.BRIGHTNESS) }
    var resizeWidthInput by remember(imageWidth) { mutableStateOf(imageWidth.toString()) }
    var resizeHeightInput by remember(imageHeight) { mutableStateOf(imageHeight.toString()) }
    var lockAspect by remember { mutableStateOf(true) }

    val containerModifier = if (isDesktopRail) {
        modifier
            .width(288.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .verticalScroll(rememberScrollState())
            .padding(14.dp)
    } else {
        modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
    }

    Column(
        modifier = containerModifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (isDesktopRail) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = activeTab.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = activeTab.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        when (activeTab) {
            PhotoToolTab.FILTER -> {
                if (isDesktopRail) {
                    FilledTonalButton(
                        onClick = onAutoEnhance,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("photo_auto_enhance_btn")
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Auto Enhance", style = MaterialTheme.typography.labelMedium)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        FilterPreset.entries.forEach { preset ->
                            TonalInspectorPill(
                                label = "${preset.icon} ${preset.displayName}",
                                selected = selectedPreset == preset,
                                onClick = { onSelectPreset(preset) }
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TonalInspectorPill(
                            label = "Auto",
                            selected = false,
                            leadingIcon = Icons.Default.AutoAwesome,
                            onClick = onAutoEnhance,
                            modifier = Modifier.testTag("photo_auto_enhance_btn")
                        )
                        FilterPreset.entries.forEach { preset ->
                            TonalInspectorPill(
                                label = "${preset.icon} ${preset.displayName}",
                                selected = selectedPreset == preset,
                                onClick = { onSelectPreset(preset) }
                            )
                        }
                    }
                }
            }

            PhotoToolTab.ADJUST -> {
                if (isDesktopRail) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onAutoEnhance,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Auto", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = { onAdjustmentsChange(ColorAdjustments()) },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Reset", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    AdjustSliderRow(
                        label = "Brightness",
                        value = colorAdjustments.brightness,
                        range = -80f..80f,
                        onValueChange = { onAdjustmentsChange(colorAdjustments.copy(brightness = it)) }
                    )
                    AdjustSliderRow(
                        label = "Contrast",
                        value = colorAdjustments.contrast,
                        range = 0.5f..1.8f,
                        onValueChange = { onAdjustmentsChange(colorAdjustments.copy(contrast = it)) }
                    )
                    AdjustSliderRow(
                        label = "Saturation",
                        value = colorAdjustments.saturation,
                        range = 0f..2.0f,
                        onValueChange = { onAdjustmentsChange(colorAdjustments.copy(saturation = it)) }
                    )
                    AdjustSliderRow(
                        label = "Warmth",
                        value = colorAdjustments.warmth,
                        range = -50f..50f,
                        onValueChange = { onAdjustmentsChange(colorAdjustments.copy(warmth = it)) }
                    )
                    AdjustSliderRow(
                        label = "Hue",
                        value = colorAdjustments.hueRotation,
                        range = -180f..180f,
                        onValueChange = { onAdjustmentsChange(colorAdjustments.copy(hueRotation = it)) }
                    )
                    AdjustSliderRow(
                        label = "Vignette",
                        value = colorAdjustments.vignetteIntensity,
                        range = 0f..1.0f,
                        onValueChange = { onAdjustmentsChange(colorAdjustments.copy(vignetteIntensity = it)) }
                    )
                } else {
                    // Mobile: Active channel precision slider + horizontally scrollable channel selector + Auto/Reset
                    val (curVal, range, formattedVal) = when (activeAdjustChannel) {
                        AdjustChannel.BRIGHTNESS -> Triple(colorAdjustments.brightness, -80f..80f, "${colorAdjustments.brightness.roundToInt()}")
                        AdjustChannel.CONTRAST -> Triple(colorAdjustments.contrast, 0.5f..1.8f, String.format(Locale.US, "%.2f", colorAdjustments.contrast))
                        AdjustChannel.SATURATION -> Triple(colorAdjustments.saturation, 0f..2.0f, String.format(Locale.US, "%.2f", colorAdjustments.saturation))
                        AdjustChannel.WARMTH -> Triple(colorAdjustments.warmth, -50f..50f, "${colorAdjustments.warmth.roundToInt()}")
                        AdjustChannel.HUE -> Triple(colorAdjustments.hueRotation, -180f..180f, "${colorAdjustments.hueRotation.roundToInt()}°")
                        AdjustChannel.VIGNETTE -> Triple(colorAdjustments.vignetteIntensity, 0f..1.0f, "${(colorAdjustments.vignetteIntensity * 100).roundToInt()}%")
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = activeAdjustChannel.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.width(56.dp)
                        )
                        Slider(
                            value = curVal,
                            onValueChange = { v ->
                                val next = when (activeAdjustChannel) {
                                    AdjustChannel.BRIGHTNESS -> colorAdjustments.copy(brightness = v)
                                    AdjustChannel.CONTRAST -> colorAdjustments.copy(contrast = v)
                                    AdjustChannel.SATURATION -> colorAdjustments.copy(saturation = v)
                                    AdjustChannel.WARMTH -> colorAdjustments.copy(warmth = v)
                                    AdjustChannel.HUE -> colorAdjustments.copy(hueRotation = v)
                                    AdjustChannel.VIGNETTE -> colorAdjustments.copy(vignetteIntensity = v)
                                }
                                onAdjustmentsChange(next)
                            },
                            valueRange = range,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = formattedVal,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.width(40.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TonalInspectorPill("Auto", false, onAutoEnhance, leadingIcon = Icons.Default.AutoAwesome)
                        AdjustChannel.entries.forEach { ch ->
                            TonalInspectorPill(
                                label = ch.label,
                                selected = activeAdjustChannel == ch,
                                onClick = { activeAdjustChannel = ch }
                            )
                        }
                        TonalInspectorPill("Reset", false, { onAdjustmentsChange(ColorAdjustments()) }, leadingIcon = Icons.Default.RestartAlt)
                    }
                }
            }

            PhotoToolTab.CROP -> {
                // Fine Straighten Slider + Quick Transform Row (Rotate Left, Rotate Right, Flip H, Flip V, Reset)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Angle",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = cropState.fineAngleRotation,
                        onValueChange = { cropState.fineAngleRotation = it },
                        valueRange = -45f..45f,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        onClick = { cropState.fineAngleRotation = 0f },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = "${cropState.fineAngleRotation.roundToInt()}°",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                if (isDesktopRail) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TonalInspectorPill("Rot -90°", false, { cropState.rotate90CounterClockwise() }, leadingIcon = Icons.Default.RotateLeft, modifier = Modifier.testTag("photo_rotate_left_btn"))
                        TonalInspectorPill("Rot +90°", false, { cropState.rotate90Clockwise() }, leadingIcon = Icons.Default.RotateRight, modifier = Modifier.testTag("photo_rotate_right_btn"))
                        TonalInspectorPill("Flip H", cropState.isFlipHorizontal, { cropState.isFlipHorizontal = !cropState.isFlipHorizontal }, leadingIcon = Icons.Default.Flip, modifier = Modifier.testTag("photo_flip_h_btn"))
                        TonalInspectorPill("Flip V", cropState.isFlipVertical, { cropState.isFlipVertical = !cropState.isFlipVertical }, leadingIcon = Icons.Default.SwapVert, modifier = Modifier.testTag("photo_flip_v_btn"))
                        TonalInspectorPill("Reset", false, { cropState.resetAll() }, leadingIcon = Icons.Default.RestartAlt)
                    }
                    Text("Aspect Ratio", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CropAspectRatio.entries.forEach { ratio ->
                            TonalInspectorPill(
                                label = ratio.label,
                                selected = cropState.selectedAspectRatio == ratio,
                                onClick = { cropState.applyAspectRatio(ratio) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onCancelCrop,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text("Cancel") }
                        Button(
                            onClick = onApplyCrop,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("photo_apply_crop_btn")
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Apply")
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TonalInspectorPill("-90°", false, { cropState.rotate90CounterClockwise() }, leadingIcon = Icons.Default.RotateLeft, modifier = Modifier.testTag("photo_rotate_left_btn"))
                        TonalInspectorPill("+90°", false, { cropState.rotate90Clockwise() }, leadingIcon = Icons.Default.RotateRight, modifier = Modifier.testTag("photo_rotate_right_btn"))
                        TonalInspectorPill("Flip H", cropState.isFlipHorizontal, { cropState.isFlipHorizontal = !cropState.isFlipHorizontal }, leadingIcon = Icons.Default.Flip, modifier = Modifier.testTag("photo_flip_h_btn"))
                        TonalInspectorPill("Flip V", cropState.isFlipVertical, { cropState.isFlipVertical = !cropState.isFlipVertical }, leadingIcon = Icons.Default.SwapVert, modifier = Modifier.testTag("photo_flip_v_btn"))
                        CropAspectRatio.entries.forEach { ratio ->
                            TonalInspectorPill(
                                label = ratio.label,
                                selected = cropState.selectedAspectRatio == ratio,
                                onClick = { cropState.applyAspectRatio(ratio) }
                            )
                        }
                        TonalInspectorPill("Reset", false, { cropState.resetAll() }, leadingIcon = Icons.Default.RestartAlt)
                        Button(
                            onClick = onApplyCrop,
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(34.dp)
                                .testTag("photo_apply_crop_btn")
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Apply", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            PhotoToolTab.CANVAS -> {
                val bgChoices = listOf(
                    Color.White to "White",
                    Color(0xFF181A20) to "Dark",
                    Color.Black to "Black",
                    Color(0xFFF5F0E6) to "Cream",
                    Color(0xFF1E293B) to "Slate"
                )
                val frameRatios = listOf(
                    Triple("+Matte", 0, 0),
                    Triple("1:1", 1, 1),
                    Triple("4:5", 4, 5),
                    Triple("3:4", 3, 4),
                    Triple("16:9", 16, 9),
                    Triple("9:16", 9, 16)
                )

                fun onWidthEdit(raw: String) {
                    val digits = raw.filter { it.isDigit() }
                    resizeWidthInput = digits
                    if (lockAspect && imageWidth > 0 && imageHeight > 0) {
                        digits.toIntOrNull()?.let { w ->
                            if (w > 0) {
                                val ratio = imageHeight.toFloat() / imageWidth.toFloat()
                                resizeHeightInput = (w * ratio).roundToInt().coerceIn(32, 4096).toString()
                            }
                        }
                    }
                }

                fun onHeightEdit(raw: String) {
                    val digits = raw.filter { it.isDigit() }
                    resizeHeightInput = digits
                    if (lockAspect && imageWidth > 0 && imageHeight > 0) {
                        digits.toIntOrNull()?.let { h ->
                            if (h > 0) {
                                val ratio = imageWidth.toFloat() / imageHeight.toFloat()
                                resizeWidthInput = (h * ratio).roundToInt().coerceIn(32, 4096).toString()
                            }
                        }
                    }
                }

                if (isDesktopRail) {
                    Text("Backdrop", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        bgChoices.forEach { (bgCol, label) ->
                            TonalInspectorPill(label, canvasBgColor == bgCol, { onSelectCanvasBg(bgCol) })
                        }
                    }
                    Text("Frame Ratio", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        frameRatios.forEach { (label, aw, ah) ->
                            val pad = if (aw == 0) 0.14f else 0.08f
                            TonalInspectorPill(label, false, { onApplyCanvasFrame(aw, ah, pad, canvasBgColor) })
                        }
                    }
                    Text("Resize (px)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = resizeWidthInput,
                            onValueChange = ::onWidthEdit,
                            label = { Text("W", fontSize = 10.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { lockAspect = !lockAspect },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                if (lockAspect) Icons.Default.Link else Icons.Default.LinkOff,
                                contentDescription = "Lock Aspect Ratio",
                                tint = if (lockAspect) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        OutlinedTextField(
                            value = resizeHeightInput,
                            onValueChange = ::onHeightEdit,
                            label = { Text("H", fontSize = 10.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            val w = resizeWidthInput.toIntOrNull()?.coerceIn(32, 4096) ?: imageWidth
                            val h = resizeHeightInput.toIntOrNull()?.coerceIn(32, 4096) ?: imageHeight
                            onResizeImage(w, h)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("photo_apply_resize_btn")
                    ) {
                        Icon(Icons.Default.PhotoSizeSelectLarge, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Apply Resize")
                    }
                    FilledTonalButton(
                        onClick = onImportImageLayer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Image Layer")
                    }
                    OutlinedButton(
                        onClick = onResetCanvas,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reset Canvas")
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = resizeWidthInput,
                            onValueChange = ::onWidthEdit,
                            label = { Text("W", fontSize = 10.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { lockAspect = !lockAspect }, modifier = Modifier.size(30.dp)) {
                            Icon(
                                if (lockAspect) Icons.Default.Link else Icons.Default.LinkOff,
                                contentDescription = "Lock Aspect",
                                tint = if (lockAspect) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        OutlinedTextField(
                            value = resizeHeightInput,
                            onValueChange = ::onHeightEdit,
                            label = { Text("H", fontSize = 10.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = {
                                val w = resizeWidthInput.toIntOrNull()?.coerceIn(32, 4096) ?: imageWidth
                                val h = resizeHeightInput.toIntOrNull()?.coerceIn(32, 4096) ?: imageHeight
                                onResizeImage(w, h)
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier
                                .height(36.dp)
                                .testTag("photo_apply_resize_btn")
                        ) { Text("Resize", style = MaterialTheme.typography.labelSmall) }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        bgChoices.forEach { (bgCol, label) ->
                            TonalInspectorPill(label, canvasBgColor == bgCol, { onSelectCanvasBg(bgCol) })
                        }
                        frameRatios.forEach { (label, aw, ah) ->
                            val pad = if (aw == 0) 0.14f else 0.08f
                            TonalInspectorPill(label, false, { onApplyCanvasFrame(aw, ah, pad, canvasBgColor) })
                        }
                        TonalInspectorPill("Layer", false, onImportImageLayer, leadingIcon = Icons.Default.AddPhotoAlternate)
                        TonalInspectorPill("Reset", false, onResetCanvas, leadingIcon = Icons.Default.RestartAlt)
                    }
                }
            }

            PhotoToolTab.DRAW -> {
                val palette = listOf(
                    Color(0xFFE53935),
                    Color(0xFFFF7043),
                    Color(0xFFFDD835),
                    Color(0xFF43A047),
                    Color(0xFF00ACC1),
                    Color(0xFF1E88E5),
                    Color(0xFF8E24AA),
                    Color(0xFFEC407A),
                    Color.White,
                    Color.Black
                )
                if (isDesktopRail) {
                    Text("Brush Mode", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        BrushType.entries.forEach { brush ->
                            TonalInspectorPill(
                                label = "${brush.iconEmoji} ${brush.label}",
                                selected = drawingState.brushType == brush,
                                onClick = { drawingState.brushType = brush },
                                modifier = Modifier.testTag("photo_brush_${brush.name.lowercase()}")
                            )
                        }
                    }
                    Text("Shape", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ShapeType.entries.forEach { shape ->
                            TonalInspectorPill(
                                label = shape.label,
                                selected = drawingState.shapeType == shape,
                                onClick = { drawingState.shapeType = shape }
                            )
                        }
                    }
                    Text("Color", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        palette.forEach { col ->
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(col)
                                    .border(
                                        width = if (drawingState.strokeColor == col) 2.5.dp else 1.dp,
                                        color = if (drawingState.strokeColor == col) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                        shape = CircleShape
                                    )
                                    .clickable { drawingState.strokeColor = col }
                            )
                        }
                    }
                    AdjustSliderRow(
                        label = "Stroke Size",
                        value = drawingState.strokeWidth,
                        range = 2f..48f,
                        onValueChange = { drawingState.strokeWidth = it }
                    )
                    OutlinedButton(
                        onClick = onClearStrokes,
                        enabled = drawingState.drawingPaths.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("photo_clear_strokes_btn")
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear Strokes (${drawingState.drawingPaths.size})")
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Size", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(30.dp))
                        Slider(
                            value = drawingState.strokeWidth,
                            onValueChange = { drawingState.strokeWidth = it },
                            valueRange = 2f..48f,
                            modifier = Modifier.weight(1f)
                        )
                        Text("${drawingState.strokeWidth.roundToInt()}px", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                        if (drawingState.drawingPaths.isNotEmpty()) {
                            IconButton(
                                onClick = onClearStrokes,
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("photo_clear_strokes_btn")
                            ) {
                                Icon(Icons.Default.DeleteSweep, contentDescription = "Clear Strokes", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BrushType.entries.forEach { brush ->
                            TonalInspectorPill(
                                label = brush.label,
                                selected = drawingState.brushType == brush,
                                onClick = { drawingState.brushType = brush },
                                modifier = Modifier.testTag("photo_brush_${brush.name.lowercase()}")
                            )
                        }
                        ShapeType.entries.forEach { shape ->
                            TonalInspectorPill(shape.label, drawingState.shapeType == shape, { drawingState.shapeType = shape })
                        }
                        palette.forEach { col ->
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(col)
                                    .border(
                                        width = if (drawingState.strokeColor == col) 2.5.dp else 1.dp,
                                        color = if (drawingState.strokeColor == col) MaterialTheme.colorScheme.primary else Color.Gray,
                                        shape = CircleShape
                                    )
                                    .clickable { drawingState.strokeColor = col }
                            )
                        }
                    }
                }
            }

            PhotoToolTab.TEXT -> {
                val emojis = listOf("⭐", "🔥", "✅", "❤️", "📌", "🎯", "✨", "💡", "⚡", "🎉", "🚀", "🏷️")
                val selectedLayer = graphicManager.selectedGraphic

                if (isDesktopRail) {
                    Button(
                        onClick = onAddTextClick,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("photo_add_text_btn")
                    ) {
                        Icon(Icons.Default.TextFields, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Text Layer")
                    }
                    FilledTonalButton(
                        onClick = onOpenWatermarkDialog,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("photo_watermark_btn")
                    ) {
                        Icon(Icons.Default.BrandingWatermark, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (watermarkText.isNotBlank()) "Watermark: ${watermarkText.take(12)}" else "Watermark")
                    }

                    if (selectedLayer != null) {
                        Text("Selected Layer", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            TonalInspectorPill("Scale -", false, {
                                graphicManager.updateGraphicTransform(selectedLayer, 0.85f, 0f)
                                onCommitHistorySnapshot()
                            }, leadingIcon = Icons.Default.ZoomOut)
                            TonalInspectorPill("Scale +", false, {
                                graphicManager.updateGraphicTransform(selectedLayer, 1.18f, 0f)
                                onCommitHistorySnapshot()
                            }, leadingIcon = Icons.Default.ZoomIn)
                            TonalInspectorPill("Rot +15°", false, {
                                graphicManager.updateGraphicTransform(selectedLayer, 1f, 15f)
                                onCommitHistorySnapshot()
                            }, leadingIcon = Icons.Default.RotateRight)
                            TonalInspectorPill("Front", false, { graphicManager.bringToFront(selectedLayer.id) })
                            TonalInspectorPill("Back", false, { graphicManager.sendToBack(selectedLayer.id) })
                            TonalInspectorPill("Delete", false, {
                                graphicManager.removeSelected()
                                onCommitHistorySnapshot()
                            }, leadingIcon = Icons.Default.Delete)
                        }
                    }

                    Text("Stickers", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        emojis.forEach { emoji ->
                            TonalInspectorPill(emoji, false, { onAddEmoji(emoji) })
                        }
                    }

                    if (graphicManager.graphics.isNotEmpty()) {
                        OutlinedButton(
                            onClick = onClearGraphics,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Clear Layers (${graphicManager.graphics.size})")
                        }
                    }
                } else {
                    if (selectedLayer != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TonalInspectorPill("Size -", false, {
                                graphicManager.updateGraphicTransform(selectedLayer, 0.85f, 0f)
                                onCommitHistorySnapshot()
                            }, leadingIcon = Icons.Default.ZoomOut)
                            TonalInspectorPill("Size +", false, {
                                graphicManager.updateGraphicTransform(selectedLayer, 1.18f, 0f)
                                onCommitHistorySnapshot()
                            }, leadingIcon = Icons.Default.ZoomIn)
                            TonalInspectorPill("+15°", false, {
                                graphicManager.updateGraphicTransform(selectedLayer, 1f, 15f)
                                onCommitHistorySnapshot()
                            }, leadingIcon = Icons.Default.RotateRight)
                            TonalInspectorPill("Front", false, { graphicManager.bringToFront(selectedLayer.id) })
                            TonalInspectorPill("Delete", false, {
                                graphicManager.removeSelected()
                                onCommitHistorySnapshot()
                            }, leadingIcon = Icons.Default.Delete)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onAddTextClick,
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(34.dp)
                                .testTag("photo_add_text_btn")
                        ) {
                            Icon(Icons.Default.TextFields, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Text", style = MaterialTheme.typography.labelSmall)
                        }
                        TonalInspectorPill(
                            label = if (watermarkText.isNotBlank()) "WM ✓" else "Watermark",
                            selected = watermarkText.isNotBlank(),
                            leadingIcon = Icons.Default.BrandingWatermark,
                            onClick = onOpenWatermarkDialog,
                            modifier = Modifier.testTag("photo_watermark_btn")
                        )
                        emojis.forEach { emoji ->
                            TonalInspectorPill(emoji, false, { onAddEmoji(emoji) })
                        }
                        if (graphicManager.graphics.isNotEmpty()) {
                            TonalInspectorPill("Clear", false, onClearGraphics, leadingIcon = Icons.Default.DeleteSweep)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdjustSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = String.format(Locale.US, "%.1f", value),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
