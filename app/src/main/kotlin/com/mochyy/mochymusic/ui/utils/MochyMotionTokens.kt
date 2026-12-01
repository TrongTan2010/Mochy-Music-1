// Shared Apple Music 60fps motion tokens and reduced-motion helpers used across Mochy Music.

package com.mochyy.mochymusic.ui.utils

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object MochyMotionTokens {
    /** Mini-Player <-> Full Player continuous interruptible morph spring. */
    val PlayerMorphSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.86f,
        stiffness = 360f,
    )

    /** Dp-typed counterpart of [PlayerMorphSpring] for [BottomSheetState] vertical travel. */
    val PlayerMorphDpSpring: SpringSpec<Dp> = spring(
        dampingRatio = 0.86f,
        stiffness = 360f,
    )

    /** Full-player album art play/pause bounce spring (1.0f playing <-> 0.88f paused). */
    val ArtworkBounceSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.68f,
        stiffness = 320f,
    )

    /** Tactile button press/release spring (0.94f pressed <-> 1.0f rest). */
    val TactilePressSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.75f,
        stiffness = 500f,
    )

    /** Floating Liquid Glass dock tab pill glide and collapse spring. */
    val DockSlideSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.88f,
        stiffness = 420f,
    )

    /** Ambient backdrop and dynamic song accent crossfade curve. */
    val AmbientColorTween: TweenSpec<Color> = tween(
        durationMillis = AmbientColorFadeMillis,
        easing = FastOutSlowInEasing,
    )

    const val AmbientColorFadeMillis: Int = 650

    /** Fast crossfade used whenever system ANIMATOR_DURATION_SCALE == 0f (reduced motion). */
    const val ReducedMotionCrossfadeMillis: Int = 120

    /** Standard ordinary UI transition cap (< 300ms). */
    const val StandardUiTransitionMillis: Int = 220

    const val ArtworkPlayingScale: Float = 1.0f
    const val ArtworkPausedScale: Float = 0.88f

    const val TactilePressedScale: Float = 0.94f

    /** Popups and floating sheets never animate from scale(0f); they begin at 0.94f + alpha 0f. */
    const val PopupInitialScale: Float = 0.94f

    /** Word-by-word synced lyrics active/inactive resting scale and alpha. */
    const val LyricActiveScale: Float = 1.0f
    const val LyricInactiveScale: Float = 0.94f
    const val LyricInactiveAlpha: Float = 0.42f

    /** Secondary full-player controls fade in only over the final 35% of opening (0.65 -> 1.0). */
    const val PlayerSecondaryRevealStart: Float = 0.65f

    /** Pulling the full player down fades secondary controls out immediately over 1.0 -> 0.78. */
    const val PlayerSecondaryCollapseFadeFloor: Float = 0.78f

    /** Specular rim border width for floating Liquid Glass dock and mini-player capsules. */
    val LiquidGlassSpecularBorderWidth: Dp = 0.75.dp

    val ReducedMotionFloatTween: TweenSpec<Float> = tween(
        durationMillis = ReducedMotionCrossfadeMillis,
        easing = FastOutSlowInEasing,
    )

    val ReducedMotionDpTween: TweenSpec<Dp> = tween(
        durationMillis = ReducedMotionCrossfadeMillis,
        easing = FastOutSlowInEasing,
    )

    val ReducedMotionColorTween: TweenSpec<Color> = tween(
        durationMillis = ReducedMotionCrossfadeMillis,
        easing = FastOutSlowInEasing,
    )

    fun floatSpec(normal: AnimationSpec<Float>): AnimationSpec<Float> =
        if (AppMotion.isReducedMotion) ReducedMotionFloatTween else normal

    fun dpSpec(normal: AnimationSpec<Dp>): AnimationSpec<Dp> =
        if (AppMotion.isReducedMotion) ReducedMotionDpTween else normal

    fun colorSpec(normal: AnimationSpec<Color>): AnimationSpec<Color> =
        if (AppMotion.isReducedMotion) ReducedMotionColorTween else normal

    fun popupEnter(): EnterTransition =
        if (AppMotion.isReducedMotion) {
            fadeIn(tween(ReducedMotionCrossfadeMillis, easing = FastOutSlowInEasing))
        } else {
            fadeIn(tween(StandardUiTransitionMillis, easing = FastOutSlowInEasing)) +
                scaleIn(
                    animationSpec = DockSlideSpring,
                    initialScale = PopupInitialScale,
                )
        }

    fun popupExit(): ExitTransition =
        if (AppMotion.isReducedMotion) {
            fadeOut(tween(ReducedMotionCrossfadeMillis, easing = FastOutSlowInEasing))
        } else {
            fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                scaleOut(
                    animationSpec = tween(180, easing = FastOutSlowInEasing),
                    targetScale = PopupInitialScale,
                )
        }
}
