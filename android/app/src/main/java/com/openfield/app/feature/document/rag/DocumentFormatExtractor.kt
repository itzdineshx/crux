package com.openfield.app.feature.document.rag

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Pure-Kotlin, zero-dependency text extraction helpers for non-PDF document formats
 * (.docx, .html/.htm, .csv/.tsv, .md, .txt). Safe for both Android and JVM unit tests.
 */
object DocumentFormatExtractor {

    private const val MAX_DOCX_XML_BYTES = 16 * 1024 * 1024

    fun extractDocxText(inputStream: InputStream): String {
        val xmlBytes = ByteArrayOutputStream()
        ZipInputStream(inputStream).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val normalized = entry.name.replace('\\', '/')
                if (normalized.contains("..") || normalized.startsWith("/")) {
                    throw SecurityException("Invalid path in DOCX archive: $normalized")
                }
                if (normalized.equals("word/document.xml", ignoreCase = true)) {
                    val buffer = ByteArray(8192)
                    var read: Int
                    while (zip.read(buffer).also { read = it } != -1) {
                        if (xmlBytes.size() + read > MAX_DOCX_XML_BYTES) {
                            throw SecurityException("DOCX content exceeds the 16 MB extraction limit.")
                        }
                        xmlBytes.write(buffer, 0, read)
                    }
                    break
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        val xml = xmlBytes.toString(Charsets.UTF_8.name())
        if (xml.isBlank()) return ""

        // Preserve paragraph breaks and tabs before stripping XML markup.
        val structured = xml
            .replace(Regex("</w:p\\s*>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<w:br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<w:tab\\s*/?>", RegexOption.IGNORE_CASE), "\t")
            .replace(Regex("<[^>]+>"), "")

        return decodeXmlEntities(structured)
            .lines()
            .map { it.trimEnd() }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    fun extractHtmlText(html: String): String {
        val stripped = html
            .replace(Regex("<(script|style)[^>]*>[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<(br|p|div|li|h[1-6]|tr)[^>]*>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), " ")
        return decodeXmlEntities(stripped)
            .lines()
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    fun extractCsvText(csv: String, delimiter: Char = ','): String {
        val lines = csv.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.isEmpty()) return ""
        val headers = splitDelimitedLine(lines.first(), delimiter)
        if (lines.size == 1) return headers.joinToString(" | ")
        return buildString {
            appendLine("Columns: ${headers.joinToString(" | ")}")
            lines.drop(1).forEachIndexed { idx, row ->
                val cells = splitDelimitedLine(row, delimiter)
                val pairs = cells.mapIndexed { col, value ->
                    val label = headers.getOrNull(col)?.takeIf { it.isNotBlank() } ?: "Col ${col + 1}"
                    "$label: $value"
                }
                appendLine("Row ${idx + 1}: ${pairs.joinToString(" · ")}")
            }
        }.trim()
    }

    private fun splitDelimitedLine(line: String, delimiter: Char): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    current.append('"')
                    i++
                }
                c == '"' -> inQuotes = !inQuotes
                c == delimiter && !inQuotes -> {
                    result.add(current.toString().trim())
                    current.setLength(0)
                }
                else -> current.append(c)
            }
            i++
        }
        result.add(current.toString().trim())
        return result
    }

    private fun decodeXmlEntities(text: String): String {
        return text
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
    }
}
