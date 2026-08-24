package com.doczis.app.ui.aiassistant

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.doczis.app.databinding.ItemAiMessageBinding
import com.doczis.app.util.MarkdownFormatter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AiChatAdapter(
    private val contextProvider: () -> android.content.Context,
    private val onCopyMessage: (String) -> Unit = {}
) : RecyclerView.Adapter<AiChatAdapter.MessageViewHolder>() {

    sealed class ChatMessage {
        abstract val time: Long

        data class UserMessage(val text: String, override val time: Long = System.currentTimeMillis()) : ChatMessage()
        data class AiMessage(val text: String, override val time: Long = System.currentTimeMillis()) : ChatMessage()
        data object TypingIndicator : ChatMessage() {
            override val time: Long = 0L
        }
    }

    val messages = mutableListOf<ChatMessage>()

    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    companion object {
        private const val TYPE_USER = 0
        private const val TYPE_AI = 1
        private const val TYPE_TYPING = 2
    }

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
            messages[messages.size - 1] = ChatMessage.AiMessage(text, messages.last().time)
            notifyItemChanged(messages.size - 1)
        } else {
            addAiMessage(text)
        }
    }

    fun showTyping() {
        if (messages.isNotEmpty() && messages.last() is ChatMessage.TypingIndicator) return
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

    override fun getItemViewType(position: Int): Int = when (messages[position]) {
        is ChatMessage.UserMessage -> TYPE_USER
        is ChatMessage.AiMessage -> TYPE_AI
        ChatMessage.TypingIndicator -> TYPE_TYPING
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MessageViewHolder {
        val binding = ItemAiMessageBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return MessageViewHolder(binding)
    }

    override fun onBindViewHolder(holder: MessageViewHolder, position: Int) {
        stopThinkingAnimation(holder)
        holder.bind(messages[position])
    }

    override fun onViewRecycled(holder: MessageViewHolder) {
        super.onViewRecycled(holder)
        stopThinkingAnimation(holder)
    }

    private fun stopThinkingAnimation(holder: MessageViewHolder) {
        val tv = holder.binding.thinkingText
        (tv.tag as? Runnable)?.let { tv.removeCallbacks(it) }
        tv.tag = null
    }

    override fun getItemCount() = messages.size

    inner class MessageViewHolder(
        val binding: ItemAiMessageBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        private fun attachCopy(view: View, text: String) {
            view.setOnLongClickListener {
                onCopyMessage(text)
                true
            }
        }

        fun bind(message: ChatMessage) {
            binding.aiRow.isVisible = false
            binding.aiTime.isVisible = false
            binding.userMessageText.isVisible = false
            binding.userTime.isVisible = false
            binding.typingRow.isVisible = false

            when (message) {
                is ChatMessage.UserMessage -> {
                    binding.userMessageText.isVisible = true
                    binding.userMessageText.text = message.text
                    binding.userTime.isVisible = true
                    binding.userTime.text = formatTime(message.time)
                    attachCopy(binding.userMessageText, message.text)
                }
                is ChatMessage.AiMessage -> {
                    binding.aiRow.isVisible = true
                    binding.aiMessageText.isVisible = true
                    binding.aiMessageText.text = MarkdownFormatter.format(contextProvider(), message.text)
                    binding.aiTime.isVisible = true
                    binding.aiTime.text = formatTime(message.time)
                    attachCopy(binding.aiMessageText, message.text)
                }
                is ChatMessage.TypingIndicator -> {
                    binding.typingRow.isVisible = true
                    animateThinkingDots(binding.thinkingText)
                }
            }
        }

        private fun animateThinkingDots(view: TextView) {
            view.removeCallbacks(view.tag as? Runnable)
            var dots = 0
            val base = "Doczis AI is thinking"
            val runnable = object : Runnable {
                override fun run() {
                    dots = (dots + 1) % 4
                    view.text = base + ".".repeat(dots)
                    view.postDelayed(this, 400)
                }
            }
            view.tag = runnable
            view.post(runnable)
        }
    }

    private fun formatTime(time: Long): String = timeFormat.format(Date(time))
}
