package com.skullcreak.darby.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.skullcreak.darby.data.network.CertificateInfo
import com.skullcreak.darby.data.network.PinStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

enum class AuthMode {
    NONE,
    BEARER_TOKEN,
    PASSWORD_SESSION
}

data class ConnectionConfig(
    val serverUrl: String? = null,
    val authMode: AuthMode = AuthMode.NONE,
    val hasBearerToken: Boolean = false,
    val hasSessionCookie: Boolean = false,
    val pinnedCert: CertificateInfo? = null,
    val selectedTeamId: String? = null
) {
    val isConfigured: Boolean
        get() = !serverUrl.isNullOrBlank()
}

class SecurePreferences(context: Context) : PinStore {

    private val prefs: SharedPreferences = createEncryptedPrefs(context.applicationContext)

    private val _configFlow = MutableStateFlow(readConfig())
    val configFlow: StateFlow<ConnectionConfig> = _configFlow.asStateFlow()

    private fun createEncryptedPrefs(appContext: Context): SharedPreferences {
        return try {
            buildEncryptedPrefs(appContext)
        } catch (_: Exception) {
            // Keystore key invalidated (e.g., backup restore or OS security reset); recreate cleanly
            appContext.deleteSharedPreferences(PREFS_NAME)
            buildEncryptedPrefs(appContext)
        }
    }

    private fun buildEncryptedPrefs(appContext: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            appContext,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    private fun readConfig(): ConnectionConfig {
        val pinnedHost = prefs.getString(KEY_PIN_HOST, null)
        val pinnedFp = prefs.getString(KEY_PIN_FINGERPRINT, null)
        val pinnedCert = if (!pinnedHost.isNullOrBlank() && !pinnedFp.isNullOrBlank()) {
            CertificateInfo(
                host = pinnedHost,
                sha256Fingerprint = pinnedFp,
                subject = prefs.getString(KEY_PIN_SUBJECT, "") ?: "",
                issuer = prefs.getString(KEY_PIN_ISSUER, "") ?: "",
                validFrom = prefs.getString(KEY_PIN_VALID_FROM, "") ?: "",
                validUntil = prefs.getString(KEY_PIN_VALID_UNTIL, "") ?: ""
            )
        } else {
            null
        }

        val modeName = prefs.getString(KEY_AUTH_MODE, AuthMode.NONE.name)
        val authMode = runCatching { AuthMode.valueOf(modeName ?: AuthMode.NONE.name) }
            .getOrDefault(AuthMode.NONE)

        return ConnectionConfig(
            serverUrl = prefs.getString(KEY_SERVER_URL, null),
            authMode = authMode,
            hasBearerToken = !prefs.getString(KEY_BEARER_TOKEN, null).isNullOrBlank(),
            hasSessionCookie = !prefs.getString(KEY_SESSION_COOKIE, null).isNullOrBlank(),
            pinnedCert = pinnedCert,
            selectedTeamId = prefs.getString(KEY_SELECTED_TEAM_ID, null)
        )
    }

    private fun refreshFlow() {
        _configFlow.value = readConfig()
    }

    fun getServerUrl(): String? = prefs.getString(KEY_SERVER_URL, null)

    fun setServerUrl(url: String) {
        prefs.edit().putString(KEY_SERVER_URL, url.trimEnd('/')).apply()
        refreshFlow()
    }

    fun getAuthMode(): AuthMode {
        val modeName = prefs.getString(KEY_AUTH_MODE, AuthMode.NONE.name)
        return runCatching { AuthMode.valueOf(modeName ?: AuthMode.NONE.name) }
            .getOrDefault(AuthMode.NONE)
    }

    fun setAuthNone() {
        prefs.edit()
            .putString(KEY_AUTH_MODE, AuthMode.NONE.name)
            .remove(KEY_BEARER_TOKEN)
            .remove(KEY_SESSION_COOKIE)
            .apply()
        refreshFlow()
    }

    fun getBearerToken(): String? = prefs.getString(KEY_BEARER_TOKEN, null)

    fun setBearerToken(token: String) {
        prefs.edit()
            .putString(KEY_AUTH_MODE, AuthMode.BEARER_TOKEN.name)
            .putString(KEY_BEARER_TOKEN, token.trim())
            .remove(KEY_SESSION_COOKIE)
            .apply()
        refreshFlow()
    }

    fun getSessionCookie(): String? = prefs.getString(KEY_SESSION_COOKIE, null)

    fun setSessionCookie(cookieValue: String) {
        prefs.edit()
            .putString(KEY_AUTH_MODE, AuthMode.PASSWORD_SESSION.name)
            .putString(KEY_SESSION_COOKIE, cookieValue)
            .remove(KEY_BEARER_TOKEN)
            .apply()
        refreshFlow()
    }

    fun clearSessionCookie() {
        prefs.edit().remove(KEY_SESSION_COOKIE).apply()
        refreshFlow()
    }

    fun clearAuthCredentials() {
        prefs.edit()
            .putString(KEY_AUTH_MODE, AuthMode.NONE.name)
            .remove(KEY_BEARER_TOKEN)
            .remove(KEY_SESSION_COOKIE)
            .apply()
        refreshFlow()
    }

    fun clearAllSession(keepServerUrl: Boolean = true) {
        val editor = prefs.edit()
            .putString(KEY_AUTH_MODE, AuthMode.NONE.name)
            .remove(KEY_BEARER_TOKEN)
            .remove(KEY_SESSION_COOKIE)
            .remove(KEY_SELECTED_TEAM_ID)
        if (!keepServerUrl) {
            editor.remove(KEY_SERVER_URL)
        }
        editor.apply()
        refreshFlow()
    }

    fun getSelectedTeamId(): String? = prefs.getString(KEY_SELECTED_TEAM_ID, null)

    fun setSelectedTeamId(teamId: String?) {
        prefs.edit().apply {
            if (teamId == null) remove(KEY_SELECTED_TEAM_ID) else putString(KEY_SELECTED_TEAM_ID, teamId)
        }.apply()
        refreshFlow()
    }

    override fun getActiveHost(): String? {
        return getServerUrl()?.toHttpUrlOrNull()?.host?.lowercase()
    }

    override fun getPinnedFingerprint(host: String): String? {
        val savedHost = prefs.getString(KEY_PIN_HOST, null)?.lowercase() ?: return null
        return if (savedHost == host.lowercase()) {
            prefs.getString(KEY_PIN_FINGERPRINT, null)
        } else {
            null
        }
    }

    override fun getPinnedCertificateInfo(host: String): CertificateInfo? {
        val cert = _configFlow.value.pinnedCert ?: return null
        return if (cert.host.equals(host, ignoreCase = true)) cert else null
    }

    override fun savePin(info: CertificateInfo) {
        prefs.edit()
            .putString(KEY_PIN_HOST, info.host.lowercase())
            .putString(KEY_PIN_FINGERPRINT, info.sha256Fingerprint)
            .putString(KEY_PIN_SUBJECT, info.subject)
            .putString(KEY_PIN_ISSUER, info.issuer)
            .putString(KEY_PIN_VALID_FROM, info.validFrom)
            .putString(KEY_PIN_VALID_UNTIL, info.validUntil)
            .apply()
        refreshFlow()
    }

    override fun clearPin(host: String?) {
        val currentHost = prefs.getString(KEY_PIN_HOST, null)
        if (host == null || currentHost.equals(host, ignoreCase = true)) {
            prefs.edit()
                .remove(KEY_PIN_HOST)
                .remove(KEY_PIN_FINGERPRINT)
                .remove(KEY_PIN_SUBJECT)
                .remove(KEY_PIN_ISSUER)
                .remove(KEY_PIN_VALID_FROM)
                .remove(KEY_PIN_VALID_UNTIL)
                .apply()
            refreshFlow()
        }
    }

    companion object {
        private const val PREFS_NAME = "darby_secure_prefs"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_AUTH_MODE = "auth_mode"
        private const val KEY_BEARER_TOKEN = "bearer_token"
        private const val KEY_SESSION_COOKIE = "session_cookie"
        private const val KEY_PIN_HOST = "pin_host"
        private const val KEY_PIN_FINGERPRINT = "pin_fingerprint"
        private const val KEY_PIN_SUBJECT = "pin_subject"
        private const val KEY_PIN_ISSUER = "pin_issuer"
        private const val KEY_PIN_VALID_FROM = "pin_valid_from"
        private const val KEY_PIN_VALID_UNTIL = "pin_valid_until"
        private const val KEY_SELECTED_TEAM_ID = "selected_team_id"
    }
}
