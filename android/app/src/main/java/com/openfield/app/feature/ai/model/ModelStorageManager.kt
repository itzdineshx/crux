package com.openfield.app.feature.ai.model

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

class ModelStorageManager(private val context: Context) {

    val modelsDir: File by lazy {
        File(context.filesDir, "models").apply {
            if (!exists()) mkdirs()
        }
    }

    fun getModelFile(fileName: String = ModelCatalog.GEMMA_4_E2B.fileName): File {
        return File(modelsDir, fileName)
    }

    fun isModelFilePresent(
        fileName: String = ModelCatalog.GEMMA_4_E2B.fileName,
        minSizeBytes: Long = ModelCatalog.GEMMA_4_E2B.sizeBytes
    ): Boolean {
        val file = getModelFile(fileName)
        return file.exists() && file.isFile && file.length() == minSizeBytes && file.extension == "litertlm"
    }

    fun listInstalledModelFiles(): List<File> {
        return modelsDir.listFiles { file ->
            if (!file.isFile ||
                !file.extension.equals("litertlm", ignoreCase = true) ||
                file.name.endsWith(".download", ignoreCase = true) ||
                file.name.endsWith(".importing", ignoreCase = true)
            ) {
                return@listFiles false
            }
            val catalogModel = ModelCatalog.findByFileName(file.name) ?: return@listFiles false
            file.length() == catalogModel.sizeBytes
        }?.toList() ?: emptyList()
    }

    fun getAvailableDiskSpaceBytes(): Long {
        return try {
            val stat = StatFs(context.filesDir.path)
            stat.availableBlocksLong * stat.blockSizeLong
        } catch (e: Exception) {
            0L
        }
    }

    fun hasEnoughSpaceFor(sizeBytes: Long, safetyBufferBytes: Long = 500 * 1024 * 1024L): Boolean {
        return getAvailableDiskSpaceBytes() >= (sizeBytes + safetyBufferBytes)
    }

    suspend fun importModelFromUri(
        uri: Uri,
        onProgress: (bytesCopied: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        var stagedFile: File? = null
        try {
            var originalName = ""
            var reportedSize = 0L

            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIndex != -1) cursor.getString(nameIndex)?.let { originalName = it }
                    if (sizeIndex != -1) reportedSize = cursor.getLong(sizeIndex)
                }
            }

            // Strictly require .litertlm extension - do not accept .bin or rename
            if (!originalName.endsWith(".litertlm", ignoreCase = true)) {
                return@withContext Result.failure(
                    IllegalArgumentException(
                        "Invalid artifact: '$originalName'. Supported files: " +
                            ModelCatalog.ALL_MODELS.joinToString(", ") { it.fileName }
                    )
                )
            }

            // Match against any catalog model by exact filename, falling back to exact reported size
            val model = ModelCatalog.findByFileName(originalName)
                ?: ModelCatalog.ALL_MODELS.find { reportedSize > 0 && it.sizeBytes == reportedSize }
                ?: return@withContext Result.failure(
                    IllegalArgumentException(
                        "Unrecognized model artifact '$originalName'. Supported files: " +
                            ModelCatalog.ALL_MODELS.joinToString(", ") { it.fileName }
                    )
                )

            require(reportedSize <= 0 || reportedSize == model.sizeBytes) {
                "The selected model does not match the expected size for ${model.displayName} (${model.formattedSize})."
            }
            check(hasEnoughSpaceFor(model.sizeBytes)) { "Insufficient storage to import ${model.displayName}." }

            val targetFile = getModelFile(model.fileName)
            val tempFile = File.createTempFile("model-import-", ".tmp", modelsDir)
            stagedFile = tempFile

            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                FileOutputStream(tempFile).use { outputStream ->
                    val buffer = ByteArray(64 * 1024)
                    var bytesRead: Int
                    var totalCopied = 0L

                    while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                        coroutineContext.ensureActive()
                        require(totalCopied + bytesRead <= model.sizeBytes) { "Model file exceeds the expected size." }
                        outputStream.write(buffer, 0, bytesRead)
                        totalCopied += bytesRead
                        onProgress(totalCopied, if (reportedSize > 0) reportedSize else model.sizeBytes)
                    }
                    outputStream.flush()
                }
            } ?: return@withContext Result.failure(IllegalStateException("Could not open input stream from selected URI"))

            val expectedSha = model.sha256
                ?: return@withContext Result.failure(IllegalStateException("No integrity checksum configured for ${model.displayName}."))
            require(tempFile.length() == model.sizeBytes && verifySha256(tempFile, expectedSha)) {
                "The selected model failed integrity verification."
            }
            coroutineContext.ensureActive()
            android.system.Os.rename(tempFile.absolutePath, targetFile.absolutePath)
            Result.success(targetFile)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            stagedFile?.delete()
        }
    }

    suspend fun verifySha256(file: File, expectedSha256: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { fis ->
                val buffer = ByteArray(64 * 1024)
                var bytesRead: Int
                while (fis.read(buffer).also { bytesRead = it } != -1) {
                    coroutineContext.ensureActive()
                    digest.update(buffer, 0, bytesRead)
                }
            }
            val hashBytes = digest.digest()
            val hexString = hashBytes.joinToString("") { "%02x".format(it) }
            hexString.equals(expectedSha256.trim(), ignoreCase = true)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    fun deleteModelFile(fileName: String = ModelCatalog.GEMMA_4_E2B.fileName): Boolean {
        val file = getModelFile(fileName)
        return if (file.exists()) file.delete() else false
    }
}
