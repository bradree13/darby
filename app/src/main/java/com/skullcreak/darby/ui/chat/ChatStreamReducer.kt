package com.skullcreak.darby.ui.chat

import com.skullcreak.darby.data.model.AgentDto
import com.skullcreak.darby.data.model.ConsensusVote
import com.skullcreak.darby.data.model.FailoverEventDto
import com.skullcreak.darby.data.model.MeetingDto
import com.skullcreak.darby.data.model.MeetingMessageDto
import com.skullcreak.darby.data.model.WsResponse
import com.skullcreak.darby.data.model.WsResponseParser
import com.skullcreak.darby.data.network.WsConnectionStatus
import com.skullcreak.darby.voice.VoiceInputState

data class ToolActivityUiItem(
    val toolName: String,
    val agentId: String? = null,
    val agentName: String? = null,
    val status: String = "running",
    val detail: String? = null,
    val isPeer: Boolean = false
) {
    val isRunning: Boolean
        get() = status.equals("running", ignoreCase = true) ||
            status.equals("started", ignoreCase = true) ||
            status.equals("in_progress", ignoreCase = true)
}

data class ChatTurnUiModel(
    val id: String,
    val userPrompt: String,
    val targetAgentId: String? = null,
    val agentId: String? = null,
    val agentName: String? = null,
    val responseText: String = "",
    val reasoningText: String = "",
    val toolActivities: List<ToolActivityUiItem> = emptyList(),
    val failoverEvents: List<FailoverEventDto> = emptyList(),
    val consensusVotes: List<ConsensusVote> = emptyList(),
    val provider: String? = null,
    val model: String? = null,
    val isStreaming: Boolean = false,
    val errorMessage: String? = null,
    val createdAt: String? = null
)

data class ChatUiState(
    val meeting: MeetingDto? = null,
    val teamAgents: List<AgentDto> = emptyList(),
    val selectedTargetAgentId: String? = null,
    val turns: List<ChatTurnUiModel> = emptyList(),
    val isLoadingHistory: Boolean = false,
    val wsStatus: WsConnectionStatus = WsConnectionStatus.Disconnected,
    val draftText: String = "",
    val voiceState: VoiceInputState = VoiceInputState.Idle,
    val pendingCommandApproval: WsResponse.CommandApprovalRequest? = null,
    val pendingSecurityApproval: WsResponse.SecurityApprovalRequest? = null,
    val errorBanner: String? = null
)

object ChatStreamReducer {

    fun hydrateHistory(
        state: ChatUiState,
        messages: List<MeetingMessageDto>,
        agents: List<AgentDto> = state.teamAgents
    ): ChatUiState {
        val agentsById = agents.associateBy { it.id }
        val persistedTurns = messages.map { msg ->
            val targetAgent = msg.targetAgentId?.let { agentsById[it] }
            ChatTurnUiModel(
                id = msg.id,
                userPrompt = msg.userPrompt,
                targetAgentId = msg.targetAgentId,
                agentId = targetAgent?.id,
                agentName = targetAgent?.name,
                responseText = msg.agentResponse,
                consensusVotes = WsResponseParser.parseConsensusJson(msg.consensusJson),
                failoverEvents = WsResponseParser.parseFailoverJson(msg.failoverJson),
                isStreaming = false,
                createdAt = msg.createdAt
            )
        }
        val persistedIds = persistedTurns.map { it.id }.toSet()
        val activeInFlight = state.turns.filter { it.isStreaming && it.id !in persistedIds }
        return state.copy(
            turns = persistedTurns + activeInFlight,
            isLoadingHistory = false
        )
    }

    fun appendOutgoingTurn(
        state: ChatUiState,
        messageId: String,
        prompt: String,
        targetAgentId: String?
    ): ChatUiState {
        val targetAgent = targetAgentId?.let { id ->
            state.teamAgents.firstOrNull { it.id == id }
        }
        val turn = ChatTurnUiModel(
            id = messageId,
            userPrompt = prompt,
            targetAgentId = targetAgentId,
            agentId = targetAgent?.id,
            agentName = targetAgent?.name,
            isStreaming = true
        )
        return state.copy(
            turns = state.turns + turn,
            draftText = "",
            errorBanner = null
        )
    }

    fun reduceFrame(
        state: ChatUiState,
        frame: WsResponse,
        activeMeetingId: String
    ): ChatUiState {
        return when (frame) {
            is WsResponse.StreamingChunk -> {
                if (!matchesMeeting(frame.meetingId, activeMeetingId)) return state
                updateTurn(state, frame.messageId) { turn ->
                    turn.copy(
                        responseText = turn.responseText + frame.chunk,
                        agentId = frame.agentId ?: turn.agentId,
                        agentName = frame.agentName ?: turn.agentName,
                        isStreaming = true
                    )
                }
            }

            is WsResponse.ReasoningChunk -> {
                if (!matchesMeeting(frame.meetingId, activeMeetingId)) return state
                updateTurn(state, frame.messageId) { turn ->
                    turn.copy(
                        reasoningText = turn.reasoningText + frame.chunk,
                        agentId = frame.agentId ?: turn.agentId,
                        agentName = frame.agentName ?: turn.agentName
                    )
                }
            }

            is WsResponse.ToolActivity -> {
                if (!matchesMeeting(frame.meetingId, activeMeetingId)) return state
                updateTurn(state, frame.messageId) { turn ->
                    val newItem = ToolActivityUiItem(
                        toolName = frame.toolName,
                        agentId = frame.agentId,
                        agentName = frame.agentName,
                        status = frame.status,
                        detail = frame.detail,
                        isPeer = frame.isPeer
                    )
                    val existingIdx = turn.toolActivities.indexOfFirst {
                        it.toolName == newItem.toolName && it.agentId == newItem.agentId
                    }
                    val updatedList = if (existingIdx >= 0) {
                        turn.toolActivities.toMutableList().apply { set(existingIdx, newItem) }
                    } else {
                        turn.toolActivities + newItem
                    }
                    turn.copy(toolActivities = updatedList)
                }
            }

            is WsResponse.FailoverNotice -> {
                if (!matchesMeeting(frame.meetingId, activeMeetingId)) return state
                updateTurn(state, frame.messageId) { turn ->
                    val event = frame.toEventDto()
                    val updated = if (event in turn.failoverEvents) {
                        turn.failoverEvents
                    } else {
                        turn.failoverEvents + event
                    }
                    turn.copy(failoverEvents = updated)
                }
            }

            is WsResponse.ConsensusVoteUpdate -> {
                if (!matchesMeeting(frame.meetingId, activeMeetingId)) return state
                updateTurn(state, frame.messageId) { turn ->
                    val incoming = frame.vote
                    val key = incoming.agentId ?: incoming.agentName
                    val existingIdx = turn.consensusVotes.indexOfFirst {
                        (it.agentId ?: it.agentName) == key
                    }
                    val updated = if (existingIdx >= 0) {
                        turn.consensusVotes.toMutableList().apply { set(existingIdx, incoming) }
                    } else {
                        turn.consensusVotes + incoming
                    }
                    turn.copy(consensusVotes = updated)
                }
            }

            is WsResponse.ConsensusData -> {
                if (!matchesMeeting(frame.meetingId, activeMeetingId)) return state
                updateTurn(state, frame.messageId) { turn ->
                    turn.copy(consensusVotes = frame.votes)
                }
            }

            is WsResponse.FinalResponse -> {
                if (!matchesMeeting(frame.meetingId, activeMeetingId)) return state
                updateTurn(state, frame.messageId) { turn ->
                    val mergedFailovers = (turn.failoverEvents + frame.failoverEvents).distinct()
                    val resolvedAgentName = frame.agentId?.let { id ->
                        state.teamAgents.firstOrNull { it.id == id }?.name
                    } ?: turn.agentName
                    turn.copy(
                        responseText = frame.text.ifEmpty { turn.responseText },
                        agentId = frame.agentId ?: turn.agentId,
                        agentName = resolvedAgentName,
                        provider = frame.provider ?: turn.provider,
                        model = frame.model ?: turn.model,
                        failoverEvents = mergedFailovers,
                        isStreaming = false,
                        errorMessage = null
                    )
                }
            }

            is WsResponse.SecurityApprovalRequest -> {
                if (!matchesMeeting(frame.originalRequest.meetingId, activeMeetingId)) return state
                state.copy(pendingSecurityApproval = frame)
            }

            is WsResponse.CommandApprovalRequest -> {
                state.copy(pendingCommandApproval = frame)
            }

            is WsResponse.Error -> {
                if (!matchesMeeting(frame.meetingId, activeMeetingId)) return state
                val idx = findTargetTurnIndex(state.turns, frame.messageId)
                if (idx >= 0) {
                    val updatedTurns = state.turns.toMutableList().apply {
                        val existing = this[idx]
                        this[idx] = existing.copy(
                            isStreaming = false,
                            errorMessage = frame.message
                        )
                    }
                    state.copy(turns = updatedTurns)
                } else {
                    state.copy(errorBanner = frame.message)
                }
            }

            is WsResponse.Unknown -> state
        }
    }

    private fun matchesMeeting(frameMeetingId: String?, activeMeetingId: String): Boolean {
        return frameMeetingId == null || frameMeetingId == activeMeetingId
    }

    private fun findTargetTurnIndex(turns: List<ChatTurnUiModel>, messageId: String?): Int {
        if (!messageId.isNullOrBlank()) {
            val exact = turns.indexOfFirst { it.id == messageId }
            if (exact >= 0) return exact
        }
        return turns.indexOfLast { it.isStreaming }
    }

    private fun updateTurn(
        state: ChatUiState,
        messageId: String?,
        transform: (ChatTurnUiModel) -> ChatTurnUiModel
    ): ChatUiState {
        val idx = findTargetTurnIndex(state.turns, messageId)
        if (idx < 0) return state
        val updated = state.turns.toMutableList().apply {
            this[idx] = transform(this[idx])
        }
        return state.copy(turns = updated)
    }
}
