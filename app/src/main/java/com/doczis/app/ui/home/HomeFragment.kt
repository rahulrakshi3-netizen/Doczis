package com.doczis.app.ui.home

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.doczis.app.DoczisApp
import com.doczis.app.R
import com.doczis.app.data.db.FileEntity
import com.doczis.app.databinding.FragmentHomeBinding
import com.doczis.app.ui.documentviewer.DocumentViewerActivity
import com.doczis.app.ui.imageviewer.ImageViewerActivity
import com.doczis.app.ui.pdfviewer.PdfViewerActivity
import com.doczis.app.util.Debounce
import com.doczis.app.util.ErrorHandler
import com.doczis.app.util.FileSaveManager
import com.doczis.app.util.NotificationHelper
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private lateinit var viewModel: HomeViewModel
    private lateinit var adapter: FileAdapter
    private var pendingCaptureUri: Uri? = null

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchCamera()
        else Toast.makeText(requireContext(), "Camera permission needed to scan", Toast.LENGTH_SHORT).show()
    }

    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCaptureUri
        if (success && uri != null) processScan(uri)
        else Toast.makeText(requireContext(), "Scan cancelled", Toast.LENGTH_SHORT).show()
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewModel = ViewModelProvider(findNavController().getBackStackEntry(R.id.homeFragment))[HomeViewModel::class.java]

        setupGreeting()
        setupStats()
        setupRecentFiles()
        setupAiBanner()
        setupQuickActions()
    }

    private fun setupGreeting() {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greeting = when {
            hour < 12 -> "Good Morning"
            hour < 17 -> "Good Afternoon"
            else -> "Good Evening"
        }
        binding.greetingText.text = "$greeting \uD83D\uDC4B"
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

                val progress = (fileCount * 10).coerceAtMost(100)
                binding.storageBar.progress = progress
                binding.storagePercent.text = "$progress%"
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
            viewModel.displayFiles.collectLatest { files ->
                binding.emptyState.isVisible = files.isEmpty()
                binding.recentFilesRecyclerView.isVisible = files.isNotEmpty()
                adapter.submitList(files.take(5))
            }
        }
    }

    private fun setupAiBanner() {
        binding.askNowButton.setOnClickListener {
            findNavController().navigate(R.id.aiAssistantFragment)
        }
    }

    private fun setupQuickActions() {
        binding.scanCard.setOnClickListener {
            if (Debounce.isDuplicate(it)) return@setOnClickListener
            startScan()
        }
        binding.imageToPdfCard.setOnClickListener {
            if (Debounce.isDuplicate(it)) return@setOnClickListener
            findNavController().navigate(R.id.imageToPdfFragment)
        }
        binding.ocrCard.setOnClickListener {
            if (Debounce.isDuplicate(it)) return@setOnClickListener
            findNavController().navigate(R.id.ocrFragment)
        }
        binding.mergeCard.setOnClickListener {
            if (Debounce.isDuplicate(it)) return@setOnClickListener
            findNavController().navigate(R.id.mergeFragment)
        }
    }

    private fun startScan() {
        val hasCamera = requireContext().packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
        if (!hasCamera) {
            Toast.makeText(requireContext(), "No camera found on this device", Toast.LENGTH_SHORT).show()
            return
        }
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        } else {
            launchCamera()
        }
    }

    private fun launchCamera() {
        val file = File(requireContext().cacheDir, "scan_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.fileprovider", file)
        pendingCaptureUri = uri
        takePictureLauncher.launch(uri)
    }

    private fun processScan(uri: Uri) {
        val progress = AlertDialog.Builder(requireContext())
            .setTitle("Scanning")
            .setMessage("Extracting text from image...")
            .setCancelable(false)
            .show()

        lifecycleScope.launch {
            try {
                val bitmap = withContext(Dispatchers.IO) {
                    val temp = File(requireContext().cacheDir, "scan_tmp_${System.nanoTime()}.tmp")
                    requireContext().contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(temp).use { output -> input.copyTo(output) }
                    }
                    BitmapFactory.decodeFile(temp.absolutePath)
                } ?: throw Exception("Cannot read captured image")

                val inputImage = InputImage.fromBitmap(bitmap, 0)
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                val result = try {
                    recognizer.process(inputImage).await()
                } finally {
                    recognizer.close()
                }

                progress.dismiss()
                showScanResult(uri, result.text.trim().ifBlank { "(no text found)" })
            } catch (e: Exception) {
                progress.dismiss()
                ErrorHandler.logError("scanProcess", e)
                Toast.makeText(requireContext(), "Scan failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showScanResult(uri: Uri, text: String) {
        AlertDialog.Builder(requireContext())
            .setTitle("Scan Result")
            .setMessage(text)
            .setNegativeButton("Save Image") { _, _ -> saveScanImage(uri) }
            .setNeutralButton("Copy") { _, _ -> copyScanText(text) }
            .setPositiveButton("Save Text") { _, _ -> saveScanText(text) }
            .show()
    }

    private fun copyScanText(text: String) {
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Scan", text))
        Toast.makeText(requireContext(), "Copied", Toast.LENGTH_SHORT).show()
    }

    private fun saveScanText(text: String) {
        if (text.isBlank() || text == "(no text found)") {
            Toast.makeText(requireContext(), "No text to save", Toast.LENGTH_SHORT).show()
            return
        }
        lifecycleScope.launch {
            try {
                val txtName = "scan_${System.currentTimeMillis()}.txt"
                val bytes = text.toByteArray()
                val uri = withContext(Dispatchers.IO) {
                    FileSaveManager.saveBytesToDownloads(requireContext(), bytes, txtName, "text/plain", "Doczis/OCR").getOrThrow()
                }
                val app = requireActivity().application as DoczisApp
                app.fileRepository.insert(
                    FileEntity(fileName = txtName, filePath = uri.toString(), fileSize = bytes.size.toLong(), toolType = "ocr")
                )
                NotificationHelper.showFileSavedNotification(requireContext(), "OCR Text Saved", txtName, uri.toString())
                Toast.makeText(requireContext(), "Saved to Downloads/Doczis/OCR/", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                ErrorHandler.logError("scanTextSave", e)
                Toast.makeText(requireContext(), "Error: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun saveScanImage(uri: Uri) {
        lifecycleScope.launch {
            try {
                val (jpgName, bytes) = withContext(Dispatchers.IO) {
                    val input = requireContext().contentResolver.openInputStream(uri)
                        ?: throw Exception("Cannot read image")
                    val data = input.readBytes()
                    input.close()
                    Pair("scan_${System.currentTimeMillis()}.jpg", data)
                }
                val savedUri = withContext(Dispatchers.IO) {
                    FileSaveManager.saveBytesToDownloads(requireContext(), bytes, jpgName, "image/jpeg", "Doczis/Scans").getOrThrow()
                }
                val app = requireActivity().application as DoczisApp
                app.fileRepository.insert(
                    FileEntity(fileName = jpgName, filePath = savedUri.toString(), fileSize = bytes.size.toLong(), toolType = "scan")
                )
                NotificationHelper.showFileSavedNotification(requireContext(), "Scan Saved", jpgName, savedUri.toString())
                Toast.makeText(requireContext(), "Saved to Downloads/Doczis/Scans/", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                ErrorHandler.logError("scanImageSave", e)
                Toast.makeText(requireContext(), "Error: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun launchViewer(file: com.doczis.app.data.db.FileEntity) {
        val uri = uriFromPath(file.filePath) ?: return
        val name = file.fileName.lowercase()
        val cls = when {
            name.endsWith(".pdf") -> PdfViewerActivity::class.java
            name.endsWith(".docx") || name.endsWith(".pptx") -> DocumentViewerActivity::class.java
            name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".webp") || name.endsWith(".gif") -> ImageViewerActivity::class.java
            else -> PdfViewerActivity::class.java
        }
        val intent = Intent(requireContext(), cls).apply {
            data = uri
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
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
