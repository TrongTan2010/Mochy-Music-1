package com.mochyy.mochymusic.core.updater

import com.mochyy.mochymusic.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val ForkOwner = "TrongTan2010"
private const val ForkRepo = "Mochy-Music-1"

const val ForkActionsUrl = "https://github.com/$ForkOwner/$ForkRepo/actions"
private const val ForkGradleRawUrl = "https://raw.githubusercontent.com/$ForkOwner/$ForkRepo/main/app/build.gradle.kts"
private const val ForkCommitsApiUrl = "https://api.github.com/repos/$ForkOwner/$ForkRepo/commits?sha=main&per_page=8"
private const val ForkRunsApiUrl = "https://api.github.com/repos/$ForkOwner/$ForkRepo/actions/runs?branch=main&status=success&per_page=1"

private val GradleVersionCodeRegex = Regex("""versionCode\s*=\s*(\d+)""")
private val GradleVersionNameRegex = Regex("""versionName\s*=\s*"([^"]+)"""")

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

    @Volatile
    private var cachedAt: Long = 0L

    @Volatile
    private var cachedInfo: ForkUpdateInfo? = null

    fun peekCached(): ForkUpdateInfo? = cachedInfo

    suspend fun check(force: Boolean = false): Result<ForkUpdateInfo> = withContext(Dispatchers.IO) {
        if (!force) {
            val cached = cachedInfo
            if (cached != null && System.currentTimeMillis() - cachedAt < CacheTtlMs) {
                return@withContext Result.success(cached)
            }
        }
        runCatching {
            val gradleText = fetchText(ForkGradleRawUrl)
            val remoteCode = GradleVersionCodeRegex.find(gradleText)?.groupValues?.get(1)?.toIntOrNull()
                ?: error("Không đọc được mã phiên bản từ GitHub")
            val remoteName = GradleVersionNameRegex.find(gradleText)?.groupValues?.get(1)
                ?: "build $remoteCode"

            val changes = runCatching { parseCommits(fetchText(ForkCommitsApiUrl)) }
                .getOrDefault(emptyList())

            val buildUrl = runCatching { parseLatestRunUrl(fetchText(ForkRunsApiUrl)) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: ForkActionsUrl

            val info = ForkUpdateInfo(
                latestVersionName = remoteName,
                latestVersionCode = remoteCode,
                hasUpdate = remoteCode > BuildConfig.VERSION_CODE,
                buildUrl = buildUrl,
                changes = changes,
            )
            cachedInfo = info
            cachedAt = System.currentTimeMillis()
            info
        }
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
        return runs.optJSONObject(0)?.optString("html_url")?.takeIf { it.isNotBlank() }
    }
}
