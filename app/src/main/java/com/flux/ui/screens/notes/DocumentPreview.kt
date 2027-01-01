package com.flux.ui.screens.notes

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.core.net.toUri
import com.flux.R
import com.flux.other.documents.NoteDocuments
import com.flux.other.documents.OfficeDocuments
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException

internal class DocumentPreview(
    private val scope: CoroutineScope,
    private val reader: () -> WebView?,
    private val root: () -> String?,
    private val allowed: (String, String) -> Boolean
) {
    // Keep native PDF rendering and the temporary compressed bitmap bounded per reader.
    private val renderSlot = Semaphore(1)

    @JavascriptInterface
    fun request(token: String, file: String, slot: Int, page: Int) {
        scope.launch {
            val view = reader() ?: return@launch
            if (!allowed(token, file) || slot < 0 || page < 0) return@launch
            val storage = root()
            val result = renderSlot.withPermit {
                if (!allowed(token, file) || storage != root()) return@launch
                try {
                    withContext(Dispatchers.IO) {
                        preview(view.context, storage ?: throw IOException(), file, page)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    JSONObject().put("error", view.context.getString(R.string.note_document_unavailable))
                }
            }
            if (reader() === view && allowed(token, file) && storage == root()) {
                val key = JSONObject.quote("$token/$file")
                view.evaluateJavascript("window.showDocumentPage?.($key, $slot, $page, $result)", null)
            }
        }
    }

    private fun preview(context: Context, root: String, file: String, page: Int): JSONObject {
        val uri = NoteDocuments.resolve(context, root.toUri(), file)
        val result = JSONObject()
        if (OfficeDocuments.supports(file)) {
            result.put("document", OfficeDocuments.render(context, uri, file, preview = true))
        } else if (file.endsWith(".pdf")) {
            val (bitmap, count) = NoteDocuments.page(context, uri, page, maxSide = 1440)
            try {
                val bytes = ByteArrayOutputStream()
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, bytes)) throw IOException()
                result.put("image", Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP))
                result.put("count", count)
            } finally {
                bitmap.recycle()
            }
        } else {
            val stream = context.contentResolver.openInputStream(uri) ?: throw IOException()
            val excerpt = stream.bufferedReader().use { reader ->
                val buffer = CharArray(601)
                var size = 0
                while (size < buffer.size) {
                    val read = reader.read(buffer, size, buffer.size - size)
                    if (read < 0) break
                    size += read
                }
                String(buffer, 0, size)
            }
            val visible = excerpt.take(600).lineSequence().take(8).joinToString("\n")
            result.put("text", if (visible.length < excerpt.length) visible.trimEnd() + "…" else visible)
        }
        return result
    }
}

internal fun WebView.initializeDocuments() {
    val labels = JSONObject()
        .put("expand", context.getString(R.string.note_document_expand))
        .put("previous", context.getString(R.string.note_document_previous))
        .put("next", context.getString(R.string.note_document_next))
        .put("retry", context.getString(R.string.retry))
    evaluateJavascript("window.initializeDocuments?.($labels)", null)
}
