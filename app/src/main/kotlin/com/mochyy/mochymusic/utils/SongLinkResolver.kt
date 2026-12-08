package com.mochyy.mochymusic.utils

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.mochyy.mochymusic.backend.ServiceIntegrationBackend
import com.mochyy.mochymusic.backend.ServiceLinkResolver
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.playback.MusicService
import com.mochyy.mochymusic.playback.PlayingFrom

/** Source detected for a song's shareable web link. */
enum class ResolvedLinkSource(val label: String) {
    SoundCloud("SoundCloud"),
    YouTubeMusic("YouTube Music"),
}

/** A resolved public URL together with the platform it came from. */
data class ResolvedSongLink(
    val url: String,
    val source: ResolvedLinkSource,
)

/**
 * Smartly resolves the right shareable music link based on where the track is currently playing:
 * - SoundCloud when playing a direct `SC_` track or when the active playback provider is the SoundCloud pack.
 * - YouTube Music when playing a YouTube track normally.
 * - `null` for local phone files (`LOCAL_` or `localUri != null`).
 */
object SongLinkResolver {

    fun isLocalSong(song: MediaMetadata): Boolean =
        song.localUri != null || song.id.startsWith("LOCAL_")

    /** Detects which platform is currently serving [song], or null for local files. */
    fun activeSource(song: MediaMetadata, playingFrom: PlayingFrom?): ResolvedLinkSource? {
        if (isLocalSong(song)) return null
        return if (song.id.startsWith("SC_") || playingFrom?.providerId == ServiceIds.SOUNDCLOUD) {
            ResolvedLinkSource.SoundCloud
        } else {
            ResolvedLinkSource.YouTubeMusic
        }
    }

    /** Instant in-memory link lookup without network I/O; returns null if SoundCloud permalink isn't cached yet. */
    fun cachedSmartLink(song: MediaMetadata, service: MusicService?): ResolvedSongLink? {
        if (isLocalSong(song)) return null
        val from = service?.playingFrom?.value?.get(song.id)
        val source = activeSource(song, from) ?: return null
        return when (source) {
            ResolvedLinkSource.SoundCloud -> {
                val scId = soundCloudTrackIdFor(song, from)
                val cachedUrl = scId?.let {
                    ServiceIntegrationBackend.module(ServiceIds.SOUNDCLOUD)?.shareUrlFor("track", it)
                } ?: ServiceLinkResolver.cachedLink(ServiceIds.SOUNDCLOUD, song)
                cachedUrl?.let { ResolvedSongLink(it, ResolvedLinkSource.SoundCloud) }
            }
            ResolvedLinkSource.YouTubeMusic -> ResolvedSongLink(
                url = "https://music.youtube.com/watch?v=${song.id}",
                source = ResolvedLinkSource.YouTubeMusic,
            )
        }
    }

    /** Resolves the smart link for [song] according to its active playback source (fetches SoundCloud permalink via pack if needed). */
    suspend fun resolveSmartLink(song: MediaMetadata, service: MusicService?): ResolvedSongLink? {
        cachedSmartLink(song, service)?.let { return it }
        if (isLocalSong(song)) return null
        val from = service?.playingFrom?.value?.get(song.id)
        val source = activeSource(song, from) ?: return null
        return when (source) {
            ResolvedLinkSource.SoundCloud -> {
                val scUrl = resolveSoundCloudLink(song, service)
                if (scUrl != null) {
                    ResolvedSongLink(scUrl, ResolvedLinkSource.SoundCloud)
                } else if (!song.id.startsWith("SC_")) {
                    ResolvedSongLink("https://music.youtube.com/watch?v=${song.id}", ResolvedLinkSource.YouTubeMusic)
                } else {
                    null
                }
            }
            ResolvedLinkSource.YouTubeMusic -> ResolvedSongLink(
                url = "https://music.youtube.com/watch?v=${song.id}",
                source = ResolvedLinkSource.YouTubeMusic,
            )
        }
    }

    /** Resolves the SoundCloud public URL for [song] through the installed SoundCloud .mochypck pack. */
    suspend fun resolveSoundCloudLink(song: MediaMetadata, service: MusicService?): String? {
        if (isLocalSong(song)) return null
        if (!ServiceIntegrationBackend.isInstalled(ServiceIds.SOUNDCLOUD)) return null
        val from = service?.playingFrom?.value?.get(song.id)
        val scId = soundCloudTrackIdFor(song, from)
        scId?.let { id ->
            ServiceIntegrationBackend.module(ServiceIds.SOUNDCLOUD)?.shareUrlFor("track", id)
                ?.takeIf { it.startsWith("http") }
                ?.let { return it }
        }
        return ServiceLinkResolver.resolveLinkFor(ServiceIds.SOUNDCLOUD, song)
    }

    fun copyLinkToClipboard(context: Context, label: String, url: String): Boolean {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
        clipboard.setPrimaryClip(ClipData.newPlainText(label, url))
        return true
    }

    private fun soundCloudTrackIdFor(song: MediaMetadata, playingFrom: PlayingFrom?): String? =
        song.id.removePrefix("SC_").takeIf { song.id.startsWith("SC_") && it.isNotBlank() }
            ?: playingFrom?.takeIf { it.providerId == ServiceIds.SOUNDCLOUD }?.matchedId?.takeIf { it.isNotBlank() }
}
