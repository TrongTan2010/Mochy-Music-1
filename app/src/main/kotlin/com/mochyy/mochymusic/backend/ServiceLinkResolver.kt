// ServiceLinkResolver.kt

package com.mochyy.mochymusic.backend

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.mochyy.mochymusic.constants.HomeSearchProviderKey
import com.mochyy.mochymusic.constants.PreferredShareLinkSourceKey
import com.mochyy.mochymusic.constants.SpotifyClientModeKey
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import com.mochyy.mochymusic.modules.graph.AppRoutes
import com.mochyy.mochymusic.modules.graph.SlotItems
import java.util.concurrent.ConcurrentHashMap

/** song links for spotify, apple music and youtube music, in the order the app graph's share stack sets, cached per song */
object ServiceLinkResolver {

    const val SOURCE_AUTO = "auto"
    const val SOURCE_YOUTUBE = "youtube"
    const val SOURCE_SPOTIFY = "spotify"
    const val SOURCE_APPLE_MUSIC = "applemusic"
    const val SOURCE_SOUNDCLOUD = "soundcloud"

    private const val MAX_CACHE = 256
    private val cache = ConcurrentHashMap<String, String>()

    fun trimMemory() {
        cache.clear()
    }

    /** fast cached lookup without hitting the network (used for immediate UI display) */
    fun cachedLink(serviceId: String, song: MediaMetadata): String? =
        cache[cacheKey(serviceId, song)]

    /** the first link the app graph's share stack can make for [song], a YouTube Music link as the floor */
    suspend fun resolvePreferredSongLink(context: Context, song: MediaMetadata): String? {
        val pref = runCatching { context.dataStore.get(PreferredShareLinkSourceKey, SOURCE_AUTO) }
            .getOrDefault(SOURCE_AUTO)
        val activeHomeProvider = activeProviderId(context)

        val targetService = when (pref) {
            SOURCE_SPOTIFY -> ServiceIds.SPOTIFY
            SOURCE_APPLE_MUSIC -> ServiceIds.APPLE_MUSIC
            SOURCE_SOUNDCLOUD -> ServiceIds.SOUNDCLOUD
            SOURCE_YOUTUBE -> null
            else -> activeHomeProvider?.takeIf { ServiceIntegrationBackend.isSignedIn(it) }
        }

        if (targetService != null && ServiceIntegrationBackend.isInstalled(targetService)) {
            resolveLinkFor(targetService, song)?.let { return it }
        }
        for (source in AppRoutes.shareSources()) {
            if (source == SlotItems.Catalog) return youtubeFallback(song)
            resolveLinkFor(source, song)?.let { return it }
        }
        return youtubeFallback(song)
    }

    suspend fun activeProviderId(context: Context): String? {
        val explicit = runCatching { context.dataStore.get(HomeSearchProviderKey, "") }.getOrDefault("")
        if (explicit.isNotBlank()) return explicit
        val legacySpotify = runCatching { context.dataStore.get(SpotifyClientModeKey, false) }.getOrDefault(false)
        return if (legacySpotify) ServiceIds.SPOTIFY else null
    }

    /** explicitly resolves a Spotify, Apple Music, or SoundCloud link for [song] via the installed service pack */
    suspend fun resolveLinkFor(serviceId: String, song: MediaMetadata): String? {
        val key = cacheKey(serviceId, song)
        cache[key]?.let { return it }
        val url = ServiceIntegrationBackend.matchTrackLink(
            serviceId = serviceId,
            title = song.title,
            artists = song.artists.map { it.name },
            album = song.album?.title,
            durationMs = song.duration.takeIf { it > 0 }?.times(1000L),
        )?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
        if (url != null) {
            if (cache.size >= MAX_CACHE) cache.clear()
            cache[key] = url
        }
        return url
    }

    /** a song's id inside a service link: apple music puts it in ?i= after the album, spotify and the rest end the path with it */
    fun trackIdOf(url: String): String? {
        Regex("[?&]i=([^&#]+)").find(url)?.groupValues?.get(1)?.let { return it }
        return url.substringBefore('?').substringBefore('#').trimEnd('/').substringAfterLast('/').takeIf { it.isNotBlank() }
    }

    fun youtubeFallback(song: MediaMetadata): String? =
        if (song.localUri != null || song.id.startsWith("LOCAL_")) null
        else "https://music.youtube.com/watch?v=${song.id}"

    fun providerDisplayName(url: String?): String? = when {
        url == null -> null
        url.contains("open.spotify.com", ignoreCase = true) -> "Spotify"
        url.contains("music.apple.com", ignoreCase = true) -> "Apple Music"
        url.contains("soundcloud.com", ignoreCase = true) -> "SoundCloud"
        url.contains("music.youtube.com", ignoreCase = true) -> "YouTube Music"
        else -> null
    }

    /** the service share links come from first, null when it's YouTube Music */
    suspend fun preferredSourceLabel(context: Context): String? {
        AppRoutes.shareSources().firstOrNull()?.takeIf(AppRoutes::isService)
            ?.let { ServiceIntegrationBackend.module(it)?.info?.name }
            ?.let { return it }
        val pref = runCatching { context.dataStore.get(PreferredShareLinkSourceKey, SOURCE_AUTO) }
            .getOrDefault(SOURCE_AUTO)
        val activeHomeProvider = activeProviderId(context)
        return when {
            pref == SOURCE_SPOTIFY && ServiceIntegrationBackend.isInstalled(ServiceIds.SPOTIFY) -> "Spotify"
            pref == SOURCE_APPLE_MUSIC && ServiceIntegrationBackend.isInstalled(ServiceIds.APPLE_MUSIC) -> "Apple Music"
            pref == SOURCE_SOUNDCLOUD && ServiceIntegrationBackend.isInstalled(ServiceIds.SOUNDCLOUD) -> "SoundCloud"
            pref == SOURCE_AUTO && activeHomeProvider != null && ServiceIntegrationBackend.isSignedIn(activeHomeProvider) ->
                ServiceIntegrationBackend.module(activeHomeProvider)?.info?.name
            else -> null
        }
    }

    fun copyToClipboard(context: Context, label: String, url: String): Boolean {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
        clipboard.setPrimaryClip(ClipData.newPlainText(label, url))
        return true
    }

    private fun cacheKey(serviceId: String, song: MediaMetadata): String =
        "$serviceId|${song.id}|${song.title.lowercase()}|${song.artists.firstOrNull()?.name?.lowercase().orEmpty()}"
}
