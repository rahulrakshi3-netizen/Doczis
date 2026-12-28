package com.doczis.app.util

import com.doczis.app.ui.imageviewer.ImageViewerActivity
import com.doczis.app.ui.officeviewer.OfficeViewerActivity
import com.doczis.app.ui.pdfviewer.PdfViewerActivity

/**
 * Picks the right in-app viewer activity for a given file name.
 *
 * Routing is extension based on purpose: file providers are inconsistent about
 * MIME types (MIUI, Gmail and some cloud apps report .xlsx/.docx as
 * "application/octet-stream"), so the extension is the only reliable signal.
 */
object ViewerRouter {

    private val OFFICE_EXTENSIONS = listOf("docx", "pptx", "xlsx", "doc", "ppt", "xls")
    private val IMAGE_EXTENSIONS = listOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif")

    /** Returns the activity that opens this file, or null when it is not supported. */
    fun viewerFor(fileName: String): Class<*>? {
        val name = fileName.lowercase()
        return when {
            name.endsWith(".pdf") -> PdfViewerActivity::class.java
            OFFICE_EXTENSIONS.any { name.endsWith(".$it") } -> OfficeViewerActivity::class.java
            IMAGE_EXTENSIONS.any { name.endsWith(".$it") } -> ImageViewerActivity::class.java
            else -> null
        }
    }

    fun isSupported(fileName: String): Boolean = viewerFor(fileName) != null

    /** Best-effort MIME type for an outgoing VIEW intent. */
    fun mimeTypeFor(fileName: String): String {
        val name = fileName.lowercase()
        return when {
            name.endsWith(".pdf") -> "application/pdf"
            name.endsWith(".docx") ->
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            name.endsWith(".pptx") ->
                "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            name.endsWith(".xlsx") ->
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            name.endsWith(".doc") -> "application/msword"
            name.endsWith(".ppt") -> "application/vnd.ms-powerpoint"
            name.endsWith(".xls") -> "application/vnd.ms-excel"
            name.endsWith(".png") -> "image/png"
            name.endsWith(".gif") -> "image/gif"
            name.endsWith(".webp") -> "image/webp"
            name.endsWith(".bmp") -> "image/bmp"
            name.endsWith(".heic") || name.endsWith(".heif") -> "image/heic"
            IMAGE_EXTENSIONS.any { name.endsWith(".$it") } -> "image/jpeg"
            else -> "application/octet-stream"
        }
    }

    /** Human readable list used in error messages. */
    const val SUPPORTED_HINT = "PDF, DOCX, PPTX, XLSX (plus images)"
}
