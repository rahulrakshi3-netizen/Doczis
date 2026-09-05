package com.doczis.app.ui.aiassistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.doczis.app.ai.model.AiImage
import com.doczis.app.ai.model.AiResult
import com.doczis.app.ai.repository.AiRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AiAssistantViewModel @Inject constructor(
    private val aiRepository: AiRepository
) : ViewModel() {

    init {
        viewModelScope.launch {
            try {
                aiRepository.initialize()
            } catch (_: Exception) { }
        }
    }

    fun isAiReady(): Boolean = aiRepository.isModelReady()

    suspend fun clearConversation() {
        runCatching { aiRepository.clearConversation() }
    }

    suspend fun askQuestion(
        question: String,
        documentText: String,
        images: List<AiImage> = emptyList(),
        temperature: Float = 0.7f,
        modelOverride: String? = null
    ): Flow<AiResult> {
        return if (aiRepository.isModelReady()) {
            aiRepository.askQuestion(question, documentText, images, temperature, modelOverride)
        } else {
            emptyFlow()
        }
    }

    suspend fun summarize(
        documentText: String,
        images: List<AiImage> = emptyList(),
        temperature: Float = 0.7f,
        modelOverride: String? = null
    ): Flow<AiResult> {
        return if (aiRepository.isModelReady()) {
            aiRepository.summarizeDocument(documentText, images, temperature, modelOverride)
        } else {
            emptyFlow()
        }
    }

    suspend fun analyze(
        documentText: String,
        images: List<AiImage> = emptyList(),
        temperature: Float = 0.7f,
        modelOverride: String? = null
    ): Flow<AiResult> {
        return if (aiRepository.isModelReady()) {
            aiRepository.analyzeDocument(documentText, images, temperature, modelOverride)
        } else {
            emptyFlow()
        }
    }
}
