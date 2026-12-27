package com.openfield.app.feature.ai.model

import com.openfield.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

data class DownloadProgress(
    val model: ModelInfo,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val progressPercent: Int,
    val speedBytesPerSec: Long = 0L
)

class ModelDownloadManager(private val storageManager: ModelStorageManager) {

    private val _downloadProgress = MutableStateFlow<DownloadProgress?>(null)
    val downloadProgress: StateFlow<DownloadProgress?> = _downloadProgress.asStateFlow()

    @Volatile
    private var cancelRequested: Boolean = false

    suspend fun downloadModel(
        model: ModelInfo,
        onProgress: (DownloadProgress) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        cancelRequested = false
        val targetFile = storageManager.getModelFile(model.fileName)
        val tempFile = File(storageManager.modelsDir, "${model.fileName}.download")

        if (!storageManager.hasEnoughSpaceFor((model.sizeBytes - tempFile.length()).coerceAtLeast(0))) {
            return@withContext Result.failure(
                IllegalStateException("Insufficient disk space. Needed: ${model.formattedSize}")
            )
        }

        val maxAttempts = 3
        var lastError: Throwable? = null

        for (attempt in 1..maxAttempts) {
            if (cancelRequested) {
                _downloadProgress.value = null
                throw CancellationException("Model download cancelled by user")
            }

            // Resume support — if partial download exists, pick up from there
            if (tempFile.length() >= model.sizeBytes) tempFile.delete()
            val existingBytes = if (tempFile.isFile) tempFile.length() else 0L

            var connection: HttpURLConnection? = null
            var inputStream: InputStream? = null
            var outputStream: FileOutputStream? = null

            try {
                // Follow redirects directly on GET (up to 5 hops) so CDNs that behave differently
                // for HEAD vs GET work reliably, enforcing HTTPS on every hop.
                var currentUrl = model.downloadUrl
                var hops = 0
                val maxHops = 5
                var responseCode = -1

                while (hops < maxHops) {
                    val parsed = URL(currentUrl)
                    require(parsed.protocol == "https") { "Model downloads require HTTPS." }

                    connection = (parsed.openConnection() as HttpURLConnection).apply {
                        connectTimeout = 30_000
                        readTimeout = 120_000
                        requestMethod = "GET"
                        instanceFollowRedirects = false
                        setRequestProperty("User-Agent", "CRUX-Android/${BuildConfig.VERSION_NAME}")
                        setRequestProperty("Accept", "application/octet-stream, */*")
                        if (existingBytes > 0) {
                            setRequestProperty("Range", "bytes=$existingBytes-")
                        }
                    }

                    responseCode = connection.responseCode
                    if (responseCode in 300..399) {
                        val location = connection.getHeaderField("Location")
                            ?: return@withContext Result.failure(
                                IllegalStateException("Model download redirect missing Location header.")
                            )
                        currentUrl = URL(parsed, location).toString()
                        connection.disconnect()
                        connection = null
                        hops++
                    } else {
                        break
                    }
                }

                if (hops >= maxHops || connection == null) {
                    return@withContext Result.failure(
                        IllegalStateException("Too many redirects while downloading the model.")
                    )
                }

                val isPartial = responseCode == HttpURLConnection.HTTP_PARTIAL
                val isOk = responseCode == HttpURLConnection.HTTP_OK

                if (responseCode in 500..599 && attempt < maxAttempts) {
                    lastError = IOException("Model server returned HTTP $responseCode.")
                    delay(1500L * attempt)
                    continue
                }

                if (!isOk && !isPartial) {
                    return@withContext Result.failure(
                        IllegalStateException("Model download failed (HTTP $responseCode). Check network connection and model URL.")
                    )
                }

                if (isPartial && connection.getHeaderField("Content-Range") !=
                    "bytes $existingBytes-${model.sizeBytes - 1}/${model.sizeBytes}") {
                    tempFile.delete()
                    return@withContext Result.failure(IllegalStateException("Invalid resumed model download range."))
                }
                // If server ignored Range and returned full stream, restart from zero
                val startBytes = if (isPartial) existingBytes else 0L
                if (!isPartial && existingBytes > 0) {
                    tempFile.delete()
                }

                val contentLengthHeader = connection.contentLengthLong
                val totalLength = when {
                    isPartial && contentLengthHeader > 0 -> contentLengthHeader + startBytes
                    contentLengthHeader > 0 -> contentLengthHeader
                    else -> model.sizeBytes
                }

                val input = connection.inputStream
                inputStream = input
                val out = FileOutputStream(tempFile, isPartial)
                outputStream = out

                val buffer = ByteArray(128 * 1024)
                var bytesRead: Int
                var totalBytesRead = startBytes
                var lastEmittedMs = 0L
                var lastEmittedBytes = startBytes
                var lastPercent = -1

                while (input.read(buffer).also { bytesRead = it } != -1) {
                    if (cancelRequested) {
                        throw CancellationException("Model download cancelled by user")
                    }
                    if (totalBytesRead + bytesRead > model.sizeBytes) {
                        out.close()
                        outputStream = null
                        tempFile.delete()
                        return@withContext Result.failure(IllegalStateException("Model download exceeds the expected size."))
                    }
                    out.write(buffer, 0, bytesRead)
                    totalBytesRead += bytesRead

                    val now = System.currentTimeMillis()
                    val percent = if (totalLength > 0) {
                        ((totalBytesRead * 100) / totalLength).toInt().coerceIn(0, 100)
                    } else 0

                    // Throttle progress updates: every 500 ms OR 1% change — keeps UI thread calm
                    if (now - lastEmittedMs >= 500 || percent != lastPercent) {
                        val elapsed = (now - lastEmittedMs).coerceAtLeast(1L)
                        val speed = if (lastEmittedMs == 0L) 0L
                            else ((totalBytesRead - lastEmittedBytes) * 1000L) / elapsed

                        val progress = DownloadProgress(
                            model = model,
                            bytesDownloaded = totalBytesRead,
                            totalBytes = totalLength,
                            progressPercent = percent,
                            speedBytesPerSec = speed
                        )
                        _downloadProgress.value = progress
                        try { onProgress(progress) } catch (ignored: Throwable) {}
                        lastEmittedMs = now
                        lastEmittedBytes = totalBytesRead
                        lastPercent = percent
                    }
                }

                out.flush()
                out.fd.sync()
                out.close()
                outputStream = null

                if (tempFile.length() != model.sizeBytes) {
                    if (attempt < maxAttempts) {
                        lastError = IOException("Model download ended early (${tempFile.length()} / ${model.sizeBytes} bytes).")
                        delay(1500L * attempt)
                        continue
                    }
                    return@withContext Result.failure(IllegalStateException("Model download is incomplete. Retry to resume."))
                }
                if (model.sha256 == null || !storageManager.verifySha256(tempFile, model.sha256)) {
                    tempFile.delete()
                    return@withContext Result.failure(IllegalStateException("Model integrity verification failed."))
                }
                android.system.Os.rename(tempFile.absolutePath, targetFile.absolutePath)

                _downloadProgress.value = null
                return@withContext Result.success(targetFile)
            } catch (e: CancellationException) {
                _downloadProgress.value = null
                throw e
            } catch (e: OutOfMemoryError) {
                tempFile.delete()
                _downloadProgress.value = null
                return@withContext Result.failure(IllegalStateException("Device ran out of memory while downloading the model."))
            } catch (e: IOException) {
                lastError = e
                if (attempt < maxAttempts && !cancelRequested) {
                    delay(1500L * attempt)
                    continue
                }
                _downloadProgress.value = null
                return@withContext Result.failure(e)
            } catch (e: Throwable) {
                _downloadProgress.value = null
                return@withContext Result.failure(e)
            } finally {
                try { outputStream?.close() } catch (ignored: Throwable) {}
                try { inputStream?.close() } catch (ignored: Throwable) {}
                try { connection?.disconnect() } catch (ignored: Throwable) {}
            }
        }

        _downloadProgress.value = null
        Result.failure(lastError ?: IllegalStateException("Model download failed after $maxAttempts attempts."))
    }

    fun cancelActiveDownload() {
        cancelRequested = true
        _downloadProgress.value = null
    }
}
