// App.kt

package com.mochyy.mochymusic

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.datastore.preferences.core.edit
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.svg.SvgDecoder
import coil3.request.CachePolicy
import coil3.request.allowHardware
import coil3.request.crossfade
import com.music.innertube.YouTube
import com.music.innertube.models.IpVersion
import com.music.innertube.models.YouTubeLocale
import com.music.kugou.KuGou
import com.mochyy.mochymusic.constants.*
import com.mochyy.mochymusic.di.ApplicationScope
import com.mochyy.mochymusic.i18n.AppLanguage
import com.mochyy.mochymusic.extensions.toEnum
import com.mochyy.mochymusic.ui.theme.AppFonts
import com.mochyy.mochymusic.utils.CrashHandler
import com.mochyy.mochymusic.utils.PreferencesCache
import com.mochyy.mochymusic.utils.cipher.CipherDeobfuscator
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.AppProxy
import com.mochyy.mochymusic.utils.BotDetectionMitigator
import com.mochyy.mochymusic.utils.isMainProcess
import com.mochyy.mochymusic.utils.reportException
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import com.mochyy.mochymusic.link.isTelevision

// one character from each system fallback font titles commonly reach for: japanese, chinese, korean, emoji
private const val FallbackFontWarmup = "あ漢한😀"

@HiltAndroidApp
class App : Application(), SingletonImageLoader.Factory {

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    @Inject
    lateinit var musicDatabase: com.mochyy.mochymusic.db.MusicDatabase

    // only built once a tv is paired, it pulls in the downloads
    @Inject
    lateinit var phoneLink: dagger.Lazy<com.mochyy.mochymusic.link.phone.PhoneLinkHost>

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        // a profile switch moves the data folders, so it happens before any content provider or preference opens a file
        com.mochyy.mochymusic.profiles.ProfileSwap.applyPending(this)
    }

    override fun onCreate() {
        // init random-key vault first so transfer restore and settings can use it right away
        com.mochyy.mochymusic.utils.SecretVault.init(this)
        com.mochyy.mochymusic.importer.transfer.TransferRestore.applyPending(this)
        super.onCreate()

        // Start warming DataStore cache immediately on IO so UI/settings never block the main thread
        PreferencesCache.start(this, applicationScope)
        // Warm Liquid Glass shader off the main thread so the first Compose frame never stalls compiling AGSL/GLSL
        com.mochyy.mochymusic.ui.component.BuiltInLiquidGlass.warmUp(applicationScope)
        // Clean up leftover transfer folders off the main thread
        applicationScope.launch(Dispatchers.IO) {
            runCatching { com.mochyy.mochymusic.playback.StoragePlaces.cleanUpLeftovers(this@App) }
        }

        AppLanguage.initialize(this)
        CrashHandler.install(this)

        // share one okhttp connection pool and dispatcher between innertube, coil, and the rest of the app
        YouTube.configureSharedPool(AppProxy.connectionPool, AppProxy.dispatcher)
        CipherDeobfuscator.initialize(this)

        if (BuildConfig.DEBUG || BuildConfig.BUILD_TYPE == "fast") {
            Timber.plant(Timber.DebugTree())
        }

        com.mochyy.mochymusic.profiles.ProfileIdentity.start(this, applicationScope)
        if (!isTelevision() && isMainProcess(this)) AppFonts.start(this, applicationScope)
        // tokens saved before the vault existed are sealed on the first start after the update
        applicationScope.launch(kotlinx.coroutines.Dispatchers.IO) { (dataStore as? com.mochyy.mochymusic.utils.SecretPreferences)?.sealLeftovers() }
        com.mochyy.mochymusic.utils.NotRecommended.init(this)

        applicationScope.launch(Dispatchers.IO) {
            // Wait until after the launch intro and initial Home render so this write transaction doesn't contend with Home's DB reads
            com.mochyy.mochymusic.ui.launch.LaunchGate.awaitIntro()
            kotlinx.coroutines.delay(2_500L)
            try {
                musicDatabase.query { purgeTimestampArtists() }
            } catch (e: Exception) {
                reportException(e)
            }
        }

        applicationScope.launch(Dispatchers.IO) {
            initializeSettings()
            observeSettingsChanges()
        }

        // Pre-warm InnerTubeX (off main thread) only after Home's first interactive frames have settled.
        // PoToken WebView is intentionally NOT booted at startup: creating Chromium WebView runs on the
        // main thread and freezes the UI, while VISIONOS plays YouTube without a PoToken (web fallback mints lazily).
        applicationScope.launch(Dispatchers.IO) {
            com.mochyy.mochymusic.ui.launch.LaunchGate.awaitIntro()
            kotlinx.coroutines.delay(4_500L)
            runCatching { com.mochyy.mochymusic.utils.YTPlayerUtils.preWarmInnerTubeX() }
        }

        applicationScope.launch(Dispatchers.IO) {
            // only boot the background link service at process start when the user opted in and a paired tv needs it;
            // otherwise MainActivity.onStart brings the link up while on screen and tears it down when closed
            if (isTelevision() || !com.mochyy.mochymusic.link.phone.PhoneLinkHost.shouldStartInBackground(this@App)) return@launch
            com.mochyy.mochymusic.ui.launch.LaunchGate.awaitIntro()
            phoneLink.get().refresh()
            com.mochyy.mochymusic.link.phone.PhoneLinkService.start(this@App)
        }

        applicationScope.launch(Dispatchers.IO) {
            // Local songs whose cover file was cleared away get it back from the song's own file.
            // Staggered after the intro so disk/DB scans never contend with Home's first frames.
            com.mochyy.mochymusic.ui.launch.LaunchGate.awaitIntro()
            kotlinx.coroutines.delay(3_500L)
            runCatching { com.mochyy.mochymusic.importer.LocalArtwork.repair(this@App, musicDatabase) }
                .onFailure { Timber.w(it, "Repairing local covers failed") }
            // once: the cover every song of an album saved for itself becomes one shared file, and huge ones shrink
            runCatching { com.mochyy.mochymusic.importer.LocalArtwork.compact(this@App) }
                .onFailure { Timber.w(it, "Sharing out local covers failed") }
        }

        applicationScope.launch(Dispatchers.Default) {
            // the first japanese, korean or emoji title loaded its system font inside a scroll frame (6 ms on the avd); here it loads once, off the main thread
            com.mochyy.mochymusic.ui.launch.LaunchGate.awaitIntro()
            runCatching { android.graphics.Paint().measureText(FallbackFontWarmup) }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        AppLanguage.refreshApplicationResources(this)
    }

    private suspend fun initializeSettings() {
        val settings = dataStore.data.first()
        com.mochyy.mochymusic.utils.OfflineMode.set(settings[OfflineModeKey] ?: false)
        com.mochyy.mochymusic.utils.DataSaver.attach(this)
        val locale = AppLanguage.systemLocale(this)
        val languageTag = locale.language

        YouTube.locale = YouTubeLocale(
            gl = settings[ContentCountryKey]?.takeIf { it != SYSTEM_DEFAULT }
                ?: locale.country.takeIf { it in CountryCodeToName }
                ?: "US",
            hl = settings[ContentLanguageKey]?.takeIf { it != SYSTEM_DEFAULT }
                ?: locale.language.takeIf { it in LanguageCodeToName }
                ?: languageTag.takeIf { it in LanguageCodeToName }
                ?: "en"
        )

        if (languageTag == "zh-TW") {
            KuGou.useTraditionalChinese = true
        }

        // before anything asks youtube, so the first requests already go through the proxy
        AppProxy.apply(AppProxy.configFrom(settings))

        YouTube.useLoginForBrowse = settings[UseLoginForBrowse] ?: true
        YouTube.ipVersion = settings[IpVersionKey]?.toEnum(defaultValue = IpVersion.AUTO) ?: IpVersion.AUTO
        com.mochyy.mochymusic.utils.YTPlayerUtils.backend =
            settings[StreamBackendKey]?.toEnum(defaultValue = StreamBackend.INNERTUBEX) ?: StreamBackend.INNERTUBEX
        com.mochyy.mochymusic.utils.YTPlayerUtils.accountIsPremium = settings[YtAccountIsPremiumKey]
        com.mochyy.mochymusic.utils.YTPlayerUtils.onPremiumDetected = { isPremium ->
            applicationScope.launch(Dispatchers.IO) {
                runCatching { dataStore.edit { it[YtAccountIsPremiumKey] = isPremium } }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "updates",
                getString(R.string.update_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = getString(R.string.update_channel_desc)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }

        // Reuse the initial DataStore snapshot for one-time migrations instead of launching
        // extra cold-start coroutines and redundant disk reads on every app launch.
        if (settings[CrossmixDefaultMovedKey] != true) {
            applicationScope.launch(Dispatchers.IO) {
                try {
                    dataStore.edit { prefs ->
                        if (prefs[CrossmixModeKey] == CrossmixMode.AUTO_CROSSFADE.name) prefs[CrossmixModeKey] = CrossmixMode.CROSSMIX.name
                        prefs[CrossmixDefaultMovedKey] = true
                    }
                } catch (e: Exception) {
                    reportException(e)
                }
            }
        }

        if ((settings[LyricsCacheWipeKey] ?: 0) < LyricsCacheWipeGeneration) {
            applicationScope.launch(Dispatchers.IO) {
                try {
                    musicDatabase.clearFetchedLyrics(
                        keepProviders = listOf(
                            com.mochyy.mochymusic.viewmodels.LyricsMenuViewModel.USER_EDITED,
                            "Manual",
                        ),
                    )
                    dataStore.edit { it[LyricsCacheWipeKey] = LyricsCacheWipeGeneration }
                } catch (e: Exception) {
                    reportException(e)
                }
            }
        }
    }

    private fun observeSettingsChanges() {
        // Consolidate all 9 preference observers into one DataStore collector so writing any
        // single preference wakes 1 coroutine instead of 9, dispatching only keys that changed.
        applicationScope.launch(Dispatchers.IO) {
            val unset = Any()
            var lastOffline: Any? = unset
            var lastVisitorData: Any? = unset
            var lastDataSyncId: Any? = unset
            var lastCookie: Any? = unset
            var lastAccountPremium: Any? = unset
            var lastLocalePair: Any? = unset
            var lastProxyConfig: Any? = unset
            var lastIpVersion: Any? = unset
            var lastStreamBackend: Any? = unset
            var visitorFetchJob: Job? = null

            dataStore.data.collect { prefs ->
                val offline = prefs[OfflineModeKey] ?: false
                if (offline != lastOffline) {
                    lastOffline = offline
                    com.mochyy.mochymusic.utils.OfflineMode.set(offline)
                }

                val visitorData = prefs[VisitorDataKey]
                if (visitorData != lastVisitorData) {
                    lastVisitorData = visitorData
                    val validVisitor = visitorData?.takeIf { it != "null" }
                    if (validVisitor != null) {
                        visitorFetchJob?.cancel()
                        YouTube.visitorData = validVisitor
                    } else if (visitorFetchJob?.isActive != true) {
                        visitorFetchJob = applicationScope.launch(Dispatchers.IO) {
                            val fetched = runCatching { YouTube.visitorData().getOrNull() }.getOrNull()
                            if (fetched != null) {
                                YouTube.visitorData = fetched
                                runCatching {
                                    dataStore.edit { settings ->
                                        settings[VisitorDataKey] = fetched
                                    }
                                }
                            }
                        }
                    }
                }

                val dataSyncId = prefs[DataSyncIdKey]
                if (dataSyncId != lastDataSyncId) {
                    lastDataSyncId = dataSyncId
                    YouTube.dataSyncId = dataSyncId?.let {
                        it.takeIf { !it.contains("||") }
                            ?: it.takeIf { it.endsWith("||") }?.substringBefore("||")
                            ?: it.substringAfter("||")
                    }
                }

                val cookie = prefs[InnerTubeCookieKey]
                if (cookie != lastCookie) {
                    lastCookie = cookie
                    try {
                        YouTube.cookie = cookie?.takeIf { it.isNotBlank() }
                    } catch (e: Exception) {
                        Timber.e(e, "Could not parse cookie. Clearing existing cookie.")
                        forgetAccount(this@App)
                    }
                }

                val isPremium = prefs[YtAccountIsPremiumKey]
                if (isPremium != lastAccountPremium) {
                    lastAccountPremium = isPremium
                    com.mochyy.mochymusic.utils.YTPlayerUtils.accountIsPremium = isPremium
                }

                val localePair = prefs[ContentCountryKey] to prefs[ContentLanguageKey]
                if (localePair != lastLocalePair) {
                    lastLocalePair = localePair
                    val (contentCountry, contentLanguage) = localePair
                    // UI language must not silently change content preferences.
                    val systemLocale = AppLanguage.systemLocale(this@App)
                    YouTube.locale = YouTubeLocale(
                        gl = contentCountry?.takeIf { it != SYSTEM_DEFAULT }
                            ?: systemLocale.country.takeIf { it in CountryCodeToName }
                            ?: "US",
                        hl = contentLanguage?.takeIf { it != SYSTEM_DEFAULT }
                            ?: systemLocale.toLanguageTag().takeIf { it in LanguageCodeToName }
                            ?: systemLocale.language.takeIf { it in LanguageCodeToName }
                            ?: "en"
                    )
                }

                val proxyConfig = AppProxy.configFrom(prefs)
                if (proxyConfig != lastProxyConfig) {
                    lastProxyConfig = proxyConfig
                    // a new way out gets a fresh guest session too, the old one may be what youtube flagged
                    if (AppProxy.apply(proxyConfig) && YouTube.cookie == null) BotDetectionMitigator.rotateGuestSession()
                }

                val ipVersion = prefs[IpVersionKey]
                if (ipVersion != lastIpVersion) {
                    lastIpVersion = ipVersion
                    YouTube.ipVersion = ipVersion?.toEnum(defaultValue = IpVersion.AUTO) ?: IpVersion.AUTO
                }

                val streamBackend = prefs[StreamBackendKey]?.toEnum(defaultValue = StreamBackend.INNERTUBEX) ?: StreamBackend.INNERTUBEX
                if (streamBackend != lastStreamBackend) {
                    lastStreamBackend = streamBackend
                    com.mochyy.mochymusic.utils.YTPlayerUtils.backend = streamBackend
                }
            }
        }
    }

    // frees ui-only caches, webviews, kuromoji and sqlite pages when hidden or short on ram while leaving playback and dac untouched
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        com.mochyy.mochymusic.utils.AppMemory.onTrimMemory(this, level, applicationScope)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        // read from the already-warmed preferences cache so the first image never blocks the main thread
        val cacheSize = com.mochyy.mochymusic.utils.PreferencesCache.current(dataStore)[MaxImageCacheSizeKey] ?: 512
        return ImageLoader.Builder(this).apply {
            components {
                add(coil3.network.okhttp.OkHttpNetworkFetcherFactory(callFactory = { AppProxy.sharedClient }))
                add(SvgDecoder.Factory())
                add(com.mochyy.mochymusic.utils.ImageRetry)
            }
            // Snappier fade + inexact precision so Coil reuses already-decoded covers across hero, list & mini-player
            crossfade(200)
            precision(coil3.size.Precision.INEXACT)
            allowHardware(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)

            memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.18)
                    .strongReferencesEnabled(true)
                    .weakReferencesEnabled(true)
                    .build()
            }
            if (cacheSize == 0) {
                diskCachePolicy(CachePolicy.DISABLED)
            } else {
                diskCache {
                    DiskCache.Builder()
                        .directory(cacheDir.resolve("coil"))
                        .maxSizeBytes(cacheSize * 1024 * 1024L)
                        .build()
                }
            }
        }.build()
    }

    companion object {
        suspend fun forgetAccount(context: Context) {
            Timber.d("forgetAccount: Starting logout process")

            Timber.d("forgetAccount: Clearing DataStore preferences")
            context.dataStore.edit { settings ->
                settings.remove(InnerTubeCookieKey)
                settings.remove(VisitorDataKey)
                settings.remove(DataSyncIdKey)
                settings.remove(AccountNameKey)
                settings.remove(AccountEmailKey)
                settings.remove(AccountChannelHandleKey)
                settings.remove(YtAccountIsPremiumKey)
                settings.remove(LastFullSyncKey)
                settings.remove(YtSyncHoldKey)
                settings.remove(SelectedYtmPlaylistsKey)
                settings.remove(YtSyncSourcesTaggedKey)
            }
            Timber.d("forgetAccount: DataStore preferences cleared")

            Timber.d("forgetAccount: Clearing YouTube object auth state")
            YouTube.cookie = null
            YouTube.visitorData = null
            YouTube.dataSyncId = null
            com.mochyy.mochymusic.utils.YTPlayerUtils.accountIsPremium = null
            com.mochyy.mochymusic.importer.YouTubeLikesMemory.clear(context)
            com.mochyy.mochymusic.importer.PendingYouTubeLikes.clear(context)
            com.mochyy.mochymusic.importer.PlaylistAddedHere.clearAll(context)

            Timber.d("forgetAccount: Clearing WebView CookieManager & WebStorage")
            withContext(Dispatchers.Main) {
                android.webkit.CookieManager.getInstance().apply {
                    removeAllCookies { removed ->
                        Timber.d("forgetAccount: CookieManager.removeAllCookies callback: removed=$removed")
                    }
                    flush()
                }
                android.webkit.WebStorage.getInstance().apply {
                    listOf(
                        "https://music.youtube.com",
                        "https://www.youtube.com",
                        "https://youtube.com",
                        "https://accounts.google.com",
                        "https://google.com",
                    ).forEach { origin -> runCatching { deleteOrigin(origin) } }
                }
            }
            Timber.d("forgetAccount: Logout process complete")
        }
    }
}
