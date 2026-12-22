package com.plainprint.core.net

import okhttp3.OkHttpClient
import java.net.InetAddress
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Builds OkHttp clients configured for local LAN printers.
 *
 * Security policy:
 * - Always validate against system CAs first.
 * - Never silently trust self-signed certificates.
 * - For a saved LAN printer, allow a self-signed certificate ONLY if its SHA-256
 *   fingerprint matches the value explicitly approved by the user for that printer ID.
 * - If the certificate is new or its fingerprint changed, block the connection and
 *   throw [SelfSignedCertException] so the UI can ask the user.
 */
object LanHttpClientFactory {

    fun create(
        connectTimeoutSeconds: Long = 8,
        readTimeoutSeconds: Long = 60,
        writeTimeoutSeconds: Long = 60,
        printerId: String = "unknown",
        expectedHost: String? = null,
        expectedPort: Int = 443,
        approvedFingerprintProvider: (printerId: String) -> String? = { null }
    ): OkHttpClient {
        val defaultTm = systemTrustManager()
        val defaultHv = HttpsURLConnection.getDefaultHostnameVerifier()

        val pinningTm = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                defaultTm.checkClientTrusted(chain, authType)
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                try {
                    defaultTm.checkServerTrusted(chain, authType)
                    return
                } catch (caFailure: CertificateException) {
                    val leaf = chain?.firstOrNull() ?: throw caFailure
                    val host = expectedHost?.trim().orEmpty()
                    if (host.isNotEmpty() && !isLocalLanHost(host)) {
                        throw caFailure
                    }
                    val approved = approvedFingerprintProvider(printerId)?.trim()
                    val actualFp = TlsFingerprints.sha256(leaf)
                    if (!approved.isNullOrBlank() && approved.equals(actualFp, ignoreCase = true)) {
                        return
                    }
                    throw SelfSignedCertException(
                        TlsFingerprints.extractPendingApproval(
                            cert = leaf,
                            printerId = printerId,
                            host = host.ifEmpty { "printer" },
                            port = expectedPort,
                            previousFingerprint = approved?.takeIf { it.isNotBlank() }
                        ),
                        caFailure
                    )
                }
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = defaultTm.acceptedIssuers
        }

        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(pinningTm), SecureRandom())
        }

        return OkHttpClient.Builder()
            .connectTimeout(connectTimeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSeconds, TimeUnit.SECONDS)
            .writeTimeout(writeTimeoutSeconds, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .sslSocketFactory(sslContext.socketFactory, pinningTm)
            .hostnameVerifier { hostname, session ->
                if (defaultHv.verify(hostname, session)) {
                    return@hostnameVerifier true
                }
                if (!isLocalLanHost(hostname)) {
                    return@hostnameVerifier false
                }
                val approved = approvedFingerprintProvider(printerId)?.trim()
                if (approved.isNullOrBlank()) {
                    return@hostnameVerifier false
                }
                val leaf = runCatching { session.peerCertificates.firstOrNull() as? X509Certificate }
                    .getOrNull() ?: return@hostnameVerifier false
                approved.equals(TlsFingerprints.sha256(leaf), ignoreCase = true)
            }
            .build()
    }

    private fun systemTrustManager(): X509TrustManager {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
            init(null as KeyStore?)
        }
        return factory.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull()
            ?: error("No system X509TrustManager available")
    }

    fun isLocalLanHost(host: String): Boolean {
        val normalized = host.trim().lowercase().removePrefix("[").removeSuffix("]")
        if (normalized.isEmpty()) return false
        if (normalized == "localhost" || normalized.endsWith(".local")) return true

        val ipv4Parts = normalized.split(".")
        if (ipv4Parts.size == 4 && ipv4Parts.all { it.toIntOrNull() in 0..255 }) {
            val a = ipv4Parts[0].toInt()
            val b = ipv4Parts[1].toInt()
            return a == 10 ||
                a == 127 ||
                (a == 192 && b == 168) ||
                (a == 172 && b in 16..31) ||
                (a == 169 && b == 254)
        }

        return try {
            val addr = InetAddress.getByName(normalized)
            addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress
        } catch (_: Exception) {
            false
        }
    }
}
