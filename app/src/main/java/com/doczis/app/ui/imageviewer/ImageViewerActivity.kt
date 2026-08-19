package com.doczis.app.ui.imageviewer

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.doczis.app.R
import com.doczis.app.databinding.ActivityImageViewerBinding
import com.doczis.app.util.Debounce
import com.doczis.app.util.ErrorHandler
import com.doczis.app.util.FileSaveManager
import com.doczis.app.util.MemoryMonitor
import com.doczis.app.util.NotificationHelper
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

@AndroidEntryPoint
class ImageViewerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityImageViewerBinding
    private var fileName = "image"
    private var currentFile: File? = null
    private var originalUri: Uri? = null
    private var imageWidth = 0
    private var imageHeight = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityImageViewerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val uri = intent.data ?: run {
            Toast.makeText(this, "No file specified", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        originalUri = uri

        binding.backButton.setOnClickListener { finish() }
        binding.zoomImageView.setOnClickListener { toggleUI() }

        loadImageAsync(uri)
    }

    private fun loadImageAsync(uri: Uri) {
        binding.progressOverlay.isVisible = true

        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    loadImage(uri)
                }
                result.onSuccess { (bitmap, tempFile, name) ->
                    currentFile = tempFile
                    fileName = name
                    imageWidth = bitmap.width
                    imageHeight = bitmap.height

                    binding.zoomImageView.setImageBitmap(bitmap)
                    binding.zoomImageView.post {
                        binding.zoomImageView.scrollPaddingTop = binding.topBar.height.toFloat()
                        binding.zoomImageView.scrollPaddingBottom = binding.bottomBar.height.toFloat()
                        binding.zoomImageView.fitToWidth()
                    }
                    binding.progressOverlay.isVisible = false
                    binding.imageTitle.text = fileName

                    setupBottomBar(tempFile)
                    goImmersive()
                }.onFailure { error ->
                    binding.progressOverlay.isVisible = false
                    ErrorHandler.logError("loadImage", error)
                    Toast.makeText(this@ImageViewerActivity, error.message ?: "Failed to open image", Toast.LENGTH_LONG).show()
                    finish()
                }
            } catch (e: Throwable) {
                binding.progressOverlay.isVisible = false
                ErrorHandler.logError("loadImage", e)
                Toast.makeText(this@ImageViewerActivity, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    private fun loadImage(uri: Uri): Result<Triple<Bitmap, File, String>> = runCatching {
        val name = FileSaveManager.getFileName(this, uri, "image")

        val tempFile = File(cacheDir, "img_${System.nanoTime()}.tmp")
        contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(tempFile).use { output -> input.copyTo(output) }
        } ?: throw IllegalStateException("Cannot read file")

        if (tempFile.length() > 200L * 1024 * 1024) {
            throw OutOfMemoryError("File too large (${FileSaveManager.formatSize(tempFile.length())})")
        }

        val bitmap = decodeBitmapWithFallback(tempFile)
            ?: throw IllegalStateException("Cannot decode image")

        MemoryMonitor.logMemory(this@ImageViewerActivity, "imageLoaded")
        Triple(bitmap, tempFile, name)
    }

    private fun decodeBitmapWithFallback(file: File): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)

        if (options.outWidth <= 0 || options.outHeight <= 0) return null

        val maxSizes = intArrayOf(4096, 2048, 1024, 512)
        for (maxDim in maxSizes) {
            var sampleSize = 1
            while (options.outWidth / sampleSize > maxDim || options.outHeight / sampleSize > maxDim) {
                sampleSize *= 2
            }
            try {
                val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val bitmap = BitmapFactory.decodeFile(file.absolutePath, decodeOptions)
                if (bitmap != null) return bitmap
            } catch (_: OutOfMemoryError) {
                continue
            }
        }

        return try {
            BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = 8 })
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    private fun setupBottomBar(cachedFile: File) {
        binding.shareButton.setOnClickListener {
            val shareUri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", cachedFile)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = contentResolver.getType(originalUri ?: Uri.EMPTY) ?: "image/*"
                putExtra(Intent.EXTRA_STREAM, shareUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share Image"))
        }

        binding.moreButton.setOnClickListener {
            val items = arrayOf("Rename", "Save to Device", "Delete", "Details")
            AlertDialog.Builder(this)
                .setTitle("Options")
                .setItems(items) { _, which ->
                    when (which) {
                        0 -> showRenameDialog()
                        1 -> saveToDownloads()
                        2 -> showDeleteConfirm()
                        3 -> showDetails()
                    }
                }
                .show()
        }
    }

    private fun showRenameDialog() {
        val file = currentFile ?: return
        val input = EditText(this).apply {
            setText(fileName)
            val dot = fileName.lastIndexOf('.')
            if (dot > 0) setSelection(0, dot)
        }
        AlertDialog.Builder(this).apply {
            setTitle("Rename")
            setView(input)
            setPositiveButton("Rename") { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotBlank()) {
                    val newFile = File(file.parentFile, newName)
                    if (file.renameTo(newFile)) {
                        fileName = newName
                        currentFile = newFile
                        binding.imageTitle.text = fileName
                        Toast.makeText(this@ImageViewerActivity, "Renamed", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this@ImageViewerActivity, "Rename failed", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            setNegativeButton("Cancel", null)
        }.show()
    }

    private fun saveToDownloads() {
        if (Debounce.isDuplicate(binding.moreButton)) return
        val file = currentFile ?: return
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    FileSaveManager.saveToDownloads(this@ImageViewerActivity, file, fileName)
                }
                NotificationHelper.showFileSavedNotification(this@ImageViewerActivity, "Save", fileName, file.absolutePath, getMimeType())
                Toast.makeText(this@ImageViewerActivity, "Saved to Downloads/Doczis/$fileName", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(this@ImageViewerActivity, ErrorHandler.handleSaveError(this@ImageViewerActivity, e), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showDetails() {
        val file = currentFile ?: return
        val size = FileSaveManager.formatSize(file.length())
        val path = originalUri?.toString() ?: file.absolutePath
        val ext = fileName.substringAfterLast('.', "?").uppercase()
        val info = buildString {
            append("Name: $fileName\n")
            append("Type: $ext Image\n")
            append("Dimensions: $imageWidth x $imageHeight\n")
            append("Size: $size\n")
            append("Path: $path\n")
        }
        AlertDialog.Builder(this).apply {
            setTitle("Details")
            setMessage(info)
            setPositiveButton("OK", null)
        }.show()
    }

    private fun showDeleteConfirm() {
        val file = currentFile ?: return
        AlertDialog.Builder(this).apply {
            setTitle("Delete Image")
            setMessage("Delete \"$fileName\"?")
            setPositiveButton("Delete") { _, _ ->
                file.delete()
                Toast.makeText(this@ImageViewerActivity, "Deleted", Toast.LENGTH_SHORT).show()
                finish()
            }
            setNegativeButton("Cancel", null)
        }.show()
    }

    private fun getMimeType(): String {
        val name = fileName.lowercase()
        return when {
            name.endsWith(".png") -> "image/png"
            name.endsWith(".webp") -> "image/webp"
            name.endsWith(".gif") -> "image/gif"
            else -> "image/jpeg"
        }
    }

    private var uiVisible = true
    private fun toggleUI() {
        uiVisible = !uiVisible
        val vis = if (uiVisible) View.VISIBLE else View.GONE
        binding.topBar.visibility = vis
        binding.bottomBar.visibility = vis
        if (uiVisible) {
            WindowInsetsControllerCompat(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
        } else {
            goImmersive()
        }
    }

    private fun goImmersive() {
        WindowInsetsControllerCompat(window, window.decorView).let { ctrl ->
            ctrl.hide(WindowInsetsCompat.Type.systemBars())
            ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}
