package com.doczis.app.ai.memory

interface ChatHistoryManager {
    suspend fun saveSession(sessionId: String, turns: List<ConversationTurn>)
    suspend fun loadSession(sessionId: String): List<ConversationTurn>
    suspend fun deleteSession(sessionId: String)
    suspend fun listSessions(): List<String>
}
