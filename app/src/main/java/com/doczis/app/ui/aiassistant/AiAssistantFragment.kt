package com.doczis.app.ui.aiassistant

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.doczis.app.ai.model.AiResult
import com.doczis.app.databinding.FragmentAiAssistantBinding
import com.doczis.app.util.DocumentProcessor
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class AiAssistantFragment : Fragment() {

    private var _binding: FragmentAiAssistantBinding? = null
    private val binding get() = _binding!!

    private lateinit var chatAdapter: AiChatAdapter
    private var documentText: String = ""
    private var isProcessing = false
    private var currentDocumentUri: Uri? = null

    @Inject lateinit var processor: DocumentProcessor

    private val viewModel: AiAssistantViewModel by viewModels()

    private val openDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { loadDocument(it) }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAiAssistantBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        chatAdapter = AiChatAdapter()
        binding.chatRecyclerView.apply {
            layoutManager = LinearLayoutManager(requireContext()).apply {
                stackFromEnd = true
            }
            adapter = chatAdapter
        }

        chatAdapter.addAiMessage("Hi! I'm your AI Assistant. Ask me anything, or attach a document to chat about it.")

        binding.backButton.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.sendButton.setOnClickListener { sendQuestion() }

        binding.attachButton.setOnClickListener {
            openDocumentLauncher.launch(arrayOf("application/pdf", "text/plain"))
        }

        binding.inputField.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendQuestion()
                true
            } else false
        }

        val docUriArg = arguments?.getString("document_uri")
        if (docUriArg != null) {
            loadDocument(Uri.parse(docUriArg))
        }
    }

    private fun loadDocument(uri: Uri) {
        currentDocumentUri = uri
        chatAdapter.addUserMessage("Opening document...")
        scrollToBottom()

        viewLifecycleOwner.lifecycleScope.launch {
            documentText = processor.extractText(uri)
            if (documentText.isBlank()) {
                chatAdapter.addAiMessage("I couldn't extract text from this document. It may be scanned or image-based. Try using OCR first from the Tools tab.")
            } else {
                val wordCount = documentText.split(Regex("\\s+")).size
                val charCount = documentText.length
                chatAdapter.addAiMessage("Document loaded!\nWords: ~$wordCount\nCharacters: ~$charCount")
            }
            scrollToBottom()
        }
    }

    private fun sendQuestion() {
        val question = binding.inputField.text.toString().trim()
        if (question.isBlank() || isProcessing) return

        binding.inputField.text?.clear()
        chatAdapter.addUserMessage(question)
        scrollToBottom()

        isProcessing = true
        chatAdapter.showTyping()
        scrollToBottom()

        viewLifecycleOwner.lifecycleScope.launch {
            if (viewModel.isAiReady()) {
                var fullResponse = StringBuilder()
                viewModel.askQuestion(question, documentText).collectLatest { result ->
                    when (result) {
                        is AiResult.StreamingToken -> {
                            fullResponse.append(result.token)
                            chatAdapter.updateLastAiMessage(fullResponse.toString())
                        }
                        is AiResult.TextResponse -> {
                            chatAdapter.updateLastAiMessage(result.text)
                        }
                        is AiResult.Error -> {
                            chatAdapter.addAiMessage("AI error: ${result.message}. Falling back to keyword search.")
                            val answer = processor.answerQuestion(documentText, question)
                            chatAdapter.addAiMessage(answer)
                        }
                        is AiResult.Done -> {}
                    }
                }
            } else {
                val answer = processor.answerQuestion(documentText, question)
                chatAdapter.addAiMessage(answer)
            }
            isProcessing = false
            scrollToBottom()
        }
    }

    private fun scrollToBottom() {
        binding.chatRecyclerView.post {
            if (chatAdapter.itemCount > 0) {
                binding.chatRecyclerView.smoothScrollToPosition(chatAdapter.itemCount - 1)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
