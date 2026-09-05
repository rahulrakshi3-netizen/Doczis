package com.doczis.app.ai.repository

import com.doczis.app.ai.inference.LLMEngine
import com.doczis.app.ai.memory.ConversationMemory
import com.doczis.app.ai.memory.ConversationTurn
import com.doczis.app.ai.model.AiImage
import com.doczis.app.ai.model.AiModelState
import com.doczis.app.ai.model.AiResult
import com.doczis.app.ai.prompt.PromptBuilder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AiRepositoryImpl @Inject constructor(
    private val llmEngine: LLMEngine,
    private val promptBuilder: PromptBuilder,
    private val conversationMemory: ConversationMemory
) : AiRepository {

    private var modelState: AiModelState = AiModelState.Idle

    override suspend fun initialize() {
        modelState = if (llmEngine.isLoaded()) {
            AiModelState.Ready
        } else {
            AiModelState.Error("No Gemini API key configured. Add one in Settings.")
        }
    }

    override suspend fun askQuestion(
        question: String,
        documentText: String?,
        images: List<AiImage>,
        temperature: Float,
        modelOverride: String?
    ): Flow<AiResult> = channelFlow {
        if (modelState !is AiModelState.Ready) {
            send(AiResult.Error("AI not ready. Add your Gemini API key in Settings."))
            return@channelFlow
        }

        try {
            val context = documentText?.take(MAX_DOCUMENT_CHARS) ?: ""
            val history = conversationMemory.getRecentContext()
            val prompt = promptBuilder.buildQuestionPrompt(
                question, context, history, images.isNotEmpty()
            )

            val fullResponse = StringBuilder()
            llmEngine.generateStreaming(
                prompt,
                images = images,
                temperature = temperature,
                modelOverride = modelOverride
            ).collect { result ->
                when (result) {
                    is AiResult.StreamingToken -> fullResponse.append(result.token)
                    is AiResult.TextResponse -> fullResponse.append(result.text)
                    else -> {}
                }
                send(result)
            }

            if (fullResponse.isNotBlank()) {
                conversationMemory.addTurn(
                    ConversationTurn(
                        id = "",
                        query = question,
                        response = fullResponse.toString()
                    )
                )
            }
        } catch (e: Exception) {
            send(AiResult.Error("Question failed: ${e.message}"))
        }
    }

    override suspend fun summarizeDocument(
        documentText: String,
        images: List<AiImage>,
        temperature: Float,
        modelOverride: String?
    ): Flow<AiResult> = channelFlow {
        if (modelState !is AiModelState.Ready) {
            send(AiResult.Error("AI not ready. Add your Gemini API key in Settings."))
            return@channelFlow
        }

        try {
            val prompt = promptBuilder.buildSummarizePrompt(
                documentText.take(MAX_DOCUMENT_CHARS), images.isNotEmpty()
            )
            llmEngine.generateStreaming(
                prompt,
                images = images,
                temperature = temperature,
                modelOverride = modelOverride
            ).collect { result ->
                send(result)
            }
        } catch (e: Exception) {
            send(AiResult.Error("Summarization failed: ${e.message}"))
        }
    }

    override suspend fun analyzeDocument(
        documentText: String,
        images: List<AiImage>,
        temperature: Float,
        modelOverride: String?
    ): Flow<AiResult> = channelFlow {
        if (modelState !is AiModelState.Ready) {
            send(AiResult.Error("AI not ready. Add your Gemini API key in Settings."))
            return@channelFlow
        }

        try {
            val prompt = promptBuilder.buildAnalyzePrompt(
                documentText.take(MAX_DOCUMENT_CHARS), images.isNotEmpty()
            )
            llmEngine.generateStreaming(
                prompt,
                images = images,
                temperature = temperature,
                modelOverride = modelOverride
            ).collect { result ->
                send(result)
            }
        } catch (e: Exception) {
            send(AiResult.Error("Analysis failed: ${e.message}"))
        }
    }

    override suspend fun clearConversation() {
        conversationMemory.clear()
    }

    override suspend fun getModelState(): AiModelState = modelState

    override fun isModelReady(): Boolean = modelState is AiModelState.Ready

    private companion object {
        const val MAX_DOCUMENT_CHARS = 15_000
    }
}
