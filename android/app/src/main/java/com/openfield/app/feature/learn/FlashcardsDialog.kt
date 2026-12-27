package com.openfield.app.feature.learn

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openfield.app.core.theme.OpenFieldBackground
import com.openfield.app.core.theme.OpenFieldCardBorder
import com.openfield.app.core.theme.OpenFieldNavyText
import com.openfield.app.core.theme.OpenFieldPrimaryBlue
import com.openfield.app.core.theme.OpenFieldPrimaryBlueLight
import com.openfield.app.core.theme.OpenFieldSecondaryBackground
import com.openfield.app.core.theme.OpenFieldSecondaryText
import com.openfield.app.feature.ai.mode.StructuredLesson

data class FlashcardItem(
    val front: String,
    val back: String,
    val category: String
)

fun buildFlashcardsFromLesson(lesson: StructuredLesson): List<FlashcardItem> {
    val cards = mutableListOf<FlashcardItem>()
    lesson.quizzes.forEach { quiz ->
        val correctAnswer = quiz.options.getOrNull(quiz.correctOptionIndex).orEmpty()
        val backText = buildString {
            if (correctAnswer.isNotBlank()) appendLine(correctAnswer)
            if (quiz.explanation.isNotBlank()) append(quiz.explanation)
        }.trim()
        if (quiz.question.isNotBlank() && backText.isNotBlank()) {
            cards.add(FlashcardItem(quiz.question, backText, "Quiz"))
        }
    }
    lesson.terms.forEach { term ->
        if (term.term.isNotBlank() && term.meaning.isNotBlank()) {
            cards.add(FlashcardItem(term.term, term.meaning, "Key Term"))
        }
    }
    return cards
}

@Composable
fun FlashcardsDialog(
    title: String,
    cards: List<FlashcardItem>,
    onDismiss: () -> Unit
) {
    if (cards.isEmpty()) return
    var index by remember { mutableIntStateOf(0) }
    var showBack by remember(index) { mutableStateOf(false) }
    val card = cards[index.coerceIn(0, cards.lastIndex)]

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OpenFieldBackground,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Flashcards",
                    fontWeight = FontWeight.Bold,
                    color = OpenFieldNavyText,
                    fontSize = 18.sp
                )
                Text(
                    text = "${index + 1} / ${cards.size}",
                    color = OpenFieldPrimaryBlue,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "$title · ${card.category}",
                    style = MaterialTheme.typography.labelSmall.copy(color = OpenFieldSecondaryText)
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (showBack) OpenFieldPrimaryBlueLight else OpenFieldSecondaryBackground,
                    border = BorderStroke(1.dp, if (showBack) OpenFieldPrimaryBlue.copy(alpha = 0.4f) else OpenFieldCardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showBack = !showBack }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = if (showBack) "ANSWER" else "PROMPT",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = OpenFieldPrimaryBlue,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                )
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = if (showBack) card.back else card.front,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = OpenFieldNavyText,
                                    fontWeight = if (showBack) FontWeight.Normal else FontWeight.SemiBold,
                                    lineHeight = 20.sp
                                ),
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = if (showBack) "Tap to see prompt" else "Tap to reveal answer",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = OpenFieldSecondaryText.copy(alpha = 0.75f)
                                )
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (index < cards.lastIndex) index++ else onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = OpenFieldPrimaryBlue)
            ) {
                Text(if (index < cards.lastIndex) "Next" else "Done", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    if (index > 0) index-- else onDismiss()
                }
            ) {
                Text(if (index > 0) "Previous" else "Close", color = OpenFieldSecondaryText)
            }
        }
    )
}
