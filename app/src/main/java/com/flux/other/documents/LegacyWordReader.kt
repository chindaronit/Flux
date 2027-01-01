package com.flux.other.documents

import java.io.File
import java.nio.charset.Charset

/** Word 97–2003 body text, in logical order (MS-DOC §2.4.1). */
internal class LegacyWordReader(file: File, private val html: DocumentHtml) {
    private val compound = WordCompoundFile(file)
    private val word = compound.stream("WordDocument")
    private val ansi = Charset.forName("windows-1252")
    private val paragraph = StringBuilder()
    private val fields = ArrayDeque<Boolean>()
    private var hidden = false

    fun read() {
        val flags = word.short(0x0a)
        if (word.short(0) != 0xa5ec || word.short(2) < 0xc1 || flags and 0x100 != 0) {
            throw UnsupportedDocument()
        }
        val table = compound.stream(if (flags and 0x200 != 0) "1Table" else "0Table")
        val bodyLength = word.int(0x4c) // FibRgLw97.ccpText excludes headers, notes and comments.
        var cursor = word.int(0x1a2) // FibRgFcLcb97.fcClx
        val length = word.int(0x1a6)
        if (bodyLength !in 0..4_000_000 || length !in 9..table.size ||
            cursor !in 0..(table.size - length)
        ) throw UnsupportedDocument()
        val end = cursor + length

        // Skip optional property groups preceding the piece table.
        while (cursor < end && table.byte(cursor) == 1) {
            cursor += 3 + table.short(cursor + 1)
        }
        if (cursor > end - 5 || table.byte(cursor) != 2) throw UnsupportedDocument()
        val size = table.int(cursor + 1)
        cursor += 5
        if (size !in 4..(end - cursor) || (size - 4) % 12 != 0) throw UnsupportedDocument()

        // There is one more character position than eight-byte piece descriptors.
        val pieces = (size - 4) / 12
        val descriptors = cursor + (pieces + 1) * 4
        if (table.int(cursor) != 0) throw UnsupportedDocument()
        var position = 0
        for (piece in 0 until pieces) {
            if (position == bodyLength) break
            val next = minOf(bodyLength, table.int(cursor + (piece + 1) * 4))
            if (next <= position) throw UnsupportedDocument()
            val location = table.int(descriptors + piece * 8 + 2)
            val compressed = location and 0x40000000 != 0
            val offset = location and 0x3fffffff
            val count = next - position
            val text = if (compressed) {
                String(word.bytes(offset / 2, count), ansi)
            } else {
                String(word.bytes(offset, count * 2), Charsets.UTF_16LE)
            }
            append(text)
            position = next
        }
        if (position != bodyLength) throw UnsupportedDocument()
        flush()
    }

    private fun append(text: String) {
        for (ch in text) {
            when (ch) {
                // Show field results (for example link labels), omitting instructions.
                '\u0013' -> {
                    if (fields.size >= 128) throw UnsupportedDocument()
                    fields.addLast(hidden)
                    hidden = true
                }
                '\u0014' -> hidden = fields.lastOrNull() ?: false
                '\u0015' -> hidden = fields.removeLastOrNull() ?: false
                else -> if (!hidden) {
                    when (ch) {
                        '\r', '\u000c' -> flush()
                        '\u0007', '\t' -> paragraph.append('\t')
                        '\u000b', '\n' -> paragraph.append('\n')
                        '\u001e' -> paragraph.append('\u2011')
                        '\u001f' -> paragraph.append('\u00ad')
                        else -> if (!ch.isISOControl()) paragraph.append(ch)
                    }
                }
            }
        }
    }

    private fun flush() {
        if (paragraph.isEmpty()) return
        html.paragraph()
        html.text(paragraph.toString())
        html.endParagraph()
        paragraph.clear()
    }
}
