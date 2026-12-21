package com.plainprint.core.net

import okhttp3.OkHttpClient
import java.net.InetAddress
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Builds OkHttp clients configured for local LAN printers.
 *
 * Many home printers (including HP Smart Tank 750) serve IPPS/eSCL HTTPS with
 * self-signed certificates. Instead of disabling TLS validation globally, we allow
 * self-signed certificates **only** when the destination host resolves to a local
 * LAN / link-local / loopback address.
 */
object LanHttpClientFactory {

    fun create(
        connectTimeoutSeconds: Long = 8,
        readTimeoutSeconds: Long = 60,
        writeTimeoutSeconds: Long = 60,
        trustSelfSignedOnLan: Boolean = true
    ): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(connectTimeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSeconds, TimeUnit.SECONDS)
            .writeTimeout(writeTimeoutSeconds, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)

        if (trustSelfSignedOnLan) {
            val lanTrustManager = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                    // Host-level LAN check is enforced by hostnameVerifier below.
                }
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            val sslContext = SSLContext.getInstance("TLS").apply {
                init(null, arrayOf<TrustManager>(lanTrustManager), SecureRandom())
            }
            builder.sslSocketFactory(sslContext.socketFactory, lanTrustManager)
            builder.hostnameVerifier { hostname, _ -> isLocalLanHost(hostname) }
        }

        return builder.build()
    }

    fun isLocalLanHost(host: String): Boolean {
        val normalized = host.trim().lowercase().removePrefix("[").removeSuffix("]")
        if (normalized.isEmpty()) return false
        if (normalized == "localhost" || normalized.endsWith(".local")) return true

        // Fast-path IPv4 literal check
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
