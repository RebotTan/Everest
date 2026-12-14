package io.github.marckuku.listentime.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/*
 * A page opens by sliding in from the end side while the one below drifts a third of the way out. Back is exactly that
 * slide in reverse, whatever started it: the back button, or a back swipe from either edge of the screen. The page goes
 * off toward the end side it came from and the page below comes back from the start side. A swipe moves it with the
 * finger; a press plays the same slide.
 */

/**
 * Adapts [MaterialTheme.motionScheme]'s default spatial spring for full-screen pixel slides.
 *
 * Generic [SpringSpec] instances omit `visibilityThreshold` (defaulting to `0.01f`), which keeps `NavDisplay`'s
 * `SeekableTransitionState` settling in invisible sub-pixel oscillation (< 0.3 px) for ~350 ms after the slide looks
 * finished. Returning during that tail interrupts `openTransform` instead of playing `backTransform` / predictive back.
 * Setting a `1.dp` pixel threshold keeps the exact same expressive curve while settling as soon as motion is done.
 */
@Composable
internal fun rememberPageSlideSpec(): FiniteAnimationSpec<IntOffset> {
    val raw = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val thresholdPx = with(LocalDensity.current) { 1.dp.roundToPx().coerceAtLeast(1) }
    return remember(raw, thresholdPx) {
        if (raw is SpringSpec<IntOffset>) {
            spring(
                dampingRatio = raw.dampingRatio,
                stiffness = raw.stiffness,
                visibilityThreshold = IntOffset(thresholdPx, thresholdPx),
            )
        } else {
            raw
        }
    }
}

/** [direction] is +1 when pages open from the right, as they do left to right, and -1 right to left. */
internal fun openTransform(direction: Int, spatial: FiniteAnimationSpec<IntOffset>, effects: FiniteAnimationSpec<Float>): ContentTransform =
    (slideInHorizontally(spatial) { it * direction } + fadeIn(effects)) togetherWith
        (slideOutHorizontally(spatial) { -it * direction / 3 } + fadeOut(effects))

/** [openTransform] in reverse, for the same [direction]. */
internal fun backTransform(direction: Int, spatial: FiniteAnimationSpec<IntOffset>, effects: FiniteAnimationSpec<Float>): ContentTransform =
    (slideInHorizontally(spatial) { -it * direction / 3 } + fadeIn(effects)) togetherWith
        (slideOutHorizontally(spatial) { it * direction } + fadeOut(effects))

/** Fallback book-open transform (hinged at the left spine) when no cover rect is available. */
internal fun bookOpenTransform(effects: FiniteAnimationSpec<Float>): ContentTransform =
    (scaleIn(effects, initialScale = 0.86f, transformOrigin = TransformOrigin(0f, 0.5f)) + fadeIn(effects)) togetherWith
        fadeOut(effects)

/** Fallback book-close transform (folding back toward the left spine) for predictive back or detail exits. */
internal fun bookCloseTransform(effects: FiniteAnimationSpec<Float>): ContentTransform =
    fadeIn(effects) togetherWith
        (scaleOut(effects, targetScale = 0.86f, transformOrigin = TransformOrigin(0f, 0.5f)) + fadeOut(effects))