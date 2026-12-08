// ProviderSwitch.kt

package com.mochyy.mochymusic.playback

import com.mochyy.mochymusic.module.SourceStream
import com.mochyy.mochymusic.module.TrackQuery
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/** where a song is playing from right now, for stream info's provider row */
data class PlayingFrom(
    /** a module id, "youtube", or one of [Device] and [Downloads] */
    val providerId: String,
    val name: String,
    /** the module's own words for the stream ("flac 24-bit"), when it said */
    val quality: String? = null,
    /** what the module matched the song to, when it's a module */
    val matchedId: String? = null,
) {
    companion object {
        const val Device = "device"
        const val Downloads = "downloads"
    }
}

/** a provider picked by hand for one song, and (once) the stream it already found */
class ForcedRoute(
    val providerId: String,
    @Volatile var freshStream: SourceStream?,
    /** explicit query when the user manually searched & picked a track on a provider */
    val overrideQuery: TrackQuery? = null,
    /** explicit YouTube videoId when the user manually picked a YouTube search match */
    val forcedVideoId: String? = null,
    @Volatile var freshYouTubeUrl: String? = null,
    val freshYouTubeQuality: String? = null,
)

/** outcome of a single attempt to resolve a song on a target provider */
sealed interface ResolveOutcome {
    data class Found(val route: ForcedRoute) : ResolveOutcome
    /** provider definitely doesn't have the track (or can't play it on this device): stop retrying immediately */
    data object NotFound : ResolveOutcome
    /** transient network/server failure: worth retrying */
    data object RetryableError : ResolveOutcome
}

/** what "force change" in stream info is doing */
sealed interface ProviderSwitchState {
    data object Idle : ProviderSwitchState
    data class Working(val providerId: String, val attempt: Int, val of: Int) : ProviderSwitchState
    data class Failed(val providerId: String) : ProviderSwitchState
    data class Done(val providerId: String) : ProviderSwitchState
}

/** moves the playing song to a picked provider: stop, try quickly without hanging 60s on NotFound, reload at the same spot or from the start */
// the service's scope is read on every switch: it's replaced when the service comes back after being stopped
class ProviderSwitch(private val scope: () -> CoroutineScope, private val host: Host) {

    interface Host {
        /** the song playing, null when there's nothing to move */
        fun currentMediaId(): String?

        /** stops playback and says whether it was playing, so a failed switch can carry on */
        fun holdPlayback(): Boolean

        fun resumePlayback()

        /** human-readable name for status toasts */
        fun providerName(providerId: String): String

        /** non-blocking toast shown for quick one-tap switches from the player menu */
        fun notifySwitchStatus(message: String)

        /** one try at the provider; distinguishes definite NotFound from transient RetryableError */
        suspend fun resolve(providerId: String, mediaId: String): ResolveOutcome

        /** one try at the provider using an explicit user-selected track query (works for local files too) */
        suspend fun resolveWithQuery(
            providerId: String,
            mediaId: String,
            query: TrackQuery,
            videoId: String? = null,
        ): ForcedRoute? = (resolve(providerId, mediaId) as? ResolveOutcome.Found)?.route


        /** the provider answered: remember it for the song and reload it from there */
        fun switchTo(mediaId: String, route: ForcedRoute, play: Boolean, fromStart: Boolean = false)
    }

    private val _state = MutableStateFlow<ProviderSwitchState>(ProviderSwitchState.Idle)
    val state: StateFlow<ProviderSwitchState> = _state.asStateFlow()

    private var job: Job? = null

    fun force(providerId: String, notifyToast: Boolean = false) {
        val mediaId = host.currentMediaId() ?: return
        val label = host.providerName(providerId)
        if (notifyToast) host.notifySwitchStatus("Đang đổi sang $label…")
        job?.cancel()
        job = scope().launch {
            val wasPlaying = host.holdPlayback()
            _state.value = ProviderSwitchState.Working(providerId, 1, MaxTries)
            val route = withTimeoutOrNull(DeadlineMs) {
                var found: ForcedRoute? = null
                for (attempt in 1..MaxTries) {
                    _state.value = ProviderSwitchState.Working(providerId, attempt, MaxTries)
                    val outcome = runCatching { host.resolve(providerId, mediaId) }
                        .onFailure { Timber.tag(Tag).w(it, "$providerId try $attempt failed for $mediaId") }
                        .getOrDefault(ResolveOutcome.RetryableError)
                    when (outcome) {
                        is ResolveOutcome.Found -> {
                            found = outcome.route
                            break
                        }
                        ResolveOutcome.NotFound -> break
                        ResolveOutcome.RetryableError -> {
                            if (attempt < MaxTries) {
                                delay((attempt * 500L).coerceAtMost(2_000L))
                            }
                        }
                    }
                }
                found
            }
            // the song changed under the switch: nothing to move any more
            if (host.currentMediaId() != mediaId) {
                _state.value = ProviderSwitchState.Idle
                return@launch
            }
            if (route == null) {
                _state.value = ProviderSwitchState.Failed(providerId)
                if (wasPlaying) host.resumePlayback()
                if (notifyToast) host.notifySwitchStatus("Không tìm thấy bài này trên $label")
                return@launch
            }
            host.switchTo(mediaId, route, wasPlaying, fromStart = false)
            _state.value = ProviderSwitchState.Done(providerId)
            if (notifyToast) host.notifySwitchStatus("Đang phát từ $label")
        }
    }

    /** force-switches the playing song (including local files) to a specific manually-searched match and plays from the start */
    fun forceWithQuery(
        providerId: String,
        query: TrackQuery,
        videoId: String? = null,
        fromStart: Boolean = true,
    ) {
        val mediaId = host.currentMediaId() ?: return
        job?.cancel()
        job = scope().launch {
            val wasPlaying = host.holdPlayback()
            _state.value = ProviderSwitchState.Working(providerId, 1, SearchMaxTries)
            val route = withTimeoutOrNull(SearchDeadlineMs) {
                var found: ForcedRoute? = null
                for (attempt in 1..SearchMaxTries) {
                    _state.value = ProviderSwitchState.Working(providerId, attempt, SearchMaxTries)
                    found = runCatching { host.resolveWithQuery(providerId, mediaId, query, videoId) }
                        .onFailure { Timber.tag(Tag).w(it, "$providerId search pick try $attempt failed for $mediaId") }
                        .getOrNull()
                    if (found != null) break
                    delay((attempt * 350L).coerceAtMost(1_500L))
                }
                found
            }
            if (host.currentMediaId() != mediaId) {
                _state.value = ProviderSwitchState.Idle
                return@launch
            }
            if (route == null) {
                _state.value = ProviderSwitchState.Failed(providerId)
                if (wasPlaying) host.resumePlayback()
                return@launch
            }
            host.switchTo(mediaId, route, play = true, fromStart = fromStart)
            _state.value = ProviderSwitchState.Done(providerId)
        }
    }

    /** the sheet closed: a finished or failed switch has said what it had to */
    fun acknowledge() {
        if (_state.value !is ProviderSwitchState.Working) _state.value = ProviderSwitchState.Idle
    }

    companion object {
        private const val Tag = "ProviderSwitch"
        const val MaxTries = 3
        const val DeadlineMs = 18_000L
        const val SearchMaxTries = 5
        const val SearchDeadlineMs = 20_000L
    }
}
