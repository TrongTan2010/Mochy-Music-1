package com.mochyy.mochymusic.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.ui.component.AppleMusicAccent
import com.mochyy.mochymusic.ui.component.DockOrbClearance
import com.mochyy.mochymusic.ui.component.LocalDockCollapseProgress
import com.mochyy.mochymusic.ui.component.LocalDockCollapsedSearchEnabled
import com.mochyy.mochymusic.ui.component.MiniPillFrame
import com.mochyy.mochymusic.ui.component.UiCustomTheme
import com.mochyy.mochymusic.ui.component.damageBoundary
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sin

private const val M3TonalWavePeriodMs = 2100L
private const val M3ProgressWavePeriodMs = 950L

@Stable
private class WaveClockState(initialScale: Float) {
    var clockMs by mutableLongStateOf(0L)
    var scale by mutableFloatStateOf(initialScale)
}

/**
 * Self-contained wall-clock frame driver for Material 3 wave motion.
 * Only schedules Choreographer frames while the app is STARTED and the wave is active & moving
 * (or settling back to flat), eliminating idle 60/120Hz wakeups when paused, hidden, or backgrounded.
 */
@Composable
private fun rememberWaveClock(active: Boolean, running: Boolean): WaveClockState {
    val activeState by rememberUpdatedState(active)
    val runningState by rememberUpdatedState(running)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state = remember { WaveClockState(if (active && running) 1f else 0f) }

    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            snapshotFlow {
                val target = if (runningState) 1f else 0f
                activeState && (runningState || abs(target - state.scale) > 0.002f || state.scale > 0.005f)
            }.collectLatest { shouldTick ->
                if (!shouldTick) {
                    if (!activeState && state.scale != 0f) state.scale = 0f
                    return@collectLatest
                }
                var lastMs = 0L
                while (activeState) {
                    val target = if (runningState) 1f else 0f
                    if (!runningState && state.scale <= 0.005f && abs(target - state.scale) <= 0.002f) {
                        state.scale = 0f
                        break
                    }
                    withFrameMillis { now ->
                        // Cap ambient Mini-Player waves/equalizer to ~30fps: silky smooth to the eye while cutting GPU redraws by 50-75%
                        if (lastMs != 0L && now - lastMs < 32L) return@withFrameMillis
                        val dt = if (lastMs == 0L) 0.033f else ((now - lastMs) / 1000f).coerceIn(0.001f, 0.06f)
                        val curTarget = if (runningState) 1f else 0f
                        val cur = state.scale
                        if (abs(curTarget - cur) > 0.002f) {
                            state.scale = cur + (curTarget - cur) * (dt * 7.5f).coerceAtMost(1f)
                        } else if (cur != curTarget) {
                            state.scale = curTarget
                        }
                        if (runningState || state.scale > 0.005f) {
                            state.clockMs = now
                        }
                        lastMs = now
                    }
                }
            }
        }
    }
    return state
}

/**
 * Low-profile Material 3 Expressive tonal wave gliding along the very bottom rim of the Mini-Player capsule.
 * Tucked strictly below the text baseline (~bottom 22% of pill height) and clipped by the capsule shape so it
 * adds living depth in the song's dynamic color without ever cluttering lyrics or spilling past rounded edges.
 */
@Composable
internal fun MiniM3TonalWave(
    progressProvider: () -> Float,
    dockShiftPx: () -> Float,
    dockEndShiftPx: () -> Float,
    fullWidthPx: Float,
    pillFrame: MiniPillFrame,
    isPlaying: Boolean,
) {
    if (!UiCustomTheme.miniWavyProgress) return
    val playerConnection = LocalPlayerConnection.current ?: return
    val visible by remember(progressProvider) { derivedStateOf { progressProvider() < 0.22f } }
    if (!visible) return

    val effectivelyPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val playing = isPlaying || effectivelyPlaying
    val waveClock = rememberWaveClock(active = visible, running = playing)

    val accent = AppleMusicAccent
    val density = LocalDensity.current
    val startPx = with(density) { pillFrame.start.toPx() }
    val endPx = with(density) { pillFrame.end.toPx() }
    val heightPx = with(density) { pillFrame.height.toPx() }
    val pathFront = remember { Path() }
    val pathBack = remember { Path() }
    val crestStroke = remember(density) {
        Stroke(width = with(density) { 1.3.dp.toPx() }, cap = StrokeCap.Round, join = StrokeJoin.Round)
    }

    Canvas(
        modifier = Modifier
            .zIndex(0.5f)
            .layout { measurable, constraints ->
                val p = progressProvider()
                val left = floor((startPx + dockShiftPx()) * (1f - p)).toInt()
                val right = ceil(fullWidthPx - (endPx + dockEndShiftPx()) * (1f - p)).toInt()
                val w = (right - left).coerceAtLeast(1)
                val h = ceil(heightPx).toInt().coerceAtLeast(1)
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(left, 0)
                }
            }
            .damageBoundary()
    ) {
        val layerAlpha = (1f - progressProvider() / 0.22f).coerceIn(0f, 1f)
        if (layerAlpha <= 0.01f) return@Canvas
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas

        val clockMs = waveClock.clockMs
        val waveScale = waveClock.scale
        val t = (clockMs % M3TonalWavePeriodMs).toFloat() / M3TonalWavePeriodMs.toFloat()
        val phase = t * 2f * PI.toFloat()
        val liveScale = (0.18f + 0.82f * waveScale).coerceIn(0f, 1f)
        val ampBack = 2.5.dp.toPx() * liveScale
        val ampFront = 3.2.dp.toPx() * liveScale
        val steps = 24

        // Soft back echo wave tucked near the bottom edge (zero Brush allocation per frame)
        val backBaseY = h * 0.80f
        val backWaveLen = 48.dp.toPx()
        pathBack.reset()
        for (i in 0..steps) {
            val u = i.toFloat() / steps
            val x = u * w
            val y = backBaseY + sin((x / backWaveLen) * 2f * PI.toFloat() - phase * 0.82f + 1.8f) * ampBack
            if (i == 0) pathBack.moveTo(x, y) else pathBack.lineTo(x, y)
        }
        pathBack.lineTo(w, h)
        pathBack.lineTo(0f, h)
        pathBack.close()
        drawPath(
            path = pathBack,
            color = accent.copy(alpha = (0.09f + 0.07f * waveScale) * layerAlpha),
        )

        // Front tonal wave with delicate glowing crest along the bottom rim
        val frontBaseY = h * 0.85f
        val frontWaveLen = 38.dp.toPx()
        pathFront.reset()
        for (i in 0..steps) {
            val u = i.toFloat() / steps
            val x = u * w
            val y = frontBaseY + sin((x / frontWaveLen) * 2f * PI.toFloat() - phase) * ampFront
            if (i == 0) pathFront.moveTo(x, y) else pathFront.lineTo(x, y)
        }
        drawPath(
            path = pathFront,
            color = accent.copy(alpha = (0.20f + 0.34f * waveScale) * layerAlpha),
            style = crestStroke,
        )
        pathFront.lineTo(w, h)
        pathFront.lineTo(0f, h)
        pathFront.close()
        drawPath(
            path = pathFront,
            color = accent.copy(alpha = (0.13f + 0.09f * waveScale) * layerAlpha),
        )
    }
}

/**
 * Crisp, unmistakably wavy Material 3 Expressive progress bar along the flat bottom chord of the Mini-Player capsule.
 * Always stays cleanly below text and inside the pill's rounded corners while remaining clearly visible from 0% to 100%.
 */
@Composable
internal fun MiniWavyProgressBar(
    progressProvider: () -> Float,
    pillFrame: MiniPillFrame,
    isPlaying: Boolean,
) {
    if (!UiCustomTheme.miniShowProgress) return
    val playerConnection = LocalPlayerConnection.current ?: return
    val visible by remember(progressProvider) { derivedStateOf { progressProvider() < 0.22f } }
    if (!visible) return

    // Keep progress as State so 15 Hz playback updates only invalidate Canvas draw instead of recomposing
    val progressStateHolder = playerConnection.uiState.progressState.collectAsState()
    val effectivelyPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val playing = isPlaying || effectivelyPlaying
    val wavy = UiCustomTheme.miniWavyProgress

    val waveClock = rememberWaveClock(active = visible && wavy, running = playing && wavy)
    val accent = AppleMusicAccent
    val dockCollapse = LocalDockCollapseProgress.current
    val showCollapsedSearch = LocalDockCollapsedSearchEnabled.current
    val wavePath = remember { Path() }
    val density = LocalDensity.current
    val waveStroke = remember(density) {
        Stroke(width = with(density) { 2.4.dp.toPx() }, cap = StrokeCap.Round, join = StrokeJoin.Round)
    }

    Canvas(
        modifier = Modifier
            .zIndex(3f)
            .fillMaxWidth()
            .height(pillFrame.height)
            .damageBoundary()
    ) {
        val layerAlpha = (1f - progressProvider() / 0.22f).coerceIn(0f, 1f)
        if (layerAlpha <= 0.01f) return@Canvas

        val c = com.mochyy.mochymusic.ui.component.miniPlayerInsetCollapseT(dockCollapse().coerceIn(0f, 1f))
        val extraStart = if (pillFrame.merged) 0f else DockOrbClearance.toPx() * c
        val extraEnd = if (pillFrame.merged || !showCollapsedSearch) 0f else DockOrbClearance.toPx() * c
        // Stay cleanly inside the flat bottom chord of the 60dp capsule
        val leftInset = (pillFrame.start + 24.dp).toPx() + extraStart
        val rightInset = (pillFrame.end + 24.dp).toPx() + extraEnd
        val barWidth = (size.width - leftInset - rightInset).coerceAtLeast(0f)
        if (barWidth <= 4f) return@Canvas

        val strokeW = 2.4.dp.toPx()
        val centerY = size.height - 5.2.dp.toPx()
        val endX = leftInset + barWidth
        val gapPx = 4.2.dp.toPx()

        // Read progress in the draw phase for zero recompositions while playing
        val progressState = progressStateHolder.value
        val fraction = if (progressState.duration > 0L) {
            (progressState.position.toFloat() / progressState.duration.toFloat()).coerceIn(0f, 1f)
        } else 0f

        // Ensure a visible living wave right from the beginning of playback
        val effectiveFraction = if (playing && fraction < 0.08f) maxOf(fraction, 0.08f) else fraction
        val thumbX = leftInset + barWidth * effectiveFraction
        val waveScale = waveClock.scale
        val phase = (waveClock.clockMs % M3ProgressWavePeriodMs).toFloat() / M3ProgressWavePeriodMs.toFloat()

        // 1. Active played segment — clearly visible Material 3 sine wave (2.6dp amplitude, 12dp wavelength)
        val activeEnd = (thumbX - gapPx * 0.45f).coerceAtLeast(leftInset)
        val drawableLen = (activeEnd - leftInset).coerceAtLeast(0f)
        if (drawableLen > 0.5f) {
            if (wavy && waveScale > 0.01f && drawableLen > 2.dp.toPx()) {
                val wavelength = 12.dp.toPx()
                val amplitude = 2.6.dp.toPx() * waveScale
                val step = 2.6.dp.toPx()
                wavePath.reset()
                var px = 0f
                var first = true
                while (px < drawableLen) {
                    val t = px / wavelength - phase
                    val y = centerY + sin(t * 2f * PI.toFloat()) * amplitude
                    if (first) {
                        wavePath.moveTo(leftInset + px, y)
                        first = false
                    } else {
                        wavePath.lineTo(leftInset + px, y)
                    }
                    px += step
                }
                val endT = drawableLen / wavelength - phase
                wavePath.lineTo(leftInset + drawableLen, centerY + sin(endT * 2f * PI.toFloat()) * amplitude)
                drawPath(
                    path = wavePath,
                    color = accent.copy(alpha = 0.96f * layerAlpha),
                    style = waveStroke,
                )
            } else {
                drawLine(
                    color = accent.copy(alpha = 0.96f * layerAlpha),
                    start = Offset(leftInset, centerY),
                    end = Offset(activeEnd, centerY),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round,
                )
            }
        }

        // 2. Inactive remaining track after clean Material 3 gap
        val inactiveStart = (thumbX + gapPx * 0.7f).coerceAtMost(endX)
        if (endX - inactiveStart > 1.dp.toPx()) {
            drawLine(
                color = Color.White.copy(alpha = 0.22f * layerAlpha),
                start = Offset(inactiveStart, centerY),
                end = Offset(endX, centerY),
                strokeWidth = strokeW,
                cap = StrokeCap.Round,
            )
        }

        // 3. Compact Material 3 Expressive vertical pill thumb (5.6dp tall — crisp and never collides with text)
        if (effectiveFraction in 0.004f..0.996f) {
            val thumbHalfH = 2.8.dp.toPx()
            drawLine(
                color = Color.White.copy(alpha = 0.96f * layerAlpha),
                start = Offset(thumbX, centerY - thumbHalfH),
                end = Offset(thumbX, centerY + thumbHalfH),
                strokeWidth = 2.3.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}

/** Clean 3-bar minimal equalizer indicator beside the Mini-Player song title (full-width pill only). */
@Composable
internal fun MiniWaveEqualizerBars() {
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val waveClock = rememberWaveClock(active = true, running = isPlaying)
    val accent = AppleMusicAccent
    Canvas(modifier = Modifier.size(width = 9.5.dp, height = 9.5.dp).damageBoundary()) {
        val barW = 2.dp.toPx()
        val gap = (size.width - barW * 3f) / 2f
        val p = (waveClock.clockMs % 100_000L) / 1000f * 6.5f
        val cr = CornerRadius(barW / 2f, barW / 2f)
        val barColor = if (isPlaying) accent else Color.White.copy(alpha = 0.45f)
        val h0 = if (isPlaying) 0.35f + 0.62f * abs(sin(p)) else 0.28f
        val h1 = if (isPlaying) 0.30f + 0.70f * abs(sin(p * 1.25f + 1.4f)) else 0.45f
        val h2 = if (isPlaying) 0.35f + 0.58f * abs(sin(p * 0.9f + 2.7f)) else 0.28f
        val drawBar = { idx: Int, ratio: Float ->
            val h = (size.height * ratio).coerceAtLeast(barW)
            drawRoundRect(
                color = barColor,
                topLeft = Offset(idx * (barW + gap), size.height - h),
                size = Size(barW, h),
                cornerRadius = cr,
            )
        }
        drawBar(0, h0)
        drawBar(1, h1)
        drawBar(2, h2)
    }
}
