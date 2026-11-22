package com.openfield.app

import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.openfield.app.data.local.OpenFieldDatabase
import com.openfield.app.data.local.entity.DocumentEntity
import com.openfield.app.data.local.entity.KnowledgePackArticleEntity
import com.openfield.app.data.local.entity.KnowledgePackEntity
import com.openfield.app.feature.document.rag.DocumentChunker
import com.openfield.app.feature.document.rag.DocumentRetriever
import com.openfield.app.feature.document.rag.PdfTextExtractor
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class RealDeviceDocumentAndPackTest {

    private lateinit var database: OpenFieldDatabase
    private val testDbName = "crux_device_doc_pack_test.db"

    private fun getLocalTestFile(context: android.content.Context, filename: String): File {
        val target = File(context.cacheDir, "test_$filename")
        if (target.exists()) {
            target.delete()
        }
        val pfd = InstrumentationRegistry.getInstrumentation()
            .uiAutomation.executeShellCommand("cat /sdcard/Download/crux_test_files/test_files/$filename")
        FileInputStream(pfd.fileDescriptor).use { input ->
            FileOutputStream(target).use { output ->
                input.copyTo(output)
            }
        }
        pfd.close()
        return target
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase(testDbName)
        database = Room.databaseBuilder(context, OpenFieldDatabase::class.java, testDbName)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase(testDbName)
    }

    @Test
    fun testExtractSmallTextPdf_verifiesExtractionAndMetrics() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val extractor = PdfTextExtractor(context)
        val file = getLocalTestFile(context, "small_text.pdf")
        assertTrue("small_text.pdf must exist", file.exists())

        val uri = Uri.fromFile(file)
        val start = System.currentTimeMillis()
        val result = extractor.extractDocument(uri)
        val durationMs = System.currentTimeMillis() - start

        assertTrue("Extraction of small_text.pdf must succeed: ${result.exceptionOrNull()?.message}", result.isSuccess)
        val doc = result.getOrThrow()
        assertTrue("Must have at least 1 page", doc.pageCount >= 1)
        assertTrue("Must extract words", doc.totalWordCount > 0)
        assertTrue("Duration must be non-negative", durationMs >= 0)
    }

    @Test
    fun testExtractMultiPagePdf_verifiesChunkingAndMetrics() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val extractor = PdfTextExtractor(context)
        val file = getLocalTestFile(context, "Crux_PRD_V1.pdf")
        assertTrue("Crux_PRD_V1.pdf must exist", file.exists())

        val uri = Uri.fromFile(file)
        val start = System.currentTimeMillis()
        val result = extractor.extractDocument(uri)
        val durationMs = System.currentTimeMillis() - start

        assertTrue("Extraction of multi-page PRD must succeed: ${result.exceptionOrNull()?.message}", result.isSuccess)
        val doc = result.getOrThrow()
        assertTrue("Multi-page PRD must have multiple pages (was ${doc.pageCount})", doc.pageCount > 1)
        assertTrue("Multi-page PRD must have significant words (was ${doc.totalWordCount})", doc.totalWordCount > 100)

        // Chunking
        val chunker = DocumentChunker()
        val docId = UUID.randomUUID().toString()
        val chunks = chunker.chunkDocument(docId, doc.pages)
        assertTrue("Must produce chunks for multi-page doc (produced ${chunks.size})", chunks.isNotEmpty())
    }

    @Test
    fun testFtsIndexingAndRetrieval_onRealDeviceRoomDb() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val extractor = PdfTextExtractor(context)
        val file = getLocalTestFile(context, "Crux_PRD_V1.pdf")
        val uri = Uri.fromFile(file)
        val doc = extractor.extractDocument(uri).getOrThrow()

        val docId = UUID.randomUUID().toString()
        val chunker = DocumentChunker()
        val chunks = chunker.chunkDocument(docId, doc.pages)

        val docDao = database.documentDao()
        val entity = DocumentEntity(
            id = docId,
            name = "Crux_PRD_V1.pdf",
            uriString = uri.toString(),
            sizeBytes = doc.sizeBytes,
            formattedSize = doc.formattedSize,
            pageCount = doc.pageCount,
            summary = "Crux PRD V1 Test Document",
            isScanned = false,
            createdAt = System.currentTimeMillis()
        )

        val insertStart = System.currentTimeMillis()
        docDao.insertDocument(entity)
        docDao.insertChunks(chunks)
        val insertDuration = System.currentTimeMillis() - insertStart
        assertTrue("Insert must be fast", insertDuration < 5000)

        // Retrieve using FTS
        val retriever = DocumentRetriever(docDao)
        val qStart = System.currentTimeMillis()
        val retrieved = retriever.retrieveRelevantChunks(docId, "offline AI")
        val qDuration = System.currentTimeMillis() - qStart

        assertTrue("FTS query must return relevant chunks", retrieved.isNotEmpty())
        assertTrue("Query latency must be under 500ms (was ${qDuration}ms)", qDuration < 500)
        assertTrue("Retrieved chunk must have valid page number", retrieved.first().pageNumber >= 1)

        // Clean up
        docDao.deleteChunksForDocument(docId)
        docDao.deleteDocument(docId)
        val remaining = docDao.getChunksForDocument(docId)
        assertTrue("Chunks must be deleted after cleanup", remaining.isEmpty())
    }

    @Test
    fun testSyntheticNegativePdfs_handleGracefullyWithoutCrashing() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val extractor = PdfTextExtractor(context)

        // 1. zero_byte.pdf
        val zeroFile = getLocalTestFile(context, "zero_byte.pdf")
        val resZero = extractor.extractDocument(Uri.fromFile(zeroFile))
        assertTrue("zero_byte.pdf must fail gracefully", resZero.isFailure)
        assertNotNull("Error message must be present", resZero.exceptionOrNull()?.message)

        // 2. corrupt.pdf
        val corruptFile = getLocalTestFile(context, "corrupt.pdf")
        val resCorrupt = extractor.extractDocument(Uri.fromFile(corruptFile))
        assertTrue("corrupt.pdf must fail gracefully", resCorrupt.isFailure)
        assertNotNull("Error message must be present", resCorrupt.exceptionOrNull()?.message)

        // 3. not_a_pdf.pdf
        val notPdfFile = getLocalTestFile(context, "not_a_pdf.pdf")
        val resNotPdf = extractor.extractDocument(Uri.fromFile(notPdfFile))
        assertTrue("not_a_pdf.pdf must fail gracefully", resNotPdf.isFailure)
        assertNotNull("Error message must be present", resNotPdf.exceptionOrNull()?.message)
    }

    @Test
    fun testKnowledgePackInstallationAndPurge() = runBlocking {
        val packDao = database.knowledgePackDao()

        val packId = "device_test_pack"
        val packEntity = KnowledgePackEntity(
            id = packId,
            title = "Device Test Pack",
            description = "A pack to test device installation and deletion",
            size = "12 KB",
            isInstalled = true,
            category = "Testing",
            iconColorHex = 0xFF4285F4,
            topicsJson = "[\"survival\", \"water\"]"
        )

        val articles = listOf(
            KnowledgePackArticleEntity(
                id = "art_1",
                packId = packId,
                title = "Emergency Water Purification",
                section = "Survival Basics",
                content = "Boil water for at least 1 minute to purify and make it safe to drink.",
                tagsJson = "[\"water\", \"purify\"]",
                orderIndex = 0
            ),
            KnowledgePackArticleEntity(
                id = "art_2",
                packId = packId,
                title = "Solar Orientation",
                section = "Navigation Basics",
                content = "Use a stick and shadow to determine true north.",
                tagsJson = "[\"sun\", \"compass\"]",
                orderIndex = 1
            )
        )

        // Install
        packDao.insertAll(listOf(packEntity))
        packDao.insertArticles(articles)

        // Verify
        val installedPack = packDao.getPackById(packId)
        assertNotNull("Pack should be installed", installedPack)
        assertTrue("Pack should have isInstalled=true", installedPack!!.isInstalled)

        val retrievedArticles = packDao.getArticlesForPack(packId)
        assertEquals(2, retrievedArticles.size)

        val searchResult = packDao.searchArticles("purify")
        assertTrue("Search should match content", searchResult.any { it.id == "art_1" })

        // Delete & Purge
        packDao.deletePack(packId)
        packDao.deleteArticlesForPack(packId)

        val deletedPack = packDao.getPackById(packId)
        assertTrue("Pack should be deleted", deletedPack == null)

        val remainingArticles = packDao.getArticlesForPack(packId)
        assertTrue("Articles should be deleted", remainingArticles.isEmpty())
    }
}
