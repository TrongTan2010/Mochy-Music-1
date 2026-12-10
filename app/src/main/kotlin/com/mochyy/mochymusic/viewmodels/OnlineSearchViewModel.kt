// OnlineSearchViewModel.kt

package com.mochyy.mochymusic.viewmodels

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.backend.ServiceIntegrationBackend
import com.mochyy.mochymusic.constants.HideExplicitKey
import com.mochyy.mochymusic.constants.HideVideoSongsKey
import com.mochyy.mochymusic.constants.HideYoutubeShortsKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.importer.ImportMatches
import com.mochyy.mochymusic.importer.ImportSource
import com.mochyy.mochymusic.importer.TrackMatcher
import com.mochyy.mochymusic.models.ItemsPage
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.IntegrationArtist
import com.mochyy.mochymusic.module.IntegrationCapability
import com.mochyy.mochymusic.module.IntegrationSearchResult
import com.mochyy.mochymusic.module.IntegrationTrack
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.module.catalog.SearchSummaryPage
import com.mochyy.mochymusic.module.catalog.filterExplicit
import com.mochyy.mochymusic.module.catalog.filterVideoSongs
import com.mochyy.mochymusic.module.catalog.filterYoutubeShorts
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import com.mochyy.mochymusic.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import com.mochyy.mochymusic.modules.graph.AppRoutes
import com.mochyy.mochymusic.modules.graph.SlotItems
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class OnlineSearchViewModel
@Inject
constructor(
    @ApplicationContext val context: Context,
    private val database: MusicDatabase,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    // navigation already decoded it, decoding again turned a typed + into a space
    val query = savedStateHandle.get<String>("query").orEmpty()
    private val initialSourceParam = savedStateHandle.get<String>("source")?.trim()?.takeIf { it.isNotEmpty() }

    val filter = MutableStateFlow<com.mochyy.mochymusic.module.catalog.SearchFilter?>(null)
    var summaryPage by mutableStateOf<SearchSummaryPage?>(null)
    var summaryFailed by mutableStateOf(false)
    val viewStateMap = mutableStateMapOf<String, ItemsPage?>()
    val failedFilters = mutableStateMapOf<String, Boolean>()

    /** null = YouTube Music catalog; non-null = selected ServiceIntegrationModule id */
    var activeServiceId by mutableStateOf<String?>(null)
        private set
    var activeServiceName by mutableStateOf<String?>(null)
        private set
    var serviceResult by mutableStateOf<IntegrationSearchResult?>(null)
        private set
    var serviceSearching by mutableStateOf(false)
        private set
    var serviceAuthRequired by mutableStateOf(false)
        private set
    var serviceBusyTrackKey by mutableStateOf<String?>(null)
        private set

    private val cachedServiceResults = mutableMapOf<String, IntegrationSearchResult>()
    private var activeServiceJob: Job? = null
    private var youtubeCollectorStarted = false

    init {
        viewModelScope.launch {
            val explicitMod = initialSourceParam?.let { ServiceIntegrationBackend.module(it) }
                ?.takeIf { IntegrationCapability.Search in it.integrationCapabilities }
            val defaultMod = explicitMod ?: ServiceHomeProvider.activeHomeModule(context)
                ?: if (!CatalogBackend.isAvailable.value) {
                    ServiceIntegrationBackend.all().firstOrNull { IntegrationCapability.Search in it.integrationCapabilities }
                } else {
                    null
                }
            selectSource(defaultMod?.serviceId)
        }
    }

    fun selectSource(sourceId: String?) {
        val cleanId = sourceId?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanId == null) {
            activeServiceJob?.cancel()
            activeServiceId = null
            activeServiceName = null
            serviceResult = null
            serviceSearching = false
            serviceAuthRequired = false
            filter.value = null
            ensureYouTubeCollector()
            return
        }

        val mod = ServiceIntegrationBackend.module(cleanId) ?: return
        activeServiceJob?.cancel()
        activeServiceId = cleanId
        activeServiceName = displayNameFor(cleanId, mod.info.name)
        filter.value = null

        val needsSignIn = cleanId in AccountRequiredServices && mod.accountState() !is AccountState.SignedIn
        serviceAuthRequired = needsSignIn
        if (needsSignIn) {
            serviceResult = null
            serviceSearching = false
            return
        }

        val cached = cachedServiceResults[cleanId]
        if (cached != null) {
            serviceResult = cached
            serviceSearching = false
            return
        }

        serviceResult = null
        serviceSearching = true
        activeServiceJob = viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { mod.search(query, limit = 25) }.getOrElse { IntegrationSearchResult() }
            }
            cachedServiceResults[cleanId] = res
            if (activeServiceId == cleanId) {
                serviceResult = res
                serviceSearching = false
            }
        }
    }

    fun retryActiveSource() {
        val id = activeServiceId ?: return
        cachedServiceResults.remove(id)
        selectSource(id)
    }

    private fun ensureYouTubeCollector() {
        if (youtubeCollectorStarted) return
        youtubeCollectorStarted = true
        viewModelScope.launch {
            filter.collect { filter ->
                if (activeServiceId != null) return@collect
                if (filter == null) {
                    if (summaryPage == null) {
                        summaryFailed = false
                        CatalogBackend
                            .searchSummary(query)
                            .onSuccess {
                                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                                val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                                val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
                                summaryPage =
                                    it.filterExplicit(
                                        hideExplicit,
                                    ).filterVideoSongs(hideVideoSongs).filterYoutubeShorts(hideYoutubeShorts).withoutRepeats()
                            }.onFailure {
                                summaryFailed = true
                                reportException(it)
                            }
                    }
                } else {
                    if (viewStateMap[filter.value] == null) {
                        failedFilters[filter.value] = false
                        CatalogBackend
                            .search(query, filter)
                            .onSuccess { result ->
                                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                                val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                                val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
                                viewStateMap[filter.value] =
                                    ItemsPage(
                                        result.items
                                            .distinctBy { it.id }
                                            .filterExplicit(
                                                hideExplicit,
                                            )
                                            .filterVideoSongs(hideVideoSongs)
                                            .filterYoutubeShorts(hideYoutubeShorts),
                                        result.continuation,
                                    )
                            }.onFailure {
                                failedFilters[filter.value] = true
                                reportException(it)
                            }
                    }
                }
            }
        }
    }

    fun retry() {
        if (activeServiceId != null) return
        val activeFilter = filter.value
        if (activeFilter == null) {
            summaryFailed = false
        } else {
            failedFilters[activeFilter.value] = false
        }
        viewModelScope.launch {
            loadFilter(activeFilter)
        }
    }

    private suspend fun loadFilter(activeFilter: com.mochyy.mochymusic.module.catalog.SearchFilter?) {
        if (activeFilter == null) {
            if (summaryPage != null || summaryFailed) return
            CatalogBackend
                .searchSummary(query)
                .onSuccess {
                    val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                    val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                    val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
                    summaryFailed = false
                    summaryPage =
                        it.filterExplicit(
                            hideExplicit,
                        ).filterVideoSongs(hideVideoSongs).filterYoutubeShorts(hideYoutubeShorts).withoutRepeats()
                }.onFailure {
                    summaryFailed = true
                    reportException(it)
                }
        } else {
            val key = activeFilter.value
            if (viewStateMap[key] != null || failedFilters[key] == true) return
            CatalogBackend
                .search(query, activeFilter)
                .onSuccess { result ->
                    val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                    val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                    val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
                    failedFilters[key] = false
                    viewStateMap[key] =
                        ItemsPage(
                            result.items
                                .distinctBy { it.id }
                                .filterExplicit(
                                    hideExplicit,
                                )
                                .filterVideoSongs(hideVideoSongs)
                                .filterYoutubeShorts(hideYoutubeShorts),
                            result.continuation,
                        )
                }.onFailure {
                    failedFilters[key] = true
                    reportException(it)
                }
        }
    }

    // youtube sometimes lists the same song twice in one section, and two rows with one key closed the app
    private fun SearchSummaryPage.withoutRepeats() =
        copy(summaries = summaries.map { section -> section.copy(items = section.items.distinctBy { it.id }) })

    fun loadMore() {
        if (activeServiceId != null) return
        val filter = filter.value?.value
        viewModelScope.launch {
            if (filter == null) return@launch
            val viewState = viewStateMap[filter] ?: return@launch
            val continuation = viewState.continuation
            if (continuation != null) {
                val searchResult =
                    CatalogBackend.searchContinuation(continuation).getOrNull() ?: return@launch
                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
                val newItems = searchResult.items
                    .filterExplicit(hideExplicit)
                    .filterVideoSongs(hideVideoSongs)
                    .filterYoutubeShorts(hideYoutubeShorts)
                viewStateMap[filter] = ItemsPage(
                    (viewState.items + newItems).distinctBy { it.id },
                    searchResult.continuation
                )
            }
        }
    }

    fun playServiceTrack(track: IntegrationTrack, playerConnection: PlayerConnection) {
        val serviceId = activeServiceId ?: return
        val serviceName = activeServiceName ?: serviceId
        val key = trackKey(track)

        // Direct-playable packs play natively from the chosen source (SoundCloud, NhacCuaTui, NetEase, Navidrome)
        if (serviceId in DirectPlaybackServices && !track.id.isNullOrBlank()) {
            val allTracks = serviceResult?.tracks?.filter { !it.id.isNullOrBlank() }.orEmpty().ifEmpty { listOf(track) }
            val startIndex = allTracks.indexOfFirst { trackKey(it) == key }.coerceAtLeast(0)
            val metadataList = allTracks.map { t -> t.toDirectMediaMetadata(serviceId) }
            viewModelScope.launch(Dispatchers.IO) {
                withContext(Dispatchers.Main) { serviceBusyTrackKey = key }
                try {
                    metadataList.getOrNull(startIndex)?.let { chosen ->
                        runCatching { database.query { insert(chosen) } }
                    }
                    withContext(Dispatchers.Main) {
                        playerConnection.playQueue(
                            ListQueue(
                                title = serviceName,
                                items = metadataList.map { it.toMediaItem() },
                                startIndex = startIndex,
                            ),
                        )
                    }
                    // Save remaining tracks in the queue in the background so Next/Prev also have metadata ready
                    metadataList.forEachIndexed { idx, meta ->
                        if (idx != startIndex) runCatching { database.query { insert(meta) } }
                    }
                } finally {
                    withContext(Dispatchers.Main) {
                        if (serviceBusyTrackKey == key) serviceBusyTrackKey = null
                    }
                }
            }
            return
        }

        val importSource = importSourceOf(serviceId)
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { serviceBusyTrackKey = key }
            try {
                val matcher = if (CatalogBackend.isAvailable.value) TrackMatcher(ImportMatches.get(context), importSource) else null
                val songItem = try {
                    ServiceHomeProvider.toPlayableSongItem(track, serviceId, matcher)
                } finally {
                    matcher?.flush()
                }
                withContext(Dispatchers.Main) {
                    if (CatalogBackend.isAvailable.value && !songItem.id.startsWith("svc:")) {
                        playerConnection.playQueue(YouTubeQueue.radio(songItem.toMediaMetadata()))
                    } else {
                        playerConnection.playQueue(
                            ListQueue(title = track.title, items = listOf(songItem.toMediaItem())),
                        )
                    }
                }
            } finally {
                withContext(Dispatchers.Main) {
                    if (serviceBusyTrackKey == key) serviceBusyTrackKey = null
                }
            }
        }
    }

    private fun IntegrationTrack.toDirectMediaMetadata(serviceId: String): MediaMetadata {
        val rawId = id ?: "${title}_$artist".hashCode().toString()
        val mediaId = if (serviceId == ServiceIds.SOUNDCLOUD) "SC_$rawId" else "svc:$serviceId:$rawId"
        val artistNames = artist
            .split(",", "&", "feat.", "ft.")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf(artist.ifBlank { "Unknown" }) }
        return MediaMetadata(
            id = mediaId,
            title = title,
            artists = artistNames.map { MediaMetadata.Artist(id = null, name = it) },
            duration = durationMs?.let { (it / 1000L).toInt().coerceAtLeast(0) } ?: 0,
            thumbnailUrl = artworkUrl,
            album = album?.takeIf { it.isNotBlank() }?.let {
                MediaMetadata.Album(id = "svc:$serviceId:alb:${it.hashCode()}", title = it)
            },
        )
    }

    private fun displayNameFor(serviceId: String, fallback: String): String = when (serviceId) {
        ServiceIds.SOUNDCLOUD -> "SoundCloud"
        ServiceIds.NHACCUATUI -> "NhacCuaTui"
        ServiceIds.NETEASE -> "NetEase 163"
        ServiceIds.SPOTIFY -> "Spotify"
        ServiceIds.APPLE_MUSIC -> "Apple Music"
        ServiceIds.NAVIDROME -> "Navidrome"
        else -> fallback
    }

    companion object {
        private val DirectPlaybackServices = setOf(
            ServiceIds.SOUNDCLOUD,
            ServiceIds.NHACCUATUI,
            ServiceIds.NETEASE,
            ServiceIds.NAVIDROME,
        )
        private val AccountRequiredServices = setOf(
            ServiceIds.SPOTIFY,
            ServiceIds.APPLE_MUSIC,
            ServiceIds.NAVIDROME,
        )
    }

    fun startServiceRadio(seed: IntegrationTrack, playerConnection: PlayerConnection) {
        val serviceId = activeServiceId ?: return
        val serviceName = activeServiceName ?: serviceId
        val importSource = importSourceOf(serviceId)
        val key = trackKey(seed)
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { serviceBusyTrackKey = key }
            try {
                val recs = ServiceIntegrationBackend.recommendations(
                    serviceId = serviceId,
                    seedTracks = listOfNotNull(seed.id),
                    limit = 16,
                )
                val candidates = (listOf(seed) + recs).distinctBy { it.id ?: "${it.title}|${it.artist}" }
                val matcher = if (CatalogBackend.isAvailable.value) TrackMatcher(ImportMatches.get(context), importSource) else null
                val gate = Semaphore(4)
                val items = try {
                    coroutineScope {
                        candidates.take(15).map { t ->
                            async { gate.withPermit { ServiceHomeProvider.toPlayableSongItem(t, serviceId, matcher) } }
                        }.awaitAll().distinctBy { it.id }
                    }
                } finally {
                    matcher?.flush()
                }
                if (items.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        playerConnection.playQueue(
                            ListQueue(
                                title = "${seed.title} Radio",
                                items = items.map { it.toMediaItem() },
                            ),
                        )
                    }
                    TopToaster.show("Started $serviceName Radio (${items.size} tracks)", thumbnail = seed.artworkUrl)
                }
            } finally {
                withContext(Dispatchers.Main) {
                    if (serviceBusyTrackKey == key) serviceBusyTrackKey = null
                }
            }
        }
    }

    fun startArtistRadio(artist: IntegrationArtist, playerConnection: PlayerConnection) {
        val serviceId = activeServiceId ?: return
        val serviceName = activeServiceName ?: serviceId
        val importSource = importSourceOf(serviceId)
        val key = "artist:${artist.id}"
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { serviceBusyTrackKey = key }
            try {
                val recs = ServiceIntegrationBackend.recommendations(
                    serviceId = serviceId,
                    seedArtists = listOf(artist.id),
                    limit = 16,
                )
                val matcher = if (CatalogBackend.isAvailable.value) TrackMatcher(ImportMatches.get(context), importSource) else null
                val gate = Semaphore(4)
                val items = try {
                    coroutineScope {
                        recs.take(15).map { t ->
                            async { gate.withPermit { ServiceHomeProvider.toPlayableSongItem(t, serviceId, matcher) } }
                        }.awaitAll().distinctBy { it.id }
                    }
                } finally {
                    matcher?.flush()
                }
                if (items.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        playerConnection.playQueue(
                            ListQueue(
                                title = "${artist.name} Radio",
                                items = items.map { it.toMediaItem() },
                            ),
                        )
                    }
                    TopToaster.show("Started ${artist.name} Radio ($serviceName)", thumbnail = artist.artworkUrl)
                }
            } finally {
                withContext(Dispatchers.Main) {
                    if (serviceBusyTrackKey == key) serviceBusyTrackKey = null
                }
            }
        }
    }

    fun trackKey(track: IntegrationTrack): String = "${track.id ?: track.title}|${track.artist}"

    private fun importSourceOf(serviceId: String): ImportSource = when (serviceId) {
        ServiceIds.SPOTIFY -> ImportSource.SPOTIFY
        ServiceIds.APPLE_MUSIC -> ImportSource.APPLE_MUSIC
        ServiceIds.NAVIDROME -> ImportSource.NAVIDROME
        ServiceIds.SOUNDCLOUD -> ImportSource.SOUNDCLOUD
        else -> ImportSource.OTHER
    }
}
