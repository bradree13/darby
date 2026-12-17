package com.skullcreak.darby.data.network

import com.skullcreak.darby.data.local.SecurePreferences
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

class DynamicBaseUrlInterceptor(
    private val preferences: SecurePreferences,
    private val tofuTlsManager: TofuTlsManager
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()
        if (originalRequest.header(HEADER_DIRECT_URL) == "true") {
            if (!originalRequest.url.isHttps) {
                throw IOException("HTTPS is required to connect to Gotabot.")
            }
            val cleaned = originalRequest.newBuilder()
                .removeHeader(HEADER_DIRECT_URL)
                .build()
            tofuTlsManager.setCurrentRequestHost(cleaned.url.host)
            return try {
                chain.proceed(cleaned)
            } finally {
                tofuTlsManager.setCurrentRequestHost(null)
            }
        }

        val baseUrlOverride = originalRequest.header(HEADER_BASE_URL_OVERRIDE)
        val rawBaseUrl = baseUrlOverride ?: preferences.getServerUrl()
            ?: throw IOException("Gotabot server URL is not configured.")

        val parsedBase = rawBaseUrl.trimEnd('/').toHttpUrlOrNull()
            ?: throw IOException("Invalid Gotabot server URL: $rawBaseUrl")

        if (!parsedBase.isHttps) {
            throw IOException("HTTPS is required to connect to Gotabot.")
        }

        val newUrlBuilder = originalRequest.url.newBuilder()
            .scheme(parsedBase.scheme)
            .host(parsedBase.host)
            .port(parsedBase.port)

        // If the configured base URL includes a path prefix, prepend its segments
        val baseSegments = parsedBase.pathSegments.filter { it.isNotEmpty() }
        if (baseSegments.isNotEmpty()) {
            val originalSegments = originalRequest.url.pathSegments.filter { it.isNotEmpty() }
            newUrlBuilder.encodedPath("/")
            (baseSegments + originalSegments).forEach { segment ->
                newUrlBuilder.addPathSegment(segment)
            }
        }

        val updatedRequest = originalRequest.newBuilder()
            .removeHeader(HEADER_BASE_URL_OVERRIDE)
            .url(newUrlBuilder.build())
            .build()

        tofuTlsManager.setCurrentRequestHost(parsedBase.host)
        return try {
            chain.proceed(updatedRequest)
        } finally {
            tofuTlsManager.setCurrentRequestHost(null)
        }
    }

    companion object {
        const val HEADER_BASE_URL_OVERRIDE = "X-Darby-Base-Url"
        const val HEADER_DIRECT_URL = "X-Darby-Direct-Url"
    }
}
