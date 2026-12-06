package com.mochyy.mochymusic.ui.screens.soundcloud

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.modules.soundcloud.SoundCloudArtistItem
import com.mochyy.mochymusic.modules.soundcloud.SoundCloudTrackItem
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.ui.component.UiCustomTheme
import com.mochyy.mochymusic.ui.screens.settings.integrations.soundcloud.SoundCloudIntegrationRoute
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.utils.directionalContentTransition
import com.mochyy.mochymusic.ui.utils.pageContentEntrance
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import com.mochyy.mochymusic.viewmodels.SoundCloudIntegrationViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val SoundCloudRoute = "soundcloud"

private val SoundCloudOrange = Color(0xFFFF5500)
private val SoundCloudOrangeSoft = Color(0xFFFF7A33)
private val CoverCardSize = 156.dp
private val CoverCardShape = RoundedCornerShape(22.dp)
private val HorizontalInset = 20.dp

private data class SoundCloudShelf(
    val id: String,
    val subtitle: String,
    val title: String,
    val tracks: List<SoundCloudTrackItem>,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundCloudScreen(
    navController: NavController,
    scViewModel: SoundCloudIntegrationViewModel = hiltViewModel(),
) {
    val focusManager = LocalFocusManager.current
    val playerConnection = LocalPlayerConnection.current
    val database = LocalDatabase.current
    val scope = rememberCoroutineScope()

    val scModule = remember(scViewModel) { scViewModel.moduleInstance() }
    val syncState by scViewModel.syncState.collectAsState()
    val isSignedIn = syncState.signedIn
    val user = syncState.user

    val currentPlayingMeta = playerConnection?.mediaMetadata?.collectAsState()?.value

    var showSearch by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

    var streamTracks by remember { mutableStateOf<List<SoundCloudTrackItem>>(emptyList()) }
    var shelves by remember { mutableStateOf<List<SoundCloudShelf>>(emptyList()) }
    var likedTracks by remember { mutableStateOf<List<SoundCloudTrackItem>>(emptyList()) }
    var followedArtists by remember { mutableStateOf<List<SoundCloudArtistItem>>(emptyList()) }
    var searchTracks by remember { mutableStateOf<List<SoundCloudTrackItem>>(emptyList()) }
    var searchArtists by remember { mutableStateOf<List<SoundCloudArtistItem>>(emptyList()) }

    var loadingShelves by remember { mutableStateOf(true) }
    var loadingSearch by remember { mutableStateOf(false) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    val pullToRefreshState = rememberPullToRefreshState()

    val statusTop = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    val hasCustomAppBg = UiCustomTheme.applyBgToApp && !UiCustomTheme.customBgPath.isNullOrBlank()

    fun triggerReload() {
        if (loadingShelves || loadingSearch) return
        scViewModel.refresh()
        reloadNonce++
    }

    LaunchedEffect(Unit) {
        scViewModel.refresh()
    }

    // Refresh personal stream feed, liked shelf & followed artists whenever signed-in state changes or user refreshes
    LaunchedEffect(scModule, isSignedIn, reloadNonce) {
        val mod = scModule ?: return@LaunchedEffect
        if (isSignedIn) {
            val (stream, likes, artists) = withContext(Dispatchers.IO) {
                coroutineScope {
                    val streamDef = async { runCatching { mod.fetchStreamFeed(limit = 20) }.getOrDefault(emptyList()) }
                    val likesDef = async { runCatching { mod.fetchLikedTracks(limit = 20) }.getOrDefault(emptyList()) }
                    val artistsDef = async { runCatching { mod.fetchFollowedArtists(limit = 20) }.getOrDefault(emptyList()) }
                    Triple(streamDef.await(), likesDef.await(), artistsDef.await())
                }
            }
            streamTracks = stream
            likedTracks = likes
            followedArtists = artists
        } else {
            streamTracks = emptyList()
            likedTracks = emptyList()
            followedArtists = emptyList()
        }
    }

    // Load live SoundCloud Discover shelves + fresh trending/recent releases in parallel
    LaunchedEffect(scModule, isSignedIn, reloadNonce) {
        val mod = scModule ?: return@LaunchedEffect
        loadingShelves = true
        val seed = reloadNonce
        val loaded = withContext(Dispatchers.IO) {
            coroutineScope {
                val selectionsDef = async {
                    runCatching { mod.fetchMixedSelections(limitPerShelf = 14, maxShelves = 3) }.getOrDefault(emptyList())
                }
                val trendingDef = async {
                    runCatching { mod.fetchTrendingTracks(limit = 16, refreshSeed = seed) }.getOrDefault(emptyList())
                }
                val remixDef = async {
                    runCatching {
                        mod.fetchRecentTracks(
                            query = "nhac tre remix viet",
                            createdAt = "last_month",
                            limit = 16,
                            offset = (seed % 4) * 10,
                        )
                    }.getOrDefault(emptyList())
                }
                val hiphopDef = async {
                    runCatching { mod.fetchGenreTracks("hiphoprap", "hip hop rap", limit = 14, refreshSeed = seed) }.getOrDefault(emptyList())
                }
                val edmDef = async {
                    runCatching { mod.fetchGenreTracks("danceedm", "electronic dance edm", limit = 14, refreshSeed = seed) }.getOrDefault(emptyList())
                }

                val discoverShelves = selectionsDef.await().map { sel ->
                    SoundCloudShelf(
                        id = "sel_${sel.id}",
                        subtitle = sel.subtitle,
                        title = sel.title,
                        tracks = sel.tracks,
                    )
                }

                buildList {
                    trendingDef.await().takeIf { it.isNotEmpty() }?.let {
                        add(SoundCloudShelf("trending", "Cập nhật liên tục", "Mới & Thịnh hành", it))
                    }
                    addAll(discoverShelves)
                    remixDef.await().takeIf { it.isNotEmpty() }?.let {
                        add(SoundCloudShelf("remix_vn", "Mới đăng gần đây", "Remix & V-Pop mới", it))
                    }
                    hiphopDef.await().takeIf { it.isNotEmpty() }?.let {
                        add(SoundCloudShelf("hiphop", "Mới & Nổi bật", "Hip-hop", it))
                    }
                    edmDef.await().takeIf { it.isNotEmpty() }?.let {
                        add(SoundCloudShelf("edm", "Mới & Nổi bật", "Dance & Electronic", it))
                    }
                }
            }
        }
        if (loaded.isNotEmpty() || reloadNonce > 0) {
            shelves = loaded
        }
        loadingShelves = false
    }

    // Debounced search for both tracks & artists in parallel (also re-runs on explicit reload)
    LaunchedEffect(scModule, query, reloadNonce) {
        val mod = scModule ?: return@LaunchedEffect
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            searchTracks = emptyList()
            searchArtists = emptyList()
            loadingSearch = false
            return@LaunchedEffect
        }
        loadingSearch = true
        delay(if (reloadNonce > 0) 80 else 360)
        val (tracksResult, artistsResult) = withContext(Dispatchers.IO) {
            coroutineScope {
                val tracksDef = async { runCatching { mod.searchCatalog(trimmed, limit = 25) }.getOrDefault(emptyList()) }
                val artistsDef = async { runCatching { mod.searchArtists(trimmed, limit = 12) }.getOrDefault(emptyList()) }
                tracksDef.await() to artistsDef.await()
            }
        }
        searchTracks = tracksResult
        searchArtists = artistsResult
        loadingSearch = false
    }

    fun openSoundCloudIntegration() {
        navController.navigate(SoundCloudIntegrationRoute)
    }

    fun openArtist(artistId: String?) {
        val clean = artistId?.trim()?.takeIf { it.isNotEmpty() } ?: return
        navController.navigate(soundCloudArtistRoute(clean))
    }

    fun playTrackList(tracks: List<SoundCloudTrackItem>, startIndex: Int, queueTitle: String) {
        val conn = playerConnection ?: return
        if (tracks.isEmpty()) return
        val metadataList = tracks.map { item ->
            MediaMetadata(
                id = "SC_${item.id}",
                title = item.title,
                artists = listOf(
                    MediaMetadata.Artist(
                        id = item.artistId?.let { "$SoundCloudArtistIdPrefix$it" },
                        name = item.artist,
                    )
                ),
                duration = (item.durationMs / 1000L).toInt().coerceAtLeast(0),
                thumbnailUrl = item.artworkUrl,
            )
        }
        metadataList.getOrNull(startIndex)?.let { chosen ->
            scope.launch(Dispatchers.IO) {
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

    val isSearching = showSearch && query.trim().isNotEmpty()
    val allShelves = remember(shelves, streamTracks, likedTracks, isSignedIn) {
        buildList {
            if (isSignedIn && streamTracks.isNotEmpty()) {
                add(SoundCloudShelf("stream", "Bảng tin tài khoản", "Mới từ nghệ sĩ theo dõi", streamTracks))
            }
            if (isSignedIn && likedTracks.isNotEmpty()) {
                add(SoundCloudShelf("liked", "Thư viện của bạn", "Đã thích", likedTracks))
            }
            addAll(shelves)
        }
    }
    val featuredArtists = remember(followedArtists, allShelves) {
        if (followedArtists.isNotEmpty()) {
            followedArtists
        } else {
            val seen = HashSet<String>()
            buildList {
                for (shelf in allShelves) {
                    for (t in shelf.tracks) {
                        val aid = t.artistId?.takeIf { it.isNotBlank() } ?: continue
                        if (seen.add(aid)) {
                            add(
                                SoundCloudArtistItem(
                                    id = aid,
                                    username = t.artist,
                                    avatarUrl = t.artistAvatarUrl ?: t.artworkUrl,
                                )
                            )
                            if (size >= 14) return@buildList
                        }
                    }
                }
            }
        }
    }

    val isRefreshing = loadingShelves || loadingSearch

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (hasCustomAppBg) Modifier else Modifier.background(Color.Black))
            .pullToRefresh(
                isRefreshing = isRefreshing && (allShelves.isNotEmpty() || isSearching),
                state = pullToRefreshState,
                onRefresh = { triggerReload() },
            ),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .pageContentEntrance()
                .directionalContentTransition(isSearching, if (isSearching) 1 else -1),
            contentPadding = PaddingValues(
                top = statusTop + 12.dp,
                bottom = bottomInset + 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(26.dp),
        ) {
            // Home-style Top Header: Back + Orange Mark + Bold "SoundCloud" + Search & Account Orbs
            item(key = "sc_top_bar") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = HorizontalInset),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.09f))
                                    .clickable { navController.navigateUp() },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.arrow_back),
                                    contentDescription = "Quay lại",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Icon(
                                painter = painterResource(R.drawable.radio),
                                contentDescription = null,
                                tint = SoundCloudOrange,
                                modifier = Modifier.size(26.dp),
                            )
                            Text(
                                text = "SoundCloud",
                                style = TextStyle(
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 28.sp,
                                    letterSpacing = (-0.04).em,
                                ),
                                color = Color.White,
                                maxLines = 1,
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            // Reload orb -> refreshes SoundCloud charts, shelves, likes, or active search
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.11f))
                                    .border(
                                        width = 0.8.dp,
                                        color = if (isRefreshing) SoundCloudOrange.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.12f),
                                        shape = CircleShape,
                                    )
                                    .clickable(enabled = !isRefreshing) { triggerReload() },
                            ) {
                                if (isRefreshing) {
                                    CircularProgressIndicator(
                                        color = SoundCloudOrangeSoft,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp),
                                    )
                                } else {
                                    Icon(
                                        painter = painterResource(R.drawable.refresh),
                                        contentDescription = "Tải lại SoundCloud",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }

                            // Search orb
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (showSearch) SoundCloudOrange.copy(alpha = 0.28f)
                                        else Color.White.copy(alpha = 0.11f)
                                    )
                                    .border(
                                        width = 0.8.dp,
                                        color = if (showSearch) SoundCloudOrange else Color.White.copy(alpha = 0.12f),
                                        shape = CircleShape,
                                    )
                                    .clickable {
                                        showSearch = !showSearch
                                        if (!showSearch) query = ""
                                    },
                            ) {
                                Icon(
                                    painter = painterResource(if (showSearch) R.drawable.close else R.drawable.search_outline),
                                    contentDescription = "Tìm kiếm SoundCloud",
                                    tint = if (showSearch) SoundCloudOrangeSoft else Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }

                            // Account orb -> opens Tích hợp tiện ích → SoundCloud
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSignedIn) SoundCloudOrange.copy(alpha = 0.25f)
                                        else Color.White.copy(alpha = 0.11f)
                                    )
                                    .border(
                                        width = 0.8.dp,
                                        color = if (isSignedIn) SoundCloudOrange else Color.White.copy(alpha = 0.14f),
                                        shape = CircleShape,
                                    )
                                    .clickable { openSoundCloudIntegration() },
                            ) {
                                if (isSignedIn && !user?.avatarUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = user?.avatarUrl,
                                        contentDescription = "Tài khoản SoundCloud",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Icon(
                                        painter = painterResource(R.drawable.person),
                                        contentDescription = "Quản lý tài khoản SoundCloud",
                                        tint = if (isSignedIn) SoundCloudOrangeSoft else Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Compact hint pill when signed out -> directs user to Tích hợp tiện ích → SoundCloud
                    AnimatedVisibility(visible = !isSignedIn) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 14.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xFF171413))
                                .border(0.75.dp, SoundCloudOrange.copy(alpha = 0.30f), RoundedCornerShape(16.dp))
                                .clickable { openSoundCloudIntegration() }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Đăng nhập SoundCloud",
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "Quản lý & đăng nhập SoundCloud trong Tích hợp tiện ích",
                                    fontFamily = InterFontFamily,
                                    fontSize = 11.5.sp,
                                    color = Color.White.copy(alpha = 0.56f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Mở cài đặt",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = Color.White,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(SoundCloudOrange)
                                    .padding(horizontal = 13.dp, vertical = 7.dp),
                            )
                        }
                    }

                    // Expandable search bar
                    AnimatedVisibility(visible = showSearch) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                                .height(46.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White.copy(alpha = 0.09f))
                                .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                                .padding(horizontal = 14.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.search_outline),
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.6f),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Box(modifier = Modifier.weight(1f)) {
                                if (query.isEmpty()) {
                                    Text(
                                        text = "Tìm bài hát, nghệ sĩ, remix trên SoundCloud…",
                                        fontFamily = InterFontFamily,
                                        fontSize = 14.sp,
                                        color = Color.White.copy(alpha = 0.45f),
                                        maxLines = 1,
                                    )
                                }
                                BasicTextField(
                                    value = query,
                                    onValueChange = { query = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        fontFamily = InterFontFamily,
                                        fontSize = 14.sp,
                                        color = Color.White,
                                    ),
                                    cursorBrush = SolidColor(SoundCloudOrange),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (query.isNotEmpty()) {
                                Icon(
                                    painter = painterResource(R.drawable.close),
                                    contentDescription = "Xoá",
                                    tint = Color.White.copy(alpha = 0.65f),
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clickable { query = "" },
                                )
                            }
                        }
                    }
                }
            }

            if (isSearching) {
                if (loadingSearch) {
                    item(key = "search_loading") {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                        ) {
                            CircularProgressIndicator(color = SoundCloudOrange, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                        }
                    }
                } else if (searchTracks.isEmpty() && searchArtists.isEmpty()) {
                    item(key = "search_empty") {
                        Text(
                            text = "Không tìm thấy kết quả trên SoundCloud",
                            fontFamily = InterFontFamily,
                            fontSize = 14.sp,
                            color = Color.White.copy(alpha = 0.55f),
                            modifier = Modifier.padding(horizontal = HorizontalInset, vertical = 20.dp),
                        )
                    }
                } else {
                    if (searchArtists.isNotEmpty()) {
                        item(key = "search_artists_shelf") {
                            SoundCloudArtistShelf(
                                subtitle = "Hồ sơ SoundCloud",
                                title = "Nghệ sĩ & Nhạc sĩ",
                                artists = searchArtists,
                                onArtistClick = { openArtist(it.id) },
                            )
                        }
                    }
                    if (searchTracks.isNotEmpty()) {
                        item(key = "search_tracks_header") {
                            Text(
                                text = "Bài hát",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = HorizontalInset),
                            )
                        }
                        itemsIndexed(
                            items = searchTracks,
                            key = { idx, item -> "search_${item.id}_$idx" },
                        ) { idx, track ->
                            val isActive = currentPlayingMeta?.id == "SC_${track.id}"
                            SoundCloudSearchRow(
                                track = track,
                                isActive = isActive,
                                onClick = { playTrackList(searchTracks, idx, "SoundCloud · ${query.trim()}") },
                                onArtistClick = track.artistId?.let { aid -> { openArtist(aid) } },
                                modifier = Modifier.padding(horizontal = HorizontalInset),
                            )
                        }
                    }
                }
            } else if (loadingShelves && allShelves.isEmpty()) {
                // Clean Home-style skeleton shelves while loading
                item(key = "shelves_loading") {
                    Column(verticalArrangement = Arrangement.spacedBy(26.dp)) {
                        repeat(3) {
                            Column {
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = HorizontalInset)
                                        .width(120.dp)
                                        .height(14.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color.White.copy(alpha = 0.08f)),
                                )
                                Spacer(Modifier.height(6.dp))
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = HorizontalInset)
                                        .width(170.dp)
                                        .height(22.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(Color.White.copy(alpha = 0.12f)),
                                )
                                Spacer(Modifier.height(12.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    modifier = Modifier.padding(start = HorizontalInset),
                                ) {
                                    repeat(3) {
                                        Box(
                                            modifier = Modifier
                                                .size(CoverCardSize)
                                                .clip(CoverCardShape)
                                                .background(Color(0xFF1F1F22)),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (allShelves.isEmpty()) {
                item(key = "shelves_empty") {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HorizontalInset, vertical = 32.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xFF171413))
                            .border(0.75.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 20.dp, vertical = 24.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.radio),
                            contentDescription = null,
                            tint = SoundCloudOrangeSoft,
                            modifier = Modifier.size(28.dp),
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Không tải được danh sách SoundCloud",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = Color.White,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Kiểm tra mạng rồi bấm tải lại để cập nhật nhạc mới",
                            fontFamily = InterFontFamily,
                            fontSize = 12.5.sp,
                            color = Color.White.copy(alpha = 0.58f),
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(SoundCloudOrange)
                                .clickable { triggerReload() }
                                .padding(horizontal = 18.dp, vertical = 9.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.refresh),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Tải lại",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                color = Color.White,
                            )
                        }
                    }
                }
            } else {
                // Featured / Followed SoundCloud Artists shelf
                if (featuredArtists.isNotEmpty()) {
                    item(key = "sc_featured_artists", contentType = "sc_artists") {
                        SoundCloudArtistShelf(
                            subtitle = if (followedArtists.isNotEmpty()) "Tài khoản của bạn" else "Khám phá SoundCloud",
                            title = if (followedArtists.isNotEmpty()) "Nghệ sĩ đang theo dõi" else "Nghệ sĩ & Nhạc sĩ nổi bật",
                            artists = featuredArtists,
                            onArtistClick = { openArtist(it.id) },
                        )
                    }
                }

                // Home-style horizontal rounded-cover shelves
                allShelves.forEach { shelf ->
                    item(key = "shelf_${shelf.id}", contentType = "sc_shelf") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // Subtitle + Bold Title + Chevron >
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { playTrackList(shelf.tracks, 0, "SoundCloud · ${shelf.title}") }
                                    .padding(horizontal = HorizontalInset),
                            ) {
                                Column {
                                    Text(
                                        text = shelf.subtitle,
                                        fontFamily = InterFontFamily,
                                        fontSize = 13.sp,
                                        color = Color.White.copy(alpha = 0.56f),
                                        maxLines = 1,
                                    )
                                    Spacer(Modifier.height(1.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = shelf.title,
                                            fontFamily = InterFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 20.sp,
                                            color = Color.White,
                                            maxLines = 1,
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Icon(
                                            painter = painterResource(R.drawable.navigate_next),
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.65f),
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(12.dp))

                            LazyRow(
                                contentPadding = PaddingValues(horizontal = HorizontalInset),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                itemsIndexed(
                                    items = shelf.tracks,
                                    key = { idx, item -> "${shelf.id}_${item.id}_$idx" },
                                ) { idx, track ->
                                    val isActive = currentPlayingMeta?.id == "SC_${track.id}"
                                    SoundCloudHomeCoverCard(
                                        track = track,
                                        isActive = isActive,
                                        onClick = { playTrackList(shelf.tracks, idx, "SoundCloud · ${shelf.title}") },
                                        onArtistClick = track.artistId?.let { aid -> { openArtist(aid) } },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        PullToRefreshDefaults.Indicator(
            state = pullToRefreshState,
            isRefreshing = isRefreshing && (allShelves.isNotEmpty() || isSearching),
            containerColor = Color(0xFF1F1B1A),
            color = SoundCloudOrange,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = statusTop + 6.dp),
        )
    }
}

@Composable
private fun SoundCloudArtistShelf(
    subtitle: String,
    title: String,
    artists: List<SoundCloudArtistItem>,
    onArtistClick: (SoundCloudArtistItem) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = HorizontalInset)) {
            Text(
                text = subtitle,
                fontFamily = InterFontFamily,
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.56f),
                maxLines = 1,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = title,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = Color.White,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(12.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = HorizontalInset),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            itemsIndexed(
                items = artists,
                key = { idx, item -> "sc_artist_${item.id}_$idx" },
            ) { _, artist ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(96.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onArtistClick(artist) }
                        .padding(vertical = 4.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(82.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF262629))
                                .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                        ) {
                            if (!artist.avatarUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = artist.avatarUrl,
                                    contentDescription = artist.username,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(
                                    painter = painterResource(R.drawable.person),
                                    contentDescription = null,
                                    tint = SoundCloudOrangeSoft,
                                    modifier = Modifier.size(34.dp),
                                )
                            }
                        }
                        if (artist.verified) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF0A84FF))
                                    .border(1.5.dp, Color.Black, CircleShape),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.check),
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(11.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = artist.username,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (artist.followersCount > 0L) {
                        Spacer(Modifier.height(1.dp))
                        Text(
                            text = "${formatCompactCount(artist.followersCount)} theo dõi",
                            fontFamily = InterFontFamily,
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.50f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SoundCloudHomeCoverCard(
    track: SoundCloudTrackItem,
    isActive: Boolean,
    onClick: () -> Unit,
    onArtistClick: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .width(CoverCardSize)
            .clickable(onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(CoverCardSize)
                .clip(CoverCardShape)
                .background(Color(0xFF262629))
                .then(
                    if (isActive) Modifier.border(2.dp, SoundCloudOrange, CoverCardShape)
                    else Modifier
                ),
        ) {
            if (!track.artworkUrl.isNullOrBlank()) {
                AsyncImage(
                    model = track.artworkUrl,
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.music_note),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.size(44.dp),
                )
            }
            if (isActive) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.6f to Color.Black.copy(alpha = 0.18f),
                                1f to Color.Black.copy(alpha = 0.55f),
                            )
                        ),
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(SoundCloudOrange),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.play_applemusic),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = track.title,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.5.sp,
            color = if (isActive) SoundCloudOrangeSoft else Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = track.artist,
            fontFamily = InterFontFamily,
            fontSize = 12.5.sp,
            color = if (onArtistClick != null) Color.White.copy(alpha = 0.66f) else Color.White.copy(alpha = 0.54f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (onArtistClick != null) Modifier.clickable(onClick = onArtistClick) else Modifier,
        )
    }
}

@Composable
private fun SoundCloudSearchRow(
    track: SoundCloudTrackItem,
    isActive: Boolean,
    onClick: () -> Unit,
    onArtistClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (isActive) SoundCloudOrange.copy(alpha = 0.16f)
                else Color.White.copy(alpha = 0.05f)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF262629)),
        ) {
            if (!track.artworkUrl.isNullOrBlank()) {
                AsyncImage(
                    model = track.artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.music_note),
                    contentDescription = null,
                    tint = SoundCloudOrange.copy(alpha = 0.85f),
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.5.sp,
                color = if (isActive) SoundCloudOrangeSoft else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = track.artist,
                fontFamily = InterFontFamily,
                fontSize = 12.5.sp,
                color = if (onArtistClick != null) SoundCloudOrangeSoft.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.56f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (onArtistClick != null) Modifier.clickable(onClick = onArtistClick) else Modifier,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = formatDuration(track.durationMs),
            fontFamily = InterFontFamily,
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.5f),
        )
    }
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}
