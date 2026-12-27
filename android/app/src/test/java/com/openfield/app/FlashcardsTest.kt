package com.openfield.app

import com.openfield.app.feature.ai.mode.LearningLevel
import com.openfield.app.feature.ai.mode.LessonQuiz
import com.openfield.app.feature.ai.mode.LessonTerm
import com.openfield.app.feature.ai.mode.StructuredLesson
import com.openfield.app.feature.learn.buildFlashcardsFromLesson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlashcardsTest {

    @Test
    fun buildFlashcardsFromLesson_combinesQuizzesAndTerms() {
        val lesson = StructuredLesson(
            topic = "Electricity",
            level = LearningLevel.BEGINNER,
            title = "Basics of Electricity",
            overview = "Voltage, current, resistance.",
            sections = emptyList(),
            practicalExample = "A flashlight circuit.",
            quizzes = listOf(
                LessonQuiz(
                    question = "What unit measures resistance?",
                    options = listOf("Volt", "Ohm", "Ampere"),
                    correctOptionIndex = 1,
                    explanation = "Resistance is measured in Ohms."
                )
            ),
            terms = listOf(
                LessonTerm(term = "Voltage", meaning = "Electrical potential difference.")
            )
        )

        val cards = buildFlashcardsFromLesson(lesson)
        assertEquals(2, cards.size)
        assertEquals("Quiz", cards[0].category)
        assertTrue(cards[0].back.contains("Ohm"))
        assertEquals("Key Term", cards[1].category)
        assertEquals("Voltage", cards[1].front)
    }
}
