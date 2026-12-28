package com.doczis.app.ui.imagetopdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.pdf.PdfDocument
import android.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.doczis.app.DoczisApp
import com.doczis.app.data.db.FileEntity
import com.doczis.app.databinding.FragmentImageToPdfBinding
import com.doczis.app.util.Debounce
import com.doczis.app.util.ErrorHandler
import com.doczis.app.util.FileSaveManager
import com.doczis.app.util.NotificationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ImageToPdfFragment : Fragment() {

    private var _binding: FragmentImageToPdfBinding? = null
    private val binding get() = _binding!!
    private var selectedImages = mutableListOf<Uri>()

    private val imagePicker = registerForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        selectedImages.clear()
        selectedImages.addAll(uris)
        binding.imageCount.text = "${selectedImages.size} image(s) selected"
        binding.createButton.isEnabled = selectedImages.isNotEmpty()
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentImageToPdfBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        binding.pickButton.setOnClickListener {
            if (Debounce.isDuplicate(it)) return@setOnClickListener
            imagePicker.launch("image/*")
        }
        binding.createButton.setOnClickListener {
            if (Debounce.isDuplicate(it)) return@setOnClickListener
            if (selectedImages.isNotEmpty()) createPdf()
        }
    }

    private fun createPdf() {
        val input = EditText(requireContext()).apply {
            setText("Doczis_Images.pdf")
            setSelection(0, 12)
        }
        AlertDialog.Builder(requireContext()).apply {
            setTitle("Save as")
            setView(input)
            setPositiveButton("Create") { _, _ ->
                var customName = input.text.toString().trim()
                if (customName.isBlank()) customName = "Doczis_Images.pdf"
                if (!customName.endsWith(".pdf", true)) customName += ".pdf"

                binding.createButton.isEnabled = false
                binding.progressBar.visibility = View.VISIBLE

                lifecycleScope.launch {
                    try {
                        val result = withContext(Dispatchers.IO) { generatePdf(selectedImages, customName) }
                        val app = requireActivity().application as DoczisApp
                        app.fileRepository.insert(
                            FileEntity(
                                fileName = result.first,
                                filePath = result.second,
                                fileSize = result.third,
                                toolType = "image_to_pdf"
                            )
                        )
                        NotificationHelper.showFileSavedNotification(requireContext(), "PDF Created", result.first, result.second)
                        Toast.makeText(requireContext(), "PDF saved: ${result.first}", Toast.LENGTH_LONG).show()
                        findNavController().navigateUp()
                    } catch (e: OutOfMemoryError) {
                        ErrorHandler.logError("imageToPdf OOM", e)
                        Toast.makeText(requireContext(), "Not enough memory to convert these images", Toast.LENGTH_LONG).show()
                    } catch (e: Exception) {
                        ErrorHandler.logError("imageToPdf", e)
                        Toast.makeText(requireContext(), "Error: ${e.message}", Toast.LENGTH_LONG).show()
                    } finally {
                        binding.createButton.isEnabled = true
                        binding.progressBar.visibility = View.GONE
                    }
                }
            }
            setNegativeButton("Cancel", null)
            show()
        }
    }

    private fun generatePdf(uris: List<Uri>, fileName: String): Triple<String, String, Long> {
        val document = PdfDocument()
        try {
            var pageNumber = 0
            for (uri in uris) {
                val original = decodeBitmapBounded(uri) ?: continue
                val bitmap = rotateForExif(uri, original)
                if (bitmap !== original) original.recycle()

                val isLandscape = bitmap.width >= bitmap.height
                val pageW = if (isLandscape) LANDSCAPE_W else PORTRAIT_W
                val pageH = if (isLandscape) LANDSCAPE_H else PORTRAIT_H

                pageNumber++
                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, pageNumber).create()
                val page = document.startPage(pageInfo)
                try {
                    val canvas = page.canvas
                    val scale = minOf(pageW.toFloat() / bitmap.width, pageH.toFloat() / bitmap.height)
                    val drawW = (bitmap.width * scale).toInt().coerceIn(1, pageW)
                    val drawH = (bitmap.height * scale).toInt().coerceIn(1, pageH)
                    val left = (pageW - drawW) / 2
                    val top = (pageH - drawH) / 2
                    val scaled = Bitmap.createScaledBitmap(bitmap, drawW, drawH, true)
                    canvas.drawBitmap(scaled, left.toFloat(), top.toFloat(), null)
                    if (scaled !== bitmap) scaled.recycle()
                } finally {
                    document.finishPage(page)
                }
                bitmap.recycle()
            }

            if (document.pages.isEmpty()) throw Exception("No valid images could be processed")
            val uri = FileSaveManager.savePdfDocumentToDownloads(requireContext(), document, fileName)
            val fileUri = uri.getOrThrow()
            val fileSize = try {
                val cursor = requireContext().contentResolver.query(fileUri, null, null, null, null)
                cursor?.use {
                    val sizeIdx = it.getColumnIndex(android.provider.OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && it.moveToFirst()) it.getLong(sizeIdx) else -1L
                } ?: -1L
            } catch (_: Exception) { -1L }
            return Triple(fileName, fileUri.toString(), fileSize)
        } finally {
            runCatching { document.close() }
        }
    }

    /**
     * Decodes an image, downsampling so the largest dimension never exceeds
     * [MAX_DECODE_DIM], which bounds peak memory regardless of the source size.
     */
    private fun decodeBitmapBounded(uri: Uri): Bitmap? {
        try {
            val bounds = requireContext().contentResolver.openInputStream(uri)?.use { input ->
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeStream(input, null, options)
                options
            } ?: return null
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var inSampleSize = 1
            while (bounds.outWidth / inSampleSize > MAX_DECODE_DIM ||
                bounds.outHeight / inSampleSize > MAX_DECODE_DIM
            ) {
                inSampleSize *= 2
            }

            return try {
                requireContext().contentResolver.openInputStream(uri)?.use { input ->
                    BitmapFactory.decodeStream(
                        input,
                        null,
                        BitmapFactory.Options().apply {
                            this.inSampleSize = inSampleSize
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                        }
                    )
                }
            } catch (oom: OutOfMemoryError) {
                ErrorHandler.logError("imageToPdf decode OOM", oom)
                requireContext().contentResolver.openInputStream(uri)?.use { input ->
                    BitmapFactory.decodeStream(
                        input,
                        null,
                        BitmapFactory.Options().apply {
                            inSampleSize = inSampleSize * 2
                            inPreferredConfig = Bitmap.Config.RGB_565
                        }
                    )
                }
            }
        } catch (e: Exception) {
            ErrorHandler.logError("imageToPdf decode", e)
            return null
        }
    }

    /** Applies EXIF rotation so phone photos are not drawn sideways. */
    private fun rotateForExif(uri: Uri, bitmap: Bitmap): Bitmap {
        return try {
            val rotation = requireContext().contentResolver.openInputStream(uri)?.use { input ->
                when (ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
            if (rotation == 0f || rotation % 360f == 0f) {
                bitmap
            } else {
                val matrix = Matrix().apply { postRotate(rotation) }
                val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                if (rotated == bitmap) bitmap else rotated
            }
        } catch (e: Exception) {
            ErrorHandler.logError("imageToPdf exif", e)
            bitmap
        }
    }

    private companion object {
        const val PORTRAIT_W = 1190
        const val PORTRAIT_H = 1684
        const val LANDSCAPE_W = 1684
        const val LANDSCAPE_H = 1190
        const val MAX_DECODE_DIM = 2048
    }
}