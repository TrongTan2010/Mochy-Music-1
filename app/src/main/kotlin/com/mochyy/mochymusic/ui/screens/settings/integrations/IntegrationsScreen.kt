// mochy → settings → integrations: the services mochy itself talks to; music accounts from modules live in the app graph now

package com.mochyy.mochymusic.ui.screens.settings.integrations

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.AccountNameKey
import com.mochyy.mochymusic.modules.graph.Slot
import com.mochyy.mochymusic.modules.graph.SlotCandidates
import com.mochyy.mochymusic.scrobble.ScrobbleSite
import com.mochyy.mochymusic.ui.screens.settings.appmanager.appManagerRoute
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.screens.settings.importsync.YouTubeSyncRoute
import com.mochyy.mochymusic.ui.screens.settings.importsync.rememberYouTubeSignedIn
import com.mochyy.mochymusic.ui.screens.settings.integrations.backup.BackupRoute
import com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordRoute
import com.mochyy.mochymusic.ui.screens.settings.integrations.navidrome.NavidromeIntegrationRoute
import com.mochyy.mochymusic.ui.screens.settings.integrations.soundcloud.SoundCloudIntegrationRoute
import com.mochyy.mochymusic.ui.screens.settings.integrations.spotify.SpotifyRoute
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.viewmodels.ModulesViewModel

const val IntegrationsRoute = "integrations_settings"

// brand tile colours so round logos read as crisp tiles
private val YouTubeMusicRed = Color(0xFFFF0000)
private val SoundCloudOrange = Color(0xFFFF5500)
private val AppleMusicPink = Color(0xFFFA233B)
private val SpotifyGreen = Color(0xFF1DB954)
private val NavidromeBlue = Color(0xFF0084FF)
// backup has no brand of its own, so its white cloud sits on a plain blue tile
private val BackupBlue = Color(0xFF2F7CF6)

@Composable
fun IntegrationsScreen(
    navController: NavController,
) {
    var refreshTick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshTick++ }

    val ytSignedIn = rememberYouTubeSignedIn()
    val ytName by rememberPreference(AccountNameKey, "")
    val soundCloudMod = remember(refreshTick) { ServiceIntegrationBackend.module(ServiceIds.SOUNDCLOUD) }
    val soundCloudState = remember(refreshTick) { soundCloudMod?.accountState() }
    val soundCloudProfile = remember(refreshTick) { soundCloudMod?.profile() }
    val appleMod = remember(refreshTick) { ServiceIntegrationBackend.module(ServiceIds.APPLE_MUSIC) }
    val appleState = remember(refreshTick) { appleMod?.accountState() }
    val appleProfile = remember(refreshTick) { appleMod?.profile() }
    val spotifyMod = remember(refreshTick) { ServiceIntegrationBackend.module(ServiceIds.SPOTIFY) }
    val spotifyState = remember(refreshTick) { spotifyMod?.accountState() }
    val spotifyProfile = remember(refreshTick) { spotifyMod?.profile() }
    val navidromeMod = remember(refreshTick) { ServiceIntegrationBackend.module(ServiceIds.NAVIDROME) }
    val navidromeState = remember(refreshTick) { navidromeMod?.accountState() }
    val navidromeProfile = remember(refreshTick) { navidromeMod?.profile() }

    val ytDesc = if (ytSignedIn) {
        ytName.takeIf { it.isNotBlank() }?.let { stringResource(R.string.integration_connected_as, it) }
            ?: stringResource(R.string.integration_connected)
    } else {
        stringResource(R.string.module_youtube_desc)
    }

    val soundCloudDesc = when {
        soundCloudMod == null -> stringResource(R.string.integration_pack_not_installed)
        soundCloudProfile?.displayName?.isNotBlank() == true ->
            stringResource(R.string.integration_connected_as, soundCloudProfile.handle ?: soundCloudProfile.displayName!!)
        soundCloudState is AccountState.SignedIn -> "Đã cài gói · Sẵn sàng phát nhạc"
        else -> "Đăng nhập & đồng bộ bài đã thích, danh sách phát"
    }

    val appleDesc = when {
        appleMod == null -> stringResource(R.string.integration_pack_not_installed)
        appleState is AccountState.SignedIn -> appleProfile?.region?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.integration_connected_as, it) }
            ?: stringResource(R.string.integration_connected)
        else -> stringResource(R.string.integration_apple_music_desc)
    }

    val spotifyDesc = when {
        spotifyMod == null -> stringResource(R.string.integration_pack_not_installed)
        spotifyState is AccountState.SignedIn -> spotifyProfile?.displayName?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.integration_connected_as, it) }
            ?: stringResource(R.string.integration_connected)
        else -> stringResource(R.string.integration_spotify_desc)
    }

    val navidromeDesc = when {
        navidromeMod == null -> stringResource(R.string.integration_pack_not_installed)
        navidromeState is AccountState.SignedIn -> navidromeProfile?.handle?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.integration_connected_as, it) }
            ?: stringResource(R.string.integration_connected)
        else -> stringResource(R.string.integration_navidrome_desc)
    }

    SubSettingsScaffold(
        title = stringResource(R.string.integrations),
        onBack = { navController.navigateUp() },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            IntegrationRow(
                name = stringResource(R.string.module_youtube_name),
                description = ytDesc,
                icon = R.drawable.provider_youtube_music,
                iconBackground = YouTubeMusicRed,
                onClick = { navController.navigate(YouTubeSyncRoute) },
            )
            IntegrationRow(
                name = "SoundCloud",
                description = soundCloudDesc,
                icon = R.drawable.integration_soundcloud,
                iconBackground = SoundCloudOrange,
                iconPadding = 6.dp,
                onClick = { navController.navigate(SoundCloudIntegrationRoute) },
            )
            IntegrationRow(
                name = stringResource(R.string.integration_apple_music_name),
                description = appleDesc,
                icon = R.drawable.provider_apple_music,
                iconBackground = AppleMusicPink,
                onClick = { navController.navigate(AppleMusicIntegrationRoute) },
            )
            IntegrationRow(
                name = stringResource(R.string.integration_spotify_name),
                description = spotifyDesc,
                icon = R.drawable.provider_spotify,
                iconBackground = SpotifyGreen,
                onClick = { navController.navigate(SpotifyRoute) },
            )
            IntegrationRow(
                name = stringResource(R.string.integration_navidrome_name),
                description = navidromeDesc,
                icon = R.drawable.provider_navidrome,
                iconBackground = NavidromeBlue,
                onClick = { navController.navigate(NavidromeIntegrationRoute) },
            )
            IntegrationRow(
                name = "Discord",
                description = stringResource(R.string.integration_discord_desc),
                icon = R.drawable.integration_discord,
                onClick = { navController.navigate(DiscordRoute) },
            )
            IntegrationRow(
                name = ScrobbleSite.LASTFM.label,
                description = stringResource(R.string.integration_scrobbling_desc, ScrobbleSite.LASTFM.label),
                icon = R.drawable.integration_lastfm,
                onClick = { navController.navigate(scrobbleServiceRoute(ScrobbleSite.LASTFM)) },
            )
            IntegrationRow(
                name = ScrobbleSite.LIBREFM.label,
                description = stringResource(R.string.integration_scrobbling_desc, ScrobbleSite.LIBREFM.label),
                icon = R.drawable.integration_librefm,
                onClick = { navController.navigate(scrobbleServiceRoute(ScrobbleSite.LIBREFM)) },
            )
            IntegrationRow(
                name = ScrobbleSite.LISTENBRAINZ.label,
                description = stringResource(R.string.integration_scrobbling_desc, ScrobbleSite.LISTENBRAINZ.label),
                icon = R.drawable.integration_listenbrainz,
                onClick = { navController.navigate(scrobbleServiceRoute(ScrobbleSite.LISTENBRAINZ)) },
            )
            IntegrationRow(
                name = stringResource(R.string.integration_backup_name),
                description = stringResource(R.string.integration_backup_desc),
                icon = R.drawable.backup,
                iconBackground = BackupBlue,
                iconPadding = 7.dp,
                onClick = { navController.navigate(BackupRoute) },
            )
        }

        Spacer(Modifier.height(140.dp))
    }
}

// the installed accounts by name: one, two, or the first two and how many more
@Composable
private fun accountsLine(names: List<String>): String = when (names.size) {
    1 -> stringResource(R.string.integration_music_accounts_one, names[0])
    2 -> stringResource(R.string.integration_music_accounts_two, names[0], names[1])
    else -> pluralStringResource(R.plurals.integration_music_accounts_more, names.size - 2, names[0], names[1], names.size - 2)
}
