package com.doczis.app.ai.prompt

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PromptBuilderImpl @Inject constructor() : PromptBuilder {

    override fun buildSystemPrompt(): String {
        return "You are Doczis AI, a helpful document assistant. You answer questions about documents, summarize content, and help users understand their PDFs and documents. Be concise and accurate. If you don't know something, say so."
    }

    override fun buildQuestionPrompt(query: String, context: String, conversationHistory: List<Pair<String, String>>): String {
        val sb = StringBuilder()
        sb.append("System: ${buildSystemPrompt()}\n\n")

        for ((userMsg, assistantMsg) in conversationHistory.takeLast(6)) {
            sb.append("User: $userMsg\n")
            sb.append("Assistant: $assistantMsg\n\n")
        }

        if (context.isNotBlank()) {
            sb.append("Relevant document context:\n$context\n\n")
        }

        sb.append("User: $query\n")
        sb.append("Assistant:")
        return sb.toString()
    }

    override fun buildSummarizePrompt(documentText: String): String {
        return """
            System: ${buildSystemPrompt()}

            User: Please summarize the following document concisely, highlighting the main points:

            $documentText
            Assistant:
        """.trimIndent()
    }

    override fun buildAnalyzePrompt(documentText: String): String {
        return """
            System: ${buildSystemPrompt()}

            User: Please analyze the following document. Identify the key topics, entities, and main arguments:

            $documentText
            Assistant:
        """.trimIndent()
    }
}
