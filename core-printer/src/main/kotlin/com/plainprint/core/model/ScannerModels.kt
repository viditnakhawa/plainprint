package com.plainprint.core.model

enum class ScanSource(val esclValue: String, val displayName: String) {
    PLATEN("Platen", "Flatbed Glass"),
    ADF("Feeder", "ADF Feeder")
}

enum class ScanColorMode(val esclValue: String, val displayName: String) {
    COLOR("RGB24", "Color"),
    GRAYSCALE("Grayscale8", "Grayscale"),
    BLACK_AND_WHITE("BlackAndWhite1", "B&W")
}

enum class ScanOutputFormat(val mimeType: String, val extension: String, val displayName: String) {
    PDF("application/pdf", "pdf", "PDF"),
    JPEG("image/jpeg", "jpg", "JPEG"),
    PNG("image/png", "png", "PNG")
}

data class ScanSourceCapabilities(
    val supportedResolutionsDpi: List<Int>,
    val supportedColorModes: List<ScanColorMode>,
    val supportedFormats: List<String>,
    val maxWidthPx300Dpi: Int,
    val maxHeightPx300Dpi: Int,
    val maxOpticalXRes: Int,
    val maxOpticalYRes: Int
)

data class ScannerCapabilities(
    val version: String,
    val makeAndModel: String?,
    val platen: ScanSourceCapabilities?,
    val adfSimplex: ScanSourceCapabilities?,
    val adfDuplex: Boolean = false
) {
    val supportsAdf: Boolean get() = adfSimplex != null
    val supportsPlaten: Boolean get() = platen != null

    fun capabilitiesFor(source: ScanSource): ScanSourceCapabilities? = when (source) {
        ScanSource.PLATEN -> platen
        ScanSource.ADF -> adfSimplex
    }

    fun availableResolutions(source: ScanSource): List<Int> {
        val raw = capabilitiesFor(source)?.supportedResolutionsDpi
        return if (!raw.isNullOrEmpty()) raw.distinct().sorted() else listOf(150, 200, 300, 600)
    }

    fun availableColorModes(source: ScanSource): List<ScanColorMode> {
        val raw = capabilitiesFor(source)?.supportedColorModes
        return if (!raw.isNullOrEmpty()) raw.distinct() else listOf(ScanColorMode.COLOR, ScanColorMode.GRAYSCALE)
    }
}

enum class ScannerState {
    IDLE,
    PROCESSING,
    TESTING,
    STOPPED,
    UNKNOWN
}

data class ScannerStatus(
    val state: ScannerState,
    val adfState: String? = null
)

data class ScanJobOptions(
    val source: ScanSource = ScanSource.PLATEN,
    val colorMode: ScanColorMode = ScanColorMode.COLOR,
    val resolutionDpi: Int = 300,
    val format: ScanOutputFormat = ScanOutputFormat.JPEG,
    val widthPx300Dpi: Int = 2480,  // A4 at 300 dpi (210mm)
    val heightPx300Dpi: Int = 3508  // A4 at 300 dpi (297mm)
)

data class ScannedPage(
    val pageNumber: Int,
    val bytes: ByteArray,
    val mimeType: String,
    val rotationDegrees: Int = 0
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ScannedPage) return false
        return pageNumber == other.pageNumber &&
            mimeType == other.mimeType &&
            rotationDegrees == other.rotationDegrees &&
            bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = pageNumber
        result = 31 * result + bytes.contentHashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + rotationDegrees
        return result
    }
}

sealed class ScanEvent {
    data class Started(val jobUri: String) : ScanEvent()
    data class PageReceived(val page: ScannedPage) : ScanEvent()
    data class Completed(val totalPages: Int) : ScanEvent()
    data object Cancelled : ScanEvent()
    data class Error(val message: String, val cause: Throwable? = null) : ScanEvent()
}
