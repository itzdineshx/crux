package com.openfield.app.feature.ai.model

// IMPORTANT — LiteRT-LM runtime vs. .litertlm container compatibility
// -------------------------------------------------------------------
// The Gemma-family on-device `.litertlm` artifacts stamp a container version
// (`major_version` / `minor_version`) in their header. The native LiteRT-LM
// loader will mmap and walk every section of a container it does not fully
// support, and then call abort() from inside `nativeCreateEngine` when it
// tries to wire a sub-engine (audio adapter / vision adapter / tokenizer) up
// to a backend plan. That is a SIGABRT, not a Java Throwable — it cannot be
// caught in Kotlin. If this app starts to SIGABRT on first inference, confirm
// in logcat that the container version printed by `LitertLmLoader::Initialize`
// matches a runtime version this build actually depends on (see
// `litertlm` in gradle/libs.versions.toml). Mismatches here are the single
// most common cause of the "model downloads but chat crashes" bug.

data class ModelInfo(
    val id: String,
    val displayName: String,
    val shortName: String = displayName,
    val description: String,
    val fileName: String,
    val sizeBytes: Long,
    val formattedSize: String,
    val downloadUrl: String,
    val repository: String,
    val sha256: String? = null,
    val supportsVision: Boolean = true,
    val isRecommended: Boolean = true,
    val contextLength: Int = 4096,
    val recommendedRamGb: Int = 6,
    val tierLabel: String = "Recommended"
)

object ModelCatalog {
    val GEMMA_4_E2B = ModelInfo(
        id = "gemma-4-e2b-it",
        displayName = "Gemma 4 E2B IT",
        shortName = "Gemma 4 E2B",
        description = "Balanced on-device multimodal model for chat, vision, documents, and troubleshooting.",
        fileName = "gemma-4-E2B-it.litertlm",
        sizeBytes = 2_588_147_712L,
        formattedSize = "2.58 GB",
        downloadUrl = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/2e12bfd869b2962984f97a1f2a26807316d534cc/gemma-4-E2B-it.litertlm",
        repository = "litert-community/gemma-4-E2B-it-litert-lm",
        sha256 = "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c",
        supportsVision = true,
        isRecommended = true,
        contextLength = 4096,
        recommendedRamGb = 6,
        tierLabel = "Recommended"
    )

    val GEMMA_4_E4B = ModelInfo(
        id = "gemma-4-e4b-it",
        displayName = "Gemma 4 E4B IT",
        shortName = "Gemma 4 E4B",
        description = "Higher-capacity multimodal model for flagship phones (8 GB+ RAM). Better reasoning and vision.",
        fileName = "gemma-4-E4B-it.litertlm",
        sizeBytes = 3_486_040_064L,
        formattedSize = "3.25 GB",
        downloadUrl = "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/b36a48015f01c40eb6f973fc4dd3b7e67d1f734e/gemma-4-E4B-it.litertlm",
        repository = "litert-community/gemma-4-E4B-it-litert-lm",
        sha256 = "5fe10535721076d52470ace26f54952b1648fbbaf5e56f707e5432a74dc5bd1d",
        supportsVision = true,
        isRecommended = false,
        contextLength = 4096,
        recommendedRamGb = 8,
        tierLabel = "Flagship"
    )

    val QWEN_3_0_6B = ModelInfo(
        id = "qwen3-0.6b",
        displayName = "Qwen3 0.6B (INT8)",
        shortName = "Qwen3 0.6B",
        description = "Ultra-lightweight text-only model for low-RAM devices (3–4 GB). Fast chat; no image analysis.",
        fileName = "Qwen3-0.6B.litertlm",
        sizeBytes = 613_722_264L,
        formattedSize = "585 MB",
        downloadUrl = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/8d42ab5f1db14cad987fac57aeb17d070f9e180d/Qwen3-0.6B.litertlm",
        repository = "litert-community/Qwen3-0.6B",
        sha256 = "c5f39b4191926786c3e6668b62af4d6eb15248dfc7a5348252a9b406f33f2108",
        supportsVision = false,
        isRecommended = false,
        contextLength = 4096,
        recommendedRamGb = 3,
        tierLabel = "Lite · Text-only"
    )

    val ALL_MODELS = listOf(GEMMA_4_E2B, GEMMA_4_E4B, QWEN_3_0_6B)

    fun findById(id: String): ModelInfo? = ALL_MODELS.find { it.id == id }
    fun findByFileName(fileName: String): ModelInfo? =
        ALL_MODELS.find { it.fileName.equals(fileName, ignoreCase = true) }
}
