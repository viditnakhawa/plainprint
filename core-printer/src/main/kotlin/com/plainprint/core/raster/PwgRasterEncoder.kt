package com.plainprint.core.raster

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class PwgColorSpace(
    val cupsValue: Int,
    val numColors: Int,
    val bitsPerPixel: Int
) {
    SRGB(cupsValue = 19, numColors = 3, bitsPerPixel = 24),
    SGRAY(cupsValue = 18, numColors = 1, bitsPerPixel = 8);

    val bytesPerPixel: Int get() = bitsPerPixel / 8
}

data class PwgPageHeader(
    val widthPx: Int,
    val heightPx: Int,
    val resolutionDpi: Int,
    val pageSizePtsW: Int,
    val pageSizePtsH: Int,
    val colorSpace: PwgColorSpace,
    val totalPageCount: Int = 1,
    val duplex: Boolean = false,
    val tumble: Boolean = false,
    val mediaSizeName: String = "iso_a4_210x297mm",
    val mediaType: String = "",
    val printQuality: Int = 0,
    val crossFeedTransform: Int = 1,
    val feedTransform: Int = 1,
    val renderingIntent: String = ""
)

data class PwgPageData(
    val header: PwgPageHeader,
    val pixels: ByteArray
)

/**
 * Pure Kotlin PWG 5102.4 v2 ("RaS2") Raster encoder with PackBits-like line compression.
 *
 * Uses streaming row callbacks so mobile clients can encode large 300-DPI pages directly
 * into a temp file without allocating an entire uncompressed RGB page buffer in RAM.
 */
object PwgRasterEncoder {

    const val MIME_TYPE = "image/pwg-raster"
    const val HEADER_SIZE_BYTES = 1796

    // Big-endian synchronization word "RaS2" (0x52615332)
    val SYNC_WORD = byteArrayOf(0x52, 0x61, 0x53, 0x32)

    fun writeSyncWord(out: OutputStream) {
        out.write(SYNC_WORD)
    }

    fun encodeDocument(pages: List<PwgPageData>): ByteArray {
        val baos = ByteArrayOutputStream()
        writeSyncWord(baos)
        val totalPages = pages.size
        pages.forEach { page ->
            val hdr = page.header.copy(totalPageCount = totalPages)
            val bpp = hdr.colorSpace.bytesPerPixel
            val lineBytes = hdr.widthPx * bpp
            require(page.pixels.size == lineBytes * hdr.heightPx) {
                "Expected ${lineBytes * hdr.heightPx} pixel bytes, got ${page.pixels.size}"
            }
            writePage(baos, hdr) { y, dst ->
                System.arraycopy(page.pixels, y * lineBytes, dst, 0, lineBytes)
            }
        }
        return baos.toByteArray()
    }

    fun buildHeaderBytes(header: PwgPageHeader): ByteArray {
        require(header.widthPx > 0 && header.heightPx > 0) { "Raster dimensions must be positive" }
        require(header.resolutionDpi > 0) { "Resolution DPI must be positive" }

        val bpp = header.colorSpace.bytesPerPixel
        val bytesPerLine = header.widthPx * bpp
        val buf = ByteBuffer.allocate(HEADER_SIZE_BYTES).order(ByteOrder.BIG_ENDIAN)

        // 0..63: PwgRaster magic string (CUPS MediaClass field)
        writeCString(buf, 0, "PwgRaster")
        // 128..191: MediaType (optional IPP keyword, e.g. "stationery")
        if (header.mediaType.isNotBlank()) writeCString(buf, 128, header.mediaType)
        // 272..275: Duplex (0 = one-sided, 1 = two-sided)
        buf.putInt(272, if (header.duplex) 1 else 0)
        // 276..283: HWResolution (xDpi, yDpi)
        buf.putInt(276, header.resolutionDpi)
        buf.putInt(280, header.resolutionDpi)
        // 284..299: ImagingBoundingBox left 0 per PWG 5102.4
        // 308..311: LeadingEdge (0 = short-edge-first / top edge first)
        // 340..343: NumCopies = 0 (controlled by IPP Job Ticket copies attribute)
        // 352..359: PageSize in points (width, height)
        buf.putInt(352, header.pageSizePtsW.coerceAtLeast(1))
        buf.putInt(356, header.pageSizePtsH.coerceAtLeast(1))
        // 368..371: Tumble (0 = long-edge, 1 = short-edge)
        buf.putInt(368, if (header.tumble) 1 else 0)
        // 372..375: cupsWidth, 376..379: cupsHeight
        buf.putInt(372, header.widthPx)
        buf.putInt(376, header.heightPx)
        // 384..387: cupsBitsPerColor = 8
        buf.putInt(384, 8)
        // 388..391: cupsBitsPerPixel (24 sRGB, 8 sGray)
        buf.putInt(388, header.colorSpace.bitsPerPixel)
        // 392..395: cupsBytesPerLine
        buf.putInt(392, bytesPerLine)
        // 396..399: cupsColorOrder = 0 (chunky)
        buf.putInt(396, 0)
        // 400..403: cupsColorSpace (19 sRGB, 18 sGray)
        buf.putInt(400, header.colorSpace.cupsValue)
        // 420..423: cupsNumColors (3 sRGB, 1 sGray)
        buf.putInt(420, header.colorSpace.numColors)

        // 452..515: cupsInteger[0..15] per PWG 5102.4 Table 1
        buf.putInt(452, header.totalPageCount.coerceAtLeast(0)) // [0] TotalPageCount
        buf.putInt(456, header.crossFeedTransform)              // [1] CrossFeedTransform (1 or -1)
        buf.putInt(460, header.feedTransform)                   // [2] FeedTransform (1 or -1)
        // [3..6] ImageBoxLeft/Top/Right/Bottom = 0 (full page per libcups / PWG 5102.4)
        buf.putInt(480, 0x00FFFFFF)                             // [7] AlternatePrimary (white)
        buf.putInt(484, header.printQuality)                    // [8] PrintQuality (0, 3, 4, 5)

        // 1668..1731: cupsRenderingIntent
        if (header.renderingIntent.isNotBlank()) writeCString(buf, 1668, header.renderingIntent)
        // 1732..1795: cupsPageSizeName (IPP self-describing media keyword)
        if (header.mediaSizeName.isNotBlank()) writeCString(buf, 1732, header.mediaSizeName)

        return buf.array()
    }

    /**
     * Streams a single page (1796-byte header + PackBits-like compressed scanlines).
     */
    fun writePage(
        out: OutputStream,
        header: PwgPageHeader,
        readRow: (y: Int, dstRow: ByteArray) -> Unit
    ) {
        out.write(buildHeaderBytes(header))

        val width = header.widthPx
        val height = header.heightPx
        val bpp = header.colorSpace.bytesPerPixel
        val lineSize = width * bpp

        var prevRow = ByteArray(lineSize)
        var currRow = ByteArray(lineSize)
        var repeatCount = 0

        for (y in 0 until height) {
            readRow(y, currRow)
            if (repeatCount == 0) {
                // Start first pending row
                val tmp = prevRow
                prevRow = currRow
                currRow = tmp
                repeatCount = 1
            } else if (repeatCount < 256 && currRow.contentEquals(prevRow)) {
                repeatCount++
            } else {
                writeCompressedRow(out, prevRow, width, bpp, repeatCount)
                val tmp = prevRow
                prevRow = currRow
                currRow = tmp
                repeatCount = 1
            }
        }
        if (repeatCount > 0) {
            writeCompressedRow(out, prevRow, width, bpp, repeatCount)
        }
    }

    internal fun writeCompressedRow(
        out: OutputStream,
        row: ByteArray,
        widthPx: Int,
        bytesPerPixel: Int,
        repeatLineCount: Int
    ) {
        // Repetition byte encodes 1..256 identical lines as 0..255
        out.write((repeatLineCount - 1) and 0xFF)

        var x = 0
        while (x < widthPx) {
            if (x + 1 < widthPx && pixelsEqual(row, x, x + 1, bytesPerPixel)) {
                // Repeated color run (2..128 pixels)
                var count = 2
                val maxCount = minOf(128, widthPx - x)
                while (count < maxCount && pixelsEqual(row, x, x + count, bytesPerPixel)) {
                    count++
                }
                out.write((count - 1) and 0xFF)
                out.write(row, x * bytesPerPixel, bytesPerPixel)
                x += count
            } else if (
                x + 2 < widthPx &&
                !pixelsEqual(row, x + 1, x + 2, bytesPerPixel)
            ) {
                // Literal non-repeating run (2..128 pixels), stop before a pair of matching pixels
                var count = 2
                val maxCount = minOf(128, widthPx - x)
                while (count < maxCount) {
                    if (x + count + 1 < widthPx &&
                        pixelsEqual(row, x + count, x + count + 1, bytesPerPixel)
                    ) {
                        break
                    }
                    count++
                }
                out.write((257 - count) and 0xFF)
                out.write(row, x * bytesPerPixel, count * bytesPerPixel)
                x += count
            } else {
                // Single pixel encoded as repeat count 1 (0x00) + pixel value
                out.write(0)
                out.write(row, x * bytesPerPixel, bytesPerPixel)
                x += 1
            }
        }
    }

    private fun pixelsEqual(row: ByteArray, idxA: Int, idxB: Int, bpp: Int): Boolean {
        val offA = idxA * bpp
        val offB = idxB * bpp
        for (i in 0 until bpp) {
            if (row[offA + i] != row[offB + i]) return false
        }
        return true
    }

    private fun writeCString(buf: ByteBuffer, offset: Int, value: String) {
        val bytes = value.toByteArray(Charsets.US_ASCII)
        val len = minOf(bytes.size, 63)
        for (i in 0 until len) {
            buf.put(offset + i, bytes[i])
        }
        buf.put(offset + len, 0)
    }

    /**
     * Resolves the best print document format strictly from the printer's advertised list.
     * Preference order: application/pdf -> image/pwg-raster -> image/jpeg.
     * Returns null when the list is empty or none of those formats are supported.
     */
    fun chooseDocumentFormat(supportedFormats: List<String>): String? {
        if (supportedFormats.isEmpty()) return null
        val lower = supportedFormats.map { it.trim().lowercase() }
        return when {
            "application/pdf" in lower -> "application/pdf"
            MIME_TYPE in lower -> MIME_TYPE
            "image/jpeg" in lower -> "image/jpeg"
            else -> null
        }
    }

    /**
     * Selects the best supported PWG colorspace from `pwg-raster-document-type-supported`.
     */
    fun chooseColorSpace(
        preferGrayscale: Boolean,
        supportedTypes: List<String>
    ): PwgColorSpace {
        if (supportedTypes.isEmpty()) {
            return if (preferGrayscale) PwgColorSpace.SGRAY else PwgColorSpace.SRGB
        }
        val lower = supportedTypes.map { it.lowercase() }
        val hasGray = "sgray_8" in lower
        val hasRgb = "srgb_8" in lower
        return when {
            preferGrayscale && hasGray -> PwgColorSpace.SGRAY
            !preferGrayscale && hasRgb -> PwgColorSpace.SRGB
            hasGray -> PwgColorSpace.SGRAY
            else -> PwgColorSpace.SRGB
        }
    }

    /**
     * Picks the closest safe PWG raster resolution matching printer capabilities.
     */
    fun chooseRasterDpi(requestedQualityDpi: Int, supportedDpis: List<Int>): Int {
        if (supportedDpis.isEmpty()) return requestedQualityDpi.coerceIn(150, 300)
        val sorted = supportedDpis.distinct().sorted()
        if (requestedQualityDpi in sorted) return requestedQualityDpi
        // Prefer lowest supported >= requested, otherwise highest available
        return sorted.firstOrNull { it >= requestedQualityDpi } ?: sorted.last()
    }
}
