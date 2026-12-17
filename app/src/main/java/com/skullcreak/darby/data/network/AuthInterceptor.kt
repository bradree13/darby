package com.skullcreak.darby.data.network

import com.skullcreak.darby.data.local.AuthMode
import com.skullcreak.darby.data.local.SecurePreferences
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response

class SessionEventBus {
    private val _sessionExpired = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val sessionExpired: SharedFlow<Unit> = _sessionExpired.asSharedFlow()

    fun notifySessionExpired() {
        _sessionExpired.tryEmit(Unit)
    }
}

class AuthInterceptor(
    private val preferences: SecurePreferences,
    private val sessionEventBus: SessionEventBus
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val tokenOverride = original.header(HEADER_AUTH_TOKEN_OVERRIDE)
        val skipAuth = original.header(HEADER_SKIP_AUTH) == "true"

        val requestBuilder = original.newBuilder()
            .removeHeader(HEADER_AUTH_TOKEN_OVERRIDE)
            .removeHeader(HEADER_SKIP_AUTH)

        if (!skipAuth) {
            val token = tokenOverride ?: if (preferences.getAuthMode() == AuthMode.BEARER_TOKEN) {
                preferences.getBearerToken()
            } else {
                null
            }
            if (!token.isNullOrBlank()) {
                requestBuilder.header("Authorization", "Bearer $token")
            }
        }

        val response = chain.proceed(requestBuilder.build())

        val path = original.url.encodedPath
        val isAuthProbe = path.endsWith("/api/auth/login") ||
            path.endsWith("/api/auth/status") ||
            path.endsWith("/api/health")

        if (response.code == 401 && !isAuthProbe && tokenOverride == null) {
            sessionEventBus.notifySessionExpired()
        }

        return response
    }

    companion object {
        const val HEADER_AUTH_TOKEN_OVERRIDE = "X-Darby-Auth-Token"
        const val HEADER_SKIP_AUTH = "X-Darby-Skip-Auth"
    }
}

class SecureCookieJar(
    private val preferences: SecurePreferences
) : CookieJar {

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val sessionCookie = cookies.firstOrNull { it.name == SESSION_COOKIE_NAME } ?: return
        if (sessionCookie.value.isBlank() || sessionCookie.expiresAt <= System.currentTimeMillis()) {
            preferences.clearSessionCookie()
        } else {
            preferences.setSessionCookie(sessionCookie.value)
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        if (preferences.getAuthMode() != AuthMode.PASSWORD_SESSION) return emptyList()
        val storedValue = preferences.getSessionCookie() ?: return emptyList()
        val activeHost = preferences.getActiveHost()
        if (activeHost != null && !url.host.equals(activeHost, ignoreCase = true)) {
            return emptyList()
        }
        val cookie = Cookie.Builder()
            .name(SESSION_COOKIE_NAME)
            .value(storedValue)
            .domain(url.host)
            .path("/")
            .secure()
            .httpOnly()
            .build()
        return listOf(cookie)
    }

    companion object {
        const val SESSION_COOKIE_NAME = "gotabot_session"
    }
}
