package com.troikoss.continuum_explorer.ui.theme

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.troikoss.continuum_explorer.managers.ColorPaletteSource
import com.troikoss.continuum_explorer.managers.SettingsManager
import com.troikoss.continuum_explorer.managers.ThemeMode

val LocalUiScale = compositionLocalOf { 1.0f }

fun Dp.scaled(scale: Float): Dp = (this.value * scale).dp

@Immutable
data class SemanticColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val info: Color,
    val onInfo: Color,
    val infoContainer: Color,
    val onInfoContainer: Color
)

val DarkSemanticColors = SemanticColors(
    success = Color(0xFF34D399),
    onSuccess = Color(0xFF003824),
    successContainer = Color(0xFF064E3B),
    onSuccessContainer = Color(0xFFA7F3D0),
    warning = Color(0xFFFBBF24),
    onWarning = Color(0xFF422006),
    warningContainer = Color(0xFF78350F),
    onWarningContainer = Color(0xFFFDE68A),
    info = Color(0xFF38BDF8),
    onInfo = Color(0xFF003549),
    infoContainer = Color(0xFF0C4A6E),
    onInfoContainer = Color(0xFFBAE6FD)
)

val LightSemanticColors = SemanticColors(
    success = Color(0xFF059669),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFD1FAE5),
    onSuccessContainer = Color(0xFF064E3B),
    warning = Color(0xFFD97706),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFEF3C7),
    onWarningContainer = Color(0xFF78350F),
    info = Color(0xFF0284C7),
    onInfo = Color(0xFFFFFFFF),
    infoContainer = Color(0xFFE0F2FE),
    onInfoContainer = Color(0xFF0C4A6E)
)

val LocalSemanticColors = compositionLocalOf { DarkSemanticColors }

private val MaterialUiDarkColorScheme = darkColorScheme(
    primary = MuiPrimaryDark,
    onPrimary = MuiOnPrimaryDark,
    primaryContainer = MuiPrimaryContainerDark,
    onPrimaryContainer = MuiOnPrimaryContainerDark,
    secondary = MuiSecondaryDark,
    secondaryContainer = MuiSecondaryContainerDark,
    tertiary = MuiTertiaryDark,
    background = MuiBackgroundDark,
    surface = MuiSurfaceDark,
    surfaceContainerLow = MuiSurfaceContainerLowDark,
    surfaceContainer = MuiSurfaceContainerDark,
    surfaceContainerHigh = MuiSurfaceContainerHighDark,
    outline = MuiOutlineDark,
    outlineVariant = MuiOutlineVariantDark
)

private val MaterialUiLightColorScheme = lightColorScheme(
    primary = MuiPrimaryLight,
    onPrimary = MuiOnPrimaryLight,
    primaryContainer = MuiPrimaryContainerLight,
    onPrimaryContainer = MuiOnPrimaryContainerLight,
    secondary = MuiSecondaryLight,
    secondaryContainer = MuiSecondaryContainerLight,
    tertiary = MuiTertiaryLight,
    background = MuiBackgroundLight,
    surface = MuiSurfaceLight,
    surfaceContainerLow = MuiSurfaceContainerLowLight,
    surfaceContainer = MuiSurfaceContainerLight,
    surfaceContainerHigh = MuiSurfaceContainerHighLight,
    outline = MuiOutlineLight,
    outlineVariant = MuiOutlineVariantLight
)

private val SageDarkColorScheme = MaterialUiDarkColorScheme.copy(
    primary = Color(0xFF6EE7B7),
    onPrimary = Color(0xFF003824),
    primaryContainer = Color(0xFF065F46),
    onPrimaryContainer = Color(0xFFD1FAE5),
    secondary = Color(0xFFA7F3D0),
    secondaryContainer = Color(0xFF1F382E),
    tertiary = Color(0xFF67E8F9)
)

private val SageLightColorScheme = MaterialUiLightColorScheme.copy(
    primary = Color(0xFF047857),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD1FAE5),
    onPrimaryContainer = Color(0xFF064E3B),
    secondary = Color(0xFF2D6A4F),
    secondaryContainer = Color(0xFFD8F3DC),
    tertiary = Color(0xFF0E7490)
)

private val TerracottaDarkColorScheme = MaterialUiDarkColorScheme.copy(
    primary = Color(0xFFFDBA74),
    onPrimary = Color(0xFF4A1D00),
    primaryContainer = Color(0xFF7C2D12),
    onPrimaryContainer = Color(0xFFFFEDD5),
    secondary = Color(0xFFFED7AA),
    secondaryContainer = Color(0xFF3E2417),
    tertiary = Color(0xFFFCA5A5)
)

private val TerracottaLightColorScheme = MaterialUiLightColorScheme.copy(
    primary = Color(0xFFC2410C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFEDD5),
    onPrimaryContainer = Color(0xFF431407),
    secondary = Color(0xFF9A3412),
    secondaryContainer = Color(0xFFFED7AA),
    tertiary = Color(0xFFB91C1C)
)

private val VioletDarkColorScheme = MaterialUiDarkColorScheme.copy(
    primary = Color(0xFFC4B5FD),
    onPrimary = Color(0xFF2E1065),
    primaryContainer = Color(0xFF4C1D95),
    onPrimaryContainer = Color(0xFFEDE9FE),
    secondary = Color(0xFFDDD6FE),
    secondaryContainer = Color(0xFF2B2244),
    tertiary = Color(0xFFF0ABFC)
)

private val VioletLightColorScheme = MaterialUiLightColorScheme.copy(
    primary = Color(0xFF6D28D9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF2E1065),
    secondary = Color(0xFF5B21B6),
    secondaryContainer = Color(0xFFDDD6FE),
    tertiary = Color(0xFF9333EA)
)

private val MonochromeDarkColorScheme = MaterialUiDarkColorScheme.copy(
    primary = Color(0xFFE2E8F0),
    onPrimary = Color(0xFF0F172A),
    primaryContainer = Color(0xFF334155),
    onPrimaryContainer = Color(0xFFF8FAFC),
    secondary = Color(0xFFCBD5E1),
    secondaryContainer = Color(0xFF1E293B),
    tertiary = Color(0xFF94A3B8)
)

private val MonochromeLightColorScheme = MaterialUiLightColorScheme.copy(
    primary = Color(0xFF1E293B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE2E8F0),
    onPrimaryContainer = Color(0xFF0F172A),
    secondary = Color(0xFF475569),
    secondaryContainer = Color(0xFFF1F5F9),
    tertiary = Color(0xFF334155)
)

private fun ColorScheme.applyAmoledBlack(): ColorScheme = copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceDim = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF090B0E),
    surfaceContainer = Color(0xFF11141A),
    surfaceContainerHigh = Color(0xFF1A1E26),
    surfaceContainerHighest = Color(0xFF222731)
)

@Composable
fun FileExplorerTheme(
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val themeMode = SettingsManager.themeMode.value
    val paletteSource = SettingsManager.colorPaletteSource.value
    val isAmoledBlack = SettingsManager.isAmoledPureBlack.value
    val selectedFont = SettingsManager.appFontFamily.value
    val uiScalePercent = SettingsManager.uiScalePercent.value.coerceIn(85, 130)
    val densityFactor = SettingsManager.layoutDensity.value.scaleFactor
    val uiScale = (uiScalePercent / 100f) * densityFactor
    val isSystemDark = isSystemInDarkTheme()

    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.MATERIAL_UI -> isSystemDark
    }

    val context = LocalContext.current
    val baseColorScheme = when {
        themeMode == ThemeMode.MATERIAL_UI && paletteSource == ColorPaletteSource.DYNAMIC_WALLPAPER -> {
            if (darkTheme) MaterialUiDarkColorScheme else MaterialUiLightColorScheme
        }
        paletteSource == ColorPaletteSource.PIXEL_BLUE -> {
            if (darkTheme) MaterialUiDarkColorScheme else MaterialUiLightColorScheme
        }
        paletteSource == ColorPaletteSource.SAGE -> {
            if (darkTheme) SageDarkColorScheme else SageLightColorScheme
        }
        paletteSource == ColorPaletteSource.TERRACOTTA -> {
            if (darkTheme) TerracottaDarkColorScheme else TerracottaLightColorScheme
        }
        paletteSource == ColorPaletteSource.VIOLET -> {
            if (darkTheme) VioletDarkColorScheme else VioletLightColorScheme
        }
        paletteSource == ColorPaletteSource.MONOCHROME -> {
            if (darkTheme) MonochromeDarkColorScheme else MonochromeLightColorScheme
        }
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> MaterialUiDarkColorScheme
        else -> MaterialUiLightColorScheme
    }

    val colorScheme = if (darkTheme && isAmoledBlack) {
        baseColorScheme.applyAmoledBlack()
    } else {
        baseColorScheme
    }

    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors

    val activeTypography = remember(selectedFont) {
        buildAppTypography(selectedFont)
    }

    val activeShapes = remember(themeMode) {
        if (themeMode == ThemeMode.MATERIAL_UI) {
            Shapes(
                extraSmall = RoundedCornerShape(6.dp),
                small = RoundedCornerShape(10.dp),
                medium = RoundedCornerShape(14.dp),
                large = RoundedCornerShape(20.dp),
                extraLarge = RoundedCornerShape(26.dp)
            )
        } else {
            Shapes(
                extraSmall = RoundedCornerShape(8.dp),
                small = RoundedCornerShape(12.dp),
                medium = RoundedCornerShape(16.dp),
                large = RoundedCornerShape(20.dp),
                extraLarge = RoundedCornerShape(26.dp)
            )
        }
    }

    DisposableEffect(darkTheme) {
        if (context is ComponentActivity) {
            context.enableEdgeToEdge(
                statusBarStyle = if (darkTheme) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                },
                navigationBarStyle = if (darkTheme) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                }
            )
        }
        onDispose {}
    }

    CompositionLocalProvider(
        LocalUiScale provides uiScale,
        LocalSemanticColors provides semanticColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = activeTypography,
            shapes = activeShapes,
            content = content
        )
    }
}

