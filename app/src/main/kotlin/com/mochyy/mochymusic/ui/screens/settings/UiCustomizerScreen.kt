package com.mochyy.mochymusic.ui.screens.settings

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.ChromeGlassStyle
import com.mochyy.mochymusic.constants.ChromeGlassStyleKey
import com.mochyy.mochymusic.constants.CustomAccentColorKey
import com.mochyy.mochymusic.constants.CustomBgApplyAppKey
import com.mochyy.mochymusic.constants.CustomBgApplyPlayerKey
import com.mochyy.mochymusic.constants.CustomBgBlurKey
import com.mochyy.mochymusic.constants.CustomBgDimKey
import com.mochyy.mochymusic.constants.CustomBgPathKey
import com.mochyy.mochymusic.constants.CustomDockCornerKey
import com.mochyy.mochymusic.constants.CustomGlassOpacityKey
import com.mochyy.mochymusic.constants.CustomLyricsGlowKey
import com.mochyy.mochymusic.constants.CustomPlayerCoverCornerKey
import com.mochyy.mochymusic.constants.DockOrbBounceKey
import com.mochyy.mochymusic.constants.DockOrbStretchEnabledKey
import com.mochyy.mochymusic.constants.DockOrbStretchStrengthKey
import com.mochyy.mochymusic.constants.DynamicDockColorKey
import com.mochyy.mochymusic.constants.DynamicDockIntensityKey
import com.mochyy.mochymusic.constants.DynamicSongAccentKey
import com.mochyy.mochymusic.constants.LiquidGlassRefractionKey
import com.mochyy.mochymusic.constants.LiquidGlassSurfacesKey
import com.mochyy.mochymusic.constants.MiniShowLikeKey
import com.mochyy.mochymusic.constants.MiniShowLyricsKey
import com.mochyy.mochymusic.constants.MiniShowProgressKey
import com.mochyy.mochymusic.constants.MiniShowVisualizerKey
import com.mochyy.mochymusic.constants.MiniSpinCoverKey
import com.mochyy.mochymusic.constants.MiniWavyProgressKey
import com.mochyy.mochymusic.ui.component.DefaultPlayerSeekBarSlider
import com.mochyy.mochymusic.ui.component.SettingsItem
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.component.UiCustomTheme
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

const val UiCustomizerRoute = "ui_customizer"

private data class AccentSwatch(val name: String, val argb: Int)

private val AccentSwatches = listOf(
    AccentSwatch("Apple Coral", 0xFFFA2D48.toInt()),
    AccentSwatch("Spotify Green", 0xFF1DB954.toInt()),
    AccentSwatch("SoundCloud", 0xFFFF5500.toInt()),
    AccentSwatch("Electric Blue", 0xFF0A84FF.toInt()),
    AccentSwatch("Violet", 0xFFAF52DE.toInt()),
    AccentSwatch("Cyan", 0xFF32D5FF.toInt()),
    AccentSwatch("Amber", 0xFFFFB300.toInt()),
    AccentSwatch("Rose", 0xFFFF375F.toInt()),
)

@Composable
private fun rememberSliderDraft(savedValue: Float): MutableFloatState {
    val draft = remember { mutableFloatStateOf(savedValue) }
    LaunchedEffect(savedValue) { draft.floatValue = savedValue }
    return draft
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UiCustomizerScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var accentArgb by rememberPreference(CustomAccentColorKey, UiCustomTheme.DefaultAccentArgb)
    var dockCorner by rememberPreference(CustomDockCornerKey, UiCustomTheme.DefaultDockCornerDp)
    var glassOpacity by rememberPreference(CustomGlassOpacityKey, UiCustomTheme.DefaultGlassOpacity)
    var lyricsGlow by rememberPreference(CustomLyricsGlowKey, UiCustomTheme.DefaultLyricsGlow)
    var coverCorner by rememberPreference(CustomPlayerCoverCornerKey, UiCustomTheme.DefaultPlayerCoverCornerDp)

    var chromeGlassStyle by rememberEnumPreference(ChromeGlassStyleKey, ChromeGlassStyle.LIQUID_GLASS)
    var liquidGlassRefraction by rememberPreference(LiquidGlassRefractionKey, UiCustomTheme.DefaultLiquidGlassRefraction)
    var liquidGlassSurfaces by rememberPreference(LiquidGlassSurfacesKey, true)
    var dockOrbStretchEnabled by rememberPreference(DockOrbStretchEnabledKey, true)
    var dockOrbStretchStrength by rememberPreference(DockOrbStretchStrengthKey, UiCustomTheme.DefaultDockOrbStretchStrength)
    var dockOrbBounce by rememberPreference(DockOrbBounceKey, UiCustomTheme.DefaultDockOrbBounce)

    var bgPath by rememberPreference(CustomBgPathKey, "")
    var bgBlur by rememberPreference(CustomBgBlurKey, UiCustomTheme.DefaultBgBlurDp)
    var bgDim by rememberPreference(CustomBgDimKey, UiCustomTheme.DefaultBgDimAlpha)
    var applyBgApp by rememberPreference(CustomBgApplyAppKey, true)
    var applyBgPlayer by rememberPreference(CustomBgApplyPlayerKey, true)

    var miniShowLike by rememberPreference(MiniShowLikeKey, true)
    var miniShowLyrics by rememberPreference(MiniShowLyricsKey, true)
    var miniSpinCover by rememberPreference(MiniSpinCoverKey, true)
    var miniShowVisualizer by rememberPreference(MiniShowVisualizerKey, true)
    var miniShowProgress by rememberPreference(MiniShowProgressKey, true)
    var miniWavyProgress by rememberPreference(MiniWavyProgressKey, true)

    var dynamicSongAccent by rememberPreference(DynamicSongAccentKey, true)
    var dynamicDockColor by rememberPreference(DynamicDockColorKey, true)
    var dockColorIntensity by rememberPreference(DynamicDockIntensityKey, UiCustomTheme.DefaultDockColorIntensity)

    // Local slider drafts: live-update UiCustomTheme at 120Hz while dragging, persist to DataStore once on release.
    val bgBlurDraft = rememberSliderDraft(bgBlur)
    val bgDimDraft = rememberSliderDraft(bgDim)
    val dockColorIntensityDraft = rememberSliderDraft(dockColorIntensity)
    val liquidGlassRefractionDraft = rememberSliderDraft(liquidGlassRefraction)
    val dockOrbStretchStrengthDraft = rememberSliderDraft(dockOrbStretchStrength)
    val dockOrbBounceDraft = rememberSliderDraft(dockOrbBounce)
    val dockCornerDraft = rememberSliderDraft(dockCorner)
    val glassOpacityDraft = rememberSliderDraft(glassOpacity)
    val lyricsGlowDraft = rememberSliderDraft(lyricsGlow)
    val coverCornerDraft = rememberSliderDraft(coverCorner)

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                runCatching {
                    val outFile = File(context.filesDir, "custom_ui_bg_${System.currentTimeMillis()}.jpg")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        outFile.outputStream().use { output -> input.copyTo(output) }
                    } ?: return@runCatching null
                    val prev = bgPath.takeIf { it.isNotBlank() }?.let { File(it) }
                    if (prev != null && prev.exists() && prev.absolutePath != outFile.absolutePath) {
                        runCatching { prev.delete() }
                    }
                    outFile.absolutePath
                }.getOrNull()
            }
            if (!savedPath.isNullOrBlank()) {
                bgPath = savedPath
                UiCustomTheme.customBgPath = savedPath
                Toast.makeText(context, "Đã áp dụng ảnh nền mới", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Không thể đọc ảnh đã chọn", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val hasWallpaper = bgPath.isNotBlank()
    val pickedSwatchName = AccentSwatches.firstOrNull { it.argb == accentArgb }?.name ?: "Mặc định"

    SubSettingsScaffold(
        title = "Tùy biến tự do",
        backLabel = stringResource(R.string.customise_title),
        onBack = { navController.navigateUp() },
    ) {
        // 1. Wallpaper
        SettingsSection(
            title = "Ảnh nền",
            items = listOf(
                SettingsItem(
                    title = { Text(if (hasWallpaper) "Đổi ảnh nền" else "Chọn ảnh nền từ máy") },
                    descriptionText = if (hasWallpaper) "Đang dùng ảnh nền từ thư viện" else "Chưa chọn ảnh nền tùy chỉnh",
                    icon = painterResource(R.drawable.image),
                    iconShape = CircleShape,
                    onClick = { imagePicker.launch("image/*") },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (hasWallpaper) {
                                AsyncImage(
                                    model = File(bgPath),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp)),
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Icon(
                                painter = painterResource(R.drawable.navigate_next),
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.5f),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
                ),
                switchItem(
                    key = "Custom wallpaper app",
                    title = "Áp dụng cho toàn ứng dụng",
                    description = "Hiển thị ảnh nền phía sau các màn hình chính",
                    icon = painterResource(R.drawable.palette),
                    checked = applyBgApp,
                    onCheckedChange = {
                        applyBgApp = it
                        UiCustomTheme.applyBgToApp = it
                    },
                    subOptionOf = hasWallpaper,
                ),
                switchItem(
                    key = "Custom wallpaper player",
                    title = "Áp dụng cho trình phát nhạc",
                    description = "Hiển thị ảnh nền trong màn hình phát nhạc",
                    icon = painterResource(R.drawable.play),
                    checked = applyBgPlayer,
                    onCheckedChange = {
                        applyBgPlayer = it
                        UiCustomTheme.applyBgToPlayer = it
                    },
                    subOptionOf = hasWallpaper,
                ),
                SettingsItem(
                    title = { ValueTitle("Độ mờ ảnh nền", "${bgBlurDraft.floatValue.roundToInt()} dp") },
                    description = {
                        DefaultPlayerSeekBarSlider(
                            value = bgBlurDraft.floatValue.coerceIn(0f, 24f),
                            onValueChange = {
                                bgBlurDraft.floatValue = it
                                UiCustomTheme.bgBlurDp = it
                            },
                            onValueChangeFinished = { bgBlur = bgBlurDraft.floatValue },
                            valueRange = 0f..24f,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    },
                    icon = painterResource(R.drawable.tune),
                    iconShape = CircleShape,
                    isVisible = hasWallpaper,
                    isSubOption = true,
                ),
                SettingsItem(
                    title = { ValueTitle("Độ tối lớp phủ", "${(bgDimDraft.floatValue * 100).roundToInt()}%") },
                    description = {
                        DefaultPlayerSeekBarSlider(
                            value = bgDimDraft.floatValue.coerceIn(0.15f, 0.85f),
                            onValueChange = {
                                bgDimDraft.floatValue = it
                                UiCustomTheme.bgDimAlpha = it
                            },
                            onValueChangeFinished = { bgDim = bgDimDraft.floatValue },
                            valueRange = 0.15f..0.85f,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    },
                    icon = painterResource(R.drawable.tune),
                    iconShape = CircleShape,
                    isVisible = hasWallpaper,
                    isSubOption = true,
                ),
                SettingsItem(
                    title = { Text("Xóa ảnh nền") },
                    descriptionText = "Quay lại nền đen mặc định",
                    icon = painterResource(R.drawable.delete),
                    iconShape = CircleShape,
                    isVisible = hasWallpaper,
                    isSubOption = true,
                    onClick = {
                        val prev = File(bgPath)
                        bgPath = ""
                        UiCustomTheme.customBgPath = null
                        scope.launch(Dispatchers.IO) { runCatching { prev.delete() } }
                        Toast.makeText(context, "Đã xóa ảnh nền", Toast.LENGTH_SHORT).show()
                    },
                ),
            ),
        )

        // 2. Song color detection & Dock tinting
        SettingsSection(
            title = "Màu theo nhạc & Thanh Dock",
            items = listOf(
                switchItem(
                    key = "Dynamic song accent",
                    title = "Nhận diện màu từ nhạc",
                    description = "Tự động lấy màu chủ đạo từ ảnh bìa bài đang phát cho màu nhấn giao diện",
                    icon = painterResource(R.drawable.palette),
                    checked = dynamicSongAccent,
                    onCheckedChange = {
                        dynamicSongAccent = it
                        UiCustomTheme.dynamicSongAccent = it
                    },
                ),
                switchItem(
                    key = "Dynamic dock color",
                    title = "Đổi màu thanh Dock theo nhạc",
                    description = "Tự động nhuộm màu kính và viền thanh Dock, nút điều hướng, Mini-Player theo bài đang phát",
                    icon = painterResource(R.drawable.palette),
                    checked = dynamicDockColor,
                    onCheckedChange = {
                        dynamicDockColor = it
                        UiCustomTheme.dynamicDockColor = it
                    },
                ),
                SettingsItem(
                    title = { ValueTitle("Độ đậm màu thanh Dock", "${(dockColorIntensityDraft.floatValue * 100).roundToInt()}%") },
                    description = {
                        DefaultPlayerSeekBarSlider(
                            value = dockColorIntensityDraft.floatValue.coerceIn(0.20f, 0.85f),
                            onValueChange = {
                                dockColorIntensityDraft.floatValue = it
                                UiCustomTheme.dockColorIntensity = it
                            },
                            onValueChangeFinished = { dockColorIntensity = dockColorIntensityDraft.floatValue },
                            valueRange = 0.20f..0.85f,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    },
                    icon = painterResource(R.drawable.tune),
                    iconShape = CircleShape,
                    isVisible = dynamicDockColor,
                    isSubOption = true,
                ),
                SettingsItem(
                    title = {
                        val liveColor = UiCustomTheme.detectedSongAccent
                        val label = if (dynamicSongAccent && liveColor != null) "Đang theo nhạc" else pickedSwatchName
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Màu nhấn cố định",
                                modifier = Modifier.weight(1f),
                            )
                            if (dynamicSongAccent && liveColor != null) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(liveColor),
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White.copy(alpha = 0.6f),
                            )
                        }
                    },
                    icon = painterResource(R.drawable.palette),
                    iconShape = CircleShape,
                    description = {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp, bottom = 2.dp),
                        ) {
                            AccentSwatches.forEach { swatch ->
                                val selected = !dynamicSongAccent && accentArgb == swatch.argb
                                val color = Color(swatch.argb)
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .then(
                                            if (selected) {
                                                Modifier.border(2.dp, Color.White, CircleShape)
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .clickable {
                                            dynamicSongAccent = false
                                            UiCustomTheme.dynamicSongAccent = false
                                            accentArgb = swatch.argb
                                            UiCustomTheme.accentColor = color
                                        }
                                        .padding(if (selected) 4.dp else 0.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(CircleShape)
                                            .background(color),
                                    )
                                }
                            }
                        }
                    },
                ),
            ),
        )

        // 3. Liquid Glass & geometry effects
        val isLiquidGlass = chromeGlassStyle == ChromeGlassStyle.LIQUID_GLASS
        SettingsSection(
            title = "Kính lỏng (Liquid Glass) & Hiệu ứng",
            items = listOf(
                switchItem(
                    key = "Liquid glass chrome",
                    title = "Kính lỏng quang học iOS 26",
                    description = "Bẻ cong ánh sáng mép kính & tạo thấu kính phóng đại khi kéo Dock, Mini-Player",
                    icon = painterResource(R.drawable.palette),
                    checked = isLiquidGlass,
                    onCheckedChange = { on ->
                        val next = if (on) ChromeGlassStyle.LIQUID_GLASS else ChromeGlassStyle.FROSTED
                        chromeGlassStyle = next
                        UiCustomTheme.chromeGlassStyle = next
                    },
                ),
                SettingsItem(
                    title = { ValueTitle("Độ khúc xạ kính lỏng", "${(liquidGlassRefractionDraft.floatValue * 100).roundToInt()}%") },
                    description = {
                        DefaultPlayerSeekBarSlider(
                            value = liquidGlassRefractionDraft.floatValue.coerceIn(0.30f, 1.60f),
                            onValueChange = {
                                liquidGlassRefractionDraft.floatValue = it
                                UiCustomTheme.liquidGlassRefraction = it
                            },
                            onValueChangeFinished = { liquidGlassRefraction = liquidGlassRefractionDraft.floatValue },
                            valueRange = 0.30f..1.60f,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    },
                    icon = painterResource(R.drawable.tune),
                    iconShape = CircleShape,
                    isVisible = isLiquidGlass,
                    isSubOption = true,
                ),
                switchItem(
                    key = "Liquid glass surfaces",
                    title = "Kính lỏng cho thẻ & bảng nổi",
                    description = "Phủ chất liệu kính trong suốt có viền sáng đa chiều lên bảng cài đặt, thẻ hồ sơ và PopupSheet",
                    icon = painterResource(R.drawable.palette),
                    checked = liquidGlassSurfaces,
                    onCheckedChange = {
                        liquidGlassSurfaces = it
                        UiCustomTheme.liquidGlassSurfaces = it
                    },
                ),
                switchItem(
                    key = "Dock orb rubber stretch",
                    title = "Kéo giãn đàn hồi nút Dock thu gọn",
                    description = "Kéo giãn giọt kính và nảy lò xo khi vuốt nút tròn Trang chủ & Tìm kiếm thu gọn",
                    icon = painterResource(R.drawable.tune),
                    checked = dockOrbStretchEnabled,
                    onCheckedChange = {
                        dockOrbStretchEnabled = it
                        UiCustomTheme.dockOrbStretchEnabled = it
                    },
                ),
                SettingsItem(
                    title = { ValueTitle("Độ kéo giãn nút tròn", "${(dockOrbStretchStrengthDraft.floatValue * 100).roundToInt()}%") },
                    description = {
                        DefaultPlayerSeekBarSlider(
                            value = dockOrbStretchStrengthDraft.floatValue.coerceIn(0.40f, 1.80f),
                            onValueChange = {
                                dockOrbStretchStrengthDraft.floatValue = it
                                UiCustomTheme.dockOrbStretchStrength = it
                            },
                            onValueChangeFinished = { dockOrbStretchStrength = dockOrbStretchStrengthDraft.floatValue },
                            valueRange = 0.40f..1.80f,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    },
                    icon = painterResource(R.drawable.tune),
                    iconShape = CircleShape,
                    isVisible = dockOrbStretchEnabled,
                    isSubOption = true,
                ),
                SettingsItem(
                    title = { ValueTitle("Độ nảy lò xo nút tròn", "${(dockOrbBounceDraft.floatValue * 100).roundToInt()}%") },
                    description = {
                        DefaultPlayerSeekBarSlider(
                            value = dockOrbBounceDraft.floatValue.coerceIn(0.0f, 1.60f),
                            onValueChange = {
                                dockOrbBounceDraft.floatValue = it
                                UiCustomTheme.dockOrbBounce = it
                            },
                            onValueChangeFinished = { dockOrbBounce = dockOrbBounceDraft.floatValue },
                            valueRange = 0.0f..1.60f,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    },
                    icon = painterResource(R.drawable.tune),
                    iconShape = CircleShape,
                    isVisible = dockOrbStretchEnabled,
                    isSubOption = true,
                ),
                SettingsItem(
                    title = { ValueTitle("Bo tròn Dock & Mini-Player", "${dockCornerDraft.floatValue.roundToInt()} dp") },
                    description = {
                        DefaultPlayerSeekBarSlider(
                            value = dockCornerDraft.floatValue.coerceIn(10f, 32f),
                            onValueChange = {
                                dockCornerDraft.floatValue = it
                                UiCustomTheme.dockCornerDp = it
                            },
                            onValueChangeFinished = { dockCorner = dockCornerDraft.floatValue },
                            valueRange = 10f..32f,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    },
                    icon = painterResource(R.drawable.tune),
                    iconShape = CircleShape,
                ),
                SettingsItem(
                    title = { ValueTitle("Độ đậm kính", "${(glassOpacityDraft.floatValue * 100).roundToInt()}%") },
                    description = {
                        DefaultPlayerSeekBarSlider(
                            value = glassOpacityDraft.floatValue.coerceIn(0.35f, 0.88f),
                            onValueChange = {
                                glassOpacityDraft.floatValue = it
                                UiCustomTheme.glassOpacity = it
                            },
                            onValueChangeFinished = { glassOpacity = glassOpacityDraft.floatValue },
                            valueRange = 0.35f..0.88f,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    },
                    icon = painterResource(R.drawable.tune),
                    iconShape = CircleShape,
                ),
                SettingsItem(
                    title = { ValueTitle("Độ sáng lời bài hát", "${(lyricsGlowDraft.floatValue * 100).roundToInt()}%") },
                    description = {
                        DefaultPlayerSeekBarSlider(
                            value = lyricsGlowDraft.floatValue.coerceIn(0f, 1.6f),
                            onValueChange = {
                                lyricsGlowDraft.floatValue = it
                                UiCustomTheme.lyricsGlowStrength = it
                            },
                            onValueChangeFinished = { lyricsGlow = lyricsGlowDraft.floatValue },
                            valueRange = 0f..1.6f,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    },
                    icon = painterResource(R.drawable.lyrics),
                    iconShape = CircleShape,
                ),
                SettingsItem(
                    title = { ValueTitle("Bo tròn ảnh bìa trình phát", "${coverCornerDraft.floatValue.roundToInt()} dp") },
                    description = {
                        DefaultPlayerSeekBarSlider(
                            value = coverCornerDraft.floatValue.coerceIn(8f, 44f),
                            onValueChange = {
                                coverCornerDraft.floatValue = it
                                UiCustomTheme.playerCoverCornerDp = it
                            },
                            onValueChangeFinished = { coverCorner = coverCornerDraft.floatValue },
                            valueRange = 8f..44f,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    },
                    icon = painterResource(R.drawable.album),
                    iconShape = CircleShape,
                ),
            ),
        )

        // 4. Mini-Player features
        SettingsSection(
            title = "Tính năng Mini-Player",
            items = listOf(
                switchItem(
                    key = "Mini player quick like",
                    title = "Nút Tim nhanh",
                    description = "Thả tim trực tiếp ngay trên thanh Mini-Player",
                    icon = painterResource(R.drawable.favorite),
                    checked = miniShowLike,
                    onCheckedChange = {
                        miniShowLike = it
                        UiCustomTheme.miniShowLike = it
                    },
                ),
                switchItem(
                    key = "Mini player live lyrics",
                    title = "Lời bài hát trực tiếp",
                    description = "Hiển thị dòng lyric đồng bộ đang hát ở dòng phụ",
                    icon = painterResource(R.drawable.lyrics),
                    checked = miniShowLyrics,
                    onCheckedChange = {
                        miniShowLyrics = it
                        UiCustomTheme.miniShowLyrics = it
                    },
                ),
                switchItem(
                    key = "Mini player spin cover",
                    title = "Xoay tròn ảnh bìa",
                    description = "Đĩa bìa quay mượt mà như đĩa than khi đang phát",
                    icon = painterResource(R.drawable.album),
                    checked = miniSpinCover,
                    onCheckedChange = {
                        miniSpinCover = it
                        UiCustomTheme.miniSpinCover = it
                    },
                ),
                switchItem(
                    key = "Mini player equalizer bars",
                    title = "Sóng nhạc Equalizer mini",
                    description = "3 cột sóng nhạc nhảy theo nhịp cạnh tên bài hát",
                    icon = painterResource(R.drawable.tune),
                    checked = miniShowVisualizer,
                    onCheckedChange = {
                        miniShowVisualizer = it
                        UiCustomTheme.miniShowVisualizer = it
                    },
                ),
                switchItem(
                    key = "Mini player progress bar",
                    title = "Thanh tiến trình ở đáy",
                    description = "Hiển thị tiến độ bài hát dọc cạnh dưới Mini-Player",
                    icon = painterResource(R.drawable.play),
                    checked = miniShowProgress,
                    onCheckedChange = {
                        miniShowProgress = it
                        UiCustomTheme.miniShowProgress = it
                    },
                ),
                switchItem(
                    key = "Mini player m3 wave",
                    title = "Sóng kiểu Material 3",
                    description = "Thanh tiến trình uốn sóng mượt kiểu Material 3 Expressive khi đang phát",
                    icon = painterResource(R.drawable.tune),
                    checked = miniWavyProgress,
                    onCheckedChange = {
                        miniWavyProgress = it
                        UiCustomTheme.miniWavyProgress = it
                    },
                    subOptionOf = miniShowProgress,
                ),
            ),
        )

        // 5. Reset
        SettingsSection(
            title = null,
            items = listOf(
                SettingsItem(
                    title = { Text("Khôi phục mặc định") },
                    descriptionText = "Đưa ảnh nền, màu nhấn và các thông số về ban đầu",
                    icon = painterResource(R.drawable.restore),
                    iconShape = CircleShape,
                    onClick = {
                        val oldBgPath = bgPath
                        bgBlurDraft.floatValue = UiCustomTheme.DefaultBgBlurDp
                        bgDimDraft.floatValue = UiCustomTheme.DefaultBgDimAlpha
                        dockColorIntensityDraft.floatValue = UiCustomTheme.DefaultDockColorIntensity
                        liquidGlassRefractionDraft.floatValue = UiCustomTheme.DefaultLiquidGlassRefraction
                        dockOrbStretchStrengthDraft.floatValue = UiCustomTheme.DefaultDockOrbStretchStrength
                        dockOrbBounceDraft.floatValue = UiCustomTheme.DefaultDockOrbBounce
                        dockCornerDraft.floatValue = UiCustomTheme.DefaultDockCornerDp
                        glassOpacityDraft.floatValue = UiCustomTheme.DefaultGlassOpacity
                        lyricsGlowDraft.floatValue = UiCustomTheme.DefaultLyricsGlow
                        coverCornerDraft.floatValue = UiCustomTheme.DefaultPlayerCoverCornerDp

                        UiCustomTheme.accentColor = Color(UiCustomTheme.DefaultAccentArgb)
                        UiCustomTheme.dockCornerDp = UiCustomTheme.DefaultDockCornerDp
                        UiCustomTheme.glassOpacity = UiCustomTheme.DefaultGlassOpacity
                        UiCustomTheme.lyricsGlowStrength = UiCustomTheme.DefaultLyricsGlow
                        UiCustomTheme.playerCoverCornerDp = UiCustomTheme.DefaultPlayerCoverCornerDp
                        UiCustomTheme.chromeGlassStyle = ChromeGlassStyle.LIQUID_GLASS
                        UiCustomTheme.liquidGlassRefraction = UiCustomTheme.DefaultLiquidGlassRefraction
                        UiCustomTheme.liquidGlassSurfaces = true
                        UiCustomTheme.dockOrbStretchEnabled = true
                        UiCustomTheme.dockOrbStretchStrength = UiCustomTheme.DefaultDockOrbStretchStrength
                        UiCustomTheme.dockOrbBounce = UiCustomTheme.DefaultDockOrbBounce
                        UiCustomTheme.customBgPath = null
                        UiCustomTheme.bgBlurDp = UiCustomTheme.DefaultBgBlurDp
                        UiCustomTheme.bgDimAlpha = UiCustomTheme.DefaultBgDimAlpha
                        UiCustomTheme.applyBgToApp = true
                        UiCustomTheme.applyBgToPlayer = true
                        UiCustomTheme.miniShowLike = true
                        UiCustomTheme.miniShowLyrics = true
                        UiCustomTheme.miniSpinCover = true
                        UiCustomTheme.miniShowVisualizer = true
                        UiCustomTheme.miniShowProgress = true
                        UiCustomTheme.miniWavyProgress = true
                        UiCustomTheme.dynamicSongAccent = true
                        UiCustomTheme.dynamicDockColor = true
                        UiCustomTheme.dockColorIntensity = UiCustomTheme.DefaultDockColorIntensity

                        scope.launch {
                            context.dataStore.edit { prefs ->
                                prefs[CustomAccentColorKey] = UiCustomTheme.DefaultAccentArgb
                                prefs[CustomDockCornerKey] = UiCustomTheme.DefaultDockCornerDp
                                prefs[CustomGlassOpacityKey] = UiCustomTheme.DefaultGlassOpacity
                                prefs[CustomLyricsGlowKey] = UiCustomTheme.DefaultLyricsGlow
                                prefs[CustomPlayerCoverCornerKey] = UiCustomTheme.DefaultPlayerCoverCornerDp
                                prefs[ChromeGlassStyleKey] = ChromeGlassStyle.LIQUID_GLASS.name
                                prefs[LiquidGlassRefractionKey] = UiCustomTheme.DefaultLiquidGlassRefraction
                                prefs[LiquidGlassSurfacesKey] = true
                                prefs[DockOrbStretchEnabledKey] = true
                                prefs[DockOrbStretchStrengthKey] = UiCustomTheme.DefaultDockOrbStretchStrength
                                prefs[DockOrbBounceKey] = UiCustomTheme.DefaultDockOrbBounce
                                prefs[CustomBgPathKey] = ""
                                prefs[CustomBgBlurKey] = UiCustomTheme.DefaultBgBlurDp
                                prefs[CustomBgDimKey] = UiCustomTheme.DefaultBgDimAlpha
                                prefs[CustomBgApplyAppKey] = true
                                prefs[CustomBgApplyPlayerKey] = true
                                prefs[MiniShowLikeKey] = true
                                prefs[MiniShowLyricsKey] = true
                                prefs[MiniSpinCoverKey] = true
                                prefs[MiniShowVisualizerKey] = true
                                prefs[MiniShowProgressKey] = true
                                prefs[MiniWavyProgressKey] = true
                                prefs[DynamicSongAccentKey] = true
                                prefs[DynamicDockColorKey] = true
                                prefs[DynamicDockIntensityKey] = UiCustomTheme.DefaultDockColorIntensity
                            }
                            if (oldBgPath.isNotBlank()) {
                                withContext(Dispatchers.IO) { runCatching { File(oldBgPath).delete() } }
                            }
                        }
                        Toast.makeText(context, "Đã khôi phục giao diện mặc định", Toast.LENGTH_SHORT).show()
                    },
                ),
            ),
        )

        Spacer(Modifier.height(140.dp))
    }
}
