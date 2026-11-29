package com.mochyy.mochymusic.core.updater

import com.mochyy.mochymusic.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val ForkOwner = "TrongTan2010"
private const val ForkRepo = "Mochy-Music-1"

const val ForkActionsUrl = "https://github.com/$ForkOwner/$ForkRepo/actions"
private const val ForkGradleRawUrl = "https://raw.githubusercontent.com/$ForkOwner/$ForkRepo/main/app/build.gradle.kts"
private const val ForkCommitsApiUrl = "https://api.github.com/repos/$ForkOwner/$ForkRepo/commits?sha=main&per_page=8"
private const val ForkRunsApiUrl = "https://api.github.com/repos/$ForkOwner/$ForkRepo/actions/workflows/build.yml/runs?branch=main&status=success&per_page=1"

private val GradleVersionCodeRegex = Regex("""(?m)^\s*versionCode\s*=\s*(\d+)""")
private val GradleVersionNameRegex = Regex("""(?m)^\s*versionName\s*=\s*"([^"]+)"""")

data class BetaChangeEntry(
    val shortSha: String,
    val title: String,
    val date: String,
)

data class ForkUpdateInfo(
    val latestVersionName: String,
    val latestVersionCode: Int,
    val hasUpdate: Boolean,
    val buildUrl: String,
    val changes: List<BetaChangeEntry>,
)

sealed interface ForkUpdateState {
    data object Idle : ForkUpdateState
    data object Checking : ForkUpdateState
    data class Ready(val info: ForkUpdateInfo) : ForkUpdateState
    data class Failed(val message: String) : ForkUpdateState
}

/**
 * Checks the user's fork repository (TrongTan2010/Mochy-Music-1) for newer beta builds and recent
 * commit changelogs using public unauthenticated GitHub endpoints. Keeps upstream Mochy Music
 * credits/links untouched in [GithubUpdates.kt].
 */
object ForkBetaUpdater {
    private const val CacheTtlMs = 10L * 60L * 1000L

    private data class CacheEntry(
        val info: ForkUpdateInfo,
        val fetchedAt: Long,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val checkLock = Any()

    @Volatile
    private var cache: CacheEntry? = null

    private var inFlight: Job? = null

    private val _state = MutableStateFlow<ForkUpdateState>(ForkUpdateState.Idle)
    val state: StateFlow<ForkUpdateState> = _state.asStateFlow()

    fun peekCached(allowExpired: Boolean = false): ForkUpdateInfo? {
        val entry = cache ?: return null
        return if (allowExpired || System.currentTimeMillis() - entry.fetchedAt < CacheTtlMs) {
            entry.info
        } else {
            null
        }
    }

    /**
     * Runs a deduplicated background update check on an application-scoped coroutine so dismissing
     * a sheet or navigating away never cancels the request or leaves UI stuck in [ForkUpdateState.Checking].
     */
    fun checkAsync(force: Boolean = false, surfaceError: Boolean = true) {
        synchronized(checkLock) {
            if (inFlight?.isActive == true) return
            if (!force) {
                val fresh = peekCached(allowExpired = false)
                if (fresh != null) {
                    _state.value = ForkUpdateState.Ready(fresh)
                    return
                }
            }
            _state.value = ForkUpdateState.Checking
            inFlight = scope.launch {
                try {
                    val info = fetchLatestInfo()
                    cache = CacheEntry(info = info, fetchedAt = System.currentTimeMillis())
                    _state.value = ForkUpdateState.Ready(info)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    val fallback = cache?.info
                    _state.value = if (surfaceError) {
                        ForkUpdateState.Failed(t.message ?: "Không thể kết nối GitHub")
                    } else if (fallback != null) {
                        ForkUpdateState.Ready(fallback)
                    } else {
                        ForkUpdateState.Idle
                    }
                } finally {
                    synchronized(checkLock) {
                        inFlight = null
                    }
                }
            }
        }
    }

    private suspend fun fetchLatestInfo(): ForkUpdateInfo = coroutineScope {
        val prev = cache?.info
        val gradleDeferred = async { fetchText(ForkGradleRawUrl) }
        val commitsDeferred = async {
            runCatching { parseCommits(fetchText(ForkCommitsApiUrl)) }.getOrNull()
        }
        val runUrlDeferred = async {
            runCatching { parseLatestRunUrl(fetchText(ForkRunsApiUrl)) }.getOrNull()
        }

        val gradleText = gradleDeferred.await()
        val remoteCode = GradleVersionCodeRegex.find(gradleText)?.groupValues?.get(1)?.toIntOrNull()
            ?: error("Không đọc được mã phiên bản từ GitHub")
        val remoteName = GradleVersionNameRegex.find(gradleText)?.groupValues?.get(1)
            ?: "build $remoteCode"

        val freshChanges = commitsDeferred.await()
        val changes = if (!freshChanges.isNullOrEmpty()) freshChanges else prev?.changes.orEmpty()

        val freshRunUrl = runUrlDeferred.await()
        val buildUrl = freshRunUrl
            ?: prev?.buildUrl?.takeIf { it.startsWith("https://") }
            ?: ForkActionsUrl

        ForkUpdateInfo(
            latestVersionName = remoteName,
            latestVersionCode = remoteCode,
            hasUpdate = remoteCode > BuildConfig.VERSION_CODE,
            buildUrl = buildUrl,
            changes = changes,
        )
    }

    private fun fetchText(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "mochy-beta-checker")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) error("GitHub trả về mã $code")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun parseCommits(json: String): List<BetaChangeEntry> {
        val arr = JSONArray(json)
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val sha = obj.optString("sha").take(7)
                val commit = obj.optJSONObject("commit") ?: continue
                val title = commit.optString("message").lineSequence().firstOrNull()?.trim().orEmpty()
                if (title.isBlank()) continue
                val date = commit.optJSONObject("author")?.optString("date").orEmpty().take(10)
                add(BetaChangeEntry(shortSha = sha, title = title, date = date))
            }
        }
    }

    private fun parseLatestRunUrl(json: String): String? {
        val runs = JSONObject(json).optJSONArray("workflow_runs") ?: return null
        if (runs.length() == 0) return null
        val run = runs.optJSONObject(0) ?: return null
        if (run.isNull("html_url")) return null
        return run.optString("html_url").takeIf { it.startsWith("https://") }
    }
}
