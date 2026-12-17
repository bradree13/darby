package com.skullcreak.darby.data.model

import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WsModelsSerializationTest {

    @Test
    fun serializeWsRequestIncludesExpectedFields() {
        val request = WsRequest(
            meetingId = "meet-1",
            teamId = "team-1",
            prompt = "What are our top priorities today?",
            voiceMode = false,
            targetAgentId = null,
            messageId = "msg-123"
        )
        val json = DarbyJson.encodeToString(request)
        assertTrue(json.contains("\"meeting_id\":\"meet-1\""))
        assertTrue(json.contains("\"team_id\":\"team-1\""))
        assertTrue(json.contains("\"voice_mode\":false"))
        assertTrue(json.contains("\"message_id\":\"msg-123\""))
    }

    @Test
    fun serializeApprovalResponsesMatchGotabotContract() {
        val cmdJson = DarbyJson.encodeToString(
            CommandApprovalResponse(requestId = "req-42", approved = true)
        )
        assertTrue(cmdJson.contains("\"request_id\":\"req-42\""))
        assertTrue(cmdJson.contains("\"approved\":true"))

        val secJson = DarbyJson.encodeToString(
            SecurityApprovalResponse(
                approved = false,
                originalRequest = WsRequest(
                    meetingId = "meet-1",
                    teamId = "team-1",
                    prompt = "hello"
                )
            )
        )
        assertTrue(secJson.contains("\"approved\":false"))
        assertTrue(secJson.contains("\"original_request\""))
    }

    @Test
    fun parseStreamingChunkAndReasoningChunk() {
        val chunkJson = """
            {
              "type": "StreamingChunk",
              "chunk": "Hello ",
              "agent_id": "agent-1",
              "agent_name": "Ada",
              "meeting_id": "meet-1",
              "message_id": "msg-1",
              "future_extra_field": 123
            }
        """.trimIndent()

        val parsed = WsResponseParser.parse(chunkJson)
        assertTrue(parsed is WsResponse.StreamingChunk)
        val chunk = parsed as WsResponse.StreamingChunk
        assertEquals("Hello ", chunk.chunk)
        assertEquals("agent-1", chunk.agentId)
        assertEquals("Ada", chunk.agentName)
        assertEquals("meet-1", chunk.meetingId)
        assertEquals("msg-1", chunk.messageId)

        val reasoningJson = """
            {
              "type": "ReasoningChunk",
              "chunk": "Checking roadmap...",
              "meeting_id": "meet-1",
              "message_id": "msg-1"
            }
        """.trimIndent()
        val reasoning = WsResponseParser.parse(reasoningJson) as WsResponse.ReasoningChunk
        assertEquals("Checking roadmap...", reasoning.chunk)
    }

    @Test
    fun parseToolActivityFailoverAndFinalResponse() {
        val toolJson = """
            {
              "type": "ToolActivity",
              "agent_id": "agent-2",
              "agent_name": "Max",
              "tool_name": "search_tasks",
              "status": "running",
              "detail": "query=Q4",
              "is_peer": true,
              "meeting_id": "meet-1",
              "message_id": "msg-1"
            }
        """.trimIndent()
        val tool = WsResponseParser.parse(toolJson) as WsResponse.ToolActivity
        assertEquals("search_tasks", tool.toolName)
        assertEquals("running", tool.status)
        assertTrue(tool.isPeer)

        val finalJson = """
            {
              "type": "FinalResponse",
              "text": "## Summary\nAll green.",
              "agent_id": "agent-1",
              "meeting_id": "meet-1",
              "message_id": "msg-1",
              "provider": "anthropic",
              "model": "claude-sonnet",
              "failover_events": [
                {
                  "from_provider": "openai",
                  "from_model": "gpt-4o",
                  "to_provider": "anthropic",
                  "to_model": "claude-sonnet",
                  "reason": "rate_limit",
                  "error_summary": "429",
                  "is_peer": false
                }
              ]
            }
        """.trimIndent()
        val finalResp = WsResponseParser.parse(finalJson) as WsResponse.FinalResponse
        assertEquals("## Summary\nAll green.", finalResp.text)
        assertEquals("anthropic", finalResp.provider)
        assertEquals(1, finalResp.failoverEvents.size)
        assertEquals("rate_limit", finalResp.failoverEvents.first().reason)
    }

    @Test
    fun parseApprovalsConsensusAndUnknownFrameSafely() {
        val cmdReqJson = """
            {
              "type": "CommandApprovalRequest",
              "request_id": "req-9",
              "agent_name": "OpsBot",
              "command": "git status",
              "reason": "Inspect working tree"
            }
        """.trimIndent()
        val cmdReq = WsResponseParser.parse(cmdReqJson) as WsResponse.CommandApprovalRequest
        assertEquals("req-9", cmdReq.requestId)
        assertEquals("git status", cmdReq.command)

        val secReqJson = """
            {
              "type": "SecurityApprovalRequest",
              "pii_tags": ["EMAIL", "PHONE"],
              "original_request": {
                "meeting_id": "meet-1",
                "team_id": "team-1",
                "prompt": "Email alice@example.com",
                "voice_mode": false
              }
            }
        """.trimIndent()
        val secReq = WsResponseParser.parse(secReqJson) as WsResponse.SecurityApprovalRequest
        assertEquals(listOf("EMAIL", "PHONE"), secReq.piiTags)
        assertEquals("meet-1", secReq.originalRequest.meetingId)
        assertFalse(secReq.originalRequest.voiceMode)

        val unknownJson = """{"type":"FutureGotabotEvent","payload":{"a":1}}"""
        val unknown = WsResponseParser.parse(unknownJson)
        assertTrue(unknown is WsResponse.Unknown)
        assertEquals("FutureGotabotEvent", (unknown as WsResponse.Unknown).rawType)

        val consensusList = WsResponseParser.parseConsensusJson(
            """[
                {"peer_name":"Bob","status":"agree","critique":"Looks solid","avatar_bg_color":"#e0f2fe"},
                {"peer_name":"Cara","status":"disagree","critique":"Needs rollback plan"}
            ]"""
        )
        assertEquals(2, consensusList.size)
        assertEquals("Bob", consensusList[0].displayPeerName)
        assertEquals("Agree", consensusList[0].displayVote)
        assertTrue(consensusList[0].isAgree)
        assertFalse(consensusList[0].isDisagree)
        assertEquals("Looks solid", consensusList[0].displayReasoning)

        assertEquals("Cara", consensusList[1].displayPeerName)
        assertEquals("Disagree", consensusList[1].displayVote)
        assertTrue(consensusList[1].isDisagree)
        assertFalse(consensusList[1].isAgree)
        assertEquals("Needs rollback plan", consensusList[1].displayReasoning)

        assertTrue(WsResponseParser.parseConsensusJson("invalid-json").isEmpty())
        assertNull((WsResponseParser.parse("not json") as WsResponse.Unknown).rawType)
    }
}
