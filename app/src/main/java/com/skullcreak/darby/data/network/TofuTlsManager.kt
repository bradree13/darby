package com.skullcreak.darby.data.network

import okhttp3.internal.tls.OkHostnameVerifier
import java.net.Socket
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSession
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager

data class CertificateInfo(
    val host: String,
    val sha256Fingerprint: String,
    val subject: String,
    val issuer: String,
    val validFrom: String,
    val validUntil: String
)

interface PinStore {
    fun getActiveHost(): String?
    fun getPinnedFingerprint(host: String): String?
    fun getPinnedCertificateInfo(host: String): CertificateInfo?
    fun savePin(info: CertificateInfo)
    fun clearPin(host: String? = null)
}

class UntrustedCertificateException(
    val certInfo: CertificateInfo
) : CertificateException(
    "Untrusted server certificate for ${certInfo.host} (SHA-256: ${certInfo.sha256Fingerprint})"
)

class CertificateChangedException(
    val certInfo: CertificateInfo,
    val expectedFingerprint: String
) : CertificateException(
    "Server certificate for ${certInfo.host} changed! Expected $expectedFingerprint but got ${certInfo.sha256Fingerprint}"
)

fun Throwable.findTlsPinException(): CertificateException? {
    val visited = mutableSetOf<Throwable>()
    val queue = ArrayDeque<Throwable>()
    queue.add(this)
    while (queue.isNotEmpty()) {
        val current = queue.removeFirst()
        if (!visited.add(current)) continue
        if (current is UntrustedCertificateException || current is CertificateChangedException) {
            return current as CertificateException
        }
        current.cause?.let { queue.add(it) }
        current.suppressed.forEach { queue.add(it) }
    }
    return null
}

class TofuTlsManager(
    private val pinStore: PinStore,
    private val systemTrustManager: X509TrustManager = defaultSystemTrustManager(),
    private val defaultHostnameVerifier: HostnameVerifier = OkHostnameVerifier
) {

    private val currentRequestHost = ThreadLocal<String?>()

    fun setCurrentRequestHost(host: String?) {
        if (host == null) {
            currentRequestHost.remove()
        } else {
            currentRequestHost.set(host.lowercase())
        }
    }

    val trustManager: X509ExtendedTrustManager = object : X509ExtendedTrustManager() {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            systemTrustManager.checkClientTrusted(chain, authType)
        }

        override fun checkClientTrusted(
            chain: Array<out X509Certificate>?,
            authType: String?,
            socket: Socket?
        ) {
            if (systemTrustManager is X509ExtendedTrustManager) {
                systemTrustManager.checkClientTrusted(chain, authType, socket)
            } else {
                systemTrustManager.checkClientTrusted(chain, authType)
            }
        }

        override fun checkClientTrusted(
            chain: Array<out X509Certificate>?,
            authType: String?,
            engine: SSLEngine?
        ) {
            if (systemTrustManager is X509ExtendedTrustManager) {
                systemTrustManager.checkClientTrusted(chain, authType, engine)
            } else {
                systemTrustManager.checkClientTrusted(chain, authType)
            }
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            verifyServerChain(chain, authType, peerHost = null) {
                systemTrustManager.checkServerTrusted(chain, authType)
            }
        }

        override fun checkServerTrusted(
            chain: Array<out X509Certificate>?,
            authType: String?,
            socket: Socket?
        ) {
            val peerHost = (socket as? SSLSocket)?.handshakeSession?.peerHost
                ?: socket?.inetAddress?.hostName
            verifyServerChain(chain, authType, peerHost = peerHost) {
                if (systemTrustManager is X509ExtendedTrustManager) {
                    systemTrustManager.checkServerTrusted(chain, authType, socket)
                } else {
                    systemTrustManager.checkServerTrusted(chain, authType)
                }
            }
        }

        override fun checkServerTrusted(
            chain: Array<out X509Certificate>?,
            authType: String?,
            engine: SSLEngine?
        ) {
            verifyServerChain(chain, authType, peerHost = engine?.peerHost) {
                if (systemTrustManager is X509ExtendedTrustManager) {
                    systemTrustManager.checkServerTrusted(chain, authType, engine)
                } else {
                    systemTrustManager.checkServerTrusted(chain, authType)
                }
            }
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = systemTrustManager.acceptedIssuers
    }

    val sslSocketFactory: SSLSocketFactory by lazy {
        SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(trustManager), null)
        }.socketFactory
    }

    val hostnameVerifier: HostnameVerifier = HostnameVerifier { hostname, session ->
        verifyHostname(hostname, session)
    }

    internal fun verifyHostname(hostname: String, session: SSLSession): Boolean {
        if (defaultHostnameVerifier.verify(hostname, session)) {
            return true
        }
        val leaf = runCatching {
            session.peerCertificates.firstOrNull() as? X509Certificate
        }.getOrNull() ?: return false

        val expectedPin = pinStore.getPinnedFingerprint(hostname.lowercase()) ?: return false
        val actualFingerprint = computeSha256Fingerprint(leaf)
        return expectedPin.equals(actualFingerprint, ignoreCase = true)
    }

    private fun verifyServerChain(
        chain: Array<out X509Certificate>?,
        authType: String?,
        peerHost: String?,
        systemVerify: () -> Unit
    ) {
        if (chain.isNullOrEmpty()) {
            throw CertificateException("Empty server certificate chain")
        }

        try {
            systemVerify()
            return
        } catch (_: CertificateException) {
            // Fall through to explicit TOFU fingerprint pinning check
        }

        val leaf = chain[0]
        val resolvedHost = resolveHost(peerHost)
        val actualFingerprint = computeSha256Fingerprint(leaf)
        val certInfo = extractCertificateInfo(resolvedHost, leaf, actualFingerprint)
        val expectedFingerprint = pinStore.getPinnedFingerprint(resolvedHost)

        when {
            expectedFingerprint == null -> throw UntrustedCertificateException(certInfo)
            expectedFingerprint.equals(actualFingerprint, ignoreCase = true) -> return
            else -> throw CertificateChangedException(certInfo, expectedFingerprint)
        }
    }

    private fun resolveHost(peerHost: String?): String {
        val overrideHost = currentRequestHost.get()?.trim()?.takeIf { it.isNotEmpty() }
        val socketHost = peerHost?.trim()?.takeIf { it.isNotEmpty() }
        val configuredHost = pinStore.getActiveHost()?.trim()?.takeIf { it.isNotEmpty() }
        return (overrideHost ?: socketHost ?: configuredHost ?: "unknown").lowercase()
    }

    companion object {
        fun computeSha256Fingerprint(certificate: X509Certificate): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
            return digest.joinToString(":") { byte -> "%02X".format(byte) }
        }

        fun extractCertificateInfo(
            host: String,
            certificate: X509Certificate,
            fingerprint: String = computeSha256Fingerprint(certificate)
        ): CertificateInfo {
            val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm 'UTC'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            return CertificateInfo(
                host = host,
                sha256Fingerprint = fingerprint,
                subject = certificate.subjectX500Principal?.name ?: "Unknown",
                issuer = certificate.issuerX500Principal?.name ?: "Unknown",
                validFrom = formatter.format(certificate.notBefore),
                validUntil = formatter.format(certificate.notAfter)
            )
        }

        fun defaultSystemTrustManager(): X509TrustManager {
            val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            factory.init(null as KeyStore?)
            return factory.trustManagers
                .filterIsInstance<X509TrustManager>()
                .firstOrNull()
                ?: error("No default X509TrustManager available on this device")
        }
    }
}
