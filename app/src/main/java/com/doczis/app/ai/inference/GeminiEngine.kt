package com.doczis.app.ai.inference

import com.doczis.app.BuildConfig
import com.doczis.app.ai.model.AiImage
import com.doczis.app.ai.model.AiResult
import com.doczis.app.util.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GeminiEngine @Inject constructor(
    private val settingsManager: SettingsManager
) : LLMEngine {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .connectionPool(ConnectionPool(2, 5, TimeUnit.MINUTES))
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override suspend fun loadModel(modelPath: String) {
        // No-op: Gemini is a cloud API, no local model to load.
    }

    override suspend fun generate(
        prompt: String,
        maxTokens: Int,
        images: List<AiImage>,
        temperature: Float,
        modelOverride: String?
    ): Flow<AiResult> = channelFlow {
        val key = resolveApiKey()
        if (key.isBlank()) {
            send(AiResult.Error(NO_KEY_MESSAGE))
            send(AiResult.Done)
            return@channelFlow
        }

        val body = buildRequestBody(prompt, maxTokens, images, temperature)
        val chain = buildModelChain(modelOverride)

        withContext(Dispatchers.IO) {
            for ((index, model) in chain.withIndex()) {
                var shouldTryFallback = false
                try {
                    val url = "$BASE_URL/models/$model:generateContent?key=$key"
                    val request = Request.Builder()
                        .url(url)
                        .post(body.toRequestBody(jsonMediaType))
                        .build()

                    client.newCall(request).execute().use { response ->
                        val responseBody = response.body?.string().orEmpty()
                        when {
                            response.code == 429 && index < chain.lastIndex ->
                                shouldTryFallback = true
                            !response.isSuccessful ->
                                send(AiResult.Error(mapHttpError(response.code, responseBody)))
                            else ->
                                send(AiResult.TextResponse(extractTextFromJson(responseBody)))
                        }
                    }
                } catch (e: Exception) {
                    send(AiResult.Error("Request failed: ${e.message ?: "unknown error"}"))
                }
                if (!shouldTryFallback) break
            }
            send(AiResult.Done)
        }
    }

    override suspend fun generateStreaming(
        prompt: String,
        maxTokens: Int,
        images: List<AiImage>,
        temperature: Float,
        modelOverride: String?
    ): Flow<AiResult> = channelFlow {
        val key = resolveApiKey()
        if (key.isBlank()) {
            send(AiResult.Error(NO_KEY_MESSAGE))
            send(AiResult.Done)
            return@channelFlow
        }

        val context = currentCoroutineContext()
        val body = buildRequestBody(prompt, maxTokens, images, temperature)
        val chain = buildModelChain(modelOverride)

        withContext(Dispatchers.IO) {
            outer@ for ((index, model) in chain.withIndex()) {
                var shouldTryFallback = false
                try {
                    val url = "$BASE_URL/models/$model:streamGenerateContent?alt=sse&key=$key"
                    val request = Request.Builder()
                        .url(url)
                        .post(body.toRequestBody(jsonMediaType))
                        .build()

                    client.newCall(request).execute().use { response ->
                        if (response.code == 429 && index < chain.lastIndex) {
                            shouldTryFallback = true
                            return@use
                        }

                        if (!response.isSuccessful) {
                            val errorBody = response.body?.string().orEmpty()
                            send(AiResult.Error(mapHttpError(response.code, errorBody)))
                            return@use
                        }

                        if (index > 0) {
                            send(
                                AiResult.StreamingToken(
                                    "(Backup model active — primary daily free quota reached.)\n\n"
                                )
                            )
                        }

                        val source = response.body?.source() ?: return@use
                        var receivedLength = 0
                        var truncated = false
                        while (context.isActive) {
                            val line = source.readUtf8Line() ?: break
                            if (!line.startsWith("data:")) continue
                            val data = line.removePrefix("data:").trim()
                            if (data.isBlank() || data == "[DONE]") continue

                            if (readFinishReason(data) == "MAX_TOKENS") truncated = true

                            val chunkText = extractStreamText(data)
                            if (!chunkText.isNullOrEmpty()) {
                                receivedLength += chunkText.length
                                send(AiResult.StreamingToken(chunkText))
                            }
                        }
                        if (truncated && receivedLength > 0) {
                            send(
                                AiResult.StreamingToken(
                                    "\n\n(Response cut off by length limit — ask \"continue\" for the rest.)"
                                )
                            )
                        }
                    }
                } catch (e: GeminiApiException) {
                    if (context.isActive && !shouldTryFallback) {
                        send(AiResult.Error(e.message ?: "API error"))
                    }
                } catch (e: Exception) {
                    if (context.isActive && !shouldTryFallback) {
                        send(AiResult.Error("Request failed: ${e.message ?: "unknown error"}"))
                    }
                }
                if (!shouldTryFallback) break@outer
            }
            send(AiResult.Done)
        }
    }

    override suspend fun release() {
        // No-op: nothing to release on-device.
    }

    override fun isLoaded(): Boolean = resolveApiKey().isNotBlank()

    private fun resolveApiKey(): String {
        val userKey = settingsManager.geminiApiKey
        return userKey.takeIf { it.isNotBlank() } ?: BuildConfig.GEMINI_API_KEY
    }

    private fun buildModelChain(modelOverride: String?): List<String> {
        return if (modelOverride != null) {
            listOf(modelOverride) + MODEL_CHAIN.filter { it != modelOverride }
        } else {
            MODEL_CHAIN
        }
    }

    private fun buildRequestBody(
        prompt: String,
        maxTokens: Int,
        images: List<AiImage>,
        temperature: Float
    ): String {
        val parts = org.json.JSONArray().put(JSONObject().put("text", prompt))
        for (image in images) {
            parts.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", image.mimeType)
                        .put("data", image.base64)
                )
            )
        }
        return JSONObject()
            .put(
                "contents", org.json.JSONArray()
                    .put(JSONObject().put("parts", parts))
            )
            .put(
                "generationConfig", JSONObject()
                    .put("maxOutputTokens", maxTokens)
                    .put("temperature", temperature.toDouble())
                    .put("topP", 0.9)
                    .put("topK", 32)
            )
            .toString()
    }

    private fun extractTextFromJson(json: String): String {
        val obj = JSONObject(json)
        val candidates = obj.optJSONArray("candidates") ?: return ""
        if (candidates.length() == 0) return ""
        val content = candidates.getJSONObject(0).optJSONObject("content") ?: return ""
        val parts = content.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            sb.append(parts.getJSONObject(i).optString("text", ""))
        }
        return sb.toString()
    }

    private fun readFinishReason(json: String): String? = runCatching {
        val candidates = JSONObject(json).optJSONArray("candidates") ?: return null
        if (candidates.length() == 0) return null
        candidates.getJSONObject(0).optString("finishReason", "").ifEmpty { null }
    }.getOrNull()

    private fun extractStreamText(json: String): String? {
        val obj = JSONObject(json)
        if (obj.has("error")) {
            val message = obj.optJSONObject("error")?.optString("message", "API error")
            throw GeminiApiException(message ?: "API error")
        }
        val candidates = obj.optJSONArray("candidates") ?: return null
        if (candidates.length() == 0) return null
        val content = candidates.getJSONObject(0).optJSONObject("content") ?: return null
        val parts = content.optJSONArray("parts") ?: return null
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            sb.append(parts.getJSONObject(i).optString("text", ""))
        }
        return sb.toString()
    }

    private fun mapHttpError(code: Int, body: String): String {
        val message = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message", "")
        }.getOrNull()?.takeIf { it.isNotBlank() }

        return when (code) {
            400 -> "Invalid request. ${message.orEmpty()}".trim()
            401, 403 -> "Invalid Gemini API key. Check your key in Settings."
            404 -> "AI model not found. Please update the app."
            429 -> "Daily free quota used up (resets at midnight Pacific Time). " +
                "Try the Lite model, wait for reset, or upgrade your plan at aistudio.google.com."
            else -> message ?: "Request failed (HTTP $code). Check your connection."
        }
    }

    private class GeminiApiException(message: String) : Exception(message)

    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        private const val MODEL = "gemini-3.6-flash"
        private const val FALLBACK_MODEL = "gemini-3.1-flash-lite"
        private const val LAST_RESORT_MODEL = "gemini-3.5-flash-lite"
        private val MODEL_CHAIN = listOf(MODEL, FALLBACK_MODEL, LAST_RESORT_MODEL)
        private const val NO_KEY_MESSAGE =
            "No Gemini API key configured. Add one in Settings."
    }
}
