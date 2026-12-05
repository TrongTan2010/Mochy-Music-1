package com.mochyy.mochymusic.playback

import android.content.Context
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Resolved googlevideo links, kept on disk next to the queue so a song that was played a
 * little while ago starts without asking YouTube again.
 *
 * Links carry their own expiry (usually ~6 h). Anything past it is dropped on read, never
 * handed to the player, so a stale entry can only cost a lookup, never a 403.
 */
class PlaybackUrlStore(context: Context) {

    data class Entry(
        val url: String,
        val headers: Map<String, String>,
        val expiresAt: Long,
        val quality: String,
    )

    private companion object {
        const val FileName = "playback_urls.json"
        const val MaxEntries = 300
        // a link with less than this left is not worth keeping around
        const val MinRemainingMs = 30_000L
    }

    private val file = File(context.filesDir, FileName)
    private val entries = ConcurrentHashMap<String, Entry>()
    private val writer = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "playback-url-store").apply { isDaemon = true }
    }

    @Volatile
    private var loaded = false

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            loaded = true
            runCatching {
                if (!file.exists()) return@synchronized
                val root = JSONObject(file.readText())
                val now = System.currentTimeMillis()
                root.keys().forEach { id ->
                    runCatching {
                        val item = root.getJSONObject(id)
                        val expiresAt = item.optLong("expiresAt")
                        if (expiresAt - now < MinRemainingMs) return@runCatching
                        val headersJson = item.optJSONObject("headers")
                        val headers = buildMap {
                            headersJson?.keys()?.forEach { name -> put(name, headersJson.getString(name)) }
                        }
                        entries[id] = Entry(
                            url = item.getString("url"),
                            headers = headers,
                            expiresAt = expiresAt,
                            quality = item.optString("quality"),
                        )
                    }.onFailure { Timber.tag("PlaybackUrlStore").w(it, "Skipped a stored link for $id") }
                }
                Timber.tag("PlaybackUrlStore").d("Loaded ${entries.size} stored links")
            }.onFailure { Timber.tag("PlaybackUrlStore").w(it, "Could not read stored links") }
        }
    }

    /** A link for [mediaId] that is still valid and belongs to the quality being played now. */
    fun get(mediaId: String, quality: String): Entry? {
        ensureLoaded()
        val entry = entries[mediaId] ?: return null
        if (entry.expiresAt - System.currentTimeMillis() < MinRemainingMs) {
            entries.remove(mediaId, entry)
            return null
        }
        // a link picked for another quality would hand the player the wrong file for the badge shown
        if (entry.quality.isNotEmpty() && quality.isNotEmpty() && entry.quality != quality) return null
        return entry
    }

    fun put(mediaId: String, url: String, headers: Map<String, String>, expiresAt: Long, quality: String) {
        ensureLoaded()
        if (expiresAt - System.currentTimeMillis() < MinRemainingMs) return
        entries[mediaId] = Entry(url, headers, expiresAt, quality)
        trim()
        scheduleSave()
    }

    fun remove(mediaId: String) {
        ensureLoaded()
        if (entries.remove(mediaId) != null) scheduleSave()
    }

    fun clear() {
        entries.clear()
        scheduleSave()
    }

    private fun trim() {
        if (entries.size <= MaxEntries) return
        val now = System.currentTimeMillis()
        entries.entries.removeIf { it.value.expiresAt - now < MinRemainingMs }
        if (entries.size <= MaxEntries) return
        entries.entries
            .sortedBy { it.value.expiresAt }
            .take(entries.size - MaxEntries)
            .forEach { entries.remove(it.key) }
    }

    private fun scheduleSave() {
        writer.execute { save() }
    }

    private fun save() {
        runCatching {
            val root = JSONObject()
            entries.forEach { (id, entry) ->
                root.put(id, JSONObject().apply {
                    put("url", entry.url)
                    put("expiresAt", entry.expiresAt)
                    put("quality", entry.quality)
                    put("headers", JSONObject().apply {
                        entry.headers.forEach { (name, value) -> put(name, value) }
                    })
                })
            }
            val temp = File(file.parentFile, "$FileName.tmp")
            temp.writeText(root.toString())
            if (!temp.renameTo(file)) {
                file.writeText(root.toString())
                temp.delete()
            }
        }.onFailure { Timber.tag("PlaybackUrlStore").w(it, "Could not save stored links") }
    }
}
