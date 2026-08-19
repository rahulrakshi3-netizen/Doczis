package com.doczis.app.ui.aiassistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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

    suspend fun askQuestion(question: String, documentText: String): Flow<AiResult> {
        return if (aiRepository.isModelReady()) {
            aiRepository.askQuestion(question, documentText)
        } else {
            emptyFlow()
        }
    }

    suspend fun summarize(documentText: String): Flow<AiResult> {
        return if (aiRepository.isModelReady()) {
            aiRepository.summarizeDocument(documentText)
        } else {
            emptyFlow()
        }
    }

    suspend fun analyze(documentText: String): Flow<AiResult> {
        return if (aiRepository.isModelReady()) {
            aiRepository.analyzeDocument(documentText)
        } else {
            emptyFlow()
        }
    }
}
