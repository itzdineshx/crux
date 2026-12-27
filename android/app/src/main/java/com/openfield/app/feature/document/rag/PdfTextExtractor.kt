package com.openfield.app.feature.document.rag

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.openfield.app.core.util.PerformanceTracker
import com.openfield.app.feature.document.ocr.LocalOcrEngine
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.Locale

data class ExtractedPage(
    val pageNumber: Int,
    val text: String
)

data class DocumentExtractionResult(
    val fileName: String,
    val formattedSize: String,
    val sizeBytes: Long,
    val pageCount: Int,
    val pages: List<ExtractedPage>,
    val isScanned: Boolean,
    val totalWordCount: Int
)

class PdfTextExtractor(private val context: Context) {

    private val ocrEngine by lazy { LocalOcrEngine(context) }

    init {
        try {
            PDFBoxResourceLoader.init(context.applicationContext)
        } catch (ignored: Exception) {}
    }

    suspend fun extractDocument(
        uri: Uri,
        onProgress: ((current: Int, total: Int) -> Unit)? = null
    ): Result<DocumentExtractionResult> = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        try {
            var fileName = uri.lastPathSegment?.takeIf { it.isNotBlank() } ?: "Document_${System.currentTimeMillis()}"
            var sizeBytes = 0L

            try {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (cursor.moveToFirst()) {
                        if (nameIndex != -1) cursor.getString(nameIndex)?.let { if (it.isNotBlank()) fileName = it }
                        if (sizeIndex != -1) sizeBytes = cursor.getLong(sizeIndex)
                    }
                }
            } catch (ignored: Exception) {}

            val uriPath = uri.path
            if (sizeBytes <= 0L && uriPath != null) {
                try {
                    val f = File(uriPath)
                    if (f.exists()) sizeBytes = f.length()
                } catch (ignored: Exception) {}
            }

            if (sizeBytes > 32L * 1024 * 1024) {
                return@withContext Result.failure(IllegalArgumentException("The document exceeds the 32 MB import limit."))
            }

            // Reject 0-byte or completely empty files gracefully
            val isEmpty = if (sizeBytes == 0L) {
                try {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.read() == -1
                    } ?: true
                } catch (e: Exception) { true }
            } else false

            if (isEmpty) {
                val elapsed = System.currentTimeMillis() - startTime
                PerformanceTracker.recordDocumentExtraction(elapsed)
                return@withContext Result.failure(IllegalArgumentException("Document is empty (0 bytes)."))
            }

            val formattedSize = if (sizeBytes > 1024 * 1024) {
                String.format(Locale.getDefault(), "%.1f MB", sizeBytes / (1024.0 * 1024.0))
            } else {
                String.format(Locale.getDefault(), "%.1f KB", (sizeBytes / 1024.0).coerceAtLeast(1.0))
            }

            val mimeType = context.contentResolver.getType(uri) ?: ""
            val lowerName = fileName.lowercase(Locale.ROOT)
            val isPdf = lowerName.endsWith(".pdf") || mimeType.contains("pdf", ignoreCase = true)
            val isDocx = lowerName.endsWith(".docx") || mimeType.contains("wordprocessingml", ignoreCase = true)
            val isHtml = lowerName.endsWith(".html") || lowerName.endsWith(".htm") || mimeType.contains("html", ignoreCase = true)
            val isCsv = lowerName.endsWith(".csv") || mimeType.contains("csv", ignoreCase = true)
            val isTsv = lowerName.endsWith(".tsv") || mimeType.contains("tab-separated", ignoreCase = true)

            val extractionResult = when {
                isPdf -> extractPdf(uri, fileName, formattedSize, sizeBytes, onProgress)
                isDocx -> extractDocx(uri, fileName, formattedSize, sizeBytes)
                isHtml -> extractFormattedText(uri, fileName, formattedSize, sizeBytes) { DocumentFormatExtractor.extractHtmlText(it) }
                isCsv -> extractFormattedText(uri, fileName, formattedSize, sizeBytes) { DocumentFormatExtractor.extractCsvText(it, ',') }
                isTsv -> extractFormattedText(uri, fileName, formattedSize, sizeBytes) { DocumentFormatExtractor.extractCsvText(it, '\t') }
                else -> extractPlainText(uri, fileName, formattedSize, sizeBytes)
            }
            val elapsed = System.currentTimeMillis() - startTime
            PerformanceTracker.recordDocumentExtraction(elapsed)
            extractionResult
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - startTime
            PerformanceTracker.recordDocumentExtraction(elapsed)
            Result.failure(e)
        }
    }

    private suspend fun extractPdf(
        uri: Uri,
        fileName: String,
        formattedSize: String,
        sizeBytes: Long,
        onProgress: ((current: Int, total: Int) -> Unit)? = null
    ): Result<DocumentExtractionResult> {
        val inputStream: InputStream = context.contentResolver.openInputStream(uri)
            ?: return Result.failure(IllegalStateException("Unable to open stream for $uri"))

        val maxPdfBytes = 32L * 1024 * 1024
        return inputStream.use { rawStream ->
            val boundedStream = object : java.io.FilterInputStream(rawStream) {
                private var totalRead = 0L
                override fun read(): Int {
                    val b = super.read()
                    if (b != -1 && ++totalRead > maxPdfBytes) {
                        throw IllegalArgumentException("The document exceeds the 32 MB import limit.")
                    }
                    return b
                }
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    val count = super.read(b, off, len)
                    if (count > 0) {
                        totalRead += count
                        if (totalRead > maxPdfBytes) {
                            throw IllegalArgumentException("The document exceeds the 32 MB import limit.")
                        }
                    }
                    return count
                }
            }
            PDDocument.load(boundedStream).use { pdDocument ->
                if (pdDocument.isEncrypted) {
                    return Result.failure(IllegalStateException("Password-protected PDFs are not supported."))
                }

                val pageCount = pdDocument.numberOfPages
                if (pageCount == 0) {
                    return Result.failure(IllegalArgumentException("PDF has 0 pages."))
                }

                val pages = mutableListOf<ExtractedPage>()
                val stripper = PDFTextStripper()
                var totalChars = 0
                var totalWords = 0

                for (pageIndex in 1..pageCount) {
                    currentCoroutineContext().ensureActive()
                    onProgress?.invoke(pageIndex, pageCount)

                    stripper.startPage = pageIndex
                    stripper.endPage = pageIndex
                    var pageText = stripper.getText(pdDocument).trim()

                    // If page has virtually no text (e.g. scanned image page), run OCR
                    val wordsOnPage = pageText.split(Regex("\\s+")).count { it.isNotBlank() }
                    if (wordsOnPage < 5) {
                        try {
                            val ocrText = ocrEngine.extractTextFromPdfPage(uri, pageIndex - 1)
                            if (!ocrText.isNullOrBlank()) {
                                pageText = ocrText
                            }
                        } catch (ignored: Exception) {}
                    }

                    if (pageText.isNotBlank()) {
                        val wordCount = pageText.split(Regex("\\s+")).count { it.isNotBlank() }
                        totalWords += wordCount
                        totalChars += pageText.length
                        pages.add(ExtractedPage(pageNumber = pageIndex, text = pageText))
                    }
                }

                val avgCharsPerPage = if (pageCount > 0) totalChars / pageCount else 0
                val isScanned = avgCharsPerPage < 50 && pages.size < pageCount

                Result.success(
                    DocumentExtractionResult(
                        fileName = fileName,
                        formattedSize = formattedSize,
                        sizeBytes = sizeBytes,
                        pageCount = pageCount,
                        pages = pages,
                        isScanned = isScanned,
                        totalWordCount = totalWords
                    )
                )
            }
        }
    }

    private fun extractDocx(
        uri: Uri,
        fileName: String,
        formattedSize: String,
        sizeBytes: Long
    ): Result<DocumentExtractionResult> {
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: return Result.failure(IllegalStateException("Unable to open stream for $uri"))
        return inputStream.use { stream ->
            val text = DocumentFormatExtractor.extractDocxText(stream)
            val words = text.split(Regex("\\s+")).count { it.isNotBlank() }
            if (text.isBlank() || words == 0) {
                return Result.failure(IllegalArgumentException("DOCX document contains no readable text."))
            }
            Result.success(
                DocumentExtractionResult(
                    fileName = fileName,
                    formattedSize = formattedSize,
                    sizeBytes = sizeBytes,
                    pageCount = 1,
                    pages = listOf(ExtractedPage(pageNumber = 1, text = text)),
                    isScanned = false,
                    totalWordCount = words
                )
            )
        }
    }

    private fun extractFormattedText(
        uri: Uri,
        fileName: String,
        formattedSize: String,
        sizeBytes: Long,
        transform: (String) -> String
    ): Result<DocumentExtractionResult> {
        val base = extractPlainText(uri, fileName, formattedSize, sizeBytes)
        return base.mapCatching { res ->
            val transformed = transform(res.pages.joinToString("\n\n") { it.text }).trim()
            val words = transformed.split(Regex("\\s+")).count { it.isNotBlank() }
            require(transformed.isNotBlank() && words > 0) { "Document contains no readable text." }
            res.copy(
                pages = listOf(ExtractedPage(pageNumber = 1, text = transformed)),
                totalWordCount = words
            )
        }
    }

    private fun extractPlainText(
        uri: Uri,
        fileName: String,
        formattedSize: String,
        sizeBytes: Long
    ): Result<DocumentExtractionResult> {
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: return Result.failure(IllegalStateException("Unable to open stream for $uri"))

        return inputStream.use { stream ->
            val reader = stream.bufferedReader()
            val buffer = CharArray(8192)
            val contents = StringBuilder()
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                require(contents.length + count <= 4 * 1024 * 1024) {
                    "The text document exceeds the 4 million character limit."
                }
                contents.append(buffer, 0, count)
            }
            val text = contents.toString().trim()
            val words = text.split(Regex("\\s+")).count { it.isNotBlank() }
            if (text.isBlank() || words == 0) {
                return Result.failure(IllegalArgumentException("Document contains no readable text."))
            }
            Result.success(
                DocumentExtractionResult(
                    fileName = fileName,
                    formattedSize = formattedSize,
                    sizeBytes = sizeBytes,
                    pageCount = 1,
                    pages = listOf(ExtractedPage(pageNumber = 1, text = text)),
                    isScanned = false,
                    totalWordCount = words
                )
            )
        }
    }
}
