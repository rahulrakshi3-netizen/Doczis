package com.doczis.app.ui.documents

import android.content.Context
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
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.doczis.app.R
import com.doczis.app.data.db.FileEntity
import com.doczis.app.databinding.FragmentDocumentsBinding
import com.doczis.app.ui.home.HomeViewModel
import com.doczis.app.util.DocumentAccess
import com.doczis.app.util.ViewerRouter
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.File

class DocumentsFragment : Fragment() {

    private var _binding: FragmentDocumentsBinding? = null
    private val binding get() = _binding!!
    private lateinit var viewModel: HomeViewModel
    private lateinit var adapter: DocumentFileAdapter
    private var currentFiles: List<FileEntity> = emptyList()
    private var gridMode = false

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

        gridMode = requireActivity()
            .getSharedPreferences("doczis_ui", Context.MODE_PRIVATE)
            .getBoolean("documents_view_mode", false)
        adapter.gridMode = gridMode
        binding.documentsRecyclerView.adapter = adapter
        configureLayout()

        setupChips()

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.displayFiles.collectLatest { files ->
                currentFiles = files
                binding.emptyState.isVisible = files.isEmpty()
                binding.documentsRecyclerView.isVisible = files.isNotEmpty()
                binding.docCount.text = "${files.size} Documents"
                adapter.submitList(files)
            }
        }
    }

    /**
     * Switches between the row and 2-column grid layout. Called from
     * [MainActivity] through the header's view-toggle button (right side).
     */
    fun setGridMode(gridMode: Boolean) {
        if (this.gridMode == gridMode) return
        this.gridMode = gridMode
        adapter.gridMode = gridMode
        configureLayout()
        adapter.notifyDataSetChanged()
        adapter.submitList(currentFiles)
    }

    private fun configureLayout() {
        binding.documentsRecyclerView.layoutManager = if (gridMode) {
            GridLayoutManager(requireContext(), 2)
        } else {
            LinearLayoutManager(requireContext())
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
                        "docx" -> it.fileName.lowercase().let { n ->
                            n.endsWith(".docx") || n.endsWith(".doc") ||
                                n.endsWith(".pptx") || n.endsWith(".ppt") ||
                                n.endsWith(".xlsx") || n.endsWith(".xls")
                        }
                        "image" -> it.fileName.lowercase().let { n ->
                            n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp") || n.endsWith(".gif")
                        }
                        else -> true
                    }
                }
                binding.emptyState.isVisible = filtered.isEmpty()
                binding.documentsRecyclerView.isVisible = filtered.isNotEmpty()
                binding.docCount.text = "${filtered.size} Documents"
                currentFiles = filtered
                adapter.submitList(filtered)
            }
        }
    }

    private fun launchViewer(file: FileEntity) {
        val context = requireContext()
        val uri = uriFromPath(file.filePath)
        if (uri == null || !DocumentAccess.canRead(context, uri)) {
            // The old picker grant is gone (or the file was moved). Drop the
            // dead entry instead of letting startActivity throw a SecurityException.
            viewModel.deleteFile(file)
            Toast.makeText(
                context,
                "This file can no longer be opened. Add it again with +.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val cls = ViewerRouter.viewerFor(file.fileName)
        if (cls == null) {
            Toast.makeText(
                context,
                "Doczis can't open \"${file.fileName}\".\nSupported: ${ViewerRouter.SUPPORTED_HINT}",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val intent = android.content.Intent(context, cls).apply {
            data = uri
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addCategory(android.content.Intent.CATEGORY_DEFAULT)
            putExtra("file_name", file.fileName)
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            com.doczis.app.util.ErrorHandler.logError("openRecent", e)
            Toast.makeText(context, "Cannot open this file", Toast.LENGTH_SHORT).show()
        }
    }

    private fun uriFromPath(path: String): Uri? {
        return runCatching {
            if (path.startsWith("content://")) {
                Uri.parse(path)
            } else {
                val file = File(path)
                if (!file.exists() || !file.canRead()) return null
                FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.fileprovider", file)
            }
        }.getOrNull()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
