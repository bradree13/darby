package com.skullcreak.darby.data.network

import com.skullcreak.darby.data.model.AgentDto
import com.skullcreak.darby.data.model.AuthStatusDto
import com.skullcreak.darby.data.model.CreateMeetingRequest
import com.skullcreak.darby.data.model.LoginRequest
import com.skullcreak.darby.data.model.MeetingDto
import com.skullcreak.darby.data.model.MeetingMessageDto
import com.skullcreak.darby.data.model.TaskDto
import com.skullcreak.darby.data.model.TeamDto
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface GotabotApi {

    @GET("api/health")
    suspend fun getHealth(
        @Header(DynamicBaseUrlInterceptor.HEADER_BASE_URL_OVERRIDE) baseUrlOverride: String? = null,
        @Header(AuthInterceptor.HEADER_SKIP_AUTH) skipAuth: String = "true"
    ): Response<ResponseBody>

    @GET("api/auth/status")
    suspend fun getAuthStatus(
        @Header(DynamicBaseUrlInterceptor.HEADER_BASE_URL_OVERRIDE) baseUrlOverride: String? = null,
        @Header(AuthInterceptor.HEADER_AUTH_TOKEN_OVERRIDE) tokenOverride: String? = null
    ): AuthStatusDto

    @POST("api/auth/login")
    suspend fun login(
        @Body request: LoginRequest,
        @Header(DynamicBaseUrlInterceptor.HEADER_BASE_URL_OVERRIDE) baseUrlOverride: String? = null,
        @Header(AuthInterceptor.HEADER_SKIP_AUTH) skipAuth: String = "true"
    ): Response<ResponseBody>

    @POST("api/auth/logout")
    suspend fun logout(): Response<ResponseBody>

    @GET("api/teams")
    suspend fun getTeams(): List<TeamDto>

    @GET("api/teams/{id}/agents")
    suspend fun getTeamAgents(@Path("id") teamId: String): List<AgentDto>

    @GET("api/meetings")
    suspend fun getMeetings(@Query("team_id") teamId: String): List<MeetingDto>

    @POST("api/meetings")
    suspend fun createMeeting(@Body request: CreateMeetingRequest): MeetingDto

    @DELETE("api/meetings/{id}")
    suspend fun deleteMeeting(@Path("id") meetingId: String): Response<ResponseBody>

    @GET("api/meetings/{id}/messages")
    suspend fun getMeetingMessages(@Path("id") meetingId: String): List<MeetingMessageDto>

    @GET("api/teams/{id}/tasks")
    suspend fun getTeamTasks(@Path("id") teamId: String): List<TaskDto>
}
