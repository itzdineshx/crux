package com.openfield.app.feature.settings

import java.util.Locale

data class StorageBreakdown(
    val modelBytes: Long,
    val packsDocsBytes: Long,
    val cacheBytes: Long,
    val totalBytes: Long,
    val modelWeight: Float,
    val packsDocsWeight: Float,
    val cacheWeight: Float,
    val formattedModelSize: String,
    val formattedPacksDocsSize: String,
    val formattedCacheSize: String
)

object StorageCalculator {
    fun parseFormattedSize(sizeStr: String): Long {
        val clean = sizeStr.trim().uppercase(Locale.US)
        val number = clean.filter { it.isDigit() || it == '.' }.toDoubleOrNull() ?: return 0L
        return when {
            clean.endsWith("GB") -> (number * 1024 * 1024 * 1024).toLong()
            clean.endsWith("MB") -> (number * 1024 * 1024).toLong()
            clean.endsWith("KB") -> (number * 1024).toLong()
            clean.endsWith("B") -> number.toLong()
            else -> number.toLong()
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0) return "0 MB"
        val gb = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        if (gb >= 1.0) {
            return String.format(Locale.US, "%.1f GB", gb)
        }
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        if (mb >= 1.0) {
            return String.format(Locale.US, "%.1f MB", mb)
        }
        val kb = bytes.toDouble() / 1024.0
        return String.format(Locale.US, "%.0f KB", kb)
    }

    fun calculateBreakdown(
        modelBytes: Long,
        packsDocsBytes: Long,
        cacheBytes: Long
    ): StorageBreakdown {
        val safeModel = modelBytes.coerceAtLeast(0L)
        val safePacksDocs = packsDocsBytes.coerceAtLeast(0L)
        val safeCache = cacheBytes.coerceAtLeast(0L)
        val total = safeModel + safePacksDocs + safeCache
        val denominator = if (total == 0L) 1L else total

        val mWeight = if (safeModel > 0) (safeModel.toFloat() / denominator).coerceIn(0.01f, 1f) else 0f
        val pWeight = if (safePacksDocs > 0) (safePacksDocs.toFloat() / denominator).coerceIn(0.01f, 1f) else 0f
        val cWeight = if (safeCache > 0) (safeCache.toFloat() / denominator).coerceIn(0.01f, 1f) else 0f

        return StorageBreakdown(
            modelBytes = safeModel,
            packsDocsBytes = safePacksDocs,
            cacheBytes = safeCache,
            totalBytes = total,
            modelWeight = mWeight,
            packsDocsWeight = pWeight,
            cacheWeight = cWeight,
            formattedModelSize = if (safeModel > 0) formatBytes(safeModel) else "Not downloaded",
            formattedPacksDocsSize = formatBytes(safePacksDocs),
            formattedCacheSize = formatBytes(safeCache)
        )
    }
}
