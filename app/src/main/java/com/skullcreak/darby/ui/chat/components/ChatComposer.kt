package com.skullcreak.darby.ui.chat.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.unit.dp
import com.skullcreak.darby.data.model.AgentDto
import com.skullcreak.darby.voice.VoiceInputState

@Composable
fun ChatComposer(
    draftText: String,
    teamAgents: List<AgentDto>,
    selectedTargetAgentId: String?,
    voiceState: VoiceInputState,
    canSend: Boolean,
    onDraftChanged: (String) -> Unit,
    onSelectTargetAgent: (String?) -> Unit,
    onMicClick: () -> Unit,
    onSendClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isListening = voiceState is VoiceInputState.Listening
    val isVoiceAvailable = voiceState !is VoiceInputState.Unavailable

    Surface(
        tonalElevation = 3.dp,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Target agent selector strip
            if (teamAgents.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item(key = "all_team") {
                        FilterChip(
                            selected = selectedTargetAgentId == null,
                            onClick = { onSelectTargetAgent(null) },
                            label = { Text("All / Team") }
                        )
                    }
                    items(teamAgents, key = { it.id }) { agent ->
                        FilterChip(
                            selected = selectedTargetAgentId == agent.id,
                            onClick = { onSelectTargetAgent(agent.id) },
                            label = { Text("@${agent.name}") }
                        )
                    }
                }
            }

            // Active listening indicator bar
            AnimatedVisibility(visible = isListening) {
                ListeningBanner(
                    rmsDb = (voiceState as? VoiceInputState.Listening)?.rmsDb ?: 0f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = onDraftChanged,
                    placeholder = {
                        Text(
                            if (isListening) "Listening… speak now" else "Message your team…"
                        )
                    },
                    maxLines = 5,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.weight(1f)
                )

                if (isVoiceAvailable) {
                    val pulseTransition = rememberInfiniteTransition(label = "micPulse")
                    val pulseScale by pulseTransition.animateFloat(
                        initialValue = 1f,
                        targetValue = if (isListening) 1.12f else 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(550),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "micScale"
                    )

                    FilledIconButton(
                        onClick = onMicClick,
                        colors = if (isListening) {
                            IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            )
                        } else {
                            IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .scale(if (isListening) pulseScale else 1f)
                    ) {
                        Icon(
                            imageVector = if (isListening) Icons.Default.Stop else Icons.Default.Mic,
                            contentDescription = if (isListening) "Stop dictation" else "Voice input"
                        )
                    }
                }

                FilledIconButton(
                    onClick = onSendClick,
                    enabled = canSend && draftText.isNotBlank(),
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send message"
                    )
                }
            }
        }
    }
}

@Composable
private fun ListeningBanner(
    rmsDb: Float,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val normalized = (rmsDb / 10f).coerceIn(0.25f, 1f)
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(0.55f, 1f, 0.7f, 0.9f).forEach { weight ->
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height((6 + 12 * normalized * weight).dp)
                            .background(MaterialTheme.colorScheme.error, CircleShape)
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "Listening… tap Stop when finished",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}
