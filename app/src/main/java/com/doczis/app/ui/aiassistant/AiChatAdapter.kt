package com.doczis.app.ui.aiassistant

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.doczis.app.databinding.ItemAiMessageBinding

class AiChatAdapter : RecyclerView.Adapter<AiChatAdapter.MessageViewHolder>() {

    sealed class ChatMessage {
        data class UserMessage(val text: String) : ChatMessage()
        data class AiMessage(val text: String) : ChatMessage()
        data object TypingIndicator : ChatMessage()
    }

    val messages = mutableListOf<ChatMessage>()

    fun addUserMessage(text: String) {
        removeTyping()
        messages.add(ChatMessage.UserMessage(text))
        notifyItemInserted(messages.size - 1)
    }

    fun addAiMessage(text: String) {
        removeTyping()
        messages.add(ChatMessage.AiMessage(text))
        notifyItemInserted(messages.size - 1)
    }

    fun updateLastAiMessage(text: String) {
        removeTyping()
        if (messages.isNotEmpty() && messages.last() is ChatMessage.AiMessage) {
            messages[messages.size - 1] = ChatMessage.AiMessage(text)
            notifyItemChanged(messages.size - 1)
        } else {
            addAiMessage(text)
        }
    }

    fun showTyping() {
        removeTyping()
        messages.add(ChatMessage.TypingIndicator)
        notifyItemInserted(messages.size - 1)
    }

    fun removeTyping() {
        val lastIndex = messages.size - 1
        if (lastIndex >= 0 && messages[lastIndex] is ChatMessage.TypingIndicator) {
            messages.removeAt(lastIndex)
            notifyItemRemoved(lastIndex)
        }
    }

    fun clearMessages() {
        val size = messages.size
        messages.clear()
        notifyItemRangeRemoved(0, size)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MessageViewHolder {
        val binding = ItemAiMessageBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return MessageViewHolder(binding)
    }

    override fun onBindViewHolder(holder: MessageViewHolder, position: Int) {
        holder.bind(messages[position])
    }

    override fun getItemCount() = messages.size

    inner class MessageViewHolder(
        private val binding: ItemAiMessageBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(message: ChatMessage) {
            binding.userMessageText.isVisible = false
            binding.aiMessageText.isVisible = false

            when (message) {
                is ChatMessage.UserMessage -> {
                    binding.userMessageText.isVisible = true
                    binding.userMessageText.text = message.text
                }
                is ChatMessage.AiMessage -> {
                    binding.aiMessageText.isVisible = true
                    binding.aiMessageText.text = message.text
                }
                is ChatMessage.TypingIndicator -> {
                    binding.aiMessageText.isVisible = true
                    binding.aiMessageText.text = "Thinking..."
                }
            }
        }
    }
}
