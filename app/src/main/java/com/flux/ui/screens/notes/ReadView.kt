package com.flux.ui.screens.notes

import android.annotation.SuppressLint
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebView.enableSlowWholeDocumentDraw
import android.webkit.WebViewClient
import androidx.compose.foundation.ScrollState
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.flux.R
import com.flux.other.shared.Constants
import com.flux.other.media.MediaCache
import com.flux.other.shared.rememberCustomTabsIntent
import com.flux.other.shared.toHexColor
import com.flux.ui.theme.FLUX_WEB_FONTS
import com.flux.ui.theme.FontResourceMap
import com.flux.ui.theme.toFontFaceCss
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class MarkdownStyles(
    val hexTextColor: String,
    val hexCodeBackgroundColor: String,
    val hexPreBackgroundColor: String,
    val hexQuoteBackgroundColor: String,
    val hexLinkColor: String,
    val hexBorderColor: String,
    val backgroundColor: Int,
    val fontFamilyCss: String,
    val fontFaceCss: String      // the generated @font-face block, empty string for SYSTEM
) {
    companion object {
        private val systemFallback =
            "-apple-system, BlinkMacSystemFont, \"Segoe UI\", Roboto, Helvetica, Arial, sans-serif"

        fun fromColorScheme(colorScheme: ColorScheme, fontNumber: Int) = MarkdownStyles(
            hexTextColor = colorScheme.onSurface.toArgb().toHexColor(),
            hexCodeBackgroundColor = colorScheme.surfaceVariant.toArgb().toHexColor(),
            hexPreBackgroundColor = colorScheme.surfaceVariant.toArgb().toHexColor(),
            hexQuoteBackgroundColor = colorScheme.secondaryContainer.toArgb().toHexColor(),
            hexLinkColor = colorScheme.primary.toArgb().toHexColor(),
            hexBorderColor = colorScheme.outline.toArgb().toHexColor(),
            backgroundColor = colorScheme.surfaceContainerLow.toArgb(),
            fontFamilyCss = FLUX_WEB_FONTS.getOrNull(fontNumber)?.let { "'${it.familyName}', $systemFallback" }
                ?: systemFallback,
            fontFaceCss = FLUX_WEB_FONTS.getOrNull(fontNumber)?.toFontFaceCss() ?: ""
        )
    }
}

@SuppressLint("SetJavaScriptEnabled", "FrequentlyChangingValue")
@Composable
fun ReadView(
    modifier: Modifier = Modifier,
    fontNumber: Int,
    html: String,
    rootUri: String?,
    scrollState: ScrollState,
    isAppInDarkMode: Boolean=false,
    onWebViewReady: (WebView)->Unit,
    onTaskToggle: ((String, Int, Boolean) -> Unit)? = null,
    documents: Map<String, String> = emptyMap(),
    documentToken: String? = null
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val markdownStyles = remember(colorScheme, fontNumber) { MarkdownStyles.fromColorScheme(colorScheme, fontNumber) }
    var template by rememberSaveable { mutableStateOf("") }
    val customTabsIntent = rememberCustomTabsIntent()
    val taskToggle by rememberUpdatedState(onTaskToggle)
    val load = remember { ReaderLoad() }
    val coroutineScope = rememberCoroutineScope()
    var webView by remember { mutableStateOf<WebView?>(null) }
    val currentRoot by rememberUpdatedState(rootUri)
    val currentDocuments by rememberUpdatedState(documents)
    val currentToken by rememberUpdatedState(documentToken)
    var expandedFile by rememberSaveable { mutableStateOf<String?>(null) }
    var expandedPage by rememberSaveable { mutableStateOf(0) }

    LaunchedEffect(documentToken, webView) {
        if (documentToken != null && documents.isNotEmpty()) webView?.initializeDocuments()
    }
    expandedFile?.let { file ->
        val title = documents[file]
        if (title != null && rootUri != null && documentToken != null) {
            DocumentReader(rootUri, file, title, expandedPage) { expandedFile = null }
        }
    }
    val diagramLabels = DiagramLabels(
        controls = stringResource(R.string.diagram_controls),
        zoomIn = stringResource(R.string.diagram_zoom_in),
        zoomOut = stringResource(R.string.diagram_zoom_out),
        fit = stringResource(R.string.diagram_fit)
    )
    val data = remember(html, markdownStyles, isAppInDarkMode, template, diagramLabels) {
        processHtml(html, markdownStyles, isAppInDarkMode, template, diagramLabels)
    }
    var imagesDir by remember { mutableStateOf<DocumentFile?>(null) }
    var audioDir by remember { mutableStateOf<DocumentFile?>(null) }
    var videosDir by remember { mutableStateOf<DocumentFile?>(null) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            template = try {
                context.assets.open("template.html").bufferedReader().use { it.readText() }
            } catch (e: Exception) {
                e.printStackTrace()
                ""
            }
        }
    }

    LaunchedEffect(scrollState.value) {
        val totalHeight = scrollState.maxValue
        val currentScrollPercent = when {
            totalHeight <= 0 -> 0f
            scrollState.value >= totalHeight -> 1f
            else -> (scrollState.value.toFloat() / totalHeight).coerceIn(0f, 1f)
        }

        webView?.evaluateJavascript(
            """
        (function() {
            const d = document.documentElement;
            const b = document.body;
            const maxHeight = Math.max(
                d.scrollHeight, d.offsetHeight, d.clientHeight,
                b.scrollHeight, b.offsetHeight
            );
            window.scrollTo({ 
                top: maxHeight * $currentScrollPercent, 
                behavior: 'auto' 
            });
        })();
        """.trimIndent(),
            null
        )
    }

    LaunchedEffect(rootUri) {
        if(rootUri!=null){
            withContext(Dispatchers.IO) {
                MediaCache.clearCaches()
                imagesDir = try {
                    DocumentFile.fromTreeUri(context.applicationContext, rootUri.toUri())
                        ?.findFile(Constants.File.FLUX)
                        ?.findFile(Constants.File.FLUX_IMAGES)
                } catch (_: Exception) {
                    null
                }
                audioDir = try {
                    DocumentFile.fromTreeUri(context.applicationContext, rootUri.toUri())
                        ?.findFile(Constants.File.FLUX)
                        ?.findFile(Constants.File.FLUX_AUDIO)
                } catch (_: Exception) {
                    null
                }
                videosDir = try {
                    DocumentFile.fromTreeUri(context.applicationContext, rootUri.toUri())
                        ?.findFile(Constants.File.FLUX)
                        ?.findFile(Constants.File.FLUX_VIDEOS)
                } catch (_: Exception) {
                    null
                }
                withContext(Dispatchers.Main) {
                    webView?.evaluateJavascript(
                        """
        (function() {
            if (handlers && typeof handlers.processMediaItems === 'function') {
                handlers.processMediaItems();
            }
        })();
        """.trimIndent(), null
                    )
                }
            }
        }
    }

    AndroidView(
        modifier = modifier.clipToBounds(),
        factory = {
            WebView(it).also { wv ->
                webView = wv
                onWebViewReady(wv)
            }.apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest
                    ): Boolean {
                        val uri = request.url
                        if (uri.scheme == "flux-document") {
                            val parts = uri.pathSegments
                            val page = parts.getOrNull(2)?.toIntOrNull()
                            if (request.isForMainFrame && request.hasGesture() && uri.host == "open" &&
                                parts.size == 3 && parts[0] == currentToken && parts[1] in currentDocuments &&
                                page != null && page >= 0
                            ) {
                                expandedFile = parts[1]
                                expandedPage = page
                            }
                            return true
                        }
                        if (uri.scheme == "flux-task") {
                            val parts = uri.pathSegments
                            val offset = parts.getOrNull(1)?.toIntOrNull()
                            val checked = parts.getOrNull(2)?.toBooleanStrictOrNull()
                            if (request.isForMainFrame && request.hasGesture() &&
                                uri.host == "toggle" && parts.size == 3 && offset != null && checked != null
                            ) {
                                taskToggle?.invoke(parts[0], offset, checked)
                            }
                            return true
                        }
                        return if (uri.scheme == "http" || uri.scheme == "https" && uri.host != "appassets.flux") {
                            customTabsIntent.launchUrl(it, uri)
                            true
                        } else {
                            false
                        }
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        if (currentToken != null && currentDocuments.isNotEmpty()) view.initializeDocuments()
                        val position = load.scrollPosition ?: return
                        val page = load.data
                        view.postVisualStateCallback(0L, object : WebView.VisualStateCallback() {
                            override fun onComplete(requestId: Long) {
                                if (load.data == page && load.scrollPosition == position) {
                                    view.scrollTo(position.first, position.second)
                                    load.scrollPosition = null
                                }
                            }
                        })
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest
                    ): WebResourceResponse? {
                        val url = request.url
                        if (url.scheme == "https" && url.host == "appassets.flux" &&
                            url.path?.startsWith("/fonts/") == true
                        ) {
                            val fileName = url.lastPathSegment.orEmpty()
                            val resId = FontResourceMap.byFileName[fileName]
                                ?: return super.shouldInterceptRequest(view, request)
                            return try {
                                val stream = context.resources.openRawResource(resId)
                                WebResourceResponse("font/ttf", null, stream)
                            } catch (_: Exception) {
                                super.shouldInterceptRequest(view, request)
                            }
                        }
                        return super.shouldInterceptRequest(view, request)
                    }
                }
                addJavascriptInterface(
                    DocumentPreview(coroutineScope, { webView }, { currentRoot }) { token, file ->
                        token == currentToken && file in currentDocuments
                    },
                    "noteDocuments"
                )
                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun processMedia(mediaName: String, id: String, mediaType: String) {
                            coroutineScope.launch(Dispatchers.IO) {
                                when (mediaType) {
                                    "image" -> {
                                        // Check cache first for images
                                        MediaCache.getImageUri(mediaName)?.let { uri ->
                                            updateImageInWebView(id, uri)
                                            return@launch
                                        }

                                        val file =
                                            imagesDir?.listFiles()?.find { it.name == mediaName }
                                        val uri = file?.uri?.toString().orEmpty()
                                        if (uri.isNotEmpty()) {
                                            MediaCache.cacheImageUri(mediaName, uri)
                                            updateImageInWebView(id, uri)
                                        }
                                    }

                                    "video" -> {
                                        val file =
                                            videosDir?.listFiles()?.find { it.name == mediaName }
                                        val uri = file?.uri ?: return@launch
                                        val uriString = uri.toString()

                                        // Get thumbnail from cache or generate new one
                                        val thumbnail =
                                            MediaCache.getVideoThumbnail(mediaName) ?: run {
                                                val newThumbnail =
                                                    MediaCache.generateVideoThumbnail(context, uri)
                                                if (newThumbnail.isNotEmpty()) {
                                                    MediaCache.cacheVideoThumbnail(
                                                        mediaName,
                                                        newThumbnail
                                                    )
                                                }
                                                newThumbnail
                                            }

                                        updateVideoInWebView(id, uriString, thumbnail)
                                    }

                                    "audio" -> {
                                        val file =
                                            audioDir?.listFiles()?.find { it.name == mediaName }
                                        val uri = file?.uri?.toString().orEmpty()
                                        if (uri.isNotEmpty()) {
                                            updateAudioInWebView(id, uri)
                                        }
                                    }
                                }
                            }
                        }

                        private suspend fun updateImageInWebView(id: String, uri: String) {
                            withContext(Dispatchers.Main) {
                                webView?.evaluateJavascript(
                                    """
                    (function() {
                        const img = document.querySelector('img[data-id="$id"]');
                        if (img) img.src = '$uri';
                    })();
                    """.trimIndent(), null
                                )
                            }
                        }

                        private suspend fun updateVideoInWebView(
                            id: String,
                            uri: String,
                            thumbnail: String
                        ) {
                            withContext(Dispatchers.Main) {
                                webView?.evaluateJavascript(
                                    """
                    (function() {
                        const video = document.querySelector('video[data-id="$id"]');
                        if (video) {
                            video.src = '$uri';
                            video.poster = '$thumbnail';
                        }
                    })();
                    """.trimIndent(), null
                                )
                            }
                        }

                        private suspend fun updateAudioInWebView(id: String, uri: String) {
                            withContext(Dispatchers.Main) {
                                webView?.evaluateJavascript(
                                    """
                    (function() {
                        const audio = document.querySelector('audio[data-id="$id"]');
                        if (audio) audio.src = '$uri';
                    })();
                    """.trimIndent(), null
                                )
                            }
                        }
                    },
                    "mediaPathHandler"
                )
                settings.allowFileAccess = true
                settings.allowContentAccess = true
                settings.allowFileAccessFromFileURLs = true
                settings.allowUniversalAccessFromFileURLs = true
                setLayerType(View.LAYER_TYPE_HARDWARE, null)
                settings.domStorageEnabled = true
                settings.javaScriptEnabled = true
                settings.loadsImagesAutomatically = true
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                settings.setSupportZoom(false)
                settings.builtInZoomControls = false
                settings.displayZoomControls = false
                settings.useWideViewPort = false
                settings.loadWithOverviewMode = false
                enableSlowWholeDocumentDraw()
            }
        },
        update = {
            it.setBackgroundColor(markdownStyles.backgroundColor)
            if (load.data == data && (documents.isEmpty() || load.root == rootUri)) return@AndroidView
            load.root = rootUri
            if (load.data != null && load.scrollPosition == null) {
                load.scrollPosition = it.scrollX to it.scrollY
            }
            load.data = data
            it.loadDataWithBaseURL(
                "file:///android_asset/",
                data,
                "text/html",
                "UTF-8",
                null
            )
        },
        onReset = {
            load.data = null
            load.scrollPosition = null
            it.clearHistory()
            it.stopLoading()
            it.destroy()
            webView = null
        })
}

private class ReaderLoad {
    var root: String? = null
    var data: String? = null
    var scrollPosition: Pair<Int, Int>? = null
}

private data class DiagramLabels(val controls: String, val zoomIn: String, val zoomOut: String, val fit: String)

private fun processHtml(
    html: String,
    markdownStyles: MarkdownStyles,
    isAppInDarkMode: Boolean,
    template: String,
    diagramLabels: DiagramLabels
): String {
    return template
        .replace("'{{DIAGRAM_CONTROLS}}'", JSONObject.quote(diagramLabels.controls))
        .replace("'{{DIAGRAM_ZOOM_IN}}'", JSONObject.quote(diagramLabels.zoomIn))
        .replace("'{{DIAGRAM_ZOOM_OUT}}'", JSONObject.quote(diagramLabels.zoomOut))
        .replace("'{{DIAGRAM_FIT}}'", JSONObject.quote(diagramLabels.fit))
        .replace("{{CONTENT}}", html)
        .replace("{{TEXT_COLOR}}", markdownStyles.hexTextColor)
        .replace("{{BACKGROUND_COLOR}}", markdownStyles.backgroundColor.toHexColor())
        .replace("{{CODE_BACKGROUND}}", markdownStyles.hexCodeBackgroundColor)
        .replace("{{PRE_BACKGROUND}}", markdownStyles.hexPreBackgroundColor)
        .replace("{{QUOTE_BACKGROUND}}", markdownStyles.hexQuoteBackgroundColor)
        .replace("{{LINK_COLOR}}", markdownStyles.hexLinkColor)
        .replace("{{BORDER_COLOR}}", markdownStyles.hexBorderColor)
        .replace("{{FONT_FACE_CSS}}", markdownStyles.fontFaceCss)
        .replace("{{FONT_FAMILY}}", markdownStyles.fontFamilyCss)
        .replace("{{COLOR_SCHEME}}", if (isAppInDarkMode) "dark" else "light")
}