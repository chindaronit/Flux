package com.flux.other.documents

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.Charset

// RTF formatting and destination changes are scoped to brace-delimited groups.
internal class RtfReader(private val input: InputStream, private val html: DocumentHtml) {
    private data class Group(
        var style: DocumentStyle = DocumentStyle(),
        var skip: Boolean = false,
        var fallbackLength: Int = 1,
        var picture: Boolean = false,
        var colorTable: Boolean = false,
    )

    private val groups = ArrayDeque<Group>()
    private var group = Group()
    private var charset = Charset.forName("windows-1252")
    private val bytes = ByteArrayOutputStream()
    private val colors = mutableListOf<String?>()
    private var color: Int? = null
    private var paragraph = false
    private var fallback = 0
    private var count = 0L
    private var current = -1

    private fun advance() {
        OfficeDocuments.checkSize("rtf", ++count)
        current = input.read()
    }

    private fun begin() {
        if (paragraph) return
        html.paragraph(DocumentStyle(alignment = group.style.alignment))
        paragraph = true
    }

    private fun flush() {
        if (bytes.size() == 0) return
        if (group.picture) {
            html.image(bytes.toByteArray())
        } else if (!group.skip && !group.colorTable) {
            begin()
            html.text(bytes.toString(charset.name()), group.style)
        }
        bytes.reset()
    }

    fun read() {
        advance()
        if (current != '{'.code) throw UnsupportedDocument()
        while (current != -1) {
            when (current.toChar()) {
                '{' -> {
                    flush()
                    if (groups.size >= 128) throw UnsupportedDocument()
                    groups.addLast(group)
                    group = group.copy()
                    advance()
                }
                '}' -> {
                    flush()
                    group = groups.removeLastOrNull() ?: throw UnsupportedDocument()
                    advance()
                    if (groups.isEmpty()) return
                }
                '\\' -> control()
                '\r', '\n' -> advance()
                else -> {
                    when {
                        group.skip -> Unit
                        group.colorTable && current == ';'.code -> {
                            if (colors.size > 65536) throw UnsupportedDocument()
                            colors.add(color?.toString(16)?.padStart(6, '0'))
                            color = null
                        }
                        group.picture && current.toChar().isWhitespace() -> Unit
                        group.picture -> bytes.write(hexByte())
                        fallback > 0 -> fallback--
                        !group.colorTable -> bytes.write(current)
                    }
                    advance()
                }
            }
        }
        throw UnsupportedDocument()
    }

    private fun hexByte(): Int {
        val high = current.toChar().digitToIntOrNull(16) ?: throw UnsupportedDocument()
        advance()
        val low = current.toChar().digitToIntOrNull(16) ?: throw UnsupportedDocument()
        return high * 16 + low
    }

    private fun control() {
        advance()
        if (current == -1) throw UnsupportedDocument()
        val symbol = current.toChar()
        if (symbol == '\'') {
            advance()
            val value = hexByte()
            if (fallback > 0) fallback-- else if (!group.skip) bytes.write(value)
            advance()
            return
        }
        flush()
        if (!symbol.isLetter()) {
            advance()
            if (symbol == '*') group.skip = true
            if (group.skip) return
            if (fallback > 0) {
                fallback--
                return
            }
            when (symbol) {
                '\\', '{', '}' -> bytes.write(symbol.code)
                '~' -> literal("\u00a0")
                '_' -> literal("\u2011")
            }
            return
        }
        val word = buildString {
            while (current >= 0 && current.toChar().isLetter()) {
                if (length >= 64) throw UnsupportedDocument()
                append(current.toChar())
                advance()
            }
        }
        val negative = current == '-'.code
        if (negative) advance()
        var number: Int? = null
        while (current in '0'.code..'9'.code) {
            val value = (number ?: 0).toLong() * 10 + current - '0'.code
            if (value > Int.MAX_VALUE) throw UnsupportedDocument()
            number = value.toInt()
            advance()
        }
        if (current == ' '.code) advance()
        val value = if (negative) number?.unaryMinus() else number
        if (word == "bin") {
            repeat(value?.takeIf { it >= 0 } ?: throw UnsupportedDocument()) {
                if (current < 0) throw UnsupportedDocument()
                if (group.picture && !group.skip) bytes.write(current)
                advance()
            }
        } else if (!group.skip) {
            applyControl(word, value)
        }
    }

    private fun literal(text: String) {
        begin()
        html.text(text, group.style)
    }

    private fun applyControl(word: String, value: Int?) {
        val style = group.style
        val enabled = value != 0
        when (word) {
            "fonttbl", "stylesheet", "info", "header", "footer", "headerl", "headerr",
            "footerl", "footerr", "listtable", "listoverridetable", "object", "datastore",
            "fldinst", "filetbl", "generator", "xmlnstbl", "nonshppict" -> group.skip = true
            "pict" -> group.picture = true
            "colortbl" -> group.colorTable = true
            "red", "green", "blue" -> if (group.colorTable) {
                val shift = when (word) {
                    "red" -> 16
                    "green" -> 8
                    else -> 0
                }
                color = (color ?: 0) or ((value ?: 0).coerceIn(0, 255) shl shift)
            }
            "ansicpg" -> {
                val encoding = if (value == 65001) "UTF-8" else "windows-$value"
                if (Charset.isSupported(encoding)) charset = Charset.forName(encoding)
            }
            "uc" -> group.fallbackLength = (value ?: 1).coerceIn(0, 255)
            "u" -> if (value != null) {
                literal(value.toChar().toString())
                fallback = group.fallbackLength
            }
            "par", "row", "page" -> {
                html.endParagraph()
                paragraph = false
            }
            "line" -> literal("\n")
            "tab", "cell" -> literal("\t")
            "bullet" -> literal("• ")
            "emdash" -> literal("—")
            "endash" -> literal("–")
            "lquote" -> literal("‘")
            "rquote" -> literal("’")
            "ldblquote" -> literal("“")
            "rdblquote" -> literal("”")
            "b" -> group.style = style.copy(bold = enabled)
            "i" -> group.style = style.copy(italic = enabled)
            "ul" -> group.style = style.copy(underline = enabled)
            "ulnone" -> group.style = style.copy(underline = false)
            "strike" -> group.style = style.copy(strike = enabled)
            "fs" -> group.style = style.copy(points = value?.div(2))
            "cf" -> group.style = style.copy(color = colors.getOrNull(value ?: 0))
            "plain" -> group.style = DocumentStyle(alignment = style.alignment)
            "pard", "ql" -> group.style = style.copy(alignment = "left")
            "qc" -> group.style = style.copy(alignment = "center")
            "qr" -> group.style = style.copy(alignment = "right")
            "qj" -> group.style = style.copy(alignment = "justify")
        }
    }
}
