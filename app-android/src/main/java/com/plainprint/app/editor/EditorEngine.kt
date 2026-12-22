package com.plainprint.app.editor

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.plainprint.core.model.*
import com.plainprint.core.util.LayoutPlanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

data class EditablePage(
    val id: String = UUID.randomUUID().toString(),
    val sourceFile: File,
    val adjustments: PageAdjustments = PageAdjustments(),
    val annotations: List<AnnotationItem> = emptyList(),
    val sourceLabel: String = "Page"
)

class EditorEngine(private val context: Context) {

    private val editorDir: File
        get() = File(context.cacheDir, "plainprint_editor").apply { mkdirs() }

    private val savedDocsDir: File
        get() = File(context.filesDir, "documents").apply { mkdirs() }

    fun cleanupStaleTempFiles() {
        runCatching {
            val cutoff = System.currentTimeMillis() - 6 * 60 * 60 * 1000L
            editorDir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
        }
    }

    suspend fun importFromScannedPages(pages: List<ScannedPage>): Result<List<EditablePage>> =
        withContext(Dispatchers.IO) {
            runCatching {
                pages.mapIndexed { idx, p ->
                    val file = File(editorDir, "scan_${UUID.randomUUID().toString().take(8)}.jpg")
                    file.writeBytes(p.bytes)
                    EditablePage(
                        sourceFile = file,
                        adjustments = PageAdjustments(rotationDegrees = p.rotationDegrees),
                        sourceLabel = "Scan ${idx + 1}"
                    )
                }
            }
        }

    suspend fun importFromUris(uris: List<Uri>): Result<List<EditablePage>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val pages = mutableListOf<EditablePage>()
                for (uri in uris) {
                    val mime = context.contentResolver.getType(uri).orEmpty()
                    val isPdf = mime.equals("application/pdf", true) ||
                        uri.toString().endsWith(".pdf", true)

                    if (isPdf) {
                        val tmpPdf = File(editorDir, "src_${UUID.randomUUID().toString().take(8)}.pdf")
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(tmpPdf).use { output -> input.copyTo(output) }
                        } ?: error("Cannot read PDF")
                        pages += extractPdfToEditablePages(tmpPdf)
                        tmpPdf.delete()
                    } else {
                        val bmp = decodeBitmapFromUri(uri, maxDim = 2400)
                            ?: error("Cannot read image")
                        try {
                            val outFile = File(editorDir, "img_${UUID.randomUUID().toString().take(8)}.jpg")
                            FileOutputStream(outFile).use { out ->
                                bmp.compress(Bitmap.CompressFormat.JPEG, 94, out)
                            }
                            pages += EditablePage(sourceFile = outFile, sourceLabel = "Image")
                        } finally {
                            bmp.recycle()
                        }
                    }
                }
                require(pages.isNotEmpty()) { "No pages could be imported" }
                pages
            }
        }

    suspend fun importFromFile(file: File, isPdf: Boolean): Result<List<EditablePage>> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (isPdf) {
                    extractPdfToEditablePages(file)
                } else {
                    val bmp = decodeBitmapFromFile(file, maxDim = 2400) ?: error("Cannot decode image")
                    try {
                        val copy = File(editorDir, "img_${UUID.randomUUID().toString().take(8)}.jpg")
                        FileOutputStream(copy).use { out ->
                            bmp.compress(Bitmap.CompressFormat.JPEG, 94, out)
                        }
                        listOf(EditablePage(sourceFile = copy, sourceLabel = file.nameWithoutExtension))
                    } finally {
                        bmp.recycle()
                    }
                }
            }
        }

    suspend fun renderPagePreview(
        page: EditablePage,
        maxDim: Int = 1100,
        includeAnnotations: Boolean = true
    ): Bitmap? = withContext(Dispatchers.IO) {
        renderEditedBitmap(page, maxDim = maxDim, includeAnnotations = includeAnnotations)
    }

    suspend fun renderPageThumbnail(page: EditablePage): Bitmap? = withContext(Dispatchers.IO) {
        renderEditedBitmap(page, maxDim = 260, includeAnnotations = true)
    }

    suspend fun autoDetectCrop(page: EditablePage): CropRect = withContext(Dispatchers.IO) {
        val raw = decodeBitmapFromFile(page.sourceFile, maxDim = 480) ?: return@withContext CropRect.FULL
        val rotated = rotateBitmapIfNeeded(raw, page.adjustments.rotationDegrees)
        try {
            detectContentBounds(rotated)
        } finally {
            if (rotated !== raw) rotated.recycle()
            raw.recycle()
        }
    }

    suspend fun renderSheetPreview(
        pages: List<EditablePage>,
        paperSize: PaperSize,
        layoutSettings: LayoutSettings,
        sheetIndex: Int = 0
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (pages.isEmpty()) return@withContext null
        val pageLandscapeFlags = pages.map { isEditedLandscape(it) }
        val plans = LayoutPlanner.planSheets(
            pageCount = pages.size,
            paperSize = paperSize,
            settings = layoutSettings,
            pageIsLandscape = { idx -> pageLandscapeFlags.getOrElse(idx) { false } }
        )
        val plan = plans.getOrNull(sheetIndex) ?: plans.firstOrNull() ?: return@withContext null

        val targetMaxPx = 1100f
        val scale = targetMaxPx / maxOf(plan.sheetWidthPts, plan.sheetHeightPts)
        val wPx = (plan.sheetWidthPts * scale).roundToInt().coerceAtLeast(100)
        val hPx = (plan.sheetHeightPts * scale).roundToInt().coerceAtLeast(100)

        val sheetBmp = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheetBmp)
        canvas.drawColor(Color.WHITE)

        val renderedCache = mutableMapOf<Int, Bitmap>()
        try {
            for (slot in plan.slots) {
                val page = pages.getOrNull(slot.pageIndex) ?: continue
                val pageBmp = renderedCache[slot.pageIndex]
                    ?: renderEditedBitmap(page, maxDim = 900, includeAnnotations = true)
                        ?.also { renderedCache[slot.pageIndex] = it }
                    ?: continue
                val destRect = RectF(
                    slot.leftPts * scale,
                    slot.topPts * scale,
                    (slot.leftPts + slot.widthPts) * scale,
                    (slot.topPts + slot.heightPts) * scale
                )
                drawIntoSlot(canvas, pageBmp, destRect, layoutSettings.scaleMode, slot.drawCardFrame)
            }
        } finally {
            renderedCache.values.forEach { it.recycle() }
        }
        sheetBmp
    }

    fun countSheets(
        pages: List<EditablePage>,
        paperSize: PaperSize,
        layoutSettings: LayoutSettings
    ): Int {
        if (pages.isEmpty()) return 0
        val flags = pages.map { isEditedLandscape(it) }
        return LayoutPlanner.planSheets(
            pageCount = pages.size,
            paperSize = paperSize,
            settings = layoutSettings,
            pageIsLandscape = { idx -> flags.getOrElse(idx) { false } }
        ).size
    }

    suspend fun exportComposedPdfFile(
        pages: List<EditablePage>,
        paperSize: PaperSize,
        layoutSettings: LayoutSettings,
        baseName: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(pages.isNotEmpty()) { "No pages to export" }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val safeName = (baseName ?: "Edited_$stamp").replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val finalName = if (safeName.endsWith(".pdf", true)) safeName else "$safeName.pdf"
            val outFile = File(savedDocsDir, finalName)

            val bytes = buildComposedPdfBytes(pages, paperSize, layoutSettings).getOrThrow()
            outFile.writeBytes(bytes)
            outFile
        }
    }

    suspend fun buildComposedPdfBytes(
        pages: List<EditablePage>,
        paperSize: PaperSize,
        layoutSettings: LayoutSettings
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            require(pages.isNotEmpty()) { "No pages to print" }
            val flags = pages.map { isEditedLandscape(it) }
            val plans = LayoutPlanner.planSheets(
                pageCount = pages.size,
                paperSize = paperSize,
                settings = layoutSettings,
                pageIsLandscape = { idx -> flags.getOrElse(idx) { false } }
            )

            val pdf = PdfDocument()
            val out = ByteArrayOutputStream()
            val renderedCache = mutableMapOf<Int, Bitmap>()
            val perSlotMaxDim = when (layoutSettings.preset) {
                LayoutPreset.SINGLE -> 2200
                LayoutPreset.TWO_UP, LayoutPreset.ID_CARD_A4 -> 1500
                LayoutPreset.FOUR_UP, LayoutPreset.PHOTO_GRID -> 1100
            }

            try {
                for (plan in plans) {
                    val pageInfo = PdfDocument.PageInfo.Builder(
                        plan.sheetWidthPts.roundToInt().coerceAtLeast(100),
                        plan.sheetHeightPts.roundToInt().coerceAtLeast(100),
                        plan.sheetNumber
                    ).create()
                    val pdfPage = pdf.startPage(pageInfo)
                    pdfPage.canvas.drawColor(Color.WHITE)

                    for (slot in plan.slots) {
                        val page = pages.getOrNull(slot.pageIndex) ?: continue
                        val pageBmp = renderedCache[slot.pageIndex]
                            ?: renderEditedBitmap(page, maxDim = perSlotMaxDim, includeAnnotations = true)
                                ?.also { renderedCache[slot.pageIndex] = it }
                            ?: continue
                        val destRect = RectF(
                            slot.leftPts,
                            slot.topPts,
                            slot.leftPts + slot.widthPts,
                            slot.topPts + slot.heightPts
                        )
                        drawIntoSlot(
                            pdfPage.canvas,
                            pageBmp,
                            destRect,
                            layoutSettings.scaleMode,
                            slot.drawCardFrame
                        )
                    }
                    pdf.finishPage(pdfPage)
                }
                pdf.writeTo(out)
            } finally {
                renderedCache.values.forEach { it.recycle() }
                pdf.close()
            }
            out.toByteArray()
        }
    }

    private fun extractPdfToEditablePages(pdfFile: File): List<EditablePage> {
        val result = mutableListOf<EditablePage>()
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                for (i in 0 until renderer.pageCount) {
                    renderer.openPage(i).use { src ->
                        val scale = (1800f / maxOf(src.width, src.height)).coerceIn(1.0f, 3.0f)
                        val w = (src.width * scale).roundToInt().coerceAtLeast(200)
                        val h = (src.height * scale).roundToInt().coerceAtLeast(200)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        src.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                        val outFile = File(editorDir, "pdfp_${UUID.randomUUID().toString().take(8)}.jpg")
                        FileOutputStream(outFile).use { out ->
                            bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
                        }
                        bmp.recycle()
                        result += EditablePage(sourceFile = outFile, sourceLabel = "Page ${i + 1}")
                    }
                }
            }
        }
        return result
    }

    private fun isEditedLandscape(page: EditablePage): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(page.sourceFile.absolutePath, bounds)
        val rot = ((page.adjustments.rotationDegrees % 360) + 360) % 360
        val rawW = if (rot == 90 || rot == 270) bounds.outHeight else bounds.outWidth
        val rawH = if (rot == 90 || rot == 270) bounds.outWidth else bounds.outHeight
        val crop = page.adjustments.crop.normalized()
        val effW = rawW * crop.width
        val effH = rawH * crop.height
        return effW > effH
    }

    private fun renderEditedBitmap(
        page: EditablePage,
        maxDim: Int,
        includeAnnotations: Boolean
    ): Bitmap? {
        val decoded = decodeBitmapFromFile(page.sourceFile, maxDim = maxDim) ?: return null
        val rotated = rotateBitmapIfNeeded(decoded, page.adjustments.rotationDegrees)
        if (rotated !== decoded) decoded.recycle()

        val crop = page.adjustments.crop.normalized()
        val cropped = if (!crop.isFullPage) {
            val x = (crop.left * rotated.width).roundToInt().coerceIn(0, rotated.width - 1)
            val y = (crop.top * rotated.height).roundToInt().coerceIn(0, rotated.height - 1)
            val w = (crop.width * rotated.width).roundToInt().coerceIn(1, rotated.width - x)
            val h = (crop.height * rotated.height).roundToInt().coerceIn(1, rotated.height - y)
            val c = Bitmap.createBitmap(rotated, x, y, w, h)
            rotated.recycle()
            c
        } else {
            rotated
        }

        val filtered = applyCleanupAndTone(cropped, page.adjustments)
        if (filtered !== cropped) cropped.recycle()

        val mutable = if (filtered.isMutable && filtered.config == Bitmap.Config.ARGB_8888) {
            filtered
        } else {
            val copy = filtered.copy(Bitmap.Config.ARGB_8888, true)
            filtered.recycle()
            copy
        }

        if (includeAnnotations && page.annotations.isNotEmpty()) {
            drawAnnotations(Canvas(mutable), mutable.width.toFloat(), mutable.height.toFloat(), page.annotations)
        }
        return mutable
    }

    private fun applyCleanupAndTone(src: Bitmap, adj: PageAdjustments): Bitmap {
        val needsColorMatrix = adj.filter == CleanupFilter.GRAYSCALE ||
            abs(adj.brightness) > 0.01f ||
            abs(adj.contrast - 1f) > 0.01f

        val toned = if (needsColorMatrix && adj.filter != CleanupFilter.AUTO_ENHANCE && adj.filter != CleanupFilter.BW_THRESHOLD) {
            val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val cm = buildToneMatrix(
                grayscale = adj.filter == CleanupFilter.GRAYSCALE,
                brightness = adj.brightness,
                contrast = adj.contrast
            )
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(cm)
            }
            canvas.drawBitmap(src, 0f, 0f, paint)
            out
        } else {
            src
        }

        return when (adj.filter) {
            CleanupFilter.NONE, CleanupFilter.GRAYSCALE -> toned
            CleanupFilter.AUTO_ENHANCE -> applyAutoEnhanceFilter(toned, adj.brightness, adj.contrast)
            CleanupFilter.BW_THRESHOLD -> applyAdaptiveBwFilter(toned, adj.brightness, adj.contrast)
        }
    }

    private fun buildToneMatrix(grayscale: Boolean, brightness: Float, contrast: Float): ColorMatrix {
        val cm = ColorMatrix()
        if (grayscale) {
            cm.setSaturation(0f)
        }
        val c = contrast.coerceIn(0.2f, 2.0f)
        val b = (brightness.coerceIn(-0.5f, 0.5f)) * 255f
        val t = (1f - c) * 128f + b
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, t,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(contrastMatrix)
        return cm
    }

    /**
     * Brightens paper background to crisp white and deepens dark text while keeping color ink.
     */
    private fun applyAutoEnhanceFilter(src: Bitmap, brightness: Float, contrast: Float): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        // Estimate paper white point from histogram of luminance (90th percentile)
        val hist = IntArray(256)
        val step = maxOf(1, pixels.size / 15000)
        var sampled = 0
        for (i in pixels.indices step step) {
            val px = pixels[i]
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            val lum = (77 * r + 150 * g + 29 * b) shr 8
            hist[lum]++
            sampled++
        }
        var acc = 0
        var whitePt = 215
        val target = (sampled * 0.86f).roundToInt()
        for (v in 255 downTo 140) {
            acc += hist[v]
            if (acc >= sampled - target) {
                whitePt = v.coerceIn(165, 245)
                break
            }
        }
        val blackPt = (35 - brightness * 40f).roundToInt().coerceIn(8, 70)
        val gain = (255f / (whitePt - blackPt).coerceAtLeast(40)) * contrast.coerceIn(0.2f, 2.0f)

        for (i in pixels.indices) {
            val px = pixels[i]
            val a = px ushr 24
            var r = (((((px shr 16) and 0xFF) - blackPt) * gain)).roundToInt()
            var g = (((((px shr 8) and 0xFF) - blackPt) * gain)).roundToInt()
            var b = ((((px and 0xFF) - blackPt) * gain)).roundToInt()
            r = r.coerceIn(0, 255)
            g = g.coerceIn(0, 255)
            b = b.coerceIn(0, 255)
            pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Local adaptive thresholding via integral image for crisp B&W receipts & text documents.
     */
    private fun applyAdaptiveBwFilter(src: Bitmap, brightness: Float, contrast: Float): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        val lum = IntArray(w * h)
        for (i in pixels.indices) {
            val px = pixels[i]
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            lum[i] = (77 * r + 150 * g + 29 * b) shr 8
        }

        // Build integral image (1-based padded)
        val iw = w + 1
        val integral = LongArray(iw * (h + 1))
        for (y in 0 until h) {
            var rowSum = 0L
            val yOff = y * w
            val iRow = (y + 1) * iw
            val prevRow = y * iw
            for (x in 0 until w) {
                rowSum += lum[yOff + x]
                integral[iRow + x + 1] = integral[prevRow + x + 1] + rowSum
            }
        }

        val radius = maxOf(10, minOf(w, h) / 28)
        // Higher brightness lowers threshold bias (whiter), higher contrast raises aggressiveness
        val bias = (12f - brightness * 24f + (contrast - 1f) * 8f).roundToInt().coerceIn(2, 32)

        for (y in 0 until h) {
            val y0 = maxOf(0, y - radius)
            val y1 = minOf(h - 1, y + radius)
            for (x in 0 until w) {
                val x0 = maxOf(0, x - radius)
                val x1 = minOf(w - 1, x + radius)
                val count = (x1 - x0 + 1) * (y1 - y0 + 1)
                val sum = integral[(y1 + 1) * iw + (x1 + 1)] -
                    integral[y0 * iw + (x1 + 1)] -
                    integral[(y1 + 1) * iw + x0] +
                    integral[y0 * iw + x0]
                val localMean = (sum / count).toInt()
                val v = lum[y * w + x]
                pixels[y * w + x] = if (v < localMean - bias) Color.BLACK else Color.WHITE
            }
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    private fun detectContentBounds(bmp: Bitmap): CropRect {
        val w = bmp.width
        val h = bmp.height
        if (w < 40 || h < 40) return CropRect.FULL
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)

        // Compare row/col luminance against outer border average to find inner document edges
        var borderSum = 0L
        var borderCount = 0
        for (x in 0 until w) {
            borderSum += luma(pixels[x]) + luma(pixels[(h - 1) * w + x])
            borderCount += 2
        }
        val borderMean = (borderSum / borderCount.coerceAtLeast(1)).toInt()

        fun isContentRow(y: Int): Boolean {
            var diffHits = 0
            val rowOff = y * w
            for (x in 0 until w step 2) {
                val l = luma(pixels[rowOff + x])
                if (abs(l - borderMean) > 22 || (borderMean > 220 && l < 195)) {
                    diffHits++
                }
            }
            return diffHits > (w / 24)
        }

        fun isContentCol(x: Int): Boolean {
            var diffHits = 0
            for (y in 0 until h step 2) {
                val l = luma(pixels[y * w + x])
                if (abs(l - borderMean) > 22 || (borderMean > 220 && l < 195)) {
                    diffHits++
                }
            }
            return diffHits > (h / 24)
        }

        var top = 0
        while (top < h / 3 && !isContentRow(top)) top++
        var bottom = h - 1
        while (bottom > (h * 2) / 3 && !isContentRow(bottom)) bottom--
        var left = 0
        while (left < w / 3 && !isContentCol(left)) left++
        var right = w - 1
        while (right > (w * 2) / 3 && !isContentCol(right)) right--

        val padX = (w * 0.02f).roundToInt()
        val padY = (h * 0.02f).roundToInt()
        val lNorm = ((left - padX).coerceAtLeast(0)).toFloat() / w
        val tNorm = ((top - padY).coerceAtLeast(0)).toFloat() / h
        val rNorm = ((right + padX).coerceAtMost(w)).toFloat() / w
        val bNorm = ((bottom + padY).coerceAtMost(h)).toFloat() / h
        return CropRect(lNorm, tNorm, rNorm, bNorm).normalized()
    }

    private fun luma(px: Int): Int =
        (77 * ((px shr 16) and 0xFF) + 150 * ((px shr 8) and 0xFF) + 29 * (px and 0xFF)) shr 8

    private fun drawAnnotations(
        canvas: Canvas,
        width: Float,
        height: Float,
        annotations: List<AnnotationItem>
    ) {
        for (item in annotations) {
            when (item) {
                is AnnotationItem.RedactionBox -> {
                    val r = item.rect.normalized(0.01f)
                    val paint = Paint().apply {
                        color = item.colorArgb
                        style = Paint.Style.FILL
                    }
                    canvas.drawRect(
                        r.left * width,
                        r.top * height,
                        r.right * width,
                        r.bottom * height,
                        paint
                    )
                }

                is AnnotationItem.TextStamp -> {
                    val textSizePx = (width * item.widthFraction * 0.17f).coerceIn(14f, width * 0.12f)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = item.colorArgb
                        textSize = textSizePx
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        textAlign = Paint.Align.CENTER
                    }
                    val cx = item.x * width
                    val cy = item.y * height
                    val textW = paint.measureText(item.text)
                    val fm = paint.fontMetrics
                    val textH = fm.descent - fm.ascent
                    val padH = textSizePx * 0.35f
                    val padV = textSizePx * 0.25f

                    val bgRect = RectF(
                        cx - textW / 2f - padH,
                        cy - textH / 2f - padV,
                        cx + textW / 2f + padH,
                        cy + textH / 2f + padV
                    )
                    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb(225, 255, 255, 255)
                        style = Paint.Style.FILL
                    }
                    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = item.colorArgb
                        style = Paint.Style.STROKE
                        strokeWidth = maxOf(2f, textSizePx * 0.08f)
                    }
                    canvas.drawRoundRect(bgRect, 8f, 8f, bgPaint)
                    canvas.drawRoundRect(bgRect, 8f, 8f, borderPaint)
                    val baseline = cy - (fm.ascent + fm.descent) / 2f
                    canvas.drawText(item.text, cx, baseline, paint)
                }

                is AnnotationItem.SignatureOverlay -> {
                    val box = item.bounds.normalized(0.03f)
                    val boxLeft = box.left * width
                    val boxTop = box.top * height
                    val boxW = box.width * width
                    val boxH = box.height * height
                    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = item.colorArgb
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                        strokeWidth = maxOf(2.5f, boxW * item.strokeWidthFraction)
                    }
                    for (stroke in item.strokes) {
                        if (stroke.size < 2) continue
                        val path = Path()
                        path.moveTo(boxLeft + stroke.first().x * boxW, boxTop + stroke.first().y * boxH)
                        for (i in 1 until stroke.size) {
                            path.lineTo(boxLeft + stroke[i].x * boxW, boxTop + stroke[i].y * boxH)
                        }
                        canvas.drawPath(path, strokePaint)
                    }
                }
            }
        }
    }

    private fun drawIntoSlot(
        canvas: Canvas,
        bmp: Bitmap,
        slotRect: RectF,
        scaleMode: ScaleMode,
        drawFrame: Boolean
    ) {
        val availW = slotRect.width()
        val availH = slotRect.height()
        val scale = when (scaleMode) {
            ScaleMode.FILL -> maxOf(availW / bmp.width, availH / bmp.height)
            ScaleMode.FIT, ScaleMode.MARGINS -> minOf(availW / bmp.width, availH / bmp.height)
        }
        val drawW = bmp.width * scale
        val drawH = bmp.height * scale
        val left = slotRect.left + (availW - drawW) / 2f
        val top = slotRect.top + (availH - drawH) / 2f
        val dest = RectF(left, top, left + drawW, top + drawH)

        canvas.save()
        canvas.clipRect(slotRect)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(bmp, null, dest, paint)
        canvas.restore()

        if (drawFrame) {
            val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(95, 100, 116, 139)
                style = Paint.Style.STROKE
                strokeWidth = 1.2f
                pathEffect = DashPathEffect(floatArrayOf(6f, 4f), 0f)
            }
            canvas.drawRect(slotRect, framePaint)
        }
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
