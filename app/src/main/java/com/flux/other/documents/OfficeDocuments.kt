package com.flux.other.documents

import android.content.Context
import android.net.Uri
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipException
import java.util.zip.ZipFile
import org.xmlpull.v1.XmlPullParserException

internal object OfficeDocuments {
    private const val MAX_PACKAGE = 64 * 1024 * 1024
    private const val MAX_RTF = 16 * 1024 * 1024
    private val types = mapOf(
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "odt" to "application/vnd.oasis.opendocument.text",
        "rtf" to "application/rtf",
    )

    fun supports(file: String) = file.substringAfterLast('.') in types

    fun type(input: BufferedInputStream, name: String, mime: String?): String {
        input.mark(8)
        val header = ByteArray(8)
        for (i in header.indices) {
            val byte = input.read()
            if (byte < 0) break
            header[i] = byte.toByte()
        }
        input.reset()
        val signature = header.toString(Charsets.ISO_8859_1)
        if (signature.startsWith("%PDF-")) return "pdf"
        if (signature.startsWith("{\\rtf")) return "rtf"
        if (WordCompoundFile.hasSignature(header)) return "doc"
        val extension = name.substringAfterLast('.', "").lowercase()
        if (signature.startsWith("PK\u0003\u0004")) {
            return when {
                (extension == "docx") || (extension == "odt") -> extension
                mime == types["docx"] -> "docx"
                mime == types["odt"] -> "odt"
                else -> throw UnsupportedDocument()
            }
        }
        if (extension in types || extension == "pdf" || mime == "application/pdf" || mime in types.values) {
            throw UnsupportedDocument()
        }
        return "txt"
    }

    fun mime(type: String): String = when (type) {
        "pdf" -> "application/pdf"
        "txt" -> "text/plain"
        else -> types.getValue(type)
    }

    fun checkSize(type: String, bytes: Long) {
        if (type in types && bytes > (if (type == "rtf") MAX_RTF else MAX_PACKAGE)) {
            throw UnsupportedDocument()
        }
    }

    fun render(context: Context, uri: Uri, file: String, preview: Boolean): String {
        val wordPage = preview && (file.endsWith(".doc") || file.endsWith(".docx"))
        val html = DocumentHtml(preview, wordPage)
        val source = context.contentResolver.openInputStream(uri) ?: throw IOException()
        try {
            source.buffered().use { input ->
                if (file.endsWith(".rtf")) {
                    RtfReader(input, html).read()
                } else {
                    // Seekable local copy for both compound Word streams and ZIP entries.
                    val type = file.substringAfterLast('.')
                    val archive = File.createTempFile("note-office-", ".$type", context.cacheDir)
                    try {
                        archive.outputStream().use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            var size = 0L
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                size += count
                                checkSize(type, size)
                                output.write(buffer, 0, count)
                            }
                        }
                        if (type == "doc") {
                            LegacyWordReader(archive, html).read()
                        } else {
                            ZipFile(archive).use { zip ->
                                val reader = OfficeXmlReader(zip, html)
                                if (type == "docx") reader.readWord() else reader.readOpenDocument()
                            }
                        }
                    } finally {
                        archive.delete()
                    }
                }
            }
        } catch (_: XmlPullParserException) {
            throw UnsupportedDocument()
        } catch (_: ZipException) {
            throw UnsupportedDocument()
        }
        return html.finish()
    }
}
