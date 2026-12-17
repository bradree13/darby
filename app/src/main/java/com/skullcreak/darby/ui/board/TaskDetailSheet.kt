package com.skullcreak.darby.ui.board

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.SubdirectoryArrowRight
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.skullcreak.darby.data.model.AgentDto
import com.skullcreak.darby.data.model.TaskDto
import com.skullcreak.darby.ui.common.AgentAvatar
import com.skullcreak.darby.ui.common.DarbyMarkdown
import com.skullcreak.darby.ui.common.TimeFormatters
import com.skullcreak.darby.ui.theme.PriorityHighColor
import com.skullcreak.darby.ui.theme.PriorityLowColor
import com.skullcreak.darby.ui.theme.PriorityMediumColor

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskDetailSheet(
    task: TaskDto,
    board: GroupedTaskBoard,
    agentsById: Map<String, AgentDto>,
    onSelectRelatedTask: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val assignedAgent = task.assignedAgentId?.let { agentsById[it] }
    val parentTask = task.parentTaskId?.let { board.tasksById[it] }
    val dependsOnTask = task.dependsOnTaskId?.let { board.tasksById[it] }
    val subtasks = board.subtasksByParentId[task.id].orEmpty()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Read-only badge + title
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StageBadge(status = task.status)
                PriorityBadge(priority = task.priority)
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "Read-only",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = task.title,
                style = MaterialTheme.typography.titleLarge
            )

            // Assignee row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (assignedAgent != null) {
                    AgentAvatar(
                        name = assignedAgent.name,
                        colorHex = assignedAgent.avatarBgColor ?: assignedAgent.themeColor,
                        size = 26.dp
                    )
                    Text(
                        text = assignedAgent.name,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                    )
                    if (assignedAgent.jobTitle.isNotBlank()) {
                        Text(
                            text = "· ${assignedAgent.jobTitle}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Text(
                        text = "Unassigned",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Hierarchy / dependency links
            if (parentTask != null || dependsOnTask != null || subtasks.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (parentTask != null) {
                        AssistChip(
                            onClick = { onSelectRelatedTask(parentTask.id) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.AccountTree,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("Parent: ${parentTask.title}", maxLines = 1) }
                        )
                    }
                    if (dependsOnTask != null) {
                        AssistChip(
                            onClick = { onSelectRelatedTask(dependsOnTask.id) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Link,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("Depends on: ${dependsOnTask.title}", maxLines = 1) }
                        )
                    }
                }

                if (subtasks.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Subtasks (${subtasks.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        subtasks.forEach { child ->
                            AssistChip(
                                onClick = { onSelectRelatedTask(child.id) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.SubdirectoryArrowRight,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text("${child.title} (${child.status})", maxLines = 1) }
                            )
                        }
                    }
                }
            }

            HorizontalDivider()

            // Prompt / description
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Prompt / Description",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = task.prompt.ifBlank { "No description provided." },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            // Agent Response (Markdown)
            if (!task.agentResponse.isNullOrBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Agent Response",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        DarbyMarkdown(
                            content = task.agentResponse,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp)
                        )
                    }
                }
            }

            HorizontalDivider()

            // Metadata
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val modelInfo = listOfNotNull(
                    task.provider?.takeIf { it.isNotBlank() },
                    task.model?.takeIf { it.isNotBlank() }
                ).joinToString(" / ")
                if (modelInfo.isNotBlank()) {
                    MetadataLine(label = "Model", value = modelInfo)
                }
                if (!task.createdAt.isNullOrBlank()) {
                    MetadataLine(label = "Created", value = TimeFormatters.formatFull(task.createdAt))
                }
                if (!task.updatedAt.isNullOrBlank()) {
                    MetadataLine(label = "Updated", value = TimeFormatters.formatFull(task.updatedAt))
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun MetadataLine(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun StageBadge(status: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.primaryContainer
    ) {
        Text(
            text = status,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun PriorityBadge(priority: String) {
    val normalized = priority.trim().lowercase()
    val tint = when {
        normalized.contains("high") || normalized.contains("urgent") || normalized.contains("critical") -> PriorityHighColor
        normalized.contains("low") -> PriorityLowColor
        else -> PriorityMediumColor
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = tint.copy(alpha = 0.14f)
    ) {
        Text(
            text = priority.ifBlank { "Medium" },
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = tint,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
