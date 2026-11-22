package com.openfield.app

import com.openfield.app.feature.ai.IntentDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IntentDetectorTest {

    @Test
    fun detect_returnsNullForShortOrEmptyInput() {
        assertNull(IntentDetector.detect(""))
        assertNull(IntentDetector.detect("   "))
        assertNull(IntentDetector.detect("hi"))
        assertNull(IntentDetector.detect("help"))
    }

    @Test
    fun detect_matchesExplainRoutes() {
        assertEquals("EXPLAIN", IntentDetector.detect("explain how photosynthesis works"))
        assertEquals("EXPLAIN", IntentDetector.detect("what is quantum entanglement?"))
        assertEquals("EXPLAIN", IntentDetector.detect("what are black holes?"))
        assertEquals("EXPLAIN", IntentDetector.detect("how does an engine work?"))
        assertEquals("EXPLAIN", IntentDetector.detect("teach me about machine learning"))
        assertEquals("EXPLAIN", IntentDetector.detect("learn about relativity"))
        assertEquals("EXPLAIN", IntentDetector.detect("tell me about Mars"))
    }

    @Test
    fun detect_matchesSolveRoutes() {
        assertEquals("SOLVE", IntentDetector.detect("my phone is not working"))
        assertEquals("SOLVE", IntentDetector.detect("multimeter doesn't work"))
        assertEquals("SOLVE", IntentDetector.detect("screen is broken"))
        assertEquals("SOLVE", IntentDetector.detect("fix my wifi connection"))
        assertEquals("SOLVE", IntentDetector.detect("how to fix a leaking pipe"))
        assertEquals("SOLVE", IntentDetector.detect("laptop keeps crashing"))
        assertEquals("SOLVE", IntentDetector.detect("troubleshoot blue screen error"))
    }

    @Test
    fun detect_matchesWriteRoutes() {
        assertEquals("WRITE", IntentDetector.detect("write an email to my manager"))
        assertEquals("WRITE", IntentDetector.detect("draft a proposal for funding"))
        assertEquals("WRITE", IntentDetector.detect("compose a letter of recommendation"))
        assertEquals("WRITE", IntentDetector.detect("help me write an apology note"))
    }

    @Test
    fun detect_matchesSummarizeRoutes() {
        assertEquals("SUMMARIZE", IntentDetector.detect("summarize this research article"))
        assertEquals("SUMMARIZE", IntentDetector.detect("summarise the meeting notes"))
        assertEquals("SUMMARIZE", IntentDetector.detect("summary of the French Revolution"))
        assertEquals("SUMMARIZE", IntentDetector.detect("give me a summary of Chapter 3"))
        assertEquals("SUMMARIZE", IntentDetector.detect("what is the tl;dr of this book?"))
    }

    @Test
    fun detect_matchesTranslateRoutes() {
        assertEquals("TRANSLATE", IntentDetector.detect("translate this sentence"))
        assertEquals("TRANSLATE", IntentDetector.detect("how do you say hello in spanish?"))
        assertEquals("TRANSLATE", IntentDetector.detect("translate good morning in hindi"))
        assertEquals("TRANSLATE", IntentDetector.detect("say thank you in french"))
    }

    @Test
    fun detect_handlesMixedCaseAndWhitespace() {
        assertEquals("EXPLAIN", IntentDetector.detect("   EXPLAIN HOW RAM WORKS   "))
        assertEquals("SOLVE", IntentDetector.detect("  My Phone IS Broken  "))
    }

    @Test
    fun detect_handlesVeryLongInputWithoutHanging() {
        val longInput = "explain " + "concept ".repeat(500)
        val result = IntentDetector.detect(longInput)
        assertEquals("EXPLAIN", result)
    }

    @Test
    fun detect_returnsNullForGeneralConversationalChat() {
        assertNull(IntentDetector.detect("I had a great day today, let's chat!"))
        assertNull(IntentDetector.detect("Tell me a funny joke about robots."))
        assertNull(IntentDetector.detect("Good evening, what can you do for me?"))
    }
}
