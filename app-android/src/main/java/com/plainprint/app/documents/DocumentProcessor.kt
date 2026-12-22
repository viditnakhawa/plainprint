package com.plainprint.app.documents

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.plainprint.core.model.*
import com.plainprint.core.raster.PwgPageHeader
import com.plainprint.core.raster.PwgRasterEncoder
import com.plainprint.core.util.PrintPlacement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

data class PreparedDocument(
    val id: String,
    val displayName: String,
    val mimeType: String,
    val file: File,
    val pageCount: Int,
    val sizeBytes: Long,
    val previewBitmap: Bitmap?,
    val sourceWidthPx: Int = previewBitmap?.width ?: 1,
    val sourceHeightPx: Int = previewBitmap?.height ?: 1,
    val sourceDpiX: Float = 96f,
    val sourceDpiY: Float = 96f
) {
    val isPdf: Boolean get() = mimeType.equals("application/pdf", ignoreCase = true)
}

data class SavedScanResult(
    val uris: List<Uri>,
    val primaryUri: Uri?,
    val primaryMimeType: String,
    val locationLabel: String,
    val count: Int
)

enum class ScanPdfPageMode(val displayName: String) {
    A4("A4"),
    LETTER("Letter"),
    FIT_IMAGE("Match Scan")
}

data class ScanSaveOptions(
    val format: ScanOutputFormat = ScanOutputFormat.PDF,
    val fileName: String = "",
    val folderTreeUri: Uri? = null,
    val folderLabel: String = "Downloads/PlainPrint",
    val jpegQuality: Int = 90,
    val pdfPageMode: ScanPdfPageMode = ScanPdfPageMode.A4,
    val combinePdf: Boolean = true
)

data class BuiltPrintPayload(
    val file: File,
    val documentFormat: String,
    val isTemporary: Boolean
)

class DocumentProcessor(private val context: Context) {

    private val workDir: File
        get() = File(context.cacheDir, "plainprint_docs").apply { mkdirs() }

    private val renderTmpDir: File
        get() = File(context.cacheDir, "plainprint_jobs").apply { mkdirs() }

    private val savedDocsDir: File
        get() = File(context.filesDir, "documents").apply { mkdirs() }

    fun cleanupStaleTempFiles() {
        runCatching {
            renderTmpDir.listFiles()?.forEach { it.delete() }
            val cutoff = System.currentTimeMillis() - 6 * 60 * 60 * 1000L
            workDir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
        }
    }

    fun deleteTempFile(file: File?) {
        if (file == null) return
        runCatching {
            if (file.exists()) file.delete()
        }
    }

    fun createCameraCaptureUri(): Pair<File, Uri> {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(workDir, "photo_$stamp.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return file to uri
    }

    suspend fun importUris(uris: List<Uri>): Result<PreparedDocument> = withContext(Dispatchers.IO) {
        runCatching {
            require(uris.isNotEmpty()) { "No file selected" }
            if (uris.size == 1) {
                importSingleUri(uris.first())
            } else {
                val bitmaps = uris.mapNotNull { uri ->
                    decodeBitmapFromUri(uri, maxDim = 2200)
                }
                require(bitmaps.isNotEmpty()) { "Could not read selected images" }
                val outFile = File(workDir, "combined_${UUID.randomUUID().toString().take(8)}.pdf")
                writeBitmapsToPdf(bitmaps.map { it to 0 }, outFile, ScanPdfPageMode.A4)
                val firstDims = pdfFirstPageMetrics(outFile)
                val preview = renderPdfFirstPage(outFile, maxWidth = 900)
                bitmaps.forEach { it.recycle() }
                PreparedDocument(
                    id = UUID.randomUUID().toString(),
                    displayName = "Combined (${uris.size} images).pdf",
                    mimeType = "application/pdf",
                    file = outFile,
                    pageCount = uris.size,
                    sizeBytes = outFile.length(),
                    previewBitmap = preview,
                    sourceWidthPx = firstDims.first,
                    sourceHeightPx = firstDims.second,
                    sourceDpiX = 72f,
                    sourceDpiY = 72f
                )
            }
        }
    }

    suspend fun prepareFromScannedPages(
        pages: List<ScannedPage>,
        title: String = "Scanned Document"
    ): Result<PreparedDocument> = withContext(Dispatchers.IO) {
        runCatching {
            require(pages.isNotEmpty()) { "No scanned pages" }
            val pdfFile = buildPdfFile(
                pages = pages,
                baseName = title,
                pageMode = ScanPdfPageMode.A4,
                outDir = workDir
            )
            val firstDims = pdfFirstPageMetrics(pdfFile)
            val preview = renderPdfFirstPage(pdfFile, maxWidth = 900)
            PreparedDocument(
                id = UUID.randomUUID().toString(),
                displayName = pdfFile.name,
                mimeType = "application/pdf",
                file = pdfFile,
                pageCount = pages.size,
                sizeBytes = pdfFile.length(),
                previewBitmap = preview,
                sourceWidthPx = firstDims.first,
                sourceHeightPx = firstDims.second,
                sourceDpiX = 72f,
                sourceDpiY = 72f
            )
        }
    }

    suspend fun prepareFromPdfFile(
        pdfFile: File,
        displayName: String = pdfFile.name
    ): Result<PreparedDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val pages = countPdfPages(pdfFile).coerceAtLeast(1)
            val firstDims = pdfFirstPageMetrics(pdfFile)
            val preview = renderPdfFirstPage(pdfFile, maxWidth = 900)
            PreparedDocument(
                id = UUID.randomUUID().toString(),
                displayName = displayName,
                mimeType = "application/pdf",
                file = pdfFile,
                pageCount = pages,
                sizeBytes = pdfFile.length(),
                previewBitmap = preview,
                sourceWidthPx = firstDims.first,
                sourceHeightPx = firstDims.second,
                sourceDpiX = 72f,
                sourceDpiY = 72f
            )
        }
    }

    /**
     * Builds the print payload in the exact negotiated MIME format using ONE shared
     * [PrintPlacement] physical layout calculation for PDF, PWG Raster, and JPEG.
     *
     * Always delete [BuiltPrintPayload.file] after the print job finishes when [isTemporary] is true.
     */
    suspend fun buildPrintPayload(
        document: PreparedDocument,
        selectedZeroBasedPages: List<Int>,
        options: PrintJobOptions,
        capabilities: PrinterCapabilities,
        targetFormat: String
    ): Result<BuiltPrintPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val grayscale = options.colorMode == ColorMode.GRAYSCALE
            val isFullPdfUnmodified = document.isPdf &&
                selectedZeroBasedPages == (0 until document.pageCount).toList() &&
                !grayscale &&
                options.sizeMode == PrintSizeMode.FIT &&
                options.marginTopMm == 0f &&
                options.marginBottomMm == 0f &&
                options.marginLeftMm == 0f &&
                options.marginRightMm == 0f &&
                options.offsetXMm == 0f &&
                options.offsetYMm == 0f &&
                (options.sourceRotationDegrees % 360 == 0) &&
                options.cropRect.isFullPage &&
                options.orientation == PageOrientation.AUTO

            when (targetFormat.lowercase()) {
                "application/pdf" -> {
                    if (isFullPdfUnmodified) {
                        return@runCatching BuiltPrintPayload(document.file, "application/pdf", isTemporary = false)
                    }
                    val outFile = File(renderTmpDir, "job_${UUID.randomUUID().toString().take(8)}.pdf")
                    writePlacedPdf(document, selectedZeroBasedPages, options, capabilities, outFile)
                    BuiltPrintPayload(outFile, "application/pdf", isTemporary = true)
                }

                PwgRasterEncoder.MIME_TYPE -> {
                    val outFile = File(renderTmpDir, "job_${UUID.randomUUID().toString().take(8)}.pwg")
                    writePlacedPwgRaster(document, selectedZeroBasedPages, options, capabilities, outFile)
                    BuiltPrintPayload(outFile, PwgRasterEncoder.MIME_TYPE, isTemporary = true)
                }

                "image/jpeg" -> {
                    val outFile = File(renderTmpDir, "job_${UUID.randomUUID().toString().take(8)}.jpg")
                    writePlacedJpeg(document, selectedZeroBasedPages.first(), options, capabilities, outFile)
                    BuiltPrintPayload(outFile, "image/jpeg", isTemporary = true)
                }

                else -> error("Unsupported negotiated format: $targetFormat")
            }
        }
    }

    private fun writePlacedPdf(
        document: PreparedDocument,
        selectedPages: List<Int>,
        options: PrintJobOptions,
        capabilities: PrinterCapabilities,
        outFile: File
    ) {
        val grayscale = options.colorMode == ColorMode.GRAYSCALE
        val pdfDoc = PdfDocument()
        try {
            if (document.isPdf) {
                ParcelFileDescriptor.open(document.file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        selectedPages.forEachIndexed { outIndex, pageIdx ->
                            if (pageIdx in 0 until renderer.pageCount) {
                                renderer.openPage(pageIdx).use { srcPage ->
                                    val rot = ((options.sourceRotationDegrees % 360) + 360) % 360
                                    val baseScale = 2.5f
                                    val rw = (srcPage.width * baseScale).roundToInt().coerceIn(300, 2200)
                                    val rh = (srcPage.height * baseScale).roundToInt().coerceIn(300, 3100)
                                    val raw = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
                                    raw.eraseColor(Color.WHITE)
                                    srcPage.render(raw, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                    val rotated = applyRotationAndRecycle(raw, rot)
                                    val dpiX = if (rot == 90 || rot == 270) {
                                        rotated.width.toFloat() / (srcPage.height.toFloat() / 72f)
                                    } else {
                                        rotated.width.toFloat() / (srcPage.width.toFloat() / 72f)
                                    }
                                    val dpiY = if (rot == 90 || rot == 270) {
                                        rotated.height.toFloat() / (srcPage.width.toFloat() / 72f)
                                    } else {
                                        rotated.height.toFloat() / (srcPage.height.toFloat() / 72f)
                                    }
                                    val bmp = cropBitmapIfNeeded(rotated, options.cropRect)
                                    val placement = PrintPlacement.compute(
                                        options = options,
                                        sourceWidthPx = bmp.width,
                                        sourceHeightPx = bmp.height,
                                        sourceDpiX = dpiX,
                                        sourceDpiY = dpiY,
                                        unprintableMarginsMm = capabilities.unprintableMarginsMm
                                    )
                                    val info = PdfDocument.PageInfo.Builder(
                                        placement.sheetWidthPts,
                                        placement.sheetHeightPts,
                                        outIndex + 1
                                    ).create()
                                    val dst = pdfDoc.startPage(info)
                                    drawPlacedBitmap(dst.canvas, bmp, placement, grayscale)
                                    pdfDoc.finishPage(dst)
                                    bmp.recycle()
                                }
                            }
                        }
                    }
                }
            } else {
                val raw = decodeBitmapFromFile(document.file, maxDim = 2600)
                    ?: error("Could not decode image for printing")
                val rot = ((options.sourceRotationDegrees % 360) + 360) % 360
                val rotated = applyRotationAndRecycle(raw, rot)
                val effDpiX = if (rot == 90 || rot == 270) {
                    document.sourceDpiY * (rotated.width.toFloat() / document.sourceHeightPx.coerceAtLeast(1))
                } else {
                    document.sourceDpiX * (rotated.width.toFloat() / document.sourceWidthPx.coerceAtLeast(1))
                }
                val effDpiY = if (rot == 90 || rot == 270) {
                    document.sourceDpiX * (rotated.height.toFloat() / document.sourceWidthPx.coerceAtLeast(1))
                } else {
                    document.sourceDpiY * (rotated.height.toFloat() / document.sourceHeightPx.coerceAtLeast(1))
                }
                val bmp = cropBitmapIfNeeded(rotated, options.cropRect)
                try {
                    val placement = PrintPlacement.compute(
                        options = options,
                        sourceWidthPx = bmp.width,
                        sourceHeightPx = bmp.height,
                        sourceDpiX = effDpiX.coerceAtLeast(1f),
                        sourceDpiY = effDpiY.coerceAtLeast(1f),
                        unprintableMarginsMm = capabilities.unprintableMarginsMm
                    )
                    val info = PdfDocument.PageInfo.Builder(
                        placement.sheetWidthPts,
                        placement.sheetHeightPts,
                        1
                    ).create()
                    val dst = pdfDoc.startPage(info)
                    drawPlacedBitmap(dst.canvas, bmp, placement, grayscale)
                    pdfDoc.finishPage(dst)
                } finally {
                    bmp.recycle()
                }
            }
            FileOutputStream(outFile).use { pdfDoc.writeTo(it) }
        } finally {
            pdfDoc.close()
        }
    }

    private fun writePlacedPwgRaster(
        document: PreparedDocument,
        selectedPages: List<Int>,
        options: PrintJobOptions,
        capabilities: PrinterCapabilities,
        outFile: File
    ) {
        val grayscale = options.colorMode == ColorMode.GRAYSCALE
        val colorSpace = PwgRasterEncoder.chooseColorSpace(grayscale, capabilities.pwgColorTypes)
        val requestedDpi = when (options.quality) {
            PrintQuality.DRAFT -> 150
            PrintQuality.NORMAL -> 300
            PrintQuality.BEST -> 300
        }
        val dpi = PwgRasterEncoder.chooseRasterDpi(requestedDpi, capabilities.pwgResolutionsDpi)
            .coerceAtMost(300) // Cap RAM/time on mobile devices
        val duplex = options.duplexMode != DuplexMode.NONE
        val tumble = options.duplexMode == DuplexMode.SHORT_EDGE

        BufferedOutputStream(FileOutputStream(outFile), 64 * 1024).use { out ->
            PwgRasterEncoder.writeSyncWord(out)

            if (document.isPdf) {
                ParcelFileDescriptor.open(document.file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val validPages = selectedPages.filter { it in 0 until renderer.pageCount }
                        val totalPages = validPages.size
                        validPages.forEach { pageIdx ->
                            renderer.openPage(pageIdx).use { srcPage ->
                                val rot = ((options.sourceRotationDegrees % 360) + 360) % 360
                                val renderScale = (dpi / 72f).coerceIn(1.5f, 4.2f)
                                val rw = (srcPage.width * renderScale).roundToInt().coerceIn(300, 2600)
                                val rh = (srcPage.height * renderScale).roundToInt().coerceIn(300, 3600)
                                val raw = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
                                raw.eraseColor(Color.WHITE)
                                srcPage.render(raw, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                val rotated = applyRotationAndRecycle(raw, rot)
                                val dpiX = if (rot == 90 || rot == 270) {
                                    rotated.width.toFloat() / (srcPage.height.toFloat() / 72f)
                                } else {
                                    rotated.width.toFloat() / (srcPage.width.toFloat() / 72f)
                                }
                                val dpiY = if (rot == 90 || rot == 270) {
                                    rotated.height.toFloat() / (srcPage.width.toFloat() / 72f)
                                } else {
                                    rotated.height.toFloat() / (srcPage.height.toFloat() / 72f)
                                }
                                val bmp = cropBitmapIfNeeded(rotated, options.cropRect)
                                val placement = PrintPlacement.compute(
                                    options = options,
                                    sourceWidthPx = bmp.width,
                                    sourceHeightPx = bmp.height,
                                    sourceDpiX = dpiX,
                                    sourceDpiY = dpiY,
                                    unprintableMarginsMm = capabilities.unprintableMarginsMm
                                )
                                streamBitmapAsPwgPage(out, bmp, placement, options, dpi, colorSpace, totalPages, duplex, tumble, grayscale)
                                bmp.recycle()
                            }
                        }
                    }
                }
            } else {
                val raw = decodeBitmapFromFile(document.file, maxDim = 2600)
                    ?: error("Could not decode image for printing")
                val rot = ((options.sourceRotationDegrees % 360) + 360) % 360
                val rotated = applyRotationAndRecycle(raw, rot)
                val effDpiX = if (rot == 90 || rot == 270) {
                    document.sourceDpiY * (rotated.width.toFloat() / document.sourceHeightPx.coerceAtLeast(1))
                } else {
                    document.sourceDpiX * (rotated.width.toFloat() / document.sourceWidthPx.coerceAtLeast(1))
                }
                val effDpiY = if (rot == 90 || rot == 270) {
                    document.sourceDpiX * (rotated.height.toFloat() / document.sourceWidthPx.coerceAtLeast(1))
                } else {
                    document.sourceDpiY * (rotated.height.toFloat() / document.sourceHeightPx.coerceAtLeast(1))
                }
                val bmp = cropBitmapIfNeeded(rotated, options.cropRect)
                try {
                    val placement = PrintPlacement.compute(
                        options = options,
                        sourceWidthPx = bmp.width,
                        sourceHeightPx = bmp.height,
                        sourceDpiX = effDpiX.coerceAtLeast(1f),
                        sourceDpiY = effDpiY.coerceAtLeast(1f),
                        unprintableMarginsMm = capabilities.unprintableMarginsMm
                    )
                    streamBitmapAsPwgPage(out, bmp, placement, options, dpi, colorSpace, 1, duplex, tumble, grayscale)
                } finally {
                    bmp.recycle()
                }
            }
            out.flush()
        }
    }

    private fun streamBitmapAsPwgPage(
        out: BufferedOutputStream,
        sourceBmp: Bitmap,
        placement: PrintPlacement,
        options: PrintJobOptions,
        dpi: Int,
        colorSpace: com.plainprint.core.raster.PwgColorSpace,
        totalPages: Int,
        duplex: Boolean,
        tumble: Boolean,
        grayscale: Boolean
    ) {
        val sheetWpx = (placement.sheetWidthMm / 25.4f * dpi).roundToInt().coerceAtLeast(16)
        val sheetHpx = (placement.sheetHeightMm / 25.4f * dpi).roundToInt().coerceAtLeast(16)

        val pageBmp = Bitmap.createBitmap(sheetWpx, sheetHpx, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(pageBmp)
            drawPlacedBitmap(canvas, sourceBmp, placement, grayscale)

            val header = PwgPageHeader(
                widthPx = sheetWpx,
                heightPx = sheetHpx,
                resolutionDpi = dpi,
                pageSizePtsW = placement.sheetWidthPts,
                pageSizePtsH = placement.sheetHeightPts,
                colorSpace = colorSpace,
                totalPageCount = totalPages,
                duplex = duplex,
                tumble = tumble,
                mediaSizeName = options.paperSize.ippName,
                printQuality = options.quality.ippEnum
            )
            val argbRow = IntArray(sheetWpx)
            PwgRasterEncoder.writePage(out, header) { y, dst ->
                pageBmp.getPixels(argbRow, 0, sheetWpx, 0, y, sheetWpx, 1)
                if (colorSpace.bytesPerPixel == 3) {
                    var o = 0
                    for (x in 0 until sheetWpx) {
                        val px = argbRow[x]
                        dst[o++] = ((px shr 16) and 0xFF).toByte()
                        dst[o++] = ((px shr 8) and 0xFF).toByte()
                        dst[o++] = (px and 0xFF).toByte()
                    }
                } else {
                    for (x in 0 until sheetWpx) {
                        val px = argbRow[x]
                        val r = (px shr 16) and 0xFF
                        val g = (px shr 8) and 0xFF
                        val b = px and 0xFF
                        dst[x] = ((77 * r + 150 * g + 29 * b) shr 8).toByte()
                    }
                }
            }
        } finally {
            pageBmp.recycle()
        }
    }

    private fun writePlacedJpeg(
        document: PreparedDocument,
        pageIdx: Int,
        options: PrintJobOptions,
        capabilities: PrinterCapabilities,
        outFile: File
    ) {
        val grayscale = options.colorMode == ColorMode.GRAYSCALE
        val rot = ((options.sourceRotationDegrees % 360) + 360) % 360
        val bmp: Bitmap
        val dpiX: Float
        val dpiY: Float

        if (document.isPdf) {
            var rendered: Bitmap? = null
            var dx = 180f
            var dy = 180f
            ParcelFileDescriptor.open(document.file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val safeIdx = pageIdx.coerceIn(0, (renderer.pageCount - 1).coerceAtLeast(0))
                    renderer.openPage(safeIdx).use { src ->
                        val scale = 2.5f
                        val rw = (src.width * scale).roundToInt().coerceIn(300, 2200)
                        val rh = (src.height * scale).roundToInt().coerceIn(300, 3100)
                        val raw = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
                        raw.eraseColor(Color.WHITE)
                        src.render(raw, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        rendered = applyRotationAndRecycle(raw, rot)
                        val b = rendered!!
                        dx = if (rot == 90 || rot == 270) b.width / (src.height / 72f) else b.width / (src.width / 72f)
                        dy = if (rot == 90 || rot == 270) b.height / (src.width / 72f) else b.height / (src.height / 72f)
                    }
                }
            }
            val rotated = rendered ?: error("Could not render PDF page")
            bmp = cropBitmapIfNeeded(rotated, options.cropRect)
            dpiX = dx
            dpiY = dy
        } else {
            val raw = decodeBitmapFromFile(document.file, maxDim = 2600)
                ?: error("Could not decode image")
            val rotated = applyRotationAndRecycle(raw, rot)
            bmp = cropBitmapIfNeeded(rotated, options.cropRect)
            dpiX = if (rot == 90 || rot == 270) document.sourceDpiY else document.sourceDpiX
            dpiY = if (rot == 90 || rot == 270) document.sourceDpiX else document.sourceDpiY
        }

        try {
            val placement = PrintPlacement.compute(
                options = options,
                sourceWidthPx = bmp.width,
                sourceHeightPx = bmp.height,
                sourceDpiX = dpiX.coerceAtLeast(1f),
                sourceDpiY = dpiY.coerceAtLeast(1f),
                unprintableMarginsMm = capabilities.unprintableMarginsMm
            )
            val sheetW = (placement.sheetWidthMm / 25.4f * 200f).roundToInt().coerceIn(200, 2400)
            val sheetH = (placement.sheetHeightMm / 25.4f * 200f).roundToInt().coerceIn(200, 3200)
            val outBmp = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
            try {
                drawPlacedBitmap(Canvas(outBmp), bmp, placement, grayscale)
                FileOutputStream(outFile).use { out ->
                    outBmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
            } finally {
                outBmp.recycle()
            }
        } finally {
            bmp.recycle()
        }
    }

    /**
     * Draws [bmp] onto [canvas] at the exact fractional coordinates produced by [PrintPlacement].
     * Clips strictly to the sheet bounds — never silently shrinks oversized images.
     */
    private fun drawPlacedBitmap(
        canvas: Canvas,
        bmp: Bitmap,
        placement: PrintPlacement,
        grayscale: Boolean
    ) {
        val cw = canvas.width.toFloat()
        val ch = canvas.height.toFloat()
        canvas.drawColor(Color.WHITE)

        val left = placement.imageLeftFrac * cw
        val top = placement.imageTopFrac * ch
        val right = (placement.imageLeftFrac + placement.imageWidthFrac) * cw
        val bottom = (placement.imageTopFrac + placement.imageHeightFrac) * ch

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            if (grayscale) {
                colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
            }
        }
        canvas.save()
        canvas.clipRect(0f, 0f, cw, ch)
        canvas.drawBitmap(bmp, null, RectF(left, top, right, bottom), paint)
        canvas.restore()
    }

    // --- Scan Save / Export (MediaStore on Android 10+, SAF for chosen folder) ---

    suspend fun saveScans(
        pages: List<ScannedPage>,
        options: ScanSaveOptions
    ): Result<SavedScanResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(pages.isNotEmpty()) { "No scanned pages to save" }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val rawBase = options.fileName.trim().ifBlank { "Scan_$stamp" }
            val safeBase = rawBase.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim().ifBlank { "Scan_$stamp" }
            val savedUris = mutableListOf<Uri>()
            val tempFiles = mutableListOf<File>()

            try {
                when (options.format) {
                    ScanOutputFormat.PDF -> {
                        if (options.combinePdf || pages.size == 1) {
                            val pdfFile = buildPdfFile(pages, safeBase, options.pdfPageMode, renderTmpDir)
                            tempFiles.add(pdfFile)
                            val uri = writeExportedFile(pdfFile, pdfFile.name, "application/pdf", options.folderTreeUri)
                            savedUris.add(uri)
                        } else {
                            pages.forEachIndexed { idx, page ->
                                val pdfFile = buildPdfFile(
                                    listOf(page),
                                    "${safeBase}_p${idx + 1}",
                                    options.pdfPageMode,
                                    renderTmpDir
                                )
                                tempFiles.add(pdfFile)
                                val uri = writeExportedFile(pdfFile, pdfFile.name, "application/pdf", options.folderTreeUri)
                                savedUris.add(uri)
                            }
                        }
                    }

                    ScanOutputFormat.JPEG, ScanOutputFormat.PNG -> {
                        val isPng = options.format == ScanOutputFormat.PNG
                        val ext = options.format.extension
                        val mime = options.format.mimeType
                        val compressFormat = if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                        val quality = options.jpegQuality.coerceIn(50, 100)

                        pages.forEachIndexed { idx, page ->
                            val raw = BitmapFactory.decodeByteArray(page.bytes, 0, page.bytes.size)
                                ?: return@forEachIndexed
                            val rotated = applyRotationAndRecycle(raw, page.rotationDegrees)
                            val fileName = if (pages.size == 1) "$safeBase.$ext" else "${safeBase}_p${idx + 1}.$ext"
                            val temp = File(renderTmpDir, fileName)
                            tempFiles.add(temp)
                            try {
                                FileOutputStream(temp).use { out ->
                                    rotated.compress(compressFormat, if (isPng) 100 else quality, out)
                                }
                            } finally {
                                rotated.recycle()
                            }
                            val uri = writeExportedFile(temp, fileName, mime, options.folderTreeUri)
                            savedUris.add(uri)
                        }
                    }
                }
            } finally {
                tempFiles.forEach { deleteTempFile(it) }
            }

            require(savedUris.isNotEmpty()) { "Nothing was saved" }
            SavedScanResult(
                uris = savedUris,
                primaryUri = savedUris.firstOrNull(),
                primaryMimeType = options.format.mimeType,
                locationLabel = options.folderLabel.ifBlank { "Downloads/PlainPrint" },
                count = savedUris.size
            )
        }
    }

    suspend fun shareScans(
        pages: List<ScannedPage>,
        options: ScanSaveOptions
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(pages.isNotEmpty()) { "No scanned pages to share" }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val safeBase = options.fileName.trim().ifBlank { "Scan_$stamp" }
                .replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim().ifBlank { "Scan_$stamp" }

            when (options.format) {
                ScanOutputFormat.PDF -> {
                    val pdfFile = buildPdfFile(pages, safeBase, options.pdfPageMode, workDir)
                    shareFile(pdfFile, "application/pdf", "Share Scanned PDF")
                }

                ScanOutputFormat.JPEG, ScanOutputFormat.PNG -> {
                    val isPng = options.format == ScanOutputFormat.PNG
                    val ext = options.format.extension
                    val mime = options.format.mimeType
                    val compressFormat = if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                    val quality = options.jpegQuality.coerceIn(50, 100)
                    val uris = ArrayList<Uri>()

                    pages.forEachIndexed { idx, page ->
                        val raw = BitmapFactory.decodeByteArray(page.bytes, 0, page.bytes.size)
                            ?: return@forEachIndexed
                        val rotated = applyRotationAndRecycle(raw, page.rotationDegrees)
                        val name = if (pages.size == 1) "$safeBase.$ext" else "${safeBase}_p${idx + 1}.$ext"
                        val file = File(workDir, name)
                        try {
                            FileOutputStream(file).use { out ->
                                rotated.compress(compressFormat, if (isPng) 100 else quality, out)
                            }
                        } finally {
                            rotated.recycle()
                        }
                        uris.add(shareableUriForFile(file))
                    }
                    require(uris.isNotEmpty()) { "Could not prepare images to share" }
                    shareUris(uris, mime, "Share Scanned ${options.format.displayName}")
                }
            }
        }
    }

    suspend fun saveToPublicDownloads(file: File, mimeType: String): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                writeExportedFile(file, file.name, mimeType, folderTreeUri = null)
            }
        }

    private fun writeExportedFile(
        sourceFile: File,
        displayName: String,
        mimeType: String,
        folderTreeUri: Uri?
    ): Uri {
        // 1. User-selected Storage Access Framework folder
        if (folderTreeUri != null) {
            val docId = DocumentsContract.getTreeDocumentId(folderTreeUri)
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(folderTreeUri, docId)
            val createdUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                mimeType,
                displayName
            ) ?: error("Could not create file in the selected folder")
            context.contentResolver.openOutputStream(createdUri)?.use { out ->
                sourceFile.inputStream().use { it.copyTo(out) }
            } ?: error("Could not write to the selected folder")
            return createdUri
        }

        // 2. Android 10+ (API 29+): MediaStore ONLY — never raw file paths
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/PlainPrint")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create file in Downloads")
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { it.copyTo(out) }
                } ?: error("Could not write file to Downloads")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
            } catch (e: Exception) {
                context.contentResolver.delete(uri, null, null)
                throw e
            }
            return uri
        }

        // 3. Android 8–9 legacy fallback (guarded by WRITE_EXTERNAL_STORAGE maxSdkVersion=28)
        @Suppress("DEPRECATION")
        val targetDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "PlainPrint"
        ).apply { mkdirs() }
        val target = uniqueFile(targetDir, displayName)
        sourceFile.copyTo(target, overwrite = false)
        return shareableUriForFile(target)
    }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val stem = name.substringBeforeLast(".")
        val ext = name.substringAfterLast(".", "")
        var n = 2
        while (candidate.exists()) {
            val next = if (ext.isNotEmpty()) "${stem}_$n.$ext" else "${stem}_$n"
            candidate = File(dir, next)
            n++
        }
        return candidate
    }

    fun openSavedUri(uri: Uri, mimeType: String): Result<Unit> = runCatching {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun shareFile(file: File, mimeType: String, title: String = "Share Document") {
        val uri = shareableUriForFile(file)
        shareUris(arrayListOf(uri), mimeType, title)
    }

    private fun shareUris(uris: ArrayList<Uri>, mimeType: String, title: String) {
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mimeType
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        val chooser = Intent.createChooser(intent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun shareableUriForFile(file: File): Uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file
    )

    fun queryFolderName(treeUri: Uri): String {
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            docId.substringAfterLast(":").ifBlank { "Selected folder" }
        }.getOrDefault("Selected folder")
    }

    // --- PDF helpers ---

    private fun buildPdfFile(
        pages: List<ScannedPage>,
        baseName: String,
        pageMode: ScanPdfPageMode,
        outDir: File
    ): File {
        val fileName = if (baseName.endsWith(".pdf", true)) baseName else "$baseName.pdf"
        val outFile = File(outDir, fileName)
        val items = mutableListOf<Pair<Bitmap, Int>>()
        try {
            pages.forEach { p ->
                val bmp = BitmapFactory.decodeByteArray(p.bytes, 0, p.bytes.size)
                    ?: error("Failed to decode scanned page ${p.pageNumber}")
                items.add(bmp to p.rotationDegrees)
            }
            writeBitmapsToPdf(items, outFile, pageMode)
        } finally {
            items.forEach { (bmp, _) -> bmp.recycle() }
        }
        return outFile
    }

    private fun writeBitmapsToPdf(
        items: List<Pair<Bitmap, Int>>,
        outFile: File,
        pageMode: ScanPdfPageMode
    ) {
        val pdf = PdfDocument()
        try {
            items.forEachIndexed { idx, (bmp, rotation) ->
                val rotated = rotateBitmapIfNeeded(bmp, rotation)
                val (pageW, pageH) = when (pageMode) {
                    ScanPdfPageMode.A4 -> paperPoints(PaperSize.A4, rotated.width > rotated.height)
                    ScanPdfPageMode.LETTER -> paperPoints(PaperSize.LETTER, rotated.width > rotated.height)
                    ScanPdfPageMode.FIT_IMAGE -> {
                        // Treat scan at nominal 200 DPI if embedded DPI unavailable
                        val wPts = (rotated.width * 72f / 200f).roundToInt().coerceIn(72, 2000)
                        val hPts = (rotated.height * 72f / 200f).roundToInt().coerceIn(72, 2800)
                        wPts to hPts
                    }
                }
                val info = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
                val page = pdf.startPage(info)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                val scale = minOf(pageW.toFloat() / rotated.width, pageH.toFloat() / rotated.height)
                val dw = rotated.width * scale
                val dh = rotated.height * scale
                val dest = RectF((pageW - dw) / 2f, (pageH - dh) / 2f, (pageW + dw) / 2f, (pageH + dh) / 2f)
                canvas.drawBitmap(rotated, null, dest, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                pdf.finishPage(page)
                if (rotated !== bmp) rotated.recycle()
            }
            FileOutputStream(outFile).use { pdf.writeTo(it) }
        } finally {
            pdf.close()
        }
    }

    private fun importSingleUri(uri: Uri): PreparedDocument {
        val mime = context.contentResolver.getType(uri)
            ?: if (uri.toString().endsWith(".pdf", true)) "application/pdf" else "image/jpeg"
        val displayName = queryDisplayName(uri)
            ?: if (mime.equals("application/pdf", true)) "document.pdf" else "image.jpg"
        val ext = displayName.substringAfterLast(".", if (mime.equals("application/pdf", true)) "pdf" else "jpg")
        val destFile = File(workDir, "in_${UUID.randomUUID().toString().take(8)}.$ext")

        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destFile).use { output -> input.copyTo(output) }
        } ?: error("Cannot read selected file")

        val isPdf = mime.equals("application/pdf", true) || destFile.extension.equals("pdf", true)
        if (isPdf) {
            val pageCount = countPdfPages(destFile).coerceAtLeast(1)
            val dims = pdfFirstPageMetrics(destFile)
            val preview = renderPdfFirstPage(destFile, maxWidth = 900)
            return PreparedDocument(
                id = UUID.randomUUID().toString(),
                displayName = displayName,
                mimeType = "application/pdf",
                file = destFile,
                pageCount = pageCount,
                sizeBytes = destFile.length(),
                previewBitmap = preview,
                sourceWidthPx = dims.first,
                sourceHeightPx = dims.second,
                sourceDpiX = 72f,
                sourceDpiY = 72f
            )
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(destFile.absolutePath, bounds)
            val exifRot = runCatching { exifRotationDegrees(ExifInterface(destFile.absolutePath)) }.getOrDefault(0)
            val (dpiX, dpiY) = readImageDpi(destFile)
            val rawW = bounds.outWidth.coerceAtLeast(1)
            val rawH = bounds.outHeight.coerceAtLeast(1)
            val effW = if (exifRot == 90 || exifRot == 270) rawH else rawW
            val effH = if (exifRot == 90 || exifRot == 270) rawW else rawH
            val effDpiX = if (exifRot == 90 || exifRot == 270) dpiY else dpiX
            val effDpiY = if (exifRot == 90 || exifRot == 270) dpiX else dpiY
            val preview = decodeBitmapFromFile(destFile, maxDim = 900)
            return PreparedDocument(
                id = UUID.randomUUID().toString(),
                displayName = displayName,
                mimeType = mime,
                file = destFile,
                pageCount = 1,
                sizeBytes = destFile.length(),
                previewBitmap = preview,
                sourceWidthPx = effW,
                sourceHeightPx = effH,
                sourceDpiX = effDpiX,
                sourceDpiY = effDpiY
            )
        }
    }

    /**
     * Reads embedded DPI from JPEG JFIF (APP0) or PNG (pHYs) headers, falling back to 96 DPI
     * (standard screen/image assumption when no DPI metadata is embedded).
     */
    private fun readImageDpi(file: File): Pair<Float, Float> = runCatching {
        val bytes = file.inputStream().use { inp ->
            val maxRead = 65536
            val buf = ByteArray(maxRead)
            val n = inp.read(buf)
            if (n > 0) buf.copyOf(n) else ByteArray(0)
        }
        // PNG signature + pHYs chunk
        if (bytes.size > 33 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte()) {
            var pos = 8
            while (pos + 12 <= bytes.size) {
                val len = ((bytes[pos].toInt() and 0xFF) shl 24) or
                    ((bytes[pos + 1].toInt() and 0xFF) shl 16) or
                    ((bytes[pos + 2].toInt() and 0xFF) shl 8) or
                    (bytes[pos + 3].toInt() and 0xFF)
                val type = String(bytes, pos + 4, 4, Charsets.US_ASCII)
                if (type == "pHYs" && len == 9 && pos + 8 + 9 <= bytes.size) {
                    val dataPos = pos + 8
                    val ppuX = ((bytes[dataPos].toInt() and 0xFF) shl 24) or
                        ((bytes[dataPos + 1].toInt() and 0xFF) shl 16) or
                        ((bytes[dataPos + 2].toInt() and 0xFF) shl 8) or
                        (bytes[dataPos + 3].toInt() and 0xFF)
                    val ppuY = ((bytes[dataPos + 4].toInt() and 0xFF) shl 24) or
                        ((bytes[dataPos + 5].toInt() and 0xFF) shl 16) or
                        ((bytes[dataPos + 6].toInt() and 0xFF) shl 8) or
                        (bytes[dataPos + 7].toInt() and 0xFF)
                    val unit = bytes[dataPos + 8].toInt() and 0xFF
                    if (unit == 1 && ppuX > 0 && ppuY > 0) {
                        val dx = (ppuX * 0.0254f).coerceIn(36f, 2400f)
                        val dy = (ppuY * 0.0254f).coerceIn(36f, 2400f)
                        return@runCatching dx to dy
                    }
                }
                if (len < 0 || pos + 12 + len > bytes.size) break
                pos += 12 + len
            }
        }
        // JPEG JFIF APP0 header
        if (bytes.size >= 18 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) {
            var pos = 2
            while (pos + 4 < bytes.size) {
                if (bytes[pos] != 0xFF.toByte()) break
                val marker = bytes[pos + 1].toInt() and 0xFF
                if (marker == 0xDA || marker == 0xD9) break
                val segLen = ((bytes[pos + 2].toInt() and 0xFF) shl 8) or (bytes[pos + 3].toInt() and 0xFF)
                if (marker == 0xE0 && pos + 18 <= bytes.size &&
                    bytes[pos + 4] == 'J'.code.toByte() && bytes[pos + 5] == 'F'.code.toByte() &&
                    bytes[pos + 6] == 'I'.code.toByte() && bytes[pos + 7] == 'F'.code.toByte()
                ) {
                    val units = bytes[pos + 11].toInt() and 0xFF
                    val xd = ((bytes[pos + 12].toInt() and 0xFF) shl 8) or (bytes[pos + 13].toInt() and 0xFF)
                    val yd = ((bytes[pos + 14].toInt() and 0xFF) shl 8) or (bytes[pos + 15].toInt() and 0xFF)
                    if (units == 1 && xd > 10 && yd > 10) {
                        return@runCatching xd.toFloat().coerceIn(36f, 2400f) to yd.toFloat().coerceIn(36f, 2400f)
                    }
                    if (units == 2 && xd > 10 && yd > 10) {
                        return@runCatching (xd * 2.54f).coerceIn(36f, 2400f) to (yd * 2.54f).coerceIn(36f, 2400f)
                    }
                }
                if (segLen < 2) break
                pos += 2 + segLen
            }
        }
        96f to 96f
    }.getOrDefault(96f to 96f)

    private fun queryDisplayName(uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    private fun countPdfPages(file: File): Int = runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer -> renderer.pageCount }
        }
    }.getOrDefault(1)

    private fun pdfFirstPageMetrics(file: File): Pair<Int, Int> = runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (renderer.pageCount == 0) return 595 to 842
                renderer.openPage(0).use { page ->
                    page.width.coerceAtLeast(1) to page.height.coerceAtLeast(1)
                }
            }
        }
    }.getOrDefault(595 to 842)

    private fun renderPdfFirstPage(file: File, maxWidth: Int): Bitmap? = runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (renderer.pageCount == 0) return null
                renderer.openPage(0).use { page ->
                    val scale = maxWidth.toFloat() / page.width.coerceAtLeast(1)
                    val w = (page.width * scale).toInt().coerceAtLeast(1)
                    val h = (page.height * scale).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }
        }
    }.getOrNull()

    private fun paperPoints(paperSize: PaperSize, landscape: Boolean): Pair<Int, Int> {
        val shortPts = (minOf(paperSize.widthMm, paperSize.heightMm) * 72f / 25.4f).toInt()
        val longPts = (maxOf(paperSize.widthMm, paperSize.heightMm) * 72f / 25.4f).toInt()
        return if (landscape) longPts to shortPts else shortPts to longPts
    }

    private fun rotateBitmapIfNeeded(bitmap: Bitmap, degrees: Int): Bitmap {
        val normalized = ((degrees % 360) + 360) % 360
        if (normalized == 0) return bitmap
        val matrix = Matrix().apply { postRotate(normalized.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun decodeBitmapFromUri(uri: Uri, maxDim: Int): Bitmap? = runCatching {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }
        val sample = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDim)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return null
        val exifRot = context.contentResolver.openInputStream(uri)?.use {
            exifRotationDegrees(ExifInterface(it))
        } ?: 0
        applyRotationAndRecycle(raw, exifRot)
    }.getOrNull()

    private fun decodeBitmapFromFile(file: File, maxDim: Int): Bitmap? = runCatching {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        val sample = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDim)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
        val exifRot = runCatching { exifRotationDegrees(ExifInterface(file.absolutePath)) }.getOrDefault(0)
        applyRotationAndRecycle(raw, exifRot)
    }.getOrNull()

    private fun exifRotationDegrees(exif: ExifInterface): Int = when (
        exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    ) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
    }

    private fun applyRotationAndRecycle(raw: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0) return raw
        val rotated = rotateBitmapIfNeeded(raw, degrees)
        if (rotated !== raw) raw.recycle()
        return rotated
    }

    private val pdfRenderLock = Any()

    suspend fun renderPdfPage(file: File, pageIndex: Int, maxWidth: Int = 960): Bitmap? =
        withContext(Dispatchers.IO) {
            synchronized(pdfRenderLock) {
                runCatching {
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            if (renderer.pageCount == 0 || pageIndex !in 0 until renderer.pageCount) return@runCatching null
                            renderer.openPage(pageIndex).use { page ->
                                val scale = maxWidth.toFloat() / page.width.coerceAtLeast(1)
                                val w = (page.width * scale).toInt().coerceAtLeast(1)
                                val h = (page.height * scale).toInt().coerceAtLeast(1)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                bmp
                            }
                        }
                    }
                }.getOrNull()
            }
        }

    suspend fun pdfPageMetrics(file: File, pageIndex: Int): Pair<Int, Int> =
        withContext(Dispatchers.IO) {
            synchronized(pdfRenderLock) {
                runCatching {
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            if (renderer.pageCount == 0 || pageIndex !in 0 until renderer.pageCount) {
                                return@runCatching 595 to 842
                            }
                            renderer.openPage(pageIndex).use { page ->
                                page.width.coerceAtLeast(1) to page.height.coerceAtLeast(1)
                            }
                        }
                    }
                }.getOrDefault(595 to 842)
            }
        }

    private fun cropBitmapIfNeeded(src: Bitmap, crop: CropRect): Bitmap {
        val norm = crop.normalized(0.05f)
        if (norm.isFullPage) return src
        val x = (norm.left * src.width).roundToInt().coerceIn(0, (src.width - 1).coerceAtLeast(0))
        val y = (norm.top * src.height).roundToInt().coerceIn(0, (src.height - 1).coerceAtLeast(0))
        val w = (norm.width * src.width).roundToInt().coerceIn(1, (src.width - x).coerceAtLeast(1))
        val h = (norm.height * src.height).roundToInt().coerceIn(1, (src.height - y).coerceAtLeast(1))
        val cropped = Bitmap.createBitmap(src, x, y, w, h)
        if (cropped !== src) src.recycle()
        return cropped
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        val largest = maxOf(width, height)
        while (largest / sample > maxDim) sample *= 2
        return sample
    }
}
