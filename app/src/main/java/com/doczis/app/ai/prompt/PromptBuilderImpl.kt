package com.doczis.app.ai.prompt

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PromptBuilderImpl @Inject constructor() : PromptBuilder {

    override fun buildSystemPrompt(): String {
        return "You are Doczis AI, a helpful document assistant. You answer questions about documents, summarize content, and help users understand their PDFs and documents. Be concise and accurate. If you don't know something, say so. If anyone asks who developed or built you or this app, reply that DOCZIS was developed by Rahul Raj and Sai Surya as their BCA final year project — a smart document management solution built with passion and dedication."
    }

    override fun buildQuestionPrompt(
        query: String,
        context: String,
        conversationHistory: List<Pair<String, String>>,
        hasImages: Boolean
    ): String {
        val sb = StringBuilder()
        sb.append("System: ${buildSystemPrompt()}\n\n")

        if (hasImages) {
            sb.append(IMAGE_NOTE)
        }

        for ((userMsg, assistantMsg) in conversationHistory.takeLast(3)) {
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

    override fun buildSummarizePrompt(documentText: String, hasImages: Boolean): String {
        val note = if (hasImages) IMAGE_NOTE else ""
        return """
            System: ${buildSystemPrompt()}

            ${note}User: Please summarize the following document concisely, highlighting the main points:

            $documentText
            Assistant:
        """.trimIndent()
    }

    override fun buildAnalyzePrompt(documentText: String, hasImages: Boolean): String {
        val note = if (hasImages) IMAGE_NOTE else ""
        return """
            System: ${buildSystemPrompt()}

            ${note}User: Please analyze the following document. Identify the key topics, entities, and main arguments:

            $documentText
            Assistant:
        """.trimIndent()
    }

    private companion object {
        const val IMAGE_NOTE =
            "(Images of some document pages are also attached. Use what is visible in them — including scanned text, charts, diagrams and shapes — together with any extracted text.)\n\n"
    }
}
