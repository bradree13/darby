package com.skullcreak.darby.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonPrimitive

val DarbyJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    encodeDefaults = true
    coerceInputValues = true
}

// --- Client -> Server Messages ---

@Serializable
data class WsRequest(
    @SerialName("meeting_id") val meetingId: String,
    @SerialName("team_id") val teamId: String,
    @SerialName("prompt") val prompt: String,
    @SerialName("voice_mode") val voiceMode: Boolean = false,
    @SerialName("target_agent_id") val targetAgentId: String? = null,
    @SerialName("message_id") val messageId: String? = null
)

@Serializable
data class CommandApprovalResponse(
    @SerialName("request_id") val requestId: String,
    @SerialName("approved") val approved: Boolean
)

@Serializable
data class SecurityApprovalResponse(
    @SerialName("approved") val approved: Boolean,
    @SerialName("original_request") val originalRequest: WsRequest
)

// --- Shared Sub-Models ---

@Serializable
data class ConsensusVote(
    @SerialName("peer_name") val peerName: String? = null,
    @SerialName("status") val status: String? = null,
    @SerialName("critique") val critique: String? = null,
    @SerialName("avatar_svg") val avatarSvg: String? = null,
    @SerialName("avatar_bg_color") val avatarBgColor: String? = null,
    @SerialName("theme_color") val themeColor: String? = null,
    @SerialName("failover_events") val failoverEvents: List<FailoverEventDto> = emptyList(),
    @SerialName("agent_id") val agentId: String? = null,
    @SerialName("agent_name") val agentName: String = "",
    @SerialName("vote") val vote: String? = null,
    @SerialName("stance") val stance: String? = null,
    @SerialName("verdict") val verdict: String? = null,
    @SerialName("approved") val approved: Boolean? = null,
    @SerialName("reasoning") val reasoning: String? = null,
    @SerialName("rationale") val rationale: String? = null,
    @SerialName("comment") val comment: String? = null,
    @SerialName("summary") val summary: String? = null,
    @SerialName("response") val response: String? = null,
    @SerialName("provider") val provider: String? = null,
    @SerialName("model") val model: String? = null
) {
    val displayPeerName: String
        get() = peerName?.takeIf { it.isNotBlank() }
            ?: agentName.takeIf { it.isNotBlank() }
            ?: agentId?.takeIf { it.isNotBlank() }
            ?: "Peer Agent"

    val dedupeKey: String
        get() = peerName?.takeIf { it.isNotBlank() }
            ?: agentId?.takeIf { it.isNotBlank() }
            ?: agentName

    val isDisagree: Boolean
        get() {
            val raw = (status ?: vote ?: stance ?: verdict)?.trim()?.lowercase()
            return when {
                raw != null -> raw == "disagree" || raw == "dissent" || raw == "reject" || raw == "no"
                approved != null -> !approved
                else -> false
            }
        }

    val isAgree: Boolean
        get() {
            val raw = (status ?: vote ?: stance ?: verdict)?.trim()?.lowercase()
            return when {
                raw != null -> raw == "agree" || raw == "approve" || raw == "approved" || raw == "yes"
                approved != null -> approved
                else -> false
            }
        }

    val displayVote: String
        get() = when {
            isAgree -> "Agree"
            isDisagree -> "Disagree"
            else -> status?.takeIf { it.isNotBlank() }
                ?: vote?.takeIf { it.isNotBlank() }
                ?: stance?.takeIf { it.isNotBlank() }
                ?: verdict?.takeIf { it.isNotBlank() }
                ?: "Input"
        }

    val displayReasoning: String
        get() = critique?.takeIf { it.isNotBlank() }
            ?: reasoning?.takeIf { it.isNotBlank() }
            ?: rationale?.takeIf { it.isNotBlank() }
            ?: comment?.takeIf { it.isNotBlank() }
            ?: summary?.takeIf { it.isNotBlank() }
            ?: response?.takeIf { it.isNotBlank() }
            ?: ""
}

@Serializable
data class FailoverEventDto(
    @SerialName("agent_id") val agentId: String? = null,
    @SerialName("agent_name") val agentName: String? = null,
    @SerialName("from_provider") val fromProvider: String = "",
    @SerialName("from_model") val fromModel: String = "",
    @SerialName("to_provider") val toProvider: String = "",
    @SerialName("to_model") val toModel: String = "",
    @SerialName("reason") val reason: String = "",
    @SerialName("error_summary") val errorSummary: String = "",
    @SerialName("is_peer") val isPeer: Boolean = false
)

// --- Server -> Client Frames (tagged via "type") ---

sealed interface WsResponse {

    @Serializable
    data class StreamingChunk(
        @SerialName("chunk") val chunk: String = "",
        @SerialName("agent_id") val agentId: String? = null,
        @SerialName("agent_name") val agentName: String? = null,
        @SerialName("meeting_id") val meetingId: String? = null,
        @SerialName("message_id") val messageId: String? = null
    ) : WsResponse

    @Serializable
    data class ReasoningChunk(
        @SerialName("chunk") val chunk: String = "",
        @SerialName("agent_id") val agentId: String? = null,
        @SerialName("agent_name") val agentName: String? = null,
        @SerialName("meeting_id") val meetingId: String? = null,
        @SerialName("message_id") val messageId: String? = null
    ) : WsResponse

    @Serializable
    data class ToolActivity(
        @SerialName("agent_id") val agentId: String? = null,
        @SerialName("agent_name") val agentName: String? = null,
        @SerialName("tool_name") val toolName: String = "",
        @SerialName("status") val status: String = "",
        @SerialName("detail") val detail: String? = null,
        @SerialName("is_peer") val isPeer: Boolean = false,
        @SerialName("meeting_id") val meetingId: String? = null,
        @SerialName("message_id") val messageId: String? = null
    ) : WsResponse

    @Serializable
    data class FailoverNotice(
        @SerialName("agent_id") val agentId: String? = null,
        @SerialName("agent_name") val agentName: String? = null,
        @SerialName("from_provider") val fromProvider: String = "",
        @SerialName("from_model") val fromModel: String = "",
        @SerialName("to_provider") val toProvider: String = "",
        @SerialName("to_model") val toModel: String = "",
        @SerialName("reason") val reason: String = "",
        @SerialName("error_summary") val errorSummary: String = "",
        @SerialName("is_peer") val isPeer: Boolean = false,
        @SerialName("meeting_id") val meetingId: String? = null,
        @SerialName("message_id") val messageId: String? = null
    ) : WsResponse {
        fun toEventDto(): FailoverEventDto = FailoverEventDto(
            agentId = agentId,
            agentName = agentName,
            fromProvider = fromProvider,
            fromModel = fromModel,
            toProvider = toProvider,
            toModel = toModel,
            reason = reason,
            errorSummary = errorSummary,
            isPeer = isPeer
        )
    }

    @Serializable
    data class FinalResponse(
        @SerialName("text") val text: String = "",
        @SerialName("agent_id") val agentId: String? = null,
        @SerialName("conversation_id") val conversationId: String? = null,
        @SerialName("meeting_id") val meetingId: String? = null,
        @SerialName("message_id") val messageId: String? = null,
        @SerialName("provider") val provider: String? = null,
        @SerialName("model") val model: String? = null,
        @SerialName("failover_events") val failoverEvents: List<FailoverEventDto> = emptyList()
    ) : WsResponse

    @Serializable
    data class ConsensusVoteUpdate(
        @SerialName("meeting_id") val meetingId: String? = null,
        @SerialName("message_id") val messageId: String? = null,
        @SerialName("vote") val vote: ConsensusVote
    ) : WsResponse

    @Serializable
    data class ConsensusData(
        @SerialName("meeting_id") val meetingId: String? = null,
        @SerialName("message_id") val messageId: String? = null,
        @SerialName("votes") val votes: List<ConsensusVote> = emptyList()
    ) : WsResponse

    @Serializable
    data class SecurityApprovalRequest(
        @SerialName("pii_tags") val piiTags: List<String> = emptyList(),
        @SerialName("original_request") val originalRequest: WsRequest
    ) : WsResponse

    @Serializable
    data class CommandApprovalRequest(
        @SerialName("request_id") val requestId: String,
        @SerialName("agent_name") val agentName: String = "",
        @SerialName("command") val command: String = "",
        @SerialName("reason") val reason: String = ""
    ) : WsResponse

    @Serializable
    data class Error(
        @SerialName("message") val message: String = "Unknown error",
        @SerialName("meeting_id") val meetingId: String? = null,
        @SerialName("message_id") val messageId: String? = null
    ) : WsResponse

    data class Unknown(
        val rawType: String?,
        val rawJson: String
    ) : WsResponse
}

object WsResponseParser {
    fun parse(rawText: String, json: Json = DarbyJson): WsResponse {
        val element = runCatching { json.parseToJsonElement(rawText) }.getOrNull()
        val obj = element as? JsonObject ?: return WsResponse.Unknown(null, rawText)
        val type = obj["type"]?.jsonPrimitive?.contentOrNull
        return runCatching {
            when (type) {
                "StreamingChunk" -> json.decodeFromJsonElement<WsResponse.StreamingChunk>(obj)
                "ReasoningChunk" -> json.decodeFromJsonElement<WsResponse.ReasoningChunk>(obj)
                "ToolActivity" -> json.decodeFromJsonElement<WsResponse.ToolActivity>(obj)
                "FailoverNotice" -> json.decodeFromJsonElement<WsResponse.FailoverNotice>(obj)
                "FinalResponse" -> json.decodeFromJsonElement<WsResponse.FinalResponse>(obj)
                "ConsensusVoteUpdate" -> json.decodeFromJsonElement<WsResponse.ConsensusVoteUpdate>(obj)
                "ConsensusData" -> json.decodeFromJsonElement<WsResponse.ConsensusData>(obj)
                "SecurityApprovalRequest" -> json.decodeFromJsonElement<WsResponse.SecurityApprovalRequest>(obj)
                "CommandApprovalRequest" -> json.decodeFromJsonElement<WsResponse.CommandApprovalRequest>(obj)
                "Error" -> json.decodeFromJsonElement<WsResponse.Error>(obj)
                else -> WsResponse.Unknown(type, rawText)
            }
        }.getOrElse {
            WsResponse.Unknown(type, rawText)
        }
    }

    fun parseConsensusJson(rawJson: String?, json: Json = DarbyJson): List<ConsensusVote> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return runCatching {
            val element = json.parseToJsonElement(rawJson)
            if (element is JsonObject && element.containsKey("votes")) {
                json.decodeFromJsonElement<WsResponse.ConsensusData>(element).votes
            } else {
                json.decodeFromString<List<ConsensusVote>>(rawJson)
            }
        }.getOrDefault(emptyList())
    }

    fun parseFailoverJson(rawJson: String?, json: Json = DarbyJson): List<FailoverEventDto> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<FailoverEventDto>>(rawJson)
        }.getOrDefault(emptyList())
    }
}
