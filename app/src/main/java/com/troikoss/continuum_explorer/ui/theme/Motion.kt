package com.troikoss.continuum_explorer.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import com.troikoss.continuum_explorer.managers.SettingsManager

/**
 * Material 3 Expressive Motion tokens and shared-axis transitions.
 * Automatically honors SettingsManager.isReduceMotion for instant zero-lag transitions when requested.
 */
object AppMotion {
    val EmphasizedDecelerateEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val EmphasizedAccelerateEasing = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
    val StandardDecelerateEasing = CubicBezierEasing(0.0f, 0.0f, 0.0f, 1.0f)

    fun <T> emphasizedTween(durationMillis: Int = 260): TweenSpec<T> {
        val effectiveDuration = if (SettingsManager.isReduceMotion.value) 0 else durationMillis
        return tween(durationMillis = effectiveDuration, easing = EmphasizedDecelerateEasing)
    }

    fun <T> quickFadeTween(durationMillis: Int = 120): TweenSpec<T> {
        val effectiveDuration = if (SettingsManager.isReduceMotion.value) 0 else durationMillis
        return tween(durationMillis = effectiveDuration, easing = FastOutSlowInEasing)
    }

    fun <T> standardSpring(
        dampingRatio: Float = Spring.DampingRatioNoBouncy,
        stiffness: Float = Spring.StiffnessMediumLow
    ) = spring<T>(
        dampingRatio = dampingRatio,
        stiffness = if (SettingsManager.isReduceMotion.value) Spring.StiffnessHigh else stiffness
    )

    fun sharedAxisX(forward: Boolean = true): ContentTransform {
        if (SettingsManager.isReduceMotion.value) {
            return EnterTransition.None togetherWith ExitTransition.None
        }
        val sign = if (forward) 1 else -1
        return (slideInHorizontally(
            animationSpec = tween(240, easing = EmphasizedDecelerateEasing),
            initialOffsetX = { fullWidth -> (fullWidth * 0.12f * sign).toInt() }
        ) + fadeIn(tween(180))) togetherWith (slideOutHorizontally(
            animationSpec = tween(180, easing = EmphasizedAccelerateEasing),
            targetOffsetX = { fullWidth -> (-fullWidth * 0.08f * sign).toInt() }
        ) + fadeOut(tween(120)))
    }

    fun sharedAxisZ(): ContentTransform {
        if (SettingsManager.isReduceMotion.value) {
            return EnterTransition.None togetherWith ExitTransition.None
        }
        return (scaleIn(
            initialScale = 0.94f,
            animationSpec = tween(220, easing = EmphasizedDecelerateEasing)
        ) + fadeIn(tween(150))) togetherWith (scaleOut(
            targetScale = 1.03f,
            animationSpec = tween(150, easing = EmphasizedAccelerateEasing)
        ) + fadeOut(tween(110)))
    }
}
