package com.vasmarfas.card.tools.documents

import com.vasmarfas.card.core.TextDecoding
import com.vasmarfas.card.resources.*

private const val DIFAT_IN_HEADER = 109
private const val DIRECTORY_ENTRY = 128
private const val STREAM = 2

private const val WORD_MAGIC = 0xA5EC
private const val WORD_97 = 0xC0
private const val ENCRYPTED = 0x0100
private const val TABLE_1 = 0x0200
private const val CLX_PAIR = 33
private const val COMPRESSED = 0x40000000

private const val CELL_MARK = '\u0007'
private const val LINE_BREAK = '\u000B'
private const val PAGE_BREAK = '\u000C'
private const val FIELD_BEGIN = '\u0013'
private const val FIELD_SEPARATOR = '\u0014'
private const val FIELD_END = '\u0015'
private const val NON_BREAKING_HYPHEN = '\u001E'
private val EMPTY_PARAGRAPHS = Regex("\n{3,}")

// OLE2 compound file, the container of .doc, .xls and .ppt before Office 2007 and of encrypted OOXML
internal class CompoundFile(private val bytes: ByteArray) {
    private class Entry(val name: String, val type: Int, val left: Int, val right: Int, val child: Int, val start: Int, val size: Long)

    private val sectorShift = bytes.u16(0x1E)
    private val sectorSize = 1 shl sectorShift
    private val miniShift = bytes.u16(0x20)
    private val miniCutoff = bytes.i32(0x38)
    private val fat: IntArray
    private val miniFat: IntArray
    private val entries: List<Entry>
    private val miniStream: ByteArray

    init {
        if (sectorShift !in 9..12 || miniShift !in 1..sectorShift) throw DocumentFormatException("Bad compound file header")
        fat = readFat()
        val directory = chain(bytes.i32(0x30))
        entries = (0 until directory.size / DIRECTORY_ENTRY).map { entry(directory, it * DIRECTORY_ENTRY) }
        val root = entries.firstOrNull() ?: throw DocumentFormatException("Compound file without a root entry")
        miniFat = chain(bytes.i32(0x3C)).let { table -> IntArray(table.size / 4) { table.i32(it * 4) } }
        miniStream = chain(root.start, root.size)
    }

    operator fun contains(name: String): Boolean = find(name) != null

    fun stream(name: String): ByteArray? {
        val entry = find(name) ?: return null
        return if (entry.size < miniCutoff) miniChain(entry.start, entry.size.toInt()) else chain(entry.start, entry.size)
    }

    // only the top level: an embedded document keeps streams with the same names inside its own storage
    private fun find(name: String): Entry? {
        val stack = arrayListOf(entries[0].child)
        var visited = 0
        while (stack.isNotEmpty() && visited++ < entries.size) {
            val entry = entries.getOrNull(stack.removeAt(stack.lastIndex)) ?: continue
            if (entry.type == STREAM && entry.name.equals(name, ignoreCase = true)) return entry
            stack.add(entry.left)
            stack.add(entry.right)
        }
        return null
    }

    private fun readFat(): IntArray {
        val sectors = ArrayList<Int>()
        for (i in 0 until DIFAT_IN_HEADER) bytes.i32(0x4C + i * 4).takeIf { it >= 0 }?.let { sectors.add(it) }
        val perSector = sectorSize / 4 - 1
        var next = bytes.i32(0x44)
        var guard = bytes.size / sectorSize
        while (next >= 0 && guard-- > 0) {
            val at = offset(next)
            for (i in 0 until perSector) bytes.i32(at + i * 4).takeIf { it >= 0 }?.let { sectors.add(it) }
            next = bytes.i32(at + perSector * 4)
        }
        val ids = sectorSize / 4
        val fat = IntArray(sectors.size * ids)
        sectors.forEachIndexed { k, sector ->
            val at = offset(sector)
            for (i in 0 until ids) fat[k * ids + i] = if (at + i * 4 + 4 <= bytes.size) bytes.i32(at + i * 4) else -1
        }
        return fat
    }

    private fun sectors(start: Int, table: IntArray): List<Int> {
        val list = ArrayList<Int>()
        var sector = start
        while (sector >= 0) {
            if (sector >= table.size || list.size >= table.size) throw DocumentFormatException("Broken sector chain")
            list.add(sector)
            sector = table[sector]
        }
        return list
    }

    // the last sector of a file is often cut short, missing bytes read as zeros
    private fun chain(start: Int, size: Long = -1L): ByteArray {
        val list = sectors(start, fat)
        val whole = list.size.toLong() * sectorSize
        val out = ByteArray((if (size >= 0) minOf(size, whole) else whole).toInt())
        list.forEachIndexed { k, sector ->
            val from = offset(sector)
            val length = minOf(sectorSize, out.size - k * sectorSize, bytes.size - from)
            if (length > 0) bytes.copyInto(out, k * sectorSize, from, from + length)
        }
        return out
    }

    private fun miniChain(start: Int, size: Int): ByteArray {
        val miniSize = 1 shl miniShift
        val list = sectors(start, miniFat)
        val out = ByteArray(minOf(size, list.size * miniSize))
        list.forEachIndexed { k, sector ->
            val from = sector * miniSize
            val length = minOf(miniSize, out.size - k * miniSize, miniStream.size - from)
            if (length > 0) miniStream.copyInto(out, k * miniSize, from, from + length)
        }
        return out
    }

    private fun offset(sector: Int): Int = (sector + 1) shl sectorShift

    private fun entry(directory: ByteArray, at: Int): Entry {
        val nameBytes = (directory.u16(at + 0x40) - 2).coerceIn(0, 62)
        return Entry(
            name = TextDecoding.decode(directory.copyOfRange(at, at + nameBytes), "utf-16le"),
            type = directory[at + 0x42].toInt() and 0xFF,
            left = directory.i32(at + 0x44),
            right = directory.i32(at + 0x48),
            child = directory.i32(at + 0x4C),
            start = directory.i32(at + 0x74),
            size = directory.i32(at + 0x78).toLong() and 0xFFFFFFFFL,
        )
    }
}

// Word 97-2003: the text comes from the piece table, formatting is not read. Word has no cheap marker of
// a row end, so every table cell goes on its own line
internal class WordBinaryReader(private val file: CompoundFile) {
    fun text(): String? {
        val word = file.stream("WordDocument") ?: return null
        if (word.u16(0) != WORD_MAGIC) return null
        if (word.u16(2) < WORD_97) throw DocumentFormatException("Word 6 or 95 document", Res.string.document_unsupported)
        val flags = word.u16(0x0A)
        if (flags and ENCRYPTED != 0) throw DocumentFormatException("Encrypted Word document", Res.string.document_password)
        val table = file.stream(if (flags and TABLE_1 != 0) "1Table" else "0Table") ?: throw DocumentFormatException("No table stream")
        var at = 0x20
        at += 2 + word.u16(at) * 2
        val longs = at + 2
        at += 2 + word.u16(at) * 4
        if (word.u16(at) <= CLX_PAIR) throw DocumentFormatException("FIB without a piece table")
        val clx = at + 2 + CLX_PAIR * 8
        return clean(pieces(word, table, word.i32(clx), word.i32(clx + 4), word.i32(longs + 12)))
    }

    private fun pieces(word: ByteArray, table: ByteArray, clxAt: Int, clxLength: Int, textLength: Int): String {
        var at = clxAt
        while (at < clxAt + clxLength) {
            when (table[at].toInt()) {
                1 -> at += 3 + table.u16(at + 1)
                2 -> return pieceTable(word, table, at + 5, table.i32(at + 1), textLength)
                else -> break
            }
        }
        throw DocumentFormatException("No piece table")
    }

    private fun pieceTable(word: ByteArray, table: ByteArray, at: Int, length: Int, textLength: Int): String {
        val count = (length - 4) / 12
        val out = StringBuilder()
        for (k in 0 until count) {
            val from = table.i32(at + k * 4)
            val chars = minOf(table.i32(at + (k + 1) * 4), textLength) - from
            if (chars <= 0) continue
            val fc = table.i32(at + (count + 1) * 4 + k * 8 + 2)
            if (fc and COMPRESSED != 0) {
                val start = (fc and COMPRESSED.inv()) / 2
                out.append(TextDecoding.decode(word.copyOfRange(start, start + chars), "windows-1252"))
            } else {
                out.append(TextDecoding.decode(word.copyOfRange(fc, fc + chars * 2), "utf-16le"))
            }
        }
        return out.toString()
    }

    // a field keeps its result and drops its code, the part between the begin mark and the separator.
    // Paragraphs are split by a blank line and a tab becomes a space, the way .docx comes out of TxtWriter,
    // so the two compare line for line
    private fun clean(raw: String): String {
        val out = StringBuilder(raw.length)
        val fields = ArrayList<Boolean>()
        for (c in raw) {
            when (c) {
                FIELD_BEGIN -> fields.add(true)
                FIELD_SEPARATOR -> if (fields.isNotEmpty()) fields[fields.lastIndex] = false
                FIELD_END -> if (fields.isNotEmpty()) fields.removeAt(fields.lastIndex)
                else -> if (true !in fields) when (c) {
                    '\r', PAGE_BREAK -> out.append("\n\n")
                    CELL_MARK, LINE_BREAK -> out.append('\n')
                    NON_BREAKING_HYPHEN -> out.append('-')
                    '\t' -> out.append(' ')
                    else -> if (c >= ' ') out.append(c)
                }
            }
        }
        return out.toString().replace(EMPTY_PARAGRAPHS, "\n\n").trim()
    }
}

private fun ByteArray.u16(at: Int): Int = (this[at].toInt() and 0xFF) or ((this[at + 1].toInt() and 0xFF) shl 8)

private fun ByteArray.i32(at: Int): Int = u16(at) or (u16(at + 2) shl 16)
