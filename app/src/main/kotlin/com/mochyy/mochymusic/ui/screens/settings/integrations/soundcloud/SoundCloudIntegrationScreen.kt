package com.mochyy.mochymusic.ui.screens.settings.integrations.soundcloud

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backend.ServiceLinkResolver
import com.mochyy.mochymusic.constants.HomeSearchProviderKey
import com.mochyy.mochymusic.constants.PreferredShareLinkSourceKey
import com.mochyy.mochymusic.constants.SoundCloudAutoSyncKey
import com.mochyy.mochymusic.constants.SoundCloudSyncLikesKey
import com.mochyy.mochymusic.constants.SoundCloudSyncPlaylistsKey
import com.mochyy.mochymusic.constants.SpotifyClientModeKey
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.ui.screens.settings.integrations.ServiceIntegrationPage
import com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordSectionTitle
import com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordSwitchCard
import com.mochyy.mochymusic.utils.rememberPreference

const val SoundCloudIntegrationRoute = "integrations_settings/soundcloud"

private val SoundCloudOrange = Color(0xFFFF5500)

@Composable
fun SoundCloudIntegrationScreen(navController: NavController) {
    val name = "SoundCloud"
    val (homeProvider, setHomeProvider) = rememberPreference(HomeSearchProviderKey, defaultValue = "")
    val (_, setLegacySpotifyMode) = rememberPreference(SpotifyClientModeKey, defaultValue = false)
    val (preferredLinkSource, setPreferredLinkSource) = rememberPreference(
        PreferredShareLinkSourceKey,
        defaultValue = ServiceLinkResolver.SOURCE_AUTO,
    )
    val (autoSync, setAutoSync) = rememberPreference(SoundCloudAutoSyncKey, defaultValue = true)
    val (syncLikes, setSyncLikes) = rememberPreference(SoundCloudSyncLikesKey, defaultValue = true)
    val (syncPlaylists, setSyncPlaylists) = rememberPreference(SoundCloudSyncPlaylistsKey, defaultValue = true)

    val isSoundCloudHomeActive = homeProvider == ServiceIds.SOUNDCLOUD

    ServiceIntegrationPage(
        serviceId = ServiceIds.SOUNDCLOUD,
        title = name,
        subtitle = "Cài gói mochy-soundcloud.mochypck để phát nhạc MP3 / HLS Opus, khám phá, tìm kiếm, sao chép link SoundCloud và đồng bộ bài đã thích.",
        packHighlights = "Phát nhạc MP3 / HLS Opus · Tìm kiếm & Khám phá · Thông tin bài hát · Sao chép link SoundCloud · Đồng bộ bài đã thích & Playlist",
        brandIcon = R.drawable.integration_soundcloud,
        brandTint = SoundCloudOrange,
        navController = navController,
        extraContent = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DiscordSectionTitle(stringResource(R.string.svc_home_search_section))
                DiscordSwitchCard(
                    title = stringResource(R.string.svc_use_for_home_search_title, name),
                    description = stringResource(R.string.svc_use_for_home_search_desc, name),
                    checked = isSoundCloudHomeActive,
                    onCheckedChange = { on ->
                        setHomeProvider(if (on) ServiceIds.SOUNDCLOUD else "")
                        setLegacySpotifyMode(false)
                    },
                )
                DiscordSwitchCard(
                    title = "Ưu tiên sao chép link SoundCloud",
                    description = "Khi sao chép link bài hát, ưu tiên lấy link SoundCloud nếu có",
                    checked = preferredLinkSource == ServiceLinkResolver.SOURCE_SOUNDCLOUD,
                    onCheckedChange = { on ->
                        setPreferredLinkSource(
                            if (on) ServiceLinkResolver.SOURCE_SOUNDCLOUD else ServiceLinkResolver.SOURCE_AUTO,
                        )
                    },
                )

                DiscordSectionTitle(stringResource(R.string.svc_sync_section_title))
                DiscordSwitchCard(
                    title = stringResource(R.string.svc_sync_auto_title),
                    description = stringResource(R.string.svc_sync_auto_desc),
                    checked = autoSync,
                    onCheckedChange = setAutoSync,
                )
                DiscordSwitchCard(
                    title = stringResource(R.string.svc_sync_likes_title),
                    description = stringResource(R.string.svc_sync_likes_desc),
                    checked = syncLikes,
                    onCheckedChange = setSyncLikes,
                )
                DiscordSwitchCard(
                    title = stringResource(R.string.svc_sync_playlists_title),
                    description = stringResource(R.string.svc_sync_playlists_desc),
                    checked = syncPlaylists,
                    onCheckedChange = setSyncPlaylists,
                )
            }
        },
    )
}
