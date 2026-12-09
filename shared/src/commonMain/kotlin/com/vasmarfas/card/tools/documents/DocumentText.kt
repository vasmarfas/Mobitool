package com.vasmarfas.card.tools.documents

import com.vasmarfas.card.core.TextDecoding
import com.vasmarfas.card.core.XmlElement
import com.vasmarfas.card.core.XmlText
import com.vasmarfas.card.resources.*
import com.vasmarfas.card.tools.documents.pdf.PdfDocument
import com.vasmarfas.card.tools.documents.pdf.PdfEncryptedException
import com.vasmarfas.card.tools.documents.pdf.PdfText

private const val ODF = "application/vnd.oasis.opendocument"
private const val MAX_COLUMNS = 16384
private const val MAX_REPEAT = 256
private const val CELL_SEPARATOR = " | "

// plain text of a file for comparing. Documents, books, PDF, spreadsheets and slides are flattened, a file
// that decodes as text is taken as it is, so markup and code compare by their source. Null for other binaries
object DocumentText {
    fun extract(bytes: ByteArray, fileName: String): String? {
        if (bytes.isEmpty()) return ""
        return Documents.guarded { read(bytes, fileName) }
    }

    private fun read(bytes: ByteArray, fileName: String): String? {
        when {
            startsWith(bytes, PDF_MAGIC) -> return pdf(bytes)
            startsWith(bytes, OLE_MAGIC) -> return compound(bytes)
            startsWith(bytes, ZIP_MAGIC) -> zip(bytes)?.let { return it }
        }
        return when (val format = Documents.detect(bytes, fileName)) {
            null -> if (Documents.looksBinary(bytes)) null else TextDecoding.decode(bytes)
            DocFormat.TXT, DocFormat.MARKDOWN, DocFormat.HTML -> TextDecoding.decode(bytes)
            else -> TxtWriter.write(Documents.read(bytes, format)).replace("\u000C", "").trimEnd()
        }
    }

    private fun pdf(bytes: ByteArray): String {
        val document = try {
            PdfDocument.parse(bytes)
        } catch (e: PdfEncryptedException) {
            throw DocumentFormatException(e.message.orEmpty(), Res.string.pdf_protected)
        }
        return (0 until document.pageCount)
            .map { runCatching { PdfText.extract(document, it) }.getOrDefault("").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")
    }

    private fun compound(bytes: ByteArray): String? {
        val file = CompoundFile(bytes)
        if ("EncryptedPackage" in file) throw DocumentFormatException("Encrypted Office document", Res.string.document_password)
        return WordBinaryReader(file).text()
    }

    private fun zip(bytes: ByteArray): String? {
        val pkg = try {
            Package(bytes)
        } catch (e: DocumentFormatException) {
            return null
        }
        val mimetype = pkg.optionalBytes("mimetype")?.decodeToString()?.trim().orEmpty()
        return when {
            "xl/workbook.xml" in pkg -> workbook(pkg)
            "ppt/presentation.xml" in pkg -> presentation(pkg)
            mimetype.startsWith(ODF) && !mimetype.startsWith("$ODF.text") -> pkg.xml("content.xml")?.let(::openDocument)
            else -> null
        }
    }

    private fun workbook(pkg: Package): String {
        val shared = pkg.optionalXml("xl/sharedStrings.xml")?.children("si").orEmpty().map(::richText)
        val targets = relationships(pkg, "xl/_rels/workbook.xml.rels", "xl/")
        val sheets = pkg.xml("xl/workbook.xml")?.child("sheets")?.children("sheet").orEmpty()
        val out = StringBuilder()
        for (sheet in sheets) {
            val root = targets[sheet.attrRel("id")]?.let { pkg.optionalXml(it) } ?: continue
            out.append(sheet.attr("name").orEmpty()).append('\n')
            for (row in root.child("sheetData")?.children("row").orEmpty()) {
                val cells = CellRow()
                for (cell in row.children("c")) cells.add(cell.attr("r")?.let(::columnIndex) ?: cells.next, cellValue(cell, shared))
                cells.text()?.let { out.append(it).append('\n') }
            }
            out.append('\n')
        }
        return out.toString().trim()
    }

    private fun cellValue(cell: XmlElement, shared: List<String>): String {
        val value = cell.child("v")?.text().orEmpty()
        return when (cell.attr("t")) {
            "s" -> value.trim().toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
            "inlineStr" -> cell.child("is")?.let(::richText).orEmpty()
            else -> value
        }
    }

    // phonetic runs repeat the text above it in kana
    private fun richText(el: XmlElement): String = el.find("t", stop = "rPh").joinToString("") { it.text() }

    private fun columnIndex(reference: String): Int? {
        val letters = reference.takeWhile { it in 'A'..'Z' }
        if (letters.isEmpty()) return null
        return letters.fold(0) { acc, c -> acc * 26 + (c - 'A' + 1) } - 1
    }

    private fun presentation(pkg: Package): String {
        val targets = relationships(pkg, "ppt/_rels/presentation.xml.rels", "ppt/")
        val ids = pkg.xml("ppt/presentation.xml")?.child("sldIdLst")?.children("sldId").orEmpty()
        return ids.mapNotNull { id -> targets[id.attrRel("id")]?.let { pkg.optionalXml(it) } }
            .map { slide ->
                slide.find("p", stop = "Fallback").map { paragraph ->
                    buildString {
                        for (el in paragraph.elements) when (el.localName) {
                            "r", "fld" -> el.child("t")?.let { append(it.text()) }
                            "br" -> append('\n')
                        }
                    }
                }.filter { it.isNotBlank() }.joinToString("\n")
            }
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")
    }

    private fun relationships(pkg: Package, path: String, base: String): Map<String, String> =
        pkg.optionalXml(path)?.children("Relationship").orEmpty().mapNotNull { rel ->
            val id = rel.attr("Id") ?: return@mapNotNull null
            val target = rel.attr("Target") ?: return@mapNotNull null
            id to resolvePath(base, target)
        }.toMap()

    private fun openDocument(content: XmlElement): String {
        val lines = ArrayList<String>()
        content.child("body")?.let { odfBlocks(it, lines) }
        return lines.joinToString("\n").trim()
    }

    private fun odfBlocks(el: XmlElement, lines: MutableList<String>) {
        for (child in el.elements) when (child.localName) {
            "p", "h" -> lines.add(odfText(child))
            "table" -> odfTable(child, lines)
            "page" -> {
                if (lines.isNotEmpty()) lines.add("")
                odfBlocks(child, lines)
            }
            "notes", "annotation", "forms" -> {}
            else -> odfBlocks(child, lines)
        }
    }

    // a sheet ends in rows and cells repeated thousands of times, they cost nothing while empty
    private fun odfTable(table: XmlElement, lines: MutableList<String>) {
        table.attr("name")?.let { lines.add(it) }
        for (row in table.find("table-row")) {
            val cells = CellRow()
            var column = 0
            for (cell in row.elements) {
                if (cell.localName != "table-cell" && cell.localName != "covered-table-cell") continue
                val count = cell.attr("number-columns-repeated")?.toIntOrNull()?.coerceIn(1, MAX_COLUMNS) ?: 1
                val text = cell.find("p").joinToString(" ") { odfText(it) }
                if (text.isNotEmpty()) repeat(count.coerceAtMost(MAX_REPEAT)) { cells.add(column + it, text) }
                column += count
            }
            val line = cells.text() ?: continue
            repeat(row.attr("number-rows-repeated")?.toIntOrNull()?.coerceIn(1, MAX_REPEAT) ?: 1) { lines.add(line) }
        }
        lines.add("")
    }

    private fun odfText(el: XmlElement): String = buildString { odfInline(el, this) }

    private fun odfInline(el: XmlElement, out: StringBuilder) {
        for (node in el.children) when (node) {
            is XmlText -> out.append(node.text)
            is XmlElement -> when (node.localName) {
                "s" -> repeat(node.attr("c")?.toIntOrNull()?.coerceIn(1, MAX_REPEAT) ?: 1) { out.append(' ') }
                "tab" -> out.append('\t')
                "line-break" -> out.append('\n')
                "annotation" -> {}
                else -> odfInline(node, out)
            }
        }
    }

    private fun startsWith(bytes: ByteArray, magic: ByteArray): Boolean =
        bytes.size >= magic.size && magic.indices.all { bytes[it] == magic[it] }

    private val PDF_MAGIC = "%PDF".encodeToByteArray()
    private val ZIP_MAGIC = "PK".encodeToByteArray()
    private val OLE_MAGIC = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())
}

// an Android text field moves a tab only to the next 20 px stop, so cells joined by tabs read as one word.
// An empty cell keeps its column only when something follows it on the row
private class CellRow {
    private val text = StringBuilder()
    private var separators = 0
    var next = 0
        private set

    fun add(column: Int, value: String) {
        if (value.isEmpty()) return
        val at = maxOf(column, next).coerceAtMost(next + MAX_COLUMNS)
        repeat(at - separators) { text.append(CELL_SEPARATOR) }
        separators = at
        text.append(value.lineSequence().joinToString(" "))
        next = at + 1
    }

    fun text(): String? = text.toString().takeIf { it.isNotBlank() }
}
