package com.skullcreak.darby.ui.connect

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.skullcreak.darby.data.network.CertificateInfo
import com.skullcreak.darby.data.repository.ProbeResult
import com.skullcreak.darby.data.repository.SessionRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ConnectAuthMethod {
    API_TOKEN,
    LAN_PASSWORD
}

sealed interface CertPromptState {
    data class Untrusted(
        val normalizedUrl: String,
        val certInfo: CertificateInfo
    ) : CertPromptState

    data class Changed(
        val normalizedUrl: String,
        val certInfo: CertificateInfo,
        val expectedFingerprint: String
    ) : CertPromptState
}

data class ConnectUiState(
    val serverUrlInput: String = "",
    val verifiedUrl: String? = null,
    val requiresAuth: Boolean = false,
    val hasPasswordAuth: Boolean = true,
    val authMethod: ConnectAuthMethod = ConnectAuthMethod.API_TOKEN,
    val apiTokenInput: String = "",
    val passwordInput: String = "",
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val certPrompt: CertPromptState? = null,
    val connectedSuccessfully: Boolean = false
)

class ConnectViewModel(
    private val sessionRepository: SessionRepository,
    initialNotice: String? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ConnectUiState(
            serverUrlInput = sessionRepository.configFlow.value.serverUrl ?: "",
            statusMessage = initialNotice
        )
    )
    val uiState: StateFlow<ConnectUiState> = _uiState.asStateFlow()

    fun onServerUrlChanged(value: String) {
        _uiState.update {
            it.copy(
                serverUrlInput = value,
                verifiedUrl = null,
                requiresAuth = false,
                errorMessage = null
            )
        }
    }

    fun onAuthMethodSelected(method: ConnectAuthMethod) {
        _uiState.update { it.copy(authMethod = method, errorMessage = null) }
    }

    fun onApiTokenChanged(value: String) {
        _uiState.update { it.copy(apiTokenInput = value, errorMessage = null) }
    }

    fun onPasswordChanged(value: String) {
        _uiState.update { it.copy(passwordInput = value, errorMessage = null) }
    }

    fun connectOrVerifyServer() {
        val rawUrl = _uiState.value.serverUrlInput
        viewModelScope.launch {
            _uiState.update {
                it.copy(isLoading = true, errorMessage = null, statusMessage = null)
            }
            when (val result = sessionRepository.probeServer(rawUrl)) {
                is ProbeResult.UntrustedCert -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            certPrompt = CertPromptState.Untrusted(
                                normalizedUrl = result.normalizedUrl,
                                certInfo = result.certInfo
                            )
                        )
                    }
                }
                is ProbeResult.CertChanged -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            certPrompt = CertPromptState.Changed(
                                normalizedUrl = result.normalizedUrl,
                                certInfo = result.certInfo,
                                expectedFingerprint = result.expectedFingerprint
                            )
                        )
                    }
                }
                is ProbeResult.Failure -> {
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = result.message)
                    }
                }
                is ProbeResult.Success -> {
                    val auth = result.authStatus
                    if (!auth.enabled) {
                        sessionRepository.saveNoAuthConnection(result.normalizedUrl)
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                serverUrlInput = result.normalizedUrl,
                                verifiedUrl = result.normalizedUrl,
                                requiresAuth = false,
                                connectedSuccessfully = true
                            )
                        }
                    } else if (auth.authenticated) {
                        // Existing credentials are already valid for this server
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                serverUrlInput = result.normalizedUrl,
                                verifiedUrl = result.normalizedUrl,
                                requiresAuth = false,
                                connectedSuccessfully = true
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                serverUrlInput = result.normalizedUrl,
                                verifiedUrl = result.normalizedUrl,
                                requiresAuth = true,
                                hasPasswordAuth = auth.hasPassword,
                                statusMessage = "Server reached! Sign in to continue."
                            )
                        }
                    }
                }
            }
        }
    }

    fun approveCertificate() {
        val prompt = _uiState.value.certPrompt ?: return
        val certInfo = when (prompt) {
            is CertPromptState.Untrusted -> prompt.certInfo
            is CertPromptState.Changed -> prompt.certInfo
        }
        sessionRepository.trustCertificate(certInfo)
        _uiState.update { it.copy(certPrompt = null) }
        connectOrVerifyServer()
    }

    fun dismissCertificatePrompt() {
        _uiState.update { it.copy(certPrompt = null) }
    }

    fun submitAuthentication() {
        val state = _uiState.value
        val targetUrl = state.verifiedUrl ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = when (state.authMethod) {
                ConnectAuthMethod.API_TOKEN -> sessionRepository.authenticateWithBearerToken(
                    normalizedUrl = targetUrl,
                    token = state.apiTokenInput
                )
                ConnectAuthMethod.LAN_PASSWORD -> sessionRepository.authenticateWithPassword(
                    normalizedUrl = targetUrl,
                    password = state.passwordInput
                )
            }
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(isLoading = false, connectedSuccessfully = true) }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "Authentication failed."
                        )
                    }
                }
            )
        }
    }

    class Factory(
        private val sessionRepository: SessionRepository,
        private val initialNotice: String? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ConnectViewModel(sessionRepository, initialNotice) as T
        }
    }
}
