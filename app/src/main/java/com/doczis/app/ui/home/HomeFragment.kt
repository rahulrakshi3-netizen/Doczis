package com.doczis.app.ui.home

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.doczis.app.R
import com.doczis.app.databinding.FragmentHomeBinding
import com.doczis.app.util.DocumentAccess
import com.doczis.app.util.ErrorHandler
import com.doczis.app.util.ViewerRouter
import com.doczis.app.ui.documentviewer.DocumentViewerActivity
import java.io.File
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private lateinit var viewModel: HomeViewModel
    private lateinit var adapter: FileAdapter

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewModel = ViewModelProvider(findNavController().getBackStackEntry(R.id.mainPagerFragment))[HomeViewModel::class.java]

        setupGreeting()
        setupStats()
        setupRecentFiles()

        binding.seeAllButton.setOnClickListener {
            (activity as? com.doczis.app.MainActivity)?.openPage(1)
        }
    }

    private fun setupGreeting() {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greeting = when {
            hour < 12 -> "Good Morning"
            hour < 17 -> "Good Afternoon"
            else -> "Good Evening"
        }
        binding.greetingText.text = greeting
    }

    private fun setupStats() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.allFiles.collectLatest { files ->
                binding.statTotal.text = files.size.toString()

                val protectedCount = files.count { it.toolType.contains("protect", ignoreCase = true) }
                binding.statProtected.text = protectedCount.toString()

                val ocrCount = files.count { it.toolType.contains("ocr", ignoreCase = true) }
                binding.statOcr.text = ocrCount.toString()

                val totalSize = files.sumOf { it.fileSize.coerceAtLeast(0) }
                binding.statSaved.text = formatSize(totalSize)

                val fileCount = files.size
                binding.storageText.text = "$fileCount files processed"

                val subtitle = if (files.isEmpty()) "No documents yet"
                else "${files.size} file${if (files.size == 1) "" else "s"} processed • ${formatSize(totalSize)}"
                (activity as? com.doczis.app.MainActivity)?.updateHomeHeaderSubtitle(subtitle)
            }
        }
    }

    private fun setupRecentFiles() {
        adapter = FileAdapter(
            onItemClick = { file -> launchViewer(file) },
            onItemDelete = { file -> deleteFileDirect(file) },
            onItemRename = { file -> showRenameDialog(file) }
        )

        binding.recentFilesRecyclerView.apply {
            adapter = this@HomeFragment.adapter
            layoutManager = LinearLayoutManager(requireContext())
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.searchQuery.collectLatest { query ->
                val searching = query.isNotBlank()
                binding.dashboardCard.isVisible = !searching
                binding.recentHeaderRow.isVisible = !searching
                if (searching) binding.root.scrollTo(0, 0)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.displayFiles.collectLatest { files ->
                binding.emptyState.isVisible = files.isEmpty()
                binding.recentFilesRecyclerView.isVisible = files.isNotEmpty()
                val searching = viewModel.searchQuery.value.isNotBlank()
                adapter.submitList(if (searching) files else files.take(5))
            }
        }
    }

    private fun launchViewer(file: com.doczis.app.data.db.FileEntity) {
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
        val intent = Intent(context, cls).apply {
            data = uri
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addCategory(Intent.CATEGORY_DEFAULT)
            putExtra("file_name", file.fileName)
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            ErrorHandler.logError("openRecent", e)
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

    private fun deleteFileDirect(file: com.doczis.app.data.db.FileEntity) {
        viewModel.deleteFile(file)
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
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

    private fun showRenameDialog(file: com.doczis.app.data.db.FileEntity) {
        val input = EditText(requireContext()).apply {
            setText(file.fileName)
            val dot = file.fileName.lastIndexOf('.')
            if (dot > 0) setSelection(0, dot)
        }
        AlertDialog.Builder(requireContext()).apply {
            setTitle("Rename")
            setView(input)
            setPositiveButton("Rename") { _, _ ->
                var newName = input.text.toString().trim()
                if (newName.isBlank()) return@setPositiveButton
                val ext = file.fileName.substringAfterLast('.', "pdf")
                if (!newName.endsWith(".$ext", true)) newName += ".$ext"
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        try {
                            val newPath: String
                            if (file.filePath.startsWith("content://")) {
                                val uri = Uri.parse(file.filePath)
                                val values = android.content.ContentValues().apply {
                                    put(android.provider.OpenableColumns.DISPLAY_NAME, newName)
                                }
                                requireContext().contentResolver.update(uri, values, null, null)
                                newPath = file.filePath
                            } else {
                                val oldFile = File(file.filePath)
                                val newFile = File(oldFile.parent, newName)
                                if (oldFile.exists()) oldFile.renameTo(newFile)
                                newPath = newFile.absolutePath
                            }
                            viewModel.renameFile(file, newName, newPath)
                        } catch (_: Exception) {}
                    }
                }
            }
            setNegativeButton("Cancel", null)
            show()
        }
    }

    private fun formatSize(bytes: Long): String {
        val safeBytes = bytes.coerceAtLeast(0)
        return when {
            safeBytes < 1024 -> "$safeBytes B"
            safeBytes < 1024 * 1024 -> "${safeBytes / 1024} KB"
            else -> "%.1f MB".format(safeBytes / (1024.0 * 1024.0))
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
