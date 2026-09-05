package com.doczis.app.ai.repository

import com.doczis.app.ai.model.AiImage
import com.doczis.app.ai.model.AiModelState
import com.doczis.app.ai.model.AiResult
import kotlinx.coroutines.flow.Flow

interface AiRepository {
    suspend fun initialize()
    suspend fun askQuestion(
        question: String,
        documentText: String? = null,
        images: List<AiImage> = emptyList(),
        temperature: Float = 0.7f,
        modelOverride: String? = null
    ): Flow<AiResult>

    suspend fun summarizeDocument(
        documentText: String,
        images: List<AiImage> = emptyList(),
        temperature: Float = 0.7f,
        modelOverride: String? = null
    ): Flow<AiResult>

    suspend fun analyzeDocument(
        documentText: String,
        images: List<AiImage> = emptyList(),
        temperature: Float = 0.7f,
        modelOverride: String? = null
    ): Flow<AiResult>

    suspend fun clearConversation()
    suspend fun getModelState(): AiModelState
    fun isModelReady(): Boolean
}
