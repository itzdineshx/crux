package com.openfield.app.feature.document

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Note
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openfield.app.core.model.KnowledgeEvidence
import com.openfield.app.core.model.KnowledgeSourceType
import com.openfield.app.core.theme.OpenFieldBackground
import com.openfield.app.core.theme.OpenFieldCardBorder
import com.openfield.app.core.theme.OpenFieldNavyText
import com.openfield.app.core.theme.OpenFieldPrimaryBlue
import com.openfield.app.core.theme.OpenFieldPrimaryBlueLight
import com.openfield.app.core.theme.OpenFieldSecondaryBackground
import com.openfield.app.core.theme.OpenFieldSecondaryText
import com.openfield.app.core.theme.OpenFieldSuccessBg
import com.openfield.app.core.theme.OpenFieldSuccessText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EvidenceExplorerSheet(
    evidenceList: List<KnowledgeEvidence>,
    onDismiss: () -> Unit,
    onNavigateToSource: ((sourceType: KnowledgeSourceType, sourceId: String, pageNumber: Int?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = OpenFieldBackground,
        dragHandle = null,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .navigationBarsPadding()
        ) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Evidence Explorer",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = OpenFieldNavyText
                        )
                    )
                    Text(
                        text = "${evidenceList.size} passages retrieved locally from your sources",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = OpenFieldSecondaryText,
                            fontSize = 12.sp
                        )
                    )
                }

                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = OpenFieldSecondaryText
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (evidenceList.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No evidence passages available for this response.",
                        style = MaterialTheme.typography.bodyMedium.copy(color = OpenFieldSecondaryText)
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(evidenceList, key = { it.evidenceId }) { item ->
                        EvidenceCard(
                            item = item,
                            onNavigateToSource = if (onNavigateToSource != null) {
                                { sourceType, sourceId, page ->
                                    onDismiss()
                                    onNavigateToSource(sourceType, sourceId, page)
                                }
                            } else null
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EvidenceCard(
    item: KnowledgeEvidence,
    onNavigateToSource: ((sourceType: KnowledgeSourceType, sourceId: String, pageNumber: Int?) -> Unit)? = null
) {
    val icon = when (item.sourceType) {
        KnowledgeSourceType.DOCUMENT -> Icons.Default.Description
        KnowledgeSourceType.KNOWLEDGE_PACK -> Icons.AutoMirrored.Filled.MenuBook
        else -> Icons.AutoMirrored.Filled.Note
    }

    val badgeColor = when (item.sourceType) {
        KnowledgeSourceType.DOCUMENT -> Color(0xFFE53935)
        KnowledgeSourceType.KNOWLEDGE_PACK -> Color(0xFF43A047)
        else -> OpenFieldPrimaryBlue
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = OpenFieldSecondaryBackground,
        border = androidx.compose.foundation.BorderStroke(1.dp, OpenFieldCardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onNavigateToSource != null) {
                    Modifier.clickable { onNavigateToSource(item.sourceType, item.sourceId, item.pageNumber) }
                } else Modifier
            )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = item.sourceTitle,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = OpenFieldNavyText,
                            fontSize = 14.sp
                        ),
                        maxLines = 1
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val matchPercentage = (item.relevanceScore * 100).coerceIn(0f, 100f).toInt()
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(OpenFieldPrimaryBlueLight)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "$matchPercentage% match",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = OpenFieldPrimaryBlue,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        )
                    }

                    if (item.pageNumber != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(OpenFieldPrimaryBlue.copy(alpha = 0.1f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Page ${item.pageNumber}",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = OpenFieldPrimaryBlue,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                            )
                        }
                    } else if (!item.section.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(OpenFieldSuccessBg)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = item.section,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = OpenFieldSuccessText,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp
                                )
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = item.text.trim(),
                style = MaterialTheme.typography.bodySmall.copy(
                    color = OpenFieldNavyText,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            )

            if (onNavigateToSource != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val label = when (item.sourceType) {
                        KnowledgeSourceType.DOCUMENT -> if (item.pageNumber != null) "Open Document (Page ${item.pageNumber})" else "Open Document"
                        KnowledgeSourceType.CONVERSATION -> "Open Chat"
                        KnowledgeSourceType.KNOWLEDGE_PACK -> "Open Pack"
                        KnowledgeSourceType.NOTE -> "Open Note"
                        else -> "View Source"
                    }
                    Text(
                        text = "$label →",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = OpenFieldPrimaryBlue,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp
                        )
                    )
                }
            }
        }
    }
}
