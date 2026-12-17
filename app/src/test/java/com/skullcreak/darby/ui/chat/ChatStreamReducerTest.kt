package com.skullcreak.darby.ui.chat

import com.skullcreak.darby.data.model.AgentDto
import com.skullcreak.darby.data.model.ConsensusVote
import com.skullcreak.darby.data.model.MeetingMessageDto
import com.skullcreak.darby.data.model.WsRequest
import com.skullcreak.darby.data.model.WsResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatStreamReducerTest {

    private val agents = listOf(
        AgentDto(id = "a1", name = "Ada", jobTitle = "Lead"),
        AgentDto(id = "a2", name = "Max", jobTitle = "Engineer")
    )

    @Test
    fun fullStreamingLifecycleFoldsChunksToolsReasoningConsensusAndFinal() {
        var state = ChatUiState(teamAgents = agents, draftText = "Status update?")
        state = ChatStreamReducer.appendOutgoingTurn(
            state = state,
            messageId = "msg-1",
            prompt = "Status update?",
            targetAgentId = "a1"
        )
        assertEquals("", state.draftText)
        assertEquals(1, state.turns.size)
        assertTrue(state.turns.first().isStreaming)

        // Reasoning + running tool
        state = ChatStreamReducer.reduceFrame(
            state,
            WsResponse.ReasoningChunk(chunk = "Checking sprint...", meetingId = "m1", messageId = "msg-1"),
            activeMeetingId = "m1"
        )
        state = ChatStreamReducer.reduceFrame(
            state,
            WsResponse.ToolActivity(
                agentId = "a1",
                agentName = "Ada",
                toolName = "list_tasks",
                status = "running",
                meetingId = "m1",
                messageId = "msg-1"
            ),
            activeMeetingId = "m1"
        )
        assertEquals(1, state.turns.first().toolActivities.size)
        assertTrue(state.turns.first().toolActivities.first().isRunning)

        // Tool transitions to done (upserted in place, not duplicated)
        state = ChatStreamReducer.reduceFrame(
            state,
            WsResponse.ToolActivity(
                agentId = "a1",
                agentName = "Ada",
                toolName = "list_tasks",
                status = "done",
                detail = "4 tasks found",
                meetingId = "m1",
                messageId = "msg-1"
            ),
            activeMeetingId = "m1"
        )
        assertEquals(1, state.turns.first().toolActivities.size)
        assertFalse(state.turns.first().toolActivities.first().isRunning)
        assertEquals("4 tasks found", state.turns.first().toolActivities.first().detail)

        // Streaming chunks
        state = ChatStreamReducer.reduceFrame(
            state,
            WsResponse.StreamingChunk(chunk = "Everything ", agentId = "a1", agentName = "Ada", meetingId = "m1", messageId = "msg-1"),
            activeMeetingId = "m1"
        )
        state = ChatStreamReducer.reduceFrame(
            state,
            WsResponse.StreamingChunk(chunk = "is on track.", agentId = "a1", agentName = "Ada", meetingId = "m1", messageId = "msg-1"),
            activeMeetingId = "m1"
        )
        assertEquals("Everything is on track.", state.turns.first().responseText)

        // Consensus vote update
        state = ChatStreamReducer.reduceFrame(
            state,
            WsResponse.ConsensusVoteUpdate(
                meetingId = "m1",
                messageId = "msg-1",
                vote = ConsensusVote(agentId = "a2", agentName = "Max", vote = "Agree", reasoning = "Confirmed")
            ),
            activeMeetingId = "m1"
        )
        assertEquals(1, state.turns.first().consensusVotes.size)

        // FinalResponse completes turn
        state = ChatStreamReducer.reduceFrame(
            state,
            WsResponse.FinalResponse(
                text = "Everything is on track!",
                agentId = "a1",
                meetingId = "m1",
                messageId = "msg-1",
                provider = "gemini",
                model = "gemini-2.5-pro"
            ),
            activeMeetingId = "m1"
        )
        val finished = state.turns.first()
        assertFalse(finished.isStreaming)
        assertEquals("Everything is on track!", finished.responseText)
        assertEquals("gemini", finished.provider)
        assertEquals("gemini-2.5-pro", finished.model)
    }

    @Test
    fun ignoresFramesForOtherMeetingsAndHandlesErrors() {
        var state = ChatStreamReducer.appendOutgoingTurn(
            state = ChatUiState(teamAgents = agents),
            messageId = "msg-1",
            prompt = "Hello",
            targetAgentId = null
        )

        // Frame for different meeting should be ignored
        state = ChatStreamReducer.reduceFrame(
            state,
            WsResponse.StreamingChunk(chunk = "Wrong meeting", meetingId = "m-other", messageId = "msg-1"),
            activeMeetingId = "m1"
        )
        assertEquals("", state.turns.first().responseText)

        // Error frame marks active turn failed
        state = ChatStreamReducer.reduceFrame(
            state,
            WsResponse.Error(message = "Upstream timeout", meetingId = "m1", messageId = "msg-1"),
            activeMeetingId = "m1"
        )
        assertFalse(state.turns.first().isStreaming)
        assertEquals("Upstream timeout", state.turns.first().errorMessage)
    }

    @Test
    fun approvalRequestsPopulateModalState() {
        var state = ChatUiState()
        state = ChatStreamReducer.reduceFrame(
            state,
            WsResponse.CommandApprovalRequest(
                requestId = "cmd-1",
                agentName = "Max",
                command = "ls -la",
                reason = "Inspect files"
            ),
            activeMeetingId = "m1"
        )
        assertNotNull(state.pendingCommandApproval)
        assertEquals("cmd-1", state.pendingCommandApproval?.requestId)

        state = ChatStreamReducer.reduceFrame(
            state,
            WsResponse.SecurityApprovalRequest(
                piiTags = listOf("SSN"),
                originalRequest = WsRequest(meetingId = "m1", teamId = "t1", prompt = "test")
            ),
            activeMeetingId = "m1"
        )
        assertNotNull(state.pendingSecurityApproval)
        assertEquals(listOf("SSN"), state.pendingSecurityApproval?.piiTags)
    }

    @Test
    fun hydrateHistoryPreservesInFlightTurnAndParsesConsensus() {
        var state = ChatStreamReducer.appendOutgoingTurn(
            state = ChatUiState(teamAgents = agents),
            messageId = "in-flight-2",
            prompt = "New question",
            targetAgentId = null
        )

        val history = listOf(
            MeetingMessageDto(
                id = "persisted-1",
                meetingId = "m1",
                targetAgentId = "a1",
                userPrompt = "Earlier prompt",
                agentResponse = "Earlier answer",
                consensusJson = """[{"agent_name":"Max","vote":"Approve"}]"""
            )
        )

        state = ChatStreamReducer.hydrateHistory(state, history, agents)
        assertEquals(2, state.turns.size)
        assertEquals("persisted-1", state.turns[0].id)
        assertEquals(1, state.turns[0].consensusVotes.size)
        assertEquals("in-flight-2", state.turns[1].id)
        assertTrue(state.turns[1].isStreaming)
        assertNull(state.turns[0].errorMessage)
    }

    @Test
    fun voiceCombineDraftAppendsCleanlyWithoutWipingPrefix() {
        assertEquals("Hello world", ChatViewModel.combineDraftAndSpeech("Hello", "world"))
        assertEquals("Hello world", ChatViewModel.combineDraftAndSpeech("Hello   ", "  world "))
        assertEquals("world", ChatViewModel.combineDraftAndSpeech("", "world"))
        assertEquals("Hello", ChatViewModel.combineDraftAndSpeech("Hello", "   "))
    }

    @Test
    fun consensusFollowUpPromptMatchesWebappFormat() {
        val critiqueVote = ConsensusVote(
            peerName = "Max",
            status = "disagree",
            critique = "We should add rate limiting first."
        )
        val agreeVote = ConsensusVote(
            peerName = "Max",
            status = "agree",
            critique = "Strong plan overall."
        )
        assertEquals(
            "@Ada Please respond directly to Max's critique: \"We should add rate limiting first.\"",
            ChatViewModel.buildConsensusFollowUpPrompt("Ada", critiqueVote)
        )
        assertEquals(
            "@Ada Please respond directly to Max's feedback: \"Strong plan overall.\"",
            ChatViewModel.buildConsensusFollowUpPrompt("Ada", agreeVote)
        )
    }
}
