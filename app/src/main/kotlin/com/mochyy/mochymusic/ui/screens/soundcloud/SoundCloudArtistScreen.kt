package com.mochyy.mochymusic.ui.screens.soundcloud

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalDetailAccentColor
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.db.entities.ArtistEntity
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.modules.soundcloud.SoundCloudArtistProfile
import com.mochyy.mochymusic.modules.soundcloud.SoundCloudTrackItem
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.ui.component.BoneColor
import com.mochyy.mochymusic.ui.component.GlassState
import com.mochyy.mochymusic.ui.component.HomeTrackRow
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.detail.CircleAction
import com.mochyy.mochymusic.ui.component.detail.PlaylistInset
import com.mochyy.mochymusic.ui.component.detail.PlaylistStatsStyle
import com.mochyy.mochymusic.ui.component.detail.PlaylistTrackBones
import com.mochyy.mochymusic.ui.component.detail.PlaylistTrackRow
import com.mochyy.mochymusic.ui.component.detail.TrackShape
import com.mochyy.mochymusic.ui.component.detail.TrackSubtitleStyle
import com.mochyy.mochymusic.ui.component.detail.TrackTitleStyle
import com.mochyy.mochymusic.ui.component.detail.playlistCoverHeight
import com.mochyy.mochymusic.ui.component.glassRoot
import com.mochyy.mochymusic.ui.component.homeRowHeight
import com.mochyy.mochymusic.ui.component.navigateToTab
import com.mochyy.mochymusic.ui.component.rememberCoverBlurAvailable
import com.mochyy.mochymusic.ui.component.rememberRevealSeenState
import com.mochyy.mochymusic.ui.component.revealOnAppear
import com.mochyy.mochymusic.ui.screens.artist.AboutBodyStyle
import com.mochyy.mochymusic.ui.screens.artist.AboutTitleStyle
import com.mochyy.mochymusic.ui.screens.artist.ArtistActions
import com.mochyy.mochymusic.ui.screens.artist.ArtistAvatar
import com.mochyy.mochymusic.ui.screens.artist.ArtistAvatarAt
import com.mochyy.mochymusic.ui.screens.artist.ArtistAvatarSize
import com.mochyy.mochymusic.ui.screens.artist.ArtistBanner
import com.mochyy.mochymusic.ui.screens.artist.ArtistMenuItem
import com.mochyy.mochymusic.ui.screens.artist.ArtistName
import com.mochyy.mochymusic.ui.screens.artist.ArtistShelfTitle
import com.mochyy.mochymusic.ui.screens.artist.ArtistTopBar
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.rememberCoverThemeColor
import com.mochyy.mochymusic.ui.utils.SnapLayoutInfoProvider
import com.mochyy.mochymusic.ui.utils.backToMain
import com.mochyy.mochymusic.ui.utils.isLandscapeLayout
import com.mochyy.mochymusic.ui.utils.stableStatusBarsPadding
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.viewmodels.SoundCloudIntegrationViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val SoundCloudArtistIdPrefix = "SC_ARTIST_"
const val SoundCloudArtistRoutePattern = "soundcloud/artist/{artistId}"

fun soundCloudArtistRoute(artistId: String): String = "soundcloud/artist/${Uri.encode(artistId)}"

private enum class ScAllTracksTab { ALL, TOP }

/**
 * SoundCloud Artist page designed to match Mochy's native YouTube ArtistScreen 1:1:
 * full-bleed blurred-edge hero banner with dynamic color extraction, frosted scroll-morphing top bar,
 * left-aligned title + Play/Like actions, swipeable latest-release/bio card, 3-row Top Tracks grid,
 * and a full "Xem tất cả" view with automatic pagination for every track on SoundCloud.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SoundCloudArtistScreen(
    artistId: String,
    navController: NavController,
    scViewModel: SoundCloudIntegrationViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val database = LocalDatabase.current
    val coroutineScope = rememberCoroutineScope()
    val scModule = remember(scViewModel) { scViewModel.moduleInstance() }

    val isPlayingState = playerConnection?.isEffectivelyPlaying?.collectAsState()
    val mediaMetadataState = playerConnection?.mediaMetadata?.collectAsState()
    val queueTitleState = playerConnection?.queueTitle?.collectAsState()
    val isPlayingNow: () -> Boolean = remember(isPlayingState) { { isPlayingState?.value == true } }
    val playingSongId: () -> String? = remember(mediaMetadataState) { { mediaMetadataState?.value?.id } }

    val scDbArtistId = remember(artistId) { "$SoundCloudArtistIdPrefix$artistId" }
    val libraryArtist by remember(database, scDbArtistId) { database.artist(scDbArtistId) }
        .collectAsState(initial = null)
    val liked = libraryArtist?.artist?.bookmarkedAt != null

    val profilePic by rememberPreference(ProfilePicUriKey, defaultValue = "")

    var profile by remember(artistId) { mutableStateOf<SoundCloudArtistProfile?>(null) }
    var loadedAllTracks by remember(artistId) { mutableStateOf<List<SoundCloudTrackItem>>(emptyList()) }
    var nextTracksHref by remember(artistId) { mutableStateOf<String?>(null) }
    var loading by remember(artistId) { mutableStateOf(true) }
    var loadingMore by remember(artistId) { mutableStateOf(false) }
    var loadFailed by remember(artistId) { mutableStateOf(false) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    var showAllTracksMode by rememberSaveable(artistId) { mutableStateOf(false) }
    var activeAllTab by rememberSaveable(artistId) { mutableStateOf(ScAllTracksTab.ALL) }

    BackHandler(enabled = showAllTracksMode) {
        showAllTracksMode = false
    }

    LaunchedEffect(scModule, artistId, reloadNonce) {
        val mod = scModule
        if (mod == null) {
            loading = false
            loadFailed = true
            return@LaunchedEffect
        }
        loading = true
        loadFailed = false
        val fetched = withContext(Dispatchers.IO) {
            runCatching { mod.fetchArtistProfile(artistId, trackLimit = 40) }.getOrNull()
        }
        if (fetched != null) {
            profile = fetched
            val merged = LinkedHashMap<String, SoundCloudTrackItem>()
            fetched.recentTracks.forEach { merged[it.id] = it }
            fetched.topTracks.forEach { if (it.id !in merged) merged[it.id] = it }
            loadedAllTracks = merged.values.toList()
            nextTracksHref = fetched.nextTracksHref
            loadFailed = false
        } else if (profile == null) {
            loadFailed = true
        }
        loading = false
    }

    fun loadMoreTracks() {
        val mod = scModule ?: return
        val cursor = nextTracksHref ?: return
        if (loadingMore) return
        loadingMore = true
        coroutineScope.launch {
            val (more, nextCursor) = withContext(Dispatchers.IO) {
                runCatching { mod.fetchMoreArtistTracks(cursor) }.getOrDefault(emptyList<SoundCloudTrackItem>() to null)
            }
            if (more.isNotEmpty()) {
                val merged = LinkedHashMap<String, SoundCloudTrackItem>(loadedAllTracks.size + more.size)
                loadedAllTracks.forEach { merged[it.id] = it }
                more.forEach { merged[it.id] = it }
                loadedAllTracks = merged.values.toList()
            }
            nextTracksHref = nextCursor
            loadingMore = false
        }
    }

    val artist = profile?.artist
    val name = artist?.username ?: libraryArtist?.artist?.name.orEmpty()
    val bannerPhoto = artist?.bannerUrl
        ?: artist?.avatarUrl
        ?: libraryArtist?.artist?.thumbnailUrl
        ?: loadedAllTracks.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl
    val hasDistinctBanner = !artist?.bannerUrl.isNullOrBlank() && !artist?.avatarUrl.isNullOrBlank() &&
        artist?.bannerUrl != artist?.avatarUrl
    val bio = artist?.description?.takeIf { it.isNotBlank() }

    val topTracks = profile?.topTracks.orEmpty()
    val allTracks = loadedAllTracks
    val playPool = remember(topTracks, allTracks) {
        if (topTracks.isNotEmpty()) {
            val seen = HashSet<String>(topTracks.size + allTracks.size)
            buildList {
                topTracks.forEach { if (seen.add(it.id)) add(it) }
                allTracks.forEach { if (seen.add(it.id)) add(it) }
            }
        } else {
            allTracks
        }
    }
    val latestTrack = remember(allTracks, topTracks) { allTracks.firstOrNull() ?: topTracks.firstOrNull() }

    // Dynamic theme colour extracted from artist banner/avatar — identical to ArtistScreen
    val themeColor by rememberCoverThemeColor(bannerPhoto)
    val background = animateColorAsState(
        targetValue = themeColor ?: MaterialTheme.colorScheme.background,
        animationSpec = tween(600),
        label = "scArtistTheme",
    )
    val accent = LocalDetailAccentColor.current
    SideEffect { accent.value = themeColor }
    DisposableEffect(Unit) { onDispose { accent.value = null } }

    fun toggleLike() {
        val currentArtist = artist
        coroutineScope.launch(Dispatchers.IO) {
            runCatching {
                database.transaction {
                    val existing = libraryArtist?.artist
                    if (existing != null) {
                        update(existing.localToggleLike())
                    } else if (currentArtist != null) {
                        insert(
                            ArtistEntity(
                                id = scDbArtistId,
                                name = currentArtist.username,
                                thumbnailUrl = currentArtist.avatarUrl ?: bannerPhoto,
                            ).localToggleLike()
                        )
                    }
                }
            }
        }
    }

    fun playTracks(tracks: List<SoundCloudTrackItem>, startIndex: Int, queueTitle: String) {
        val conn = playerConnection ?: return
        if (tracks.isEmpty()) return
        val chosenTrack = tracks.getOrNull(startIndex)
        if (chosenTrack != null && "SC_${chosenTrack.id}" == mediaMetadataState?.value?.id) {
            conn.togglePlayPause()
            return
        }
        val metadataList = tracks.map { item ->
            MediaMetadata(
                id = "SC_${item.id}",
                title = item.title,
                artists = listOf(
                    MediaMetadata.Artist(
                        id = "$SoundCloudArtistIdPrefix${item.artistId ?: artistId}",
                        name = item.artist,
                    )
                ),
                duration = (item.durationMs / 1000L).toInt().coerceAtLeast(0),
                thumbnailUrl = item.artworkUrl,
            )
        }
        metadataList.getOrNull(startIndex)?.let { chosen ->
            coroutineScope.launch(Dispatchers.IO) {
                runCatching { database.query { insert(chosen) } }
            }
        }
        conn.playQueue(
            ListQueue(
                title = queueTitle,
                items = metadataList.map { it.toMediaItem() },
                startIndex = startIndex,
            )
        )
    }

    val lazyListState = rememberLazyListState()
    val allListState = rememberLazyListState()
    val revealSeen = rememberRevealSeenState()
    val landscape = isLandscapeLayout()
    val bannerHeight = if (landscape) LocalConfiguration.current.screenHeightDp.dp else playlistCoverHeight()
    val headerFoot = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding() + 6.dp
    val bannerHeightPx = with(LocalDensity.current) { bannerHeight.toPx() }
    val scrollProgress = remember(lazyListState, bannerHeightPx, showAllTracksMode) {
        derivedStateOf {
            if (showAllTracksMode) 1f
            else if (lazyListState.firstVisibleItemIndex > 0) 1f
            else (lazyListState.firstVisibleItemScrollOffset / bannerHeightPx).coerceIn(0f, 1f)
        }
    }
    val collapsed by remember(scrollProgress) { derivedStateOf { scrollProgress.value > 0.62f } }
    val morph = remember { Animatable(0f) }
    LaunchedEffect(collapsed) {
        morph.animateTo(
            targetValue = if (collapsed) 1f else 0f,
            animationSpec = spring(dampingRatio = if (collapsed) 0.62f else 0.9f, stiffness = 360f),
        )
    }
    val glassState = remember { GlassState() }
    val edgeBlur = rememberCoverBlurAvailable()

    // Auto-paginate when user scrolls near the end in "Xem tất cả" mode
    val shouldLoadMoreInAllMode by remember(allListState, showAllTracksMode, activeAllTab, nextTracksHref, loadingMore) {
        derivedStateOf {
            if (!showAllTracksMode || activeAllTab != ScAllTracksTab.ALL || nextTracksHref == null || loadingMore) {
                false
            } else {
                val info = allListState.layoutInfo
                val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 6
            }
        }
    }
    LaunchedEffect(shouldLoadMoreInAllMode) {
        if (shouldLoadMoreInAllMode) loadMoreTracks()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind { drawRect(background.value) }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .glassRoot(glassState, isActive = { morph.value > 0.01f })
        ) {
            if (!showAllTracksMode) {
                ArtistBanner(
                    photoUrl = bannerPhoto,
                    stillUrl = null,
                    motionUrl = null,
                    playMotion = { false },
                    edgeBlur = edgeBlur,
                    height = bannerHeight,
                    scrollProgress = { scrollProgress.value },
                    background = background,
                )

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val screenWidth = maxWidth
                    LazyColumn(
                        state = lazyListState,
                        contentPadding = LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom).asPaddingValues(),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        item(key = "header", contentType = "header") {
                            Box(
                                contentAlignment = Alignment.BottomStart,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (landscape) Modifier.height(bannerHeight - headerFoot) else Modifier),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = if (landscape) 0.dp else bannerHeight * ArtistAvatarAt)
                                        .padding(start = PlaylistInset - 3.dp, end = PlaylistInset)
                                ) {
                                    // Mirrors ArtistScreen: keep header spacing when banner already shows artist's photo
                                    if (hasDistinctBanner) {
                                        ArtistAvatar(url = artist?.avatarUrl)
                                    } else {
                                        Spacer(Modifier.height(ArtistAvatarSize))
                                    }
                                    Spacer(Modifier.height(14.dp))
                                    ArtistName(name = name, logoUrl = null, logoAspect = null)
                                    val stats = buildList {
                                        val followers = artist?.followersCount ?: 0L
                                        val count = artist?.trackCount ?: 0
                                        if (followers > 0L) add("${formatCompactCount(followers)} người theo dõi")
                                        if (count > 0) add("$count bài hát")
                                        add("SoundCloud")
                                    }.joinToString(" · ")
                                    if (stats.isNotEmpty() && name.isNotEmpty()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = stats,
                                            style = PlaylistStatsStyle,
                                            color = Color.White.copy(alpha = 0.7f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(Modifier.height(14.dp))
                                    val isThisQueue = name.isNotEmpty() && queueTitleState?.value == name
                                    ArtistActions(
                                        isPlaying = isThisQueue && isPlayingNow(),
                                        liked = liked,
                                        subscribed = null,
                                        showSubscribe = false,
                                        onPlay = {
                                            if (isThisQueue) {
                                                playerConnection?.togglePlayPause()
                                            } else if (playPool.isNotEmpty()) {
                                                playTracks(playPool, 0, name.ifBlank { "SoundCloud" })
                                            }
                                        },
                                        onLike = ::toggleLike,
                                        onSubscribe = {},
                                    )
                                }
                            }
                        }

                        // Swipeable latest release + bio card matching ArtistReleasePager
                        if (latestTrack != null || !bio.isNullOrBlank()) {
                            item(key = "release_pager", contentType = "release") {
                                ScArtistReleasePager(
                                    latestTrack = latestTrack,
                                    bio = bio,
                                    artistName = name,
                                    isLatestPlaying = latestTrack != null &&
                                        "SC_${latestTrack.id}" == playingSongId() &&
                                        isPlayingNow(),
                                    onLatestPlay = {
                                        if (latestTrack != null) {
                                            val idx = allTracks.indexOfFirst { it.id == latestTrack.id }.coerceAtLeast(0)
                                            playTracks(allTracks.ifEmpty { listOf(latestTrack) }, idx, name.ifBlank { "SoundCloud" })
                                        }
                                    },
                                    onBioClick = {
                                        coroutineScope.launch {
                                            val target = (lazyListState.layoutInfo.totalItemsCount - 2).coerceAtLeast(0)
                                            lazyListState.animateScrollToItem(target)
                                        }
                                    },
                                    modifier = Modifier.padding(top = 20.dp),
                                )
                            }
                        }

                        if (loading && profile == null) {
                            item(key = "loading", contentType = "loading") {
                                Column(modifier = Modifier.padding(top = 28.dp)) {
                                    PlaylistTrackBones(rows = 5)
                                }
                            }
                        } else if (loadFailed && profile == null) {
                            item(key = "error", contentType = "error") {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 40.dp)
                                ) {
                                    Text(
                                        text = "Không tải được trang nghệ sĩ SoundCloud · Chạm để thử lại",
                                        style = PlaylistStatsStyle,
                                        color = Color.White.copy(alpha = 0.72f),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable { reloadNonce++ }
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        } else {
                            // 1. Top Tracks shelf (3-row horizontal snap grid matching ArtistScreen + "••• >" menu & Xem tất cả)
                            if (topTracks.isNotEmpty()) {
                                item(key = "top_songs_title", contentType = "shelf_title") {
                                    ArtistShelfTitle(
                                        title = stringResource(R.string.artist_top_songs),
                                        onClick = {
                                            activeAllTab = ScAllTracksTab.TOP
                                            showAllTracksMode = true
                                        },
                                        menu = { dismiss ->
                                            ArtistMenuItem(
                                                text = stringResource(R.string.artist_menu_shuffle),
                                                icon = R.drawable.shuffle,
                                            ) {
                                                dismiss()
                                                if (playPool.isNotEmpty()) {
                                                    playTracks(playPool.shuffled(), 0, name.ifBlank { "SoundCloud" })
                                                }
                                            }
                                            ArtistMenuItem(
                                                text = "Xem tất cả bài hát",
                                                icon = R.drawable.queue_music,
                                            ) {
                                                dismiss()
                                                activeAllTab = ScAllTracksTab.ALL
                                                showAllTracksMode = true
                                            }
                                            artist?.permalinkUrl?.let { link ->
                                                val linkLabel = stringResource(R.string.artist_link_label)
                                                ArtistMenuItem(
                                                    text = stringResource(R.string.artist_menu_copy_link),
                                                    icon = R.drawable.link,
                                                ) {
                                                    dismiss()
                                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    clipboard.setPrimaryClip(ClipData.newPlainText(linkLabel, link))
                                                    Toast.makeText(context, R.string.link_copied, Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .padding(top = 30.dp, bottom = 8.dp)
                                            .revealOnAppear(key = "top_songs_title", seenState = revealSeen),
                                    )
                                }

                                item(key = "top_songs_grid", contentType = "track_grid") {
                                    val rows = minOf(3, topTracks.size)
                                    val gridState = rememberLazyGridState()
                                    val snap = remember(gridState) {
                                        SnapLayoutInfoProvider(lazyGridState = gridState, positionInLayout = { _, _ -> 0f })
                                    }
                                    val columnWidth = if (screenWidth * 0.475f >= 320.dp) screenWidth * 0.475f else screenWidth * 0.76f
                                    LazyHorizontalGrid(
                                        state = gridState,
                                        rows = GridCells.Fixed(rows.coerceAtLeast(1)),
                                        flingBehavior = rememberSnapFlingBehavior(snap),
                                        contentPadding = PaddingValues(horizontal = PlaylistInset),
                                        horizontalArrangement = Arrangement.spacedBy(39.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(homeRowHeight() * rows + 6.dp * (rows - 1).coerceAtLeast(0))
                                            .revealOnAppear(key = "top_songs_grid", seenState = revealSeen),
                                    ) {
                                        itemsIndexed(
                                            items = topTracks,
                                            key = { idx, t -> "top_${t.id}_$idx" },
                                        ) { idx, track ->
                                            val songId = "SC_${track.id}"
                                            Box(modifier = Modifier.width(columnWidth)) {
                                                HomeTrackRow(
                                                    thumbnailUrl = track.artworkUrl,
                                                    songId = songId,
                                                    title = track.title,
                                                    subtitle = trackMetaSubtitle(track),
                                                    isActive = songId == playingSongId(),
                                                    isPlaying = isPlayingNow,
                                                    onClick = { playTracks(topTracks, idx, name.ifBlank { "SoundCloud" }) },
                                                    onLongClick = { playTracks(topTracks, idx, name.ifBlank { "SoundCloud" }) },
                                                    onMoreClick = null,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // 2. All Tracks shelf with ">" header and "Xem tất cả" button so user can browse EVERY track
                            if (allTracks.isNotEmpty()) {
                                val previewTracks = allTracks.take(8)
                                val totalLabel = artist?.trackCount?.takeIf { it > allTracks.size } ?: allTracks.size
                                item(key = "all_tracks_title", contentType = "shelf_title") {
                                    ArtistShelfTitle(
                                        title = "Tất cả bài hát",
                                        onClick = {
                                            activeAllTab = ScAllTracksTab.ALL
                                            showAllTracksMode = true
                                        },
                                        modifier = Modifier
                                            .padding(top = 30.dp, bottom = 4.dp)
                                            .revealOnAppear(key = "all_tracks_title", seenState = revealSeen),
                                    )
                                }
                                itemsIndexed(
                                    items = previewTracks,
                                    key = { idx, t -> "all_preview_${t.id}_$idx" },
                                    contentType = { _, _ -> "track" },
                                ) { idx, track ->
                                    val songId = "SC_${track.id}"
                                    PlaylistTrackRow(
                                        thumbnailUrl = track.artworkUrl,
                                        songId = songId,
                                        title = track.title,
                                        subtitle = trackMetaSubtitle(track),
                                        isActive = songId == playingSongId(),
                                        isPlaying = songId == playingSongId() && isPlayingNow(),
                                        onClick = { playTracks(allTracks, idx, name.ifBlank { "SoundCloud" }) },
                                        onLongClick = { playTracks(allTracks, idx, name.ifBlank { "SoundCloud" }) },
                                        onMenuClick = { playTracks(allTracks, idx, name.ifBlank { "SoundCloud" }) },
                                    )
                                }
                                if (allTracks.size > previewTracks.size || nextTracksHref != null) {
                                    item(key = "view_all_tracks_btn") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = PlaylistInset, vertical = 10.dp),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(42.dp)
                                                    .clip(RoundedCornerShape(50))
                                                    .background(Color.White.copy(alpha = 0.10f))
                                                    .border(0.8.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
                                                    .clickable {
                                                        activeAllTab = ScAllTracksTab.ALL
                                                        showAllTracksMode = true
                                                    },
                                            ) {
                                                Text(
                                                    text = "Xem tất cả ($totalLabel bài hát)",
                                                    fontFamily = InterFontFamily,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 13.5.sp,
                                                    color = Color.White,
                                                )
                                            }
                                        }
                                    }
                                }
                            } else if (playPool.isEmpty()) {
                                item(key = "no_tracks") {
                                    Text(
                                        text = "Nghệ sĩ này chưa có bài hát công khai phát được trên SoundCloud.",
                                        style = AboutBodyStyle,
                                        color = Color.White.copy(alpha = 0.65f),
                                        modifier = Modifier.padding(horizontal = PlaylistInset, vertical = 28.dp),
                                    )
                                }
                            }

                            if (!bio.isNullOrBlank()) {
                                item(key = "about", contentType = "about") {
                                    ScArtistAbout(name = name, bio = bio, modifier = Modifier.padding(top = 30.dp))
                                }
                            }
                        }

                        item(key = "bottom_spacer") {
                            Spacer(Modifier.height(50.dp))
                        }
                    }
                }
            } else {
                // Full "Xem tất cả" track browser with instant switch, Tất cả / Nổi bật tabs, & automatic pagination
                val displayed = if (activeAllTab == ScAllTracksTab.TOP && topTracks.isNotEmpty()) topTracks else allTracks
                LazyColumn(
                    state = allListState,
                    contentPadding = LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom).asPaddingValues(),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "all_top_spacer") {
                        Spacer(
                            Modifier
                                .stableStatusBarsPadding()
                                .height(62.dp)
                        )
                    }
                    item(key = "all_tabs_header") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = PlaylistInset, vertical = 10.dp),
                        ) {
                            ScFilterChip(
                                text = "Tất cả (${allTracks.size}${if (nextTracksHref != null) "+" else ""})",
                                selected = activeAllTab == ScAllTracksTab.ALL,
                                onClick = { activeAllTab = ScAllTracksTab.ALL },
                            )
                            if (topTracks.isNotEmpty()) {
                                ScFilterChip(
                                    text = "Nổi bật (${topTracks.size})",
                                    selected = activeAllTab == ScAllTracksTab.TOP,
                                    onClick = { activeAllTab = ScAllTracksTab.TOP },
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            if (displayed.isNotEmpty()) {
                                Text(
                                    text = "Phát tất cả",
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                    color = Color.White,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.White.copy(alpha = 0.14f))
                                        .clickable {
                                            playTracks(displayed, 0, name.ifBlank { "SoundCloud" })
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }

                    itemsIndexed(
                        items = displayed,
                        key = { idx, t -> "full_${activeAllTab.name}_${t.id}_$idx" },
                        contentType = { _, _ -> "track" },
                    ) { idx, track ->
                        val songId = "SC_${track.id}"
                        PlaylistTrackRow(
                            thumbnailUrl = track.artworkUrl,
                            songId = songId,
                            title = track.title,
                            subtitle = trackMetaSubtitle(track),
                            isActive = songId == playingSongId(),
                            isPlaying = songId == playingSongId() && isPlayingNow(),
                            onClick = { playTracks(displayed, idx, name.ifBlank { "SoundCloud" }) },
                            onLongClick = { playTracks(displayed, idx, name.ifBlank { "SoundCloud" }) },
                            onMenuClick = { playTracks(displayed, idx, name.ifBlank { "SoundCloud" }) },
                        )
                    }

                    if (activeAllTab == ScAllTracksTab.ALL && (loadingMore || nextTracksHref != null)) {
                        item(key = "load_more_footer") {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = PlaylistInset, vertical = 18.dp),
                            ) {
                                if (loadingMore) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(22.dp),
                                    )
                                } else {
                                    Text(
                                        text = "Tải thêm bài hát",
                                        fontFamily = InterFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp,
                                        color = Color.White,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(Color.White.copy(alpha = 0.12f))
                                            .border(0.8.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                                            .clickable { loadMoreTracks() }
                                            .padding(horizontal = 20.dp, vertical = 9.dp),
                                    )
                                }
                            }
                        }
                    }

                    item(key = "all_bottom_spacer") {
                        Spacer(Modifier.height(50.dp))
                    }
                }
            }
        }

        ArtistTopBar(
            glassState = glassState,
            morph = { morph.value },
            title = if (showAllTracksMode) "$name · Tất cả bài hát" else name,
            background = background,
            profileImage = profilePic.ifBlank { null },
            onBackClick = {
                if (showAllTracksMode) showAllTracksMode = false else navController.navigateUp()
            },
            onBackLongClick = { navController.backToMain() },
            onProfileClick = { navController.navigateToTab("settings") },
        )
    }
}

@Composable
private fun ScFilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Text(
        text = text,
        fontFamily = InterFontFamily,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        fontSize = 13.sp,
        color = if (selected) Color.Black else Color.White.copy(alpha = 0.85f),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color.White else Color.White.copy(alpha = 0.11f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    )
}

@Composable
private fun ScArtistReleasePager(
    latestTrack: SoundCloudTrackItem?,
    bio: String?,
    artistName: String,
    isLatestPlaying: Boolean,
    onLatestPlay: () -> Unit,
    onBioClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pages = buildList {
        if (latestTrack != null) add(0)
        if (!bio.isNullOrBlank()) add(1)
    }
    if (pages.isEmpty()) return
    val pagerState = rememberPagerState { pages.size }
    HorizontalPager(
        state = pagerState,
        contentPadding = PaddingValues(start = PlaylistInset - 3.dp, end = if (pages.size > 1) 44.dp else PlaylistInset - 3.dp),
        pageSpacing = 12.dp,
        verticalAlignment = Alignment.Top,
        modifier = modifier.fillMaxWidth(),
    ) { index ->
        when (pages[index]) {
            0 -> ScLatestTrackCard(
                track = latestTrack!!,
                isPlaying = isLatestPlaying,
                onClick = onLatestPlay,
            )
            else -> ScBioCard(name = artistName, bio = bio.orEmpty(), onClick = onBioClick)
        }
    }
}

@Composable
private fun ScLatestTrackCard(
    track: SoundCloudTrackItem,
    isPlaying: Boolean,
    onClick: () -> Unit,
) {
    val cardShape = RoundedCornerShape(22.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(98.dp)
            .clip(cardShape)
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, Color.White.copy(alpha = 0.13f), cardShape)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Mới phát hành",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = Color.White,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = formatTrackDuration(track.durationMs),
                    style = PlaylistStatsStyle,
                    color = Color.White.copy(alpha = 0.7f),
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(TrackShape)
                        .background(BoneColor),
                ) {
                    if (!track.artworkUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = track.artworkUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 11.dp),
                ) {
                    Text(
                        text = track.title,
                        style = TrackTitleStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = trackMetaSubtitle(track),
                        style = TrackSubtitleStyle,
                        color = Color.White.copy(alpha = 0.6f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                CircleAction(
                    icon = if (isPlaying) R.drawable.ic_untitled_pause else R.drawable.ic_untitled_play,
                    contentDescription = stringResource(R.string.play),
                    onClick = onClick,
                )
            }
        }
    }
}

@Composable
private fun ScBioCard(name: String, bio: String, onClick: () -> Unit) {
    val cardShape = RoundedCornerShape(22.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(98.dp)
            .clip(cardShape)
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, Color.White.copy(alpha = 0.13f), cardShape)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text = stringResource(R.string.artist_about, name),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = bio,
                style = AboutBodyStyle.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = Color.White.copy(alpha = 0.74f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ScArtistAbout(name: String, bio: String, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = PlaylistInset)
    ) {
        Text(
            text = stringResource(R.string.artist_about, name),
            style = AboutTitleStyle,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = bio,
            style = AboutBodyStyle,
            color = Color.White.copy(alpha = 0.82f),
            maxLines = if (expanded) Int.MAX_VALUE else 6,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .animateContentSize(spring(dampingRatio = 0.9f, stiffness = 420f))
                .clip(RoundedCornerShape(8.dp))
                .clickable(interactionSource = null, indication = RemoteFocus) { expanded = !expanded },
        )
    }
}

private fun trackMetaSubtitle(track: SoundCloudTrackItem): String = buildList {
    if (track.playbackCount > 0L) add("${formatCompactCount(track.playbackCount)} lượt nghe")
    if (track.durationMs > 0L) add(formatTrackDuration(track.durationMs))
    if (isEmpty()) add(track.artist)
}.joinToString(" · ")

internal fun formatCompactCount(count: Long): String = when {
    count >= 1_000_000L -> String.format("%.1fM", count / 1_000_000.0).removeSuffix(".0")
    count >= 1_000L -> String.format("%.1fK", count / 1_000.0).removeSuffix(".0")
    else -> count.toString()
}

private fun formatTrackDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}
