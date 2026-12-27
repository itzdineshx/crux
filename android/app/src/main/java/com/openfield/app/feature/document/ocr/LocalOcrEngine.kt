package com.openfield.app.feature.document.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.Closeable
import kotlin.math.min

/**
 * 100% FOSS, on-device OCR engine backed by Tesseract4Android (Apache-2.0) and
 * `tesseract-ocr/tessdata_fast` English trained data (Apache-2.0).
 *
 * Zero Google ML Kit, zero Play Services, zero network calls during recognition.
 * Renders PDF pages to memory-bounded bitmaps and recycles them immediately.
 */
class LocalOcrEngine(
    private val context: Context,
    private val dataManager: OcrDataManager = OcrDataManager(context)
) : Closeable {

    private val engineLock = Any()
    private var tessApi: TessBaseAPI? = null

    fun isReady(): Boolean = dataManager.isInstalled()

    private fun getOrInitApi(): TessBaseAPI? {
        if (!dataManager.isInstalled()) return null
        tessApi?.let { return it }
        return try {
            val api = TessBaseAPI()
            val initialized = api.init(
                dataManager.getTesseractDataPath(),
                OcrDataManager.LANGUAGE_CODE
            )
            if (!initialized) {
                api.recycle()
                null
            } else {
                api.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
                tessApi = api
                api
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Extracts text from a specific 0-based page of a PDF file using on-device Tesseract OCR.
     * Bounded memory scaling: renders at max 1600px width/height to avoid OOM.
     * Returns null if OCR trained data is not installed or the page yields no readable text.
     */
    suspend fun extractTextFromPdfPage(uri: Uri, pageIndexZeroBased: Int): String? =
        withContext(Dispatchers.IO) {
            currentCoroutineContext().ensureActive()
            if (!dataManager.isInstalled()) return@withContext null

            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            var page: PdfRenderer.Page? = null
            var bitmap: Bitmap? = null

            try {
                pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return@withContext null
                renderer = PdfRenderer(pfd)
                if (pageIndexZeroBased < 0 || pageIndexZeroBased >= renderer.pageCount) {
                    return@withContext null
                }

                page = renderer.openPage(pageIndexZeroBased)

                val maxDimension = 1600f
                val scale = min(
                    2.0f,
                    min(
                        maxDimension / page.width.coerceAtLeast(1),
                        maxDimension / page.height.coerceAtLeast(1)
                    )
                )
                val renderWidth = (page.width * scale).toInt().coerceAtLeast(1)
                val renderHeight = (page.height * scale).toInt().coerceAtLeast(1)

                bitmap = Bitmap.createBitmap(renderWidth, renderHeight, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.WHITE)

                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                currentCoroutineContext().ensureActive()

                recognizeBitmapSync(bitmap)?.ifBlank { null }
            } catch (_: Exception) {
                null
            } finally {
                try {
                    bitmap?.recycle()
                    page?.close()
                    renderer?.close()
                    pfd?.close()
                } catch (_: Exception) {}
            }
        }

    /**
     * Extracts text from an image URI (gallery or camera), applying EXIF orientation rotation
     * and bounded downsampling before running local Tesseract OCR.
     */
    suspend fun extractTextFromImageUri(uri: Uri): String = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        if (!dataManager.isInstalled()) return@withContext ""

        var decoded: Bitmap? = null
        var rotated: Bitmap? = null
        try {
            val rotationDegrees = readExifRotationDegrees(uri)
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            }
            val sampleSize = calculateInSampleSize(options.outWidth, options.outHeight, 1600)
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOptions)
            } ?: return@withContext ""

            rotated = rotateBitmapIfNeeded(decoded, rotationDegrees)
            currentCoroutineContext().ensureActive()
            recognizeBitmapSync(rotated).orEmpty()
        } catch (_: Exception) {
            ""
        } finally {
            if (rotated != null && rotated !== decoded) {
                try { rotated.recycle() } catch (_: Exception) {}
            }
            try { decoded?.recycle() } catch (_: Exception) {}
        }
    }

    /**
     * Extracts text from an in-memory Bitmap with optional rotation compensation.
     */
    suspend fun extractTextFromBitmap(bitmap: Bitmap, rotationDegrees: Int = 0): String =
        withContext(Dispatchers.IO) {
            currentCoroutineContext().ensureActive()
            if (!dataManager.isInstalled()) return@withContext ""
            var rotated: Bitmap? = null
            try {
                rotated = rotateBitmapIfNeeded(bitmap, rotationDegrees)
                recognizeBitmapSync(rotated).orEmpty()
            } catch (_: Exception) {
                ""
            } finally {
                if (rotated != null && rotated !== bitmap) {
                    try { rotated.recycle() } catch (_: Exception) {}
                }
            }
        }

    private fun recognizeBitmapSync(bitmap: Bitmap): String? {
        synchronized(engineLock) {
            val api = getOrInitApi() ?: return null
            return try {
                api.setImage(bitmap)
                api.utF8Text?.trim()
            } finally {
                try { api.clear() } catch (_: Exception) {}
            }
        }
    }

    private fun readExifRotationDegrees(uri: Uri): Int {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                exifOrientationToDegrees(
                    exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                )
            } ?: 0
        } catch (_: Exception) {
            0
        }
    }

    private fun rotateBitmapIfNeeded(source: Bitmap, rotationDegrees: Int): Bitmap {
        val normalized = ((rotationDegrees % 360) + 360) % 360
        if (normalized == 0) return source
        val matrix = Matrix().apply { postRotate(normalized.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    override fun close() {
        synchronized(engineLock) {
            try {
                tessApi?.recycle()
            } catch (_: Exception) {}
            tessApi = null
        }
    }

    companion object {
        fun exifOrientationToDegrees(orientation: Int): Int = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }

        fun calculateInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
            if (width <= 0 || height <= 0 || maxDimension <= 0) return 1
            var inSampleSize = 1
            var currentMax = maxOf(width, height)
            while (currentMax / inSampleSize > maxDimension) {
                inSampleSize *= 2
            }
            return inSampleSize
        }
    }
}
