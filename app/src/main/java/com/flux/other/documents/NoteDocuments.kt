package com.flux.other.documents

import com.flux.other.shared.Constants
import com.flux.other.shared.getFileName
import com.flux.other.shared.getOrCreateDirectory
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStream
import java.nio.charset.CharacterCodingException
import java.util.UUID
import kotlin.math.roundToInt

internal class UnsupportedDocument : IOException()

internal object NoteDocuments {
    private val filePattern = Regex("""[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}\.(pdf|txt|doc|docx|odt|rtf)""")

    fun fileName(destination: String): String? {
        val prefix = Constants.File.FLUX_DOCUMENTS + "/"
        if (!destination.startsWith(prefix)) return null
        return destination.removePrefix(prefix).takeIf(filePattern::matches)
    }

    suspend fun attach(context: Context, root: Uri, source: Uri): String {
        val resolver = context.contentResolver
        val name = getFileName(context, source)?.replace(Regex("""[\p{Cc}]"""), " ")
            ?.takeIf { it.isNotBlank() } ?: throw IOException()
        val flux = getOrCreateDirectory(context, root, Constants.File.FLUX) ?: throw IOException()
        val documents = flux.findFile(Constants.File.FLUX_DOCUMENTS)
            ?: flux.createDirectory(Constants.File.FLUX_DOCUMENTS) ?: throw IOException()
        val stream = resolver.openInputStream(source) ?: throw IOException()
        return stream.buffered().use { input ->
            val type = OfficeDocuments.type(input, name, resolver.getType(source))
            val mime = OfficeDocuments.mime(type)
            val id = "${UUID.randomUUID()}.$type"
            val copy = documents.createFile(mime, id) ?: throw IOException()
            try {
                val actualName = copy.name?.takeIf(filePattern::matches) ?: throw IOException()
                val output = resolver.openOutputStream(copy.uri) ?: throw IOException()
                output.use {
                    if (type != "txt") {
                        var bytes = 0L
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            bytes += count
                            OfficeDocuments.checkSize(type, bytes)
                            it.write(buffer, 0, count)
                        }
                    } else {
                        copyText(input, it)
                    }
                }
                if (OfficeDocuments.supports(actualName)) {
                    OfficeDocuments.render(context, copy.uri, actualName, preview = true)
                } else if (type == "pdf") {
                    try {
                        withPdf(context, copy.uri) { if (it.pageCount == 0) throw UnsupportedDocument() }
                    } catch (_: SecurityException) {
                        throw UnsupportedDocument()
                    }
                }
                currentCoroutineContext().ensureActive()
                val label = buildString {
                    for (char in name) {
                        if (char in "\\[]*_<>~&`") append('\\')
                        append(char)
                    }
                }
                "[$label](" + Constants.File.FLUX_DOCUMENTS + "/$actualName)"
            } catch (failure: Exception) {
                copy.delete()
                throw failure
            }
        }
    }

    // Validate the entire stream, including files reported as application/octet-stream.
    // Normalize BOM-marked UTF-16 scripts and UTF-8 text to a single reader encoding.
    private suspend fun copyText(input: BufferedInputStream, output: OutputStream) = withContext(Dispatchers.IO) {
        input.mark(3)
        val a = input.read()
        val b = input.read()
        val c = input.read()
        input.reset()
        val charset = when {
            a == 0xff && b == 0xfe -> Charsets.UTF_16LE
            a == 0xfe && b == 0xff -> Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }
        if (charset != Charsets.UTF_8) repeat(2) { input.read() }
        else if (a == 0xef && b == 0xbb && c == 0xbf) repeat(3) { input.read() }

        val reader = InputStreamReader(input, charset.newDecoder())
        val writer = output.bufferedWriter()
        val buffer = CharArray(8192)
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = reader.read(buffer)
                if (count == -1) break
                for (i in 0 until count) {
                    if (buffer[i].isISOControl() && buffer[i] !in "\n\r\t\u000c") {
                        throw UnsupportedDocument()
                    }
                }
                writer.write(buffer, 0, count)
            }
            writer.flush()
        } catch (_: CharacterCodingException) {
            throw UnsupportedDocument()
        }
    }

    fun resolve(context: Context, root: Uri, name: String): Uri {
        require(filePattern.matches(name))
        return DocumentFile.fromTreeUri(context, root)
            ?.findFile(Constants.File.FLUX)
            ?.findFile(Constants.File.FLUX_DOCUMENTS)
            ?.findFile(name)?.uri ?: throw IOException()
    }

    // Some cloud providers return pipes. PdfRenderer needs a seekable descriptor.
    private fun <T> withPdf(context: Context, uri: Uri, block: (PdfRenderer) -> T): T {
        val descriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: throw IOException()
        descriptor.use {
            if (it.statSize >= 0) return PdfRenderer(it).use(block)
            val cache = File.createTempFile("note-", ".pdf", context.cacheDir)
            try {
                ParcelFileDescriptor.AutoCloseInputStream(it).use { input ->
                    cache.outputStream().use { output -> input.copyTo(output) }
                }
                return ParcelFileDescriptor.open(cache, ParcelFileDescriptor.MODE_READ_ONLY).use { local ->
                    PdfRenderer(local).use(block)
                }
            } finally {
                cache.delete()
            }
        }
    }

    data class Page(val bitmap: Bitmap, val count: Int)

    fun page(context: Context, uri: Uri, index: Int, maxSide: Int): Page =
        withPdf(context, uri) { pdf ->
            require(index in 0 until pdf.pageCount)
            pdf.openPage(index).use { page ->
                val scale = maxSide.toFloat() / maxOf(page.width, page.height)
                val bitmap = createBitmap(
                    (page.width * scale).roundToInt().coerceAtLeast(1),
                    (page.height * scale).roundToInt().coerceAtLeast(1)
                )
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                Page(bitmap, pdf.pageCount)
            }
        }
}
