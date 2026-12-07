// the lit tab's pill: one shape that stretches from tab to tab, lifts while a finger is on the bar and follows it across, drawn by mochy or by a look's glass

package com.mochyy.mochymusic.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.ui.theme.LookShapes
import com.mochyy.mochymusic.ui.theme.LookTheme
import com.mochyy.mochymusic.ui.utils.MochyMotionTokens
import com.mochyy.mochymusic.ui.utils.smoothFrames
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sign

// iOS 26 concentric pill inset inside the 64dp capsule (4.5dp all around)
private val NavHighlightInset = 4.5.dp

// room between adjacent pill slots
private val NavHighlightGap = 4.dp

// half the gap is the row's padding and half is inside each slot, so the pill sits evenly from ends, top and bottom
internal val NavRowPadding = NavHighlightInset - NavHighlightGap / 2

// Expressive iOS 26 Liquid Glass droplet springs: front edge shoots forward elastically while back edge stretches smoothly behind
private val NavHighlightLead = MochyMotionTokens.DockDropletLeadSpring
private val NavHighlightTrail = MochyMotionTokens.DockDropletTrailSpring

// Direct 1:1 finger tracking while scrubbing across dock buttons (clean lead/trail inertia, zero jiggle)
private val DragLeadSpring = spring<Float>(dampingRatio = 0.92f, stiffness = 1200f)
private val DragTrailSpring = spring<Float>(dampingRatio = 0.88f, stiffness = 440f)

// Smooth lift under a finger into the floating magnifying glass droplet, and poised settle back into the bar
private val PillRise = spring<Float>(dampingRatio = 0.72f, stiffness = 460f)
private val PillSettle = spring<Float>(dampingRatio = 0.86f, stiffness = 320f)
private val ElasticReset = spring<Float>(dampingRatio = 0.86f, stiffness = 360f)

// after a plain tap the tab's own click picks the page; if nothing changes by then, the pill goes back to the lit tab
private const val TapSettleMs = 450L

/** what a look's glass hears about the pill, in the bar's own pixels, read while drawing */
class ChromePill(val rect: Rect, val shown: Float, val lift: Float)

/** where the pill is, in tabs: its back and front edges, how shown it is, and how lifted by a finger */
@Stable
internal class NavPillState(initial: Int) {
    val start = Animatable(initial.coerceAtLeast(0).toFloat())
    val end = Animatable(initial.coerceAtLeast(0).toFloat())
    val shown = Animatable(if (initial >= 0) 1f else 0f)
    val lift = Animatable(0f)

    /** live rubber-band vertical pull in dp (-4..+4) when scrubbing slightly up/down on the dock */
    val verticalPullDp = Animatable(0f)

    /** normalized horizontal drag speed for iOS 26 liquid squash-and-stretch refraction */
    val dragVelocity = Animatable(0f)

    /**
     * How strongly the lifted iOS 26 magnifying glass droplet is currently focused over [tabIndex] (0..1).
     * Read inside graphicsLayer / draw scopes so dragging across dock buttons magnifies each icon at 120fps
     * with zero recompositions.
     */
    fun focusOf(tabIndex: Int): Float {
        val l = lift.value.coerceIn(0f, 1.2f)
        if (l <= 0.01f) return 0f
        val center = (start.value + end.value) * 0.5f
        val dist = abs(center - tabIndex.toFloat())
        val proximity = (1f - (dist / 0.92f)).coerceIn(0f, 1f)
        val smooth = proximity * proximity * (3f - 2f * proximity)
        return (smooth * l).coerceIn(0f, 1.15f)
    }

    /** the pill in the tab row's own pixels, null while hidden */
    fun rect(rowSize: Size, tabCount: Int, density: Density): Rect? {
        if (tabCount == 0 || shown.value <= 0f) return null
        val slot = rowSize.width / tabCount
        val halfGap = with(density) { NavHighlightGap.toPx() } / 2f
        val inset = with(density) { NavHighlightInset.toPx() }
        // Keep vertical pull cleanly inside the unclipped lens stage margin
        val pullY = with(density) { verticalPullDp.value.coerceIn(-3.0f, 3.0f).dp.toPx() }
        // Always order lo <= hi so fast back-and-forth swipe reversals never invert or hide the pill
        val lo = minOf(start.value, end.value)
        val hi = maxOf(start.value, end.value)
        return Rect(
            left = lo * slot + halfGap,
            top = inset + pullY,
            right = (hi + 1f) * slot - halfGap,
            bottom = rowSize.height - inset + pullY,
        )
    }

    /** the pill as a bar's glass sees it, for a row sitting [rowPadding] in from both of the bar's ends */
    fun forGlass(barSize: Size, rowPadding: Float, tabCount: Int, density: Density): ChromePill? {
        val rect = rect(Size(barSize.width - rowPadding * 2f, barSize.height), tabCount, density) ?: return null
        return ChromePill(rect.translate(rowPadding, 0f), shown.value, lift.value)
    }

    // the new tab's page is built on the frame the pill is moving, so its springs run on capped frames and glide through that instead of jumping
    suspend fun moveTo(target: Float) = smoothFrames {
        val movingRight = target > (start.value + end.value) / 2f
        val leadSpec = MochyMotionTokens.floatSpec(NavHighlightLead)
        val trailSpec = MochyMotionTokens.floatSpec(NavHighlightTrail)
        launch { start.animateTo(target, if (movingRight) trailSpec else leadSpec) }
        end.animateTo(target, if (movingRight) leadSpec else trailSpec)
    }

    // Direct elastic follow while a finger actively scrubs across dock buttons
    suspend fun dragTo(target: Float) = coroutineScope {
        val movingRight = target > (start.value + end.value) / 2f
        launch { start.animateTo(target, if (movingRight) DragTrailSpring else DragLeadSpring) }
        end.animateTo(target, if (movingRight) DragLeadSpring else DragTrailSpring)
    }
}

/** the pill for a bar, following [selectedIndex]: it fades out when no tab is lit and back in where it belongs */
@Composable
internal fun rememberNavPill(selectedIndex: Int): NavPillState {
    val pill = remember { NavPillState(selectedIndex) }
    LaunchedEffect(selectedIndex) {
        val fadeSpec = MochyMotionTokens.floatSpec(tween(180))
        if (selectedIndex < 0) {
            smoothFrames { pill.shown.animateTo(0f, fadeSpec) }
            return@LaunchedEffect
        }
        val target = selectedIndex.toFloat()
        // back from no lit tab, it fades in where it belongs rather than sliding over from the old one
        if (pill.shown.value == 0f) {
            pill.start.snapTo(target)
            pill.end.snapTo(target)
        }
        launch { smoothFrames { pill.shown.animateTo(1f, fadeSpec) } }
        pill.moveTo(target)
    }
    return pill
}

private val NavPillRestFillBrush = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.26f),
    0.46f to Color.White.copy(alpha = 0.13f),
    1f to Color.White.copy(alpha = 0.17f),
)

private val NavPillRestRimBrush = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.52f),
    0.5f to Color.White.copy(alpha = 0.12f),
    1f to Color.White.copy(alpha = 0.24f),
)

private var cachedNavRestStrokePx = -1f
private var cachedNavRestStroke = Stroke(2.7f)
private fun navRestStrokeFor(widthPx: Float): Stroke {
    if (widthPx != cachedNavRestStrokePx) {
        cachedNavRestStrokePx = widthPx
        cachedNavRestStroke = Stroke(widthPx)
    }
    return cachedNavRestStroke
}

/** Authentic iOS 26 neutral crystal Liquid Glass lens pill behind the lit/scrubbed tab; drawn in drawBehind with 0 recompositions and 0 RenderEffect rebuilds */
internal fun Modifier.navHighlight(pill: NavPillState, tabCount: Int, drawn: () -> Boolean = { true }): Modifier = drawBehind {
    if (!drawn()) return@drawBehind
    val rect = pill.rect(size, tabCount, this) ?: return@drawBehind
    val lift = pill.lift.value.coerceIn(0f, 1.25f)
    val shown = pill.shown.value.coerceIn(0f, 1f)
    if (shown <= 0.005f) return@drawBehind

    val line = LookTheme.line
    val outlineWidth = LookTheme.outline.toPx()
    if (line != null && outlineWidth > 0f) {
        val grow = lift * 3.dp.toPx()
        val corner = if (LookShapes.square) 0f else rect.height / 2f + grow
        // a theme that draws things as lines gets the lit tab as a box round it, kept inside so the bar's clip can't shave it
        drawRoundRect(
            color = line,
            topLeft = Offset(rect.left - grow + outlineWidth / 2f, rect.top - grow + outlineWidth / 2f),
            size = Size(rect.width + grow * 2f - outlineWidth, rect.height + grow * 2f - outlineWidth),
            cornerRadius = CornerRadius(corner),
            style = Stroke(outlineWidth),
            alpha = shown,
        )
        return@drawBehind
    }

    val vel = abs(pill.dragVelocity.value).coerceIn(0f, 1.2f)
    // Keep active / dragged pill at exact concentric inset bounds without zooming or expanding on press
    val stretch = abs(pill.end.value - pill.start.value).coerceIn(0f, 1.0f)
    val energy = (lift * 0.45f + stretch * 0.25f + vel * 0.18f).coerceIn(0f, 0.85f)
    val topLeft = Offset(rect.left, rect.top)
    val pillSize = Size(rect.width, rect.height)
    val cr = CornerRadius(if (LookShapes.square) 0f else pillSize.height / 2f)
    val atRest = energy < 0.01f

    // 1. Neutral iOS 26 / ColorOS 17 crystal frosted glass interior (zero-alloc cached brush at rest)
    val fillBrush = if (atRest) {
        NavPillRestFillBrush
    } else {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = (0.26f + 0.16f * energy).coerceAtMost(0.46f)),
            0.46f to Color.White.copy(alpha = (0.13f + 0.08f * energy).coerceAtMost(0.25f)),
            1f to Color.White.copy(alpha = (0.17f + 0.10f * energy).coerceAtMost(0.32f)),
            startY = topLeft.y,
            endY = topLeft.y + pillSize.height,
        )
    }
    drawRoundRect(
        brush = fillBrush,
        topLeft = topLeft,
        size = pillSize,
        cornerRadius = cr,
        alpha = shown,
    )

    // 2. Inner top caustic sheen only when lifted under a finger (skips radial shader at rest)
    if (lift > 0.02f) {
        val causticAlpha = (0.22f * lift).coerceAtMost(0.28f)
        drawRoundRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = causticAlpha),
                    Color.Transparent,
                ),
                center = Offset(topLeft.x + pillSize.width * 0.5f, topLeft.y + pillSize.height * 0.22f),
                radius = pillSize.width * 0.65f,
            ),
            topLeft = topLeft,
            size = pillSize,
            cornerRadius = cr,
            alpha = shown,
        )
    }

    // 3. Top-lit Fresnel specular rim (cached brush & stroke at rest)
    val strokePx = if (atRest) 0.9.dp.toPx() else (0.9.dp + 0.4.dp * lift.coerceIn(0f, 1f)).toPx()
    val halfStroke = strokePx / 2f
    val rimBrush = if (atRest) {
        NavPillRestRimBrush
    } else {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = (0.52f + 0.30f * energy).coerceAtMost(0.86f)),
            0.5f to Color.White.copy(alpha = (0.12f + 0.08f * energy).coerceAtMost(0.24f)),
            1f to Color.White.copy(alpha = (0.24f + 0.18f * energy).coerceAtMost(0.48f)),
            startY = topLeft.y,
            endY = topLeft.y + pillSize.height,
        )
    }
    drawRoundRect(
        brush = rimBrush,
        topLeft = Offset(topLeft.x + halfStroke, topLeft.y + halfStroke),
        size = Size((pillSize.width - strokePx).coerceAtLeast(0f), (pillSize.height - strokePx).coerceAtLeast(0f)),
        cornerRadius = CornerRadius((cr.x - halfStroke).coerceAtLeast(0f)),
        style = if (atRest) navRestStrokeFor(strokePx) else Stroke(strokePx),
        alpha = shown,
    )
}

// iOS-style rubber-band resistance when pulling past the first or last dock button
private fun rubberBandSlot(raw: Float, maxSlot: Float): Float = when {
    raw < 0f -> -0.26f * (1f - 1f / (1f + (-raw) * 2.2f))
    raw > maxSlot -> maxSlot + 0.26f * (1f - 1f / (1f + (raw - maxSlot) * 2.2f))
    else -> raw
}

// Rubber-band vertical pull in dp (-4..+4) while holding & scrubbing on the dock
private fun rubberBandVerticalDp(dyPx: Float, density: Float): Float {
    val dyDp = dyPx / density.coerceAtLeast(1f)
    val mag = abs(dyDp)
    return sign(dyDp) * 4.2f * (1f - 1f / (1f + mag * 0.06f))
}

// Continuous 120Hz Liquid Glass dock scrub gesture: holding lifts the magnifying crystal droplet
// over the tabs; sliding sideways tracks 1:1 with a single frame-synced lead/trail physics loop
// (zero coroutine thrashing per move event), rubber-bands at edges, ticks haptically across tabs,
// and snaps smoothly into the released tab.
private fun Modifier.navPillGesture(
    pill: NavPillState,
    tabCount: Int,
    selectedIndex: () -> Int,
    enabled: () -> Boolean,
    haptic: HapticFeedback,
    onSwipeDown: (() -> Unit)?,
    onPick: (Int) -> Unit,
): Modifier = pointerInput(pill, tabCount) {
    if (tabCount == 0) return@pointerInput
    val maxSlot = (tabCount - 1).toFloat()
    var moveJob: Job? = null
    var liftJob: Job? = null
    var settleJob: Job? = null
    coroutineScope {
        // If pointerInput restarted mid-drag (e.g., tabCount changed), reset any lingering lift/pull.
        if (pill.lift.targetValue != 0f || pill.verticalPullDp.targetValue != 0f || pill.dragVelocity.targetValue != 0f) {
            liftJob?.cancel()
            liftJob = launch { smoothFrames { pill.lift.animateTo(0f, PillSettle) } }
            launch { pill.verticalPullDp.animateTo(0f, ElasticReset) }
            launch { pill.dragVelocity.animateTo(0f, ElasticReset) }
        }
        var inGesture = false
        try {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (!enabled() || size.width <= 0) return@awaitEachGesture
                settleJob?.cancel()
                val slot = size.width.toFloat() / tabCount
                fun rawSlotAt(x: Float) = x / slot - 0.5f

                val startRaw = rawSlotAt(down.position.x)
                var lastHovered = startRaw.roundToInt().coerceIn(0, tabCount - 1)
                var targetSlot = lastHovered.toFloat()
                var targetPullDp = 0f
                var targetVelNorm = 0f
                var dragLoopActive = true
                inGesture = true

                // Hold (>= 95ms) or horizontal scrub raises the foreground iOS 26 magnifying glass droplet;
                // quick single taps stay crisp without a sudden zoom flash.
                liftJob?.cancel()
                liftJob = launch {
                    delay(95L)
                    smoothFrames { pill.lift.animateTo(1f, PillRise) }
                }

                // Single continuous display-rate physics loop while finger is down:
                // leading edge hugs finger ~1:1 while trailing edge stretches smoothly behind.
                moveJob?.cancel()
                moveJob = launch {
                    var lastNanos = 0L
                    while (dragLoopActive) {
                        val now = withFrameNanos { it }
                        val dt = if (lastNanos == 0L) 0.016f else ((now - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.025f)
                        lastNanos = now
                        val curStart = pill.start.value
                        val curEnd = pill.end.value
                        val center = (curStart + curEnd) * 0.5f
                        val movingRight = targetSlot >= center
                        val leadAlpha = 1f - exp(-30f * dt)
                        val trailAlpha = 1f - exp(-15f * dt)
                        val nextStart = curStart + (targetSlot - curStart) * (if (movingRight) trailAlpha else leadAlpha)
                        val nextEnd = curEnd + (targetSlot - curEnd) * (if (movingRight) leadAlpha else trailAlpha)
                        val pullAlpha = 1f - exp(-22f * dt)
                        val nextPull = pill.verticalPullDp.value + (targetPullDp - pill.verticalPullDp.value) * pullAlpha
                        val velAlpha = 1f - exp(-16f * dt)
                        val nextVel = pill.dragVelocity.value + (targetVelNorm - pill.dragVelocity.value) * velAlpha
                        targetVelNorm *= exp(-12f * dt)

                        pill.start.snapTo(nextStart)
                        pill.end.snapTo(nextEnd)
                        pill.verticalPullDp.snapTo(nextPull)
                        pill.dragVelocity.snapTo(nextVel)
                    }
                }

                var dragging = false
                var swipedDown = false
                var lifted = false
                var travelX = 0f
                var totalDy = 0f
                var x = down.position.x
                // Fast drag engagement so sliding across tabs immediately grabs the magnifying glass lens
                val dragThreshold = viewConfiguration.touchSlop * 0.35f
                val swipeCollapsePx = 28.dp.toPx()

                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        lifted = event.type == PointerEventType.Release || change.changedToUpIgnoreConsumed()
                        if (dragging || swipedDown) change.consume()
                        break
                    }
                    val delta = change.positionChange()
                    travelX += abs(delta.x)
                    totalDy += delta.y
                    x = change.position.x

                    if (swipedDown) {
                        change.consume()
                        continue
                    }

                    // Deliberate downward swipe on the expanded 4-tab dock collapses it into the 2 Liquid Glass orbs
                    if (!dragging && onSwipeDown != null && totalDy > swipeCollapsePx && totalDy > travelX * 1.4f) {
                        swipedDown = true
                        change.consume()
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSwipeDown()
                        continue
                    }

                    if (!dragging && travelX > dragThreshold) {
                        dragging = true
                        if (pill.lift.targetValue < 1f) {
                            liftJob?.cancel()
                            liftJob = launch { smoothFrames { pill.lift.animateTo(1f, PillRise) } }
                        }
                    }
                    if (dragging) {
                        // Consuming moves cancels the underlying tab's own clickable press so a drag never double-fires a tap
                        change.consume()
                        val raw = rawSlotAt(x)
                        targetSlot = rubberBandSlot(raw, maxSlot)
                        val hovered = raw.roundToInt().coerceIn(0, tabCount - 1)
                        if (hovered != lastHovered) {
                            lastHovered = hovered
                            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                        targetVelNorm = (delta.x / slot.coerceAtLeast(1f) * 3.0f).coerceIn(-1f, 1f)
                        targetPullDp = rubberBandVerticalDp(totalDy, density).coerceIn(-3.0f, 3.0f)
                    }
                }
                dragLoopActive = false
                inGesture = false

                // Finger lifted or gesture ended normally: softly settle lens back into dock & reset elastic offsets
                moveJob?.cancel()
                liftJob?.cancel()
                liftJob = launch { smoothFrames { pill.lift.animateTo(0f, PillSettle) } }
                launch { pill.verticalPullDp.animateTo(0f, ElasticReset) }
                launch { pill.dragVelocity.animateTo(0f, ElasticReset) }

                if (swipedDown) {
                    val lit = selectedIndex()
                    if (lit in 0 until tabCount) {
                        moveJob = launch { pill.moveTo(lit.toFloat()) }
                    }
                    return@awaitEachGesture
                }

                val target = rawSlotAt(x).roundToInt().coerceIn(0, tabCount - 1)
                if (dragging && lifted) {
                    moveJob = launch { pill.moveTo(target.toFloat()) }
                    if (target != selectedIndex()) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onPick(target)
                } else if (dragging) {
                    // Drag was cancelled before a clean lift: snap pill back to currently selected tab without switching
                    val lit = selectedIndex()
                    if (lit in 0 until tabCount) {
                        moveJob = launch { pill.moveTo(lit.toFloat()) }
                    }
                } else if (lifted && abs(totalDy) > viewConfiguration.touchSlop && abs(totalDy) <= size.height * 0.85f) {
                    // Finger wiggled vertically past touchSlop (cancelling NavTab.clickable) but released cleanly on the dock
                    moveJob = launch { pill.moveTo(target.toFloat()) }
                    onPick(target)
                } else {
                    moveJob = launch { pill.moveTo(target.toFloat()) }
                    settleJob = launch {
                        delay(TapSettleMs)
                        val lit = selectedIndex()
                        if (lit >= 0 && lit != target) pill.moveTo(lit.toFloat())
                    }
                }
            }
        } finally {
            if (inGesture) {
                // Cancelled mid-drag (e.g., tabCount changed or dock disposed): snap cleanly back to rest
                moveJob?.cancel()
                liftJob?.cancel()
                withContext(NonCancellable) {
                    pill.lift.snapTo(0f)
                    pill.verticalPullDp.snapTo(0f)
                    pill.dragVelocity.snapTo(0f)
                    val lit = selectedIndex()
                    if (lit in 0 until tabCount) {
                        pill.start.snapTo(lit.toFloat())
                        pill.end.snapTo(lit.toFloat())
                    }
                }
            }
        }
    }
}

/** lifts the iOS 27 Liquid Glass pill under a finger and lets it scrub smoothly across all dock tabs, picking the one released on with [onPick] */
@Composable
internal fun Modifier.navPillDrag(
    pill: NavPillState,
    tabCount: Int,
    selectedIndex: Int,
    enabled: () -> Boolean = { true },
    onSwipeDown: (() -> Unit)? = null,
    onPick: (Int) -> Unit,
): Modifier {
    val lit by rememberUpdatedState(selectedIndex)
    val isEnabled by rememberUpdatedState(enabled)
    val swipeDown by rememberUpdatedState(onSwipeDown)
    val pick by rememberUpdatedState(onPick)
    val haptic = LocalHapticFeedback.current
    return navPillGesture(
        pill = pill,
        tabCount = tabCount,
        selectedIndex = { lit },
        enabled = { isEnabled() },
        haptic = haptic,
        onSwipeDown = { swipeDown?.invoke() },
    ) { pick(it) }
}
