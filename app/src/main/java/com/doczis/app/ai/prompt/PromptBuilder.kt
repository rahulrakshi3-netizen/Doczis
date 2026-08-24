package com.doczis.app.ai.prompt

interface PromptBuilder {
    fun buildQuestionPrompt(
        query: String,
        context: String,
        conversationHistory: List<Pair<String, String>>,
        hasImages: Boolean = false
    ): String

    fun buildSummarizePrompt(documentText: String, hasImages: Boolean = false): String
    fun buildAnalyzePrompt(documentText: String, hasImages: Boolean = false): String
    fun buildSystemPrompt(): String
}
