package com.mochyy.mochymusic.module.soundcloud

import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.CatalogTrack
import com.mochyy.mochymusic.module.DiagnosticStep
import com.mochyy.mochymusic.module.HttpRequest
import com.mochyy.mochymusic.module.IntegrationArtist
import com.mochyy.mochymusic.module.IntegrationCapability
import com.mochyy.mochymusic.module.IntegrationCategory
import com.mochyy.mochymusic.module.IntegrationHistoryEntry
import com.mochyy.mochymusic.module.IntegrationPlaylist
import com.mochyy.mochymusic.module.IntegrationProfile
import com.mochyy.mochymusic.module.IntegrationSearchResult
import com.mochyy.mochymusic.module.IntegrationShelf
import com.mochyy.mochymusic.module.IntegrationTopStats
import com.mochyy.mochymusic.module.IntegrationTrack
import com.mochyy.mochymusic.module.MatchedTrack
import com.mochyy.mochymusic.module.MetadataModule
import com.mochyy.mochymusic.module.ModuleChoice
import com.mochyy.mochymusic.module.ModuleFeature
import com.mochyy.mochymusic.module.ModuleHost
import com.mochyy.mochymusic.module.ModuleInfo
import com.mochyy.mochymusic.module.NO_ACCOUNT_LABEL
import com.mochyy.mochymusic.module.ResolveResult
import com.mochyy.mochymusic.module.ResolvedLinkResult
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.module.ServiceIntegrationModule
import com.mochyy.mochymusic.module.SignInSpec
import com.mochyy.mochymusic.module.SourceModule
import com.mochyy.mochymusic.module.SourceStream
import com.mochyy.mochymusic.module.StreamFormat
import com.mochyy.mochymusic.module.StreamOption
import com.mochyy.mochymusic.module.TrackMatcher
import com.mochyy.mochymusic.module.TrackMetadata
import com.mochyy.mochymusic.module.TrackQuery
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Standalone SoundCloud .mochypck module:
 * - Audio streaming (MP3 Progressive 128 kbps & HLS Opus 48 kHz) via public client_id or optional OAuth
 * - Direct `SC_<id>` playback via `TrackQuery.videoId`
 * - Rich song metadata (album, release date, genres/tags, writers, label, description + plays/likes/reposts/comments, HD artwork)
 * - Full ServiceIntegrationModule: account sign-in, liked tracks & playlists sync, catalog search,
 *   multi-shelf Home Discover/Charts/Genres/Stream, recommendations, top stats, link resolving, and canonical track link matching
 */
class SoundCloudModule : SourceModule, MetadataModule, ServiceIntegrationModule {

    override val info = ModuleInfo(
        id = Id,
        name = "SoundCloud",
        version = "1.2.0",
        description = "Gói SoundCloud độc lập (.mochypck): phát nhạc MP3 / HLS Opus, Trang chủ đa kệ (Thịnh hành, Top 50, V-Pop/Remix, EDM, Hip-Hop, Discover, Stream), tìm kiếm, gợi ý và đồng bộ tài khoản.",
        author = "TrongTan2010",
    )

    override val adds: Set<ModuleFeature> = setOf(
        ModuleFeature.AudioSource,
        ModuleFeature.Metadata,
        ModuleFeature.Integration,
    )

    override val integrationCapabilities: Set<IntegrationCapability> = setOf(
        IntegrationCapability.Playback,
        IntegrationCapability.Search,
        IntegrationCapability.Playlists,
        IntegrationCapability.LikedSongs,
        IntegrationCapability.History,
        IntegrationCapability.Recommendations,
        IntegrationCapability.TopStats,
        IntegrationCapability.MadeForYou,
        IntegrationCapability.Radio,
        IntegrationCapability.LinkCopy,
        IntegrationCapability.LinkResolve,
    )

    override val signIn = SignInSpec(
        startUrl = "https://soundcloud.com/signin",
        origins = listOf(
            "https://soundcloud.com",
            "https://www.soundcloud.com",
            "https://m.soundcloud.com",
            "https://secure.soundcloud.com",
            "https://accounts.google.com",
            "https://appleid.apple.com",
        ),
        sessionOrigins = setOf(
            "https://soundcloud.com",
            "https://www.soundcloud.com",
            "https://m.soundcloud.com",
            "https://secure.soundcloud.com",
            "https://api-v2.soundcloud.com",
            "https://api-mobi.soundcloud.com",
            "https://api-auth.soundcloud.com",
            "https://api.soundcloud.com",
        ),
        desktopSite = false,
        title = "Đăng nhập SoundCloud",
        subtitle = "Đăng nhập để đồng bộ bài hát đã thích, danh sách phát và nghe nhạc từ tài khoản SoundCloud của bạn.",
    )

    private lateinit var host: ModuleHost
    private val json = Json { ignoreUnknownKeys = true }
    private val matches = ConcurrentHashMap<String, ScTrack>()
    private val directTracks = ConcurrentHashMap<String, ScTrack>()
    private val misses = ConcurrentHashMap<String, Long>()
    private val metadataCache = ConcurrentHashMap<String, TrackMetadata>()
    private val metadataMisses = ConcurrentHashMap<String, Long>()
    private val trackPermalinks = ConcurrentHashMap<String, String>()
    private val cachedPlaylistTrackIds = ConcurrentHashMap<String, List<String>>()
    private val clientIdLock = Any()

    override fun attach(host: ModuleHost) {
        this.host = host
    }

    override val choices = listOf(
        ModuleChoice(
            id = ChoiceQuality,
            label = "Chất lượng SoundCloud",
            options = listOf(
                StreamOption(OptionAuto, "Tự động (Tốt nhất)", "Ưu tiên MP3 Progressive (tua nhanh, tải offline được), tự chuyển HLS Opus khi cần"),
                StreamOption(OptionOpus, "HLS Opus (Chất lượng cao)", "Âm thanh Opus 48 kHz sắc nét, tiết kiệm băng thông"),
                StreamOption(OptionMp3, "MP3 Progressive", "Luồng MP3 nguyên tệp 44.1 kHz"),
            ),
        ),
    )

    // ---- Account & Sign-In ---------------------------------------------------------------------

    override fun onSignInHeader(name: String, value: String, url: String): Boolean {
        val (token, scheme) = extractCandidateToken(name, value) ?: return false
        val verified = verifyCandidateToken(token, scheme)
        if (verified != null) {
            host.storage.set(KeyOAuthToken, token)
            host.storage.set(KeyAuthScheme, verified.scheme)
            host.storage.set(KeyUserId, verified.id)
            host.storage.set(KeyUsername, verified.username)
            host.storage.set(KeyAvatarUrl, verified.avatarUrl)
            host.storage.set(KeyProfileUrl, verified.profileUrl)
            host.storage.set("unreachable", null)
            return true
        }
        // Fallback when client_id scraping momentarily fails during WebView capture
        if (!name.equals("cookie", ignoreCase = true)) {
            host.storage.set(KeyOAuthToken, token)
            if (!scheme.isNullOrBlank()) host.storage.set(KeyAuthScheme, scheme)
            host.storage.set("unreachable", null)
            return true
        }
        return false
    }

    override fun accountState(): AccountState {
        val token = oauthToken()
        if (!token.isNullOrBlank()) {
            val username = host.storage.get(KeyUsername)?.takeIf { it.isNotBlank() }
            return AccountState.SignedIn(if (username != null) "@$username" else "Đã đăng nhập SoundCloud")
        }
        val reason = host.storage.get("unreachable") ?: return AccountState.SignedIn(NO_ACCOUNT_LABEL)
        val markedAt = host.storage.get("unreachable_at")?.toLongOrNull() ?: 0L
        return if (System.currentTimeMillis() - markedAt < UnreachableRetryMs) {
            AccountState.Expired(reason)
        } else {
            AccountState.SignedIn(NO_ACCOUNT_LABEL)
        }
    }

    override suspend fun verifyAccount(): AccountState {
        val clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true)
        if (clientId == null) {
            val reason = "Không lấy được khóa kết nối SoundCloud"
            markUnreachable(reason)
            return AccountState.Expired(reason)
        }
        host.storage.set("unreachable", null)
        if (!oauthToken().isNullOrBlank()) {
            val me = fetchMe(clientId)
            if (me != null) return AccountState.SignedIn("@${me.username}")
            return AccountState.Expired("Phiên SoundCloud đã hết hạn, vui lòng đăng nhập lại")
        }
        return AccountState.SignedIn("$NO_ACCOUNT_LABEL · SoundCloud sẵn sàng")
    }

    override fun signOut() {
        host.storage.set(KeyOAuthToken, null)
        host.storage.set(KeyAuthScheme, null)
        host.storage.set(KeyUserId, null)
        host.storage.set(KeyUsername, null)
        host.storage.set(KeyAvatarUrl, null)
        host.storage.set(KeyProfileUrl, null)
        host.storage.set("client_id", null)
        host.storage.set("client_id_at", null)
        trimMemory()
    }

    override fun trimMemory() {
        matches.clear()
        directTracks.clear()
        misses.clear()
        metadataCache.clear()
        metadataMisses.clear()
        cachedPlaylistTrackIds.clear()
    }

    // ---- SourceModule --------------------------------------------------------------------------

    override suspend fun resolve(track: TrackQuery, picks: Map<String, String>): ResolveResult =
        diagnose(track, picks) {}

    override suspend fun diagnose(
        track: TrackQuery,
        picks: Map<String, String>,
        report: (DiagnosticStep) -> Unit,
    ): ResolveResult {
        val directId = track.videoId?.let { id ->
            when {
                id.startsWith("SC_") -> id.removePrefix("SC_")
                id.startsWith("svc:soundcloud:") -> id.removePrefix("svc:soundcloud:")
                else -> null
            }
        }?.takeIf { it.isNotBlank() }
        if (directId != null) {
            return resolveDirectTrackId(directId, picks, report)
        }

        val key = trackKey(track)
        val missedAt = misses[key]
        if (missedAt != null && System.currentTimeMillis() - missedAt < MissMemoryMs) {
            report(DiagnosticStep("Tìm bài hát", false, "Không có trên SoundCloud"))
            return ResolveResult.NotFound("Not on SoundCloud")
        }

        report(DiagnosticStep("Kết nối SoundCloud", null, "Đang lấy khóa truy cập…"))
        var clientId = obtainClientId(forceRefresh = false)
        if (clientId == null) {
            report(DiagnosticStep("Kết nối SoundCloud", false, "SoundCloud không phản hồi"))
            markUnreachable("SoundCloud không phản hồi")
            return ResolveResult.Unavailable("SoundCloud client_id unavailable")
        }
        report(DiagnosticStep("Kết nối SoundCloud", true, "Sẵn sàng"))

        report(DiagnosticStep("Tìm bài hát", null, "Đang tìm trên SoundCloud…"))
        val scTrack = matches[key] ?: run {
            val query = "${TrackMatcher.core(track.title)} ${track.artists.firstOrNull().orEmpty()}".trim()
            var response = runCatching {
                host.http(HttpRequest(withAuthQuery(searchUrl(query, clientId!!, 12), includeAuth = true), headers = apiHeaders(includeAuth = true)))
            }.getOrNull()

            if (response != null && (response.code == 401 || response.code == 403)) {
                clientId = obtainClientId(forceRefresh = true)
                if (clientId != null) {
                    response = runCatching {
                        host.http(HttpRequest(searchUrl(query, clientId!!, 12), headers = apiHeaders(includeAuth = false)))
                    }.getOrNull()
                }
            }

            if (response == null) {
                report(DiagnosticStep("Tìm bài hát", false, "SoundCloud không phản hồi"))
                markUnreachable("SoundCloud không phản hồi")
                return ResolveResult.Unavailable("SoundCloud unreachable")
            }
            if (!response.ok) {
                report(DiagnosticStep("Tìm bài hát", false, "SoundCloud lỗi HTTP ${response.code}"))
                return ResolveResult.Unavailable("SoundCloud HTTP ${response.code}")
            }

            host.storage.set("unreachable", null)
            val candidates = parseSearchTracks(response.text)
            val best = TrackMatcher.ranked(track, candidates.map { it.catalog }).firstOrNull()
                ?.let { scored -> candidates.firstOrNull { it.catalog === scored.track } }
                ?: candidates.firstOrNull { looseTitleMatch(track.title, it.catalog.title) }

            if (best == null) {
                rememberMiss(misses, key)
                report(DiagnosticStep("Tìm bài hát", false, "Không có bản đầy đủ cho “${track.title}”"))
                return ResolveResult.NotFound("No matching full track on SoundCloud")
            }
            rememberMatch(key, best)
            best
        }
        report(DiagnosticStep("Tìm bài hát", true, "${scTrack.catalog.title} · ${scTrack.catalog.artist}"))

        report(DiagnosticStep("Lấy luồng phát", null, "Đang mở luồng SoundCloud…"))
        val pick = picks[ChoiceQuality] ?: OptionAuto
        val ordered = orderTranscodings(scTrack.transcodings, pick)
        for (transcoding in ordered) {
            val resolvedUrl = resolveTranscodingUrl(transcoding.url, clientId, scTrack.trackAuthorization)
                ?: continue
            val stream = buildSourceStream(
                scTrack = scTrack,
                transcoding = transcoding,
                resolvedUrl = resolvedUrl,
                confidence = TrackMatcher.score(track, scTrack.catalog).coerceAtLeast(0.7f),
            )
            report(DiagnosticStep("Lấy luồng phát", true, stream.qualityLabel))
            return ResolveResult.Found(stream)
        }

        matches.remove(key)
        report(DiagnosticStep("Lấy luồng phát", false, "Không mở được luồng phát"))
        return ResolveResult.Unavailable("Could not resolve SoundCloud stream URL")
    }

    private fun resolveDirectTrackId(
        scTrackId: String,
        picks: Map<String, String>,
        report: (DiagnosticStep) -> Unit,
    ): ResolveResult {
        report(DiagnosticStep("Kết nối SoundCloud", null, "Đang lấy khóa truy cập…"))
        var clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true)
        if (clientId == null) {
            report(DiagnosticStep("Kết nối SoundCloud", false, "SoundCloud không phản hồi"))
            return ResolveResult.Unavailable("SoundCloud client_id unavailable")
        }
        report(DiagnosticStep("Kết nối SoundCloud", true, "Sẵn sàng"))

        report(DiagnosticStep("Tìm bài hát", null, "Đang tải bài #$scTrackId…"))
        val scTrack = directTracks[scTrackId] ?: run {
            val url = withAuthQuery("$ApiBase/tracks/${enc(scTrackId)}?client_id=${enc(clientId)}", includeAuth = true)
            var resp = runCatching { host.http(HttpRequest(url, headers = apiHeaders(includeAuth = true))) }.getOrNull()
            if (resp != null && (resp.code == 401 || resp.code == 403)) {
                clientId = obtainClientId(forceRefresh = true)
                    ?: return ResolveResult.Unavailable("SoundCloud client_id unavailable")
                val retryUrl = "$ApiBase/tracks/${enc(scTrackId)}?client_id=${enc(clientId)}"
                resp = runCatching { host.http(HttpRequest(retryUrl, headers = apiHeaders(includeAuth = false))) }.getOrNull()
            }
            if (resp == null || !resp.ok) {
                report(DiagnosticStep("Tìm bài hát", false, "Không tìm thấy bài SoundCloud #$scTrackId"))
                return ResolveResult.NotFound("SoundCloud track $scTrackId unavailable")
            }
            val obj = runCatching { json.parseToJsonElement(resp.text) as? JsonObject }.getOrNull()
                ?: return ResolveResult.NotFound("Invalid SoundCloud track response")
            parseTrackObject(obj, allowShortTracks = true)?.also { rememberDirectTrack(it) }
                ?: return ResolveResult.NotFound("SoundCloud track $scTrackId not streamable")
        }
        report(DiagnosticStep("Tìm bài hát", true, "${scTrack.catalog.title} · ${scTrack.catalog.artist}"))

        report(DiagnosticStep("Lấy luồng phát", null, "Đang mở luồng SoundCloud…"))
        val pick = picks[ChoiceQuality] ?: OptionAuto
        for (transcoding in orderTranscodings(scTrack.transcodings, pick)) {
            val resolvedUrl = resolveTranscodingUrl(transcoding.url, clientId, scTrack.trackAuthorization) ?: continue
            val stream = buildSourceStream(scTrack, transcoding, resolvedUrl, confidence = 1.0f)
            report(DiagnosticStep("Lấy luồng phát", true, stream.qualityLabel))
            return ResolveResult.Found(stream)
        }
        directTracks.remove(scTrackId)
        report(DiagnosticStep("Lấy luồng phát", false, "Không mở được luồng phát"))
        return ResolveResult.Unavailable("Could not resolve SoundCloud stream URL")
    }

    // ---- MetadataModule ------------------------------------------------------------------------

    override suspend fun metadata(track: TrackQuery): TrackMetadata? {
        val directId = track.videoId?.takeIf { it.startsWith("SC_") }?.removePrefix("SC_")?.takeIf { it.isNotBlank() }
        val key = if (directId != null) "id:$directId" else trackKey(track)
        metadataCache[key]?.let { return it }
        if (directId != null) {
            directTracks[directId]?.metadata?.let { return it }
        } else {
            matches[key]?.metadata?.let { return it }
        }
        val missedAt = metadataMisses[key]
        if (missedAt != null && System.currentTimeMillis() - missedAt < MissMemoryMs) return null

        var clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true) ?: return null

        val foundTrack: ScTrack? = if (directId != null) {
            val url = withAuthQuery("$ApiBase/tracks/${enc(directId)}?client_id=${enc(clientId)}", includeAuth = true)
            var resp = runCatching { host.http(HttpRequest(url, headers = apiHeaders(includeAuth = true))) }.getOrNull()
            if (resp != null && (resp.code == 401 || resp.code == 403)) {
                clientId = obtainClientId(forceRefresh = true) ?: return null
                resp = runCatching {
                    host.http(HttpRequest("$ApiBase/tracks/${enc(directId)}?client_id=${enc(clientId)}", headers = apiHeaders(includeAuth = false)))
                }.getOrNull()
            }
            resp?.takeIf { it.ok }
                ?.let { runCatching { json.parseToJsonElement(it.text) as? JsonObject }.getOrNull() }
                ?.let { parseTrackObject(it, allowShortTracks = true) }
        } else {
            val query = "${TrackMatcher.core(track.title)} ${track.artists.firstOrNull().orEmpty()}".trim()
            if (query.isEmpty()) return null
            var resp = runCatching {
                host.http(HttpRequest(withAuthQuery(searchUrl(query, clientId, 8), includeAuth = true), headers = apiHeaders(includeAuth = true)))
            }.getOrNull()
            if (resp != null && (resp.code == 401 || resp.code == 403)) {
                clientId = obtainClientId(forceRefresh = true) ?: return null
                resp = runCatching {
                    host.http(HttpRequest(searchUrl(query, clientId, 8), headers = apiHeaders(includeAuth = false)))
                }.getOrNull()
            }
            val candidates = resp?.takeIf { it.ok }?.let { parseSearchTracks(it.text) }.orEmpty()
            TrackMatcher.ranked(track, candidates.map { it.catalog }).firstOrNull()
                ?.let { scored -> candidates.firstOrNull { it.catalog === scored.track } }
                ?: candidates.firstOrNull { looseTitleMatch(track.title, it.catalog.title) }
        }

        val meta = foundTrack?.metadata
        if (meta != null) {
            if (metadataCache.size >= MaxCacheEntries) metadataCache.clear()
            metadataCache[key] = meta
            foundTrack.permalinkUrl?.let { rememberPermalink(foundTrack.catalog.id, it) }
        } else {
            rememberMiss(metadataMisses, key)
        }
        return meta
    }

    // ---- ServiceIntegrationModule --------------------------------------------------------------

    override fun profile(): IntegrationProfile? {
        if (oauthToken().isNullOrBlank()) return null
        val username = host.storage.get(KeyUsername)?.takeIf { it.isNotBlank() } ?: "SoundCloud"
        return IntegrationProfile(
            displayName = username,
            handle = "@$username",
            avatarUrl = host.storage.get(KeyAvatarUrl)?.takeIf { it.isNotBlank() },
            planLabel = "SoundCloud",
            profileUrl = host.storage.get(KeyProfileUrl)?.takeIf { it.isNotBlank() },
        )
    }

    override suspend fun playlists(limit: Int): List<IntegrationPlaylist> {
        if (oauthToken().isNullOrBlank()) return emptyList()
        val clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true) ?: return emptyList()
        val userId = host.storage.get(KeyUserId)?.takeIf { it.isNotBlank() }
            ?: fetchMe(clientId)?.id
            ?: return emptyList()

        val result = ArrayList<IntegrationPlaylist>()
        result += IntegrationPlaylist(
            id = LikedPlaylistId,
            name = "Bài hát đã thích SoundCloud",
            description = "Toàn bộ bài hát bạn đã thả tim trên SoundCloud",
            ownerName = host.storage.get(KeyUsername),
            isLiked = true,
        )

        val primaryUrl = "$ApiBase/users/${enc(userId)}/playlists/liked_and_owned?client_id=${enc(clientId)}&limit=${limit.coerceAtMost(50)}&linked_partitioning=1"
        val fallbackUrl = "$ApiBase/users/${enc(userId)}/playlists?client_id=${enc(clientId)}&limit=${limit.coerceAtMost(50)}&linked_partitioning=1"
        var resp = runCatching {
            host.http(HttpRequest(withAuthQuery(primaryUrl, includeAuth = true), headers = apiHeaders(includeAuth = true)))
        }.getOrNull()
        if (resp == null || !resp.ok) {
            resp = runCatching {
                host.http(HttpRequest(withAuthQuery(fallbackUrl, includeAuth = true), headers = apiHeaders(includeAuth = true)))
            }.getOrNull()
        }
        if (resp == null || !resp.ok) return result

        val root = runCatching { json.parseToJsonElement(resp.text) as? JsonObject }.getOrNull() ?: return result
        val collection = root["collection"] as? JsonArray ?: return result
        for (elem in collection) {
            if (result.size >= limit + 1) break
            val wrapper = elem as? JsonObject ?: continue
            val plObj = (wrapper["playlist"] as? JsonObject) ?: wrapper
            val plId = plObj.str("id")?.takeIf { it.isNotBlank() } ?: continue
            val title = plObj.str("title")?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val plUser = plObj["user"] as? JsonObject
            val entries = (plObj["tracks"] as? JsonArray).orEmpty()
            val trackIds = entries.mapNotNull { tElem ->
                val tObj = tElem as? JsonObject ?: return@mapNotNull null
                val tid = tObj.str("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                if (tObj["title"] != null && tObj["media"] is JsonObject) {
                    parseTrackObject(tObj, allowShortTracks = true)?.let(::rememberDirectTrack)
                }
                tid
            }
            if (trackIds.isNotEmpty()) {
                cachedPlaylistTrackIds[plId] = trackIds
            }
            val artwork = upgradeArtwork(plObj.str("artwork_url"))
                ?: trackIds.firstNotNullOfOrNull { directTracks[it]?.artworkUrl }
            result += IntegrationPlaylist(
                id = plId,
                name = title,
                description = plObj.str("description")?.trim()?.takeIf { it.isNotEmpty() },
                trackCount = (plObj["track_count"] as? JsonPrimitive)?.longOrNull?.toInt() ?: trackIds.size,
                ownerName = plUser?.str("username")?.takeIf { it.isNotBlank() },
                ownerUrl = plUser?.str("permalink_url")?.takeIf { it.startsWith("http") },
                artworkUrl = artwork,
                shareUrl = plObj.str("permalink_url")?.takeIf { it.startsWith("http") },
            )
        }
        return result
    }

    override suspend fun playlistTracks(playlist: IntegrationPlaylist): List<IntegrationTrack> {
        val clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true) ?: return emptyList()
        if (playlist.isLiked || playlist.id == LikedPlaylistId) {
            return fetchAllLikedIntegrationTracks(clientId, maxTracks = 300)
        }

        var ids = cachedPlaylistTrackIds[playlist.id].orEmpty()
        if (ids.isEmpty()) {
            val plUrl = withAuthQuery("$ApiBase/playlists/${enc(playlist.id)}?client_id=${enc(clientId)}", includeAuth = true)
            val resp = runCatching { host.http(HttpRequest(plUrl, headers = apiHeaders(includeAuth = true))) }.getOrNull()
            val plObj = resp?.takeIf { it.ok }
                ?.let { runCatching { json.parseToJsonElement(it.text) as? JsonObject }.getOrNull() }
            val entries = (plObj?.get("tracks") as? JsonArray).orEmpty()
            ids = entries.mapNotNull { elem ->
                val tObj = elem as? JsonObject ?: return@mapNotNull null
                val tid = tObj.str("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                if (tObj["title"] != null && tObj["media"] is JsonObject) {
                    parseTrackObject(tObj, allowShortTracks = true)?.let(::rememberDirectTrack)
                }
                tid
            }
        }
        if (ids.isEmpty()) return emptyList()

        val missing = ids.filter { directTracks[it] == null }
        if (missing.isNotEmpty()) {
            hydrateTracks(missing, clientId)
        }
        return ids.distinct().mapNotNull { directTracks[it]?.toIntegrationTrack() }
    }

    override suspend fun search(query: String, limit: Int): IntegrationSearchResult {
        val q = query.trim()
        if (q.isEmpty()) return IntegrationSearchResult()
        var clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true)
            ?: return IntegrationSearchResult()

        var resp = runCatching {
            host.http(HttpRequest(withAuthQuery(searchUrl(q, clientId, limit), includeAuth = true), headers = apiHeaders(includeAuth = true)))
        }.getOrNull()
        if (resp != null && (resp.code == 401 || resp.code == 403)) {
            clientId = obtainClientId(forceRefresh = true) ?: return IntegrationSearchResult()
            resp = runCatching {
                host.http(HttpRequest(searchUrl(q, clientId, limit), headers = apiHeaders(includeAuth = false)))
            }.getOrNull()
        }
        val tracks = resp?.takeIf { it.ok }?.let { parseSearchTracks(it.text) }.orEmpty()
        tracks.forEach(::rememberDirectTrack)

        val usersUrl = "$ApiBase/search/users?q=${enc(q)}&client_id=${enc(clientId)}&limit=${limit.coerceAtMost(10)}&linked_partitioning=1"
        val usersResp = runCatching { host.http(HttpRequest(usersUrl, headers = apiHeaders(includeAuth = false))) }.getOrNull()
        val artists = usersResp?.takeIf { it.ok }?.let { parseArtists(it.text) }.orEmpty()

        return IntegrationSearchResult(
            tracks = tracks.map { it.toIntegrationTrack() },
            artists = artists,
        )
    }

    override suspend fun personalizedShelves(): List<IntegrationShelf> {
        val clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true) ?: return emptyList()
        val signedIn = !oauthToken().isNullOrBlank()

        val executor = Executors.newFixedThreadPool(4)
        try {
            val tasks = buildList<Callable<List<IntegrationShelf>>> {
                if (signedIn) {
                    add(Callable {
                        val stream = fetchStreamTracks(clientId, limit = 20)
                        if (stream.size >= 4) {
                            listOf(
                                IntegrationShelf(
                                    id = "sc_stream",
                                    title = "Dòng thời gian SoundCloud",
                                    subtitle = "Bài mới từ nghệ sĩ bạn đang theo dõi",
                                    kind = "tracks",
                                    tracks = stream.map { it.toIntegrationTrack() },
                                ),
                            )
                        } else emptyList()
                    })
                    add(Callable {
                        val likes = fetchAllLikedIntegrationTracks(clientId, maxTracks = 24)
                        if (likes.size >= 4) {
                            listOf(
                                IntegrationShelf(
                                    id = "sc_likes",
                                    title = "Bài hát đã thích",
                                    subtitle = "Từ tài khoản SoundCloud của bạn",
                                    kind = "tracks",
                                    tracks = likes,
                                ),
                            )
                        } else emptyList()
                    })
                }
                add(Callable { fetchMixedSelectionShelves(clientId, maxShelves = 3, limitPerShelf = 16) })
                add(Callable {
                    val trending = fetchChartTracks(clientId, kind = "trending", genreSlug = "all-music", limit = 18)
                    if (trending.size >= 4) {
                        listOf(
                            IntegrationShelf(
                                id = "sc_trending",
                                title = "Mới & Thịnh hành",
                                subtitle = "Bảng xếp hạng SoundCloud",
                                kind = "tracks",
                                tracks = trending.map { it.toIntegrationTrack() },
                            ),
                        )
                    } else emptyList()
                })
                add(Callable {
                    val top50 = fetchChartTracks(clientId, kind = "top", genreSlug = "all-music", limit = 18)
                    if (top50.size >= 4) {
                        listOf(
                            IntegrationShelf(
                                id = "sc_top50",
                                title = "Top 50 Bảng xếp hạng",
                                subtitle = "Nghe nhiều nhất trên SoundCloud",
                                kind = "tracks",
                                tracks = top50.map { it.toIntegrationTrack() },
                            ),
                        )
                    } else emptyList()
                })
                add(Callable {
                    val vpop = fetchRecentSearchTracks(clientId, query = "vpop remix", limit = 18)
                    if (vpop.size >= 4) {
                        listOf(
                            IntegrationShelf(
                                id = "sc_vpop_remix",
                                title = "V-Pop & Remix Việt",
                                subtitle = "Nhạc Việt mới nổi trên SoundCloud",
                                kind = "tracks",
                                tracks = vpop.map { it.toIntegrationTrack() },
                            ),
                        )
                    } else emptyList()
                })
                add(Callable {
                    val hiphop = fetchChartTracks(clientId, kind = "top", genreSlug = "hiphoprap", limit = 16)
                    if (hiphop.size >= 4) {
                        listOf(
                            IntegrationShelf(
                                id = "sc_hiphop",
                                title = "Hip-Hop & Rap",
                                subtitle = "Top Rap & Hip-Hop trên SoundCloud",
                                kind = "tracks",
                                tracks = hiphop.map { it.toIntegrationTrack() },
                            ),
                        )
                    } else emptyList()
                })
                add(Callable {
                    val edm = fetchChartTracks(clientId, kind = "top", genreSlug = "electronic", limit = 16)
                    if (edm.size >= 4) {
                        listOf(
                            IntegrationShelf(
                                id = "sc_electronic",
                                title = "Electronic & EDM",
                                subtitle = "House, Techno & Remix sôi động",
                                kind = "tracks",
                                tracks = edm.map { it.toIntegrationTrack() },
                            ),
                        )
                    } else emptyList()
                })
                add(Callable {
                    val pop = fetchChartTracks(clientId, kind = "top", genreSlug = "pop", limit = 16)
                    if (pop.size >= 4) {
                        listOf(
                            IntegrationShelf(
                                id = "sc_pop",
                                title = "Pop Quốc tế",
                                subtitle = "Ca khúc Pop thịnh hành",
                                kind = "tracks",
                                tracks = pop.map { it.toIntegrationTrack() },
                            ),
                        )
                    } else emptyList()
                })
                add(Callable {
                    val rnb = fetchChartTracks(clientId, kind = "top", genreSlug = "rbsoul", limit = 16)
                    if (rnb.size >= 4) {
                        listOf(
                            IntegrationShelf(
                                id = "sc_rbsoul",
                                title = "R&B, Soul & Chill",
                                subtitle = "Nhẹ nhàng thư giãn",
                                kind = "tracks",
                                tracks = rnb.map { it.toIntegrationTrack() },
                            ),
                        )
                    } else emptyList()
                })
                add(Callable {
                    val indie = fetchChartTracks(clientId, kind = "trending", genreSlug = "indie", limit = 16)
                    if (indie.size >= 4) {
                        listOf(
                            IntegrationShelf(
                                id = "sc_indie",
                                title = "Indie & Acoustic",
                                subtitle = "Khám phá nghệ sĩ độc lập",
                                kind = "tracks",
                                tracks = indie.map { it.toIntegrationTrack() },
                            ),
                        )
                    } else emptyList()
                })
            }

            val futures = runCatching { executor.invokeAll(tasks) }.getOrDefault(emptyList())
            val result = ArrayList<IntegrationShelf>()
            val seenIds = HashSet<String>()
            for (f in futures) {
                val list = runCatching { f.get() }.getOrDefault(emptyList())
                for (shelf in list) {
                    if (seenIds.add(shelf.id) && shelf.tracks.isNotEmpty()) {
                        result += shelf
                    }
                }
            }
            return result
        } finally {
            executor.shutdownNow()
        }
    }

    override suspend fun recommendations(
        seedTracks: List<String>,
        seedArtists: List<String>,
        limit: Int,
    ): List<IntegrationTrack> {
        val clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true) ?: return emptyList()
        val collected = LinkedHashMap<String, IntegrationTrack>()

        for (rawTrackId in seedTracks.take(2)) {
            val cleanId = rawTrackId.removePrefix("SC_").removePrefix("svc:soundcloud:").trim()
            if (cleanId.isEmpty() || !cleanId.all { it.isDigit() }) continue
            val related = fetchRelatedTracks(clientId, cleanId, limit = limit.coerceIn(10, 20))
            related.forEach { sc ->
                collected.putIfAbsent(sc.catalog.id, sc.toIntegrationTrack())
            }
            if (collected.size >= limit) break
        }

        if (collected.size < limit) {
            for (rawArtistId in seedArtists.take(2)) {
                val cleanArtistId = rawArtistId.trim()
                if (cleanArtistId.isEmpty() || !cleanArtistId.all { it.isDigit() }) continue
                val artistTracks = fetchArtistTopTracks(clientId, cleanArtistId, limit = limit.coerceIn(10, 18))
                artistTracks.forEach { sc ->
                    collected.putIfAbsent(sc.catalog.id, sc.toIntegrationTrack())
                }
                if (collected.size >= limit) break
            }
        }

        if (collected.size < 4) {
            fetchChartTracks(clientId, kind = "trending", genreSlug = "all-music", limit = limit.coerceIn(12, 20)).forEach { sc ->
                collected.putIfAbsent(sc.catalog.id, sc.toIntegrationTrack())
            }
        }

        return collected.values.take(limit)
    }

    override suspend fun listeningHistory(limit: Int): List<IntegrationHistoryEntry> {
        if (oauthToken().isNullOrBlank()) return emptyList()
        val clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true) ?: return emptyList()
        val url = withAuthQuery(
            "$ApiBase/me/play-history/tracks?client_id=${enc(clientId)}&limit=${limit.coerceIn(10, 50)}",
            includeAuth = true,
        )
        val resp = runCatching { host.http(HttpRequest(url, headers = apiHeaders(includeAuth = true))) }.getOrNull()
        val historyTracks = resp?.takeIf { it.ok }?.let { parseNestedTracks(it.text) }.orEmpty()
        if (historyTracks.isNotEmpty()) {
            historyTracks.forEach(::rememberDirectTrack)
            return historyTracks.take(limit).map { sc ->
                IntegrationHistoryEntry(track = sc.toIntegrationTrack(), contextName = "SoundCloud")
            }
        }
        val stream = fetchStreamTracks(clientId, limit = limit.coerceIn(10, 25))
        return stream.take(limit).map { sc ->
            IntegrationHistoryEntry(track = sc.toIntegrationTrack(), contextName = "SoundCloud Stream")
        }
    }

    override suspend fun topStats(timeRange: String, limit: Int): IntegrationTopStats {
        val clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true)
            ?: return IntegrationTopStats(timeRange)
        val signedIn = !oauthToken().isNullOrBlank()
        val maxItems = limit.coerceIn(8, 25)

        val topTracks: List<IntegrationTrack>
        val topArtists: List<IntegrationArtist>

        if (signedIn) {
            val likes = fetchAllLikedIntegrationTracks(clientId, maxTracks = maxItems)
            val followings = fetchFollowings(clientId, limit = 12)
            topTracks = if (likes.size >= 4) {
                likes.take(maxItems)
            } else {
                fetchChartTracks(clientId, kind = "top", genreSlug = "all-music", limit = maxItems).map { it.toIntegrationTrack() }
            }
            topArtists = followings.ifEmpty {
                extractArtistsFromTracks(fetchChartTracks(clientId, kind = "top", genreSlug = "all-music", limit = 20))
            }.take(8)
        } else {
            val kind = if (timeRange == "long_term") "top" else "trending"
            val chart = fetchChartTracks(clientId, kind = kind, genreSlug = "all-music", limit = maxItems)
            topTracks = chart.map { it.toIntegrationTrack() }
            topArtists = extractArtistsFromTracks(chart).take(8)
        }

        return IntegrationTopStats(
            timeRange = timeRange,
            topTracks = topTracks,
            topArtists = topArtists,
        )
    }

    private fun fetchChartTracks(
        clientId: String,
        kind: String,
        genreSlug: String,
        limit: Int,
    ): List<ScTrack> {
        val baseUrl = "$ApiBase/charts?kind=$kind&genre=soundcloud%3Agenres%3A${enc(genreSlug)}&high_tier_only=false&limit=$limit&client_id=${enc(clientId)}"
        var resp = runCatching {
            host.http(HttpRequest(withAuthQuery(baseUrl, includeAuth = true), headers = apiHeaders(includeAuth = true)))
        }.getOrNull()
        if (resp != null && (resp.code == 401 || resp.code == 403)) {
            val freshId = obtainClientId(forceRefresh = true) ?: return emptyList()
            val retryUrl = "$ApiBase/charts?kind=$kind&genre=soundcloud%3Agenres%3A${enc(genreSlug)}&high_tier_only=false&limit=$limit&client_id=${enc(freshId)}"
            resp = runCatching { host.http(HttpRequest(retryUrl, headers = apiHeaders(includeAuth = false))) }.getOrNull()
        }
        val tracks = resp?.takeIf { it.ok }?.let { parseNestedTracks(it.text) }.orEmpty()
        if (tracks.size >= 4) {
            tracks.forEach(::rememberDirectTrack)
            return tracks
        }
        // Fallback when regional /charts endpoint returns empty or is geo-restricted
        val fallbackQuery = when {
            genreSlug == "all-music" && kind == "trending" -> "new remix 2026"
            genreSlug == "all-music" -> "top hits"
            genreSlug == "hiphoprap" -> "hip hop rap"
            genreSlug == "electronic" -> "electronic edm house"
            genreSlug == "pop" -> "pop hits"
            genreSlug == "rbsoul" -> "r&b soul chill"
            genreSlug == "indie" -> "indie acoustic lofi"
            else -> genreSlug
        }
        return fetchRecentSearchTracks(clientId, fallbackQuery, limit)
    }

    private fun fetchRecentSearchTracks(clientId: String, query: String, limit: Int): List<ScTrack> {
        val url = "$ApiBase/search/tracks?q=${enc(query)}&filter.created_at=last_month&client_id=${enc(clientId)}&limit=$limit&linked_partitioning=1"
        val resp = runCatching { host.http(HttpRequest(url, headers = apiHeaders(includeAuth = false))) }.getOrNull()
        val tracks = resp?.takeIf { it.ok }?.let { parseSearchTracks(it.text) }.orEmpty()
        tracks.forEach(::rememberDirectTrack)
        return tracks
    }

    private fun fetchStreamTracks(clientId: String, limit: Int): List<ScTrack> {
        if (oauthToken().isNullOrBlank()) return emptyList()
        val url = withAuthQuery(
            "$ApiBase/stream?client_id=${enc(clientId)}&limit=${(limit + 8).coerceAtMost(35)}&linked_partitioning=1",
            includeAuth = true,
        )
        val resp = runCatching { host.http(HttpRequest(url, headers = apiHeaders(includeAuth = true))) }.getOrNull()
            ?: return emptyList()
        if (!resp.ok) return emptyList()
        val tracks = parseNestedTracks(resp.text).distinctBy { it.catalog.id }.take(limit)
        tracks.forEach(::rememberDirectTrack)
        return tracks
    }

    private fun fetchMixedSelectionShelves(
        clientId: String,
        maxShelves: Int,
        limitPerShelf: Int,
    ): List<IntegrationShelf> {
        val url = withAuthQuery(
            "$ApiBase/mixed-selections?variant_ids=&client_id=${enc(clientId)}&limit=10",
            includeAuth = true,
        )
        var resp = runCatching { host.http(HttpRequest(url, headers = apiHeaders(includeAuth = true))) }.getOrNull()
        if (resp != null && (resp.code == 401 || resp.code == 403)) {
            val freshId = obtainClientId(forceRefresh = true) ?: return emptyList()
            val retryUrl = "$ApiBase/mixed-selections?variant_ids=&client_id=${enc(freshId)}&limit=10"
            resp = runCatching { host.http(HttpRequest(retryUrl, headers = apiHeaders(includeAuth = false))) }.getOrNull()
        }
        if (resp == null || !resp.ok) return emptyList()
        val root = runCatching { json.parseToJsonElement(resp.text) as? JsonObject }.getOrNull() ?: return emptyList()
        val selections = root["collection"] as? JsonArray ?: return emptyList()

        val shelves = ArrayList<IntegrationShelf>()
        val seenTrackIds = HashSet<String>()
        for ((selIdx, selElem) in selections.withIndex()) {
            if (shelves.size >= maxShelves) break
            val selObj = selElem as? JsonObject ?: continue
            val title = selObj.str("title")?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val subtitle = selObj.str("description")?.trim()?.takeIf { it.isNotEmpty() } ?: "Khám phá SoundCloud"
            val selId = selObj.str("id")?.takeIf { it.isNotBlank() } ?: "sel_$selIdx"
            val itemsObj = selObj["items"] as? JsonObject ?: continue
            val itemsCol = itemsObj["collection"] as? JsonArray ?: continue

            val orderedIds = ArrayList<String>()
            val missingIds = ArrayList<String>()

            for (itemElem in itemsCol) {
                if (orderedIds.size >= limitPerShelf) break
                val itemObj = itemElem as? JsonObject ?: continue
                if (itemObj.str("kind") == "track") {
                    parseTrackObject(itemObj)?.let { parsed ->
                        if (seenTrackIds.add(parsed.catalog.id)) {
                            rememberDirectTrack(parsed)
                            orderedIds += parsed.catalog.id
                        }
                    }
                    continue
                }
                val plTracks = itemObj["tracks"] as? JsonArray ?: continue
                for (tElem in plTracks.take(6)) {
                    if (orderedIds.size >= limitPerShelf) break
                    val tObj = tElem as? JsonObject ?: continue
                    val tid = (tObj["id"] as? JsonPrimitive)?.contentOrNull ?: continue
                    if (!seenTrackIds.add(tid)) continue
                    orderedIds += tid
                    if (directTracks[tid] == null) {
                        if (tObj["title"] != null && tObj["media"] is JsonObject) {
                            parseTrackObject(tObj)?.let(::rememberDirectTrack)
                        } else if (missingIds.size < 25) {
                            missingIds += tid
                        }
                    }
                }
            }

            if (missingIds.isNotEmpty()) {
                hydrateTracks(missingIds, clientId)
            }
            val tracks = orderedIds.mapNotNull { directTracks[it]?.toIntegrationTrack() }.take(limitPerShelf)
            if (tracks.size >= 4) {
                shelves += IntegrationShelf(
                    id = "sc_sel_$selId",
                    title = title,
                    subtitle = subtitle,
                    kind = "tracks",
                    tracks = tracks,
                )
            }
        }
        return shelves
    }

    private fun fetchRelatedTracks(clientId: String, trackId: String, limit: Int): List<ScTrack> {
        val url = "$ApiBase/tracks/${enc(trackId)}/related?client_id=${enc(clientId)}&limit=$limit"
        val resp = runCatching { host.http(HttpRequest(url, headers = apiHeaders(includeAuth = false))) }.getOrNull()
        val tracks = resp?.takeIf { it.ok }?.let { parseSearchTracks(it.text) }.orEmpty()
        tracks.forEach(::rememberDirectTrack)
        return tracks
    }

    private fun fetchArtistTopTracks(clientId: String, artistId: String, limit: Int): List<ScTrack> {
        val topUrl = "$ApiBase/users/${enc(artistId)}/toptracks?client_id=${enc(clientId)}&limit=$limit&linked_partitioning=1"
        val topResp = runCatching { host.http(HttpRequest(topUrl, headers = apiHeaders(includeAuth = false))) }.getOrNull()
        val topTracks = topResp?.takeIf { it.ok }?.let { parseSearchTracks(it.text) }.orEmpty()
        if (topTracks.isNotEmpty()) {
            topTracks.forEach(::rememberDirectTrack)
            return topTracks
        }
        val fallbackUrl = "$ApiBase/users/${enc(artistId)}/tracks?client_id=${enc(clientId)}&limit=$limit&linked_partitioning=1"
        val fallbackResp = runCatching { host.http(HttpRequest(fallbackUrl, headers = apiHeaders(includeAuth = false))) }.getOrNull()
        val tracks = fallbackResp?.takeIf { it.ok }?.let { parseSearchTracks(it.text) }.orEmpty()
        tracks.forEach(::rememberDirectTrack)
        return tracks
    }

    private fun fetchFollowings(clientId: String, limit: Int): List<IntegrationArtist> {
        val userId = host.storage.get(KeyUserId)?.takeIf { it.isNotBlank() }
            ?: fetchMe(clientId)?.id
            ?: return emptyList()
        val url = withAuthQuery(
            "$ApiBase/users/${enc(userId)}/followings?client_id=${enc(clientId)}&limit=$limit&linked_partitioning=1",
            includeAuth = true,
        )
        val resp = runCatching { host.http(HttpRequest(url, headers = apiHeaders(includeAuth = true))) }.getOrNull()
        return resp?.takeIf { it.ok }?.let { parseArtists(it.text) }.orEmpty()
    }

    private fun extractArtistsFromTracks(tracks: List<ScTrack>): List<IntegrationArtist> {
        val seen = HashSet<String>()
        val result = ArrayList<IntegrationArtist>()
        for (sc in tracks) {
            val id = sc.artistId?.takeIf { it.isNotBlank() } ?: continue
            if (!seen.add(id)) continue
            result += IntegrationArtist(
                id = id,
                name = sc.catalog.artist,
                artworkUrl = sc.artistAvatarUrl ?: sc.artworkUrl,
            )
        }
        return result
    }

    override suspend fun categories(): List<IntegrationCategory> = listOf(
        IntegrationCategory("vpop", "V-Pop & Remix", "Khám phá SoundCloud", 0xFFFF5500, query = "vpop remix"),
        IntegrationCategory("hiphop", "Hip-Hop & Rap", "Khám phá SoundCloud", 0xFFE65100, query = "hip hop rap"),
        IntegrationCategory("electronic", "Electronic & EDM", "Khám phá SoundCloud", 0xFF6A1B9A, query = "electronic edm"),
        IntegrationCategory("lofi", "Lo-Fi & Chill", "Khám phá SoundCloud", 0xFF00838F, query = "lofi chill"),
        IntegrationCategory("pop", "Pop Quốc tế", "Khám phá SoundCloud", 0xFFC2185B, query = "pop"),
        IntegrationCategory("rbsoul", "R&B & Soul", "Khám phá SoundCloud", 0xFF3949AB, query = "r&b soul"),
        IntegrationCategory("indie", "Indie & Acoustic", "Khám phá SoundCloud", 0xFF2E7D32, query = "indie acoustic"),
        IntegrationCategory("kpop", "K-Pop & J-Pop", "Khám phá SoundCloud", 0xFFD81B60, query = "kpop remix"),
        IntegrationCategory("vinahouse", "Vinahouse & Nonstop", "Tâm trạng & Phong cách", 0xFFF4511E, query = "vinahouse nonstop"),
        IntegrationCategory("workout", "Tập luyện & Chạy bộ", "Tâm trạng & Phong cách", 0xFF00897B, query = "workout gym edm"),
        IntegrationCategory("focus", "Tập trung & Học bài", "Tâm trạng & Phong cách", 0xFF1E88E5, query = "study focus instrumental"),
        IntegrationCategory("sleep", "Nhạc ngủ & Thư giãn", "Tâm trạng & Phong cách", 0xFF5E35B1, query = "ambient sleep chill"),
    )

    override suspend fun resolveLink(url: String): ResolvedLinkResult? {
        val clean = url.trim()
        if (!clean.contains("soundcloud.com", ignoreCase = true)) return null
        var clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true) ?: return null

        val resolveUrl = "$ApiBase/resolve?url=${enc(clean)}&client_id=${enc(clientId)}"
        var resp = runCatching {
            host.http(HttpRequest(withAuthQuery(resolveUrl, includeAuth = true), headers = apiHeaders(includeAuth = true)))
        }.getOrNull()
        if (resp != null && (resp.code == 401 || resp.code == 403)) {
            clientId = obtainClientId(forceRefresh = true) ?: return null
            resp = runCatching {
                host.http(HttpRequest("$ApiBase/resolve?url=${enc(clean)}&client_id=${enc(clientId)}", headers = apiHeaders(includeAuth = false)))
            }.getOrNull()
        }
        if (resp == null || !resp.ok) return null
        val obj = runCatching { json.parseToJsonElement(resp.text) as? JsonObject }.getOrNull() ?: return null
        val kind = obj.str("kind").orEmpty()
        return when (kind) {
            "track" -> {
                val sc = parseTrackObject(obj, allowShortTracks = true) ?: return null
                rememberDirectTrack(sc)
                ResolvedLinkResult(
                    kind = "track",
                    id = sc.catalog.id,
                    name = sc.catalog.title,
                    ownerName = sc.catalog.artist,
                    artworkUrl = sc.artworkUrl,
                    shareUrl = sc.permalinkUrl ?: clean,
                    tracks = listOf(sc.toIntegrationTrack()),
                )
            }
            "playlist" -> {
                val title = obj.str("title")?.trim()?.takeIf { it.isNotEmpty() } ?: "SoundCloud Playlist"
                val plUser = obj["user"] as? JsonObject
                val entries = (obj["tracks"] as? JsonArray).orEmpty()
                val ids = mutableListOf<String>()
                val missing = mutableListOf<String>()
                for (entry in entries) {
                    val tObj = entry as? JsonObject ?: continue
                    val tid = tObj.str("id")?.takeIf { it.isNotBlank() } ?: continue
                    ids += tid
                    if (tObj["title"] != null && tObj["media"] is JsonObject) {
                        parseTrackObject(tObj, allowShortTracks = true)?.let(::rememberDirectTrack)
                    } else if (directTracks[tid] == null) {
                        missing += tid
                    }
                }
                if (missing.isNotEmpty()) hydrateTracks(missing, clientId)
                val tracks = ids.distinct().mapNotNull { directTracks[it]?.toIntegrationTrack() }
                ResolvedLinkResult(
                    kind = "playlist",
                    id = obj.str("id"),
                    name = title,
                    ownerName = plUser?.str("username"),
                    ownerAvatarUrl = upgradeArtwork(plUser?.str("avatar_url")),
                    ownerUrl = plUser?.str("permalink_url"),
                    artworkUrl = upgradeArtwork(obj.str("artwork_url")) ?: tracks.firstOrNull()?.artworkUrl,
                    shareUrl = obj.str("permalink_url") ?: clean,
                    tracks = tracks,
                )
            }
            else -> null
        }
    }

    override suspend fun matchTrackLink(
        title: String,
        artists: List<String>,
        album: String?,
        durationMs: Long?,
        isrc: String?,
    ): String? {
        val query = TrackQuery(title = title, artists = artists, album = album, durationMs = durationMs, isrc = isrc)
        val key = trackKey(query)
        matches[key]?.permalinkUrl?.let { return it }

        var clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true) ?: return null
        val q = "${TrackMatcher.core(title)} ${artists.firstOrNull().orEmpty()}".trim()
        if (q.isEmpty()) return null

        var resp = runCatching {
            host.http(HttpRequest(withAuthQuery(searchUrl(q, clientId, 8), includeAuth = true), headers = apiHeaders(includeAuth = true)))
        }.getOrNull()
        if (resp != null && (resp.code == 401 || resp.code == 403)) {
            clientId = obtainClientId(forceRefresh = true) ?: return null
            resp = runCatching {
                host.http(HttpRequest(searchUrl(q, clientId, 8), headers = apiHeaders(includeAuth = false)))
            }.getOrNull()
        }
        val candidates = resp?.takeIf { it.ok }?.let { parseSearchTracks(it.text) }.orEmpty()
        val best = TrackMatcher.ranked(query, candidates.map { it.catalog }).firstOrNull()
            ?.let { scored -> candidates.firstOrNull { it.catalog === scored.track } }
            ?: candidates.firstOrNull { looseTitleMatch(title, it.catalog.title) }
            ?: return null
        rememberMatch(key, best)
        return best.permalinkUrl
    }

    override fun shareUrlFor(kind: String, id: String): String? {
        val cleanId = id.removePrefix("SC_").trim()
        if (cleanId.isEmpty()) return null
        return trackPermalinks[cleanId] ?: directTracks[cleanId]?.permalinkUrl
    }

    // ---- Internal Helpers ----------------------------------------------------------------------

    private fun fetchAllLikedIntegrationTracks(clientId: String, maxTracks: Int): List<IntegrationTrack> {
        val userId = host.storage.get(KeyUserId)?.takeIf { it.isNotBlank() }
            ?: fetchMe(clientId)?.id
            ?: return emptyList()
        val collected = LinkedHashMap<String, IntegrationTrack>()
        var nextUrl: String? = "$ApiBase/users/${enc(userId)}/track_likes?client_id=${enc(clientId)}&limit=50&linked_partitioning=1"
        var page = 0
        while (nextUrl != null && page < 6 && collected.size < maxTracks) {
            val reqUrl = withAuthQuery(appendClientId(nextUrl, clientId), includeAuth = true)
            val resp = runCatching { host.http(HttpRequest(reqUrl, headers = apiHeaders(includeAuth = true))) }.getOrNull() ?: break
            if (!resp.ok) break
            val root = runCatching { json.parseToJsonElement(resp.text) as? JsonObject }.getOrNull() ?: break
            val collection = root["collection"] as? JsonArray ?: break
            for (elem in collection) {
                val wrapper = elem as? JsonObject ?: continue
                val tObj = (wrapper["track"] as? JsonObject) ?: wrapper
                val sc = parseTrackObject(tObj, allowShortTracks = true) ?: continue
                rememberDirectTrack(sc)
                collected.putIfAbsent(sc.catalog.id, sc.toIntegrationTrack())
                if (collected.size >= maxTracks) break
            }
            val rawNext = root.str("next_href")?.takeIf { it.startsWith("$ApiBase/") }
            nextUrl = if (rawNext != null && rawNext != nextUrl) rawNext else null
            page++
        }
        return collected.values.toList()
    }

    private fun hydrateTracks(ids: List<String>, clientId: String) {
        for (chunk in ids.distinct().chunked(50)) {
            val url = withAuthQuery("$ApiBase/tracks?ids=${enc(chunk.joinToString(","))}&client_id=${enc(clientId)}", includeAuth = true)
            val resp = runCatching { host.http(HttpRequest(url, headers = apiHeaders(includeAuth = true))) }.getOrNull() ?: continue
            if (!resp.ok) continue
            val arr = runCatching { json.parseToJsonElement(resp.text) as? JsonArray }.getOrNull() ?: continue
            for (elem in arr) {
                val obj = elem as? JsonObject ?: continue
                parseTrackObject(obj, allowShortTracks = true)?.let(::rememberDirectTrack)
            }
        }
    }

    private fun verifyCandidateToken(token: String, preferredScheme: String?): VerifiedUser? {
        val clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true)
        val first = if (preferredScheme.equals("Bearer", ignoreCase = true)) "Bearer" else "OAuth"
        val second = if (first == "OAuth") "Bearer" else "OAuth"
        val attempts = buildList {
            if (!clientId.isNullOrBlank()) {
                add(Triple("$ApiBase/me?client_id=${enc(clientId)}", baseApiHeaders + ("Authorization" to "$first $token"), first))
                add(Triple("$ApiBase/me?client_id=${enc(clientId)}", baseApiHeaders + ("Authorization" to "$second $token"), second))
                add(Triple("$ApiBase/me?client_id=${enc(clientId)}&oauth_token=${enc(token)}", baseApiHeaders, "Query"))
            }
            add(Triple("$ApiBase/me", baseApiHeaders + ("Authorization" to "$first $token"), first))
            add(Triple("$ApiBase/me", baseApiHeaders + ("Authorization" to "$second $token"), second))
        }
        for ((url, headers, scheme) in attempts) {
            val resp = runCatching { host.http(HttpRequest(url, headers = headers)) }.getOrNull() ?: continue
            if (!resp.ok) continue
            val obj = runCatching { json.parseToJsonElement(resp.text) as? JsonObject }.getOrNull() ?: continue
            val id = obj.str("id")?.takeIf { it.isNotBlank() } ?: continue
            val username = obj.str("username")?.takeIf { it.isNotBlank() }
                ?: obj.str("full_name")?.takeIf { it.isNotBlank() }
                ?: "SoundCloud"
            return VerifiedUser(
                id = id,
                username = username,
                avatarUrl = upgradeArtwork(obj.str("avatar_url")),
                profileUrl = obj.str("permalink_url")?.takeIf { it.startsWith("http") },
                scheme = scheme,
            )
        }
        return null
    }

    private fun fetchMe(clientId: String): VerifiedUser? {
        val url = withAuthQuery("$ApiBase/me?client_id=${enc(clientId)}", includeAuth = true)
        val resp = runCatching { host.http(HttpRequest(url, headers = apiHeaders(includeAuth = true))) }.getOrNull()
            ?: return null
        if (resp.code == 401 || resp.code == 403 || !resp.ok) return null
        val obj = runCatching { json.parseToJsonElement(resp.text) as? JsonObject }.getOrNull() ?: return null
        val id = obj.str("id")?.takeIf { it.isNotBlank() } ?: return null
        val username = obj.str("username")?.takeIf { it.isNotBlank() }
            ?: obj.str("full_name")?.takeIf { it.isNotBlank() }
            ?: "SoundCloud"
        val avatar = upgradeArtwork(obj.str("avatar_url"))
        val profileUrl = obj.str("permalink_url")?.takeIf { it.startsWith("http") }
        host.storage.set(KeyUserId, id)
        host.storage.set(KeyUsername, username)
        host.storage.set(KeyAvatarUrl, avatar)
        host.storage.set(KeyProfileUrl, profileUrl)
        return VerifiedUser(id, username, avatar, profileUrl, authScheme())
    }

    private fun obtainClientId(forceRefresh: Boolean): String? = synchronized(clientIdLock) {
        if (!forceRefresh) {
            val cached = host.storage.get("client_id")
            val cachedAt = host.storage.get("client_id_at")?.toLongOrNull() ?: 0L
            if (!cached.isNullOrBlank() && System.currentTimeMillis() - cachedAt < ClientIdTtlMs) {
                return@synchronized cached
            }
        }
        val fresh = fetchClientIdFromWeb()
        if (!fresh.isNullOrBlank()) {
            host.storage.set("client_id", fresh)
            host.storage.set("client_id_at", System.currentTimeMillis().toString())
        }
        fresh
    }

    private fun fetchClientIdFromWeb(): String? {
        val homeResp = runCatching {
            host.http(HttpRequest("https://soundcloud.com", headers = webHeaders))
        }.getOrNull() ?: return null
        if (!homeResp.ok) return null

        InlineClientIdPattern.find(homeResp.text)?.groupValues?.getOrNull(1)?.let { inlineId ->
            if (inlineId.length in 16..40) return inlineId
        }

        val scriptUrls = ScriptUrlPattern.findAll(homeResp.text)
            .map { it.groupValues[1] }
            .toList()
            .asReversed()
            .take(12)

        for (scriptUrl in scriptUrls) {
            val jsResp = runCatching {
                host.http(HttpRequest(scriptUrl, headers = webHeaders))
            }.getOrNull() ?: continue
            if (!jsResp.ok) continue
            val candidate = ClientIdPattern.find(jsResp.text)?.groupValues?.getOrNull(1) ?: continue
            if (candidate.length in 24..40) return candidate
        }
        return null
    }

    private fun resolveTranscodingUrl(
        transcodingUrl: String,
        clientId: String,
        trackAuthorization: String?,
    ): String? {
        val sep = if ('?' in transcodingUrl) '&' else '?'
        val url = buildString {
            append(transcodingUrl)
            append(sep).append("client_id=").append(enc(clientId))
            if (!trackAuthorization.isNullOrBlank()) {
                append("&track_authorization=").append(enc(trackAuthorization))
            }
        }
        var resp = runCatching {
            host.http(HttpRequest(withAuthQuery(url, includeAuth = true), headers = apiHeaders(includeAuth = true)))
        }.getOrNull()
        if (resp != null && (resp.code == 401 || resp.code == 403) && !oauthToken().isNullOrBlank()) {
            resp = runCatching { host.http(HttpRequest(url, headers = apiHeaders(includeAuth = false))) }.getOrNull()
        }
        if (resp == null || !resp.ok) return null
        val obj = runCatching { json.parseToJsonElement(resp.text) as? JsonObject }.getOrNull() ?: return null
        return obj.str("url")?.takeIf { it.startsWith("http") }
    }

    internal fun parseSearchTracks(text: String, allowShortTracks: Boolean = false): List<ScTrack> {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return emptyList()
        val collection = root["collection"] as? JsonArray ?: return emptyList()
        return collection.mapNotNull { elem ->
            (elem as? JsonObject)?.let { parseTrackObject(it, allowShortTracks) }
        }
    }

    private fun parseNestedTracks(text: String): List<ScTrack> {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return emptyList()
        val collection = root["collection"] as? JsonArray ?: return emptyList()
        return collection.mapNotNull { elem ->
            val wrapper = elem as? JsonObject ?: return@mapNotNull null
            val tObj = (wrapper["track"] as? JsonObject) ?: wrapper
            parseTrackObject(tObj, allowShortTracks = false)
        }
    }

    private fun parseArtists(text: String): List<IntegrationArtist> {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return emptyList()
        val collection = root["collection"] as? JsonArray ?: return emptyList()
        return collection.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val id = obj.str("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val name = obj.str("username")?.trim()?.takeIf { it.isNotEmpty() }
                ?: obj.str("full_name")?.trim()?.takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null
            IntegrationArtist(
                id = id,
                name = name,
                followers = (obj["followers_count"] as? JsonPrimitive)?.longOrNull,
                artworkUrl = upgradeArtwork(obj.str("avatar_url")),
                shareUrl = obj.str("permalink_url")?.takeIf { it.startsWith("http") },
            )
        }
    }

    private fun parseTrackObject(obj: JsonObject, allowShortTracks: Boolean = false): ScTrack? {
        if (obj.str("kind") != "track") return null
        val signedIn = !oauthToken().isNullOrBlank()
        val policy = obj.str("policy").orEmpty()
        if (policy.equals("BLOCK", ignoreCase = true)) return null
        if (policy.equals("SNIP", ignoreCase = true) && !signedIn) return null
        if ((obj["streamable"] as? JsonPrimitive)?.booleanOrNull == false) return null

        val durationMs = (obj["duration"] as? JsonPrimitive)?.longOrNull ?: 0L
        val fullDurationMs = (obj["full_duration"] as? JsonPrimitive)?.longOrNull ?: durationMs
        val minDurationMs = if (allowShortTracks) 3_000L else 15_000L
        if (durationMs < minDurationMs || (fullDurationMs > 0L && durationMs * 2 < fullDurationMs)) return null

        val media = obj["media"] as? JsonObject ?: return null
        val transcodings = (media["transcodings"] as? JsonArray).orEmpty().mapNotNull { tElem ->
            val tObj = tElem as? JsonObject ?: return@mapNotNull null
            if ((tObj["snipped"] as? JsonPrimitive)?.booleanOrNull == true && !signedIn) return@mapNotNull null
            val url = tObj.str("url")?.takeIf { it.startsWith("http") } ?: return@mapNotNull null
            val fmt = tObj["format"] as? JsonObject ?: return@mapNotNull null
            val protocol = fmt.str("protocol") ?: return@mapNotNull null
            val mimeType = fmt.str("mime_type").orEmpty()
            if (protocol != "progressive" && protocol != "hls") return@mapNotNull null
            ScTranscoding(url = url, protocol = protocol, mimeType = mimeType)
        }
        if (transcodings.isEmpty()) return null

        val id = obj.str("id")?.takeIf { it.isNotBlank() } ?: return null
        val title = obj.str("title")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val user = obj["user"] as? JsonObject
        val publisher = obj["publisher_metadata"] as? JsonObject
        val artist = publisher?.str("artist")?.trim()?.takeIf { it.isNotEmpty() }
            ?: user?.str("username")?.trim()?.takeIf { it.isNotEmpty() }
            ?: "SoundCloud"
        val album = publisher?.str("album_title")?.trim()?.takeIf { it.isNotEmpty() }
        val coverUrl = upgradeArtwork(obj.str("artwork_url") ?: user?.str("avatar_url"))
        val permalinkUrl = obj.str("permalink_url")?.takeIf { it.startsWith("http") }
        if (permalinkUrl != null) rememberPermalink(id, permalinkUrl)

        val primaryGenre = obj.str("genre")?.trim()?.takeIf { it.isNotEmpty() }
        val parsedTags = parseTagList(obj.str("tag_list"))
        val genres = buildList {
            if (primaryGenre != null) add(primaryGenre)
            parsedTags.forEach { tag -> if (none { it.equals(tag, ignoreCase = true) }) add(tag) }
        }.take(3)

        val rawDate = obj.str("release_date")?.takeIf { it.isNotBlank() }
            ?: obj.str("display_date")?.takeIf { it.isNotBlank() }
            ?: obj.str("created_at")?.takeIf { it.isNotBlank() }
        val releaseDate = rawDate?.take(10)?.takeIf { it.length == 10 && it[4] == '-' && it[7] == '-' }
        val writers = publisher?.str("writer_composer")
            ?.split(',', '/', ';')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        val label = obj.str("label_name")?.trim()?.takeIf { it.isNotEmpty() }
            ?: publisher?.str("publisher")?.trim()?.takeIf { it.isNotEmpty() }
        val about = formatAbout(
            title = title,
            artist = artist,
            description = obj.str("description"),
            plays = (obj["playback_count"] as? JsonPrimitive)?.longOrNull ?: 0L,
            likes = (obj["likes_count"] as? JsonPrimitive)?.longOrNull
                ?: (obj["favoritings_count"] as? JsonPrimitive)?.longOrNull ?: 0L,
            reposts = (obj["reposts_count"] as? JsonPrimitive)?.longOrNull ?: 0L,
            comments = (obj["comment_count"] as? JsonPrimitive)?.longOrNull ?: 0L,
        )

        val meta = if (album != null || releaseDate != null || genres.isNotEmpty() || writers.isNotEmpty() || label != null || about != null || coverUrl != null) {
            TrackMetadata(
                album = album,
                releaseDate = releaseDate,
                genres = genres,
                writers = writers,
                label = label,
                about = about,
                coverUrl = coverUrl,
            )
        } else {
            null
        }

        return ScTrack(
            catalog = CatalogTrack(
                id = id,
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs,
            ),
            transcodings = transcodings,
            trackAuthorization = obj.str("track_authorization"),
            artworkUrl = coverUrl,
            permalinkUrl = permalinkUrl,
            metadata = meta,
            artistId = user?.str("id")?.takeIf { it.isNotBlank() },
            artistAvatarUrl = upgradeArtwork(user?.str("avatar_url")),
        )
    }

    internal fun orderTranscodings(transcodings: List<ScTranscoding>, pick: String): List<ScTranscoding> =
        when (pick) {
            OptionOpus -> transcodings.sortedBy { t ->
                when {
                    t.protocol == "hls" && t.mimeType.contains("opus", ignoreCase = true) -> 0
                    t.protocol == "progressive" -> 1
                    else -> 2
                }
            }
            OptionMp3 -> transcodings.sortedBy { t ->
                when {
                    t.protocol == "progressive" && t.mimeType.contains("mpeg", ignoreCase = true) -> 0
                    t.protocol == "progressive" -> 1
                    else -> 2
                }
            }
            else -> transcodings.sortedBy { t ->
                when {
                    t.protocol == "progressive" -> 0
                    t.protocol == "hls" && t.mimeType.contains("opus", ignoreCase = true) -> 1
                    else -> 2
                }
            }
        }

    private fun buildSourceStream(
        scTrack: ScTrack,
        transcoding: ScTranscoding,
        resolvedUrl: String,
        confidence: Float,
    ): SourceStream {
        val isProgressive = transcoding.protocol == "progressive"
        val isOpus = transcoding.mimeType.contains("opus", ignoreCase = true)
        val codec = when {
            isOpus -> "OPUS"
            transcoding.mimeType.contains("mpeg", ignoreCase = true) -> "MP3"
            transcoding.mimeType.contains("mp4", ignoreCase = true) || transcoding.mimeType.contains("aac", ignoreCase = true) -> "AAC"
            else -> "MP3"
        }
        val qualityLabel = when {
            isOpus -> "HLS Opus"
            isProgressive -> "MP3 128"
            else -> "HLS $codec"
        }
        return SourceStream(
            url = resolvedUrl,
            format = if (isProgressive) StreamFormat.Progressive else StreamFormat.Hls,
            headers = streamHeaders,
            sourceLabel = "SoundCloud",
            qualityLabel = qualityLabel,
            codec = codec,
            sampleRateHz = if (isOpus) 48_000 else 44_100,
            matched = MatchedTrack(
                id = scTrack.catalog.id,
                title = scTrack.catalog.title,
                artist = scTrack.catalog.artist,
                album = scTrack.catalog.album,
                durationMs = scTrack.catalog.durationMs,
                confidence = confidence,
            ),
        )
    }

    private fun formatAbout(
        title: String,
        artist: String,
        description: String?,
        plays: Long,
        likes: Long,
        reposts: Long,
        comments: Long,
    ): String? {
        val desc = description?.trim()?.takeIf { it.isNotEmpty() }
        val stats = buildList {
            if (plays > 0L) add("▶ ${formatCompact(plays)}")
            if (likes > 0L) add("♥ ${formatCompact(likes)}")
            if (reposts > 0L) add("↻ ${formatCompact(reposts)}")
            if (comments > 0L) add("💬 ${formatCompact(comments)}")
        }.joinToString("  ·  ").takeIf { it.isNotEmpty() }
        return when {
            desc != null && stats != null -> "$desc\n\n$stats"
            desc != null -> desc
            stats != null -> "$title — $artist\n$stats"
            else -> null
        }
    }

    private fun formatCompact(n: Long): String = when {
        n >= 1_000_000_000L -> String.format(Locale.US, "%.1fB", n / 1_000_000_000.0)
        n >= 1_000_000L -> String.format(Locale.US, "%.1fM", n / 1_000_000.0)
        n >= 1_000L -> String.format(Locale.US, "%.1fK", n / 1_000.0)
        else -> n.toString()
    }

    private fun parseTagList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = ArrayList<String>(4)
        var i = 0
        val n = raw.length
        while (i < n && out.size < 4) {
            while (i < n && raw[i].isWhitespace()) i++
            if (i >= n) break
            val token = if (raw[i] == '"') {
                val end = raw.indexOf('"', i + 1).takeIf { it > i } ?: n
                val sub = raw.substring(i + 1, end).trim()
                i = (end + 1).coerceAtMost(n)
                sub
            } else {
                var end = i
                while (end < n && !raw[end].isWhitespace()) end++
                val sub = raw.substring(i, end).trim()
                i = end
                sub
            }
            if (token.length in 2..28 && !token.startsWith("soundcloud:", ignoreCase = true)) {
                out.add(token)
            }
        }
        return out
    }

    private fun extractCandidateToken(name: String, value: String): Pair<String, String?>? {
        val lower = name.lowercase()
        val raw = value.trim()
        return when (lower) {
            "authorization" -> when {
                raw.startsWith("OAuth ", ignoreCase = true) -> sanitizeToken(raw.substring(6))?.let { it to "OAuth" }
                raw.startsWith("Bearer ", ignoreCase = true) -> sanitizeToken(raw.substring(7))?.let { it to "Bearer" }
                else -> null
            }
            "cookie" -> extractCookieToken(raw)?.let { it to "OAuth" }
            "oauth_token" -> when {
                raw.startsWith("OAuth ", ignoreCase = true) -> sanitizeToken(raw.substring(6))?.let { it to "OAuth" }
                raw.startsWith("Bearer ", ignoreCase = true) -> sanitizeToken(raw.substring(7))?.let { it to "Bearer" }
                else -> sanitizeToken(raw)?.let { it to "OAuth" }
            }
            else -> null
        }
    }

    private fun sanitizeToken(raw: String): String? {
        val t = raw.trim().trim('"')
        if (t.length < 10) return null
        if (t.equals("null", ignoreCase = true) || t.equals("undefined", ignoreCase = true)) return null
        if (t.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) return null
        return t
    }

    private fun extractCookieToken(cookies: String): String? {
        for (pair in cookies.split(';')) {
            val key = pair.substringBefore('=').trim()
            if (key.equals("oauth_token", ignoreCase = true)) {
                val rawValue = pair.substringAfter('=', "").trim().trim('"')
                val decoded = runCatching { URLDecoder.decode(rawValue, "UTF-8") }.getOrDefault(rawValue)
                sanitizeToken(decoded)?.let { return it }
                sanitizeToken(rawValue)?.let { return it }
            }
        }
        return null
    }

    private fun looseTitleMatch(wantedTitle: String, candidateTitle: String): Boolean {
        val core = TrackMatcher.core(wantedTitle).lowercase().trim()
        if (core.length < 3) return false
        return candidateTitle.lowercase().contains(core)
    }

    private fun upgradeArtwork(url: String?): String? =
        url?.takeIf { it.startsWith("http") }
            ?.replace("-large.", "-t500x500.")
            ?.replace("-t200x200.", "-t500x500.")

    private fun oauthToken(): String? =
        if (::host.isInitialized) host.storage.get(KeyOAuthToken)?.takeIf { it.isNotBlank() } else null

    private fun authScheme(): String =
        if (::host.isInitialized) host.storage.get(KeyAuthScheme)?.takeIf { it.isNotBlank() } ?: "OAuth" else "OAuth"

    private fun apiHeaders(includeAuth: Boolean): Map<String, String> {
        val token = if (includeAuth) oauthToken() else null
        val scheme = authScheme()
        return if (token != null && scheme != "Query") baseApiHeaders + ("Authorization" to "$scheme $token") else baseApiHeaders
    }

    private fun withAuthQuery(url: String, includeAuth: Boolean): String {
        if (!includeAuth || authScheme() != "Query") return url
        val token = oauthToken() ?: return url
        if (url.contains("oauth_token=")) return url
        val sep = if ('?' in url) '&' else '?'
        return "$url${sep}oauth_token=${enc(token)}"
    }

    private fun appendClientId(url: String, clientId: String): String {
        if (url.contains("client_id=")) return url
        val sep = if ('?' in url) '&' else '?'
        return "$url${sep}client_id=${enc(clientId)}"
    }

    private fun rememberMatch(key: String, sc: ScTrack) {
        if (matches.size >= MaxCacheEntries) matches.clear()
        matches[key] = sc
        sc.metadata?.let { meta ->
            if (metadataCache.size >= MaxCacheEntries) metadataCache.clear()
            metadataCache[key] = meta
        }
        sc.permalinkUrl?.let { rememberPermalink(sc.catalog.id, it) }
    }

    private fun rememberDirectTrack(sc: ScTrack) {
        if (directTracks.size >= MaxCacheEntries) directTracks.clear()
        directTracks[sc.catalog.id] = sc
        sc.metadata?.let { meta ->
            if (metadataCache.size >= MaxCacheEntries) metadataCache.clear()
            metadataCache["id:${sc.catalog.id}"] = meta
        }
        sc.permalinkUrl?.let { rememberPermalink(sc.catalog.id, it) }
    }

    private fun rememberPermalink(id: String, url: String) {
        if (trackPermalinks.size >= MaxCacheEntries) trackPermalinks.clear()
        trackPermalinks[id] = url
    }

    private fun rememberMiss(map: ConcurrentHashMap<String, Long>, key: String) {
        if (map.size >= MaxCacheEntries) map.clear()
        map[key] = System.currentTimeMillis()
    }

    private fun markUnreachable(reason: String) {
        host.storage.set("unreachable", reason)
        host.storage.set("unreachable_at", System.currentTimeMillis().toString())
    }

    private fun trackKey(track: TrackQuery): String =
        "${track.title.trim().lowercase()}|${track.artists.joinToString(",") { it.trim().lowercase() }}"

    private fun searchUrl(query: String, clientId: String, limit: Int): String =
        "$ApiBase/search/tracks?q=${enc(query)}&client_id=${enc(clientId)}&limit=$limit&linked_partitioning=1"

    private fun enc(text: String): String = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    private fun JsonObject.str(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

    private data class VerifiedUser(
        val id: String,
        val username: String,
        val avatarUrl: String?,
        val profileUrl: String?,
        val scheme: String,
    )

    internal class ScTrack(
        val catalog: CatalogTrack,
        val transcodings: List<ScTranscoding>,
        val trackAuthorization: String?,
        val artworkUrl: String?,
        val permalinkUrl: String?,
        val metadata: TrackMetadata?,
        val artistId: String? = null,
        val artistAvatarUrl: String? = null,
    ) {
        fun toIntegrationTrack() = IntegrationTrack(
            id = catalog.id,
            title = catalog.title,
            artist = catalog.artist,
            album = catalog.album,
            durationMs = catalog.durationMs,
            artworkUrl = artworkUrl,
            shareUrl = permalinkUrl,
            sourceId = Id,
        )
    }

    internal class ScTranscoding(val url: String, val protocol: String, val mimeType: String)

    companion object {
        const val Id = ServiceIds.SOUNDCLOUD
        const val ChoiceQuality = "quality"
        const val OptionAuto = "auto"
        const val OptionOpus = "opus"
        const val OptionMp3 = "mp3"

        private const val LikedPlaylistId = "sc_liked"
        private const val KeyOAuthToken = "oauth_token"
        private const val KeyAuthScheme = "auth_scheme"
        private const val KeyUserId = "user_id"
        private const val KeyUsername = "username"
        private const val KeyAvatarUrl = "avatar_url"
        private const val KeyProfileUrl = "profile_url"
        private const val ApiBase = "https://api-v2.soundcloud.com"
        private const val ClientIdTtlMs = 6L * 60 * 60 * 1000
        private const val MissMemoryMs = 20L * 60 * 1000
        private const val UnreachableRetryMs = 5L * 60 * 1000
        private const val MaxCacheEntries = 256

        private val InlineClientIdPattern = Regex(""""clientId"\s*:\s*"([A-Za-z0-9]{16,40})"""")
        private val ScriptUrlPattern = Regex("""src="(https://a-v2\.sndcdn\.com/assets/[^"]+\.js)"""")
        private val ClientIdPattern = Regex("""client_id\s*[:=]\s*["']([a-zA-Z0-9]{24,40})["']""")

        private const val UserAgent =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
        private val webHeaders = mapOf(
            "User-Agent" to UserAgent,
            "Accept" to "text/html,application/javascript,*/*;q=0.8",
        )
        private val baseApiHeaders = mapOf(
            "User-Agent" to UserAgent,
            "Accept" to "application/json",
            "Origin" to "https://soundcloud.com",
            "Referer" to "https://soundcloud.com/",
        )
        private val streamHeaders = mapOf("User-Agent" to UserAgent)
    }
}
