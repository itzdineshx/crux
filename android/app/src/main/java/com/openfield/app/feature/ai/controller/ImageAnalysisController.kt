package com.openfield.app.feature.ai.controller

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import com.openfield.app.core.model.ChatMessage
import com.openfield.app.core.text.Markdown
import com.openfield.app.core.util.PerformanceTracker
import com.openfield.app.feature.ai.mode.AiOrchestrator
import com.openfield.app.feature.ai.mode.ImageAnalysisSections
import com.openfield.app.feature.ai.mode.StructuredOutputParser
import com.openfield.app.feature.ai.mode.VisionAnalysisMode
import com.openfield.app.feature.image.ImageAnalysisHistoryEntry
import com.openfield.app.feature.image.ImageAnalysisHistoryManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class ImageAnalysisController(
    private val orchestrator: AiOrchestrator,
    private val scope: CoroutineScope,
    private val historyManager: ImageAnalysisHistoryManager? = null
) {
    private var activeJob: Job? = null
    private var prepJob: Job? = null

    @Volatile
    private var analysisRun = 0

    @Volatile
    private var activeHistoryId: String? = null

    @Volatile
    private var lastQuestion: String = ""

    val historyEntries: StateFlow<List<ImageAnalysisHistoryEntry>>
        get() = historyManager?.entries ?: MutableStateFlow(emptyList())

    private val _selectedImageUri = MutableStateFlow<Uri?>(null)
    val selectedImageUri: StateFlow<Uri?> = _selectedImageUri.asStateFlow()

    private val _visionMode = MutableStateFlow(VisionAnalysisMode.GENERAL)
    val visionMode: StateFlow<VisionAnalysisMode> = _visionMode.asStateFlow()

    fun setVisionMode(mode: VisionAnalysisMode) {
        _visionMode.value = mode
    }

    @Volatile
    private var localImagePath: String? = null

    private val _isAnalyzing = MutableStateFlow(false)
    val isAnalyzing: StateFlow<Boolean> = _isAnalyzing.asStateFlow()

    private val _analysisSections = MutableStateFlow<ImageAnalysisSections?>(null)
    val analysisSections: StateFlow<ImageAnalysisSections?> = _analysisSections.asStateFlow()

    private val _rawAnalysisText = MutableStateFlow("")
    val rawAnalysisText: StateFlow<String> = _rawAnalysisText.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _followUpMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val followUpMessages: StateFlow<List<ChatMessage>> = _followUpMessages.asStateFlow()

    private val _isAnswering = MutableStateFlow(false)
    val isAnswering: StateFlow<Boolean> = _isAnswering.asStateFlow()

    fun setImage(context: Context, uri: Uri) {
        stopAnalysis()
        analysisRun++
        _isAnalyzing.value = false
        _selectedImageUri.value = uri
        localImagePath = null
        _analysisSections.value = null
        _rawAnalysisText.value = ""
        _errorMessage.value = null
        _followUpMessages.value = emptyList()

        val appContext = context.applicationContext
        prepJob?.cancel()
        prepJob = scope.launch(Dispatchers.IO) {
            val prepStart = System.currentTimeMillis()
            try {
                val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, boundsOptions)
                }

                if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
                    _errorMessage.value = "This file isn't a supported image. Try a JPG or PNG photo."
                    return@launch
                }

                val maxDim = maxOf(boundsOptions.outWidth, boundsOptions.outHeight)
                var sampleSize = 1
                while (maxDim / sampleSize > 2048) {
                    sampleSize *= 2
                }

                val decodeOptions = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }

                val bitmap = appContext.contentResolver.openInputStream(uri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, decodeOptions)
                }

                if (bitmap == null) {
                    _errorMessage.value = "Couldn't read this image. Try another photo."
                    return@launch
                }

                // Inspect EXIF orientation and correct rotation
                val rotationDegrees = try {
                    appContext.contentResolver.openInputStream(uri)?.use { stream ->
                        val exif = ExifInterface(stream)
                        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                            else -> 0f
                        }
                    } ?: 0f
                } catch (ignored: Exception) {
                    0f
                }

                val orientedBitmap = if (rotationDegrees != 0f) {
                    val matrix = Matrix().apply { postRotate(rotationDegrees) }
                    val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                    if (rotated != bitmap) bitmap.recycle()
                    rotated
                } else {
                    bitmap
                }

                val tempFile = File(appContext.cacheDir, "vision_${System.currentTimeMillis()}.jpg")
                FileOutputStream(tempFile).use { out ->
                    orientedBitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                }
                orientedBitmap.recycle()

                localImagePath?.let { prevPath ->
                    if (prevPath != tempFile.absolutePath) runCatching { File(prevPath).delete() }
                }
                localImagePath = tempFile.absolutePath
                PerformanceTracker.recordImagePreprocessing(System.currentTimeMillis() - prepStart)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorMessage.value = "Couldn't process this image: ${e.message}"
            }
        }
    }

    fun analyzeImage(userQuestion: String? = null) {
        if (_selectedImageUri.value == null) {
            _errorMessage.value = "Pick or take a photo first."
            return
        }

        activeJob?.cancel()
        val runId = ++analysisRun
        activeHistoryId = null
        lastQuestion = userQuestion?.trim().orEmpty()
        _isAnalyzing.value = true
        _errorMessage.value = null
        _rawAnalysisText.value = ""
        _analysisSections.value = null
        _followUpMessages.value = emptyList()

        activeJob = scope.launch(Dispatchers.IO) {
            val buffer = StringBuilder()
            fun isCurrent() = runId == analysisRun
            try {
                prepJob?.join()
                val path = localImagePath
                if (path == null) {
                    if (_errorMessage.value == null) _errorMessage.value = "The image couldn't be prepared. Try another photo."
                    return@launch
                }
                if (!orchestrator.awaitReady()) {
                    _errorMessage.value = "The on-device AI model isn't loaded. Open AI Model Management from the Home banner."
                    return@launch
                }

                var lastEmit = 0L
                orchestrator.streamSpecializedImageAnalysis(path, _visionMode.value, userQuestion?.takeIf { it.isNotBlank() }).collect { token ->
                    buffer.append(token)
                    val now = System.currentTimeMillis()
                    if (now - lastEmit >= 60 && isCurrent()) {
                        lastEmit = now
                        _rawAnalysisText.value = buffer.toString()
                    }
                }
            } catch (e: CancellationException) {
                // Stopped: keep the partial analysis below.
            } catch (e: Exception) {
                if (isCurrent()) _errorMessage.value = "Image analysis failed: ${e.message}"
            } finally {
                if (!isCurrent()) return@launch
                val fullText = buffer.toString().trim()
                _rawAnalysisText.value = fullText
                if (fullText.isNotEmpty()) {
                    val parsed = StructuredOutputParser.parseImageSections(fullText)
                    _analysisSections.value = parsed
                    persistCurrentAnalysis(parsed, fullText)
                }
                _isAnalyzing.value = false
            }
        }
    }

    fun askFollowUp(question: String) {
        val path = localImagePath
        if (path == null || question.isBlank() || _isAnswering.value || _isAnalyzing.value) return

        val assistantMsgId = UUID.randomUUID().toString()
        val priorTurns = _followUpMessages.value
            .filter { it.isComplete && it.text.isNotBlank() }
            .map { it.isUser to it.text }

        _followUpMessages.update {
            it + listOf(
                ChatMessage(id = UUID.randomUUID().toString(), isUser = true, text = question.trim(), timestamp = "Just now"),
                ChatMessage(id = assistantMsgId, isUser = false, text = "", timestamp = "Just now", isComplete = false)
            )
        }
        _isAnswering.value = true

        val prevJob = activeJob
        prevJob?.cancel()
        activeJob = scope.launch(Dispatchers.IO) {
            val buffer = StringBuilder()
            try {
                val priorSummary = _analysisSections.value?.let { s ->
                    buildString {
                        append("Subject: ").append(s.subject).append('\n')
                        append(Markdown.toPlainText(s.whatISee).take(400))
                        if (s.importantDetails.isNotEmpty()) {
                            append("\nDetails: ").append(s.importantDetails.take(5).joinToString("; ") { Markdown.stripInline(it) })
                        }
                    }
                }
                var lastEmit = 0L
                orchestrator.streamImageFollowUp(path, question, priorSummary, priorTurns).collect { token ->
                    buffer.append(token)
                    val now = System.currentTimeMillis()
                    if (now - lastEmit >= 60) {
                        lastEmit = now
                        updateAssistantFollowUp(assistantMsgId, buffer.toString(), isComplete = false)
                    }
                }
            } catch (e: CancellationException) {
                // keep partial answer
            } catch (e: Exception) {
                if (buffer.isBlank()) buffer.append("Sorry, I couldn't answer that: ${e.message}")
            } finally {
                updateAssistantFollowUp(assistantMsgId, buffer.toString().trim().ifEmpty { "_Stopped._" }, isComplete = true)
                _isAnswering.value = false
                _analysisSections.value?.let { parsed ->
                    persistCurrentAnalysis(parsed, _rawAnalysisText.value)
                }
            }
        }
    }

    fun extractTextPreset() {
        askFollowUp("Extract all legible text, serial numbers, labels, tables, and specifications visible in this image verbatim. Format in Markdown.")
    }

    fun checkForDamagePreset() {
        askFollowUp("Inspect this image closely for any physical damage, wear, burn marks, discoloration, leaks, loose connections, or irregularities. Report observations.")
    }

    fun explainDiagramPreset() {
        askFollowUp("Explain the diagram, schematic, flowchart, or visual layout in this image step-by-step. What are the key components and their interactions?")
    }

    fun maintenanceTipsPreset() {
        askFollowUp("What practical maintenance, inspection, or care procedures apply to what is shown in this image?")
    }

    private fun updateAssistantFollowUp(id: String, text: String, isComplete: Boolean) {
        _followUpMessages.update { list ->
            list.map { if (it.id == id) it.copy(text = text, isComplete = isComplete) else it }
        }
    }

    fun shareAnalysis(context: Context) {
        val s = _analysisSections.value ?: return
        val text = buildString {
            append(s.subject).append("\n\n")
            append(Markdown.toPlainText(_rawAnalysisText.value))
            append("\n\n— Analyzed offline with CRUX")
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, s.subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(send, "Share analysis").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun persistCurrentAnalysis(sections: ImageAnalysisSections, rawText: String) {
        val manager = historyManager ?: return
        val entryId = activeHistoryId ?: UUID.randomUUID().toString().also { activeHistoryId = it }
        val existingImage = manager.entries.value.find { it.id == entryId }?.savedImagePath
        val persistedPath = existingImage ?: manager.persistImageFile(entryId, localImagePath)
        val entry = ImageAnalysisHistoryEntry(
            id = entryId,
            subject = sections.subject.ifBlank { "Image Analysis" },
            question = lastQuestion,
            visionMode = _visionMode.value,
            savedImagePath = persistedPath,
            rawText = rawText,
            sections = sections,
            followUps = _followUpMessages.value.filter { it.isComplete && it.text.isNotBlank() },
            updatedAt = System.currentTimeMillis()
        )
        manager.saveOrUpdate(entry)
    }

    fun restoreFromHistory(entry: ImageAnalysisHistoryEntry) {
        stopAnalysis()
        analysisRun++
        prepJob?.cancel()
        activeHistoryId = entry.id
        lastQuestion = entry.question
        _visionMode.value = entry.visionMode
        val file = entry.savedImagePath?.let { File(it) }?.takeIf { it.exists() }
        localImagePath = file?.absolutePath
        _selectedImageUri.value = file?.let { Uri.fromFile(it) }
        _rawAnalysisText.value = entry.rawText
        _analysisSections.value = entry.sections
        _followUpMessages.value = entry.followUps
        _errorMessage.value = null
        _isAnalyzing.value = false
        _isAnswering.value = false
    }

    fun deleteHistoryEntry(id: String) {
        historyManager?.deleteEntry(id)
        if (activeHistoryId == id) {
            activeHistoryId = null
        }
    }

    suspend fun clearHistory() {
        historyManager?.clearAll()
        activeHistoryId = null
    }

    fun stopAnalysis() {
        activeJob?.cancel()
    }

    fun rotateImage90(context: Context) {
        if (_isAnalyzing.value || _isAnswering.value) return
        val appContext = context.applicationContext
        prepJob?.cancel()
        prepJob = scope.launch(Dispatchers.IO) {
            try {
                val srcPath = localImagePath ?: return@launch
                val srcFile = File(srcPath)
                if (!srcFile.exists()) return@launch
                val bitmap = BitmapFactory.decodeFile(srcFile.absolutePath) ?: return@launch
                val matrix = Matrix().apply { postRotate(90f) }
                val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                if (rotated != bitmap) bitmap.recycle()
                val outFile = File(appContext.cacheDir, "vision_rot_${System.currentTimeMillis()}.jpg")
                FileOutputStream(outFile).use { out ->
                    rotated.compress(Bitmap.CompressFormat.JPEG, 90, out)
                }
                rotated.recycle()
                localImagePath = outFile.absolutePath
                _selectedImageUri.value = Uri.fromFile(outFile)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorMessage.value = "Couldn't rotate image: ${e.message}"
            }
        }
    }

    /**
     * Crops the prepared local image using normalized bounds in [0f..1f] and preserves
     * the cropped preview URI for subsequent analysis.
     */
    fun cropImage(
        context: Context,
        leftFrac: Float,
        topFrac: Float,
        rightFrac: Float,
        bottomFrac: Float
    ) {
        if (_isAnalyzing.value || _isAnswering.value) return
        val appContext = context.applicationContext
        val l = leftFrac.coerceIn(0f, 0.9f)
        val t = topFrac.coerceIn(0f, 0.9f)
        val r = rightFrac.coerceIn(l + 0.1f, 1f)
        val b = bottomFrac.coerceIn(t + 0.1f, 1f)
        prepJob?.cancel()
        prepJob = scope.launch(Dispatchers.IO) {
            try {
                val srcPath = localImagePath ?: return@launch
                val srcFile = File(srcPath)
                if (!srcFile.exists()) return@launch
                val bitmap = BitmapFactory.decodeFile(srcFile.absolutePath) ?: return@launch
                val x = (bitmap.width * l).toInt().coerceIn(0, bitmap.width - 1)
                val y = (bitmap.height * t).toInt().coerceIn(0, bitmap.height - 1)
                val w = (bitmap.width * (r - l)).toInt().coerceIn(1, bitmap.width - x)
                val h = (bitmap.height * (b - t)).toInt().coerceIn(1, bitmap.height - y)
                val cropped = Bitmap.createBitmap(bitmap, x, y, w, h)
                if (cropped != bitmap) bitmap.recycle()
                val outFile = File(appContext.cacheDir, "vision_crop_${System.currentTimeMillis()}.jpg")
                FileOutputStream(outFile).use { out ->
                    cropped.compress(Bitmap.CompressFormat.JPEG, 90, out)
                }
                cropped.recycle()
                localImagePath = outFile.absolutePath
                _selectedImageUri.value = Uri.fromFile(outFile)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorMessage.value = "Couldn't crop image: ${e.message}"
            }
        }
    }

    fun reset() {
        stopAnalysis()
        analysisRun++
        prepJob?.cancel()
        activeHistoryId = null
        lastQuestion = ""
        _selectedImageUri.value = null
        localImagePath = null
        _analysisSections.value = null
        _rawAnalysisText.value = ""
        _errorMessage.value = null
        _followUpMessages.value = emptyList()
        _isAnalyzing.value = false
    }
}
