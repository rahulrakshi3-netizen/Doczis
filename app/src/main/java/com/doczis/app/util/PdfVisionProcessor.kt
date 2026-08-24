package com.doczis.app.util

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Base64
import com.doczis.app.ai.model.AiImage
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.rendering.PDFRenderer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PdfVisionProcessor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val documentProcessor: DocumentProcessor
) {

    data class ExtractionResult(
        val text: String,
        val usedOcrFallback: Boolean,
        val pageCount: Int
    )

    suspend fun extractTextSmart(
        uri: Uri,
        onProgress: suspend (String) -> Unit = {}
    ): ExtractionResult = withContext(Dispatchers.IO) {
        val textLayer = documentProcessor.extractText(uri)
        val pageCount = getPageCount(uri)

        if (!needsOcr(textLayer, pageCount)) {
            return@withContext ExtractionResult(textLayer.trim(), false, pageCount)
        }

        onProgress("No text layer found. Running on-device OCR…")
        val ocrText = ocrPages(uri, MAX_OCR_PAGES) { page, total ->
            onProgress("Reading page $page of $total with OCR…")
        }
        if (ocrText.isBlank()) {
            ExtractionResult(textLayer.trim(), false, pageCount)
        } else {
            ExtractionResult(ocrText.trim(), true, pageCount)
        }
    }

    suspend fun renderPagesForAi(uri: Uri, maxPages: Int = MAX_AI_IMAGES): List<AiImage> =
        withContext(Dispatchers.IO) {
            val images = mutableListOf<AiImage>()
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    PDDocument.load(stream).use { doc ->
                        val renderer = PDFRenderer(doc)
                        val count = minOf(maxPages, doc.numberOfPages)
                        for (i in 0 until count) {
                            renderPage(renderer, i)?.let { bitmap ->
                                bitmapToBase64Jpeg(bitmap)?.let { images.add(it) }
                                bitmap.recycle()
                            }
                        }
                    }
                }
            }
            images
        }

    private suspend fun ocrPages(
        uri: Uri,
        maxPages: Int,
        onProgress: suspend (Int, Int) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val sb = StringBuilder()
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                PDDocument.load(stream).use { doc ->
                    val renderer = PDFRenderer(doc)
                    val count = minOf(maxPages, doc.numberOfPages)
                    for (i in 0 until count) {
                        onProgress(i + 1, count)
                        val bitmap = renderPage(renderer, i) ?: continue
                        try {
                            val input = InputImage.fromBitmap(bitmap, 0)
                            val result = runCatching { recognizer.process(input).await() }
                                .getOrNull()
                            if (!result?.text.isNullOrBlank()) {
                                sb.append("\n[Page ").append(i + 1).append("]\n")
                                    .append(result!!.text).append('\n')
                            }
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }
            }
        } finally {
            recognizer.close()
        }
        sb.toString()
    }

    private fun getPageCount(uri: Uri): Int = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            PDDocument.load(stream).use { it.numberOfPages }
        } ?: 0
    }.getOrDefault(0)

    private fun needsOcr(text: String, pageCount: Int): Boolean {
        if (pageCount == 0) return false
        if (text.isBlank()) return true
        return text.length / pageCount < MIN_CHARS_PER_PAGE
    }

    private fun renderPage(renderer: PDFRenderer, index: Int): Bitmap? = runCatching {
        scaleDown(renderer.renderImageWithDPI(index, RENDER_DPI))
    }.getOrNull()

    private fun scaleDown(bitmap: Bitmap): Bitmap {
        if (bitmap.width <= MAX_BITMAP_WIDTH) return bitmap
        val ratio = MAX_BITMAP_WIDTH.toFloat() / bitmap.width
        val scaled = Bitmap.createScaledBitmap(
            bitmap,
            MAX_BITMAP_WIDTH,
            (bitmap.height * ratio).toInt(),
            true
        )
        if (scaled != bitmap) bitmap.recycle()
        return scaled
    }

    private fun bitmapToBase64Jpeg(bitmap: Bitmap): AiImage? = runCatching {
        val bytes = ByteArrayOutputStream().use { buffer ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, buffer)
            buffer.toByteArray()
        }
        if (bytes.size > MAX_IMAGE_BYTES) null
        else AiImage(MIME_JPEG, Base64.encodeToString(bytes, Base64.NO_WRAP))
    }.getOrNull()

    private companion object {
        const val MAX_OCR_PAGES = 10
        const val MAX_AI_IMAGES = 4
        const val MIN_CHARS_PER_PAGE = 100
        const val RENDER_DPI = 150f
        const val MAX_BITMAP_WIDTH = 1024
        const val JPEG_QUALITY = 80
        const val MAX_IMAGE_BYTES = 512 * 1024
        const val MIME_JPEG = "image/jpeg"
    }
}
