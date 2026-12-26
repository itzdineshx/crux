package com.openfield.app.feature.voice.call

/**
 * Buffers streaming tokens from the generative model and dispatches complete sentences on punctuation boundaries.
 * Enables ultra-low-latency streaming TTS by dispatching the first sentence to the audio queue
 * within ~1.2s while the rest of the response generates in the background.
 */
class SentenceStreamingBuffer(
    private val onSentenceReady: (sentence: String, isFirst: Boolean) -> Unit
) {
    private val buffer = StringBuilder()
    private var isFirstSentence = true
    private var totalSentencesEmitted = 0

    // Common abbreviations and honorifics that should NOT cause a premature sentence cut
    private val abbreviationRegex = Regex(
        "\\b(Mr|Mrs|Ms|Dr|Prof|Sr|Jr|vs|etc|i\\.e|e\\.g|approx|dept|univ|Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sep|Oct|Nov|Dec|No|v1|v2)\\.$",
        RegexOption.IGNORE_CASE
    )

    fun appendToken(token: String) {
        buffer.append(token)
        checkForCompleteSentence()
    }

    private fun checkForCompleteSentence() {
        val text = buffer.toString()
        var splitIndex = -1

        for (i in 0 until text.length) {
            val char = text[i]

            // Standard sentence boundaries: . ! ? \n
            val isSentenceBoundary = (char == '.' || char == '!' || char == '?' || char == '\n')

            // Low-latency early clause boundary: for the FIRST sentence only, flush on comma/semicolon/em-dash after 4+ words
            // (avoiding hyphens/colons so compound words and labels are never chopped mid-phrase)
            val isEarlyClauseBoundary = (isFirstSentence && (char == ',' || char == ';' || char == '—'))

            if (isSentenceBoundary || isEarlyClauseBoundary) {
                val isAtEnd = (i == text.length - 1)
                val hasTrailingSpaceOrNewline = !isAtEnd && (text[i + 1].isWhitespace() || text[i + 1] == '\n')

                if (hasTrailingSpaceOrNewline || (char == '\n' && text.length > 25)) {
                    val candidate = text.substring(0, i + 1).trim()
                    // Guard against abbreviations like "Dr." or "e.g."
                    if (char == '.' && abbreviationRegex.containsMatchIn(candidate)) {
                        continue
                    }
                    // Guard against decimals like "3.14"
                    if (char == '.' && i > 0 && i < text.length - 1 && text[i - 1].isDigit() && text[i + 1].isDigit()) {
                        continue
                    }

                    if (isEarlyClauseBoundary) {
                        // For early clause, dispatch once we have a natural short phrase (3+ words or 10+ chars)
                        val words = candidate.split(Regex("\\s+")).filter { it.isNotBlank() }
                        if (words.size >= 3 || candidate.length >= 10) {
                            splitIndex = i + 1
                            break
                        }
                    } else if (candidate.length >= 2) {
                        splitIndex = i + 1
                        break
                    }
                }
            }
        }

        if (splitIndex > 0) {
            val sentence = text.substring(0, splitIndex).trim()
            val remainder = text.substring(splitIndex).trimStart()
            buffer.clear()
            buffer.append(remainder)

            if (sentence.isNotBlank()) {
                val isFirst = isFirstSentence
                isFirstSentence = false
                totalSentencesEmitted++
                onSentenceReady(sentence, isFirst)
            }
        }
    }

    fun flush(): String? {
        val remaining = buffer.toString().trim()
        buffer.clear()
        if (remaining.isNotBlank()) {
            val isFirst = isFirstSentence
            isFirstSentence = false
            totalSentencesEmitted++
            onSentenceReady(remaining, isFirst)
            return remaining
        }
        return null
    }

    fun reset() {
        buffer.clear()
        isFirstSentence = true
        totalSentencesEmitted = 0
    }

    val emittedCount: Int get() = totalSentencesEmitted
}
