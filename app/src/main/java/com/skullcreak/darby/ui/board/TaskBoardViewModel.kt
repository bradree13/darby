package com.skullcreak.darby.ui.board

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.skullcreak.darby.data.model.TaskDto
import com.skullcreak.darby.data.model.TaskStage
import com.skullcreak.darby.data.repository.TaskRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GroupedTaskBoard(
    val stages: List<TaskStage> = TaskStage.canonicalStages,
    val tasksByStage: Map<TaskStage, List<TaskDto>> = TaskStage.canonicalStages.associateWith { emptyList() },
    val subtaskCountByTaskId: Map<String, Int> = emptyMap(),
    val subtasksByParentId: Map<String, List<TaskDto>> = emptyMap(),
    val tasksById: Map<String, TaskDto> = emptyMap()
)

object TaskBoardGrouper {
    fun groupTasks(tasks: List<TaskDto>): GroupedTaskBoard {
        val buckets = linkedMapOf<TaskStage, MutableList<TaskDto>>()
        TaskStage.canonicalStages.forEach { stage ->
            buckets[stage] = mutableListOf()
        }
        val otherTasks = mutableListOf<TaskDto>()

        tasks.forEach { task ->
            val stage = TaskStage.fromStatus(task.status)
            if (stage == TaskStage.OTHER) {
                otherTasks.add(task)
            } else {
                buckets.getValue(stage).add(task)
            }
        }

        val activeStages = if (otherTasks.isNotEmpty()) {
            buckets[TaskStage.OTHER] = otherTasks
            TaskStage.canonicalStages + TaskStage.OTHER
        } else {
            TaskStage.canonicalStages
        }

        val sortedBuckets = buckets.mapValues { (_, list) ->
            list.sortedByDescending { it.updatedAt ?: it.createdAt ?: "" }
        }

        val subtasksByParent = tasks
            .filter { !it.parentTaskId.isNullOrBlank() }
            .groupBy { it.parentTaskId!! }

        val subtaskCounts = subtasksByParent.mapValues { (_, children) -> children.size }

        return GroupedTaskBoard(
            stages = activeStages,
            tasksByStage = sortedBuckets,
            subtaskCountByTaskId = subtaskCounts,
            subtasksByParentId = subtasksByParent,
            tasksById = tasks.associateBy { it.id }
        )
    }
}

data class TaskBoardUiState(
    val activeTeamId: String? = null,
    val board: GroupedTaskBoard = GroupedTaskBoard(),
    val selectedTask: TaskDto? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null
)

class TaskBoardViewModel(
    private val taskRepository: TaskRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(TaskBoardUiState())
    val uiState: StateFlow<TaskBoardUiState> = _uiState.asStateFlow()

    fun loadForTeam(teamId: String?, forceRefresh: Boolean = false) {
        if (teamId == null) {
            _uiState.value = TaskBoardUiState()
            return
        }
        val current = _uiState.value
        if (!forceRefresh && current.activeTeamId == teamId && current.board.tasksById.isNotEmpty()) {
            return
        }
        val isSameTeamRefresh = current.activeTeamId == teamId
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeTeamId = teamId,
                    isLoading = !isSameTeamRefresh,
                    isRefreshing = isSameTeamRefresh,
                    errorMessage = null
                )
            }
            taskRepository.fetchTeamTasks(teamId).fold(
                onSuccess = { tasks ->
                    if (_uiState.value.activeTeamId == teamId) {
                        val grouped = TaskBoardGrouper.groupTasks(tasks)
                        _uiState.update { state ->
                            val updatedSelected = state.selectedTask?.id?.let { grouped.tasksById[it] }
                            state.copy(
                                board = grouped,
                                selectedTask = updatedSelected,
                                isLoading = false,
                                isRefreshing = false,
                                errorMessage = null
                            )
                        }
                    }
                },
                onFailure = { err ->
                    if (_uiState.value.activeTeamId == teamId) {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                isRefreshing = false,
                                errorMessage = err.localizedMessage ?: "Failed to load task board."
                            )
                        }
                    }
                }
            )
        }
    }

    fun selectTask(task: TaskDto?) {
        _uiState.update { it.copy(selectedTask = task) }
    }

    fun selectTaskById(taskId: String) {
        val found = _uiState.value.board.tasksById[taskId] ?: return
        _uiState.update { it.copy(selectedTask = found) }
    }

    class Factory(
        private val taskRepository: TaskRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TaskBoardViewModel(taskRepository) as T
        }
    }
}
