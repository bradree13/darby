package com.skullcreak.darby.data.repository

import com.skullcreak.darby.data.model.CommandApprovalResponse
import com.skullcreak.darby.data.model.CreateMeetingRequest
import com.skullcreak.darby.data.model.MeetingDto
import com.skullcreak.darby.data.model.MeetingMessageDto
import com.skullcreak.darby.data.model.SecurityApprovalResponse
import com.skullcreak.darby.data.model.WsRequest
import com.skullcreak.darby.data.model.WsResponse
import com.skullcreak.darby.data.network.GotabotApi
import com.skullcreak.darby.data.network.MeetingWebSocketClient
import com.skullcreak.darby.data.network.WsConnectionStatus
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

class MeetingRepository(
    private val api: GotabotApi,
    private val webSocketClient: MeetingWebSocketClient
) {
    val wsStatus: StateFlow<WsConnectionStatus> = webSocketClient.status
    val wsIncomingFrames: SharedFlow<WsResponse> = webSocketClient.incomingFrames
    val wsReconnectedEvents: SharedFlow<Unit> = webSocketClient.reconnectedEvents

    suspend fun fetchMeetings(teamId: String): Result<List<MeetingDto>> = runCatching {
        api.getMeetings(teamId).sortedByDescending { it.createdAt ?: "" }
    }

    suspend fun createMeeting(teamId: String, title: String): Result<MeetingDto> = runCatching {
        api.createMeeting(CreateMeetingRequest(teamId = teamId, title = title.trim()))
    }

    suspend fun deleteMeeting(meetingId: String): Result<Unit> = runCatching {
        val response = api.deleteMeeting(meetingId)
        if (!response.isSuccessful) {
            error("Failed to delete meeting (HTTP ${response.code()}).")
        }
    }

    suspend fun fetchMessages(meetingId: String): Result<List<MeetingMessageDto>> = runCatching {
        api.getMeetingMessages(meetingId)
    }

    fun connectWebSocket() = webSocketClient.connect()
    fun reconnectWebSocket() = webSocketClient.reconnectNow()
    fun disconnectWebSocket() = webSocketClient.disconnect()

    fun sendPrompt(request: WsRequest): Boolean = webSocketClient.sendChatPrompt(request)
    fun sendCommandApproval(response: CommandApprovalResponse): Boolean =
        webSocketClient.sendCommandApproval(response)
    fun sendSecurityApproval(response: SecurityApprovalResponse): Boolean =
        webSocketClient.sendSecurityApproval(response)
}
