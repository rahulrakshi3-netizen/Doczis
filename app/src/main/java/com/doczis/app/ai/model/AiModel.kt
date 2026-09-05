package com.doczis.app.ai.model

data class AiModel(
    val id: String,
    val name: String,
    val provider: String,
    val providerIcon: String,
    val description: String,
    val contextWindow: String,
    val costPer1M: String,
    val capabilities: List<String>,
    val supportsReasoning: Boolean = true,
    val isDefault: Boolean = false
) {
    companion object {
        val AVAILABLE_MODELS = listOf(
            AiModel(
                id = "gemini-3.6-flash",
                name = "Gemini 3.6 Flash",
                provider = "Google",
                providerIcon = "G",
                description = "Fastest model, great for quick responses and everyday tasks",
                contextWindow = "1M tokens",
                costPer1M = "Free tier",
                capabilities = listOf("Streaming", "Vision", "Code", "Fast"),
                supportsReasoning = true,
                isDefault = true
            ),
            AiModel(
                id = "gemini-3.1-flash-lite",
                name = "Gemini 3.1 Flash Lite",
                provider = "Google",
                providerIcon = "G",
                description = "Lightweight fallback, efficient for simple queries",
                contextWindow = "32K tokens",
                costPer1M = "Free tier",
                capabilities = listOf("Streaming", "Fast", "Lightweight"),
                supportsReasoning = false,
                isDefault = false
            ),
            AiModel(
                id = "gemini-3.5-flash-lite",
                name = "Gemini 3.5 Flash Lite",
                provider = "Google",
                providerIcon = "G",
                description = "Last-resort fallback when primary models are unavailable",
                contextWindow = "32K tokens",
                costPer1M = "Free tier",
                capabilities = listOf("Streaming", "Fallback"),
                supportsReasoning = false,
                isDefault = false
            )
        )
    }
}
