package com.vasmarfas.card.tools.documents

import com.vasmarfas.card.core.ZipWriter
import com.vasmarfas.card.resources.*
import com.vasmarfas.card.tools.documents.pdf.TrueTypeFont
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DocumentTextTest {
    private fun font(name: String) = TrueTypeFont(File("src/commonMain/composeResources/files/fonts/$name.ttf").readBytes())

    private fun extract(name: String): String? = DocumentText.extract(fixture(name), name)

    // made in Word 2016: a tab follows the word tab, the link is a HYPERLINK field
    @Test
    fun word97KeepsFieldResultsAndDropsFieldCodes() {
        assertEquals(
            "Договор аренды\n\nPlain English line with a tab here.\n\nСайт: пример\n\nA1\nБ1\n\nБ2\n\nПосле таблицы",
            extract("word97.doc"),
        )
    }

    @Test
    fun word97ReadsEightBitPieces() {
        assertEquals("Only Latin letters here, so Word keeps them in eight bits.\n\nSecond paragraph.", extract("word97-latin.doc"))
    }

    @Test
    fun docAndDocxOfOneDocumentShareTheTextAroundTheTable() {
        val doc = assertNotNull(extract("word97.doc")).split("\n\n")
        val docx = assertNotNull(extract("word.docx")).split("\n\n")
        assertEquals(doc.take(3) + doc.last(), docx.take(3) + docx.last())
    }

    @Test
    fun encryptedOfficeFileAsksForThePassword() {
        val error = assertFailsWith<DocumentFormatException> { extract("protected.docx") }
        assertEquals(Res.string.document_password, error.reason)
    }

    @Test
    fun spreadsheetsGoRowByRow() {
        val expected = "Цены\nТовар | Цена\nЧайник | 1500\nКружка |  | без цены\n\nSecond\nhello"
        assertEquals(expected, extract("sheet.xlsx"))
        assertEquals(expected, extract("sheet.ods"))
    }

    @Test
    fun slidesGoInOrderWithABlankLineBetween() {
        val expected = "Первый слайд\nПодзаголовок\n\nSecond slide\nPoint one\nPoint two"
        assertEquals(expected, extract("slides.pptx"))
        assertEquals(expected, extract("slides.odp"))
    }

    @Test
    fun pdfPagesAreSeparatedByABlankLine() {
        val fonts = DocFonts(
            body = FontFamily(font("MobitoolSerif-Regular"), font("MobitoolSerif-Bold"), font("MobitoolSerif-Italic"), font("MobitoolSerif-BoldItalic")),
            headings = FontFamily(font("MobitoolSans-Regular"), font("MobitoolSans-Bold"), font("MobitoolSans-Italic"), font("MobitoolSans-BoldItalic")),
            code = FontFamily(font("MobitoolMono-Regular"), font("MobitoolMono-Bold")),
        )
        val doc = Doc(listOf(Block.Paragraph(listOf(Inline.Text("Первая страница"))), Block.PageBreak, Block.Paragraph(listOf(Inline.Text("Second page")))))
        // the typesetter puts a number at the foot of every page
        assertEquals("Первая страница\n1\n\nSecond page\n2", DocumentText.extract(PdfTypesetter.typeset(doc, fonts, emptyMap()), "x.pdf"))
    }

    @Test
    fun documentsAndBooksAreFlattened() {
        assertEquals("Hello\n\nWorld", DocumentText.extract(Documents.write(TxtReader.read("Hello\n\nWorld"), DocFormat.ODT), "a.odt"))
        assertEquals("Hello\n\nWorld", DocumentText.extract(Documents.write(TxtReader.read("Hello\n\nWorld"), DocFormat.FB2), "a.fb2"))
    }

    @Test
    fun textFilesStayAsTheyAre() {
        assertEquals("<p>Привет</p>\n", DocumentText.extract("<p>Привет</p>\n".encodeToByteArray(), "page.html"))
        assertEquals("fun main() {}\n", DocumentText.extract("fun main() {}\n".encodeToByteArray(), "Main.kt"))
        assertEquals("<config><a/></config>", DocumentText.extract("<config><a/></config>".encodeToByteArray(), "config.xml"))
        assertEquals("", DocumentText.extract(ByteArray(0), "empty"))
    }

    @Test
    fun otherBinariesHaveNoText() {
        assertNull(DocumentText.extract(TestImages.png(2, 2), "image.png"))
        assertNull(DocumentText.extract(ZipWriter().add("a.bin", byteArrayOf(0, 1, 2)).toByteArray(), "data.zip"))
    }
}
