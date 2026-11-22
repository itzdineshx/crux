package com.openfield.app.core.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openfield.app.core.theme.OpenFieldNavyText
import com.openfield.app.core.theme.OpenFieldPrimaryBlue
import com.openfield.app.core.theme.OpenFieldPrimaryBlueLight
import com.openfield.app.core.theme.OpenFieldSecondaryText
import com.openfield.app.feature.ai.context.SharedContextHandoff

/**
 * Displays active context attached to the current workspace via a shared handoff.
 * Enables users to inspect provenance and dismiss the context if desired.
 */
@Composable
fun ActiveContextBanner(
    handoff: SharedContextHandoff,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val originLabel = when (handoff.sourceWorkspace) {
        "DOCUMENT_QA" -> "Document Q&A"
        "IMAGE_ANALYSIS" -> "Image Analysis"
        "LEARN_EXPLAIN" -> "Learn & Explain"
        "PROBLEM_SOLVER" -> "Solve a Problem"
        "KNOWLEDGE_CENTER" -> "Knowledge Center"
        else -> handoff.sourceWorkspace.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(OpenFieldPrimaryBlueLight.copy(alpha = 0.45f))
            .border(1.dp, OpenFieldPrimaryBlue.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(OpenFieldPrimaryBlue.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Link,
                    contentDescription = null,
                    tint = OpenFieldPrimaryBlue,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "Attached context from $originLabel",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = OpenFieldPrimaryBlue,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                )
                Text(
                    text = handoff.title.ifBlank { "Attached Knowledge Snippet" },
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = OpenFieldNavyText,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(26.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Dismiss context",
                tint = OpenFieldSecondaryText,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
