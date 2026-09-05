package com.doczis.app.ai.inference

import com.doczis.app.ai.model.AiImage
import com.doczis.app.ai.model.AiResult
import kotlinx.coroutines.flow.Flow

interface LLMEngine {
    suspend fun loadModel(modelPath: String)
    suspend fun generate(
        prompt: String,
        maxTokens: Int = 8192,
        images: List<AiImage> = emptyList(),
        temperature: Float = 0.7f,
        modelOverride: String? = null
    ): Flow<AiResult>

    suspend fun generateStreaming(
        prompt: String,
        maxTokens: Int = 8192,
        images: List<AiImage> = emptyList(),
        temperature: Float = 0.7f,
        modelOverride: String? = null
    ): Flow<AiResult>

    suspend fun release()
    fun isLoaded(): Boolean
}
