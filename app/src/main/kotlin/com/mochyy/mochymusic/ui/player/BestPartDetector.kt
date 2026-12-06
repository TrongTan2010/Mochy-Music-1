// BestPartDetector.kt

package com.mochyy.mochymusic.ui.player

import com.mochyy.mochymusic.db.entities.LyricsEntity
import com.mochyy.mochymusic.lyrics.LyricsUtils
import com.mochyy.mochymusic.utils.AppProxy
import com.mochyy.mochymusic.utils.OfflineMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

enum class BestPartSource {
    YOUTUBE_HEATMAP,
    LYRICS_CHORUS,
}

data class BestPart(
    val positionMs: Long,
    val source: BestPartSource,
)

/**
 * Finds the most engaging moment ("Đoạn hay nhất") of a song:
 * 1) Primary: YouTube's official "Most Replayed" heatmap markers from the `next` endpoint.
 * 2) Fallback: Chorus detection from synced lyrics (most-repeated multi-line block after the intro),
 *    which works offline and for SoundCloud / local tracks.
 */
object BestPartDetector {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val youtubeIdRegex = Regex("^[A-Za-z0-9_-]{11}$")
    private val nonWordRegex = Regex("[^\\p{L}\\p{N}\\s]")
    private val multiSpaceRegex = Regex("\\s+")

    private const val MaxCacheEntries = 128
    private const val MinPeakIntensity = 0.45
    private const val MinChorusGapMs = 15_000L

    private val heatmapCache = Collections.synchronizedMap(
        object : LinkedHashMap<String, BestPart>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, BestPart>?): Boolean =
                size > MaxCacheEntries
        }
    )

    private val noHeatmapIds = Collections.synchronizedSet(
        object : LinkedHashSet<String>() {
            override fun add(element: String): Boolean {
                if (contains(element)) return false
                if (size >= MaxCacheEntries) iterator().takeIf { it.hasNext() }?.apply { next(); remove() }
                return super.add(element)
            }
        }
    )

    private val inFlightFetches = ConcurrentHashMap<String, CompletableDeferred<BestPart?>>()

    private val httpClient by lazy {
        AppProxy.sharedClient.newBuilder()
            .callTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    fun isYouTubeVideoId(id: String?): Boolean = !id.isNullOrBlank() && youtubeIdRegex.matches(id)

    fun cachedYouTubeBestPart(videoId: String?): BestPart? =
        if (videoId.isNullOrBlank()) null else heatmapCache[videoId]

    /** Cancellable, deduplicated network lookup. Caches hits and verified JSON misses only. */
    suspend fun fetchYouTubeMostReplayed(videoId: String, durationMs: Long): BestPart? {
        if (!isYouTubeVideoId(videoId)) return null
        heatmapCache[videoId]?.let { return it }
        if (videoId in noHeatmapIds || OfflineMode.isOn) return null

        val created = CompletableDeferred<BestPart?>()
        val existing = inFlightFetches.putIfAbsent(videoId, created)
        if (existing != null) {
            return existing.await()
        }

        try {
            val body = """{"videoId":"$videoId","context":{"client":{"clientName":"WEB","clientVersion":"2.20250401.00.00","hl":"en","gl":"US"}}}"""
            val request = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/next?prettyPrint=false")
                .post(body.toRequestBody(jsonMediaType))
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36")
                .build()

            val responseText = executeCancellable(request)
            if (responseText == null) {
                created.complete(null)
                return null
            }

            val root = runCatching { json.parseToJsonElement(responseText) as? JsonObject }.getOrNull()
            if (root == null) {
                // Transient consent/HTML or malformed response: don't poison noHeatmapIds
                created.complete(null)
                return null
            }

            val parsed = parseYouTubeHeatmapObject(root, durationMs)
            if (parsed != null) {
                heatmapCache[videoId] = parsed
            } else {
                noHeatmapIds.add(videoId)
            }
            created.complete(parsed)
            return parsed
        } catch (ce: kotlinx.coroutines.CancellationException) {
            created.cancel(ce)
            throw ce
        } catch (_: Throwable) {
            created.complete(null)
            return null
        } finally {
            inFlightFetches.remove(videoId, created)
        }
    }

    private suspend fun executeCancellable(request: Request): String? = suspendCancellableCoroutine { cont ->
        val call = httpClient.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resume(null)
            }

            override fun onResponse(call: Call, response: Response) {
                val text = runCatching {
                    response.use { resp -> if (resp.isSuccessful) resp.body?.string() else null }
                }.getOrNull()
                if (cont.isActive) cont.resume(text)
            }
        })
    }

    internal fun parseYouTubeHeatmap(responseJson: String, durationMs: Long): BestPart? {
        val root = runCatching { json.parseToJsonElement(responseJson) as? JsonObject }.getOrNull() ?: return null
        return parseYouTubeHeatmapObject(root, durationMs)
    }

    private fun parseYouTubeHeatmapObject(root: JsonObject, durationMs: Long): BestPart? {
        val mutations = ((root["frameworkUpdates"] as? JsonObject)
            ?.get("entityBatchUpdate") as? JsonObject)
            ?.get("mutations") as? JsonArray ?: return null

        val markers = findHeatmapMarkers(mutations) ?: return null
        if (markers.size < 3) return null

        data class Bucket(val startMs: Long, val durationMs: Long, val score: Double)

        val buckets = markers.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val startPrim = obj["startMillis"] as? JsonPrimitive ?: return@mapNotNull null
            val startMs = startPrim.longOrNull ?: startPrim.contentOrNull?.toLongOrNull() ?: return@mapNotNull null
            val durPrim = obj["durationMillis"] as? JsonPrimitive
            val bucketDurMs = durPrim?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() } ?: 0L
            val score = (obj["intensityScoreNormalized"] as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
            Bucket(startMs, bucketDurMs.coerceAtLeast(0L), score)
        }.sortedBy { it.startMs }

        if (buckets.isEmpty()) return null

        val lastBucket = buckets.last()
        val heatmapSpanMs = lastBucket.startMs + lastBucket.durationMs
        // Prefer the heatmap's own span when valid so a stale durationMs from a previous track can't poison bounds
        val inferredDuration = when {
            heatmapSpanMs >= 30_000L -> heatmapSpanMs
            durationMs > 0L -> durationMs
            else -> lastBucket.startMs
        }
        val minStartMs = maxOf(10_000L, (inferredDuration * 0.08).toLong())
        val maxStartMs = if (inferredDuration > 25_000L) (inferredDuration * 0.92).toLong() else Long.MAX_VALUE

        var bestIndex = -1
        var bestScore = -1.0
        for (i in buckets.indices) {
            val b = buckets[i]
            if (b.startMs < minStartMs || b.startMs > maxStartMs) continue
            if (b.score > bestScore) {
                bestScore = b.score
                bestIndex = i
            }
        }
        if (bestIndex < 0 || bestScore < MinPeakIntensity) return null

        // Step back one bucket when the intensity is already rising sharply so playback lands right on the drop/chorus entry
        val chosen = if (
            bestIndex > 0 &&
            buckets[bestIndex - 1].startMs >= minStartMs &&
            buckets[bestIndex - 1].score >= bestScore * 0.72 &&
            buckets[bestIndex].startMs - buckets[bestIndex - 1].startMs <= 5_000L
        ) {
            buckets[bestIndex - 1]
        } else {
            buckets[bestIndex]
        }

        return BestPart(positionMs = chosen.startMs, source = BestPartSource.YOUTUBE_HEATMAP)
    }

    private fun findHeatmapMarkers(mutations: JsonArray): JsonArray? {
        for (mutation in mutations) {
            val payload = (mutation as? JsonObject)?.get("payload") as? JsonObject ?: continue
            val markersList = (payload["macroMarkersListEntity"] as? JsonObject)
                ?.get("markersList") as? JsonObject ?: continue
            val type = (markersList["markerType"] as? JsonPrimitive)?.contentOrNull
            val markers = markersList["markers"] as? JsonArray ?: continue
            if (type == "MARKER_TYPE_HEATMAP" || markers.firstOrNull()?.let { (it as? JsonObject)?.containsKey("intensityScoreNormalized") } == true) {
                return markers
            }
        }
        return null
    }

    /** Offline/fallback chorus detector: locates the most repeated lyric block in the middle of the song. */
    fun detectChorusFromLyrics(rawLyrics: String?, durationMs: Long): BestPart? {
        if (rawLyrics.isNullOrBlank() || rawLyrics == LyricsEntity.LYRICS_NOT_FOUND) return null
        val entries = runCatching { LyricsUtils.parseLyrics(rawLyrics) }.getOrNull().orEmpty()
        if (entries.size < 6) return null

        data class CleanLine(val timeMs: Long, val normalized: String)

        val lines = entries.mapNotNull { entry ->
            if (entry.time <= 0L) return@mapNotNull null
            val raw = entry.text.trim()
            if (raw.startsWith("[") && raw.endsWith("]")) return@mapNotNull null
            val norm = normalizeLine(raw)
            if (norm.length < 8) return@mapNotNull null
            CleanLine(entry.time, norm)
        }
        if (lines.size < 4) return null

        val inferredDuration = if (durationMs > 0L) durationMs else lines.last().timeMs
        val minStartMs = maxOf(12_000L, (inferredDuration * 0.12).toLong())
        val maxStartMs = if (inferredDuration > 30_000L) (inferredDuration * 0.85).toLong() else Long.MAX_VALUE

        // 1) Prefer repeated 2-line chorus blocks separated by at least 15s
        val pairOccurrences = linkedMapOf<String, MutableList<Long>>()
        for (i in 0 until lines.lastIndex) {
            val combined = "${lines[i].normalized} | ${lines[i + 1].normalized}"
            if (combined.length < 18) continue
            pairOccurrences.getOrPut(combined) { mutableListOf() }.add(lines[i].timeMs)
        }
        pickBestRepeatedStart(pairOccurrences, minStartMs, maxStartMs)?.let {
            return BestPart(positionMs = it, source = BestPartSource.LYRICS_CHORUS)
        }

        // 2) Fallback: single repeated hook line (>= 14 chars) separated by at least 15s
        val lineOccurrences = linkedMapOf<String, MutableList<Long>>()
        for (line in lines) {
            if (line.normalized.length < 14) continue
            lineOccurrences.getOrPut(line.normalized) { mutableListOf() }.add(line.timeMs)
        }
        pickBestRepeatedStart(lineOccurrences, minStartMs, maxStartMs)?.let {
            return BestPart(positionMs = it, source = BestPartSource.LYRICS_CHORUS)
        }

        return null
    }

    private fun pickBestRepeatedStart(
        groups: Map<String, List<Long>>,
        minStartMs: Long,
        maxStartMs: Long,
    ): Long? {
        var bestScore = -1
        var bestTime: Long? = null

        for ((text, times) in groups) {
            if (times.size < 2) continue
            // Count distinct occurrences spaced at least MinChorusGapMs apart (ignores echo ad-libs)
            val distinct = mutableListOf<Long>()
            for (t in times) {
                if (distinct.isEmpty() || t - distinct.last() >= MinChorusGapMs) {
                    distinct.add(t)
                }
            }
            if (distinct.size < 2) continue
            val candidate = distinct.firstOrNull { it in minStartMs..maxStartMs } ?: continue
            val score = distinct.size * 100 + minOf(text.length, 80)
            if (score > bestScore) {
                bestScore = score
                bestTime = candidate
            }
        }
        return bestTime
    }

    private fun normalizeLine(text: String): String =
        nonWordRegex.replace(text.lowercase(), " ")
            .replace(multiSpaceRegex, " ")
            .trim()
}
