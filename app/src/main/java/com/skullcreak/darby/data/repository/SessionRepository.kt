package com.skullcreak.darby.data.repository

import com.skullcreak.darby.data.local.ConnectionConfig
import com.skullcreak.darby.data.local.SecurePreferences
import com.skullcreak.darby.data.model.AuthStatusDto
import com.skullcreak.darby.data.model.LoginRequest
import com.skullcreak.darby.data.network.CertificateChangedException
import com.skullcreak.darby.data.network.CertificateInfo
import com.skullcreak.darby.data.network.GotabotApi
import com.skullcreak.darby.data.network.SessionEventBus
import com.skullcreak.darby.data.network.UntrustedCertificateException
import com.skullcreak.darby.data.network.findTlsPinException
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

sealed interface ProbeResult {
    data class Success(val normalizedUrl: String, val authStatus: AuthStatusDto) : ProbeResult
    data class UntrustedCert(val normalizedUrl: String, val certInfo: CertificateInfo) : ProbeResult
    data class CertChanged(
        val normalizedUrl: String,
        val certInfo: CertificateInfo,
        val expectedFingerprint: String
    ) : ProbeResult
    data class Failure(val message: String) : ProbeResult
}

class SessionRepository(
    private val api: GotabotApi,
    private val preferences: SecurePreferences,
    private val sessionEventBus: SessionEventBus
) {
    val configFlow: StateFlow<ConnectionConfig> = preferences.configFlow
    val sessionExpired: SharedFlow<Unit> = sessionEventBus.sessionExpired

    fun normalizeAndValidateUrl(rawInput: String): Result<String> {
        val trimmed = rawInput.trim().trimEnd('/')
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Please enter your Gotabot server address."))
        }
        if (trimmed.startsWith("http://", ignoreCase = true)) {
            return Result.failure(
                IllegalArgumentException("Cleartext HTTP is not allowed. Please use https:// (e.g., https://192.168.1.50:8443).")
            )
        }
        val withScheme = if (trimmed.startsWith("https://", ignoreCase = true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val parsed = withScheme.toHttpUrlOrNull()
            ?: return Result.failure(IllegalArgumentException("Invalid URL format. Example: https://192.168.1.50:8443"))
        if (!parsed.isHttps) {
            return Result.failure(IllegalArgumentException("HTTPS is required."))
        }
        return Result.success(parsed.toString().trimEnd('/'))
    }

    suspend fun probeServer(rawUrl: String): ProbeResult {
        val normalized = normalizeAndValidateUrl(rawUrl).getOrElse { err ->
            return ProbeResult.Failure(err.message ?: "Invalid URL")
        }
        return try {
            val healthResponse = api.getHealth(baseUrlOverride = normalized)
            if (!healthResponse.isSuccessful) {
                return ProbeResult.Failure("Server health check returned HTTP ${healthResponse.code()}.")
            }
            val authStatus = api.getAuthStatus(baseUrlOverride = normalized)
            ProbeResult.Success(normalized, authStatus)
        } catch (t: Throwable) {
            when (val tlsErr = t.findTlsPinException()) {
                is UntrustedCertificateException -> ProbeResult.UntrustedCert(normalized, tlsErr.certInfo)
                is CertificateChangedException -> ProbeResult.CertChanged(
                    normalized,
                    tlsErr.certInfo,
                    tlsErr.expectedFingerprint
                )
                else -> ProbeResult.Failure(friendlyNetworkError(t))
            }
        }
    }

    fun trustCertificate(certInfo: CertificateInfo) {
        preferences.savePin(certInfo)
    }

    fun forgetPinnedCertificate() {
        preferences.clearPin()
    }

    fun saveNoAuthConnection(normalizedUrl: String) {
        preferences.setServerUrl(normalizedUrl)
        preferences.setAuthNone()
    }

    suspend fun authenticateWithBearerToken(normalizedUrl: String, token: String): Result<Unit> {
        val cleanToken = token.trim()
        if (cleanToken.isEmpty()) {
            return Result.failure(IllegalArgumentException("Please enter an API token."))
        }
        return try {
            val status = api.getAuthStatus(
                baseUrlOverride = normalizedUrl,
                tokenOverride = cleanToken
            )
            if (!status.enabled || status.authenticated) {
                preferences.setServerUrl(normalizedUrl)
                preferences.setBearerToken(cleanToken)
                Result.success(Unit)
            } else {
                Result.failure(IllegalStateException("API token was rejected by Gotabot."))
            }
        } catch (t: Throwable) {
            Result.failure(IllegalStateException(friendlyNetworkError(t), t))
        }
    }

    suspend fun authenticateWithPassword(normalizedUrl: String, password: String): Result<Unit> {
        if (password.isEmpty()) {
            return Result.failure(IllegalArgumentException("Please enter your LAN password."))
        }
        return try {
            val loginResp = api.login(
                request = LoginRequest(password = password),
                baseUrlOverride = normalizedUrl
            )
            if (!loginResp.isSuccessful) {
                return Result.failure(
                    IllegalStateException(
                        if (loginResp.code() == 401 || loginResp.code() == 403) {
                            "Incorrect password."
                        } else {
                            "Login failed (HTTP ${loginResp.code()})."
                        }
                    )
                )
            }
            preferences.setServerUrl(normalizedUrl)
            val status = api.getAuthStatus(baseUrlOverride = normalizedUrl)
            if (!status.enabled || status.authenticated) {
                Result.success(Unit)
            } else {
                Result.failure(IllegalStateException("Login succeeded but session cookie was not accepted."))
            }
        } catch (t: Throwable) {
            Result.failure(IllegalStateException(friendlyNetworkError(t), t))
        }
    }

    suspend fun checkCurrentConnection(): ProbeResult {
        val url = preferences.getServerUrl()
            ?: return ProbeResult.Failure("No server URL configured.")
        return probeServer(url)
    }

    suspend fun signOut(keepServerUrl: Boolean = true) {
        runCatching {
            if (preferences.getSessionCookie() != null) {
                api.logout()
            }
        }
        preferences.clearAllSession(keepServerUrl = keepServerUrl)
    }

    private fun friendlyNetworkError(t: Throwable): String {
        val msg = t.localizedMessage ?: t.javaClass.simpleName
        return when {
            msg.contains("Failed to connect", ignoreCase = true) ||
                msg.contains("ECONNREFUSED", ignoreCase = true) ->
                "Could not reach Gotabot server. Check the IP/port and ensure your phone is on the same Wi-Fi or VPN."
            msg.contains("Unable to resolve host", ignoreCase = true) ->
                "Could not resolve hostname. Try using the server's LAN/VPN IP address."
            msg.contains("timeout", ignoreCase = true) ->
                "Connection timed out. Verify Gotabot is running and reachable."
            else -> msg
        }
    }
}
