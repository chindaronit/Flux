package com.flux.other.documents

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.core.text.htmlEncode
import java.io.ByteArrayOutputStream

internal data class DocumentStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val color: String? = null,
    val points: Int? = null,
    val alignment: String? = null,
) {
    fun css(): String = buildString {
        if (bold) append("font-weight:bold;")
        if (italic) append("font-style:italic;")
        if (underline || strike) {
            append("text-decoration:")
            if (underline) append(" underline")
            if (strike) append(" line-through")
            append(';')
        }
        if (color != null && color.length == 6 && color.all { it.digitToIntOrNull(16) != null }) {
            append("color:#$color;")
        }
        if (points != null) append("font-size:${points.coerceIn(9, 36)}pt;")
        when (alignment) {
            "left", "right", "center", "justify" -> append("text-align:$alignment;")
            "both" -> append("text-align:justify;")
        }
    }
}

// Only emit fixed markup and validated style values. Document text is always escaped.
internal class DocumentHtml(private val preview: Boolean, private val wordPage: Boolean = false) {
    private val output = StringBuilder()
    private var remaining = when {
        !preview -> 4_000_000
        wordPage -> 6000
        else -> 600
    }
    private var imageBudget = when {
        !preview -> 6_000_000
        wordPage -> 480_000
        else -> 96_000
    }
    private val blockLimit = if (wordPage) 100 else 8
    private var blocks = 0
    private var paragraph: String? = null
    private var truncated = false
    private val compactLimit get() = preview && (blocks >= blockLimit || remaining <= 0)
    val acceptsImage get() = !compactLimit && imageBudget > 0

    fun paragraph(style: DocumentStyle = DocumentStyle(), heading: Int = 0, prefix: String = "") {
        endParagraph()
        if (compactLimit) return
        val tag = if (heading in 1..6) "h$heading" else "p"
        paragraph = tag
        output.append("<$tag style=\"${style.css()}\">")
        if (prefix.isNotEmpty()) text(prefix)
    }

    fun endParagraph() {
        val tag = paragraph ?: return
        output.append("</$tag>")
        paragraph = null
        blocks++
        checkSize()
    }

    fun text(value: String, style: DocumentStyle = DocumentStyle()) {
        if (value.isEmpty()) return
        if (compactLimit) {
            truncated = true
            return
        }
        if (value.length > remaining && !preview) throw UnsupportedDocument()
        val visible = value.take(remaining)
        remaining -= visible.length
        if (visible.length < value.length) truncated = true
        val css = style.css()
        if (css.isNotEmpty()) output.append("<span style=\"$css\">")
        output.append(visible.htmlEncode())
        if (css.isNotEmpty()) output.append("</span>")
        checkSize()
    }

    fun tableTag(tag: String) {
        endParagraph()
        if (!compactLimit) output.append("<$tag>")
        checkSize()
    }

    fun image(bytes: ByteArray) {
        if (!acceptsImage || bytes.isEmpty()) return
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outMimeType !in listOf("image/png", "image/jpeg", "image/webp", "image/gif")) return
        val side = maxOf(options.outWidth, options.outHeight)
        if (side !in 1..32000) return
        val limit = when {
            !preview -> 1440
            wordPage -> 840
            else -> 400
        }
        while (side / options.inSampleSize.coerceAtLeast(1) > limit) {
            options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
        }
        options.inJustDecodeBounds = false
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return
        try {
            val compressed = ByteArrayOutputStream()
            val format = if (bitmap.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            if (!bitmap.compress(format, 88, compressed)) return
            imageBudget -= compressed.size()
            if (imageBudget < 0) return
            val mime = if (format == Bitmap.CompressFormat.PNG) "png" else "jpeg"
            val data = Base64.encodeToString(compressed.toByteArray(), Base64.NO_WRAP)
            output.append("<img alt=\"\" src=\"data:image/$mime;base64,$data\">")
            checkSize()
        } finally {
            bitmap.recycle()
        }
    }

    private fun checkSize() {
        if (output.length > 16_000_000) throw UnsupportedDocument()
    }

    fun finish(): String {
        endParagraph()
        if (truncated) output.append("…")
        val margins = when {
            !preview -> "16px"
            wordPage -> "5%"
            else -> "0"
        }
        val imageStyle = when {
            !preview -> ""
            wordPage -> "max-height: 85vh; object-fit: contain;"
            else -> "max-height: 115px;"
        }
        val size = if (preview) "14px" else "16px"
        return """
            <!doctype html>
            <html><head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src data:; style-src 'unsafe-inline'">
            <style>
                body { margin: $margins; font: $size/1.45 sans-serif; color: #202124; background: white;
                       overflow-wrap: anywhere; ${if (preview) "overflow: hidden;" else ""} }
                p, h1, h2, h3, h4, h5, h6 { margin: 0 0 .6em; white-space: pre-wrap; }
                table { border-collapse: collapse; width: 100%; table-layout: fixed; margin-bottom: .8em; }
                td { border: 1px solid #bbc0c5; vertical-align: top; padding: .35em; }
                td p:last-child { margin-bottom: 0; }
                img { max-width: 100%; height: auto; $imageStyle }
            </style></head><body>
        """.trimIndent() + output + "</body></html>"
    }
}
