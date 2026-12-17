package com.skullcreak.darby.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MeetingDto(
    @SerialName("id") val id: String,
    @SerialName("team_id") val teamId: String,
    @SerialName("title") val title: String,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("concluded_at") val concludedAt: String? = null
) {
    val isConcluded: Boolean
        get() = !concludedAt.isNullOrBlank()
}

@Serializable
data class CreateMeetingRequest(
    @SerialName("team_id") val teamId: String,
    @SerialName("title") val title: String
)

@Serializable
data class MeetingMessageDto(
    @SerialName("id") val id: String,
    @SerialName("meeting_id") val meetingId: String,
    @SerialName("target_agent_id") val targetAgentId: String? = null,
    @SerialName("user_prompt") val userPrompt: String = "",
    @SerialName("agent_response") val agentResponse: String = "",
    @SerialName("consensus_json") val consensusJson: String? = null,
    @SerialName("failover_json") val failoverJson: String? = null,
    @SerialName("created_at") val createdAt: String? = null
)
