package com.doczis.app.ai.memory

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ChatHistoryManagerImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : ChatHistoryManager {

    private val historyDir: File by lazy {
        File(context.filesDir, "chat_history").also { it.mkdirs() }
    }

    override suspend fun saveSession(sessionId: String, turns: List<ConversationTurn>) {
        withContext(Dispatchers.IO) {
            val json = JSONArray()
            for (turn in turns) {
                json.put(JSONObject().apply {
                    put("id", turn.id)
                    put("query", turn.query)
                    put("response", turn.response)
                    put("timestamp", turn.timestamp)
                })
            }
            File(historyDir, "$sessionId.json").writeText(json.toString(2))
        }
    }

    override suspend fun loadSession(sessionId: String): List<ConversationTurn> {
        return withContext(Dispatchers.IO) {
            val file = File(historyDir, "$sessionId.json")
            if (!file.exists()) return@withContext emptyList()

            val json = JSONArray(file.readText())
            (0 until json.length()).map { i ->
                val obj = json.getJSONObject(i)
                ConversationTurn(
                    id = obj.getString("id"),
                    query = obj.getString("query"),
                    response = obj.getString("response"),
                    timestamp = obj.getLong("timestamp")
                )
            }
        }
    }

    override suspend fun deleteSession(sessionId: String) {
        withContext(Dispatchers.IO) {
            File(historyDir, "$sessionId.json").delete()
        }
    }

    override suspend fun listSessions(): List<String> {
        return withContext(Dispatchers.IO) {
            historyDir.listFiles()
                ?.filter { it.extension == "json" }
                ?.map { it.nameWithoutExtension }
                ?: emptyList()
        }
    }
}
