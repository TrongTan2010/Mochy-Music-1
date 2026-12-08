package com.mochyy.mochymusic.ui.player.styles

import android.content.Context
import android.media.AudioManager
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import com.mochyy.mochymusic.ui.component.LiquidGlassCircleButton
import com.mochyy.mochymusic.ui.component.bounceClick
import com.mochyy.mochymusic.ui.player.BestPart
import com.mochyy.mochymusic.ui.player.BestPartJumpChip
import com.mochyy.mochymusic.ui.player.bestPartTrackMarker
import com.mochyy.mochymusic.ui.player.rememberBestPart
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.extensions.toggleRepeatMode
import com.mochyy.mochymusic.modules.skin.SheetKind
import com.mochyy.mochymusic.ui.component.AppleMusicAccent
import com.mochyy.mochymusic.ui.player.flagship.AmbientBackdrop
import com.mochyy.mochymusic.ui.player.flagship.FollowPicture
import com.mochyy.mochymusic.ui.player.flagship.rememberAmbientColors
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.utils.resize
import com.mochyy.mochymusic.utils.makeTimeString
import kotlinx.coroutines.delay

private val AppleBackdropScrim = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.16f),
    0.45f to Color.Black.copy(alpha = 0.08f),
    0.78f to Color.Black.copy(alpha = 0.34f),
    1f to Color.Black.copy(alpha = 0.54f),
)

/**
 * Dedicated Apple Music iOS 18/26 Player Style.
 * Features an animated cover-tinted mesh backdrop, play/pause breathing hero artwork,
 * tactile capsule scrubbing bar, authentic Apple Music transport controls, live media
 * volume slider, and 3-icon Apple Music bottom toolbar (Lyrics • Output • Queue).
 */
@Composable
internal fun AppleMusicPlayerStyle(
    actions: StyleActions,
    modifier: Modifier = Modifier,
    preview: Boolean = false,
) {
    val connection = LocalPlayerConnection.current
    val tones = rememberStyleTones()
    val track = rememberStyleTrack()
    val ambient = rememberAmbientColors()
    val backdropClock = rememberBackdropClock(running = !preview)

    val transport = connection?.uiState?.transportState?.collectAsState()?.value
    val currentSong = connection?.currentSong?.collectAsState(initial = null)?.value
    val playingFromMap = connection?.service?.playingFrom?.collectAsState()?.value.orEmpty()

    val isPlaying = transport?.isPlaying == true
    val shuffleOn = transport?.shuffleModeEnabled == true
    val repeatMode = transport?.repeatMode ?: Player.REPEAT_MODE_OFF
    val isLiked = currentSong?.song?.liked == true
    val mediaId = currentSong?.id ?: connection?.mediaMetadata?.value?.id
    FollowPicture(ambient, track.artwork, trackId = mediaId)
    val sourceBadge = remember(mediaId, playingFromMap) {
        val from = mediaId?.let { playingFromMap[it] }
        when {
            from == null -> null
            !from.quality.isNullOrBlank() -> "${from.name} · ${from.quality}"
            else -> from.name
        }
    }

    // Hero cover bounces 1.0f (playing) <-> 0.88f (paused) via ArtworkBounceSpring; read inside graphicsLayer for 0 recompositions
    val coverScaleState = animateFloatAsState(
        targetValue = if (isPlaying || preview) {
            com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkPlayingScale
        } else {
            com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkPausedScale
        },
        animationSpec = com.mochyy.mochymusic.ui.utils.MochyMotionTokens.floatSpec(
            com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkBounceSpring,
        ),
        label = "appleCoverBreath",
    )
    val coverScaleProvider = remember(coverScaleState) { { coverScaleState.value } }

    StyleFrame(
        preview = preview,
        modifier = modifier,
        tones = tones,
        background = {
            Box(Modifier.fillMaxSize()) {
                val customBg = com.mochyy.mochymusic.ui.component.UiCustomTheme.customBgPath
                if (com.mochyy.mochymusic.ui.component.UiCustomTheme.applyBgToPlayer && !customBg.isNullOrBlank()) {
                    com.mochyy.mochymusic.ui.component.CustomUiWallpaperLayer(modifier = Modifier.fillMaxSize())
                } else {
                    AmbientBackdrop(
                        colors = ambient,
                        time = if (preview) ({ 0f }) else backdropClock,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(AppleBackdropScrim),
                )
            }
        },
    ) { landscape, _, _ ->
        val insets = styleInsets(landscape)
        if (landscape) {
            Box(modifier = Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = insets.start + 54.dp,
                            end = insets.end + 54.dp,
                            top = insets.top + 16.dp,
                            bottom = insets.bottom + 16.dp,
                        ),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(0.45f)
                            .fillMaxHeight(),
                    ) {
                        AppleMusicHeroCover(
                            artworkUrl = track.artwork,
                            scaleProvider = coverScaleProvider,
                            modifier = Modifier
                                .fillMaxHeight(0.84f)
                                .aspectRatio(1f),
                        )
                    }
                    Column(
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(0.55f)
                            .fillMaxHeight(),
                    ) {
                        AppleMusicTitleRow(
                            title = track.title.ifBlank { "Đang phát" },
                            artist = track.artist,
                            isLiked = isLiked,
                            onToggleLike = { if (!preview) connection?.service?.toggleLike() },
                            onMenu = { if (!preview) actions.onOtherMenu() },
                        )
                        Spacer(Modifier.height(18.dp))
                        AppleMusicSeekBar(
                            sourceBadge = sourceBadge,
                            enabled = !preview,
                            onSeek = { target -> connection?.seekTo(target) },
                        )
                        Spacer(Modifier.height(22.dp))
                        AppleMusicTransportRow(
                            isPlaying = isPlaying,
                            shuffleOn = shuffleOn,
                            repeatMode = repeatMode,
                            onToggleShuffle = { if (!preview) connection?.player?.shuffleModeEnabled = !shuffleOn },
                            onPrevious = { if (!preview) connection?.seekToPrevious() },
                            onPlayPause = { if (!preview) connection?.togglePlayPause() },
                            onNext = { if (!preview) connection?.seekToNext() },
                            onToggleRepeat = { if (!preview) connection?.player?.toggleRepeatMode() },
                        )
                        Spacer(Modifier.height(22.dp))
                        AppleMusicBottomToolbar(
                            onLyrics = { if (!preview) actions.onLyrics?.invoke() },
                            onOutput = { if (!preview) actions.onOpenSheet?.invoke(SheetKind.Output) },
                            onQueue = { if (!preview) actions.onQueue?.invoke() },
                        )
                    }
                }
                // Landscape top corners: collapse back to mini-player (left) & rotate back to portrait (right)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(
                            start = insets.start + 14.dp,
                            end = insets.end + 14.dp,
                            top = insets.top + 10.dp,
                        ),
                ) {
                    LiquidGlassCircleButton(
                        icon = R.drawable.expand_more,
                        contentDescription = "Thu gọn",
                        size = 34.dp,
                        iconSize = 20.dp,
                        enabled = !preview,
                        onClick = { actions.onClose() },
                    )
                    val turn = actions.turn
                    if (turn != null) {
                        LiquidGlassCircleButton(
                            icon = R.drawable.screen_rotation,
                            contentDescription = "Xoay dọc lại",
                            size = 34.dp,
                            iconSize = 17.dp,
                            active = turn.isTurned(),
                            enabled = !preview,
                            onClick = { turn.toggle() },
                        )
                    } else {
                        Spacer(Modifier.size(34.dp))
                    }
                }
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = insets.start + 28.dp,
                        end = insets.end + 28.dp,
                        top = insets.top + 10.dp,
                        bottom = insets.bottom + 20.dp,
                    ),
            ) {
                // Top iOS bar: Liquid Glass collapse orb, center grabber pill, and rotation toggle
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    LiquidGlassCircleButton(
                        icon = R.drawable.expand_more,
                        contentDescription = "Thu gọn",
                        size = 34.dp,
                        iconSize = 20.dp,
                        enabled = !preview,
                        onClick = { actions.onClose() },
                    )
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.34f))
                            .clickable(
                                enabled = !preview,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { actions.onClose() },
                    )
                    val turn = actions.turn
                    if (turn != null) {
                        LiquidGlassCircleButton(
                            icon = R.drawable.screen_rotation,
                            contentDescription = "Xoay màn hình",
                            size = 34.dp,
                            iconSize = 17.dp,
                            active = turn.isTurned(),
                            enabled = !preview,
                            onClick = { turn.toggle() },
                        )
                    } else {
                        Spacer(Modifier.size(34.dp))
                    }
                }

                // Hero Artwork centered in flexible upper stage
                BoxWithConstraints(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                ) {
                    val coverSize = minOf(maxWidth, maxHeight)
                    AppleMusicHeroCover(
                        artworkUrl = track.artwork,
                        scaleProvider = coverScaleProvider,
                        modifier = Modifier.size(coverSize),
                    )
                }

                AppleMusicTitleRow(
                    title = track.title.ifBlank { "Đang phát" },
                    artist = track.artist,
                    isLiked = isLiked,
                    onToggleLike = { if (!preview) connection?.service?.toggleLike() },
                    onMenu = { if (!preview) actions.onOtherMenu() },
                )

                Spacer(Modifier.height(18.dp))

                AppleMusicSeekBar(
                    sourceBadge = sourceBadge,
                    enabled = !preview,
                    onSeek = { target -> connection?.seekTo(target) },
                )

                Spacer(Modifier.height(26.dp))

                AppleMusicTransportRow(
                    isPlaying = isPlaying,
                    shuffleOn = shuffleOn,
                    repeatMode = repeatMode,
                    onToggleShuffle = { if (!preview) connection?.player?.shuffleModeEnabled = !shuffleOn },
                    onPrevious = { if (!preview) connection?.seekToPrevious() },
                    onPlayPause = { if (!preview) connection?.togglePlayPause() },
                    onNext = { if (!preview) connection?.seekToNext() },
                    onToggleRepeat = { if (!preview) connection?.player?.toggleRepeatMode() },
                )

                Spacer(Modifier.height(28.dp))

                AppleMusicBottomToolbar(
                    onLyrics = { if (!preview) actions.onLyrics?.invoke() },
                    onOutput = { if (!preview) actions.onOpenSheet?.invoke(SheetKind.Output) },
                    onQueue = { if (!preview) actions.onQueue?.invoke() },
                )
            }
        }
    }
}

@Composable
private fun AppleMusicHeroCover(
    artworkUrl: String?,
    scaleProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(com.mochyy.mochymusic.ui.component.UiCustomTheme.playerCoverCornerDp.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer {
                val s = scaleProvider()
                scaleX = s
                scaleY = s
                // Dynamic sculptural shadowElevation & subtle lift as album art expands 0.94f -> 1.05f while playing
                val liftT = ((s - com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkPausedScale) /
                    (com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkPlayingScale - com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkPausedScale))
                    .coerceIn(0f, 1.2f)
                translationY = -4.dp.toPx() * liftT
                shadowElevation = (12.dp + 18.dp * liftT).toPx()
                this.shape = shape
                clip = false
                ambientShadowColor = Color.Black.copy(alpha = 0.65f)
                spotShadowColor = Color.Black.copy(alpha = 0.72f)
            }
            .clip(shape)
            .background(Color(0xFF1F1F26)),
    ) {
        if (!artworkUrl.isNullOrBlank()) {
            AsyncImage(
                model = artworkUrl.resize(1200, 1200),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.music_note),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.45f),
                modifier = Modifier.size(64.dp),
            )
        }
    }
}

@Composable
private fun AppleMusicTitleRow(
    title: String,
    artist: String,
    isLiked: Boolean,
    onToggleLike: () -> Unit,
    onMenu: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 21.sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
            )
            if (artist.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = artist,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 16.sp,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        LiquidGlassCircleButton(
            icon = if (isLiked) R.drawable.favorite else R.drawable.favorite_border,
            contentDescription = "Yêu thích",
            size = 36.dp,
            iconSize = 18.dp,
            tint = Color.White.copy(alpha = 0.92f),
            containerColor = Color.White.copy(alpha = 0.14f),
            active = isLiked,
            activeColor = AppleMusicAccent,
            onClick = onToggleLike,
        )
        Spacer(Modifier.width(10.dp))
        LiquidGlassCircleButton(
            icon = R.drawable.more_horiz,
            contentDescription = "Tùy chọn",
            size = 36.dp,
            iconSize = 19.dp,
            tint = Color.White.copy(alpha = 0.92f),
            containerColor = Color.White.copy(alpha = 0.14f),
            onClick = onMenu,
        )
    }
}

@Composable
private fun AppleMusicSeekBar(
    sourceBadge: String?,
    enabled: Boolean,
    onSeek: (Long) -> Unit,
) {
    val connection = LocalPlayerConnection.current
    val progressState = connection?.uiState?.progressState?.collectAsState()
    val trackInteraction = remember { MutableInteractionSource() }
    val pressed by trackInteraction.collectIsPressedAsState()
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var barWidthPx by remember { mutableFloatStateOf(1f) }

    val showing = rememberStyleShowing()
    val isShowing by remember(showing) { derivedStateOf { showing() } }
    val durationMs by remember(progressState) {
        derivedStateOf { (progressState?.value?.duration ?: 0L).coerceAtLeast(0L) }
    }
    val rawLiveFraction by remember(progressState, durationMs, isShowing) {
        derivedStateOf {
            if (!isShowing || durationMs <= 0L) 0f
            else ((progressState?.value?.position ?: 0L).coerceAtLeast(0L).toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        }
    }
    // Keep animated values as State<Float> and read them in draw phase to avoid 60–120Hz recomposition
    val smoothFractionState = animateFloatAsState(
        targetValue = if (!isShowing) 0f else if (dragging) dragFraction else rawLiveFraction,
        animationSpec = if (dragging || !isShowing) {
            androidx.compose.animation.core.snap()
        } else {
            tween(durationMillis = 120, easing = androidx.compose.animation.core.LinearEasing)
        },
        label = "appleSeekProgress",
    )
    val engaged = dragging || pressed
    // Animate track expansion factor (0f -> 1f) purely in draw phase — zero layout relayout
    val expandState = animateFloatAsState(
        targetValue = if (engaged) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 420f),
        label = "appleSeekExpand",
    )
    val bestPart = rememberBestPart(durationMs = durationMs, active = enabled && isShowing)
    val bestPartFraction by remember(bestPart, durationMs) {
        derivedStateOf {
            if (bestPart == null || durationMs <= 0L) null
            else (bestPart.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0.04f, 0.96f)
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .onSizeChanged { barWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .bestPartTrackMarker(bestPartFraction) { expandState.value }
                .then(
                    if (enabled && durationMs > 0L) {
                        Modifier
                            .pointerInput(durationMs) {
                                detectTapGestures(
                                    onPress = { offset ->
                                        val press = androidx.compose.foundation.interaction.PressInteraction.Press(offset)
                                        trackInteraction.tryEmit(press)
                                        val released = tryAwaitRelease()
                                        trackInteraction.tryEmit(
                                            if (released) androidx.compose.foundation.interaction.PressInteraction.Release(press)
                                            else androidx.compose.foundation.interaction.PressInteraction.Cancel(press)
                                        )
                                    },
                                    onTap = { offset ->
                                        val f = (offset.x / barWidthPx).coerceIn(0f, 1f)
                                        onSeek((f * durationMs).toLong())
                                    },
                                )
                            }
                            .pointerInput(durationMs) {
                                detectHorizontalDragGestures(
                                    onDragStart = { offset ->
                                        dragging = true
                                        dragFraction = (offset.x / barWidthPx).coerceIn(0f, 1f)
                                    },
                                    onHorizontalDrag = { change, _ ->
                                        change.consume()
                                        dragFraction = (change.position.x / barWidthPx).coerceIn(0f, 1f)
                                    },
                                    onDragEnd = {
                                        onSeek((dragFraction * durationMs).toLong())
                                        dragging = false
                                    },
                                    onDragCancel = { dragging = false },
                                )
                            }
                    } else Modifier
                ),
        ) {
            val useM3Wave = com.mochyy.mochymusic.ui.component.UiCustomTheme.miniWavyProgress
            if (useM3Wave) {
                AppleMusicWavySeekTrack(
                    fractionProvider = { smoothFractionState.value },
                    expandProvider = { expandState.value },
                    dragging = engaged,
                    enabled = enabled,
                    clockRunning = enabled && isShowing,
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .drawBehind {
                            val expandT = expandState.value
                            val smoothFraction = smoothFractionState.value
                            val h = (6.dp + 5.dp * expandT).toPx().coerceAtMost(size.height)
                            val top = (size.height - h) / 2f
                            val cr = CornerRadius(h / 2f, h / 2f)
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.22f),
                                topLeft = Offset(0f, top),
                                size = Size(size.width, h),
                                cornerRadius = cr,
                            )
                            val fillW = (size.width * smoothFraction).coerceIn(0f, size.width)
                            if (fillW > 0f) {
                                drawRoundRect(
                                    color = if (engaged) Color.White else Color.White.copy(alpha = 0.88f),
                                    topLeft = Offset(0f, top),
                                    size = Size(fillW, h),
                                    cornerRadius = cr,
                                )
                            }
                        },
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        AppleMusicSeekTimestamps(
            progressState = progressState,
            durationMs = durationMs,
            dragging = dragging,
            dragFraction = dragFraction,
            sourceBadge = sourceBadge,
            bestPart = bestPart,
            onJumpBestPart = { target -> if (enabled) onSeek(target) },
        )
    }
}

@Composable
private fun AppleMusicWavySeekTrack(
    fractionProvider: () -> Float,
    expandProvider: () -> Float,
    dragging: Boolean,
    enabled: Boolean,
    clockRunning: Boolean,
) {
    val playingNow = LocalPlayerConnection.current?.isEffectivelyPlaying?.collectAsState()?.value == true
    com.mochyy.mochymusic.ui.component.SeekBarTrack(
        style = com.mochyy.mochymusic.ui.component.SeekBarStyle.M3_EXPRESSIVE_LINE,
        fractionProvider = fractionProvider,
        activeColor = if (dragging) Color.White else Color.White.copy(alpha = 0.94f),
        inactiveColor = Color.White.copy(alpha = 0.24f),
        animateWave = (playingNow || !enabled) && !dragging,
        active = dragging,
        clockRunning = clockRunning,
        expandProvider = expandProvider,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun AppleMusicSeekTimestamps(
    progressState: androidx.compose.runtime.State<com.mochyy.mochymusic.ui.player.models.ProgressState>?,
    durationMs: Long,
    dragging: Boolean,
    dragFraction: Float,
    sourceBadge: String?,
    bestPart: BestPart?,
    onJumpBestPart: (Long) -> Unit,
) {
    // Quantized to whole seconds so time labels recompose at 1 Hz instead of 15 Hz
    val shownSec by remember(progressState, durationMs, dragging, dragFraction) {
        derivedStateOf {
            val posMs = if (dragging && durationMs > 0L) {
                (dragFraction * durationMs).toLong()
            } else {
                (progressState?.value?.position ?: 0L).coerceAtLeast(0L)
            }
            posMs / 1000L
        }
    }
    val shownPosMs = shownSec * 1000L
    val remainingMs = (durationMs - shownPosMs).coerceAtLeast(0L)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = makeTimeString(shownPosMs),
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.5.sp,
            color = Color.White.copy(alpha = 0.62f),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 4.dp),
        ) {
            BestPartJumpChip(
                bestPart = bestPart,
                visible = bestPart != null && durationMs > 0L,
                currentPositionMs = { shownPosMs },
                onJump = onJumpBestPart,
                compact = !sourceBadge.isNullOrBlank(),
            )
            if (!sourceBadge.isNullOrBlank()) {
                Text(
                    text = sourceBadge,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.5.sp,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White.copy(alpha = 0.13f))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
        Text(
            text = if (durationMs > 0L) "-${makeTimeString(remainingMs)}" else "0:00",
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.5.sp,
            color = Color.White.copy(alpha = 0.62f),
        )
    }
}

@Composable
private fun AppleMusicTransportRow(
    isPlaying: Boolean,
    shuffleOn: Boolean,
    repeatMode: Int,
    onToggleShuffle: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleRepeat: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        AppleBounceButton(
            iconRes = if (shuffleOn) R.drawable.shuffle_on else R.drawable.shuffle,
            contentDescription = "Trộn bài",
            iconSize = 22.dp,
            hitSize = 44.dp,
            tint = if (shuffleOn) AppleMusicAccent else Color.White.copy(alpha = 0.68f),
            onClick = onToggleShuffle,
        )
        AppleBounceButton(
            iconRes = R.drawable.skip_previous,
            contentDescription = "Bài trước",
            iconSize = 36.dp,
            hitSize = 56.dp,
            onClick = onPrevious,
        )
        AppleBounceButton(
            iconRes = if (isPlaying) R.drawable.pause_applemusic else R.drawable.play_applemusic,
            contentDescription = if (isPlaying) "Tạm dừng" else "Phát",
            iconSize = 46.dp,
            hitSize = 68.dp,
            onClick = onPlayPause,
        )
        AppleBounceButton(
            iconRes = R.drawable.skip_next,
            contentDescription = "Bài tiếp",
            iconSize = 36.dp,
            hitSize = 56.dp,
            onClick = onNext,
        )
        val repeatIcon = when (repeatMode) {
            Player.REPEAT_MODE_ONE -> R.drawable.repeat_one_on
            Player.REPEAT_MODE_ALL -> R.drawable.repeat_on
            else -> R.drawable.repeat
        }
        AppleBounceButton(
            iconRes = repeatIcon,
            contentDescription = "Lặp lại",
            iconSize = 22.dp,
            hitSize = 44.dp,
            tint = if (repeatMode != Player.REPEAT_MODE_OFF) AppleMusicAccent else Color.White.copy(alpha = 0.68f),
            onClick = onToggleRepeat,
        )
    }
}

@Composable
private fun AppleBounceButton(
    iconRes: Int,
    contentDescription: String,
    iconSize: Dp,
    hitSize: Dp,
    onClick: () -> Unit,
    tint: Color = Color.White,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressAlpha by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = tween(120),
        label = "appleBtnHalo",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(hitSize)
            .bounceClick(pressedScale = 0.90f, interactionSource = interaction)
            .clip(CircleShape)
            .drawBehind {
                val a = pressAlpha.coerceIn(0f, 1f)
                if (a > 0.01f) {
                    drawCircle(color = Color.White.copy(alpha = 0.18f * a))
                    val strokePx = 1.1.dp.toPx()
                    drawCircle(
                        color = Color.White.copy(alpha = 0.46f * a),
                        radius = (size.minDimension / 2f - strokePx / 2f).coerceAtLeast(0f),
                        style = Stroke(width = strokePx),
                    )
                }
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun AppleMusicVolumeBar(enabled: Boolean) {
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val maxVol = remember(audioManager) {
        (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
    }
    var fraction by remember {
        mutableFloatStateOf(
            ((audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: (maxVol / 2)).toFloat() / maxVol).coerceIn(0f, 1f)
        )
    }
    var dragging by remember { mutableStateOf(false) }
    var barWidthPx by remember { mutableFloatStateOf(1f) }

    // Keep volume bar synced with hardware volume keys while open
    LaunchedEffect(enabled, audioManager) {
        if (!enabled || audioManager == null) return@LaunchedEffect
        while (true) {
            if (!dragging) {
                val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                fraction = (cur.toFloat() / maxVol).coerceIn(0f, 1f)
            }
            delay(400)
        }
    }

    val trackHeight by animateDpAsState(
        targetValue = if (dragging) 10.dp else 5.5.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "appleVolHeight",
    )

    fun applyVolume(newFraction: Float) {
        val clamped = newFraction.coerceIn(0f, 1f)
        fraction = clamped
        val targetStep = (clamped * maxVol).toInt().coerceIn(0, maxVol)
        runCatching {
            audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0)
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(
            painter = painterResource(R.drawable.volume_down),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.6f),
            modifier = Modifier.size(16.dp),
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(1f)
                .height(22.dp)
                .onSizeChanged { barWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .then(
                    if (enabled && audioManager != null) {
                        Modifier
                            .pointerInput(Unit) {
                                detectTapGestures { offset ->
                                    applyVolume(offset.x / barWidthPx)
                                }
                            }
                            .pointerInput(Unit) {
                                detectHorizontalDragGestures(
                                    onDragStart = { offset ->
                                        dragging = true
                                        applyVolume(offset.x / barWidthPx)
                                    },
                                    onHorizontalDrag = { change, _ ->
                                        change.consume()
                                        applyVolume(change.position.x / barWidthPx)
                                    },
                                    onDragEnd = { dragging = false },
                                    onDragCancel = { dragging = false },
                                )
                            }
                    } else Modifier
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .drawBehind {
                        val cr = CornerRadius(size.height / 2f, size.height / 2f)
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.22f),
                            size = size,
                            cornerRadius = cr,
                        )
                        val fillW = (size.width * fraction).coerceIn(0f, size.width)
                        if (fillW > 0f) {
                            drawRoundRect(
                                color = if (dragging) Color.White else Color.White.copy(alpha = 0.85f),
                                size = Size(fillW, size.height),
                                cornerRadius = cr,
                            )
                        }
                    },
            )
        }
        Icon(
            painter = painterResource(R.drawable.volume_up),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.6f),
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun AppleMusicBottomToolbar(
    onLyrics: () -> Unit,
    onOutput: () -> Unit,
    onQueue: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
        modifier = Modifier.fillMaxWidth(),
    ) {
        LiquidGlassCircleButton(
            icon = R.drawable.lyrics,
            contentDescription = "Lời bài hát",
            size = 44.dp,
            iconSize = 21.dp,
            tint = Color.White.copy(alpha = 0.86f),
            containerColor = Color.White.copy(alpha = 0.12f),
            expandedScale = 1.06f,
            onClick = onLyrics,
        )
        LiquidGlassCircleButton(
            icon = R.drawable.speaker_apple,
            contentDescription = "Thiết bị phát",
            size = 44.dp,
            iconSize = 21.dp,
            tint = Color.White.copy(alpha = 0.86f),
            containerColor = Color.White.copy(alpha = 0.12f),
            expandedScale = 1.06f,
            onClick = onOutput,
        )
        LiquidGlassCircleButton(
            icon = R.drawable.queue_music,
            contentDescription = "Danh sách phát",
            size = 44.dp,
            iconSize = 21.dp,
            tint = Color.White.copy(alpha = 0.86f),
            containerColor = Color.White.copy(alpha = 0.12f),
            expandedScale = 1.06f,
            onClick = onQueue,
        )
    }
}
