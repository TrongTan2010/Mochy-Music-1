// a module's sign-in in a sheet over its page: the library import's own browser bar, web view and apple scripts

package com.mochyy.mochymusic.ui.screens.settings.modules

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.importer.account.AccountService
import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.MochyModule
import com.mochyy.mochymusic.module.applemusic.AppleMusicModule
import com.mochyy.mochymusic.modules.soundcloud.SoundCloudModule
import com.mochyy.mochymusic.modules.security.ModuleUrlGuard
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.screens.settings.importsync.CaptureWebContent
import com.mochyy.mochymusic.ui.screens.settings.importsync.isDesktopSite
import com.mochyy.mochymusic.ui.screens.settings.importsync.onSignInTick
import com.mochyy.mochymusic.ui.screens.settings.importsync.showBrowserSignInSheet
import com.mochyy.mochymusic.ui.screens.settings.importsync.useDesktopSite
import com.mochyy.mochymusic.ui.screens.settings.importsync.useMobileSite
import com.mochyy.mochymusic.ui.screens.setup.onboarding.ProviderSquircle
import com.mochyy.mochymusic.viewmodels.ModulesViewModel

// domains belonging to mochy's own logins that a third-party module can't hijack via shared webview cookies
private val ProtectedSignInHosts = setOf(
    "google.com", "youtube.com", "googleapis.com", "discord.com", "discordapp.com",
    "spotify.com", "dropbox.com", "onedrive.live.com", "live.com", "microsoftonline.com",
    "last.fm", "libre.fm", "listenbrainz.org", "musicbrainz.org", "mochy-module-feed.mochyy.workers.dev",
)

private const val SoundCloudDesktopLibraryUrl = "https://soundcloud.com/you/library"

private fun isSoundCloudPostSignInPath(path: String): Boolean =
    path.contains("post-signin") || path.contains("post_signin") || path.contains("post-login")

private fun isSoundCloudLoginFormPath(path: String): Boolean {
    if (isSoundCloudPostSignInPath(path)) return false
    return path == "/signin" ||
        path == "/signin/" ||
        path == "/login" ||
        path == "/login/" ||
        path.startsWith("/authorize")
}

private const val SoundCloudTokenProbeJs = """
(function() {
  try {
    var m = /(?:^|;\s*)oauth_token=([^;]+)/i.exec(document.cookie || '');
    if (m && m[1] && m[1].length >= 10) return decodeURIComponent(m[1]);
    var stores = [window.localStorage, window.sessionStorage];
    for (var s = 0; s < stores.length; s++) {
      var st = stores[s];
      if (!st) continue;
      for (var i = 0; i < st.length; i++) {
        var k = st.key(i);
        var v = st.getItem(k);
        if (!v) continue;
        if (/oauth_token/i.test(k) && v.length >= 10 && v.charAt(0) !== '{') return v;
        if (v.indexOf('oauth_token') >= 0) {
          var jm = /"oauth_token"\s*:\s*"([^"]{10,})"/.exec(v);
          if (jm && jm[1]) return jm[1];
        }
      }
    }
    return null;
  } catch (e) { return null; }
})();
"""

private fun isAllowedSignInUrl(url: String, builtIn: Boolean): Boolean {
    if (!url.startsWith("https://", ignoreCase = true)) return false
    if (!ModuleUrlGuard.isSafeRemoteUrl(url)) return false
    if (builtIn) return true
    val host = runCatching { java.net.URI(url).host?.lowercase()?.trimEnd('.') }.getOrNull() ?: return false
    return ProtectedSignInHosts.none { blocked -> host == blocked || host.endsWith(".$blocked") }
}

/** opens the module's sign-in; [onDone] hears how it went once the account is in, the sheet closes itself */
fun PopupSheetState.showModuleSignInSheet(module: MochyModule, viewModel: ModulesViewModel, onDone: (AccountState) -> Unit) {
    val spec = module.signIn ?: return
    val builtIn = module.info.id == AppleMusicModule.Id || module.info.id == SoundCloudModule.Id
    if (!isAllowedSignInUrl(spec.startUrl, builtIn) || spec.sessionOrigins.any { !isAllowedSignInUrl(it, builtIn) }) {
        onDone(AccountState.Expired("lol nice try"))
        return
    }
    val id = module.info.id
    // apple music is the import's apple music: same page, same scripts pressing sign in and reading musickit's tokens
    val importService = if (id == AppleMusicModule.Id) AccountService.APPLE_MUSIC else null
    val apiHosts = if (id == SoundCloudModule.Id) setOf("soundcloud.com") else importService?.apiHosts.orEmpty()
    showBrowserSignInSheet(
        title = { stringResource(R.string.module_sign_in_to, module.info.name) },
        icon = {
            if (importService != null) ProviderSquircle(importService, size = 38.dp) else ModuleLogo(id, module.info.name, size = 38)
        },
        startUrl = spec.startUrl,
    ) { onUrlChange, close, modifier ->
        val finish: (AccountState) -> Unit = { state ->
            close()
            onDone(state)
        }
        var postSignInFirstSeenAtMs by remember { mutableLongStateOf(0L) }
        var lastDesktopRedirectAtMs by remember { mutableLongStateOf(0L) }
        DisposableEffect(Unit) {
            viewModel.resetSignIn()
            onDispose { }
        }
        CaptureWebContent(
            startUrl = spec.startUrl,
            playerOrigins = spec.sessionOrigins,
            apiHosts = apiHosts,
            desktopSite = spec.desktopSite,
            onHeader = { name, value, at -> viewModel.onSignInHeader(id, name, value, at, finish) },
            onTick = { view ->
                importService?.onSignInTick(
                    view,
                    onApplePageProbe = { viewModel.onApplePageProbe(id, it, finish) },
                    onCookies = { viewModel.onAppleCookies(id, it, finish) },
                )
                if (id == SoundCloudModule.Id) {
                    val cm = android.webkit.CookieManager.getInstance()
                    cm.flush()
                    val currentUrl = view.url
                    val originsToCheck = listOfNotNull(
                        "https://soundcloud.com",
                        "https://www.soundcloud.com",
                        "https://m.soundcloud.com",
                        "https://secure.soundcloud.com",
                        "https://api-v2.soundcloud.com",
                        "https://api-auth.soundcloud.com",
                        currentUrl?.takeIf { it.contains("soundcloud.com", ignoreCase = true) },
                    ).distinct()
                    var foundOAuthCookie = false
                    for (origin in originsToCheck) {
                        val cookies = runCatching { cm.getCookie(origin) }.getOrNull()
                        if (!cookies.isNullOrBlank() && cookies.contains("oauth_token=", ignoreCase = true)) {
                            foundOAuthCookie = true
                            viewModel.onSignInHeader(id, "cookie", cookies, origin, finish)
                        }
                    }
                    val parsedUrl = currentUrl?.let { runCatching { android.net.Uri.parse(it) }.getOrNull() }
                    val host = parsedUrl?.host?.lowercase().orEmpty()
                    val path = parsedUrl?.path?.lowercase().orEmpty()
                    if (host.endsWith("soundcloud.com") && !isSoundCloudLoginFormPath(path)) {
                        view.evaluateJavascript(SoundCloudTokenProbeJs) { raw ->
                            val token = raw
                                ?.takeIf { it.isNotBlank() && it != "null" }
                                ?.let { runCatching { org.json.JSONTokener(it).nextValue() as? String }.getOrNull() }
                                ?.takeIf { it.isNotBlank() && it != "null" }
                            if (token != null) {
                                viewModel.onSignInHeader(id, "oauth_token", token, currentUrl.orEmpty(), finish)
                            }
                        }
                    }

                    // SoundCloud's mobile web redirects finished logins to
                    // `m.soundcloud.com/signin/post-signin-redirect` (or app-upsell pages) which try
                    // to bounce to the Play Store and spin forever inside a WebView. Switch to Desktop
                    // UA and open `soundcloud.com/you/library` so the desktop SPA completes auth and
                    // sends `Authorization: OAuth ...` to api-v2.soundcloud.com.
                    val now = System.currentTimeMillis()
                    val onPostSignInDeadEnd = isSoundCloudPostSignInPath(path)
                    val onMobilePostLogin = host == "m.soundcloud.com" && (
                        onPostSignInDeadEnd ||
                            (foundOAuthCookie && !isSoundCloudLoginFormPath(path))
                        )
                    if (onMobilePostLogin || (host.endsWith("soundcloud.com") && onPostSignInDeadEnd)) {
                        if (postSignInFirstSeenAtMs == 0L) postSignInFirstSeenAtMs = now
                        val waitedEnough = foundOAuthCookie || (now - postSignInFirstSeenAtMs >= 1800L)
                        if (waitedEnough && now - lastDesktopRedirectAtMs >= 4500L) {
                            lastDesktopRedirectAtMs = now
                            cm.flush()
                            if (!view.isDesktopSite()) view.useDesktopSite()
                            view.loadUrl(SoundCloudDesktopLibraryUrl)
                        }
                    } else if (view.isDesktopSite() && host.endsWith("soundcloud.com") && isSoundCloudLoginFormPath(path)) {
                        // Bounced back to the login form on desktop UA -> switch back to mobile UA so the form fits.
                        postSignInFirstSeenAtMs = 0L
                        view.useMobileSite()
                        view.reload()
                    } else if (!onPostSignInDeadEnd) {
                        postSignInFirstSeenAtMs = 0L
                    }
                }
            },
            onExit = close,
            onUrlChange = onUrlChange,
            modifier = modifier,
        )
    }
}
