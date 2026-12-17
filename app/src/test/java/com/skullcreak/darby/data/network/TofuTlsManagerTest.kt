package com.skullcreak.darby.data.network

import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLSession
import javax.net.ssl.X509TrustManager

class TofuTlsManagerTest {

    private class FakePinStore(private var activeHost: String? = null) : PinStore {
        private val pins = mutableMapOf<String, CertificateInfo>()

        override fun getActiveHost(): String? = activeHost

        override fun getPinnedFingerprint(host: String): String? =
            pins[host.lowercase()]?.sha256Fingerprint

        override fun getPinnedCertificateInfo(host: String): CertificateInfo? =
            pins[host.lowercase()]

        override fun savePin(info: CertificateInfo) {
            pins[info.host.lowercase()] = info
        }

        override fun clearPin(host: String?) {
            if (host == null) pins.clear() else pins.remove(host.lowercase())
        }
    }

    private fun rejectingSystemTrustManager(): X509TrustManager = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            throw CertificateException("Self-signed certificate not trusted by system CA")
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    private fun acceptingSystemTrustManager(): X509TrustManager = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    private fun createSelfSignedCert(commonName: String): X509Certificate {
        return HeldCertificate.Builder()
            .commonName(commonName)
            .addSubjectAlternativeName(commonName)
            .build()
            .certificate
    }

    @Test
    fun systemTrustedCertificatePassesWithoutPin() {
        val pinStore = FakePinStore("gotabot.example.com")
        val manager = TofuTlsManager(
            pinStore = pinStore,
            systemTrustManager = acceptingSystemTrustManager()
        )
        val cert = createSelfSignedCert("gotabot.example.com")

        manager.trustManager.checkServerTrusted(arrayOf(cert), "RSA")
    }

    @Test
    fun firstConnectSelfSignedThrowsUntrustedCertificateException() {
        val pinStore = FakePinStore("192.168.1.50")
        val manager = TofuTlsManager(
            pinStore = pinStore,
            systemTrustManager = rejectingSystemTrustManager()
        )
        val cert = createSelfSignedCert("192.168.1.50")
        val expectedFp = TofuTlsManager.computeSha256Fingerprint(cert)

        manager.setCurrentRequestHost("192.168.1.50")
        try {
            manager.trustManager.checkServerTrusted(arrayOf(cert), "RSA")
            fail("Expected UntrustedCertificateException")
        } catch (ex: UntrustedCertificateException) {
            assertEquals("192.168.1.50", ex.certInfo.host)
            assertEquals(expectedFp, ex.certInfo.sha256Fingerprint)
        } finally {
            manager.setCurrentRequestHost(null)
        }
    }

    @Test
    fun pinnedSelfSignedCertificateIsAccepted() {
        val pinStore = FakePinStore("192.168.1.50")
        val manager = TofuTlsManager(
            pinStore = pinStore,
            systemTrustManager = rejectingSystemTrustManager()
        )
        val cert = createSelfSignedCert("192.168.1.50")
        val info = TofuTlsManager.extractCertificateInfo("192.168.1.50", cert)
        pinStore.savePin(info)

        manager.setCurrentRequestHost("192.168.1.50")
        try {
            manager.trustManager.checkServerTrusted(arrayOf(cert), "RSA")
        } finally {
            manager.setCurrentRequestHost(null)
        }
    }

    @Test
    fun changedCertificateThrowsCertificateChangedException() {
        val pinStore = FakePinStore("192.168.1.50")
        val manager = TofuTlsManager(
            pinStore = pinStore,
            systemTrustManager = rejectingSystemTrustManager()
        )
        val originalCert = createSelfSignedCert("192.168.1.50")
        val regeneratedCert = createSelfSignedCert("192.168.1.50")
        val originalInfo = TofuTlsManager.extractCertificateInfo("192.168.1.50", originalCert)
        val newFp = TofuTlsManager.computeSha256Fingerprint(regeneratedCert)
        pinStore.savePin(originalInfo)

        manager.setCurrentRequestHost("192.168.1.50")
        try {
            manager.trustManager.checkServerTrusted(arrayOf(regeneratedCert), "RSA")
            fail("Expected CertificateChangedException")
        } catch (ex: CertificateChangedException) {
            assertEquals(originalInfo.sha256Fingerprint, ex.expectedFingerprint)
            assertEquals(newFp, ex.certInfo.sha256Fingerprint)
        } finally {
            manager.setCurrentRequestHost(null)
        }
    }

    @Test
    fun hostnameVerifierAllowsExactPinnedCertForVpnIpAndRejectsUnpinned() {
        val pinStore = FakePinStore("100.64.0.12")
        val manager = TofuTlsManager(
            pinStore = pinStore,
            systemTrustManager = rejectingSystemTrustManager(),
            defaultHostnameVerifier = HostnameVerifier { _, _ -> false }
        )
        val cert = createSelfSignedCert("192.168.1.50")
        val otherCert = createSelfSignedCert("192.168.1.50")
        val sessionWithCert = fakeSession(cert)
        val sessionWithOther = fakeSession(otherCert)

        // Before pinning -> rejected
        assertFalse(manager.verifyHostname("100.64.0.12", sessionWithCert))

        // Pin cert to VPN IP -> accepted only for that exact cert
        pinStore.savePin(TofuTlsManager.extractCertificateInfo("100.64.0.12", cert))
        assertTrue(manager.verifyHostname("100.64.0.12", sessionWithCert))
        assertFalse(manager.verifyHostname("100.64.0.12", sessionWithOther))
        assertFalse(manager.verifyHostname("100.64.0.99", sessionWithCert))
    }

    @Test
    fun findTlsPinExceptionUnwrapsNestedCauses() {
        val cert = createSelfSignedCert("192.168.1.50")
        val inner = UntrustedCertificateException(
            TofuTlsManager.extractCertificateInfo("192.168.1.50", cert)
        )
        val wrapped = RuntimeException("outer", IllegalStateException("middle", inner))
        assertEquals(inner, wrapped.findTlsPinException())
    }

    private fun fakeSession(cert: X509Certificate): SSLSession {
        return java.lang.reflect.Proxy.newProxyInstance(
            SSLSession::class.java.classLoader,
            arrayOf(SSLSession::class.java)
        ) { _, method, _ ->
            when (method.name) {
                "getPeerCertificates" -> arrayOf(cert)
                "isValid" -> true
                else -> null
            }
        } as SSLSession
    }
}
