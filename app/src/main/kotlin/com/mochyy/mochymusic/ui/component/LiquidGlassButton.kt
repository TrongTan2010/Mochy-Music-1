package com.mochyy.mochymusic.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * Interactive iOS 27 Liquid Glass jelly press effect:
 * magnifies the glass surface like a real water droplet under the finger (up to 1.32x–1.38x),
 * stretches elastically into an oval along the finger's pull direction with subtle rubber-band
 * follow, projects a bright focal refraction sheen + glowing crystal rim, and rebounds with a
 * juicy jelly spring on release.
 * Uses PointerEventPass.Initial without consuming events so click handlers keep working normally.
 */
fun Modifier.liquidGlassPress(
    expandedScale: Float = 1.30f,
    maxTilt: Float = 8.5f,
    cornerRadiusFraction: Float = 0.5f,
    enabled: Boolean = true,
): Modifier = composed {
    if (!enabled) return@composed this

    val scope = rememberCoroutineScope()
    val press = remember { Animatable(0f) }
    val pullX = remember { Animatable(0f) }
    val pullY = remember { Animatable(0f) }
    var normalized by remember { mutableStateOf(Offset.Zero) }
    var pointerLocal by remember { mutableStateOf(Offset.Zero) }
    var boundsSize by remember { mutableStateOf(IntSize.Zero) }

    this
        .pointerInput(enabled) {
            awaitPointerEventScope {
                while (true) {
                    val down = awaitPointerEvent(PointerEventPass.Initial)
                        .changes.firstOrNull { it.pressed } ?: continue
                    val startPos = down.position

                    fun updatePointer(pos: Offset) {
                        val b = this.size
                        boundsSize = b
                        pointerLocal = pos
                        if (b.width > 0 && b.height > 0) {
                            normalized = Offset(
                                x = ((pos.x / b.width) * 2f - 1f).coerceIn(-1.4f, 1.4f),
                                y = ((pos.y / b.height) * 2f - 1f).coerceIn(-1.4f, 1.4f),
                            )
                            val dx = ((pos.x - startPos.x) / b.width.coerceAtLeast(1)).coerceIn(-1.2f, 1.2f)
                            val dy = ((pos.y - startPos.y) / b.height.coerceAtLeast(1)).coerceIn(-1.2f, 1.2f)
                            scope.launch { pullX.snapTo(dx) }
                            scope.launch { pullY.snapTo(dy) }
                        }
                    }

                    updatePointer(startPos)
                    scope.launch {
                        press.animateTo(
                            targetValue = 1f,
                            animationSpec = com.mochyy.mochymusic.ui.utils.MochyMotionTokens.floatSpec(
                                spring(dampingRatio = 0.50f, stiffness = 460f),
                            ),
                        )
                    }

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val active = event.changes.firstOrNull { it.pressed } ?: break
                        updatePointer(active.position)
                    }

                    val releaseSpec = com.mochyy.mochymusic.ui.utils.MochyMotionTokens.floatSpec(
                        spring(dampingRatio = 0.42f, stiffness = 340f),
                    )
                    scope.launch { press.animateTo(0f, releaseSpec) }
                    scope.launch { pullX.animateTo(0f, releaseSpec) }
                    scope.launch { pullY.animateTo(0f, releaseSpec) }
                }
            }
        }
        .graphicsLayer {
            val t = press.value
            val px = pullX.value
            val py = pullY.value
            if (abs(t) > 0.001f || abs(px) > 0.001f || abs(py) > 0.001f) {
                val baseScale = 1f + (expandedScale - 1f) * t
                val nx = (normalized.x * 0.45f + px * 1.15f).coerceIn(-1.4f, 1.4f)
                val ny = (normalized.y * 0.45f + py * 1.15f).coerceIn(-1.4f, 1.4f)
                val stretch = 0.14f * t.coerceIn(0f, 1.2f)
                scaleX = (baseScale + abs(nx) * stretch - abs(ny) * stretch * 0.48f).coerceIn(0.78f, expandedScale * 1.22f)
                scaleY = (baseScale + abs(ny) * stretch - abs(nx) * stretch * 0.48f).coerceIn(0.78f, expandedScale * 1.22f)
                val maxPullPx = 7.dp.toPx()
                translationX = (px * maxPullPx * t.coerceIn(0f, 1f)).coerceIn(-maxPullPx, maxPullPx)
                translationY = (py * maxPullPx * t.coerceIn(0f, 1f)).coerceIn(-maxPullPx, maxPullPx)
                rotationX = -ny.coerceIn(-1f, 1f) * maxTilt * t
                rotationY = nx.coerceIn(-1f, 1f) * maxTilt * t
                cameraDistance = (boundsSize.width.takeIf { it > 0 }?.toFloat() ?: 900f) * 3f
            }
        }
        .drawWithContent {
            drawContent()
            val t = press.value.coerceIn(0f, 1.25f)
            if (t > 0.005f) {
                val cornerR = (size.minDimension * cornerRadiusFraction).coerceAtLeast(0f)
                val focal = if (pointerLocal == Offset.Zero) center else Offset(
                    pointerLocal.x.coerceIn(0f, size.width),
                    pointerLocal.y.coerceIn(0f, size.height),
                )
                val lensRadius = (size.maxDimension * 0.92f).coerceAtLeast(1f)
                drawRoundRect(
                    brush = Brush.radialGradient(
                        0f to Color.White.copy(alpha = (0.36f * t).coerceIn(0f, 1f)),
                        0.58f to Color.White.copy(alpha = (0.12f * t).coerceIn(0f, 1f)),
                        1f to Color.Transparent,
                        center = focal,
                        radius = lensRadius,
                    ),
                    cornerRadius = CornerRadius(cornerR, cornerR),
                )
                val rimAlpha = t.coerceIn(0f, 1f)
                val strokePx = 1.9.dp.toPx()
                val half = strokePx / 2f
                drawRoundRect(
                    brush = Brush.linearGradient(
                        0f to Color.White.copy(alpha = 0.88f * rimAlpha),
                        0.45f to Color.White.copy(alpha = 0.24f * rimAlpha),
                        1f to Color.White.copy(alpha = 0.62f * rimAlpha),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height),
                    ),
                    topLeft = Offset(half, half),
                    size = Size(
                        (size.width - strokePx).coerceAtLeast(0f),
                        (size.height - strokePx).coerceAtLeast(0f),
                    ),
                    cornerRadius = CornerRadius((cornerR - half).coerceAtLeast(0f)),
                    style = Stroke(width = strokePx),
                )
            }
        }
}

private fun Modifier.liquidGlassSurface(
    shape: Shape,
    active: Boolean,
    activeColor: Color,
    containerColor: Color,
    pressGlow: () -> Float,
): Modifier = this
    .clip(shape)
    .background(if (active) activeColor.copy(alpha = 0.92f) else containerColor)
    .drawWithContent {
        val glow = pressGlow().coerceIn(0f, 1f)
        val sheenBoost = 0.10f * glow
        drawRect(
            brush = Brush.linearGradient(
                0f to Color.White.copy(alpha = ((if (active) 0.24f else 0.18f) + sheenBoost).coerceIn(0f, 1f)),
                0.48f to Color.Transparent,
                1f to Color.White.copy(alpha = (0.07f + sheenBoost * 0.5f).coerceIn(0f, 1f)),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            ),
        )
        drawContent()
        val strokePx = 1.15.dp.toPx()
        val half = strokePx / 2f
        val radius = (size.minDimension / 2f - half).coerceAtLeast(0f)
        val rimBoost = 0.18f * glow
        drawRoundRect(
            brush = Brush.linearGradient(
                0f to Color.White.copy(alpha = ((if (active) 0.58f else 0.48f) + rimBoost).coerceIn(0f, 1f)),
                0.5f to Color.White.copy(alpha = (if (active) 0.14f else 0.10f)),
                1f to Color.White.copy(alpha = ((if (active) 0.34f else 0.26f) + rimBoost).coerceIn(0f, 1f)),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            ),
            topLeft = Offset(half, half),
            size = Size(
                (size.width - strokePx).coerceAtLeast(0f),
                (size.height - strokePx).coerceAtLeast(0f),
            ),
            cornerRadius = CornerRadius(radius, radius),
            style = Stroke(width = strokePx),
        )
    }

/**
 * Circular iOS 26/27 Liquid Glass icon button with a stationary touch box (so edge taps never drop),
 * translucent frosted glass fill, top-left directional specular rim, and magnifying jelly press.
 */
@Composable
fun LiquidGlassCircleButton(
    icon: Int,
    contentDescription: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    iconSize: Dp = 19.dp,
    tint: Color = Color.White.copy(alpha = 0.94f),
    containerColor: Color = Color.White.copy(alpha = 0.16f),
    active: Boolean = false,
    activeColor: Color = AppleMusicAccent,
    expandedScale: Float = 1.30f,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressGlowState = animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec = tween(130),
        label = "liquidGlassCircleGlow",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clickable(
                interactionSource = interactionSource,
                indication = RemoteFocus,
                enabled = enabled,
                onClick = onClick,
            ),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .liquidGlassPress(
                    expandedScale = expandedScale,
                    cornerRadiusFraction = 0.5f,
                    enabled = enabled,
                )
                .liquidGlassSurface(
                    shape = CircleShape,
                    active = active,
                    activeColor = activeColor,
                    containerColor = containerColor,
                    pressGlow = { pressGlowState.value },
                ),
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = contentDescription,
                tint = if (active) Color.White else tint,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

/**
 * Pill-shaped iOS 26/27 Liquid Glass button with stationary hit area, directional glass sheen,
 * specular caustic rim, and magnifying jelly press feedback.
 */
@Composable
fun LiquidGlassPillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp,
    containerColor: Color = Color.White.copy(alpha = 0.14f),
    active: Boolean = false,
    activeColor: Color = AppleMusicAccent,
    expandedScale: Float = 1.16f,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressGlowState = animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec = tween(130),
        label = "liquidGlassPillGlow",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(height)
            .clickable(
                interactionSource = interactionSource,
                indication = RemoteFocus,
                enabled = enabled,
                onClick = onClick,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .height(height)
                .liquidGlassPress(
                    expandedScale = expandedScale,
                    maxTilt = 4f,
                    cornerRadiusFraction = 0.5f,
                    enabled = enabled,
                )
                .liquidGlassSurface(
                    shape = RoundedCornerShape(50),
                    active = active,
                    activeColor = activeColor,
                    containerColor = containerColor,
                    pressGlow = { pressGlowState.value },
                ),
            content = content,
        )
    }
}
