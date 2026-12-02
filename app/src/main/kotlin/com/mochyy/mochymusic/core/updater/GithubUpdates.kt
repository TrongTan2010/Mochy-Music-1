package com.mochyy.mochymusic.core.updater

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.content.FileProvider
import com.mochyy.mochymusic.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

const val GithubOwner = "realidkroo"
const val GithubRepo = "Mochy-Music"

const val UpdateReleasesOwner = "TrongTan2010"
const val UpdateReleasesRepo = "Mochy-Music-1"
const val UpdateReleasesRepoUrl = "https://github.com/$UpdateReleasesOwner/$UpdateReleasesRepo"

const val GithubProfileUrl = "https://github.com/$GithubOwner"
const val GithubRepoUrl = "https://github.com/$GithubOwner/$GithubRepo"
const val InstagramUrl = "https://www.instagram.com/furfurrfoxx/"
// Threads names follow the Instagram one
const val ThreadsUrl = "https://www.threads.net/@furfurrfoxx"
// dev spaces hides the discord row while this is blank
const val DiscordUrl = "https://discord.gg/NTmqVphbRY"

private const val ReleasesApi =
    "https://api.github.com/repos/$UpdateReleasesOwner/$UpdateReleasesRepo/releases?per_page=20"

data class GithubRelease(
    val title: String,
    val tag: String,
    val version: String,
    val body: String,
    val htmlUrl: String,
    val apkUrl: String?,
    val apkName: String?,
    val apkSizeBytes: Long,
    val publishedAt: String,
    // marked as a prerelease on github, which is what makes it a nightly
    val isNightly: Boolean = false,
)

sealed interface UpdateState {
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: GithubRelease) : UpdateState
    data class Failed(val message: String) : UpdateState
}

// a release is x.y.z, a nightly adds a fourth number counting up from the release it was built on (8.3.2.1, 8.3.2.2, then 8.3.3)
data class FullVersion(
    val major: Int = 0,
    val minor: Int = 0,
    val patch: Int = 0,
    val buildNumber: Int = 0,
    val nightly: Int = 0,
) : Comparable<FullVersion> {
    override fun compareTo(other: FullVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        if (nightly != other.nightly) return nightly.compareTo(other.nightly)
        return buildNumber.compareTo(other.buildNumber)
    }

    // what people read: 8.3.2, 8.3.2.4 for a nightly
    val name: String get() = if (nightly > 0) "$major.$minor.$patch.$nightly" else "$major.$minor.$patch"
}

private val VersionRegex = Regex("""(\d+)\.(\d+)(?:\.(\d+))?(?:\.(\d+))?""")
private val BuildNumberRegex = Regex("""(?:build#|\(#|#|\()(\d+)\)?""", RegexOption.IGNORE_CASE)

fun parseFullVersion(text: String): FullVersion {
    val version = VersionRegex.find(text)?.groupValues
    val buildNumber = BuildNumberRegex.find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    return FullVersion(
        major = version?.get(1)?.toIntOrNull() ?: 0,
        minor = version?.get(2)?.toIntOrNull() ?: 0,
        patch = version?.getOrNull(3)?.toIntOrNull() ?: 0,
        buildNumber = buildNumber,
        nightly = version?.getOrNull(4)?.toIntOrNull() ?: 0,
    )
}

private const val CacheTtlMillis = 15L * 60L * 1000L

// from 10.0.0 on the releases are the new mochy (byos, com.mochy.mochymusic), a separate app this one can't update into
private val FirstNewMochyRelease = FullVersion(major = 10, minor = 0, patch = 0)

/** A release with the version it was parsed to, so it can be compared without parsing again. */
private class ParsedRelease(val version: FullVersion, val release: GithubRelease)

private val cacheLock = Any()
private var cachedAt = 0L
private var cachedResult: Result<List<ParsedRelease>>? = null
private var inFlight: kotlinx.coroutines.Deferred<Result<List<ParsedRelease>>>? = null

private val updateScope = kotlinx.coroutines.CoroutineScope(
    kotlinx.coroutines.SupervisorJob() + Dispatchers.IO
)

/** Every published release, asked for once and shared for [CacheTtlMillis] unless [force]d. */
private suspend fun getReleases(force: Boolean): Result<List<ParsedRelease>> {
    val deferred = synchronized(cacheLock) {
        if (!force) {
            val cached = cachedResult
            if (cached != null && System.currentTimeMillis() - cachedAt < CacheTtlMillis) {
                return cached
            }
        }
        inFlight ?: updateScope.async { fetchReleases() }.also { inFlight = it }
    }

    val result = deferred.await()
    synchronized(cacheLock) {
        if (inFlight === deferred) inFlight = null
        if (result.isSuccess) {
            cachedResult = result
            cachedAt = System.currentTimeMillis()
        }
    }
    return result
}

// release only sees releases; nightly sees the prereleases and the releases, and takes the newest of all
private fun ParsedRelease.inChannel(channel: UpdateChannel) = channel == UpdateChannel.Nightly || !release.isNightly

/** The newest release on [channel], whatever is installed. */
suspend fun getLatestRelease(channel: UpdateChannel, force: Boolean = false): Result<GithubRelease?> =
    getReleases(force).map { list ->
        list.filter { it.inChannel(channel) && it.version.copy(buildNumber = 0) < FirstNewMochyRelease }
            .maxByOrNull { it.version }
            ?.release
    }

/** Upstream 10.0.0 migration is not used on this fork. */
suspend fun getNewMochyRelease(channel: UpdateChannel, force: Boolean = false): Result<GithubRelease?> =
    Result.success(null)

/**
 * What "Downgrade to" offers, null when there's none: on release, the newest release before the
 * installed version; on nightly, the nightly before this one.
 */
suspend fun getPreviousRelease(channel: UpdateChannel, force: Boolean = false): Result<GithubRelease?> {
    val installed = installedFullVersion()
    return getReleases(force).map { list ->
        when {
            channel == UpdateChannel.Release && installedIsNightly -> null
            channel == UpdateChannel.Release -> list.filter { !it.release.isNightly && it.version < installed }
            !installedIsNightly -> null
            else -> list.filter { it.release.isNightly && it.version < installed }
        }?.maxByOrNull { it.version }?.release
    }
}

private suspend fun fetchReleases(): Result<List<ParsedRelease>> = withContext(Dispatchers.IO) {
    runCatching {
        val connection = (URL(ReleasesApi).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 12_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "mochy-android")
        }
        val json = try {
            val code = connection.responseCode
            if (code !in 200..299) error("GitHub returned HTTP $code")
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
        val releases = JSONArray(json)
        val appArch = runCatching { BuildConfig.ARCHITECTURE }.getOrDefault("universal")

        buildList {
            for (i in 0 until releases.length()) {
                val release = releases.getJSONObject(i)
                if (release.optBoolean("draft", false)) continue

                val tag = release.optString("tag_name").orEmpty()
                val title = release.optString("name").orEmpty().ifBlank { tag }
                val fullVer = parseFullVersion("$title $tag")

                if (fullVer.major == 0 && fullVer.minor == 0 && fullVer.patch == 0) continue

                val displayVersion = if (fullVer.buildNumber > 0) "${fullVer.name} (${fullVer.buildNumber})" else fullVer.name

                val assets = release.optJSONArray("assets")
                var selectedUrl: String? = null
                var selectedName: String? = null
                var selectedSize = 0L

                var universalUrl: String? = null
                var universalName: String? = null
                var universalSize = 0L

                var fallbackUrl: String? = null
                var fallbackName: String? = null
                var fallbackSize = 0L

                if (assets != null) {
                    val wantDebug = BuildConfig.DEBUG
                    for (a in 0 until assets.length()) {
                        val asset = assets.getJSONObject(a)
                        val name = asset.optString("name").orEmpty()
                        if (!name.endsWith(".apk", ignoreCase = true)) continue
                        val lower = name.lowercase()
                        val isDebugAsset = lower.contains("-debug") || lower.contains("_debug") || lower.contains(".debug")
                        val isReleaseAsset = lower.contains("-release") || lower.contains("_release")
                        if (!wantDebug && isDebugAsset) continue
                        if (wantDebug && isReleaseAsset) continue

                        val url = asset.optString("browser_download_url").orEmpty()
                        val size = asset.optLong("size", 0L)

                        if (appArch.isNotBlank() && appArch != "universal" && lower.contains(appArch.lowercase())) {
                            if (selectedUrl == null || (!wantDebug && isReleaseAsset)) {
                                selectedUrl = url
                                selectedName = name
                                selectedSize = size
                            }
                        } else if (lower.contains("universal")) {
                            if (universalUrl == null || (!wantDebug && isReleaseAsset)) {
                                universalUrl = url
                                universalName = name
                                universalSize = size
                            }
                        } else if (fallbackUrl == null || (!wantDebug && isReleaseAsset)) {
                            fallbackUrl = url
                            fallbackName = name
                            fallbackSize = size
                        }
                    }
                }

                val apkUrl = selectedUrl ?: universalUrl ?: fallbackUrl
                val apkName = selectedName ?: universalName ?: fallbackName
                val apkSize = when {
                    selectedUrl != null -> selectedSize
                    universalUrl != null -> universalSize
                    else -> fallbackSize
                }

                add(
                    ParsedRelease(
                        version = fullVer,
                        release = GithubRelease(
                            title = title,
                            tag = tag,
                            version = displayVersion,
                            body = release.optString("body").orEmpty(),
                            htmlUrl = release.optString("html_url").orEmpty().ifBlank { "$UpdateReleasesRepoUrl/releases" },
                            apkUrl = apkUrl,
                            apkName = apkName,
                            apkSizeBytes = apkSize,
                            publishedAt = release.optString("published_at").orEmpty(),
                            isNightly = release.optBoolean("prerelease", false),
                        ),
                    ),
                )
            }
        }
    }
}

private fun installedFullVersion(): FullVersion {
    val parsed = parseFullVersion(BuildConfig.VERSION_NAME)
    return if (parsed.buildNumber == 0) parsed.copy(buildNumber = BuildConfig.VERSION_CODE) else parsed
}

fun isNewerThanInstalled(candidateVersionText: String): Boolean =
    parseFullVersion(candidateVersionText) > installedFullVersion()

suspend fun downloadApk(
    context: Context,
    release: GithubRelease,
    other: ApkVerifier.OtherApp? = null,
    onProgress: (Float) -> Unit,
): Result<File> = withContext(Dispatchers.IO) {
    runCatching {
        val url = release.apkUrl ?: error("This release has no APK attached")
        val target = apkFileFor(context, release)

        if (isDownloaded(context, release, other) && ApkVerifier.verifyUpdateApk(context, target, other)) {
            onProgress(1f)
            return@runCatching target
        }
        ApkVerifier.updatesDir(context).listFiles()?.forEach { existing ->
            if (existing.isFile && existing.name != target.name) runCatching { existing.delete() }
        }
        if (target.exists()) target.delete()

        val temp = File(target.parentFile, "${target.name}.part")
        if (temp.exists()) temp.delete()

        val connection = ApkVerifier.openVerifiedConnection(url, allowNightlyLink = false)
        try {
            val declaredTotal = release.apkSizeBytes.takeIf { it > 0 }
                ?: connection.contentLengthLong.takeIf { it > 0 }
                ?: -1L
            if (declaredTotal > ApkVerifier.MaxApkBytes) {
                error("Update APK exceeds maximum allowed size")
            }

            connection.inputStream.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var written = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        written += read
                        if (written > ApkVerifier.MaxApkBytes) {
                            error("Update APK exceeded maximum allowed size")
                        }
                        output.write(buffer, 0, read)
                        if (declaredTotal > 0) onProgress((written.toFloat() / declaredTotal).coerceIn(0f, 1f))
                    }
                }
            }
        } finally {
            connection.disconnect()
        }

        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
        if (!ApkVerifier.verifyUpdateApk(context, target, other)) {
            target.delete()
            error("Update APK signature verification failed")
        }
        onProgress(1f)
        target
    }
}

fun apkFileFor(context: Context, release: GithubRelease): File =
    ApkVerifier.safeApkFile(context, release.apkName)

fun isDownloaded(context: Context, release: GithubRelease, other: ApkVerifier.OtherApp? = null): Boolean {
    val f = apkFileFor(context, release)
    if (!f.exists() || f.length() <= 0L) return false
    val sizeMatches = release.apkSizeBytes <= 0L || f.length() == release.apkSizeBytes
    return sizeMatches && ApkVerifier.verifyUpdateApk(context, f, other)
}

fun canInstallPackages(context: Context): Boolean =
    android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O ||
        context.packageManager.canRequestPackageInstalls()

fun requestInstallPermission(context: Context) {
    // many tv boxes have no page for one app, so it falls back to the whole list, then security, then settings
    val pages = listOf(
        Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:" + context.packageName)),
        Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES),
        Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS),
        Intent(android.provider.Settings.ACTION_SETTINGS),
    )
    pages.firstOrNull { page ->
        runCatching { context.startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }
}

fun installApk(context: Context, apk: File, other: ApkVerifier.OtherApp? = null): Boolean {
    if (!ApkVerifier.verifyUpdateApk(context, apk, other)) {
        runCatching { apk.delete() }
        return false
    }
    if (!canInstallPackages(context)) {
        requestInstallPermission(context)
        return false
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", apk)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching { context.startActivity(intent); true }.getOrDefault(false)
}

fun formatBytes(bytes: Long): String = when {
    bytes <= 0 -> "unknown size"
    bytes >= 1_000_000 -> String.format("%.1f MB", bytes / 1_000_000f)
    else -> String.format("%.0f KB", bytes / 1000f)
}

sealed interface BackgroundDownloadState {
    data object Idle : BackgroundDownloadState
    data class Downloading(val releaseTag: String, val progress: Float) : BackgroundDownloadState
    data class Ready(val releaseTag: String, val file: File) : BackgroundDownloadState
    data class Failed(val releaseTag: String, val message: String) : BackgroundDownloadState
}

private val bgDownloadLock = Any()
private var bgDownloadJob: Job? = null
private var bgDownloadTag: String? = null
private val _autoDownloadState = MutableStateFlow<BackgroundDownloadState>(BackgroundDownloadState.Idle)
val autoDownloadState: StateFlow<BackgroundDownloadState> = _autoDownloadState.asStateFlow()

@Suppress("DEPRECATION")
fun isOnUnmeteredWifi(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    } else {
        !cm.isActiveNetworkMetered
    }
}

/** Removes cached update APKs once the phone is already up to date (or older partial files). */
fun cleanupObsoleteUpdateApks(context: Context) {
    updateScope.launch {
        val active = synchronized(bgDownloadLock) { bgDownloadJob?.isActive == true }
        if (active) return@launch
        ApkVerifier.updatesDir(context).listFiles()?.forEach { file ->
            if (file.isFile) runCatching { file.delete() }
        }
    }
}

/**
 * Starts (or attaches to) a deduplicated background APK download on [updateScope].
 * Verifies package ID + signing certificate via [ApkVerifier] before exposing [BackgroundDownloadState.Ready].
 */
fun startBackgroundDownload(
    context: Context,
    release: GithubRelease,
    wifiOnly: Boolean = false,
    onReady: ((File) -> Unit)? = null,
) {
    if (release.apkUrl.isNullOrBlank()) return
    val appContext = context.applicationContext
    val releaseKey = release.tag.ifBlank { release.version }

    if (isDownloaded(appContext, release)) {
        val readyFile = apkFileFor(appContext, release)
        _autoDownloadState.value = BackgroundDownloadState.Ready(releaseKey, readyFile)
        onReady?.invoke(readyFile)
        return
    }
    if (wifiOnly && !isOnUnmeteredWifi(appContext)) return

    synchronized(bgDownloadLock) {
        if (bgDownloadJob?.isActive == true && bgDownloadTag == releaseKey) return
        bgDownloadJob?.cancel()
        bgDownloadTag = releaseKey
        _autoDownloadState.value = BackgroundDownloadState.Downloading(releaseKey, 0f)
        bgDownloadJob = updateScope.launch {
            var lastEmitted = -1f
            val result = downloadApk(appContext, release) { progress ->
                if (progress >= 1f || abs(progress - lastEmitted) >= 0.02f) {
                    lastEmitted = progress
                    _autoDownloadState.value = BackgroundDownloadState.Downloading(releaseKey, progress)
                }
            }
            result.fold(
                onSuccess = { file ->
                    _autoDownloadState.value = BackgroundDownloadState.Ready(releaseKey, file)
                    onReady?.invoke(file)
                },
                onFailure = { err ->
                    _autoDownloadState.value = BackgroundDownloadState.Failed(
                        releaseTag = releaseKey,
                        message = err.message ?: "Tải bản cập nhật thất bại",
                    )
                },
            )
            synchronized(bgDownloadLock) {
                if (bgDownloadTag == releaseKey) {
                    bgDownloadJob = null
                }
            }
        }
    }
}
