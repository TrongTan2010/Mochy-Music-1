package com.mochyy.mochymusic.ui.screens.soundcloud

import android.net.Uri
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.mochyy.mochymusic.modules.soundcloud.SoundCloudArtistProfile
import com.mochyy.mochymusic.modules.soundcloud.SoundCloudTrackItem
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.ui.component.UiCustomTheme
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.viewmodels.SoundCloudIntegrationViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val SoundCloudArtistIdPrefix = "SC_ARTIST_"
const val SoundCloudArtistRoutePattern = "soundcloud/artist/{artistId}"

fun soundCloudArtistRoute(artistId: String): String = "soundcloud/artist/${Uri.encode(artistId)}"

private val ScArtistOrange = Color(0xFFFF5500)
private val ScArtistOrangeSoft = Color(0xFFFF7A33)
private val ScArtistInset = 20.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundCloudArtistScreen(
    artistId: String,
    navController: NavController,
    scViewModel: SoundCloudIntegrationViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current
    val database = LocalDatabase.current
    val scope = rememberCoroutineScope()
    val scModule = remember(scViewModel) { scViewModel.moduleInstance() }

    val currentPlayingMeta = playerConnection?.mediaMetadata?.collectAsState()?.value

    var profile by remember(artistId) { mutableStateOf<SoundCloudArtistProfile?>(null) }
    var loading by remember(artistId) { mutableStateOf(true) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var bioExpanded by remember(artistId) { mutableStateOf(false) }

    val pullToRefreshState = rememberPullToRefreshState()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    val hasCustomAppBg = UiCustomTheme.applyBgToApp && !UiCustomTheme.customBgPath.isNullOrBlank()

    LaunchedEffect(scModule, artistId, reloadNonce) {
        val mod = scModule
        if (mod == null) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        val fetched = withContext(Dispatchers.IO) {
            runCatching { mod.fetchArtistProfile(artistId, trackLimit = 30) }.getOrNull()
        }
        if (fetched != null || reloadNonce > 0) {
            profile = fetched
        }
        loading = false
    }

    fun playArtistTracks(tracks: List<SoundCloudTrackItem>, startIndex: Int, queueTitle: String) {
        val conn = playerConnection ?: return
        if (tracks.isEmpty()) return
        val metadataList = tracks.map { item ->
            MediaMetadata(
                id = "SC_${item.id}",
                title = item.title,
                artists = listOf(
                    MediaMetadata.Artist(
                        id = (item.artistId ?: artistId).let { "$SoundCloudArtistIdPrefix$it" },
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

    val allCombinedTracks = remember(profile) {
        val p = profile ?: return@remember emptyList<SoundCloudTrackItem>()
        val seen = HashSet<String>()
        buildList {
            p.topTracks.forEach { if (seen.add(it.id)) add(it) }
            p.recentTracks.forEach { if (seen.add(it.id)) add(it) }
        }
    }

    val extraRecentTracks = remember(profile) {
        val p = profile ?: return@remember emptyList<SoundCloudTrackItem>()
        if (p.topTracks.isEmpty()) return@remember p.recentTracks
        val topIds = p.topTracks.mapTo(HashSet()) { it.id }
        p.recentTracks.filterNot { it.id in topIds }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (hasCustomAppBg) Modifier else Modifier.background(Color.Black))
            .pullToRefresh(
                isRefreshing = loading && profile != null,
                state = pullToRefreshState,
                onRefresh = { if (!loading) reloadNonce++ },
            ),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = statusTop + 12.dp,
                bottom = bottomInset + 36.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Top bar: Back + SoundCloud Artist badge + Refresh
            item(key = "sc_artist_topbar") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ScArtistInset),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable { navController.navigateUp() },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.arrow_back),
                            contentDescription = "Quay lại",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(ScArtistOrange.copy(alpha = 0.16f))
                            .border(0.75.dp, ScArtistOrange.copy(alpha = 0.35f), RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.radio),
                            contentDescription = null,
                            tint = ScArtistOrangeSoft,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "Nghệ sĩ SoundCloud",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = ScArtistOrangeSoft,
                        )
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable(enabled = !loading) { reloadNonce++ },
                    ) {
                        if (loading) {
                            CircularProgressIndicator(
                                color = ScArtistOrangeSoft,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.refresh),
                                contentDescription = "Tải lại",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            if (loading && profile == null) {
                item(key = "sc_artist_loading") {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ScArtistInset, vertical = 28.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(116.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f)),
                        )
                        Spacer(Modifier.height(16.dp))
                        Box(
                            modifier = Modifier
                                .width(180.dp)
                                .height(24.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White.copy(alpha = 0.10f)),
                        )
                        Spacer(Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .width(140.dp)
                                .height(14.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.White.copy(alpha = 0.07f)),
                        )
                        Spacer(Modifier.height(28.dp))
                        repeat(5) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp)
                                    .height(64.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White.copy(alpha = 0.06f)),
                            )
                        }
                    }
                }
            } else if (profile == null) {
                item(key = "sc_artist_error") {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ScArtistInset, vertical = 32.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xFF171413))
                            .border(0.75.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 20.dp, vertical = 24.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.person),
                            contentDescription = null,
                            tint = ScArtistOrangeSoft,
                            modifier = Modifier.size(32.dp),
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Không tải được trang nghệ sĩ SoundCloud",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Kiểm tra kết nối mạng rồi bấm thử lại",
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
                                .background(ScArtistOrange)
                                .clickable { reloadNonce++ }
                                .padding(horizontal = 18.dp, vertical = 9.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.refresh),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Thử lại",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                color = Color.White,
                            )
                        }
                    }
                }
            } else {
                val p = profile!!
                val artist = p.artist

                // Hero Artist Header
                item(key = "sc_artist_hero") {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ScArtistInset, vertical = 8.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Box(
                                modifier = Modifier
                                    .size(152.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.radialGradient(
                                            colors = listOf(
                                                ScArtistOrange.copy(alpha = 0.34f),
                                                Color.Transparent,
                                            ),
                                        ),
                                    ),
                            )
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(118.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF262629))
                                    .border(1.5.dp, Color.White.copy(alpha = 0.22f), CircleShape),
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
                                        tint = ScArtistOrangeSoft,
                                        modifier = Modifier.size(48.dp),
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = artist.username,
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 24.sp,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                            if (artist.verified) {
                                Spacer(Modifier.width(6.dp))
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF0A84FF)),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.check),
                                        contentDescription = "Đã xác minh",
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp),
                                    )
                                }
                            }
                        }

                        if (!artist.fullName.isNullOrBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = artist.fullName,
                                fontFamily = InterFontFamily,
                                fontSize = 13.5.sp,
                                color = Color.White.copy(alpha = 0.65f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Spacer(Modifier.height(6.dp))

                        val statsText = buildList {
                            if (artist.followersCount > 0) add("${formatCompactCount(artist.followersCount)} người theo dõi")
                            if (artist.trackCount > 0) add("${artist.trackCount} bài hát")
                            if (!artist.city.isNullOrBlank()) add(artist.city)
                        }.joinToString(" · ")
                        if (statsText.isNotEmpty()) {
                            Text(
                                text = statsText,
                                fontFamily = InterFontFamily,
                                fontSize = 13.sp,
                                color = Color.White.copy(alpha = 0.62f),
                                textAlign = TextAlign.Center,
                            )
                        }

                        if (!artist.description.isNullOrBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = artist.description,
                                fontFamily = InterFontFamily,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                color = Color.White.copy(alpha = 0.56f),
                                maxLines = if (bioExpanded) 12 else 3,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { bioExpanded = !bioExpanded }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }

                        if (allCombinedTracks.isNotEmpty()) {
                            Spacer(Modifier.height(18.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(ScArtistOrange)
                                        .clickable {
                                            playArtistTracks(allCombinedTracks, 0, "SoundCloud · ${artist.username}")
                                        },
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.play_applemusic),
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Phát tất cả",
                                        fontFamily = InterFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.5.sp,
                                        color = Color.White,
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.White.copy(alpha = 0.11f))
                                        .border(0.75.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
                                        .clickable {
                                            playArtistTracks(allCombinedTracks.shuffled(), 0, "SoundCloud · ${artist.username}")
                                        },
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.shuffle),
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Trộn bài",
                                        fontFamily = InterFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.5.sp,
                                        color = Color.White,
                                    )
                                }
                            }
                        }
                    }
                }

                if (p.topTracks.isNotEmpty()) {
                    item(key = "sc_artist_top_title") {
                        Text(
                            text = "Bài hát nổi bật",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp,
                            color = Color.White,
                            modifier = Modifier.padding(start = ScArtistInset, end = ScArtistInset, top = 8.dp),
                        )
                    }
                    itemsIndexed(
                        items = p.topTracks,
                        key = { idx, item -> "top_${item.id}_$idx" },
                    ) { idx, track ->
                        SoundCloudArtistTrackRow(
                            track = track,
                            rank = idx + 1,
                            isActive = currentPlayingMeta?.id == "SC_${track.id}",
                            onClick = { playArtistTracks(p.topTracks, idx, "${artist.username} · Nổi bật") },
                            modifier = Modifier.padding(horizontal = ScArtistInset),
                        )
                    }
                }

                if (extraRecentTracks.isNotEmpty()) {
                    item(key = "sc_artist_recent_title") {
                        Text(
                            text = if (p.topTracks.isNotEmpty()) "Mới phát hành & Khác" else "Tất cả bài hát",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp,
                            color = Color.White,
                            modifier = Modifier.padding(start = ScArtistInset, end = ScArtistInset, top = 12.dp),
                        )
                    }
                    itemsIndexed(
                        items = extraRecentTracks,
                        key = { idx, item -> "recent_${item.id}_$idx" },
                    ) { idx, track ->
                        SoundCloudArtistTrackRow(
                            track = track,
                            rank = null,
                            isActive = currentPlayingMeta?.id == "SC_${track.id}",
                            onClick = { playArtistTracks(extraRecentTracks, idx, "SoundCloud · ${artist.username}") },
                            modifier = Modifier.padding(horizontal = ScArtistInset),
                        )
                    }
                }

                if (allCombinedTracks.isEmpty()) {
                    item(key = "sc_artist_no_tracks") {
                        Text(
                            text = "Nghệ sĩ này chưa có bài hát công khai phát được trên SoundCloud.",
                            fontFamily = InterFontFamily,
                            fontSize = 13.5.sp,
                            color = Color.White.copy(alpha = 0.55f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = ScArtistInset, vertical = 28.dp),
                        )
                    }
                }
            }
        }

        PullToRefreshDefaults.Indicator(
            state = pullToRefreshState,
            isRefreshing = loading && profile != null,
            containerColor = Color(0xFF1F1B1A),
            color = ScArtistOrange,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = statusTop + 6.dp),
        )
    }
}

@Composable
private fun SoundCloudArtistTrackRow(
    track: SoundCloudTrackItem,
    rank: Int?,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (isActive) ScArtistOrange.copy(alpha = 0.16f)
                else Color.White.copy(alpha = 0.05f),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        if (rank != null) {
            Text(
                text = rank.toString(),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = if (isActive) ScArtistOrangeSoft else Color.White.copy(alpha = 0.45f),
                textAlign = TextAlign.Center,
                modifier = Modifier.width(24.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(50.dp)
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
                    tint = ScArtistOrange.copy(alpha = 0.85f),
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
                color = if (isActive) ScArtistOrangeSoft else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            val sub = buildString {
                append(track.artist)
                if (track.playbackCount > 0L) {
                    append(" · ")
                    append(formatCompactCount(track.playbackCount))
                    append(" lượt nghe")
                }
            }
            Text(
                text = sub,
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.56f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = formatTrackDuration(track.durationMs),
            fontFamily = InterFontFamily,
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.50f),
        )
    }
}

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
