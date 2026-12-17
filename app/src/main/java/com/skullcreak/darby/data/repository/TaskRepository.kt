package com.skullcreak.darby.data.repository

import com.skullcreak.darby.data.model.TaskDto
import com.skullcreak.darby.data.network.GotabotApi

class TaskRepository(
    private val api: GotabotApi
) {
    suspend fun fetchTeamTasks(teamId: String): Result<List<TaskDto>> = runCatching {
        api.getTeamTasks(teamId)
    }
}
