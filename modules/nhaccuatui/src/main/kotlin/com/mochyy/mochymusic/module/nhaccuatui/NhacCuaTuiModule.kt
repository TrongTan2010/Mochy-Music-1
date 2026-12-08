package com.mochyy.mochymusic.module.nhaccuatui

import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.CatalogTrack
import com.mochyy.mochymusic.module.DiagnosticStep
import com.mochyy.mochymusic.module.HttpRequest
import com.mochyy.mochymusic.module.IntegrationCapability
import com.mochyy.mochymusic.module.IntegrationCategory
import com.mochyy.mochymusic.module.IntegrationSearchResult
import com.mochyy.mochymusic.module.IntegrationTrack
import com.mochyy.mochymusic.module.LyricsModule
import com.mochyy.mochymusic.module.MatchedTrack
import com.mochyy.mochymusic.module.MetadataModule
import com.mochyy.mochymusic.module.ModuleChoice
import com.mochyy.mochymusic.module.ModuleFeature
import com.mochyy.mochymusic.module.ModuleHost
import com.mochyy.mochymusic.module.ModuleInfo
import com.mochyy.mochymusic.module.NO_ACCOUNT_LABEL
import com.mochyy.mochymusic.module.ResolveResult
import com.mochyy.mochymusic.module.ServiceIntegrationModule
import com.mochyy.mochymusic.module.SourceModule
import com.mochyy.mochymusic.module.SourceStream
import com.mochyy.mochymusic.module.StreamFormat
import com.mochyy.mochymusic.module.StreamOption
import com.mochyy.mochymusic.module.TrackMatcher
import com.mochyy.mochymusic.module.TrackMetadata
import com.mochyy.mochymusic.module.TrackQuery
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

/**
 * Standalone NhacCuaTui .mochypck module:
 * - Audio streams (MP3 320 / 128 kbps free tiers, no account needed)
 * - Direct catalog search via ServiceIntegrationModule
 * - Synced Vietnamese LRC lyrics (with plain text fallback)
 * - Track metadata (genre, release date, album, publisher, high-res cover)
 */
class NhacCuaTuiModule : SourceModule, LyricsModule, MetadataModule, ServiceIntegrationModule {

    override val info = ModuleInfo(
        id = Id,
        name = "NhacCuaTui",
        version = "1.1.0",
        description = "Tìm kiếm, nghe nhạc Việt MP3 320/128 kbps, lời bài hát đồng bộ LRC và thông tin bài hát từ NhacCuaTui. Không cần tài khoản.",
        author = "TrongTan2010",
    )

    override val adds: Set<ModuleFeature> = setOf(
        ModuleFeature.AudioSource,
        ModuleFeature.Lyrics,
        ModuleFeature.Metadata,
    )

    override val integrationCapabilities: Set<IntegrationCapability> = setOf(
        IntegrationCapability.Search,
        IntegrationCapability.Playback,
    )

    private lateinit var host: ModuleHost
    private val json = Json { ignoreUnknownKeys = true }
    private val songCache = ConcurrentHashMap<String, CachedSong>()
    private val directSongs = ConcurrentHashMap<String, CachedSong>()
    private val lyricCache = ConcurrentHashMap<String, String>()
    private val lyricMisses = ConcurrentHashMap<String, Long>()
    private val searchMisses = ConcurrentHashMap<String, Long>()

    override fun attach(host: ModuleHost) {
        this.host = host
    }

    override val choices = listOf(
        ModuleChoice(
            id = ChoiceQuality,
            label = "Chất lượng NhacCuaTui",
            options = listOf(
                StreamOption(Option320, "MP3 320 kbps", "Chất lượng cao nhất (tự chuyển 128 nếu bài không có 320)"),
                StreamOption(Option128, "MP3 128 kbps", "Tiết kiệm dữ liệu di động, tải nhanh"),
            ),
        ),
    )

    override fun accountState(): AccountState {
        val reason = host.storage.get("unreachable") ?: return AccountState.SignedIn(NO_ACCOUNT_LABEL)
        val markedAt = host.storage.get("unreachable_at")?.toLongOrNull() ?: 0L
        return if (System.currentTimeMillis() - markedAt < UnreachableRetryMs) {
            AccountState.Expired(reason)
        } else {
            AccountState.SignedIn(NO_ACCOUNT_LABEL)
        }
    }

    override suspend fun verifyAccount(): AccountState {
        val resp = runCatching { host.http(HttpRequest(searchUrl("Son Tung"), headers = webHeaders)) }.getOrNull()
        return if (resp?.ok == true && parseSearchSongs(resp.text).isNotEmpty()) {
            host.storage.set("unreachable", null)
            AccountState.SignedIn("$NO_ACCOUNT_LABEL · NhacCuaTui sẵn sàng")
        } else {
            val reason = "NhacCuaTui không phản hồi (${resp?.code ?: "offline"})"
            markUnreachable(reason)
            AccountState.Expired(reason)
        }
    }

    override fun signOut() {
        trimMemory()
    }

    override fun trimMemory() {
        songCache.clear()
        directSongs.clear()
        lyricCache.clear()
        lyricMisses.clear()
        searchMisses.clear()
    }

    override suspend fun search(query: String, limit: Int): IntegrationSearchResult {
        val q = query.trim()
        if (q.isEmpty()) return IntegrationSearchResult()
        val resp = runCatching { host.http(HttpRequest(searchUrl(q), headers = webHeaders)) }.getOrNull()
            ?: return IntegrationSearchResult()
        if (!resp.ok) return IntegrationSearchResult()
        host.storage.set("unreachable", null)
        val now = System.currentTimeMillis()
        val songs = parseSearchSongs(resp.text).take(limit.coerceIn(1, 40))
        songs.forEach { song ->
            if (directSongs.size >= MaxCacheEntries) directSongs.clear()
            directSongs[song.catalog.id] = CachedSong(song, now)
        }
        return IntegrationSearchResult(
            tracks = songs.map { song ->
                IntegrationTrack(
                    id = song.catalog.id,
                    title = song.catalog.title,
                    artist = song.catalog.artist,
                    album = song.catalog.album,
                    durationMs = song.catalog.durationMs,
                    artworkUrl = song.coverUrl?.let(::upgradeCoverUrl),
                    shareUrl = "$WebBase/song/${enc(song.catalog.id)}",
                    sourceId = Id,
                )
            },
        )
    }

    override suspend fun categories(): List<IntegrationCategory> = listOf(
        IntegrationCategory("vpop", "V-Pop Thịnh hành", "Khám phá NhacCuaTui", 0xFF00B8D4, query = "nhac tre hot"),
        IntegrationCategory("ballad", "Ballad Việt", "Khám phá NhacCuaTui", 0xFF3949AB, query = "ballad viet"),
        IntegrationCategory("remix", "Remix & Vinahouse", "Khám phá NhacCuaTui", 0xFFFF5500, query = "remix viet"),
        IntegrationCategory("rapviet", "Rap Việt", "Khám phá NhacCuaTui", 0xFFE65100, query = "rap viet"),
        IntegrationCategory("bolero", "Trữ tình & Bolero", "Khám phá NhacCuaTui", 0xFF8E24AA, query = "bolero tru tinh"),
        IntegrationCategory("acoustic", "Indie & Acoustic", "Khám phá NhacCuaTui", 0xFF2E7D32, query = "indie acoustic viet"),
        IntegrationCategory("usuk", "US-UK Pop", "Nhạc Quốc tế", 0xFFC2185B, query = "us uk hit"),
        IntegrationCategory("kpop", "K-Pop", "Nhạc Quốc tế", 0xFFD81B60, query = "kpop"),
        IntegrationCategory("cpop", "Nhạc Hoa (C-Pop)", "Nhạc Quốc tế", 0xFFE53935, query = "nhac hoa"),
        IntegrationCategory("lofi", "Lo-Fi & Chill", "Nhạc Quốc tế", 0xFF00838F, query = "lofi chill"),
    )

    override suspend fun resolve(track: TrackQuery, picks: Map<String, String>): ResolveResult =
        diagnose(track, picks) {}

    override suspend fun diagnose(
        track: TrackQuery,
        picks: Map<String, String>,
        report: (DiagnosticStep) -> Unit,
    ): ResolveResult {
        val directKey = track.videoId?.takeIf { it.startsWith("svc:nhaccuatui:") }
            ?.removePrefix("svc:nhaccuatui:")
            ?.takeIf { it.isNotBlank() }

        val cacheKey = if (directKey != null) "id:$directKey" else trackKey(track)
        if (directKey == null) {
            val missedAt = searchMisses[cacheKey]
            if (missedAt != null && System.currentTimeMillis() - missedAt < MissMemoryMs) {
                report(DiagnosticStep("Tìm bài hát", false, "Không có trên NhacCuaTui"))
                return ResolveResult.NotFound("Không tìm thấy trên NhacCuaTui")
            }
        }

        report(DiagnosticStep("Tìm bài hát", null, "Đang tìm trên NhacCuaTui…"))
        var cached = if (directKey != null) directSongs[directKey] else songCache[cacheKey]
        var song = cached?.song
        if (song == null) {
            val found = if (directKey != null) {
                fetchSongDetail(directKey)?.song
            } else {
                searchBestSong(track)
            }
            if (found == null) {
                if (directKey == null) rememberMiss(searchMisses, cacheKey)
                report(DiagnosticStep("Tìm bài hát", false, "Không tìm thấy bản khớp cho “${track.title}”"))
                return ResolveResult.NotFound("Không tìm thấy bài hát phù hợp trên NhacCuaTui")
            }
            song = found
            cached = CachedSong(found, System.currentTimeMillis())
            if (directKey != null) {
                if (directSongs.size >= MaxCacheEntries) directSongs.clear()
                directSongs[directKey] = cached
            } else {
                rememberSong(cacheKey, cached)
            }
        }
        report(DiagnosticStep("Tìm bài hát", true, "${song.catalog.title} · ${song.catalog.artist}"))

        report(DiagnosticStep("Lấy luồng phát", null, "Đang chọn luồng MP3…"))
        // Refresh signed CDN URL from song detail page if the cached entry is older than 20 minutes or has no free stream
        val needsRefresh = (System.currentTimeMillis() - cached.fetchedAtMs) > StreamUrlTtlMs ||
            song.streams.none { !it.onlyVip && it.url.startsWith("http") }
        if (needsRefresh) {
            val refreshed = fetchSongDetail(song.catalog.id)?.song
            if (refreshed != null && refreshed.streams.any { !it.onlyVip && it.url.startsWith("http") }) {
                song = refreshed
                val updated = CachedSong(refreshed, System.currentTimeMillis())
                if (directKey != null) directSongs[directKey] = updated else rememberSong(cacheKey, updated)
            }
        }

        val wanted = picks[ChoiceQuality] ?: Option320
        val picked = pickStream(song.streams, wanted)
        if (picked == null) {
            report(DiagnosticStep("Lấy luồng phát", false, "Bài hát yêu cầu VIP hoặc chưa có luồng miễn phí"))
            return ResolveResult.Unavailable("NhacCuaTui chỉ có bản VIP cho bài này")
        }

        val qualityLabel = if (picked.kbps >= 320) "MP3 320" else "MP3 ${picked.kbps}"
        report(DiagnosticStep("Lấy luồng phát", true, qualityLabel))

        return ResolveResult.Found(
            SourceStream(
                url = picked.url,
                format = StreamFormat.Progressive,
                headers = streamHeaders,
                sourceLabel = "NhacCuaTui",
                qualityLabel = qualityLabel,
                codec = "MP3",
                sampleRateHz = 44_100,
                matched = MatchedTrack(
                    id = song.catalog.id,
                    title = song.catalog.title,
                    artist = song.catalog.artist,
                    album = song.catalog.album,
                    durationMs = song.catalog.durationMs,
                    confidence = TrackMatcher.score(track, song.catalog).coerceAtLeast(0.7f),
                ),
            ),
        )
    }

    override suspend fun lyrics(track: TrackQuery): String? {
        val directKey = track.videoId?.takeIf { it.startsWith("svc:nhaccuatui:") }
            ?.removePrefix("svc:nhaccuatui:")
            ?.takeIf { it.isNotBlank() }
        val cacheKey = if (directKey != null) "id:$directKey" else trackKey(track)
        lyricCache[cacheKey]?.let { return it }
        val missedAt = lyricMisses[cacheKey]
        if (missedAt != null && System.currentTimeMillis() - missedAt < MissMemoryMs) return null

        val songId = directKey ?: (songCache[cacheKey]?.song ?: searchBestSong(track)?.also {
            rememberSong(cacheKey, CachedSong(it, System.currentTimeMillis()))
        })?.catalog?.id ?: run {
            rememberMiss(lyricMisses, cacheKey)
            return null
        }

        val detail = fetchSongDetail(songId) ?: run {
            rememberMiss(lyricMisses, cacheKey)
            return null
        }

        val timedUrl = detail.timedLyricUrl
        if (!timedUrl.isNullOrBlank() && timedUrl.startsWith("http")) {
            val lrcResp = runCatching { host.http(HttpRequest(timedUrl, headers = streamHeaders)) }.getOrNull()
            if (lrcResp?.ok == true) {
                val decoded = decodeLyricPayload(lrcResp.text, detail.decryptKey)
                val cleaned = cleanLyrics(decoded)
                if (!cleaned.isNullOrBlank()) {
                    if (lyricCache.size >= MaxCacheEntries) lyricCache.clear()
                    lyricCache[cacheKey] = cleaned
                    return cleaned
                }
            }
        }

        val plain = cleanLyrics(detail.plainLyrics)
        if (!plain.isNullOrBlank()) {
            if (lyricCache.size >= MaxCacheEntries) lyricCache.clear()
            lyricCache[cacheKey] = plain
            return plain
        }

        rememberMiss(lyricMisses, cacheKey)
        return null
    }

    override suspend fun metadata(track: TrackQuery): TrackMetadata? {
        val cacheKey = trackKey(track)
        val song = songCache[cacheKey]?.song ?: searchBestSong(track)?.also {
            rememberSong(cacheKey, CachedSong(it, System.currentTimeMillis()))
        } ?: return null

        val genres = listOfNotNull(song.genre?.takeIf { it.isNotBlank() })
        val releaseDate = song.releaseEpochMs?.let(::epochMsToIsoDate)
        val cover = song.coverUrl?.let(::upgradeCoverUrl)
        val label = song.publisher?.takeIf { it.isNotBlank() }
        val album = song.catalog.album?.takeIf { it.isNotBlank() }

        if (album == null && releaseDate == null && genres.isEmpty() && label == null && cover == null) {
            return null
        }
        return TrackMetadata(
            album = album,
            releaseDate = releaseDate,
            genres = genres,
            label = label,
            coverUrl = cover,
        )
    }

    // ---- Network & Parsing ---------------------------------------------------------------------

    private fun searchBestSong(track: TrackQuery): NctSong? {
        val coreTitle = TrackMatcher.core(track.title).ifBlank { track.title.trim() }
        val leadArtist = track.artists.firstOrNull().orEmpty().trim()
        val queries = buildList {
            val combined = "$coreTitle $leadArtist".trim()
            if (combined.isNotEmpty()) add(combined)
            if (coreTitle.isNotEmpty() && !coreTitle.equals(combined, ignoreCase = true)) add(coreTitle)
        }

        for (query in queries) {
            val resp = runCatching { host.http(HttpRequest(searchUrl(query), headers = webHeaders)) }.getOrNull()
            if (resp == null) {
                markUnreachable("NhacCuaTui không phản hồi")
                return null
            }
            if (!resp.ok) continue
            host.storage.set("unreachable", null)
            val candidates = parseSearchSongs(resp.text)
            if (candidates.isEmpty()) continue

            val ranked = TrackMatcher.ranked(track, candidates.map { it.catalog })
            val best = ranked.firstOrNull()?.let { scored ->
                candidates.firstOrNull { it.catalog === scored.track }
            }
            if (best != null) return best
        }
        return null
    }

    private fun fetchSongDetail(songKey: String): NctSongDetail? {
        val url = "$WebBase/song/${enc(songKey)}"
        val resp = runCatching { host.http(HttpRequest(url, headers = webHeaders)) }.getOrNull() ?: return null
        if (!resp.ok) return null
        return parseSongDetail(resp.text, songKey)
    }

    internal fun parseSearchSongs(html: String): List<NctSong> {
        val root = extractNuxtRoot(html) as? JsonObject ?: return emptyList()
        val data = root["data"] as? JsonObject ?: return emptyList()
        val searchResult = data["search-category-result"] as? JsonObject ?: return emptyList()
        val innerData = searchResult["data"] as? JsonObject ?: searchResult
        val songsArr = innerData["songs"] as? JsonArray ?: return emptyList()
        return songsArr.mapNotNull { elem ->
            (elem as? JsonObject)?.let(::parseSongObject)
        }
    }

    internal fun parseSongDetail(html: String, songKey: String): NctSongDetail? {
        val root = extractNuxtRoot(html) as? JsonObject ?: return null
        val data = root["data"] as? JsonObject ?: return null
        val detailObj = (data["dataDetail:$songKey"] as? JsonObject)
            ?: data.entries.firstOrNull { it.key.startsWith("dataDetail:") }?.value as? JsonObject
            ?: return null

        val song = parseSongObject(detailObj) ?: return null
        val lyricObj = detailObj["LyricDetail"] as? JsonObject
        val timedUrl = lyricObj?.str("timedLyric")?.takeIf { it.startsWith("http") }
        val decryptKey = lyricObj?.str("keyDecryptLyric")?.takeIf { it.isNotBlank() }
        val plain = lyricObj?.str("content")?.takeIf { it.isNotBlank() }
        return NctSongDetail(
            song = song,
            timedLyricUrl = timedUrl,
            decryptKey = decryptKey,
            plainLyrics = plain,
        )
    }

    private fun parseSongObject(obj: JsonObject): NctSong? {
        val key = obj.str("key")?.takeIf { it.isNotBlank() } ?: return null
        val title = obj.str("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val artist = obj.str("artistName")?.trim()?.takeIf { it.isNotEmpty() }
            ?: (obj["artist"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.str("name") }
                ?.filter { it.isNotBlank() }
                ?.joinToString(", ")
                ?.takeIf { it.isNotBlank() }
            ?: "Unknown"

        val durationSec = obj.longVal("duration")?.takeIf { it in 10L..3600L }
        val durationMs = durationSec?.times(1000L)
        val album = when (val alb = obj["album"]) {
            is JsonObject -> alb.str("name")?.takeIf { it.isNotBlank() }
            is JsonArray -> (alb.firstOrNull() as? JsonObject)?.str("name")?.takeIf { it.isNotBlank() }
            else -> null
        }

        val streams = (obj["streamURL"] as? JsonArray).orEmpty().mapNotNull { elem ->
            val sObj = elem as? JsonObject ?: return@mapNotNull null
            val url = sObj.str("stream")?.takeIf { it.startsWith("http") } ?: return@mapNotNull null
            val onlyVip = (sObj["onlyVIP"] as? JsonPrimitive)?.booleanOrNull == true
            val kbps = sObj.str("type")?.filter { it.isDigit() }?.toIntOrNull() ?: 128
            NctStream(url = url, kbps = kbps, onlyVip = onlyVip)
        }

        return NctSong(
            catalog = CatalogTrack(
                id = key,
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs,
            ),
            streams = streams,
            genre = obj.str("genreName")?.trim()?.takeIf { it.isNotEmpty() },
            releaseEpochMs = obj.longVal("dateRelease")?.takeIf { it > 0L },
            publisher = obj.str("publisher")?.trim()?.takeIf { it.isNotEmpty() }
                ?: (obj["provider"] as? JsonObject)?.str("name")?.trim()?.takeIf { it.isNotEmpty() },
            coverUrl = obj.str("image")?.takeIf { it.startsWith("http") },
        )
    }

    internal fun pickStream(streams: List<NctStream>, wantedOption: String): NctStream? {
        val free = streams.filter { !it.onlyVip && it.url.startsWith("http") }
        if (free.isEmpty()) return null
        return when (wantedOption) {
            Option128 -> free.firstOrNull { it.kbps == 128 } ?: free.minByOrNull { it.kbps }
            else -> free.firstOrNull { it.kbps >= 320 } ?: free.maxByOrNull { it.kbps }
        }
    }

    /**
     * Decodes a Nuxt 3 `<script id="__NUXT_DATA__">` devalue payload into standard Kotlinx JSON.
     * In Nuxt devalue format, every container field/element is an integer index into the top-level array.
     */
    internal fun extractNuxtRoot(html: String): JsonElement? {
        val match = NuxtDataPattern.find(html) ?: return null
        val payload = match.groupValues[1].trim()
        val arr = runCatching { json.parseToJsonElement(payload) as? JsonArray }.getOrNull() ?: return null
        if (arr.isEmpty()) return null
        return resolveNuxtIndex(arr, 0, HashSet(), depth = 0)
    }

    private fun resolveNuxtIndex(
        arr: JsonArray,
        idx: Int,
        visiting: HashSet<Int>,
        depth: Int,
    ): JsonElement {
        if (depth > MaxNuxtDepth || idx < 0 || idx >= arr.size) return JsonNull
        if (!visiting.add(idx)) return JsonNull
        return try {
            val raw = arr[idx]
            when (raw) {
                is JsonPrimitive -> raw
                is JsonArray -> {
                    // Unwrap Nuxt reactive / date / empty wrappers
                    if (raw.size >= 1) {
                        val tag = (raw[0] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                        when (tag) {
                            "Reactive", "ShallowReactive", "Ref", "ShallowRef" -> {
                                val target = (raw.getOrNull(1) as? JsonPrimitive)?.intOrNull
                                return if (target != null) resolveNuxtIndex(arr, target, visiting, depth + 1) else JsonNull
                            }
                            "Date" -> return raw.getOrNull(1) ?: JsonNull
                            "Set", "EmptyRef", "EmptyShallowRef", "Undefined", "Null" -> return JsonNull
                        }
                    }
                    JsonArray(
                        raw.map { child ->
                            val childIdx = (child as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
                            if (childIdx != null) resolveNuxtIndex(arr, childIdx, visiting, depth + 1) else child
                        },
                    )
                }
                is JsonObject -> {
                    val resolved = LinkedHashMap<String, JsonElement>(raw.size)
                    for ((k, v) in raw) {
                        val vIdx = (v as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
                        resolved[k] = if (vIdx != null) resolveNuxtIndex(arr, vIdx, visiting, depth + 1) else v
                    }
                    JsonObject(resolved)
                }
            }
        } finally {
            visiting.remove(idx)
        }
    }

    /**
     * Decodes a NhacCuaTui timed `.lrc` file:
     * - If the file already contains plain `[mm:ss` LRC timestamps, returns it directly.
     * - Otherwise, if it is hex-encoded and the server returned `keyDecryptLyric`, decrypts via RC4.
     */
    internal fun decodeLyricPayload(raw: String, serverKey: String?): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (LrcTimestampPattern.containsMatchIn(trimmed)) return trimmed
        if (serverKey.isNullOrBlank()) return null
        val bytes = hexToBytes(trimmed) ?: return null
        val decrypted = rc4(bytes, serverKey.toByteArray(Charsets.UTF_8)).decodeToString()
        return decrypted.takeIf { it.isNotBlank() && (LrcTimestampPattern.containsMatchIn(it) || it.length > 20) }
    }

    internal fun rc4(data: ByteArray, key: ByteArray): ByteArray {
        if (key.isEmpty()) return data
        val s = IntArray(256) { it }
        var j = 0
        for (i in 0 until 256) {
            j = (j + s[i] + (key[i % key.size].toInt() and 0xFF)) and 0xFF
            val tmp = s[i]
            s[i] = s[j]
            s[j] = tmp
        }
        val out = ByteArray(data.size)
        var i = 0
        j = 0
        for (k in data.indices) {
            i = (i + 1) and 0xFF
            j = (j + s[i]) and 0xFF
            val tmp = s[i]
            s[i] = s[j]
            s[j] = tmp
            val t = (s[i] + s[j]) and 0xFF
            out[k] = ((data[k].toInt() and 0xFF) xor s[t]).toByte()
        }
        return out
    }

    private fun hexToBytes(hex: String): ByteArray? {
        val clean = hex.replace(Regex("\\s+"), "")
        if (clean.length < 4 || clean.length % 2 != 0) return null
        val out = ByteArray(clean.length / 2)
        for (i in out.indices) {
            val hi = Character.digit(clean[i * 2], 16)
            val lo = Character.digit(clean[i * 2 + 1], 16)
            if (hi < 0 || lo < 0) return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    private fun cleanLyrics(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val normalized = raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()
        return normalized.takeIf { it.length >= 12 }
    }

    private fun epochMsToIsoDate(epochMs: Long): String? = runCatching {
        IsoDateFormatter.format(Instant.ofEpochMilli(epochMs).atZone(ZoneOffset.UTC))
    }.getOrNull()

    private fun upgradeCoverUrl(url: String): String =
        url.replace("_300.jpg", ".jpg").replace("_500.jpg", ".jpg")

    private fun rememberSong(key: String, song: CachedSong) {
        if (songCache.size >= MaxCacheEntries) songCache.clear()
        songCache[key] = song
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

    private fun searchUrl(query: String): String = "$WebBase/search?key=${enc(query)}"

    private fun enc(text: String): String = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    private fun JsonObject.str(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.longVal(name: String): Long? =
        (this[name] as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() }

    internal data class NctStream(val url: String, val kbps: Int, val onlyVip: Boolean)

    internal data class NctSong(
        val catalog: CatalogTrack,
        val streams: List<NctStream>,
        val genre: String?,
        val releaseEpochMs: Long?,
        val publisher: String?,
        val coverUrl: String?,
    )

    internal data class NctSongDetail(
        val song: NctSong,
        val timedLyricUrl: String?,
        val decryptKey: String?,
        val plainLyrics: String?,
    )

    private data class CachedSong(val song: NctSong, val fetchedAtMs: Long)

    companion object {
        const val Id = "nhaccuatui"
        const val ChoiceQuality = "quality"
        const val Option320 = "320"
        const val Option128 = "128"
        private const val WebBase = "https://www.nhaccuatui.com"
        private const val MaxNuxtDepth = 12
        private const val MaxCacheEntries = 200
        private const val StreamUrlTtlMs = 20L * 60 * 1000
        private const val MissMemoryMs = 30L * 60 * 1000
        private const val UnreachableRetryMs = 10L * 60 * 1000
        private val IsoDateFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
        private val NuxtDataPattern = Regex("""<script[^>]+id="__NUXT_DATA__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
        private val LrcTimestampPattern = Regex("""\[\d{1,2}:\d{2}(?:[.:]\d{1,3})?]""")
        private const val UserAgent =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
        private val webHeaders = mapOf(
            "User-Agent" to UserAgent,
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "vi-VN,vi;q=0.9,en-US;q=0.8,en;q=0.7",
        )
        private val streamHeaders = mapOf(
            "User-Agent" to UserAgent,
            "Referer" to "https://www.nhaccuatui.com/",
        )
    }
}
