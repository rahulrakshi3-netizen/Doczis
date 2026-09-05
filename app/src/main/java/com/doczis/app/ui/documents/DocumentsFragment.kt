package com.doczis.app.ui.documents

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.doczis.app.R
import com.doczis.app.data.db.FileEntity
import com.doczis.app.databinding.FragmentDocumentsBinding
import com.doczis.app.ui.home.HomeViewModel
import com.doczis.app.ui.pdfviewer.PdfViewerActivity
import com.doczis.app.ui.documentviewer.DocumentViewerActivity
import com.doczis.app.ui.imageviewer.ImageViewerActivity
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.File

class DocumentsFragment : Fragment() {

    private var _binding: FragmentDocumentsBinding? = null
    private val binding get() = _binding!!
    private lateinit var viewModel: HomeViewModel
    private lateinit var adapter: DocumentFileAdapter

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDocumentsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewModel = ViewModelProvider(findNavController().getBackStackEntry(R.id.mainPagerFragment))[HomeViewModel::class.java]

        adapter = DocumentFileAdapter(
            onItemClick = { file -> launchViewer(file) },
            onItemDelete = { file ->
                viewModel.deleteFile(file)
                lifecycleScope.launch {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        try {
                            if (file.filePath.startsWith("content://")) {
                                val uri = Uri.parse(file.filePath)
                                requireContext().contentResolver.delete(uri, null, null)
                            } else {
                                File(file.filePath).delete()
                            }
                        } catch (_: Exception) {}
                    }
                }
                Toast.makeText(requireContext(), "${file.fileName} deleted", Toast.LENGTH_SHORT).show()
            }
        )

        binding.documentsRecyclerView.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = this@DocumentsFragment.adapter
        }

        setupChips()

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.displayFiles.collectLatest { files ->
                binding.emptyState.isVisible = files.isEmpty()
                binding.documentsRecyclerView.isVisible = files.isNotEmpty()
                binding.docCount.text = "${files.size} Documents"
                adapter.submitList(files)
            }
        }
    }

    private fun setupChips() {
        val chips = listOf(
            binding.chipAll to null,
            binding.chipPdf to "pdf",
            binding.chipDocx to "docx",
            binding.chipImages to "image"
        )
        chips.forEach { (chip, type) ->
            chip.setOnClickListener {
                filterByType(type)
                chips.forEach { (c, _) ->
                    c.isChecked = false
                }
                chip.isChecked = true
                updateChipStyles(chips.map { it.first })
            }
        }
        binding.chipAll.isChecked = true
    }

    private fun updateChipStyles(chips: List<com.google.android.material.chip.Chip>) {
        val strokePx = (1 * resources.displayMetrics.density).toInt()
        chips.forEach { chip ->
            if (chip.isChecked) {
                chip.setChipBackgroundColorResource(R.color.chip_active_bg)
                chip.setTextColor(resources.getColor(R.color.brand_green_dark, null))
                chip.chipStrokeWidth = 0f
            } else {
                chip.setChipBackgroundColorResource(R.color.surface_card)
                chip.setTextColor(resources.getColor(R.color.text_secondary, null))
                chip.chipStrokeWidth = strokePx.toFloat()
                chip.setChipStrokeColorResource(R.color.divider)
            }
        }
    }

    private fun filterByType(type: String?) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.displayFiles.collectLatest { files ->
                val filtered = if (type == null) files
                else files.filter {
                    when (type) {
                        "pdf" -> it.fileName.lowercase().endsWith(".pdf")
                        "docx" -> it.fileName.lowercase().endsWith(".docx") || it.fileName.lowercase().endsWith(".pptx")
                        "image" -> it.fileName.lowercase().let { n ->
                            n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp") || n.endsWith(".gif")
                        }
                        else -> true
                    }
                }
                binding.emptyState.isVisible = filtered.isEmpty()
                binding.documentsRecyclerView.isVisible = filtered.isNotEmpty()
                binding.docCount.text = "${filtered.size} Documents"
                adapter.submitList(filtered)
            }
        }
    }

    private fun launchViewer(file: FileEntity) {
        val uri = uriFromPath(file.filePath) ?: return
        val name = file.fileName.lowercase()
        val cls = when {
            name.endsWith(".pdf") -> PdfViewerActivity::class.java
            name.endsWith(".docx") || name.endsWith(".pptx") -> DocumentViewerActivity::class.java
            name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".webp") || name.endsWith(".gif") -> ImageViewerActivity::class.java
            else -> PdfViewerActivity::class.java
        }
        val intent = android.content.Intent(requireContext(), cls).apply {
            data = uri
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(intent)
    }

    private fun uriFromPath(path: String): Uri? {
        return if (path.startsWith("content://")) {
            Uri.parse(path)
        } else {
            val file = File(path)
            if (!file.exists()) {
                Toast.makeText(requireContext(), "File not found", Toast.LENGTH_SHORT).show()
                return null
            }
            FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.fileprovider", file)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
