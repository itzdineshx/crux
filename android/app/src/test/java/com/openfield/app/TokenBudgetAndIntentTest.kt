package com.openfield.app

import com.openfield.app.core.components.TokenBudgetEstimator
import com.openfield.app.feature.ai.IntentDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenBudgetAndIntentTest {

    @Test
    fun estimateTokens_handlesBlankAndProse() {
        assertEquals(0, TokenBudgetEstimator.estimateTokens(""))
        assertEquals(0, TokenBudgetEstimator.estimateTokens("   "))
        assertTrue(TokenBudgetEstimator.estimateTokens("Hello world!") in 2..5)
    }

    @Test
    fun estimateConversationTokens_includesMessagesAndDraft() {
        assertEquals(0, TokenBudgetEstimator.estimateConversationTokens(emptyList(), ""))
        val total = TokenBudgetEstimator.estimateConversationTokens(
            messages = listOf("Explain photosynthesis", "Plants convert sunlight into chemical energy."),
            draft = "Tell me more"
        )
        assertTrue(total > 100)
        assertTrue(total < TokenBudgetEstimator.DEFAULT_MAX_TOKENS)
    }

    @Test
    fun intentDetector_doesNotHijackSimpleArithmeticIntoLearn() {
        assertNull(IntentDetector.detect("What is 2 plus 2?"))
        assertNull(IntentDetector.detect("What is 15 * 4?"))
        assertEquals("EXPLAIN", IntentDetector.detect("Explain how photosynthesis works"))
    }
}
