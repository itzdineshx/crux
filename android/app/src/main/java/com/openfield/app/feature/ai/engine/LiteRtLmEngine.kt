package com.openfield.app.feature.ai.engine
import com.google.ai.edge.litertlm.Contents
import android.util.Log
import com.openfield.app.core.util.PerformanceTracker
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "OpenField/LiteRtLm"

val Message.text: String
    get() = contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }

class LiteRtLmEngine : LocalAiEngine {

    private val _engineState = MutableStateFlow<AiEngineState>(AiEngineState.Uninitialized)
    override val engineState: StateFlow<AiEngineState> = _engineState.asStateFlow()

    @Volatile
    private var currentCapabilities: AiCapabilities? = null
    override val capabilities: AiCapabilities?
        get() = currentCapabilities

    @Volatile
    private var activeEngine: Engine? = null
    private val initMutex = Mutex()
    private val inferenceMutex = Mutex()

    // Cache of active conversations per session
    private val sessionConversations = LinkedHashMap<String, Conversation>(4, 0.75f, true)
    private val sessionConfigs = HashMap<String, AiGenerationConfig>()
    @Volatile
    private var activeConversation: Conversation? = null

    // Runtime inference preferences (applied on next initialize() call)
    @Volatile
    private var configuredBackend: AiBackend = AiBackend.CPU
    @Volatile
    private var configuredCpuThreads: Int = DEFAULT_CPU_THREADS
    @Volatile
    private var configuredThinkingEnabled: Boolean = false
    @Volatile
    private var configuredToolProvider: com.google.ai.edge.litertlm.ToolProvider? = null
    private val sessionThinkingModes = HashMap<String, Boolean>()

    fun setToolProvider(provider: com.google.ai.edge.litertlm.ToolProvider?) {
        configuredToolProvider = provider
    }

    fun setRuntimePreferences(backend: AiBackend, cpuThreads: Int) {
        configuredBackend = if (backend == AiBackend.GPU) AiBackend.GPU else AiBackend.CPU
        val maxThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, MAX_CPU_THREADS)
        configuredCpuThreads = cpuThreads.coerceIn(1, maxThreads)
    }

    fun setThinkingEnabled(enabled: Boolean) {
        if (configuredThinkingEnabled != enabled) {
            configuredThinkingEnabled = enabled
            trimMemory(clearAll = true)
        }
    }

    fun isThinkingEnabled(): Boolean = configuredThinkingEnabled

    fun getRuntimePreferences(): Pair<AiBackend, Int> = configuredBackend to configuredCpuThreads

    /**
     * Releases idle cached [Conversation] KV-cache buffers under Android memory pressure.
     * Never closes the currently generating conversation.
     */
    fun trimMemory(clearAll: Boolean) {
        val currentActive = activeConversation
        synchronized(sessionConversations) {
            if (clearAll) {
                val iterator = sessionConversations.entries.iterator()
                while (iterator.hasNext()) {
                    val entry = iterator.next()
                    if (entry.value !== currentActive) {
                        try { entry.value.close() } catch (ignored: Exception) {}
                        sessionConfigs.remove(entry.key)
                        iterator.remove()
                    }
                }
            } else {
                while (sessionConversations.size > 1) {
                    val iterator = sessionConversations.entries.iterator()
                    val candidate = iterator.next()
                    if (candidate.value === currentActive && iterator.hasNext()) {
                        val second = iterator.next()
                        try { second.value.close() } catch (ignored: Exception) {}
                        sessionConfigs.remove(second.key)
                        iterator.remove()
                    } else if (candidate.value !== currentActive) {
                        try { candidate.value.close() } catch (ignored: Exception) {}
                        sessionConfigs.remove(candidate.key)
                        iterator.remove()
                    } else {
                        break
                    }
                }
            }
        }
        PerformanceTracker.updateMemory()
    }

    override fun isReady(): Boolean = _engineState.value is AiEngineState.Ready

    override suspend fun initialize(
        modelFile: File,
        preferredBackend: AiBackend
    ): Result<Unit> = initMutex.withLock {
        withContext(Dispatchers.Default) {
            try {
                if (!modelFile.exists() || !modelFile.isFile) {
                    val error = AiEngineException("Model file does not exist at ${modelFile.absolutePath}")
                    _engineState.value = AiEngineState.Error(error.message ?: "File not found", error)
                    return@withContext Result.failure(error)
                }

                // Pre-flight size check — the native LiteRT loader will segfault on
                // truncated or placeholder files. Reject anything that looks obviously wrong
                // before touching JNI.
                val minReasonableSize = 50_000_000L
                if (modelFile.length() < minReasonableSize) {
                    val error = AiEngineException(
                        "Model file is too small to be a valid LiteRT artifact (${modelFile.length()} bytes). Re-download the model."
                    )
                    _engineState.value = AiEngineState.Error(error.message ?: "Invalid model", error)
                    return@withContext Result.failure(error)
                }

                if (!modelFile.canRead()) {
                    val error = AiEngineException("Cannot read model file at ${modelFile.absolutePath}")
                    _engineState.value = AiEngineState.Error(error.message ?: "No read permission", error)
                    return@withContext Result.failure(error)
                }

                _engineState.value = AiEngineState.Loading(modelFile.absolutePath)
                unloadInternal()

                // On mobile ARM64 big.LITTLE architectures, mobile CPUs typically feature 2
                // high-performance cores and 4-6 efficiency cores. Default is 2 threads to avoid
                // thread-barrier stalls, overridable via Settings within safe core bounds.
                val maxThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, MAX_CPU_THREADS)
                val optimalCpuThreads = configuredCpuThreads.coerceIn(1, maxThreads)
                val effectiveBackend = if (preferredBackend == AiBackend.AUTO) {
                    configuredBackend
                } else {
                    preferredBackend
                }
                val targetBackend = when (effectiveBackend) {
                    AiBackend.GPU -> Backend.GPU()
                    AiBackend.CPU, AiBackend.AUTO -> Backend.CPU(optimalCpuThreads, optimalCpuThreads)
                }

                val visionBackend = when (effectiveBackend) {
                    AiBackend.GPU -> Backend.GPU()
                    AiBackend.CPU, AiBackend.AUTO -> Backend.CPU(optimalCpuThreads, optimalCpuThreads)
                }

                var backendLabel = when (effectiveBackend) {
                    AiBackend.GPU -> "GPU"
                    AiBackend.CPU, AiBackend.AUTO -> "CPU (${optimalCpuThreads}T)"
                }

                val modelInfo = com.openfield.app.feature.ai.model.ModelCatalog.findByFileName(modelFile.name)
                val supportsVision = modelInfo?.supportsVision ?: true
                val maxTokens = modelInfo?.contextLength ?: 4096

                val initStart = System.currentTimeMillis()
                var createdEngine: Engine? = null
                val candidate = try {
                    val engineConfig = EngineConfig(
                        modelPath = modelFile.absolutePath,
                        backend = targetBackend,
                        visionBackend = if (supportsVision) visionBackend else null,
                        maxNumTokens = maxTokens,
                        maxNumImages = if (supportsVision) 1 else null
                    )
                    Log.i(
                        TAG,
                        "About to construct Engine: path=${modelFile.absolutePath} size=${modelFile.length()} backend=$backendLabel"
                    )
                    Engine(engineConfig).also {
                        createdEngine = it
                        it.initialize()
                    }
                } catch (gpuError: Exception) {
                    try { createdEngine?.close() } catch (ignored: Exception) {}
                    createdEngine = null
                    if (effectiveBackend == AiBackend.GPU) {
                        Log.w(TAG, "GPU backend failed (${gpuError.message}); falling back to CPU (${optimalCpuThreads}T)")
                        backendLabel = "CPU (${optimalCpuThreads}T fallback)"
                        val cpuBackend = Backend.CPU(optimalCpuThreads, optimalCpuThreads)
                        val fallbackConfig = EngineConfig(
                            modelPath = modelFile.absolutePath,
                            backend = cpuBackend,
                            visionBackend = if (supportsVision) cpuBackend else null,
                            maxNumTokens = maxTokens,
                            maxNumImages = if (supportsVision) 1 else null
                        )
                        Engine(fallbackConfig).also { it.initialize() }
                    } else {
                        throw gpuError
                    }
                }
                val initElapsed = System.currentTimeMillis() - initStart
                PerformanceTracker.recordColdInit(initElapsed, backendLabel)
                Log.i(TAG, "Engine.initialize() returned OK on $backendLabel in ${initElapsed}ms")

                activeEngine = candidate

                val caps = AiCapabilities(
                    modelId = modelInfo?.id ?: "gemma-4-e2b-it",
                    modelName = modelInfo?.displayName ?: modelFile.nameWithoutExtension,
                    supportsVision = supportsVision,
                    supportsStreaming = true,
                    maxContextLength = modelInfo?.contextLength ?: 4096,
                    activeBackend = backendLabel
                )
                currentCapabilities = caps
                _engineState.value = AiEngineState.Ready(caps)

                Result.success(Unit)
                // The two catches below can only ever fire for Java-side failures.
                // A native CHECK/FATAL/abort() inside liblitertlm_jni.so bypasses all of
                // these and ends the process. Do not add messaging here that implies
                // these blocks "recover" from a native crash — they do not.
            } catch (e: OutOfMemoryError) {
                val ex = AiEngineException(
                    "Java heap is exhausted during model load. Close other apps and try again.",
                    e
                )
                _engineState.value = AiEngineState.Error(ex.message ?: "Out of memory", ex)
                Result.failure(ex)
            } catch (e: UnsatisfiedLinkError) {
                val ex = AiEngineException(
                    "The LiteRT-LM native library is not available for this ABI. Check that the APK " +
                        "ships the arm64-v8a .so and that the installed runtime version matches " +
                        "the .litertlm container version stamped in the model header.",
                    e
                )
                _engineState.value = AiEngineState.Error(ex.message ?: "Native runtime missing", ex)
                Result.failure(ex)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "Failed to load LiteRT model: ${e.message}", e)
                val ex = AiEngineException("Failed to load LiteRT model: ${e.message}", e)
                _engineState.value = AiEngineState.Error(ex.message ?: "Init error", ex)
                Result.failure(ex)
            }
        }
    }

    private fun getOrCreateConversation(
        sessionId: String?,
        config: AiGenerationConfig
    ): Conversation {
        val engine = activeEngine ?: throw AiEngineException("LiteRT-LM engine is not initialized")

        if (sessionId != null) {
            synchronized(sessionConversations) {
                val existing = sessionConversations[sessionId]
                val existingConfig = sessionConfigs[sessionId]
                val existingThinking = sessionThinkingModes[sessionId]
                if (existing != null && existing.isAlive && existingConfig == config && existingThinking == configuredThinkingEnabled) {
                    return existing
                }
                if (existing != null) {
                    try { existing.close() } catch (ignored: Exception) {}
                    sessionConversations.remove(sessionId)
                    sessionConfigs.remove(sessionId)
                    sessionThinkingModes.remove(sessionId)
                }
            }
        }

        val samplerConfig = SamplerConfig(
            topK = config.topK,
            topP = config.topP,
            temperature = config.temperature,
            seed = 0
        )

        val isQwen = currentCapabilities?.modelId?.startsWith("qwen", ignoreCase = true) == true
        val isFunctionGemma = currentCapabilities?.modelId?.startsWith("functiongemma", ignoreCase = true) == true
        val thinkingDirective = when {
            isFunctionGemma -> "You are FunctionGemma, an on-device mobile action assistant. Always call the matching tool when the user asks to send a WhatsApp message, SMS, email, create a calendar event, set an alarm, add a task, or open the browser."
            isQwen && configuredThinkingEnabled -> "/think"
            isQwen && !configuredThinkingEnabled -> "/no_think\nAnswer directly and concisely."
            !isQwen && configuredThinkingEnabled -> "Think step by step and show your reasoning clearly before giving the final answer."
            else -> "Answer directly and concisely without unnecessary preamble."
        }
        val effectiveSystemPrompt = listOfNotNull(
            config.systemPrompt?.takeIf { it.isNotBlank() },
            thinkingDirective
        ).joinToString("\n\n")

        val systemInstruction = effectiveSystemPrompt.takeIf { it.isNotBlank() }?.let {
            Contents.of(it)
        }

        val activeTools = if (isFunctionGemma && configuredToolProvider != null) {
            listOf(configuredToolProvider!!)
        } else {
            emptyList()
        }
        val convConfig = ConversationConfig(
            systemInstruction = systemInstruction,
            tools = activeTools,
            samplerConfig = samplerConfig,
            automaticToolCalling = activeTools.isNotEmpty(),
            maxOutputToken = config.maxTokens
        )

        val conversation = engine.createConversation(convConfig)
        if (sessionId != null) {
            synchronized(sessionConversations) {
                sessionConversations.put(sessionId, conversation)?.close()
                sessionConfigs[sessionId] = config
                sessionThinkingModes[sessionId] = configuredThinkingEnabled
                if (sessionConversations.size > 2) {
                    val oldest = sessionConversations.entries.iterator()
                    val evictedEntry = oldest.next()
                    val evictedKey = evictedEntry.key
                    val evicted = evictedEntry.value
                    oldest.remove()
                    sessionConfigs.remove(evictedKey)
                    sessionThinkingModes.remove(evictedKey)
                    try { evicted.close() } catch (ignored: Exception) {}
                }
            }
        }
        return conversation
    }

    private fun streamWithConversation(
        sessionId: String?,
        promptLabel: String,
        config: AiGenerationConfig,
        closeOnFinish: Boolean,
        messageBuilder: () -> Message
    ): Flow<String> = flow {
        inferenceMutex.withLock {
            val conversation = getOrCreateConversation(sessionId, config)
            activeConversation = conversation
            val startTime = System.currentTimeMillis()
            var firstTokenAtMs = 0L
            var emittedChunks = 0

            try {
                _engineState.value = AiEngineState.Generating(promptLabel)
                val message = messageBuilder()
                var accumulated = ""

                conversation.sendMessageAsync(message).collect { responseMsg ->
                    val chunkText = responseMsg.text

                    if (chunkText.isNotEmpty()) {
                        if (firstTokenAtMs == 0L) {
                            firstTokenAtMs = System.currentTimeMillis()
                            PerformanceTracker.recordTimeToFirstToken(firstTokenAtMs - startTime)
                        }
                        emittedChunks++

                        if (chunkText.startsWith(accumulated) && accumulated.isNotEmpty()) {
                            val delta = chunkText.substring(accumulated.length)
                            accumulated = chunkText
                            if (delta.isNotEmpty()) emit(delta)
                        } else {
                            accumulated += chunkText
                            emit(chunkText)
                        }
                    }
                }
            } catch (c: CancellationException) {
                conversation.cancelProcess()
                throw c
            } finally {
                val endTime = System.currentTimeMillis()
                // Measure true decode throughput excluding prefill/TTFT latency when multiple chunks arrive.
                val decodeDurationMs = if (firstTokenAtMs > 0L && emittedChunks > 1) {
                    (endTime - firstTokenAtMs).coerceAtLeast(1L)
                } else {
                    (endTime - startTime).coerceAtLeast(1L)
                }
                val decodeCount = if (firstTokenAtMs > 0L && emittedChunks > 1) emittedChunks - 1 else emittedChunks
                PerformanceTracker.recordGenerationStats(decodeCount, decodeDurationMs)
                if (closeOnFinish) {
                    try { conversation.close() } catch (ignored: Exception) {}
                }
                activeConversation = null
                currentCapabilities?.let { _engineState.value = AiEngineState.Ready(it) }
            }
        }
    }.flowOn(Dispatchers.Default)

    private fun applyModelPromptDirective(prompt: String): String {
        val isQwen = currentCapabilities?.modelId?.startsWith("qwen", ignoreCase = true) == true
        return if (isQwen) {
            if (configuredThinkingEnabled) "$prompt\n/think" else "$prompt\n/no_think"
        } else {
            prompt
        }
    }

    override fun generateStream(
        prompt: String,
        config: AiGenerationConfig
    ): Flow<String> = streamWithConversation(
        sessionId = null,
        promptLabel = prompt,
        config = config,
        closeOnFinish = true,
        messageBuilder = { Message.user(Contents.of(applyModelPromptDirective(prompt))) }
    )

    override fun generateConversationStream(
        sessionId: String,
        prompt: String,
        config: AiGenerationConfig
    ): Flow<String> = streamWithConversation(
        sessionId = sessionId,
        promptLabel = prompt,
        config = config,
        closeOnFinish = false,
        messageBuilder = { Message.user(Contents.of(applyModelPromptDirective(prompt))) }
    )

    override fun generateWithImageStream(
        imagePath: String,
        prompt: String,
        config: AiGenerationConfig
    ): Flow<String> = flow {
        val caps = currentCapabilities ?: throw AiEngineException("Local AI model is not initialized")
        if (!caps.supportsVision) {
            throw AiEngineException("Vision capability is not available for ${caps.modelName}.")
        }
        streamWithConversation(
            sessionId = null,
            promptLabel = prompt,
            config = config,
            closeOnFinish = true,
            messageBuilder = {
                Message.user(
                    Contents.of(
                        Content.ImageFile(imagePath),
                        Content.Text(prompt)
                    )
                )
            }
        ).collect { emit(it) }
    }

    override fun cancelGeneration() {
        activeConversation?.cancelProcess()
    }

    override suspend fun unload() = initMutex.withLock {
        inferenceMutex.withLock {
            withContext(Dispatchers.Default) {
                unloadInternal()
                _engineState.value = AiEngineState.Uninitialized
            }
        }
    }

    private fun unloadInternal() {
        synchronized(sessionConversations) {
            for ((_, conv) in sessionConversations) {
                try { conv.close() } catch (ignored: Exception) {}
            }
            sessionConversations.clear()
            sessionConfigs.clear()
            sessionThinkingModes.clear()
        }
        activeConversation = null

        try {
            activeEngine?.close()
        } catch (ignored: Exception) {}
        activeEngine = null
        currentCapabilities = null
    }

    override fun close() {
        unloadInternal()
        _engineState.value = AiEngineState.Uninitialized
    }

    companion object {
        const val DEFAULT_CPU_THREADS = 2
        const val MAX_CPU_THREADS = 4
    }
}
