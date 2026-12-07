package com.troikoss.continuum_explorer.ui.components.hosting

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class MinimalKeySpec(
    val label: String,
    val shiftLabel: String = label,
    val weight: Float = 1f,
    val specialKey: String? = null,
    val isAccent: Boolean = false
)

/**
 * Minimalist Material 3 tactile keyboard deck designed to pair seamlessly beneath
 * the trackpad in Keyboard+Touchpad mode or fill the deck on wide displays.
 */
@Composable
internal fun OmniOSMinimalKeyboardDeck(
    compact: Boolean = false,
    onSummonIme: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    var isShiftActive by remember { mutableStateOf(false) }
    var isCapsLocked by remember { mutableStateOf(false) }
    var isCtrlActive by remember { mutableStateOf(false) }
    var isAltActive by remember { mutableStateOf(false) }

    val effectiveUpper = isShiftActive xor isCapsLocked

    val rowFn = remember {
        listOf(
            MinimalKeySpec("Esc", weight = 1.1f, specialKey = "ESCAPE"),
            MinimalKeySpec("Tab", weight = 1.0f, specialKey = "TAB"),
            MinimalKeySpec("Ctrl+C", weight = 1.25f, specialKey = "SHORTCUT_COPY"),
            MinimalKeySpec("Ctrl+V", weight = 1.25f, specialKey = "SHORTCUT_PASTE"),
            MinimalKeySpec("Ctrl+Z", weight = 1.25f, specialKey = "SHORTCUT_UNDO"),
            MinimalKeySpec("Alt+Tab", weight = 1.3f, specialKey = "SHORTCUT_ALTTAB"),
            MinimalKeySpec("IME", weight = 1.15f, specialKey = "IME_SUMMON", isAccent = true),
            MinimalKeySpec("Del", weight = 1.0f, specialKey = "DELETE")
        )
    }

    val row1 = remember {
        listOf(
            MinimalKeySpec("1", "!"),
            MinimalKeySpec("2", "@"),
            MinimalKeySpec("3", "#"),
            MinimalKeySpec("4", "$"),
            MinimalKeySpec("5", "%"),
            MinimalKeySpec("6", "^"),
            MinimalKeySpec("7", "&"),
            MinimalKeySpec("8", "*"),
            MinimalKeySpec("9", "("),
            MinimalKeySpec("0", ")"),
            MinimalKeySpec("-", "_"),
            MinimalKeySpec("⌫", weight = 1.5f, specialKey = "BACKSPACE")
        )
    }

    val row2 = remember {
        listOf(
            MinimalKeySpec("q", "Q"),
            MinimalKeySpec("w", "W"),
            MinimalKeySpec("e", "E"),
            MinimalKeySpec("r", "R"),
            MinimalKeySpec("t", "T"),
            MinimalKeySpec("y", "Y"),
            MinimalKeySpec("u", "U"),
            MinimalKeySpec("i", "I"),
            MinimalKeySpec("o", "O"),
            MinimalKeySpec("p", "P"),
            MinimalKeySpec("/", "?")
        )
    }

    val row3 = remember {
        listOf(
            MinimalKeySpec("Caps", weight = 1.35f, specialKey = "CAPS"),
            MinimalKeySpec("a", "A"),
            MinimalKeySpec("s", "S"),
            MinimalKeySpec("d", "D"),
            MinimalKeySpec("f", "F"),
            MinimalKeySpec("g", "G"),
            MinimalKeySpec("h", "H"),
            MinimalKeySpec("j", "J"),
            MinimalKeySpec("k", "K"),
            MinimalKeySpec("l", "L"),
            MinimalKeySpec("↵", weight = 1.55f, specialKey = "ENTER", isAccent = true)
        )
    }

    val row4 = remember {
        listOf(
            MinimalKeySpec("⇧", weight = 1.45f, specialKey = "SHIFT"),
            MinimalKeySpec("z", "Z"),
            MinimalKeySpec("x", "X"),
            MinimalKeySpec("c", "C"),
            MinimalKeySpec("v", "V"),
            MinimalKeySpec("b", "B"),
            MinimalKeySpec("n", "N"),
            MinimalKeySpec("m", "M"),
            MinimalKeySpec(",", "<"),
            MinimalKeySpec(".", ">"),
            MinimalKeySpec("▲", weight = 1.15f, specialKey = "UP")
        )
    }

    val row5 = remember {
        listOf(
            MinimalKeySpec("Ctrl", weight = 1.25f, specialKey = "CTRL"),
            MinimalKeySpec("OS", weight = 1.1f, specialKey = "DEX_LAUNCHER"),
            MinimalKeySpec("Alt", weight = 1.15f, specialKey = "ALT"),
            MinimalKeySpec("Space", weight = 4.1f, specialKey = "SPACE"),
            MinimalKeySpec("◄", weight = 1.1f, specialKey = "LEFT"),
            MinimalKeySpec("▼", weight = 1.1f, specialKey = "DOWN"),
            MinimalKeySpec("►", weight = 1.1f, specialKey = "RIGHT")
        )
    }

    fun onKeyPressed(spec: MinimalKeySpec) {
        haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
        when (spec.specialKey) {
            "SHIFT" -> { isShiftActive = !isShiftActive; return }
            "CAPS" -> { isCapsLocked = !isCapsLocked; return }
            "CTRL" -> { isCtrlActive = !isCtrlActive; return }
            "ALT" -> { isAltActive = !isAltActive; return }
            "IME_SUMMON" -> { onSummonIme(); return }
            "SHORTCUT_COPY" -> {
                ensureRemoteBootAndSendInput("type" to "key", "text" to "c", "key" to "", "ctrl" to true)
                return
            }
            "SHORTCUT_PASTE" -> {
                ensureRemoteBootAndSendInput("type" to "key", "text" to "v", "key" to "", "ctrl" to true)
                return
            }
            "SHORTCUT_UNDO" -> {
                ensureRemoteBootAndSendInput("type" to "key", "text" to "z", "key" to "", "ctrl" to true)
                return
            }
            "SHORTCUT_ALTTAB" -> {
                ensureRemoteBootAndSendInput("type" to "key", "text" to "", "key" to "TAB", "alt" to true)
                return
            }
            "DEX_LAUNCHER" -> {
                ensureRemoteBootAndSendInput("type" to "key", "text" to "", "key" to "META")
                return
            }
            "SPACE" -> {
                ensureRemoteBootAndSendInput(
                    "type" to "key",
                    "text" to " ",
                    "key" to "",
                    "ctrl" to isCtrlActive,
                    "alt" to isAltActive,
                    "shift" to isShiftActive
                )
                isCtrlActive = false; isAltActive = false; isShiftActive = false
            }
            "UP", "DOWN", "LEFT", "RIGHT" -> {
                if (isCtrlActive || isAltActive || isShiftActive) {
                    ensureRemoteBootAndSendInput(
                        "type" to "key",
                        "text" to "",
                        "key" to spec.specialKey,
                        "ctrl" to isCtrlActive,
                        "alt" to isAltActive,
                        "shift" to isShiftActive
                    )
                    isCtrlActive = false; isAltActive = false; isShiftActive = false
                } else {
                    ensureRemoteBootAndSendInput("type" to "dpad", "key" to spec.specialKey)
                }
            }
            "BACKSPACE", "ENTER", "ESCAPE", "TAB", "DELETE" -> {
                ensureRemoteBootAndSendInput(
                    "type" to "key",
                    "text" to "",
                    "key" to spec.specialKey,
                    "ctrl" to isCtrlActive,
                    "alt" to isAltActive,
                    "shift" to isShiftActive
                )
                isCtrlActive = false; isAltActive = false; isShiftActive = false
            }
            else -> {
                val outText = if (spec.label.length == 1 && spec.label[0].isLetter()) {
                    if (effectiveUpper) spec.shiftLabel else spec.label
                } else {
                    if (isShiftActive) spec.shiftLabel else spec.label
                }
                ensureRemoteBootAndSendInput(
                    "type" to "key",
                    "text" to outText,
                    "key" to "",
                    "ctrl" to isCtrlActive,
                    "alt" to isAltActive,
                    "shift" to isShiftActive
                )
                isShiftActive = false; isCtrlActive = false; isAltActive = false
            }
        }
    }

    val gap = if (compact) 4.dp else 5.dp

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.65f)),
        modifier = modifier.testTag("keyboard_deck_surface")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            val allRows = listOf(rowFn, row1, row2, row3, row4, row5)
            for ((rowIdx, rowSpecs) in allRows.withIndex()) {
                Row(
                    modifier = Modifier
                        .weight(if (rowIdx == 0) 0.78f else 1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    for (spec in rowSpecs) {
                        val isModifierActive = (spec.specialKey == "SHIFT" && isShiftActive) ||
                            (spec.specialKey == "CAPS" && isCapsLocked) ||
                            (spec.specialKey == "CTRL" && isCtrlActive) ||
                            (spec.specialKey == "ALT" && isAltActive)

                        val displayLabel = when {
                            spec.specialKey != null -> spec.label
                            spec.label.length == 1 && spec.label[0].isLetter() -> {
                                if (effectiveUpper) spec.shiftLabel else spec.label
                            }
                            else -> if (isShiftActive) spec.shiftLabel else spec.label
                        }

                        val keyBg = when {
                            isModifierActive -> colors.primary
                            spec.isAccent -> colors.primaryContainer
                            spec.specialKey != null -> colors.surfaceContainerHighest
                            else -> colors.surfaceContainerHigh
                        }

                        val keyFg = when {
                            isModifierActive -> colors.onPrimary
                            spec.isAccent -> colors.onPrimaryContainer
                            spec.specialKey != null -> colors.onSurfaceVariant
                            else -> colors.onSurface
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = keyBg,
                            tonalElevation = if (spec.specialKey == null) 1.dp else 0.dp,
                            modifier = Modifier
                                .weight(spec.weight)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onKeyPressed(spec) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = displayLabel,
                                    color = keyFg,
                                    fontSize = when {
                                        rowIdx == 0 -> if (compact) 9.5.sp else 10.sp
                                        displayLabel.length > 2 -> if (compact) 10.sp else 11.sp
                                        else -> if (compact) 13.sp else 14.sp
                                    },
                                    fontFamily = if (rowIdx == 0) FontFamily.SansSerif else FontFamily.Default,
                                    fontWeight = if (spec.specialKey != null) FontWeight.SemiBold else FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    softWrap = false,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
