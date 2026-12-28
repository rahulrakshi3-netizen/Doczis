package com.doczis.app

import com.doczis.app.ui.imageviewer.ImageViewerActivity
import com.doczis.app.ui.officeviewer.OfficeViewerActivity
import com.doczis.app.ui.pdfviewer.PdfViewerActivity
import com.doczis.app.util.ViewerRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerRouterTest {

    @Test
    fun `pdf routes to the pdf viewer`() {
        assertEquals(PdfViewerActivity::class.java, ViewerRouter.viewerFor("report.pdf"))
        assertEquals(PdfViewerActivity::class.java, ViewerRouter.viewerFor("REPORT.PDF"))
    }

    @Test
    fun `word formats route to the office viewer`() {
        assertEquals(OfficeViewerActivity::class.java, ViewerRouter.viewerFor("notes.docx"))
        assertEquals(OfficeViewerActivity::class.java, ViewerRouter.viewerFor("legacy.doc"))
    }

    @Test
    fun `slide formats route to the office viewer`() {
        assertEquals(OfficeViewerActivity::class.java, ViewerRouter.viewerFor("deck.pptx"))
        assertEquals(OfficeViewerActivity::class.java, ViewerRouter.viewerFor("old.ppt"))
    }

    @Test
    fun `spreadsheet formats route to the office viewer`() {
        assertEquals(OfficeViewerActivity::class.java, ViewerRouter.viewerFor("expenses.xlsx"))
        assertEquals(OfficeViewerActivity::class.java, ViewerRouter.viewerFor("old.xls"))
    }

    @Test
    fun `image formats route to the image viewer`() {
        assertEquals(ImageViewerActivity::class.java, ViewerRouter.viewerFor("photo.jpg"))
        assertEquals(ImageViewerActivity::class.java, ViewerRouter.viewerFor("scan.jpeg"))
        assertEquals(ImageViewerActivity::class.java, ViewerRouter.viewerFor("shot.png"))
        assertEquals(ImageViewerActivity::class.java, ViewerRouter.viewerFor("anim.gif"))
        assertEquals(ImageViewerActivity::class.java, ViewerRouter.viewerFor("picture.webp"))
        assertEquals(ImageViewerActivity::class.java, ViewerRouter.viewerFor("phone.heic"))
    }

    @Test
    fun `names with spaces and dots still route`() {
        assertEquals(PdfViewerActivity::class.java, ViewerRouter.viewerFor("Duplicate_Receipt (7).pdf"))
        assertEquals(
            OfficeViewerActivity::class.java,
            ViewerRouter.viewerFor("payment pending list B sec.xlsx")
        )
    }

    @Test
    fun `unsupported and missing extensions return null`() {
        assertNull(ViewerRouter.viewerFor("notes.txt"))
        assertNull(ViewerRouter.viewerFor("archive.zip"))
        assertNull(ViewerRouter.viewerFor("no_extension"))
        assertNull(ViewerRouter.viewerFor(""))
        assertFalse(ViewerRouter.isSupported("data.csv"))
    }

    @Test
    fun `isSupported matches viewerFor`() {
        assertTrue(ViewerRouter.isSupported("a.pdf"))
        assertTrue(ViewerRouter.isSupported("a.docx"))
        assertTrue(ViewerRouter.isSupported("a.png"))
        assertFalse(ViewerRouter.isSupported("a.mp4"))
    }

    @Test
    fun `mime types are specific enough for other apps`() {
        assertEquals("application/pdf", ViewerRouter.mimeTypeFor("a.PDF"))
        assertEquals(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            ViewerRouter.mimeTypeFor("a.docx")
        )
        assertEquals(
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            ViewerRouter.mimeTypeFor("a.pptx")
        )
        assertEquals(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            ViewerRouter.mimeTypeFor("a.xlsx")
        )
        assertEquals("image/png", ViewerRouter.mimeTypeFor("a.png"))
        assertEquals("image/jpeg", ViewerRouter.mimeTypeFor("a.jpg"))
        assertEquals("application/octet-stream", ViewerRouter.mimeTypeFor("a.unknown"))
    }
}
