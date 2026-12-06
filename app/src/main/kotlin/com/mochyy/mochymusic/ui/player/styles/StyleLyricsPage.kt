package com.mochyy.mochymusic.ui.player.styles

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.PlayerBackgroundStyle
import com.mochyy.mochymusic.constants.PlayerBackgroundStyleKey
import com.mochyy.mochymusic.extensions.toggleRepeatMode
import com.mochyy.mochymusic.ui.component.AppleMusicAccent
import com.mochyy.mochymusic.ui.component.LiquidGlassCircleButton
import com.mochyy.mochymusic.ui.component.LiquidGlassPillButton
import com.mochyy.mochymusic.ui.component.UiCustomTheme
import com.mochyy.mochymusic.ui.player.LyricsHeaderArtSize
import com.mochyy.mochymusic.ui.player.LyricsHeaderArtTopFromStatusBar
import com.mochyy.mochymusic.ui.player.LyricsHeaderArtX
import com.mochyy.mochymusic.ui.player.LyricsScreen
import com.mochyy.mochymusic.ui.player.QueueScreen
import com.mochyy.mochymusic.ui.player.customize.PlayerBackgroundPreview
import com.mochyy.mochymusic.ui.player.takesSoftLight
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.utils.isLandscapeWindow
import com.mochyy.mochymusic.ui.utils.resize
import com.mochyy.mochymusic.ui.utils.stableStatusBarsPadding
import com.mochyy.mochymusic.utils.makeTimeString
import com.mochyy.mochymusic.utils.rememberEnumPreference

/**
 * Full-screen lyrics experience over an alternate player style.
 * Supports Apple Music iOS portrait header + bottom transport bar as well as
 * automatic split-pane landscape layout (cover + controls on the left, live lyrics on the right)
 * with iOS 27 Liquid Glass translate, favorite, menu, and active lyrics orbs.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StyleLyricsPage(
    open: Boolean,
    onClose: () -> Unit,
    screenHeight: Dp,
    modifier: Modifier = Modifier,
    onCoveredChange: (Boolean) -> Unit = {},
    progressState: androidx.compose.runtime.MutableFloatState? = null,
    onSwitchSource: (() -> Unit)? = null,
    onTranslate: (() -> Unit)? = null,
    onMoreMenu: (() -> Unit)? = null,
    onOutput: (() -> Unit)? = null,
    onQueue: (() -> Unit)? = null,
) {
    StyleOverlayShell(
        open = open,
        onClose = onClose,
        modifier = modifier,
        onCoveredChange = onCoveredChange,
        progressState = progressState,
        modulateAlpha = true,
    ) { pageWidth, pageHeight, nav, backgroundStyle ->
        val connection = LocalPlayerConnection.current ?: return@StyleOverlayShell
        val track by connection.uiState.trackInfo.collectAsState()
        val transport by connection.uiState.transportState.collectAsState()

        val isPlaying = transport.isPlaying
        val shuffleOn = transport.shuffleModeEnabled
        val repeatMode = transport.repeatMode
        val isLiked = track.liked
        val isLandscape = isLandscapeWindow()

        if (isLandscape) {
            val direction = LocalLayoutDirection.current
            val safeInsets = WindowInsets.navigationBars.union(WindowInsets.displayCutout).asPaddingValues()
            val startInset = safeInsets.calculateStartPadding(direction)
            val endInset = safeInsets.calculateEndPadding(direction)
            val bottomInset = safeInsets.calculateBottomPadding()

            val coverScaleState = animateFloatAsState(
                targetValue = if (isPlaying) {
                    com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkPlayingScale
                } else {
                    com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkPausedScale
                },
                animationSpec = com.mochyy.mochymusic.ui.utils.MochyMotionTokens.floatSpec(
                    com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkBounceSpring,
                ),
                label = "styleLyricsCoverBreath",
            )
            val coverShape = RoundedCornerShape(UiCustomTheme.playerCoverCornerDp.dp)

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = startInset + 22.dp,
                        end = endInset + 16.dp,
                        top = 14.dp,
                        bottom = bottomInset + 12.dp,
                    ),
            ) {
                // Left pane: Cover art + title/artist + seekbar + transport
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxHeight()
                        .padding(end = 18.dp),
                ) {
                    BoxWithConstraints(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        val coverSide = minOf(maxWidth * 0.86f, maxHeight * 0.92f).coerceAtLeast(72.dp)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(coverSide)
                                .graphicsLayer {
                                    val s = coverScaleState.value
                                    scaleX = s
                                    scaleY = s
                                }
                                .shadow(
                                    elevation = 22.dp,
                                    shape = coverShape,
                                    ambientColor = Color.Black.copy(alpha = 0.65f),
                                    spotColor = Color.Black.copy(alpha = 0.72f),
                                )
                                .clip(coverShape)
                                .background(Color(0xFF1F1F26))
                                .clickable(onClick = onClose),
                        ) {
                            if (!track.thumbnailUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = track.thumbnailUrl?.resize(900, 900),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(
                                    painter = painterResource(R.drawable.music_note),
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.45f),
                                    modifier = Modifier.size(44.dp),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Column(modifier = Modifier.fillMaxWidth(0.92f)) {
                        Text(
                            text = track.title.ifBlank { "Đang phát" },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                letterSpacing = (-0.02).em,
                                color = Color.White,
                            ),
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        )
                        if (track.artist.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = track.artist,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.5.sp,
                                    color = Color.White.copy(alpha = 0.72f),
                                ),
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    CompactLyricsSeekBar(
                        onSeek = { connection.seekTo(it) },
                        modifier = Modifier.fillMaxWidth(0.92f),
                    )

                    Spacer(Modifier.height(6.dp))

                    CompactLyricsTransportRow(
                        isPlaying = isPlaying,
                        onPrevious = { connection.seekToPrevious() },
                        onPlayPause = { connection.togglePlayPause() },
                        onNext = { connection.seekToNext() },
                        modifier = Modifier.fillMaxWidth(0.92f),
                    )
                }

                // Right pane: Scrolling word-by-word lyrics + floating iOS 27 Liquid Glass action orbs
                Box(
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight(),
                ) {
                    LyricsScreen(
                        onClose = onClose,
                        screenHeight = pageHeight,
                        contentBottomInset = 12.dp,
                        onSwitchSource = onSwitchSource,
                        showHeader = false,
                        onCoverBackdrop = backgroundStyle.takesSoftLight,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 44.dp),
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 4.dp, end = 4.dp),
                    ) {
                        if (onTranslate != null) {
                            LiquidGlassCircleButton(
                                icon = R.drawable.translate,
                                contentDescription = "Dịch lời bài hát",
                                size = 36.dp,
                                iconSize = 18.dp,
                                onClick = onTranslate,
                            )
                        }
                        LiquidGlassCircleButton(
                            icon = if (isLiked) R.drawable.favorite else R.drawable.favorite_border,
                            contentDescription = "Yêu thích",
                            size = 36.dp,
                            iconSize = 18.dp,
                            active = isLiked,
                            activeColor = AppleMusicAccent,
                            onClick = { connection.toggleLike() },
                        )
                        if (onMoreMenu != null) {
                            LiquidGlassCircleButton(
                                icon = R.drawable.more_horiz,
                                contentDescription = "Tùy chọn",
                                size = 36.dp,
                                iconSize = 19.dp,
                                onClick = onMoreMenu,
                            )
                        }
                        LiquidGlassCircleButton(
                            icon = R.drawable.lyrics,
                            contentDescription = "Đóng lời bài hát",
                            size = 36.dp,
                            iconSize = 18.dp,
                            active = true,
                            activeColor = AppleMusicAccent,
                            onClick = onClose,
                        )
                    }
                }
            }
        } else {
            // Portrait layout matching iOS 27 Apple Music Lyrics:
            // Top glass bar ([v orb] ["Yêu thích" glass pill] [... orb]) + track row + live blurred lyrics + 5-button transport
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .stableStatusBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(top = 6.dp, bottom = 6.dp),
                ) {
                    LiquidGlassCircleButton(
                        icon = R.drawable.expand_more,
                        contentDescription = "Thu gọn",
                        size = 38.dp,
                        iconSize = 20.dp,
                        expandedScale = 1.06f,
                        onClick = onClose,
                    )
                    LiquidGlassPillButton(
                        height = 34.dp,
                        expandedScale = 1.04f,
                        onClick = { connection.toggleLike() },
                    ) {
                        Text(
                            text = if (isLiked) "Yêu thích" else "Đang phát",
                            style = TextStyle(
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = Color.White.copy(alpha = 0.94f),
                            ),
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                    if (onMoreMenu != null) {
                        LiquidGlassCircleButton(
                            icon = R.drawable.more_horiz,
                            contentDescription = "Tùy chọn",
                            size = 38.dp,
                            iconSize = 20.dp,
                            expandedScale = 1.06f,
                            onClick = onMoreMenu,
                        )
                    } else {
                        Spacer(Modifier.size(38.dp))
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                ) {
                    AsyncImage(
                        model = track.thumbnailUrl?.resize(300, 300),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable(onClick = onClose),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title.ifBlank { "Đang phát" },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                letterSpacing = (-0.02).em,
                                color = Color.White,
                            ),
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        )
                        if (track.artist.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = track.artist,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 14.sp,
                                    color = Color.White.copy(alpha = 0.68f),
                                ),
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (onTranslate != null) {
                            LiquidGlassCircleButton(
                                icon = R.drawable.translate,
                                contentDescription = "Dịch lời bài hát",
                                size = 38.dp,
                                iconSize = 18.dp,
                                expandedScale = 1.06f,
                                onClick = onTranslate,
                            )
                        }
                        LiquidGlassCircleButton(
                            icon = if (isLiked) R.drawable.favorite else R.drawable.favorite_border,
                            contentDescription = "Yêu thích",
                            size = 38.dp,
                            iconSize = 18.dp,
                            active = isLiked,
                            activeColor = AppleMusicAccent,
                            expandedScale = 1.06f,
                            onClick = { connection.toggleLike() },
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    LyricsScreen(
                        onClose = onClose,
                        screenHeight = screenHeight,
                        contentBottomInset = 12.dp,
                        onSwitchSource = onSwitchSource,
                        showHeader = false,
                        onCoverBackdrop = backgroundStyle.takesSoftLight,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(top = 4.dp, bottom = nav + 12.dp),
                ) {
                    CompactLyricsSeekBar(
                        onSeek = { connection.seekTo(it) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    CompactLyricsTransportRow(
                        isPlaying = isPlaying,
                        shuffleOn = shuffleOn,
                        repeatMode = repeatMode,
                        onToggleShuffle = { connection.player.shuffleModeEnabled = !shuffleOn },
                        onPrevious = { connection.seekToPrevious() },
                        onPlayPause = { connection.togglePlayPause() },
                        onNext = { connection.seekToNext() },
                        onToggleRepeat = { connection.player.toggleRepeatMode() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        LiquidGlassCircleButton(
                            icon = R.drawable.lyrics,
                            contentDescription = "Lời bài hát",
                            size = 40.dp,
                            iconSize = 20.dp,
                            active = true,
                            activeColor = AppleMusicAccent,
                            expandedScale = 1.06f,
                            onClick = onClose,
                        )
                        if (onOutput != null) {
                            LiquidGlassCircleButton(
                                icon = R.drawable.speaker_apple,
                                contentDescription = "Thiết bị phát",
                                size = 40.dp,
                                iconSize = 20.dp,
                                expandedScale = 1.06f,
                                onClick = onOutput,
                            )
                        }
                        if (onQueue != null) {
                            LiquidGlassCircleButton(
                                icon = R.drawable.queue_music,
                                contentDescription = "Danh sách phát",
                                size = 40.dp,
                                iconSize = 20.dp,
                                expandedScale = 1.06f,
                                onClick = onQueue,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactLyricsSeekBar(
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val connection = LocalPlayerConnection.current
    val progressState = connection?.uiState?.progressState?.collectAsState()
    val trackInteraction = remember { MutableInteractionSource() }
    val pressed by trackInteraction.collectIsPressedAsState()
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var barWidthPx by remember { mutableFloatStateOf(1f) }

    val durationMs by remember(progressState) {
        derivedStateOf { (progressState?.value?.duration ?: 0L).coerceAtLeast(0L) }
    }
    val rawLiveFraction by remember(progressState, durationMs) {
        derivedStateOf {
            if (durationMs > 0L) {
                ((progressState?.value?.position ?: 0L).coerceAtLeast(0L).toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f
        }
    }
    val smoothFraction by animateFloatAsState(
        targetValue = if (dragging) dragFraction else rawLiveFraction,
        animationSpec = if (dragging) {
            androidx.compose.animation.core.snap()
        } else {
            tween(durationMillis = 120, easing = androidx.compose.animation.core.LinearEasing)
        },
        label = "compactLyricsSeekProgress",
    )
    val engaged = dragging || pressed
    val expandT by animateFloatAsState(
        targetValue = if (engaged) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 420f),
        label = "compactLyricsSeekExpand",
    )

    Column(modifier = modifier) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp)
                .onSizeChanged { barWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .then(
                    if (durationMs > 0L) {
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
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .drawBehind {
                        val h = (5.dp + 4.dp * expandT).toPx().coerceAtMost(size.height)
                        val top = (size.height - h) / 2f
                        val cr = CornerRadius(h / 2f, h / 2f)
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.22f),
                            topLeft = androidx.compose.ui.geometry.Offset(0f, top),
                            size = Size(size.width, h),
                            cornerRadius = cr,
                        )
                        val fillW = (size.width * smoothFraction).coerceIn(0f, size.width)
                        if (fillW > 0f) {
                            drawRoundRect(
                                color = if (engaged) Color.White else Color.White.copy(alpha = 0.88f),
                                topLeft = androidx.compose.ui.geometry.Offset(0f, top),
                                size = Size(fillW, h),
                                cornerRadius = cr,
                            )
                        }
                    },
            )
        }
        Spacer(Modifier.height(2.dp))
        CompactLyricsSeekTimestamps(
            progressState = progressState,
            durationMs = durationMs,
            dragging = dragging,
            dragFraction = dragFraction,
        )
    }
}

@Composable
private fun CompactLyricsSeekTimestamps(
    progressState: androidx.compose.runtime.State<com.mochyy.mochymusic.ui.player.models.ProgressState>?,
    durationMs: Long,
    dragging: Boolean,
    dragFraction: Float,
) {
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
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.60f),
        )
        Text(
            text = if (durationMs > 0L) "-${makeTimeString(remainingMs)}" else "0:00",
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.60f),
        )
    }
}

@Composable
private fun CompactLyricsTransportRow(
    isPlaying: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    shuffleOn: Boolean = false,
    repeatMode: Int = Player.REPEAT_MODE_OFF,
    onToggleShuffle: (() -> Unit)? = null,
    onToggleRepeat: (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
        modifier = modifier,
    ) {
        if (onToggleShuffle != null) {
            CompactTransportButton(
                iconRes = if (shuffleOn) R.drawable.shuffle_on else R.drawable.shuffle,
                contentDescription = "Trộn bài",
                iconSize = 20.dp,
                hitSize = 40.dp,
                tint = if (shuffleOn) AppleMusicAccent else Color.White.copy(alpha = 0.65f),
                onClick = onToggleShuffle,
            )
        }
        CompactTransportButton(
            iconRes = R.drawable.skip_previous,
            contentDescription = "Bài trước",
            iconSize = 30.dp,
            hitSize = 46.dp,
            onClick = onPrevious,
        )
        CompactTransportButton(
            iconRes = if (isPlaying) R.drawable.pause_applemusic else R.drawable.play_applemusic,
            contentDescription = if (isPlaying) "Tạm dừng" else "Phát",
            iconSize = 38.dp,
            hitSize = 54.dp,
            onClick = onPlayPause,
        )
        CompactTransportButton(
            iconRes = R.drawable.skip_next,
            contentDescription = "Bài tiếp",
            iconSize = 30.dp,
            hitSize = 46.dp,
            onClick = onNext,
        )
        if (onToggleRepeat != null) {
            val repeatIcon = when (repeatMode) {
                Player.REPEAT_MODE_ONE -> R.drawable.repeat_one_on
                Player.REPEAT_MODE_ALL -> R.drawable.repeat_on
                else -> R.drawable.repeat
            }
            CompactTransportButton(
                iconRes = repeatIcon,
                contentDescription = "Lặp lại",
                iconSize = 20.dp,
                hitSize = 40.dp,
                tint = if (repeatMode != Player.REPEAT_MODE_OFF) AppleMusicAccent else Color.White.copy(alpha = 0.65f),
                onClick = onToggleRepeat,
            )
        }
    }
}

@Composable
private fun CompactTransportButton(
    iconRes: Int,
    contentDescription: String,
    iconSize: Dp,
    hitSize: Dp,
    onClick: () -> Unit,
    tint: Color = Color.White,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 460f),
        label = "compactTransportScale",
    )
    val pressAlpha by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = tween(120),
        label = "compactTransportHalo",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(hitSize)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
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

// the queue over the poster, from its chevron menu: the same page as the lyrics, with the flagship's queue list in it
@Composable
fun StyleQueuePage(
    open: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onCoveredChange: (Boolean) -> Unit = {},
    progressState: androidx.compose.runtime.MutableFloatState? = null,
) {
    StyleOverlayPage(
        open = open,
        onClose = onClose,
        modifier = modifier,
        onCoveredChange = onCoveredChange,
        progressState = progressState,
    ) { nav, _ ->
        QueueScreen(
            onClose = onClose,
            contentBottomInset = nav + 28.dp,
            controlsClearance = 0.dp,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun StyleOverlayShell(
    open: Boolean,
    onClose: () -> Unit,
    modifier: Modifier,
    onCoveredChange: (Boolean) -> Unit,
    progressState: androidx.compose.runtime.MutableFloatState? = null,
    modulateAlpha: Boolean = false,
    content: @Composable (pageWidth: Dp, pageHeight: Dp, nav: Dp, backgroundStyle: PlayerBackgroundStyle) -> Unit,
) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(open) {
        if (!com.mochyy.mochymusic.ui.utils.AppMotion.enabled ||
            !com.mochyy.mochymusic.ui.utils.AppMotion.playerLyricsTransitionsEnabled
        ) {
            shown.snapTo(if (open) 1f else 0f)
        } else {
            val spec = com.mochyy.mochymusic.ui.utils.MochyMotionTokens.floatSpec(
                if (open) {
                    com.mochyy.mochymusic.ui.utils.MochyMotionTokens.OverlayOpenSpring
                } else {
                    com.mochyy.mochymusic.ui.utils.MochyMotionTokens.OverlayCloseSpring
                },
            )
            shown.animateTo(if (open) 1f else 0f, spec)
        }
    }
    androidx.compose.runtime.DisposableEffect(progressState) {
        onDispose { progressState?.floatValue = 0f }
    }
    LaunchedEffect(progressState) {
        if (progressState != null) {
            snapshotFlow { shown.value.coerceIn(0f, 1f) }.collect { progressState.floatValue = it }
        }
    }
    BackHandler(enabled = open, onBack = onClose)
    val currentOnCovered by rememberUpdatedState(onCoveredChange)
    LaunchedEffect(Unit) {
        snapshotFlow { shown.value >= 0.999f }
            .collect { currentOnCovered(it) }
    }
    if (!open && shown.value < 0.001f) return

    val connection = LocalPlayerConnection.current ?: return
    val track by connection.uiState.trackInfo.collectAsState()
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val backgroundStyle by rememberEnumPreference(
        PlayerBackgroundStyleKey,
        PlayerBackgroundStyle.COVER_GRADIENT,
    )
    val isColorOS = com.mochyy.mochymusic.ui.utils.AppMotion.motionStyle ==
        com.mochyy.mochymusic.constants.TransitionMotionStyle.COLOROS
    val density = androidx.compose.ui.platform.LocalDensity.current
    val rimStroke = remember(density) { Stroke(width = with(density) { 1.dp.toPx() }) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = shown.value
                val clamped = p.coerceIn(0f, 1f)
                val flight = (1f - clamped).coerceIn(0f, 1f)
                alpha = (clamped * 1.45f).coerceIn(0f, 1f)
                if (com.mochyy.mochymusic.ui.utils.AppMotion.playerLyricsTransitionsActive) {
                    val baseScale = if (isColorOS) 0.85f else 0.90f
                    val s = baseScale + (1f - baseScale) * p.coerceIn(0f, 1.04f)
                    scaleX = s
                    scaleY = s
                    val travel = if (isColorOS) 52.dp else 76.dp
                    translationY = (1f - p) * travel.toPx()
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.56f)
                    val maxCorner = if (isColorOS) 38f else 30f
                    val cornerIdx = (maxCorner * flight).toInt().coerceIn(0, 38)
                    if (cornerIdx > 0) {
                        shape = com.mochyy.mochymusic.ui.utils.transitionCornerShape(cornerIdx)
                        clip = true
                        shadowElevation = (24.dp * flight).toPx()
                    } else {
                        shape = androidx.compose.ui.graphics.RectangleShape
                        clip = false
                        shadowElevation = 0f
                    }
                } else {
                    shape = androidx.compose.ui.graphics.RectangleShape
                    clip = false
                    shadowElevation = 0f
                }
            }
            .drawWithContent {
                drawContent()
                val flight = (1f - shown.value.coerceIn(0f, 1f))
                if (flight > 0.015f && com.mochyy.mochymusic.ui.utils.AppMotion.playerLyricsTransitionsActive) {
                    val maxCorner = if (isColorOS) 38f else 30f
                    val cornerPx = (maxCorner * flight).dp.toPx()
                    drawRoundRect(
                        color = Color.White.copy(alpha = (if (isColorOS) 0.18f else 0.12f) * flight),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerPx, cornerPx),
                        style = rimStroke,
                    )
                }
            },
    ) {
        val pageWidth = maxWidth
        val pageHeight = maxHeight
        // the player's own background, as under the flagship's lyrics: nothing of the style shows through
        Box(
            Modifier.fillMaxSize(),
        ) {
            PlayerBackgroundPreview(
                style = backgroundStyle,
                thumbnailUrl = track.thumbnailUrl,
                width = pageWidth,
                height = pageHeight,
                animate = true,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = shown.value.coerceIn(0f, 1f)
                    alpha = p
                    if (modulateAlpha) compositingStrategy = CompositingStrategy.ModulateAlpha
                },
        ) {
            content(pageWidth, pageHeight, nav, backgroundStyle)
        }
    }
}

// a page that rises over a style on the player's own background, with the cover and title where the flagship's header sits; [content] gets the nav bar's height and that background
@Composable
private fun StyleOverlayPage(
    open: Boolean,
    onClose: () -> Unit,
    modifier: Modifier,
    onCoveredChange: (Boolean) -> Unit,
    progressState: androidx.compose.runtime.MutableFloatState? = null,
    // the rows fade one by one instead of in one buffer, which would cut soft-lit lyrics off from the background
    modulateAlpha: Boolean = false,
    content: @Composable (nav: Dp, backgroundStyle: PlayerBackgroundStyle) -> Unit,
) {
    StyleOverlayShell(
        open = open,
        onClose = onClose,
        modifier = modifier,
        onCoveredChange = onCoveredChange,
        progressState = progressState,
        modulateAlpha = modulateAlpha,
    ) { _, _, nav, backgroundStyle ->
        val connection = LocalPlayerConnection.current ?: return@StyleOverlayShell
        val track by connection.uiState.trackInfo.collectAsState()
        // where the flagship's cover morphs to on its lyrics page; the page's own hit box over it closes
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .stableStatusBarsPadding()
                .padding(start = LyricsHeaderArtX, top = LyricsHeaderArtTopFromStatusBar, end = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = track.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(LyricsHeaderArtSize)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.08f)),
                )
                Spacer(Modifier.size(18.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        track.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 19.sp, letterSpacing = (-0.03).em, color = Color.White),
                    )
                    if (track.artist.isNotBlank()) {
                        Text(
                            track.artist,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, letterSpacing = (-0.02).em, color = Color.White.copy(alpha = 0.6f)),
                        )
                    }
                }
            }
        }
        content(nav, backgroundStyle)
    }
}
