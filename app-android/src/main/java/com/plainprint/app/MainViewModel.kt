package com.plainprint.app

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.plainprint.app.data.PrinterStore
import com.plainprint.app.data.RecentActivityItem
import com.plainprint.app.data.RecentItemType
import com.plainprint.app.discovery.NsdPrinterDiscovery
import com.plainprint.app.documents.DocumentProcessor
import com.plainprint.app.documents.PreparedDocument
import com.plainprint.app.documents.SavedScanResult
import com.plainprint.app.documents.ScanSaveOptions
import com.plainprint.app.editor.EditablePage
import com.plainprint.app.editor.EditorEngine
import com.plainprint.core.escl.EsclClient
import com.plainprint.core.ipp.IppClient
import com.plainprint.core.model.*
import com.plainprint.core.net.EndpointProbe
import com.plainprint.core.net.LanHttpClientFactory
import com.plainprint.core.net.PendingCertApproval
import com.plainprint.core.net.SelfSignedCertException
import com.plainprint.core.raster.PwgRasterEncoder
import com.plainprint.core.util.PageRangeParser
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class MainUiState(
    val savedPrinters: List<DiscoveredPrinter> = emptyList(),
    val activePrinter: DiscoveredPrinter? = null,
    val printerStatus: PrinterStatus? = null,
    val isRefreshingStatus: Boolean = false,
    val statusError: String? = null,

    // Discovery
    val isDiscovering: Boolean = false,
    val discoveredPrinters: List<DiscoveredPrinter> = emptyList(),
    val isProbingManualIp: Boolean = false,
    val manualProbeError: String? = null,

    // TLS per-printer self-signed certificate approval
    val pendingCertApproval: PendingCertApproval? = null,

    // Recent activity
    val recentItems: List<RecentActivityItem> = emptyList(),

    // Print screen
    val printDocument: PreparedDocument? = null,
    val isLoadingDocument: Boolean = false,
    val printOptions: PrintJobOptions = PrintJobOptions(),
    val pageRangeError: String? = null,
    val isPrinting: Boolean = false,
    val activePrintJob: PrintJobStatus? = null,
    val printError: String? = null,

    // Scan screen
    val scannerCapabilities: ScannerCapabilities? = null,
    val isLoadingScannerCaps: Boolean = false,
    val scanOptions: ScanJobOptions = ScanJobOptions(),
    val isScanning: Boolean = false,
    val activeScanJobUri: String? = null,
    val scannedPages: List<ScannedPage> = emptyList(),
    val scanError: String? = null,
    val scanStatusMessage: String? = null,
    val isSavingScan: Boolean = false,
    val lastSavedScan: SavedScanResult? = null,
    val scanFolderTreeUri: Uri? = null,
    val scanFolderLabel: String = "Downloads/PlainPrint",

    // Phase 2: In-App Editor
    val editorPages: List<EditablePage> = emptyList(),
    val editorDocTitle: String = "Document",
    val selectedEditorPageIndex: Int = 0,
    val editorPagePreview: Bitmap? = null,
    val editorThumbnails: Map<String, Bitmap> = emptyMap(),
    val editorLayout: LayoutSettings = LayoutSettings(),
    val editorShowSheetPreview: Boolean = false,
    val editorSheetPreviewIndex: Int = 0,
    val editorSheetPreview: Bitmap? = null,
    val editorSheetCount: Int = 0,
    val isEditorBusy: Boolean = false,
    val savedSignature: List<List<NormPoint>> = emptyList(),

    // One-shot feedback banner / snackbar
    val snackbarMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    @Volatile
    private var approvedCerts: Map<String, String> = emptyMap()
    private var pendingCertRetryAction: (() -> Unit)? = null

    private fun buildClientForPrinter(
        printerId: String,
        host: String,
        port: Int,
        readTimeoutSeconds: Long = 60
    ) = LanHttpClientFactory.create(
        readTimeoutSeconds = readTimeoutSeconds,
        printerId = printerId,
        expectedHost = host,
        expectedPort = port,
        approvedFingerprintProvider = { id -> approvedCerts[id] }
    )

    private fun buildClientForUrl(url: String, readTimeoutSeconds: Long = 90) = run {
        val parsed = runCatching { java.net.URI(url) }.getOrNull()
        val host = parsed?.host ?: ""
        val port = parsed?.port?.takeIf { it > 0 } ?: if (parsed?.scheme == "https") 443 else 80
        val matchedId = _uiState.value.savedPrinters
            .firstOrNull { it.ipAddress.equals(host, ignoreCase = true) }?.id
            ?: _uiState.value.activePrinter?.takeIf { it.ipAddress.equals(host, ignoreCase = true) }?.id
            ?: "manual-$host"
        buildClientForPrinter(matchedId, host, port, readTimeoutSeconds)
    }

    private val store = PrinterStore(application)
    private val discovery = NsdPrinterDiscovery(application)
    private val ippClient = IppClient(
        clientForPrinter = { id, host, port -> buildClientForPrinter(id, host, port, readTimeoutSeconds = 60) }
    )
    private val esclClient = EsclClient(
        clientForUrl = { url -> buildClientForUrl(url, readTimeoutSeconds = 90) }
    )
    private val endpointProbe = EndpointProbe(
        clientForPrinter = { id, host, port -> buildClientForPrinter(id, host, port, readTimeoutSeconds = 6) },
        clientForUrl = { url -> buildClientForUrl(url, readTimeoutSeconds = 6) }
    )
    val documents = DocumentProcessor(application)
    val editorEngine = EditorEngine(application)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var discoveryJob: Job? = null
    private var printPollJob: Job? = null
    private var scanJob: Job? = null
    private var editorPreviewJob: Job? = null
    private var navigateToPrintRequest = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val openPrintEvents: SharedFlow<Unit> = navigateToPrintRequest.asSharedFlow()

    init {
        documents.cleanupStaleTempFiles()
        editorEngine.cleanupStaleTempFiles()
        viewModelScope.launch {
            store.approvedCertFingerprints.collect { map ->
                approvedCerts = map
            }
        }
        viewModelScope.launch {
            combine(
                store.savedPrinters,
                store.activePrinterId,
                store.recentItems,
                store.savedSignature
            ) { saved, activeId, recent, sig ->
                Quad(saved, activeId, recent, sig)
            }.collect { (saved, activeId, recent, sig) ->
                val resolvedActive = saved.firstOrNull { it.id == activeId } ?: saved.firstOrNull()
                val previousId = _uiState.value.activePrinter?.id
                _uiState.update {
                    it.copy(
                        savedPrinters = saved,
                        activePrinter = resolvedActive,
                        recentItems = recent,
                        savedSignature = sig
                    )
                }
                if (resolvedActive != null && resolvedActive.id != previousId) {
                    refreshActivePrinterStatus()
                }
            }
        }
    }

    private fun extractCertException(err: Throwable?): SelfSignedCertException? {
        var curr: Throwable? = err
        var depth = 0
        while (curr != null && depth < 6) {
            if (curr is SelfSignedCertException) return curr
            curr = curr.cause
            depth++
        }
        return null
    }

    private fun handleCertExceptionIfAny(err: Throwable?, retry: () -> Unit): Boolean {
        val certErr = extractCertException(err) ?: return false
        pendingCertRetryAction = retry
        _uiState.update { it.copy(pendingCertApproval = certErr.certInfo) }
        return true
    }

    fun approvePendingCertificate() {
        val pending = _uiState.value.pendingCertApproval ?: return
        val retry = pendingCertRetryAction
        pendingCertRetryAction = null
        viewModelScope.launch {
            store.approveCertFingerprint(pending.printerId, pending.sha256Fingerprint)
            approvedCerts = approvedCerts + (pending.printerId to pending.sha256Fingerprint.trim().uppercase())
            _uiState.update {
                it.copy(
                    pendingCertApproval = null,
                    snackbarMessage = "Trusted certificate for ${pending.host}"
                )
            }
            retry?.invoke()
        }
    }

    fun dismissPendingCertificate() {
        pendingCertRetryAction = null
        _uiState.update { it.copy(pendingCertApproval = null) }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    fun refreshActivePrinterStatus() {
        val printer = _uiState.value.activePrinter ?: return
        if (!printer.supportsPrint) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingStatus = true, statusError = null) }
            val result = ippClient.getPrinterStatus(printer)
            result.onSuccess { status ->
                _uiState.update { current ->
                    val defaultPaper = status.capabilities.defaultPaperSize
                    val validDuplex = if (current.printOptions.duplexMode in status.capabilities.supportedSides) {
                        current.printOptions.duplexMode
                    } else DuplexMode.NONE
                    val validColor = if (!status.capabilities.supportsColor) ColorMode.GRAYSCALE else current.printOptions.colorMode
                    current.copy(
                        printerStatus = status,
                        isRefreshingStatus = false,
                        statusError = null,
                        printOptions = current.printOptions.copy(
                            paperSize = if (current.printOptions.paperSize in status.capabilities.supportedPaperSizes) {
                                current.printOptions.paperSize
                            } else defaultPaper,
                            duplexMode = validDuplex,
                            colorMode = validColor
                        )
                    )
                }
            }.onFailure { err ->
                val isCert = handleCertExceptionIfAny(err) { refreshActivePrinterStatus() }
                _uiState.update {
                    it.copy(
                        isRefreshingStatus = false,
                        statusError = if (isCert) {
                            "Certificate approval required before connecting."
                        } else {
                            "Printer unreachable — check Wi-Fi connection and tap Refresh."
                        }
                    )
                }
            }
        }
    }

    fun startDiscovery() {
        discoveryJob?.cancel()
        _uiState.update { it.copy(isDiscovering = true, discoveredPrinters = emptyList()) }
        discoveryJob = viewModelScope.launch {
            discovery.discover().collect { list ->
                _uiState.update { it.copy(discoveredPrinters = list) }
            }
        }
    }

    fun stopDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        _uiState.update { it.copy(isDiscovering = false) }
    }

    fun selectPrinter(printer: DiscoveredPrinter) {
        viewModelScope.launch {
            store.savePrinter(printer, setAsActive = true)
            _uiState.update {
                it.copy(
                    activePrinter = printer,
                    printerStatus = null,
                    scannerCapabilities = null,
                    snackbarMessage = "Connected to ${printer.name}"
                )
            }
            refreshActivePrinterStatus()
            if (printer.supportsScan) {
                loadScannerCapabilities(printer)
            }
        }
    }

    fun removePrinter(printerId: String) {
        viewModelScope.launch {
            store.removePrinter(printerId)
            _uiState.update { it.copy(scannerCapabilities = null) }
        }
    }

    fun probeAndAddManualIp(ipInput: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProbingManualIp = true, manualProbeError = null) }
            val result = endpointProbe.probe(ipInput)
            result.onSuccess { printer ->
                store.savePrinter(printer, setAsActive = true)
                _uiState.update {
                    it.copy(
                        isProbingManualIp = false,
                        manualProbeError = null,
                        snackbarMessage = "Added ${printer.name}"
                    )
                }
                refreshActivePrinterStatus()
                if (printer.supportsScan) {
                    loadScannerCapabilities(printer)
                }
                onSuccess()
            }.onFailure { err ->
                val isCert = handleCertExceptionIfAny(err) { probeAndAddManualIp(ipInput, onSuccess) }
                _uiState.update {
                    it.copy(
                        isProbingManualIp = false,
                        manualProbeError = if (isCert) {
                            "Approve the printer's self-signed certificate to continue."
                        } else {
                            "Couldn't reach a printer at that IP address. Verify Wi-Fi and IP."
                        }
                    )
                }
            }
        }
    }

    fun importDocuments(uris: List<Uri>, openPrintScreen: Boolean = false) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingDocument = true, printError = null, activePrintJob = null) }
            documents.importUris(uris).onSuccess { doc ->
                _uiState.update {
                    it.copy(
                        printDocument = doc,
                        isLoadingDocument = false,
                        pageRangeError = null,
                        printOptions = it.printOptions.copy(
                            jobName = doc.displayName.substringBeforeLast(".").ifBlank { "PlainPrint Job" },
                            pageRangeText = "",
                            cropRect = CropRect.FULL,
                            sourceRotationDegrees = 0,
                            offsetXMm = 0f,
                            offsetYMm = 0f
                        )
                    )
                }
                if (openPrintScreen) {
                    navigateToPrintRequest.tryEmit(Unit)
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingDocument = false,
                        printError = err.message ?: "Could not open file"
                    )
                }
            }
        }
    }

    fun clearPrintDocument() {
        _uiState.update {
            it.copy(printDocument = null, printError = null, pageRangeError = null, activePrintJob = null)
        }
    }

    fun updatePrintOptions(transform: (PrintJobOptions) -> PrintJobOptions) {
        _uiState.update { current ->
            val updated = transform(current.printOptions)
            val rangeErr = current.printDocument?.let { doc ->
                when (val parsed = PageRangeParser.parse(updated.pageRangeText, doc.pageCount)) {
                    is PageRangeParser.Result.Valid -> null
                    is PageRangeParser.Result.Invalid -> parsed.message
                }
            }
            current.copy(printOptions = updated, pageRangeError = rangeErr, printError = null)
        }
    }

    fun togglePrintPageIncluded(zeroBasedIndex: Int) {
        val doc = _uiState.value.printDocument ?: return
        if (zeroBasedIndex !in 0 until doc.pageCount) return
        val current = when (val parsed = PageRangeParser.parse(_uiState.value.printOptions.pageRangeText, doc.pageCount)) {
            is PageRangeParser.Result.Valid -> parsed.zeroBasedPages.toMutableSet()
            is PageRangeParser.Result.Invalid -> (0 until doc.pageCount).toMutableSet()
        }
        if (zeroBasedIndex in current) {
            if (current.size <= 1) {
                _uiState.update { it.copy(snackbarMessage = "At least 1 page must stay selected.") }
                return
            }
            current.remove(zeroBasedIndex)
        } else {
            current.add(zeroBasedIndex)
        }
        val formatted = PageRangeParser.format(current.toList(), doc.pageCount)
        _uiState.update {
            it.copy(
                printOptions = it.printOptions.copy(pageRangeText = formatted),
                pageRangeError = null,
                printError = null
            )
        }
    }

    fun setPrintPageSelection(zeroBasedPages: List<Int>) {
        val doc = _uiState.value.printDocument ?: return
        val clean = zeroBasedPages.filter { it in 0 until doc.pageCount }.distinct().sorted()
        if (clean.isEmpty()) return
        val formatted = PageRangeParser.format(clean, doc.pageCount)
        _uiState.update {
            it.copy(
                printOptions = it.printOptions.copy(pageRangeText = formatted),
                pageRangeError = null,
                printError = null
            )
        }
    }

    fun submitPrintJob() {
        val printer = _uiState.value.activePrinter ?: run {
            _uiState.update { it.copy(printError = "Select a printer first.") }
            return
        }
        val doc = _uiState.value.printDocument ?: run {
            _uiState.update { it.copy(printError = "Pick a PDF or image to print.") }
            return
        }
        val options = _uiState.value.printOptions
        val rangeResult = PageRangeParser.parse(options.pageRangeText, doc.pageCount)
        if (rangeResult is PageRangeParser.Result.Invalid) {
            _uiState.update { it.copy(pageRangeError = rangeResult.message) }
            return
        }
        val selectedPages = (rangeResult as PageRangeParser.Result.Valid).zeroBasedPages

        printPollJob?.cancel()
        viewModelScope.launch {
            _uiState.update { it.copy(isPrinting = true, printError = null, activePrintJob = null) }

            // Always read live document-format-supported from printer capabilities before submitting
            var caps = _uiState.value.printerStatus?.capabilities
            if (caps == null || caps.supportedFormats.isEmpty()) {
                val statusRes = ippClient.getPrinterStatus(printer)
                statusRes.onSuccess { status ->
                    caps = status.capabilities
                    _uiState.update { it.copy(printerStatus = status, statusError = null) }
                }.onFailure { err ->
                    val isCert = handleCertExceptionIfAny(err) { submitPrintJob() }
                    _uiState.update {
                        it.copy(
                            isPrinting = false,
                            printError = if (isCert) {
                                "Approve the printer's certificate to print."
                            } else {
                                "Could not query printer formats. Check Wi-Fi and tap Refresh."
                            }
                        )
                    }
                    return@launch
                }
            }

            val resolvedCaps = caps ?: PrinterCapabilities()
            val targetFormat = PwgRasterEncoder.chooseDocumentFormat(resolvedCaps.supportedFormats)
            if (targetFormat == null) {
                val reported = if (resolvedCaps.supportedFormats.isEmpty()) "none reported"
                else resolvedCaps.supportedFormats.joinToString(", ")
                _uiState.update {
                    it.copy(
                        isPrinting = false,
                        printError = "This printer does not advertise PDF, PWG Raster, or JPEG. Reported formats: $reported."
                    )
                }
                return@launch
            }

            val payload = documents.buildPrintPayload(
                document = doc,
                selectedZeroBasedPages = selectedPages,
                options = options,
                capabilities = resolvedCaps,
                targetFormat = targetFormat
            ).getOrElse {
                _uiState.update {
                    it.copy(isPrinting = false, printError = "Could not prepare the document for printing. Try a smaller file or Fit mode.")
                }
                return@launch
            }

            val sendOptions = options.copy(documentFormat = payload.documentFormat)
            val result = try {
                val bytes = payload.file.readBytes()
                ippClient.printJob(printer, bytes, sendOptions)
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                if (payload.isTemporary) {
                    documents.deleteTempFile(payload.file)
                }
            }

            result.onSuccess { initialJob ->
                _uiState.update { it.copy(isPrinting = false, activePrintJob = initialJob) }
                store.addRecentItem(
                    RecentActivityItem(
                        id = UUID.randomUUID().toString(),
                        title = doc.displayName,
                        subtitle = "${selectedPages.size} page(s) · ${options.copies}× · ${options.colorMode.displayName}",
                        type = RecentItemType.PRINT,
                        timestampMs = System.currentTimeMillis(),
                        localUri = null
                    )
                )
                if (initialJob.jobId > 0 || !initialJob.jobUri.isNullOrBlank()) {
                    pollPrintJob(printer, initialJob)
                }
            }.onFailure { err ->
                val isCert = handleCertExceptionIfAny(err) { submitPrintJob() }
                val msg = if (isCert) {
                    "Approve the printer's certificate to print."
                } else if (err is com.plainprint.core.ipp.IppException) {
                    err.message ?: "Printer rejected the job."
                } else {
                    "Could not send job to printer. Check Wi-Fi and try again."
                }
                _uiState.update {
                    it.copy(
                        isPrinting = false,
                        printError = msg
                    )
                }
            }
        }
    }

    private fun pollPrintJob(printer: DiscoveredPrinter, initial: PrintJobStatus) {
        printPollJob = viewModelScope.launch {
            var current = initial
            repeat(40) {
                if (current.isTerminal) return@launch
                delay(2000)
                ippClient.getJobStatus(printer, current.jobId, current.jobUri)
                    .onSuccess { updated ->
                        current = updated
                        _uiState.update { it.copy(activePrintJob = updated) }
                    }
                    .onFailure {
                        return@launch
                    }
            }
        }
    }

    fun cancelActivePrintJob() {
        val printer = _uiState.value.activePrinter ?: return
        val job = _uiState.value.activePrintJob ?: return
        printPollJob?.cancel()
        viewModelScope.launch {
            ippClient.cancelJob(printer, job.jobId, job.jobUri)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            activePrintJob = job.copy(
                                state = JobState.CANCELED,
                                stateMessage = "Job cancelled"
                            ),
                            snackbarMessage = "Print job cancelled"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Could not cancel job") }
                }
        }
    }

    // --- Scanning ---

    fun loadScannerCapabilities(printerOverride: DiscoveredPrinter? = null) {
        val printer = printerOverride ?: _uiState.value.activePrinter ?: return
        val esclUrl = printer.esclBaseUrl ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingScannerCaps = true, scanError = null) }
            esclClient.getCapabilities(esclUrl)
                .onSuccess { caps ->
                    _uiState.update { current ->
                        val source = if (current.scanOptions.source == ScanSource.ADF && caps.supportsAdf) {
                            ScanSource.ADF
                        } else if (caps.supportsPlaten) {
                            ScanSource.PLATEN
                        } else {
                            ScanSource.ADF
                        }
                        val validRes = caps.availableResolutions(source)
                        val chosenRes = if (current.scanOptions.resolutionDpi in validRes) {
                            current.scanOptions.resolutionDpi
                        } else if (300 in validRes) 300 else validRes.first()

                        val validColors = caps.availableColorModes(source)
                        val chosenColor = if (current.scanOptions.colorMode in validColors) {
                            current.scanOptions.colorMode
                        } else validColors.first()

                        current.copy(
                            scannerCapabilities = caps,
                            isLoadingScannerCaps = false,
                            scanOptions = current.scanOptions.copy(
                                source = source,
                                resolutionDpi = chosenRes,
                                colorMode = chosenColor
                            )
                        )
                    }
                }
                .onFailure { err ->
                    val isCert = handleCertExceptionIfAny(err) { loadScannerCapabilities(printer) }
                    _uiState.update {
                        it.copy(
                            isLoadingScannerCaps = false,
                            scanError = if (isCert) {
                                "Approve the scanner's certificate before connecting."
                            } else {
                                "Could not read scanner settings. Check that the printer is awake and on the same Wi-Fi, then tap Retry."
                            }
                        )
                    }
                }
        }
    }

    fun updateScanOptions(transform: (ScanJobOptions) -> ScanJobOptions) {
        _uiState.update { it.copy(scanOptions = transform(it.scanOptions), scanError = null) }
    }

    fun startScan(appendToExisting: Boolean = false) {
        val printer = _uiState.value.activePrinter ?: run {
            _uiState.update { it.copy(scanError = "Select a printer first.") }
            return
        }
        val esclUrl = printer.esclBaseUrl ?: run {
            _uiState.update { it.copy(scanError = "No eSCL scanner endpoint found for this printer.") }
            return
        }

        val options = _uiState.value.scanOptions.copy(format = ScanOutputFormat.JPEG)
        val version = _uiState.value.scannerCapabilities?.version ?: "2.0"

        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScanning = true,
                    scanError = null,
                    scanStatusMessage = if (options.source == ScanSource.ADF) {
                        "Feeding pages from ADF…"
                    } else {
                        "Scanning flatbed…"
                    },
                    scannedPages = if (appendToExisting) it.scannedPages else emptyList()
                )
            }

            esclClient.scan(esclUrl, options, version).collect { event ->
                when (event) {
                    is ScanEvent.Started -> {
                        _uiState.update { it.copy(activeScanJobUri = event.jobUri) }
                    }
                    is ScanEvent.PageReceived -> {
                        _uiState.update { current ->
                            val nextIndex = current.scannedPages.size + 1
                            val updated = current.scannedPages + event.page.copy(pageNumber = nextIndex)
                            current.copy(
                                scannedPages = updated,
                                scanStatusMessage = "Received page ${updated.size}…"
                            )
                        }
                    }
                    is ScanEvent.Completed -> {
                        _uiState.update { current ->
                            val total = current.scannedPages.size
                            current.copy(
                                isScanning = false,
                                activeScanJobUri = null,
                                scanStatusMessage = if (total > 0) "Scanned $total page(s)" else "No pages scanned"
                            )
                        }
                    }
                    ScanEvent.Cancelled -> {
                        _uiState.update {
                            it.copy(
                                isScanning = false,
                                activeScanJobUri = null,
                                scanStatusMessage = "Scan cancelled"
                            )
                        }
                    }
                    is ScanEvent.Error -> {
                        val isCert = handleCertExceptionIfAny(event.cause) { startScan(appendToExisting) }
                        _uiState.update {
                            it.copy(
                                isScanning = false,
                                activeScanJobUri = null,
                                scanError = if (isCert) {
                                    "Approve the scanner's certificate to scan."
                                } else {
                                    event.message
                                },
                                scanStatusMessage = null
                            )
                        }
                    }
                }
            }
        }
    }

    fun cancelScan() {
        val jobUri = _uiState.value.activeScanJobUri
        scanJob?.cancel()
        scanJob = null
        _uiState.update {
            it.copy(
                isScanning = false,
                activeScanJobUri = null,
                scanStatusMessage = "Scan cancelled"
            )
        }
        if (jobUri != null) {
            viewModelScope.launch { esclClient.cancelScanJob(jobUri) }
        }
    }

    fun rotateScannedPage(index: Int) {
        _uiState.update { current ->
            val pages = current.scannedPages.toMutableList()
            if (index in pages.indices) {
                val p = pages[index]
                pages[index] = p.copy(rotationDegrees = (p.rotationDegrees + 90) % 360)
            }
            current.copy(scannedPages = pages)
        }
    }

    fun removeScannedPage(index: Int) {
        _uiState.update { current ->
            val pages = current.scannedPages.toMutableList()
            if (index in pages.indices) {
                pages.removeAt(index)
            }
            current.copy(
                scannedPages = pages.mapIndexed { i, p -> p.copy(pageNumber = i + 1) }
            )
        }
    }

    fun clearScannedPages() {
        _uiState.update {
            it.copy(
                scannedPages = emptyList(),
                scanStatusMessage = null,
                scanError = null,
                lastSavedScan = null
            )
        }
    }

    fun setScanFolder(treeUri: Uri?) {
        if (treeUri == null) {
            _uiState.update { it.copy(scanFolderTreeUri = null, scanFolderLabel = "Downloads/PlainPrint") }
            return
        }
        val label = documents.queryFolderName(treeUri)
        _uiState.update { it.copy(scanFolderTreeUri = treeUri, scanFolderLabel = label) }
    }

    fun dismissSavedScanBanner() {
        _uiState.update { it.copy(lastSavedScan = null) }
    }

    fun saveScans(options: ScanSaveOptions) {
        val pages = _uiState.value.scannedPages
        if (pages.isEmpty()) return
        val resolved = options.copy(
            folderTreeUri = options.folderTreeUri ?: _uiState.value.scanFolderTreeUri,
            folderLabel = if (options.folderTreeUri != null) options.folderLabel else _uiState.value.scanFolderLabel
        )
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingScan = true, lastSavedScan = null, scanError = null) }
            documents.saveScans(pages, resolved)
                .onSuccess { saved ->
                    store.addRecentItem(
                        RecentActivityItem(
                            id = UUID.randomUUID().toString(),
                            title = resolved.fileName.ifBlank { "Scan (${saved.count})" },
                            subtitle = "${pages.size} page(s) · ${resolved.format.displayName} · ${saved.locationLabel}",
                            type = RecentItemType.SCAN,
                            timestampMs = System.currentTimeMillis(),
                            localUri = saved.primaryUri?.toString()
                        )
                    )
                    _uiState.update {
                        it.copy(
                            isSavingScan = false,
                            lastSavedScan = saved,
                            snackbarMessage = "Saved ${saved.count} ${resolved.format.displayName} file(s) to ${saved.locationLabel}"
                        )
                    }
                }
                .onFailure {
                    _uiState.update {
                        it.copy(
                            isSavingScan = false,
                            snackbarMessage = "Could not save scan. Try another folder or format."
                        )
                    }
                }
        }
    }

    fun shareScans(options: ScanSaveOptions) {
        val pages = _uiState.value.scannedPages
        if (pages.isEmpty()) return
        viewModelScope.launch {
            documents.shareScans(pages, options)
                .onFailure {
                    _uiState.update { it.copy(snackbarMessage = "Could not prepare scan to share.") }
                }
        }
    }

    fun openLastSavedScan() {
        val saved = _uiState.value.lastSavedScan ?: return
        val uri = saved.primaryUri ?: return
        documents.openSavedUri(uri, saved.primaryMimeType)
            .onFailure {
                _uiState.update { it.copy(snackbarMessage = "No app found to open this file.") }
            }
    }

    fun printScannedPages(onReadyToPrint: () -> Unit) {
        val pages = _uiState.value.scannedPages
        if (pages.isEmpty()) return
        viewModelScope.launch {
            documents.prepareFromScannedPages(pages, "Copy_${System.currentTimeMillis() / 1000}")
                .onSuccess { doc ->
                    _uiState.update {
                        it.copy(
                            printDocument = doc,
                            printError = null,
                            pageRangeError = null,
                            activePrintJob = null,
                            printOptions = it.printOptions.copy(
                                jobName = doc.displayName.substringBeforeLast("."),
                                pageRangeText = "",
                                cropRect = CropRect.FULL,
                                sourceRotationDegrees = 0,
                                offsetXMm = 0f,
                                offsetYMm = 0f
                            )
                        )
                    }
                    onReadyToPrint()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Failed to prepare scan for printing") }
                }
        }
    }

    // --- Phase 2: In-App Print-Prep & Scan-Cleanup Editor ---

    fun openEditorFromUris(uris: List<Uri>, append: Boolean = false, onOpened: () -> Unit = {}) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isEditorBusy = true) }
            editorEngine.importFromUris(uris)
                .onSuccess { newPages ->
                    loadIntoEditor(
                        newPages = newPages,
                        append = append,
                        title = if (append) _uiState.value.editorDocTitle else "Prepared_${System.currentTimeMillis() / 1000}"
                    )
                    onOpened()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isEditorBusy = false,
                            snackbarMessage = err.message ?: "Failed to load pages into editor"
                        )
                    }
                }
        }
    }

    fun openEditorFromPrintDocument(onOpened: () -> Unit) {
        val doc = _uiState.value.printDocument ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isEditorBusy = true) }
            editorEngine.importFromFile(doc.file, doc.isPdf)
                .onSuccess { pages ->
                    loadIntoEditor(
                        newPages = pages,
                        append = false,
                        title = doc.displayName.substringBeforeLast(".").ifBlank { "Document" }
                    )
                    onOpened()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isEditorBusy = false,
                            snackbarMessage = err.message ?: "Failed to open editor"
                        )
                    }
                }
        }
    }

    fun openEditorFromScannedPages(onOpened: () -> Unit) {
        val scans = _uiState.value.scannedPages
        if (scans.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isEditorBusy = true) }
            editorEngine.importFromScannedPages(scans)
                .onSuccess { pages ->
                    loadIntoEditor(
                        newPages = pages,
                        append = false,
                        title = "Scan_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())}"
                    )
                    onOpened()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isEditorBusy = false,
                            snackbarMessage = err.message ?: "Failed to open scanned pages"
                        )
                    }
                }
        }
    }

    private suspend fun loadIntoEditor(
        newPages: List<EditablePage>,
        append: Boolean,
        title: String
    ) {
        val combined = if (append) _uiState.value.editorPages + newPages else newPages
        val selectedIdx = if (append) (_uiState.value.editorPages.size).coerceAtMost(combined.lastIndex) else 0
        val newThumbs = _uiState.value.editorThumbnails.toMutableMap()
        if (!append) newThumbs.clear()
        newPages.forEach { p ->
            editorEngine.renderPageThumbnail(p)?.let { bmp -> newThumbs[p.id] = bmp }
        }
        val paper = _uiState.value.printOptions.paperSize
        val layout = _uiState.value.editorLayout
        val sheetCount = editorEngine.countSheets(combined, paper, layout)

        _uiState.update {
            it.copy(
                editorPages = combined,
                editorDocTitle = title,
                selectedEditorPageIndex = selectedIdx.coerceAtLeast(0),
                editorThumbnails = newThumbs,
                editorSheetCount = sheetCount,
                editorSheetPreviewIndex = 0,
                isEditorBusy = false
            )
        }
        refreshEditorPreview()
    }

    fun selectEditorPage(index: Int) {
        val pages = _uiState.value.editorPages
        if (index !in pages.indices) return
        _uiState.update { it.copy(selectedEditorPageIndex = index, editorShowSheetPreview = false) }
        refreshEditorPreview()
    }

    fun moveEditorPage(fromIndex: Int, toIndex: Int) {
        val pages = _uiState.value.editorPages.toMutableList()
        if (fromIndex !in pages.indices || toIndex !in pages.indices || fromIndex == toIndex) return
        val item = pages.removeAt(fromIndex)
        pages.add(toIndex, item)
        val currentSelected = _uiState.value.selectedEditorPageIndex
        val newSelected = when (currentSelected) {
            fromIndex -> toIndex
            in (minOf(fromIndex, toIndex)..maxOf(fromIndex, toIndex)) -> {
                if (fromIndex < toIndex) currentSelected - 1 else currentSelected + 1
            }
            else -> currentSelected
        }
        _uiState.update {
            it.copy(editorPages = pages, selectedEditorPageIndex = newSelected)
        }
        if (_uiState.value.editorShowSheetPreview) {
            refreshEditorPreview()
        }
    }

    fun duplicateEditorPage(index: Int) {
        val pages = _uiState.value.editorPages.toMutableList()
        if (index !in pages.indices) return
        val original = pages[index]
        val copy = original.copy(
            id = UUID.randomUUID().toString(),
            sourceLabel = "${original.sourceLabel} (Copy)"
        )
        pages.add(index + 1, copy)
        val thumbs = _uiState.value.editorThumbnails.toMutableMap()
        thumbs[original.id]?.let { thumbs[copy.id] = it }
        val sheetCount = editorEngine.countSheets(pages, _uiState.value.printOptions.paperSize, _uiState.value.editorLayout)
        _uiState.update {
            it.copy(
                editorPages = pages,
                selectedEditorPageIndex = index + 1,
                editorThumbnails = thumbs,
                editorSheetCount = sheetCount
            )
        }
        refreshEditorPreview()
    }

    fun deleteEditorPage(index: Int) {
        val pages = _uiState.value.editorPages.toMutableList()
        if (index !in pages.indices) return
        val removed = pages.removeAt(index)
        val thumbs = _uiState.value.editorThumbnails.toMutableMap().apply { remove(removed.id) }
        val nextIdx = if (pages.isEmpty()) 0 else index.coerceAtMost(pages.lastIndex)
        val sheetCount = editorEngine.countSheets(pages, _uiState.value.printOptions.paperSize, _uiState.value.editorLayout)
        _uiState.update {
            it.copy(
                editorPages = pages,
                selectedEditorPageIndex = nextIdx,
                editorThumbnails = thumbs,
                editorSheetCount = sheetCount,
                editorPagePreview = if (pages.isEmpty()) null else it.editorPagePreview,
                editorSheetPreview = if (pages.isEmpty()) null else it.editorSheetPreview
            )
        }
        if (pages.isNotEmpty()) refreshEditorPreview()
    }

    fun clearEditorPages() {
        _uiState.update {
            it.copy(
                editorPages = emptyList(),
                selectedEditorPageIndex = 0,
                editorPagePreview = null,
                editorSheetPreview = null,
                editorThumbnails = emptyMap(),
                editorSheetCount = 0
            )
        }
    }

    fun rotateSelectedEditorPage() {
        updateSelectedEditorPage { page ->
            page.copy(
                adjustments = page.adjustments.copy(
                    rotationDegrees = (page.adjustments.rotationDegrees + 90) % 360
                )
            )
        }
    }

    fun updateSelectedPageCrop(crop: CropRect) {
        updateSelectedEditorPage { page ->
            page.copy(adjustments = page.adjustments.copy(crop = crop.normalized()))
        }
    }

    fun autoTrimSelectedPage() {
        val idx = _uiState.value.selectedEditorPageIndex
        val page = _uiState.value.editorPages.getOrNull(idx) ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isEditorBusy = true) }
            val detected = editorEngine.autoDetectCrop(page)
            _uiState.update { it.copy(isEditorBusy = false) }
            updateSelectedPageCrop(detected)
            if (detected.isFullPage) {
                _uiState.update { it.copy(snackbarMessage = "No extra margins detected") }
            }
        }
    }

    fun updateSelectedPageFilter(filter: CleanupFilter) {
        updateSelectedEditorPage { page ->
            page.copy(adjustments = page.adjustments.copy(filter = filter))
        }
    }

    fun updateSelectedPageTone(brightness: Float, contrast: Float) {
        updateSelectedEditorPage { page ->
            page.copy(
                adjustments = page.adjustments.copy(
                    brightness = brightness.coerceIn(-0.5f, 0.5f),
                    contrast = contrast.coerceIn(0.2f, 2.0f)
                )
            )
        }
    }

    fun resetSelectedPageAdjustments() {
        updateSelectedEditorPage { page ->
            page.copy(adjustments = PageAdjustments())
        }
    }

    fun applyFilterToAllPages(filter: CleanupFilter) {
        val currentPages = _uiState.value.editorPages
        if (currentPages.isEmpty()) return
        val updated = currentPages.map { p ->
            p.copy(adjustments = p.adjustments.copy(filter = filter))
        }
        _uiState.update {
            it.copy(
                editorPages = updated,
                snackbarMessage = "Applied ${filter.displayName} to all ${updated.size} page(s)"
            )
        }
        refreshEditorPreview(refreshAllThumbs = true)
    }

    fun addRedactionBox(rect: CropRect) {
        val box = AnnotationItem.RedactionBox(
            id = UUID.randomUUID().toString(),
            rect = rect.normalized(0.02f)
        )
        updateSelectedEditorPage { page ->
            page.copy(annotations = page.annotations + box)
        }
    }

    fun addTextStamp(text: String, colorArgb: Int = 0xFF0F172A.toInt()) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val stamp = AnnotationItem.TextStamp(
            id = UUID.randomUUID().toString(),
            text = clean,
            x = 0.5f,
            y = 0.84f,
            colorArgb = colorArgb
        )
        updateSelectedEditorPage { page ->
            page.copy(annotations = page.annotations + stamp)
        }
    }

    fun addSignatureToSelectedPage(
        strokes: List<List<NormPoint>>,
        saveAsDefault: Boolean = true
    ) {
        if (strokes.isEmpty()) return
        if (saveAsDefault) {
            viewModelScope.launch { store.saveSignature(strokes) }
        }
        val sig = AnnotationItem.SignatureOverlay(
            id = UUID.randomUUID().toString(),
            strokes = strokes,
            bounds = CropRect(0.56f, 0.74f, 0.92f, 0.90f)
        )
        updateSelectedEditorPage { page ->
            page.copy(annotations = page.annotations + sig)
        }
    }

    fun stampSavedSignature() {
        val sig = _uiState.value.savedSignature
        if (sig.isEmpty()) return
        addSignatureToSelectedPage(sig, saveAsDefault = false)
    }

    fun moveAnnotation(annotationId: String, dxNorm: Float, dyNorm: Float) {
        updateSelectedEditorPage { page ->
            val updated = page.annotations.map { item ->
                if (item.id != annotationId) item
                else when (item) {
                    is AnnotationItem.TextStamp -> item.copy(
                        x = (item.x + dxNorm).coerceIn(0.1f, 0.9f),
                        y = (item.y + dyNorm).coerceIn(0.06f, 0.94f)
                    )
                    is AnnotationItem.RedactionBox -> {
                        val w = item.rect.width
                        val h = item.rect.height
                        val nl = (item.rect.left + dxNorm).coerceIn(0f, 1f - w)
                        val nt = (item.rect.top + dyNorm).coerceIn(0f, 1f - h)
                        item.copy(rect = CropRect(nl, nt, nl + w, nt + h))
                    }
                    is AnnotationItem.SignatureOverlay -> {
                        val w = item.bounds.width
                        val h = item.bounds.height
                        val nl = (item.bounds.left + dxNorm).coerceIn(0f, 1f - w)
                        val nt = (item.bounds.top + dyNorm).coerceIn(0f, 1f - h)
                        item.copy(bounds = CropRect(nl, nt, nl + w, nt + h))
                    }
                }
            }
            page.copy(annotations = updated)
        }
    }

    fun deleteAnnotation(annotationId: String) {
        updateSelectedEditorPage { page ->
            page.copy(annotations = page.annotations.filterNot { it.id == annotationId })
        }
    }

    fun updateEditorLayout(transform: (LayoutSettings) -> LayoutSettings) {
        _uiState.update { current ->
            val nextLayout = transform(current.editorLayout)
            val sheetCount = editorEngine.countSheets(
                current.editorPages,
                current.printOptions.paperSize,
                nextLayout
            )
            current.copy(
                editorLayout = nextLayout,
                editorSheetCount = sheetCount,
                editorSheetPreviewIndex = current.editorSheetPreviewIndex.coerceIn(0, (sheetCount - 1).coerceAtLeast(0))
            )
        }
        if (_uiState.value.editorShowSheetPreview) {
            refreshEditorPreview()
        }
    }

    fun setEditorSheetPreviewMode(showSheet: Boolean) {
        _uiState.update { it.copy(editorShowSheetPreview = showSheet) }
        refreshEditorPreview()
    }

    fun selectEditorSheetIndex(index: Int) {
        val maxIdx = (_uiState.value.editorSheetCount - 1).coerceAtLeast(0)
        _uiState.update { it.copy(editorSheetPreviewIndex = index.coerceIn(0, maxIdx)) }
        refreshEditorPreview()
    }

    private fun updateSelectedEditorPage(transform: (EditablePage) -> EditablePage) {
        val idx = _uiState.value.selectedEditorPageIndex
        val pages = _uiState.value.editorPages.toMutableList()
        val current = pages.getOrNull(idx) ?: return
        val updatedPage = transform(current)
        pages[idx] = updatedPage
        val sheetCount = editorEngine.countSheets(
            pages,
            _uiState.value.printOptions.paperSize,
            _uiState.value.editorLayout
        )
        _uiState.update {
            it.copy(editorPages = pages, editorSheetCount = sheetCount)
        }
        refreshEditorPreview()
    }

    private fun refreshEditorPreview(refreshAllThumbs: Boolean = false) {
        editorPreviewJob?.cancel()
        editorPreviewJob = viewModelScope.launch {
            val snapshot = _uiState.value
            val pages = snapshot.editorPages
            if (pages.isEmpty()) return@launch
            val idx = snapshot.selectedEditorPageIndex.coerceIn(0, pages.lastIndex)
            val selectedPage = pages[idx]

            val pagePreview = editorEngine.renderPagePreview(selectedPage, maxDim = 1100)
            val updatedThumbs = snapshot.editorThumbnails.toMutableMap()
            if (refreshAllThumbs) {
                pages.forEach { p ->
                    editorEngine.renderPageThumbnail(p)?.let { bmp -> updatedThumbs[p.id] = bmp }
                }
            } else {
                editorEngine.renderPageThumbnail(selectedPage)?.let { bmp -> updatedThumbs[selectedPage.id] = bmp }
            }

            val sheetPreview = if (snapshot.editorShowSheetPreview) {
                editorEngine.renderSheetPreview(
                    pages = pages,
                    paperSize = snapshot.printOptions.paperSize,
                    layoutSettings = snapshot.editorLayout,
                    sheetIndex = snapshot.editorSheetPreviewIndex
                )
            } else {
                snapshot.editorSheetPreview
            }

            _uiState.update {
                it.copy(
                    editorPagePreview = pagePreview,
                    editorThumbnails = updatedThumbs,
                    editorSheetPreview = sheetPreview
                )
            }
        }
    }

    fun exportEditorToDownloadsPdf() {
        val snapshot = _uiState.value
        if (snapshot.editorPages.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isEditorBusy = true) }
            editorEngine.exportComposedPdfFile(
                pages = snapshot.editorPages,
                paperSize = snapshot.printOptions.paperSize,
                layoutSettings = snapshot.editorLayout,
                baseName = snapshot.editorDocTitle
            ).onSuccess { pdfFile ->
                documents.saveToPublicDownloads(pdfFile, "application/pdf")
                    .onSuccess {
                        store.addRecentItem(
                            RecentActivityItem(
                                id = UUID.randomUUID().toString(),
                                title = pdfFile.name,
                                subtitle = "${snapshot.editorSheetCount} sheet(s) · ${snapshot.editorLayout.preset.shortLabel} · Downloads/PlainPrint",
                                type = RecentItemType.SCAN,
                                timestampMs = System.currentTimeMillis(),
                                localUri = documents.shareableUriForFile(pdfFile).toString()
                            )
                        )
                        _uiState.update {
                            it.copy(
                                isEditorBusy = false,
                                snackbarMessage = "Saved ${pdfFile.name} to Downloads/PlainPrint"
                            )
                        }
                    }
                    .onFailure { err ->
                        _uiState.update {
                            it.copy(isEditorBusy = false, snackbarMessage = err.message ?: "Save failed")
                        }
                    }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isEditorBusy = false, snackbarMessage = err.message ?: "Export failed")
                }
            }
        }
    }

    fun shareEditorPdf() {
        val snapshot = _uiState.value
        if (snapshot.editorPages.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isEditorBusy = true) }
            editorEngine.exportComposedPdfFile(
                pages = snapshot.editorPages,
                paperSize = snapshot.printOptions.paperSize,
                layoutSettings = snapshot.editorLayout,
                baseName = snapshot.editorDocTitle
            ).onSuccess { pdfFile ->
                _uiState.update { it.copy(isEditorBusy = false) }
                documents.shareFile(pdfFile, "application/pdf", "Share Prepared PDF")
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isEditorBusy = false, snackbarMessage = err.message ?: "Share failed")
                }
            }
        }
    }

    fun applyEditorToPrint(onReadyToPrint: () -> Unit) {
        val snapshot = _uiState.value
        if (snapshot.editorPages.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isEditorBusy = true) }
            val pdfResult = editorEngine.exportComposedPdfFile(
                pages = snapshot.editorPages,
                paperSize = snapshot.printOptions.paperSize,
                layoutSettings = snapshot.editorLayout,
                baseName = snapshot.editorDocTitle
            )
            val pdfFile = pdfResult.getOrElse { err ->
                _uiState.update {
                    it.copy(isEditorBusy = false, snackbarMessage = err.message ?: "Could not prepare PDF")
                }
                return@launch
            }
            documents.prepareFromPdfFile(pdfFile, "${snapshot.editorDocTitle}.pdf")
                .onSuccess { doc ->
                    _uiState.update {
                        it.copy(
                            isEditorBusy = false,
                            printDocument = doc,
                            printError = null,
                            pageRangeError = null,
                            activePrintJob = null,
                            printOptions = it.printOptions.copy(
                                jobName = snapshot.editorDocTitle,
                                pageRangeText = ""
                            )
                        )
                    }
                    onReadyToPrint()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isEditorBusy = false, snackbarMessage = err.message ?: "Failed to load print job")
                    }
                }
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    override fun onCleared() {
        discoveryJob?.cancel()
        printPollJob?.cancel()
        scanJob?.cancel()
        editorPreviewJob?.cancel()
        super.onCleared()
    }
}
