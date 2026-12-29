package com.openfield.app.feature.ai

/**
 * Lightweight keyword-based intent detector.
 * Returns a mode string (EXPLAIN, SOLVE, WRITE, SUMMARIZE, TRANSLATE) or null for general chat.
 * Pure Kotlin — no Android/Compose dependency.
 */
object IntentDetector {

    fun detect(prompt: String): String? {
        val p = prompt.lowercase().trim()
        if (p.length < 6) return null
        return when {
            matchesTranslate(p) -> "TRANSLATE"
            matchesSummarize(p) -> "SUMMARIZE"
            matchesWrite(p) -> "WRITE"
            matchesSolve(p) -> "SOLVE"
            matchesLearn(p) -> "EXPLAIN"
            else -> null
        }
    }

    private fun matchesLearn(p: String): Boolean {
        // Do not hijack simple arithmetic or short factual lookups into Learn mode
        if (p.matches(Regex("^what is \\d+[\\s+\\-*/^x×÷a-z]*\\d+\\??$")) ||
            p.contains(" plus ") || p.contains(" minus ") || p.contains(" divided by ") || p.contains(" times ")
        ) {
            return false
        }
        return p.startsWith("explain ") ||
            p.startsWith("what is ") || p.startsWith("what are ") ||
            p.startsWith("how does ") || p.startsWith("how do ") ||
            p.startsWith("teach me ") || p.startsWith("learn about ") ||
            p.startsWith("help me understand ") || p.startsWith("tell me about ") ||
            p.startsWith("why does ") || p.startsWith("why do ") ||
            p.startsWith("describe how ") || p.startsWith("what causes ") ||
            p.contains("how does it work") || p.contains("how it works") ||
            (p.contains("explain") && p.length < 80)
    }

    private fun matchesSolve(p: String) =
        p.contains(" not working") || p.contains("doesn't work") || p.contains("does not work") ||
        p.contains(" won't ") || p.contains(" wont ") || p.contains("broken") ||
        p.startsWith("fix ") || p.contains("how to fix ") || p.contains("can't fix") ||
        p.contains("troubleshoot") || p.contains("repair") ||
        p.contains("not turning on") || p.contains("keeps crashing") || p.contains("keeps restarting") ||
        p.contains("stopped working") || p.contains("problem with my ") || p.contains("issue with my ") ||
        (p.startsWith("my ") && (p.contains(" broken") || p.contains(" not ") || p.contains(" keeps ")))

    private fun matchesWrite(p: String) =
        p.startsWith("write a ") || p.startsWith("write an ") ||
        p.startsWith("draft a ") || p.startsWith("draft an ") ||
        p.startsWith("compose a ") || p.startsWith("compose an ") ||
        p.startsWith("write me a ") || p.startsWith("write me an ") ||
        p.startsWith("help me write ") ||
        (p.startsWith("create a ") && (
            p.contains(" letter") || p.contains(" email") || p.contains(" essay") ||
            p.contains(" report") || p.contains(" document") || p.contains(" message")
        ))

    private fun matchesSummarize(p: String) =
        p.startsWith("summarize ") || p.startsWith("summarise ") ||
        p.startsWith("summary of ") || p.startsWith("give me a summary") ||
        p.contains("key points of") || p.contains("main points of") ||
        p.contains("tldr") || p.contains("tl;dr")

    private fun matchesTranslate(p: String) =
        p.startsWith("translate ") || p.contains("translate this") ||
        p.contains(" in spanish") || p.contains(" in french") || p.contains(" in german") ||
        p.contains(" in hindi") || p.contains(" in arabic") || p.contains(" in chinese") ||
        p.contains(" in japanese") || p.contains(" in portuguese") || p.contains(" in italian") ||
        p.contains(" in korean") || p.contains(" in russian")
}
