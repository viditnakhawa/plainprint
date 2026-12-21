package com.plainprint.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.plainprint.app.data.PrinterStore
import com.plainprint.app.data.RecentActivityItem
import com.plainprint.app.data.RecentItemType
import com.plainprint.app.discovery.NsdPrinterDiscovery
import com.plainprint.app.documents.DocumentProcessor
import com.plainprint.app.documents.PreparedDocument
import com.plainprint.core.escl.EsclClient
import com.plainprint.core.ipp.IppClient
import com.plainprint.core.model.*
import com.plainprint.core.net.EndpointProbe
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

    // One-shot feedback banner / snackbar
    val snackbarMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val store = PrinterStore(application)
    private val discovery = NsdPrinterDiscovery(application)
    private val ippClient = IppClient()
    private val esclClient = EsclClient()
    private val endpointProbe = EndpointProbe()
    val documents = DocumentProcessor(application)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var discoveryJob: Job? = null
    private var printPollJob: Job? = null
    private var scanJob: Job? = null
    private var navigateToPrintRequest = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val openPrintEvents: SharedFlow<Unit> = navigateToPrintRequest.asSharedFlow()

    init {
        viewModelScope.launch {
            combine(
                store.savedPrinters,
                store.activePrinterId,
                store.recentItems
            ) { saved, activeId, recent ->
                Triple(saved, activeId, recent)
            }.collect { (saved, activeId, recent) ->
                val resolvedActive = saved.firstOrNull { it.id == activeId } ?: saved.firstOrNull()
                val previousId = _uiState.value.activePrinter?.id
                _uiState.update {
                    it.copy(
                        savedPrinters = saved,
                        activePrinter = resolvedActive,
                        recentItems = recent
                    )
                }
                if (resolvedActive != null && resolvedActive.id != previousId) {
                    refreshActivePrinterStatus()
                }
            }
        }
    }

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
                _uiState.update {
                    it.copy(
                        isRefreshingStatus = false,
                        statusError = err.message ?: "Printer unreachable — check Wi-Fi connection."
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
                _uiState.update {
                    it.copy(
                        isProbingManualIp = false,
                        manualProbeError = err.message ?: "Could not reach printer"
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
                            pageRangeText = ""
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
            val pdfBytes = documents.buildPrintablePdfBytes(
                document = doc,
                selectedZeroBasedPages = selectedPages,
                paperSize = options.paperSize,
                grayscale = options.colorMode == ColorMode.GRAYSCALE
            ).getOrElse { err ->
                _uiState.update { it.copy(isPrinting = false, printError = err.message ?: "Failed to prepare file") }
                return@launch
            }

            val sendOptions = options.copy(documentFormat = "application/pdf")
            val result = ippClient.printJob(printer, pdfBytes, sendOptions)
            result.onSuccess { initialJob ->
                _uiState.update { it.copy(isPrinting = false, activePrintJob = initialJob) }
                store.addRecentItem(
                    RecentActivityItem(
                        id = UUID.randomUUID().toString(),
                        title = doc.displayName,
                        subtitle = "${selectedPages.size} page(s) · ${options.copies}× · ${options.colorMode.displayName}",
                        type = RecentItemType.PRINT,
                        timestampMs = System.currentTimeMillis(),
                        localUri = documents.shareableUriForFile(doc.file).toString()
                    )
                )
                if (initialJob.jobId > 0 || !initialJob.jobUri.isNullOrBlank()) {
                    pollPrintJob(printer, initialJob)
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isPrinting = false,
                        printError = err.message ?: "Print job failed"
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
                    _uiState.update {
                        it.copy(
                            isLoadingScannerCaps = false,
                            scanError = err.message ?: "Could not read scanner capabilities"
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
                        _uiState.update {
                            it.copy(
                                isScanning = false,
                                activeScanJobUri = null,
                                scanError = event.message,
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
        _uiState.update { it.copy(scannedPages = emptyList(), scanStatusMessage = null, scanError = null) }
    }

    fun saveScansAsPdf() {
        val pages = _uiState.value.scannedPages
        if (pages.isEmpty()) return
        viewModelScope.launch {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            runCatching {
                val pdfFile = documents.buildPdfFromScannedPages(pages, "Scan_$stamp")
                documents.saveToPublicDownloads(pdfFile, "application/pdf").getOrThrow()
                pdfFile
            }.onSuccess { pdfFile ->
                store.addRecentItem(
                    RecentActivityItem(
                        id = UUID.randomUUID().toString(),
                        title = pdfFile.name,
                        subtitle = "${pages.size} scanned page(s) · Saved to Downloads/PlainPrint",
                        type = RecentItemType.SCAN,
                        timestampMs = System.currentTimeMillis(),
                        localUri = documents.shareableUriForFile(pdfFile).toString()
                    )
                )
                _uiState.update { it.copy(snackbarMessage = "Saved ${pdfFile.name} to Downloads/PlainPrint") }
            }.onFailure { err ->
                _uiState.update { it.copy(snackbarMessage = err.message ?: "Save failed") }
            }
        }
    }

    fun saveScansAsImages() {
        val pages = _uiState.value.scannedPages
        if (pages.isEmpty()) return
        viewModelScope.launch {
            documents.saveScannedImagesToPublic(pages)
                .onSuccess { count ->
                    _uiState.update { it.copy(snackbarMessage = "Saved $count image(s) to Downloads/PlainPrint") }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Save failed") }
                }
        }
    }

    fun shareScansAsPdf() {
        val pages = _uiState.value.scannedPages
        if (pages.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                documents.buildPdfFromScannedPages(pages)
            }.onSuccess { pdfFile ->
                documents.shareFile(pdfFile, "application/pdf", "Share Scanned PDF")
            }.onFailure { err ->
                _uiState.update { it.copy(snackbarMessage = err.message ?: "Share failed") }
            }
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
                                pageRangeText = ""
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

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    override fun onCleared() {
        discoveryJob?.cancel()
        printPollJob?.cancel()
        scanJob?.cancel()
        super.onCleared()
    }
}
