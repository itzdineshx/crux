package com.openfield.app

import com.openfield.app.feature.document.rag.DocumentFormatExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocumentFormatExtractorTest {

    @Test
    fun extractDocxText_extractsParagraphsAndDecodesEntities() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <w:document><w:body>
              <w:p><w:r><w:t>Hello &amp; Welcome</w:t></w:r></w:p>
              <w:p><w:r><w:t>Line 2 &lt;important&gt;</w:t></w:r></w:p>
            </w:body></w:document>
        """.trimIndent()
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(xml.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        val text = DocumentFormatExtractor.extractDocxText(ByteArrayInputStream(out.toByteArray()))
        assertTrue(text.contains("Hello & Welcome"))
        assertTrue(text.contains("Line 2 <important>"))
        assertFalse(text.contains("<w:t>"))
    }

    @Test
    fun extractHtmlText_stripsScriptsAndTags() {
        val html = "<html><head><style>.x{color:red}</style></head><body><h1>Title</h1><script>alert(1)</script><p>Body &amp; note</p></body></html>"
        val text = DocumentFormatExtractor.extractHtmlText(html)
        assertTrue(text.contains("Title"))
        assertTrue(text.contains("Body & note"))
        assertFalse(text.contains("alert(1)"))
        assertFalse(text.contains("color:red"))
    }

    @Test
    fun extractCsvText_formatsColumnsAndQuotedValues() {
        val csv = """
            Name,Role,Note
            "Alice","Engineer","Leads ""core"" team"
            Bob,Designer,UI polish
        """.trimIndent()
        val text = DocumentFormatExtractor.extractCsvText(csv)
        assertTrue(text.contains("Columns: Name | Role | Note"))
        assertTrue(text.contains("Row 1: Name: Alice · Role: Engineer · Note: Leads \"core\" team"))
        assertEquals(3, text.lines().size)
    }
}
