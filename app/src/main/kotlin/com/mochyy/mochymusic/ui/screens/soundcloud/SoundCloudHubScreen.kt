// SoundCloudHubScreen.kt — lightweight SoundCloud discovery hub backed 100% by mochy-soundcloud.mochypck

package com.mochyy.mochymusic.ui.screens.soundcloud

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backend.ServiceIntegrationBackend
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.module.IntegrationCategory
import com.mochyy.mochymusic.module.IntegrationShelf
import com.mochyy.mochymusic.module.IntegrationTrack
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.ui.screens.search.searchRoute
import com.mochyy.mochymusic.ui.screens.settings.integrations.soundcloud.SoundCloudIntegrationRoute
import com.mochyy.mochymusic.ui.screens.settings.modules.ModulesRoute
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val SoundCloudHubRoute = "soundcloud_hub"

private val ScOrange = Color(0xFFFF5500)
private val ScSurface = Color(0xFF18181B)

@Composable
fun SoundCloudHubScreen(
    navController: NavController,
) {
    val playerConnection = LocalPlayerConnection.current
    val database = LocalDatabase.current
    val scope = rememberCoroutineScope()
    val mediaMetadata by (playerConnection?.mediaMetadata?.collectAsState() ?: remember { mutableStateOf(null) })
    val svcVersion by ServiceIntegrationBackend.stateVersion.collectAsState()
    val installed = remember(svcVersion) { ServiceIntegrationBackend.isInstalled(ServiceIds.SOUNDCLOUD) }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var shelves by remember { mutableStateOf<List<IntegrationShelf>>(emptyList()) }
    var categories by remember { mutableStateOf<List<IntegrationCategory>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(installed, refreshNonce) {
        if (!installed) {
            shelves = emptyList()
            categories = emptyList()
            return@LaunchedEffect
        }
        loading = true
        try {
            withContext(Dispatchers.IO) {
                val shelvesJob = async { ServiceIntegrationBackend.personalizedShelves(ServiceIds.SOUNDCLOUD) }
                val catsJob = async { ServiceIntegrationBackend.categories(ServiceIds.SOUNDCLOUD) }
                shelves = shelvesJob.await()
                categories = catsJob.await()
            }
        } finally {
            loading = false
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()

    fun playShelfTrack(tracks: List<IntegrationTrack>, startIndex: Int, queueTitle: String) {
        val conn = playerConnection ?: return
        val playable = tracks.filter { !it.id.isNullOrBlank() }
        if (playable.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, playable.lastIndex)
        val metadataList = playable.map { t ->
            val rawId = t.id!!
            MediaMetadata(
                id = "SC_$rawId",
                title = t.title,
                artists = listOf(MediaMetadata.Artist(id = null, name = t.artist.ifBlank { "SoundCloud" })),
                duration = t.durationMs?.let { (it / 1000L).toInt().coerceAtLeast(0) } ?: 0,
                thumbnailUrl = t.artworkUrl,
            )
        }
        scope.launch(Dispatchers.IO) {
            metadataList.getOrNull(safeIdx)?.let { chosen ->
                runCatching { database.query { insert(chosen) } }
            }
            withContext(Dispatchers.Main) {
                conn.playQueue(
                    ListQueue(
                        title = queueTitle,
                        items = metadataList.map { it.toMediaItem() },
                        startIndex = safeIdx,
                    ),
                )
            }
            metadataList.forEachIndexed { i, meta ->
                if (i != safeIdx) runCatching { database.query { insert(meta) } }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentPadding = PaddingValues(
            top = statusTop + 12.dp,
            bottom = bottomInset + 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "sc_top_bar") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(ScSurface)
                        .clickable { navController.navigateUp() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.arrow_back),
                        contentDescription = "Quay lại",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SoundCloud",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        color = Color.White,
                    )
                    Text(
                        text = "Khám phá & phát trực tiếp từ gói SoundCloud",
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.60f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (installed) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(ScSurface)
                            .clickable(enabled = !loading) { refreshNonce++ },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (loading) {
                            CircularProgressIndicator(
                                color = ScOrange,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.refresh),
                                contentDescription = "Tải lại",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(ScOrange.copy(alpha = 0.18f))
                            .border(0.75.dp, ScOrange.copy(alpha = 0.55f), CircleShape)
                            .clickable { navController.navigate(SoundCloudIntegrationRoute) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.settings),
                            contentDescription = "Tích hợp SoundCloud",
                            tint = ScOrange,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        if (!installed) {
            item(key = "sc_not_installed") {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 48.dp),
                ) {
                    Text(
                        text = "Chưa cài gói mochy-soundcloud.mochypck",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        color = Color.White,
                    )
                    Text(
                        text = "Vào Cài đặt → Mô-đun để cài file mochy-soundcloud.mochypck.",
                        fontFamily = InterFontFamily,
                        fontSize = 13.sp,
                        color = Color.White.copy(alpha = 0.65f),
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(ScOrange)
                            .clickable { navController.navigate(ModulesRoute) }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "Mở Mô-đun",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = Color.White,
                        )
                    }
                }
            }
            return@LazyColumn
        }

        item(key = "sc_search_bar") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ScSurface)
                    .border(0.75.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.search_outline),
                    contentDescription = null,
                    tint = ScOrange,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Tìm bài hát, remix trên SoundCloud…",
                            fontFamily = InterFontFamily,
                            fontSize = 14.sp,
                            color = Color.White.copy(alpha = 0.45f),
                            maxLines = 1,
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = InterFontFamily,
                            fontSize = 14.sp,
                            color = Color.White,
                        ),
                        cursorBrush = SolidColor(ScOrange),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                val q = searchQuery.trim()
                                if (q.isNotEmpty()) {
                                    navController.navigate(searchRoute(q, ServiceIds.SOUNDCLOUD))
                                }
                            },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Icon(
                        painter = painterResource(R.drawable.close),
                        contentDescription = "Xóa",
                        tint = Color.White.copy(alpha = 0.6f),
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { searchQuery = "" },
                    )
                }
            }
        }

        if (categories.isNotEmpty()) {
            item(key = "sc_categories") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(categories, key = { "sc_cat_${it.id}" }) { cat ->
                        val chipTint = cat.colorHex?.let { Color(it) } ?: ScOrange
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(chipTint.copy(alpha = 0.22f))
                                .border(0.75.dp, chipTint.copy(alpha = 0.55f), RoundedCornerShape(50))
                                .clickable {
                                    val q = cat.query?.takeIf { it.isNotBlank() } ?: cat.title
                                    navController.navigate(searchRoute(q, ServiceIds.SOUNDCLOUD))
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = cat.title,
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                                color = Color.White,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        if (loading && shelves.isEmpty()) {
            item(key = "sc_loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = ScOrange, strokeWidth = 2.5.dp)
                }
            }
        } else {
            shelves.forEach { shelf ->
                if (shelf.tracks.isNotEmpty()) {
                    item(key = "sc_shelf_header_${shelf.id}") {
                        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                            Text(
                                text = shelf.title,
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = Color.White,
                            )
                            shelf.subtitle?.takeIf { it.isNotBlank() }?.let { sub ->
                                Text(
                                    text = sub,
                                    fontFamily = InterFontFamily,
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.55f),
                                )
                            }
                        }
                    }
                    itemsIndexed(
                        items = shelf.tracks,
                        key = { idx, t -> "sc_row_${shelf.id}_${t.id ?: idx}" },
                    ) { index, track ->
                        val isActive = track.id != null && mediaMetadata?.id == "SC_${track.id}"
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { playShelfTrack(shelf.tracks, index, shelf.title) }
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                        ) {
                            AsyncImage(
                                model = track.artworkUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(ScSurface),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.5.sp,
                                    color = if (isActive) ScOrange else Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = track.artist.ifBlank { "SoundCloud" },
                                    fontFamily = InterFontFamily,
                                    fontSize = 12.5.sp,
                                    color = Color.White.copy(alpha = 0.60f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
