// Shared iOS 26 Liquid Glass / Apple Music 60fps motion tokens and reduced-motion helpers.

package com.mochyy.mochymusic.ui.utils

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.ui.component.UiCustomTheme
import kotlinx.coroutines.launch

object MochyMotionTokens {
    /** Strong UI ease-out (ColorOS 17 / fluid UI): instant departure, silky long-tail deceleration. */
    val EaseOut: CubicBezierEasing = CubicBezierEasing(0.18f, 1f, 0.30f, 1f)

    /** Smooth on-screen movement / morph curve. */
    val EaseInOut: CubicBezierEasing = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)

    /** Authentic sheet & push-navigation curve. */
    val EaseSheet: CubicBezierEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    /** ColorOS 17 Aurora parallel page spring: fast liftoff, long silky 120Hz settle, zero wobble. */
    val NavPushSpring: SpringSpec<IntOffset> = spring(
        dampingRatio = 0.96f,
        stiffness = 295f,
        visibilityThreshold = IntOffset(1, 1),
    )

    /** Synchronized ColorOS 17 depth, dynamic corner radius & scrim spring locked to [NavPushSpring]. */
    val NavDepthSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.98f,
        stiffness = 295f,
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

    /** Full-player album art play/pause breathing spring (1.06f playing <-> 0.89f paused). */
    val ArtworkBounceSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.72f,
        stiffness = 260f,
    )

    /** Tactile button press-down spring: instant, interruptible, zero wobble. */
    val TactilePressSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.94f,
        stiffness = 720f,
        visibilityThreshold = 0.001f,
    )

    /** Lively tactile release rebound for bounceClick() buttons and cards. */
    val TactileBounceSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.68f,
        stiffness = 480f,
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

    /** ColorOS 17 popup sheet spring: responsive, near-critically damped, silky 120Hz settle. */
    val PopupSheetSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.96f,
        stiffness = 310f,
        visibilityThreshold = 0.0005f,
    )

    /** ColorOS 17 floating card dialog bloom spring: expressive lift with silky settle. */
    val DialogEnterSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.86f,
        stiffness = 380f,
        visibilityThreshold = 0.001f,
    )

    /** Smooth ColorOS 17 directional glide spring for tab/category content switches. */
    val TabContentSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.94f,
        stiffness = 330f,
        visibilityThreshold = 0.001f,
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

    const val ArtworkPlayingScale: Float = 1.06f
    const val ArtworkPausedScale: Float = 0.89f

    const val TactilePressedScale: Float = 0.88f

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

    /** ColorOS 17 peer top-level tab enter (Home <-> Search <-> Library <-> Settings). */
    fun navTabEnter(dir: Int): EnterTransition =
        slideInHorizontally(animationSpec = NavPushSpring) { dir * (it / 4) } +
            scaleIn(animationSpec = NavDepthSpring, initialScale = 0.96f) +
            fadeIn(tween(190, easing = EaseOut), initialAlpha = 0.45f)

    /** ColorOS 17 peer top-level tab exit. */
    fun navTabExit(dir: Int): ExitTransition =
        slideOutHorizontally(animationSpec = NavPushSpring) { dir * (it / 5) } +
            scaleOut(animationSpec = NavDepthSpring, targetScale = 0.96f) +
            fadeOut(tween(160, easing = EaseOut))

    /** ColorOS 17 hierarchical forward push enter (full-travel rounded card glides from right, stays crisp). */
    fun navPushEnter(): EnterTransition =
        slideInHorizontally(animationSpec = NavPushSpring) { (it * 85) / 100 } +
            scaleIn(animationSpec = NavDepthSpring, initialScale = 0.985f) +
            fadeIn(tween(150, easing = EaseOut), initialAlpha = 0.65f)

    /** ColorOS 17 hierarchical forward push exit (recedes into stacked depth with parallax, never ghostly). */
    fun navPushExit(): ExitTransition =
        slideOutHorizontally(animationSpec = NavPushSpring) { -(it / 4) } +
            scaleOut(animationSpec = NavDepthSpring, targetScale = 0.93f) +
            fadeOut(tween(260, easing = EaseOut), targetAlpha = 0.72f)

    /** ColorOS 17 hierarchical back pop enter (returns smoothly forward from stacked depth). */
    fun navPopEnter(): EnterTransition =
        slideInHorizontally(animationSpec = NavPushSpring) { -(it / 4) } +
            scaleIn(animationSpec = NavDepthSpring, initialScale = 0.93f) +
            fadeIn(tween(260, easing = EaseOut), initialAlpha = 0.72f)

    /** ColorOS 17 hierarchical back pop exit (top rounded card glides cleanly off to the right edge). */
    fun navPopExit(): ExitTransition =
        slideOutHorizontally(animationSpec = NavPushSpring) { (it * 92) / 100 } +
            scaleOut(animationSpec = NavDepthSpring, targetScale = 0.985f) +
            fadeOut(tween(240, easing = EaseOut), targetAlpha = 0.20f)

    /** Detail/cover route enter (ColorOS app-open luminous scale bloom when opened without shared cover). */
    fun navCoverEnter(): EnterTransition =
        scaleIn(animationSpec = NavDepthSpring, initialScale = 0.91f) +
            fadeIn(tween(220, easing = EaseOut), initialAlpha = 0.40f)

    /** ColorOS 17 Global Search style route enter/exit (crisp vertical bloom). */
    fun navSearchEnter(): EnterTransition =
        slideInVertically(animationSpec = NavPushSpring) { it / 12 } +
            scaleIn(animationSpec = NavDepthSpring, initialScale = 0.955f) +
            fadeIn(tween(190, easing = EaseOut), initialAlpha = 0.55f)

    fun navSearchExit(): ExitTransition =
        slideOutVertically(animationSpec = NavPushSpring) { it / 16 } +
            scaleOut(animationSpec = NavDepthSpring, targetScale = 0.96f) +
            fadeOut(tween(170, easing = EaseOut))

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

/**
 * ColorOS 17 signature dynamic-corner page shell driven directly by NavHost's [AnimatedContentScope.transition].
 *
 * While a page is actively entering or exiting:
 * - Morphs its outer frame cleanly between a 30dp floating rounded card and flat edge-to-edge 0dp.
 * - Paints a soft elevation shadow, a transient opaque card backing (so transparent sub-pages never bleed
 *   text onto the receding page while keeping custom wallpapers untouched at rest), a subtle Luminous edge rim,
 *   and a stacked depth dimming scrim on exiting pages.
 * - At rest (`flight <= 0.004f`), clipping, shadow, scrim, and backing all turn completely off (0ms GPU cost).
 */
@Composable
fun ColorOSPageTransitionShell(
    transition: Transition<EnterExitState>,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (!enabled || !AppMotion.enabled || AppMotion.isReducedMotion) {
        content()
        return
    }

    val flightState = transition.animateFloat(
        transitionSpec = { MochyMotionTokens.NavDepthSpring },
        label = "coloros_page_flight",
    ) { state ->
        if (state == EnterExitState.Visible) 0f else 1f
    }

    val exitDepthState = transition.animateFloat(
        transitionSpec = { MochyMotionTokens.NavDepthSpring },
        label = "coloros_page_depth_scrim",
    ) { state ->
        if (state == EnterExitState.PostExit) 1f else 0f
    }

    val surfaceBg = MaterialTheme.colorScheme.background
    val hasCustomWallpaper = UiCustomTheme.applyBgToApp && !UiCustomTheme.customBgPath.isNullOrBlank()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val f = flightState.value.coerceIn(0f, 1f)
                if (f > 0.004f) {
                    shape = RoundedCornerShape((30f * f).dp)
                    clip = true
                    shadowElevation = (26.dp * f).toPx()
                } else {
                    shape = RectangleShape
                    clip = false
                    shadowElevation = 0f
                }
            }
            .drawBehind {
                val f = flightState.value.coerceIn(0f, 1f)
                if (f > 0.004f) {
                    val maxAlpha = if (hasCustomWallpaper) 0.80f else 1f
                    val backingAlpha = (f * 2.4f).coerceIn(0f, 1f) * maxAlpha
                    drawRect(surfaceBg.copy(alpha = backingAlpha))
                }
            }
            .drawWithContent {
                drawContent()
                val dim = exitDepthState.value.coerceIn(0f, 1f)
                if (dim > 0.004f) {
                    drawRect(Color.Black.copy(alpha = 0.20f * dim))
                }
                val f = flightState.value.coerceIn(0f, 1f)
                if (f > 0.008f) {
                    val cornerPx = (30f * f).dp.toPx()
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.13f * f),
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            },
    ) {
        content()
    }
}

/**
 * Pure GPU-layer ColorOS 17 floating-card entrance animation for AlertDialogs/DefaultDialog:
 * blooms smoothly from 0.88x + gentle upward lift + crisp fade without relayout cost.
 */
fun Modifier.dialogPopEntrance(): Modifier = composed {
    if (!AppMotion.enabled) return@composed this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = MochyMotionTokens.floatSpec(MochyMotionTokens.DialogEnterSpring),
        )
    }
    val reduced = AppMotion.isReducedMotion
    this.graphicsLayer {
        val t = progress.value.coerceIn(0f, 1.05f)
        alpha = (t * 1.25f).coerceIn(0f, 1f)
        if (!reduced) {
            val s = 0.88f + 0.12f * t
            scaleX = s
            scaleY = s
            translationY = (1f - t) * 22.dp.toPx()
        }
    }
}

/**
 * Pure GPU-layer ColorOS 17 soft upward settle for sub-pages (Settings, Library sub-screens, SoundCloud hub).
 * Plays once on first appearance and costs zero frames at rest.
 */
fun Modifier.pageContentEntrance(): Modifier = composed {
    if (!AppMotion.enabled) return@composed this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = MochyMotionTokens.floatSpec(MochyMotionTokens.TabContentSpring),
        )
    }
    val reduced = AppMotion.isReducedMotion
    this.graphicsLayer {
        val t = progress.value.coerceIn(0f, 1f)
        alpha = 0.50f + 0.50f * t
        if (!reduced) {
            val s = 0.982f + 0.018f * t
            scaleX = s
            scaleY = s
            translationY = (1f - t) * 18.dp.toPx()
        }
    }
}

/**
 * Pure GPU-layer ColorOS 17 directional glide whenever an in-screen tab or filter [key] changes.
 * Skips the initial composition so initial screen load stays instant.
 */
fun Modifier.directionalContentTransition(
    key: Any?,
    direction: Int = 1,
): Modifier = composed {
    if (!AppMotion.enabled) return@composed this
    val mounted = remember { mutableStateOf(false) }
    val progress = remember { Animatable(1f) }
    val slideDir = remember { mutableStateOf(1) }

    LaunchedEffect(key) {
        if (!mounted.value) {
            mounted.value = true
            return@LaunchedEffect
        }
        slideDir.value = if (direction >= 0) 1 else -1
        progress.snapTo(0f)
        launch {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = MochyMotionTokens.floatSpec(MochyMotionTokens.TabContentSpring),
            )
        }
    }

    val reduced = AppMotion.isReducedMotion
    this.graphicsLayer {
        val t = progress.value.coerceIn(0f, 1f)
        if (t < 0.999f) {
            alpha = 0.35f + 0.65f * t
            if (!reduced) {
                val s = 0.975f + 0.025f * t
                scaleX = s
                scaleY = s
                translationX = (1f - t) * 30.dp.toPx() * slideDir.value
            }
        }
    }
}
