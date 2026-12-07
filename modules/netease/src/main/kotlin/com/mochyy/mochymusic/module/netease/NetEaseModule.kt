package com.mochyy.mochymusic.module.netease

import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.CatalogTrack
import com.mochyy.mochymusic.module.DiagnosticStep
import com.mochyy.mochymusic.module.FieldKind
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
import com.mochyy.mochymusic.module.ModuleField
import com.mochyy.mochymusic.module.ModuleFields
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
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Standalone NetEase Cloud Music 163 .mochypck module:
 * - Direct catalog search via ServiceIntegrationModule
 * - Synced LRC lyrics with optional bilingual translation & romanization merge (C-Pop / J-Pop / K-Pop / US-UK / V-Pop)
 * - Free public audio stream resolution (skips VIP-locked / 30s preview / geo-blocked tracks cleanly)
 * - Track metadata (album, release date, high-res cover art)
 */
class NetEaseModule : SourceModule, LyricsModule, MetadataModule, ModuleFields, ServiceIntegrationModule {

    override val info = ModuleInfo(
        id = Id,
        name = "NetEase Cloud Music",
        version = "1.0.1",
        description = "Tìm kiếm, lời bài hát đồng bộ LRC (hỗ trợ song ngữ & phiên âm), nguồn phát nhạc miễn phí và ảnh bìa chất lượng cao từ NetEase 163.",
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
    private val songCache = ConcurrentHashMap<String, NetEaseSong>()
    private val directSongs = ConcurrentHashMap<String, NetEaseSong>()
    private val lyricCache = ConcurrentHashMap<String, String>()
    private val searchMisses = ConcurrentHashMap<String, Long>()
    private val lyricMisses = ConcurrentHashMap<String, Long>()
    @Volatile
    private var lyricsMode: String = LyricsOriginal

    override fun attach(host: ModuleHost) {
        this.host = host
    }

    override val choices = listOf(
        ModuleChoice(
            id = ChoiceQuality,
            label = "Chất lượng NetEase 163",
            options = listOf(
                StreamOption(Option320, "MP3 320 kbps", "Chất lượng cao nhất khả dụng"),
                StreamOption(Option192, "MP3 192 kbps", "Cân bằng dung lượng và độ chi tiết"),
                StreamOption(Option128, "MP3 128 kbps", "Tiết kiệm dữ liệu di động"),
            ),
        ),
    )

    override val fields = listOf(
        ModuleField(
            id = FieldLyricsMode,
            label = "Kiểu lời bài hát",
            kind = FieldKind.Select,
            default = LyricsOriginal,
            description = "Chọn hiển thị lời gốc, song ngữ (gốc + dịch) hoặc kèm phiên âm (Pinyin/Romaji) từ NetEase 163",
            options = listOf(
                StreamOption(LyricsOriginal, "Lời gốc đồng bộ", "Chỉ hiển thị lời gốc LRC"),
                StreamOption(LyricsBilingual, "Song ngữ (Gốc + Dịch)", "Ghép dòng dịch theo mốc thời gian khi bài có bản dịch"),
                StreamOption(LyricsRomanized, "Gốc + Phiên âm", "Ghép phiên âm theo mốc thời gian (hữu ích cho nhạc Trung/Nhật/Hàn)"),
            ),
        ),
    )

    override fun onFields(values: Map<String, String>) {
        val next = values[FieldLyricsMode]?.takeIf { it in setOf(LyricsOriginal, LyricsBilingual, LyricsRomanized) }
            ?: LyricsOriginal
        if (next != lyricsMode) {
            lyricsMode = next
            lyricCache.clear()
        }
    }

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
        val resp = runCatching {
            host.http(HttpRequest(cloudSearchUrl("test", 1), method = "POST", headers = apiHeaders))
        }.getOrNull()
        return if (resp?.ok == true && resp.text.contains("\"songs\"")) {
            host.storage.set("unreachable", null)
            AccountState.SignedIn("$NO_ACCOUNT_LABEL · NetEase 163 sẵn sàng")
        } else {
            val reason = "NetEase 163 không phản hồi (${resp?.code ?: "offline"})"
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
        searchMisses.clear()
        lyricMisses.clear()
    }

    override suspend fun search(query: String, limit: Int): IntegrationSearchResult {
        val q = query.trim()
        if (q.isEmpty()) return IntegrationSearchResult()
        val maxItems = limit.coerceIn(1, 30)
        var resp = runCatching {
            host.http(HttpRequest(cloudSearchUrl(q, maxItems), method = "POST", headers = apiHeaders))
        }.getOrNull()
        if (resp == null || !resp.ok || !resp.text.contains("\"songs\"")) {
            resp = runCatching {
                host.http(HttpRequest(legacySearchUrl(q, maxItems), method = "POST", headers = apiHeaders))
            }.getOrNull()
        }
        if (resp == null || !resp.ok) return IntegrationSearchResult()
        host.storage.set("unreachable", null)
        val songs = parseSearchSongs(resp.text).take(maxItems)
        songs.forEach { song ->
            if (directSongs.size >= MaxCacheEntries) directSongs.clear()
            directSongs[song.catalog.id] = song
        }
        return IntegrationSearchResult(
            tracks = songs.map { song ->
                IntegrationTrack(
                    id = song.catalog.id,
                    title = song.catalog.title,
                    artist = song.catalog.artist,
                    album = song.catalog.album,
                    durationMs = song.catalog.durationMs,
                    artworkUrl = song.coverUrl,
                    shareUrl = "$ApiBase/#/song?id=${enc(song.catalog.id)}",
                    sourceId = Id,
                )
            },
        )
    }

    override suspend fun categories(): List<IntegrationCategory> = listOf(
        IntegrationCategory("cpop", "C-Pop & Douyin Hot", "Khám phá NetEase 163", 0xFFE60026, query = "抖音热歌"),
        IntegrationCategory("ballad", "Nhạc Hoa Buồn", "Khám phá NetEase 163", 0xFF3949AB, query = "伤感情歌"),
        IntegrationCategory("jpop", "J-Pop & Anime", "Khám phá NetEase 163", 0xFF6A1B9A, query = "anime jpop"),
        IntegrationCategory("kpop", "K-Pop Hits", "Khám phá NetEase 163", 0xFFD81B60, query = "kpop"),
        IntegrationCategory("usuk", "US-UK Pop", "Khám phá NetEase 163", 0xFF1E88E5, query = "pop hits"),
        IntegrationCategory("edm", "EDM & Remix", "Khám phá NetEase 163", 0xFFFF5500, query = "edm remix"),
        IntegrationCategory("lofi", "Lo-Fi & Học bài", "Tâm trạng & Chill", 0xFF00838F, query = "lofi study"),
        IntegrationCategory("piano", "Piano & Không lời", "Tâm trạng & Chill", 0xFF2E7D32, query = "piano instrumental"),
    )

    override suspend fun resolve(track: TrackQuery, picks: Map<String, String>): ResolveResult =
        diagnose(track, picks) {}

    override suspend fun diagnose(
        track: TrackQuery,
        picks: Map<String, String>,
        report: (DiagnosticStep) -> Unit,
    ): ResolveResult {
        val directId = track.videoId?.takeIf { it.startsWith("svc:netease:") }
            ?.removePrefix("svc:netease:")
            ?.takeIf { it.isNotBlank() }

        val key = if (directId != null) "id:$directId" else trackKey(track)
        if (directId == null) {
            val missedAt = searchMisses[key]
            if (missedAt != null && System.currentTimeMillis() - missedAt < MissMemoryMs) {
                report(DiagnosticStep("Tìm bài hát", false, "Không có trên NetEase 163"))
                return ResolveResult.NotFound("Không tìm thấy trên NetEase 163")
            }
        }

        report(DiagnosticStep("Tìm bài hát", null, "Đang tìm trên NetEase 163…"))
        val song = if (directId != null) {
            directSongs[directId] ?: NetEaseSong(
                catalog = CatalogTrack(
                    id = directId,
                    title = track.title.ifBlank { "NetEase Track" },
                    artist = track.artists.joinToString(", "),
                    album = track.album,
                    durationMs = track.durationMs,
                ),
                coverUrl = null,
                publishTimeMs = null,
                fee = 0,
                alias = null,
            )
        } else {
            songCache[key] ?: searchBestSong(track)?.also {
                rememberSong(key, it)
            } ?: run {
                rememberMiss(searchMisses, key)
                report(DiagnosticStep("Tìm bài hát", false, "Không tìm thấy bản khớp cho “${track.title}”"))
                return ResolveResult.NotFound("Không tìm thấy bài hát phù hợp trên NetEase 163")
            }
        }
        report(DiagnosticStep("Tìm bài hát", true, "${song.catalog.title} · ${song.catalog.artist}"))

        report(DiagnosticStep("Lấy luồng phát", null, "Đang kiểm tra luồng miễn phí…"))
        val bitrate = when (picks[ChoiceQuality] ?: Option320) {
            Option128 -> 128_000
            Option192 -> 192_000
            else -> 320_000
        }

        val stream = resolveAudioStream(song, bitrate)
        if (stream == null) {
            report(DiagnosticStep("Lấy luồng phát", false, "Bài bị khóa VIP hoặc giới hạn khu vực trên NetEase"))
            return ResolveResult.Unavailable("Bài hát bị khóa VIP hoặc giới hạn khu vực trên NetEase 163")
        }

        val kbpsLabel = if (stream.bitrate > 0) "${stream.bitrate / 1000}" else "${bitrate / 1000}"
        val codec = stream.codec.uppercase()
        val qualityLabel = "$codec $kbpsLabel"
        report(DiagnosticStep("Lấy luồng phát", true, qualityLabel))

        return ResolveResult.Found(
            SourceStream(
                url = stream.url,
                format = StreamFormat.Progressive,
                headers = streamHeaders,
                sourceLabel = "NetEase 163",
                qualityLabel = qualityLabel,
                codec = codec,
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
        val directId = track.videoId?.takeIf { it.startsWith("svc:netease:") }
            ?.removePrefix("svc:netease:")
            ?.takeIf { it.isNotBlank() }
        val mode = lyricsMode
        val baseKey = if (directId != null) "id:$directId" else trackKey(track)
        val cacheKey = "$baseKey|$mode"
        lyricCache[cacheKey]?.let { return it }
        val missedAt = lyricMisses[cacheKey]
        if (missedAt != null && System.currentTimeMillis() - missedAt < MissMemoryMs) return null

        val songId = directId ?: (songCache[baseKey] ?: searchBestSong(track)?.also {
            rememberSong(baseKey, it)
        })?.catalog?.id ?: run {
            rememberMiss(lyricMisses, cacheKey)
            return null
        }

        val url = "$ApiBase/api/song/lyric?id=${enc(songId)}&lv=-1&kv=-1&tv=-1&rv=-1"
        val resp = runCatching { host.http(HttpRequest(url, headers = apiHeaders)) }.getOrNull() ?: return null
        if (!resp.ok) return null

        val parsed = parseLyricResponse(resp.text)
        val primary = parsed.original?.takeIf { it.isNotBlank() }
        if (primary == null) {
            rememberMiss(lyricMisses, cacheKey)
            return null
        }

        val finalLyrics = when (mode) {
            LyricsBilingual -> parsed.translated?.takeIf { it.isNotBlank() }?.let { mergeSyncedLyrics(primary, it) } ?: primary
            LyricsRomanized -> parsed.romanized?.takeIf { it.isNotBlank() }?.let { mergeSyncedLyrics(primary, it) } ?: primary
            else -> primary
        }

        if (lyricCache.size >= MaxCacheEntries) lyricCache.clear()
        lyricCache[cacheKey] = finalLyrics
        return finalLyrics
    }

    override suspend fun metadata(track: TrackQuery): TrackMetadata? {
        val key = trackKey(track)
        val song = songCache[key] ?: searchBestSong(track)?.also {
            rememberSong(key, it)
        } ?: return null

        val album = song.catalog.album?.takeIf { it.isNotBlank() }
        val releaseDate = song.publishTimeMs?.let(::epochMsToIsoDate)
        val cover = song.coverUrl?.takeIf { it.startsWith("http") }
        val about = song.alias?.takeIf { it.isNotBlank() }
        if (album == null && releaseDate == null && cover == null && about == null) return null

        return TrackMetadata(
            album = album,
            releaseDate = releaseDate,
            coverUrl = cover,
            about = about,
        )
    }

    // ---- Network & Parsing ---------------------------------------------------------------------

    private fun searchBestSong(track: TrackQuery): NetEaseSong? {
        val coreTitle = TrackMatcher.core(track.title).ifBlank { track.title.trim() }
        val leadArtist = track.artists.firstOrNull().orEmpty().trim()
        val query = "$coreTitle $leadArtist".trim()
        if (query.isEmpty()) return null

        var resp = runCatching {
            host.http(HttpRequest(cloudSearchUrl(query, 10), method = "POST", headers = apiHeaders))
        }.getOrNull()

        if (resp == null || !resp.ok || !resp.text.contains("\"songs\"")) {
            resp = runCatching {
                host.http(HttpRequest(legacySearchUrl(query, 10), method = "POST", headers = apiHeaders))
            }.getOrNull()
        }

        if (resp == null) {
            markUnreachable("NetEase 163 không phản hồi")
            return null
        }
        if (!resp.ok) return null
        host.storage.set("unreachable", null)

        val songs = parseSearchSongs(resp.text)
        if (songs.isEmpty()) return null
        val ranked = TrackMatcher.ranked(track, songs.map { it.catalog })
        // Prefer free playable tracks (fee == 0 or 8) when scores are nearly tied
        val top = ranked.firstOrNull() ?: return null
        val nearTop = ranked.filter { top.score - it.score <= 0.05f }
            .mapNotNull { sc -> songs.firstOrNull { it.catalog === sc.track } }
        return nearTop.firstOrNull { it.fee == 0 || it.fee == 8 } ?: nearTop.firstOrNull()
    }

    private fun resolveAudioStream(song: NetEaseSong, bitrate: Int): NetEaseAudioStream? {
        // 1. Primary: NetEase player URL endpoint (returns real CDN URL and signals VIP/trial/geo blocks cleanly)
        val playerUrl = "$ApiBase/api/song/enhance/player/url?ids=%5B${enc(song.catalog.id)}%5D&br=$bitrate"
        val resp = runCatching { host.http(HttpRequest(playerUrl, headers = apiHeaders)) }.getOrNull()
        if (resp?.ok == true) {
            parsePlayerUrlResponse(resp.text)?.let { return it }
        }

        // 2. Fallback: public outer MP3 redirect, only for non-VIP songs and verified to return real audio bytes
        if (song.fee == 1 || song.fee == 4) return null
        val outerUrl = "$ApiBase/song/media/outer/url?id=${enc(song.catalog.id)}.mp3"
        val probe = runCatching {
            host.http(HttpRequest(outerUrl, headers = streamHeaders + ("Range" to "bytes=0-1")))
        }.getOrNull()
        if (probe != null && probe.ok) {
            val ct = probe.header("content-type").orEmpty().lowercase()
            if (ct.startsWith("audio/") || ct.contains("mpeg") || ct.contains("octet-stream")) {
                return NetEaseAudioStream(url = outerUrl, bitrate = 128_000, codec = "MP3")
            }
        }
        return null
    }

    internal fun parseSearchSongs(text: String): List<NetEaseSong> {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return emptyList()
        val result = root["result"] as? JsonObject ?: return emptyList()
        val songsArr = result["songs"] as? JsonArray ?: return emptyList()

        return songsArr.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val id = obj.str("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = obj.str("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null

            val artistsArr = (obj["ar"] as? JsonArray) ?: (obj["artists"] as? JsonArray)
            val artists = artistsArr.orEmpty()
                .mapNotNull { (it as? JsonObject)?.str("name")?.trim()?.takeIf { n -> n.isNotEmpty() } }
                .joinToString(", ")
                .ifBlank { "Unknown" }

            val albumObj = (obj["al"] as? JsonObject) ?: (obj["album"] as? JsonObject)
            val album = albumObj?.str("name")?.trim()?.takeIf { it.isNotEmpty() }
            val coverUrl = albumObj?.str("picUrl")
                ?.takeIf { it.startsWith("http") }
                ?.replace("http://", "https://")
            val durationMs = obj.longVal("dt") ?: obj.longVal("duration")
            val publishTimeMs = obj.longVal("publishTime")?.takeIf { it > 0L }
                ?: albumObj?.longVal("publishTime")?.takeIf { it > 0L }
            val fee = (obj["fee"] as? JsonPrimitive)?.intOrNull ?: 0
            val alias = ((obj["alia"] as? JsonArray) ?: (obj["alias"] as? JsonArray))
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() } }
                ?.joinToString(" · ")
                ?.takeIf { it.isNotBlank() }

            NetEaseSong(
                catalog = CatalogTrack(
                    id = id,
                    title = title,
                    artist = artists,
                    album = album,
                    durationMs = durationMs?.takeIf { it > 0L },
                ),
                coverUrl = coverUrl,
                publishTimeMs = publishTimeMs,
                fee = fee,
                alias = alias,
            )
        }
    }

    internal fun parsePlayerUrlResponse(text: String): NetEaseAudioStream? {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        val data = root["data"] as? JsonArray ?: return null
        val first = data.firstOrNull() as? JsonObject ?: return null
        val code = (first["code"] as? JsonPrimitive)?.intOrNull ?: 0
        if (code != 200) return null
        // Skip 30-second VIP preview clips
        val trial = first["freeTrialInfo"]
        if (trial != null && trial !is JsonNull) return null
        val url = first.str("url")?.takeIf { it.startsWith("http") }?.replace("http://", "https://") ?: return null
        val br = (first["br"] as? JsonPrimitive)?.intOrNull ?: 128_000
        val type = first.str("type")?.takeIf { it.isNotBlank() } ?: "MP3"
        return NetEaseAudioStream(url = url, bitrate = br, codec = type)
    }

    internal fun parseLyricResponse(text: String): NetEaseLyrics {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            ?: return NetEaseLyrics(null, null, null)
        val original = (root["lrc"] as? JsonObject)?.str("lyric")?.trim()?.takeIf { it.isNotEmpty() }
        val translated = (root["tlyric"] as? JsonObject)?.str("lyric")?.trim()?.takeIf { it.isNotEmpty() }
        val romanized = (root["romalrc"] as? JsonObject)?.str("lyric")?.trim()?.takeIf { it.isNotEmpty() }
        return NetEaseLyrics(original = original, translated = translated, romanized = romanized)
    }

    /**
     * Merges a primary synced LRC track with a secondary translation/romanization LRC track
     * by matching timestamps within ±150ms and emitting paired lines at the same timestamp.
     */
    internal fun mergeSyncedLyrics(primary: String, secondary: String): String {
        val secLines = parseTimedLines(secondary)
        if (secLines.isEmpty()) return primary

        val out = StringBuilder(primary.length + secondary.length)
        for (rawLine in primary.replace("\r\n", "\n").split('\n')) {
            val line = rawLine.trimEnd()
            if (line.isBlank()) continue
            val m = LineTimeRegex.matchEntire(line)
            if (m == null) {
                out.append(line).append('\n')
                continue
            }
            val stamp = m.groupValues[1]
            val body = m.groupValues[2].trim()
            val ms = parseTimestampMs(stamp)
            out.append(line).append('\n')
            if (ms != null && body.isNotEmpty()) {
                val match = secLines.firstOrNull { abs(it.timeMs - ms) <= 150L && it.text.isNotEmpty() }
                if (match != null && !match.text.equals(body, ignoreCase = true)) {
                    out.append(stamp).append(match.text).append('\n')
                }
            }
        }
        return out.toString().trim()
    }

    private fun parseTimedLines(lrc: String): List<TimedLine> {
        val list = ArrayList<TimedLine>()
        for (rawLine in lrc.replace("\r\n", "\n").split('\n')) {
            val m = LineTimeRegex.matchEntire(rawLine.trim()) ?: continue
            val ms = parseTimestampMs(m.groupValues[1]) ?: continue
            val text = m.groupValues[2].trim()
            if (text.isNotEmpty()) list += TimedLine(ms, text)
        }
        return list
    }

    private fun parseTimestampMs(stamp: String): Long? {
        val m = TimestampPartsRegex.matchEntire(stamp) ?: return null
        val min = m.groupValues[1].toLongOrNull() ?: return null
        val sec = m.groupValues[2].toLongOrNull() ?: return null
        val fracStr = m.groupValues[3]
        val fracMs = when (fracStr.length) {
            0 -> 0L
            1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
            else -> fracStr.take(3).toLongOrNull() ?: 0L
        }
        return min * 60_000L + sec * 1_000L + fracMs
    }

    private fun epochMsToIsoDate(epochMs: Long): String? = runCatching {
        IsoDateFormatter.format(Instant.ofEpochMilli(epochMs).atZone(ZoneOffset.UTC))
    }.getOrNull()

    private fun rememberSong(key: String, song: NetEaseSong) {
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

    private fun cloudSearchUrl(query: String, limit: Int): String =
        "$ApiBase/api/cloudsearch/pc?s=${enc(query)}&type=1&offset=0&limit=$limit"

    private fun legacySearchUrl(query: String, limit: Int): String =
        "$ApiBase/api/search/get?s=${enc(query)}&type=1&offset=0&limit=$limit"

    private fun enc(text: String): String = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    private fun JsonObject.str(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.longVal(name: String): Long? =
        (this[name] as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() }

    internal data class NetEaseSong(
        val catalog: CatalogTrack,
        val coverUrl: String?,
        val publishTimeMs: Long?,
        val fee: Int,
        val alias: String?,
    )

    internal data class NetEaseAudioStream(val url: String, val bitrate: Int, val codec: String)

    internal data class NetEaseLyrics(val original: String?, val translated: String?, val romanized: String?)

    private data class TimedLine(val timeMs: Long, val text: String)

    companion object {
        const val Id = "netease"
        const val ChoiceQuality = "quality"
        const val Option320 = "320"
        const val Option192 = "192"
        const val Option128 = "128"
        const val FieldLyricsMode = "lyrics_mode"
        const val LyricsOriginal = "original"
        const val LyricsBilingual = "bilingual"
        const val LyricsRomanized = "romanized"
        private const val ApiBase = "https://music.163.com"
        private const val MaxCacheEntries = 200
        private const val MissMemoryMs = 30L * 60 * 1000
        private const val UnreachableRetryMs = 10L * 60 * 1000
        private val IsoDateFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
        private val LineTimeRegex = Regex("""^(\[\d{1,2}:\d{2}(?:[.:]\d{1,3})?])\s*(.*)$""")
        private val TimestampPartsRegex = Regex("""^\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]$""")
        private const val UserAgent =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
        private val apiHeaders = mapOf(
            "User-Agent" to UserAgent,
            "Referer" to "https://music.163.com/",
            "Accept" to "application/json",
            "Cookie" to "appver=1.5.0.75771;",
        )
        private val streamHeaders = mapOf(
            "User-Agent" to UserAgent,
            "Referer" to "https://music.163.com/",
        )
    }
}
