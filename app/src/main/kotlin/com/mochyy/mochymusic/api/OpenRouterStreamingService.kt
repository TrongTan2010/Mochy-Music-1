// OpenRouterStreamingService.kt

package com.mochyy.mochymusic.api

import com.mochyy.mochymusic.utils.followAppProxy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.job
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.*
import timber.log.Timber

object OpenRouterStreamingService {
    private val client by lazy {
        OkHttpClient.Builder()
            .dispatcher(com.mochyy.mochymusic.utils.AppProxy.dispatcher)
            .connectionPool(com.mochyy.mochymusic.utils.AppProxy.connectionPool)
            .followAppProxy()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val json = Json { ignoreUnknownKeys = true }

    fun streamTranslation(
        text: String,
        targetLanguage: String,
        apiKey: String,
        baseUrl: String,
        model: String,
        mode: String,
        extraInstructions: String = "",
    ): Flow<StreamChunk> = flow {
        if (text.isBlank()) {
            emit(StreamChunk.Error("Input text is empty"))
            return@flow
        }

        val resolvedUrl = baseUrl.trim().ifBlank { "https://openrouter.ai/api/v1/chat/completions" }.toHttpUrlOrNull()
        if (resolvedUrl == null || !TranslationProviders.allowsUrl(resolvedUrl)) {
            emit(StreamChunk.Error("The API address must use HTTPS (plain http only works for your own computer or home network)"))
            return@flow
        }

        val lines = text.lines()
        val lineCount = lines.size

        Timber.d("Starting streaming translation for $lineCount lines")

        try {
            val systemPrompt = """You are a precise lyrics translation assistant. Your output must ALWAYS be a valid JSON array of strings.

CRITICAL RULES:
1. Output ONLY a JSON array: ["line1", "line2", "line3"]
2. NO explanations, NO questions, NO additional text
3. Each input line maps to exactly one output line
4. Preserve empty lines as empty strings ""
5. Return EXACTLY $lineCount items in the array
6. If uncertain, provide best approximation but maintain line count"""

            val userPrompt = when (mode) {
                "Romanized" -> """Romanize/transliterate the following $lineCount lines into simple Latin script using ONLY basic English letters (a-z, A-Z).

CRITICAL REQUIREMENTS:
- Use ONLY simple ASCII characters (a-z, A-Z, 0-9, basic punctuation)
- NO special characters like ā, ī, ū, ñ, ç, etc.
- NO diacritics or accent marks
- If text is already in Latin script, return it UNCHANGED
- For non-Latin scripts (Hindi, Chinese, Japanese, Korean, Cyrillic, etc.), provide simple romanization
- DO NOT translate meaning, only convert script to simple English letters
- Keep all punctuation and formatting
- Preserve line-by-line structure exactly

Input ($lineCount lines):
$text

Output MUST be a JSON array with EXACTLY $lineCount strings using ONLY simple ASCII characters."""

                "Transcribed" -> """Transcribe/transliterate the following $lineCount lines phonetically into $targetLanguage script.

CRITICAL REQUIREMENTS:
- Convert the SOUND/PRONUNCIATION of the original text into $targetLanguage script
- DO NOT translate the meaning - only represent how the original words SOUND
- Use the native script of $targetLanguage
- Preserve the original pronunciation as closely as possible
- Keep punctuation and formatting

Input ($lineCount lines):
$text

Output MUST be a JSON array with EXACTLY $lineCount strings."""

                else -> """Translate the following $lineCount lines to $targetLanguage.

IMPORTANT:
- Provide natural, accurate translation
- Maintain poetic flow and meaning
- Keep punctuation appropriate for target language
- Preserve line-by-line structure exactly

Input ($lineCount lines):
$text

Output MUST be a JSON array with EXACTLY $lineCount strings."""
            }

            val messages = JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt)
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", if (extraInstructions.isBlank()) userPrompt else "$userPrompt\n\nExtra wishes from the listener (follow them, but keep the JSON array and line count rules):\n${extraInstructions.trim()}")
                })
            }

            val jsonBody = JSONObject().apply {
                if (model.isNotBlank()) {
                    put("model", model)
                }
                put("messages", messages)
                put("stream", true)
                put("temperature", 0.3)
                put("max_tokens", (lineCount * 120).coerceIn(2048, 8192))
            }

            val request = Request.Builder()
                .url(resolvedUrl)
                .apply {
                    if (apiKey.isNotBlank()) {
                        addHeader("Authorization", "Bearer ${apiKey.trim()}")
                    }
                    if (resolvedUrl.host.endsWith("openrouter.ai", ignoreCase = true)) {
                        addHeader("HTTP-Referer", "https://github.com/realidkroo/Mochy-Music")
                        addHeader("X-Title", "mochy")
                    }
                }
                .addHeader("Content-Type", "application/json")
                .post(jsonBody.toString().toRequestBody(JSON))
                .build()

            val call = client.newCall(request)
            val cancelHook = currentCoroutineContext().job.invokeOnCompletion {
                if (it != null) call.cancel()
            }
            try {
                call.execute().use { response ->
                    Timber.d("Got streaming response: ${response.code}")

                    if (!response.isSuccessful) {
                        val rawErr = runCatching { response.body.string() }.getOrDefault("")
                        val errorMsg = extractHttpErrorMessage(rawErr, response.code, response.message)
                        emit(StreamChunk.Error("Translation failed: $errorMsg"))
                        return@flow
                    }

                    val bodyStream = response.body.byteStream()

                    val reader = BufferedReader(InputStreamReader(bodyStream, Charsets.UTF_8))
                    var line: String?
                    val contentBuilder = StringBuilder()
                    var chunkCount = 0

                    while (reader.readLine().also { line = it } != null) {
                        currentCoroutineContext().ensureActive()
                        val currentLine = line ?: continue
                        if (!currentLine.startsWith("data:")) continue

                        val data = currentLine.removePrefix("data:").trim()
                        if (data == "[DONE]") {
                            Timber.d("Streaming complete, received $chunkCount chunks")

                            val fullContent = contentBuilder.toString()
                            Timber.d("Full content length: ${fullContent.length}")
                            val result = parseTranslationContent(fullContent, lineCount)
                            result.onSuccess { translatedLines ->
                                Timber.d("Successfully parsed ${translatedLines.size} lines")
                                emit(StreamChunk.Complete(translatedLines))
                            }.onFailure { error ->
                                Timber.e(error, "Failed to parse translation")
                                emit(StreamChunk.Error(error.message ?: "Parsing failed"))
                            }
                            return@flow
                        }

                        var streamError: String? = null
                        var parsedChunk: String? = null
                        try {
                            val jsonObject = json.parseToJsonElement(data) as? JsonObject
                            val errObj = jsonObject?.get("error") as? JsonObject
                            if (errObj != null) {
                                streamError = (errObj["message"] as? JsonPrimitive)?.contentOrNull
                                    ?.takeIf { it.isNotBlank() }
                                    ?: "Provider stream error"
                            } else {
                                val choices = jsonObject?.get("choices") as? JsonArray
                                val firstChoice = choices?.firstOrNull() as? JsonObject
                                val delta = firstChoice?.get("delta") as? JsonObject
                                parsedChunk = (delta?.get("content") as? JsonPrimitive)?.contentOrNull
                            }
                        } catch (e: Exception) {
                            Timber.v("Ignored malformed chunk: ${e.message}")
                        }

                        if (streamError != null) {
                            emit(StreamChunk.Error("Translation failed: $streamError"))
                            return@flow
                        }
                        if (!parsedChunk.isNullOrEmpty()) {
                            contentBuilder.append(parsedChunk)
                            chunkCount++
                            emit(StreamChunk.Content(parsedChunk))
                        }
                    }

                    if (contentBuilder.isNotEmpty()) {
                        Timber.w("Stream ended without [DONE] marker, attempting to parse content")
                        val fullContent = contentBuilder.toString()
                        val result = parseTranslationContent(fullContent, lineCount)
                        result.onSuccess { translatedLines ->
                            emit(StreamChunk.Complete(translatedLines))
                        }.onFailure { error ->
                            emit(StreamChunk.Error(error.message ?: "Parsing failed"))
                        }
                    } else {
                        emit(StreamChunk.Error("Empty response from AI provider"))
                    }
                }
            } finally {
                cancelHook.dispose()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Timber.e(e, "Streaming error")
            emit(StreamChunk.Error(e.message ?: "Unknown error"))
        }
    }.flowOn(Dispatchers.IO)

    private fun extractHttpErrorMessage(rawBody: String, code: Int, fallbackMsg: String): String {
        val defaultMsg = if (fallbackMsg.isNotBlank()) "HTTP $code: $fallbackMsg" else "HTTP $code"
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return defaultMsg
        return runCatching {
            val obj = when {
                trimmed.startsWith("{") -> JSONObject(trimmed)
                trimmed.startsWith("[") -> JSONArray(trimmed).optJSONObject(0)
                else -> null
            }
            obj?.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: obj?.optString("message")?.takeIf { it.isNotBlank() }
                ?: defaultMsg
        }.getOrDefault(defaultMsg)
    }

    private fun parseTranslationContent(content: String, expectedLineCount: Int): Result<List<String>> {
        var translatedLines: List<String>? = null

        try {
            val jsonArray = JSONArray(content.trim())
            translatedLines = (0 until jsonArray.length()).map { jsonArray.optString(it) }
        } catch (_: Exception) {

            val cleanedContent = content.replace("```json", "").replace("```", "").trim()

            try {
                val jsonArray = JSONArray(cleanedContent)
                translatedLines = (0 until jsonArray.length()).map { jsonArray.optString(it) }
            } catch (_: Exception) {

                val startIdx = cleanedContent.indexOf('[')
                val endIdx = cleanedContent.lastIndexOf(']')

                if (startIdx != -1 && endIdx != -1 && endIdx > startIdx) {
                    val jsonString = cleanedContent.substring(startIdx, endIdx + 1)
                    try {
                        val jsonArray = JSONArray(jsonString)
                        translatedLines = (0 until jsonArray.length()).map { jsonArray.optString(it) }
                    } catch (_: Exception) {
                        translatedLines = jsonString
                            .removePrefix("[")
                            .removeSuffix("]")
                            .lines()
                            .map { it.trim().removeSuffix(",").trim().removeSurrounding("\"").removeSurrounding("'") }
                            .filter { it.isNotEmpty() }
                    }
                }
            }
        }

        if (translatedLines == null) {
            return Result.failure(Exception("Failed to parse translation"))
        }

        return when {
            translatedLines.size == expectedLineCount -> Result.success(translatedLines)
            translatedLines.size > expectedLineCount -> Result.success(translatedLines.take(expectedLineCount))
            else -> {
                val paddedLines = translatedLines.toMutableList()
                while (paddedLines.size < expectedLineCount) {
                    paddedLines.add("")
                }
                Result.success(paddedLines)
            }
        }
    }

    sealed class StreamChunk {
        data class Content(val text: String) : StreamChunk()
        data class Complete(val translatedLines: List<String>) : StreamChunk()
        data class Error(val message: String) : StreamChunk()
    }
}
