package com.doczis.app.ai.inference

import com.doczis.app.ai.model.AiResult
import kotlinx.coroutines.flow.Flow

interface LLMEngine {
    suspend fun loadModel(modelPath: String)
    suspend fun generate(prompt: String, maxTokens: Int = 512): Flow<AiResult>
    suspend fun generateStreaming(prompt: String, maxTokens: Int = 512): Flow<AiResult>
    suspend fun release()
    fun isLoaded(): Boolean
}
