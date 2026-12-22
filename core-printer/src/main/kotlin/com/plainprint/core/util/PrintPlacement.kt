package com.plainprint.core.util

import com.plainprint.core.model.PageOrientation
import com.plainprint.core.model.PaperSize
import kotlin.math.max
import kotlin.math.min

/**
 * Physical millimeter layout of a source page/image placed onto a target paper sheet.
 * Shared across live Print preview, PDF export, and PWG Raster rendering so all three match.
 */
data class PrintPlacement(
    val sheetWidthMm: Float,
    val sheetHeightMm: Float,
    val isLandscape: Boolean,
    val effectiveMarginMm: Float,
    val printableLeftMm: Float,
    val printableTopMm: Float,
    val printableWidthMm: Float,
    val printableHeightMm: Float,
    val imageLeftMm: Float,
    val imageTopMm: Float,
    val imageWidthMm: Float,
    val imageHeightMm: Float,
    val visibleWidthMm: Float,
    val visibleHeightMm: Float,
    val fitToPage: Boolean,
    val scalePercent: Int
) {
    val sheetAspect: Float get() = sheetWidthMm / sheetHeightMm.coerceAtLeast(1f)
    val sheetWidthPts: Int get() = (sheetWidthMm * 72f / 25.4f).toInt().coerceAtLeast(1)
    val sheetHeightPts: Int get() = (sheetHeightMm * 72f / 25.4f).toInt().coerceAtLeast(1)

    val printableLeftFrac: Float get() = printableLeftMm / sheetWidthMm.coerceAtLeast(1f)
    val printableTopFrac: Float get() = printableTopMm / sheetHeightMm.coerceAtLeast(1f)
    val printableWidthFrac: Float get() = printableWidthMm / sheetWidthMm.coerceAtLeast(1f)
    val printableHeightFrac: Float get() = printableHeightMm / sheetHeightMm.coerceAtLeast(1f)

    val imageLeftFrac: Float get() = imageLeftMm / sheetWidthMm.coerceAtLeast(1f)
    val imageTopFrac: Float get() = imageTopMm / sheetHeightMm.coerceAtLeast(1f)
    val imageWidthFrac: Float get() = imageWidthMm / sheetWidthMm.coerceAtLeast(1f)
    val imageHeightFrac: Float get() = imageHeightMm / sheetHeightMm.coerceAtLeast(1f)

    companion object {
        fun compute(
            paperSize: PaperSize,
            orientation: PageOrientation,
            sourceWidthPx: Int,
            sourceHeightPx: Int,
            marginMm: Int,
            scalePercent: Int,
            fitToPage: Boolean
        ): PrintPlacement {
            val safeW = sourceWidthPx.coerceAtLeast(1).toFloat()
            val safeH = sourceHeightPx.coerceAtLeast(1).toFloat()
            val isLandscape = when (orientation) {
                PageOrientation.PORTRAIT -> false
                PageOrientation.LANDSCAPE -> true
                PageOrientation.AUTO -> safeW > safeH
            }
            val shortMm = min(paperSize.widthMm, paperSize.heightMm).toFloat()
            val longMm = max(paperSize.widthMm, paperSize.heightMm).toFloat()
            val sheetW = if (isLandscape) longMm else shortMm
            val sheetH = if (isLandscape) shortMm else longMm

            val maxSafeMargin = (min(sheetW, sheetH) / 2f - 5f).coerceAtLeast(0f)
            val effMargin = marginMm.toFloat().coerceIn(0f, maxSafeMargin)
            val printableW = (sheetW - effMargin * 2f).coerceAtLeast(1f)
            val printableH = (sheetH - effMargin * 2f).coerceAtLeast(1f)
            val clampedScale = scalePercent.coerceIn(10, 100)

            val baseScale = if (fitToPage) {
                min(printableW / safeW, printableH / safeH)
            } else {
                max(printableW / safeW, printableH / safeH)
            }
            val appliedScale = baseScale * (clampedScale / 100f)
            val imgW = safeW * appliedScale
            val imgH = safeH * appliedScale
            val imgLeft = effMargin + (printableW - imgW) / 2f
            val imgTop = effMargin + (printableH - imgH) / 2f

            val visLeft = max(imgLeft, effMargin)
            val visTop = max(imgTop, effMargin)
            val visRight = min(imgLeft + imgW, effMargin + printableW)
            val visBottom = min(imgTop + imgH, effMargin + printableH)

            return PrintPlacement(
                sheetWidthMm = sheetW,
                sheetHeightMm = sheetH,
                isLandscape = isLandscape,
                effectiveMarginMm = effMargin,
                printableLeftMm = effMargin,
                printableTopMm = effMargin,
                printableWidthMm = printableW,
                printableHeightMm = printableH,
                imageLeftMm = imgLeft,
                imageTopMm = imgTop,
                imageWidthMm = imgW,
                imageHeightMm = imgH,
                visibleWidthMm = (visRight - visLeft).coerceAtLeast(0f),
                visibleHeightMm = (visBottom - visTop).coerceAtLeast(0f),
                fitToPage = fitToPage,
                scalePercent = clampedScale
            )
        }
    }
}
