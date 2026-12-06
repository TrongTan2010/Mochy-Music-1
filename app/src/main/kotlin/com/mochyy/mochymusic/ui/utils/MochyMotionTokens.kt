// Shared iOS 26 Liquid Glass / Apple Music 60fps motion tokens and reduced-motion helpers.

package com.mochyy.mochymusic.ui.utils

import android.graphics.Shader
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
import com.mochyy.mochymusic.ui.component.BlurEffectCache
import com.mochyy.mochymusic.ui.component.UiCustomTheme

object MochyMotionTokens {
    /** Strong UI ease-out (ColorOS 17 / fluid UI): explosive departure, silky deceleration. */
    val EaseOut: CubicBezierEasing = CubicBezierEasing(0.16f, 1f, 0.28f, 1f)

    /** Smooth on-screen movement / morph curve. */
    val EaseInOut: CubicBezierEasing = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)

    /** Authentic sheet & push-navigation curve. */
    val EaseSheet: CubicBezierEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    /** ColorOS 17 Aurora parallel elastic spring: explosive snappy launch + alive cushioned settle. */
    val NavPushSpring: SpringSpec<IntOffset> = spring(
        dampingRatio = 0.84f,
        stiffness = 440f,
        visibilityThreshold = IntOffset(1, 1),
    )

    /** Synchronized ColorOS 17 3D zoom, dynamic corner morph & Luminous blur spring. */
    val NavDepthSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.85f,
        stiffness = 440f,
        visibilityThreshold = 0.002f,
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

    /** Playful elastic ColorOS 17 bounce when a dock or library tab chip becomes active. */
    val DockTabPopSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.70f,
        stiffness = 460f,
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

    /** ColorOS 17 elastic floating popup sheet spring: crisp snap with soft cushion. */
    val PopupSheetSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.84f,
        stiffness = 430f,
        visibilityThreshold = 0.0005f,
    )

    /** ColorOS 17 jelly-pop dialog bloom spring: playful slight overshoot (0.80x -> 1.03x -> 1.0x). */
    val DialogEnterSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.70f,
        stiffness = 480f,
        visibilityThreshold = 0.001f,
    )

    /** Snappy ColorOS 17 elastic whip spring for tab/category content switches. */
    val TabContentSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.78f,
        stiffness = 500f,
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

    /** Popups and floating sheets never animate from scale(0f); they begin at 0.94f + alpha 0f. */
    const val PopupInitialScale: Float = 0.94f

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

    /** ColorOS 17 peer top-level tab enter: snappy elastic 3D zoom-bloom + short directional snap. */
    fun navTabEnter(dir: Int): EnterTransition =
        scaleIn(animationSpec = NavDepthSpring, initialScale = 0.92f) +
            slideInHorizontally(animationSpec = NavPushSpring) { dir * (it / 6) } +
            fadeIn(tween(130, easing = EaseOut), initialAlpha = 0.30f)

    /** ColorOS 17 peer top-level tab exit: compresses back elastically into luminous depth. */
    fun navTabExit(dir: Int): ExitTransition =
        scaleOut(animationSpec = NavDepthSpring, targetScale = 0.92f) +
            slideOutHorizontally(animationSpec = NavPushSpring) { dir * (it / 7) } +
            fadeOut(tween(110, easing = EaseOut))

    /** ColorOS 17 forward push enter: elastic 3D zoom-forward card (0.88x -> 1x) + snappy side impulse. */
    fun navPushEnter(): EnterTransition =
        scaleIn(animationSpec = NavDepthSpring, initialScale = 0.88f) +
            slideInHorizontally(animationSpec = NavPushSpring) { (it * 38) / 100 } +
            fadeIn(tween(110, easing = EaseOut), initialAlpha = 0.25f)

    /** ColorOS 17 forward push exit: compresses back to 0.88x while Luminous Gaussian blur melts it into depth. */
    fun navPushExit(): ExitTransition =
        scaleOut(animationSpec = NavDepthSpring, targetScale = 0.88f) +
            slideOutHorizontally(animationSpec = NavPushSpring) { -(it / 8) } +
            fadeOut(tween(180, easing = EaseOut), targetAlpha = 0.78f)

    /** ColorOS 17 back pop enter: snaps back forward from blurred 0.88x depth into sharp focus. */
    fun navPopEnter(): EnterTransition =
        scaleIn(animationSpec = NavDepthSpring, initialScale = 0.88f) +
            slideInHorizontally(animationSpec = NavPushSpring) { -(it / 8) } +
            fadeIn(tween(180, easing = EaseOut), initialAlpha = 0.78f)

    /** ColorOS 17 back pop exit: rounded top card visibly shrinks & releases away (1x -> 0.88x). */
    fun navPopExit(): ExitTransition =
        scaleOut(animationSpec = NavDepthSpring, targetScale = 0.88f) +
            slideOutHorizontally(animationSpec = NavPushSpring) { (it * 44) / 100 } +
            fadeOut(tween(160, easing = EaseOut), targetAlpha = 0f)

    /** Detail/cover route enter: bold ColorOS app-open luminous zoom bloom (0.86x -> 1x). */
    fun navCoverEnter(): EnterTransition =
        scaleIn(animationSpec = NavDepthSpring, initialScale = 0.86f) +
            fadeIn(tween(140, easing = EaseOut), initialAlpha = 0.25f)

    /** ColorOS 17 Global Search style route enter/exit: snappy elastic zoom-pop. */
    fun navSearchEnter(): EnterTransition =
        scaleIn(animationSpec = NavDepthSpring, initialScale = 0.90f) +
            slideInVertically(animationSpec = NavPushSpring) { it / 16 } +
            fadeIn(tween(130, easing = EaseOut), initialAlpha = 0.30f)

    fun navSearchExit(): ExitTransition =
        scaleOut(animationSpec = NavDepthSpring, targetScale = 0.90f) +
            slideOutVertically(animationSpec = NavPushSpring) { it / 18 } +
            fadeOut(tween(120, easing = EaseOut))

    fun popupEnter(): EnterTransition =
        if (AppMotion.isReducedMotion) {
            fadeIn(tween(ReducedMotionCrossfadeMillis, easing = EaseOut))
        } else {
            fadeIn(tween(140, easing = EaseOut)) +
                scaleIn(
                    animationSpec = PopupSheetSpring,
                    initialScale = PopupInitialScale,
                )
        }

    fun popupExit(): ExitTransition =
        if (AppMotion.isReducedMotion) {
            fadeOut(tween(ReducedMotionCrossfadeMillis, easing = EaseOut))
        } else {
            fadeOut(tween(130, easing = EaseOut)) +
                scaleOut(
                    animationSpec = tween(130, easing = EaseOut),
                    targetScale = PopupInitialScale,
                )
        }
}

// Pre-allocated quantized corner shapes (0dp..38dp in 1dp steps) so 120Hz page transitions allocate zero shapes/frame.
private val ColorOSPageCornerShapes = Array(39) { dp ->
    if (dp == 0) RectangleShape else RoundedCornerShape(dp.dp)
}

/**
 * ColorOS 17 Luminous Rendering Engine page shell driven directly by NavHost's [AnimatedContentScope.transition].
 *
 * While a page is actively entering or exiting:
 * - Morphs its outer frame using pre-allocated rounded card shapes (`38dp -> 0dp`, zero per-frame allocations).
 * - Applies a lightweight, coarsely quantized single-pass Gaussian depth blur (3 fixed steps, capped at `5.dp`)
 *   on exiting/receding layers on Android 12+ via [BlurEffectCache.element] so HWUI stays within the 120Hz budget.
 * - Casts soft elevation shadow only on the entering top card (never on the receding layer), paints a transient
 *   backing so transparent sub-pages never bleed through, and draws a cached Luminous specular edge rim.
 * - At rest (`flight <= 0.01f`), clipping, blur, shadow, scrim, and backing all turn completely off (0ms GPU cost).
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
        label = "coloros_page_depth_blur",
    ) { state ->
        if (state == EnterExitState.PostExit) 1f else 0f
    }

    val surfaceBg = MaterialTheme.colorScheme.background
    val hasCustomWallpaper = UiCustomTheme.applyBgToApp && !UiCustomTheme.customBgPath.isNullOrBlank()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val rimStroke = remember(density) { Stroke(width = with(density) { 1.2.dp.toPx() }) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val f = flightState.value.coerceIn(0f, 1f)
                val dim = exitDepthState.value.coerceIn(0f, 1f)
                val cornerIdx = (38f * f).toInt().coerceIn(0, 38)
                if (cornerIdx > 0) {
                    shape = ColorOSPageCornerShapes[cornerIdx]
                    clip = true
                    // Only the foreground entering card needs a shadow; receding pages sit underneath.
                    shadowElevation = if (dim < 0.05f) (24.dp * f).toPx() else 0f
                } else {
                    shape = RectangleShape
                    clip = false
                    shadowElevation = 0f
                }
                // Coarse 3-step single-pass blur (max 5dp) keeps Luminous depth feel while staying inside 120Hz frame budget.
                renderEffect = if (dim > 0.12f) {
                    val stepDp = when {
                        dim > 0.72f -> 5f
                        dim > 0.42f -> 3.5f
                        else -> 2f
                    }
                    BlurEffectCache.element(stepDp.dp.toPx(), Shader.TileMode.CLAMP)
                } else {
                    null
                }
            }
            .drawBehind {
                val f = flightState.value.coerceIn(0f, 1f)
                if (f > 0.01f) {
                    val maxAlpha = if (hasCustomWallpaper) 0.78f else 1f
                    val backingAlpha = (f * 2.6f).coerceIn(0f, 1f) * maxAlpha
                    drawRect(surfaceBg.copy(alpha = backingAlpha))
                }
            }
            .drawWithContent {
                drawContent()
                val dim = exitDepthState.value.coerceIn(0f, 1f)
                if (dim > 0.01f) {
                    drawRect(Color.Black.copy(alpha = 0.18f * dim))
                }
                val f = flightState.value.coerceIn(0f, 1f)
                if (f > 0.015f) {
                    val cornerPx = (38f * f).dp.toPx()
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.18f * f),
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                        style = rimStroke,
                    )
                }
            },
    ) {
        content()
    }
}

/**
 * Pure GPU-layer ColorOS 17 jelly-pop entrance animation for AlertDialogs/DefaultDialog:
 * springs elastically from 0.80x with a tiny lively overshoot (~1.03x -> 1.0x) without relayout cost.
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
        val t = progress.value.coerceIn(0f, 1.12f)
        alpha = (t * 1.45f).coerceIn(0f, 1f)
        if (!reduced) {
            val s = 0.80f + 0.20f * t
            scaleX = s
            scaleY = s
            translationY = (1f - t) * 14.dp.toPx()
        }
    }
}

/**
 * Pure GPU-layer ColorOS 17 taut elastic micro-zoom for sub-pages (no sluggish One UI vertical list fade).
 * Locks visually to the zooming page card and costs zero frames at rest.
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
        val t = progress.value.coerceIn(0f, 1.06f)
        alpha = (0.82f + 0.18f * t).coerceIn(0f, 1f)
        if (!reduced) {
            val s = 0.96f + 0.04f * t
            scaleX = s
            scaleY = s
        }
    }
}

/**
 * Pure GPU-layer ColorOS 17 elastic whip whenever an in-screen tab or filter [key] changes.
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
        progress.animateTo(
            targetValue = 1f,
            animationSpec = MochyMotionTokens.floatSpec(MochyMotionTokens.TabContentSpring),
        )
    }

    val reduced = AppMotion.isReducedMotion
    this.graphicsLayer {
        val t = progress.value.coerceIn(0f, 1.08f)
        if (kotlin.math.abs(1f - t) > 0.001f) {
            alpha = (0.45f + 0.55f * t).coerceIn(0f, 1f)
            if (!reduced) {
                val s = 0.94f + 0.06f * t
                scaleX = s
                scaleY = s
                translationX = (1f - t) * 36.dp.toPx() * slideDir.value
            }
        }
    }
}
