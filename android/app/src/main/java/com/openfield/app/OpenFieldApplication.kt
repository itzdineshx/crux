package com.openfield.app

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import com.openfield.app.data.local.OpenFieldDatabase
import com.openfield.app.data.repository.OpenFieldRepository
import com.openfield.app.feature.ai.engine.AiBackend
import com.openfield.app.feature.ai.engine.LiteRtLmEngine
import com.openfield.app.feature.ai.model.ModelDownloadManager
import com.openfield.app.feature.ai.model.ModelRepository
import com.openfield.app.feature.ai.model.ModelStorageManager
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class OpenFieldApplication : Application() {

    lateinit var database: OpenFieldDatabase
        private set

    lateinit var modelRepository: ModelRepository
        private set

    lateinit var aiEngine: LiteRtLmEngine
        private set

    lateinit var repository: OpenFieldRepository
        private set

    override fun onCreate() {
        super.onCreate()
        try {
            PDFBoxResourceLoader.init(this)
        } catch (ignored: Exception) {}

        database = OpenFieldDatabase.getInstance(this)
        val storageManager = ModelStorageManager(this)
        val downloadManager = ModelDownloadManager(storageManager)
        modelRepository = ModelRepository(this, storageManager, downloadManager)
        aiEngine = LiteRtLmEngine()
        val prefs = getSharedPreferences("openfield_prefs", Context.MODE_PRIVATE)
        val savedBackend = when (prefs.getString("inference_backend", "CPU")) {
            "GPU" -> AiBackend.GPU
            else -> AiBackend.CPU
        }
        val savedThreads = prefs.getInt("inference_cpu_threads", LiteRtLmEngine.DEFAULT_CPU_THREADS)
        val savedThinking = prefs.getBoolean("inference_thinking_mode", false)
        aiEngine.setRuntimePreferences(savedBackend, savedThreads)
        aiEngine.setThinkingEnabled(savedThinking)

        repository = OpenFieldRepository.initialize(
            context = this,
            database = database,
            modelRepository = modelRepository,
            aiEngine = aiEngine
        )
        aiEngine.setToolProvider(
            com.google.ai.edge.litertlm.tool(repository.appPluginManager.mobileTools)
        )
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::aiEngine.isInitialized) return
        when (level) {
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW,
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL,
            ComponentCallbacks2.TRIM_MEMORY_BACKGROUND,
            ComponentCallbacks2.TRIM_MEMORY_MODERATE,
            ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> aiEngine.trimMemory(clearAll = true)
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE,
            ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> aiEngine.trimMemory(clearAll = false)
        }
    }
}
