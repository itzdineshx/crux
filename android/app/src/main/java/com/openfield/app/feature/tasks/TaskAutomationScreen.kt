package com.openfield.app.feature.tasks

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openfield.app.core.components.ActiveContextBanner
import com.openfield.app.core.components.ConfirmationDialog
import com.openfield.app.core.components.EmptyState
import com.openfield.app.core.components.ScreenTopBar
import com.openfield.app.core.theme.OpenFieldBackground
import com.openfield.app.core.theme.OpenFieldCardBorder
import com.openfield.app.core.theme.OpenFieldError
import com.openfield.app.core.theme.OpenFieldNavyText
import com.openfield.app.core.theme.OpenFieldPrimaryBlue
import com.openfield.app.core.theme.OpenFieldPrimaryBlueLight
import com.openfield.app.core.theme.OpenFieldSecondaryBackground
import com.openfield.app.core.theme.OpenFieldSecondaryText
import com.openfield.app.core.theme.OpenFieldSuccess
import com.openfield.app.data.local.entity.TaskItemEntity
import com.openfield.app.data.repository.OpenFieldRepository
import com.openfield.app.feature.ai.context.SharedContextHandoff
import com.openfield.app.feature.ai.mode.LenientJson
import kotlinx.coroutines.launch

@Composable
fun TaskAutomationScreen(
    onNavigateBack: () -> Unit,
    onNavigateToWriter: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    repository: OpenFieldRepository = OpenFieldRepository.getInstance()
) {
    val tasks by repository.tasks.collectAsState()
    val scope = rememberCoroutineScope()
    var showCreateDialog by remember { mutableStateOf(false) }
    var taskToEdit by remember { mutableStateOf<TaskItemEntity?>(null) }
    var taskToDelete by remember { mutableStateOf<TaskItemEntity?>(null) }
    var taskForPlugin by remember { mutableStateOf<TaskItemEntity?>(null) }
    val pendingPluginAction by repository.appPluginManager.pendingAction.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    var activeHandoff by remember { mutableStateOf<SharedContextHandoff?>(null) }

    LaunchedEffect(Unit) {
        val handoff = repository.sharedContextManager.consumePendingHandoff()
            ?: repository.sharedContextManager.restoreLatestActiveHandoff()
        if (handoff != null && handoff.targetWorkspace == "TASK_AUTOMATION") {
            activeHandoff = handoff
        }
    }

    var searchQuery by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf("ALL") }
    var priorityFilter by remember { mutableStateOf("ALL") }

    val filteredTasks = remember(tasks, filterMode, priorityFilter, searchQuery) {
        tasks.filter { task ->
            val matchesStatus = when (filterMode) {
                "PENDING" -> task.status != "COMPLETED"
                "COMPLETED" -> task.status == "COMPLETED"
                else -> true
            }
            val matchesPriority = when (priorityFilter) {
                "ALL" -> true
                else -> task.priority.equals(priorityFilter, ignoreCase = true)
            }
            val matchesQuery = if (searchQuery.isBlank()) {
                true
            } else {
                task.title.contains(searchQuery, ignoreCase = true) ||
                task.description.contains(searchQuery, ignoreCase = true) ||
                task.subtasksJson.contains(searchQuery, ignoreCase = true)
            }
            matchesStatus && matchesPriority && matchesQuery
        }
    }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = "Task & Workflow Automation",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = OpenFieldPrimaryBlue,
                contentColor = Color.White
            ) {
                Icon(Icons.Default.Add, contentDescription = "New Task")
            }
        },
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(OpenFieldBackground),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            pendingPluginAction?.let { action ->
                item {
                    com.openfield.app.feature.plugins.PendingPluginActionCard(
                        action = action,
                        onConfirm = {
                            val res = repository.appPluginManager.executePendingAction { title, notes ->
                                scope.launch { repository.createTask(title = title, description = notes) }
                            }
                            res.onFailure { err ->
                                android.widget.Toast.makeText(context, err.message ?: "Action failed", android.widget.Toast.LENGTH_LONG).show()
                            }
                        },
                        onDismiss = { repository.appPluginManager.dismissPendingAction() }
                    )
                }
            }
            activeHandoff?.let { handoff ->
                item {
                    ActiveContextBanner(
                        handoff = handoff,
                        onDismiss = {
                            repository.sharedContextManager.clearPendingHandoff()
                            activeHandoff = null
                        }
                    )
                }
            }

            // Search Bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search tasks, steps, or workflows…", fontSize = 13.sp, color = OpenFieldSecondaryText) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = OpenFieldSecondaryText) },
                    trailingIcon = if (searchQuery.isNotBlank()) {
                        {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", tint = OpenFieldSecondaryText)
                            }
                        }
                    } else null,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = OpenFieldPrimaryBlue,
                        unfocusedBorderColor = OpenFieldCardBorder,
                        focusedContainerColor = OpenFieldSecondaryBackground,
                        unfocusedContainerColor = OpenFieldSecondaryBackground
                    ),
                    singleLine = true
                )
            }

            // Filters
            if (tasks.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Status Filter
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val pendingCount = tasks.count { it.status != "COMPLETED" }
                            val doneCount = tasks.count { it.status == "COMPLETED" }
                            listOf(
                                "ALL" to "All (${tasks.size})",
                                "PENDING" to "In Progress ($pendingCount)",
                                "COMPLETED" to "Done ($doneCount)"
                            ).forEach { (mode, label) ->
                                val isSelected = filterMode == mode
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = if (isSelected) OpenFieldPrimaryBlue else OpenFieldSecondaryBackground,
                                    border = BorderStroke(1.dp, if (isSelected) OpenFieldPrimaryBlue else OpenFieldCardBorder),
                                    modifier = Modifier.clickable { filterMode = mode }
                                ) {
                                    Text(
                                        text = label,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) Color.White else OpenFieldSecondaryText
                                        )
                                    )
                                }
                            }
                        }

                        // Priority Filter
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "ALL" to "All Priorities",
                                "HIGH" to "High Priority",
                                "MEDIUM" to "Medium Priority",
                                "LOW" to "Low Priority"
                            ).forEach { (p, label) ->
                                val isSelected = priorityFilter == p
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (isSelected) OpenFieldNavyText else OpenFieldSecondaryBackground,
                                    border = BorderStroke(1.dp, if (isSelected) OpenFieldNavyText else OpenFieldCardBorder),
                                    modifier = Modifier.clickable { priorityFilter = p }
                                ) {
                                    Text(
                                        text = label,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isSelected) Color.White else OpenFieldSecondaryText,
                                            fontSize = 11.sp
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (filteredTasks.isEmpty()) {
                item {
                    EmptyState(
                        title = if (tasks.isEmpty()) "No Active Tasks" else "No matching tasks",
                        message = if (tasks.isEmpty()) "Create a task or generate an automated workflow using Gemma." else "Try adjusting your search query or filters above."
                    )
                }
            } else {
                items(filteredTasks, key = { it.id }) { task ->
                    TaskCard(
                        task = task,
                        onToggleSubtask = { subtaskId ->
                            scope.launch { repository.toggleSubtask(task.id, subtaskId) }
                        },
                        onEdit = { taskToEdit = task },
                        onExportToWriter = {
                            repository.exportTaskToWriter(task)
                            onNavigateToWriter?.invoke()
                        },
                        onRunWithPlugin = { taskForPlugin = task },
                        onDelete = { taskToDelete = task }
                    )
                }
            }
        }
    }

    // Create Task Dialog
    if (showCreateDialog) {
        CreateTaskDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { title, desc, priority, subtasks ->
                scope.launch {
                    repository.createTask(title, desc, priority, subtasks)
                    showCreateDialog = false
                }
            },
            repository = repository,
            initialAiGoal = activeHandoff?.textSnippet ?: activeHandoff?.title ?: ""
        )
    }

    // Edit Task Dialog
    taskToEdit?.let { task ->
        EditTaskDialog(
            task = task,
            onDismiss = { taskToEdit = null },
            onSave = { title, desc, priority, subtasks ->
                scope.launch {
                    repository.updateTask(task.id, title, desc, priority, subtasks)
                    taskToEdit = null
                }
            }
        )
    }

    taskForPlugin?.let { task ->
        val enabledPlugins = repository.appPluginManager.plugins.collectAsState().value.filter {
            it.isEnabled && it.id != com.openfield.app.feature.plugins.AppPluginManager.PLUGIN_CRUX_TASKS
        }
        AlertDialog(
            onDismissRequest = { taskForPlugin = null },
            title = { Text("Run Task with Plugin") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, color = OpenFieldNavyText)
                    )
                    if (enabledPlugins.isEmpty()) {
                        Text("No external app plugins are enabled. Enable them in Plugins & Apps.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        enabledPlugins.forEach { plugin ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val pm = repository.appPluginManager
                                        when (plugin.id) {
                                            com.openfield.app.feature.plugins.AppPluginManager.PLUGIN_WHATSAPP ->
                                                pm.stageWhatsappMessage("", "${task.title}${if (task.description.isNotBlank()) "\n${task.description}" else ""}")
                                            com.openfield.app.feature.plugins.AppPluginManager.PLUGIN_EMAIL ->
                                                pm.stageEmail("", task.title, task.description)
                                            com.openfield.app.feature.plugins.AppPluginManager.PLUGIN_SMS ->
                                                pm.stageSmsMessage("", "${task.title}${if (task.description.isNotBlank()) " - ${task.description}" else ""}")
                                            com.openfield.app.feature.plugins.AppPluginManager.PLUGIN_CALENDAR ->
                                                pm.stageCalendarEvent(task.title, task.description)
                                            com.openfield.app.feature.plugins.AppPluginManager.PLUGIN_CLOCK ->
                                                pm.stageAlarm(9, 0, task.title)
                                            com.openfield.app.feature.plugins.AppPluginManager.PLUGIN_BROWSER ->
                                                pm.stageBrowserAction(task.title)
                                        }
                                        taskForPlugin = null
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(plugin.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold, color = OpenFieldNavyText))
                                Text("Select", style = MaterialTheme.typography.labelSmall.copy(color = OpenFieldPrimaryBlue))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { taskForPlugin = null }) { Text("Close") }
            }
        )
    }

    // Delete Confirmation Dialog
    ConfirmationDialog(
        show = taskToDelete != null,
        title = "Delete Task",
        message = "Are you sure you want to delete '${taskToDelete?.title}'? This action cannot be undone.",
        confirmText = "Delete",
        isDestructive = true,
        onConfirm = {
            val id = taskToDelete?.id
            if (id != null) {
                scope.launch { repository.deleteTask(id) }
            }
            taskToDelete = null
        },
        onDismiss = { taskToDelete = null }
    )
}

@Composable
private fun TaskCard(
    task: TaskItemEntity,
    onToggleSubtask: (String) -> Unit,
    onEdit: () -> Unit,
    onExportToWriter: () -> Unit,
    onRunWithPlugin: () -> Unit,
    onDelete: () -> Unit
) {
    var isExpanded by remember { mutableStateOf(false) }

    val rawSubtasks = remember(task.subtasksJson) {
        (LenientJson.parse(task.subtasksJson) as? List<*>) ?: emptyList<Any>()
    }
    val subtasks = rawSubtasks.mapNotNull {
        val map = it as? Map<*, *> ?: return@mapNotNull null
        SubtaskItem(
            id = map["id"]?.toString() ?: "",
            title = map["title"]?.toString() ?: "",
            isCompleted = map["isCompleted"] as? Boolean ?: false
        )
    }

    val completedCount = subtasks.count { it.isCompleted }
    val progress = if (subtasks.isNotEmpty()) completedCount.toFloat() / subtasks.size.toFloat() else 0f
    val isAllDone = subtasks.isNotEmpty() && progress >= 1f

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isAllDone) Color(0xFFF0FDF4) else OpenFieldSecondaryBackground
        ),
        border = BorderStroke(
            1.dp,
            if (isAllDone) OpenFieldSuccess.copy(alpha = 0.5f) else OpenFieldCardBorder
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val priorityColor = when (task.priority) {
                        "HIGH" -> OpenFieldError
                        "MEDIUM" -> OpenFieldPrimaryBlue
                        else -> OpenFieldSecondaryText
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = priorityColor.copy(alpha = 0.15f)
                    ) {
                        Text(
                            text = task.priority,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = priorityColor,
                                fontSize = 10.sp
                            ),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    if (task.status == "COMPLETED") {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = OpenFieldSuccess.copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = "DONE",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = OpenFieldSuccess,
                                    fontSize = 10.sp
                                ),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = onRunWithPlugin, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Default.Extension,
                            contentDescription = "Run with Plugin",
                            tint = OpenFieldPrimaryBlue,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(onClick = onExportToWriter, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Default.EditNote,
                            contentDescription = "Export to Writer",
                            tint = OpenFieldPrimaryBlue,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onEdit, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Edit Task",
                            tint = OpenFieldNavyText.copy(alpha = 0.7f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete",
                            tint = OpenFieldSecondaryText.copy(alpha = 0.6f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = task.title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = OpenFieldNavyText
                )
            )

            if (task.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = task.description,
                    style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldSecondaryText),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (subtasks.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$completedCount of ${subtasks.size} steps completed",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = OpenFieldSecondaryText,
                            fontSize = 11.sp
                        )
                    )
                    Text(
                        text = "${(progress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = OpenFieldPrimaryBlue,
                            fontSize = 11.sp
                        )
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = if (progress >= 1f) OpenFieldSuccess else OpenFieldPrimaryBlue,
                    trackColor = OpenFieldPrimaryBlueLight
                )

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { isExpanded = !isExpanded },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = if (isExpanded) "Hide checklist" else "View checklist (${subtasks.size})",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = OpenFieldPrimaryBlue
                        )
                    )
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = OpenFieldPrimaryBlue,
                        modifier = Modifier.size(16.dp)
                    )
                }

                AnimatedVisibility(visible = isExpanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        subtasks.forEach { st ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (st.isCompleted) OpenFieldSuccess.copy(alpha = 0.08f) else Color.Transparent)
                                    .clickable { onToggleSubtask(st.id) }
                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = st.isCompleted,
                                    onCheckedChange = { onToggleSubtask(st.id) },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = OpenFieldSuccess,
                                        uncheckedColor = OpenFieldCardBorder
                                    ),
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = st.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = if (st.isCompleted) OpenFieldSecondaryText else OpenFieldNavyText,
                                        fontWeight = if (st.isCompleted) FontWeight.Normal else FontWeight.Medium,
                                        textDecoration = if (st.isCompleted) TextDecoration.LineThrough else null
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateTaskDialog(
    onDismiss: () -> Unit,
    onCreate: (title: String, desc: String, priority: String, subtasks: List<String>) -> Unit,
    repository: OpenFieldRepository = OpenFieldRepository.getInstance(),
    initialAiGoal: String = ""
) {
    var creationMode by remember { mutableStateOf("AI") } // "AI", "TEMPLATES", "MANUAL"
    val scope = rememberCoroutineScope()

    var aiGoalPrompt by remember { mutableStateOf(initialAiGoal) }
    var isPlanningWithAi by remember { mutableStateOf(false) }
    var aiPlanningError by remember { mutableStateOf<String?>(null) }

    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var priority by remember { mutableStateOf("MEDIUM") }
    var subtaskInput by remember { mutableStateOf("") }
    val subtasks = remember { mutableStateListOf<String>() }

    fun applyTemplate(templateName: String) {
        when (templateName) {
            "Exam Preparation" -> {
                title = "Exam Revision Sprint"
                description = "Systematic review of core syllabus topics and self-assessment"
                priority = "HIGH"
                subtasks.clear()
                subtasks.addAll(listOf("Review chapter summary notes", "Formulate practice questions in Learn mode", "Complete 2 timed quizzes", "Document weak areas in Create & Write"))
            }
            "Device Maintenance" -> {
                title = "Hardware Inspection & Cleaning"
                description = "Periodic physical check, sensor dusting, and connection verification"
                priority = "MEDIUM"
                subtasks.clear()
                subtasks.addAll(listOf("Unplug and power down unit", "Inspect cables for wear or burns", "Clean optical glass and roller sensors", "Power on and verify diagnostic test"))
            }
            "Document Report" -> {
                title = "Synthesize Research Report"
                description = "Draft structured multi-source summary document"
                priority = "MEDIUM"
                subtasks.clear()
                subtasks.addAll(listOf("Retrieve key passages in Document Q&A", "Cross-reference pack guidelines", "Draft outline in Create & Write", "Export final report"))
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "New Workflow / Task",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    color = OpenFieldNavyText
                )
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Mode Selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("AI" to "AI Planner", "TEMPLATES" to "Templates", "MANUAL" to "Manual").forEach { (m, label) ->
                        val isSelected = creationMode == m
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) OpenFieldPrimaryBlueLight else OpenFieldSecondaryBackground,
                            border = BorderStroke(1.dp, if (isSelected) OpenFieldPrimaryBlue else OpenFieldCardBorder),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { creationMode = m }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 6.dp)) {
                                Text(
                                    text = label,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) OpenFieldPrimaryBlue else OpenFieldSecondaryText
                                )
                            }
                        }
                    }
                }

                // AI Planning Section
                if (creationMode == "AI") {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = OpenFieldPrimaryBlueLight.copy(alpha = 0.4f),
                        border = BorderStroke(1.dp, OpenFieldPrimaryBlue.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Describe what you want to accomplish:",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, color = OpenFieldNavyText)
                            )
                            OutlinedTextField(
                                value = aiGoalPrompt,
                                onValueChange = { aiGoalPrompt = it },
                                placeholder = { Text("e.g. Master Jetpack Compose animations over 3 weeks", fontSize = 12.sp) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                maxLines = 2
                            )
                            Button(
                                onClick = {
                                    if (aiGoalPrompt.isNotBlank() && !isPlanningWithAi) {
                                        scope.launch {
                                            isPlanningWithAi = true
                                            aiPlanningError = null
                                            try {
                                                val plan = repository.planTaskWithAi(aiGoalPrompt)
                                                if (plan != null) {
                                                    title = plan.title
                                                    description = plan.description
                                                    priority = plan.priority
                                                    subtasks.clear()
                                                    subtasks.addAll(plan.subtasks)
                                                } else {
                                                    aiPlanningError = "Could not extract plan. Try describing with more detail."
                                                }
                                            } catch (e: Exception) {
                                                aiPlanningError = "Planning error: ${e.message}"
                                            } finally {
                                                isPlanningWithAi = false
                                            }
                                        }
                                    }
                                },
                                enabled = aiGoalPrompt.isNotBlank() && !isPlanningWithAi,
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = OpenFieldPrimaryBlue),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (isPlanningWithAi) {
                                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Gemma is structuring plan…", fontSize = 12.sp)
                                } else {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Generate Plan with Gemma", fontSize = 12.sp)
                                }
                            }
                            aiPlanningError?.let { errorMsg ->
                                Text(errorMsg, style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldError, fontSize = 11.sp))
                            }
                        }
                    }
                } else if (creationMode == "TEMPLATES") {
                    Text(
                        text = "Select a pre-built template:",
                        style = MaterialTheme.typography.labelSmall.copy(color = OpenFieldSecondaryText)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Exam Preparation", "Device Maintenance", "Document Report").forEach { t ->
                            OutlinedButton(
                                onClick = { applyTemplate(t) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                border = BorderStroke(1.dp, OpenFieldCardBorder)
                            ) {
                                Text(text = t.take(12) + "…", fontSize = 11.sp, color = OpenFieldNavyText)
                            }
                        }
                    }
                }

                HorizontalDivider(color = OpenFieldCardBorder.copy(alpha = 0.5f))

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Task Title") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (Optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    maxLines = 2
                )

                // Priority Selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Priority:", style = MaterialTheme.typography.labelSmall.copy(color = OpenFieldSecondaryText))
                    listOf("LOW", "MEDIUM", "HIGH").forEach { p ->
                        val isSelected = priority == p
                        val pColor = when (p) {
                            "HIGH" -> OpenFieldError
                            "MEDIUM" -> OpenFieldPrimaryBlue
                            else -> OpenFieldSecondaryText
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) pColor.copy(alpha = 0.15f) else Color.Transparent,
                            border = BorderStroke(1.dp, if (isSelected) pColor else OpenFieldCardBorder),
                            modifier = Modifier.clickable { priority = p }
                        ) {
                            Text(
                                text = p,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) pColor else OpenFieldSecondaryText,
                                    fontSize = 10.sp
                                )
                            )
                        }
                    }
                }

                // Subtask input
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = subtaskInput,
                        onValueChange = { subtaskInput = it },
                        label = { Text("Add Action Step") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    Button(
                        onClick = {
                            if (subtaskInput.isNotBlank()) {
                                subtasks.add(subtaskInput.trim())
                                subtaskInput = ""
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = OpenFieldPrimaryBlue)
                    ) {
                        Text("Add")
                    }
                }

                if (subtasks.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        subtasks.forEachIndexed { idx, st ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${idx + 1}. $st",
                                    style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldNavyText),
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { subtasks.removeAt(idx) }, modifier = Modifier.size(24.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove", tint = OpenFieldError, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank()) {
                        onCreate(title, description, priority, subtasks.toList())
                    }
                },
                enabled = title.isNotBlank() && !isPlanningWithAi,
                colors = ButtonDefaults.buttonColors(containerColor = OpenFieldPrimaryBlue)
            ) {
                Text("Create Task")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = OpenFieldSecondaryText)
            }
        }
    )
}

@Composable
private fun EditTaskDialog(
    task: TaskItemEntity,
    onDismiss: () -> Unit,
    onSave: (title: String, desc: String, priority: String, subtasks: List<String>) -> Unit
) {
    var title by remember { mutableStateOf(task.title) }
    var description by remember { mutableStateOf(task.description) }
    var priority by remember { mutableStateOf(task.priority) }
    var subtaskInput by remember { mutableStateOf("") }

    val rawSubtasks = remember(task.subtasksJson) {
        (LenientJson.parse(task.subtasksJson) as? List<*>) ?: emptyList<Any>()
    }
    val subtasks = remember {
        mutableStateListOf<String>().apply {
            addAll(rawSubtasks.mapNotNull { (it as? Map<*, *>)?.get("title")?.toString() })
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Edit Task",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    color = OpenFieldNavyText
                )
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Task Title") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    maxLines = 3
                )

                // Priority Selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Priority:", style = MaterialTheme.typography.labelSmall.copy(color = OpenFieldSecondaryText))
                    listOf("LOW", "MEDIUM", "HIGH").forEach { p ->
                        val isSelected = priority == p
                        val pColor = when (p) {
                            "HIGH" -> OpenFieldError
                            "MEDIUM" -> OpenFieldPrimaryBlue
                            else -> OpenFieldSecondaryText
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) pColor.copy(alpha = 0.15f) else Color.Transparent,
                            border = BorderStroke(1.dp, if (isSelected) pColor else OpenFieldCardBorder),
                            modifier = Modifier.clickable { priority = p }
                        ) {
                            Text(
                                text = p,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) pColor else OpenFieldSecondaryText,
                                    fontSize = 10.sp
                                )
                            )
                        }
                    }
                }

                // Add Subtask
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = subtaskInput,
                        onValueChange = { subtaskInput = it },
                        label = { Text("Add Action Step") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    Button(
                        onClick = {
                            if (subtaskInput.isNotBlank()) {
                                subtasks.add(subtaskInput.trim())
                                subtaskInput = ""
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = OpenFieldPrimaryBlue)
                    ) {
                        Text("Add")
                    }
                }

                if (subtasks.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        subtasks.forEachIndexed { idx, st ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${idx + 1}. $st",
                                    style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldNavyText),
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { subtasks.removeAt(idx) }, modifier = Modifier.size(24.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove", tint = OpenFieldError, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank()) {
                        onSave(title, description, priority, subtasks.toList())
                    }
                },
                enabled = title.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = OpenFieldPrimaryBlue)
            ) {
                Text("Save Changes")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = OpenFieldSecondaryText)
            }
        }
    )
}
