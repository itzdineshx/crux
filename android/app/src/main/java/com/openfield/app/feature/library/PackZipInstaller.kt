package com.openfield.app.feature.library

import android.content.Context
import android.net.Uri
import com.openfield.app.data.local.dao.KnowledgePackDao
import com.openfield.app.data.local.entity.KnowledgePackArticleEntity
import com.openfield.app.data.local.entity.KnowledgePackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

data class KnowledgePackInstallResult(
    val packId: String,
    val title: String,
    val version: String,
    val articleCount: Int
)

/**
 * Robust installer for Knowledge Pack .zip bundles.
 * Supports:
 * - Direct extraction from GitHub Releases downloads or SAF local file sideloading (.zip / .ofp).
 * - Zip-Slip vulnerability protection (prevents path traversal attacks).
 * - SHA-256 integrity verification (PRD LIB-004).
 * - Manifest validation (PRD LIB-003).
 * - Atomic installation of pack metadata and markdown/JSON articles into Room (PRD LIB-005).
 */
class PackZipInstaller(
    private val dao: KnowledgePackDao
) {

    private companion object {
        const val MAX_ENTRY_BYTES = 8 * 1024 * 1024
    }

    /**
     * Installs a knowledge pack from an input stream (e.g. from network or Android Storage Access Framework).
     */
    suspend fun installFromZipStream(
        inputStream: InputStream,
        expectedSha256: String? = null
    ): Result<KnowledgePackInstallResult> = withContext(Dispatchers.IO) {
        val tempZipFile = File.createTempFile("crux_pack_", ".zip")
        try {
            // Stream archive directly to a temp file while computing SHA-256 to avoid
            // buffering up to 50 MB in JVM heap on low-RAM devices.
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(8192)
            var bytesRead: Int
            var totalRead = 0L
            val maxArchiveSize = 50 * 1024 * 1024L // 50 MB limit
            FileOutputStream(tempZipFile).use { out ->
                while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                    coroutineContext.ensureActive()
                    totalRead += bytesRead
                    if (totalRead > maxArchiveSize) {
                        return@withContext Result.failure(
                            SecurityException("Security violation: Archive exceeds maximum allowable size of 50 MB")
                        )
                    }
                    digest.update(buffer, 0, bytesRead)
                    out.write(buffer, 0, bytesRead)
                }
            }

            // 1. Verify SHA-256 Checksum if provided
            if (!expectedSha256.isNullOrBlank()) {
                val computedHash = digest.digest().joinToString("") { "%02x".format(it) }
                if (!computedHash.equals(expectedSha256.trim(), ignoreCase = true)) {
                    return@withContext Result.failure(
                        SecurityException("SHA-256 integrity verification failed. Expected: $expectedSha256, Computed: $computedHash")
                    )
                }
            }

            // 2. Extract Archive Content
            var manifestJsonStr: String? = null
            var articlesJsonStr: String? = null
            val rawMarkdownFiles = mutableListOf<Pair<String, String>>() // Path to content
            var totalUncompressedBytes = 0L
            val maxUncompressedSize = 100 * 1024 * 1024L // 100 MB decompressed limit

            ZipInputStream(FileInputStream(tempZipFile)).use { zipInput ->
                var entry = zipInput.nextEntry
                while (entry != null) {
                    val entryName = entry.name.replace('\\', '/')

                    // Zip-Slip Security Check: Reject entries attempting path traversal
                    if (entryName.contains("..") || entryName.startsWith("/")) {
                        throw SecurityException("Security violation: Malicious path traversal detected in zip entry '$entryName'")
                    }

                    if (!entry.isDirectory) {
                        val entryContent = ByteArrayOutputStream()
                        while (true) {
                            coroutineContext.ensureActive()
                            val count = zipInput.read(buffer)
                            if (count == -1) break
                            totalUncompressedBytes += count
                            if (totalUncompressedBytes > maxUncompressedSize ||
                                entryContent.size() + count > MAX_ENTRY_BYTES) {
                                throw SecurityException("Knowledge pack exceeds the decompression limit.")
                            }
                            entryContent.write(buffer, 0, count)
                        }
                        val isManifest = entryName.equals("manifest.json", ignoreCase = true) || entryName.endsWith("/manifest.json", ignoreCase = true)
                        val isArticles = entryName.equals("articles.json", ignoreCase = true) || entryName.endsWith("/articles.json", ignoreCase = true)
                        val isMarkdown = entryName.endsWith(".md", ignoreCase = true) || entryName.endsWith(".markdown", ignoreCase = true)

                        if (isManifest || isArticles || isMarkdown) {
                            val textContent = entryContent.toString(Charsets.UTF_8.name())
                            when {
                                isManifest -> manifestJsonStr = textContent
                                isArticles -> articlesJsonStr = textContent
                                isMarkdown -> rawMarkdownFiles.add(entryName to textContent)
                            }
                        }
                    }
                    zipInput.closeEntry()
                    entry = zipInput.nextEntry
                }
            }

            if (manifestJsonStr == null) {
                return@withContext Result.failure(
                    IllegalArgumentException("Invalid knowledge pack bundle: 'manifest.json' not found in archive.")
                )
            }

            // 3. Parse and Validate Manifest
            val manifestJson = JSONObject(manifestJsonStr)
            val packId = manifestJson.optString("pack_id", manifestJson.optString("id")).trim()
            val title = manifestJson.optString("title").trim()
            val description = manifestJson.optString("description").trim()
            val category = manifestJson.optString("category", "General").trim()
            val version = manifestJson.optString("version", "1.0.0").trim()
            val size = manifestJson.optString("size", "${totalRead / 1024} KB").trim()
            val iconColorHex = manifestJson.optLong("icon_color_hex", 0xFF1E88E5)

            val topicsList = mutableListOf<String>()
            val topicsArray = manifestJson.optJSONArray("topics")
            if (topicsArray != null) {
                for (i in 0 until topicsArray.length()) {
                    topicsList.add(topicsArray.getString(i))
                }
            }

            if (packId.isBlank()) return@withContext Result.failure(IllegalArgumentException("Manifest missing required 'pack_id'"))
            if (!packId.matches(Regex("^[a-zA-Z0-9_-]{1,64}$"))) {
                return@withContext Result.failure(IllegalArgumentException("Invalid 'pack_id': '$packId'. Use letters, digits, '_' or '-'."))
            }
            if (expectedSha256.isNullOrBlank() && KnowledgePackManager.CURATED_CATALOG.any { it.packId.equals(packId, ignoreCase = true) }) {
                return@withContext Result.failure(SecurityException("Sideloaded pack cannot overwrite official pack ID '$packId'."))
            }
            if (title.isBlank()) return@withContext Result.failure(IllegalArgumentException("Manifest missing required 'title'"))

            // 4. Assemble Articles
            val articles = mutableListOf<KnowledgePackArticleEntity>()

            // Strategy A: Parse structured articles.json if present
            if (articlesJsonStr != null) {
                val articlesArray = JSONArray(articlesJsonStr)
                for (i in 0 until articlesArray.length()) {
                    val obj = articlesArray.getJSONObject(i)
                    val rawArtId = obj.optString("id", "${packId}_art_$i").trim()
                    val artId = if (rawArtId.startsWith("${packId}_")) rawArtId else "${packId}_$rawArtId"
                    val artTitle = obj.optString("title", "Article ${i + 1}")
                    val artSection = obj.optString("section", category)
                    val artContent = obj.optString("content", "")
                    val tags = obj.optJSONArray("tags")?.toString() ?: "[]"

                    articles.add(
                        KnowledgePackArticleEntity(
                            id = artId,
                            packId = packId,
                            title = artTitle,
                            section = artSection,
                            content = artContent,
                            tagsJson = tags,
                            orderIndex = i + 1
                        )
                    )
                }
            }

            // Strategy B: Parse individual markdown files if articles list is empty
            if (articles.isEmpty() && rawMarkdownFiles.isNotEmpty()) {
                rawMarkdownFiles.forEachIndexed { idx, (entryName, markdown) ->
                    val lines = markdown.lines()
                    // Extract title from first markdown heading or filename
                    val headingTitle = lines.firstOrNull { it.trimStart().startsWith("# ") }
                        ?.trimStart()?.removePrefix("# ")?.trim()

                    val filename = entryName.substringAfterLast('/').substringBeforeLast('.')
                    val artTitle = headingTitle?.ifBlank { null } ?: filename.replace('_', ' ').replace('-', ' ').replaceFirstChar { it.uppercase() }

                    // Extract section from directory name or manifest category
                    val parts = entryName.split('/')
                    val section = if (parts.size > 1 && parts[parts.size - 2].isNotBlank()) {
                        parts[parts.size - 2].replace('_', ' ').replaceFirstChar { it.uppercase() }
                    } else category

                    articles.add(
                        KnowledgePackArticleEntity(
                            id = "${packId}_${filename.lowercase()}",
                            packId = packId,
                            title = artTitle,
                            section = section,
                            content = markdown,
                            tagsJson = "[\"$category\"]",
                            orderIndex = idx + 1
                        )
                    )
                }
            }

            if (articles.isEmpty()) {
                // If the pack had no individual articles, create an overview article from description
                articles.add(
                    KnowledgePackArticleEntity(
                        id = "${packId}_overview",
                        packId = packId,
                        title = "$title Overview",
                        section = category,
                        content = "# $title\n\n$description\n\n### Topics Covered:\n" + topicsList.joinToString("\n") { "- $it" },
                        tagsJson = "[\"$category\"]",
                        orderIndex = 1
                    )
                )
            }

            // 5. Atomic Room Persistence
            val topicsFormatted = JSONArray(topicsList).toString()
            val packEntity = KnowledgePackEntity(
                id = packId,
                title = title,
                description = description,
                size = size,
                isInstalled = true,
                category = category,
                iconColorHex = iconColorHex,
                topicsJson = topicsFormatted
            )

            // Insert pack metadata and all articles (deduplicating duplicate article ids safely)
            val uniqueArticles = articles.distinctBy { it.id }
            dao.replaceInstalledPack(packEntity, uniqueArticles)

            Result.success(
                KnowledgePackInstallResult(
                    packId = packId,
                    title = title,
                    version = version,
                    articleCount = uniqueArticles.size
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            try {
                if (tempZipFile.exists()) tempZipFile.delete()
            } catch (_: Exception) {}
        }
    }

    /**
     * Installs a knowledge pack from a local file on device storage.
     */
    suspend fun installFromZipFile(file: File, expectedSha256: String? = null): Result<KnowledgePackInstallResult> = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.canRead()) {
            return@withContext Result.failure(IllegalArgumentException("Cannot read knowledge pack file: ${file.absolutePath}"))
        }
        FileInputStream(file).use { stream ->
            installFromZipStream(stream, expectedSha256)
        }
    }

    /**
     * Installs a knowledge pack selected through the Android Storage Access Framework (SAF).
     */
    suspend fun installFromUri(context: Context, uri: Uri, expectedSha256: String? = null): Result<KnowledgePackInstallResult> = withContext(Dispatchers.IO) {
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: return@withContext Result.failure(IllegalStateException("Failed to open input stream for URI: $uri"))
        inputStream.use { stream ->
            installFromZipStream(stream, expectedSha256)
        }
    }
}
