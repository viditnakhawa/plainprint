package com.plainprint.core.net

import com.plainprint.core.escl.EsclClient
import com.plainprint.core.ipp.IppClient
import com.plainprint.core.model.DiscoveredPrinter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * Probes a manually entered IP address or hostname for standard IPP and eSCL endpoints.
 * Saves users from needing to guess ports or paths (e.g., HP Smart Tank 750 vs Brother vs Epson).
 */
class EndpointProbe(
    httpClient: OkHttpClient = LanHttpClientFactory.create(
        connectTimeoutSeconds = 3,
        readTimeoutSeconds = 5,
        writeTimeoutSeconds = 5
    ),
    private val clientForPrinter: ((printerId: String, host: String, port: Int) -> OkHttpClient)? = null,
    private val clientForUrl: ((url: String) -> OkHttpClient)? = null
) {
    private val ippClient = IppClient(httpClient = httpClient, clientForPrinter = clientForPrinter)
    private val esclClient = EsclClient(httpClient = httpClient, clientForUrl = clientForUrl)

    private val ippCandidates = listOf(
        Triple(false, 631, "/ipp/print"),
        Triple(true, 631, "/ipp/print"),
        Triple(false, 631, "/ipp/printer"),
        Triple(false, 80, "/ipp/print")
    )

    private val esclCandidates = listOf(
        "http://%s:8080/eSCL",
        "https://%s:443/eSCL",
        "http://%s:80/eSCL",
        "https://%s/eSCL"
    )

    suspend fun probe(rawAddress: String): Result<DiscoveredPrinter> = withContext(Dispatchers.IO) {
        val cleanHost = rawAddress.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .removePrefix("ipp://")
            .removePrefix("ipps://")
            .substringBefore("/")
            .substringBefore(":")

        if (cleanHost.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Enter a printer IP address (e.g. 192.168.1.45)"))
        }

        var matchedPrinter: DiscoveredPrinter? = null
        var detectedName: String? = null
        var detectedModel: String? = null
        var pendingCertError: SelfSignedCertException? = null

        for ((useTls, port, path) in ippCandidates) {
            val candidate = DiscoveredPrinter(
                id = "manual-$cleanHost",
                name = cleanHost,
                host = cleanHost,
                ipAddress = cleanHost,
                ippPort = port,
                ippPath = path,
                ippUseTls = useTls,
                isManual = true
            )
            val status = ippClient.getPrinterStatus(candidate)
            if (status.isSuccess) {
                val info = status.getOrThrow()
                matchedPrinter = candidate
                detectedModel = info.makeAndModel
                detectedName = info.makeAndModel ?: "Printer ($cleanHost)"
                break
            } else {
                val cause = status.exceptionOrNull()
                if (cause is SelfSignedCertException) {
                    pendingCertError = cause
                } else if (cause?.cause is SelfSignedCertException) {
                    pendingCertError = cause.cause as SelfSignedCertException
                }
            }
        }

        var detectedEsclUrl: String? = null
        for (template in esclCandidates) {
            val url = template.format(cleanHost)
            val caps = esclClient.getCapabilities(url)
            if (caps.isSuccess) {
                detectedEsclUrl = url
                if (detectedModel == null) {
                    detectedModel = caps.getOrThrow().makeAndModel
                }
                if (detectedName == null) {
                    detectedName = detectedModel ?: "Scanner ($cleanHost)"
                }
                break
            } else if (pendingCertError == null) {
                val cause = caps.exceptionOrNull()
                if (cause is SelfSignedCertException) {
                    pendingCertError = cause
                } else if (cause?.cause is SelfSignedCertException) {
                    pendingCertError = cause.cause as SelfSignedCertException
                }
            }
        }

        if (matchedPrinter == null && detectedEsclUrl == null) {
            pendingCertError?.let { return@withContext Result.failure(it) }
            return@withContext Result.failure(
                IllegalStateException(
                    "Couldn't reach an IPP or eSCL printer at $cleanHost. Check that your phone and printer are on the same Wi-Fi."
                )
            )
        }

        val finalPrinter = (matchedPrinter ?: DiscoveredPrinter(
            id = "manual-$cleanHost",
            name = detectedName ?: cleanHost,
            host = cleanHost,
            ipAddress = cleanHost,
            ippPort = 0,
            ippPath = "",
            isManual = true
        )).copy(
            name = detectedName ?: cleanHost,
            model = detectedModel,
            esclBaseUrl = detectedEsclUrl
        )

        Result.success(finalPrinter)
    }
}
