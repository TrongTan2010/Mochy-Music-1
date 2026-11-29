package com.mochyy.mochymusic.ui.screens.update

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.core.updater.ForkActionsUrl
import com.mochyy.mochymusic.core.updater.ForkBetaUpdater
import com.mochyy.mochymusic.core.updater.ForkUpdateInfo
import com.mochyy.mochymusic.core.updater.ForkUpdateState
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.sheetHandleRoom
import com.mochyy.mochymusic.ui.player.menu.MenuRowSurface
import com.mochyy.mochymusic.ui.screens.settings.devspace.openDevUrl
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import kotlinx.coroutines.launch

private val BetaGreen = Color(0xFF88FF76)

/** Native Mochy PopupSheet showing fork beta update check status, APK download link, and recent changelog. */
fun PopupSheetState.showBetaUpdateSheet(
    initialState: ForkUpdateState,
    onStateUpdated: (ForkUpdateState) -> Unit = {},
) {
    val popup = this
    show(buttonBar = { SheetPrimaryButton(text = stringResource(R.string.done), onClick = popup::dismiss) }) {
        BetaUpdateSheetContent(initialState = initialState, onStateUpdated = onStateUpdated)
    }
}

@Composable
private fun BetaUpdateSheetContent(
    initialState: ForkUpdateState,
    onStateUpdated: (ForkUpdateState) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(initialState) }

    fun runCheck(force: Boolean) {
        if (state is ForkUpdateState.Checking) return
        state = ForkUpdateState.Checking
        onStateUpdated(state)
        scope.launch {
            val next = ForkBetaUpdater.check(force = force).fold(
                onSuccess = { ForkUpdateState.Ready(it) },
                onFailure = { ForkUpdateState.Failed(it.message ?: "Không thể kết nối GitHub") },
            )
            state = next
            onStateUpdated(next)
        }
    }

    LaunchedEffect(Unit) {
        if (state is ForkUpdateState.Idle || state is ForkUpdateState.Failed) {
            runCheck(force = false)
        }
    }

    val room = sheetHandleRoom()
    val info: ForkUpdateInfo? = (state as? ForkUpdateState.Ready)?.info ?: ForkBetaUpdater.peekCached()
    val installedName = BuildConfig.VERSION_NAME.substringBefore(' ')

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(top = room),
    ) {
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Cập nhật & Thay đổi Beta",
            fontFamily = InterFontFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.55f),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = installedName,
            fontFamily = InterFontFamily,
            fontSize = 36.sp,
            lineHeight = 40.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-1.5).sp,
            color = Color.White,
        )
        Text(
            text = "Build #${BuildConfig.VERSION_CODE}",
            fontFamily = InterFontFamily,
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.45f),
        )

        Spacer(Modifier.height(16.dp))

        // Status card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(MenuRowSurface)
                .padding(16.dp),
        ) {
            when (val s = state) {
                is ForkUpdateState.Checking, is ForkUpdateState.Idle -> {
                    Text(
                        text = "Đang kiểm tra bản mới trên GitHub…",
                        fontFamily = InterFontFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Đang đọc phiên bản mới nhất từ TrongTan2010/Mochy-Music-1",
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.55f),
                    )
                }
                is ForkUpdateState.Ready -> {
                    if (s.info.hasUpdate) {
                        Text(
                            text = "Có bản beta mới: ${s.info.latestVersionName}",
                            fontFamily = InterFontFamily,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = BetaGreen,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Build #${s.info.latestVersionCode} đã có trên GitHub Actions. Nhấn nút bên dưới để mở trang tải APK.",
                            fontFamily = InterFontFamily,
                            fontSize = 12.5.sp,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    } else {
                        Text(
                            text = "Bạn đang ở bản mới nhất",
                            fontFamily = InterFontFamily,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = BetaGreen,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Bản trên GitHub hiện tại: ${s.info.latestVersionName} (Build #${s.info.latestVersionCode})",
                            fontFamily = InterFontFamily,
                            fontSize = 12.5.sp,
                            color = Color.White.copy(alpha = 0.6f),
                        )
                    }
                }
                is ForkUpdateState.Failed -> {
                    Text(
                        text = "Không kiểm tra được cập nhật",
                        fontFamily = InterFontFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFFF8A80),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = s.message,
                        fontFamily = InterFontFamily,
                        fontSize = 12.5.sp,
                        color = Color.White.copy(alpha = 0.6f),
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Action rows
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (info?.hasUpdate == true) {
                BetaSheetActionRow(
                    icon = R.drawable.download,
                    label = "Mở trang tải APK (${info.latestVersionName})",
                    accent = BetaGreen,
                    onClick = { context.openDevUrl(info.buildUrl) },
                )
            }
            BetaSheetActionRow(
                icon = R.drawable.refresh,
                label = if (state is ForkUpdateState.Checking) "Đang kiểm tra…" else "Kiểm tra cập nhật lại",
                onClick = { runCheck(force = true) },
            )
            BetaSheetActionRow(
                icon = R.drawable.github,
                label = "Mở trang GitHub Actions",
                onClick = { context.openDevUrl(info?.buildUrl ?: ForkActionsUrl) },
            )
        }

        // Changelog section
        val changes = info?.changes.orEmpty()
        if (changes.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Text(
                text = "Thay đổi gần đây",
                fontFamily = InterFontFamily,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MenuRowSurface)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                changes.forEach { entry ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = entry.title,
                            fontFamily = InterFontFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.92f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = listOf(entry.shortSha, entry.date).filter { it.isNotBlank() }.joinToString(" · "),
                            fontFamily = InterFontFamily,
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.45f),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun BetaSheetActionRow(
    icon: Int,
    label: String,
    accent: Color = Color.White,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MenuRowSurface)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.14f)),
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(17.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = accent,
            modifier = Modifier.weight(1f),
        )
        Icon(
            painter = painterResource(R.drawable.navigate_next),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.4f),
            modifier = Modifier.size(18.dp),
        )
    }
}
