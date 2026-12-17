package com.skullcreak.darby.ui.chat.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.HowToVote
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.skullcreak.darby.data.model.AgentDto
import com.skullcreak.darby.data.model.ConsensusVote
import com.skullcreak.darby.ui.common.AgentAvatar
import com.skullcreak.darby.ui.common.DarbyMarkdown
import com.skullcreak.darby.ui.theme.PriorityHighColor
import com.skullcreak.darby.ui.theme.PriorityLowColor

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConsensusCard(
    votes: List<ConsensusVote>,
    respondingAgentName: String,
    teamAgents: List<AgentDto>,
    onSubmitToConversation: (ConsensusVote) -> Unit,
    modifier: Modifier = Modifier
) {
    if (votes.isEmpty()) return

    var selectedVote by remember { mutableStateOf<ConsensusVote?>(null) }
    val agentsByName = remember(teamAgents) {
        teamAgents.associateBy { it.name.lowercase() }
    }
    val agentsById = remember(teamAgents) {
        teamAgents.associateBy { it.id }
    }

    selectedVote?.let { vote ->
        val peerAgent = vote.agentId?.let { agentsById[it] }
            ?: agentsByName[vote.displayPeerName.lowercase()]
        ConsensusOpinionSheet(
            vote = vote,
            peerAgent = peerAgent,
            respondingAgentName = respondingAgentName,
            onSubmitToConversation = {
                selectedVote = null
                onSubmitToConversation(vote)
            },
            onDismiss = { selectedVote = null }
        )
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.HowToVote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "Peer Consensus · Tap to view",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                votes.forEach { vote ->
                    val peerAgent = vote.agentId?.let { agentsById[it] }
                        ?: agentsByName[vote.displayPeerName.lowercase()]
                    PeerConsensusChip(
                        vote = vote,
                        peerAgent = peerAgent,
                        onClick = { selectedVote = vote }
                    )
                }
            }
        }
    }
}

@Composable
private fun PeerConsensusChip(
    vote: ConsensusVote,
    peerAgent: AgentDto?,
    onClick: () -> Unit
) {
    val statusColor = when {
        vote.isAgree -> PriorityLowColor
        vote.isDisagree -> PriorityHighColor
        else -> MaterialTheme.colorScheme.secondary
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(start = 6.dp, end = 10.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AgentAvatar(
                name = vote.displayPeerName,
                colorHex = vote.avatarBgColor
                    ?: vote.themeColor
                    ?: peerAgent?.avatarBgColor
                    ?: peerAgent?.themeColor,
                size = 22.dp
            )
            Text(
                text = vote.displayPeerName,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            ConsensusStatusPill(vote = vote, compact = true)
        }
    }
}

@Composable
private fun ConsensusStatusPill(
    vote: ConsensusVote,
    compact: Boolean
) {
    val tint: Color = when {
        vote.isAgree -> PriorityLowColor
        vote.isDisagree -> PriorityHighColor
        else -> MaterialTheme.colorScheme.secondary
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = tint.copy(alpha = 0.14f)
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 6.dp else 8.dp,
                vertical = if (compact) 2.dp else 4.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (vote.isAgree || vote.isDisagree) {
                Icon(
                    imageVector = if (vote.isAgree) Icons.Default.Check else Icons.Default.Close,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(if (compact) 12.dp else 14.dp)
                )
            }
            Text(
                text = vote.displayVote,
                style = if (compact) {
                    MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
                } else {
                    MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                },
                color = tint
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConsensusOpinionSheet(
    vote: ConsensusVote,
    peerAgent: AgentDto?,
    respondingAgentName: String,
    onSubmitToConversation: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val peerName = vote.displayPeerName

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                AgentAvatar(
                    name = peerName,
                    colorHex = vote.avatarBgColor
                        ?: vote.themeColor
                        ?: peerAgent?.avatarBgColor
                        ?: peerAgent?.themeColor,
                    size = 40.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$peerName's Opinion",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val jobTitle = peerAgent?.jobTitle.orEmpty()
                    if (jobTitle.isNotBlank()) {
                        Text(
                            text = jobTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                ConsensusStatusPill(vote = vote, compact = false)
            }

            HorizontalDivider()

            // Scrollable critique body
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(weight = 1f, fill = false)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp)
                ) {
                    val critiqueText = vote.displayReasoning
                    if (critiqueText.isNotBlank()) {
                        DarbyMarkdown(
                            content = critiqueText,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(
                            text = "No detailed commentary was provided.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            val modelMeta = listOfNotNull(
                vote.provider?.takeIf { it.isNotBlank() },
                vote.model?.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            if (modelMeta.isNotBlank()) {
                Text(
                    text = modelMeta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Action buttons
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (vote.displayReasoning.isNotBlank()) {
                    Button(
                        onClick = onSubmitToConversation,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Have $respondingAgentName respond to $peerName",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Close")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
