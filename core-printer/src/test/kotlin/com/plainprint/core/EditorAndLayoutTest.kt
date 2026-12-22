package com.plainprint.core

import com.plainprint.core.model.*
import com.plainprint.core.util.LayoutPlanner
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EditorAndLayoutTest {

    @Test
    fun `CropRect normalizes inverted or out-of-bounds coordinates safely`() {
        val full = CropRect.FULL
        assertTrue(full.isFullPage)

        val clamped = CropRect(-0.2f, 0.96f, 1.3f, 0.98f).normalized(minSpan = 0.08f)
        assertTrue(clamped.left >= 0f)
        assertTrue(clamped.right <= 1f)
        assertTrue(clamped.top <= 0.92f)
        assertTrue(clamped.bottom <= 1f)
        assertTrue(clamped.height >= 0.079f)
        assertFalse(clamped.isFullPage)
    }

    @Test
    fun `LayoutPlanner plans 2-up and 4-up sheets cleanly`() {
        val twoUp = LayoutPlanner.planSheets(
            pageCount = 5,
            paperSize = PaperSize.A4,
            settings = LayoutSettings(preset = LayoutPreset.TWO_UP, scaleMode = ScaleMode.FIT)
        )
        assertEquals(3, twoUp.size)
        assertEquals(2, twoUp[0].slots.size)
        assertEquals(2, twoUp[1].slots.size)
        assertEquals(1, twoUp[2].slots.size)
        assertEquals(4, twoUp[2].slots[0].pageIndex)
        assertTrue(twoUp[0].sheetWidthPts > twoUp[0].sheetHeightPts)

        val fourUp = LayoutPlanner.planSheets(
            pageCount = 5,
            paperSize = PaperSize.A4,
            settings = LayoutSettings(preset = LayoutPreset.FOUR_UP, scaleMode = ScaleMode.FIT)
        )
        assertEquals(2, fourUp.size)
        assertEquals(4, fourUp[0].slots.size)
        assertEquals(1, fourUp[1].slots.size)
    }

    @Test
    fun `LayoutPlanner centers Front and Back ID card on single A4 sheet`() {
        val sheets = LayoutPlanner.planSheets(
            pageCount = 2,
            paperSize = PaperSize.A4,
            settings = LayoutSettings(preset = LayoutPreset.ID_CARD_A4, scaleMode = ScaleMode.FIT)
        )
        assertEquals(1, sheets.size)
        val sheet = sheets.first()
        assertEquals(2, sheet.slots.size)

        val front = sheet.slots[0]
        val back = sheet.slots[1]
        assertTrue(front.drawCardFrame)
        assertTrue(back.drawCardFrame)
        assertEquals(front.leftPts, back.leftPts, 0.01f)
        assertEquals(front.widthPts, back.widthPts, 0.01f)
        assertEquals(front.heightPts, back.heightPts, 0.01f)
        assertTrue(back.topPts > front.topPts + front.heightPts)
    }

    @Test
    fun `LayoutPlanner Photo Grid repeats each page 4 times`() {
        val sheets = LayoutPlanner.planSheets(
            pageCount = 2,
            paperSize = PaperSize.A4,
            settings = LayoutSettings(preset = LayoutPreset.PHOTO_GRID, scaleMode = ScaleMode.FILL)
        )
        assertEquals(2, sheets.size)
        assertEquals(listOf(0, 0, 0, 0), sheets[0].slots.map { it.pageIndex })
        assertEquals(listOf(1, 1, 1, 1), sheets[1].slots.map { it.pageIndex })
        assertEquals(0f, sheets[0].slots[0].leftPts, 0.01f)
    }
}
