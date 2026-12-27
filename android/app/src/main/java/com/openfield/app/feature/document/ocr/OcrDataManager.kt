package com.openfield.app.feature.document.ocr

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

sealed class OcrDataState {
    data object NotInstalled : OcrDataState()
    data class Downloading(val progressPercent: Int) : OcrDataState()
    data class Installed(val file: File, val sizeBytes: Long) : OcrDataState()
    data class Error(val message: String) : OcrDataState()
}

/**
 * Manages explicit, user-initiated download and SHA-256 verification of the
 * Apache-2.0 Tesseract English traineddata file from `tesseract-ocr/tessdata_fast`.
 *
 * No document or image content is ever transmitted over the network; this class only
 * downloads the static traineddata asset when the user explicitly taps Download.
 */
class OcrDataManager(private val context: Context) {

    val tessdataDir: File by lazy {
        File(context.filesDir, "tessdata").apply {
            if (!exists()) mkdirs()
        }
    }

    val trainedDataFile: File
        get() = File(tessdataDir, FILE_NAME)

    private val _state = MutableStateFlow(currentDiskState())
    val state: StateFlow<OcrDataState> = _state.asStateFlow()

    @Volatile
    private var cancelRequested: Boolean = false

    fun refreshState() {
        _state.value = currentDiskState()
    }

    fun isInstalled(): Boolean = isTrainedDataValid(trainedDataFile)

    /**
     * Root directory passed to `TessBaseAPI.init(dataPath, language)`.
     * Tesseract expects `<dataPath>/tessdata/<lang>.traineddata`.
     */
    fun getTesseractDataPath(): String = context.filesDir.absolutePath

    private fun currentDiskState(): OcrDataState {
        val file = trainedDataFile
        return if (isTrainedDataValid(file)) {
            OcrDataState.Installed(file, file.length())
        } else {
            OcrDataState.NotInstalled
        }
    }

    fun cancelDownload() {
        cancelRequested = true
    }

    suspend fun downloadEnglishData(): Result<File> = withContext(Dispatchers.IO) {
        cancelRequested = false
        val target = trainedDataFile
        val temp = File(tessdataDir, "$FILE_NAME.download")
        var connection: HttpURLConnection? = null

        try {
            _state.value = OcrDataState.Downloading(0)
            tessdataDir.mkdirs()

            val parsed = URL(DOWNLOAD_URL)
            require(parsed.protocol == "https") { "OCR data download requires HTTPS." }

            connection = (parsed.openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "CRUX-Android-OCR")
            }

            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                val err = IllegalStateException("OCR data download failed (HTTP $code).")
                _state.value = OcrDataState.Error(err.message ?: "Download failed")
                return@withContext Result.failure(err)
            }

            val totalBytes = connection.contentLengthLong.takeIf { it > 0 } ?: EXPECTED_SIZE_BYTES
            var downloaded = 0L
            var lastPercent = -1

            connection.inputStream.use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        coroutineContext.ensureActive()
                        if (cancelRequested) {
                            throw CancellationException("OCR data download cancelled by user")
                        }
                        if (downloaded + read > EXPECTED_SIZE_BYTES + 1024) {
                            throw IllegalStateException("Downloaded OCR file exceeds expected size.")
                        }
                        output.write(buffer, 0, read)
                        downloaded += read
                        val percent = ((downloaded * 100) / totalBytes).toInt().coerceIn(0, 100)
                        if (percent != lastPercent) {
                            lastPercent = percent
                            _state.value = OcrDataState.Downloading(percent)
                        }
                    }
                    output.flush()
                }
            }

            if (temp.length() != EXPECTED_SIZE_BYTES || !verifySha256(temp, EXPECTED_SHA256)) {
                temp.delete()
                val err = IllegalStateException("OCR data integrity verification failed (SHA-256 mismatch).")
                _state.value = OcrDataState.Error(err.message ?: "Verification failed")
                return@withContext Result.failure(err)
            }

            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }

            _state.value = OcrDataState.Installed(target, target.length())
            Result.success(target)
        } catch (e: CancellationException) {
            temp.delete()
            _state.value = currentDiskState()
            throw e
        } catch (e: Exception) {
            temp.delete()
            val msg = e.message ?: "Failed to download offline OCR data."
            _state.value = OcrDataState.Error(msg)
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }

    fun deleteData(): Boolean {
        val deleted = if (trainedDataFile.exists()) trainedDataFile.delete() else false
        _state.value = currentDiskState()
        return deleted
    }

    companion object {
        const val LANGUAGE_CODE = "eng"
        const val FILE_NAME = "eng.traineddata"
        const val SOURCE_REPO = "https://github.com/tesseract-ocr/tessdata_fast"
        const val PINNED_COMMIT = "87416418657359cb625c412a48b6e1d6d41c29bd"
        const val LICENSE_SPDX = "Apache-2.0"
        const val EXPECTED_SIZE_BYTES = 4_113_088L
        const val EXPECTED_SHA256 = "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2"
        const val FORMATTED_SIZE = "3.9 MB"
        const val DOWNLOAD_URL =
            "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/$PINNED_COMMIT/$FILE_NAME"

        fun isTrainedDataValid(file: File): Boolean =
            file.exists() && file.isFile && file.length() == EXPECTED_SIZE_BYTES

        fun verifySha256(file: File, expectedHex: String): Boolean {
            return try {
                val digest = MessageDigest.getInstance("SHA-256")
                FileInputStream(file).use { fis ->
                    val buffer = ByteArray(32 * 1024)
                    var read: Int
                    while (fis.read(buffer).also { read = it } != -1) {
                        digest.update(buffer, 0, read)
                    }
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                actual.equals(expectedHex.trim(), ignoreCase = true)
            } catch (_: Exception) {
                false
            }
        }
    }
}
