package com.mochyy.mochymusic.ui.player.styles

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import com.mochyy.mochymusic.ui.component.ChromeSurface
import com.mochyy.mochymusic.ui.component.FrostedChromeGlass
import com.mochyy.mochymusic.ui.component.GlassState
import com.mochyy.mochymusic.ui.component.bounceClick
import com.mochyy.mochymusic.ui.component.glassRoot
import com.mochyy.mochymusic.ui.component.liquidGlassPress
import com.mochyy.mochymusic.ui.player.BestPart
import com.mochyy.mochymusic.ui.player.BestPartJumpChip
import com.mochyy.mochymusic.ui.player.bestPartTrackMarker
import com.mochyy.mochymusic.ui.player.rememberBestPart
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.mochyy.mochymusic.ui.component.CustomUiWallpaperLayer
import com.mochyy.mochymusic.ui.component.UiCustomTheme
import com.mochyy.mochymusic.ui.player.flagship.AmbientBackdrop
import com.mochyy.mochymusic.ui.player.flagship.FollowPicture
import com.mochyy.mochymusic.ui.player.flagship.rememberAmbientColors
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.utils.resize
import com.mochyy.mochymusic.utils.makeTimeString

private val GlassCardRim = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.54f),
    0.42f to Color.White.copy(alpha = 0.08f),
    0.62f to Color.White.copy(alpha = 0.08f),
    1f to Color.White.copy(alpha = 0.36f),
)

private val LiquidGlassFallbackFill = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.16f),
    0.45f to Color(0xFF14151D).copy(alpha = 0.40f),
    1f to Color(0xFF101118).copy(alpha = 0.52f),
)

private val LiquidGlassArtworkRim = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.44f),
    0.40f to Color.White.copy(alpha = 0.06f),
    0.64f to Color.White.copy(alpha = 0.06f),
    1f to Color.White.copy(alpha = 0.28f),
)

private val LiquidGlassPlayFill = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.34f),
    0.48f to Color.White.copy(alpha = 0.14f),
    1f to Color.White.copy(alpha = 0.24f),
)

private val LiquidGlassPlayRim = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.78f),
    0.42f to Color.White.copy(alpha = 0.14f),
    0.62f to Color.White.copy(alpha = 0.14f),
    1f to Color.White.copy(alpha = 0.56f),
)

private val EditorialScrim = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.15f),
    0.45f to Color.Black.copy(alpha = 0.55f),
    0.78f to Color(0xFF0A0A0D).copy(alpha = 0.92f),
    1f to Color(0xFF070709),
)

@Composable
private fun StyleBackdropWithWallpaper(
    artworkUrl: String?,
    preview: Boolean,
    darkScrim: Brush,
) {
    val ambient = rememberAmbientColors()
    FollowPicture(ambient, artworkUrl)
    val clock = rememberBackdropClock(running = !preview)
    Box(Modifier.fillMaxSize()) {
        val customBg = UiCustomTheme.customBgPath
        if (UiCustomTheme.applyBgToPlayer && !customBg.isNullOrBlank()) {
            CustomUiWallpaperLayer(modifier = Modifier.fillMaxSize())
        } else {
            AmbientBackdrop(
                colors = ambient,
                time = if (preview) ({ 0f }) else clock,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(darkScrim),
        )
    }
}

// ============================================================================================
// 1. LIQUID GLASS PLAYER (Authentic Apple iOS 26 Live-Refracting Liquid Glass)
// ============================================================================================

@Composable
private fun LiquidGlassPanel(
    glassState: GlassState?,
    shape: Shape,
    modifier: Modifier = Modifier,
    shadowDp: Dp = 18.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .shadow(
                elevation = shadowDp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.44f),
                spotColor = Color.Black.copy(alpha = 0.56f),
            )
            .clip(shape),
    ) {
        if (glassState != null) {
            FrostedChromeGlass(
                state = glassState,
                pureBlack = false,
                accentWash = null,
                surface = ChromeSurface.MiniPlayer,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(LiquidGlassFallbackFill)
                    .border(1.dp, GlassCardRim, shape),
            )
        }
        content()
    }
}

@Composable
private fun LiquidGlassLiveOrb(
    iconRes: Int,
    contentDescription: String,
    glassState: GlassState?,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    tint: Color = Color.White.copy(alpha = 0.94f),
) {
    val interaction = remember { MutableInteractionSource() }
    LiquidGlassPanel(
        glassState = glassState,
        shape = CircleShape,
        shadowDp = 12.dp,
        modifier = modifier
            .size(size)
            .liquidGlassPress(expandedScale = 1.07f, maxTilt = 3.5f, cornerRadiusFraction = 0.5f, enabled = enabled)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier
                .align(Alignment.Center)
                .size(iconSize),
        )
    }
}

@Composable
private fun LiquidGlassArtworkStage(
    artworkUrl: String?,
    coverCorner: Dp,
    coverScale: Float,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier,
    ) {
        val artSize = minOf(maxWidth, maxHeight)
        val artShape = RoundedCornerShape(coverCorner)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(artSize)
                .graphicsLayer {
                    scaleX = coverScale
                    scaleY = coverScale
                    val liftT = ((coverScale - com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkPausedScale) /
                        (com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkPlayingScale - com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkPausedScale))
                        .coerceIn(0f, 1.2f)
                    shadowElevation = (12.dp + 20.dp * liftT).toPx()
                    shape = artShape
                    clip = false
                    ambientShadowColor = Color.Black.copy(alpha = 0.58f)
                    spotShadowColor = Color.Black.copy(alpha = 0.70f)
                }
                .clip(artShape)
                .border(1.2.dp, LiquidGlassArtworkRim, artShape),
        ) {
            CoverArtBox(
                artworkUrl = artworkUrl,
                shape = artShape,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun LiquidGlassControlDeck(
    track: StyleTrack,
    isPlaying: Boolean,
    shuffleOn: Boolean,
    repeatMode: Int,
    isLiked: Boolean,
    cardCorner: Dp,
    accent: Color,
    playerGlass: GlassState?,
    preview: Boolean,
    actions: StyleActions,
    modifier: Modifier = Modifier,
) {
    val connection = LocalPlayerConnection.current
    val cardShape = RoundedCornerShape(cardCorner)
    val playInteraction = remember { MutableInteractionSource() }
    val repeatIcon = when (repeatMode) {
        Player.REPEAT_MODE_ONE -> R.drawable.repeat_one_on
        Player.REPEAT_MODE_ALL -> R.drawable.repeat_on
        else -> R.drawable.repeat
    }

    Column(modifier = modifier) {
        // Live-refracting Apple iOS 26 Liquid Glass Control Capsule
        LiquidGlassPanel(
            glassState = playerGlass,
            shape = cardShape,
            shadowDp = 22.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title.ifBlank { "Đang phát" },
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        )
                        if (track.artist.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = track.artist,
                                fontFamily = InterFontFamily,
                                fontSize = 14.5.sp,
                                color = Color.White.copy(alpha = 0.76f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    GlassCircleButton(
                        iconRes = if (isLiked) R.drawable.favorite else R.drawable.favorite_border,
                        tint = if (isLiked) accent else Color.White.copy(alpha = 0.94f),
                        size = 40.dp,
                        iconSize = 20.dp,
                        onClick = { if (!preview) connection?.service?.toggleLike() },
                    )
                }

                Spacer(Modifier.height(14.dp))

                SharedCapsuleSeekBar(
                    activeColor = Color.White,
                    enabled = !preview,
                    onSeek = { connection?.seekTo(it) },
                )

                Spacer(Modifier.height(16.dp))

                // 5-button Apple iOS 26 Transport Row with central crystal Liquid Glass Play/Pause orb
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    StyleNavAction(
                        iconRes = if (shuffleOn) R.drawable.shuffle_on else R.drawable.shuffle,
                        contentDescription = "Trộn bài",
                        tint = if (shuffleOn) accent else Color.White.copy(alpha = 0.68f),
                        iconSize = 21.dp,
                    ) { if (!preview) connection?.player?.shuffleModeEnabled = !shuffleOn }

                    StyleNavAction(
                        iconRes = R.drawable.skip_previous,
                        contentDescription = "Bài trước",
                        tint = Color.White.copy(alpha = 0.94f),
                        iconSize = 32.dp,
                    ) { if (!preview) connection?.seekToPrevious() }

                    // Translucent crystal glass Play/Pause dome orb (glass-on-glass depth)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(68.dp)
                            .liquidGlassPress(
                                expandedScale = 1.07f,
                                maxTilt = 4.0f,
                                cornerRadiusFraction = 0.5f,
                                enabled = !preview,
                            )
                            .shadow(
                                elevation = 14.dp,
                                shape = CircleShape,
                                ambientColor = Color.Black.copy(alpha = 0.42f),
                                spotColor = Color.Black.copy(alpha = 0.52f),
                            )
                            .clip(CircleShape)
                            .background(LiquidGlassPlayFill)
                            .border(1.25.dp, LiquidGlassPlayRim, CircleShape)
                            .clickable(
                                interactionSource = playInteraction,
                                indication = null,
                                enabled = !preview,
                            ) { connection?.togglePlayPause() },
                    ) {
                        AnimatedContent(
                            targetState = isPlaying,
                            transitionSpec = {
                                (fadeIn(tween(150)) + scaleIn(initialScale = 0.78f, animationSpec = tween(170))) togetherWith
                                    (fadeOut(tween(120)) + scaleOut(targetScale = 0.78f, animationSpec = tween(120)))
                            },
                            label = "liquidPlayPauseIcon",
                        ) { playing ->
                            Icon(
                                painter = painterResource(if (playing) R.drawable.pause_applemusic else R.drawable.play_applemusic),
                                contentDescription = "Phát / Tạm dừng",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }

                    StyleNavAction(
                        iconRes = R.drawable.skip_next,
                        contentDescription = "Bài tiếp",
                        tint = Color.White.copy(alpha = 0.94f),
                        iconSize = 32.dp,
                    ) { if (!preview) connection?.seekToNext() }

                    StyleNavAction(
                        iconRes = repeatIcon,
                        contentDescription = "Lặp lại",
                        tint = if (repeatMode != Player.REPEAT_MODE_OFF) accent else Color.White.copy(alpha = 0.68f),
                        iconSize = 21.dp,
                    ) { if (!preview) connection?.player?.toggleRepeatMode() }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Floating Live-Refracting Apple iOS 26 Liquid Glass Action Dock Pill
        LiquidGlassPanel(
            glassState = playerGlass,
            shape = CircleShape,
            shadowDp = 16.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp),
            ) {
                StyleNavAction(R.drawable.lyrics, "Lời bài hát", tint = Color.White.copy(alpha = 0.90f)) {
                    if (!preview) actions.onLyrics?.invoke()
                }
                StyleNavAction(R.drawable.speaker_apple, "Thiết bị", tint = Color.White.copy(alpha = 0.90f)) {
                    if (!preview) actions.onOpenSheet?.invoke(SheetKind.Output)
                }
                StyleNavAction(R.drawable.queue_music, "Danh sách", tint = Color.White.copy(alpha = 0.90f)) {
                    if (!preview) actions.onQueue?.invoke()
                }
                StyleNavAction(R.drawable.more_horiz, "Thêm", tint = Color.White.copy(alpha = 0.90f)) {
                    if (!preview) actions.onOtherMenu()
                }
            }
        }
    }
}

@Composable
internal fun LiquidGlassPlayerStyle(
    actions: StyleActions,
    modifier: Modifier = Modifier,
    preview: Boolean = false,
) {
    val connection = LocalPlayerConnection.current
    val tones = rememberStyleTones()
    val track = rememberStyleTrack()
    val transport = connection?.uiState?.transportState?.collectAsState()?.value
    val currentSong = connection?.currentSong?.collectAsState(initial = null)?.value

    val isPlaying = transport?.isPlaying == true
    val shuffleOn = transport?.shuffleModeEnabled == true
    val repeatMode = transport?.repeatMode ?: Player.REPEAT_MODE_OFF
    val isLiked = currentSong?.song?.liked == true
    val coverCorner = UiCustomTheme.playerCoverCornerDp.dp
    val cardCorner = UiCustomTheme.dockCornerDp.coerceIn(22f, 32f).dp
    val accent = AppleMusicAccent
    // Capture the live ambient artwork backdrop so every glass panel refracts real light via AGSL/GLES
    val playerGlass = remember(preview) { if (preview) null else GlassState() }

    StyleFrame(
        preview = preview,
        modifier = modifier,
        tones = tones,
        background = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (playerGlass != null) Modifier.glassRoot(playerGlass) else Modifier),
            ) {
                StyleBackdropWithWallpaper(
                    artworkUrl = track.artwork,
                    preview = preview,
                    darkScrim = Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.10f),
                        0.5f to Color.Black.copy(alpha = 0.18f),
                        1f to Color.Black.copy(alpha = 0.42f),
                    ),
                )
            }
        },
    ) { landscape, _, _ ->
        val insets = styleInsets(landscape)
        val coverScale by animateFloatAsState(
            targetValue = if (isPlaying || preview) {
                com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkPlayingScale
            } else {
                com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkPausedScale
            },
            animationSpec = com.mochyy.mochymusic.ui.utils.MochyMotionTokens.floatSpec(
                com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkBounceSpring,
            ),
            label = "liquidCoverScale",
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = insets.start + 20.dp,
                    end = insets.end + 20.dp,
                    top = insets.top + 8.dp,
                    bottom = insets.bottom + 16.dp,
                ),
        ) {
            // Top Apple iOS 26 Liquid Glass Bar: Collapse Orb · Grabber · Rotate Orb
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                LiquidGlassLiveOrb(
                    iconRes = R.drawable.expand_more,
                    contentDescription = "Thu gọn",
                    glassState = playerGlass,
                    enabled = !preview,
                    onClick = { actions.onClose() },
                )
                Box(
                    modifier = Modifier
                        .width(40.dp)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.36f))
                        .clickable(enabled = !preview) { actions.onClose() },
                )
                val turn = actions.turn
                if (turn != null) {
                    LiquidGlassLiveOrb(
                        iconRes = R.drawable.screen_rotation,
                        contentDescription = "Xoay màn hình",
                        glassState = playerGlass,
                        enabled = !preview,
                        iconSize = 18.dp,
                        onClick = { turn.toggle() },
                    )
                } else {
                    Spacer(Modifier.size(40.dp))
                }
            }

            if (landscape) {
                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    LiquidGlassArtworkStage(
                        artworkUrl = track.artwork,
                        coverCorner = coverCorner,
                        coverScale = coverScale,
                        modifier = Modifier
                            .weight(0.92f)
                            .fillMaxHeight()
                            .padding(vertical = 4.dp),
                    )
                    LiquidGlassControlDeck(
                        track = track,
                        isPlaying = isPlaying,
                        shuffleOn = shuffleOn,
                        repeatMode = repeatMode,
                        isLiked = isLiked,
                        cardCorner = cardCorner,
                        accent = accent,
                        playerGlass = playerGlass,
                        preview = preview,
                        actions = actions,
                        modifier = Modifier.weight(1.08f),
                    )
                }
            } else {
                LiquidGlassArtworkStage(
                    artworkUrl = track.artwork,
                    coverCorner = coverCorner,
                    coverScale = coverScale,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                )
                LiquidGlassControlDeck(
                    track = track,
                    isPlaying = isPlaying,
                    shuffleOn = shuffleOn,
                    repeatMode = repeatMode,
                    isLiked = isLiked,
                    cardCorner = cardCorner,
                    accent = accent,
                    playerGlass = playerGlass,
                    preview = preview,
                    actions = actions,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

// ============================================================================================
// 2. VINYL CD PLAYER (Continuously Rotating Glossy Disc + Glow Controls)
// ============================================================================================

@Composable
internal fun VinylCdPlayerStyle(
    actions: StyleActions,
    modifier: Modifier = Modifier,
    preview: Boolean = false,
) {
    val connection = LocalPlayerConnection.current
    val tones = rememberStyleTones()
    val track = rememberStyleTrack()
    val transport = connection?.uiState?.transportState?.collectAsState()?.value
    val currentSong = connection?.currentSong?.collectAsState(initial = null)?.value

    val isPlaying = transport?.isPlaying == true
    val isLiked = currentSong?.song?.liked == true
    val accent = AppleMusicAccent

    // Smooth continuous rotation (26 deg/sec) that sleeps when paused, collapsed, or covered
    var angle by remember { mutableFloatStateOf(0f) }
    val showing = rememberStyleShowing()
    LaunchedEffect(isPlaying, preview, showing) {
        if (preview || !isPlaying) return@LaunchedEffect
        snapshotFlow { showing() }.collectLatest { visible ->
            if (!visible) return@collectLatest
            var lastNs = 0L
            while (true) {
                withFrameNanos { now ->
                    if (lastNs != 0L) {
                        val dtSec = (now - lastNs) / 1_000_000_000f
                        angle = (angle + dtSec * 26f) % 360f
                    }
                    lastNs = now
                }
            }
        }
    }

    StyleFrame(
        preview = preview,
        modifier = modifier,
        tones = tones,
        background = {
            StyleBackdropWithWallpaper(
                artworkUrl = track.artwork,
                preview = preview,
                darkScrim = Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.28f),
                    0.55f to Color.Black.copy(alpha = 0.42f),
                    1f to Color.Black.copy(alpha = 0.72f),
                ),
            )
        },
    ) { landscape, _, _ ->
        val insets = styleInsets(landscape)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = insets.start + 26.dp,
                    end = insets.end + 26.dp,
                    top = insets.top + 10.dp,
                    bottom = insets.bottom + 20.dp,
                ),
        ) {
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.34f))
                    .clickable(enabled = !preview) { actions.onClose() },
            )

            // Spinning Vinyl / CD Stage
            BoxWithConstraints(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 18.dp),
            ) {
                val discSize = minOf(maxWidth, maxHeight) * 0.94f
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(discSize)
                        .shadow(28.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                        .graphicsLayer { rotationZ = angle },
                ) {
                    // Outer dark vinyl disc with concentric grooves & glossy sheen
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r = size.minDimension / 2f
                        drawCircle(
                            brush = Brush.radialGradient(
                                0f to Color(0xFF202026),
                                0.55f to Color(0xFF101014),
                                0.85f to Color(0xFF18181F),
                                1f to Color(0xFF0A0A0E),
                            ),
                            radius = r,
                        )
                        // Subtle vinyl grooves
                        for (i in 1..6) {
                            val gr = r * (0.56f + i * 0.065f)
                            drawCircle(
                                color = Color.White.copy(alpha = if (i % 2 == 0) 0.07f else 0.035f),
                                radius = gr,
                                style = Stroke(width = 1.dp.toPx()),
                            )
                        }
                        // Diagonal glossy sheen reflection
                        drawCircle(
                            brush = Brush.sweepGradient(
                                0.0f to Color.Transparent,
                                0.12f to Color.White.copy(alpha = 0.15f),
                                0.24f to Color.Transparent,
                                0.50f to Color.Transparent,
                                0.62f to Color.White.copy(alpha = 0.13f),
                                0.74f to Color.Transparent,
                                1.0f to Color.Transparent,
                            ),
                            radius = r * 0.98f,
                        )
                        // Outer chrome hairline rim
                        drawCircle(
                            color = Color.White.copy(alpha = 0.22f),
                            radius = r - 1.dp.toPx(),
                            style = Stroke(width = 1.5.dp.toPx()),
                        )
                    }

                    // Center album label
                    CoverArtBox(
                        artworkUrl = track.artwork,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(discSize * 0.54f)
                            .border(2.dp, accent.copy(alpha = 0.55f), CircleShape),
                    )

                    // Spindle center hole
                    Box(
                        modifier = Modifier
                            .size(discSize * 0.12f)
                            .clip(CircleShape)
                            .background(Color(0xFF111116))
                            .border(2.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                    )
                }
            }

            // Centered Editorial Title & Artist
            Text(
                text = track.title.ifBlank { "Đang phát" },
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .basicMarquee(iterations = Int.MAX_VALUE),
            )
            if (track.artist.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = track.artist,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    color = Color.White.copy(alpha = 0.68f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(22.dp))

            SharedCapsuleSeekBar(
                activeColor = accent,
                enabled = !preview,
                onSeek = { connection?.seekTo(it) },
            )

            Spacer(Modifier.height(24.dp))

            // Transport row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.fillMaxWidth(),
            ) {
                StyleNavAction(
                    iconRes = if (isLiked) R.drawable.favorite else R.drawable.favorite_border,
                    contentDescription = "Yêu thích",
                    tint = if (isLiked) accent else Color.White.copy(alpha = 0.78f),
                ) { if (!preview) connection?.service?.toggleLike() }

                StyleNavAction(R.drawable.skip_previous, "Bài trước", iconSize = 32.dp) {
                    if (!preview) connection?.seekToPrevious()
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(66.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable(enabled = !preview) { connection?.togglePlayPause() },
                ) {
                    Icon(
                        painter = painterResource(if (isPlaying) R.drawable.pause_applemusic else R.drawable.play_applemusic),
                        contentDescription = "Phát / Tạm dừng",
                        tint = Color.Black,
                        modifier = Modifier.size(30.dp),
                    )
                }

                StyleNavAction(R.drawable.skip_next, "Bài tiếp", iconSize = 32.dp) {
                    if (!preview) connection?.seekToNext()
                }

                StyleNavAction(R.drawable.more_horiz, "Tùy chọn") {
                    if (!preview) actions.onOtherMenu()
                }
            }

            Spacer(Modifier.height(20.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.fillMaxWidth(),
            ) {
                StyleNavAction(R.drawable.lyrics, "Lời bài hát") { if (!preview) actions.onLyrics?.invoke() }
                StyleNavAction(R.drawable.speaker_apple, "Thiết bị") { if (!preview) actions.onOpenSheet?.invoke(SheetKind.Output) }
                StyleNavAction(R.drawable.queue_music, "Danh sách") { if (!preview) actions.onQueue?.invoke() }
            }
        }
    }
}

// ============================================================================================
// 3. MINIMAL DARK / EDITORIAL PLAYER (Full Shuffle/Repeat + Live Glowing Lyrics Preview Card)
// ============================================================================================

@Composable
internal fun MinimalDarkPlayerStyle(
    actions: StyleActions,
    modifier: Modifier = Modifier,
    preview: Boolean = false,
) {
    val connection = LocalPlayerConnection.current
    val tones = rememberStyleTones()
    val track = rememberStyleTrack()
    val lyrics = rememberStyleLyrics(readings = false)
    val transport = connection?.uiState?.transportState?.collectAsState()?.value
    val currentSong = connection?.currentSong?.collectAsState(initial = null)?.value

    val isPlaying = transport?.isPlaying == true
    val shuffleOn = transport?.shuffleModeEnabled == true
    val repeatMode = transport?.repeatMode ?: Player.REPEAT_MODE_OFF
    val isLiked = currentSong?.song?.liked == true
    val accent = AppleMusicAccent
    val coverCorner = UiCustomTheme.playerCoverCornerDp.dp

    StyleFrame(
        preview = preview,
        modifier = modifier,
        tones = tones,
        background = {
            StyleBackdropWithWallpaper(
                artworkUrl = track.artwork,
                preview = preview,
                darkScrim = EditorialScrim,
            )
        },
    ) { landscape, _, _ ->
        val insets = styleInsets(landscape)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = insets.start + 24.dp,
                    end = insets.end + 24.dp,
                    top = insets.top + 10.dp,
                    bottom = insets.bottom + 18.dp,
                ),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.32f))
                        .clickable(enabled = !preview) { actions.onClose() },
                )
                Text(
                    text = track.album.ifBlank { "ĐANG PHÁT" }.uppercase(),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 1.2.sp,
                    color = Color.White.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                    textAlign = TextAlign.Center,
                )
                StyleNavAction(R.drawable.more_horiz, "Tùy chọn", iconSize = 20.dp) {
                    if (!preview) actions.onOtherMenu()
                }
            }

            BoxWithConstraints(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 14.dp),
            ) {
                val size = minOf(maxWidth, maxHeight)
                val coverShape = RoundedCornerShape(coverCorner)
                val coverScale by animateFloatAsState(
                    targetValue = if (isPlaying || preview) {
                        com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkPlayingScale
                    } else {
                        com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkPausedScale
                    },
                    animationSpec = com.mochyy.mochymusic.ui.utils.MochyMotionTokens.floatSpec(
                        com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkBounceSpring,
                    ),
                    label = "minimalCoverScale",
                )
                CoverArtBox(
                    artworkUrl = track.artwork,
                    shape = coverShape,
                    modifier = Modifier
                        .size(size)
                        .graphicsLayer {
                            scaleX = coverScale
                            scaleY = coverScale
                            val liftT = ((coverScale - com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkPausedScale) /
                                (com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkPlayingScale - com.mochyy.mochymusic.ui.utils.MochyMotionTokens.ArtworkPausedScale))
                                .coerceIn(0f, 1.2f)
                            shadowElevation = (10.dp + 18.dp * liftT).toPx()
                            shape = coverShape
                            clip = false
                            ambientShadowColor = Color.Black.copy(alpha = 0.6f)
                            spotShadowColor = Color.Black.copy(alpha = 0.7f)
                        },
                )
            }

            // Title + Like row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title.ifBlank { "Đang phát" },
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 21.sp,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                    )
                    if (track.artist.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = track.artist,
                            fontFamily = InterFontFamily,
                            fontSize = 14.5.sp,
                            color = Color.White.copy(alpha = 0.68f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                StyleNavAction(
                    iconRes = if (isLiked) R.drawable.favorite else R.drawable.favorite_border,
                    contentDescription = "Yêu thích",
                    tint = if (isLiked) accent else Color.White.copy(alpha = 0.85f),
                    iconSize = 24.dp,
                ) { if (!preview) connection?.service?.toggleLike() }
            }

            Spacer(Modifier.height(14.dp))

            SharedCapsuleSeekBar(
                activeColor = accent,
                enabled = !preview,
                onSeek = { connection?.seekTo(it) },
            )

            Spacer(Modifier.height(16.dp))

            // Full 5-button Editorial Transport (Shuffle • Prev • Play • Next • Repeat)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                StyleNavAction(
                    iconRes = if (shuffleOn) R.drawable.shuffle_on else R.drawable.shuffle,
                    contentDescription = "Trộn bài",
                    tint = if (shuffleOn) accent else Color.White.copy(alpha = 0.62f),
                    iconSize = 21.dp,
                ) { if (!preview) connection?.player?.shuffleModeEnabled = !shuffleOn }

                StyleNavAction(R.drawable.skip_previous, "Bài trước", iconSize = 32.dp) {
                    if (!preview) connection?.seekToPrevious()
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(accent)
                        .clickable(enabled = !preview) { connection?.togglePlayPause() },
                ) {
                    Icon(
                        painter = painterResource(if (isPlaying) R.drawable.pause_applemusic else R.drawable.play_applemusic),
                        contentDescription = "Phát / Tạm dừng",
                        tint = Color.White,
                        modifier = Modifier.size(30.dp),
                    )
                }

                StyleNavAction(R.drawable.skip_next, "Bài tiếp", iconSize = 32.dp) {
                    if (!preview) connection?.seekToNext()
                }

                val repeatIcon = when (repeatMode) {
                    Player.REPEAT_MODE_ONE -> R.drawable.repeat_one_on
                    Player.REPEAT_MODE_ALL -> R.drawable.repeat_on
                    else -> R.drawable.repeat
                }
                StyleNavAction(
                    iconRes = repeatIcon,
                    contentDescription = "Lặp lại",
                    tint = if (repeatMode != Player.REPEAT_MODE_OFF) accent else Color.White.copy(alpha = 0.62f),
                    iconSize = 21.dp,
                ) { if (!preview) connection?.player?.toggleRepeatMode() }
            }

            Spacer(Modifier.height(16.dp))

            // Embedded Live Glowing Lyrics Preview Card + Queue/Output icons
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(accent.copy(alpha = 0.16f))
                        .border(0.8.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                        .clickable(enabled = !preview) { actions.onLyrics?.invoke() }
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                ) {
                    MinimalLiveLyricPreview(
                        lines = lyrics.lines,
                        accent = accent,
                    )
                }
                GlassCircleButton(
                    iconRes = R.drawable.speaker_apple,
                    tint = Color.White.copy(alpha = 0.85f),
                    size = 42.dp,
                    iconSize = 19.dp,
                    onClick = { if (!preview) actions.onOpenSheet?.invoke(SheetKind.Output) },
                )
                GlassCircleButton(
                    iconRes = R.drawable.queue_music,
                    tint = Color.White.copy(alpha = 0.85f),
                    size = 42.dp,
                    iconSize = 19.dp,
                    onClick = { if (!preview) actions.onQueue?.invoke() },
                )
            }
        }
    }
}

// ============================================================================================
// Shared helpers for Extra Player Styles
// ============================================================================================

@Composable
private fun CoverArtBox(
    artworkUrl: String?,
    shape: androidx.compose.ui.graphics.Shape,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(shape)
            .background(Color(0xFF1D1D24)),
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
                modifier = Modifier.size(56.dp),
            )
        }
    }
}

@Composable
private fun GlassCircleButton(
    iconRes: Int,
    tint: Color,
    size: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 480f),
        label = "glassBtnScale",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(LiquidGlassPlayFill)
            .border(1.dp, GlassCardRim, CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun StyleNavAction(
    iconRes: Int,
    contentDescription: String,
    tint: Color = Color.White.copy(alpha = 0.82f),
    iconSize: Dp = 22.dp,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(42.dp)
            .bounceClick(pressedScale = 0.90f, interactionSource = interaction)
            .clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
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
private fun MinimalLiveLyricPreview(
    lines: List<com.mochyy.mochymusic.lyrics.LyricsEntry>,
    accent: Color,
) {
    val connection = LocalPlayerConnection.current
    val progressState = connection?.uiState?.progressState?.collectAsState()
    val activeLyricText by remember(lines, progressState) {
        derivedStateOf {
            if (lines.isEmpty()) return@derivedStateOf null
            val posMs = (progressState?.value?.position ?: 0L).coerceAtLeast(0L)
            var lo = 0
            var hi = lines.lastIndex
            var best = 0
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                if (lines[mid].time <= posMs) {
                    best = mid
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }
            lines.getOrNull(best)?.text?.takeIf { it.isNotBlank() }
        }
    }
    val glowStrength = UiCustomTheme.lyricsGlowStrength
    Text(
        text = activeLyricText ?: "Chạm để mở lời bài hát phát sáng…",
        style = TextStyle(
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 13.5.sp,
            color = Color.White,
            shadow = if (glowStrength > 0.05f) {
                Shadow(
                    color = accent.copy(alpha = (0.75f * glowStrength).coerceIn(0f, 1f)),
                    offset = Offset.Zero,
                    blurRadius = (16f * glowStrength).coerceIn(4f, 28f),
                )
            } else null,
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun SharedCapsuleSeekBar(
    activeColor: Color,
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
        animationSpec = if (dragging) snap() else tween(durationMillis = 120, easing = LinearEasing),
        label = "sharedSeekProgress",
    )
    val engaged = dragging || pressed
    val expandT by animateFloatAsState(
        targetValue = if (engaged) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 420f),
        label = "sharedSeekExpand",
    )
    val bestPart = rememberBestPart(durationMs = durationMs, active = enabled)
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
                .height(22.dp)
                .onSizeChanged { barWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .bestPartTrackMarker(bestPartFraction) { expandT }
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
            val useM3Wave = UiCustomTheme.miniWavyProgress
            if (useM3Wave) {
                SharedWavySeekTrack(
                    progressState = progressState,
                    durationMs = durationMs,
                    dragging = engaged,
                    dragFraction = smoothFraction,
                    activeColor = activeColor,
                    enabled = enabled,
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .drawBehind {
                            val h = (5.5.dp + 4.5.dp * expandT).toPx().coerceAtMost(size.height)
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
                                    color = activeColor,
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
        SharedCapsuleSeekTimestamps(
            progressState = progressState,
            durationMs = durationMs,
            dragging = dragging,
            dragFraction = dragFraction,
            bestPart = bestPart,
            onJumpBestPart = { target -> if (enabled) onSeek(target) },
        )
    }
}

@Composable
private fun SharedWavySeekTrack(
    progressState: androidx.compose.runtime.State<com.mochyy.mochymusic.ui.player.models.ProgressState>?,
    durationMs: Long,
    dragging: Boolean,
    dragFraction: Float,
    activeColor: Color,
    enabled: Boolean,
) {
    val playingNow = LocalPlayerConnection.current?.isEffectivelyPlaying?.collectAsState()?.value == true
    val livePosMs = (progressState?.value?.position ?: 0L).coerceAtLeast(0L)
    val liveFraction = if (durationMs > 0L) (livePosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val shownFraction = if (dragging) dragFraction else liveFraction
    com.mochyy.mochymusic.ui.component.SeekBarTrack(
        style = com.mochyy.mochymusic.ui.component.SeekBarStyle.M3_EXPRESSIVE_LINE,
        fraction = shownFraction,
        activeColor = activeColor,
        inactiveColor = Color.White.copy(alpha = 0.22f),
        animateWave = (playingNow || !enabled) && !dragging,
        active = dragging,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SharedCapsuleSeekTimestamps(
    progressState: androidx.compose.runtime.State<com.mochyy.mochymusic.ui.player.models.ProgressState>?,
    durationMs: Long,
    dragging: Boolean,
    dragFraction: Float,
    bestPart: BestPart?,
    onJumpBestPart: (Long) -> Unit,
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
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.6f),
        )
        BestPartJumpChip(
            bestPart = bestPart,
            visible = bestPart != null && durationMs > 0L,
            currentPositionMs = { shownPosMs },
            onJump = onJumpBestPart,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        Text(
            text = if (durationMs > 0L) "-${makeTimeString(remainingMs)}" else "0:00",
            fontFamily = InterFontFamily,
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.6f),
        )
    }
}
