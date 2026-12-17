package com.skullcreak.darby.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TaskDto(
    @SerialName("id") val id: String,
    @SerialName("team_id") val teamId: String,
    @SerialName("assigned_agent_id") val assignedAgentId: String? = null,
    @SerialName("parent_task_id") val parentTaskId: String? = null,
    @SerialName("depends_on_task_id") val dependsOnTaskId: String? = null,
    @SerialName("okr_id") val okrId: String? = null,
    @SerialName("key_result_id") val keyResultId: String? = null,
    @SerialName("title") val title: String,
    @SerialName("prompt") val prompt: String = "",
    @SerialName("priority") val priority: String = "Medium",
    @SerialName("status") val status: String = TaskStage.TO_DO.canonicalStatus,
    @SerialName("provider") val provider: String? = null,
    @SerialName("model") val model: String? = null,
    @SerialName("agent_response") val agentResponse: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null
)

enum class TaskStage(val canonicalStatus: String, val shortLabel: String) {
    TO_DO("To Do", "To Do"),
    IN_PROGRESS("In Progress", "In Progress"),
    WAITING_FOR_REVIEW("Waiting for Review", "Review"),
    COMPLETED("Completed", "Completed"),
    OTHER("Other", "Other");

    companion object {
        val canonicalStages: List<TaskStage> = listOf(
            TO_DO,
            IN_PROGRESS,
            WAITING_FOR_REVIEW,
            COMPLETED
        )

        fun fromStatus(status: String?): TaskStage {
            val normalized = status?.trim() ?: return OTHER
            return canonicalStages.firstOrNull {
                it.canonicalStatus.equals(normalized, ignoreCase = true)
            } ?: OTHER
        }
    }
}
