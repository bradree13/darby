package com.skullcreak.darby.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.skullcreak.darby.data.local.ConnectionConfig
import com.skullcreak.darby.data.repository.ProbeResult
import com.skullcreak.darby.data.repository.SessionRepository
import com.skullcreak.darby.ui.connect.CertPromptState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val config: ConnectionConfig = ConnectionConfig(),
    val serverUrlDraft: String = "",
    val isTesting: Boolean = false,
    val testResultMessage: String? = null,
    val testResultIsError: Boolean = false,
    val certPrompt: CertPromptState? = null,
    val signedOut: Boolean = false
)

class SettingsViewModel(
    private val sessionRepository: SessionRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SettingsUiState(
            config = sessionRepository.configFlow.value,
            serverUrlDraft = sessionRepository.configFlow.value.serverUrl.orEmpty()
        )
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            sessionRepository.configFlow.collect { config ->
                _uiState.update { state ->
                    state.copy(
                        config = config,
                        serverUrlDraft = state.serverUrlDraft.ifBlank { config.serverUrl.orEmpty() }
                    )
                }
            }
        }
    }

    fun onServerUrlDraftChanged(value: String) {
        _uiState.update {
            it.copy(
                serverUrlDraft = value,
                testResultMessage = null
            )
        }
    }

    fun testAndSaveConnection() {
        val rawUrl = _uiState.value.serverUrlDraft
        viewModelScope.launch {
            _uiState.update {
                it.copy(isTesting = true, testResultMessage = null, testResultIsError = false)
            }
            when (val result = sessionRepository.probeServer(rawUrl)) {
                is ProbeResult.UntrustedCert -> {
                    _uiState.update {
                        it.copy(
                            isTesting = false,
                            certPrompt = CertPromptState.Untrusted(result.normalizedUrl, result.certInfo)
                        )
                    }
                }
                is ProbeResult.CertChanged -> {
                    _uiState.update {
                        it.copy(
                            isTesting = false,
                            certPrompt = CertPromptState.Changed(
                                result.normalizedUrl,
                                result.certInfo,
                                result.expectedFingerprint
                            )
                        )
                    }
                }
                is ProbeResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isTesting = false,
                            testResultMessage = result.message,
                            testResultIsError = true
                        )
                    }
                }
                is ProbeResult.Success -> {
                    val auth = result.authStatus
                    val msg = when {
                        !auth.enabled -> "Connected to ${result.normalizedUrl} (LAN auth disabled)."
                        auth.authenticated -> "Connected & authenticated to ${result.normalizedUrl}."
                        else -> "Server reachable, but authentication is required. Use Sign Out to re-authenticate."
                    }
                    if (!auth.enabled) {
                        sessionRepository.saveNoAuthConnection(result.normalizedUrl)
                    }
                    _uiState.update {
                        it.copy(
                            isTesting = false,
                            serverUrlDraft = result.normalizedUrl,
                            testResultMessage = msg,
                            testResultIsError = auth.enabled && !auth.authenticated
                        )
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
        testAndSaveConnection()
    }

    fun dismissCertificatePrompt() {
        _uiState.update { it.copy(certPrompt = null) }
    }

    fun forgetPinnedCertificate() {
        sessionRepository.forgetPinnedCertificate()
        _uiState.update {
            it.copy(
                testResultMessage = "Pinned TLS certificate removed. You will be asked to trust the server certificate on next connection.",
                testResultIsError = false
            )
        }
    }

    fun signOut() {
        viewModelScope.launch {
            sessionRepository.signOut(keepServerUrl = true)
            _uiState.update { it.copy(signedOut = true) }
        }
    }

    class Factory(
        private val sessionRepository: SessionRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(sessionRepository) as T
        }
    }
}
