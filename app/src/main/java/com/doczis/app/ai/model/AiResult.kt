package com.doczis.app.ai.model

sealed class AiResult {
    data class TextResponse(val text: String) : AiResult()
    data class StreamingToken(val token: String) : AiResult()
    data class Error(val message: String) : AiResult()
    data object Done : AiResult()
}
