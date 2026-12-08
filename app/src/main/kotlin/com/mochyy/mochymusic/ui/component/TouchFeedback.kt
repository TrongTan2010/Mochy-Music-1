// TouchFeedback.kt

package com.mochyy.mochymusic.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.ui.theme.LookTheme
import com.mochyy.mochymusic.ui.theme.flickerOf
import com.mochyy.mochymusic.ui.utils.AppMotion
import com.mochyy.mochymusic.ui.utils.MochyMotionTokens
import kotlinx.coroutines.launch

/** Luminous soft touch wash on pressed cards and rows */
val HighlightColor = Color.White.copy(alpha = 0.14f)

private val PressRimBrush = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.38f),
    0.45f to Color.White.copy(alpha = 0.08f),
    1f to Color.White.copy(alpha = 0.12f),
)

// a soft rounded box that fades in behind whatever is pressed in place of material's square ripple, darwn under the content so nothing gets clipped and it can spill past the bounds or sit inside them so a card or row gets some room around it
@Immutable
class RoundedHighlight(
    private val cornerRadius: Dp,
    private val spillX: Dp = 0.dp,
    private val spillY: Dp = 0.dp,
    private val color: Color = HighlightColor,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        RoundedHighlightNode(interactionSource, cornerRadius, spillX, spillY, color)

    override fun equals(other: Any?): Boolean =
        other is RoundedHighlight &&
            other.cornerRadius == cornerRadius &&
            other.spillX == spillX &&
            other.spillY == spillY &&
            other.color == color

    override fun hashCode(): Int {
        var result = cornerRadius.hashCode()
        result = 31 * result + spillX.hashCode()
        result = 31 * result + spillY.hashCode()
        result = 31 * result + color.hashCode()
        return result
    }
}

private class RoundedHighlightNode(
    private val interactionSource: InteractionSource,
    private val cornerRadius: Dp,
    private val spillX: Dp,
    private val spillY: Dp,
    private val color: Color,
) : Modifier.Node(), DrawModifierNode {
    private val strength = Animatable(0f)
    private val pressScale = Animatable(1f)
    private var isFocused = false
    private var cachedStrokePx = -1f
    private var cachedStroke = Stroke(3f)

    override fun onAttach() {
        coroutineScope.launch {
            val presses = ArrayList<PressInteraction.Press>()
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> presses.add(interaction)
                    is PressInteraction.Release -> presses.remove(interaction.press)
                    is PressInteraction.Cancel -> presses.remove(interaction.press)
                    // the tv remote resting on it keeps the box lit, so people can see where they are
                    is FocusInteraction.Focus -> isFocused = true
                    is FocusInteraction.Unfocus -> isFocused = false
                    else -> return@collect
                }
                if (presses.isNotEmpty() || isFocused) {
                    launch { strength.animateTo(1f, tween(55, easing = MochyMotionTokens.EaseOut)) }
                    if (presses.isNotEmpty() && !isFocused && !AppMotion.isReducedMotion) {
                        launch { pressScale.animateTo(0.945f, MochyMotionTokens.TactilePressSpring) }
                    }
                } else {
                    launch {
                        // a quick tap lets go before the box has shown at all, so flash it first
                        if (strength.value < 0.85f) strength.animateTo(1f, tween(45, easing = MochyMotionTokens.EaseOut))
                        strength.animateTo(0f, tween(240, easing = MochyMotionTokens.EaseOut))
                    }
                    if (!AppMotion.isReducedMotion) {
                        launch {
                            if (pressScale.value > 0.965f) {
                                pressScale.animateTo(0.945f, tween(40, easing = MochyMotionTokens.EaseOut))
                            }
                            pressScale.animateTo(1f, MochyMotionTokens.TactileBounceSpring)
                        }
                    } else if (pressScale.value != 1f) {
                        launch { pressScale.snapTo(1f) }
                    }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val s = strength.value
        val flash = if (LookTheme.flickerPress) LookTheme.press else null
        val sc = if (!isFocused && !AppMotion.isReducedMotion && flash == null) pressScale.value else 1f
        if (s <= 0f && sc == 1f) {
            drawContent()
            return
        }
        scale(sc) {
            if (s > 0f) {
                val dx = spillX.toPx()
                val dy = spillY.toPx()
                val topLeft = Offset(-dx, -dy)
                val rectSize = Size(size.width + dx * 2f, size.height + dy * 2f)
                if (flash != null) {
                    // a look theme's tap: a square flash in its own colour that catches and drops like an old screen on the way in and out
                    drawRect(
                        color = flash.copy(alpha = FlickerFlashAlpha * flickerOf(s)),
                        topLeft = topLeft,
                        size = rectSize,
                    )
                } else {
                    val radius = CornerRadius(cornerRadius.toPx())
                    drawRoundRect(
                        color = color.copy(alpha = color.alpha * s),
                        topLeft = topLeft,
                        size = rectSize,
                        cornerRadius = radius,
                    )
                    // crisp top-lit luminous rim on press (GPU-only, zero per-frame allocations)
                    val strokePx = 1.dp.toPx()
                    if (strokePx != cachedStrokePx) {
                        cachedStrokePx = strokePx
                        cachedStroke = Stroke(strokePx)
                    }
                    drawRoundRect(
                        brush = PressRimBrush,
                        topLeft = topLeft,
                        size = rectSize,
                        cornerRadius = radius,
                        style = cachedStroke,
                        alpha = s,
                    )
                }
            }
            this@draw.drawContent()
        }
    }
}

// strong enough to read as the screen lighting up under the finger, faint enough that the words stay readable
private const val FlickerFlashAlpha = 0.34f

/** the highlight every plain tap gets while a look's theme flickers them, mochy's own rows already flicker through [RoundedHighlight] */
val FlickerTap: IndicationNodeFactory = RoundedHighlight(cornerRadius = 0.dp)

/** a soft wash and a thin outline on whatever the tv remote rests on, fingers never focus so phones never see it */
object RemoteFocus : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = RemoteFocusNode(interactionSource)

    override fun equals(other: Any?): Boolean = other === this

    override fun hashCode(): Int = javaClass.hashCode()
}

private class RemoteFocusNode(private val interactionSource: InteractionSource) : Modifier.Node(), DrawModifierNode {
    private val strength = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                val target = when (interaction) {
                    is FocusInteraction.Focus -> 1f
                    is FocusInteraction.Unfocus -> 0f
                    else -> return@collect
                }
                launch { strength.animateTo(target, tween(if (target > 0f) 120 else 200)) }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val s = strength.value
        if (s <= 0f) return
        // round enough to hug a circle icon, capped so a big card keeps roughly its own corners
        val corner = CornerRadius(minOf(size.minDimension / 2f, RemoteFocusCorner.toPx()))
        drawRoundRect(color = Color.White.copy(alpha = 0.16f * s), cornerRadius = corner)
        val stroke = RemoteFocusStroke.toPx()
        drawRoundRect(
            color = Color.White.copy(alpha = 0.85f * s),
            topLeft = Offset(stroke / 2f, stroke / 2f),
            size = Size(size.width - stroke, size.height - stroke),
            cornerRadius = corner,
            style = Stroke(stroke),
        )
    }
}

private val RemoteFocusCorner = 20.dp
private val RemoteFocusStroke = 2.dp

/** a backdrop that still catches taps but never takes the tv remote's focus, or it swallows the first press */
fun Modifier.backdropClick(onClick: () -> Unit = {}): Modifier =
    focusProperties { canFocus = false }.clickable(interactionSource = null, indication = null, onClick = onClick)

// squishes under the finger and springs back with a little overshoot, a quick tap inside a list reports its press and release together so the release plays the squish first when it never showed
@Composable
fun Modifier.pressBounce(
    interactionSource: InteractionSource,
    pressedScale: Float = MochyMotionTokens.TactilePressedScale,
    haptic: Boolean = true,
): Modifier {
    val scale = remember { Animatable(1f) }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(interactionSource, pressedScale, haptic) {
        var pressed = 0
        interactionSource.interactions.collect { interaction ->
            if (AppMotion.isReducedMotion) {
                if (scale.value != 1f) scale.snapTo(1f)
                if (haptic && interaction is PressInteraction.Press) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                return@collect
            }
            when (interaction) {
                is PressInteraction.Press -> {
                    pressed++
                    if (haptic) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    // Interruptible velocity-preserving spring on pointer-down
                    launch { scale.animateTo(pressedScale, MochyMotionTokens.TactilePressSpring) }
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    pressed = (pressed - 1).coerceAtLeast(0)
                    if (pressed == 0) {
                        launch {
                            if (scale.value > pressedScale + 0.02f) {
                                scale.animateTo(pressedScale, tween(40, easing = MochyMotionTokens.EaseOut))
                            }
                            scale.animateTo(1f, MochyMotionTokens.TactileBounceSpring)
                        }
                    }
                }
            }
        }
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/**
 * Shared physical bounce-click modifier powered strictly by [graphicsLayer] (zero layout relayout,
 * locked 60–120fps). Scales down via interruptible [MochyMotionTokens.TactilePressSpring] while held,
 * rebounds cleanly via [MochyMotionTokens.TactileBounceSpring], and fires a subtle haptic tick on tap.
 *
 * Works with an existing [interactionSource] or standalone via non-consuming [PointerEventPass.Initial]
 * so it can be added to Play/Next/Prev/Like buttons and song rows without interfering with clicks or scrolling.
 */
fun Modifier.bounceClick(
    pressedScale: Float = MochyMotionTokens.TactilePressedScale,
    enabled: Boolean = true,
    interactionSource: InteractionSource? = null,
    haptic: Boolean = true,
): Modifier = composed {
    if (!enabled) return@composed this
    if (interactionSource != null) {
        return@composed pressBounce(interactionSource = interactionSource, pressedScale = pressedScale, haptic = haptic)
    }
    val scope = rememberCoroutineScope()
    val scale = remember { Animatable(1f) }
    val haptics = LocalHapticFeedback.current
    this
        .pointerInput(pressedScale, haptic) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val down = event.changes.firstOrNull { it.pressed } ?: continue
                    val startPos = down.position
                    val slop = viewConfiguration.touchSlop
                    var cancelledByDrag = false
                    if (!AppMotion.isReducedMotion) {
                        scope.launch {
                            scale.animateTo(pressedScale, MochyMotionTokens.TactilePressSpring)
                        }
                    }
                    while (true) {
                        val next = awaitPointerEvent(PointerEventPass.Initial)
                        val active = next.changes.firstOrNull { it.id == down.id }
                        if (active == null || !active.pressed) break
                        if (!cancelledByDrag && (active.position - startPos).getDistance() > slop) {
                            cancelledByDrag = true
                            if (!AppMotion.isReducedMotion) {
                                scope.launch { scale.animateTo(1f, MochyMotionTokens.TactileBounceSpring) }
                            }
                        }
                    }
                    if (!cancelledByDrag) {
                        if (haptic) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (!AppMotion.isReducedMotion) {
                            scope.launch { scale.animateTo(1f, MochyMotionTokens.TactileBounceSpring) }
                        }
                    }
                }
            }
        }
        .graphicsLayer {
            val s = scale.value
            if (s != 1f) {
                scaleX = s
                scaleY = s
            }
        }
}
