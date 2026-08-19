package com.doczis.app.ai.memory

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ConversationMemoryImpl @Inject constructor() : ConversationMemory {

    private val turns = mutableListOf<ConversationTurn>()
    private val mutex = Mutex()

    override suspend fun addTurn(turn: ConversationTurn) {
        mutex.withLock {
            turns.add(turn.copy(id = turn.id.ifEmpty { UUID.randomUUID().toString() }))
            if (turns.size > 100) {
                turns.removeAt(0)
            }
        }
    }

    override suspend fun getHistory(limit: Int): List<ConversationTurn> {
        return mutex.withLock {
            turns.takeLast(limit)
        }
    }

    override suspend fun clear() {
        mutex.withLock {
            turns.clear()
        }
    }

    override suspend fun size(): Int = mutex.withLock { turns.size }

    override suspend fun getRecentContext(maxTurns: Int): List<Pair<String, String>> {
        return mutex.withLock {
            turns.takeLast(maxTurns).map { it.query to it.response }
        }
    }
}
