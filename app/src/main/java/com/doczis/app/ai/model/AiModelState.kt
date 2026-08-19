package com.doczis.app.ai.model

sealed class AiModelState {
    data object Idle : AiModelState()
    data object Downloading : AiModelState()
    data class DownloadProgress(val bytesDownloaded: Long, val totalBytes: Long) : AiModelState()
    data object Loading : AiModelState()
    data object Ready : AiModelState()
    data class Error(val message: String) : AiModelState()
}
