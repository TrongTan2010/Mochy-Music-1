// Shared iOS 26 Liquid Glass / Apple Music 60fps motion tokens and reduced-motion helpers.

package com.mochyy.mochymusic.ui.utils

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

object MochyMotionTokens {
    /** Strong UI ease-out (Apple iOS 27 / fluid UI): fast departure, silky deceleration, never sluggish. */
    val EaseOut: CubicBezierEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    /** Smooth on-screen movement / morph curve. */
    val EaseInOut: CubicBezierEasing = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)

    /** Authentic iOS sheet & push-navigation curve. */
    val EaseSheet: CubicBezierEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    /** iOS 27 hierarchical page push/pop spring: full-width fluid glide, zero overshoot, crisp 120Hz settle. */
    val NavPushSpring: SpringSpec<IntOffset> = spring(
        dampingRatio = 0.92f,
        stiffness = 360f,
        visibilityThreshold = IntOffset(1, 1),
    )

    /** Synchronized depth-scale & fade spring for outgoing/returning background pages behind a push/pop. */
    val NavDepthSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.92f,
        stiffness = 360f,
        visibilityThreshold = 0.0005f,
    )

    /** Liquid Glass overlay bloom open spring (Lyrics, Queue, full-screen style overlays). */
    val OverlayOpenSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.82f,
        stiffness = 320f,
        visibilityThreshold = 0.0005f,
    )

    /** Liquid Glass overlay close spring: brisk, clean settle back into the player. */
    val OverlayCloseSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.94f,
        stiffness = 430f,
        visibilityThreshold = 0.0005f,
    )

    /** Mini-Player <-> Full Player continuous interruptible morph spring (iOS 27 fluid mass & velvety settle). */
    val PlayerMorphSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.85f,
        stiffness = 320f,
        visibilityThreshold = 0.0005f,
    )

    /** Dp-typed counterpart of [PlayerMorphSpring] for [BottomSheetState] vertical travel. */
    val PlayerMorphDpSpring: SpringSpec<Dp> = spring(
        dampingRatio = 0.85f,
        stiffness = 320f,
        visibilityThreshold = 0.2.dp,
    )

    /** Full-player album art play/pause bounce spring (1.0f playing <-> 0.88f paused). */
    val ArtworkBounceSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.62f,
        stiffness = 300f,
    )

    /** Tactile button press-down spring. */
    val TactilePressSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.72f,
        stiffness = 520f,
    )

    /** Expressive iOS 27 elastic release rebound for tactile glass buttons. */
    val TactileBounceSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.52f,
        stiffness = 440f,
    )

    /** Standard floating dock glide spring. */
    val DockSlideSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.88f,
        stiffness = 400f,
    )

    /** iOS 27 Liquid Glass droplet lead/trail springs: front edge shoots ahead while tail stretches fluidly behind. */
    val DockDropletLeadSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.62f,
        stiffness = 520f,
    )
    val DockDropletTrailSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.68f,
        stiffness = 210f,
    )

    /** Lively SF-Symbol icon pop spring when a dock tab becomes active. */
    val DockTabPopSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.52f,
        stiffness = 430f,
    )

    /** Rubbery scroll-collapse morph spring between 3-tab dock and [Home Orb][Mini-Player][Search Orb]. */
    val DockCollapseSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.76f,
        stiffness = 320f,
        visibilityThreshold = 0.0005f,
    )

    /** Kinetic active lyric line pop spring. */
    val LyricKineticSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.70f,
        stiffness = 270f,
    )

    /** Silky iOS 27 popup/sheet presentation spring with tiny visibility threshold for zero settle hitch. */
    val PopupSheetSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.82f,
        stiffness = 320f,
        visibilityThreshold = 0.0005f,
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

    const val TactilePressedScale: Float = 0.90f

    /** Popups and floating sheets never animate from scale(0f); they begin at 0.94f + alpha 0f. */
    const val PopupInitialScale: Float = 0.94f

    /** Word-by-word synced lyrics active/inactive resting scale and alpha. */
    const val LyricActiveScale: Float = 1.045f
    const val LyricInactiveScale: Float = 0.94f
    const val LyricInactiveAlpha: Float = 0.42f

    /** Secondary full-player controls fade/rise in over the final 35% of opening (0.65 -> 1.0). */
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

    /** Smoothstep helper for staggered player reveal layers inside graphicsLayer blocks. */
    fun smoothRange(value: Float, start: Float, end: Float): Float {
        val span = (end - start).coerceAtLeast(0.01f)
        val t = ((value - start) / span).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun popupEnter(): EnterTransition =
        if (AppMotion.isReducedMotion) {
            fadeIn(tween(ReducedMotionCrossfadeMillis, easing = EaseOut))
        } else {
            fadeIn(tween(StandardUiTransitionMillis, easing = EaseOut)) +
                scaleIn(
                    animationSpec = PopupSheetSpring,
                    initialScale = PopupInitialScale,
                )
        }

    fun popupExit(): ExitTransition =
        if (AppMotion.isReducedMotion) {
            fadeOut(tween(ReducedMotionCrossfadeMillis, easing = EaseOut))
        } else {
            fadeOut(tween(160, easing = EaseOut)) +
                scaleOut(
                    animationSpec = tween(160, easing = EaseOut),
                    targetScale = PopupInitialScale,
                )
        }
}
