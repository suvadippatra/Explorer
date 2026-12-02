package com.troikoss.continuum_explorer.ui.adaptive

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.troikoss.continuum_explorer.managers.DesktopModeOverride
import com.troikoss.continuum_explorer.managers.SettingsManager
import com.troikoss.continuum_explorer.model.ScreenSize

enum class AdaptiveFormFactor {
    MOBILE_COMPACT,
    TABLET_PORTRAIT,
    FOLDABLE_TABLETOP,
    DESKTOP_EXPANDED
}

@Immutable
data class AdaptiveWindowInfo(
    val widthDp: Dp,
    val heightDp: Dp,
    val formFactor: AdaptiveFormFactor,
    val screenSize: ScreenSize,
    val isDesktopLayout: Boolean,
    val isTabletPortrait: Boolean,
    val isCompactMobile: Boolean
)

@Composable
fun rememberAdaptiveWindowInfo(): AdaptiveWindowInfo {
    val config = LocalConfiguration.current
    val overrideMode = SettingsManager.desktopModeOverride.value
    val widthInt = config.screenWidthDp
    val heightInt = config.screenHeightDp

    return remember(widthInt, heightInt, overrideMode) {
        val formFactor = when (overrideMode) {
            DesktopModeOverride.FORCE_DESKTOP -> AdaptiveFormFactor.DESKTOP_EXPANDED
            DesktopModeOverride.FORCE_MOBILE -> AdaptiveFormFactor.MOBILE_COMPACT
            DesktopModeOverride.AUTO -> when {
                widthInt >= 840 -> AdaptiveFormFactor.DESKTOP_EXPANDED
                widthInt in 600..839 && heightInt in 420..680 -> AdaptiveFormFactor.FOLDABLE_TABLETOP
                widthInt >= 600 -> AdaptiveFormFactor.TABLET_PORTRAIT
                else -> AdaptiveFormFactor.MOBILE_COMPACT
            }
        }
        val screenSize = when (formFactor) {
            AdaptiveFormFactor.DESKTOP_EXPANDED -> ScreenSize.LARGE
            AdaptiveFormFactor.TABLET_PORTRAIT,
            AdaptiveFormFactor.FOLDABLE_TABLETOP -> ScreenSize.MEDIUM
            AdaptiveFormFactor.MOBILE_COMPACT -> ScreenSize.SMALL
        }
        AdaptiveWindowInfo(
            widthDp = widthInt.dp,
            heightDp = heightInt.dp,
            formFactor = formFactor,
            screenSize = screenSize,
            isDesktopLayout = formFactor == AdaptiveFormFactor.DESKTOP_EXPANDED,
            isTabletPortrait = formFactor == AdaptiveFormFactor.TABLET_PORTRAIT ||
                formFactor == AdaptiveFormFactor.FOLDABLE_TABLETOP,
            isCompactMobile = formFactor == AdaptiveFormFactor.MOBILE_COMPACT
        )
    }
}
