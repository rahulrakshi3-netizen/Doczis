package com.doczis.app.ai.inference

import com.doczis.app.BuildConfig
import com.doczis.app.ai.model.AiResult
import com.doczis.app.util.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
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
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override suspend fun loadModel(modelPath: String) {
        // No-op: Gemini is a cloud API, no local model to load.
    }

    override suspend fun generate(prompt: String, maxTokens: Int): Flow<AiResult> = channelFlow {
        val key = resolveApiKey()
        if (key.isBlank()) {
            send(AiResult.Error("No Gemini API key configured. Add one in Settings."))
            send(AiResult.Done)
            return@channelFlow
        }

        withContext(Dispatchers.IO) {
            try {
                val url = "$BASE_URL/models/$MODEL:generateContent?key=$key"
                val body = buildRequestBody(prompt, maxTokens)
                val request = Request.Builder()
                    .url(url)
                    .post(body.toRequestBody(jsonMediaType))
                    .build()

                client.newCall(request).execute().use { response ->
                    val responseBody = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        send(AiResult.Error(mapHttpError(response.code, responseBody)))
                    } else {
                        val text = extractTextFromJson(responseBody)
                        send(AiResult.TextResponse(text))
                    }
                }
            } catch (e: Exception) {
                send(AiResult.Error("Request failed: ${e.message ?: "unknown error"}"))
            } finally {
                send(AiResult.Done)
            }
        }
    }

    override suspend fun generateStreaming(prompt: String, maxTokens: Int): Flow<AiResult> = channelFlow {
        val key = resolveApiKey()
        if (key.isBlank()) {
            send(AiResult.Error("No Gemini API key configured. Add one in Settings."))
            send(AiResult.Done)
            return@channelFlow
        }

        val context = currentCoroutineContext()
        withContext(Dispatchers.IO) {
            try {
                val url = "$BASE_URL/models/$MODEL:streamGenerateContent?alt=sse&key=$key"
                val body = buildRequestBody(prompt, maxTokens)
                val request = Request.Builder()
                    .url(url)
                    .post(body.toRequestBody(jsonMediaType))
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        val errorBody = response.body?.string().orEmpty()
                        send(AiResult.Error(mapHttpError(response.code, errorBody)))
                        return@use
                    }

                    val source = response.body?.source() ?: return@use
                    var accumulated = ""
                    while (context.isActive) {
                        val line = source.readUtf8Line() ?: break
                        if (!line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trim()
                        if (data.isBlank() || data == "[DONE]") continue

                        val fullText = extractStreamText(data)
                        if (fullText != null) {
                            val delta = if (fullText.length > accumulated.length) {
                                fullText.substring(accumulated.length)
                            } else ""
                            accumulated = fullText
                            if (delta.isNotEmpty()) {
                                send(AiResult.StreamingToken(delta))
                            }
                        }
                    }
                }
            } catch (e: GeminiApiException) {
                if (context.isActive) {
                    send(AiResult.Error(e.message ?: "API error"))
                }
            } catch (e: Exception) {
                if (context.isActive) {
                    send(AiResult.Error("Request failed: ${e.message ?: "unknown error"}"))
                }
            } finally {
                send(AiResult.Done)
            }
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

    private fun buildRequestBody(prompt: String, maxTokens: Int): String {
        return JSONObject()
            .put(
                "contents", org.json.JSONArray()
                    .put(
                        JSONObject().put(
                            "parts", org.json.JSONArray()
                                .put(JSONObject().put("text", prompt))
                        )
                    )
            )
            .put(
                "generationConfig", JSONObject()
                    .put("maxOutputTokens", maxTokens)
                    .put("temperature", 0.7)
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
            429 -> "Rate limit reached. Try again shortly."
            else -> message ?: "Request failed (HTTP $code). Check your connection."
        }
    }

    private class GeminiApiException(message: String) : Exception(message)

    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        private const val MODEL = "gemini-2.5-flash"
    }
}
