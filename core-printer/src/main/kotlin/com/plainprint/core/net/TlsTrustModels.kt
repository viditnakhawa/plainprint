package com.plainprint.core.net

import java.security.MessageDigest
import java.security.cert.X509Certificate
import javax.net.ssl.SSLHandshakeException

data class PendingCertApproval(
    val printerId: String,
    val host: String,
    val port: Int,
    val sha256Fingerprint: String,
    val subject: String,
    val issuer: String,
    val validFromEpochMs: Long,
    val validToEpochMs: Long,
    val previousFingerprint: String? = null
) {
    val isFingerprintChanged: Boolean get() = !previousFingerprint.isNullOrBlank()
}

class SelfSignedCertException(
    val certInfo: PendingCertApproval,
    cause: Throwable? = null
) : SSLHandshakeException(
    if (certInfo.isFingerprintChanged) {
        "Printer certificate changed — approval required before reconnecting."
    } else {
        "Printer uses a self-signed certificate — approval required before connecting."
    }
) {
    init {
        if (cause != null) initCause(cause)
    }
}

object TlsFingerprints {
    fun sha256(cert: X509Certificate): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        return digest.joinToString(":") { b -> "%02X".format(b) }
    }

    fun extractPendingApproval(
        cert: X509Certificate,
        printerId: String,
        host: String,
        port: Int,
        previousFingerprint: String?
    ): PendingCertApproval = PendingCertApproval(
        printerId = printerId,
        host = host,
        port = port,
        sha256Fingerprint = sha256(cert),
        subject = cert.subjectX500Principal?.name.orEmpty().ifBlank { host },
        issuer = cert.issuerX500Principal?.name.orEmpty().ifBlank { "Self-signed" },
        validFromEpochMs = cert.notBefore?.time ?: 0L,
        validToEpochMs = cert.notAfter?.time ?: 0L,
        previousFingerprint = previousFingerprint
    )
}
