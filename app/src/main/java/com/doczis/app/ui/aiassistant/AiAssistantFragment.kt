package com.doczis.app.ui.aiassistant

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.doczis.app.R
import com.doczis.app.ai.model.AiImage
import com.doczis.app.ai.model.AiModel
import com.doczis.app.ai.model.AiResult
import com.doczis.app.databinding.FragmentAiAssistantBinding
import com.doczis.app.util.DocumentProcessor
import com.doczis.app.util.PdfVisionProcessor
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@AndroidEntryPoint
class AiAssistantFragment : Fragment() {

    private var _binding: FragmentAiAssistantBinding? = null
    private val binding get() = _binding!!

    private lateinit var chatAdapter: AiChatAdapter
    private var documentText: String = ""
    private var pageImages: List<AiImage> = emptyList()
    private var isProcessing = false
    private var currentDocumentUri: Uri? = null

    private var selectedModelId: String = "gemini-3.6-flash"
    private var reasoningEffort: Int = 50

    @Inject lateinit var processor: DocumentProcessor
    @Inject lateinit var visionProcessor: PdfVisionProcessor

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

        chatAdapter = AiChatAdapter(
            contextProvider = { requireContext() },
            onCopyMessage = { copyToClipboard(it) }
        )
        binding.chatRecyclerView.apply {
            layoutManager = LinearLayoutManager(requireContext()).apply {
                stackFromEnd = true
            }
            adapter = chatAdapter
        }

        showGreeting()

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

        binding.clearChatButton.setOnClickListener { resetConversation() }

        binding.chipSummarize.setOnClickListener {
            quickPrompt("Summarize this document in clear bullet points.")
        }
        binding.chipKeyPoints.setOnClickListener {
            quickPrompt("List the key points and important facts from this document.")
        }
        binding.chipExplain.setOnClickListener {
            quickPrompt("Explain any charts, diagrams, tables or visuals present in this document.")
        }
        binding.chipAbout.setOnClickListener {
            chatAdapter.addAiMessage(
                "DOCZIS was developed by **Rahul Raj** and **Sai Surya** as their **BCA Final Year Project** — a smart document management solution built with passion and dedication. 🎓"
            )
            scrollToBottom()
        }

        binding.modelPickerChip.setOnClickListener { showModelPicker() }
        binding.effortChip.setOnClickListener { showModelPicker() }

        val docUriArg = arguments?.getString("document_uri")
        if (docUriArg != null) {
            loadDocument(Uri.parse(docUriArg))
        }
    }

    private fun showModelPicker() {
        val sheet = ModelPickerBottomSheet()
        sheet.setSelection(selectedModelId, reasoningEffort)
        sheet.setCallbacks(
            onModelSelected = { model ->
                selectedModelId = model.id
                binding.modelPickerChip.text = model.name
            },
            onEffortChanged = { effort ->
                reasoningEffort = effort
                updateEffortChip(effort)
            }
        )
        sheet.show(parentFragmentManager, ModelPickerBottomSheet.TAG)
    }

    private fun updateEffortChip(effort: Int) {
        val label = when {
            effort <= 33 -> "Precise"
            effort <= 66 -> "Balanced"
            else -> "Creative"
        }
        binding.effortChip.text = label
    }

    private fun effortToTemperature(effort: Int): Float {
        return 0.1f + (effort / 100f) * 0.9f
    }

    private fun showGreeting() {
        setStatus("Online · Ready", R.color.brand_green_dark)
        chatAdapter.addAiMessage(
            "Hi! I'm **Doczis AI**, your smart document assistant.\n\n" +
                "Attach a PDF and ask me anything about it — I can read **charts, diagrams** and even scanned pages.\n\n" +
                "Try the shortcuts below or type your own question."
        )
    }

    private fun resetConversation() {
        if (isProcessing) return
        chatAdapter.clearMessages()
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { viewModel.clearConversation() }
        }
        showGreeting()
    }

    private fun setStatus(text: String, colorRes: Int = R.color.brand_green_dark) {
        binding.statusSubtitle.text = text
        binding.statusSubtitle.setTextColor(ContextCompat.getColor(requireContext(), colorRes))
    }

    private fun copyToClipboard(text: String) {
        val clipboard =
            requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Doczis AI", text))
        Toast.makeText(requireContext(), "Copied to clipboard", Toast.LENGTH_SHORT).show()
    }

    private fun hideKeyboard() {
        val imm =
            requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.inputField.windowToken, 0)
    }

    private fun quickPrompt(question: String) {
        if (documentText.isBlank()) {
            Toast.makeText(requireContext(), "Attach a document first", Toast.LENGTH_SHORT).show()
            return
        }
        sendQuestion(question)
    }

    private fun loadDocument(uri: Uri) {
        currentDocumentUri = uri
        pageImages = emptyList()
        chatAdapter.addUserMessage("Opening document...")
        scrollToBottom()

        viewLifecycleOwner.lifecycleScope.launch {
            chatAdapter.addAiMessage("Analyzing document...")
            setStatus("Analyzing document…", R.color.text_secondary)
            val extraction = visionProcessor.extractTextSmart(uri) { status ->
                withContext(Dispatchers.Main) {
                    chatAdapter.updateLastAiMessage(status)
                    setStatus("Reading document…", R.color.text_secondary)
                }
            }
            documentText = extraction.text

            when {
                documentText.isBlank() -> {
                    chatAdapter.updateLastAiMessage(
                        "I couldn't extract any readable content from this document. It may be unsupported or fully image-based without recognizable text."
                    )
                    setStatus("Could not read document", R.color.error_red)
                }
                extraction.usedOcrFallback -> {
                    val wordCount = documentText.split(Regex("\\s+")).size
                    chatAdapter.updateLastAiMessage(
                        "This looks like a scanned or image-based PDF.\n" +
                            "Read ${extraction.pageCount} page(s) using on-device OCR.\n" +
                            "Words: ~$wordCount"
                    )
                    setStatus("Ready · ${extraction.pageCount} pages (OCR)", R.color.brand_green_dark)
                    preparePageImages(uri)
                }
                else -> {
                    val wordCount = documentText.split(Regex("\\s+")).size
                    val charCount = documentText.length
                    chatAdapter.updateLastAiMessage(
                        "Document loaded!\nWords: ~$wordCount\nCharacters: ~$charCount"
                    )
                    setStatus("Ready · ~$wordCount words", R.color.brand_green_dark)
                    preparePageImages(uri)
                }
            }
            scrollToBottom()
        }
    }

    private suspend fun preparePageImages(uri: Uri) {
        pageImages = visionProcessor.renderPagesForAi(uri)
        if (pageImages.isNotEmpty()) {
            chatAdapter.addAiMessage(
                "Attached the first ${pageImages.size} page image(s), so feel free to ask about charts, diagrams and other visuals."
            )
            scrollToBottom()
        }
    }

    private fun sendQuestion(preset: String? = null) {
        val question = preset ?: binding.inputField.text.toString().trim()
        if (question.isBlank() || isProcessing) return

        binding.inputField.text?.clear()
        hideKeyboard()
        chatAdapter.addUserMessage(question)
        scrollToBottom()

        isProcessing = true
        val aiReady = viewModel.isAiReady()
        val temperature = effortToTemperature(reasoningEffort)
        val modelId = selectedModelId

        if (aiReady) {
            val modelName = AiModel.AVAILABLE_MODELS.find { it.id == modelId }?.name ?: modelId
            setStatus("Generating · $modelName", R.color.text_secondary)
            chatAdapter.showTyping()
            scrollToBottom()
        } else {
            setStatus("Offline mode · keyword search", R.color.warning_orange)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            if (aiReady) {
                var fullResponse = StringBuilder()
                viewModel.askQuestion(
                    question, documentText, pageImages, temperature, modelId
                ).collectLatest { result ->
                    when (result) {
                        is AiResult.StreamingToken -> {
                            fullResponse.append(result.token)
                            chatAdapter.updateLastAiMessage(fullResponse.toString())
                        }
                        is AiResult.TextResponse -> {
                            fullResponse.append(result.text)
                            chatAdapter.updateLastAiMessage(fullResponse.toString())
                        }
                        is AiResult.Error -> {
                            chatAdapter.removeTyping()
                            chatAdapter.addAiMessage(
                                "**AI error:** ${result.message}\n\nFalling back to offline keyword search."
                            )
                            val answer = processor.answerQuestion(documentText, question)
                            chatAdapter.addAiMessage(answer)
                        }
                        is AiResult.Done -> {}
                    }
                }
            } else {
                val answer = processor.answerQuestion(documentText, question)
                chatAdapter.removeTyping()
                chatAdapter.addAiMessage(answer)
            }
            isProcessing = false
            setStatus("Online · Ready", R.color.brand_green_dark)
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
