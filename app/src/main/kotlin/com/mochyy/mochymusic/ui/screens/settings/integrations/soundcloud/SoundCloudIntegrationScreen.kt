package com.mochyy.mochymusic.ui.screens.settings.integrations.soundcloud

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.SoundCloudAutoSyncKey
import com.mochyy.mochymusic.constants.SoundCloudSyncLikesKey
import com.mochyy.mochymusic.constants.SoundCloudSyncPlaylistsKey
import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.modules.SourceModules
import com.mochyy.mochymusic.modules.soundcloud.SoundCloudModule
import com.mochyy.mochymusic.modules.soundcloud.SoundCloudUser
import com.mochyy.mochymusic.ui.component.AppleMusicAccent
import com.mochyy.mochymusic.ui.component.AppSwitch
import com.mochyy.mochymusic.ui.component.DefaultDialog
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.component.SettingsGroup
import com.mochyy.mochymusic.ui.component.SettingsGroupStyle
import com.mochyy.mochymusic.ui.component.SettingsItem
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.screens.settings.importsync.ImportInfoCard
import com.mochyy.mochymusic.ui.screens.settings.integrations.IntegrationPageSubtitle
import com.mochyy.mochymusic.ui.screens.settings.modules.showModuleSignInSheet
import com.mochyy.mochymusic.ui.screens.soundcloud.SoundCloudRoute
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.viewmodels.ModulesViewModel
import com.mochyy.mochymusic.viewmodels.SoundCloudIntegrationViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val SoundCloudIntegrationRoute = "integrations_settings/soundcloud"

private val SoundCloudOrange = Color(0xFFFF5500)
private val CardSurface = Color(0xFF1C1C1E)

@Composable
fun SoundCloudIntegrationScreen(
    navController: NavController,
    viewModel: SoundCloudIntegrationViewModel = hiltViewModel(),
    modulesViewModel: ModulesViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val overlay = LocalZoomOutOverlayState.current
    val scope = rememberCoroutineScope()

    val syncState by viewModel.syncState.collectAsState()
    val entries by viewModel.entries.collectAsState()
    val order by viewModel.order.collectAsState()

    val (autoSync, onAutoSyncChange) = rememberPreference(SoundCloudAutoSyncKey, defaultValue = true)
    val (syncLikes, onSyncLikesChange) = rememberPreference(SoundCloudSyncLikesKey, defaultValue = true)
    val (syncPlaylists, onSyncPlaylistsChange) = rememberPreference(SoundCloudSyncPlaylistsKey, defaultValue = true)

    var showTokenDialog by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    var manualToken by remember { mutableStateOf("") }
    var manualSubmitting by remember { mutableStateOf(false) }
    var manualError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        viewModel.refresh()
    }

    val scModule = remember(viewModel) { viewModel.moduleInstance() }
    val scEntry = entries.firstOrNull { it.id == SoundCloudModule.Id }
    val scEnabled = scEntry?.enabled == true
    val scIndex = order.indexOf(SoundCloudModule.Id)
    val ytIndex = order.indexOf(SourceModules.YouTubeId)
    val scPrimary = scEnabled && scIndex >= 0 && (ytIndex < 0 || scIndex < ytIndex)
    val selectedQuality = scEntry?.picks?.get(SoundCloudModule.ChoiceQuality) ?: SoundCloudModule.OptionAuto

    fun openWebSignIn() {
        val mod = scModule ?: return
        overlay.showModuleSignInSheet(mod, modulesViewModel) { state ->
            when (state) {
                is AccountState.SignedIn -> {
                    viewModel.onWebSignInSucceeded()
                    Toast.makeText(context, "Đã đăng nhập SoundCloud (${state.label})", Toast.LENGTH_SHORT).show()
                }
                is AccountState.Expired -> {
                    Toast.makeText(context, state.reason, Toast.LENGTH_LONG).show()
                }
                else -> {
                    Toast.makeText(context, "Chưa hoàn tất đăng nhập SoundCloud", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    SubSettingsScaffold(
        title = "SoundCloud",
        onBack = { navController.navigateUp() },
        backLabel = stringResource(R.string.integrations),
    ) {
        IntegrationPageSubtitle(
            "Đăng nhập để đồng bộ bài đã thích, danh sách phát vào Mochy và dùng làm nguồn phát thứ 2.",
        )

        if (syncState.signedIn) {
            SoundCloudAccountCard(
                user = syncState.user,
                likesCount = syncState.syncedLikesCount,
                playlistsCount = syncState.syncedPlaylistsCount,
                lastSyncedAtMs = syncState.lastSyncedAtMs,
                syncing = syncState.running,
                onSyncNow = viewModel::syncNow,
                onSignOut = { confirmSignOut = true },
            )
        } else {
            SettingsGroup(
                title = "Tài khoản",
                style = SettingsGroupStyle.Grouped,
                items = listOf(
                    SettingsItem(
                        title = { Text("Đăng nhập SoundCloud") },
                        descriptionText = "Đăng nhập qua trình duyệt để lưu bài hát và playlist vào Mochy",
                        icon = painterResource(R.drawable.login),
                        iconShape = CircleShape,
                        onClick = ::openWebSignIn,
                    ),
                    SettingsItem(
                        title = { Text("Nhập mã oauth_token thủ công") },
                        descriptionText = "Dán cookie oauth_token nếu trình duyệt bị chặn hoặc không tự chuyển hướng",
                        icon = painterResource(R.drawable.key),
                        iconShape = CircleShape,
                        onClick = {
                            manualToken = ""
                            manualError = null
                            showTokenDialog = true
                        },
                    ),
                ),
            )
        }

        if (syncState.running || syncState.message != null) {
            Spacer(Modifier.height(16.dp))
            ImportInfoCard {
                if (syncState.running) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            color = SoundCloudOrange,
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                        )
                        Spacer(Modifier.width(14.dp))
                        Text(
                            text = syncState.label.ifBlank { "Đang đồng bộ SoundCloud…" },
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                } else {
                    Text(syncState.message.orEmpty(), style = MaterialTheme.typography.bodyLarge)
                    TextButton(onClick = viewModel::clearMessage) {
                        Text(stringResource(R.string.import_sync_btn_ok))
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        SettingsGroup(
            title = "Đồng bộ vào Mochy",
            style = SettingsGroupStyle.Grouped,
            items = listOf(
                SettingsItem(
                    title = { Text("Tự động đồng bộ sau khi đăng nhập") },
                    descriptionText = "Tự động lưu bài hát đã thích và playlist ngay khi đăng nhập xong",
                    icon = painterResource(R.drawable.sync),
                    iconShape = CircleShape,
                    onClick = { onAutoSyncChange(!autoSync) },
                    trailingContent = { AppSwitch(checked = autoSync, onCheckedChange = onAutoSyncChange) },
                ),
                SettingsItem(
                    title = { Text("Lưu bài hát đã thích vào Mochy") },
                    descriptionText = "Thêm toàn bộ bài đã thích trên SoundCloud vào Bài hát đã thích",
                    icon = painterResource(R.drawable.favorite),
                    iconShape = CircleShape,
                    onClick = { onSyncLikesChange(!syncLikes) },
                    trailingContent = { AppSwitch(checked = syncLikes, onCheckedChange = onSyncLikesChange) },
                ),
                SettingsItem(
                    title = { Text("Lưu danh sách phát vào Mochy") },
                    descriptionText = "Tạo bản sao danh sách phát SoundCloud trong Thư viện Mochy",
                    icon = painterResource(R.drawable.playlist_play),
                    iconShape = CircleShape,
                    onClick = { onSyncPlaylistsChange(!syncPlaylists) },
                    trailingContent = { AppSwitch(checked = syncPlaylists, onCheckedChange = onSyncPlaylistsChange) },
                ),
                SettingsItem(
                    title = { Text("Mở mục khám phá SoundCloud") },
                    descriptionText = "Tìm bài hát, xem bảng xếp hạng và danh sách đã thích SoundCloud",
                    icon = painterResource(R.drawable.radio),
                    iconShape = CircleShape,
                    onClick = { navController.navigate(SoundCloudRoute) },
                    trailingContent = {
                        Icon(
                            painter = painterResource(R.drawable.navigate_next),
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.5f),
                            modifier = Modifier.size(20.dp),
                        )
                    },
                ),
            ),
        )

        Spacer(Modifier.height(16.dp))

        SettingsGroup(
            title = "Nguồn phát nhạc thứ 2",
            style = SettingsGroupStyle.Grouped,
            items = listOf(
                SettingsItem(
                    title = { Text("Bật nguồn phát SoundCloud") },
                    descriptionText = when {
                        !scEnabled -> "Đang tắt • Chỉ phát từ YouTube Music"
                        scPrimary -> "Đang ưu tiên phát từ SoundCloud (dự phòng YouTube)"
                        else -> "Đang bật • Dự phòng tự động sau YouTube Music"
                    },
                    icon = painterResource(R.drawable.music_note),
                    iconShape = CircleShape,
                    onClick = { viewModel.setEnabled(!scEnabled) },
                    trailingContent = {
                        AppSwitch(checked = scEnabled, onCheckedChange = viewModel::setEnabled)
                    },
                ),
            ),
        )

        if (scEnabled) {
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                val pickOrder: (Boolean) -> Unit = { preferSoundCloud ->
                    viewModel.setVisibleOrder(
                        if (preferSoundCloud) listOf(SoundCloudModule.Id, SourceModules.YouTubeId)
                        else listOf(SourceModules.YouTubeId, SoundCloudModule.Id),
                    )
                }
                Text(
                    text = "YouTube → SoundCloud",
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (!scPrimary) Color.White else Color.White.copy(alpha = 0.65f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(if (!scPrimary) AppleMusicAccent else Color.White.copy(alpha = 0.08f))
                        .clickable { pickOrder(false) }
                        .padding(vertical = 10.dp),
                )
                Text(
                    text = "Ưu tiên SoundCloud",
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (scPrimary) Color.White else Color.White.copy(alpha = 0.65f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(if (scPrimary) SoundCloudOrange else Color.White.copy(alpha = 0.08f))
                        .clickable { pickOrder(true) }
                        .padding(vertical = 10.dp),
                )
            }
        }

        val qualityChoice = scModule?.choices?.firstOrNull { it.id == SoundCloudModule.ChoiceQuality }
        if (qualityChoice != null) {
            Spacer(Modifier.height(16.dp))
            SettingsGroup(
                title = qualityChoice.label,
                style = SettingsGroupStyle.Grouped,
                items = qualityChoice.options.map { option ->
                    val chosen = selectedQuality == option.id
                    SettingsItem(
                        title = { Text(option.label) },
                        descriptionText = option.description,
                        icon = painterResource(
                            if (chosen) R.drawable.radio_button_checked else R.drawable.radio_button_unchecked,
                        ),
                        iconShape = CircleShape,
                        onClick = { viewModel.setPick(SoundCloudModule.ChoiceQuality, option.id) },
                    )
                },
            )
        }

        Spacer(Modifier.height(140.dp))
    }

    if (showTokenDialog) {
        val clipboard = LocalClipboardManager.current
        DefaultDialog(
            onDismiss = { if (!manualSubmitting) showTokenDialog = false },
            horizontalAlignment = Alignment.Start,
            title = { Text("Nhập mã oauth_token") },
            buttons = {
                TextButton(
                    enabled = !manualSubmitting,
                    onClick = {
                        clipboard.getText()?.text?.trim()?.takeIf { it.isNotEmpty() }?.let {
                            manualToken = it
                            manualError = null
                        }
                    },
                ) {
                    Text(stringResource(R.string.import_component_paste))
                }
                TextButton(
                    enabled = !manualSubmitting,
                    onClick = { showTokenDialog = false },
                ) {
                    Text(stringResource(R.string.yt_sync_cancel))
                }
                TextButton(
                    enabled = manualToken.isNotBlank() && !manualSubmitting,
                    onClick = {
                        manualSubmitting = true
                        manualError = null
                        scope.launch {
                            val result = viewModel.signInWithManualToken(manualToken)
                            manualSubmitting = false
                            result.onSuccess { user ->
                                showTokenDialog = false
                                Toast.makeText(
                                    context,
                                    "Đã đăng nhập SoundCloud (@${user.username})",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }.onFailure { err ->
                                manualError = err.message ?: "Không xác thực được mã token."
                            }
                        }
                    },
                ) {
                    Text(if (manualSubmitting) "Đang kiểm tra…" else "Xác nhận")
                }
            },
        ) {
            Text(
                text = "Dán giá trị cookie oauth_token (hoặc header Authorization: OAuth …) lấy từ tài khoản SoundCloud của bạn.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = manualToken,
                onValueChange = {
                    manualToken = it
                    manualError = null
                },
                label = { Text("oauth_token") },
                singleLine = true,
                enabled = !manualSubmitting,
                modifier = Modifier.fillMaxWidth(),
            )
            manualError?.let { msg ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }

    if (confirmSignOut) {
        DefaultDialog(
            onDismiss = { confirmSignOut = false },
            horizontalAlignment = Alignment.Start,
            title = { Text("Đăng xuất SoundCloud?") },
            buttons = {
                TextButton(onClick = { confirmSignOut = false }) {
                    Text(stringResource(R.string.yt_sync_cancel))
                }
                TextButton(
                    onClick = {
                        confirmSignOut = false
                        viewModel.signOut()
                        Toast.makeText(context, "Đã đăng xuất tài khoản SoundCloud", Toast.LENGTH_SHORT).show()
                    },
                ) {
                    Text("Đăng xuất")
                }
            },
        ) {
            Text(
                text = "Các bài hát đã đồng bộ vào Mochy vẫn được giữ lại. Bạn có thể đăng nhập lại bất cứ lúc nào.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun SoundCloudAccountCard(
    user: SoundCloudUser?,
    likesCount: Int,
    playlistsCount: Int,
    lastSyncedAtMs: Long,
    syncing: Boolean,
    onSyncNow: () -> Unit,
    onSignOut: () -> Unit,
) {
    val syncTimeLabel = remember(lastSyncedAtMs) {
        if (lastSyncedAtMs > 0L) {
            val formatted = SimpleDateFormat("HH:mm dd/MM", Locale.getDefault()).format(Date(lastSyncedAtMs))
            "Đồng bộ lần cuối lúc $formatted"
        } else {
            "Chưa đồng bộ dữ liệu vào Mochy"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(CardSurface)
            .border(0.8.dp, SoundCloudOrange.copy(alpha = 0.28f), RoundedCornerShape(22.dp))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(SoundCloudOrange.copy(alpha = 0.22f))
                    .border(1.dp, SoundCloudOrange.copy(alpha = 0.6f), CircleShape),
            ) {
                if (!user?.avatarUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = user?.avatarUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        painter = painterResource(R.drawable.person),
                        contentDescription = null,
                        tint = SoundCloudOrange,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = user?.username?.let { "@$it" } ?: "Đã đăng nhập SoundCloud",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(6.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(SoundCloudOrange),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.check),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(11.dp),
                        )
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "$likesCount Yêu thích · $playlistsCount Playlist",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = syncTimeLabel,
                    fontFamily = InterFontFamily,
                    fontSize = 11.5.sp,
                    color = Color.White.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (syncing) SoundCloudOrange.copy(alpha = 0.55f) else SoundCloudOrange)
                    .clickable(enabled = !syncing, onClick = onSyncNow)
                    .padding(horizontal = 14.dp),
            ) {
                if (syncing) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                } else {
                    Icon(
                        painter = painterResource(R.drawable.sync),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = if (syncing) "Đang đồng bộ…" else "Đồng bộ",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = Color.White,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.1f))
                    .clickable(onClick = onSignOut)
                    .padding(horizontal = 16.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.logout),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Đăng xuất",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.9f),
                )
            }
        }
    }
}
