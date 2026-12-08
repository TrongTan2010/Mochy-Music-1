// Offscreen WebView token harvester for Spotify's TOTP-protected /api/token web player endpoint.
// Approach inspired by BitChord (github.com/kushagrasinghx/BitChord, GPL-3.0): loading open.spotify.com
// with the user's sp_dc cookie lets Spotify's own web player bundle mint a genuine, non-anonymous bearer
// token that api.spotify.com, api-partner.spotify.com (Pathfinder), and spclient accept.

package com.mochyy.mochymusic.modules

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.mochyy.mochymusic.importer.account.DESKTOP_USER_AGENT
import com.mochyy.mochymusic.importer.account.SPOTIFY_TOKEN_HEADER
import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.MochyModule
import com.mochyy.mochymusic.module.ServiceHeaders
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.ui.screens.settings.importsync.spotifySignedInCookie
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import timber.log.Timber
import java.net.URI
import java.util.concurrent.atomic.AtomicReference

data class HarvestedSpotifyToken(
    val accessToken: String,
    val clientId: String?,
    val clientVersion: String?,
    val clientToken: String?,
    val expiresAtMs: Long,
)

object SpotifyWebTokenHarvester {

    private const val TAG = "SpotifyHarvester"
    private const val BRIDGE_NAME = "MochySpotifyHarvester"
    private const val HARVEST_TIMEOUT_MS = 18_000L
    private const val DEFAULT_TOKEN_TTL_MS = 55 * 60_000L
    private const val REFRESH_BUFFER_MS = 4 * 60_000L

    private val SPOTIFY_PLAYER_ORIGINS = setOf("https://open.spotify.com")
    private val SPOTIFY_STORAGE_ORIGINS = listOf(
        "https://open.spotify.com",
        "https://accounts.spotify.com",
    )

    private val harvestMutex = Mutex()

    @Volatile private var cachedSpDc: String? = null
    @Volatile private var cachedToken: HarvestedSpotifyToken? = null

    fun invalidate() {
        cachedSpDc = null
        cachedToken = null
    }

    /**
     * Ensures the installed Spotify module holds a fresh, non-anonymous Web Player access token.
     * Safe to call from any coroutine; no-ops quickly when the cached token is still valid.
     */
    suspend fun ensureFreshSession(
        context: Context,
        module: MochyModule?,
        explicitSpDc: String? = null,
        force: Boolean = false,
    ): Boolean {
        if (module == null || module.info.id != ServiceIds.SPOTIFY) return false
        if (!force && module.accountState() !is AccountState.SignedIn && explicitSpDc.isNullOrBlank()) return false

        val cookie = explicitSpDc?.trim()?.takeIf { it.length >= 16 }
            ?: spotifySignedInCookie()?.takeIf { it.length >= 16 }
            ?: cachedSpDc
            ?: return false

        val now = System.currentTimeMillis()
        val existing = cachedToken
        if (!force && existing != null && cachedSpDc == cookie && now < existing.expiresAtMs - REFRESH_BUFFER_MS) {
            return true
        }

        val harvested = harvest(context, cookie, force = force) ?: return false
        pushToModule(module, cookie, harvested)
        return true
    }

    /** Pushes a harvested token + sp_dc cookie into [SpotifyModule] via its standard header bridge. */
    fun pushToModule(module: MochyModule, spDc: String, harvested: HarvestedSpotifyToken) {
        val origin = "https://open.spotify.com/"
        module.onSignInHeader(ServiceHeaders.SPOTIFY_COOKIE, spDc, origin)
        harvested.clientToken?.takeIf { it.isNotBlank() }?.let { ct ->
            module.onSignInHeader("client-token", ct, "https://clienttoken.spotify.com/v1/clienttoken")
        }
        val payload = JSONObject().apply {
            put("token", harvested.accessToken)
            put("anonymous", false)
            harvested.clientId?.takeIf { it.isNotBlank() }?.let { put("clientId", it) }
            harvested.clientVersion?.takeIf { it.isNotBlank() }?.let { put("clientVersion", it) }
            put("expiresAt", harvested.expiresAtMs)
        }.toString()
        module.onSignInHeader(SPOTIFY_TOKEN_HEADER, payload, "https://open.spotify.com/api/token")
    }

    /**
     * Loads https://open.spotify.com/ in a short-lived offscreen WebView with [spDcCookie] applied
     * and captures the genuine non-anonymous bearer token minted by Spotify's web player bundle.
     */
    suspend fun harvest(
        context: Context,
        spDcCookie: String,
        force: Boolean = false,
    ): HarvestedSpotifyToken? {
        val cleanCookie = spDcCookie.trim().removePrefix("sp_dc=").substringBefore(';').trim()
        if (cleanCookie.length < 16) return null

        val now = System.currentTimeMillis()
        cachedToken?.let { existing ->
            if (!force && cachedSpDc == cleanCookie && now < existing.expiresAtMs - REFRESH_BUFFER_MS) {
                return existing
            }
        }

        return harvestMutex.withLock {
            val recheckNow = System.currentTimeMillis()
            cachedToken?.let { existing ->
                if (!force && cachedSpDc == cleanCookie && recheckNow < existing.expiresAtMs - REFRESH_BUFFER_MS) {
                    return@withLock existing
                }
            }
            val result = withContext(Dispatchers.Main) {
                harvestOnMain(context.applicationContext, cleanCookie)
            }
            if (result != null) {
                cachedSpDc = cleanCookie
                cachedToken = result
                Timber.tag(TAG).d("Harvested genuine Spotify token (clientId=%s)", result.clientId != null)
            } else {
                Timber.tag(TAG).w("Offscreen Spotify token harvest timed out or failed")
            }
            result
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private suspend fun harvestOnMain(appContext: Context, cookie: String): HarvestedSpotifyToken? {
        val deferred = CompletableDeferred<HarvestedSpotifyToken?>()
        val capturedClientToken = AtomicReference<String?>(null)
        val capturedClientVersion = AtomicReference<String?>(null)
        val activePageUrl = AtomicReference<String?>(null)

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setCookie("https://open.spotify.com/", "sp_dc=$cookie; Domain=.spotify.com; Path=/; Secure")
        cm.setCookie("https://accounts.spotify.com/", "sp_dc=$cookie; Domain=.spotify.com; Path=/; Secure")
        cm.flush()

        // Wipe open.spotify.com web storage so Spotify doesn't reuse an expired cached token
        // and is forced to mint a fresh non-anonymous token through /api/token.
        runCatching {
            val storage = WebStorage.getInstance()
            SPOTIFY_STORAGE_ORIGINS.forEach { storage.deleteOrigin(it) }
        }

        val bridge = HarvesterBridge(
            deferred = deferred,
            capturedClientToken = capturedClientToken,
            capturedClientVersion = capturedClientVersion,
            activePageUrl = activePageUrl,
        )

        var webView: WebView? = null
        return try {
            webView = WebView(appContext).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.userAgentString = DESKTOP_USER_AGENT
                cm.setAcceptThirdPartyCookies(this, true)
                addJavascriptInterface(bridge, BRIDGE_NAME)

                webChromeClient = object : android.webkit.WebChromeClient() {
                    override fun onPermissionRequest(request: android.webkit.PermissionRequest) {
                        val origin = request.origin?.toString()
                        val protectedMedia = arrayOf(android.webkit.PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID)
                        if (isAllowedSpotifyUrl(origin) && request.resources.any { it == android.webkit.PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }) {
                            request.grant(protectedMedia)
                        } else {
                            request.deny()
                        }
                    }
                }

                if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                    runCatching {
                        WebViewCompat.addDocumentStartJavaScript(this, HARVEST_HOOK_JS, SPOTIFY_PLAYER_ORIGINS)
                    }
                }

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                        !isAllowedSpotifyUrl(request.url?.toString())

                    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                        activePageUrl.set(url)
                        if (isAllowedSpotifyUrl(url)) {
                            view.evaluateJavascript(HARVEST_HOOK_JS, null)
                        }
                    }

                    override fun onPageFinished(view: WebView, url: String?) {
                        activePageUrl.set(url)
                        if (isAllowedSpotifyUrl(url)) {
                            view.evaluateJavascript(HARVEST_HOOK_JS, null)
                            view.evaluateJavascript(HARVEST_PROBE_JS, null)
                        }
                    }
                }
                loadUrl("https://open.spotify.com/")
            }
            withTimeoutOrNull(HARVEST_TIMEOUT_MS) { deferred.await() }
        } catch (t: Throwable) {
            Timber.tag(TAG).w(t, "Spotify offscreen WebView harvest threw")
            null
        } finally {
            runCatching {
                webView?.stopLoading()
                webView?.removeJavascriptInterface(BRIDGE_NAME)
                webView?.destroy()
            }
        }
    }

    private fun isAllowedSpotifyUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
        return host == "spotify.com" || host.endsWith(".spotify.com") || host == "scdn.co" || host.endsWith(".scdn.co")
    }

    @androidx.annotation.Keep
    private class HarvesterBridge(
        private val deferred: CompletableDeferred<HarvestedSpotifyToken?>,
        private val capturedClientToken: AtomicReference<String?>,
        private val capturedClientVersion: AtomicReference<String?>,
        private val activePageUrl: AtomicReference<String?>,
    ) {
        @JavascriptInterface
        fun onTokenPayload(raw: String?) {
            if (raw.isNullOrBlank() || deferred.isCompleted) return
            val url = activePageUrl.get()
            if (url != null && !isAllowedSpotifyUrl(url)) return
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return
            val anon = if (obj.has("isAnonymous")) obj.optBoolean("isAnonymous", false) else false
            if (anon) return
            val tok = obj.optString("accessToken").trim()
            if (tok.length < 20) return
            val cid = obj.optString("clientId").trim().takeIf { it.isNotEmpty() }
            val exp = obj.optLong("accessTokenExpirationTimestampMs", 0L)
                .takeIf { it > System.currentTimeMillis() + 60_000L }
                ?: (System.currentTimeMillis() + DEFAULT_TOKEN_TTL_MS)
            deferred.complete(
                HarvestedSpotifyToken(
                    accessToken = tok,
                    clientId = cid,
                    clientVersion = capturedClientVersion.get(),
                    clientToken = capturedClientToken.get(),
                    expiresAtMs = exp,
                ),
            )
        }

        @JavascriptInterface
        fun onClientMeta(clientVersion: String?, clientToken: String?) {
            clientVersion?.trim()?.takeIf { it.isNotEmpty() }?.let { capturedClientVersion.set(it) }
            clientToken?.trim()?.takeIf { it.isNotEmpty() }?.let { capturedClientToken.set(it) }
        }
    }

    private val HARVEST_HOOK_JS = """
        (function() {
          if (window.__mochyHarvesterHooked) return;
          window.__mochyHarvesterHooked = true;
          function isTokenUrl(u) {
            try {
              var s = String(u || '');
              return s.indexOf('/api/token') !== -1 || s.indexOf('/get_access_token') !== -1;
            } catch (e) { return false; }
          }
          function isClientTokenUrl(u) {
            try { return String(u || '').indexOf('/clienttoken') !== -1; } catch (e) { return false; }
          }
          function reportToken(body) {
            try { if (body) window.$BRIDGE_NAME.onTokenPayload(String(body)); } catch (e) {}
          }
          function reportClientToken(body) {
            try {
              var ct = JSON.parse(body);
              var tok = ct && ct.granted_token && ct.granted_token.token;
              if (tok) window.$BRIDGE_NAME.onClientMeta(null, String(tok));
            } catch (e) {}
          }
          var origFetch = window.fetch;
          if (origFetch) {
            window.fetch = function(input, init) {
              var url = (typeof input === 'string') ? input : (input && input.url) || '';
              var res = origFetch.apply(this, arguments);
              if (isTokenUrl(url)) {
                try {
                  res.then(function(r) { r.clone().text().then(reportToken).catch(function() {}); }).catch(function() {});
                } catch (e) {}
              } else if (isClientTokenUrl(url)) {
                try {
                  res.then(function(r) { r.clone().text().then(reportClientToken).catch(function() {}); }).catch(function() {});
                } catch (e) {}
              }
              return res;
            };
          }
          var origOpen = XMLHttpRequest.prototype.open;
          XMLHttpRequest.prototype.open = function(method, url) {
            this.__mochyHarvestUrl = url;
            return origOpen.apply(this, arguments);
          };
          var origSend = XMLHttpRequest.prototype.send;
          XMLHttpRequest.prototype.send = function() {
            var xhr = this;
            try {
              xhr.addEventListener('load', function() {
                if (isTokenUrl(xhr.__mochyHarvestUrl)) reportToken(xhr.responseText);
                else if (isClientTokenUrl(xhr.__mochyHarvestUrl)) reportClientToken(xhr.responseText);
              });
            } catch (e) {}
            return origSend.apply(this, arguments);
          };
        })();
    """.trimIndent()

    private val HARVEST_PROBE_JS = """
        (function() {
          try {
            var cfgEl = document.getElementById('appServerConfig');
            if (cfgEl && cfgEl.textContent) {
              var cfg = JSON.parse(atob(cfgEl.textContent.trim()));
              if (cfg && cfg.clientVersion) window.$BRIDGE_NAME.onClientMeta(String(cfg.clientVersion), null);
            }
            var sessionEl = document.getElementById('session');
            if (sessionEl && sessionEl.textContent) {
              window.$BRIDGE_NAME.onTokenPayload(sessionEl.textContent);
            }
          } catch (e) {}
        })();
    """.trimIndent()
}
