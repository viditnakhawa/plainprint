package com.plainprint.core.model

/**
 * Represents a printer/MFP discovered via mDNS or added manually by IP.
 *
 * Designed to stay completely platform-agnostic so Windows/Desktop/Web Hub
 * can reuse the exact same model later.
 */
data class DiscoveredPrinter(
    val id: String,
    val name: String,
    val host: String,
    val ipAddress: String,
    val ippPort: Int = 631,
    val ippPath: String = "/ipp/print",
    val ippUseTls: Boolean = false,
    val esclBaseUrl: String? = null,
    val model: String? = null,
    val uuid: String? = null,
    val isManual: Boolean = false
) {
    val ippHttpUrl: String
        get() {
            val scheme = if (ippUseTls) "https" else "http"
            val normalizedPath = if (ippPath.startsWith("/")) ippPath else "/$ippPath"
            return "$scheme://$ipAddress:$ippPort$normalizedPath"
        }

    val ippUri: String
        get() {
            val scheme = if (ippUseTls) "ipps" else "ipp"
            val normalizedPath = if (ippPath.startsWith("/")) ippPath else "/$ippPath"
            return "$scheme://$ipAddress:$ippPort$normalizedPath"
        }

    val supportsPrint: Boolean
        get() = ippPort > 0 && ippPath.isNotBlank()

    val supportsScan: Boolean
        get() = !esclBaseUrl.isNullOrBlank()
}

enum class PrinterState {
    READY,
    PROCESSING,
    STOPPED,
    SLEEPING,
    OFFLINE,
    UNKNOWN
}

data class InkMarker(
    val name: String,
    val levelPercent: Int, // 0..100 (or 0..highLevel), or -1 if unknown / -2 unsupported / -3 ok-some-remaining
    val lowLevelThreshold: Int = 15,
    val colorHex: String? = null,
    val supplyType: String = "ink",
    val highLevel: Int? = null
) {
    /** True when the printer returned a likely placeholder instead of a real gauge reading. */
    val isPlaceholderReading: Boolean
        get() = (levelPercent == 100 && (highLevel == null || highLevel <= 0)) ||
            (highLevel != null && highLevel > 0 && levelPercent > highLevel)

    val isKnownPercent: Boolean
        get() = levelPercent in 0..100 && !isPlaceholderReading

    val isLow: Boolean
        get() = isKnownPercent && levelPercent <= lowLevelThreshold
}

data class PaperSize(
    val ippName: String,
    val displayName: String,
    val widthMm: Int,
    val heightMm: Int
) {
    companion object {
        val A4 = PaperSize("iso_a4_210x297mm", "A4 (210 × 297 mm)", 210, 297)
        val LETTER = PaperSize("na_letter_8.5x11in", "Letter (8.5 × 11 in)", 216, 279)
        val LEGAL = PaperSize("na_legal_8.5x14in", "Legal (8.5 × 14 in)", 216, 356)
        val A5 = PaperSize("iso_a5_148x210mm", "A5 (148 × 210 mm)", 148, 210)
        val A6 = PaperSize("iso_a6_105x148mm", "A6 (105 × 148 mm)", 105, 148)
        val PHOTO_4X6 = PaperSize("na_index-4x6_4x6in", "4 × 6 in Photo", 102, 152)

        val COMMON_DEFAULTS = listOf(A4, LETTER, LEGAL, A5, A6, PHOTO_4X6)

        fun fromIppName(raw: String): PaperSize? {
            COMMON_DEFAULTS.firstOrNull { it.ippName.equals(raw, ignoreCase = true) }?.let { return it }
            // Attempt to parse standard PWG self-describing media size names like iso_a4_210x297mm
            val mmMatch = Regex("""_(\d+(?:\.\d+)?)x(\d+(?:\.\d+)?)mm$""").find(raw)
            if (mmMatch != null) {
                val w = mmMatch.groupValues[1].toDoubleOrNull()?.toInt() ?: return null
                val h = mmMatch.groupValues[2].toDoubleOrNull()?.toInt() ?: return null
                val label = raw.substringBeforeLast("_").replace("_", " ").uppercase()
                return PaperSize(raw, "$label ($w × $h mm)", w, h)
            }
            val inMatch = Regex("""_(\d+(?:\.\d+)?)x(\d+(?:\.\d+)?)in$""").find(raw)
            if (inMatch != null) {
                val wIn = inMatch.groupValues[1].toDoubleOrNull() ?: return null
                val hIn = inMatch.groupValues[2].toDoubleOrNull() ?: return null
                val wMm = (wIn * 25.4).toInt()
                val hMm = (hIn * 25.4).toInt()
                val label = raw.substringBeforeLast("_").replace("_", " ").uppercase()
                return PaperSize(raw, "$label ($wIn × $hIn in)", wMm, hMm)
            }
            return null
        }
    }
}

enum class ColorMode(val ippValue: String, val displayName: String) {
    COLOR("color", "Color"),
    GRAYSCALE("monochrome", "Grayscale / B&W")
}

enum class DuplexMode(val ippValue: String, val displayName: String) {
    NONE("one-sided", "Single-sided"),
    LONG_EDGE("two-sided-long-edge", "Two-sided (Long edge)"),
    SHORT_EDGE("two-sided-short-edge", "Two-sided (Short edge)")
}

enum class PrintQuality(val ippEnum: Int, val displayName: String) {
    DRAFT(3, "Draft"),
    NORMAL(4, "Normal"),
    BEST(5, "Best")
}

enum class PageOrientation(val ippEnum: Int?, val displayName: String) {
    AUTO(null, "Auto"),
    PORTRAIT(3, "Portrait"),
    LANDSCAPE(4, "Landscape")
}

data class UnprintableMarginsMm(
    val topMm: Float,
    val bottomMm: Float,
    val leftMm: Float,
    val rightMm: Float
) {
    val hasAnyMargin: Boolean
        get() = topMm > 0.01f || bottomMm > 0.01f || leftMm > 0.01f || rightMm > 0.01f
}

enum class PrintSizeMode(val displayName: String) {
    FIT("Fit"),
    FILL("Fill"),
    ACTUAL_SIZE("Actual"),
    CUSTOM_SCALE("Scale %"),
    EXACT_SIZE("Exact")
}

enum class MarginPreset(val displayName: String, val defaultMm: Float?) {
    NONE("None", 0f),
    NARROW("Narrow", 6f),
    NORMAL("Normal", 12f),
    CUSTOM("Custom", null)
}

data class PrinterCapabilities(
    val supportedPaperSizes: List<PaperSize> = listOf(PaperSize.A4, PaperSize.LETTER),
    val defaultPaperSize: PaperSize = PaperSize.A4,
    val supportsColor: Boolean = true,
    val supportedSides: List<DuplexMode> = listOf(DuplexMode.NONE, DuplexMode.LONG_EDGE, DuplexMode.SHORT_EDGE),
    val supportedQualities: List<PrintQuality> = listOf(PrintQuality.DRAFT, PrintQuality.NORMAL, PrintQuality.BEST),
    val supportedFormats: List<String> = emptyList(),
    val supportsCancelJob: Boolean = true,
    val pwgResolutionsDpi: List<Int> = emptyList(),
    val pwgColorTypes: List<String> = emptyList(),
    val pwgSheetBack: String? = null,
    val unprintableMarginsMm: UnprintableMarginsMm? = null
) {
    val supportsDuplex: Boolean
        get() = supportedSides.any { it != DuplexMode.NONE }
}

data class PrinterStatus(
    val state: PrinterState,
    val rawStateCode: Int,
    val rawReasons: List<String>,
    val friendlyMessage: String,
    val makeAndModel: String?,
    val firmwareInfo: String?,
    val markers: List<InkMarker>,
    val capabilities: PrinterCapabilities,
    val checkedAtEpochMs: Long = System.currentTimeMillis(),
    val rawMarkerNames: List<String> = emptyList(),
    val rawMarkerLevels: List<String> = emptyList(),
    val rawMarkerHighLevels: List<String> = emptyList()
)

data class PrintJobOptions(
    val jobName: String = "PlainPrint Job",
    val copies: Int = 1,
    val colorMode: ColorMode = ColorMode.COLOR,
    val duplexMode: DuplexMode = DuplexMode.NONE,
    val paperSize: PaperSize = PaperSize.A4,
    val orientation: PageOrientation = PageOrientation.AUTO,
    val quality: PrintQuality = PrintQuality.NORMAL,
    val pageRangeText: String = "",
    val documentFormat: String = "",
    val sizeMode: PrintSizeMode = PrintSizeMode.FIT,
    val scalePercent: Int = 100,
    val exactWidthMm: Float? = null,
    val exactHeightMm: Float? = null,
    val lockAspectRatio: Boolean = true,
    val marginPreset: MarginPreset = MarginPreset.NONE,
    val marginTopMm: Float = 0f,
    val marginBottomMm: Float = 0f,
    val marginLeftMm: Float = 0f,
    val marginRightMm: Float = 0f,
    val marginsLinked: Boolean = true,
    val offsetXMm: Float = 0f,
    val offsetYMm: Float = 0f,
    val sourceRotationDegrees: Int = 0
) {
    val marginMm: Int get() = marginTopMm.toInt()
    val fitToPage: Boolean get() = sizeMode != PrintSizeMode.FILL
}

enum class JobState {
    PENDING,
    HELD,
    PROCESSING,
    STOPPED,
    CANCELED,
    ABORTED,
    COMPLETED,
    UNKNOWN
}

data class PrintJobStatus(
    val jobId: Int,
    val jobUri: String?,
    val state: JobState,
    val stateMessage: String,
    val reasons: List<String> = emptyList(),
    val pagesCompleted: Int = 0
) {
    val isTerminal: Boolean
        get() = state == JobState.COMPLETED || state == JobState.CANCELED || state == JobState.ABORTED
}
