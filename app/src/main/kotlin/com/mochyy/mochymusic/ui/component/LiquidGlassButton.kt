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
 * Interactive iOS 26/27 Liquid Glass press effect:
 * gently magnifies the glass surface under the finger with a rubbery jelly bounce,
 * luminous focal refraction highlight, and brightening directional caustic rim.
 * Uses PointerEventPass.Initial without consuming events so click handlers keep working normally.
 */
fun Modifier.liquidGlassPress(
    expandedScale: Float = 1.16f,
    maxTilt: Float = 5.5f,
    cornerRadiusFraction: Float = 0.5f,
    enabled: Boolean = true,
): Modifier = composed {
    if (!enabled) return@composed this

    val scope = rememberCoroutineScope()
    val press = remember { Animatable(0f) }
    var normalized by remember { mutableStateOf(Offset.Zero) }
    var pointerLocal by remember { mutableStateOf(Offset.Zero) }
    var boundsSize by remember { mutableStateOf(IntSize.Zero) }

    this
        .pointerInput(enabled) {
            awaitPointerEventScope {
                while (true) {
                    val down = awaitPointerEvent(PointerEventPass.Initial)
                        .changes.firstOrNull { it.pressed } ?: continue

                    fun updatePointer(pos: Offset) {
                        val b = this.size
                        boundsSize = b
                        pointerLocal = pos
                        if (b.width > 0 && b.height > 0) {
                            normalized = Offset(
                                x = ((pos.x / b.width) * 2f - 1f).coerceIn(-1f, 1f),
                                y = ((pos.y / b.height) * 2f - 1f).coerceIn(-1f, 1f),
                            )
                        }
                    }

                    updatePointer(down.position)
                    scope.launch {
                        press.animateTo(
                            targetValue = 1f,
                            animationSpec = com.mochyy.mochymusic.ui.utils.MochyMotionTokens.floatSpec(
                                spring(dampingRatio = 0.56f, stiffness = 480f),
                            ),
                        )
                    }

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val active = event.changes.firstOrNull { it.pressed } ?: break
                        updatePointer(active.position)
                    }

                    scope.launch {
                        press.animateTo(
                            targetValue = 0f,
                            animationSpec = com.mochyy.mochymusic.ui.utils.MochyMotionTokens.floatSpec(
                                spring(dampingRatio = 0.48f, stiffness = 360f),
                            ),
                        )
                    }
                }
            }
        }
        .graphicsLayer {
            val t = press.value
            if (abs(t) > 0.001f) {
                val baseScale = 1f + (expandedScale - 1f) * t
                val stretch = 0.035f * t
                scaleX = (baseScale + abs(normalized.x) * stretch - abs(normalized.y) * stretch * 0.5f).coerceAtLeast(0.75f)
                scaleY = (baseScale + abs(normalized.y) * stretch - abs(normalized.x) * stretch * 0.5f).coerceAtLeast(0.75f)
                rotationX = -normalized.y * maxTilt * t
                rotationY = normalized.x * maxTilt * t
                cameraDistance = (boundsSize.width.takeIf { it > 0 }?.toFloat() ?: 900f) * 3f
            }
        }
        .drawWithContent {
            drawContent()
            val t = press.value.coerceIn(0f, 1.15f)
            if (t > 0.005f) {
                val cornerR = (size.minDimension * cornerRadiusFraction).coerceAtLeast(0f)
                val focal = if (pointerLocal == Offset.Zero) center else Offset(
                    pointerLocal.x.coerceIn(0f, size.width),
                    pointerLocal.y.coerceIn(0f, size.height),
                )
                val lensRadius = (size.maxDimension * 0.85f).coerceAtLeast(1f)
                drawRoundRect(
                    brush = Brush.radialGradient(
                        0f to Color.White.copy(alpha = (0.28f * t).coerceIn(0f, 1f)),
                        0.65f to Color.White.copy(alpha = (0.08f * t).coerceIn(0f, 1f)),
                        1f to Color.Transparent,
                        center = focal,
                        radius = lensRadius,
                    ),
                    cornerRadius = CornerRadius(cornerR, cornerR),
                )
                val rimAlpha = t.coerceIn(0f, 1f)
                val strokePx = 1.6.dp.toPx()
                val half = strokePx / 2f
                drawRoundRect(
                    brush = Brush.linearGradient(
                        0f to Color.White.copy(alpha = 0.72f * rimAlpha),
                        0.45f to Color.White.copy(alpha = 0.16f * rimAlpha),
                        1f to Color.White.copy(alpha = 0.48f * rimAlpha),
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
    expandedScale: Float = 1.16f,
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
    expandedScale: Float = 1.10f,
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
