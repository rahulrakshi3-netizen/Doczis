package com.doczis.app.ai.memory

data class ConversationTurn(
    val id: String,
    val query: String,
    val response: String,
    val timestamp: Long = System.currentTimeMillis()
)

interface ConversationMemory {
    suspend fun addTurn(turn: ConversationTurn)
    suspend fun getHistory(limit: Int = 10): List<ConversationTurn>
    suspend fun clear()
    suspend fun size(): Int
    suspend fun getRecentContext(maxTurns: Int = 5): List<Pair<String, String>>
}
