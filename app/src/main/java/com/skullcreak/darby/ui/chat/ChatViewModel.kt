package com.skullcreak.darby.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.skullcreak.darby.data.model.CommandApprovalResponse
import com.skullcreak.darby.data.model.ConsensusVote
import com.skullcreak.darby.data.model.MeetingDto
import com.skullcreak.darby.data.model.SecurityApprovalResponse
import com.skullcreak.darby.data.model.WsRequest
import com.skullcreak.darby.data.network.WsConnectionStatus
import com.skullcreak.darby.data.repository.MeetingRepository
import com.skullcreak.darby.data.repository.TeamRepository
import com.skullcreak.darby.voice.VoiceInputState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

class ChatViewModel(
    private val teamId: String,
    private val meetingId: String,
    initialMeetingTitle: String,
    initialConcludedAt: String?,
    private val meetingRepository: MeetingRepository,
    private val teamRepository: TeamRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ChatUiState(
            meeting = MeetingDto(
                id = meetingId,
                teamId = teamId,
                title = initialMeetingTitle,
                concludedAt = initialConcludedAt
            ),
            isLoadingHistory = true
        )
    )
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    private var draftBeforeVoice: String? = null

    init {
        observeWebSocket()
        loadInitialData()
        meetingRepository.connectWebSocket()
    }

    private fun observeWebSocket() {
        viewModelScope.launch {
            meetingRepository.wsStatus.collect { status ->
                _uiState.update { it.copy(wsStatus = status) }
            }
        }
        viewModelScope.launch {
            meetingRepository.wsIncomingFrames.collect { frame ->
                _uiState.update { state ->
                    ChatStreamReducer.reduceFrame(state, frame, activeMeetingId = meetingId)
                }
            }
        }
        viewModelScope.launch {
            meetingRepository.wsReconnectedEvents.collect {
                // If any turn was in-flight during a transient drop, refresh persisted history
                if (_uiState.value.turns.any { it.isStreaming }) {
                    refreshHistory()
                }
            }
        }
    }

    private fun loadInitialData() {
        viewModelScope.launch {
            teamRepository.fetchTeamAgents(teamId).onSuccess { agents ->
                _uiState.update { it.copy(teamAgents = agents) }
            }
            // Refresh meeting metadata (in case title or concluded_at changed)
            meetingRepository.fetchMeetings(teamId).onSuccess { meetings ->
                val updated = meetings.firstOrNull { it.id == meetingId }
                if (updated != null) {
                    _uiState.update { it.copy(meeting = updated) }
                }
            }
            refreshHistory()
        }
    }

    fun refreshHistory() {
        viewModelScope.launch {
            meetingRepository.fetchMessages(meetingId).fold(
                onSuccess = { messages ->
                    _uiState.update { state ->
                        ChatStreamReducer.hydrateHistory(state, messages)
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingHistory = false,
                            errorBanner = err.localizedMessage ?: "Failed to load meeting history."
                        )
                    }
                }
            )
        }
    }

    fun onDraftChanged(newDraft: String) {
        draftBeforeVoice = null
        _uiState.update { it.copy(draftText = newDraft) }
    }

    fun onSelectTargetAgent(agentId: String?) {
        _uiState.update { it.copy(selectedTargetAgentId = agentId) }
    }

    fun onVoiceStateChanged(voiceState: VoiceInputState) {
        _uiState.update { state ->
            when (voiceState) {
                is VoiceInputState.Listening -> {
                    if (draftBeforeVoice == null) {
                        draftBeforeVoice = state.draftText
                    }
                    val combined = combineDraftAndSpeech(draftBeforeVoice.orEmpty(), voiceState.partialText)
                    state.copy(
                        voiceState = voiceState,
                        draftText = combined
                    )
                }
                VoiceInputState.Idle, VoiceInputState.Unavailable -> {
                    state.copy(voiceState = voiceState)
                }
            }
        }
    }

    fun onVoiceFinalTranscript(transcript: String) {
        val prefix = draftBeforeVoice ?: _uiState.value.draftText
        draftBeforeVoice = null
        val combined = combineDraftAndSpeech(prefix, transcript)
        _uiState.update { it.copy(draftText = combined) }
    }

    fun onVoiceError(message: String) {
        val restored = draftBeforeVoice
        draftBeforeVoice = null
        if (restored != null) {
            _uiState.update { it.copy(draftText = restored) }
        }
        _snackbarMessages.tryEmit(message)
    }

    fun sendCurrentDraft() {
        val state = _uiState.value
        val prompt = state.draftText.trim()
        if (prompt.isEmpty()) return
        sendPrompt(
            prompt = prompt,
            targetAgentId = state.selectedTargetAgentId,
            clearDraft = true
        )
    }

    fun submitConsensusToConversation(
        turn: ChatTurnUiModel,
        vote: ConsensusVote
    ) {
        val agentsById = _uiState.value.teamAgents.associateBy { it.id }
        val originalAgent = turn.agentId?.let { agentsById[it] }
            ?: turn.targetAgentId?.let { agentsById[it] }
        val originalAgentName = turn.agentName?.takeIf { it.isNotBlank() }
            ?: originalAgent?.name
            ?: "Agent"
        val prompt = buildConsensusFollowUpPrompt(
            originalAgentName = originalAgentName,
            vote = vote
        )
        sendPrompt(
            prompt = prompt,
            targetAgentId = turn.agentId ?: turn.targetAgentId,
            clearDraft = false
        )
    }

    private fun sendPrompt(
        prompt: String,
        targetAgentId: String?,
        clearDraft: Boolean
    ) {
        val state = _uiState.value
        if (state.wsStatus !is WsConnectionStatus.Connected) {
            _snackbarMessages.tryEmit("Reconnecting to Gotabot — please try sending in a moment.")
            meetingRepository.reconnectWebSocket()
            return
        }

        val messageId = UUID.randomUUID().toString()
        val request = WsRequest(
            meetingId = meetingId,
            teamId = teamId,
            prompt = prompt,
            voiceMode = false,
            targetAgentId = targetAgentId,
            messageId = messageId
        )

        val sent = meetingRepository.sendPrompt(request)
        if (sent) {
            if (clearDraft) {
                draftBeforeVoice = null
            }
            _uiState.update { current ->
                val savedDraft = current.draftText
                val next = ChatStreamReducer.appendOutgoingTurn(
                    state = current,
                    messageId = messageId,
                    prompt = prompt,
                    targetAgentId = targetAgentId
                )
                if (clearDraft) next else next.copy(draftText = savedDraft)
            }
        } else {
            _snackbarMessages.tryEmit("Failed to send message. Reconnecting…")
            meetingRepository.reconnectWebSocket()
        }
    }

    fun respondToCommandApproval(approved: Boolean) {
        val pending = _uiState.value.pendingCommandApproval ?: return
        meetingRepository.sendCommandApproval(
            CommandApprovalResponse(requestId = pending.requestId, approved = approved)
        )
        _uiState.update { it.copy(pendingCommandApproval = null) }
    }

    fun respondToSecurityApproval(approved: Boolean) {
        val pending = _uiState.value.pendingSecurityApproval ?: return
        meetingRepository.sendSecurityApproval(
            SecurityApprovalResponse(approved = approved, originalRequest = pending.originalRequest)
        )
        _uiState.update { it.copy(pendingSecurityApproval = null) }
    }

    fun dismissErrorBanner() {
        _uiState.update { it.copy(errorBanner = null) }
    }

    fun ensureConnected() {
        meetingRepository.connectWebSocket()
    }

    fun reconnectNow() {
        meetingRepository.reconnectWebSocket()
    }

    fun disconnectWebSocket() {
        meetingRepository.disconnectWebSocket()
    }

    override fun onCleared() {
        meetingRepository.disconnectWebSocket()
        super.onCleared()
    }

    companion object {
        internal fun buildConsensusFollowUpPrompt(
            originalAgentName: String,
            vote: ConsensusVote
        ): String {
            val peerName = vote.displayPeerName
            val kind = if (vote.isDisagree) "critique" else "feedback"
            return "@$originalAgentName Please respond directly to $peerName's $kind: \"${vote.displayReasoning}\""
        }

        internal fun combineDraftAndSpeech(prefix: String, spoken: String): String {
            val cleanSpoken = spoken.trim()
            if (cleanSpoken.isEmpty()) return prefix
            val trimmedPrefix = prefix.trimEnd()
            return if (trimmedPrefix.isEmpty()) {
                cleanSpoken
            } else {
                "$trimmedPrefix $cleanSpoken"
            }
        }
    }

    class Factory(
        private val teamId: String,
        private val meetingId: String,
        private val initialMeetingTitle: String,
        private val initialConcludedAt: String?,
        private val meetingRepository: MeetingRepository,
        private val teamRepository: TeamRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ChatViewModel(
                teamId = teamId,
                meetingId = meetingId,
                initialMeetingTitle = initialMeetingTitle,
                initialConcludedAt = initialConcludedAt,
                meetingRepository = meetingRepository,
                teamRepository = teamRepository
            ) as T
        }
    }
}
