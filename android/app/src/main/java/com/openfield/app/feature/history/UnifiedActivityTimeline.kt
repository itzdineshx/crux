package com.openfield.app.feature.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openfield.app.core.components.formatRelativeTime
import com.openfield.app.core.theme.OpenFieldBackground
import com.openfield.app.core.theme.OpenFieldCardBackground
import com.openfield.app.core.theme.OpenFieldCardBorder
import com.openfield.app.core.theme.OpenFieldNavyText
import com.openfield.app.core.theme.OpenFieldPrimaryBlue
import com.openfield.app.core.theme.OpenFieldSecondaryText
import com.openfield.app.data.repository.OpenFieldRepository

enum class ActivitySourceKind(val label: String, val icon: ImageVector) {
    CHAT("Chat", Icons.Default.ChatBubbleOutline),
    IMAGE("Image", Icons.Default.Image),
    DOCUMENT("Document", Icons.Default.Description),
    LEARN("Learn", Icons.Default.School),
    PROBLEM("Troubleshoot", Icons.Default.Build),
    WRITE("Write", Icons.Default.EditNote),
    TOOL("Tools", Icons.Default.AutoAwesome)
}

data class UnifiedActivityItem(
    val id: String,
    val kind: ActivitySourceKind,
    val title: String,
    val subtitle: String,
    val timestampMs: Long
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnifiedActivitySheet(
    repository: OpenFieldRepository,
    onDismiss: () -> Unit,
    onOpenChat: (String) -> Unit,
    onOpenImage: () -> Unit,
    onOpenDocument: () -> Unit,
    onOpenLearn: () -> Unit,
    onOpenProblem: () -> Unit,
    onOpenWrite: () -> Unit,
    onOpenTools: () -> Unit
) {
    val chatSessions by repository.sessions.collectAsState()
    val imageEntries by repository.imageAnalysisHistoryManager.entries.collectAsState()
    val docThreads by repository.documentQaHistoryManager.entries.collectAsState()
    val learnSessions by repository.learningController.savedLessons.collectAsState()
    val problemSessions by repository.troubleshootingController.savedSessions.collectAsState()
    val writeDrafts by repository.writingController.savedDrafts.collectAsState()
    val toolEntries by repository.toolHistoryManager.entries.collectAsState()

    var selectedFilter by remember { mutableStateOf<ActivitySourceKind?>(null) }

    val allItems = remember(
        chatSessions, imageEntries, docThreads, learnSessions, problemSessions, writeDrafts, toolEntries
    ) {
        buildList<UnifiedActivityItem> {
            chatSessions.forEachIndexed { idx, s ->
                // Preserve recency ordering from ChatDao (sorted DESC by updatedAt)
                add(UnifiedActivityItem("chat:${s.id}", ActivitySourceKind.CHAT, s.title, s.preview.ifBlank { s.lastUpdated }, System.currentTimeMillis() - idx))
            }
            imageEntries.forEach {
                add(UnifiedActivityItem("img:${it.id}", ActivitySourceKind.IMAGE, it.question.ifBlank { it.subject.ifBlank { "Image Analysis" } }, it.rawText.take(80), it.updatedAt))
            }
            docThreads.forEach {
                add(UnifiedActivityItem("doc:${it.id}", ActivitySourceKind.DOCUMENT, it.title.ifBlank { "Document Q&A" }, it.scopeLabel, it.updatedAt))
            }
            learnSessions.forEach {
                add(UnifiedActivityItem("learn:${it.id}", ActivitySourceKind.LEARN, it.topic, "${it.level} lesson", it.updatedAt))
            }
            problemSessions.forEach {
                add(UnifiedActivityItem("prob:${it.id}", ActivitySourceKind.PROBLEM, it.problem, if (it.isResolved) "Resolved" else "Step ${it.currentStepNumber}", it.updatedAt))
            }
            writeDrafts.forEach {
                add(UnifiedActivityItem("write:${it.id}", ActivitySourceKind.WRITE, it.title, "${it.wordCount} words", it.updatedAt))
            }
            toolEntries.forEach {
                add(UnifiedActivityItem("tool:${it.id}", ActivitySourceKind.TOOL, it.toolTitle, it.inputText.take(80), it.updatedAt))
            }
        }.sortedByDescending { it.timestampMs }
    }

    val filtered = remember(allItems, selectedFilter) {
        val f = selectedFilter
        if (f == null) allItems else allItems.filter { it.kind == f }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = OpenFieldBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.History, contentDescription = null, tint = OpenFieldPrimaryBlue, modifier = Modifier.size(20.dp))
                Text(
                    text = "Recent Activity",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = OpenFieldNavyText)
                )
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = selectedFilter == null,
                    onClick = { selectedFilter = null },
                    label = { Text("All (${allItems.size})", fontSize = 11.sp) }
                )
                ActivitySourceKind.entries.forEach { kind ->
                    val count = allItems.count { it.kind == kind }
                    if (count > 0) {
                        FilterChip(
                            selected = selectedFilter == kind,
                            onClick = { selectedFilter = if (selectedFilter == kind) null else kind },
                            label = { Text("${kind.label} ($count)", fontSize = 11.sp) }
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                Text(
                    text = "No recent activity yet. Start a chat, analyze an image, or import a document.",
                    style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldSecondaryText),
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered.take(40), key = { it.id }) { item ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = OpenFieldCardBackground,
                            border = BorderStroke(1.dp, OpenFieldCardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onDismiss()
                                    when (item.kind) {
                                        ActivitySourceKind.CHAT -> onOpenChat(item.id.removePrefix("chat:"))
                                        ActivitySourceKind.IMAGE -> onOpenImage()
                                        ActivitySourceKind.DOCUMENT -> onOpenDocument()
                                        ActivitySourceKind.LEARN -> onOpenLearn()
                                        ActivitySourceKind.PROBLEM -> onOpenProblem()
                                        ActivitySourceKind.WRITE -> onOpenWrite()
                                        ActivitySourceKind.TOOL -> onOpenTools()
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(item.kind.icon, contentDescription = null, tint = OpenFieldPrimaryBlue, modifier = Modifier.size(20.dp))
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = item.title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold, color = OpenFieldNavyText)
                                    )
                                    Text(
                                        text = "${item.kind.label} · ${item.subtitle}",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldSecondaryText, fontSize = 11.sp)
                                    )
                                }
                                Spacer(modifier = Modifier.size(4.dp))
                                Text(
                                    text = formatRelativeTime(item.timestampMs),
                                    style = MaterialTheme.typography.labelSmall.copy(color = OpenFieldSecondaryText, fontSize = 10.sp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
