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
    private inline val isColorOS: Boolean
        get() = AppMotion.motionStyle == com.mochyy.mochymusic.constants.TransitionMotionStyle.COLOROS

    /** Strong UI ease-out adapting between HyperOS Folme and ColorOS Luminous. */
    val EaseOut: CubicBezierEasing
        get() = if (isColorOS) ColorOSEaseOut else HyperOSEaseOut

    private val HyperOSEaseOut: CubicBezierEasing = CubicBezierEasing(0.20f, 1f, 0.32f, 1f)
    private val ColorOSEaseOut: CubicBezierEasing = CubicBezierEasing(0.16f, 1f, 0.28f, 1f)

    /** Smooth on-screen movement / morph curve. */
    val EaseInOut: CubicBezierEasing = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)

    /** Authentic sheet & push-navigation curve. */
    val EaseSheet: CubicBezierEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    private val HyperOSNavPushSpring: SpringSpec<IntOffset> = spring(
        dampingRatio = 0.92f,
        stiffness = 320f,
        visibilityThreshold = IntOffset(1, 1),
    )
    private val ColorOSNavPushSpring: SpringSpec<IntOffset> = spring(
        dampingRatio = 0.84f,
        stiffness = 440f,
        visibilityThreshold = IntOffset(1, 1),
    )

    /** Page transition spring: HyperOS Folme smooth glide or ColorOS snappy elastic. */
    val NavPushSpring: SpringSpec<IntOffset>
        get() = if (isColorOS) ColorOSNavPushSpring else HyperOSNavPushSpring

    private val HyperOSNavDepthSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.94f,
        stiffness = 320f,
        visibilityThreshold = 0.002f,
    )
    private val ColorOSNavDepthSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.85f,
        stiffness = 440f,
        visibilityThreshold = 0.002f,
    )

    /** Synchronized depth, dynamic corner morph & frosted blur spring. */
    val NavDepthSpring: SpringSpec<Float>
        get() = if (isColorOS) ColorOSNavDepthSpring else HyperOSNavDepthSpring

    private val HyperOSOverlayOpenSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.91f,
        stiffness = 310f,
        visibilityThreshold = 0.001f,
    )
    private val ColorOSOverlayOpenSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.80f,
        stiffness = 410f,
        visibilityThreshold = 0.001f,
    )

    /** Player <-> Lyrics / Queue overlay open spring matching active HyperOS or ColorOS preset. */
    val OverlayOpenSpring: SpringSpec<Float>
        get() = if (isColorOS) ColorOSOverlayOpenSpring else HyperOSOverlayOpenSpring

    private val HyperOSOverlayCloseSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.96f,
        stiffness = 350f,
        visibilityThreshold = 0.001f,
    )
    private val ColorOSOverlayCloseSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.88f,
        stiffness = 460f,
        visibilityThreshold = 0.001f,
    )

    /** Player <-> Lyrics / Queue overlay close spring matching active HyperOS or ColorOS preset. */
    val OverlayCloseSpring: SpringSpec<Float>
        get() = if (isColorOS) ColorOSOverlayCloseSpring else HyperOSOverlayCloseSpring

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

    private val HyperOSDockTabPopSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.84f,
        stiffness = 420f,
    )
    private val ColorOSDockTabPopSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.70f,
        stiffness = 460f,
    )

    /** Dock / Library tab chip active pop spring. */
    val DockTabPopSpring: SpringSpec<Float>
        get() = if (isColorOS) ColorOSDockTabPopSpring else HyperOSDockTabPopSpring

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

    private val HyperOSPopupSheetSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.91f,
        stiffness = 350f,
        visibilityThreshold = 0.0005f,
    )
    private val ColorOSPopupSheetSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.84f,
        stiffness = 430f,
        visibilityThreshold = 0.0005f,
    )

    /** Floating popup sheet spring adapting to active motion preset. */
    val PopupSheetSpring: SpringSpec<Float>
        get() = if (isColorOS) ColorOSPopupSheetSpring else HyperOSPopupSheetSpring

    private val HyperOSDialogEnterSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.88f,
        stiffness = 360f,
        visibilityThreshold = 0.001f,
    )
    private val ColorOSDialogEnterSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.70f,
        stiffness = 480f,
        visibilityThreshold = 0.001f,
    )

    /** Dialog entrance spring: HyperOS Alive smooth bloom or ColorOS elastic jelly-pop. */
    val DialogEnterSpring: SpringSpec<Float>
        get() = if (isColorOS) ColorOSDialogEnterSpring else HyperOSDialogEnterSpring

    private val HyperOSTabContentSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.91f,
        stiffness = 360f,
        visibilityThreshold = 0.001f,
    )
    private val ColorOSTabContentSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.78f,
        stiffness = 500f,
        visibilityThreshold = 0.001f,
    )

    /** Directional glide spring for tab/category content switches. */
    val TabContentSpring: SpringSpec<Float>
        get() = if (isColorOS) ColorOSTabContentSpring else HyperOSTabContentSpring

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

    /** Peer top-level tab enter (HyperOS cross-zoom glide or ColorOS elastic zoom). */
    fun navTabEnter(dir: Int): EnterTransition = if (isColorOS) {
        scaleIn(animationSpec = NavDepthSpring, initialScale = 0.92f) +
            slideInHorizontally(animationSpec = NavPushSpring) { dir * (it / 6) } +
            fadeIn(tween(130, easing = EaseOut), initialAlpha = 0.30f)
    } else {
        slideInHorizontally(animationSpec = NavPushSpring) { dir * (it / 7) } +
            scaleIn(animationSpec = NavDepthSpring, initialScale = 0.95f) +
            fadeIn(tween(160, easing = EaseOut), initialAlpha = 0.35f)
    }

    /** Peer top-level tab exit. */
    fun navTabExit(dir: Int): ExitTransition = if (isColorOS) {
        scaleOut(animationSpec = NavDepthSpring, targetScale = 0.92f) +
            slideOutHorizontally(animationSpec = NavPushSpring) { dir * (it / 7) } +
            fadeOut(tween(110, easing = EaseOut))
    } else {
        slideOutHorizontally(animationSpec = NavPushSpring) { dir * (it / 7) } +
            scaleOut(animationSpec = NavDepthSpring, targetScale = 0.95f) +
            fadeOut(tween(140, easing = EaseOut))
    }

    /** Hierarchical forward push enter. */
    fun navPushEnter(): EnterTransition = if (isColorOS) {
        scaleIn(animationSpec = NavDepthSpring, initialScale = 0.88f) +
            slideInHorizontally(animationSpec = NavPushSpring) { (it * 38) / 100 } +
            fadeIn(tween(110, easing = EaseOut), initialAlpha = 0.25f)
    } else {
        slideInHorizontally(animationSpec = NavPushSpring) { (it * 60) / 100 } +
            scaleIn(animationSpec = NavDepthSpring, initialScale = 0.94f) +
            fadeIn(tween(150, easing = EaseOut), initialAlpha = 0.45f)
    }

    /** Hierarchical forward push exit. */
    fun navPushExit(): ExitTransition = if (isColorOS) {
        scaleOut(animationSpec = NavDepthSpring, targetScale = 0.88f) +
            slideOutHorizontally(animationSpec = NavPushSpring) { -(it / 8) } +
            fadeOut(tween(180, easing = EaseOut), targetAlpha = 0.78f)
    } else {
        slideOutHorizontally(animationSpec = NavPushSpring) { -(it * 22) / 100 } +
            scaleOut(animationSpec = NavDepthSpring, targetScale = 0.91f) +
            fadeOut(tween(240, easing = EaseOut), targetAlpha = 0.76f)
    }

    /** Hierarchical back pop enter. */
    fun navPopEnter(): EnterTransition = if (isColorOS) {
        scaleIn(animationSpec = NavDepthSpring, initialScale = 0.88f) +
            slideInHorizontally(animationSpec = NavPushSpring) { -(it / 8) } +
            fadeIn(tween(180, easing = EaseOut), initialAlpha = 0.78f)
    } else {
        slideInHorizontally(animationSpec = NavPushSpring) { -(it * 22) / 100 } +
            scaleIn(animationSpec = NavDepthSpring, initialScale = 0.91f) +
            fadeIn(tween(240, easing = EaseOut), initialAlpha = 0.76f)
    }

    /** Hierarchical back pop exit. */
    fun navPopExit(): ExitTransition = if (isColorOS) {
        scaleOut(animationSpec = NavDepthSpring, targetScale = 0.88f) +
            slideOutHorizontally(animationSpec = NavPushSpring) { (it * 44) / 100 } +
            fadeOut(tween(160, easing = EaseOut), targetAlpha = 0f)
    } else {
        slideOutHorizontally(animationSpec = NavPushSpring) { (it * 65) / 100 } +
            scaleOut(animationSpec = NavDepthSpring, targetScale = 0.94f) +
            fadeOut(tween(210, easing = EaseOut), targetAlpha = 0.10f)
    }

    /** Detail/cover route enter. */
    fun navCoverEnter(): EnterTransition = if (isColorOS) {
        scaleIn(animationSpec = NavDepthSpring, initialScale = 0.86f) +
            fadeIn(tween(140, easing = EaseOut), initialAlpha = 0.25f)
    } else {
        scaleIn(animationSpec = NavDepthSpring, initialScale = 0.89f) +
            fadeIn(tween(180, easing = EaseOut), initialAlpha = 0.30f)
    }

    /** Search route enter/exit. */
    fun navSearchEnter(): EnterTransition = if (isColorOS) {
        scaleIn(animationSpec = NavDepthSpring, initialScale = 0.90f) +
            slideInVertically(animationSpec = NavPushSpring) { it / 16 } +
            fadeIn(tween(130, easing = EaseOut), initialAlpha = 0.30f)
    } else {
        slideInVertically(animationSpec = NavPushSpring) { it / 14 } +
            scaleIn(animationSpec = NavDepthSpring, initialScale = 0.93f) +
            fadeIn(tween(160, easing = EaseOut), initialAlpha = 0.35f)
    }

    fun navSearchExit(): ExitTransition = if (isColorOS) {
        scaleOut(animationSpec = NavDepthSpring, targetScale = 0.90f) +
            slideOutVertically(animationSpec = NavPushSpring) { it / 18 } +
            fadeOut(tween(120, easing = EaseOut))
    } else {
        slideOutVertically(animationSpec = NavPushSpring) { it / 16 } +
            scaleOut(animationSpec = NavDepthSpring, targetScale = 0.93f) +
            fadeOut(tween(140, easing = EaseOut))
    }

    fun popupEnter(): EnterTransition =
        if (!AppMotion.appTransitionsActive) {
            fadeIn(tween(ReducedMotionCrossfadeMillis, easing = EaseOut))
        } else {
            fadeIn(tween(if (isColorOS) 140 else 160, easing = EaseOut)) +
                scaleIn(
                    animationSpec = PopupSheetSpring,
                    initialScale = PopupInitialScale,
                )
        }

    fun popupExit(): ExitTransition =
        if (!AppMotion.appTransitionsActive) {
            fadeOut(tween(ReducedMotionCrossfadeMillis, easing = EaseOut))
        } else {
            val dur = if (isColorOS) 130 else 140
            fadeOut(tween(dur, easing = EaseOut)) +
                scaleOut(
                    animationSpec = tween(dur, easing = EaseOut),
                    targetScale = PopupInitialScale,
                )
        }
}

// Pre-allocated quantized corner shapes (0dp..38dp in 1dp steps) so 90Hz/120Hz transitions allocate zero shapes/frame.
private val TransitionPageCornerShapes = Array(39) { dp ->
    if (dp == 0) RectangleShape else RoundedCornerShape(dp.dp)
}

/** Returns a pre-allocated [RoundedCornerShape] for [cornerDp] (0..38) or [RectangleShape] at 0. */
internal fun transitionCornerShape(cornerDp: Int): androidx.compose.ui.graphics.Shape =
    TransitionPageCornerShapes[cornerDp.coerceIn(0, 38)]

/**
 * Dynamic-corner page transition shell driven directly by NavHost's [AnimatedContentScope.transition].
 * Automatically adapts between HyperOS (30dp rounded frosted sheet, 4dp blur, 22% veil) and
 * ColorOS (38dp floating glass card, 5dp blur, crisp 18% Luminous rim), and turns off cleanly
 * when the App Transitions toggle is disabled.
 */
@Composable
fun ColorOSPageTransitionShell(
    transition: Transition<EnterExitState>,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (!enabled || !AppMotion.appTransitionsActive) {
        content()
        return
    }

    val isColorOS = AppMotion.motionStyle == com.mochyy.mochymusic.constants.TransitionMotionStyle.COLOROS
    val maxCornerDp = if (isColorOS) 38f else 30f
    val maxBlurDp = if (isColorOS) 5f else 4f
    val dimAlpha = if (isColorOS) 0.18f else 0.22f
    val rimAlpha = if (isColorOS) 0.18f else 0.12f

    val flightState = transition.animateFloat(
        transitionSpec = { MochyMotionTokens.NavDepthSpring },
        label = "app_page_flight",
    ) { state ->
        if (state == EnterExitState.Visible) 0f else 1f
    }

    val exitDepthState = transition.animateFloat(
        transitionSpec = { MochyMotionTokens.NavDepthSpring },
        label = "app_page_depth_blur",
    ) { state ->
        if (state == EnterExitState.PostExit) 1f else 0f
    }

    val surfaceBg = MaterialTheme.colorScheme.background
    val hasCustomWallpaper = UiCustomTheme.applyBgToApp && !UiCustomTheme.customBgPath.isNullOrBlank()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val rimStroke = remember(density) { Stroke(width = with(density) { 1.dp.toPx() }) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val f = flightState.value.coerceIn(0f, 1f)
                val dim = exitDepthState.value.coerceIn(0f, 1f)
                val cornerIdx = (maxCornerDp * f).toInt().coerceIn(0, 38)
                if (cornerIdx > 0) {
                    shape = transitionCornerShape(cornerIdx)
                    clip = true
                    shadowElevation = if (dim < 0.05f) (22.dp * f).toPx() else 0f
                } else {
                    shape = RectangleShape
                    clip = false
                    shadowElevation = 0f
                }
                renderEffect = if (dim > 0.14f) {
                    val stepDp = when {
                        dim > 0.72f -> maxBlurDp
                        dim > 0.42f -> maxBlurDp * 0.65f
                        else -> maxBlurDp * 0.35f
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
                    val backingAlpha = (f * 2.5f).coerceIn(0f, 1f) * maxAlpha
                    drawRect(surfaceBg.copy(alpha = backingAlpha))
                }
            }
            .drawWithContent {
                drawContent()
                val dim = exitDepthState.value.coerceIn(0f, 1f)
                if (dim > 0.01f) {
                    drawRect(Color.Black.copy(alpha = dimAlpha * dim))
                }
                val f = flightState.value.coerceIn(0f, 1f)
                if (f > 0.015f) {
                    val cornerPx = (maxCornerDp * f).dp.toPx()
                    drawRoundRect(
                        color = Color.White.copy(alpha = rimAlpha * f),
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
 * Pure GPU-layer dialog entrance animation adapting between HyperOS Alive bloom and ColorOS jelly-pop.
 */
fun Modifier.dialogPopEntrance(): Modifier = composed {
    if (!AppMotion.enabled || !AppMotion.appTransitionsEnabled) return@composed this
    val isColorOS = AppMotion.motionStyle == com.mochyy.mochymusic.constants.TransitionMotionStyle.COLOROS
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = MochyMotionTokens.floatSpec(MochyMotionTokens.DialogEnterSpring),
        )
    }
    val reduced = AppMotion.isReducedMotion
    this.graphicsLayer {
        val t = progress.value.coerceIn(0f, if (isColorOS) 1.12f else 1.04f)
        alpha = (t * 1.4f).coerceIn(0f, 1f)
        if (!reduced) {
            val baseScale = if (isColorOS) 0.80f else 0.86f
            val s = baseScale + (1f - baseScale) * t
            scaleX = s
            scaleY = s
            translationY = (1f - t) * (if (isColorOS) 14.dp else 12.dp).toPx()
        }
    }
}

/**
 * Pure GPU-layer sub-page entrance bloom (respects App Transitions toggle and active motion style).
 */
fun Modifier.pageContentEntrance(): Modifier = composed {
    if (!AppMotion.enabled || !AppMotion.appTransitionsEnabled) return@composed this
    val isColorOS = AppMotion.motionStyle == com.mochyy.mochymusic.constants.TransitionMotionStyle.COLOROS
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = MochyMotionTokens.floatSpec(MochyMotionTokens.TabContentSpring),
        )
    }
    val reduced = AppMotion.isReducedMotion
    this.graphicsLayer {
        val t = progress.value.coerceIn(0f, 1.05f)
        alpha = (0.78f + 0.22f * t).coerceIn(0f, 1f)
        if (!reduced) {
            val baseScale = if (isColorOS) 0.96f else 0.975f
            val s = baseScale + (1f - baseScale) * t
            scaleX = s
            scaleY = s
            if (!isColorOS) {
                translationY = (1f - t) * 8.dp.toPx()
            }
        }
    }
}

/**
 * Pure GPU-layer directional glide whenever an in-screen tab or filter [key] changes.
 * Skips the initial composition so initial screen load stays instant.
 */
fun Modifier.directionalContentTransition(
    key: Any?,
    direction: Int = 1,
): Modifier = composed {
    if (!AppMotion.enabled || !AppMotion.appTransitionsEnabled) return@composed this
    val isColorOS = AppMotion.motionStyle == com.mochyy.mochymusic.constants.TransitionMotionStyle.COLOROS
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
            alpha = (0.40f + 0.60f * t).coerceIn(0f, 1f)
            if (!reduced) {
                val baseScale = if (isColorOS) 0.94f else 0.97f
                val s = baseScale + (1f - baseScale) * t
                scaleX = s
                scaleY = s
                val travel = if (isColorOS) 36.dp else 26.dp
                translationX = (1f - t) * travel.toPx() * slideDir.value
            }
        }
    }
}
