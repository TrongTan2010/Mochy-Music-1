package com.mochyy.mochymusic.modules.soundcloud

import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.CatalogTrack
import com.mochyy.mochymusic.module.DiagnosticStep
import com.mochyy.mochymusic.module.HttpRequest
import com.mochyy.mochymusic.module.MatchedTrack
import com.mochyy.mochymusic.module.ModuleChoice
import com.mochyy.mochymusic.module.ModuleHost
import com.mochyy.mochymusic.module.ModuleInfo
import com.mochyy.mochymusic.module.NO_ACCOUNT_LABEL
import com.mochyy.mochymusic.module.ResolveResult
import com.mochyy.mochymusic.module.SignInSpec
import com.mochyy.mochymusic.module.SourceModule
import com.mochyy.mochymusic.module.SourceStream
import com.mochyy.mochymusic.module.StreamFormat
import com.mochyy.mochymusic.module.StreamOption
import com.mochyy.mochymusic.module.TrackMatcher
import com.mochyy.mochymusic.module.TrackQuery
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class SoundCloudUser(
    val id: String,
    val username: String,
    val avatarUrl: String?,
)

data class SoundCloudTrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String?,
    val durationMs: Long,
    val artworkUrl: String?,
    val playbackCount: Long = 0L,
    val artistId: String? = null,
    val artistAvatarUrl: String? = null,
    val permalinkUrl: String? = null,
)

data class SoundCloudArtistItem(
    val id: String,
    val username: String,
    val fullName: String? = null,
    val avatarUrl: String? = null,
    val bannerUrl: String? = null,
    val permalinkUrl: String? = null,
    val followersCount: Long = 0L,
    val trackCount: Int = 0,
    val verified: Boolean = false,
    val city: String? = null,
    val description: String? = null,
)

data class SoundCloudArtistProfile(
    val artist: SoundCloudArtistItem,
    val topTracks: List<SoundCloudTrackItem>,
    val recentTracks: List<SoundCloudTrackItem>,
    val nextTracksHref: String? = null,
)

data class SoundCloudPlaylistItem(
    val id: String,
    val title: String,
    val artworkUrl: String?,
    val permalinkUrl: String?,
    val authorName: String?,
    val authorAvatarUrl: String?,
    val authorProfileUrl: String?,
    val tracks: List<SoundCloudTrackItem>,
)

data class SoundCloudSelectionShelf(
    val id: String,
    val subtitle: String,
    val title: String,
    val tracks: List<SoundCloudTrackItem>,
)

data class SoundCloudTrackDetails(
    val trackId: String,
    val title: String,
    val artist: String,
    val artistId: String? = null,
    val artistAvatarUrl: String? = null,
    val album: String? = null,
    val genres: List<String> = emptyList(),
    val releaseDate: String? = null,
    val description: String? = null,
    val writers: List<String> = emptyList(),
    val label: String? = null,
    val permalinkUrl: String? = null,
    val playbackCount: Long = 0L,
    val likesCount: Long = 0L,
    val repostsCount: Long = 0L,
    val commentCount: Long = 0L,
) {
    /** Formatted about text combining the artist's SoundCloud description and engagement stats. */
    fun formattedAbout(): String? {
        val desc = description?.trim()?.takeIf { it.isNotEmpty() }
        val stats = buildList {
            if (playbackCount > 0L) add("▶ ${formatCompactCount(playbackCount)}")
            if (likesCount > 0L) add("♥ ${formatCompactCount(likesCount)}")
            if (repostsCount > 0L) add("↻ ${formatCompactCount(repostsCount)}")
            if (commentCount > 0L) add("💬 ${formatCompactCount(commentCount)}")
        }.joinToString("  ·  ").takeIf { it.isNotEmpty() }
        return when {
            desc != null && stats != null -> "$desc\n\n$stats"
            desc != null -> desc
            stats != null -> "$title — $artist\n$stats"
            else -> null
        }
    }

    companion object {
        fun formatCompactCount(n: Long): String = when {
            n >= 1_000_000_000L -> String.format(java.util.Locale.US, "%.1fB", n / 1_000_000_000.0)
            n >= 1_000_000L -> String.format(java.util.Locale.US, "%.1fM", n / 1_000_000.0)
            n >= 1_000L -> String.format(java.util.Locale.US, "%.1fK", n / 1_000.0)
            else -> n.toString()
        }
    }
}

/**
 * SoundCloud built-in playback source with optional OAuth sign-in.
 * Works without login via dynamically extracted public client_id, and when signed in
 * sends `Authorization: OAuth <token>` to unlock account likes & personalized access.
 */
class SoundCloudModule : SourceModule {

    override val info = ModuleInfo(
        id = Id,
        name = "SoundCloud",
        version = "1.1",
        description = "Nguồn phát nhạc thứ 2 từ SoundCloud (MP3 / HLS Opus). Hỗ trợ đăng nhập tài khoản để đồng bộ bài đã thích, tìm kiếm trực tiếp và tự động dự phòng khi YouTube lỗi.",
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
        subtitle = "Đăng nhập để đồng bộ bài hát đã thích, danh sách phát và nghe nhạc trực tiếp từ tài khoản SoundCloud của bạn.",
    )

    private lateinit var host: ModuleHost
    private val json = Json { ignoreUnknownKeys = true }
    private val matches = ConcurrentHashMap<String, ScTrack>()
    private val directTracks = ConcurrentHashMap<String, ScTrack>()
    private val misses = ConcurrentHashMap<String, Long>()
    private val trackDetailsCache = ConcurrentHashMap<String, SoundCloudTrackDetails>()
    private val trackDetailsMisses = ConcurrentHashMap<String, Long>()
    private val artistAvatarCache = ConcurrentHashMap<String, String>()
    private val trackPermalinks = ConcurrentHashMap<String, String>()
    private val clientIdLock = Any()

    override fun attach(host: ModuleHost) {
        this.host = host
    }

    override val choices = listOf(
        ModuleChoice(
            id = ChoiceQuality,
            label = "Chất lượng SoundCloud",
            options = listOf(
                StreamOption(OptionAuto, "Tự động (Tốt nhất)", "Ưu tiên MP3 Progressive (tải offline được), tự chuyển HLS Opus khi cần"),
                StreamOption(OptionOpus, "HLS Opus (Chất lượng cao)", "Âm thanh Opus 48 kHz sắc nét, tiết kiệm băng thông"),
                StreamOption(OptionMp3, "MP3 Progressive", "Luồng MP3 nguyên tệp 44.1 kHz, tua nhanh và hỗ trợ tải offline"),
            ),
        ),
    )

    fun isUserSignedIn(): Boolean = !oauthToken().isNullOrBlank()

    fun currentUser(): SoundCloudUser? {
        if (!isUserSignedIn()) return null
        val username = host.storage.get(KeyUsername)?.takeIf { it.isNotBlank() } ?: "SoundCloud"
        val userId = host.storage.get(KeyUserId).orEmpty()
        val avatar = host.storage.get(KeyAvatarUrl)?.takeIf { it.isNotBlank() }
        return SoundCloudUser(id = userId, username = username, avatarUrl = avatar)
    }

    fun lastSyncedAtMs(): Long = host.storage.get(KeyLastSyncedAt)?.toLongOrNull() ?: 0L

    fun syncedLikesCount(): Int = host.storage.get(KeySyncedLikesCount)?.toIntOrNull() ?: 0

    fun syncedPlaylistsCount(): Int = host.storage.get(KeySyncedPlaylistsCount)?.toIntOrNull() ?: 0

    fun saveSyncSummary(likesCount: Int, playlistsCount: Int, syncedAtMs: Long) {
        host.storage.set(KeySyncedLikesCount, likesCount.coerceAtLeast(0).toString())
        host.storage.set(KeySyncedPlaylistsCount, playlistsCount.coerceAtLeast(0).toString())
        host.storage.set(KeyLastSyncedAt, syncedAtMs.coerceAtLeast(0L).toString())
    }

    fun extractCandidateToken(name: String, value: String): Pair<String, String?>? {
        val lower = name.lowercase()
        val raw = value.trim()
        return when (lower) {
            "authorization" -> when {
                raw.startsWith("OAuth ", ignoreCase = true) ->
                    sanitizeCandidateToken(raw.substring(6))?.let { it to "OAuth" }
                raw.startsWith("Bearer ", ignoreCase = true) ->
                    sanitizeCandidateToken(raw.substring(7))?.let { it to "Bearer" }
                else -> null
            }
            "cookie" -> extractCookieToken(raw)?.let { it to "OAuth" }
            "oauth_token" -> when {
                raw.startsWith("OAuth ", ignoreCase = true) ->
                    sanitizeCandidateToken(raw.substring(6))?.let { it to "OAuth" }
                raw.startsWith("Bearer ", ignoreCase = true) ->
                    sanitizeCandidateToken(raw.substring(7))?.let { it to "Bearer" }
                else -> sanitizeCandidateToken(raw)?.let { it to "OAuth" }
            }
            else -> null
        }
    }

    /**
     * Verifies a candidate token against SoundCloud's `/me` endpoint before persisting it.
     * Tries `OAuth` / `Bearer` Authorization headers and `?oauth_token=` query auth.
     */
    fun verifyAndSaveCandidateToken(rawToken: String, preferredScheme: String? = null): SoundCloudUser? {
        val token = sanitizeCandidateToken(rawToken) ?: return null
        val clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true)

        val firstScheme = if (preferredScheme.equals("Bearer", ignoreCase = true)) "Bearer" else "OAuth"
        val secondScheme = if (firstScheme == "OAuth") "Bearer" else "OAuth"

        val attempts = buildList<Triple<String, Map<String, String>, String>> {
            if (!clientId.isNullOrBlank()) {
                add(Triple("$ApiBase/me?client_id=${enc(clientId)}", baseApiHeaders + ("Authorization" to "$firstScheme $token"), firstScheme))
                add(Triple("$ApiBase/me?client_id=${enc(clientId)}", baseApiHeaders + ("Authorization" to "$secondScheme $token"), secondScheme))
                add(Triple("$ApiBase/me?client_id=${enc(clientId)}&oauth_token=${enc(token)}", baseApiHeaders, "Query"))
            }
            // SoundCloud's /me endpoint also accepts Authorization without client_id; keep as fallback if scraping client_id failed.
            add(Triple("$ApiBase/me", baseApiHeaders + ("Authorization" to "$firstScheme $token"), firstScheme))
            add(Triple("$ApiBase/me", baseApiHeaders + ("Authorization" to "$secondScheme $token"), secondScheme))
        }

        for ((url, headers, scheme) in attempts) {
            val resp = runCatching { host.http(HttpRequest(url, headers = headers)) }.getOrNull() ?: continue
            if (!resp.ok) continue
            val obj = runCatching { json.parseToJsonElement(resp.text) as? JsonObject }.getOrNull() ?: continue
            val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
            val username = obj.string("username")?.takeIf { it.isNotBlank() }
                ?: obj.string("full_name")?.takeIf { it.isNotBlank() }
                ?: obj.string("permalink")?.takeIf { it.isNotBlank() }
                ?: "SoundCloud"
            val avatar = upgradeArtwork(obj.string("avatar_url"))
            host.storage.set(KeyOAuthToken, token)
            host.storage.set(KeyAuthScheme, scheme)
            host.storage.set(KeyUserId, id)
            host.storage.set(KeyUsername, username)
            host.storage.set(KeyAvatarUrl, avatar)
            host.storage.set("unreachable", null)
            return SoundCloudUser(id = id, username = username, avatarUrl = avatar)
        }
        return null
    }

    override fun onSignInHeader(name: String, value: String, url: String): Boolean {
        val (token, scheme) = extractCandidateToken(name, value) ?: return false
        host.storage.set(KeyOAuthToken, token)
        if (!scheme.isNullOrBlank()) host.storage.set(KeyAuthScheme, scheme)
        host.storage.set("unreachable", null)
        return true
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
            val reason = "Không lấy được kết nối SoundCloud"
            markUnreachable(reason)
            return AccountState.Expired(reason)
        }
        host.storage.set("unreachable", null)
        if (isUserSignedIn()) {
            val me = fetchMeInternal(clientId)
            if (me != null) {
                return AccountState.SignedIn("@${me.username}")
            }
            if (currentUser()?.id.isNullOrBlank()) {
                return AccountState.Expired("Phiên SoundCloud đã hết hạn, vui lòng đăng nhập lại")
            }
            return AccountState.SignedIn("Đã đăng nhập SoundCloud")
        }
        return AccountState.SignedIn("$NO_ACCOUNT_LABEL · SoundCloud sẵn sàng")
    }

    /** Signs out the user's SoundCloud OAuth account while keeping public SoundCloud playback working. */
    fun signOutAccount() {
        host.storage.set(KeyOAuthToken, null)
        host.storage.set(KeyAuthScheme, null)
        host.storage.set(KeyUserId, null)
        host.storage.set(KeyUsername, null)
        host.storage.set(KeyAvatarUrl, null)
        host.storage.set(KeyLastSyncedAt, null)
        host.storage.set(KeySyncedLikesCount, null)
        host.storage.set(KeySyncedPlaylistsCount, null)
        matches.clear()
        misses.clear()
    }

    override fun signOut() {
        signOutAccount()
        directTracks.clear()
        host.storage.set("client_id", null)
        host.storage.set("client_id_at", null)
    }

    suspend fun fetchMe(): SoundCloudUser? {
        if (!isUserSignedIn()) return null
        val clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true) ?: return null
        return fetchMeInternal(clientId)
    }

    private fun fetchMeInternal(clientId: String): SoundCloudUser? {
        val url = withAuthQuery("$ApiBase/me?client_id=${enc(clientId)}", includeAuth = true)
        val resp = runCatching { host.http(HttpRequest(url, headers = apiHeaders(includeAuth = true))) }.getOrNull()
            ?: return currentUser()
        if (resp.code == 401 || resp.code == 403) return null
        if (!resp.ok) return currentUser()
        val obj = runCatching { json.parseToJsonElement(resp.text) as? JsonObject }.getOrNull() ?: return currentUser()
        val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return currentUser()
        val username = obj.string("username")?.takeIf { it.isNotBlank() }
            ?: obj.string("full_name")?.takeIf { it.isNotBlank() }
            ?: obj.string("permalink")?.takeIf { it.isNotBlank() }
            ?: "SoundCloud"
        val avatar = upgradeArtwork(obj.string("avatar_url"))
        host.storage.set(KeyUserId, id)
        host.storage.set(KeyUsername, username)
        host.storage.set(KeyAvatarUrl, avatar)
        return SoundCloudUser(id = id, username = username, avatarUrl = avatar)
    }

    suspend fun searchCatalog(query: String, limit: Int = 25): List<SoundCloudTrackItem> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        var clientId = obtainClientId(forceRefresh = false) ?: return emptyList()
        var resp = runCatching {
            host.http(HttpRequest(withAuthQuery(searchUrl(q, clientId, limit), includeAuth = true), headers = apiHeaders(includeAuth = true)))
        }.getOrNull()

        if (resp != null && (resp.code == 401 || resp.code == 403)) {
            clientId = obtainClientId(forceRefresh = true) ?: return emptyList()
            resp = runCatching {
                host.http(HttpRequest(searchUrl(q, clientId, limit), headers = apiHeaders(includeAuth = false)))
            }.getOrNull()
        }
        if (resp == null || !resp.ok) return emptyList()
        val parsed = parseSearchTracks(resp.text)
        parsed.forEach { rememberDirectTrack(it) }
        return parsed.map { it.toPublicItem() }
    }

    /** Searches SoundCloud creators / artists (`/search/users`) by name or handle. */
    suspend fun searchArtists(query: String, limit: Int = 15): List<SoundCloudArtistItem> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        var clientId = obtainClientId(forceRefresh = false) ?: return emptyList()
        val url = "$ApiBase/search/users?q=${enc(q)}&client_id=${enc(clientId)}&limit=$limit&linked_partitioning=1"
        var resp = runCatching {
            host.http(HttpRequest(withAuthQuery(url, includeAuth = true), headers = apiHeaders(includeAuth = true)))
        }.getOrNull()

        if (resp != null && (resp.code == 401 || resp.code == 403)) {
            clientId = obtainClientId(forceRefresh = true) ?: return emptyList()
            val retryUrl = "$ApiBase/search/users?q=${enc(q)}&client_id=${enc(clientId)}&limit=$limit&linked_partitioning=1"
            resp = runCatching {
                host.http(HttpRequest(retryUrl, headers = apiHeaders(includeAuth = false)))
            }.getOrNull()
        }
        if (resp == null || !resp.ok) return emptyList()
        return parseArtistCollection(resp.text)
    }

    /** Fetches artists followed by the signed-in SoundCloud account. */
    suspend fun fetchFollowedArtists(limit: Int = 25): List<SoundCloudArtistItem> {
        if (!isUserSignedIn()) return emptyList()
        val clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true) ?: return emptyList()
        val user = currentUser()?.takeIf { it.id.isNotBlank() } ?: fetchMeInternal(clientId) ?: return emptyList()
        if (user.id.isBlank()) return emptyList()
        val url = withAuthQuery("$ApiBase/users/${enc(user.id)}/followings?client_id=${enc(clientId)}&limit=$limit&linked_partitioning=1", includeAuth = true)
        val resp = runCatching {
            host.http(HttpRequest(url, headers = apiHeaders(includeAuth = true)))
        }.getOrNull() ?: return emptyList()
        if (!resp.ok) return emptyList()
        return parseArtistCollection(resp.text)
    }

    /** Fetches full SoundCloud artist profile details along with top tracks, recent uploads, and pagination cursor. */
    suspend fun fetchArtistProfile(artistId: String, trackLimit: Int = 40): SoundCloudArtistProfile? {
        val cleanId = artistId.trim()
        if (cleanId.isEmpty()) return null
        var clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true) ?: return null

        fun fetchWithRetry(buildUrl: (String) -> String): String? {
            var resp = runCatching {
                host.http(HttpRequest(withAuthQuery(buildUrl(clientId), includeAuth = true), headers = apiHeaders(includeAuth = true)))
            }.getOrNull()
            if (resp != null && (resp.code == 401 || resp.code == 403)) {
                val refreshed = obtainClientId(forceRefresh = true) ?: return null
                clientId = refreshed
                resp = runCatching {
                    host.http(HttpRequest(buildUrl(clientId), headers = apiHeaders(includeAuth = false)))
                }.getOrNull()
            }
            return resp?.takeIf { it.ok }?.text
        }

        val userText = fetchWithRetry { cid -> "$ApiBase/users/${enc(cleanId)}?client_id=${enc(cid)}" }
        val userObj = userText?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
        val artist = userObj?.let { parseArtistObject(it) } ?: return null

        val topText = fetchWithRetry { cid ->
            "$ApiBase/users/${enc(cleanId)}/toptracks?client_id=${enc(cid)}&limit=20&linked_partitioning=1"
        }
        val recentText = fetchWithRetry { cid ->
            "$ApiBase/users/${enc(cleanId)}/tracks?client_id=${enc(cid)}&limit=$trackLimit&linked_partitioning=1"
        }

        val topSc = topText?.let { parseSearchTracks(it, allowShortTracks = true) }.orEmpty()
        val (recentSc, nextHref) = recentText?.let { parsePaginatedTracks(it, allowShortTracks = true) }
            ?: (emptyList<ScTrack>() to null)
        topSc.forEach { rememberDirectTrack(it) }
        recentSc.forEach { rememberDirectTrack(it) }

        return SoundCloudArtistProfile(
            artist = artist,
            topTracks = topSc.map { it.toPublicItem() },
            recentTracks = recentSc.map { it.toPublicItem() },
            nextTracksHref = nextHref,
        )
    }

    /** Loads the next page of an artist's tracks using SoundCloud's `next_href` pagination cursor. */
    suspend fun fetchMoreArtistTracks(nextHref: String): Pair<List<SoundCloudTrackItem>, String?> {
        val raw = nextHref.trim()
        if (!raw.startsWith("$ApiBase/")) return emptyList<SoundCloudTrackItem>() to null
        var clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true)
            ?: return emptyList<SoundCloudTrackItem>() to null

        var resp = runCatching {
            host.http(HttpRequest(withAuthQuery(appendClientId(raw, clientId), includeAuth = true), headers = apiHeaders(includeAuth = true)))
        }.getOrNull()
        if (resp != null && (resp.code == 401 || resp.code == 403)) {
            clientId = obtainClientId(forceRefresh = true) ?: return emptyList<SoundCloudTrackItem>() to null
            resp = runCatching {
                host.http(HttpRequest(appendClientId(raw, clientId), headers = apiHeaders(includeAuth = false)))
            }.getOrNull()
        }
        if (resp == null || !resp.ok) return emptyList<SoundCloudTrackItem>() to null
        val (tracks, cursor) = parsePaginatedTracks(resp.text, allowShortTracks = true)
        tracks.forEach { rememberDirectTrack(it) }
        return tracks.map { it.toPublicItem() } to cursor.takeIf { it != raw }
    }

    /**
     * Fetches the signed-in user's live chronological SoundCloud stream (newest uploads & reposts
     * from artists they follow).
     */
    suspend fun fetchStreamFeed(limit: Int = 20): List<SoundCloudTrackItem> {
        if (!isUserSignedIn()) return emptyList()
        var clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true) ?: return emptyList()
        val url = withAuthQuery(
            "$ApiBase/stream?client_id=${enc(clientId)}&limit=${(limit + 8).coerceAtMost(40)}&linked_partitioning=1",
            includeAuth = true,
        )
        var resp = runCatching {
            host.http(HttpRequest(url, headers = apiHeaders(includeAuth = true)))
        }.getOrNull()
        if (resp != null && (resp.code == 401 || resp.code == 403)) {
            clientId = obtainClientId(forceRefresh = true) ?: return emptyList()
            val retryUrl = withAuthQuery(
                "$ApiBase/stream?client_id=${enc(clientId)}&limit=${(limit + 8).coerceAtMost(40)}&linked_partitioning=1",
                includeAuth = true,
            )
            resp = runCatching {
                host.http(HttpRequest(retryUrl, headers = apiHeaders(includeAuth = true)))
            }.getOrNull()
        }
        if (resp == null || !resp.ok) return emptyList()
        val root = runCatching { json.parseToJsonElement(resp.text) as? JsonObject }.getOrNull() ?: return emptyList()
        val collection = root["collection"] as? JsonArray ?: return emptyList()

        val result = LinkedHashMap<String, SoundCloudTrackItem>()
        val missingIds = mutableListOf<String>()
        for (element in collection) {
            if (result.size >= limit) break
            val entry = element as? JsonObject ?: continue
            val directTrack = entry["track"] as? JsonObject
            if (directTrack != null) {
                parseTrackObject(directTrack, allowShortTracks = true)?.let { scTrack ->
                    rememberDirectTrack(scTrack)
                    result.putIfAbsent(scTrack.catalog.id, scTrack.toPublicItem())
                }
                continue
            }
            val playlistObj = entry["playlist"] as? JsonObject ?: continue
            val plTracks = playlistObj["tracks"] as? JsonArray ?: continue
            for (tElem in plTracks.take(4)) {
                if (result.size >= limit) break
                val tObj = tElem as? JsonObject ?: continue
                val tid = (tObj["id"] as? JsonPrimitive)?.contentOrNull ?: continue
                if (tid in result) continue
                if (tObj["title"] != null && tObj["media"] is JsonObject) {
                    parseTrackObject(tObj, allowShortTracks = true)?.let { scTrack ->
                        rememberDirectTrack(scTrack)
                        result.putIfAbsent(scTrack.catalog.id, scTrack.toPublicItem())
                    }
                } else if (missingIds.size < 20) {
                    missingIds += tid
                }
            }
        }
        if (result.size < limit && missingIds.isNotEmpty()) {
            val hydrated = hydrateTracks(missingIds, clientId)
            for (tid in missingIds) {
                if (result.size >= limit) break
                hydrated[tid]?.let { result.putIfAbsent(tid, it.toPublicItem()) }
            }
        }
        return result.values.take(limit)
    }

    /**
     * Fetches SoundCloud's live daily-updated Discover shelves (`/mixed-selections`:
     * New & Hot, Buzzing, Fresh Pressed, and personalized "The Upload" / "Daily Drops" when signed in).
     */
    suspend fun fetchMixedSelections(
        limitPerShelf: Int = 14,
        maxShelves: Int = 3,
    ): List<SoundCloudSelectionShelf> {
        var clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true) ?: return emptyList()
        val url = withAuthQuery(
            "$ApiBase/mixed-selections?variant_ids=&client_id=${enc(clientId)}&limit=10",
            includeAuth = true,
        )
        var resp = runCatching {
            host.http(HttpRequest(url, headers = apiHeaders(includeAuth = true)))
        }.getOrNull()
        if (resp != null && (resp.code == 401 || resp.code == 403)) {
            clientId = obtainClientId(forceRefresh = true) ?: return emptyList()
            val retryUrl = "$ApiBase/mixed-selections?variant_ids=&client_id=${enc(clientId)}&limit=10"
            resp = runCatching {
                host.http(HttpRequest(retryUrl, headers = apiHeaders(includeAuth = false)))
            }.getOrNull()
        }
        if (resp == null || !resp.ok) return emptyList()
        val root = runCatching { json.parseToJsonElement(resp.text) as? JsonObject }.getOrNull() ?: return emptyList()
        val selections = root["collection"] as? JsonArray ?: return emptyList()

        val shelves = mutableListOf<SoundCloudSelectionShelf>()
        val seenTrackIds = HashSet<String>()
        for ((selIdx, selElem) in selections.withIndex()) {
            if (shelves.size >= maxShelves) break
            val selObj = selElem as? JsonObject ?: continue
            val title = selObj.string("title")?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val subtitle = selObj.string("description")?.trim()?.takeIf { it.isNotEmpty() } ?: "SoundCloud Discover"
            val selId = selObj.string("id")?.takeIf { it.isNotBlank() } ?: "sel_$selIdx"
            val itemsObj = selObj["items"] as? JsonObject ?: continue
            val itemsCol = itemsObj["collection"] as? JsonArray ?: continue

            val orderedIds = mutableListOf<String>()
            val fullById = HashMap<String, ScTrack>()
            val missingIds = mutableListOf<String>()

            for (itemElem in itemsCol) {
                if (orderedIds.size >= limitPerShelf) break
                val itemObj = itemElem as? JsonObject ?: continue
                val kind = itemObj.string("kind").orEmpty()
                if (kind == "track") {
                    parseTrackObject(itemObj)?.let { parsed ->
                        if (seenTrackIds.add(parsed.catalog.id)) {
                            rememberDirectTrack(parsed)
                            fullById[parsed.catalog.id] = parsed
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
                    val cached = directTracks[tid]
                    if (cached != null) {
                        fullById[tid] = cached
                    } else if (tObj["title"] != null && tObj["media"] is JsonObject) {
                        parseTrackObject(tObj)?.let { parsed ->
                            rememberDirectTrack(parsed)
                            fullById[tid] = parsed
                        }
                    } else if (missingIds.size < 25) {
                        missingIds += tid
                    }
                }
            }

            if (missingIds.isNotEmpty()) {
                fullById.putAll(hydrateTracks(missingIds, clientId))
            }
            val tracks = orderedIds.mapNotNull { fullById[it]?.toPublicItem() }.take(limitPerShelf)
            if (tracks.size >= 3) {
                shelves += SoundCloudSelectionShelf(
                    id = selId,
                    subtitle = subtitle,
                    title = title,
                    tracks = tracks,
                )
            }
        }
        return shelves
    }

    /**
     * Searches recently uploaded tracks using SoundCloud's `filter.created_at` (`last_week`, `last_month`, `last_year`)
     * so home shelves show fresh new uploads instead of decade-old all-time hits.
     */
    suspend fun fetchRecentTracks(
        query: String,
        createdAt: String = "last_month",
        limit: Int = 14,
        offset: Int = 0,
    ): List<SoundCloudTrackItem> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        var clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true) ?: return emptyList()

        val windows = listOf(createdAt, "last_month", "last_year", "").distinct()
        for (window in windows) {
            val filterPart = if (window.isNotBlank()) "&filter.created_at=${enc(window)}" else ""
            val url = "$ApiBase/search/tracks?q=${enc(clean)}$filterPart&client_id=${enc(clientId)}&limit=$limit&offset=$offset&linked_partitioning=1"
            var resp = runCatching {
                host.http(HttpRequest(withAuthQuery(url, includeAuth = true), headers = apiHeaders(includeAuth = true)))
            }.getOrNull()
            if (resp != null && (resp.code == 401 || resp.code == 403)) {
                clientId = obtainClientId(forceRefresh = true) ?: return emptyList()
                val retryUrl = "$ApiBase/search/tracks?q=${enc(clean)}$filterPart&client_id=${enc(clientId)}&limit=$limit&offset=$offset&linked_partitioning=1"
                resp = runCatching {
                    host.http(HttpRequest(retryUrl, headers = apiHeaders(includeAuth = false)))
                }.getOrNull()
            }
            if (resp != null && resp.ok) {
                val tracks = parseSearchTracks(resp.text)
                if (tracks.isNotEmpty()) {
                    tracks.forEach { rememberDirectTrack(it) }
                    return tracks.map { it.toPublicItem() }
                }
            }
        }
        return emptyList()
    }

    suspend fun fetchTrendingTracks(limit: Int = 25, refreshSeed: Int = 0): List<SoundCloudTrackItem> {
        var clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true) ?: return emptyList()
        val offset = (refreshSeed % 3) * limit
        // Prefer `kind=trending` (New & Hot — weekly fresh tracks) over stale `kind=top`
        for (kind in listOf("trending", "top")) {
            val chartsUrl = withAuthQuery(
                "$ApiBase/charts?kind=$kind&genre=soundcloud%3Agenres%3Aall-music&high_tier_only=false&limit=$limit&offset=$offset&client_id=${enc(clientId)}",
                includeAuth = true,
            )
            var resp = runCatching {
                host.http(HttpRequest(chartsUrl, headers = apiHeaders(includeAuth = true)))
            }.getOrNull()

            if (resp != null && (resp.code == 401 || resp.code == 403)) {
                clientId = obtainClientId(forceRefresh = true) ?: return emptyList()
                val retryUrl = "$ApiBase/charts?kind=$kind&genre=soundcloud%3Agenres%3Aall-music&high_tier_only=false&limit=$limit&offset=$offset&client_id=${enc(clientId)}"
                resp = runCatching {
                    host.http(HttpRequest(retryUrl, headers = apiHeaders(includeAuth = false)))
                }.getOrNull()
            }

            val chartTracks = if (resp != null && resp.ok) parseNestedTracks(resp.text) else emptyList()
            if (chartTracks.isNotEmpty()) {
                chartTracks.forEach { rememberDirectTrack(it) }
                return chartTracks.map { it.toPublicItem() }
            }
        }
        // Fallback when regional charts endpoint is restricted: fetch genuinely new uploads from the last week/month
        val recentQueries = listOf("remix", "vpop", "viral", "new music")
        val pickedQuery = recentQueries[refreshSeed.coerceAtLeast(0) % recentQueries.size]
        return fetchRecentTracks(
            query = pickedQuery,
            createdAt = "last_week",
            limit = limit,
            offset = (refreshSeed % 4) * 10,
        )
    }

    /** Fetches weekly trending SoundCloud charts (`kind=trending`) for a genre slug, falling back to recent uploads search. */
    suspend fun fetchGenreTracks(
        genreSlug: String?,
        fallbackQuery: String,
        limit: Int = 14,
        refreshSeed: Int = 0,
    ): List<SoundCloudTrackItem> {
        val offset = (refreshSeed % 3) * limit
        if (!genreSlug.isNullOrBlank()) {
            var clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true)
            if (clientId != null) {
                for (kind in listOf("trending", "top")) {
                    val activeClientId = clientId ?: break
                    val url = withAuthQuery(
                        "$ApiBase/charts?kind=$kind&genre=soundcloud%3Agenres%3A${enc(genreSlug)}&high_tier_only=false&limit=$limit&offset=$offset&client_id=${enc(activeClientId)}",
                        includeAuth = true,
                    )
                    var resp = runCatching {
                        host.http(HttpRequest(url, headers = apiHeaders(includeAuth = true)))
                    }.getOrNull()
                    if (resp != null && (resp.code == 401 || resp.code == 403)) {
                        val refreshed = obtainClientId(forceRefresh = true)
                        clientId = refreshed
                        if (refreshed != null) {
                            val retryUrl = "$ApiBase/charts?kind=$kind&genre=soundcloud%3Agenres%3A${enc(genreSlug)}&high_tier_only=false&limit=$limit&offset=$offset&client_id=${enc(refreshed)}"
                            resp = runCatching {
                                host.http(HttpRequest(retryUrl, headers = apiHeaders(includeAuth = false)))
                            }.getOrNull()
                        }
                    }
                    if (resp != null && resp.ok) {
                        val tracks = parseNestedTracks(resp.text)
                        if (tracks.isNotEmpty()) {
                            tracks.forEach { rememberDirectTrack(it) }
                            return tracks.map { it.toPublicItem() }
                        }
                    }
                }
            }
        }
        return fetchRecentTracks(
            query = fallbackQuery,
            createdAt = "last_month",
            limit = limit,
            offset = (refreshSeed % 4) * 10,
        )
    }

    suspend fun fetchLikedTracks(limit: Int = 40): List<SoundCloudTrackItem> {
        if (!isUserSignedIn()) return emptyList()
        val clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true) ?: return emptyList()
        val user = currentUser()?.takeIf { it.id.isNotBlank() } ?: fetchMeInternal(clientId) ?: return emptyList()
        if (user.id.isBlank()) return emptyList()
        val url = withAuthQuery("$ApiBase/users/${enc(user.id)}/track_likes?client_id=${enc(clientId)}&limit=$limit&linked_partitioning=1", includeAuth = true)
        val resp = runCatching {
            host.http(HttpRequest(url, headers = apiHeaders(includeAuth = true)))
        }.getOrNull() ?: return emptyList()
        if (!resp.ok) return emptyList()
        val parsed = parseNestedTracks(resp.text, allowShortTracks = true)
        parsed.forEach { rememberDirectTrack(it) }
        return parsed.map { it.toPublicItem() }
    }

    /** Fetches paginated liked tracks for saving into Mochy's database. */
    suspend fun fetchAllLikedTracks(maxTracks: Int = 500): List<SoundCloudTrackItem> {
        if (!isUserSignedIn()) return emptyList()
        val clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true) ?: return emptyList()
        val user = currentUser()?.takeIf { it.id.isNotBlank() } ?: fetchMeInternal(clientId) ?: return emptyList()
        if (user.id.isBlank()) return emptyList()

        val collected = LinkedHashMap<String, SoundCloudTrackItem>()
        var nextUrl: String? = "$ApiBase/users/${enc(user.id)}/track_likes?client_id=${enc(clientId)}&limit=50&linked_partitioning=1"
        var page = 0

        while (nextUrl != null && page < 10 && collected.size < maxTracks) {
            if (page > 0) delay(120)
            val requestUrl = withAuthQuery(appendClientId(nextUrl, clientId), includeAuth = true)
            val resp = runCatching {
                host.http(HttpRequest(requestUrl, headers = apiHeaders(includeAuth = true)))
            }.getOrNull() ?: break
            if (!resp.ok) break

            val root = runCatching { json.parseToJsonElement(resp.text) as? JsonObject }.getOrNull() ?: break
            val collection = root["collection"] as? JsonArray ?: break
            for (element in collection) {
                val wrapper = element as? JsonObject ?: continue
                val trackObj = (wrapper["track"] as? JsonObject) ?: wrapper
                val scTrack = parseTrackObject(trackObj, allowShortTracks = true) ?: continue
                rememberDirectTrack(scTrack)
                if (scTrack.catalog.id !in collected) {
                    collected[scTrack.catalog.id] = scTrack.toPublicItem()
                    if (collected.size >= maxTracks) break
                }
            }

            val rawNext = root.string("next_href")?.takeIf { it.startsWith("$ApiBase/") }
            nextUrl = if (rawNext != null && rawNext != nextUrl) rawNext else null
            page++
        }
        return collected.values.toList()
    }

    /** Fetches the signed-in user's owned & liked playlists, hydrating any stub track IDs. */
    suspend fun fetchUserPlaylists(maxPlaylists: Int = 50): List<SoundCloudPlaylistItem> {
        if (!isUserSignedIn()) return emptyList()
        val clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true) ?: return emptyList()
        val user = currentUser()?.takeIf { it.id.isNotBlank() } ?: fetchMeInternal(clientId) ?: return emptyList()
        if (user.id.isBlank()) return emptyList()

        val playlistsById = LinkedHashMap<String, SoundCloudPlaylistItem>()
        val primaryUrl = "$ApiBase/users/${enc(user.id)}/playlists/liked_and_owned?client_id=${enc(clientId)}&limit=50&linked_partitioning=1"
        val fallbackUrl = "$ApiBase/users/${enc(user.id)}/playlists?client_id=${enc(clientId)}&limit=50&linked_partitioning=1"

        var nextUrl: String? = primaryUrl
        var usedFallback = false
        var page = 0

        while (nextUrl != null && page < 4 && playlistsById.size < maxPlaylists) {
            if (page > 0) delay(120)
            val requestUrl = withAuthQuery(appendClientId(nextUrl, clientId), includeAuth = true)
            var resp = runCatching {
                host.http(HttpRequest(requestUrl, headers = apiHeaders(includeAuth = true)))
            }.getOrNull()

            if ((resp == null || !resp.ok) && page == 0 && !usedFallback) {
                usedFallback = true
                delay(120)
                val fbRequestUrl = withAuthQuery(fallbackUrl, includeAuth = true)
                resp = runCatching {
                    host.http(HttpRequest(fbRequestUrl, headers = apiHeaders(includeAuth = true)))
                }.getOrNull()
            }
            if (resp == null || !resp.ok) break

            val root = runCatching { json.parseToJsonElement(resp.text) as? JsonObject }.getOrNull() ?: break
            val collection = root["collection"] as? JsonArray ?: break
            for (element in collection) {
                if (playlistsById.size >= maxPlaylists) break
                val wrapper = element as? JsonObject ?: continue
                val plObj = (wrapper["playlist"] as? JsonObject) ?: wrapper
                if (plObj.string("kind") != "playlist" && plObj["tracks"] !is JsonArray) continue

                val playlistId = (plObj["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
                if (playlistId in playlistsById) continue
                val title = plObj.string("title")?.trim()?.takeIf { it.isNotEmpty() } ?: continue

                val entries = (plObj["tracks"] as? JsonArray).orEmpty()
                val fullById = HashMap<String, ScTrack>()
                val orderedIds = mutableListOf<String>()
                val missingIds = mutableListOf<String>()

                for (entry in entries) {
                    val tObj = entry as? JsonObject ?: continue
                    val tid = (tObj["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
                    orderedIds += tid
                    val cached = directTracks[tid]
                    if (cached != null) {
                        fullById[tid] = cached
                    } else if (tObj["title"] != null && tObj["media"] is JsonObject) {
                        parseTrackObject(tObj, allowShortTracks = true)?.let { parsed ->
                            rememberDirectTrack(parsed)
                            fullById[tid] = parsed
                        }
                    } else if (tid !in missingIds) {
                        missingIds += tid
                    }
                }

                if (missingIds.isNotEmpty()) {
                    fullById.putAll(hydrateTracks(missingIds, clientId))
                }

                val tracks = orderedIds.distinct().mapNotNull { fullById[it]?.toPublicItem() }
                if (tracks.isEmpty()) continue

                val plUser = plObj["user"] as? JsonObject
                val artwork = upgradeArtwork(plObj.string("artwork_url"))
                    ?: tracks.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl

                playlistsById[playlistId] = SoundCloudPlaylistItem(
                    id = playlistId,
                    title = title,
                    artworkUrl = artwork,
                    permalinkUrl = plObj.string("permalink_url"),
                    authorName = plUser?.string("username")?.takeIf { it.isNotBlank() }
                        ?: plUser?.string("full_name")?.takeIf { it.isNotBlank() },
                    authorAvatarUrl = upgradeArtwork(plUser?.string("avatar_url")),
                    authorProfileUrl = plUser?.string("permalink_url"),
                    tracks = tracks,
                )
            }

            val rawNext = root.string("next_href")?.takeIf { it.startsWith("$ApiBase/") }
            nextUrl = if (rawNext != null && rawNext != nextUrl) rawNext else null
            page++
        }
        return playlistsById.values.toList()
    }

    private suspend fun hydrateTracks(ids: List<String>, clientId: String): Map<String, ScTrack> {
        val hydrated = HashMap<String, ScTrack>(ids.size)
        for ((chunkIdx, chunk) in ids.distinct().chunked(50).withIndex()) {
            if (chunkIdx > 0) delay(120)
            val url = withAuthQuery(
                "$ApiBase/tracks?ids=${enc(chunk.joinToString(","))}&client_id=${enc(clientId)}",
                includeAuth = true,
            )
            val resp = runCatching {
                host.http(HttpRequest(url, headers = apiHeaders(includeAuth = true)))
            }.getOrNull() ?: continue
            if (!resp.ok) continue
            val arr = runCatching { json.parseToJsonElement(resp.text) as? JsonArray }.getOrNull() ?: continue
            for (elem in arr) {
                val obj = elem as? JsonObject ?: continue
                val parsed = parseTrackObject(obj, allowShortTracks = true) ?: continue
                rememberDirectTrack(parsed)
                hydrated[parsed.catalog.id] = parsed
            }
        }
        return hydrated
    }

    /** Direct playback by SoundCloud track ID (used by the dedicated SoundCloud hub screen). */
    suspend fun resolveDirectTrackId(scTrackId: String, picks: Map<String, String>): ResolveResult {
        var clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true)
            ?: return ResolveResult.Unavailable("SoundCloud client_id unavailable")

        val scTrack = directTracks[scTrackId] ?: run {
            val url = withAuthQuery("$ApiBase/tracks/${enc(scTrackId)}?client_id=${enc(clientId)}", includeAuth = true)
            var resp = runCatching { host.http(HttpRequest(url, headers = apiHeaders(includeAuth = true))) }.getOrNull()
            if (resp != null && (resp.code == 401 || resp.code == 403)) {
                clientId = obtainClientId(forceRefresh = true)
                    ?: return ResolveResult.Unavailable("SoundCloud client_id unavailable")
                val retryUrl = "$ApiBase/tracks/${enc(scTrackId)}?client_id=${enc(clientId)}"
                resp = runCatching { host.http(HttpRequest(retryUrl, headers = apiHeaders(includeAuth = false))) }.getOrNull()
            }
            if (resp == null || !resp.ok) return ResolveResult.NotFound("SoundCloud track $scTrackId unavailable")
            val obj = runCatching { json.parseToJsonElement(resp.text) as? JsonObject }.getOrNull()
                ?: return ResolveResult.NotFound("Invalid SoundCloud track response")
            parseTrackDetailsObject(obj)?.let { rememberTrackDetails("id:$scTrackId", it) }
            parseTrackObject(obj, allowShortTracks = true)?.also { rememberDirectTrack(it) }
                ?: return ResolveResult.NotFound("SoundCloud track $scTrackId not streamable")
        }

        val pick = picks[ChoiceQuality] ?: OptionAuto
        val ordered = orderTranscodings(scTrack.transcodings, pick)
        for (transcoding in ordered) {
            val resolvedUrl = resolveTranscodingUrl(transcoding.url, clientId, scTrack.trackAuthorization)
                ?: continue
            return ResolveResult.Found(buildSourceStream(scTrack, transcoding, resolvedUrl, confidence = 1.0f))
        }
        directTracks.remove(scTrackId)
        return ResolveResult.Unavailable("Could not resolve SoundCloud stream URL")
    }

    /**
     * Fetches rich song metadata (description, genres, release date, album, writers, label,
     * engagement counts, permalink, and artist avatar) from SoundCloud API v2.
     *
     * Uses direct `/tracks/{id}` when [scTrackId] is known, otherwise matches by title/artist
     * via `/search/tracks` using [TrackMatcher]. Results and misses are cached in memory.
     */
    suspend fun fetchTrackDetails(
        scTrackId: String?,
        title: String,
        artist: String,
        durationSec: Int? = null,
    ): SoundCloudTrackDetails? {
        val cleanId = scTrackId?.trim()?.takeIf { it.isNotEmpty() }
        val cacheKey = if (cleanId != null) {
            "id:$cleanId"
        } else {
            val cleanTitle = title.trim()
            if (cleanTitle.isEmpty()) return null
            "q:${cleanTitle.lowercase()}|${artist.trim().lowercase()}"
        }
        trackDetailsCache[cacheKey]?.let { return it }
        val missedAt = trackDetailsMisses[cacheKey]
        if (missedAt != null && System.currentTimeMillis() - missedAt < MissMemoryMs) return null

        var clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true)
            ?: return null

        val found: SoundCloudTrackDetails? = if (cleanId != null) {
            val url = withAuthQuery("$ApiBase/tracks/${enc(cleanId)}?client_id=${enc(clientId)}", includeAuth = true)
            var resp = runCatching { host.http(HttpRequest(url, headers = apiHeaders(includeAuth = true))) }.getOrNull()
            if (resp != null && (resp.code == 401 || resp.code == 403)) {
                clientId = obtainClientId(forceRefresh = true) ?: return null
                val retryUrl = "$ApiBase/tracks/${enc(cleanId)}?client_id=${enc(clientId)}"
                resp = runCatching { host.http(HttpRequest(retryUrl, headers = apiHeaders(includeAuth = false))) }.getOrNull()
            }
            val obj = resp?.takeIf { it.ok }
                ?.let { runCatching { json.parseToJsonElement(it.text) as? JsonObject }.getOrNull() }
            obj?.let(::parseTrackDetailsObject)
        } else {
            val searchQuery = "${TrackMatcher.core(title)} $artist".trim()
            if (searchQuery.isBlank()) return null
            var resp = runCatching {
                host.http(
                    HttpRequest(
                        withAuthQuery(searchUrl(searchQuery, clientId, 8), includeAuth = true),
                        headers = apiHeaders(includeAuth = true),
                    ),
                )
            }.getOrNull()
            if (resp != null && (resp.code == 401 || resp.code == 403)) {
                clientId = obtainClientId(forceRefresh = true) ?: return null
                resp = runCatching {
                    host.http(HttpRequest(searchUrl(searchQuery, clientId, 8), headers = apiHeaders(includeAuth = false)))
                }.getOrNull()
            }
            val root = resp?.takeIf { it.ok }
                ?.let { runCatching { json.parseToJsonElement(it.text) as? JsonObject }.getOrNull() }
            val collection = root?.get("collection") as? JsonArray ?: return null
            val candidates = collection.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val details = parseTrackDetailsObject(obj) ?: return@mapNotNull null
                val durationMs = (obj["duration"] as? JsonPrimitive)?.longOrNull ?: 0L
                details to CatalogTrack(
                    id = details.trackId,
                    title = details.title,
                    artist = details.artist,
                    album = details.album,
                    durationMs = durationMs,
                )
            }
            val queryObj = TrackQuery(
                title = title,
                artists = if (artist.isBlank()) emptyList() else listOf(artist),
                durationMs = durationSec?.takeIf { it > 0 }?.times(1000L),
            )
            TrackMatcher.ranked(queryObj, candidates.map { it.second }).firstOrNull()
                ?.let { scored -> candidates.firstOrNull { it.second === scored.track }?.first }
                ?: candidates.firstOrNull { looseTitleMatch(title, it.first.title) }?.first
        }

        if (found != null) {
            rememberTrackDetails(cacheKey, found)
            found.artistId?.let { aid ->
                found.artistAvatarUrl?.let { avatar -> rememberArtistAvatar(aid, avatar) }
            }
        } else {
            if (trackDetailsMisses.size >= MaxCacheEntries) trackDetailsMisses.clear()
            trackDetailsMisses[cacheKey] = System.currentTimeMillis()
        }
        return found
    }

    /** Instant in-memory SoundCloud public URL lookup for a known SoundCloud track ID. */
    fun cachedTrackPermalink(scTrackId: String): String? {
        val cleanId = scTrackId.trim().takeIf { it.isNotEmpty() } ?: return null
        return trackPermalinks[cleanId]
            ?: directTracks[cleanId]?.permalinkUrl
            ?: trackDetailsCache["id:$cleanId"]?.permalinkUrl
    }

    /** Resolves a track's SoundCloud public URL (cached first, then direct ID or smart search match). */
    suspend fun resolveTrackPermalink(
        scTrackId: String?,
        title: String,
        artist: String,
        durationSec: Int? = null,
    ): String? {
        scTrackId?.let { cachedTrackPermalink(it) }?.let { return it }
        val details = fetchTrackDetails(scTrackId, title, artist, durationSec) ?: return null
        val url = details.permalinkUrl?.takeIf { it.startsWith("http") } ?: return null
        rememberTrackPermalink(details.trackId, url)
        return url
    }

    /** Cached avatar lookup for SoundCloud user/artist IDs (used in SongDetailsSheet & SongAboutLoader). */
    suspend fun fetchArtistAvatar(scArtistId: String): String? {
        val cleanId = scArtistId.trim().takeIf { it.isNotEmpty() } ?: return null
        artistAvatarCache[cleanId]?.let { return it }
        var clientId = obtainClientId(forceRefresh = false) ?: obtainClientId(forceRefresh = true) ?: return null
        val url = withAuthQuery("$ApiBase/users/${enc(cleanId)}?client_id=${enc(clientId)}", includeAuth = true)
        var resp = runCatching { host.http(HttpRequest(url, headers = apiHeaders(includeAuth = true))) }.getOrNull()
        if (resp != null && (resp.code == 401 || resp.code == 403)) {
            clientId = obtainClientId(forceRefresh = true) ?: return null
            val retryUrl = "$ApiBase/users/${enc(cleanId)}?client_id=${enc(clientId)}"
            resp = runCatching { host.http(HttpRequest(retryUrl, headers = apiHeaders(includeAuth = false))) }.getOrNull()
        }
        val obj = resp?.takeIf { it.ok }
            ?.let { runCatching { json.parseToJsonElement(it.text) as? JsonObject }.getOrNull() }
            ?: return null
        val avatar = upgradeArtwork(obj.string("avatar_url")) ?: return null
        rememberArtistAvatar(cleanId, avatar)
        return avatar
    }

    private fun parseTrackDetailsObject(obj: JsonObject): SoundCloudTrackDetails? {
        if (obj.string("kind") != "track") return null
        val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val title = obj.string("title")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val user = obj["user"] as? JsonObject
        val publisher = obj["publisher_metadata"] as? JsonObject
        val artist = publisher?.string("artist")?.trim()?.takeIf { it.isNotEmpty() }
            ?: user?.string("username")?.trim()?.takeIf { it.isNotEmpty() }
            ?: "SoundCloud"
        val artistId = (user?.get("id") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        val artistAvatar = upgradeArtwork(user?.string("avatar_url"))
        val album = publisher?.string("album_title")?.trim()?.takeIf { it.isNotEmpty() }

        val primaryGenre = obj.string("genre")?.trim()?.takeIf { it.isNotEmpty() }
        val parsedTags = parseSoundCloudTagList(obj.string("tag_list"))
        val genres = buildList {
            if (primaryGenre != null) add(primaryGenre)
            parsedTags.forEach { tag ->
                if (none { it.equals(tag, ignoreCase = true) }) add(tag)
            }
        }.take(3)

        val rawDate = obj.string("release_date")?.takeIf { it.isNotBlank() }
            ?: obj.string("display_date")?.takeIf { it.isNotBlank() }
            ?: obj.string("created_at")?.takeIf { it.isNotBlank() }
        val isoDate = rawDate?.take(10)?.takeIf { it.length == 10 && it[4] == '-' && it[7] == '-' }

        val writers = publisher?.string("writer_composer")
            ?.split(',', '/', ';')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

        val label = obj.string("label_name")?.trim()?.takeIf { it.isNotEmpty() }
            ?: publisher?.string("publisher")?.trim()?.takeIf { it.isNotEmpty() }
            ?: publisher?.string("p_line")?.trim()?.takeIf { it.isNotEmpty() }

        val description = obj.string("description")?.trim()?.takeIf { it.isNotEmpty() }
        val permalink = obj.string("permalink_url")?.takeIf { it.startsWith("http") }
        val plays = (obj["playback_count"] as? JsonPrimitive)?.longOrNull ?: 0L
        val likes = (obj["likes_count"] as? JsonPrimitive)?.longOrNull
            ?: (obj["favoritings_count"] as? JsonPrimitive)?.longOrNull ?: 0L
        val reposts = (obj["reposts_count"] as? JsonPrimitive)?.longOrNull ?: 0L
        val comments = (obj["comment_count"] as? JsonPrimitive)?.longOrNull ?: 0L

        return SoundCloudTrackDetails(
            trackId = id,
            title = title,
            artist = artist,
            artistId = artistId,
            artistAvatarUrl = artistAvatar,
            album = album,
            genres = genres,
            releaseDate = isoDate,
            description = description,
            writers = writers,
            label = label,
            permalinkUrl = permalink,
            playbackCount = plays,
            likesCount = likes,
            repostsCount = reposts,
            commentCount = comments,
        )
    }

    private fun parseSoundCloudTagList(raw: String?): List<String> {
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

    private fun rememberTrackDetails(key: String, value: SoundCloudTrackDetails) {
        if (trackDetailsCache.size >= MaxCacheEntries) trackDetailsCache.clear()
        trackDetailsCache[key] = value
        value.permalinkUrl?.takeIf { it.startsWith("http") }?.let { rememberTrackPermalink(value.trackId, it) }
    }

    private fun rememberTrackPermalink(trackId: String, permalinkUrl: String) {
        if (trackPermalinks.size >= MaxCacheEntries) trackPermalinks.clear()
        trackPermalinks[trackId] = permalinkUrl
    }

    private fun rememberArtistAvatar(artistId: String, avatarUrl: String) {
        if (artistAvatarCache.size >= MaxCacheEntries) artistAvatarCache.clear()
        artistAvatarCache[artistId] = avatarUrl
    }

    override suspend fun resolve(track: TrackQuery, picks: Map<String, String>): ResolveResult =
        diagnose(track, picks) {}

    override suspend fun diagnose(
        track: TrackQuery,
        picks: Map<String, String>,
        report: (DiagnosticStep) -> Unit,
    ): ResolveResult {
        val key = "${track.title}|${track.artists.joinToString(",")}"
        val missedAt = misses[key]
        if (missedAt != null && System.currentTimeMillis() - missedAt < MissMemoryMs) {
            report(DiagnosticStep("Tìm bài hát", false, "Không tìm thấy trên SoundCloud"))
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

            // Refresh client_id once if SoundCloud rotated it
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
                rememberMiss(key)
                report(DiagnosticStep("Tìm bài hát", false, "Không có bản phát đầy đủ cho “${track.title}”"))
                return ResolveResult.NotFound("No matching full track on SoundCloud")
            }
            rememberMatch(key, best)
            best
        }
        report(DiagnosticStep("Tìm bài hát", true, "${scTrack.catalog.title} · ${scTrack.catalog.artist}"))

        report(DiagnosticStep("Lấy luồng phát", null, "Đang mở luồng SoundCloud…"))
        val pick = picks[ChoiceQuality] ?: OptionAuto
        val orderedTranscodings = orderTranscodings(scTrack.transcodings, pick)
        for (transcoding in orderedTranscodings) {
            val resolvedUrl = resolveTranscodingUrl(transcoding.url, clientId!!, scTrack.trackAuthorization)
                ?: continue
            val stream = buildSourceStream(
                scTrack = scTrack,
                transcoding = transcoding,
                resolvedUrl = resolvedUrl,
                confidence = TrackMatcher.score(track, scTrack.catalog),
            )
            report(DiagnosticStep("Lấy luồng phát", true, stream.qualityLabel))
            return ResolveResult.Found(stream)
        }

        // Cached match may have stale transcoding/auth; drop it so next attempt re-fetches fresh
        matches.remove(key)
        report(DiagnosticStep("Lấy luồng phát", false, "Không mở được luồng phát"))
        return ResolveResult.Unavailable("Could not resolve SoundCloud stream URL")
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
        val sampleRate = if (isOpus) 48_000 else 44_100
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
            sampleRateHz = sampleRate,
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
            val match = ClientIdPattern.find(jsResp.text) ?: continue
            val candidate = match.groupValues[1]
            if (candidate.length in 24..40) return candidate
        }
        return null
    }

    private fun resolveTranscodingUrl(
        transcodingUrl: String,
        clientId: String,
        trackAuthorization: String?,
    ): String? {
        val separator = if ('?' in transcodingUrl) '&' else '?'
        val baseUrl = buildString {
            append(transcodingUrl)
            append(separator)
            append("client_id=").append(enc(clientId))
            if (!trackAuthorization.isNullOrBlank()) {
                append("&track_authorization=").append(enc(trackAuthorization))
            }
        }
        var resp = runCatching {
            host.http(HttpRequest(withAuthQuery(baseUrl, includeAuth = true), headers = apiHeaders(includeAuth = true)))
        }.getOrNull()
        if (resp != null && (resp.code == 401 || resp.code == 403) && isUserSignedIn()) {
            resp = runCatching { host.http(HttpRequest(baseUrl, headers = apiHeaders(includeAuth = false))) }.getOrNull()
        }
        if (resp == null || !resp.ok) return null
        val obj = runCatching { json.parseToJsonElement(resp.text) as? JsonObject }.getOrNull() ?: return null
        return obj.string("url")?.takeIf { it.startsWith("http") }
    }

    private fun parseSearchTracks(text: String, allowShortTracks: Boolean = false): List<ScTrack> {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return emptyList()
        val collection = root["collection"] as? JsonArray ?: return emptyList()
        return collection.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            parseTrackObject(obj, allowShortTracks = allowShortTracks)
        }
    }

    private fun parsePaginatedTracks(text: String, allowShortTracks: Boolean = false): Pair<List<ScTrack>, String?> {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            ?: return emptyList<ScTrack>() to null
        val collection = root["collection"] as? JsonArray ?: return emptyList<ScTrack>() to null
        val tracks = collection.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            parseTrackObject(obj, allowShortTracks = allowShortTracks)
        }
        val nextHref = root.string("next_href")?.takeIf { it.startsWith("$ApiBase/") }
        return tracks to nextHref
    }

    private fun parseNestedTracks(text: String, allowShortTracks: Boolean = false): List<ScTrack> {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return emptyList()
        val collection = root["collection"] as? JsonArray ?: return emptyList()
        return collection.mapNotNull { element ->
            val wrapper = element as? JsonObject ?: return@mapNotNull null
            val trackObj = (wrapper["track"] as? JsonObject) ?: wrapper
            parseTrackObject(trackObj, allowShortTracks = allowShortTracks)
        }
    }

    private fun parseTrackObject(obj: JsonObject, allowShortTracks: Boolean = false): ScTrack? {
        if (obj.string("kind") != "track") return null
        val policy = obj.string("policy").orEmpty()
        // Skip 30-second Go+ previews ("SNIP") and blocked tracks ("BLOCK") unless user is signed in
        if (policy.equals("BLOCK", ignoreCase = true)) return null
        if (policy.equals("SNIP", ignoreCase = true) && !isUserSignedIn()) return null
        if ((obj["streamable"] as? JsonPrimitive)?.booleanOrNull == false) return null

        val durationMs = (obj["duration"] as? JsonPrimitive)?.longOrNull ?: 0L
        val fullDurationMs = (obj["full_duration"] as? JsonPrimitive)?.longOrNull ?: durationMs
        val minDurationMs = if (allowShortTracks) 3_000L else 15_000L
        if (durationMs < minDurationMs || (fullDurationMs > 0L && durationMs * 2 < fullDurationMs)) {
            return null
        }

        val media = obj["media"] as? JsonObject ?: return null
        val transcodingsArr = media["transcodings"] as? JsonArray ?: return null
        val transcodings = transcodingsArr.mapNotNull { tElem ->
            val tObj = tElem as? JsonObject ?: return@mapNotNull null
            if ((tObj["snipped"] as? JsonPrimitive)?.booleanOrNull == true && !isUserSignedIn()) return@mapNotNull null
            val url = tObj.string("url")?.takeIf { it.startsWith("http") } ?: return@mapNotNull null
            val format = tObj["format"] as? JsonObject ?: return@mapNotNull null
            val protocol = format.string("protocol") ?: return@mapNotNull null
            val mimeType = format.string("mime_type").orEmpty()
            if (protocol != "progressive" && protocol != "hls") return@mapNotNull null
            ScTranscoding(url = url, protocol = protocol, mimeType = mimeType)
        }
        if (transcodings.isEmpty()) return null

        val id = (obj["id"] as? JsonPrimitive)?.contentOrNull ?: return null
        val title = obj.string("title")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val user = obj["user"] as? JsonObject
        val publisher = obj["publisher_metadata"] as? JsonObject
        val artist = publisher?.string("artist")?.takeIf { it.isNotBlank() }
            ?: user?.string("username")?.takeIf { it.isNotBlank() }
            ?: "SoundCloud"
        val artistId = (user?.get("id") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        val artistAvatar = upgradeArtwork(user?.string("avatar_url"))
        val album = publisher?.string("album_title")?.takeIf { it.isNotBlank() }
        val trackAuth = obj.string("track_authorization")
        val artwork = upgradeArtwork(obj.string("artwork_url") ?: user?.string("avatar_url"))
        val plays = (obj["playback_count"] as? JsonPrimitive)?.longOrNull ?: 0L
        val permalinkUrl = obj.string("permalink_url")?.takeIf { it.startsWith("http") }
        if (permalinkUrl != null) rememberTrackPermalink(id, permalinkUrl)

        return ScTrack(
            catalog = CatalogTrack(
                id = id,
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs,
            ),
            transcodings = transcodings,
            trackAuthorization = trackAuth,
            artworkUrl = artwork,
            playbackCount = plays,
            artistId = artistId,
            artistAvatarUrl = artistAvatar,
            permalinkUrl = permalinkUrl,
        )
    }

    private fun parseArtistCollection(text: String): List<SoundCloudArtistItem> {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return emptyList()
        val collection = root["collection"] as? JsonArray ?: return emptyList()
        return collection.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            parseArtistObject(obj)
        }
    }

    private fun parseArtistObject(obj: JsonObject): SoundCloudArtistItem? {
        val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val username = obj.string("username")?.trim()?.takeIf { it.isNotEmpty() }
            ?: obj.string("full_name")?.trim()?.takeIf { it.isNotEmpty() }
            ?: obj.string("permalink")?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null
        val fullName = obj.string("full_name")?.trim()?.takeIf { it.isNotEmpty() && !it.equals(username, ignoreCase = true) }
        val avatar = upgradeArtwork(obj.string("avatar_url"))
        val visualsObj = obj["visuals"] as? JsonObject
        val visualsArr = visualsObj?.get("visuals") as? JsonArray
        val banner = visualsArr?.firstOrNull()
            ?.let { it as? JsonObject }
            ?.string("visual_url")
            ?.takeIf { it.startsWith("http") }
        val permalinkUrl = obj.string("permalink_url")?.takeIf { it.startsWith("http") }
        val followers = (obj["followers_count"] as? JsonPrimitive)?.longOrNull ?: 0L
        val tracks = ((obj["track_count"] as? JsonPrimitive)?.longOrNull ?: 0L).toInt().coerceAtLeast(0)
        val verified = (obj["verified"] as? JsonPrimitive)?.booleanOrNull == true
        val city = obj.string("city")?.trim()?.takeIf { it.isNotEmpty() }
        val description = obj.string("description")?.trim()?.takeIf { it.isNotEmpty() }
        return SoundCloudArtistItem(
            id = id,
            username = username,
            fullName = fullName,
            avatarUrl = avatar,
            bannerUrl = banner,
            permalinkUrl = permalinkUrl,
            followersCount = followers,
            trackCount = tracks,
            verified = verified,
            city = city,
            description = description,
        )
    }

    private fun upgradeArtwork(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return url
            .replace("-large.", "-t500x500.")
            .replace("-t200x200.", "-t500x500.")
    }

    private fun orderTranscodings(transcodings: List<ScTranscoding>, pick: String): List<ScTranscoding> =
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
                // Auto: prefer progressive MP3 (fast seek + offline download support), then HLS Opus, then other HLS
                when {
                    t.protocol == "progressive" -> 0
                    t.protocol == "hls" && t.mimeType.contains("opus", ignoreCase = true) -> 1
                    else -> 2
                }
            }
        }

    private fun looseTitleMatch(wantedTitle: String, candidateTitle: String): Boolean {
        val core = TrackMatcher.core(wantedTitle).lowercase().trim()
        if (core.length < 3) return false
        return candidateTitle.lowercase().contains(core)
    }

    private fun rememberMatch(key: String, value: ScTrack) {
        if (matches.size >= MaxCacheEntries) matches.clear()
        matches[key] = value
    }

    private fun rememberDirectTrack(value: ScTrack) {
        if (directTracks.size >= MaxCacheEntries) directTracks.clear()
        directTracks[value.catalog.id] = value
    }

    fun clearMissFor(track: TrackQuery) {
        val key = "${track.title}|${track.artists.joinToString(",")}"
        misses.remove(key)
    }

    private fun rememberMiss(key: String) {
        if (misses.size >= MaxCacheEntries) misses.clear()
        misses[key] = System.currentTimeMillis()
    }

    private fun markUnreachable(reason: String) {
        host.storage.set("unreachable", reason)
        host.storage.set("unreachable_at", System.currentTimeMillis().toString())
    }

    private fun oauthToken(): String? = host.storage.get(KeyOAuthToken)?.takeIf { it.isNotBlank() }

    private fun authScheme(): String = host.storage.get(KeyAuthScheme)?.takeIf { it.isNotBlank() } ?: "OAuth"

    private fun apiHeaders(includeAuth: Boolean): Map<String, String> {
        val token = if (includeAuth) oauthToken() else null
        val scheme = authScheme()
        return if (token != null && scheme != "Query") {
            baseApiHeaders + ("Authorization" to "$scheme $token")
        } else {
            baseApiHeaders
        }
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

    private fun sanitizeCandidateToken(raw: String): String? {
        val token = raw.trim().trim('"')
        if (token.length < 10) return null
        if (token.equals("null", ignoreCase = true) || token.equals("undefined", ignoreCase = true)) return null
        if (token.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) return null
        return token
    }

    private fun extractCookieToken(cookies: String): String? {
        for (pair in cookies.split(';')) {
            val key = pair.substringBefore('=').trim()
            if (key.equals("oauth_token", ignoreCase = true)) {
                val rawValue = pair.substringAfter('=', "").trim().trim('"')
                val decoded = runCatching { java.net.URLDecoder.decode(rawValue, "UTF-8") }.getOrDefault(rawValue)
                sanitizeCandidateToken(decoded)?.let { return it }
                sanitizeCandidateToken(rawValue)?.let { return it }
            }
        }
        return null
    }

    private fun searchUrl(query: String, clientId: String, limit: Int): String =
        "$ApiBase/search/tracks?q=${enc(query)}&client_id=${enc(clientId)}&limit=$limit&linked_partitioning=1"

    private fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

    private fun enc(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    private class ScTrack(
        val catalog: CatalogTrack,
        val transcodings: List<ScTranscoding>,
        val trackAuthorization: String?,
        val artworkUrl: String?,
        val playbackCount: Long,
        val artistId: String? = null,
        val artistAvatarUrl: String? = null,
        val permalinkUrl: String? = null,
    ) {
        fun toPublicItem() = SoundCloudTrackItem(
            id = catalog.id,
            title = catalog.title,
            artist = catalog.artist,
            album = catalog.album,
            durationMs = catalog.durationMs ?: 0L,
            artworkUrl = artworkUrl,
            playbackCount = playbackCount,
            artistId = artistId,
            artistAvatarUrl = artistAvatarUrl,
            permalinkUrl = permalinkUrl,
        )
    }

    private class ScTranscoding(
        val url: String,
        val protocol: String,
        val mimeType: String,
    )

    companion object {
        const val Id = "soundcloud"
        const val ChoiceQuality = "quality"
        const val OptionAuto = "auto"
        const val OptionOpus = "opus"
        const val OptionMp3 = "mp3"

        private const val KeyOAuthToken = "oauth_token"
        private const val KeyAuthScheme = "auth_scheme"
        private const val KeyUserId = "user_id"
        private const val KeyUsername = "username"
        private const val KeyAvatarUrl = "avatar_url"
        private const val KeyLastSyncedAt = "last_synced_at"
        private const val KeySyncedLikesCount = "synced_likes_count"
        private const val KeySyncedPlaylistsCount = "synced_playlists_count"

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
