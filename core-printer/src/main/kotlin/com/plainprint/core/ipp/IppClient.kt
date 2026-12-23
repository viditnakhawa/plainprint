package com.plainprint.core.ipp

import com.plainprint.core.model.*
import com.plainprint.core.net.LanHttpClientFactory
import com.plainprint.core.util.ErrorTranslator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class IppException(message: String, val statusCode: Int? = null, cause: Throwable? = null) :
    IOException(message, cause)

/**
 * Pure Kotlin IPP Everywhere / AirPrint client over HTTP/HTTPS.
 */
class IppClient(
    private val httpClient: OkHttpClient = LanHttpClientFactory.create(),
    private val requestingUserName: String = "PlainPrint",
    private val clientForPrinter: ((printerId: String, host: String, port: Int) -> OkHttpClient)? = null
) {
    private val requestIdCounter = AtomicInteger(1)
    private val ippMediaType = "application/ipp".toMediaType()

    private fun clientFor(printer: DiscoveredPrinter): OkHttpClient =
        clientForPrinter?.invoke(printer.id, printer.ipAddress, printer.ippPort) ?: httpClient

    suspend fun getPrinterStatus(printer: DiscoveredPrinter): Result<PrinterStatus> =
        withContext(Dispatchers.IO) {
            runCatching {
                val requestMsg = baseMessage(
                    operation = IppOperation.GET_PRINTER_ATTRIBUTES,
                    printerUri = printer.ippUri
                ).apply {
                    addOpStrings(
                        "requested-attributes",
                        IppTag.KEYWORD,
                        listOf(
                            "printer-state",
                            "printer-state-reasons",
                            "printer-state-message",
                            "printer-make-and-model",
                            "printer-firmware-string-version",
                            "marker-names",
                            "marker-levels",
                            "marker-low-levels",
                            "marker-high-levels",
                            "marker-colors",
                            "marker-types",
                            "media-supported",
                            "media-default",
                            "sides-supported",
                            "color-supported",
                            "print-quality-supported",
                            "document-format-supported",
                            "operations-supported",
                            "pwg-raster-document-type-supported",
                            "pwg-raster-document-resolution-supported",
                            "pwg-raster-document-sheet-back",
                            "media-top-margin-supported",
                            "media-bottom-margin-supported",
                            "media-left-margin-supported",
                            "media-right-margin-supported"
                        )
                    )
                }

                val response = execute(printer.ippHttpUrl, requestMsg, clientFor(printer))
                if (!response.isSuccess) {
                    throw IppException(
                        ErrorTranslator.ippStatusToMessage(response.statusCode),
                        response.statusCode
                    )
                }
                parsePrinterStatus(response)
            }
        }

    suspend fun validateJob(
        printer: DiscoveredPrinter,
        options: PrintJobOptions
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val msg = buildPrintMessage(
                operation = IppOperation.VALIDATE_JOB,
                printerUri = printer.ippUri,
                options = options,
                documentBytes = null
            )
            val response = execute(printer.ippHttpUrl, msg, clientFor(printer))
            if (!response.isSuccess) {
                throw IppException(
                    ErrorTranslator.ippStatusToMessage(response.statusCode),
                    response.statusCode
                )
            }
        }
    }

    suspend fun printJob(
        printer: DiscoveredPrinter,
        documentBytes: ByteArray,
        options: PrintJobOptions
    ): Result<PrintJobStatus> = withContext(Dispatchers.IO) {
        runCatching {
            val msg = buildPrintMessage(
                operation = IppOperation.PRINT_JOB,
                printerUri = printer.ippUri,
                options = options,
                documentBytes = documentBytes
            )
            val response = execute(printer.ippHttpUrl, msg, clientFor(printer))
            if (!response.isSuccess) {
                throw IppException(
                    ErrorTranslator.ippStatusToMessage(response.statusCode),
                    response.statusCode
                )
            }
            val jobId = response.jobAttributes["job-id"]?.firstInt ?: -1
            val jobUri = response.jobAttributes["job-uri"]?.firstString
            val rawJobState = response.jobAttributes["job-state"]?.firstInt ?: 3
            val state = ErrorTranslator.mapJobState(rawJobState)
            val reasons = response.jobAttributes["job-state-reasons"]?.allStrings ?: emptyList()
            val pages = response.jobAttributes["job-impressions-completed"]?.firstInt ?: 0
            PrintJobStatus(
                jobId = jobId,
                jobUri = jobUri,
                state = state,
                stateMessage = ErrorTranslator.formatJobMessage(state, reasons, pages),
                reasons = reasons,
                pagesCompleted = pages
            )
        }
    }

    suspend fun getJobStatus(
        printer: DiscoveredPrinter,
        jobId: Int,
        jobUri: String? = null
    ): Result<PrintJobStatus> = withContext(Dispatchers.IO) {
        runCatching {
            val msg = IppMessage(
                operationOrStatus = IppOperation.GET_JOB_ATTRIBUTES,
                requestId = requestIdCounter.getAndIncrement()
            ).apply {
                addOpString("attributes-charset", IppTag.CHARSET, "utf-8")
                addOpString("attributes-natural-language", IppTag.NATURAL_LANGUAGE, "en")
                if (!jobUri.isNullOrBlank()) {
                    addOpString("job-uri", IppTag.URI, jobUri)
                } else {
                    addOpString("printer-uri", IppTag.URI, printer.ippUri)
                    operationAttributes["job-id"] = IppAttribute(
                        "job-id",
                        mutableListOf(IppValue.IntVal(jobId))
                    )
                }
                addOpString("requesting-user-name", IppTag.NAME_WITHOUT_LANGUAGE, requestingUserName)
                addOpStrings(
                    "requested-attributes",
                    IppTag.KEYWORD,
                    listOf("job-id", "job-uri", "job-state", "job-state-reasons", "job-impressions-completed")
                )
            }
            val response = execute(printer.ippHttpUrl, msg, clientFor(printer))
            if (!response.isSuccess) {
                throw IppException(
                    ErrorTranslator.ippStatusToMessage(response.statusCode),
                    response.statusCode
                )
            }
            val rawState = response.jobAttributes["job-state"]?.firstInt ?: 0
            val state = ErrorTranslator.mapJobState(rawState)
            val reasons = response.jobAttributes["job-state-reasons"]?.allStrings ?: emptyList()
            val pages = response.jobAttributes["job-impressions-completed"]?.firstInt ?: 0
            PrintJobStatus(
                jobId = response.jobAttributes["job-id"]?.firstInt ?: jobId,
                jobUri = response.jobAttributes["job-uri"]?.firstString ?: jobUri,
                state = state,
                stateMessage = ErrorTranslator.formatJobMessage(state, reasons, pages),
                reasons = reasons,
                pagesCompleted = pages
            )
        }
    }

    suspend fun cancelJob(
        printer: DiscoveredPrinter,
        jobId: Int,
        jobUri: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val msg = IppMessage(
                operationOrStatus = IppOperation.CANCEL_JOB,
                requestId = requestIdCounter.getAndIncrement()
            ).apply {
                addOpString("attributes-charset", IppTag.CHARSET, "utf-8")
                addOpString("attributes-natural-language", IppTag.NATURAL_LANGUAGE, "en")
                if (!jobUri.isNullOrBlank()) {
                    addOpString("job-uri", IppTag.URI, jobUri)
                } else {
                    addOpString("printer-uri", IppTag.URI, printer.ippUri)
                    operationAttributes["job-id"] = IppAttribute(
                        "job-id",
                        mutableListOf(IppValue.IntVal(jobId))
                    )
                }
                addOpString("requesting-user-name", IppTag.NAME_WITHOUT_LANGUAGE, requestingUserName)
            }
            val response = execute(printer.ippHttpUrl, msg, clientFor(printer))
            if (!response.isSuccess) {
                throw IppException(
                    ErrorTranslator.ippStatusToMessage(response.statusCode),
                    response.statusCode
                )
            }
        }
    }

    private fun buildPrintMessage(
        operation: Short,
        printerUri: String,
        options: PrintJobOptions,
        documentBytes: ByteArray?
    ): IppMessage {
        return IppMessage(
            operationOrStatus = operation,
            requestId = requestIdCounter.getAndIncrement(),
            documentData = documentBytes
        ).apply {
            // RFC 8011 mandates charset, natural-language, printer-uri as the first 3 operation attributes
            addOpString("attributes-charset", IppTag.CHARSET, "utf-8")
            addOpString("attributes-natural-language", IppTag.NATURAL_LANGUAGE, "en")
            addOpString("printer-uri", IppTag.URI, printerUri)
            addOpString("requesting-user-name", IppTag.NAME_WITHOUT_LANGUAGE, requestingUserName)
            addOpString("job-name", IppTag.NAME_WITHOUT_LANGUAGE, options.jobName.take(127))
            addOpString("document-format", IppTag.MIME_MEDIA_TYPE, options.documentFormat)

            // Job template attributes
            jobAttributes["copies"] = IppAttribute(
                "copies",
                mutableListOf(IppValue.IntVal(options.copies.coerceIn(1, 99)))
            )
            jobAttributes["sides"] = IppAttribute(
                "sides",
                mutableListOf(IppValue.StringVal(IppTag.KEYWORD, options.duplexMode.ippValue))
            )
            jobAttributes["print-color-mode"] = IppAttribute(
                "print-color-mode",
                mutableListOf(IppValue.StringVal(IppTag.KEYWORD, options.colorMode.ippValue))
            )
            jobAttributes["print-quality"] = IppAttribute(
                "print-quality",
                mutableListOf(IppValue.EnumVal(options.quality.ippEnum))
            )
            jobAttributes["media"] = IppAttribute(
                "media",
                mutableListOf(IppValue.StringVal(IppTag.KEYWORD, options.paperSize.ippName))
            )
            options.orientation.ippEnum?.let { orient ->
                jobAttributes["orientation-requested"] = IppAttribute(
                    "orientation-requested",
                    mutableListOf(IppValue.EnumVal(orient))
                )
            }
        }
    }

    private fun baseMessage(operation: Short, printerUri: String): IppMessage =
        IppMessage(
            operationOrStatus = operation,
            requestId = requestIdCounter.getAndIncrement()
        ).apply {
            addOpString("attributes-charset", IppTag.CHARSET, "utf-8")
            addOpString("attributes-natural-language", IppTag.NATURAL_LANGUAGE, "en")
            addOpString("printer-uri", IppTag.URI, printerUri)
            addOpString("requesting-user-name", IppTag.NAME_WITHOUT_LANGUAGE, requestingUserName)
        }

    private fun IppMessage.addOpString(name: String, tag: Byte, value: String) {
        operationAttributes[name] = IppAttribute(name, mutableListOf(IppValue.StringVal(tag, value)))
    }

    private fun IppMessage.addOpStrings(name: String, tag: Byte, values: List<String>) {
        operationAttributes[name] = IppAttribute(
            name,
            values.mapTo(mutableListOf()) { IppValue.StringVal(tag, it) }
        )
    }

    private fun execute(url: String, message: IppMessage, client: OkHttpClient = httpClient): IppMessage {
        val bodyBytes = IppCodec.encode(message)
        val request = Request.Builder()
            .url(url)
            .post(bodyBytes.toRequestBody(ippMediaType))
            .header("Accept", "application/ipp")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IppException("HTTP ${response.code}: ${response.message}", response.code)
            }
            val respBytes = response.body?.bytes()
                ?: throw IppException("Empty response from printer")
            if (respBytes.size < 8) {
                throw IppException("Truncated IPP response (${respBytes.size} bytes)")
            }
            return IppCodec.decode(respBytes)
        }
    }

    companion object {
        internal fun parsePrinterStatus(message: IppMessage): PrinterStatus {
            val attrs = message.printerAttributes
            val rawState = attrs["printer-state"]?.firstInt ?: 0
            val rawReasons = attrs["printer-state-reasons"]?.allStrings ?: emptyList()
            val state = ErrorTranslator.mapPrinterState(rawState, rawReasons)
            val makeAndModel = attrs["printer-make-and-model"]?.firstString
            val firmware = attrs["printer-firmware-string-version"]?.firstString

            val markerNamesAttr = attrs["marker-names"]
            val markerLevelsAttr = attrs["marker-levels"]
            val markerLowLevelsAttr = attrs["marker-low-levels"]
            val markerHighLevelsAttr = attrs["marker-high-levels"]
            val markerNames = markerNamesAttr?.allStrings ?: emptyList()
            val markerColors = attrs["marker-colors"]?.allStrings ?: emptyList()
            val markerTypes = attrs["marker-types"]?.allStrings ?: emptyList()

            val markers = markerNames.mapIndexed { index, name ->
                val rawColor = markerColors.getOrNull(index)
                val rawLevel = markerLevelsAttr?.values?.getOrNull(index)?.asIntOrNull()
                val rawLow = markerLowLevelsAttr?.values?.getOrNull(index)?.asIntOrNull()
                val rawHigh = markerHighLevelsAttr?.values?.getOrNull(index)?.asIntOrNull()
                InkMarker(
                    name = name,
                    levelPercent = rawLevel ?: -1,
                    lowLevelThreshold = rawLow?.coerceAtLeast(1) ?: 15,
                    colorHex = normalizeMarkerColor(name, rawColor),
                    supplyType = markerTypes.getOrElse(index) { "ink" },
                    highLevel = rawHigh
                )
            }
            val rawMarkerNames = rawAttrValues(markerNamesAttr)
            val rawMarkerLevels = rawAttrValues(markerLevelsAttr)
            val rawMarkerHighLevels = rawAttrValues(markerHighLevelsAttr)

            val mediaRaw = attrs["media-supported"]?.allStrings ?: emptyList()
            val parsedMedia = mediaRaw.mapNotNull { PaperSize.fromIppName(it) }
                .distinctBy { it.ippName }
                .ifEmpty { listOf(PaperSize.A4, PaperSize.LETTER) }
                .sortedWith(
                    compareBy<PaperSize> {
                        when (it.ippName) {
                            PaperSize.A4.ippName -> 0
                            PaperSize.LETTER.ippName -> 1
                            PaperSize.LEGAL.ippName -> 2
                            PaperSize.A5.ippName -> 3
                            PaperSize.PHOTO_4X6.ippName -> 4
                            else -> 10
                        }
                    }.thenBy { it.displayName }
                )

            val defaultMediaName = attrs["media-default"]?.firstString
            val defaultPaper = parsedMedia.firstOrNull { it.ippName == defaultMediaName }
                ?: parsedMedia.firstOrNull { it.ippName == PaperSize.A4.ippName }
                ?: parsedMedia.first()

            val supportsColor = attrs["color-supported"]?.values?.firstOrNull()
                ?.let { (it as? IppValue.BoolVal)?.value } ?: true

            val sidesRaw = attrs["sides-supported"]?.allStrings ?: emptyList()
            val supportedSides = DuplexMode.entries.filter { mode ->
                sidesRaw.isEmpty() || sidesRaw.contains(mode.ippValue)
            }.ifEmpty { listOf(DuplexMode.NONE) }

            val qualityRaw = attrs["print-quality-supported"]?.allInts ?: emptyList()
            val supportedQualities = PrintQuality.entries.filter { q ->
                qualityRaw.isEmpty() || qualityRaw.contains(q.ippEnum)
            }.ifEmpty { listOf(PrintQuality.NORMAL) }

            val formats = attrs["document-format-supported"]?.allStrings
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.distinct()
                ?: emptyList()

            val pwgTypes = attrs["pwg-raster-document-type-supported"]?.allStrings
                ?.map { it.trim().lowercase() }
                ?.filter { it.isNotEmpty() }
                ?.distinct()
                ?: emptyList()

            val pwgResDpi = attrs["pwg-raster-document-resolution-supported"]?.values
                ?.mapNotNull { v ->
                    when (v) {
                        is IppValue.ResolutionVal -> {
                            // IPP units: 3 = dots/inch, 4 = dots/cm
                            when (v.units.toInt()) {
                                3 -> v.crossFeed
                                4 -> (v.crossFeed * 2.54).toInt()
                                else -> v.crossFeed
                            }
                        }
                        else -> null
                    }
                }
                ?.filter { it in 72..1200 }
                ?.distinct()
                ?.sorted()
                ?: emptyList()

            val pwgSheetBack = attrs["pwg-raster-document-sheet-back"]?.firstString
                ?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

            // IPP media-*-margin-supported values are in hundredths of a millimeter (100 = 1 mm).
            // Use the smallest non-negative margin reported per edge (or null if omitted).
            fun minMarginMm(attrName: String): Float? {
                val vals = attrs[attrName]?.allInts?.filter { it >= 0 } ?: return null
                return vals.minOrNull()?.let { it / 100f }
            }
            val topM = minMarginMm("media-top-margin-supported")
            val botM = minMarginMm("media-bottom-margin-supported")
            val leftM = minMarginMm("media-left-margin-supported")
            val rightM = minMarginMm("media-right-margin-supported")
            val unprintable = if (topM != null || botM != null || leftM != null || rightM != null) {
                UnprintableMarginsMm(
                    topMm = topM ?: 0f,
                    bottomMm = botM ?: 0f,
                    leftMm = leftM ?: 0f,
                    rightMm = rightM ?: 0f
                )
            } else null

            val ops = attrs["operations-supported"]?.allInts ?: emptyList()
            val supportsCancel = ops.isEmpty() || ops.contains(IppOperation.CANCEL_JOB.toInt())

            val friendly = ErrorTranslator.formatPrinterMessage(state, rawReasons)

            return PrinterStatus(
                state = state,
                rawStateCode = rawState,
                rawReasons = rawReasons,
                friendlyMessage = friendly,
                makeAndModel = makeAndModel,
                firmwareInfo = firmware,
                markers = markers,
                capabilities = PrinterCapabilities(
                    supportedPaperSizes = parsedMedia,
                    defaultPaperSize = defaultPaper,
                    supportsColor = supportsColor,
                    supportedSides = supportedSides,
                    supportedQualities = supportedQualities,
                    supportedFormats = formats,
                    supportsCancelJob = supportsCancel,
                    pwgResolutionsDpi = pwgResDpi,
                    pwgColorTypes = pwgTypes,
                    pwgSheetBack = pwgSheetBack,
                    unprintableMarginsMm = unprintable
                ),
                rawMarkerNames = rawMarkerNames,
                rawMarkerLevels = rawMarkerLevels,
                rawMarkerHighLevels = rawMarkerHighLevels
            )
        }

        private fun rawAttrValues(attr: IppAttribute?): List<String> {
            if (attr == null) return emptyList()
            return attr.values.map { value ->
                value.asStringOrNull() ?: when (value) {
                    is IppValue.RawVal -> when (value.tag) {
                        IppTag.UNKNOWN -> "unknown"
                        IppTag.UNSUPPORTED -> "unsupported"
                        IppTag.NO_VALUE -> "no-value"
                        else -> "raw(0x${value.tag.toInt().and(0xFF).toString(16)})"
                    }
                    else -> value.toString()
                }
            }
        }

        private fun normalizeMarkerColor(name: String, rawColor: String?): String {
            if (!rawColor.isNullOrBlank() && Regex("""^#[0-9a-fA-F]{6}$""").matches(rawColor.trim())) {
                return rawColor.trim()
            }
            val lower = name.lowercase()
            return when {
                "cyan" in lower -> "#00AEEF"
                "magenta" in lower -> "#EC008C"
                "yellow" in lower -> "#FFD200"
                "black" in lower || "gt53" in lower -> "#1F2937"
                else -> "#6B7280"
            }
        }
    }
}
