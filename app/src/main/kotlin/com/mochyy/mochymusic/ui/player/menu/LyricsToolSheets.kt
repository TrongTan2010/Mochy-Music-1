// LyricsToolSheets.kt
// The three lyrics tools reachable from the player menu when it is opened on the lyrics page:
// an editor, a provider picker, and translation settings.
//
// These live behind `fromLyrics` in PlayerActionMenu rather than being always-on player actions,
// because every one of them acts on lyrics that are on screen. "Refetch lyrics" from a player with
// no lyrics view open is an action whose entire result is invisible.

package com.mochyy.mochymusic.ui.player.menu

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.AiProviderKey
import com.mochyy.mochymusic.constants.DeeplApiKey
import com.mochyy.mochymusic.constants.OpenRouterApiKey
import com.mochyy.mochymusic.constants.OpenRouterBaseUrlKey
import com.mochyy.mochymusic.constants.OpenRouterModelKey
import com.mochyy.mochymusic.constants.TranslateLanguageKey
import com.mochyy.mochymusic.constants.TranslateLyricsKey
import com.mochyy.mochymusic.constants.TranslateModeKey
import com.mochyy.mochymusic.constants.TranslateSourceLanguageKey
import com.mochyy.mochymusic.constants.YouTubeCaptionTranslationKey
import com.mochyy.mochymusic.ui.player.defaultBaseUrlForProvider
import com.mochyy.mochymusic.ui.player.defaultModelForProvider
import com.mochyy.mochymusic.ui.player.hasAiKeyFor
import com.mochyy.mochymusic.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import com.mochyy.mochymusic.lyrics.LyricsProviderRegistry
import com.mochyy.mochymusic.lyrics.LyricsTranslationHelper
import com.mochyy.mochymusic.lyrics.LyricsUtils
import com.mochyy.mochymusic.lyrics.YouTubeCaptionTranslation
import com.mochyy.mochymusic.ui.component.AppSwitch
import com.mochyy.mochymusic.ui.component.SheetIcon
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.menu.songedit.LyricsFileBox
import com.mochyy.mochymusic.utils.AppProxy
import com.mochyy.mochymusic.utils.OfflineMode
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.viewmodels.LyricsMenuViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.util.concurrent.TimeUnit
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.sheetHandleRoom

// ---------------------------------------------------------------------------------------------
// Editor
// ---------------------------------------------------------------------------------------------

/**
 * Line-by-line lyrics editor.
 *
 * Timestamps are shown in plain `m:ss` rather than the raw `[00:12.34]` tag they are stored as —
 * the bracketed form is a serialisation detail, and reading a screen of them to find the line you
 * want to fix is needlessly hard. The original millisecond value is kept alongside so saving
 * round-trips exactly; only the text is editable.
 *
 * Saving writes plain per-line LRC. Any word-level timings the provider supplied are dropped,
 * because there is no way to re-derive them from edited text — the edited song keeps line-level
 * sync and loses the karaoke sweep. That is a real trade and the reason the editor stores under
 * its own provider name, so a later refetch can replace it wholesale.
 */
@Composable
fun LyricsEditorSheet(onDismiss: () -> Unit) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val viewModel: LyricsMenuViewModel = hiltViewModel()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val lyricsEntity by playerConnection.currentLyrics.collectAsState(initial = null)

    val parsed = remember(lyricsEntity?.lyrics) {
        val raw = lyricsEntity?.lyrics
        if (raw.isNullOrBlank() || raw == LYRICS_NOT_FOUND) {
            emptyList()
        } else {
            LyricsUtils.parseLyricsCached(raw)
        }
    }

    // Editable copy, seeded once per song so typing is not undone by the database flow re-emitting.
    val drafts = remember(parsed) { mutableStateListOf<String>().apply { addAll(parsed.map { it.text }) } }

    MenuSheetSurface(onDismiss = onDismiss) { _ ->
        val closeSheet = LocalMenuSheetClose.current
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.ps_lyrics_edit_title),
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (parsed.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.save),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable {
                                val id = mediaMetadata?.id
                                if (id != null) {
                                    viewModel.saveLyrics(
                                        songId = id,
                                        lyrics = buildLrc(parsed.map { it.time }, drafts),
                                    )
                                }
                                closeSheet()
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (parsed.isEmpty()) {
                Text(
                    text = stringResource(R.string.ps_lyrics_nothing_to_edit),
                    color = Color(0xFF9A9A9A),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MenuRowSurface)
                        .padding(14.dp)
                ) {
                    itemsIndexed(parsed, key = { index, _ -> index }) { index, entry ->
                        Column(modifier = Modifier.padding(bottom = 14.dp)) {
                            Text(
                                text = formatTimestamp(entry.time),
                                color = Color(0xFF8A8A8A),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            BasicTextField(
                                value = drafts.getOrElse(index) { entry.text },
                                onValueChange = { if (index < drafts.size) drafts[index] = it },
                                textStyle = TextStyle(
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                cursorBrush = SolidColor(Color.White),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** `83_400` -> `"1:23"`. The stored form is a bracketed LRC tag; this is the readable one. */
internal fun formatTimestamp(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0L)
    return "${totalSeconds / 60}:${(totalSeconds % 60).toString().padStart(2, '0')}"
}

/** Reassembles edited text against its original timings as plain per-line LRC. */
internal fun buildLrc(times: List<Long>, texts: List<String>): String = buildString {
    for (index in times.indices) {
        val text = texts.getOrNull(index).orEmpty()
        if (text.isBlank()) continue
        val ms = times[index].coerceAtLeast(0L)
        val minutes = ms / 60_000
        val seconds = (ms % 60_000) / 1000
        val centis = (ms % 1000) / 10
        append('[')
        append(minutes.toString().padStart(2, '0'))
        append(':')
        append(seconds.toString().padStart(2, '0'))
        append('.')
        append(centis.toString().padStart(2, '0'))
        append(']')
        append(text.trim())
        append('\n')
    }
}

// ---------------------------------------------------------------------------------------------
// Provider picker
// ---------------------------------------------------------------------------------------------

/**
 * Picks which source this song's lyrics come from.
 *
 * Every source is asked as soon as the sheet opens, and each row says what it found: checking,
 * word / line synced, plain, not found, or switched off. Tapping a source that has lyrics applies
 * the copy already fetched, so the switch is instant. This used to move the tapped source to the
 * front of the global order and search again, but provider order only breaks ties in the grading,
 * so the same result usually came straight back and the pick appeared to do nothing.
 */
@Composable
fun LyricsProviderSheet(onDismiss: () -> Unit) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val viewModel: LyricsMenuViewModel = hiltViewModel()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val lyricsEntity by playerConnection.currentLyrics.collectAsState(initial = null)
    val sources by viewModel.sources.collectAsState()

    androidx.compose.runtime.LaunchedEffect(mediaMetadata?.id) {
        mediaMetadata?.let(viewModel::checkSources)
    }

    // Sources with lyrics first, in the order they would be preferred; then the rest.
    val names = remember(sources) {
        val rank = { state: LyricsMenuViewModel.SourceState? ->
            when (state) {
                is LyricsMenuViewModel.SourceState.Available -> 0
                LyricsMenuViewModel.SourceState.Checking, null -> 1
                LyricsMenuViewModel.SourceState.Unavailable -> 2
                LyricsMenuViewModel.SourceState.Off -> 3
            }
        }
        LyricsProviderRegistry.providerNames.sortedWith(
            compareBy<String> { rank(sources[it]) }
                .thenBy { (sources[it] as? LyricsMenuViewModel.SourceState.Available)?.candidate?.order ?: Int.MAX_VALUE }
        )
    }
    val active = lyricsEntity?.provider
    val addedText = stringResource(R.string.lyrics_file_added)

    MenuSheetSurface(onDismiss = onDismiss, wrapHeight = true) { _ ->
        val closeSheet = LocalMenuSheetClose.current
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(top = sheetHandleRoom())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 16.dp, bottom = 24.dp)
        ) {
            Text(
                text = stringResource(R.string.ps_lyrics_provider_title),
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(14.dp))

            // your own file sits above every source and, like tapping one, takes over straight away
            LyricsFileBox(
                picked = null,
                onPicked = { file ->
                    mediaMetadata?.let { viewModel.saveLyrics(it.id, file.text) }
                    TopToaster.show(text = addedText, iconRes = R.drawable.lyrics)
                    closeSheet()
                },
            )
            Spacer(modifier = Modifier.height(14.dp))

            // A left-aligned list, not centred pills. These are named options being chosen from,
            // so they read down a common left edge like every other menu in the app; centred pills
            // made a list of eight providers into eight floating buttons with no scan line.
            names.forEach { name ->
                val state = sources[name]
                val available = state as? LyricsMenuViewModel.SourceState.Available
                val isActive = name == active
                val status = when {
                    isActive -> stringResource(R.string.ps_lyrics_in_use)
                    available != null -> when (available.candidate.sync) {
                        LyricsUtils.SyncKind.WORD -> stringResource(R.string.ps_lyrics_word_synced)
                        LyricsUtils.SyncKind.LINE -> stringResource(R.string.ps_lyrics_line_synced)
                        else -> stringResource(R.string.ps_lyrics_plain)
                    } + if (available.candidate.hasDuet) " · " + stringResource(R.string.ps_lyrics_duet) else ""
                    state == LyricsMenuViewModel.SourceState.Unavailable -> stringResource(R.string.ps_lyrics_not_found)
                    state == LyricsMenuViewModel.SourceState.Off -> stringResource(R.string.ps_lyrics_off)
                    else -> stringResource(R.string.ps_lyrics_checking)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MenuRowSurface)
                        .clickable(
                            enabled = available != null && !isActive,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = RemoteFocus,
                        ) {
                            val metadata = mediaMetadata
                            if (available != null && metadata != null) {
                                viewModel.useSource(metadata, available.candidate)
                                closeSheet()
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                ) {
                    // Availability dot: green has lyrics, grey is still checking, red found nothing.
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    available != null -> Color(0xFF4CD964)
                                    state == LyricsMenuViewModel.SourceState.Unavailable -> Color(0xFFFF5A5F)
                                    else -> Color(0xFF6A6A6A)
                                }
                            )
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = LyricsProviderRegistry.getDisplayName(name),
                        color = Color.White.copy(alpha = if (available != null) 1f else 0.5f),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = status,
                        color = if (isActive) Color.White else Color(0xFF9A9A9A),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Translation settings
// ---------------------------------------------------------------------------------------------

/**
 * Every language Google Translate accepts.
 *
 * Kept as a full list rather than a handful of popular picks: which language someone wants their
 * lyrics in is not something a shortlist can guess, and a missing language is a dead end with no
 * workaround. Presented in its own overlay because a list this long cannot sit inline.
 */
private val TranslationTargetIds = listOf(
    "af" to R.string.ps_lang_af,
    "sq" to R.string.ps_lang_sq,
    "am" to R.string.ps_lang_am,
    "ar" to R.string.ps_lang_ar,
    "hy" to R.string.ps_lang_hy,
    "az" to R.string.ps_lang_az,
    "eu" to R.string.ps_lang_eu,
    "be" to R.string.ps_lang_be,
    "bn" to R.string.ps_lang_bn,
    "bs" to R.string.ps_lang_bs,
    "bg" to R.string.ps_lang_bg,
    "ca" to R.string.ps_lang_ca,
    "ceb" to R.string.ps_lang_ceb,
    "ny" to R.string.ps_lang_ny,
    "zh-CN" to R.string.ps_lang_zh_cn,
    "zh-TW" to R.string.ps_lang_zh_tw,
    "co" to R.string.ps_lang_co,
    "hr" to R.string.ps_lang_hr,
    "cs" to R.string.ps_lang_cs,
    "da" to R.string.ps_lang_da,
    "nl" to R.string.ps_lang_nl,
    "en" to R.string.ps_lang_en,
    "eo" to R.string.ps_lang_eo,
    "et" to R.string.ps_lang_et,
    "tl" to R.string.ps_lang_tl,
    "fi" to R.string.ps_lang_fi,
    "fr" to R.string.ps_lang_fr,
    "fy" to R.string.ps_lang_fy,
    "gl" to R.string.ps_lang_gl,
    "ka" to R.string.ps_lang_ka,
    "de" to R.string.ps_lang_de,
    "el" to R.string.ps_lang_el,
    "gu" to R.string.ps_lang_gu,
    "ht" to R.string.ps_lang_ht,
    "ha" to R.string.ps_lang_ha,
    "haw" to R.string.ps_lang_haw,
    "iw" to R.string.ps_lang_iw,
    "hi" to R.string.ps_lang_hi,
    "hmn" to R.string.ps_lang_hmn,
    "hu" to R.string.ps_lang_hu,
    "is" to R.string.ps_lang_is,
    "ig" to R.string.ps_lang_ig,
    "id" to R.string.ps_lang_id,
    "ga" to R.string.ps_lang_ga,
    "it" to R.string.ps_lang_it,
    "ja" to R.string.ps_lang_ja,
    "jw" to R.string.ps_lang_jw,
    "kn" to R.string.ps_lang_kn,
    "kk" to R.string.ps_lang_kk,
    "km" to R.string.ps_lang_km,
    "ko" to R.string.ps_lang_ko,
    "ku" to R.string.ps_lang_ku,
    "ky" to R.string.ps_lang_ky,
    "lo" to R.string.ps_lang_lo,
    "la" to R.string.ps_lang_la,
    "lv" to R.string.ps_lang_lv,
    "lt" to R.string.ps_lang_lt,
    "lb" to R.string.ps_lang_lb,
    "mk" to R.string.ps_lang_mk,
    "mg" to R.string.ps_lang_mg,
    "ms" to R.string.ps_lang_ms,
    "ml" to R.string.ps_lang_ml,
    "mt" to R.string.ps_lang_mt,
    "mi" to R.string.ps_lang_mi,
    "mr" to R.string.ps_lang_mr,
    "mn" to R.string.ps_lang_mn,
    "my" to R.string.ps_lang_my,
    "ne" to R.string.ps_lang_ne,
    "no" to R.string.ps_lang_no,
    "ps" to R.string.ps_lang_ps,
    "fa" to R.string.ps_lang_fa,
    "pl" to R.string.ps_lang_pl,
    "pt" to R.string.ps_lang_pt,
    "pa" to R.string.ps_lang_pa,
    "ro" to R.string.ps_lang_ro,
    "ru" to R.string.ps_lang_ru,
    "sm" to R.string.ps_lang_sm,
    "gd" to R.string.ps_lang_gd,
    "sr" to R.string.ps_lang_sr,
    "st" to R.string.ps_lang_st,
    "sn" to R.string.ps_lang_sn,
    "sd" to R.string.ps_lang_sd,
    "si" to R.string.ps_lang_si,
    "sk" to R.string.ps_lang_sk,
    "sl" to R.string.ps_lang_sl,
    "so" to R.string.ps_lang_so,
    "es" to R.string.ps_lang_es,
    "su" to R.string.ps_lang_su,
    "sw" to R.string.ps_lang_sw,
    "sv" to R.string.ps_lang_sv,
    "tg" to R.string.ps_lang_tg,
    "ta" to R.string.ps_lang_ta,
    "te" to R.string.ps_lang_te,
    "th" to R.string.ps_lang_th,
    "tr" to R.string.ps_lang_tr,
    "uk" to R.string.ps_lang_uk,
    "ur" to R.string.ps_lang_ur,
    "uz" to R.string.ps_lang_uz,
    "vi" to R.string.ps_lang_vi,
    "cy" to R.string.ps_lang_cy,
    "xh" to R.string.ps_lang_xh,
    "yi" to R.string.ps_lang_yi,
    "yo" to R.string.ps_lang_yo,
    "zu" to R.string.ps_lang_zu,
)

/** Every language with its name in the app's language, A to Z for that language. */
@Composable
private fun rememberTranslationTargets(): List<Pair<String, String>> {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(configuration) {
        val collator = java.text.Collator.getInstance(java.util.Locale.getDefault())
        TranslationTargetIds
            .map { (code, res) -> code to context.getString(res) }
            .sortedWith { a, b -> collator.compare(a.second, b.second) }
    }
}

@Composable
fun LyricsTranslationSheet(onDismiss: () -> Unit) {
    // Same default as the lyrics screen. The sheet used to default to "" while the screen
    // defaulted to "en", so the two disagreed about what language was selected.
    val (target, setTarget) = rememberPreference(TranslateLanguageKey, defaultValue = "en")
    val (source, setSource) = rememberPreference(TranslateSourceLanguageKey, defaultValue = "auto")
    val (sessionWide, setSessionWide) = rememberPreference(TranslateLyricsKey, defaultValue = false)
    val (aiProvider, setAiProvider) = rememberPreference(AiProviderKey, defaultValue = "OpenRouter")
    val (openRouterKey, setOpenRouterKey) = rememberPreference(OpenRouterApiKey, defaultValue = "")
    val (openRouterBaseUrl, setOpenRouterBaseUrl) = rememberPreference(
        OpenRouterBaseUrlKey,
        defaultValue = "https://openrouter.ai/api/v1/chat/completions",
    )
    val (openRouterModel, setOpenRouterModel) = rememberPreference(OpenRouterModelKey, defaultValue = "")
    val (deeplKey, setDeeplKey) = rememberPreference(DeeplApiKey, defaultValue = "")
    val (translateMode, setTranslateMode) = rememberPreference(TranslateModeKey, defaultValue = "Translated")
    val targets = rememberTranslationTargets()
    var picking by remember { mutableStateOf(false) }
    var pickingSource by remember { mutableStateOf(false) }
    var showAiConfig by remember { mutableStateOf(false) }
    var revealKey by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var onlineModels by remember(aiProvider) { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var loadingModels by remember(aiProvider) { mutableStateOf(false) }
    var modelsStatus by remember(aiProvider) { mutableStateOf<String?>(null) }

    fun loadOnlineModels() {
        if (loadingModels || aiProvider == "Google" || aiProvider == "DeepL") return
        if (OfflineMode.isOn) {
            modelsStatus = "Đang ở chế độ ngoại tuyến"
            return
        }
        if (aiProvider != "OpenRouter" && openRouterKey.isBlank()) {
            modelsStatus = "Nhập $aiProvider API key trước để tải danh sách model"
            return
        }
        loadingModels = true
        modelsStatus = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                fetchOnlineModelsForProvider(aiProvider, openRouterKey, openRouterBaseUrl)
            }
            loadingModels = false
            result.onSuccess { list ->
                onlineModels = list
                modelsStatus = if (list.isEmpty()) "Không tìm thấy model phù hợp" else "Đã tải ${list.size} model từ mạng"
            }.onFailure { err ->
                modelsStatus = "Lỗi tải model: ${err.message ?: "không rõ"}"
            }
        }
    }

    LaunchedEffect(showAiConfig, aiProvider) {
        if (showAiConfig && aiProvider == "OpenRouter" && onlineModels.isEmpty() && !OfflineMode.isOn) {
            loadOnlineModels()
        }
    }

    val status by LyricsTranslationHelper.status.collectAsState()
    val translationOn by LyricsTranslationHelper.translationOn.collectAsState()
    val isTranslating = status is LyricsTranslationHelper.TranslationStatus.Translating
    val youtubeLanguages = rememberYouTubeTranslationLanguages()

    MenuSheetSurface(onDismiss = onDismiss, wrapHeight = true) { _ ->
        val closeSheet = LocalMenuSheetClose.current
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(top = sheetHandleRoom())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 16.dp, bottom = 24.dp)
        ) {
            Text(text = stringResource(R.string.ps_lyrics_translation_title), color = Color(0xFF9A9A9A), fontSize = 12.sp)
            Text(
                text = stringResource(R.string.ps_lyrics_translate_from),
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(8.dp))

            // Detected by default. Detection guesses wrong on short or mixed-language lyrics, and
            // then nothing could be done about it, so the source can be set by hand too.
            PillButton(
                label = if (source.isBlank() || source == "auto") {
                    stringResource(R.string.ps_lyrics_detect_auto)
                } else {
                    targets.firstOrNull { it.first == source }?.second ?: source
                },
                onClick = { pickingSource = true },
            )

            Spacer(modifier = Modifier.height(14.dp))
            Text(text = stringResource(R.string.ps_lyrics_to), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            PillButton(
                label = targets.firstOrNull { it.first == target }?.second ?: stringResource(R.string.ps_lyrics_unselected),
                onClick = { picking = true },
                trailing = if (target in youtubeLanguages) ({ YouTubeTick() }) else null,
            )
            AnimatedVisibility(visible = youtubeLanguages.isNotEmpty(), enter = fadeIn() + expandVertically()) {
                Text(
                    text = stringResource(R.string.ps_lyrics_green_tick_hint),
                    color = Color(0xFF9A9A9A),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(text = stringResource(R.string.ps_lyrics_and), color = Color(0xFF9A9A9A), fontSize = 12.sp)
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(MenuRowSurface)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                SheetIcon(R.drawable.translate)
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    text = stringResource(R.string.ps_lyrics_translate_session),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                AppSwitch(checked = sessionWide, onCheckedChange = setSessionWide)
            }

            Spacer(modifier = Modifier.height(10.dp))

            val aiActive = hasAiKeyFor(aiProvider, openRouterKey, deeplKey)
            val engineSummary = when {
                aiProvider == "Google" -> "Google (Miễn phí)"
                aiActive -> "$aiProvider · Đã có key"
                else -> "$aiProvider · Chưa có key (dùng Google)"
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(MenuRowSurface)
                    .clickable { showAiConfig = !showAiConfig }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                SheetIcon(R.drawable.key)
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AI dịch lời bài hát",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = engineSummary,
                        color = if (aiActive) Color(0xFF9BE8A8) else Color(0xFF9A9A9A),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    painter = painterResource(if (showAiConfig) R.drawable.expand_less else R.drawable.expand_more),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(18.dp),
                )
            }

            AnimatedVisibility(visible = showAiConfig, enter = fadeIn() + expandVertically()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MenuRowSurface)
                        .padding(14.dp),
                ) {
                    Text(
                        text = "Chọn công cụ dịch",
                        color = Color(0xFFB5B5B5),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val providers = listOf("Google", "Gemini", "OpenRouter", "OpenAI", "Mistral", "DeepL", "Custom")
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        providers.forEach { p ->
                            val selected = aiProvider == p
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (selected) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.08f))
                                    .border(
                                        width = 0.75.dp,
                                        color = if (selected) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(50),
                                    )
                                    .clickable {
                                        setAiProvider(p)
                                        if (p in listOf("Gemini", "OpenRouter", "OpenAI")) {
                                            setOpenRouterBaseUrl(defaultBaseUrlForProvider(p))
                                            setOpenRouterModel(defaultModelForProvider(p))
                                        } else if (p == "Mistral") {
                                            setOpenRouterModel(defaultModelForProvider(p))
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = if (p == "Google") "Google (Miễn phí)" else p,
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                            }
                        }
                    }

                    if (aiProvider != "Google") {
                        Spacer(modifier = Modifier.height(12.dp))
                        val isDeepL = aiProvider == "DeepL"
                        val currentKey = if (isDeepL) deeplKey else openRouterKey
                        val updateKey = if (isDeepL) setDeeplKey else setOpenRouterKey
                        AiConfigField(
                            label = if (isDeepL) "DeepL API Key" else "$aiProvider API Key",
                            value = currentKey,
                            placeholder = "Dán API key vào đây...",
                            onValueChange = { updateKey(it.trim()) },
                            visualTransformation = if (revealKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailing = {
                                Text(
                                    text = if (revealKey) "Ẩn" else "Hiện",
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { revealKey = !revealKey }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            },
                        )

                        if (!isDeepL) {
                            Spacer(modifier = Modifier.height(10.dp))
                            AiConfigField(
                                label = "Model",
                                value = openRouterModel,
                                placeholder = defaultModelForProvider(aiProvider).ifBlank { "ví dụ: gemini-2.5-flash" },
                                onValueChange = { setOpenRouterModel(it.trim()) },
                                trailing = {
                                    Text(
                                        text = if (loadingModels) "Đang tải..." else "Tải từ mạng",
                                        color = Color(0xFF9BD5FF),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(Color.White.copy(alpha = 0.09f))
                                            .clickable(enabled = !loadingModels) { loadOnlineModels() }
                                            .padding(horizontal = 9.dp, vertical = 4.dp),
                                    )
                                },
                            )
                            modelsStatus?.let { msg ->
                                Spacer(modifier = Modifier.height(5.dp))
                                Text(
                                    text = msg,
                                    color = if (msg.startsWith("Lỗi")) Color(0xFFFF8A8A) else Color(0xFF9A9A9A),
                                    fontSize = 10.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            val allModels = if (onlineModels.isNotEmpty()) onlineModels else presetModelsForProvider(aiProvider)
                            val query = openRouterModel.trim()
                            val displayedModels = remember(allModels, query) {
                                if (onlineModels.isEmpty() || query.isBlank()) {
                                    allModels.take(40)
                                } else {
                                    val filtered = allModels.filter { (id, label) ->
                                        id.contains(query, ignoreCase = true) || label.contains(query, ignoreCase = true)
                                    }
                                    (if (filtered.isNotEmpty()) filtered else allModels).take(40)
                                }
                            }
                            if (displayedModels.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(7.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                ) {
                                    displayedModels.forEach { (modelId, modelLabel) ->
                                        val isChosen = openRouterModel.equals(modelId, ignoreCase = true) ||
                                            (openRouterModel.isBlank() && modelId == defaultModelForProvider(aiProvider))
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(if (isChosen) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.08f))
                                                .border(
                                                    width = 0.75.dp,
                                                    color = if (isChosen) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.14f),
                                                    shape = RoundedCornerShape(50),
                                                )
                                                .clickable { setOpenRouterModel(modelId) }
                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                        ) {
                                            Text(
                                                text = modelLabel,
                                                color = Color.White,
                                                fontSize = 11.sp,
                                                fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (aiProvider == "Custom") {
                            Spacer(modifier = Modifier.height(10.dp))
                            AiConfigField(
                                label = "API URL (HTTPS)",
                                value = openRouterBaseUrl,
                                placeholder = "https://.../v1/chat/completions",
                                onValueChange = { setOpenRouterBaseUrl(it.trim()) },
                            )
                        }

                        if (!isDeepL) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("Translated" to "Dịch nghĩa", "Transcribed" to "Phiên âm").forEach { (modeKey, modeLabel) ->
                                    val modeSelected = (translateMode == modeKey) || (modeKey == "Translated" && translateMode != "Transcribed")
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(50))
                                            .background(if (modeSelected) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.07f))
                                            .clickable { setTranslateMode(modeKey) }
                                            .padding(vertical = 8.dp),
                                    ) {
                                        Text(
                                            text = modeLabel,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = if (modeSelected) FontWeight.Bold else FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Key được mã hóa cục bộ trên máy. Nếu để trống key, app tự dùng Google Dịch miễn phí.",
                            color = Color(0xFF9A9A9A),
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // The action lives here rather than on the lyrics page: this is where the target
            // language is chosen, so pressing "translate" is only meaningful once you have set it.
            // Disabled until a target exists, since translating into nothing is not an action.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (target.isBlank() || isTranslating) {
                            MenuRowSurface
                        } else {
                            Color.White.copy(alpha = 0.22f)
                        }
                    )
                    .clickable(
                        // Still tappable while translating, so a slow or stuck translation can be
                        // switched off instead of locking the button.
                        enabled = target.isNotBlank(),
                        interactionSource = remember { MutableInteractionSource() },
                        indication = RemoteFocus,
                    ) {
                        if (translationOn) {
                            LyricsTranslationHelper.triggerClearTranslations()
                        } else {
                            LyricsTranslationHelper.triggerManualTranslation()
                        }
                        // Close so the result is actually visible — the lyrics are behind this
                        // sheet, and the loading dots appear on the lines themselves.
                        closeSheet()
                    }
            ) {
                Text(
                    text = when {
                        isTranslating -> stringResource(R.string.ps_lyrics_translating_stop)
                        translationOn -> stringResource(R.string.ps_lyrics_show_original)
                        target.isBlank() -> stringResource(R.string.ps_lyrics_pick_language_first)
                        else -> stringResource(R.string.ps_lyrics_translate_action)
                    },
                    color = Color.White.copy(alpha = if (target.isBlank() || isTranslating) 0.45f else 1f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            // A failed translation used to leave the lines quietly untranslated with no reason.
            (status as? LyricsTranslationHelper.TranslationStatus.Error)?.let { error ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.ps_lyrics_translate_failed, "${error.message}"),
                    color = Color(0xFFFF8A8A),
                    fontSize = 12.sp,
                )
            }
        }
    }

    if (picking) {
        LanguagePickerSheet(
            title = stringResource(R.string.ps_lyrics_translate_to),
            selected = target,
            marked = youtubeLanguages,
            // The picker closes itself (animated) after a pick; onDismiss then drops it. While a
            // translation is showing, the lyrics screen re-translates into the new language.
            onPick = { setTarget(it) },
            onDismiss = { picking = false },
        )
    }
    if (pickingSource) {
        LanguagePickerSheet(
            title = stringResource(R.string.ps_lyrics_translate_from),
            selected = source.ifBlank { "auto" },
            options = listOf("auto" to stringResource(R.string.ps_lyrics_detect_auto)) + targets,
            onPick = { setSource(it) },
            onDismiss = { pickingSource = false },
        )
    }
}

// the languages the playing song's video has its own uploaded captions in, asked once when the sheet opens
@Composable
private fun rememberYouTubeTranslationLanguages(): Set<String> {
    val playerConnection = LocalPlayerConnection.current
    val (enabled) = rememberPreference(YouTubeCaptionTranslationKey, defaultValue = true)
    var languages by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(enabled) {
        languages = emptySet()
        if (!enabled || playerConnection == null) return@LaunchedEffect
        val metadata = playerConnection.mediaMetadata.value ?: return@LaunchedEffect
        val raw = playerConnection.currentLyrics.first()?.lyrics
            ?.takeIf { it.isNotBlank() && it != LYRICS_NOT_FOUND } ?: return@LaunchedEffect
        val lines = withContext(Dispatchers.Default) { LyricsUtils.parseLyricsCached(raw) }
        languages = YouTubeCaptionTranslation.availableTargets(
            songId = metadata.id,
            title = metadata.title,
            artist = metadata.artists.joinToString { it.name },
            isVideo = metadata.isVideoSong,
            lines = lines,
            targets = TranslationTargetIds.map { it.first },
        )
    }
    return languages
}

// the green tick on the right of a language's pill when the video has captions in it
@Composable
private fun YouTubeTick() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(YouTubeTranslationGreen),
    ) {
        Icon(
            painter = painterResource(R.drawable.check),
            contentDescription = stringResource(R.string.ps_lyrics_captions_on_youtube),
            tint = Color.White,
            modifier = Modifier.size(18.dp),
        )
    }
}

private val YouTubeTranslationGreen = Color(0xFF93F58A)

/**
 * The full language list, in its own overlay on top of the translation sheet.
 *
 * Filterable, because a hundred-odd entries is more than anyone wants to scroll through to reach
 * "Vietnamese".
 */
@Composable
private fun LanguagePickerSheet(
    title: String,
    selected: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    options: List<Pair<String, String>>? = null,
    marked: Set<String> = emptySet(),
) {
    var query by remember { mutableStateOf("") }
    val allTargets = rememberTranslationTargets()
    val shown = options ?: allTargets
    val filtered = remember(query, shown) {
        if (query.isBlank()) {
            shown
        } else {
            shown.filter { it.second.contains(query, ignoreCase = true) }
        }
    }

    MenuSheetSurface(onDismiss = onDismiss) { _ ->
        val closeSheet = LocalMenuSheetClose.current
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 16.dp)
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(12.dp))

            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MenuRowSurface)
                    .padding(horizontal = 16.dp)
            ) {
                if (query.isEmpty()) {
                    Text(text = stringResource(R.string.ps_lyrics_search_language), color = Color(0xFF8A8A8A), fontSize = 13.sp)
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                    cursorBrush = SolidColor(Color.White),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                itemsIndexed(filtered, key = { _, item -> item.first }) { _, (code, label) ->
                    val isSelected = code == selected
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (isSelected) Color.White.copy(alpha = 0.20f) else MenuRowSurface
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = RemoteFocus,
                            ) {
                                onPick(code)
                                closeSheet()
                            }
                            .padding(start = 18.dp, end = 10.dp)
                            .height(46.dp)
                    ) {
                        Text(
                            text = label,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(end = 36.dp),
                        )
                        if (code in marked) {
                            Box(modifier = Modifier.align(Alignment.CenterEnd)) { YouTubeTick() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PillButton(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val alpha = if (enabled) 1f else 0.4f
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(50))
            .background(if (highlighted) Color.White.copy(alpha = 0.20f) else MenuRowSurface)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = RemoteFocus,
                onClick = onClick,
            )
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = alpha),
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
        if (trailing != null) {
            Box(modifier = Modifier.align(Alignment.CenterEnd).padding(end = 9.dp)) { trailing() }
        }
    }
}

@Composable
private fun AiConfigField(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            color = Color(0xFFB5B5B5),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(5.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black.copy(alpha = 0.28f))
                .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Box(modifier = Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = Color.White.copy(alpha = 0.36f),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                    cursorBrush = SolidColor(Color.White),
                    visualTransformation = visualTransformation,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (trailing != null) {
                Spacer(modifier = Modifier.width(6.dp))
                trailing()
            }
        }
    }
}

private fun presetModelsForProvider(provider: String): List<Pair<String, String>> = when (provider) {
    "Gemini" -> listOf(
        "gemini-2.5-flash" to "Gemini 2.5 Flash",
        "gemini-2.5-flash-lite" to "Gemini 2.5 Flash-Lite",
        "gemini-2.5-pro" to "Gemini 2.5 Pro",
        "gemini-2.0-flash" to "Gemini 2.0 Flash",
    )
    "OpenRouter" -> listOf(
        "google/gemini-2.5-flash" to "Gemini 2.5 Flash",
        "google/gemini-2.0-flash-exp:free" to "Gemini 2.0 (Free)",
        "deepseek/deepseek-chat-v3-0324:free" to "DeepSeek V3 (Free)",
        "meta-llama/llama-3.3-70b-instruct:free" to "Llama 3.3 70B (Free)",
        "qwen/qwen-2.5-72b-instruct:free" to "Qwen 2.5 72B (Free)",
        "openai/gpt-4o-mini" to "GPT-4o mini",
        "anthropic/claude-3.5-haiku" to "Claude 3.5 Haiku",
    )
    "OpenAI" -> listOf(
        "gpt-4o-mini" to "GPT-4o mini",
        "gpt-4.1-mini" to "GPT-4.1 mini",
        "gpt-4.1-nano" to "GPT-4.1 nano",
        "gpt-4o" to "GPT-4o",
    )
    "Mistral" -> listOf(
        "mistral-small-latest" to "Mistral Small",
        "mistral-large-latest" to "Mistral Large",
        "open-mistral-nemo" to "Mistral Nemo",
    )
    "Custom" -> listOf(
        "gemini-2.5-flash" to "Gemini 2.5 Flash",
        "gpt-4o-mini" to "GPT-4o mini",
        "deepseek-chat" to "DeepSeek Chat",
        "qwen-plus" to "Qwen Plus",
    )
    else -> emptyList()
}

private val aiModelsJson = Json { ignoreUnknownKeys = true }
private val aiModelsClient by lazy {
    AppProxy.sharedClient.newBuilder()
        .callTimeout(8, TimeUnit.SECONDS)
        .build()
}

private fun modelsEndpointForProvider(provider: String, customBaseUrl: String): String? = when (provider) {
    "OpenRouter" -> "https://openrouter.ai/api/v1/models"
    "Gemini" -> "https://generativelanguage.googleapis.com/v1beta/openai/models"
    "OpenAI" -> "https://api.openai.com/v1/models"
    "Mistral" -> "https://api.mistral.ai/v1/models"
    "Custom" -> {
        val base = customBaseUrl.trim().trimEnd('/').removeSuffix("/chat/completions")
        if (base.startsWith("https://")) "$base/models" else null
    }
    else -> null
}

private fun fetchOnlineModelsForProvider(
    provider: String,
    apiKey: String,
    customBaseUrl: String,
): Result<List<Pair<String, String>>> = runCatching {
    val urlStr = modelsEndpointForProvider(provider, customBaseUrl)
        ?: throw IllegalArgumentException("URL không hợp lệ (cần HTTPS)")
    val httpUrl = urlStr.toHttpUrlOrNull()
        ?: throw IllegalArgumentException("URL không hợp lệ")
    if (!httpUrl.isHttps) throw IllegalArgumentException("Chỉ hỗ trợ HTTPS")

    val req = Request.Builder()
        .url(httpUrl)
        .apply {
            if (apiKey.isNotBlank()) addHeader("Authorization", "Bearer ${apiKey.trim()}")
        }
        .get()
        .build()

    val body = aiModelsClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
        resp.body?.string().orEmpty()
    }

    val root = aiModelsJson.parseToJsonElement(body).jsonObject
    val items = root["data"]?.jsonArray ?: root["models"]?.jsonArray
        ?: return@runCatching emptyList()

    val parsed = items.mapNotNull { el ->
        val obj = el as? JsonObject ?: return@mapNotNull null
        val rawId = obj["id"]?.jsonPrimitive?.contentOrNull
            ?: obj["name"]?.jsonPrimitive?.contentOrNull
            ?: return@mapNotNull null
        val cleanId = rawId.removePrefix("models/").trim()
        if (cleanId.isBlank()) return@mapNotNull null
        val displayName = obj["name"]?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() && !it.startsWith("models/") }
            ?: cleanId
        cleanId to displayName
    }.distinctBy { it.first }

    when (provider) {
        "OpenAI" -> parsed.filter { (id, _) ->
            id.startsWith("gpt-") || id.startsWith("o1") || id.startsWith("o3") || id.startsWith("o4")
        }.sortedBy { it.first }
        "Gemini" -> parsed.filter { (id, _) ->
            id.contains("gemini", ignoreCase = true) && !id.contains("embedding", ignoreCase = true)
        }.sortedByDescending { it.first }
        "OpenRouter" -> {
            val free = parsed.filter { it.first.endsWith(":free") }
            val paid = parsed.filterNot { it.first.endsWith(":free") }
            free + paid
        }
        else -> parsed
    }
}
