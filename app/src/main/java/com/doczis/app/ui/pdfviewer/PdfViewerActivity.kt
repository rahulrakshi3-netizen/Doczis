package com.doczis.app.ui.pdfviewer

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.doczis.app.DoczisApp
import com.doczis.app.databinding.ActivityPdfViewerBinding
import com.doczis.app.util.Debounce
import com.doczis.app.util.DocumentAccess
import com.doczis.app.util.ErrorHandler
import com.doczis.app.util.FileSaveManager
import com.doczis.app.util.NotificationHelper
import com.tom_roush.pdfbox.pdmodel.PDDocument
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

/**
 * PDF viewer built on the platform [PdfRenderer].
 *
 * Pages are shown as one continuous, stitched document (see [PdfPagesView]) so
 * zooming and panning span page boundaries, while page bitmaps are rendered
 * lazily on a single background thread and cached in a byte-bounded [LruCache].
 * Memory therefore stays flat regardless of document length, letting large
 * (70-100+ page) PDFs open and scroll without OutOfMemoryError.
 */
@AndroidEntryPoint
class PdfViewerActivity : AppCompatActivity(), PdfPagesView.PageProvider {

    private lateinit var binding: ActivityPdfViewerBinding
    private var renderer: PdfRenderer? = null
    private var fd: ParcelFileDescriptor? = null
    override var pageCount = 0
    private var pageAspects: FloatArray = FloatArray(0)
    private var fileName = "PDF"
    private var currentFile: File? = null
    private var originalUri: Uri? = null

    private val renderDispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "pdf-render").apply { priority = Thread.NORM_PRIORITY }
    }.asCoroutineDispatcher()

    private val inFlight = HashSet<Int>()

    private val bitmapCache = object : LruCache<Int, Bitmap>(cacheSizeBytes()) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount
        // Do not recycle on eviction: the bitmap may still be attached to a draw.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPdfViewerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val uri = intent.data ?: intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) ?: run {
            Toast.makeText(this, "No file specified", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        originalUri = uri

        binding.backButton.setOnClickListener { finish() }
        binding.pdfPagesView.setOnClickListener { toggleUI() }

        try {
            loadPdfAsync(uri)
        } catch (e: Exception) {
            ErrorHandler.logError("PdfViewerOnCreate", e)
            Toast.makeText(this, "Failed to open PDF", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    private fun loadPdfAsync(uri: Uri) {
        binding.progressOverlay.isVisible = true

        lifecycleScope.launch {
            try {
                withContext(renderDispatcher) { openAndMeasure(uri) }
            } catch (e: Throwable) {
                binding.progressOverlay.isVisible = false
                if (e is SecurityException) {
                    // PdfRenderer only throws SecurityException for encrypted
                    // documents. A SecurityException thrown while copying the
                    // file (e.g. a revoked URI grant) is not a password issue.
                    val copied = currentFile
                    if (copied != null && copied.length() > 0) {
                        showPasswordDialog(uri)
                    } else {
                        showOpenFailure(
                            uri,
                            "Doczis could not read this file. Try adding it again with +."
                        )
                    }
                } else {
                    ErrorHandler.logError("loadPdf", e)
                    val msg = e.message ?: "Failed to open PDF"
                    if (msg.contains("password", true) || msg.contains("encrypted", true)) {
                        Toast.makeText(this@PdfViewerActivity, msg, Toast.LENGTH_LONG).show()
                        showPasswordDialog(uri)
                        return@launch
                    }
                    showOpenFailure(uri, msg)
                }
                return@launch
            }

            binding.pageIndicatorTop.text = fileName
            binding.pdfPagesView.setProvider(this@PdfViewerActivity)
            binding.pdfPagesView.post {
                binding.pdfPagesView.paddingTop = binding.topBar.height.toFloat()
                binding.pdfPagesView.paddingBottom = binding.bottomBar.height.toFloat()
            }
            updatePageIndicator(0)
            binding.progressOverlay.isVisible = false
            setupBottomBar(currentFile!!)
            recordViewedDocument()
            goImmersive()
        }
    }

    private fun openAndMeasure(uri: Uri) {
        val tempFile = File(cacheDir, "view_${System.nanoTime()}.pdf")
        try {
            val input = contentResolver.openInputStream(uri) ?: throw IllegalStateException("Cannot read file")
            input.use { stream ->
                FileOutputStream(tempFile).use { output -> stream.copyTo(output) }
            }
        } catch (e: SecurityException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException("Cannot read file: ${e.message}", e)
        }

        if (tempFile.length() == 0L) {
            tempFile.delete()
            throw IllegalStateException("File is empty")
        }
        if (tempFile.length() > MAX_FILE_BYTES) {
            val size = FileSaveManager.formatSize(tempFile.length())
            tempFile.delete()
            throw IllegalStateException("File too large to preview ($size)")
        }

        currentFile = tempFile
        try {
            fd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(fd!!)
        } catch (e: SecurityException) {
            throw e
        } catch (e: Exception) {
            val msg = e.message ?: ""
            if (msg.contains("password", true) || msg.contains("encrypt", true) || msg.contains("security", true)) {
                throw SecurityException("Password required")
            }
            // Try PDFBox as fallback for some PDFs
            try {
                val doc = PDDocument.load(tempFile)
                if (doc.isEncrypted) {
                    doc.close()
                    throw SecurityException("Password required")
                }
                doc.close()
            } catch (e2: SecurityException) {
                throw e2
            } catch (_: Exception) {}
            throw e
        }
        pageCount = renderer!!.pageCount
        if (pageCount == 0) throw IllegalStateException("Empty PDF")

        pageAspects = FloatArray(pageCount)
        for (i in 0 until pageCount) {
            val page = renderer!!.openPage(i)
            pageAspects[i] = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.4f
            page.close()
        }

        fileName = intent?.getStringExtra("file_name") ?: FileSaveManager.getFileName(this, uri, "PDF")
        ErrorHandler.log("PdfViewer", "Opened: $fileName, $pageCount pages, ${FileSaveManager.formatSize(tempFile.length())}")
    }

    // ---- PdfPagesView.PageProvider ----

    override fun aspectOf(index: Int): Float =
        if (index in pageAspects.indices) pageAspects[index] else 1.4f

    override fun cachedBitmap(index: Int): Bitmap? = bitmapCache.get(index)

    override fun requestBitmap(index: Int, widthPx: Int) {
        synchronized(inFlight) {
            if (!inFlight.add(index)) return
        }
        lifecycleScope.launch {
            val bitmap = withContext(renderDispatcher) { renderPage(index, widthPx) }
            synchronized(inFlight) { inFlight.remove(index) }
            if (bitmap != null) {
                bitmapCache.put(index, bitmap)
            }
            binding.pdfPagesView.onPageBitmapReady(index)
        }
    }

    override fun onVisiblePageChanged(index: Int) {
        updatePageIndicator(index)
    }

    private fun renderPage(index: Int, targetW: Int): Bitmap? {
        val r = renderer ?: return null
        if (index < 0 || index >= pageCount) return null
        val width = if (targetW > 0) targetW else resources.displayMetrics.widthPixels
        return renderPageAt(r, index, width)
    }

    private fun renderPageAt(r: PdfRenderer, index: Int, targetW: Int): Bitmap? {
        var page: PdfRenderer.Page? = null
        try {
            page = r.openPage(index)
            val scale = targetW.toFloat() / page.width
            val w = targetW
            val h = (page.height * scale).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            return bitmap
        } catch (oom: OutOfMemoryError) {
            ErrorHandler.logError("renderPage_$index OOM", oom)
            return try {
                if (targetW > 600) renderPageAt(r, index, targetW / 2) else null
            } catch (e: Throwable) {
                ErrorHandler.logError("renderPage_$index fallback", e)
                null
            }
        } catch (e: Exception) {
            ErrorHandler.logError("renderPage_$index", e)
            return null
        } finally {
            try { page?.close() } catch (_: Exception) {}
        }
    }

    private fun showPasswordDialog(uri: Uri) {
        val input = EditText(this).apply {
            hint = "Enter PDF password"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle("Password Required")
            .setMessage("This PDF is password-protected")
            .setView(input)
            .setPositiveButton("Open") { _, _ ->
                val password = input.text.toString()
                if (password.isBlank()) {
                    showPasswordDialog(uri)
                    return@setPositiveButton
                }
                decryptAndOpen(uri, password)
            }
            .setNegativeButton("Cancel") { _, _ -> finish() }
            .setCancelable(false)
            .show()
    }

    /** Shown when neither PdfRenderer nor the PDFBox fallback can open the file. */
    private fun showOpenFailure(uri: Uri, message: String) {
        binding.progressOverlay.isVisible = false
        AlertDialog.Builder(this)
            .setTitle("Couldn't open this file")
            .setMessage(
                "$message\n\nIf the file is not really a PDF, you can open it with another app."
            )
            .setPositiveButton("Open with another app") { _, _ ->
                openWithAnotherApp(uri)
                finish()
            }
            .setNegativeButton("Close") { _, _ -> finish() }
            .setCancelable(false)
            .show()
    }

    private fun openWithAnotherApp(uri: Uri) {
        runCatching {
            val mime = contentResolver.getType(uri)
                ?: com.doczis.app.util.ViewerRouter.mimeTypeFor(fileName)
            val view = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(view, "Open with"))
        }.onFailure {
            Toast.makeText(this, "No other app can open this file", Toast.LENGTH_SHORT).show()
        }
    }

    private fun decryptAndOpen(uri: Uri, password: String) {
        binding.progressOverlay.isVisible = true
        lifecycleScope.launch {
            try {
                val decryptedFile = withContext(renderDispatcher) { decryptPdf(uri, password) }
                currentFile = decryptedFile
                originalUri = uri
                fileName = FileSaveManager.getFileName(this@PdfViewerActivity, uri, "PDF")
                try {
                    cleanupRenderer()
                } catch (_: Exception) {}
                withContext(renderDispatcher) {
                    fd = ParcelFileDescriptor.open(decryptedFile, ParcelFileDescriptor.MODE_READ_ONLY)
                    try {
                        renderer = PdfRenderer(fd!!)
                    } catch (e: Exception) {
                        throw e
                    }
                    pageCount = renderer!!.pageCount
                    if (pageCount == 0) throw IllegalStateException("Empty PDF")
                    pageAspects = FloatArray(pageCount)
                    for (i in 0 until pageCount) {
                        val page = renderer!!.openPage(i)
                        pageAspects[i] = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.4f
                        page.close()
                    }
                }
                binding.pageIndicatorTop.text = fileName
                binding.pdfPagesView.setProvider(this@PdfViewerActivity)
                binding.pdfPagesView.post {
                    binding.pdfPagesView.paddingTop = binding.topBar.height.toFloat()
                    binding.pdfPagesView.paddingBottom = binding.bottomBar.height.toFloat()
                }
                updatePageIndicator(0)
                binding.progressOverlay.isVisible = false
                setupBottomBar(decryptedFile)
                recordViewedDocument()
                goImmersive()
            } catch (e: Exception) {
                binding.progressOverlay.isVisible = false
                ErrorHandler.logError("decryptPdf", e)
                val wrongPassword = e.message?.contains("password", true) == true
                val msg = if (wrongPassword) "Incorrect password" else "Could not open: ${e.message}"
                if (wrongPassword) {
                    Toast.makeText(this@PdfViewerActivity, msg, Toast.LENGTH_LONG).show()
                    showPasswordDialog(uri)
                } else {
                    showOpenFailure(uri, msg)
                }
            }
        }
    }

    private fun decryptPdf(uri: Uri, password: String): File {
        val tempFile = File(cacheDir, "decrypt_${System.nanoTime()}.pdf")
        try {
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output -> input.copyTo(output) }
            } ?: throw Exception("Cannot read file")
        } catch (e: Exception) {
            throw Exception("Cannot read file", e)
        }

        val doc = PDDocument.load(tempFile, password)
        doc.setAllSecurityToBeRemoved(true)
        doc.save(tempFile)
        doc.close()
        return tempFile
    }

    private fun recordViewedDocument() {
        val source = originalUri ?: return
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    val path = DocumentAccess.readablePathFor(this@PdfViewerActivity, source, fileName)
                        ?: return@runCatching
                    val size = currentFile?.length() ?: 0L
                    (application as DoczisApp).fileRepository.recordViewedFile(fileName, path, size)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cleanup()
    }

    private fun cleanupRenderer() {
        try { renderer?.close() } catch (_: Exception) {}
        renderer = null
        try { fd?.close() } catch (_: Exception) {}
        fd = null
    }

    private fun cleanup() {
        cleanupRenderer()
        synchronized(inFlight) { inFlight.clear() }
        bitmapCache.evictAll()
        try { renderDispatcher.close() } catch (_: Exception) {}
        try { currentFile?.delete() } catch (_: Exception) {}
        currentFile = null
    }

    private fun setupBottomBar(cachedFile: File) {
        binding.shareButton.setOnClickListener {
            val shareFile = currentFile ?: cachedFile
            val shareUri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", shareFile)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, shareUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share PDF"))
        }

        binding.toolsButton.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Tools")
                .setItems(arrayOf("Go to Page")) { _, which ->
                    when (which) {
                        0 -> goToPage()
                    }
                }
                .show()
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

        binding.aiButton.setOnClickListener {
            openAiAssistant()
        }
    }

    private fun goToPage() {
        val input = EditText(this).apply {
            hint = "Page (1-$pageCount)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        AlertDialog.Builder(this)
            .setTitle("Go to Page")
            .setView(input)
            .setPositiveButton("Go") { _, _ ->
                val pageNum = input.text.toString().toIntOrNull()
                if (pageNum == null || pageNum < 1 || pageNum > pageCount) {
                    Toast.makeText(this@PdfViewerActivity, "Enter a number between 1 and $pageCount", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                binding.pdfPagesView.scrollToPage(pageNum - 1)
                updatePageIndicator(pageNum - 1)
            }
            .setNegativeButton("Cancel", null)
            .show()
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
                        binding.pageIndicatorTop.text = fileName
                        Toast.makeText(this@PdfViewerActivity, "Renamed", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this@PdfViewerActivity, "Rename failed", Toast.LENGTH_SHORT).show()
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
                    FileSaveManager.saveToDownloads(this@PdfViewerActivity, file, fileName)
                }
                NotificationHelper.showFileSavedNotification(this@PdfViewerActivity, "Save", fileName, file.absolutePath)
                Toast.makeText(this@PdfViewerActivity, "Saved to Downloads/Doczis/$fileName", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(this@PdfViewerActivity, ErrorHandler.handleSaveError(this@PdfViewerActivity, e), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showDetails() {
        val file = currentFile ?: return
        val size = FileSaveManager.formatSize(file.length())
        val path = originalUri?.toString() ?: file.absolutePath
        val info = buildString {
            append("Name: $fileName\n")
            append("Type: PDF\n")
            append("Pages: $pageCount\n")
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
            setTitle("Delete PDF")
            setMessage("Delete \"$fileName\"?")
            setPositiveButton("Delete") { _, _ ->
                file.delete()
                Toast.makeText(this@PdfViewerActivity, "Deleted", Toast.LENGTH_SHORT).show()
                finish()
            }
            setNegativeButton("Cancel", null)
        }.show()
    }

    private fun updatePageIndicator(currentIndex: Int) {
        val page = (currentIndex + 1).coerceIn(1, pageCount.coerceAtLeast(1))
        binding.pageIndicatorRight.text = "$page / $pageCount"
    }

    private var uiVisible = true
    private fun toggleUI() {
        uiVisible = !uiVisible
        val vis = if (uiVisible) android.view.View.VISIBLE else android.view.View.GONE
        binding.topBar.visibility = vis
        binding.bottomBar.visibility = vis
        binding.pageIndicatorRight.visibility = vis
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

    private fun openAiAssistant() {
        val intent = Intent(this, com.doczis.app.MainActivity::class.java).apply {
            putExtra("open_ai_assistant", true)
            currentFile?.let { file ->
                val uri = FileProvider.getUriForFile(
                    this@PdfViewerActivity,
                    "${packageName}.fileprovider",
                    file
                )
                putExtra("document_uri", uri.toString())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        startActivity(intent)
    }

    private companion object {
        const val MAX_FILE_BYTES = 500L * 1024 * 1024
        fun cacheSizeBytes(): Int =
            (Runtime.getRuntime().maxMemory() / 8).toInt().coerceAtLeast(8 * 1024 * 1024)
    }
}
