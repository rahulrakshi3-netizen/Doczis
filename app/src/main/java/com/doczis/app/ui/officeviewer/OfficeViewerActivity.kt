package com.doczis.app.ui.officeviewer

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Log
import android.view.WindowManager
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.webkit.WebViewAssetLoader
import com.doczis.app.BuildConfig
import com.doczis.app.DoczisApp
import com.doczis.app.databinding.ActivityOfficeViewerBinding
import com.doczis.app.util.DocumentAccess
import com.doczis.app.util.ErrorHandler
import com.doczis.app.util.FileSaveManager
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * In-app viewer for Office documents.
 *
 * Renders OOXML formats (.docx / .pptx / .xlsx) fully offline by loading bundled
 * JavaScript renderers inside a [WebView]. Legacy binary formats (.doc / .ppt / .xls)
 * are not supported by the renderers and are handed off to another installed app.
 *
 * The document bytes are streamed to the WebView through a [WebViewAssetLoader]
 * path handler so the page and the file share a single secure origin
 * (https://appassets.androidplatform.net). No network access is used.
 */
class OfficeViewerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOfficeViewerBinding
    private var documentUri: Uri? = null
    private var renderFinished = false
    private var slideshowActive = false
    private val tag = "OfficeViewer"

    /** Back exits the slideshow first, and only then leaves the document. */
    private val exitSlideshowCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            binding.webView.evaluateJavascript(
                "window.DoczisPptx && window.DoczisPptx.exitSlideshow && window.DoczisPptx.exitSlideshow();",
                null
            )
        }
    }

    private val renderTimeout = Runnable {
        if (!renderFinished) {
            showError("This document took too long to render. Try opening it with another app.")
        }
    }

    private val assetLoader: WebViewAssetLoader by lazy {
        WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .addPathHandler("/doc/", DocumentPathHandler())
            .build()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOfficeViewerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.openWithButton.setOnClickListener { openWithAnotherApp() }
        onBackPressedDispatcher.addCallback(this, exitSlideshowCallback)

        val uri = intent?.data ?: intent?.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        if (uri == null) {
            showError("No file selected")
            return
        }
        documentUri = uri

        val name = intent?.getStringExtra("file_name") ?: FileSaveManager.getFileName(this, uri, "document")
        binding.toolbar.title = name

        val extension = name.substringAfterLast('.', "").lowercase()
        val viewerType = when (extension) {
            "docx" -> "docx"
            "pptx" -> "pptx"
            "xlsx", "xls" -> "xlsx"
            else -> null
        }

        if (viewerType == null) {
            showError(
                "In-app preview supports .docx, .pptx and .xlsx/.xls files.\n\n" +
                    "The .$extension format can be opened with another app."
            )
            return
        }

        val size = queryFileSize(uri)
        if (size > MAX_PREVIEW_BYTES) {
            showError(
                "This file is too large to preview (${FileSaveManager.formatSize(size)}).\n\n" +
                    "Open it with another app instead."
            )
            return
        }

        recordViewedDocument(name, uri, size)

        setupWebView(viewerType)
    }

    /**
     * Office files are view-only in this app, so any time one is opened it is
     * recorded into the Documents list (it also lands under the docx/pptx filter).
     */
    private fun recordViewedDocument(name: String, uri: Uri, size: Long) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    val path = DocumentAccess.readablePathFor(this@OfficeViewerActivity, uri, name)
                        ?: return@runCatching
                    (application as DoczisApp).fileRepository.recordViewedFile(name, path, size)
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView(viewerType: String) {
        binding.loadingBar.isVisible = true
        binding.webView.isVisible = true

        val webSettings = binding.webView.settings
        webSettings.javaScriptEnabled = true
        webSettings.domStorageEnabled = true
        webSettings.allowFileAccess = false
        webSettings.allowContentAccess = false
        webSettings.builtInZoomControls = true
        webSettings.displayZoomControls = false
        webSettings.setSupportZoom(true)
        webSettings.loadWithOverviewMode = true
        webSettings.useWideViewPort = true

        binding.webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val url = request?.url ?: return null
                if (url.host != ASSET_HOST) {
                    // Hard block: the viewer is fully offline and must never reach the network.
                    return WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), null)
                }
                return assetLoader.shouldInterceptRequest(url)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    showError("Could not load the document viewer.")
                }
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?
            ): Boolean {
                showError("The viewer stopped unexpectedly. Try opening the file with another app.")
                return true
            }
        }

        if (BuildConfig.DEBUG) {
            binding.webView.webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                    Log.d(tag, "console: ${message.message()} @${message.lineNumber()}")
                    return true
                }
            }
        }

        binding.webView.addJavascriptInterface(object {
            @JavascriptInterface
            fun onRendered() {
                runOnUiThread {
                    renderFinished = true
                    binding.webView.removeCallbacks(renderTimeout)
                    binding.loadingBar.isVisible = false
                    binding.webView.isVisible = true
                }
            }

            @JavascriptInterface
            fun onError(message: String) {
                runOnUiThread {
                    renderFinished = true
                    binding.webView.removeCallbacks(renderTimeout)
                    showError(message)
                }
            }

            @JavascriptInterface
            fun onSlideshowStarted() {
                runOnUiThread { setSlideshowChrome(true) }
            }

            @JavascriptInterface
            fun onSlideshowEnded() {
                runOnUiThread { setSlideshowChrome(false) }
            }
        }, "Android")

        binding.webView.loadUrl(
            "https://appassets.androidplatform.net/assets/office/viewer.html?type=$viewerType"
        )
        binding.webView.postDelayed(renderTimeout, RENDER_TIMEOUT_MS)
    }

    private fun queryFileSize(uri: Uri): Long {
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (index >= 0 && !cursor.isNull(index)) return cursor.getLong(index)
                }
            }
            -1L
        } catch (e: Exception) {
            -1L
        }
    }

    private fun showError(message: String) {
        binding.loadingBar.isVisible = false
        binding.webView.isVisible = false
        binding.errorText.text = message
        binding.errorContainer.isVisible = true
        binding.openWithButton.text = "Open with another app"
        binding.openWithButton.setOnClickListener { openWithAnotherApp() }
    }

    private fun openWithAnotherApp() {
        val uri = documentUri ?: return
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, contentResolver.getType(uri) ?: "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(Intent.createChooser(intent, "Open with"))
        } catch (e: Exception) {
            ErrorHandler.logError("officeViewerOpenWith", e)
        }
    }

    /**
     * While the PPTX slideshow is running the app bar and system bars are
     * hidden, giving the slide the whole screen. Tapping the slide is handled
     * inside the WebView; the Prev/Next overlay stays available as an option.
     */
    private fun setSlideshowChrome(slideshow: Boolean) {
        if (slideshowActive == slideshow) return
        slideshowActive = slideshow
        exitSlideshowCallback.isEnabled = slideshow
        binding.toolbar.isVisible = !slideshow

        val controller = WindowInsetsControllerCompat(window, window.decorView)
        if (slideshow) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onDestroy() {
        binding.webView.removeCallbacks(renderTimeout)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        binding.webView.destroy()
        super.onDestroy()
    }

    private inner class DocumentPathHandler : WebViewAssetLoader.PathHandler {
        override fun handle(path: String): WebResourceResponse? {
            val uri = documentUri ?: return null
            return try {
                val stream: InputStream = contentResolver.openInputStream(uri) ?: return null
                WebResourceResponse(
                    "application/octet-stream",
                    null,
                    200,
                    "OK",
                    mapOf("Cache-Control" to "no-store"),
                    stream
                )
            } catch (e: Exception) {
                ErrorHandler.logError("officeViewerServe", e)
                null
            }
        }
    }

    private companion object {
        const val MAX_PREVIEW_BYTES = 40L * 1024 * 1024
        const val RENDER_TIMEOUT_MS = 25_000L
        const val ASSET_HOST = "appassets.androidplatform.net"
    }
}
