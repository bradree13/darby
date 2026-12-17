package com.skullcreak.darby.ui.chat.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.skullcreak.darby.data.model.AgentDto
import com.skullcreak.darby.data.model.ConsensusVote
import com.skullcreak.darby.data.model.FailoverEventDto
import com.skullcreak.darby.ui.chat.ChatTurnUiModel
import com.skullcreak.darby.ui.common.AgentAvatar
import com.skullcreak.darby.ui.common.DarbyMarkdown

@Composable
fun ChatTurnItem(
    turn: ChatTurnUiModel,
    agentsById: Map<String, AgentDto>,
    teamAgents: List<AgentDto>,
    onSubmitConsensus: (ConsensusVote) -> Unit,
    modifier: Modifier = Modifier
) {
    val targetAgent = turn.targetAgentId?.let { agentsById[it] }
    val respondingAgent = turn.agentId?.let { agentsById[it] } ?: targetAgent
    val agentDisplayName = turn.agentName?.takeIf { it.isNotBlank() }
        ?: respondingAgent?.name
        ?: "Gotabot Team"

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // User bubble — right-aligned
        if (turn.userPrompt.isNotBlank()) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.CenterEnd
            ) {
                Column(horizontalAlignment = Alignment.End) {
                    if (targetAgent != null) {
                        Text(
                            text = "@${targetAgent.name}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 4.dp, bottom = 3.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(
                            topStart = 18.dp,
                            topEnd = 4.dp,
                            bottomStart = 18.dp,
                            bottomEnd = 18.dp
                        ),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.widthIn(max = 310.dp)
                    ) {
                        Text(
                            text = turn.userPrompt,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }

        // Agent response card — left-aligned / full-width clean reading surface
        val hasAgentContent = turn.responseText.isNotBlank() ||
            turn.reasoningText.isNotBlank() ||
            turn.toolActivities.isNotEmpty() ||
            turn.isStreaming ||
            turn.errorMessage != null

        if (hasAgentContent) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Agent header
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AgentAvatar(
                            name = agentDisplayName,
                            colorHex = respondingAgent?.avatarBgColor ?: respondingAgent?.themeColor,
                            size = 28.dp
                        )
                        Text(
                            text = agentDisplayName,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (turn.isStreaming) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp
                            )
                        }
                    }

                    // Collapsible Reasoning & Tools pill
                    ToolActivityPill(
                        reasoningText = turn.reasoningText,
                        toolActivities = turn.toolActivities,
                        isStreaming = turn.isStreaming
                    )

                    // Failover notice tags
                    turn.failoverEvents.forEach { failover ->
                        FailoverTag(event = failover)
                    }

                    // Markdown response content
                    if (turn.responseText.isNotBlank()) {
                        DarbyMarkdown(
                            content = turn.responseText,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else if (turn.isStreaming && turn.reasoningText.isBlank() && turn.toolActivities.isEmpty()) {
                        Text(
                            text = "Thinking…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Inline error
                    if (!turn.errorMessage.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = turn.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    // Consensus peer votes card
                    ConsensusCard(
                        votes = turn.consensusVotes,
                        respondingAgentName = agentDisplayName,
                        teamAgents = teamAgents,
                        onSubmitToConversation = onSubmitConsensus
                    )

                    // Subtle provider / model footer
                    val modelMeta = listOfNotNull(
                        turn.provider?.takeIf { it.isNotBlank() },
                        turn.model?.takeIf { it.isNotBlank() }
                    ).joinToString(" · ")
                    if (modelMeta.isNotBlank() && !turn.isStreaming) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = modelMeta,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FailoverTag(event: FailoverEventDto) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.SwapHoriz,
                contentDescription = "Model failover",
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(15.dp)
            )
            val fromLabel = event.fromModel.ifBlank { event.fromProvider }
            val toLabel = event.toModel.ifBlank { event.toProvider }
            val reasonSuffix = event.reason.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
            Text(
                text = "Failover: $fromLabel → $toLabel$reasonSuffix",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}
