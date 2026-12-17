package com.skullcreak.darby.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.skullcreak.darby.data.model.AgentDto
import com.skullcreak.darby.data.model.TeamDto
import com.skullcreak.darby.data.repository.TeamRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ServerConnectivity {
    CONNECTED,
    CONNECTING,
    OFFLINE
}

data class AppSessionUiState(
    val teams: List<TeamDto> = emptyList(),
    val selectedTeam: TeamDto? = null,
    val teamAgents: List<AgentDto> = emptyList(),
    val isLoadingTeams: Boolean = false,
    val connectivity: ServerConnectivity = ServerConnectivity.CONNECTING,
    val errorMessage: String? = null
)

class AppSessionViewModel(
    private val teamRepository: TeamRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(AppSessionUiState())
    val uiState: StateFlow<AppSessionUiState> = _uiState.asStateFlow()

    init {
        loadTeams()
    }

    fun loadTeams() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingTeams = true,
                    connectivity = ServerConnectivity.CONNECTING,
                    errorMessage = null
                )
            }
            teamRepository.fetchTeams().fold(
                onSuccess = { teams ->
                    val savedTeamId = teamRepository.getSelectedTeamId()
                    val activeTeam = teams.firstOrNull { it.id == savedTeamId }
                        ?: teams.firstOrNull()
                    teamRepository.saveSelectedTeamId(activeTeam?.id)

                    _uiState.update {
                        it.copy(
                            teams = teams,
                            selectedTeam = activeTeam,
                            isLoadingTeams = false,
                            connectivity = ServerConnectivity.CONNECTED,
                            errorMessage = null
                        )
                    }
                    if (activeTeam != null) {
                        loadAgentsForTeam(activeTeam.id)
                    } else {
                        _uiState.update { it.copy(teamAgents = emptyList()) }
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingTeams = false,
                            connectivity = ServerConnectivity.OFFLINE,
                            errorMessage = err.localizedMessage ?: "Failed to load teams."
                        )
                    }
                }
            )
        }
    }

    fun selectTeam(team: TeamDto) {
        if (_uiState.value.selectedTeam?.id == team.id) return
        teamRepository.saveSelectedTeamId(team.id)
        _uiState.update {
            it.copy(selectedTeam = team, teamAgents = emptyList())
        }
        loadAgentsForTeam(team.id)
    }

    private fun loadAgentsForTeam(teamId: String) {
        viewModelScope.launch {
            teamRepository.fetchTeamAgents(teamId).onSuccess { agents ->
                if (_uiState.value.selectedTeam?.id == teamId) {
                    _uiState.update { it.copy(teamAgents = agents) }
                }
            }
        }
    }

    class Factory(
        private val teamRepository: TeamRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AppSessionViewModel(teamRepository) as T
        }
    }
}
