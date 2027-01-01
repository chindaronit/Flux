package com.flux.other.documents

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.util.zip.ZipFile

internal class OfficeXmlReader(private val zip: ZipFile, private val html: DocumentHtml) {
    private val styles = mutableMapOf<String, DocumentStyle>()
    private var imageBytes = 24 * 1024 * 1024

    private fun part(path: String, limit: Int): ByteArray? {
        val entry = zip.getEntry(path) ?: return null
        if (entry.size !in 0L..limit.toLong()) throw UnsupportedDocument()
        val output = ByteArrayOutputStream()
        zip.getInputStream(entry).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val size = input.read(buffer)
                if (size < 0) break
                if (output.size() + size > limit) throw UnsupportedDocument()
                output.write(buffer, 0, size)
            }
        }
        return output.toByteArray()
    }

    private fun image(path: String?) {
        if (path == null || !html.acceptsImage || ".." in path) return
        if (!path.startsWith("word/media/") && !path.startsWith("Pictures/")) return
        val entry = zip.getEntry(path) ?: return
        if (entry.size !in 1L..imageBytes.toLong()) return
        val bytes = part(path, imageBytes) ?: return
        imageBytes -= bytes.size
        html.image(bytes)
    }

    private fun XmlPullParser.attr(key: String): String? {
        for (i in 0 until attributeCount) {
            if (getAttributeName(i) == key) return getAttributeValue(i)
        }
        return null
    }

    private fun parse(
        path: String,
        optional: Boolean = false,
        onText: ((String) -> Unit)? = null,
        visit: XmlPullParser.(Boolean) -> Unit,
    ) {
        val xml = part(path, 8 * 1024 * 1024)
        if (xml == null) {
            if (optional) return
            throw UnsupportedDocument()
        }
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        parser.setInput(xml.inputStream(), null)
        var nodes = 0
        while (true) {
            when (parser.nextToken()) {
                XmlPullParser.END_DOCUMENT -> return
                XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF ->
                    onText?.invoke(parser.text.orEmpty())
                XmlPullParser.DOCDECL -> throw UnsupportedDocument()
                XmlPullParser.START_TAG -> {
                    if (++nodes > 250_000 || parser.depth > 128) throw UnsupportedDocument()
                    parser.visit(true)
                }
                XmlPullParser.END_TAG -> parser.visit(false)
            }
        }
    }

    private fun XmlPullParser.wordStyle(base: DocumentStyle): DocumentStyle {
        val value = attr("val")
        val enabled = value != "false" && value != "0" && value != "none" && value != "off"
        return when (name) {
            "b" -> base.copy(bold = enabled)
            "i" -> base.copy(italic = enabled)
            "u" -> base.copy(underline = enabled)
            "strike" -> base.copy(strike = enabled)
            "color" -> base.copy(color = value)
            "sz" -> base.copy(points = value?.toIntOrNull()?.div(2))
            "jc" -> base.copy(alignment = value)
            else -> base
        }
    }

    fun readWord() {
        val media = mutableMapOf<String, String>()
        parse("word/_rels/document.xml.rels", optional = true) { start ->
            if (start && name == "Relationship" && attr("TargetMode") != "External") {
                val target = attr("Target") ?: return@parse
                val id = attr("Id") ?: return@parse
                media[id] = if (target.startsWith('/')) target.drop(1) else "word/$target"
            }
        }
        var styleId: String? = null
        var style = DocumentStyle()
        parse("word/styles.xml", optional = true) { start ->
            if (name == "style") {
                if (start) {
                    styleId = attr("styleId")
                    style = DocumentStyle()
                } else {
                    styleId?.let { styles[it] = style }
                }
            } else if (start) style = wordStyle(style)
        }

        var documentNamespace = ""
        var body = false
        var paragraph = DocumentStyle()
        var heading = 0
        var bullet = false
        var started = false
        var run = DocumentStyle()
        fun beginParagraph() {
            if (started) return
            html.paragraph(paragraph, heading, if (bullet) "• " else "")
            started = true
        }
        parse("word/document.xml") { start ->
            if (start && depth == 1) {
                if (name != "document" || namespace !in setOf(
                        "http://schemas.openxmlformats.org/wordprocessingml/2006/main",
                        "http://purl.oclc.org/ooxml/wordprocessingml/main"
                    )
                ) throw UnsupportedDocument()
                documentNamespace = namespace
            }
            if (name == "body" && namespace == documentNamespace) body = true
            if (!body) return@parse
            if (name == "blip" || name == "imagedata") {
                if (start) {
                    beginParagraph()
                    image(media[attr("embed") ?: attr("id")])
                }
                return@parse
            }
            if (namespace != documentNamespace) return@parse
            if (start) {
                when (name) {
                    "p" -> {
                        started = false
                        heading = 0
                        bullet = false
                        paragraph = DocumentStyle()
                    }
                    "pStyle" -> {
                        val id = attr("val").orEmpty()
                        paragraph = styles[id] ?: paragraph
                        heading = when {
                            id.equals("Title", ignoreCase = true) -> 1
                            id.startsWith("Heading", true) -> id.lastOrNull()?.digitToIntOrNull() ?: 0
                            else -> 0
                        }
                    }
                    "jc" -> paragraph = wordStyle(paragraph)
                    "numId" -> bullet = attr("val") != "0"
                    "r" -> run = DocumentStyle()
                    "rStyle" -> run = styles[attr("val")] ?: run
                    "t", "tab", "br", "cr" -> {
                        beginParagraph()
                        val value = when (name) {
                            "t" -> nextText()
                            "tab" -> "\t"
                            else -> "\n"
                        }
                        html.text(value, run)
                    }
                    "tbl" -> html.tableTag("table")
                    "tr" -> html.tableTag("tr")
                    "tc" -> html.tableTag("td")
                    else -> run = wordStyle(run)
                }
            } else when (name) {
                "p" -> {
                    html.endParagraph()
                    started = false
                }
                "tbl" -> html.tableTag("/table")
                "tr" -> html.tableTag("/tr")
                "tc" -> html.tableTag("/td")
            }
        }
        if (!body) throw UnsupportedDocument()
    }

    private fun XmlPullParser.odtStyle(base: DocumentStyle) = base.copy(
        bold = attr("font-weight")?.let { it == "bold" } ?: base.bold,
        italic = attr("font-style")?.let { it == "italic" } ?: base.italic,
        underline = attr("text-underline-style")?.let { it != "none" } ?: base.underline,
        strike = attr("text-line-through-style")?.let { it != "none" } ?: base.strike,
        color = attr("color")?.removePrefix("#") ?: base.color,
        points = attr("font-size")?.removeSuffix("pt")?.toFloatOrNull()?.toInt() ?: base.points,
        alignment = attr("text-align") ?: base.alignment
    )

    fun readOpenDocument() {
        var styleId: String? = null
        var style = DocumentStyle()
        fun XmlPullParser.readStyle(start: Boolean) {
            if (name == "style") {
                if (start) {
                    styleId = attr("name")
                    style = styles[attr("parent-style-name")] ?: DocumentStyle()
                } else {
                    styleId?.let { styles[it] = style }
                }
            } else if (start && (name == "text-properties" || name == "paragraph-properties")) {
                style = odtStyle(style)
            }
        }
        parse("styles.xml", optional = true) { readStyle(it) }
        var body = false
        var paragraph = false
        var listDepth = 0
        val runs = ArrayDeque<DocumentStyle>()
        parse("content.xml", onText = { value ->
            if (paragraph) html.text(value, runs.lastOrNull() ?: DocumentStyle())
        }) { start ->
            if (depth == 1 && name != "document-content") throw UnsupportedDocument()
            if (name == "text" && namespace.endsWith(":office:1.0")) body = true
            if (!body) {
                readStyle(start)
                return@parse
            }
            if (start) {
                when (name) {
                    "p", "h" -> {
                        paragraph = true
                        val level = if (name == "h") attr("outline-level")?.toIntOrNull() ?: 1 else 0
                        html.paragraph(styles[attr("style-name")] ?: DocumentStyle(), level,
                            if (listDepth > 0) "• " else "")
                    }
                    "span" -> runs.addLast(styles[attr("style-name")] ?: DocumentStyle())
                    "s" -> html.text(" ".repeat(attr("c")?.toIntOrNull()?.coerceIn(1, 256) ?: 1))
                    "tab" -> html.text("\t")
                    "line-break" -> html.text("\n")
                    "image" -> image(attr("href")?.removePrefix("./"))
                    "list" -> listDepth++
                    "table" -> html.tableTag("table")
                    "table-row" -> html.tableTag("tr")
                    "table-cell" -> html.tableTag("td")
                }
            } else when (name) {
                "p", "h" -> {
                    paragraph = false
                    html.endParagraph()
                }
                "span" -> runs.removeLastOrNull()
                "list" -> listDepth--
                "table" -> html.tableTag("/table")
                "table-row" -> html.tableTag("/tr")
                "table-cell" -> html.tableTag("/td")
            }
        }
        if (!body) throw UnsupportedDocument()
    }
}
