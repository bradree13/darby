package com.skullcreak.darby.data.repository

import com.skullcreak.darby.data.local.SecurePreferences
import com.skullcreak.darby.data.model.AgentDto
import com.skullcreak.darby.data.model.TeamDto
import com.skullcreak.darby.data.network.GotabotApi

class TeamRepository(
    private val api: GotabotApi,
    private val preferences: SecurePreferences
) {
    suspend fun fetchTeams(): Result<List<TeamDto>> = runCatching {
        api.getTeams()
    }

    suspend fun fetchTeamAgents(teamId: String): Result<List<AgentDto>> = runCatching {
        api.getTeamAgents(teamId)
    }

    fun getSelectedTeamId(): String? = preferences.getSelectedTeamId()

    fun saveSelectedTeamId(teamId: String?) {
        preferences.setSelectedTeamId(teamId)
    }
}
