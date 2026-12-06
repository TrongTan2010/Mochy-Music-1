package com.mochyy.mochymusic.api

import androidx.compose.runtime.Immutable
import com.mochyy.mochymusic.utils.AppProxy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class AiModelSource {
    /** Fetched live from the provider's official API (with user's key or OpenRouter's public catalog). */
    LIVE_ACCOUNT,
    /** Live web preview derived from public catalog when the user has not entered an API key yet. */
    PUBLIC_CATALOG,
    /** Built-in offline fallback presets. */
    PRESET_OFFLINE,
}

@Immutable
data class AiModelInfo(
    val id: String,
    val displayName: String,
    val provider: String,
    val contextTokens: Int? = null,
    val isFree: Boolean = false,
    val isRecommended: Boolean = false,
    val isFast: Boolean = false,
    val tag: String? = null,
    val description: String? = null,
)

@Immutable
data class AiModelCatalogResult(
    val models: List<AiModelInfo>,
    val source: AiModelSource,
    val fetchedAtMs: Long,
    val note: String? = null,
)

@Immutable
data class AiConnectionTestResult(
    val ok: Boolean,
    val latencyMs: Long,
    val message: String,
    val modelCount: Int? = null,
)

/**
 * Fetches, parses, ranks, caches, and verifies online AI models across providers,
 * with native Google Gemini (AI Studio) support, OpenRouter rich metadata, OpenAI,
 * Mistral, DeepL usage verification, and OpenAI-compatible / Ollama Custom endpoints.
 */
object AiModelCatalogService {
    private const val CACHE_TTL_MS = 10 * 60_000L
    private const val GEMINI_MODELS_URL = "https://generativelanguage.googleapis.com/v1beta/models"
    private const val GEMINI_OPENAI_MODELS_URL = "https://generativelanguage.googleapis.com/v1beta/openai/models"
    private const val OPENROUTER_MODELS_URL = "https://openrouter.ai/api/v1/models"
    private const val OPENROUTER_AUTH_KEY_URL = "https://openrouter.ai/api/v1/auth/key"
    private const val OPENAI_MODELS_URL = "https://api.openai.com/v1/models"
    private const val MISTRAL_MODELS_URL = "https://api.mistral.ai/v1/models"

    private val json = Json { ignoreUnknownKeys = true }

    private val client by lazy {
        AppProxy.sharedClient.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val cache = ConcurrentHashMap<String, AiModelCatalogResult>()
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<Result<AiModelCatalogResult>>>()

    private val NonChatModelTokens = listOf(
        "image", "imagen", "tts", "realtime", "embed", "moderation", "ocr",
        "whisper", "dall-e", "audio", "transcribe", "sora", "veo", "aqa",
        "robotics", "computer-use", "deep-research", "nano-banana", "live-",
        "-live", "speech", "vision-preview", "babbage", "davinci", "curie", "ada",
        "learnlm", "lyria",
    )

    fun peekCached(
        provider: String,
        apiKey: String,
        customBaseUrl: String,
    ): AiModelCatalogResult? {
        val key = cacheKey(provider, apiKey, customBaseUrl)
        val entry = cache[key] ?: return null
        return if (System.currentTimeMillis() - entry.fetchedAtMs <= CACHE_TTL_MS) entry else null
    }

    fun clearCache(provider: String? = null) {
        if (provider == null) {
            cache.clear()
        } else {
            val prefix = "$provider|"
            cache.keys.filter { it.startsWith(prefix) }.forEach { cache.remove(it) }
        }
    }

    fun presetsFor(provider: String): List<AiModelInfo> = when (provider) {
        "Gemini" -> listOf(
            AiModelInfo(
                id = "gemini-2.5-flash",
                displayName = "Gemini 2.5 Flash",
                provider = "Gemini",
                contextTokens = 1_048_576,
                isFree = true,
                isRecommended = true,
                isFast = true,
                tag = "Khuyên dùng",
                description = "Nhanh, dịch mượt & có hạn mức miễn phí AI Studio",
            ),
            AiModelInfo(
                id = "gemini-2.5-flash-lite",
                displayName = "Gemini 2.5 Flash-Lite",
                provider = "Gemini",
                contextTokens = 1_048_576,
                isFree = true,
                isRecommended = true,
                isFast = true,
                tag = "Siêu nhanh",
                description = "Tốc độ cao nhất, tiết kiệm quota AI Studio",
            ),
            AiModelInfo(
                id = "gemini-2.5-pro",
                displayName = "Gemini 2.5 Pro",
                provider = "Gemini",
                contextTokens = 1_048_576,
                isFree = true,
                isRecommended = true,
                isFast = false,
                tag = "Chất lượng cao",
                description = "Dịch văn chương, giữ vần điệu & sắc thái tốt nhất",
            ),
            AiModelInfo(
                id = "gemini-2.0-flash",
                displayName = "Gemini 2.0 Flash",
                provider = "Gemini",
                contextTokens = 1_048_576,
                isFree = true,
                isRecommended = false,
                isFast = true,
                tag = "Ổn định",
            ),
            AiModelInfo(
                id = "gemma-3-27b-it",
                displayName = "Gemma 3 27B",
                provider = "Gemini",
                contextTokens = 131_072,
                isFree = true,
                isRecommended = false,
                isFast = true,
                tag = "Gemma",
            ),
        )
        "OpenRouter" -> listOf(
            AiModelInfo(
                id = "google/gemini-2.5-flash",
                displayName = "Gemini 2.5 Flash",
                provider = "OpenRouter",
                contextTokens = 1_048_576,
                isFree = false,
                isRecommended = true,
                isFast = true,
                tag = "Khuyên dùng",
            ),
            AiModelInfo(
                id = "google/gemini-2.0-flash-exp:free",
                displayName = "Gemini 2.0 Flash (Free)",
                provider = "OpenRouter",
                contextTokens = 1_048_576,
                isFree = true,
                isRecommended = true,
                isFast = true,
                tag = "Miễn phí",
            ),
            AiModelInfo(
                id = "deepseek/deepseek-chat-v3-0324:free",
                displayName = "DeepSeek V3 (Free)",
                provider = "OpenRouter",
                contextTokens = 163_840,
                isFree = true,
                isRecommended = true,
                isFast = true,
                tag = "Miễn phí",
            ),
            AiModelInfo(
                id = "meta-llama/llama-3.3-70b-instruct:free",
                displayName = "Llama 3.3 70B (Free)",
                provider = "OpenRouter",
                contextTokens = 131_072,
                isFree = true,
                isRecommended = true,
                isFast = true,
                tag = "Miễn phí",
            ),
            AiModelInfo(
                id = "qwen/qwen-2.5-72b-instruct:free",
                displayName = "Qwen 2.5 72B (Free)",
                provider = "OpenRouter",
                contextTokens = 131_072,
                isFree = true,
                isRecommended = false,
                isFast = true,
                tag = "Miễn phí",
            ),
            AiModelInfo(
                id = "openai/gpt-4o-mini",
                displayName = "GPT-4o mini",
                provider = "OpenRouter",
                contextTokens = 128_000,
                isFree = false,
                isRecommended = true,
                isFast = true,
                tag = "Nhanh",
            ),
            AiModelInfo(
                id = "anthropic/claude-3.5-haiku",
                displayName = "Claude 3.5 Haiku",
                provider = "OpenRouter",
                contextTokens = 200_000,
                isFree = false,
                isRecommended = false,
                isFast = true,
                tag = "Nhanh",
            ),
        )
        "OpenAI" -> listOf(
            AiModelInfo("gpt-4o-mini", "GPT-4o mini", "OpenAI", 128_000, isRecommended = true, isFast = true, tag = "Khuyên dùng"),
            AiModelInfo("gpt-4.1-mini", "GPT-4.1 mini", "OpenAI", 1_047_576, isRecommended = true, isFast = true, tag = "Nhanh"),
            AiModelInfo("gpt-4.1-nano", "GPT-4.1 nano", "OpenAI", 1_047_576, isFast = true, tag = "Siêu nhanh"),
            AiModelInfo("gpt-4o", "GPT-4o", "OpenAI", 128_000, isRecommended = true, tag = "Chất lượng cao"),
        )
        "Mistral" -> listOf(
            AiModelInfo("mistral-small-latest", "Mistral Small", "Mistral", 128_000, isRecommended = true, isFast = true, tag = "Khuyên dùng"),
            AiModelInfo("mistral-large-latest", "Mistral Large", "Mistral", 128_000, isRecommended = true, tag = "Chất lượng cao"),
            AiModelInfo("open-mistral-nemo", "Mistral Nemo", "Mistral", 128_000, isFast = true, tag = "Nhanh"),
        )
        "Custom" -> listOf(
            AiModelInfo("gemini-2.5-flash", "Gemini 2.5 Flash", "Custom", isRecommended = true, isFast = true),
            AiModelInfo("gpt-4o-mini", "GPT-4o mini", "Custom", isRecommended = true, isFast = true),
            AiModelInfo("deepseek-chat", "DeepSeek Chat", "Custom", isRecommended = true, isFast = true),
            AiModelInfo("qwen-plus", "Qwen Plus", "Custom", isFast = true),
        )
        else -> emptyList()
    }

    /**
     * Fetches the online model catalog for [provider].
     * Uses a 10-minute in-memory cache keyed by (provider, SHA-256(apiKey), baseUrl)
     * and deduplicates concurrent requests.
     */
    suspend fun fetchModels(
        provider: String,
        apiKey: String,
        customBaseUrl: String,
        forceRefresh: Boolean = false,
    ): Result<AiModelCatalogResult> = withContext(Dispatchers.IO) {
        if (provider == "Google" || provider == "DeepL") {
            return@withContext Result.success(
                AiModelCatalogResult(emptyList(), AiModelSource.PRESET_OFFLINE, System.currentTimeMillis()),
            )
        }

        val cleanKey = apiKey.trim()
        val cleanUrl = customBaseUrl.trim()
        val key = cacheKey(provider, cleanKey, cleanUrl)

        if (!forceRefresh) {
            peekCached(provider, cleanKey, cleanUrl)?.let { return@withContext Result.success(it) }
        }

        val existing = inFlight[key]
        if (existing != null && !forceRefresh) {
            return@withContext existing.await()
        }

        val deferred = CompletableDeferred<Result<AiModelCatalogResult>>()
        val prev = inFlight.putIfAbsent(key, deferred)
        if (prev != null && !forceRefresh) {
            return@withContext prev.await()
        }

        try {
            val result = runCatching {
                fetchModelsUncached(provider, cleanKey, cleanUrl)
            }
            result.onSuccess { catalog ->
                if (catalog.models.isNotEmpty()) {
                    cache[key] = catalog
                }
            }
            deferred.complete(result)
            result
        } catch (ce: CancellationException) {
            deferred.cancel(ce)
            throw ce
        } catch (t: Throwable) {
            val failure = Result.failure<AiModelCatalogResult>(t)
            deferred.complete(failure)
            failure
        } finally {
            inFlight.remove(key, deferred)
        }
    }

    /**
     * Verifies the user's API key / endpoint connectivity with zero token cost.
     * Also warms the model catalog cache when fetching from account `/models` endpoints.
     */
    suspend fun testConnection(
        provider: String,
        apiKey: String,
        customBaseUrl: String,
        selectedModel: String,
    ): AiConnectionTestResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        val cleanUrl = customBaseUrl.trim()
        val cleanModel = selectedModel.trim()
        val startMs = System.currentTimeMillis()

        when (provider) {
            "Google" -> AiConnectionTestResult(
                ok = true,
                latencyMs = 0L,
                message = "Google Dịch miễn phí không cần API key",
            )
            "DeepL" -> {
                if (cleanKey.isBlank()) {
                    return@withContext AiConnectionTestResult(false, 0L, "Hãy nhập DeepL API key trước")
                }
                val endpoint = if (cleanKey.endsWith(":fx")) {
                    "https://api-free.deepl.com/v2/usage"
                } else {
                    "https://api.deepl.com/v2/usage"
                }
                val req = Request.Builder()
                    .url(endpoint)
                    .addHeader("Authorization", "DeepL-Auth-Key $cleanKey")
                    .get()
                    .build()
                runCatching {
                    val body = executeRequest(req)
                    val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                    val obj = json.parseToJsonElement(body) as? JsonObject
                    val used = (obj?.get("character_count") as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
                    val limit = (obj?.get("character_limit") as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
                    val quotaText = if (used != null && limit != null && limit > 0L) {
                        val remain = (limit - used).coerceAtLeast(0L)
                        " · Còn ${formatCompactCount(remain)} ký tự"
                    } else ""
                    AiConnectionTestResult(true, latency, "DeepL key hợp lệ (${latency}ms)$quotaText")
                }.getOrElse { err ->
                    if (err is CancellationException) throw err
                    AiConnectionTestResult(
                        ok = false,
                        latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                        message = err.message ?: "Không thể kết nối DeepL",
                    )
                }
            }
            "OpenRouter" -> {
                if (cleanKey.isBlank()) {
                    return@withContext AiConnectionTestResult(false, 0L, "Hãy nhập OpenRouter API key trước")
                }
                val req = Request.Builder()
                    .url(OPENROUTER_AUTH_KEY_URL)
                    .addHeader("Authorization", "Bearer $cleanKey")
                    .get()
                    .build()
                runCatching {
                    val body = executeRequest(req)
                    val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                    val root = json.parseToJsonElement(body) as? JsonObject
                    val data = root?.get("data") as? JsonObject
                    val isFreeTier = (data?.get("is_free_tier") as? JsonPrimitive)?.booleanOrNull
                    val tierNote = when (isFreeTier) {
                        true -> " · Gói Free"
                        false -> " · Đã nạp credit"
                        null -> ""
                    }
                    AiConnectionTestResult(true, latency, "OpenRouter key hợp lệ (${latency}ms)$tierNote")
                }.getOrElse { err ->
                    if (err is CancellationException) throw err
                    AiConnectionTestResult(
                        ok = false,
                        latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                        message = err.message ?: "Không thể xác thực OpenRouter key",
                    )
                }
            }
            else -> {
                if (provider != "Custom" && cleanKey.isBlank()) {
                    return@withContext AiConnectionTestResult(false, 0L, "Hãy nhập $provider API key trước")
                }
                val fetched = fetchModels(provider, cleanKey, cleanUrl, forceRefresh = true)
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                fetched.fold(
                    onSuccess = { catalog ->
                        if (catalog.source != AiModelSource.LIVE_ACCOUNT) {
                            AiConnectionTestResult(false, latency, "Cần nhập API key để kiểm tra tài khoản $provider")
                        } else {
                            val hasChosen = cleanModel.isBlank() ||
                                catalog.models.any { it.id.equals(cleanModel, ignoreCase = true) }
                            val modelHint = when {
                                cleanModel.isBlank() -> ""
                                hasChosen -> " · Hỗ trợ $cleanModel"
                                else -> " · Lưu ý: không thấy $cleanModel"
                            }
                            AiConnectionTestResult(
                                ok = true,
                                latencyMs = latency,
                                message = "$provider OK (${latency}ms) · ${catalog.models.size} model$modelHint",
                                modelCount = catalog.models.size,
                            )
                        }
                    },
                    onFailure = { err ->
                        if (err is CancellationException) throw err
                        AiConnectionTestResult(
                            ok = false,
                            latencyMs = latency,
                            message = err.message ?: "Kết nối $provider thất bại",
                        )
                    },
                )
            }
        }
    }

    private suspend fun fetchModelsUncached(
        provider: String,
        apiKey: String,
        customBaseUrl: String,
    ): AiModelCatalogResult = when (provider) {
        "Gemini" -> fetchGeminiModels(apiKey)
        "OpenRouter" -> fetchOpenRouterModels()
        "OpenAI" -> fetchOpenAiModels(apiKey)
        "Mistral" -> fetchMistralModels(apiKey)
        "Custom" -> fetchCustomModels(apiKey, customBaseUrl)
        else -> AiModelCatalogResult(presetsFor(provider), AiModelSource.PRESET_OFFLINE, System.currentTimeMillis())
    }

    private suspend fun fetchGeminiModels(apiKey: String): AiModelCatalogResult {
        if (apiKey.isBlank()) {
            // Public live preview via OpenRouter catalog when user hasn't pasted a Gemini key yet
            val openRouter = fetchOpenRouterModels()
            val preview = extractPublicVendorPreview(
                openRouterModels = openRouter.models,
                vendorPrefixes = listOf("google/"),
                targetProvider = "Gemini",
            )
            return AiModelCatalogResult(
                models = preview.ifEmpty { presetsFor("Gemini") },
                source = if (preview.isNotEmpty()) AiModelSource.PUBLIC_CATALOG else AiModelSource.PRESET_OFFLINE,
                fetchedAtMs = System.currentTimeMillis(),
                note = "Danh mục công khai · Nhập Gemini API key để tải đúng model tài khoản AI Studio",
            )
        }

        // Primary: Official Google AI Studio native endpoint with x-goog-api-key header + pagination
        val nativeResult = runCatching {
            val allModels = mutableListOf<AiModelInfo>()
            var pageToken: String? = null
            var pages = 0
            do {
                val urlBuilder = GEMINI_MODELS_URL.toHttpUrlOrNull()!!.newBuilder()
                    .addQueryParameter("pageSize", "200")
                if (!pageToken.isNullOrBlank()) {
                    urlBuilder.addQueryParameter("pageToken", pageToken)
                }
                val req = Request.Builder()
                    .url(urlBuilder.build())
                    .addHeader("x-goog-api-key", apiKey)
                    .get()
                    .build()
                val body = executeRequest(req)
                val (pageModels, nextToken) = parseGeminiNativeModels(body)
                allModels += pageModels
                pageToken = nextToken
                pages++
            } while (!pageToken.isNullOrBlank() && pages < 3)
            rankGeminiModels(allModels.distinctBy { it.id })
        }

        nativeResult.onSuccess { models ->
            if (models.isNotEmpty()) {
                return AiModelCatalogResult(
                    models = models,
                    source = AiModelSource.LIVE_ACCOUNT,
                    fetchedAtMs = System.currentTimeMillis(),
                    note = "Tải trực tiếp từ Google AI Studio (${models.size} model hỗ trợ chat)",
                )
            }
        }.onFailure { err ->
            if (err is CancellationException) throw err
            // Re-throw clear auth/rate-limit errors immediately without hiding them behind fallback
            if (err is HttpApiException && (err.code == 400 || err.code == 401 || err.code == 403 || err.code == 429)) {
                throw err
            }
        }

        // Secondary fallback: Gemini OpenAI-compatible /v1beta/openai/models
        val fallbackReq = Request.Builder()
            .url(GEMINI_OPENAI_MODELS_URL)
            .addHeader("Authorization", "Bearer $apiKey")
            .get()
            .build()
        val fallbackBody = executeRequest(fallbackReq)
        val fallbackModels = rankGeminiModels(parseOpenAiCompatibleModels(fallbackBody, "Gemini"))
        return AiModelCatalogResult(
            models = fallbackModels,
            source = AiModelSource.LIVE_ACCOUNT,
            fetchedAtMs = System.currentTimeMillis(),
            note = "Tải từ Gemini OpenAI API (${fallbackModels.size} model)",
        )
    }

    private suspend fun fetchOpenRouterModels(): AiModelCatalogResult {
        // OpenRouter's /api/v1/models endpoint is public — never send credentials unnecessarily.
        val req = Request.Builder()
            .url(OPENROUTER_MODELS_URL)
            .get()
            .build()
        val body = executeRequest(req)
        val models = parseOpenRouterModels(body)
        val freeCount = models.count { it.isFree }
        return AiModelCatalogResult(
            models = models,
            source = AiModelSource.LIVE_ACCOUNT,
            fetchedAtMs = System.currentTimeMillis(),
            note = "OpenRouter · ${models.size} model ($freeCount miễn phí)",
        )
    }

    private suspend fun fetchOpenAiModels(apiKey: String): AiModelCatalogResult {
        if (apiKey.isBlank()) {
            val openRouter = fetchOpenRouterModels()
            val preview = extractPublicVendorPreview(openRouter.models, listOf("openai/"), "OpenAI")
            return AiModelCatalogResult(
                models = preview.ifEmpty { presetsFor("OpenAI") },
                source = if (preview.isNotEmpty()) AiModelSource.PUBLIC_CATALOG else AiModelSource.PRESET_OFFLINE,
                fetchedAtMs = System.currentTimeMillis(),
                note = "Danh mục công khai · Nhập OpenAI API key để lấy đúng model tài khoản bạn",
            )
        }
        val req = Request.Builder()
            .url(OPENAI_MODELS_URL)
            .addHeader("Authorization", "Bearer $apiKey")
            .get()
            .build()
        val body = executeRequest(req)
        val models = parseOpenAiCompatibleModels(body, "OpenAI")
        return AiModelCatalogResult(
            models = models,
            source = AiModelSource.LIVE_ACCOUNT,
            fetchedAtMs = System.currentTimeMillis(),
            note = "Tải từ tài khoản OpenAI (${models.size} model)",
        )
    }

    private suspend fun fetchMistralModels(apiKey: String): AiModelCatalogResult {
        if (apiKey.isBlank()) {
            val openRouter = fetchOpenRouterModels()
            val preview = extractPublicVendorPreview(openRouter.models, listOf("mistralai/"), "Mistral")
            return AiModelCatalogResult(
                models = preview.ifEmpty { presetsFor("Mistral") },
                source = if (preview.isNotEmpty()) AiModelSource.PUBLIC_CATALOG else AiModelSource.PRESET_OFFLINE,
                fetchedAtMs = System.currentTimeMillis(),
                note = "Danh mục công khai · Nhập Mistral API key để lấy đúng model tài khoản bạn",
            )
        }
        val req = Request.Builder()
            .url(MISTRAL_MODELS_URL)
            .addHeader("Authorization", "Bearer $apiKey")
            .get()
            .build()
        val body = executeRequest(req)
        val models = parseMistralModels(body)
        return AiModelCatalogResult(
            models = models,
            source = AiModelSource.LIVE_ACCOUNT,
            fetchedAtMs = System.currentTimeMillis(),
            note = "Tải từ tài khoản Mistral (${models.size} model)",
        )
    }

    private suspend fun fetchCustomModels(apiKey: String, customBaseUrl: String): AiModelCatalogResult {
        val candidates = customModelsEndpoints(customBaseUrl)
        if (candidates.isEmpty()) {
            throw IllegalArgumentException("URL không hợp lệ (cần bắt đầu bằng https://)")
        }
        var lastError: Throwable? = null
        for (endpoint in candidates) {
            val req = Request.Builder()
                .url(endpoint)
                .apply {
                    if (apiKey.isNotBlank()) {
                        addHeader("Authorization", "Bearer $apiKey")
                    }
                }
                .get()
                .build()
            val attempt = runCatching {
                val body = executeRequest(req)
                parseOpenAiCompatibleModels(body, "Custom")
            }
            attempt.onSuccess { models ->
                if (models.isNotEmpty()) {
                    return AiModelCatalogResult(
                        models = models,
                        source = AiModelSource.LIVE_ACCOUNT,
                        fetchedAtMs = System.currentTimeMillis(),
                        note = "Tải từ ${endpoint.host} (${models.size} model)",
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                lastError = err
                // Only fall through to alternate /v1/models path on 404/405
                if (err is HttpApiException && err.code != 404 && err.code != 405) {
                    throw err
                }
            }
        }
        throw lastError ?: IllegalStateException("Không tìm thấy danh sách model tại URL này")
    }

    internal fun customModelsEndpoints(customBaseUrl: String): List<HttpUrl> {
        val parsed = customBaseUrl.trim().toHttpUrlOrNull()?.takeIf { it.isHttps } ?: return emptyList()
        val segments = parsed.pathSegments.filter { it.isNotEmpty() }.toMutableList()
        if (segments.size >= 2 && segments[segments.size - 2] == "chat" && segments.last() == "completions") {
            segments.removeAt(segments.lastIndex)
            segments.removeAt(segments.lastIndex)
        } else if (segments.lastOrNull() == "completions") {
            segments.removeAt(segments.lastIndex)
        }

        val primarySegments = segments.toMutableList()
        if (primarySegments.lastOrNull() != "models") {
            primarySegments.add("models")
        }
        val primary = parsed.newBuilder()
            .encodedPath("/" + primarySegments.joinToString("/"))
            .build()

        val results = mutableListOf(primary)
        // If user entered only host (https://api.example.com), also try /v1/models as fallback
        if (segments.isEmpty() || segments.lastOrNull() != "v1") {
            val v1Fallback = parsed.newBuilder()
                .encodedPath("/v1/models")
                .build()
            if (v1Fallback != primary) results.add(v1Fallback)
        }
        return results
    }

    internal fun parseGeminiNativeModels(body: String): Pair<List<AiModelInfo>, String?> {
        val root = json.parseToJsonElement(body) as? JsonObject ?: return emptyList<AiModelInfo>() to null
        val nextPageToken = (root["nextPageToken"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        val items = root["models"] as? JsonArray ?: return emptyList<AiModelInfo>() to nextPageToken

        val parsed = items.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val rawName = (obj["name"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            val id = rawName.removePrefix("models/").trim()
            if (id.isBlank()) return@mapNotNull null

            val methods = (obj["supportedGenerationMethods"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                .orEmpty()
            if (methods.isNotEmpty() && "generateContent" !in methods) return@mapNotNull null

            val lower = id.lowercase()
            if (!lower.contains("gemini") && !lower.contains("gemma")) return@mapNotNull null
            if (NonChatModelTokens.any { lower.contains(it) }) return@mapNotNull null

            val displayName = (obj["displayName"] as? JsonPrimitive)?.contentOrNull
                ?.takeIf { it.isNotBlank() }
                ?: prettifyModelName(id)
            val inputLimit = (obj["inputTokenLimit"] as? JsonPrimitive)?.intOrNull
            val description = (obj["description"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

            buildGeminiModelInfo(id, displayName, inputLimit, description)
        }
        return parsed to nextPageToken
    }

    internal fun parseOpenRouterModels(body: String): List<AiModelInfo> {
        val root = json.parseToJsonElement(body) as? JsonObject ?: return emptyList()
        val items = root["data"] as? JsonArray ?: return emptyList()

        val parsed = items.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.trim() ?: return@mapNotNull null
            if (id.isBlank()) return@mapNotNull null
            val lower = id.lowercase()
            if (NonChatModelTokens.any { lower.contains(it) }) return@mapNotNull null

            val arch = obj["architecture"] as? JsonObject
            val outMods = (arch?.get("output_modalities") as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase() }
            if (outMods != null && outMods.isNotEmpty() && "text" !in outMods) return@mapNotNull null

            val displayName = (obj["name"] as? JsonPrimitive)?.contentOrNull
                ?.takeIf { it.isNotBlank() }
                ?: id
            val contextLen = (obj["context_length"] as? JsonPrimitive)?.intOrNull
            val pricing = obj["pricing"] as? JsonObject
            val promptPrice = (pricing?.get("prompt") as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()
            val completionPrice = (pricing?.get("completion") as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()
            val isFree = id.endsWith(":free", ignoreCase = true) ||
                (promptPrice != null && completionPrice != null && promptPrice == 0.0 && completionPrice == 0.0)
            val isFast = lower.contains("flash") || lower.contains("mini") ||
                lower.contains("haiku") || lower.contains("nano") || lower.contains("lite")
            val isRec = lower.contains("gemini-2.5-flash") ||
                lower.contains("gemini-2.0-flash") ||
                lower.contains("deepseek-chat") ||
                lower.contains("gpt-4o-mini") ||
                lower.contains("gpt-4.1-mini") ||
                lower.contains("claude-3.5-haiku") ||
                lower.contains("llama-3.3-70b")
            val tag = when {
                isFree -> "Miễn phí"
                isRec -> "Khuyên dùng"
                isFast -> "Nhanh"
                else -> null
            }
            AiModelInfo(
                id = id,
                displayName = displayName,
                provider = "OpenRouter",
                contextTokens = contextLen,
                isFree = isFree,
                isRecommended = isRec,
                isFast = isFast,
                tag = tag,
            )
        }.distinctBy { it.id }

        return parsed.sortedWith(
            compareByDescending<AiModelInfo> { it.isFree && it.isRecommended }
                .thenByDescending { it.isFree }
                .thenByDescending { it.isRecommended }
                .thenBy { it.displayName.lowercase() },
        )
    }

    internal fun parseMistralModels(body: String): List<AiModelInfo> {
        val root = json.parseToJsonElement(body) as? JsonObject ?: return emptyList()
        val items = root["data"] as? JsonArray ?: return emptyList()

        return items.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.trim() ?: return@mapNotNull null
            if (id.isBlank()) return@mapNotNull null
            val lower = id.lowercase()
            if (NonChatModelTokens.any { lower.contains(it) }) return@mapNotNull null

            val caps = obj["capabilities"] as? JsonObject
            val chatCap = (caps?.get("completion_chat") as? JsonPrimitive)?.booleanOrNull
            if (chatCap == false) return@mapNotNull null

            val displayName = (obj["name"] as? JsonPrimitive)?.contentOrNull
                ?.takeIf { it.isNotBlank() }
                ?: prettifyModelName(id)
            val contextLen = (obj["max_context_length"] as? JsonPrimitive)?.intOrNull
            val isFast = lower.contains("small") || lower.contains("nemo") || lower.contains("ministral")
            val isRec = lower.contains("mistral-small-latest") || lower.contains("mistral-large-latest")
            AiModelInfo(
                id = id,
                displayName = displayName,
                provider = "Mistral",
                contextTokens = contextLen,
                isRecommended = isRec,
                isFast = isFast,
                tag = when {
                    isRec -> "Khuyên dùng"
                    isFast -> "Nhanh"
                    else -> null
                },
            )
        }.distinctBy { it.id }.sortedWith(
            compareByDescending<AiModelInfo> { it.isRecommended }
                .thenByDescending { it.id.endsWith("-latest") }
                .thenBy { it.id },
        )
    }

    internal fun parseOpenAiCompatibleModels(body: String, provider: String): List<AiModelInfo> {
        val root = json.parseToJsonElement(body) as? JsonObject ?: return emptyList()
        val items = (root["data"] as? JsonArray) ?: (root["models"] as? JsonArray) ?: return emptyList()

        val parsed = items.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val rawId = (obj["id"] as? JsonPrimitive)?.contentOrNull
                ?: (obj["model"] as? JsonPrimitive)?.contentOrNull
                ?: (obj["name"] as? JsonPrimitive)?.contentOrNull
                ?: return@mapNotNull null
            val id = rawId.removePrefix("models/").trim()
            if (id.isBlank()) return@mapNotNull null
            val lower = id.lowercase()
            if (NonChatModelTokens.any { lower.contains(it) }) return@mapNotNull null

            if (provider == "OpenAI") {
                val isChat = lower.startsWith("gpt-") || lower.startsWith("chatgpt-") ||
                    lower.startsWith("o1") || lower.startsWith("o3") || lower.startsWith("o4")
                if (!isChat) return@mapNotNull null
            } else if (provider == "Gemini") {
                if (!lower.contains("gemini") && !lower.contains("gemma")) return@mapNotNull null
                val name = (obj["displayName"] as? JsonPrimitive)?.contentOrNull
                    ?.takeIf { it.isNotBlank() } ?: prettifyModelName(id)
                return@mapNotNull buildGeminiModelInfo(id, name, null, null)
            }

            val displayName = (obj["name"] as? JsonPrimitive)?.contentOrNull
                ?.takeIf { it.isNotBlank() && !it.startsWith("models/") }
                ?: prettifyModelName(id)
            val contextLen = (obj["context_length"] as? JsonPrimitive)?.intOrNull
                ?: (obj["max_context_length"] as? JsonPrimitive)?.intOrNull
            val isFast = lower.contains("mini") || lower.contains("nano") || lower.contains("flash") || lower.contains("lite")
            val isRec = lower == "gpt-4o-mini" || lower == "gpt-4.1-mini" || lower == "gpt-4o" ||
                lower.contains("gemini-2.5-flash") || lower.contains("deepseek-chat")
            AiModelInfo(
                id = id,
                displayName = displayName,
                provider = provider,
                contextTokens = contextLen,
                isRecommended = isRec,
                isFast = isFast,
                tag = when {
                    isRec -> "Khuyên dùng"
                    isFast -> "Nhanh"
                    else -> null
                },
            )
        }.distinctBy { it.id }

        return if (provider == "OpenAI") {
            parsed.sortedWith(
                compareByDescending<AiModelInfo> { it.isRecommended }
                    .thenByDescending { it.id.startsWith("gpt-5") || it.id.startsWith("gpt-4.1") }
                    .thenByDescending { it.id.startsWith("gpt-4o") }
                    .thenBy { it.id },
            )
        } else {
            parsed.sortedWith(
                compareByDescending<AiModelInfo> { it.isRecommended }
                    .thenBy { it.displayName.lowercase() },
            )
        }
    }

    internal fun extractPublicVendorPreview(
        openRouterModels: List<AiModelInfo>,
        vendorPrefixes: List<String>,
        targetProvider: String,
    ): List<AiModelInfo> {
        val raw = openRouterModels.mapNotNull { item ->
            val matchedPrefix = vendorPrefixes.firstOrNull { item.id.startsWith(it, ignoreCase = true) }
                ?: return@mapNotNull null
            val nativeId = item.id
                .substring(matchedPrefix.length)
                .substringBefore(":")
                .trim()
            if (nativeId.isBlank()) return@mapNotNull null
            val lower = nativeId.lowercase()
            if (NonChatModelTokens.any { lower.contains(it) }) return@mapNotNull null
            if (targetProvider == "Gemini") {
                if (!lower.contains("gemini") && !lower.contains("gemma")) return@mapNotNull null
                val cleanDisplay = item.displayName
                    .removePrefix("Google: ")
                    .removeSuffix(" (free)")
                    .trim()
                buildGeminiModelInfo(nativeId, cleanDisplay.ifBlank { prettifyModelName(nativeId) }, item.contextTokens, null)
            } else {
                val cleanDisplay = item.displayName
                    .substringAfter(": ")
                    .removeSuffix(" (free)")
                    .trim()
                item.copy(
                    id = nativeId,
                    displayName = cleanDisplay.ifBlank { prettifyModelName(nativeId) },
                    provider = targetProvider,
                    isFree = false,
                )
            }
        }.distinctBy { it.id }

        return if (targetProvider == "Gemini") rankGeminiModels(raw) else raw
    }

    private fun buildGeminiModelInfo(
        id: String,
        displayName: String,
        contextTokens: Int?,
        description: String?,
    ): AiModelInfo {
        val lower = id.lowercase()
        val isFlash = lower.contains("flash")
        val isLite = lower.contains("lite")
        val isPro = lower.contains("pro")
        val isGemma = lower.contains("gemma")
        val isPreviewOrExp = lower.contains("preview") || lower.contains("exp")
        // Google AI Studio provides generous free tier quotas for Gemini Flash / Flash-Lite / Gemma and Pro rate-limited tier
        val isFreeTier = isFlash || isGemma || lower.contains("gemini-2.5-pro") || lower.contains("gemini-2.0")
        val isRecommended = lower == "gemini-2.5-flash" ||
            lower == "gemini-2.5-flash-lite" ||
            lower == "gemini-2.5-pro" ||
            lower == "gemini-2.0-flash" ||
            (lower.startsWith("gemini-3") && isFlash)
        val tag = when {
            lower == "gemini-2.5-flash" -> "Khuyên dùng"
            isLite -> "Siêu nhanh"
            isFlash && !isPreviewOrExp -> "Nhanh"
            isPro -> "Pro"
            isGemma -> "Gemma"
            isPreviewOrExp -> "Preview"
            else -> null
        }
        return AiModelInfo(
            id = id,
            displayName = displayName,
            provider = "Gemini",
            contextTokens = contextTokens,
            isFree = isFreeTier,
            isRecommended = isRecommended,
            isFast = isFlash || isGemma,
            tag = tag,
            description = description,
        )
    }

    private fun rankGeminiModels(models: List<AiModelInfo>): List<AiModelInfo> = models.sortedWith(
        compareByDescending<AiModelInfo> { it.isRecommended }
            .thenByDescending { geminiTierScore(it.id) }
            .thenBy { it.id.contains("preview") || it.id.contains("exp") }
            .thenByDescending { it.id },
    )

    private fun geminiTierScore(id: String): Int {
        val l = id.lowercase()
        return when {
            l == "gemini-2.5-flash" -> 100
            l == "gemini-2.5-flash-lite" -> 95
            l.startsWith("gemini-3") -> 92
            l == "gemini-2.5-pro" -> 90
            l.startsWith("gemini-2.5-flash") -> 85
            l.startsWith("gemini-2.5-pro") -> 80
            l.startsWith("gemini-2.0-flash") -> 70
            l.startsWith("gemini-2.0") -> 60
            l.startsWith("gemini-1.5") -> 40
            l.startsWith("gemma-3") -> 30
            l.startsWith("gemma") -> 20
            else -> 10
        }
    }

    private suspend fun executeRequest(request: Request): String = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    val rawBody = runCatching { resp.body.string() }.getOrDefault("")
                    if (!resp.isSuccessful) {
                        val detail = extractApiError(rawBody, resp.code)
                        if (cont.isActive) cont.resumeWithException(HttpApiException(resp.code, detail))
                        return
                    }
                    if (cont.isActive) cont.resume(rawBody)
                }
            }
        })
    }

    internal fun extractApiError(rawBody: String, httpCode: Int): String {
        val parsedMsg = runCatching {
            val el = json.parseToJsonElement(rawBody)
            when (el) {
                is JsonObject -> {
                    val errObj = el["error"] as? JsonObject
                    (errObj?.get("message") as? JsonPrimitive)?.contentOrNull
                        ?: (el["message"] as? JsonPrimitive)?.contentOrNull
                }
                is JsonArray -> {
                    val first = el.firstOrNull() as? JsonObject
                    val errObj = first?.get("error") as? JsonObject
                    (errObj?.get("message") as? JsonPrimitive)?.contentOrNull
                }
                else -> null
            }
        }.getOrNull()?.trim()?.takeIf { it.isNotBlank() }

        return when (httpCode) {
            400 -> if (parsedMsg?.contains("API key", ignoreCase = true) == true) {
                "API key không hợp lệ (HTTP 400)"
            } else {
                parsedMsg?.take(120) ?: "Yêu cầu không hợp lệ (HTTP 400)"
            }
            401 -> "API key không hợp lệ hoặc đã hết hạn (HTTP 401)"
            403 -> "API key không có quyền hoặc khu vực bị hạn chế (HTTP 403)"
            404 -> "Không tìm thấy đường dẫn /models (HTTP 404)"
            429 -> "Quá giới hạn yêu cầu, thử lại sau (HTTP 429)"
            else -> parsedMsg?.take(120)?.let { "$it (HTTP $httpCode)" } ?: "HTTP $httpCode"
        }
    }

    private fun prettifyModelName(id: String): String = id
        .replace("-", " ")
        .split(" ")
        .joinToString(" ") { part ->
            when (part.lowercase()) {
                "gpt" -> "GPT"
                "ai" -> "AI"
                "it" -> "IT"
                "pro" -> "Pro"
                "lite" -> "Lite"
                else -> part.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
        }

    private fun cacheKey(provider: String, apiKey: String, customBaseUrl: String): String {
        val keyDigest = if (apiKey.isBlank()) "nokey" else sha256Short(apiKey)
        val urlPart = if (provider == "Custom") customBaseUrl.lowercase() else ""
        return "$provider|$keyDigest|$urlPart"
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun formatCompactCount(value: Long): String = when {
        value >= 1_000_000L -> String.format("%.1fM", value / 1_000_000.0)
        value >= 1_000L -> "${value / 1_000L}K"
        else -> value.toString()
    }

    private class HttpApiException(val code: Int, message: String) : IllegalStateException(message)
}

internal fun formatContextTokens(tokens: Int?): String? {
    if (tokens == null || tokens <= 0) return null
    return when {
        tokens >= 1_000_000 -> "${tokens / 1_000_000}M ctx"
        tokens >= 1_000 -> "${tokens / 1_000}K ctx"
        else -> "$tokens ctx"
    }
}
