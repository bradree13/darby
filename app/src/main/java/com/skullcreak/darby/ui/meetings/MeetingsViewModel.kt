package com.skullcreak.darby.ui.meetings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.skullcreak.darby.data.model.MeetingDto
import com.skullcreak.darby.data.repository.MeetingRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MeetingsUiState(
    val activeTeamId: String? = null,
    val meetings: List<MeetingDto> = emptyList(),
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isCreating: Boolean = false,
    val isDeleting: Boolean = false,
    val errorMessage: String? = null
)

class MeetingsViewModel(
    private val meetingRepository: MeetingRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(MeetingsUiState())
    val uiState: StateFlow<MeetingsUiState> = _uiState.asStateFlow()

    fun loadForTeam(teamId: String?, forceRefresh: Boolean = false) {
        if (teamId == null) {
            _uiState.value = MeetingsUiState()
            return
        }
        val current = _uiState.value
        if (!forceRefresh && current.activeTeamId == teamId && current.meetings.isNotEmpty()) {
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
            meetingRepository.fetchMeetings(teamId).fold(
                onSuccess = { list ->
                    if (_uiState.value.activeTeamId == teamId) {
                        _uiState.update {
                            it.copy(
                                meetings = list,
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
                                errorMessage = err.localizedMessage ?: "Failed to load meetings."
                            )
                        }
                    }
                }
            )
        }
    }

    fun createMeeting(
        teamId: String,
        title: String,
        onCreated: (MeetingDto) -> Unit
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCreating = true, errorMessage = null) }
            meetingRepository.createMeeting(teamId, cleanTitle).fold(
                onSuccess = { created ->
                    _uiState.update { state ->
                        val updated = listOf(created) + state.meetings.filterNot { it.id == created.id }
                        state.copy(
                            meetings = updated,
                            isCreating = false,
                            errorMessage = null
                        )
                    }
                    onCreated(created)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isCreating = false,
                            errorMessage = err.localizedMessage ?: "Could not create meeting."
                        )
                    }
                }
            )
        }
    }

    fun deleteMeeting(
        meetingId: String,
        onDeleted: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isDeleting = true, errorMessage = null) }
            meetingRepository.deleteMeeting(meetingId).fold(
                onSuccess = {
                    _uiState.update { state ->
                        state.copy(
                            meetings = state.meetings.filterNot { it.id == meetingId },
                            isDeleting = false,
                            errorMessage = null
                        )
                    }
                    onDeleted()
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isDeleting = false,
                            errorMessage = err.localizedMessage ?: "Could not delete meeting."
                        )
                    }
                }
            )
        }
    }

    class Factory(
        private val meetingRepository: MeetingRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MeetingsViewModel(meetingRepository) as T
        }
    }
}
