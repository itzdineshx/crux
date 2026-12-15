package com.openfield.app

import com.openfield.app.feature.voice.call.SentenceStreamingBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SentenceStreamingBufferTest {

    @Test
    fun buffer_splitsSentencesOnPunctuationBoundaries() {
        val sentences = mutableListOf<String>()
        val firstFlags = mutableListOf<Boolean>()

        val buffer = SentenceStreamingBuffer { sentence, isFirst ->
            sentences.add(sentence)
            firstFlags.add(isFirst)
        }

        val tokens = listOf("Hello", " there! ", "How", " are", " you", " doing", " today? ", "I", " am", " CRUX.")
        for (token in tokens) {
            buffer.appendToken(token)
        }
        buffer.flush()

        assertEquals(3, sentences.size)
        assertEquals("Hello there!", sentences[0])
        assertEquals("How are you doing today?", sentences[1])
        assertEquals("I am CRUX.", sentences[2])

        assertTrue(firstFlags[0])
        assertTrue(!firstFlags[1])
        assertTrue(!firstFlags[2])
    }

    @Test
    fun buffer_doesNotSplitOnAbbreviations() {
        val sentences = mutableListOf<String>()
        val buffer = SentenceStreamingBuffer { sentence, _ ->
            sentences.add(sentence)
        }

        val text = "Dr. Smith went to the market e.g. for apples. It was a sunny day."
        for (word in text.split(" ")) {
            buffer.appendToken("$word ")
        }
        buffer.flush()

        assertEquals(2, sentences.size)
        assertEquals("Dr. Smith went to the market e.g. for apples.", sentences[0])
        assertEquals("It was a sunny day.", sentences[1])
    }

    @Test
    fun buffer_doesNotSplitOnDecimals() {
        val sentences = mutableListOf<String>()
        val buffer = SentenceStreamingBuffer { sentence, _ ->
            sentences.add(sentence)
        }

        buffer.appendToken("The ratio is 3.14 approximately. ")
        buffer.appendToken("And another line.")
        buffer.flush()

        assertEquals(2, sentences.size)
        assertEquals("The ratio is 3.14 approximately.", sentences[0])
        assertEquals("And another line.", sentences[1])
    }

    @Test
    fun buffer_flushesRemainingTextWithoutPunctuation() {
        val sentences = mutableListOf<String>()
        val buffer = SentenceStreamingBuffer { sentence, _ ->
            sentences.add(sentence)
        }

        buffer.appendToken("This is an unclosed sentence")
        buffer.flush()

        assertEquals(1, sentences.size)
        assertEquals("This is an unclosed sentence", sentences[0])
    }

    @Test
    fun buffer_flushesFirstClauseEarlyOnCommaForSubSecondLatency() {
        val sentences = mutableListOf<String>()
        val firstFlags = mutableListOf<Boolean>()
        val buffer = SentenceStreamingBuffer { sentence, isFirst ->
            sentences.add(sentence)
            firstFlags.add(isFirst)
        }

        buffer.appendToken("Sure, absolutely, ")
        buffer.appendToken("I can help you with that right away. ")
        buffer.flush()

        assertEquals(2, sentences.size)
        assertEquals("Sure, absolutely,", sentences[0])
        assertEquals("I can help you with that right away.", sentences[1])
        assertTrue(firstFlags[0])
        assertTrue(!firstFlags[1])
    }

    @Test
    fun buffer_handlesEllipsisAndQuotesGracefully() {
        val sentences = mutableListOf<String>()
        val buffer = SentenceStreamingBuffer { sentence, _ ->
            sentences.add(sentence)
        }

        buffer.appendToken("Thinking... ")
        buffer.appendToken("He said, \"This is ready.\" ")
        buffer.appendToken("Next topic.")
        buffer.flush()

        assertTrue(sentences.isNotEmpty())
        assertEquals("Thinking...", sentences[0])
    }
}
