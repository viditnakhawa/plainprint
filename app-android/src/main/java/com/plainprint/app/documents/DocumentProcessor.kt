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
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.plainprint.core.model.PaperSize
import com.plainprint.core.model.ScannedPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class PreparedDocument(
    val id: String,
    val displayName: String,
    val mimeType: String,
    val file: File,
    val pageCount: Int,
    val sizeBytes: Long,
    val previewBitmap: Bitmap?
) {
    val isPdf: Boolean get() = mimeType.equals("application/pdf", ignoreCase = true)
}

class DocumentProcessor(private val context: Context) {

    private val workDir: File
        get() = File(context.cacheDir, "plainprint_docs").apply { mkdirs() }

    private val savedDocsDir: File
        get() = File(context.filesDir, "documents").apply { mkdirs() }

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
                // Combine multiple shared/picked images into a single print-ready PDF
                val bitmaps = uris.mapNotNull { uri ->
                    decodeBitmapFromUri(uri, maxDim = 2200)
                }
                require(bitmaps.isNotEmpty()) { "Could not read selected images" }
                val outFile = File(workDir, "combined_${UUID.randomUUID().toString().take(8)}.pdf")
                writeBitmapsToPdf(bitmaps.map { it to 0 }, outFile, PaperSize.A4)
                val preview = renderPdfFirstPage(outFile, maxWidth = 900)
                bitmaps.forEach { it.recycle() }
                PreparedDocument(
                    id = UUID.randomUUID().toString(),
                    displayName = "Combined (${uris.size} images).pdf",
                    mimeType = "application/pdf",
                    file = outFile,
                    pageCount = uris.size,
                    sizeBytes = outFile.length(),
                    previewBitmap = preview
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
            val pdfFile = buildPdfFromScannedPages(pages, title)
            val preview = renderPdfFirstPage(pdfFile, maxWidth = 900)
            PreparedDocument(
                id = UUID.randomUUID().toString(),
                displayName = pdfFile.name,
                mimeType = "application/pdf",
                file = pdfFile,
                pageCount = pages.size,
                sizeBytes = pdfFile.length(),
                previewBitmap = preview
            )
        }
    }

    suspend fun prepareFromPdfFile(
        pdfFile: File,
        displayName: String = pdfFile.name
    ): Result<PreparedDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val pages = countPdfPages(pdfFile).coerceAtLeast(1)
            val preview = renderPdfFirstPage(pdfFile, maxWidth = 900)
            PreparedDocument(
                id = UUID.randomUUID().toString(),
                displayName = displayName,
                mimeType = "application/pdf",
                file = pdfFile,
                pageCount = pages,
                sizeBytes = pdfFile.length(),
                previewBitmap = preview
            )
        }
    }

    suspend fun buildPrintablePdfBytes(
        document: PreparedDocument,
        selectedZeroBasedPages: List<Int>,
        paperSize: PaperSize,
        grayscale: Boolean
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            // Fast path: full original PDF, color unchanged -> send original bytes untouched!
            if (document.isPdf &&
                selectedZeroBasedPages.size == document.pageCount &&
                selectedZeroBasedPages == (0 until document.pageCount).toList() &&
                !grayscale
            ) {
                return@runCatching document.file.readBytes()
            }

            if (document.isPdf) {
                return@runCatching rebuildPdfSubset(
                    sourcePdf = document.file,
                    pages = selectedZeroBasedPages,
                    paperSize = paperSize,
                    grayscale = grayscale
                )
            }

            // Image document -> wrap into clean PDF sized to target paper
            val bmp = decodeBitmapFromFile(document.file, maxDim = 2400)
                ?: error("Could not decode image for printing")
            try {
                val out = ByteArrayOutputStream()
                val pdf = PdfDocument()
                val (pageW, pageH) = paperPoints(paperSize, landscape = bmp.width > bmp.height)
                val info = PdfDocument.PageInfo.Builder(pageW, pageH, 1).create()
                val page = pdf.startPage(info)
                drawBitmapFit(page.canvas, bmp, 0, pageW, pageH, grayscale)
                pdf.finishPage(page)
                pdf.writeTo(out)
                pdf.close()
                out.toByteArray()
            } finally {
                bmp.recycle()
            }
        }
    }

    suspend fun buildPdfFromScannedPages(
        pages: List<ScannedPage>,
        baseName: String? = null
    ): File = withContext(Dispatchers.IO) {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeBase = (baseName ?: "Scan_$stamp").replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val fileName = if (safeBase.endsWith(".pdf", true)) safeBase else "$safeBase.pdf"
        val outFile = File(savedDocsDir, fileName)

        val items = mutableListOf<Pair<Bitmap, Int>>()
        try {
            pages.forEach { p ->
                val bmp = BitmapFactory.decodeByteArray(p.bytes, 0, p.bytes.size)
                    ?: error("Failed to decode scanned page ${p.pageNumber}")
                items.add(bmp to p.rotationDegrees)
            }
            writeBitmapsToPdf(items, outFile, PaperSize.A4)
        } finally {
            items.forEach { (bmp, _) -> bmp.recycle() }
        }
        outFile
    }

    suspend fun saveToPublicDownloads(file: File, mimeType: String): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                        put(MediaStore.Downloads.MIME_TYPE, mimeType)
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/PlainPrint")
                    }
                    val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: error("Could not create file in Downloads")
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        file.inputStream().use { it.copyTo(out) }
                    } ?: error("Could not write to Downloads")
                    uri
                } else {
                    val targetDir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                        "PlainPrint"
                    ).apply { mkdirs() }
                    val target = File(targetDir, file.name)
                    file.copyTo(target, overwrite = true)
                    shareableUriForFile(target)
                }
            }
        }

    suspend fun saveScannedImagesToPublic(pages: List<ScannedPage>): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                var saved = 0
                pages.forEachIndexed { idx, page ->
                    val name = "Scan_${stamp}_p${idx + 1}.jpg"
                    val temp = File(workDir, name)
                    val bmp = BitmapFactory.decodeByteArray(page.bytes, 0, page.bytes.size)
                        ?: return@forEachIndexed
                    val rotated = rotateBitmapIfNeeded(bmp, page.rotationDegrees)
                    try {
                        FileOutputStream(temp).use { out ->
                            rotated.compress(Bitmap.CompressFormat.JPEG, 92, out)
                        }
                    } finally {
                        if (rotated !== bmp) rotated.recycle()
                        bmp.recycle()
                    }
                    saveToPublicDownloads(temp, "image/jpeg").getOrThrow()
                    saved++
                }
                saved
            }
        }

    fun shareFile(file: File, mimeType: String, title: String = "Share Document") {
        val uri = shareableUriForFile(file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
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
        val pageCount: Int
        val preview: Bitmap?
        if (isPdf) {
            pageCount = countPdfPages(destFile).coerceAtLeast(1)
            preview = renderPdfFirstPage(destFile, maxWidth = 900)
        } else {
            pageCount = 1
            preview = decodeBitmapFromFile(destFile, maxDim = 900)
        }

        return PreparedDocument(
            id = UUID.randomUUID().toString(),
            displayName = displayName,
            mimeType = if (isPdf) "application/pdf" else mime,
            file = destFile,
            pageCount = pageCount,
            sizeBytes = destFile.length(),
            previewBitmap = preview
        )
    }

    private fun queryDisplayName(uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    private fun countPdfPages(file: File): Int {
        return runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer -> renderer.pageCount }
            }
        }.getOrDefault(1)
    }

    private fun renderPdfFirstPage(file: File, maxWidth: Int): Bitmap? {
        return runCatching {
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
    }

    private fun rebuildPdfSubset(
        sourcePdf: File,
        pages: List<Int>,
        paperSize: PaperSize,
        grayscale: Boolean
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val pdfDoc = PdfDocument()
        ParcelFileDescriptor.open(sourcePdf, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                pages.forEachIndexed { outIndex, pageIdx ->
                    if (pageIdx in 0 until renderer.pageCount) {
                        renderer.openPage(pageIdx).use { srcPage ->
                            // Render at ~200 DPI equivalent relative to 72pt page
                            val renderScale = 2.5f
                            val rw = (srcPage.width * renderScale).toInt().coerceIn(300, 2200)
                            val rh = (srcPage.height * renderScale).toInt().coerceIn(300, 3100)
                            val bmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.WHITE)
                            srcPage.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)

                            val (pageW, pageH) = paperPoints(paperSize, landscape = srcPage.width > srcPage.height)
                            val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, outIndex + 1).create()
                            val dstPage = pdfDoc.startPage(pageInfo)
                            drawBitmapFit(dstPage.canvas, bmp, 0, pageW, pageH, grayscale)
                            pdfDoc.finishPage(dstPage)
                            bmp.recycle()
                        }
                    }
                }
            }
        }
        pdfDoc.writeTo(out)
        pdfDoc.close()
        return out.toByteArray()
    }

    private fun writeBitmapsToPdf(items: List<Pair<Bitmap, Int>>, outFile: File, paperSize: PaperSize) {
        val pdf = PdfDocument()
        items.forEachIndexed { idx, (bmp, rotation) ->
            val rotated = rotateBitmapIfNeeded(bmp, rotation)
            val (pageW, pageH) = paperPoints(paperSize, landscape = rotated.width > rotated.height)
            val info = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
            val page = pdf.startPage(info)
            drawBitmapFit(page.canvas, rotated, 0, pageW, pageH, grayscale = false)
            pdf.finishPage(page)
            if (rotated !== bmp) rotated.recycle()
        }
        FileOutputStream(outFile).use { pdf.writeTo(it) }
        pdf.close()
    }

    private fun drawBitmapFit(
        canvas: Canvas,
        bmp: Bitmap,
        marginPts: Int,
        pageW: Int,
        pageH: Int,
        grayscale: Boolean
    ) {
        canvas.drawColor(Color.WHITE)
        val availW = (pageW - marginPts * 2).toFloat()
        val availH = (pageH - marginPts * 2).toFloat()
        val scale = minOf(availW / bmp.width, availH / bmp.height)
        val drawW = bmp.width * scale
        val drawH = bmp.height * scale
        val left = (pageW - drawW) / 2f
        val top = (pageH - drawH) / 2f
        val dest = RectF(left, top, left + drawW, top + drawH)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            if (grayscale) {
                colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
            }
        }
        canvas.drawBitmap(bmp, null, dest, paint)
    }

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

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        val largest = maxOf(width, height)
        while (largest / sample > maxDim) sample *= 2
        return sample
    }
}
