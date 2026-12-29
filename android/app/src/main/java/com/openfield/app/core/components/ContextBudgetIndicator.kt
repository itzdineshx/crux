package com.openfield.app.core.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openfield.app.core.theme.OpenFieldError
import com.openfield.app.core.theme.OpenFieldPrimaryBlue
import com.openfield.app.core.theme.OpenFieldSecondaryBackground
import com.openfield.app.core.theme.OpenFieldSecondaryText
import com.openfield.app.core.theme.OpenFieldWarning

object TokenBudgetEstimator {
    const val DEFAULT_MAX_TOKENS = 4096

    /** Conservative ~4 chars/token approximation matching on-device SentencePiece averages. */
    fun estimateTokens(text: String): Int {
        if (text.isBlank()) return 0
        return ((text.trim().length + 3) / 4).coerceAtLeast(1)
    }

    fun estimateConversationTokens(
        messages: List<String>,
        draft: String = "",
        systemOverhead: Int = 96
    ): Int {
        val body = messages.sumOf { estimateTokens(it) + 6 } + estimateTokens(draft)
        return if (body == 0) 0 else (body + systemOverhead)
    }
}

@Composable
fun ContextBudgetBar(
    usedTokens: Int,
    maxTokens: Int = TokenBudgetEstimator.DEFAULT_MAX_TOKENS,
    modifier: Modifier = Modifier
) {
    if (usedTokens <= 0 || maxTokens <= 0) return
    val ratio = (usedTokens.toFloat() / maxTokens.toFloat()).coerceIn(0f, 1f)
    val pct = (ratio * 100).toInt()
    val tint = when {
        ratio >= 0.90f -> OpenFieldError
        ratio >= 0.70f -> OpenFieldWarning
        else -> OpenFieldPrimaryBlue
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Context budget",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = OpenFieldSecondaryText,
                    fontSize = 10.sp
                )
            )
            Text(
                text = "~$usedTokens / $maxTokens tokens ($pct%)",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = if (ratio >= 0.70f) tint else OpenFieldSecondaryText,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.sp
                )
            )
        }
        LinearProgressIndicator(
            progress = { ratio },
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp)),
            color = tint,
            trackColor = OpenFieldSecondaryBackground
        )
    }
}
