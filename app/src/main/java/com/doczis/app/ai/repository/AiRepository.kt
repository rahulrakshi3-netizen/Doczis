package com.doczis.app.ai.repository

import com.doczis.app.ai.model.AiModelState
import com.doczis.app.ai.model.AiResult
import kotlinx.coroutines.flow.Flow

interface AiRepository {
    suspend fun initialize()
    suspend fun askQuestion(question: String, documentText: String? = null): Flow<AiResult>
    suspend fun summarizeDocument(documentText: String): Flow<AiResult>
    suspend fun analyzeDocument(documentText: String): Flow<AiResult>
    suspend fun clearConversation()
    suspend fun getModelState(): AiModelState
    fun isModelReady(): Boolean
}
