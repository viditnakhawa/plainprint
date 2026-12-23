package com.plainprint.core

import com.plainprint.core.model.PageOrientation
import com.plainprint.core.model.PaperSize
import com.plainprint.core.model.PrintSizeMode
import com.plainprint.core.model.UnprintableMarginsMm
import com.plainprint.core.util.PrintPlacement
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PrintPlacementTest {

    @Test
    fun `ID card 85_6 x 54 mm prints at exact size within 1 mm`() {
        // 300 DPI scan of ISO ID-1 card (85.6 x 54 mm) -> ~1011 x 638 px
        val dpi = 300f
        val pxW = (85.6f / 25.4f * dpi).toInt()
        val pxH = (54.0f / 25.4f * dpi).toInt()

        val actual = PrintPlacement.compute(
            paperSize = PaperSize.A4,
            orientation = PageOrientation.PORTRAIT,
            sourceWidthPx = pxW,
            sourceHeightPx = pxH,
            sourceDpiX = dpi,
            sourceDpiY = dpi,
            sizeMode = PrintSizeMode.ACTUAL_SIZE
        )
        assertTrue(abs(actual.imageWidthMm - 85.6f) <= 1.0f, "Expected ~85.6mm, got ${actual.imageWidthMm}")
        assertTrue(abs(actual.imageHeightMm - 54.0f) <= 1.0f, "Expected ~54.0mm, got ${actual.imageHeightMm}")
        assertFalse(actual.isOverflowingSheet)

        val exact = PrintPlacement.compute(
            paperSize = PaperSize.A4,
            orientation = PageOrientation.PORTRAIT,
            sourceWidthPx = 1600,
            sourceHeightPx = 1009,
            sizeMode = PrintSizeMode.EXACT_SIZE,
            exactWidthMm = 85.6f,
            exactHeightMm = 54.0f,
            lockAspectRatio = false
        )
        assertTrue(abs(exact.imageWidthMm - 85.6f) <= 0.1f)
        assertTrue(abs(exact.imageHeightMm - 54.0f) <= 0.1f)
    }

    @Test
    fun `oversized image is flagged as overflow and never silently shrunk`() {
        // 3000 x 4000 px at 150 DPI -> 508 x 677 mm (much bigger than A4 210 x 297 mm)
        val placement = PrintPlacement.compute(
            paperSize = PaperSize.A4,
            orientation = PageOrientation.PORTRAIT,
            sourceWidthPx = 3000,
            sourceHeightPx = 4000,
            sourceDpiX = 150f,
            sourceDpiY = 150f,
            sizeMode = PrintSizeMode.ACTUAL_SIZE
        )
        // Verify physical size was preserved (NOT silently scaled down to 210mm)
        assertTrue(placement.imageWidthMm > 500f, "Image was shrunk: ${placement.imageWidthMm}")
        assertTrue(placement.imageHeightMm > 670f, "Image was shrunk: ${placement.imageHeightMm}")
        assertTrue(placement.isOverflowingSheet)
        assertTrue(placement.overflowLeftMm > 100f)
        assertTrue(placement.overflowRightMm > 100f)
        assertTrue(placement.overflowTopMm > 100f)
        assertTrue(placement.overflowBottomMm > 100f)
        assertTrue(placement.hasAnyOverflowWarning)
    }

    @Test
    fun `FIT mode keeps image inside per-side margins without overflow`() {
        val placement = PrintPlacement.compute(
            paperSize = PaperSize.A4,
            orientation = PageOrientation.PORTRAIT,
            sourceWidthPx = 1000,
            sourceHeightPx = 2000,
            sizeMode = PrintSizeMode.FIT,
            marginTopMm = 15f,
            marginBottomMm = 20f,
            marginLeftMm = 10f,
            marginRightMm = 10f,
            unprintableMarginsMm = UnprintableMarginsMm(3f, 3f, 3f, 3f)
        )
        assertEquals(210f, placement.sheetWidthMm, 0.01f)
        assertEquals(297f, placement.sheetHeightMm, 0.01f)
        assertTrue(placement.imageHeightMm <= (297f - 35f) + 0.01f)
        assertTrue(placement.imageWidthMm <= (210f - 20f) + 0.01f)
        assertFalse(placement.isOverflowingSheet)
    }

    @Test
    fun `unprintable hardware margins warn when FIT user margin is zero`() {
        val placement = PrintPlacement.compute(
            paperSize = PaperSize.A4,
            orientation = PageOrientation.PORTRAIT,
            sourceWidthPx = 210,
            sourceHeightPx = 297,
            sizeMode = PrintSizeMode.FIT,
            marginTopMm = 0f,
            marginBottomMm = 0f,
            marginLeftMm = 0f,
            marginRightMm = 0f,
            unprintableMarginsMm = UnprintableMarginsMm(5f, 5f, 5f, 5f)
        )
        assertFalse(placement.isOverflowingSheet)
        assertFalse(placement.showsCropWarning)
        assertTrue(placement.isClippedByMargins)
        assertTrue(placement.hasAnyOverflowWarning)
    }

    @Test
    fun `A4 210x297 mm sheet with 210x271_8 mm image does not warn`() {
        val noHardwareMargin = PrintPlacement.compute(
            paperSize = PaperSize.A4,
            orientation = PageOrientation.PORTRAIT,
            sourceWidthPx = 2100,
            sourceHeightPx = 2718,
            sizeMode = PrintSizeMode.FIT,
            marginTopMm = 0f,
            marginBottomMm = 0f,
            marginLeftMm = 0f,
            marginRightMm = 0f,
            unprintableMarginsMm = null
        )
        assertEquals(210f, noHardwareMargin.sheetWidthMm, 0.01f)
        assertEquals(297f, noHardwareMargin.sheetHeightMm, 0.01f)
        assertEquals(210f, noHardwareMargin.imageWidthMm, 0.1f)
        assertEquals(271.8f, noHardwareMargin.imageHeightMm, 0.1f)
        assertFalse(noHardwareMargin.isOverflowingSheet)
        assertFalse(noHardwareMargin.showsCropWarning)
        assertFalse(noHardwareMargin.isClippedByMargins)
        assertFalse(noHardwareMargin.hasAnyOverflowWarning)

        val withHardwareMargin = PrintPlacement.compute(
            paperSize = PaperSize.A4,
            orientation = PageOrientation.PORTRAIT,
            sourceWidthPx = 2100,
            sourceHeightPx = 2718,
            sizeMode = PrintSizeMode.FIT,
            marginTopMm = 0f,
            marginBottomMm = 0f,
            marginLeftMm = 0f,
            marginRightMm = 0f,
            unprintableMarginsMm = UnprintableMarginsMm(3f, 3f, 3f, 3f)
        )
        assertFalse(withHardwareMargin.isOverflowingSheet)
        assertFalse(withHardwareMargin.showsCropWarning)
    }
}
