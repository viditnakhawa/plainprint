package com.plainprint.core.escl

import com.plainprint.core.model.*
import com.plainprint.core.net.LanHttpClientFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

class EsclException(message: String, val httpCode: Int? = null, cause: Throwable? = null) :
    IOException(message, cause)

/**
 * Pure Kotlin eSCL (AirScan) driverless scanner client.
 * Works with HP Smart Tank 750 flatbed + 35-sheet ADF over HTTP/HTTPS.
 */
class EsclClient(
    private val httpClient: OkHttpClient = LanHttpClientFactory.create(readTimeoutSeconds = 90)
) {
    private val xmlMediaType = "text/xml; charset=utf-8".toMediaType()

    suspend fun getCapabilities(esclBaseUrl: String): Result<ScannerCapabilities> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "${normalizeBaseUrl(esclBaseUrl)}/ScannerCapabilities"
                val request = Request.Builder().url(url).get().build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw EsclException(
                            "Scanner capabilities failed (HTTP ${response.code})",
                            response.code
                        )
                    }
                    val body = response.body?.string()
                        ?: throw EsclException("Empty ScannerCapabilities response")
                    EsclXmlParser.parseCapabilities(body)
                }
            }
        }

    suspend fun getStatus(esclBaseUrl: String): Result<ScannerStatus> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "${normalizeBaseUrl(esclBaseUrl)}/ScannerStatus"
                val request = Request.Builder().url(url).get().build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw EsclException("Scanner status failed (HTTP ${response.code})", response.code)
                    }
                    val body = response.body?.string()
                        ?: throw EsclException("Empty ScannerStatus response")
                    EsclXmlParser.parseStatus(body)
                }
            }
        }

    suspend fun startScanJob(
        esclBaseUrl: String,
        options: ScanJobOptions,
        version: String = "2.0"
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(esclBaseUrl)
            val xml = EsclXmlParser.buildScanSettingsXml(options, version)
            val request = Request.Builder()
                .url("$base/ScanJobs")
                .post(xml.toRequestBody(xmlMediaType))
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.code != 201 && !response.isSuccessful) {
                    val hint = when (response.code) {
                        503 -> "Scanner is busy — wait a moment and try again."
                        409 -> "Document feeder is empty or lid is open."
                        415 -> "Requested scan format isn't supported by this scanner."
                        else -> "Could not start scan (HTTP ${response.code})."
                    }
                    throw EsclException(hint, response.code)
                }
                val location = response.header("Location")
                    ?: throw EsclException("Scanner did not return a job Location header")
                resolveJobUri(base, location)
            }
        }
    }

    suspend fun cancelScanJob(jobUri: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(jobUri).delete().build()
            httpClient.newCall(request).execute().close()
        }
    }

    /**
     * Runs a complete scan job (single flatbed page or multi-page ADF stack),
     * emitting pages as soon as they finish scanning.
     */
    fun scan(
        esclBaseUrl: String,
        options: ScanJobOptions,
        version: String = "2.0"
    ): Flow<ScanEvent> = flow {
        val startResult = startScanJob(esclBaseUrl, options, version)
        val jobUri = startResult.getOrElse { err ->
            emit(ScanEvent.Error(err.message ?: "Failed to start scan", err))
            return@flow
        }
        emit(ScanEvent.Started(jobUri))

        var pageNumber = 0
        var busyRetries = 0
        val maxBusyRetries = 12
        val maxPages = if (options.source == ScanSource.PLATEN) 1 else 100

        try {
            while (currentCoroutineContext().isActive && pageNumber < maxPages) {
                val nextUrl = "${jobUri.trimEnd('/')}/NextDocument"
                val request = Request.Builder().url(nextUrl).get().build()

                val outcome = httpClient.newCall(request).execute().use { response ->
                    when (response.code) {
                        200 -> {
                            val bytes = response.body?.bytes() ?: ByteArray(0)
                            val mime = response.header("Content-Type")
                                ?.substringBefore(";")
                                ?.trim()
                                ?.ifBlank { options.format.mimeType }
                                ?: options.format.mimeType
                            FetchOutcome.Page(bytes, mime)
                        }
                        404 -> FetchOutcome.Done
                        503 -> FetchOutcome.Busy
                        else -> FetchOutcome.Failed("Scan read error (HTTP ${response.code})", response.code)
                    }
                }

                when (outcome) {
                    is FetchOutcome.Page -> {
                        busyRetries = 0
                        if (outcome.bytes.isNotEmpty()) {
                            pageNumber++
                            emit(
                                ScanEvent.PageReceived(
                                    ScannedPage(
                                        pageNumber = pageNumber,
                                        bytes = outcome.bytes,
                                        mimeType = outcome.mimeType
                                    )
                                )
                            )
                        } else if (pageNumber > 0) {
                            break
                        }
                    }
                    FetchOutcome.Busy -> {
                        busyRetries++
                        if (busyRetries > maxBusyRetries) {
                            emit(ScanEvent.Error("Scanner stayed busy for too long. Check if paper is loaded."))
                            return@flow
                        }
                        delay(1200)
                    }
                    FetchOutcome.Done -> break
                    is FetchOutcome.Failed -> {
                        if (pageNumber > 0 && outcome.code == 410) {
                            break
                        }
                        emit(ScanEvent.Error(outcome.message))
                        return@flow
                    }
                }
            }

            if (!currentCoroutineContext().isActive) {
                cancelScanJob(jobUri)
                emit(ScanEvent.Cancelled)
            } else {
                emit(ScanEvent.Completed(pageNumber))
            }
        } catch (e: Exception) {
            if (!currentCoroutineContext().isActive) {
                cancelScanJob(jobUri)
                emit(ScanEvent.Cancelled)
            } else {
                emit(ScanEvent.Error(e.message ?: "Scan failed", e))
            }
        }
    }.flowOn(Dispatchers.IO)

    private sealed class FetchOutcome {
        data class Page(val bytes: ByteArray, val mimeType: String) : FetchOutcome()
        data object Busy : FetchOutcome()
        data object Done : FetchOutcome()
        data class Failed(val message: String, val code: Int) : FetchOutcome()
    }

    internal fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        return if (trimmed.endsWith("/eSCL", ignoreCase = true)) trimmed else "$trimmed/eSCL"
    }

    internal fun resolveJobUri(esclBaseUrl: String, locationHeader: String): String {
        val trimmed = locationHeader.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        val base = esclBaseUrl.toHttpUrlOrNull() ?: return trimmed
        return base.resolve(trimmed)?.toString() ?: trimmed
    }
}
