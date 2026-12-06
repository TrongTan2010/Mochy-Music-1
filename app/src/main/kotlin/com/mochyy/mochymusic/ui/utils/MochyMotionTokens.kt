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

    /** Critically damped Apple + ColorOS 17 parallel page transition spring: zero overshoot, silky 120Hz settle. */
    val NavPushSpring: SpringSpec<IntOffset> = spring(
        dampingRatio = 1.0f,
        stiffness = 420f,
        visibilityThreshold = IntOffset(1, 1),
    )

    /** Synchronized critically damped depth & scale spring for outgoing/returning pages. */
    val NavDepthSpring: SpringSpec<Float> = spring(
        dampingRatio = 1.0f,
        stiffness = 400f,
        visibilityThreshold = 0.0005f,
    )

    /** Calm overlay open spring (Lyrics, Queue, full-screen style overlays): soft landing without wobble. */
    val OverlayOpenSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.92f,
        stiffness = 260f,
        visibilityThreshold = 0.0005f,
    )

    /** Overlay close spring: critically damped, clean settle back into the player. */
    val OverlayCloseSpring: SpringSpec<Float> = spring(
        dampingRatio = 1f,
        stiffness = 340f,
        visibilityThreshold = 0.0005f,
    )

    /** Mini-Player <-> Full Player morph spring: lush Apple Music / Material You card expansion curve. */
    val PlayerMorphSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.82f,
        stiffness = 260f,
        visibilityThreshold = 0.0005f,
    )

    /** Dp-typed counterpart of [PlayerMorphSpring] for [BottomSheetState] vertical travel. */
    val PlayerMorphDpSpring: SpringSpec<Dp> = spring(
        dampingRatio = 0.82f,
        stiffness = 260f,
        visibilityThreshold = 0.15.dp,
    )

    /** Full-player album art play/pause breathing spring (1.05f playing <-> 0.94f paused). */
    val ArtworkBounceSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.78f,
        stiffness = 280f,
    )

    /** Tactile button press-down spring: instant, interruptible, zero wobble. */
    val TactilePressSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.96f,
        stiffness = 700f,
        visibilityThreshold = 0.001f,
    )

    /** Lively tactile release rebound for bounceClick() buttons. */
    val TactileBounceSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.76f,
        stiffness = 460f,
        visibilityThreshold = 0.001f,
    )

    /** Standard floating dock glide spring. */
    val DockSlideSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.94f,
        stiffness = 360f,
    )

    /** Original Mochy tab-pill lead/trail stretch upgraded for smooth, zero-jiggle glass glide. */
    val DockDropletLeadSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.88f,
        stiffness = 680f,
    )
    val DockDropletTrailSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.90f,
        stiffness = 310f,
    )

    /** Poised icon glow & subtle lift spring when a dock tab becomes active. */
    val DockTabPopSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.86f,
        stiffness = 380f,
    )

    /** Fluid liquid-droplet spring (~340ms): smooth surface-tension split with zero wild bounce/flash at rest. */
    val DockCollapseSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.78f,
        stiffness = 210f,
        visibilityThreshold = 0.0005f,
    )

    /** Smooth active lyric line focus spring. */
    val LyricKineticSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.88f,
        stiffness = 240f,
    )

    /** Critically damped iOS / ColorOS 17 popup sheet spring: responsive, zero overshoot, silky 120Hz settle. */
    val PopupSheetSpring: SpringSpec<Float> = spring(
        dampingRatio = 1.0f,
        stiffness = 340f,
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

    const val ArtworkPlayingScale: Float = 1.05f
    const val ArtworkPausedScale: Float = 0.94f

    const val TactilePressedScale: Float = 0.90f

    /** Popups and floating sheets never animate from scale(0f); they begin at 0.96f + alpha 0f. */
    const val PopupInitialScale: Float = 0.96f

    /** Word-by-word synced lyrics active/inactive resting scale and alpha. */
    const val LyricActiveScale: Float = 1.05f
    const val LyricInactiveScale: Float = 0.94f
    const val LyricInactiveAlpha: Float = 0.35f

    /** Full-player controls bloom smoothly out of the rising card over 0.32 -> 0.96. */
    const val PlayerSecondaryRevealStart: Float = 0.32f

    /** Pulling the full player down tucks secondary controls away cleanly over 1.0 -> 0.68. */
    const val PlayerSecondaryCollapseFadeFloor: Float = 0.68f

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

    /** Apple Fluid Interfaces exponential momentum projection: maps release velocity (px/s) to projected travel (px). */
    fun projectMomentum(velocityPxPerSec: Float, decelerationRate: Float = 0.992f): Float =
        (velocityPxPerSec / 1000f) * decelerationRate / (1f - decelerationRate)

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
