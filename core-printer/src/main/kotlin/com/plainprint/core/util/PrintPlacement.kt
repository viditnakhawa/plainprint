package com.plainprint.core.util

import com.plainprint.core.model.PageOrientation
import com.plainprint.core.model.PaperSize
import com.plainprint.core.model.PrintJobOptions
import com.plainprint.core.model.PrintSizeMode
import com.plainprint.core.model.UnprintableMarginsMm
import kotlin.math.max
import kotlin.math.min

/**
 * Physical millimeter layout of a source page/image placed onto a target paper sheet.
 * Shared across live Print preview, PDF export, PWG Raster, and JPEG output so all match.
 *
 * Never silently shrinks oversized images in ACTUAL_SIZE, EXACT_SIZE, or CUSTOM_SCALE modes.
 */
data class PrintPlacement(
    val sheetWidthMm: Float,
    val sheetHeightMm: Float,
    val isLandscape: Boolean,
    val marginTopMm: Float,
    val marginBottomMm: Float,
    val marginLeftMm: Float,
    val marginRightMm: Float,
    val unprintableMarginsMm: UnprintableMarginsMm?,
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
    val overflowLeftMm: Float,
    val overflowTopMm: Float,
    val overflowRightMm: Float,
    val overflowBottomMm: Float,
    val sizeMode: PrintSizeMode,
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

    /** True only when content extends beyond the physical paper edge and will actually be cropped. */
    val isOverflowingSheet: Boolean
        get() = overflowLeftMm > 0.2f ||
            overflowTopMm > 0.2f ||
            overflowRightMm > 0.2f ||
            overflowBottomMm > 0.2f

    /** True when content enters the printer's unprintable margin border (separate from paper-edge overflow). */
    val isClippedByMargins: Boolean
        get() = imageLeftMm < printableLeftMm - 0.2f ||
            imageTopMm < printableTopMm - 0.2f ||
            (imageLeftMm + imageWidthMm) > (printableLeftMm + printableWidthMm) + 0.2f ||
            (imageTopMm + imageHeightMm) > (printableTopMm + printableHeightMm) + 0.2f

    /** True only for paper-edge overflow — unprintable margins must not show "will be cropped". */
    val showsCropWarning: Boolean
        get() = isOverflowingSheet

    val hasAnyOverflowWarning: Boolean
        get() = isOverflowingSheet || isClippedByMargins

    val unprintableTopFrac: Float get() = (unprintableMarginsMm?.topMm ?: 0f) / sheetHeightMm.coerceAtLeast(1f)
    val unprintableBottomFrac: Float get() = (unprintableMarginsMm?.bottomMm ?: 0f) / sheetHeightMm.coerceAtLeast(1f)
    val unprintableLeftFrac: Float get() = (unprintableMarginsMm?.leftMm ?: 0f) / sheetWidthMm.coerceAtLeast(1f)
    val unprintableRightFrac: Float get() = (unprintableMarginsMm?.rightMm ?: 0f) / sheetWidthMm.coerceAtLeast(1f)

    companion object {
        const val MM_PER_INCH = 25.4f

        fun compute(
            options: PrintJobOptions,
            sourceWidthPx: Int,
            sourceHeightPx: Int,
            sourceDpiX: Float = 96f,
            sourceDpiY: Float = sourceDpiX,
            unprintableMarginsMm: UnprintableMarginsMm? = null
        ): PrintPlacement = compute(
            paperSize = options.paperSize,
            orientation = options.orientation,
            sourceWidthPx = sourceWidthPx,
            sourceHeightPx = sourceHeightPx,
            sourceDpiX = sourceDpiX,
            sourceDpiY = sourceDpiY,
            sizeMode = options.sizeMode,
            scalePercent = options.scalePercent,
            exactWidthMm = options.exactWidthMm,
            exactHeightMm = options.exactHeightMm,
            lockAspectRatio = options.lockAspectRatio,
            marginTopMm = options.marginTopMm,
            marginBottomMm = options.marginBottomMm,
            marginLeftMm = options.marginLeftMm,
            marginRightMm = options.marginRightMm,
            offsetXMm = options.offsetXMm,
            offsetYMm = options.offsetYMm,
            unprintableMarginsMm = unprintableMarginsMm
        )

        fun compute(
            paperSize: PaperSize,
            orientation: PageOrientation,
            sourceWidthPx: Int,
            sourceHeightPx: Int,
            sourceDpiX: Float = 96f,
            sourceDpiY: Float = sourceDpiX,
            sizeMode: PrintSizeMode = PrintSizeMode.FIT,
            scalePercent: Int = 100,
            exactWidthMm: Float? = null,
            exactHeightMm: Float? = null,
            lockAspectRatio: Boolean = true,
            marginTopMm: Float = 0f,
            marginBottomMm: Float = 0f,
            marginLeftMm: Float = 0f,
            marginRightMm: Float = 0f,
            offsetXMm: Float = 0f,
            offsetYMm: Float = 0f,
            unprintableMarginsMm: UnprintableMarginsMm? = null
        ): PrintPlacement {
            val safeW = sourceWidthPx.coerceAtLeast(1).toFloat()
            val safeH = sourceHeightPx.coerceAtLeast(1).toFloat()
            val dpiX = sourceDpiX.coerceAtLeast(1f)
            val dpiY = sourceDpiY.coerceAtLeast(1f)
            val naturalWidthMm = safeW / dpiX * MM_PER_INCH
            val naturalHeightMm = safeH / dpiY * MM_PER_INCH

            val isLandscape = when (orientation) {
                PageOrientation.PORTRAIT -> false
                PageOrientation.LANDSCAPE -> true
                PageOrientation.AUTO -> safeW > safeH
            }
            val shortMm = min(paperSize.widthMm, paperSize.heightMm).toFloat()
            val longMm = max(paperSize.widthMm, paperSize.heightMm).toFloat()
            val sheetW = if (isLandscape) longMm else shortMm
            val sheetH = if (isLandscape) shortMm else longMm

            val userTop = marginTopMm.coerceIn(0f, (sheetH / 2f - 2f).coerceAtLeast(0f))
            val userBottom = marginBottomMm.coerceIn(0f, (sheetH - userTop - 4f).coerceAtLeast(0f))
            val userLeft = marginLeftMm.coerceIn(0f, (sheetW / 2f - 2f).coerceAtLeast(0f))
            val userRight = marginRightMm.coerceIn(0f, (sheetW - userLeft - 4f).coerceAtLeast(0f))

            // Effective printable area accounts for both user margins and printer hardware margins.
            val effTop = max(userTop, unprintableMarginsMm?.topMm ?: 0f)
            val effBottom = max(userBottom, unprintableMarginsMm?.bottomMm ?: 0f)
            val effLeft = max(userLeft, unprintableMarginsMm?.leftMm ?: 0f)
            val effRight = max(userRight, unprintableMarginsMm?.rightMm ?: 0f)

            val printableW = (sheetW - effLeft - effRight).coerceAtLeast(1f)
            val printableH = (sheetH - effTop - effBottom).coerceAtLeast(1f)
            val userAreaW = (sheetW - userLeft - userRight).coerceAtLeast(1f)
            val userAreaH = (sheetH - userTop - userBottom).coerceAtLeast(1f)

            val clampedScale = scalePercent.coerceIn(10, 400)
            val aspect = safeW / safeH

            val (imgW, imgH) = when (sizeMode) {
                PrintSizeMode.FIT -> {
                    val s = min(userAreaW / safeW, userAreaH / safeH)
                    (safeW * s) to (safeH * s)
                }
                PrintSizeMode.FILL -> {
                    val s = max(userAreaW / safeW, userAreaH / safeH)
                    (safeW * s) to (safeH * s)
                }
                PrintSizeMode.ACTUAL_SIZE -> {
                    // Real physical dimensions from pixel size / DPI — NEVER silently shrink!
                    naturalWidthMm to naturalHeightMm
                }
                PrintSizeMode.CUSTOM_SCALE -> {
                    // Scale relative to natural physical dimensions from DPI — allows oversized > 100%.
                    val factor = clampedScale / 100f
                    (naturalWidthMm * factor) to (naturalHeightMm * factor)
                }
                PrintSizeMode.EXACT_SIZE -> {
                    when {
                        exactWidthMm != null && exactWidthMm > 0f && exactHeightMm != null && exactHeightMm > 0f -> {
                            if (lockAspectRatio) {
                                exactWidthMm to (exactWidthMm / aspect)
                            } else {
                                exactWidthMm to exactHeightMm
                            }
                        }
                        exactWidthMm != null && exactWidthMm > 0f -> {
                            exactWidthMm to (exactWidthMm / aspect)
                        }
                        exactHeightMm != null && exactHeightMm > 0f -> {
                            (exactHeightMm * aspect) to exactHeightMm
                        }
                        else -> naturalWidthMm to naturalHeightMm
                    }
                }
            }

            val imgLeft = userLeft + (userAreaW - imgW) / 2f + offsetXMm
            val imgTop = userTop + (userAreaH - imgH) / 2f + offsetYMm
            val imgRight = imgLeft + imgW
            val imgBottom = imgTop + imgH

            val overflowLeft = max(0f, -imgLeft)
            val overflowTop = max(0f, -imgTop)
            val overflowRight = max(0f, imgRight - sheetW)
            val overflowBottom = max(0f, imgBottom - sheetH)

            val visLeft = max(imgLeft, effLeft)
            val visTop = max(imgTop, effTop)
            val visRight = min(imgRight, effLeft + printableW)
            val visBottom = min(imgBottom, effTop + printableH)

            return PrintPlacement(
                sheetWidthMm = sheetW,
                sheetHeightMm = sheetH,
                isLandscape = isLandscape,
                marginTopMm = userTop,
                marginBottomMm = userBottom,
                marginLeftMm = userLeft,
                marginRightMm = userRight,
                unprintableMarginsMm = unprintableMarginsMm,
                printableLeftMm = effLeft,
                printableTopMm = effTop,
                printableWidthMm = printableW,
                printableHeightMm = printableH,
                imageLeftMm = imgLeft,
                imageTopMm = imgTop,
                imageWidthMm = imgW,
                imageHeightMm = imgH,
                visibleWidthMm = (visRight - visLeft).coerceAtLeast(0f),
                visibleHeightMm = (visBottom - visTop).coerceAtLeast(0f),
                overflowLeftMm = overflowLeft,
                overflowTopMm = overflowTop,
                overflowRightMm = overflowRight,
                overflowBottomMm = overflowBottom,
                sizeMode = sizeMode,
                scalePercent = clampedScale
            )
        }
    }
}
