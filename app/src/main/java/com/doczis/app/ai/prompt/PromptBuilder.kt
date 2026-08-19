package com.doczis.app.ai.prompt

interface PromptBuilder {
    fun buildQuestionPrompt(query: String, context: String, conversationHistory: List<Pair<String, String>>): String
    fun buildSummarizePrompt(documentText: String): String
    fun buildAnalyzePrompt(documentText: String): String
    fun buildSystemPrompt(): String
}
